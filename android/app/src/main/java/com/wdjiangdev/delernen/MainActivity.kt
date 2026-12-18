package com.wdjiangdev.delernen

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.wdjiangdev.delernen.data.DataRepo
import com.wdjiangdev.delernen.data.ThemeStore
import com.wdjiangdev.delernen.data.WegProgress
import com.wdjiangdev.delernen.data.sync.SyncEngine
import com.wdjiangdev.delernen.nav.AppRoot
import com.wdjiangdev.delernen.ui.theme.DelernenTheme
import com.wdjiangdev.delernen.ui.theme.ThemeState
import com.wdjiangdev.delernen.util.DwAudio
import com.wdjiangdev.delernen.util.TtsHelper

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DataRepo.init(applicationContext)
        WegProgress.init(applicationContext)
        // 账号同步：注册 WegProgress 变更回调，已登录时启动同步一次
        SyncEngine.init(applicationContext)
        // 主题偏好在首帧前读入（新装默认跟随系统），避免启动时闪一下另一套配色
        ThemeState.mode = ThemeStore.mode(applicationContext)
        ThemeState.systemDark = (resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        DwAudio.init(applicationContext)
        // TTS 绑定 applicationContext，进程级单例；提前初始化，旋转屏幕不重建
        TtsHelper.get(applicationContext)
        enableEdgeToEdge()
        setContent {
            DelernenTheme {
                // 状态栏/导航栏图标深浅跟 App 主题走（不是跟系统）：白色主题配深色图标，蓝色主题配浅色图标
                val light = ThemeState.light
                androidx.compose.runtime.LaunchedEffect(light) {
                    val t = android.graphics.Color.TRANSPARENT
                    val style = if (light) androidx.activity.SystemBarStyle.light(t, t)
                    else androidx.activity.SystemBarStyle.dark(t)
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                }
                AppRoot()
            }
        }
    }

    override fun onDestroy() {
        // 配置变更（旋转等）也会走 onDestroy：只有真正退出时才释放 TTS，
        // 避免把正在进行的「整页连读」打断、按钮短暂变灰。
        if (isFinishing && !isChangingConfigurations) {
            TtsHelper.release()
        }
        super.onDestroy()
    }
}
