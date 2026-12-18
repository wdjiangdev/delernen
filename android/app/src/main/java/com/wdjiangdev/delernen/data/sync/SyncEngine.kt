package com.wdjiangdev.delernen.data.sync

import android.content.Context
import com.wdjiangdev.delernen.data.DataRepo
import com.wdjiangdev.delernen.data.WegProgress
import com.wdjiangdev.delernen.data.db.SrsWord
import com.wdjiangdev.delernen.data.srs.SrsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate

/**
 * 账号同步引擎：与网页端同一套合并规则。
 * srs.words 逐词合并（box 大者胜、同 box 取 next 大者），顶层设置取 srsTs 新的一侧；
 * lessons（课页看完标记、每课单词速记进度 nicosweg-<课>-srs）逐键取 ts 新者。未登录时全部静默跳过。
 */
object SyncEngine {

    data class UiState(
        val loggedIn: Boolean = false,
        val username: String = "",
        val busy: Boolean = false,
        val lastSync: Long = 0L,
        val error: String? = null,
        val info: String? = null
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    @Volatile
    private var appCtx: Context? = null
    private var repo: SrsRepository? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var pushJob: Job? = null

    fun init(context: Context) {
        if (appCtx != null) return
        val ctx = context.applicationContext
        appCtx = ctx
        repo = SrsRepository(ctx)
        WegProgress.onChanged = { schedulePush() }
        refreshState()
        if (SyncStore.token(ctx) != null) syncNow()
    }

    private fun refreshState(error: String? = null, info: String? = null) {
        val ctx = appCtx ?: return
        _state.value = UiState(
            loggedIn = SyncStore.token(ctx) != null,
            username = SyncStore.username(ctx),
            busy = _state.value.busy,
            lastSync = SyncStore.lastSync(ctx),
            error = error,
            info = info
        )
    }

    /** 本机 SRS 数据或设置变更：更新本地 srsTs 并防抖推送。 */
    fun noteLocalSrsChange() {
        val ctx = appCtx ?: return
        if (SyncStore.token(ctx) == null) return
        SyncStore.setSrsTs(ctx, System.currentTimeMillis())
        schedulePush()
    }

    fun schedulePush() {
        val ctx = appCtx ?: return
        if (SyncStore.token(ctx) == null) return
        pushJob?.cancel()
        pushJob = scope.launch {
            delay(1500)
            doSync()
        }
    }

    fun syncNow() {
        scope.launch { doSync() }
    }

    fun login(username: String, password: String) {
        val ctx = appCtx ?: return
        scope.launch {
            setBusy(true)
            try {
                val r = withContext(Dispatchers.IO) { ApiClient.login(username, password) }
                SyncStore.saveLogin(ctx, r.getString("token"), r.optString("username", username))
                refreshState(info = "登录成功，正在同步…")
                doSync()
            } catch (e: Exception) {
                refreshState(error = e.message ?: "登录失败")
            } finally {
                setBusy(false)
            }
        }
    }

    fun register(invite: String, username: String, password: String) {
        val ctx = appCtx ?: return
        scope.launch {
            setBusy(true)
            try {
                withContext(Dispatchers.IO) { ApiClient.register(invite, username, password) }
                val r = withContext(Dispatchers.IO) { ApiClient.login(username, password) }
                SyncStore.saveLogin(ctx, r.getString("token"), r.optString("username", username))
                refreshState(info = "注册成功，正在同步…")
                doSync()
            } catch (e: Exception) {
                refreshState(error = e.message ?: "注册失败")
            } finally {
                setBusy(false)
            }
        }
    }

    fun logout() {
        val ctx = appCtx ?: return
        scope.launch {
            val t = SyncStore.token(ctx)
            if (t != null) withContext(Dispatchers.IO) { ApiClient.logout(t) }
            SyncStore.clearLogin(ctx)
            refreshState(info = "已退出登录，本机进度保留")
        }
    }

    private fun setBusy(b: Boolean) {
        _state.value = _state.value.copy(busy = b)
    }

    // ---------------- 同步主体 ----------------

    private suspend fun doSync() {
        val ctx = appCtx ?: return
        val r = repo ?: return
        val token = SyncStore.token(ctx) ?: return
        mutex.withLock {
            setBusy(true)
            try {
                val remote = withContext(Dispatchers.IO) { ApiClient.getData(token) }
                val merged = mergeAll(ctx, r, remote)
                val resp = withContext(Dispatchers.IO) { ApiClient.putData(token, merged) }
                // 以服务端返回的合并结果再收敛一次本地
                applyRemote(ctx, r, resp)
                SyncStore.setSrsTs(ctx, resp.optLong("srsTs", SyncStore.srsTs(ctx)))
                SyncStore.setLastSync(ctx, System.currentTimeMillis())
                refreshState()
            } catch (e: Exception) {
                refreshState(error = "同步失败：" + (e.message ?: "网络异常"))
            } finally {
                setBusy(false)
            }
        }
    }

    /** 组装本地快照，与远端合并，写回本机，返回要 PUT 的完整负载。 */
    private suspend fun mergeAll(ctx: Context, r: SrsRepository, remote: JSONObject): JSONObject {
        val localSrs = localSrsSnapshot(r)
        val localTs = SyncStore.srsTs(ctx)
        val remoteSrs = remote.optJSONObject("srs") ?: JSONObject()
        val remoteTs = remote.optLong("srsTs", 0L)
        val mergedSrs = mergeSrs(localSrs, localTs, remoteSrs, remoteTs)
        applySrs(r, mergedSrs)

        val remoteLessons = remote.optJSONObject("lessons") ?: JSONObject()
        val mergedLessons = JSONObject()
        for (les in DataRepo.wegLessons) {
            val serverKey = serverLessonKey(les.level, les.num)
            val lTs = WegProgress.doneTs(les.level, les.num)
            val rEntry = remoteLessons.optJSONObject(serverKey)
            val rTs = rEntry?.optLong("ts", 0L) ?: 0L
            if (rEntry != null && rTs > lTs) {
                val done = rEntry.optString("v") == "1"
                WegProgress.setDoneSynced(les.level, les.num, done, rTs)
                mergedLessons.put(serverKey, JSONObject().put("v", if (done) "1" else "0").put("ts", rTs))
            } else {
                val done = WegProgress.isDone(les.level, les.num)
                mergedLessons.put(serverKey, JSONObject().put("v", if (done) "1" else "0").put("ts", lTs))
            }
        }
        // 每课单词速记（nicosweg-<课>-srs）：整段 JSON 字符串按 ts last-write-wins，与网页 sync.js 一致
        for (les in DataRepo.wegLessons) {
            val serverKey = serverLessonSrsKey(les.level, les.num)
            val lTs = WegProgress.lessonSrsTs(les.level, les.num)
            val rEntry = remoteLessons.optJSONObject(serverKey)
            val rTs = rEntry?.optLong("ts", 0L) ?: 0L
            if (rEntry != null && rTs > lTs) {
                WegProgress.setLessonSrsSynced(les.level, les.num, lessonValue(rEntry), rTs)
            } else if (lTs > 0L) {
                mergedLessons.put(
                    serverKey,
                    JSONObject().put("v", WegProgress.lessonSrsJson(les.level, les.num) ?: JSONObject.NULL).put("ts", lTs)
                )
            }
        }
        return JSONObject()
            .put("srs", mergedSrs)
            .put("srsTs", maxOf(localTs, remoteTs))
            .put("lessons", mergedLessons)
    }

    /** PUT 返回后把服务端合并结果应用到本机（srs + lessons）。 */
    private suspend fun applyRemote(ctx: Context, r: SrsRepository, resp: JSONObject) {
        val srs = resp.optJSONObject("srs") ?: return
        applySrs(r, srs)
        val lessons = resp.optJSONObject("lessons") ?: JSONObject()
        for (les in DataRepo.wegLessons) {
            val e = lessons.optJSONObject(serverLessonKey(les.level, les.num)) ?: continue
            val ts = e.optLong("ts", 0L)
            if (ts > WegProgress.doneTs(les.level, les.num)) {
                WegProgress.setDoneSynced(les.level, les.num, e.optString("v") == "1", ts)
            }
        }
        for (les in DataRepo.wegLessons) {
            val e = lessons.optJSONObject(serverLessonSrsKey(les.level, les.num)) ?: continue
            val ts = e.optLong("ts", 0L)
            if (ts > WegProgress.lessonSrsTs(les.level, les.num)) {
                WegProgress.setLessonSrsSynced(les.level, les.num, lessonValue(e), ts)
            }
        }
    }

    private fun serverLessonKey(level: String, num: Int) =
        "nicosweg-$level-${num.toString().padStart(2, '0')}-done"

    private fun serverLessonSrsKey(level: String, num: Int) =
        "nicosweg-$level-${num.toString().padStart(2, '0')}-srs"

    /** lessons 条目的 v：字符串原样返回；null/缺失视为远端已删除。 */
    private fun lessonValue(e: JSONObject): String? =
        if (e.isNull("v")) null else e.optString("v", "").ifEmpty { null }

    private suspend fun localSrsSnapshot(r: SrsRepository): JSONObject {
        val words = JSONObject()
        for (w in r.allWords()) {
            words.put("${w.source}|${w.key}", JSONObject().put("box", w.box).put("next", w.dueAt))
        }
        val srs = JSONObject().put("words", words)
        srs.put("newPerDay", r.newPerDay)
        srs.put("order", r.order)
        srs.put("sel", org.json.JSONArray(r.selectedSources))
        val cnt = r.newCountToday
        srs.put("newCount", cnt)
        srs.put("newDate", LocalDate.now().toString())
        return srs
    }

    private fun mergeSrs(local: JSONObject, localTs: Long, remote: JSONObject, remoteTs: Long): JSONObject {
        val out = JSONObject()
        val lw = local.optJSONObject("words") ?: JSONObject()
        val rw = remote.optJSONObject("words") ?: JSONObject()
        val words = JSONObject()
        val keys = HashSet<String>()
        lw.keys().forEach { keys.add(it) }
        rw.keys().forEach { keys.add(it) }
        for (k in keys) {
            val a = lw.optJSONObject(k)
            val b = rw.optJSONObject(k)
            val win = when {
                a == null -> b
                b == null -> a
                b.getInt("box") > a.getInt("box") -> b
                b.getInt("box") < a.getInt("box") -> a
                b.optLong("next", 0L) > a.optLong("next", 0L) -> b
                else -> a
            }
            words.put(k, win)
        }
        out.put("words", words)
        val winner = if (remoteTs > localTs) remote else local
        for (f in listOf("newPerDay", "order", "sel", "newCount", "newDate")) {
            if (winner.has(f)) out.put(f, winner.get(f))
        }
        return out
    }

    private suspend fun applySrs(r: SrsRepository, srs: JSONObject) {
        val words = srs.optJSONObject("words") ?: JSONObject()
        val now = System.currentTimeMillis()
        val existing = r.allWords().associateBy { "${it.source}|${it.key}" }
        words.keys().forEach { fullKey ->
            val e = words.getJSONObject(fullKey)
            val src = fullKey.substringBefore('|')
            val cardKey = fullKey.substringAfter('|', "")
            if (src.isBlank() || cardKey.isBlank()) return@forEach
            val box = e.optInt("box", 0)
            val next = e.optLong("next", 0L)
            val old = existing[fullKey]
            if (old != null && old.box == box && old.dueAt == next) return@forEach
            r.upsert(
                SrsWord(
                    source = src,
                    key = cardKey,
                    box = box,
                    dueAt = next,
                    lastSeen = old?.lastSeen ?: 0L,
                    lastGrade = old?.lastGrade ?: 0,
                    createdAt = old?.createdAt ?: now
                )
            )
        }
        if (srs.has("newPerDay")) r.newPerDay = srs.optInt("newPerDay", r.newPerDay).coerceIn(1, 500)
        if (srs.has("order")) r.order = srs.optString("order", r.order)
        if (srs.has("sel")) {
            val arr = srs.optJSONArray("sel")
            if (arr != null) {
                r.selectedSources = (0 until arr.length()).map { arr.optString(it) }
            }
        }
        if (srs.has("newCount") && srs.optString("newDate") == LocalDate.now().toString()) {
            r.newCountToday = srs.optInt("newCount", 0)
        }
    }
}
