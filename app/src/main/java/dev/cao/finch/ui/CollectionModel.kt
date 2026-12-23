package dev.cao.finch.ui

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

/**
 * 实体收藏的 3D 视图（WebGL2 / three.js 渲染，本地 WebView 承载）：
 *
 * - NS1 / NS2：预构建 GLB 卡带网格与材质（圆角壳体、背面模压铭牌、金手指、倒角），
 *   前面贴纸由封面图实时裁切生成、按印刷面不受灯光影响；NS2 红壳 / NS1 深灰壳由模型自带材质决定。
 * - PS4 / PS5：分层蓝光盒——半透明蓝塑料外壳（圆角、清漆高光与环境反射）、内嵌纸封套、
 *   表面高光塑料膜与侧边开合缝；PS5 是白色顶栏黑字 + 黑色书脊；PS4 是蓝色顶栏白字 + 蓝色书脊。
 * - 单指左右拖动旋转（可转到背面）、上下拖动俯仰，双击回正；全部资源从 APK assets 本地读取，
 *   通过 shouldInterceptRequest 以 https://finch.local/ 提供，不联网；不使用 addJavascriptInterface。
 * - 封面不经过 evaluateJavascript 传大段 base64：压缩后的 JPEG 放在进程内短期缓存，
 *   由本地拦截按 https://finch.local/cover/<token>.jpg 提供，避免大脚本注入失败或卡死。
 */
@Composable
internal fun CollectionModelViewer(
    item: CollectionItem,
    modifier: Modifier = Modifier,
) {
    val coverToken by rememberModelCoverToken(item.coverUrl)
    val isCase = item.platform == CollectionPlatform.PS4 || item.platform == CollectionPlatform.PS5
    // WebView 渲染进程被系统回收（OOM 等）时换一个 epoch 重建，而不是留下一块空白
    var epoch by remember(item.uid) { mutableIntStateOf(0) }
    var pageReady by remember(item.uid, epoch) { mutableStateOf(false) }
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

    // 页面加载完成 / 封面就绪后把当前展品推给 viewer（不依赖 AndroidView.update 的状态观察）
    val sendKey = "${item.platform.name}|${item.title}|${coverToken ?: "none"}"
    LaunchedEffect(pageReady, sendKey, epoch) {
        if (!pageReady || sendKey == lastSentKey) return@LaunchedEffect
        val web = webRef.value ?: return@LaunchedEffect
        lastSentKey = sendKey
        val payload = JSONObject()
            .put("platform", item.platform.name)
            .put("title", item.title)
            .put("cover", coverToken?.let { "$VIEWER_ORIGIN/cover/$it.jpg" } ?: JSONObject.NULL)
        web.evaluateJavascript("window.Finch3D && window.Finch3D.show($payload);", null)
    }

    Column(modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isCase) 318.dp else 332.dp)
                .clip(FinchShapes.card)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            collectionPlatformColor(item.platform).copy(alpha = 0.32f),
                            collectionPlatformColor(item.platform).copy(alpha = 0.10f),
                            Color.Transparent,
                        ),
                    )
                )
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            key(epoch) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                            overScrollMode = View.OVER_SCROLL_NEVER
                            isHorizontalScrollBarEnabled = false
                            isVerticalScrollBarEnabled = false
                            isLongClickable = false
                            setOnLongClickListener { true }
                            val s = settings
                            s.javaScriptEnabled = true
                            s.domStorageEnabled = false
                            s.allowFileAccess = false
                            s.allowContentAccess = false
                            s.builtInZoomControls = false
                            s.displayZoomControls = false
                            s.setSupportZoom(false)
                            s.cacheMode = WebSettings.LOAD_NO_CACHE
                            s.mediaPlaybackRequiresUserGesture = true
                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? =
                                    serveViewerAsset(ctx, request?.url?.scheme, request?.url?.host, request?.url?.path)

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (url?.startsWith(VIEWER_ENTRY_URL) == true) pageReady = true
                                }

                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true

                                override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                                    // WebView 渲染进程被杀：销毁旧实例并标记重建（最多重试两次），避免整页崩溃或一直空白
                                    runCatching { view?.destroy() }
                                    if (webRef.value === view) webRef.value = null
                                    if (epoch < 2) epoch += 1
                                    return true
                                }
                            }
                            loadUrl(VIEWER_ENTRY_URL)
                        }.also { webRef.value = it }
                    },
                    update = {},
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

// ------------------------------------------------------------------ 本地资源服务（只放行 viewer 自己的文件）

