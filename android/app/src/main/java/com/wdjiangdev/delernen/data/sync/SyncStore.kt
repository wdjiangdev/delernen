package com.wdjiangdev.delernen.data.sync

import android.content.Context

/** 账号同步的本地状态：登录令牌、srs 时间戳、上次同步时间。 */
object SyncStore {
    private const val FILE = "delernen_sync"

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun token(ctx: Context): String? = prefs(ctx).getString("token", null)?.ifBlank { null }

    fun username(ctx: Context): String = prefs(ctx).getString("username", "") ?: ""

    fun saveLogin(ctx: Context, token: String, username: String) {
        prefs(ctx).edit().putString("token", token).putString("username", username).apply()
    }

    fun clearLogin(ctx: Context) {
        prefs(ctx).edit().remove("token").remove("username").apply()
    }

    fun srsTs(ctx: Context): Long = prefs(ctx).getLong("srsTs", 0L)

    fun setSrsTs(ctx: Context, ts: Long) {
        prefs(ctx).edit().putLong("srsTs", ts).apply()
    }

    fun lastSync(ctx: Context): Long = prefs(ctx).getLong("lastSync", 0L)

    fun setLastSync(ctx: Context, ts: Long) {
        prefs(ctx).edit().putLong("lastSync", ts).apply()
    }
}
