package com.wdjiangdev.delernen.util

import android.content.Context
import android.net.Uri
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * DW 官方 VTT 字幕预处理：下载后清洗成本地文件再交给 ExoPlayer。
 *
 * DW 的字幕带 STYLE 块、<c.S1> 类标签和 region: 等网页播放器专用设置，
 * ExoPlayer(media3) 的 WebVTT 解析器吃不下、会把整个字幕轨判死并上报为播放错误
 * （2026-11-30/12-01 真机实测：挂轨即播不了、去轨即恢复）。清洗只保留
 * WEBVTT 头 + 序号 + 起止时间 + 纯文本，本地 file:// 挂轨，同时免去每次播放的网络变量。
 * 清洗结果按 URL 哈希缓存到 cacheDir/subs/。
 */
object Subtitles {

    fun prepare(context: Context, url: String): Uri? {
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
            Uri.fromFile(file)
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
        val blocks = text.split(Regex("""\n\s*\n"""))
        val out = mutableListOf("WEBVTT")
        val tagRe = Regex("<[^>]+>")
        val tsRe = Regex("""^(\d{2}:\d{2}:\d{2}\.\d{3})\s+-->\s+(\d{2}:\d{2}:\d{2}\.\d{3}).*$""")
        for (block in blocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) continue
            val head = lines[0]
            if (head.startsWith("WEBVTT") || head == "STYLE" || head == "REGION" ||
                head.startsWith("NOTE")
            ) continue
            val tsIdx = lines.indexOfFirst { it.contains("-->") }
            if (tsIdx < 0) continue
            val m = tsRe.matchEntire(lines[tsIdx]) ?: continue
            val cue = StringBuilder()
            if (tsIdx > 0) cue.append(lines[0]).append('\n')
            cue.append(m.groupValues[1]).append(" --> ").append(m.groupValues[2])
            for (i in tsIdx + 1 until lines.size) {
                cue.append('\n').append(lines[i].replace(tagRe, ""))
            }
            out.add(cue.toString())
        }
        return out.joinToString("\n\n") + "\n"
    }
}
