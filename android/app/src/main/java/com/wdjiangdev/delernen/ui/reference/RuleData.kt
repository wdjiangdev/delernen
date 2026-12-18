package com.wdjiangdev.delernen.ui.reference

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * 「参考」里动词/词类变化规律两页的数据：scripts/build_android_data.py 把网站
 * nicos/verben、nicos/wortarten 两页解析成 assets/data/rules_verben.json、rules_wortarten.json，
 * 这里读成模型，由 [RuleNativePage] 原生渲染。
 */
object RulePages {
    const val VERBEN = "verben"
    const val WORTARTEN = "wortarten"

    private val cache = ConcurrentHashMap<String, RuleDoc>()

    /** 读取并解析（进程内缓存）。IO 线程调用。 */
    fun load(ctx: Context, page: String): RuleDoc = cache.getOrPut(page) {
        val text = ctx.applicationContext.assets.open("data/rules_$page.json")
            .bufferedReader().use { it.readText() }
        parseDoc(JSONObject(text))
    }
}

/** 内联片段：s 为样式标记（b/code/de/past/pp/zh/ah/as/gm/gf/gn/gx/gp/gnote/count），l 为链接（verben、wortarten 或 #节 id）。 */
data class RRun(val t: String, val s: List<String>, val l: String?)

sealed interface RBlock
data class RPara(val runs: List<RRun>, val small: Boolean) : RBlock
data class RNote(val runs: List<RRun>) : RBlock
data class RList(val items: List<List<RRun>>) : RBlock
data class RCard(val title: List<RRun>, val blocks: List<RBlock>) : RBlock
data class RRowItem(val kind: String, val runs: List<RRun>)
data class RRow(val items: List<RRowItem>) : RBlock
data class RCell(val header: Boolean, val runs: List<RRun>)
data class RTable(val rows: List<List<RCell>>) : RBlock
/** 可搜索表在本节里的位置。 */
data object RSearch : RBlock

data class RSection(
    val id: String,
    val title: List<RRun>,
    val collapsible: Boolean,
    val open: Boolean,
    val blocks: List<RBlock>
)

data class RFilter(val id: String, val label: String)

/** 可搜索表的一行（动词表/名词表共用；不用的字段为空）。 */
class RTableRow(
    val de: String,
    val deR: List<RRun>,
    val zh: String,
    val lv: String,
    // 动词
    val tags: List<String>,
    val aux: String,
    val pastR: List<RRun>,
    val ppR: List<RRun>,
    // 名词
    val art: String,
    val pl: String,
    val only: String,
    val pt: String,
    val ptLabel: String,
    // 搜索串（已小写）及其去变音版
    val hay: String,
    val hayNorm: String
)

class RuleDoc(
    val title: String,
    val sub: List<RRun>,
    val toc: List<Pair<String, String>>,
    val sections: List<RSection>,
    /** "verbs" | "nouns" */
    val kind: String,
    val filters: List<RFilter>,
    /** 最多显示条数（0 = 不限；名词表同网页只显示前 400 条）。 */
    val max: Int,
    val rows: List<RTableRow>
)

/** 网页 norm()：小写 + ä→a ö→o ü→u ß→ss。 */
fun ruleNorm(s: String): String =
    s.lowercase().replace("ä", "a").replace("ö", "o").replace("ü", "u").replace("ß", "ss")

private val UMLAUT_RE = Regex("[äöüß]")

/**
 * 与网页同规则的匹配：[kw] 已 trim + 小写。
 * 动词：筛选 sein = 助动词不是 hat，其余看分类标签；名词：der/die/das 看冠词，其余看复数类型。
 * 关键词命中原搜索串，或（关键词不含变音字母时）去变音后命中。
 */
fun ruleRowMatches(row: RTableRow, kind: String, kw: String, kwNorm: String, filter: String): Boolean {
    val okFilter = when {
        filter == "all" -> true
        kind == "verbs" && filter == "sein" -> row.aux != "hat"
        kind == "verbs" -> filter in row.tags
        filter == "der" || filter == "die" || filter == "das" -> row.art == filter
        else -> row.pt == filter
    }
    if (!okFilter) return false
    if (kw.isEmpty()) return true
    if (row.hay.contains(kw)) return true
    return !UMLAUT_RE.containsMatchIn(kw) && row.hayNorm.contains(kwNorm)
}

