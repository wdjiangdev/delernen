package com.wdjiangdev.delernen.data

import android.content.Context

/**
 * 主题偏好落盘：mode = "system"（跟随系统）| "dark"（蓝色/深）| "light"（白色/浅）。
 * 新安装默认跟随系统；老版本只存过布尔 light_theme（顶栏切换），存过的照旧沿用（true→light，false→dark）。
 */
object ThemeStore {
    private const val KEY_MODE = "theme_mode"
    private const val KEY_LIGHT_LEGACY = "light_theme"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("app_theme", Context.MODE_PRIVATE)

    fun mode(context: Context): String {
        val p = prefs(context)
        p.getString(KEY_MODE, null)?.let { if (it in MODES) return it }
        if (p.contains(KEY_LIGHT_LEGACY)) return if (p.getBoolean(KEY_LIGHT_LEGACY, false)) "light" else "dark"
        return "system"
    }

    fun setMode(context: Context, mode: String) {
        prefs(context).edit().putString(KEY_MODE, if (mode in MODES) mode else "system").apply()
    }

    private val MODES = setOf("system", "dark", "light")
}
