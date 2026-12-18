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

    // ---------------- 每课单词速记进度（网页 nicosweg-<课号>-srs 同口径） ----------------
    // 值为网页 localStorage 里同一段 JSON 字符串（{"words":{de:{box,next}}}），整段 last-write-wins 同步；
    // 与背单词主进度（Room）完全分开。另存时间戳（键 + "Ts"）。

    /** 本地或同步写入后自增，速记界面据此重读进度。 */
    val srsVersion = kotlinx.coroutines.flow.MutableStateFlow(0)

    private fun srsKey(level: String, num: Int) = "srs-$level-$num"

    fun lessonSrsJson(level: String, num: Int): String? =
        prefs?.getString(srsKey(level, num), null)

    fun lessonSrsTs(level: String, num: Int): Long =
        prefs?.getLong(srsKey(level, num) + "Ts", 0L) ?: 0L

    fun setLessonSrsJson(level: String, num: Int, json: String) {
        prefs?.edit()
            ?.putString(srsKey(level, num), json)
            ?.putLong(srsKey(level, num) + "Ts", System.currentTimeMillis())
            ?.apply()
        srsVersion.value = srsVersion.value + 1
        onChanged?.invoke()
    }

    /** 同步引擎写回远端较新的值（null = 远端已删除）：值与时间戳一起写，不触发 onChanged。 */
    fun setLessonSrsSynced(level: String, num: Int, json: String?, ts: Long) {
        val e = prefs?.edit() ?: return
        if (json == null) e.remove(srsKey(level, num)) else e.putString(srsKey(level, num), json)
        e.putLong(srsKey(level, num) + "Ts", ts).apply()
        srsVersion.value = srsVersion.value + 1
    }

    /** 速记本轮会话（只存本机、不同步，与网页 -srs-sess 同义）：日期|qIdx|done|词1\u0001词2… */
    fun lessonSrsSession(level: String, num: Int): String? =
        prefs?.getString(srsKey(level, num) + "-sess", null)

    fun setLessonSrsSession(level: String, num: Int, v: String?) {
        val e = prefs?.edit() ?: return
        if (v == null) e.remove(srsKey(level, num) + "-sess") else e.putString(srsKey(level, num) + "-sess", v)
        e.apply()
    }

    /** 视频源选择："dw"（DW 直连）| "yt"（YouTube），与网页端 nicosweg-videosrc 同口径。 */
    fun videoSrc(): String = prefs?.getString("videosrc", "dw") ?: "dw"

    fun setVideoSrc(v: String) {
        prefs?.edit()?.putString("videosrc", v)?.apply()
    }
}