// ---------------------------------------------------------------- JSON 解析

private fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key, "")

private fun strList(arr: JSONArray?): List<String> =
    if (arr == null) emptyList() else (0 until arr.length()).map { arr.getString(it) }

private fun parseRuns(arr: JSONArray?): List<RRun> {
    if (arr == null) return emptyList()
    return (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        RRun(o.str("t"), strList(o.optJSONArray("s")), if (o.has("l")) o.getString("l") else null)
    }
}

private fun parseBlocks(arr: JSONArray): List<RBlock> = (0 until arr.length()).mapNotNull { i ->
    val o = arr.getJSONObject(i)
    when (o.getString("t")) {
        "p" -> RPara(parseRuns(o.getJSONArray("r")), o.optBoolean("small", false))
        "note" -> RNote(parseRuns(o.getJSONArray("r")))
        "ul" -> {
            val items = o.getJSONArray("items")
            RList((0 until items.length()).map { parseRuns(items.getJSONArray(it)) })
        }
        "card" -> RCard(parseRuns(o.getJSONArray("title")), parseBlocks(o.getJSONArray("b")))
        "row" -> {
            val items = o.getJSONArray("items")
            RRow((0 until items.length()).map {
                val it2 = items.getJSONObject(it)
                RRowItem(it2.getString("k"), parseRuns(it2.getJSONArray("r")))
            })
        }
        "table" -> {
            val rows = o.getJSONArray("rows")
            RTable((0 until rows.length()).map { r ->
                val cells = rows.getJSONArray(r)
                (0 until cells.length()).map { c ->
                    val cell = cells.getJSONObject(c)
                    RCell(cell.optBoolean("h", false), parseRuns(cell.getJSONArray("r")))
                }
            })
        }
        "search" -> RSearch
        else -> null
    }
}

private fun parseDoc(o: JSONObject): RuleDoc {
    val tocArr = o.getJSONArray("toc")
    val toc = (0 until tocArr.length()).map {
        val t = tocArr.getJSONObject(it)
        t.getString("id") to t.getString("label")
    }
    val secArr = o.getJSONArray("sections")
    val sections = (0 until secArr.length()).map {
        val s = secArr.getJSONObject(it)
        RSection(
            id = s.getString("id"),
            title = parseRuns(s.getJSONArray("title")),
            collapsible = s.optBoolean("collapsible", false),
            open = s.optBoolean("open", false),
            blocks = parseBlocks(s.getJSONArray("b"))
        )
    }
    val table = o.getJSONObject("table")
    val fArr = table.getJSONArray("filters")
    val filters = (0 until fArr.length()).map {
        val f = fArr.getJSONObject(it)
        RFilter(f.getString("id"), f.getString("label"))
    }
    val rArr = table.getJSONArray("rows")
    val rows = (0 until rArr.length()).map {
        val r = rArr.getJSONObject(it)
        val hay = r.str("h")
        RTableRow(
            de = r.str("de"),
            deR = parseRuns(r.optJSONArray("deR")),
            zh = r.str("zh"),
            lv = r.str("lv"),
            tags = strList(r.optJSONArray("tags")),
            aux = r.str("aux"),
            pastR = parseRuns(r.optJSONArray("pastR")),
            ppR = parseRuns(r.optJSONArray("ppR")),
            art = r.str("art"),
            pl = r.str("pl"),
            only = r.str("only"),
            pt = r.str("pt"),
            ptLabel = r.str("ptLabel"),
            hay = hay,
            hayNorm = ruleNorm(hay)
        )
    }
    return RuleDoc(
        title = o.str("title"),
        sub = parseRuns(o.optJSONArray("sub")),
        toc = toc,
        sections = sections,
        kind = table.getString("kind"),
        filters = filters,
        max = table.optInt("max", 0),
        rows = rows
    )
}
