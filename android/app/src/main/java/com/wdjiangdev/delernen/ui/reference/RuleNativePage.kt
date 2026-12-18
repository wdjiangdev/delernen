package com.wdjiangdev.delernen.ui.reference

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.wdjiangdev.delernen.ui.theme.DelernenColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 「参考」里的动词/词类变化规律页（原生版）：渲染 [RulePages] 读出的结构化数据。
 * 一个 LazyColumn：标题与简介、目录芯片（点了展开并滚到该节）、全部展开/收起、
 * 各节（可折叠，展开状态在切页签时保留）、规则卡、动词行（芯片自动换行）、表格，
 * 以及节内的可搜索表（搜索框 + 筛选芯片 + 计数 + 懒加载列表，匹配规则同网页）。
 * 两页互链通过 [onOpenPage] 切换「参考」的子页签。
 */
@Composable
fun RuleNativePage(page: String, onOpenPage: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val doc by produceState<RuleDoc?>(null, page) {
        value = withContext(Dispatchers.IO) {
            try { RulePages.load(context, page) } catch (e: Exception) { null }
        }
    }
    val d = doc
    if (d == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    RuleDocContent(page, d, onOpenPage, modifier)
}

/** LazyColumn 的一项。key 在整页内唯一且稳定（展开/筛选变化时其余项不重建）。 */
private sealed class Entry(val key: String, val type: Int) {
    data object Header : Entry("hdr", 0)
    data object Toc : Entry("toc", 1)
    class SecHead(val sec: RSection, val expanded: Boolean) : Entry("sec:" + sec.id, 2)
    class Block(secId: String, idx: Int, val block: RBlock) : Entry("b:$secId:$idx", 3)
    data object Search : Entry("search", 4)
    data object Filters : Entry("filters", 5)
    data object Count : Entry("count", 6)
    class Item(index: Int, val row: RTableRow) : Entry("r:$index", 7)
    data object Empty : Entry("empty", 8)
    class SecEnd(secId: String) : Entry("end:$secId", 9)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleDocContent(page: String, doc: RuleDoc, onOpenPage: (String) -> Unit, modifier: Modifier) {
    // 展开的可折叠节 id（null = 还没动过，用网页默认）
    var expandedIds by rememberSaveable(page) { mutableStateOf<List<String>?>(null) }
    val expanded: Set<String> = remember(expandedIds, doc) {
        (expandedIds ?: doc.sections.filter { it.collapsible && it.open }.map { it.id }).toSet()
    }
    var query by rememberSaveable(page) { mutableStateOf("") }
    var filter by rememberSaveable(page) { mutableStateOf("all") }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    val kw = query.trim().lowercase()
    val shown: List<IndexedValue<RTableRow>> = remember(doc, kw, filter) {
        val kwNorm = ruleNorm(kw)
        doc.rows.withIndex().filter { ruleRowMatches(it.value, doc.kind, kw, kwNorm, filter) }
    }
    val shownLimited = remember(shown, doc.max) {
        if (doc.max > 0 && shown.size > doc.max) shown.take(doc.max) else shown
    }
    val filterLabels = remember(doc) { doc.filters.associate { it.id to it.label } }

    val entries: List<Entry> = remember(doc, expanded, shownLimited) {
        buildList {
            add(Entry.Header)
            add(Entry.Toc)
            for (sec in doc.sections) {
                val open = !sec.collapsible || sec.id in expanded
                add(Entry.SecHead(sec, open))
                if (!open) continue
                sec.blocks.forEachIndexed { i, b ->
                    if (b is RSearch) {
                        add(Entry.Search)
                        add(Entry.Filters)
                        add(Entry.Count)
                        if (shownLimited.isEmpty()) add(Entry.Empty)
                        shownLimited.forEach { add(Entry.Item(it.index, it.value)) }
                    } else {
                        add(Entry.Block(sec.id, i, b))
                    }
                }
                add(Entry.SecEnd(sec.id))
            }
        }
    }

    fun setExpanded(ids: Set<String>) { expandedIds = ids.toList() }
    fun openSection(id: String) {
        val sec = doc.sections.firstOrNull { it.id == id } ?: return
        if (sec.collapsible && id !in expanded) setExpanded(expanded + id)
        // 节标题前面的项不受本节展开影响，下标现在就能算
        val idx = entries.indexOfFirst { it.key == "sec:$id" }
        if (idx >= 0) scope.launch { listState.animateScrollToItem(idx) }
    }
    val onLink: (String) -> Unit = { l ->
        if (l.startsWith("#")) openSection(l.substring(1)) else onOpenPage(l)
    }
    val countText = doc.rows.size.toString()

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = 32.dp),
        modifier = modifier.fillMaxSize()
    ) {
        items(entries, key = { it.key }, contentType = { it.type }) { e ->
            when (e) {
                Entry.Header -> Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)) {
                    Text(doc.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = DelernenColors.Text)
                    Text(
                        runsText(doc.sub, countText, onLink),
                        fontSize = 13.sp, lineHeight = 21.sp, color = DelernenColors.Text3,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                Entry.Toc -> FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(DelernenColors.BgCard)
                        .padding(12.dp)
                ) {
                    doc.toc.forEach { (id, label) ->
                        PillButton(label, DelernenColors.Bg) { openSection(id) }
                    }
                    PillButton("全部展开", DelernenColors.Chip) {
                        setExpanded(doc.sections.filter { it.collapsible }.map { it.id }.toSet())
                    }
                    PillButton("全部收起", DelernenColors.Chip) { setExpanded(emptySet()) }
                }
                is Entry.SecHead -> SectionHead(e.sec, e.expanded, countText, onLink) {
                    setExpanded(if (e.expanded) expanded - e.sec.id else expanded + e.sec.id)
                }
                is Entry.Block -> SecBody { BlockView(e.block, countText, onLink) }
                Entry.Search -> SecBody {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = {
                            Text(
                                if (doc.kind == "verbs") "搜索德语 / 过去式 / 分词 / 中文 / 英语…" else "搜索名词 / 复数 / 中文 / 英语…",
                                color = DelernenColors.Text3, fontSize = 15.sp
                            )
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = DelernenColors.Accent,
                            unfocusedBorderColor = DelernenColors.Border,
                            focusedContainerColor = DelernenColors.Bg,
                            unfocusedContainerColor = DelernenColors.Bg
                        ),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                    )
                }
                Entry.Filters -> SecBody {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        doc.filters.forEach { f ->
                            FilterChip(
                                selected = filter == f.id,
                                onClick = { filter = f.id },
                                label = { Text(f.label, fontSize = 13.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = DelernenColors.Chip,
                                    labelColor = DelernenColors.Text,
                                    selectedContainerColor = DelernenColors.Accent,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }
                }
                Entry.Count -> SecBody {
                    val more = if (doc.max > 0 && shown.size > doc.max) "（显示前 ${doc.max} 条）" else ""
                    Text(
                        "${shown.size} / ${doc.rows.size} 条$more",
                        fontSize = 13.sp, color = DelernenColors.Text3,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                }
                Entry.Empty -> SecBody {
                    Text(
                        "无匹配结果", fontSize = 14.sp, color = DelernenColors.Text3,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
                is Entry.Item -> SecBody {
                    if (doc.kind == "verbs") VerbCard(e.row, filterLabels) else NounCard(e.row)
                }
                is Entry.SecEnd -> Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                        .clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
                        .background(DelernenColors.BgCard)
                        .height(14.dp)
                )
            }
        }
    }
}

// ---------------------------------------------------------------- 节框架

/** 节内一项：与节标题、节尾拼成一张连续的卡片（每项各画一段底色，懒加载时也连贯）。 */
@Composable
private fun SecBody(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .background(DelernenColors.BgCard)
            .padding(horizontal = 14.dp, vertical = 4.dp)
    ) { content() }
}

@Composable
private fun SectionHead(sec: RSection, expanded: Boolean, count: String, onLink: (String) -> Unit, onToggle: () -> Unit) {
    val shape = if (expanded) RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp) else RoundedCornerShape(12.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = if (expanded) 0.dp else 12.dp)
            .clip(shape)
            .background(DelernenColors.BgCard)
            .then(if (sec.collapsible) Modifier.clickable(onClick = onToggle) else Modifier)
            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = if (expanded) 0.dp else 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                runsText(sec.title, count, onLink),
                fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold,
                color = DelernenColors.Text,
                modifier = Modifier.weight(1f)
            )
            if (sec.collapsible) {
                Spacer(Modifier.width(8.dp))
                Text(if (expanded) "▾" else "▸", fontSize = 15.sp, color = DelernenColors.Text3)
            }
        }
        if (expanded) {
            Box(
                Modifier
                    .padding(top = 8.dp, bottom = 6.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(DelernenColors.Border)
            )
        }
    }
}

