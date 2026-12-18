package com.wdjiangdev.delernen.ui.weg

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.wdjiangdev.delernen.data.DataRepo
import com.wdjiangdev.delernen.data.WegLesson
import com.wdjiangdev.delernen.data.WegProgress
import com.wdjiangdev.delernen.ui.components.CardSurface
import com.wdjiangdev.delernen.ui.components.PosChip
import com.wdjiangdev.delernen.ui.components.SectionHeader
import com.wdjiangdev.delernen.ui.components.TtsIconButton
import com.wdjiangdev.delernen.ui.theme.DeTextStyles
import com.wdjiangdev.delernen.ui.theme.DelernenColors
import com.wdjiangdev.delernen.util.DwAudio
import com.wdjiangdev.delernen.util.Subtitles
import com.wdjiangdev.delernen.util.TtsHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * DW课详情（路由 weg/{level}/{num}），与网页端课页同结构：
 * 目标 → 视频（ExoPlayer 播 DW 官方 HLS 直源，App 内播放）→ 核心句型（可朗读/连读）→
 * 对话（可朗读/连读）→ 语法卡（纯文本）→ 核心词（可朗读）→ 自测（点选判分）→
 * 口语任务 → 标记学完（WegProgress 持久化）→ 单词速记（[LessonSrsMini]）。除视频外全部内容离线。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WegLessonScreen(level: String, num: Int, onBack: () -> Unit, onGoMemorize: () -> Unit = {}) {
    val context = LocalContext.current
    val tts = remember { TtsHelper.get(context) }
    DisposableEffect(Unit) {
        onDispose {
            tts.stop()
            DwAudio.stop()
        }
    }

    val lesson by produceState<WegLesson?>(null, level, num) {
        value = withContext(Dispatchers.Default) { DataRepo.wegLesson(level, num) }
    }
    var done by remember(level, num) { mutableStateOf(WegProgress.isDone(level, num)) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(lesson?.let { "第 ${it.num} 课 · ${it.thema}" } ?: "DW课") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        val les = lesson
        if (les == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("未找到这一课", color = DelernenColors.Text3)
            }
        } else {
            Column(
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                Header(les, done)
                CandoSection(les)
                VideoSection(les)
                SpeakListSection(
                    title = "💬 核心句型（${les.phrases.size} 句）",
                    lines = les.phrases,
                    tts = tts
                )
                DialogueSection(les, tts)
                GrammarSection(les)
                WordsSection(les)
                QuizSection(les)
                SpeakingSection(les)
                Button(
                    onClick = {
                        done = !done
                        WegProgress.setDone(les.level, les.num, done)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (done) DelernenColors.AccentDeep else DelernenColors.AccentBg
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(if (done) "✓ 本课已学完（点此取消）" else "标记本课已学完")
                }
                // 单词速记：本课词闪卡 + Anki 四档间隔重复，进度按课同步（网页 srs-mini.js 同款）
                LessonSrsMini(les, onGoMemorize)
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

// ---------------------------------------------------------------- 标题区

@Composable
private fun Header(les: WegLesson, done: Boolean) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(les.zh, style = MaterialTheme.typography.titleLarge, color = DelernenColors.Text)
        Text(
            les.thema,
            style = MaterialTheme.typography.titleMedium,
            color = DelernenColors.Accent2
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PosChip(les.level.uppercase())
            PosChip(les.duration)
            PosChip("视频 ${les.folgen.size} 集")
            if (done) PosChip("已学完")
        }
    }
}

// ---------------------------------------------------------------- 目标

@Composable
private fun CandoSection(les: WegLesson) {
    SectionHeader("🎯 学完这课，你能做到")
    CardSurface(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            les.cando.forEach { c ->
                Text(
                    "• $c",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DelernenColors.Text,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }
        }
    }
}

// ---------------------------------------------------------------- 视频（DW 官方源 · 原生播放器）

/** 自绘字幕条：半透明黑底白字，显示在视频底部控制条上方。 */
@Composable
private fun CueOverlay(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Color.White,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = modifier
            .padding(horizontal = 16.dp)
            .background(Color.Black.copy(alpha = 0.65f), MaterialTheme.shapes.small)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

@Composable
private fun VideoSection(les: WegLesson) {
    SectionHeader("🎬 视频（${les.folgen.size} 集，App 内播放）")
    val context = LocalContext.current
    var current by remember(les.level, les.num) { mutableStateOf(les.folgen.firstOrNull()) }
    var useUt by remember(les.level, les.num) { mutableStateOf(false) }
    var hdQuality by remember(les.level, les.num) { mutableStateOf(true) }
    var fullscreen by remember { mutableStateOf(false) }
    // 播放源两级：0=Akamai MP4 直链（首选），1=hlsvod HLS（MP4 失败时自动回退）；两级都失败才报错
    var stage by remember(les.level, les.num) { mutableStateOf(0) }
    var errorMsg by remember(les.level, les.num) { mutableStateOf<String?>(null) }
    // 视频源：dw = DW 直连（ExoPlayer），yt = YouTube（WebView 嵌入）；选择持久化，与网页端口径一致
    var videoSrc by remember { mutableStateOf(WegProgress.videoSrc()) }
    // DW 直连模式的字幕轨开关（VTT 外挂字幕；字幕版源自带烧录字幕，不受此开关影响）
    var ccOn by remember(les.level, les.num) { mutableStateOf(true) }
    // 字幕加载失败过（只影响字幕叠加层，视频照常播放）
    var subFailed by remember(les.level, les.num) { mutableStateOf(false) }
    // 自绘字幕：清洗后的 cues + 当前应显示的文本（ExoPlayer 外挂轨在本机不可控，改自绘叠加层）
    var cues by remember(les.level, les.num) { mutableStateOf<List<com.wdjiangdev.delernen.util.Subtitles.Cue>>(emptyList()) }
    var cuesFor by remember(les.level, les.num) { mutableStateOf<Int?>(null) }
    var cueText by remember(les.level, les.num) { mutableStateOf("") }

    val player = remember(les.level, les.num) { ExoPlayer.Builder(context).build() }
    DisposableEffect(player) { onDispose { player.release() } }

    fun pickUrl(): String {
        val f = current ?: return ""
        return if (stage == 0) {
            when {
                useUt && f.mp4Ut.isNotBlank() -> f.mp4Ut
                !hdQuality && f.mp4Sd.isNotBlank() -> f.mp4Sd
                f.mp4.isNotBlank() -> f.mp4
                useUt && f.dwUt.isNotBlank() -> f.dwUt
                else -> f.dw
            }
        } else {
            if (useUt && f.dwUt.isNotBlank()) f.dwUt else f.dw
        }
    }

    fun load(posMs: Long) {
        val url = pickUrl()
        if (url.isBlank()) {
            errorMsg = "本集暂时没有可用的视频源"
            return
        }
        errorMsg = null
        player.setMediaItem(MediaItem.fromUri(url))
        player.prepare()
        if (posMs > 0) player.seekTo(posMs)
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                if (stage == 0) {
                    stage = 1
                    load(player.currentPosition)
                } else {
                    errorMsg = "视频加载失败：当前网络访问不到 DW 的视频源（可先看其他内容）"
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(current) {
        stage = 0
        subFailed = false
        load(0L)
    }
    LaunchedEffect(videoSrc) {
        if (videoSrc == "yt") player.pause()
    }
    // 字幕预备：下载 DW 原始 VTT → 清洗 → 解析成 cues（自绘叠加层用，不再挂 ExoPlayer 字幕轨）
    LaunchedEffect(current, ccOn, useUt, videoSrc) {
        val f = current ?: return@LaunchedEffect
        if (videoSrc != "dw" || !ccOn || useUt || f.vtt.isBlank()) {
            cueText = ""
            return@LaunchedEffect
        }
        if (cuesFor == f.n && cues.isNotEmpty()) return@LaunchedEffect
        // 优先用打包在 App 里的字幕（228 集全量，离线可用、不受手机网络对 static.dw.com 的限制）；
        // 本地没有才走网络下载兜底
        val local = DataRepo.subsFor(les.level, f.n)
        if (local.isNotEmpty()) {
            cues = local
            cuesFor = f.n
            subFailed = false
            return@LaunchedEffect
        }
        val loaded = withContext(Dispatchers.IO) { Subtitles.loadCues(context, f.vtt) }
        if (current == f) {
            if (loaded != null) {
                cues = loaded
                cuesFor = f.n
                subFailed = false
            } else {
                subFailed = true
            }
        }
    }
    // 字幕时钟：按播放进度挑当前 cue 显示到视频底部
    LaunchedEffect(player, cues, ccOn, useUt, videoSrc) {
        while (true) {
            cueText = if (videoSrc == "dw" && ccOn && !useUt && cues.isNotEmpty()) {
                val pos = player.currentPosition
                cues.firstOrNull { pos >= it.startMs && pos < it.endMs }?.text ?: ""
            } else {
                ""
            }
            kotlinx.coroutines.delay(200)
        }
    }
    val settingsSeen = remember { mutableStateOf(false) }
    LaunchedEffect(useUt, hdQuality) {
        // 首次组合不重复加载（切集 effect 已处理）；之后切换保留进度、回到 MP4 首选源
        if (settingsSeen.value) {
            stage = 0
            load(player.currentPosition)
        } else {
            settingsSeen.value = true
        }
    }

    val playerView = remember {
        PlayerView(context).apply {
            useController = true
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setFullscreenButtonClickListener { fs -> fullscreen = fs }
        }
    }
    LaunchedEffect(playerView, player) { playerView.player = player }

    // ---- YouTube 源：恢复 1.4 时代已验证的 WebView 实现（00f55cd） ----
    // 要点：WebView 随课常驻；只放行 embed 自身导航（点 YouTube 标志等跳出动作一律拦下，不离开 App）；
    // 不能直 loadUrl(embed)（无合法来源报 Error 153），要加载含 iframe 的页面并以网站域名为 baseURL；
    // HTML 里绝不能出现 % 和 #（loadDataWithBaseURL 明文加载会解析坏 → 黑屏），样式不用百分比、颜色用命名色。
    var ytFsView by remember { mutableStateOf<View?>(null) }
    var ytFsCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    val ytWebView = remember(les.level, les.num) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val u = request?.url?.toString() ?: return false
                    val allowed = u.contains("youtube.com/embed") ||
                        u.contains("youtube-nocookie.com/embed") ||
                        u.startsWith("about:blank")
                    return !allowed
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                    ytFsView = view
                    ytFsCallback = callback
                }

                override fun onHideCustomView() {
                    ytFsView = null
                    ytFsCallback = null
                }
            }
        }
    }
    LaunchedEffect(current, videoSrc) {
        if (videoSrc == "yt") {
            val ytId = current?.yt.orEmpty()
            if (ytId.isNotBlank()) {
                val html = "<!DOCTYPE html><html><head>" +
                    "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">" +
                    "<style>html,body{margin:0;padding:0;background:black}" +
                    "iframe{position:absolute;inset:0;border:0}</style>" +
                    "</head><body><iframe src=\"https://www.youtube.com/embed/$ytId" +
                    "?rel=0&playsinline=1\" allow=\"autoplay; encrypted-media; picture-in-picture\" " +
                    "allowfullscreen></iframe></body></html>"
                ytWebView.loadDataWithBaseURL(
                    "https://delernen.6668800.xyz/", html, "text/html", "utf-8", null
                )
            }
        }
    }
    DisposableEffect(ytWebView) {
        onDispose {
            ytWebView.stopLoading()
            ytWebView.loadUrl("about:blank")
            ytWebView.destroy()
        }
    }
    val ytFs = ytFsView
    if (videoSrc == "yt" && ytFs != null) {
        Dialog(
            onDismissRequest = {
                ytFsCallback?.onCustomViewHidden()
                ytFsView = null
                ytFsCallback = null
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            AndroidView(
                factory = { ytFs },
                modifier = Modifier.fillMaxSize().background(Color.Black)
            )
        }
    }

    if (fullscreen && videoSrc == "dw") {
        Dialog(
            onDismissRequest = { fullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                AndroidView(factory = { playerView }, modifier = Modifier.fillMaxSize())
                if (cueText.isNotBlank()) {
                    CueOverlay(cueText, Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp))
                }
            }
        }
    } else {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .aspectRatio(16f / 9f)
                .clip(MaterialTheme.shapes.medium)
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            if (videoSrc == "yt") {
                if (current?.yt.orEmpty().isNotBlank()) {
                    AndroidView(factory = { ytWebView }, modifier = Modifier.fillMaxSize())
                } else {
                    Text("本集没有 YouTube 源", color = Color.White)
                }
            } else if (errorMsg != null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 20.dp)
                ) {
                    Text(
                        errorMsg!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White
                    )
                    Spacer(Modifier.height(10.dp))
                    Row {
                        Button(onClick = { stage = 0; load(0L) }) { Text("重试") }
                    }
                }
            } else {
                AndroidView(factory = { playerView }, modifier = Modifier.fillMaxSize())
                if (videoSrc == "dw" && cueText.isNotBlank()) {
                    CueOverlay(cueText, Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp))
                }
            }
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "视频源",
            style = MaterialTheme.typography.labelMedium,
            color = DelernenColors.Text3
        )
        Spacer(Modifier.width(8.dp))
        FilterChip(
            selected = videoSrc == "dw",
            onClick = { videoSrc = "dw"; WegProgress.setVideoSrc("dw") },
            label = { Text("DW 直连") }
        )
        Spacer(Modifier.width(6.dp))
        FilterChip(
            selected = videoSrc == "yt",
            onClick = { videoSrc = "yt"; WegProgress.setVideoSrc("yt") },
            label = { Text("YouTube") }
        )
        if (videoSrc == "dw" && !useUt) {
            Spacer(Modifier.width(12.dp))
            Text(
                "清晰度",
                style = MaterialTheme.typography.labelMedium,
                color = DelernenColors.Text3
            )
            Spacer(Modifier.width(8.dp))
            FilterChip(
                selected = hdQuality,
                onClick = { hdQuality = true },
                label = { Text("高清") }
            )
            Spacer(Modifier.width(6.dp))
            FilterChip(
                selected = !hdQuality,
                onClick = { hdQuality = false },
                label = { Text("标清") }
            )
        }
        if (videoSrc == "dw" && current?.let { it.mp4Ut.isNotBlank() || it.dwUt.isNotBlank() } == true) {
            Spacer(Modifier.width(12.dp))
            FilterChip(
                selected = useUt,
                onClick = { useUt = !useUt },
                label = { Text("字幕版") }
            )
        }
        if (videoSrc == "dw" && !useUt && current?.vtt?.isNotBlank() == true) {
            Spacer(Modifier.width(12.dp))
            FilterChip(
                selected = ccOn,
                onClick = { ccOn = !ccOn; if (ccOn) subFailed = false },
                label = { Text("字幕") }
            )
        }
    }
    if (subFailed && videoSrc == "dw") {
        Text(
            "本集字幕文件加载失败，先无字幕播放（视频本身正常）。",
            style = MaterialTheme.typography.bodySmall,
            color = DelernenColors.Orange,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp)
        )
    }
    Text(
        "两个视频源可切换：DW 直连在 App 内播放（带德语字幕），YouTube 为网页嵌入；点下面每集切换，其余内容离线可用。",
        style = MaterialTheme.typography.bodySmall,
        color = DelernenColors.Text3,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
    )
    les.folgen.forEach { f ->
        val isCurrent = f == current
        CardSurface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            onClick = { current = f }
        ) {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Folge ${f.n}",
                            style = MaterialTheme.typography.labelMedium,
                            color = DelernenColors.Accent2
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            f.t,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (isCurrent) DelernenColors.Accent2 else DelernenColors.Text
                        )
                    }
                    if (f.d.isNotBlank()) {
                        Text(
                            f.d,
                            style = MaterialTheme.typography.bodySmall,
                            color = DelernenColors.Text2
                        )
                    }
                }
                if (isCurrent) {
                    PosChip("播放中")
                } else {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = "播放这一集",
                        tint = DelernenColors.Accent2
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 可朗读句列（句型/对话共用行样式）

@Composable
private fun SpeakListSection(title: String, lines: List<Pair<String, String>>, tts: TtsHelper) {
    SectionHeader(title)
    ReadAllRow(lines.map { it.first }, tts)
    lines.forEach { (de, zh) ->
        SpeakRow(de, zh) { DwAudio.speak(de, tts) }
    }
}

@Composable
private fun DialogueSection(les: WegLesson, tts: TtsHelper) {
    SectionHeader("🗣 跟读对话")
    ReadAllRow(les.dialogue.map { it.second }, tts)
    les.dialogue.forEach { (who, line) ->
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { DwAudio.speak(line, tts) }
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    who,
                    style = MaterialTheme.typography.labelMedium,
                    color = DelernenColors.Accent2
                )
                Text(line, style = MaterialTheme.typography.bodyLarge, color = DelernenColors.Text)
            }
            TtsIconButton(line)
        }
    }
    if (les.dialogueNote.isNotBlank()) {
        Text(
            les.dialogueNote,
            style = MaterialTheme.typography.bodySmall,
            color = DelernenColors.Text2,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun ReadAllRow(lines: List<String>, tts: TtsHelper) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.End
    ) {
        TextButton(onClick = { tts.speakAll(lines) }, enabled = tts.germanAvailable) {
            Icon(Icons.Default.PlayArrow, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text("整段连读")
        }
        TextButton(onClick = { tts.stop(); DwAudio.stop() }) {
            Icon(Icons.Default.Stop, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text("停止")
        }
    }
}

@Composable
private fun SpeakRow(de: String, zh: String, onSpeak: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onSpeak)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(de, style = MaterialTheme.typography.bodyLarge, color = DelernenColors.Text)
            if (zh.isNotBlank()) {
                Text(zh, style = MaterialTheme.typography.bodySmall, color = DelernenColors.Text2)
            }
        }
        TtsIconButton(de)
    }
}

