package com.wdjiangdev.delernen.ui.reference

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.wdjiangdev.delernen.ui.theme.DelernenColors
import com.wdjiangdev.delernen.ui.theme.ThemeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 「参考」里的动词/词类变化规律页：网站 nicos/verben、nicos/wortarten 原页
 * （scripts/build_android_data.py 产出 assets/web/ 下的 verben.html、wortarten.html：去掉站点导航、内联 theme.css），
 * 在 WebView 里离线显示——折叠节、目录跳转、全部展开/收起、可搜索表全部原样。
 * 精简词表 nicos_vocab_min.js 读进来内联进页面，不走任何网络/文件子资源。
 * 主题跟随 App：首帧按 {{APP_THEME}} 注入，切换时调页面的 __appSetTheme。
 */
object RulePages {
    const val VERBEN = "verben"
    const val WORTARTEN = "wortarten"

    private val cache = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun asset(ctx: Context, name: String): String =
        ctx.assets.open("web/$name").bufferedReader().use { it.readText() }

    /** 页面 HTML（已内联精简词表，主题占位未替换）。IO 线程调用。 */
    fun html(ctx: Context, page: String): String = cache.getOrPut(page) {
        val vocab = cache.getOrPut("__vocab") { asset(ctx, "nicos_vocab_min.js") }
        asset(ctx, "$page.html").replace(
            "<script src=\"nicos_vocab_min.js\"></script>",
            "<script>\n$vocab\n</script>"
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun RuleWebPage(page: String, onOpenPage: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val light = ThemeState.light
    val raw by produceState<String?>(null, page) {
        value = withContext(Dispatchers.IO) {
            try { RulePages.html(context, page) } catch (e: Exception) { "" }
        }
    }
    val bg = DelernenColors.Bg.toArgb()
    val html = raw
    if (html == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val baseUrl = "file:///android_asset/web/$page.html"
    val webView = remember(page) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.builtInZoomControls = false
            isVerticalScrollBarEnabled = true
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val url = request?.url?.toString() ?: return true
                    // 页内锚点（目录跳转）放行；两页互链交给 App 切换；其余一律拦下，不离开 App
                    if (url.startsWith("$baseUrl#")) return false
                    if (url.startsWith("app://")) {
                        onOpenPage(url.removePrefix("app://").trimEnd('/'))
                    }
                    return true
                }
            }
            setBackgroundColor(bg)
            val themed = html.replace("{{APP_THEME}}", if (light) "light" else "dark")
            loadDataWithBaseURL(baseUrl, themed, "text/html", "utf-8", null)
        }
    }
    // App 内切主题：不重载页面（保留展开状态、搜索词、滚动位置），只改 data-theme
    LaunchedEffect(webView, light) {
        webView.setBackgroundColor(bg)
        webView.evaluateJavascript(
            "window.__appSetTheme&&window.__appSetTheme('${if (light) "light" else "dark"}')",
            null
        )
    }
    DisposableEffect(webView) {
        onDispose { webView.destroy() }
    }
    AndroidView(factory = { webView }, modifier = modifier.fillMaxSize())
}
