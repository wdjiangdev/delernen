package com.wdjiangdev.delernen.ui.account

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wdjiangdev.delernen.ui.components.CardSurface
import com.wdjiangdev.delernen.ui.theme.DelernenColors
import com.wdjiangdev.delernen.util.DwAudio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** 「原声发音缓存」卡片：一键把 DW 单词原声全部下载到本机（账号页签专用）。 */
@Composable
fun AudioCacheSection() {
    val state by DwAudio.precacheState.collectAsStateWithLifecycle()
    // 缓存统计：进页算一次，开始/结束各刷新一次；进行中不重复扫目录。
    val stats by produceState(Triple(0, 0, 0L), state.generation) {
        value = withContext(Dispatchers.IO) { DwAudio.cacheStats() }
    }
    val (total, cached, bytes) = stats

    CardSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "🔊 原声发音缓存",
                style = MaterialTheme.typography.titleMedium,
                color = DelernenColors.Text
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "把 DW 单词原声一次性下载到本机，之后点读直接播本地、离线也能用；" +
                    "已缓存的不重复下载。文件多，建议在 WiFi 下操作。",
                style = MaterialTheme.typography.bodySmall,
                color = DelernenColors.Text3
            )
            Spacer(Modifier.height(10.dp))
            if (total > 0) {
                Text(
                    "已缓存 $cached / $total 条 · 占用 ${formatSize(bytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = DelernenColors.Text2
                )
            } else {
                Text(
                    "正在统计…",
                    style = MaterialTheme.typography.bodySmall,
                    color = DelernenColors.Text2
                )
            }
            if (state.running) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { if (state.total > 0) state.done.toFloat() / state.total else 0f },
                    modifier = Modifier.fillMaxWidth(),
                    color = DelernenColors.Accent2,
                    trackColor = DelernenColors.Chip
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "正在缓存… ${state.done} / ${state.total}（新下 ${state.downloaded}，失败 ${state.failed}）",
                    style = MaterialTheme.typography.bodySmall,
                    color = DelernenColors.Text2
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { DwAudio.cancelPrecache() }) {
                    Text("取消")
                }
            } else {
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { DwAudio.startPrecache() },
                    colors = ButtonDefaults.buttonColors(containerColor = DelernenColors.Accent)
                ) {
                    Text("一键缓存")
                }
                if (state.total > 0 && state.done >= state.total && state.done > 0) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "已完成：本次新下 ${state.downloaded} 条，失败 ${state.failed} 条",
                        style = MaterialTheme.typography.bodySmall,
                        color = DelernenColors.Text2
                    )
                } else if (state.done in 1 until state.total) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "已停止：进度 ${state.done} / ${state.total}，下次点一键缓存继续补",
                        style = MaterialTheme.typography.bodySmall,
                        color = DelernenColors.Text2
                    )
                }
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
}
