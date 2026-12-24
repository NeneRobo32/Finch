package dev.cao.finch.ui

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import dev.cao.finch.data.CollectionItem
import dev.cao.finch.data.CollectionPlatform
import dev.cao.finch.ui.theme.FinchShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Locale

/** APK 内置查看器入口：file:///android_asset 本地页面，浏览器/WebView 不发起任何网络请求。 */
internal const val VIEWER_LOCAL_ENTRY_URL = "file:///android_asset/collection3d/index.html"

/**
 * 实体收藏的 3D 视图（three.js WebGL 渲染，本地 WebView 承载）：
 *
 * - 页面直接加载 `file:///android_asset/collection3d/index.html`，不经过任何 http(s) 主机或拦截器：
 *   不会出现 DNS 失败导致的「网页无法打开」。允许 WebView 读取 android_asset 里的本地资源
 *   （`allowFileAccess = true`，禁 content://），JS 由 `<script>` 标签加载。
 * - 模型与模板也由 `<script>` 数据文件（base64）在本地读取后解析：不走 fetch(file://)（会被 CORS 拒绝），
 *   也不用 fetch 模型接口；封面仍压缩为 JPEG 后通过 `evaluateJavascript` 传 data URL 给 `Finch3D.show`。
 * - NS1 / NS2：GLB 卡带网格（圆角壳体、模压铭牌、金手指），贴纸为无光照材质保持印刷原色，壳体半哑光。
 * - PS4 / PS5：分层蓝光盒——蓝色塑料外壳、内嵌纸封套、高光塑料膜、开合缝与卡扣；顶栏/书脊用现成模板。
 * - WebGL 画布与 WebView 都不透明（`alpha:false`），底色与平台光晕画在场景里，圆角由 WebView outline 裁切。
 */
