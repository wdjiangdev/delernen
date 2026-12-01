package com.wdjiangdev.delernen.util

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * DW 官方 VTT 字幕预处理 + 解析，供 App 自绘字幕叠加层使用。
 *
 * 为什么不用 ExoPlayer 字幕轨：DW 的字幕带 STYLE 块、<c.S1> 类标签和 region: 等网页
 * 播放器专用设置，media3 的 WebVTT 解析器吃不下（2026-11-30 真机实测：直挂原始 VTT
 * 会把整个播放拖垮报错）；清洗后成本地文件再挂轨，2026-12-01 真机（1.5.26）仍不显示
 * ——外挂轨的解析/选择环节在本机上不可控。改为把清洗后的字幕解析成 cues，由界面层
 * 按播放进度自绘到视频底部，行为完全确定。
 *
 * 清洗只保留 WEBVTT 头 + 序号 + 起止时间 + 纯文本；清洗结果按 URL 哈希缓存到
 * cacheDir/subs/，同一集只下载一次。
 */
object Subtitles {

    data class Cue(val startMs: Long, val endMs: Long, val text: String)

    /** 下载（或读缓存）→ 清洗 → 解析成 cues；任何一步失败返回 null。 */
    fun loadCues(context: Context, url: String): List<Cue>? {
        return try {
            val dir = File(context.cacheDir, "subs").apply { mkdirs() }
            val name = MessageDigest.getInstance("SHA-1")
                .digest(url.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) } + ".vtt"
            val file = File(dir, name)
            if (!file.isFile || file.length() == 0L) {
                val raw = download(url) ?: return null
                val cleaned = clean(raw)
                if (!cleaned.contains("-->")) return null
                file.writeText(cleaned, Charsets.UTF_8)
            }
            val cues = parse(file.readText(Charsets.UTF_8))
            cues.ifEmpty { null }
        } catch (e: Exception) {
            null
        }
    }

    private fun download(url: String): String? {
        val conn = URL(url).openConnection() as HttpURLConnection
        return try {
            conn.connectTimeout = 10000
            conn.readTimeout = 15000
            conn.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126 Mobile Safari/537.36"
            )
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    /** 只保留标准 cue：去掉 STYLE/REGION/NOTE 块、时间轴上的 region/align 等设置、文本里的 HTML 标签。 */
    fun clean(raw: String): String {
        val text = raw.replace("\r\n", "\n").replace('\r', '\n')
        val kept = mutableListOf<String>()
        var skipping = false
        for (line in text.split("\n")) {
            val t = line.trim()
            if (t.startsWith("STYLE") || t.startsWith("REGION") || t.startsWith("NOTE")) {
                skipping = true
                continue
            }
            if (skipping) {
                if (t.isEmpty()) skipping = false
                continue
            }
            kept.add(line)
        }
        val out = StringBuilder("WEBVTT\n\n")
        var i = 0
        val tsRe = Regex("""^(\d{1,2}:\d{2}:\d{2}\.\d{3})\s+-->\s+(\d{1,2}:\d{2}:\d{2}\.\d{3}).*$""")
        while (i < kept.size) {
            val m = tsRe.find(kept[i].trim())
            if (m == null) {
                i++
                continue
            }
            out.append(i).append('\n')
            out.append(m.groupValues[1]).append(" --> ").append(m.groupValues[2]).append('\n')
            i++
            while (i < kept.size && kept[i].isNotBlank()) {
                out.append(kept[i].replace(Regex("<[^>]+>"), "").trim()).append('\n')
                i++
            }
            out.append('\n')
        }
        return out.toString()
    }

    private val tsFull = Regex("""^(\d+):(\d{2}):(\d{2})\.(\d{3})$""")
    private val tsShort = Regex("""^(\d+):(\d{2})\.(\d{3})$""")

    private fun toMs(ts: String): Long? {
        tsFull.matchEntire(ts.trim())?.let {
            val (h, m, s, ms) = it.destructured
            return ((h.toLong() * 60 + m.toLong()) * 60 + s.toLong()) * 1000 + ms.toLong()
        }
        tsShort.matchEntire(ts.trim())?.let {
            val (m, s, ms) = it.destructured
            return (m.toLong() * 60 + s.toLong()) * 1000 + ms.toLong()
        }
        return null
    }

    /** 解析清洗后的 VTT 文本为 cues（块间空行分隔，时间轴行含 -->）。 */
    fun parse(cleaned: String): List<Cue> {
        val cues = mutableListOf<Cue>()
        for (block in cleaned.replace("\r\n", "\n").split(Regex("""\n\s*\n"""))) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val ti = lines.indexOfFirst { it.contains("-->") }
            if (ti < 0) continue
            val parts = lines[ti].split("-->").map { it.trim() }
            if (parts.size < 2) continue
            val start = toMs(parts[0]) ?: continue
            val end = toMs(parts[1].split(" ").first()) ?: continue
            val text = lines.drop(ti + 1).joinToString("\n").trim()
            if (text.isNotEmpty()) cues.add(Cue(start, end, text))
        }
        return cues
    }
}
