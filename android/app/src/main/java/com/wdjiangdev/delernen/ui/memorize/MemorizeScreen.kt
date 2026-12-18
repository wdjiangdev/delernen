package com.wdjiangdev.delernen.ui.memorize
import com.wdjiangdev.delernen.ui.components.AccountActionButton

import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wdjiangdev.delernen.data.DataRepo
import com.wdjiangdev.delernen.data.SrsCard
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.wdjiangdev.delernen.data.srs.MemorizeViewModel
import com.wdjiangdev.delernen.data.srs.SrsRules
import com.wdjiangdev.delernen.ui.components.CardSurface
import com.wdjiangdev.delernen.ui.components.MnemonicBlock
import com.wdjiangdev.delernen.ui.components.PosChip
import com.wdjiangdev.delernen.ui.components.StatCard
import com.wdjiangdev.delernen.ui.components.TtsIconButton
import com.wdjiangdev.delernen.ui.theme.DeTextStyles
import com.wdjiangdev.delernen.ui.theme.DelernenColors
import com.wdjiangdev.delernen.util.DeText
import com.wdjiangdev.delernen.util.TtsHelper

/** 页签 3：背单词。App 端 Anki 四档打分（见 SrsRules），与网站三档不再一致；同步只合并 box/dueAt。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemorizeScreen() {
    // ViewModel 随 Activity 常驻：切到别的页签再回来，会话（队列、进度、翻面状态）
    // 都还在，不会重开一局；只有进程被系统回收才重建（那时按当天固定顺序重抽）。
    val activity = LocalContext.current as ComponentActivity
    val vm: MemorizeViewModel = viewModel(viewModelStoreOwner = activity)
    val mode by vm.mode.collectAsStateWithLifecycle()
    // 助记数据后台预热（点出释义时直接取，不卡 UI）
    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { DataRepo.mnemonic }
    }
    // 和其他页签一致：用 TopAppBar 处理状态栏 insets，避免内容画到状态栏下面
    Scaffold(topBar = { TopAppBar(title = { Text("背单词") }, actions = { AccountActionButton() }) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (mode) {
                "study" -> StudyView(vm)
                "done" -> DoneView(vm)
                else -> SetupView(vm)
            }
        }
    }
}

// ---------------------------------------------------------------- 设置视图

@Composable
private fun SetupView(vm: MemorizeViewModel) {
    val stats by vm.stats.collectAsStateWithLifecycle()
    val selected by vm.selectedSources.collectAsStateWithLifecycle()
    val newPerDay by vm.newPerDay.collectAsStateWithLifecycle()
    val order by vm.order.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val sourceDefs by vm.sourceDefs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val tts = remember { TtsHelper.get(context) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(
            "Anki 式四档打分：重来（<1 分，本轮稍后重现）、困难（10 分钟后）、" +
                    "良好（进入下一间隔，新词 1 天）、简单（跳一级，新词 5 天）。" +
                    "每天先复习到期的，再学新词。切到别的页签再回来接着刚才的进度继续，" +
                    "同一天重开也是同一顺序，不会重抽。进度保存在本机 Room。",
            style = MaterialTheme.typography.bodySmall,
            color = DelernenColors.Text3
        )

        Spacer(Modifier.height(12.dp))
        if (sourceDefs.isEmpty()) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                color = DelernenColors.Accent2,
                trackColor = DelernenColors.Chip
            )
        }
        sourceDefs.forEach { def ->
            SourceRow(
                name = def.name,
                count = def.count,
                checked = def.id in selected,
                onToggle = { vm.toggleSource(def.id) }
            )
        }

        Spacer(Modifier.height(8.dp))
        NewPerDayField(selected = newPerDay, onSelect = vm::setNewPerDay)
        Spacer(Modifier.height(8.dp))
        StringDropdown(
            label = "出题顺序",
            options = listOf("mix", "split", "list"),
            labels = mapOf(
                "mix" to "全部乱序（复习和新词混在一起）",
                "split" to "先复习、再新词（各自乱序）",
                "list" to "按词表顺序"
            ),
            selected = order,
            onSelect = vm::setOrder
        )

        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard(stats.total, "总数", DelernenColors.Accent2, Modifier.weight(1f))
            StatCard(stats.due, "待复习", DelernenColors.Orange, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard(stats.learnedToday, "今日已学", DelernenColors.Accent2, Modifier.weight(1f))
            StatCard(stats.mastered, "已掌握", DelernenColors.Green, Modifier.weight(1f))
        }

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { vm.startSession() },
            enabled = selected.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = DelernenColors.Accent)
        ) {
            Text(if (stats.due > 0) "开始复习（${stats.due} 个到期）" else "开始背单词")
        }

        if (tts.ready && tts.needsVoiceData) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { tts.installVoiceData(context) }) {
                Text("🔈 未安装德语语音数据，朗读不可用 —— 点此安装", color = DelernenColors.Orange)
            }
        }

        if (!notice.isNullOrEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(notice!!, style = MaterialTheme.typography.bodySmall, color = DelernenColors.Orange)
        }

        Spacer(Modifier.height(16.dp))
        Text(
            "💡 四档自评：重来 = 完全想不起来，1 分钟后本轮重现；困难 = 犹豫/猜对，10 分钟后再来；" +
                    "良好 = 答对了，进下一间隔；简单 = 非常熟，跳一级。诚实打分效果最好。",
            style = MaterialTheme.typography.bodySmall,
            color = DelernenColors.Text3
        )

    }
}

/** 每天新词：快选 + 手动输入（1–500，与网页端口径一致）。 */
@Composable
private fun NewPerDayField(selected: Int, onSelect: (Int) -> Unit) {
    var text by remember { mutableStateOf(selected.toString()) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(selected) { if (!focused) text = selected.toString() }
    val focusManager = LocalFocusManager.current
    fun commit() {
        val v = text.trim().toIntOrNull()
        if (v == null) {
            text = selected.toString()
        } else {
            val c = v.coerceIn(1, 500)
            text = c.toString()
            if (c != selected) onSelect(c)
        }
    }
    Column {
        Text(
            "每天新词",
            style = MaterialTheme.typography.labelMedium,
            color = DelernenColors.Text3
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            listOf(10, 20, 30, 50).forEach { v ->
                FilterChip(
                    selected = selected == v,
                    onClick = { onSelect(v) },
                    label = { Text("$v") }
                )
                Spacer(Modifier.width(6.dp))
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.filter { ch -> ch.isDigit() }.take(3) },
                singleLine = true,
                suffix = { Text("个", color = DelernenColors.Text3) },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { commit(); focusManager.clearFocus() }),
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { st ->
                        if (focused && !st.isFocused) commit()
                        focused = st.isFocused
                    },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = DelernenColors.Accent,
                    unfocusedBorderColor = DelernenColors.Border,
                    focusedTextColor = DelernenColors.Text,
                    unfocusedTextColor = DelernenColors.Text
                )
            )
        }
        Text(
            "可直接输入 1–500 的任意数字，输入完点其他地方即生效。",
            style = MaterialTheme.typography.labelSmall,
            color = DelernenColors.Text3
        )
    }
}

