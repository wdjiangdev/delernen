package com.wdjiangdev.delernen.data

import android.content.Context
import android.content.SharedPreferences

/**
 * 加速课「已学完」标记：SharedPreferences 布尔键 "<level>-<num>"
 * （如 "a1-3"），与网页端 localStorage 的 nicosweg-<level>-<NN>-done 口径一致。
 * 另存每课的变更时间戳（键 + "Ts"）与视频源选择（"videosrc"），供账号同步与双视频源用。
 */
object WegProgress {
    @Volatile
    private var prefs: SharedPreferences? = null

    /** 本地变更回调（账号同步引擎在启动时注册，setDone 后触发防抖推送）。 */
    @Volatile
    var onChanged: (() -> Unit)? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext
                .getSharedPreferences("weg_progress", Context.MODE_PRIVATE)
        }
    }

    private fun key(level: String, num: Int) = "$level-$num"

    fun isDone(level: String, num: Int): Boolean =
        prefs?.getBoolean(key(level, num), false) ?: false

    fun setDone(level: String, num: Int, done: Boolean) {
        prefs?.edit()
            ?.putBoolean(key(level, num), done)
            ?.putLong(key(level, num) + "Ts", System.currentTimeMillis())
            ?.apply()
        onChanged?.invoke()
    }

    /** 同步引擎写回远端较新的值：值与时间戳一起写，不触发 onChanged。 */
    fun setDoneSynced(level: String, num: Int, done: Boolean, ts: Long) {
        prefs?.edit()
            ?.putBoolean(key(level, num), done)
            ?.putLong(key(level, num) + "Ts", ts)
            ?.apply()
    }

    fun doneTs(level: String, num: Int): Long =
        prefs?.getLong(key(level, num) + "Ts", 0L) ?: 0L

    /** 视频源选择："dw"（DW 直连）| "yt"（YouTube），与网页端 nicosweg-videosrc 同口径。 */
    fun videoSrc(): String = prefs?.getString("videosrc", "dw") ?: "dw"

    fun setVideoSrc(v: String) {
        prefs?.edit()?.putString("videosrc", v)?.apply()
    }
}