@Composable
private fun PillButton(label: String, bg: Color, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 13.sp,
        color = DelernenColors.Text,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 5.dp)
    )
}

// ---------------------------------------------------------------- 块

private val BodyStyle = TextStyle(fontSize = 15.sp, lineHeight = 25.sp)
private val SmallStyle = TextStyle(fontSize = 13.sp, lineHeight = 21.sp)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BlockView(b: RBlock, count: String, onLink: (String) -> Unit) {
    when (b) {
        is RPara -> Text(
            runsText(b.runs, count, onLink),
            style = if (b.small) SmallStyle else BodyStyle,
            color = if (b.small) DelernenColors.Text3 else DelernenColors.Text,
            modifier = Modifier.padding(vertical = 4.dp)
        )
        is RNote -> Text(
            runsText(b.runs, count, onLink),
            style = SmallStyle,
            color = DelernenColors.Orange,
            modifier = Modifier
                .padding(vertical = 6.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(DelernenColors.Chip)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        )
        is RList -> Column(Modifier.padding(vertical = 4.dp)) {
            b.items.forEach { item ->
                Row(Modifier.padding(vertical = 2.dp)) {
                    Text("•", style = BodyStyle, color = DelernenColors.Text3, modifier = Modifier.padding(end = 8.dp))
                    Text(runsText(item, count, onLink), style = BodyStyle, color = DelernenColors.Text)
                }
            }
        }
        is RCard -> Column(
            Modifier
                .padding(vertical = 6.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(DelernenColors.Bg)
                .padding(14.dp)
        ) {
            Text(
                runsText(b.title, count, onLink),
                fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold,
                color = DelernenColors.Accent2,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            b.blocks.forEach { BlockView(it, count, onLink) }
        }
        is RRow -> FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(vertical = 5.dp)
        ) {
            b.items.forEach { RowChip(it, count, onLink) }
        }
        is RTable -> TableView(b, count, onLink)
        RSearch -> Unit
    }
}

/** 动词行里的一个形式：de/past/pp 为等宽芯片，zh 为灰色释义，sep 为连接符。 */
@Composable
private fun RowChip(item: RRowItem, count: String, onLink: (String) -> Unit) {
    val text = runsText(item.runs, count, onLink)
    when (item.kind) {
        "sep" -> Text(text, fontSize = 14.sp, lineHeight = 24.sp, color = DelernenColors.Text2,
            modifier = Modifier.padding(vertical = 2.dp))
        "zh" -> Text(text, fontSize = 14.sp, lineHeight = 22.sp, color = DelernenColors.Text3,
            modifier = Modifier.padding(vertical = 3.dp))
        else -> Text(
            text,
            fontSize = 14.sp, lineHeight = 22.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = if (item.kind == "de") FontWeight.SemiBold else FontWeight.Normal,
            color = formColor(item.kind),
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(DelernenColors.Chip)
                .padding(horizontal = 8.dp, vertical = 1.dp)
        )
    }
}

@Composable
private fun formColor(kind: String): Color = when (kind) {
    "past" -> DelernenColors.Accent2
    "pp" -> DelernenColors.Green
    "zh" -> DelernenColors.Text3
    else -> DelernenColors.Text
}

/** 表格：按列排（每列宽取最宽单元格），单元格单行，整表可横向滑动。 */
@Composable
private fun TableView(t: RTable, count: String, onLink: (String) -> Unit) {
    val cols = t.rows.maxOfOrNull { it.size } ?: 0
    val border = DelernenColors.Border
    Row(
        Modifier
            .padding(vertical = 6.dp)
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
    ) {
        for (c in 0 until cols) {
            Column(Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max)) {
                t.rows.forEach { row ->
                    val cell = row.getOrNull(c)
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(32.dp)
                            .background(if (cell?.header == true) DelernenColors.Chip else Color.Transparent)
                            .drawBehind {
                                val w = 1.dp.toPx()
                                drawLine(border, Offset(0f, size.height - w / 2), Offset(size.width, size.height - w / 2), w)
                                drawLine(border, Offset(size.width - w / 2, 0f), Offset(size.width - w / 2, size.height), w)
                                if (c == 0) drawLine(border, Offset(w / 2, 0f), Offset(w / 2, size.height), w)
                            }
                            .padding(horizontal = 8.dp)
                    ) {
                        Text(
                            if (cell == null) AnnotatedString("") else runsText(cell.runs, count, onLink),
                            fontSize = 13.sp,
                            fontWeight = if (cell?.header == true) FontWeight.Bold else FontWeight.Normal,
                            color = DelernenColors.Text,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 可搜索表的行

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TableCard(row: RTableRow, forms: AnnotatedString?, tags: List<String>) {
    Column(
        Modifier
            .padding(vertical = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(DelernenColors.Bg)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                runsText(row.deR, "", {}),
                fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold,
                color = DelernenColors.Text,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            val lvBg = when (row.lv) {
                "A1" -> DelernenColors.Green
                "A2" -> DelernenColors.Accent
                else -> DelernenColors.Purple
            }
            Text(
                row.lv, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(lvBg)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
        if (forms != null) {
            Text(forms, fontSize = 13.sp, lineHeight = 19.sp, fontFamily = FontFamily.Monospace, color = DelernenColors.Accent2)
        }
        Text(row.zh, fontSize = 14.sp, lineHeight = 20.sp, color = DelernenColors.Text)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            tags.forEach { t ->
                Text(
                    t, fontSize = 11.sp, color = DelernenColors.Text2,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(DelernenColors.Chip)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun VerbCard(row: RTableRow, labels: Map<String, String>) {
    val past = runsText(row.pastR, "", {}, chips = false)
    val pp = runsText(row.ppR, "", {}, chips = false)
    val forms = buildAnnotatedString {
        append(past)
        append(" · ")
        append(pp)
    }
    TableCard(row, forms, row.tags.map { labels[it] ?: it })
}

@Composable
private fun NounCard(row: RTableRow) {
    val forms: AnnotatedString? = when {
        row.pl.isNotEmpty() -> runsText(listOf(RRun("die " + row.pl, listOf("pp"), null)), "", {}, chips = false)
        row.only.isNotEmpty() -> runsText(listOf(RRun(row.only, listOf("past"), null)), "", {}, chips = false)
        else -> null
    }
    TableCard(row, forms, listOf(row.ptLabel))
}

// ---------------------------------------------------------------- 内联片段 -> AnnotatedString

/**
 * 片段样式：de/past/pp 为等宽 + 芯片底色（[chips] = false 时只上色）、zh 灰；
 * 助动词 hat 灰 / ist 橙（加粗）、冠词性别色、b 粗体、code 等宽；count 换成表总条数；l 为可点链接。
 */
@Composable
private fun runsText(runs: List<RRun>, count: String, onLink: (String) -> Unit, chips: Boolean = true): AnnotatedString {
    val c = RunColors(
        text = DelernenColors.Text, text3 = DelernenColors.Text3, chip = DelernenColors.Chip,
        accent2 = DelernenColors.Accent2, green = DelernenColors.Green, orange = DelernenColors.Orange,
        purple = DelernenColors.Purple, gm = DelernenColors.GMasc, gf = DelernenColors.GFem, gn = DelernenColors.GNeut
    )
    return buildAnnotatedString {
        for (r in runs) {
            val text = if ("count" in r.s) count else r.t
            if (text.isEmpty()) continue
            val style = spanFor(r.s, c, chips)
            val link = r.l
            if (link != null) {
                withLink(
                    LinkAnnotation.Clickable(
                        tag = link,
                        styles = TextLinkStyles(style = SpanStyle(color = c.accent2, textDecoration = TextDecoration.Underline)),
                        linkInteractionListener = { onLink(link) }
                    )
                ) { withStyle(style) { append(text) } }
            } else {
                withStyle(style) { append(text) }
            }
        }
    }
}

private class RunColors(
    val text: Color, val text3: Color, val chip: Color, val accent2: Color, val green: Color,
    val orange: Color, val purple: Color, val gm: Color, val gf: Color, val gn: Color
)

private fun spanFor(s: List<String>, c: RunColors, chips: Boolean): SpanStyle {
    if (s.isEmpty()) return SpanStyle()
    var st = SpanStyle()
    fun form(color: Color, bold: Boolean) {
        st = st.merge(
            SpanStyle(
                color = color,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (bold) FontWeight.SemiBold else null,
                background = if (chips) c.chip else Color.Unspecified
            )
        )
    }
    if ("code" in s) st = st.merge(SpanStyle(fontFamily = FontFamily.Monospace))
    if ("de" in s) form(c.text, true)
    if ("past" in s) form(c.accent2, false)
    if ("pp" in s) form(c.green, false)
    if ("zh" in s) st = st.merge(SpanStyle(color = c.text3))
    if ("b" in s) st = st.merge(SpanStyle(fontWeight = FontWeight.Bold))
    if ("ah" in s) st = st.merge(SpanStyle(color = c.text3, fontWeight = FontWeight.Bold))
    if ("as" in s) st = st.merge(SpanStyle(color = c.orange, fontWeight = FontWeight.Bold))
    if ("gm" in s) st = st.merge(SpanStyle(color = c.gm))
    if ("gf" in s) st = st.merge(SpanStyle(color = c.gf))
    if ("gn" in s) st = st.merge(SpanStyle(color = c.gn))
    if ("gx" in s) st = st.merge(SpanStyle(color = c.purple))
    if ("gp" in s) st = st.merge(SpanStyle(color = c.text3))
    if ("gnote" in s) st = st.merge(SpanStyle(color = c.text3, fontWeight = FontWeight.Normal, fontSize = 0.75.em))
    return st
}
