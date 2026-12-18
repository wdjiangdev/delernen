package com.wdjiangdev.delernen.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wdjiangdev.delernen.data.ThemeStore
import com.wdjiangdev.delernen.ui.theme.DelernenColors
import com.wdjiangdev.delernen.ui.theme.ThemeState
import com.wdjiangdev.delernen.util.DwAudio
import com.wdjiangdev.delernen.util.TtsHelper

/** 单选分段切换（Material 3 SegmentedButton）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SegmentedRow(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    SingleChoiceSegmentedButtonRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        options.forEachIndexed { i, opt ->
            SegmentedButton(
                selected = opt == selected,
                onClick = { onSelect(opt) },
                shape = SegmentedButtonDefaults.itemShape(index = i, count = options.size),
                colors = SegmentedButtonDefaults.colors(
                    inactiveContainerColor = DelernenColors.Chip,
                    activeContainerColor = DelernenColors.AccentBg
                )
            ) {
                Text(opt, fontSize = 13.sp)
            }
        }
    }
}

/**
 * 朗读按钮：优先 DW 原版录音（DwAudio：缓存→按需下载→回退 TTS）；
 * 无录音且 TTS 德语不可用时静默禁用（不高亮、不崩溃）。
 */
@Composable
fun TtsIconButton(text: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val tts = remember { TtsHelper.get(context) }
    val enabled = !text.isNullOrBlank() &&
        (tts.germanAvailable || DwAudio.hasAudio(text.orEmpty()))
    IconButton(
        onClick = { DwAudio.speak(text.orEmpty(), tts) },
        enabled = enabled,
        modifier = modifier
    ) {
        Icon(
            Icons.Default.VolumeUp,
            contentDescription = "朗读",
            tint = if (enabled) DelernenColors.Accent2 else DelernenColors.Text3
        )
    }
}

/** 顶栏「账号」入口：AppRoot 提供打开账号页的回调（底栏不再放账号页签）。 */
val LocalOpenAccount = androidx.compose.runtime.staticCompositionLocalOf<() -> Unit> { {} }

/** 账号图标：Material person 轮廓自绘（本工程 material-icons 只有裁剪集，无 Person/AccountCircle）。 */
val AccountIcon: androidx.compose.ui.graphics.vector.ImageVector by lazy {
    androidx.compose.ui.graphics.vector.ImageVector.Builder(
        name = "Account",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = androidx.compose.ui.graphics.SolidColor(Color.Black)) {
            moveTo(12f, 12f)
            curveTo(14.21f, 12f, 16f, 10.21f, 16f, 8f)
            curveTo(16f, 5.79f, 14.21f, 4f, 12f, 4f)
            curveTo(9.79f, 4f, 8f, 5.79f, 8f, 8f)
            curveTo(8f, 10.21f, 9.79f, 12f, 12f, 12f)
            close()
            moveTo(12f, 14f)
            curveTo(9.33f, 14f, 4f, 15.34f, 4f, 18f)
            verticalLineTo(20f)
            horizontalLineTo(20f)
            verticalLineTo(18f)
            curveTo(20f, 15.34f, 14.67f, 14f, 12f, 14f)
            close()
        }
    }.build()
}

/** 各一级页顶栏右侧的账号按钮：打开账号页（登录同步、主题设置、原声缓存、版本号）。 */
@Composable
fun AccountActionButton() {
    val open = LocalOpenAccount.current
    IconButton(onClick = open) {
        Icon(AccountIcon, contentDescription = "账号与设置", tint = DelernenColors.Accent2)
    }
}

/** 主题设置（账号页）：跟随系统 / 蓝色(深) / 白色(浅)，选择落盘。 */
@Composable
fun ThemeModeSetting() {
    val context = LocalContext.current
    val labels = listOf("跟随系统", "蓝色(深)", "白色(浅)")
    val modes = listOf("system", "dark", "light")
    val selected = labels[modes.indexOf(ThemeState.mode).coerceAtLeast(0)]
    SegmentedRow(labels, selected) { label ->
        val m = modes[labels.indexOf(label)]
        ThemeState.mode = m
        ThemeStore.setMode(context, m)
    }
}

/** 小节标题（词表 topic 分组、课程/笔记等级分组等）。 */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = DelernenColors.Accent2,
        modifier = modifier.padding(start = 20.dp, top = 14.dp, bottom = 4.dp)
    )
}

/** 小号统计卡（背单词顶部统计等）。 */
@Composable
fun StatCard(value: Int, label: String, tint: Color = DelernenColors.Accent2, modifier: Modifier = Modifier) {
    Surface(
        color = DelernenColors.BgCard,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "$value",
                style = MaterialTheme.typography.titleMedium,
                color = tint
            )
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = DelernenColors.Text3
            )
        }
    }
}

/** 词性小芯片。 */
@Composable
fun PosChip(text: String) {
    if (text.isBlank()) return
    Surface(
        color = DelernenColors.Chip,
        shape = MaterialTheme.shapes.small
    ) {
        Text(
            text,
            fontSize = 10.sp,
            color = DelernenColors.Text3,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

/** 助记块（德语助手，网站同款）：默认只显示 3 行，点一下展开全文；无内容时不占位。 */
@Composable
fun MnemonicBlock(text: String?, modifier: Modifier = Modifier, initiallyExpanded: Boolean = false) {
    if (text.isNullOrBlank()) return
    var expanded by remember(text) { mutableStateOf(initiallyExpanded) }
    Surface(
        color = DelernenColors.Chip,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
    ) {
        androidx.compose.foundation.layout.Column(Modifier.padding(10.dp)) {
            Text(
                "💡 助记 · 德语助手",
                style = MaterialTheme.typography.labelMedium,
                color = DelernenColors.Accent2
            )
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = DelernenColors.Text2,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

/** 卡片容器（靠与页面底色的明度差区分，不加装饰描边）；传 onClick 时整卡可点，不传时不挂 clickable，避免禁用态 clickable 吞掉父级点击。 */
@Composable
fun CardSurface(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Surface(
        color = DelernenColors.BgCard,
        shape = MaterialTheme.shapes.medium,
        modifier = if (onClick == null) modifier else modifier.clickable(onClick = onClick)
    ) {
        content()
    }
}
