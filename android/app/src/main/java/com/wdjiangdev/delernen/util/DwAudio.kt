package com.wdjiangdev.delernen.util

import android.content.Context
import android.media.MediaPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * DW 原版单词录音（与网站同一批 Akamai mp3、同一张映射表 dw_audio.json）：
 * 点读时先查本地缓存（cacheDir/dw-audio），没有就联网下载、存缓存再播，
 * 之后再点同一个词直接播本地文件、不走网络；下载失败回退系统 TTS。
 * DW 只录了单词和少数固定短语，句型/对话整句查不到映射，自动走 TTS——与网站行为一致。
 */
object DwAudio {
    private const val BASE =
        "https://radiodownloaddw-a.akamaihd.net/Events/dwelle/deutschkurse/nicosweg/wortschatz/"

    /** 一键缓存进度（账号页展示）。generation 每次开始/结束 +1，供界面刷新缓存统计。 */
    data class PrecacheState(
        val running: Boolean = false,
        val done: Int = 0,
        val total: Int = 0,
        val downloaded: Int = 0,
        val failed: Int = 0,
        val generation: Int = 0
    )

    private val _precacheState = MutableStateFlow(PrecacheState())
    val precacheState: StateFlow<PrecacheState> = _precacheState.asStateFlow()
    private val precacheCancel = AtomicBoolean(false)
    private var precacheThread: Thread? = null

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var map: Map<String, String>? = null

    private val executor = Executors.newSingleThreadExecutor()
    private var player: MediaPlayer? = null

    fun init(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
            executor.execute { audioMap() } // 后台预解析映射表，点读时不卡顿
        }
    }

    private fun audioMap(): Map<String, String> {
        map?.let { return it }
        synchronized(this) {
            map?.let { return it }
            val ctx = appContext ?: return emptyMap()
            val m = HashMap<String, String>()
            try {
                val text = ctx.assets.open("data/dw_audio.json")
                    .bufferedReader().use { it.readText() }
                val obj = JSONObject(text)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    m[k] = obj.getString(k)
                }
            } catch (_: Exception) {
                // 资产缺失/损坏：当作无录音，全部回退 TTS
            }
            map = m
            return m
        }
    }

    /** 与网站 dwKey 完全一致的归一化键（三处必须同步改）。 */
    fun dwKey(t: String): String {
        var s = t.split(',')[0].split(" / ")[0]
        s = s.replace(Regex("\\s*\\([^)]*\\)"), "").replace("|", "")
        s = s.replace(Regex("[.!?;:]"), "").trim().lowercase(Locale.ROOT)
        s = s.replace(Regex("^(der/die|der/das|der|die|das|den|dem|ein|eine)\\s+"), "")
        return s.trim()
    }

    fun hasAudio(text: String): Boolean = audioMap()[dwKey(text)] != null

    /** 原声文件总数（映射表去重后）。 */
    fun totalAudioCount(): Int = audioMap().values.toSet().size

    /** （总数，已缓存条数，占用字节）。只认映射表里的正式文件，.tmp 不计。 */
    fun cacheStats(): Triple<Int, Int, Long> {
        val names = audioMap().values.toSet()
        val ctx = appContext ?: return Triple(names.size, 0, 0L)
        val dir = File(ctx.cacheDir, "dw-audio")
        var cached = 0
        var bytes = 0L
        if (dir.isDirectory) {
            for (f in dir.listFiles().orEmpty()) {
                if (f.isFile && !f.name.endsWith(".tmp") && f.name in names && f.length() > 0) {
                    cached++
                    bytes += f.length()
                }
            }
        }
        return Triple(names.size, cached, bytes)
    }

    /**
     * 一键缓存：把映射表里全部原声文件下载到本地（已缓存的跳过），串行单线程、
     * 与点读共用同一份缓存。进行中再次调用直接忽略；取消后保留已下载部分，下次继续补。
     */
    fun startPrecache() {
        synchronized(this) {
            if (_precacheState.value.running) return
            val ctx = appContext ?: return
            val files = audioMap().values.toSet()
            precacheCancel.set(false)
            _precacheState.value = PrecacheState(
                running = true, total = files.size,
                generation = _precacheState.value.generation + 1
            )
            precacheThread = Thread {
                val dir = File(ctx.cacheDir, "dw-audio").apply { mkdirs() }
                var done = 0
                var downloaded = 0
                var failed = 0
                for (file in files) {
                    if (precacheCancel.get()) break
                    val local = File(dir, file)
                    if (!local.exists() || local.length() == 0L) {
                        if (fetchFile(file, dir, "$file.pc.tmp")) downloaded++ else failed++
                    }
                    done++
                    val gen = _precacheState.value.generation
                    _precacheState.value = PrecacheState(
                        running = true, done = done, total = files.size,
                        downloaded = downloaded, failed = failed, generation = gen
                    )
                }
                _precacheState.value = PrecacheState(
                    running = false, done = done, total = files.size,
                    downloaded = downloaded, failed = failed,
                    generation = _precacheState.value.generation + 1
                )
            }.also { it.start() }
        }
    }

    fun cancelPrecache() {
        precacheCancel.set(true)
    }

    /** 下载单个录音文件到缓存目录（先写 tmp、再原子改名）；成功返回 true。 */
    private fun fetchFile(file: String, dir: File, tmpName: String): Boolean {
        val local = File(dir, file)
        if (local.exists() && local.length() > 0) return true
        return try {
            val tmp = File(dir, tmpName)
            val conn = URL(BASE + file).openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.instanceFollowRedirects = true
            conn.inputStream.use { input ->
                tmp.outputStream().use { input.copyTo(it) }
            }
            if (!tmp.renameTo(local)) {
                tmp.delete()
                false
            } else {
                local.exists() && local.length() > 0
            }
        } catch (_: Exception) {
            false
        }
    }

    /** 点读入口：DW 录音优先（缓存 → 下载），其余情况 TTS。 */
    fun speak(text: String, tts: TtsHelper) {
        val file = audioMap()[dwKey(text)]
        val ctx = appContext
        if (file == null || ctx == null) {
            stop()
            tts.speak(text)
            return
        }
        tts.stop()
        executor.execute {
            val dir = File(ctx.cacheDir, "dw-audio").apply { mkdirs() }
            if (fetchFile(file, dir, "$file.tmp")) {
                play(File(dir, file))
            } else {
                tts.speak(text)
            }
        }
    }

    fun stop() {
        executor.execute { releasePlayer() }
    }

    private fun play(file: File) {
        releasePlayer()
        try {
            val mp = MediaPlayer()
            mp.setDataSource(file.absolutePath)
            mp.setOnCompletionListener { done ->
                done.release()
                if (player === done) player = null
            }
            mp.setOnErrorListener { bad, _, _ ->
                bad.release()
                if (player === bad) player = null
                true
            }
            mp.prepare()
            player = mp
            mp.start()
        } catch (_: Exception) {
            releasePlayer()
        }
    }

    private fun releasePlayer() {
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
    }
}