// ---------------------------------------------------------------- 语法

@Composable
private fun GrammarSection(les: WegLesson) {
    SectionHeader("📐 语法一页讲透")
    les.grammar.forEach { g ->
        CardSurface(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                if (g.title.isNotBlank()) {
                    Text(
                        g.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = DelernenColors.Accent2,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
                Text(
                    g.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = DelernenColors.Text
                )
            }
        }
    }
}

// ---------------------------------------------------------------- 核心词

@Composable
private fun WordsSection(les: WegLesson) {
    SectionHeader("🔤 核心词（${les.words.size} 个）")
    les.words.forEach { w ->
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    com.wdjiangdev.delernen.util.DeText.annotatedDe(w.de),
                    style = DeTextStyles.headword,
                    color = DelernenColors.Text
                )
                if (w.en.isNotBlank()) {
                    Text(
                        w.en,
                        style = DeTextStyles.aux,
                        color = DelernenColors.Text3
                    )
                }
            }
            if (w.zh.isNotBlank()) {
                Text(
                    w.zh,
                    style = DeTextStyles.gloss,
                    color = DelernenColors.Text2,
                    modifier = Modifier.padding(end = 4.dp)
                )
            }
            TtsIconButton(w.de)
        }
    }
}

// ---------------------------------------------------------------- 自测

