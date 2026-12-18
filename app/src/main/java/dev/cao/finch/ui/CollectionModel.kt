package dev.cao.finch.ui

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.view.View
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
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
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

/**
 * 实体收藏的 3D 视图（v0.35，WebGL2 / three.js 渲染，本地 WebView 承载）：
 *
 * - NS1 / NS2：真实预构建 GLB 卡带网格与材质（圆角壳体、背面模压铭牌、金手指、倒角），
 *   前面贴纸由封面图实时裁切生成，和实体卡带一致；NS2 红壳 / NS1 深灰壳由模型自带材质决定。
 * - PS4 / PS5：程序化蓝光盒——半透明蓝色塑料壳 + 纸封套。PS5 是白色顶栏黑字 + 黑色书脊；
 *   PS4 是蓝色顶栏白字 + 蓝色书脊；背面含主视觉、简介、评级框、条码与光盘图标。
 * - 单指左右拖动旋转（可转到背面）、上下拖动俯仰，双击回正；全部资源从 APK assets 本地读取，
 *   通过 shouldInterceptRequest 以 https://finch.local/ 提供，不联网；不使用 addJavascriptInterface。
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
    var pageReady by remember(item.uid) { mutableStateOf(false) }
    var lastSentKey by remember(item.uid) { mutableStateOf<String?>(null) }
    val webRef = remember(item.uid) { mutableStateOf<WebView?>(null) }
    val description = "${item.title} 的 3D ${if (isCase) "光盘盒" else "卡带"}模型，单指拖动旋转，双击回正"

    DisposableEffect(item.uid) {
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

                            override fun onRenderProcessGone(view: WebView?, detail: android.webkit.RenderProcessGoneDetail?): Boolean {
                                // WebView 渲染进程被杀：销毁旧实例，下次进入详情重建，避免整个页面崩溃
                                runCatching { view?.destroy() }
                                if (webRef.value === view) webRef.value = null
                                return true
                            }
                        }
                        loadUrl(VIEWER_ENTRY_URL)
                    }.also { webRef.value = it }
                },
                update = { web ->
                    if (pageReady) {
                        val coverKey = coverDataUrl?.let { "${it.length}:${it.hashCode()}" } ?: "none"
                        val key = "${item.platform.name}|${item.title}|$coverKey"
                        if (key != lastSentKey) {
                            lastSentKey = key
                            val payload = JSONObject()
                                .put("platform", item.platform.name)
                                .put("title", item.title)
                                .put("cover", coverDataUrl ?: JSONObject.NULL)
                            web.evaluateJavascript("window.Finch3D && window.Finch3D.show($payload);", null)
                        }
                    }
                },
            )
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
private const val VIEWER_ENTRY_URL = "https://$VIEWER_HOST/index.html"
private const val VIEWER_ASSET_ROOT = "collection3d"

private fun viewerEmptyResponse(status: Int, reason: String): WebResourceResponse =
    WebResourceResponse(
        "text/plain", "utf-8", status, reason,
        mapOf("Cache-Control" to "no-store"),
        ByteArrayInputStream(ByteArray(0)),
    )

/**
 * 把 https://finch.local/<file> 映射到 APK 的 assets/collection3d/<file>；
 * 其他任何主机、协议或路径（包括 .. 穿越、非白名单后缀）一律 403/404，页面拿不到别的资产，也不出网。
 */
internal fun serveViewerAsset(context: Context, scheme: String?, host: String?, path: String?): WebResourceResponse {
    if (scheme != "https" || host != VIEWER_HOST) return viewerEmptyResponse(403, "Forbidden")
    val clean = path?.removePrefix("/")?.takeIf { it.isNotBlank() } ?: return viewerEmptyResponse(404, "Not Found")
    if (clean.contains("..") || clean.contains('\\') || clean.startsWith("/")) return viewerEmptyResponse(404, "Not Found")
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
                        // 交给 WebView 的贴图必须软件位图；1024 足够封面贴纸与盒面清晰
                        .allowHardware(false)
                        .size(1024)
                        .build()
                    val result = SingletonImageLoader.get(appContext).execute(request)
                    result.image?.toBitmap()
                }.getOrNull()
            }
        }
    }
}

/** 位图 → JPEG data URL（JS 侧解码成 Image 后画进贴纸 / 封套纹理） */
private fun bitmapToJpegDataUrl(bitmap: Bitmap): String? = runCatching {
    val out = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
    "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}.getOrNull()
