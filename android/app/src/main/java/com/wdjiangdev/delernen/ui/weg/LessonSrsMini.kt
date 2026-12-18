package com.wdjiangdev.delernen.ui.weg

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wdjiangdev.delernen.data.DataRepo
import com.wdjiangdev.delernen.data.WegLesson
import com.wdjiangdev.delernen.data.WegProgress
import com.wdjiangdev.delernen.data.srs.SrsRules
import com.wdjiangdev.delernen.ui.components.CardSurface
import com.wdjiangdev.delernen.ui.components.MnemonicBlock
import com.wdjiangdev.delernen.ui.components.SectionHeader
import com.wdjiangdev.delernen.ui.components.TtsIconButton
import com.wdjiangdev.delernen.ui.theme.DelernenColors
import com.wdjiangdev.delernen.util.DeText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate

/**
 * 每课最下方的「单词速记」：网站 nicos/weg/srs-mini.js 的 App 版。
 * 本课核心词（weg.json words，与网页课页 WORDS 同一份）组成闪卡，Anki 四档（SrsRules，与背单词同口径），
 * 同一天抽词顺序固定（dayRank 逐位照搬网页实现，两端同一天顺序一致），答案区显示助记，可朗读（DW 原声优先）。
 * 进度按课存 WegProgress（与网页 localStorage `nicosweg-<课号>-srs` 同一段 JSON），与背单词主进度分开；
 * 登录后由 SyncEngine 随 lessons 一起 last-write-wins 同步，网页和 App 共享。本轮会话只存本机。
 */

private data class MiniWord(val de: String, val zh: String, val en: String)

private data class MiniState(val box: Int, val next: Long)

private fun parseStore(json: String?): MutableMap<String, MiniState> {
    val out = LinkedHashMap<String, MiniState>()
    if (json.isNullOrBlank()) return out
    try {
        val words = JSONObject(json).optJSONObject("words") ?: return out
        val keys = words.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val w = words.optJSONObject(k) ?: continue
            val boxD = w.optDouble("box", Double.NaN)
            // 与网页 loadStore 同样的校验：box 必须是 0..MASTER_BOX 的整数，next 非法时按 0
            if (boxD.isNaN() || boxD < 0 || boxD > SrsRules.MASTER_BOX || boxD % 1.0 != 0.0) continue
            val nextD = w.optDouble("next", 0.0)
            val next = if (nextD.isNaN() || nextD.isInfinite()) 0L else nextD.toLong()
            out[k] = MiniState(boxD.toInt(), next)
        }
    } catch (e: Exception) {
        // 损坏的进度当作空
    }
    return out
}

private fun storeJson(store: Map<String, MiniState>): String {
    val words = JSONObject()
    for ((k, st) in store) words.put(k, JSONObject().put("box", st.box).put("next", st.next))
    return JSONObject().put("words", words).toString()
}

/** 当天固定随机位次：与 srs-mini.js / 背单词页 dayRank 逐位一致（种子 = UTC 天数*31 + Java 式字符串哈希）。 */
private fun dayRank(k: String, nowMs: Long): Long {
    val seed = ((nowMs / 86_400_000L) * 31L + k.hashCode()).toInt()
    val a = seed + 0x6D2B79F5
    var t = (a xor (a ushr 15)) * (1 or a)
    t = (t + ((t xor (t ushr 7)) * (61 or t))) xor t
    return (t xor (t ushr 14)).toLong() and 0xFFFFFFFFL
}

private const val SEP = "\u0001"

@Composable
fun LessonSrsMini(les: WegLesson, onGoMemorize: () -> Unit) {
    val words = remember(les.level, les.num) {
        val seen = HashSet<String>()
        les.words.filter { it.de.isNotBlank() && seen.add(it.de) }.map { MiniWord(it.de, it.zh, it.en) }
    }
    SectionHeader("⚡ 单词速记（艾宾浩斯间隔重复）")
    CardSurface(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Column(Modifier.padding(14.dp)) {
            if (words.isEmpty()) {
                Text("本课暂无单词。", style = MaterialTheme.typography.bodySmall, color = DelernenColors.Text3)
            } else {
                MiniBody(les, words, onGoMemorize)
            }
        }
    }
}