private const val VIEWER_HOST = "finch.local"
private const val VIEWER_ORIGIN = "https://$VIEWER_HOST"
private const val VIEWER_ENTRY_URL = "$VIEWER_ORIGIN/index.html"
private const val VIEWER_ASSET_ROOT = "collection3d"

/**
 * viewer 封面用的小缓存：封面压缩成 JPEG 后按内容哈希存一份，页面通过本地拦截取图。
 * 只保留最近 4 张，避免 WebView 销毁后内存常驻。
 */
internal object ViewerCoverStore {
    private val cache = object : LruCache<String, ByteArray>(4) {}

    fun put(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(bytes)
        val hex = "0123456789abcdef"
        val token = buildString(16) {
            for (i in 0 until 8) {
                val b = digest[i].toInt() and 0xFF
                append(hex[b ushr 4])
                append(hex[b and 0x0F])
            }
        }
        cache.put(token, bytes)
        return token
    }

    fun get(token: String): ByteArray? = cache.get(token)
}

private fun viewerEmptyResponse(status: Int, reason: String): WebResourceResponse =
    WebResourceResponse(
        "text/plain", "utf-8", status, reason,
        mapOf("Cache-Control" to "no-store"),
        ByteArrayInputStream(ByteArray(0)),
    )

/**
 * 把 https://finch.local/<file> 映射到 APK 的 assets/collection3d/<file>；
 * 封面另走 https://finch.local/cover/<token>.jpg（进程内缓存，不落盘）。
 * 其他任何主机、协议或路径（包括 .. 穿越、非白名单后缀）一律 403/404，页面拿不到别的资产，也不出网。
 */
internal fun serveViewerAsset(context: Context, scheme: String?, host: String?, path: String?): WebResourceResponse {
    if (scheme != "https" || host != VIEWER_HOST) return viewerEmptyResponse(403, "Forbidden")
    val clean = path?.removePrefix("/")?.takeIf { it.isNotBlank() } ?: return viewerEmptyResponse(404, "Not Found")
    if (clean.contains("..") || clean.contains('\\') || clean.startsWith("/")) return viewerEmptyResponse(404, "Not Found")

    if (clean.startsWith("cover/") && clean.endsWith(".jpg")) {
        val token = clean.removePrefix("cover/").removeSuffix(".jpg")
        if (token.isEmpty() || !token.all { it in '0'..'9' || it in 'a'..'f' }) return viewerEmptyResponse(404, "Not Found")
        val bytes = ViewerCoverStore.get(token) ?: return viewerEmptyResponse(404, "Not Found")
        return WebResourceResponse(
            "image/jpeg", null, 200, "OK",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(bytes),
        )
    }

    val mime = when {
        clean.endsWith(".html") -> "text/html"
        clean.endsWith(".js") -> "application/javascript"
        clean.endsWith(".glb") -> "model/gltf-binary"
        clean.endsWith(".png") -> "image/png"
        clean.endsWith(".css") -> "text/css"
        clean.endsWith(".json") -> "application/json"
        else -> return viewerEmptyResponse(404, "Not Found")
    }
    val encoding = if (mime.startsWith("text/") || mime == "application/javascript" || mime == "application/json") "utf-8" else null
    return try {
        val stream = context.assets.open("$VIEWER_ASSET_ROOT/$clean")
        WebResourceResponse(mime, encoding, 200, "OK", mapOf("Cache-Control" to "no-store"), stream)
    } catch (e: Exception) {
        viewerEmptyResponse(404, "Not Found")
    }
}

// ------------------------------------------------------------------ 封面加载

/** 封面 → 压缩 JPEG →  ViewerCoverStore token；交给 JS 的是一个很短的 https://finch.local/cover/<token>.jpg */
@Composable
private fun rememberModelCoverToken(url: String?): State<String?> {
    val appContext = LocalContext.current
    return produceState<String?>(initialValue = null, key1 = url, key2 = appContext) {
        value = if (url.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    val request = ImageRequest.Builder(appContext)
                        .data(url)
                        // 交给 WebView 的贴图必须软件位图；1024 足够封面贴纸与盒面清晰
                        .allowHardware(false)
                        .size(1024)
                        .build()
                    val result = SingletonImageLoader.get(appContext).execute(request)
                    val bitmap = result.image?.toBitmap() ?: return@runCatching null
                    val out = ByteArrayOutputStream()
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)) return@runCatching null
                    ViewerCoverStore.put(out.toByteArray())
                }.getOrNull()
            }
        }
    }
}