@Composable
internal fun CollectionModelViewer(
    item: CollectionItem,
    modifier: Modifier = Modifier,
) {
    val cover by rememberModelCover(item.coverUrl)
    val coverDataUrl by produceState<String?>(initialValue = null, key1 = cover) {
        value = cover?.let { bmp -> withContext(Dispatchers.Default) { bitmapToJpegDataUrl(bmp) } }
    }
    val isCase = item.platform == CollectionPlatform.PS4 || item.platform == CollectionPlatform.PS5
    val bgColor = MaterialTheme.colorScheme.surface
    val tintColor = collectionPlatformColor(item.platform)
    val bgArgb = bgColor.toArgb()
    val bgHex = remember(bgColor) { colorToHex(bgColor) }
    val tintHex = remember(tintColor) { colorToHex(tintColor) }

    var epoch by remember(item.uid) { mutableIntStateOf(0) }
    var jsReady by remember(item.uid, epoch) { mutableStateOf(false) }
    var loadTimedOut by remember(item.uid, epoch) { mutableStateOf(false) }
    var lastSentKey by remember(item.uid, epoch) { mutableStateOf<String?>(null) }
    val webRef = remember(item.uid, epoch) { mutableStateOf<WebView?>(null) }
    val description = "${item.title} 的 3D ${if (isCase) "光盘盒" else "卡带"}模型，单指拖动旋转，双击回正"

    DisposableEffect(item.uid, epoch) {
        onDispose {
            webRef.value?.let { w ->
                runCatching {
                    w.stopLoading()
                    w.loadUrl("about:blank")
                    w.destroy()
                }
            }
            webRef.value = null
        }
    }

    val coverKey = coverDataUrl?.let { "${it.length}:${it.hashCode()}" } ?: "none"
    val sendKey = "${item.platform.name}|${item.title}|$coverKey|$bgHex|$tintHex"
    LaunchedEffect(jsReady, sendKey, epoch) {
        if (!jsReady || sendKey == lastSentKey) return@LaunchedEffect
        val web = webRef.value ?: return@LaunchedEffect
        lastSentKey = sendKey
        val payload = JSONObject()
            .put("platform", item.platform.name)
            .put("title", item.title)
            .put("cover", coverDataUrl ?: JSONObject.NULL)
            .put("bg", bgHex)
            .put("tint", tintHex)
        web.evaluateJavascript("window.Finch3D && window.Finch3D.show($payload);", null)
    }
    LaunchedEffect(epoch, jsReady) {
        if (!jsReady) {
            delay(5000)
            if (!jsReady) loadTimedOut = true
        }
    }
    LaunchedEffect(bgArgb, epoch) {
        webRef.value?.setBackgroundColor(bgArgb)
    }

    Column(modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isCase) 318.dp else 332.dp)
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            key(epoch) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(bgArgb)
                            outlineProvider = object : android.view.ViewOutlineProvider() {
                                override fun getOutline(view: View, outline: android.graphics.Outline) {
                                    outline.setRoundRect(0, 0, view.width, view.height, 24f * ctx.resources.displayMetrics.density)
                                }
                            }
                            clipToOutline = true
                            overScrollMode = View.OVER_SCROLL_NEVER
                            isHorizontalScrollBarEnabled = false
                            isVerticalScrollBarEnabled = false
                            isLongClickable = false
                            setOnLongClickListener { true }
                            val s = settings
                            s.javaScriptEnabled = true
                            s.domStorageEnabled = false
                            // 页面本身就是 file:///android_asset 下的本地 HTML，需要允许读 android_asset 脚本资源
                            s.allowFileAccess = true
                            s.allowContentAccess = false
                            s.builtInZoomControls = false
                            s.displayZoomControls = false
                            s.setSupportZoom(false)
                            s.cacheMode = WebSettings.LOAD_NO_CACHE
                            s.mediaPlaybackRequiresUserGesture = true
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    // 兜底：有些 WebView 不回调 JS 改的标题，直接问一下脚本是否就绪
                                    view?.postDelayed({
                                        view.evaluateJavascript("(window.Finch3D ? 'ready' : '')") { result ->
                                            if (result?.contains("ready") == true) jsReady = true
                                        }
                                    }, 250)
                                }

                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    // 只放行本地页面 / data / javascript 自身导航；其他 http(s) 一律不让跳走
                                    val scheme = request?.url?.scheme
                                    return !(scheme == "file" || scheme == "data" || scheme == "javascript" || scheme == "about")
                                }

                                override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                                    runCatching { view?.destroy() }
                                    if (webRef.value === view) webRef.value = null
                                    if (epoch < 2) epoch += 1
                                    return true
                                }
                            }
                            webChromeClient = object : WebChromeClient() {
                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    if (title == "finch3d-ready") jsReady = true
                                }

                                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                    if (consoleMessage != null) {
                                        Log.d("Finch3D", "${consoleMessage.message()} (${consoleMessage.lineNumber()})")
                                    }
                                    return true
                                }
                            }
                            loadUrl(VIEWER_LOCAL_ENTRY_URL)
                        }.also { webRef.value = it }
                    },
                    update = {},
                )
            }
            if (!jsReady) {
                Text(
                    text = if (loadTimedOut) "3D 预览加载失败，点此重试" else "正在载入 3D 模型…",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(FinchShapes.pill)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f))
                        .then(if (loadTimedOut) Modifier.clickable { if (epoch < 4) epoch += 1 } else Modifier)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
        Text(
            text = if (isCase) "单指拖动转动光盘盒 · 双击回正" else "单指拖动看背面 · 上下拖动可俯仰 · 双击回正",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun colorToHex(color: Color): String = String.format(Locale.US, "#%06X", 0xFFFFFF and color.toArgb())

// ------------------------------------------------------------------ 封面加载

@Composable
private fun rememberModelCover(url: String?): State<Bitmap?> {
    val appContext = LocalContext.current
    return produceState<Bitmap?>(initialValue = null, key1 = url, key2 = appContext) {
        value = if (url.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    val request = ImageRequest.Builder(appContext)
                        .data(url)
                        .allowHardware(false)
                        .size(800)
                        .build()
                    val result = SingletonImageLoader.get(appContext).execute(request)
                    result.image?.toBitmap()
                }.getOrNull()
            }
        }
    }
}

/** 位图 → JPEG data URL（约百 KB 级，eval 脚本远小于 Binder 上限；data URL 图也不会污染 canvas） */
private fun bitmapToJpegDataUrl(bitmap: Bitmap): String? = runCatching {
    val out = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
    "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}.getOrNull()