@Composable
private fun MiniBody(les: WegLesson, words: List<MiniWord>, onGoMemorize: () -> Unit) {
    val level = les.level
    val num = les.num
    val version by WegProgress.srsVersion.collectAsState()
    // 进度：本地打分或同步写回后重读
    val store = remember(level, num, version) { parseStore(WegProgress.lessonSrsJson(level, num)) }
    val byDe = remember(words) { words.associateBy { it.de } }

    // mode: start | card | done
    var mode by remember(level, num) { mutableStateOf("start") }
    val queue = remember(level, num) { mutableStateListOf<MiniWord>() }
    var qIdx by remember(level, num) { mutableIntStateOf(0) }
    var doneCount by remember(level, num) { mutableIntStateOf(0) }
    var flipped by remember(level, num) { mutableStateOf(false) }

    fun saveSession() {
        if (queue.isEmpty()) return
        WegProgress.setLessonSrsSession(
            level, num,
            listOf(LocalDate.now().toString(), qIdx.toString(), doneCount.toString(), queue.joinToString(SEP) { it.de })
                .joinToString("\n")
        )
    }

    // 恢复同一天未完成的会话（网页同款：离开再回来接着背）
    LaunchedEffect(level, num) {
        val raw = WegProgress.lessonSrsSession(level, num) ?: return@LaunchedEffect
        val parts = raw.split("\n", limit = 4)
        if (parts.size < 4 || parts[0] != LocalDate.now().toString()) return@LaunchedEffect
        val q = parts[3].split(SEP).mapNotNull { byDe[it] }
        val idx = parts[1].toIntOrNull() ?: return@LaunchedEffect
        if (q.isEmpty() || idx >= q.size) return@LaunchedEffect
        queue.clear(); queue.addAll(q)
        qIdx = idx
        doneCount = parts[2].toIntOrNull() ?: 0
        flipped = false
        mode = "card"
    }

    fun counts(): IntArray {
        val now = System.currentTimeMillis()
        var due = 0; var fresh = 0; var mastered = 0
        for (w in words) {
            val st = store[w.de]
            if (st == null) fresh++ else {
                if (st.next <= now) due++
                if (st.box >= SrsRules.MASTER_BOX) mastered++
            }
        }
        return intArrayOf(due, fresh, mastered, words.size)
    }

    fun start(reviewAll: Boolean) {
        val now = System.currentTimeMillis()
        val rank = { w: MiniWord -> dayRank(w.de, now) }
        val q: List<MiniWord> = if (reviewAll) {
            val rest = words.filter { (store[it.de]?.box ?: 0) < SrsRules.MASTER_BOX || store[it.de] == null }
            (rest.ifEmpty { words }).sortedBy(rank)
        } else {
            val due = words.filter { val st = store[it.de]; st != null && st.next <= now }
            val fresh = words.filter { store[it.de] == null }
            due.sortedBy(rank) + fresh.sortedBy(rank)
        }
        queue.clear(); queue.addAll(q)
        qIdx = 0; doneCount = 0; flipped = false
        if (q.isEmpty()) { mode = "start"; return }
        mode = "card"
        saveSession()
    }

    fun grade(g: Int) {
        val cur = queue.getOrNull(qIdx) ?: return
        val now = System.currentTimeMillis()
        val qSize = queue.size
        // 重来插到 3 张后、困难插到队尾（最后一张不重插）；与网页/背单词一致
        val reinsertAt = when {
            qIdx + 1 >= qSize -> -1
            g == SrsRules.GRADE_AGAIN -> minOf(qIdx + 4, qSize)
            g == SrsRules.GRADE_HARD -> qSize
            else -> -1
        }
        val prev = store[cur.de]?.box ?: 0
        val res = SrsRules.grade(prev, now, g)
        val next = LinkedHashMap(parseStore(WegProgress.lessonSrsJson(level, num)))
        next[cur.de] = MiniState(res.box, res.dueAt)
        WegProgress.setLessonSrsJson(level, num, storeJson(next))
        doneCount++
        if (reinsertAt >= 0) queue.add(reinsertAt, cur)
        qIdx++
        flipped = false
        if (qIdx < queue.size) {
            saveSession()
        } else {
            WegProgress.setLessonSrsSession(level, num, null)
            mode = "done"
        }
    }

    when (mode) {
        "card" -> {
            val cur = queue.getOrNull(qIdx)
            if (cur == null) {
                LaunchedEffect(Unit) { mode = "start" }
            } else {
                CardView(
                    cur = cur,
                    index = qIdx,
                    total = queue.size,
                    box = store[cur.de]?.box ?: 0,
                    flipped = flipped,
                    onReveal = { flipped = true },
                    onGrade = { grade(it) }
                )
            }
        }
        "done" -> {
            val c = counts()
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("🎉", fontSize = 44.sp)
                Text("本轮完成！", style = MaterialTheme.typography.titleMedium, color = DelernenColors.Text)
                Text(
                    "本轮完成 $doneCount 个 · 本课已掌握 ${c[2]} / ${c[3]} 个",
                    style = MaterialTheme.typography.bodyMedium, color = DelernenColors.Text3,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Text(
                    "明天再来复习到期的词，记得越牢。",
                    style = MaterialTheme.typography.bodyMedium, color = DelernenColors.Text3
                )
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { mode = "start" }) { Text("重新开始") }
                    OutlinedButton(onClick = onGoMemorize) { Text("去背单词继续复习 →") }
                }
            }
        }
        else -> {
            val c = counts()
            val n = c[0] + c[1]
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "本课 ${c[3]} 个词 · 今日待复习 $n 个 · 已掌握 ${c[2]} 个",
                    style = MaterialTheme.typography.bodyMedium, color = DelernenColors.Text,
                    textAlign = TextAlign.Center
                )
                Text(
                    "Anki 四档：重来 1 分钟后重现 · 困难 10 分钟后重现 · 良好 1 天 · 简单 5 天",
                    style = MaterialTheme.typography.bodySmall, color = DelernenColors.Text3,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp)
                )
                if (n == 0) {
                    Text(
                        "今日没有到期的单词，明天再来复习。",
                        style = MaterialTheme.typography.bodyMedium, color = DelernenColors.Text,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                    OutlinedButton(onClick = { start(true) }, modifier = Modifier.padding(top = 8.dp)) {
                        Text("全部再过一遍")
                    }
                } else {
                    Button(
                        onClick = { start(false) },
                        colors = ButtonDefaults.buttonColors(containerColor = DelernenColors.Accent),
                        modifier = Modifier.padding(top = 10.dp)
                    ) {
                        Text("开始速记（$n 个）", fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun CardView(
    cur: MiniWord,
    index: Int,
    total: Int,
    box: Int,
    flipped: Boolean,
    onReveal: () -> Unit,
    onGrade: (Int) -> Unit
) {
    val mnemonic by produceState<String?>(null, cur.de) {
        value = withContext(Dispatchers.Default) { DataRepo.mnemonicFor(cur.de) }
    }
    Column(Modifier.fillMaxWidth()) {
        LinearProgressIndicator(
            progress = { if (total == 0) 0f else index.toFloat() / total },
            modifier = Modifier.fillMaxWidth(),
            color = DelernenColors.Accent2,
            trackColor = DelernenColors.Chip
        )
        Text(
            "${index + 1} / $total",
            style = MaterialTheme.typography.labelSmall,
            color = DelernenColors.Text3,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 6.dp)
        )
        Surface(
            onClick = onReveal,
            enabled = !flipped,
            color = DelernenColors.BgCard,
            border = BorderStroke(1.dp, DelernenColors.Border),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp)
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    DeText.annotatedDe(cur.de),
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = DelernenColors.Text,
                    textAlign = TextAlign.Center,
                    lineHeight = 36.sp
                )
                TtsIconButton(cur.de, Modifier.padding(top = 6.dp))
                if (!flipped) {
                    Text(
                        "点卡片显示释义",
                        style = MaterialTheme.typography.bodySmall,
                        color = DelernenColors.Text3,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                } else {
                    androidx.compose.material3.HorizontalDivider(
                        Modifier.padding(vertical = 12.dp),
                        color = DelernenColors.Border2
                    )
                    if (cur.en.isNotBlank()) {
                        Text(
                            cur.en, fontSize = 19.sp, fontWeight = FontWeight.Bold,
                            color = DelernenColors.Green, textAlign = TextAlign.Center
                        )
                    }
                    if (cur.zh.isNotBlank()) {
                        Text(
                            cur.zh, fontSize = 18.sp, color = DelernenColors.Text,
                            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    MnemonicBlock(mnemonic, Modifier.padding(top = 10.dp), initiallyExpanded = true)
                }
            }
        }
        if (flipped) {
            val options = remember(box) { SrsRules.gradeOptions(box) }
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                options.forEach { opt ->
                    MiniGradeButton(opt.interval, opt.label, gradeTint(opt.grade)) { onGrade(opt.grade) }
                }
            }
        }
    }
}

private fun gradeTint(grade: Int): Color = when (grade) {
    SrsRules.GRADE_AGAIN -> DelernenColors.Red
    SrsRules.GRADE_HARD -> DelernenColors.Orange
    SrsRules.GRADE_GOOD -> DelernenColors.Green
    else -> DelernenColors.Accent2
}

@Composable
private fun RowScope.MiniGradeButton(interval: String, label: String, tint: Color, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, tint),
        color = tint.copy(alpha = 0.15f),
        modifier = Modifier.weight(1f).height(56.dp)
    ) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(interval, style = MaterialTheme.typography.labelSmall, color = tint)
            Text(label, fontWeight = FontWeight.Bold, color = tint)
        }
    }
}
