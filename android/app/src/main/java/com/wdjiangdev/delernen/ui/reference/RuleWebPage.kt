package com.wdjiangdev.delernen.ui.reference

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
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
import kotlin.math.abs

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

/**
 * WebView 进程内常驻：两页各建一次，离开「参考」或切子页签都不销毁，
 * 回来直接挂回原视图——不再重新加载，所以切换不闪，展开状态/搜索词/滚动位置也都保留。
 * 用 MutableContextWrapper 创建：每次挂回时把 base 换成当前 Activity
 * （长按选字等弹窗需要 Activity），Activity 重建后也不泄漏旧的。
 */
private object RuleWebViews {
    private val views = HashMap<String, WebView>()
    private val wrappers = HashMap<String, MutableContextWrapper>()
    /** 两页互链回调：每次组合时更新为当前页签的切换函数。 */
    var onOpenPage: (String) -> Unit = {}
    /** 横向快滑回调（dir = +1 下一页 / -1 上一页）：由「参考」页的 Pager 设置。 */
    val onSwipe = HashMap<String, (Int) -> Unit>()

    @SuppressLint("SetJavaScriptEnabled")
    fun get(ctx: Context, page: String, html: String, light: Boolean, bg: Int): WebView {
        wrappers[page]?.baseContext = ctx
        return views.getOrPut(page) {
            val baseUrl = "file:///android_asset/web/$page.html"
            val wrapper = MutableContextWrapper(ctx).also { wrappers[page] = it }
            WebView(wrapper).apply {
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
                // 这两页上 Pager 不接管手势（上下滑容易被误判成左右滑）；
                // 改由 WebView 自己识别「明显横向」的快滑再切页：横向位移 ≥ 纵向 3 倍、≥ 80dp，
                // 且页面内容本身不能再往那个方向横向滚动。不消费事件，页面滚动/点击照常。
                val density = resources.displayMetrics.density
                val detector = GestureDetector(wrapper, object : GestureDetector.SimpleOnGestureListener() {
                    override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                        val start = e1 ?: return false
                        val dx = e2.x - start.x
                        val dy = e2.y - start.y
                        if (abs(dx) < 80 * density || abs(dx) < 3 * abs(dy) || abs(vx) < 600 * density) return false
                        val dir = if (dx < 0) 1 else -1
                        if (canScrollHorizontally(dir)) return false
                        val cb = onSwipe[page] ?: return false
                        cb(dir)
                        return true
                    }
                })
                setOnTouchListener { _, ev -> detector.onTouchEvent(ev); false }
                setBackgroundColor(bg)
                val themed = html.replace("{{APP_THEME}}", if (light) "light" else "dark")
                loadDataWithBaseURL(baseUrl, themed, "text/html", "utf-8", null)
            }
        }
    }
}

/**
 * [visible] = false 时页面仍挂着（INVISIBLE，不接触摸），只是不显示：
 * 「参考」进来就把两页都建好，切到哪页都是现成的。
 */
@Composable
fun RuleWebPage(
    page: String,
    onOpenPage: (String) -> Unit,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
    onSwipe: ((Int) -> Unit)? = null
) {
    val context = LocalContext.current
    val light = ThemeState.light
    RuleWebViews.onOpenPage = onOpenPage
    if (onSwipe != null) RuleWebViews.onSwipe[page] = onSwipe else RuleWebViews.onSwipe.remove(page)
    val raw by produceState<String?>(null, page) {
        value = withContext(Dispatchers.IO) {
            try { RulePages.html(context, page) } catch (e: Exception) { "" }
        }
    }
    val bg = DelernenColors.Bg.toArgb()
    val html = raw
    if (html == null) {
        if (visible) {
            Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
        return
    }
    val webView = remember(page, context) { RuleWebViews.get(context, page, html, light, bg) }
    // App 内切主题：不重载页面（保留展开状态、搜索词、滚动位置），只改 data-theme
    LaunchedEffect(webView, light) {
        webView.setBackgroundColor(bg)
        webView.evaluateJavascript(
            "window.__appSetTheme&&window.__appSetTheme('${if (light) "light" else "dark"}')",
            null
        )
    }
    AndroidView(
        factory = {
            // 常驻视图可能还挂在上一次的父容器上，先摘下来
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView
        },
        update = { it.visibility = if (visible) View.VISIBLE else View.INVISIBLE },
        modifier = modifier.fillMaxSize()
    )
}
