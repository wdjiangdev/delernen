package com.wdjiangdev.delernen.ui.account

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.wdjiangdev.delernen.ui.components.SectionHeader
import com.wdjiangdev.delernen.ui.components.ThemeModeSetting
import com.wdjiangdev.delernen.ui.theme.DelernenColors

/**
 * 账号与设置页（路由 account）：从各一级页顶栏右上角的账号图标进入（底栏不再放账号页签）。
 * 内容：账号同步、主题（跟随系统 / 蓝色 / 白色）、原声发音缓存、版本号。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(onBack: () -> Unit = {}) {
    val context = LocalContext.current
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("账号与设置") },
            navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "返回") }
            }
        )
    }) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            AccountSection()
            Spacer(Modifier.height(16.dp))
            SectionHeader("主题")
            ThemeModeSetting()
            Spacer(Modifier.height(16.dp))
            AudioCacheSection()
            Spacer(Modifier.height(16.dp))
            Text(
                "同步内容：背单词进度与设置（每天新词、出题顺序、词表范围、今日新词数）、" +
                    "加速课每课的「学完」标记与每课单词速记进度。与网页版 delernen.6668800.xyz 同一账号、同一套数据，" +
                    "两边改动按时间合并，不会互相覆盖。未登录时所有进度只存本机，不影响使用。",
                style = MaterialTheme.typography.bodySmall,
                color = DelernenColors.Text3
            )
            Spacer(Modifier.height(24.dp))
            val pkgVer = remember {
                try {
                    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
                } catch (e: Exception) {
                    ""
                }
            }
            Text(
                "delernen 版本 $pkgVer",
                style = MaterialTheme.typography.labelSmall,
                color = DelernenColors.Text3,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }
    }
}