@Composable
private fun QuizSection(les: WegLesson) {
    SectionHeader("✍️ 自测（${les.quiz.size} 题）")
    val answers = remember(les.level, les.num) { mutableStateMapOf<Int, Int>() }
    val correct = les.quiz.indices.count { answers[it] == les.quiz[it].a }
    val allDone = answers.size == les.quiz.size

    les.quiz.forEachIndexed { qi, q ->
        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Text(
                q.q,
                style = MaterialTheme.typography.bodyMedium,
                color = DelernenColors.Text,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            q.opts.forEachIndexed { oi, opt ->
                val chosen = answers[qi]
                val answered = chosen != null
                val isAnswer = oi == q.a
                val border = when {
                    answered && isAnswer -> DelernenColors.Green
                    answered && chosen == oi -> DelernenColors.Red
                    else -> DelernenColors.Border2
                }
                val fg = when {
                    answered && isAnswer -> DelernenColors.Green
                    answered && chosen == oi -> DelernenColors.Red
                    else -> DelernenColors.Text
                }
                Surface(
                    color = DelernenColors.BgCard,
                    border = BorderStroke(1.dp, border),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clickable(enabled = !answered) { answers[qi] = oi }
                ) {
                    Text(
                        opt + when {
                            answered && isAnswer -> " ✓"
                            answered && chosen == oi -> " ✗"
                            else -> ""
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = fg,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
            }
        }
    }
    if (allDone) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "得分 $correct / ${les.quiz.size}" + if (correct == les.quiz.size) "，全对，过关！" else "，错题回上面几步再看一遍。",
                style = MaterialTheme.typography.bodyMedium,
                color = if (correct == les.quiz.size) DelernenColors.Green else DelernenColors.Orange,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(onClick = { answers.clear() }) { Text("重做") }
        }
    }
}

// ---------------------------------------------------------------- 口语任务

@Composable
private fun SpeakingSection(les: WegLesson) {
    val sp = les.speaking
    if (sp.intro.isBlank() && sp.lines.isEmpty()) return
    SectionHeader("🎙 口语任务（过关标准）")
    CardSurface(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            if (sp.intro.isNotBlank()) {
                Text(sp.intro, style = MaterialTheme.typography.bodyMedium, color = DelernenColors.Text)
            }
            sp.lines.forEach { ln ->
                Text(
                    "• $ln",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DelernenColors.Text,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }
            if (sp.outro.isNotBlank()) {
                Text(
                    sp.outro,
                    style = MaterialTheme.typography.bodySmall,
                    color = DelernenColors.Text2,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
    }
}