@Composable
private fun SourceRow(name: String, count: Int, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = { onToggle() },
            colors = CheckboxDefaults.colors(
                checkedColor = DelernenColors.Accent2,
                uncheckedColor = DelernenColors.Border
            )
        )
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, color = DelernenColors.Text)
            Text(
                "艾宾浩斯间隔重复 · 进度本机保存",
                style = MaterialTheme.typography.labelSmall,
                color = DelernenColors.Text3
            )
        }
        Text(
            "$count 词",
            style = MaterialTheme.typography.labelMedium,
            color = DelernenColors.Accent2,
            fontWeight = FontWeight.Bold
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IntDropdown(
    label: String,
    options: List<Int>,
    selected: Int,
    onSelect: (Int) -> Unit,
    format: (Int) -> String
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
        OutlinedTextField(
            value = format(selected),
            onValueChange = {},
            readOnly = true,
            label = { Text(label, color = DelernenColors.Text3) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor().fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = DelernenColors.Accent,
                unfocusedBorderColor = DelernenColors.Border,
                focusedTextColor = DelernenColors.Text,
                unfocusedTextColor = DelernenColors.Text
            )
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { v ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(format(v)) },
                    onClick = {
                        onSelect(v)
                        expanded = false
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StringDropdown(
    label: String,
    options: List<String>,
    labels: Map<String, String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
        OutlinedTextField(
            value = labels[selected] ?: selected,
            onValueChange = {},
            readOnly = true,
            label = { Text(label, color = DelernenColors.Text3) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor().fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = DelernenColors.Accent,
                unfocusedBorderColor = DelernenColors.Border,
                focusedTextColor = DelernenColors.Text,
                unfocusedTextColor = DelernenColors.Text
            )
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { v ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(labels[v] ?: v) },
                    onClick = {
                        onSelect(v)
                        expanded = false
                    }
                )
            }
        }
    }
}

// ---------------------------------------------------------------- 学习视图

@Composable
private fun StudyView(vm: MemorizeViewModel) {
    val queue by vm.queue.collectAsStateWithLifecycle()
    val index by vm.index.collectAsStateWithLifecycle()
    val flipped by vm.flipped.collectAsStateWithLifecycle()
    val canUndo by vm.canUndo.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val box by vm.currentBox.collectAsStateWithLifecycle()
    val card = vm.current
    val options = remember(box) { SrsRules.gradeOptions(box) }

    // 整片区域点按即显示释义（Anki 式）；卡片内发音按钮、打分按钮、底部按钮
    // 各自消费点击，不会触发显示；显示后整片点按失效，只剩打分。
    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp)
            .clickable(
                enabled = !flipped,
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) { vm.reveal() }
    ) {
        val progress = if (queue.isEmpty()) 0f else index.toFloat() / queue.size
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth(),
            color = DelernenColors.Accent2,
            trackColor = DelernenColors.Chip
        )
        Text(
            "${minOf(index + 1, queue.size)} / ${queue.size}",
            style = MaterialTheme.typography.labelSmall,
            color = DelernenColors.Text3,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 6.dp)
        )

        if (card != null) {
            StudyCard(card, flipped, onReveal = vm::reveal)
        }

        if (flipped) {
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                options.forEach { opt ->
                    GradeButton(
                        opt.interval, opt.label, gradeTint(opt.grade),
                        enabled = !busy, onClick = { vm.grade(opt.grade) }
                    )
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = { vm.undo() }, enabled = canUndo && !busy) {
                Text("↩ 撤销上次打分", color = DelernenColors.Text3)
            }
            TextButton(onClick = { vm.quitSession() }) {
                Text("结束本次", color = DelernenColors.Text3)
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
private fun ColumnScope.StudyCard(card: SrsCard, flipped: Boolean, onReveal: () -> Unit) {
    // 卡片占满中间整块区域（fill=true）：之前卡片只按内容取高、又被 Spacer 分走一半
    // 空间，动词的过去式+释义超出卡高被裁在卡片里，看着像没释义。现在卡片有多高
    // 内容就有多高，仍放不下时卡内可滚。未显示释义时整卡可点，不能只靠外层 Column
    // 的 clickable 透过卡片内容接收点击；发音按钮作为内层按钮仍单独响应。
    CardSurface(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .heightIn(min = 280.dp),
        onClick = if (flipped) null else onReveal
    ) {
        // 德语原文固定在顶部，两种状态位置、字号完全一致；释义只在下方补充出现。
        // 下半区（发音按钮 / 提示 / 释义 / 助记）占满剩余高度：内容不足时垂直居中，
        // 超长时整区可滚，右侧有滚动条；换卡时回到顶部。1.5.39 的 weight + verticalScroll
        // + Arrangement.Center 在内容超长时滚不动，助记和词性被裁在卡底，改用
        // BoxWithConstraints 量出可用高度、滚动列 min 高取满：短内容居中、长内容可滚。
        Column(
            Modifier.fillMaxSize().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                DeText.annotatedDe(card.de),
                style = DeTextStyles.headwordLarge,
                color = DelernenColors.Text,
                textAlign = TextAlign.Center
            )
            if (card.tip.isNotBlank()) {
                Text(
                    card.tip,
                    style = MaterialTheme.typography.bodySmall,
                    color = DelernenColors.Orange,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
        val scrollState = rememberScrollState()
        LaunchedEffect(card) { scrollState.scrollTo(0) }
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .padding(top = 16.dp)
        ) {
            val viewportH = maxHeight
            Column(
                Modifier
                    .verticalScroll(scrollState)
                    .heightIn(min = viewportH),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
            TtsIconButton(DeText.sayText(card.de))
            if (!flipped) {
                Text(
                    "点击任意位置显示释义",
                    style = MaterialTheme.typography.labelSmall,
                    color = DelernenColors.Text3,
                    modifier = Modifier.padding(top = 12.dp)
                )
            } else {
                if (card.past.isNotEmpty() || card.pp.isNotEmpty()) {
                    Text(
                        "${card.past} · ${card.pp}",
                        style = MaterialTheme.typography.titleSmall,
                        color = DelernenColors.Accent2,
                        modifier = Modifier.padding(top = 14.dp)
                    )
                }
                if (card.en.isNotBlank()) {
                    Text(
                        card.en,
                        style = MaterialTheme.typography.titleMedium,
                        color = DelernenColors.Green,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
                if (card.zh.isNotBlank()) {
                    Text(
                        card.zh,
                        style = DeTextStyles.glossLarge,
                        color = DelernenColors.Text2,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                // 背单词卡默认全文显示助记（不截三行）：卡片本身可滚，点一下仍可收起。
                MnemonicBlock(
                    DataRepo.mnemonicFor(card.de),
                    Modifier.padding(top = 12.dp),
                    initiallyExpanded = true
                )
                if (posLabel(card.pos).isNotBlank()) {
                    Box(Modifier.padding(top = 10.dp)) {
                        PosChip(posLabel(card.pos))
                    }
                }
            }
            }
            // 右侧细滚动条：内容超长时才出现，提示下半区可以上下滑。
            if (scrollState.maxValue > 0) {
                val density = LocalDensity.current
                val trackHpx = with(density) { viewportH.toPx() }
                val thumbHpx = (trackHpx * trackHpx / (trackHpx + scrollState.maxValue))
                    .coerceAtLeast(with(density) { 24.dp.toPx() })
                val thumbOffsetPx = scrollState.value.toFloat() / scrollState.maxValue *
                    (trackHpx - thumbHpx)
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = with(density) { thumbOffsetPx.toDp() })
                        .width(4.dp)
                        .height(with(density) { thumbHpx.toDp() })
                        .background(
                            DelernenColors.Text3.copy(alpha = 0.4f),
                            RoundedCornerShape(2.dp)
                        )
                )
            }
        }
        }
    }
}

@Composable
private fun RowScope.GradeButton(interval: String, label: String, tint: Color, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, tint),
        color = tint.copy(alpha = 0.15f),
        modifier = Modifier.weight(1f).height(60.dp)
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

// ---------------------------------------------------------------- 完成视图

@Composable
private fun DoneView(vm: MemorizeViewModel) {
    val summary by vm.summary.collectAsStateWithLifecycle()
    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("🎉", fontSize = 48.sp)
        Text(
            "本轮完成！",
            style = MaterialTheme.typography.headlineSmall,
            color = DelernenColors.Text
        )
        Spacer(Modifier.height(16.dp))
        SummaryRow("本轮完成", summary.done)
        SummaryRow("其中复习", summary.dueReviewed)
        SummaryRow("其中新学", summary.freshLearned)
        SummaryRow("重来", summary.forgot)
        SummaryRow("未来24小时到期", summary.dueTomorrow)
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = { vm.backToSetup() },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = DelernenColors.Accent)
        ) {
            Text("返回")
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: Int) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = DelernenColors.Text3)
        Text("$value", style = MaterialTheme.typography.titleMedium, color = DelernenColors.Text)
    }
}

private fun posLabel(pos: String): String = when (pos) {
    "noun" -> "名词"
    "verb" -> "动词"
    "adj" -> "形容词"
    "adv" -> "副词"
    "" -> ""
    else -> pos
}
