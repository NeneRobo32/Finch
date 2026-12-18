package dev.cao.finch.ui

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import dev.cao.finch.data.CollectionItem
import dev.cao.finch.data.CollectionPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 实体收藏的 3D 模型视图（v0.34，参考 NSVault 的「详情页拖动翻看卡带」体验，用原生 Compose Canvas 重写）：
 *
 * - NS1 / NS2：竖向卡带（宽 2.14 / 高 3.12 / 厚 0.33 的比例），正面是封面贴纸，背面是模压面板与金手指触点；
 *   NS1 深灰壳、NS2 红壳（对应两代卡带配色）。
 * - PS4 / PS5：蓝光光盘盒（蓝盒 / 白盒），正面是封面与平台色带，背面是说明、条码、评级与光盘图标。
 * - 单指拖动绕竖轴旋转（可转到背面）并小幅上下俯仰；双击回正；透视投影 + 背光/高光让实体有体积感；
 *   无需 WebView、GLB 素材或额外依赖，封面异步用 Coil 加载（失败或没有封面时画主题色占位贴纸）。
 */
@Composable
internal fun CollectionModelViewer(
    item: CollectionItem,
    modifier: Modifier = Modifier,
) {
    val cover by rememberModelCover(item.coverUrl)
    val front = remember(item.platform, item.title, cover) {
        renderModelFront(item.platform, item.title, cover)
    }
    val back = remember(item.platform, item.title) {
        renderModelBack(item.platform, item.title)
    }
    val faces = remember(item.platform, front, back) {
        buildModelFaces(item.platform, front, back)
    }
    val dims = remember(item.platform) { modelDimensions(item.platform) }
    val isCartridge = item.platform == CollectionPlatform.NS1 || item.platform == CollectionPlatform.NS2
    val yaw = remember(item.uid) { mutableFloatStateOf(0f) }
    val pitch = remember(item.uid) { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()

    Column(modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isCartridge) 332.dp else 300.dp)
                .semantics {
                    contentDescription = "${item.title} 的 3D 实体模型，单指拖动旋转，双击回正"
                }
                .pointerInput(item.uid) {
                    var lastTapAt = 0L
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val started = System.currentTimeMillis()
                        var last = down.position
                        var dragged = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val dx = change.position.x - last.x
                            val dy = change.position.y - last.y
                            if (!dragged && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                dragged = true
                            }
                            if (dragged) {
                                change.consume()
                                val sensitivity = (PI / (size.width.coerceAtLeast(1) * 0.48f)).toFloat()
                                // 直接写瞬时状态，跟手且不会因为异步协程漏掉连续拖动
                                yaw.floatValue = wrapYaw(yaw.floatValue + dx * sensitivity)
                                pitch.floatValue = (pitch.floatValue + dy * sensitivity * 0.52f).coerceIn(-PITCH_LIMIT, PITCH_LIMIT)
                            }
                            last = change.position
                        }
                        val duration = System.currentTimeMillis() - started
                        if (!dragged && duration < 300) {
                            val now = System.currentTimeMillis()
                            if (now - lastTapAt in 0..360) {
                                lastTapAt = 0L
                                scope.launch {
                                    val fromYaw = yaw.floatValue
                                    val fromPitch = pitch.floatValue
                                    coroutineScope {
                                        launch {
                                            animate(fromYaw, 0f, animationSpec = tween(330)) { value, _ ->
                                                yaw.floatValue = value
                                            }
                                        }
                                        launch {
                                            animate(fromPitch, 0f, animationSpec = tween(330)) { value, _ ->
                                                pitch.floatValue = value
                                            }
                                        }
                                    }
                                }
                            } else {
                                lastTapAt = now
                            }
                        }
                    }
                },
        ) {
            val platformColor = collectionPlatformColor(item.platform)
            // 背景氛围光：模型后面一团平台色，暗色主题也不至于黑成一团
            drawRect(
                Brush.radialGradient(
                    colors = listOf(platformColor.copy(alpha = 0.30f), platformColor.copy(alpha = 0.10f), Color.Transparent),
                    center = Offset(size.width / 2f, size.height * 0.50f),
                    radius = size.minDimension * 0.78f,
                )
            )
            val native = drawContext.canvas.nativeCanvas
            drawModelToCanvas(native, size.width, size.height, item.platform, faces, dims, yaw.floatValue, pitch.floatValue)
        }
        Text(
            text = "单指拖动看背面 · 上下拖动可俯仰 · 双击回正",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * 把一个已经建好面的模型按 yaw / pitch 画到 Android Canvas 上（单独抽出便于 Robolectric 渲染校验）。
 * yaw=0、pitch=0 时正面正对镜头。
 */
internal fun drawModelToCanvas(
    native: AndroidCanvas,
    width: Float,
    height: Float,
    platform: CollectionPlatform,
    faces: List<ModelFace>,
    dims: ModelDims,
    yaw: Float,
    pitch: Float,
) {
    val w = dims.w.coerceAtLeast(0.1f)
    val h = dims.h.coerceAtLeast(0.1f)
    // 模型在 0 深度平面上的像素比例；透视投影再按深度缩放
    val baseScale = min(height * 0.80f / h, width * 0.68f / w)
    val cx = width / 2f
    val cy = height * 0.50f
    val focal = baseScale * CAMERA_DIST

    // 模型脚下的柔和阴影
    val shadowCx = cx
    val shadowCy = cy + baseScale * h * 0.55f
    val shadowRx = baseScale * w * 0.58f
    val shadowRy = baseScale * w * 0.13f
    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    shadowPaint.shader = RadialGradient(
        shadowCx, shadowCy, shadowRx,
        intArrayOf(0x3A000000, 0x1C000000, 0x00000000), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
    )
    native.drawOval(RectF(shadowCx - shadowRx, shadowCy - shadowRy, shadowCx + shadowRx, shadowCy + shadowRy), shadowPaint)

    // 背光剔除 + 画家算法：只画朝向相机的面，从远到近画
    val visible = ArrayList<Pair<ModelFace, List<V3>>>()
    for (face in faces) {
        if (rotateModelPoint(face.normal, yaw, pitch).z <= 0.015f) continue
        val corners = face.corners.map { rotateModelPoint(it, yaw, pitch) }
        visible += face to corners
    }
    visible.sortBy { pair -> pair.second.sumOf { it.z.toDouble() } }

    val texturePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    edgePaint.style = Paint.Style.STROKE

    for ((face, corners) in visible) {
        val pts = corners.map { v ->
            val depth = (CAMERA_DIST - v.z).coerceAtLeast(1f)
            val k = focal / depth
            cx + v.x * k to cy - v.y * k
        }
        val bitmap = face.bitmap
        if (bitmap != null && !bitmap.isRecycled) {
            val bw = bitmap.width.toFloat()
            val bh = bitmap.height.toFloat()
            val src = floatArrayOf(0f, 0f, bw, 0f, bw, bh, 0f, bh)
            val dst = floatArrayOf(
                pts[0].first, pts[0].second, pts[1].first, pts[1].second,
                pts[2].first, pts[2].second, pts[3].first, pts[3].second,
            )
            val matrix = Matrix()
            if (matrix.setPolyToPoly(src, 0, dst, 0, 4)) {
                native.drawBitmap(bitmap, matrix, texturePaint)
            }
        } else {
            val rotatedNormal = rotateModelPoint(face.normal, yaw, pitch)
            val ndl = maxOf(0f, rotatedNormal.x * MODEL_LIGHT.x + rotatedNormal.y * MODEL_LIGHT.y + rotatedNormal.z * MODEL_LIGHT.z)
            // 顶 / 底只露出窄窄一条厚度，压暗一点当作壳体的倒角阴影，避免仰俯时像多出一片薄片
            val cap = kotlin.math.abs(face.normal.y) > 0.5f
            val lit = (0.64f + 0.42f * ndl) * (if (cap) 0.78f else 1f)
            val path = Path()
            path.moveTo(pts[0].first, pts[0].second)
            for (i in 1..3) path.lineTo(pts[i].first, pts[i].second)
            path.close()
            fillPaint.color = shadeArgb(face.solidColor, lit)
            native.drawPath(path, fillPaint)
            edgePaint.color = shadeArgb(face.solidColor, 0.58f)
            edgePaint.strokeWidth = 1.6f
            native.drawPath(path, edgePaint)
        }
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
                        // 软件位图才能被原生 Canvas 的 Matrix 透视绘制
                        .allowHardware(false)
                        .size(900)
                        .build()
                    val result = SingletonImageLoader.get(appContext).execute(request)
                    result.image?.toBitmap()
                }.getOrNull()
            }
        }
    }
}

// ------------------------------------------------------------------ 几何与投影

private const val CAMERA_DIST = 20f
private const val PITCH_LIMIT = 1.15f
private const val MODEL_TEX_W = 640

internal data class V3(val x: Float, val y: Float, val z: Float)

internal data class ModelDims(val w: Float, val h: Float, val d: Float, val corner: Float)

/** 模型尺寸（厘米比例）：卡带参考 NSVault 2.14×3.12×0.33；PS 光盘盒按真实蓝光盒比例略放大 */
internal fun modelDimensions(platform: CollectionPlatform): ModelDims = when (platform) {
    CollectionPlatform.NS1, CollectionPlatform.NS2 -> ModelDims(2.14f, 3.12f, 0.33f, 0.22f)
    CollectionPlatform.PS4, CollectionPlatform.PS5 -> ModelDims(2.02f, 2.56f, 0.20f, 0.055f)
}

internal class ModelFace(
    val corners: List<V3>,
    val normal: V3,
    val bitmap: Bitmap?,
    val solidColor: Int,
)

private val MODEL_LIGHT = V3(-0.38f, 0.62f, 0.69f).let { v ->
    val len = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
    V3(v.x / len, v.y / len, v.z / len)
}

private fun rotateModelPoint(v: V3, yaw: Float, pitch: Float): V3 {
    val cy = cos(yaw)
    val sy = sin(yaw)
    val x1 = v.x * cy + v.z * sy
    val z1 = -v.x * sy + v.z * cy
    val cp = cos(pitch)
    val sp = sin(pitch)
    val y2 = v.y * cp - z1 * sp
    val z2 = v.y * sp + z1 * cp
    return V3(x1, y2, z2)
}

internal fun wrapYaw(value: Float): Float {
    val twoPi = (2.0 * PI).toFloat()
    var r = (value + PI.toFloat()) % twoPi
    if (r < 0f) r += twoPi
    return r - PI.toFloat()
}

internal fun buildModelFaces(platform: CollectionPlatform, front: Bitmap, back: Bitmap): List<ModelFace> {
    val dims = modelDimensions(platform)
    val hw = dims.w / 2f
    val hh = dims.h / 2f
    val hd = dims.d / 2f
    val isCart = platform == CollectionPlatform.NS1 || platform == CollectionPlatform.NS2
    val base = when (platform) {
        CollectionPlatform.NS1 -> 0xFF2A2D33.toInt()
        CollectionPlatform.NS2 -> 0xFFC5202B.toInt()
        CollectionPlatform.PS4 -> 0xFF1A4FC0.toInt()
        CollectionPlatform.PS5 -> 0xFFE3E8F0.toInt()
    }
    // 侧面在圆角之内收一点、顶/底面收进圆角直边以内，避免斜看时从圆角壳体外露出小方角
    val insetY = dims.corner * (if (isCart) 0.72f else 0.30f)
    val insetX = dims.corner * (if (isCart) 1.25f else 1.35f)
    fun p(x: Float, y: Float, z: Float) = V3(x, y, z)
    return listOf(
        // 正面：贴图左上 / 右上 / 右下 / 左下
        ModelFace(
            listOf(p(-hw, hh, hd), p(hw, hh, hd), p(hw, -hh, hd), p(-hw, -hh, hd)),
            V3(0f, 0f, 1f), front, 0,
        ),
        // 背面：从背后看时贴图仍然正立（所以左右翻转）
        ModelFace(
            listOf(p(hw, hh, -hd), p(-hw, hh, -hd), p(-hw, -hh, -hd), p(hw, -hh, -hd)),
            V3(0f, 0f, -1f), back, 0,
        ),
        // 右侧
        ModelFace(
            listOf(p(hw, hh - insetY, hd), p(hw, hh - insetY, -hd), p(hw, -hh + insetY, -hd), p(hw, -hh + insetY, hd)),
            V3(1f, 0f, 0f), null, base,
        ),
        // 左侧
        ModelFace(
            listOf(p(-hw, hh - insetY, -hd), p(-hw, hh - insetY, hd), p(-hw, -hh + insetY, hd), p(-hw, -hh + insetY, -hd)),
            V3(-1f, 0f, 0f), null, base,
        ),
        // 顶面
        ModelFace(
            listOf(p(-hw + insetX, hh, -hd), p(hw - insetX, hh, -hd), p(hw - insetX, hh, hd), p(-hw + insetX, hh, hd)),
            V3(0f, 1f, 0f), null, base,
        ),
        // 底面
        ModelFace(
            listOf(p(-hw + insetX, -hh, hd), p(hw - insetX, -hh, hd), p(hw - insetX, -hh, -hd), p(-hw + insetX, -hh, -hd)),
            V3(0f, -1f, 0f), null, base,
        ),
    )
}

private fun shadeArgb(color: Int, factor: Float): Int {
    val a = AndroidColor.alpha(color)
    val r = (AndroidColor.red(color) * factor).roundToInt().coerceIn(0, 255)
    val g = (AndroidColor.green(color) * factor).roundToInt().coerceIn(0, 255)
    val b = (AndroidColor.blue(color) * factor).roundToInt().coerceIn(0, 255)
    return AndroidColor.argb(a, r, g, b)
}

// ------------------------------------------------------------------ 面贴图绘制

private fun facePixelSize(platform: CollectionPlatform): Pair<Int, Int> {
    val dims = modelDimensions(platform)
    return MODEL_TEX_W to (MODEL_TEX_W * dims.h / dims.w).roundToInt()
}

internal fun renderModelFront(platform: CollectionPlatform, title: String, cover: Bitmap?): Bitmap {
    val (w, h) = facePixelSize(platform)
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    if (platform == CollectionPlatform.NS1 || platform == CollectionPlatform.NS2) {
        drawCartridgeFront(canvas, w, h, platform, title, cover)
    } else {
        drawCaseFront(canvas, w, h, platform, title, cover)
    }
    return bitmap
}

internal fun renderModelBack(platform: CollectionPlatform, title: String): Bitmap {
    val (w, h) = facePixelSize(platform)
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    if (platform == CollectionPlatform.NS1 || platform == CollectionPlatform.NS2) {
        drawCartridgeBack(canvas, w, h, platform)
    } else {
        drawCaseBack(canvas, w, h, platform, title)
    }
    return bitmap
}

private fun gradientPaint(x0: Float, y0: Float, x1: Float, y1: Float, vararg colors: Int): Paint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = LinearGradient(x0, y0, x1, y1, colors, null, Shader.TileMode.CLAMP)
    }

private fun strokePaint(color: Int, width: Float): Paint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        this.color = color
    }

private fun textPaint(color: Int, size: Float, bold: Boolean): Paint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = size
        typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        textAlign = Paint.Align.LEFT
    }

private fun roundedClip(rect: RectF, radius: Float): Path =
    Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }

private fun drawCenterCrop(canvas: AndroidCanvas, source: Bitmap, dst: RectF, paint: Paint) {
    val bw = source.width.toFloat()
    val bh = source.height.toFloat()
    val dstW = dst.width()
    val dstH = dst.height()
    if (bw <= 0f || bh <= 0f || dstW <= 0f || dstH <= 0f) return
    val scale = maxOf(dstW / bw, dstH / bh)
    val sw = dstW / scale
    val sh = dstH / scale
    val sx = (bw - sw) / 2f
    val sy = (bh - sh) / 2f
    val matrix = Matrix()
    matrix.setRectToRect(RectF(sx, sy, sx + sw, sy + sh), dst, Matrix.ScaleToFit.FILL)
    canvas.drawBitmap(source, matrix, paint)
}

private fun ellipsize(paint: Paint, text: String, maxWidth: Float): String {
    if (paint.measureText(text) <= maxWidth) return text
    var end = text.length
    while (end > 0) {
        val candidate = text.substring(0, end).trimEnd() + "…"
        if (paint.measureText(candidate) <= maxWidth) return candidate
        end--
    }
    return "…"
}

private fun wrapText(text: String, paint: Paint, maxWidth: Float, maxLines: Int): List<String> {
    val clean = text.replace('\n', ' ').trim()
    if (clean.isEmpty()) return emptyList()
    val out = ArrayList<String>()
    var remaining = clean
    while (remaining.isNotEmpty() && out.size < maxLines) {
        var count = paint.breakText(remaining, true, maxWidth, null)
        if (count <= 0) break
        if (count < remaining.length) {
            val boundary = remaining[count]
            val prev = remaining[count - 1]
            if (boundary.isLetterOrDigit() && prev.isLetterOrDigit()) {
                val lastSpace = remaining.lastIndexOf(' ', count - 1)
                if (lastSpace > 0) count = lastSpace
            }
        }
        var line = remaining.substring(0, count).trimEnd()
        remaining = remaining.substring(count).trimStart()
        if (out.size == maxLines - 1 && remaining.isNotEmpty()) {
            line = ellipsize(paint, line, maxWidth)
        }
        out += line
    }
    return out
}

/** 贴纸 / 封面区：有封面画封面；没有封面或加载失败画主题色占位（平台标识 + 标题） */
private fun drawArtwork(
    canvas: AndroidCanvas,
    rect: RectF,
    radius: Float,
    cover: Bitmap?,
    platform: CollectionPlatform,
    title: String,
    textMaxLines: Int,
) {
    val w = rect.width()
    val h = rect.height()
    val clip = roundedClip(rect, radius)
    canvas.save()
    canvas.clipPath(clip)
    if (cover != null && !cover.isRecycled) {
        drawCenterCrop(canvas, cover, rect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    } else {
        val colors = when (platform) {
            CollectionPlatform.NS1 -> intArrayOf(0xFF33465C.toInt(), 0xFF0F1722.toInt())
            CollectionPlatform.NS2 -> intArrayOf(0xFF8E2433.toInt(), 0xFF2A0C12.toInt())
            CollectionPlatform.PS4 -> intArrayOf(0xFF245AC9.toInt(), 0xFF0A1E4D.toInt())
            CollectionPlatform.PS5 -> intArrayOf(0xFF40506B.toInt(), 0xFF111827.toInt())
        }
        canvas.drawRect(rect, gradientPaint(rect.left, rect.top, rect.right, rect.bottom, colors[0], colors[1]))
        canvas.drawCircle(rect.right - w * 0.06f, rect.top + h * 0.06f, w * 0.40f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x16FFFFFF })
        canvas.drawCircle(rect.left + w * 0.04f, rect.bottom - h * 0.08f, w * 0.30f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x10FFFFFF })
        val tag = textPaint(0xFFFFFFFF.toInt(), w * 0.135f, true).apply { textAlign = Paint.Align.CENTER }
        canvas.drawText(platform.label, rect.centerX(), rect.top + h * 0.20f, tag)
        val divider = strokePaint(0x66FFFFFF, w * 0.007f)
        canvas.drawLine(rect.centerX() - w * 0.16f, rect.top + h * 0.245f, rect.centerX() + w * 0.16f, rect.top + h * 0.245f, divider)
        val tp = textPaint(0xFFFFFFFF.toInt(), w * 0.088f, true).apply { textAlign = Paint.Align.CENTER }
        val lines = wrapText(title.ifBlank { "实体收藏" }, tp, w * 0.82f, textMaxLines)
        var ty = rect.top + h * 0.36f
        for (line in lines) {
            canvas.drawText(line, rect.centerX(), ty, tp)
            ty += tp.textSize * 1.30f
        }
        val footer = textPaint(0xAAFFFFFF.toInt(), w * 0.040f, false).apply { textAlign = Paint.Align.CENTER }
        canvas.drawText("FINCH COLLECTION", rect.centerX(), rect.bottom - h * 0.065f, footer)
    }
    // 玻璃感高光：左上亮、右下压暗
    canvas.drawRect(
        rect,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(0x30FFFFFF, 0x0AFFFFFF, 0x00000000, 0x24000000),
                floatArrayOf(0f, 0.32f, 0.62f, 1f),
                Shader.TileMode.CLAMP,
            )
        },
    )
    canvas.restore()
}

private fun drawCartridgeFront(
    canvas: AndroidCanvas, w: Int, h: Int, platform: CollectionPlatform, title: String, cover: Bitmap?,
) {
    val red = platform == CollectionPlatform.NS2
    val wf = w.toFloat()
    val hf = h.toFloat()
    val radius = wf * 0.095f
    val top = if (red) 0xFFD4313C.toInt() else 0xFF3B4047.toInt()
    val bottom = if (red) 0xFF8C1119.toInt() else 0xFF1B1E22.toInt()
    canvas.drawRoundRect(RectF(0f, 0f, wf, hf), radius, radius, gradientPaint(0f, 0f, wf, hf, top, bottom))
    canvas.drawRoundRect(RectF(4f, 4f, wf - 4f, hf - 4f), radius - 4f, radius - 4f, strokePaint(0x33FFFFFF, 3f))
    // 顶部握持槽
    val grip = RectF(wf * 0.40f, hf * 0.022f, wf * 0.60f, hf * 0.052f)
    canvas.drawRoundRect(grip, grip.height() / 2f, grip.height() / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55000000 })
    canvas.drawRoundRect(RectF(grip.left, grip.bottom, grip.right, grip.bottom + 3f), 2f, 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x22FFFFFF })
    // 封面贴纸（凹槽阴影 + 贴纸 + 描边）
    val sx = wf * 0.082f
    val sy = hf * 0.072f
    val sw = wf - sx * 2f
    val sh = hf * 0.80f
    val sticker = RectF(sx, sy, sx + sw, sy + sh)
    val sr = wf * 0.040f
    canvas.drawRoundRect(RectF(sx - 5f, sy - 5f, sx + sw + 5f, sy + sh + 5f), sr + 4f, sr + 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66000000 })
    drawArtwork(canvas, sticker, sr, cover, platform, title, 3)
    canvas.drawRoundRect(sticker, sr, sr, strokePaint(0x33FFFFFF, 2.5f))
    // 底部三角缺口
    val ax = wf * 0.5f
    val ay = hf * 0.922f
    val arrow = Path().apply {
        moveTo(ax - wf * 0.038f, ay - hf * 0.020f)
        lineTo(ax + wf * 0.038f, ay - hf * 0.020f)
        lineTo(ax, ay + hf * 0.007f)
        close()
    }
    canvas.drawPath(arrow, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66000000 })
}

private fun drawCartridgeBack(canvas: AndroidCanvas, w: Int, h: Int, platform: CollectionPlatform) {
    val red = platform == CollectionPlatform.NS2
    val wf = w.toFloat()
    val hf = h.toFloat()
    val radius = wf * 0.095f
    val top = if (red) 0xFFA61B26.toInt() else 0xFF2B2F35.toInt()
    val bottom = if (red) 0xFF6A0F15.toInt() else 0xFF141619.toInt()
    canvas.drawRoundRect(RectF(0f, 0f, wf, hf), radius, radius, gradientPaint(0f, 0f, wf, hf, top, bottom))
    canvas.drawRoundRect(RectF(4f, 4f, wf - 4f, hf - 4f), radius - 4f, radius - 4f, strokePaint(0x26FFFFFF, 3f))
    // 顶部握持槽
    val grip = RectF(wf * 0.40f, hf * 0.022f, wf * 0.60f, hf * 0.052f)
    canvas.drawRoundRect(grip, grip.height() / 2f, grip.height() / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x5A000000 })
    // 模压铭牌面板
    val panel = RectF(wf * 0.10f, hf * 0.13f, wf * 0.90f, hf * 0.56f)
    canvas.drawRoundRect(panel, wf * 0.035f, wf * 0.035f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x1F000000; style = Paint.Style.FILL })
    canvas.drawRoundRect(panel, wf * 0.035f, wf * 0.035f, strokePaint(0x33FFFFFF, 2f))
    val imprint = if (red) 0x70FFE7E7.toInt() else 0x70DDE3EA.toInt()
    val label = textPaint(imprint, wf * 0.15f, true).apply { textAlign = Paint.Align.CENTER }
    canvas.drawText(platform.label, panel.centerX(), panel.top + panel.height() * 0.44f, label)
    val sub = textPaint(imprint, wf * 0.044f, false).apply { textAlign = Paint.Align.CENTER }
    canvas.drawText("GAME CARD", panel.centerX(), panel.top + panel.height() * 0.67f, sub)
    canvas.drawLine(wf * 0.18f, panel.bottom + hf * 0.025f, wf * 0.82f, panel.bottom + hf * 0.025f, strokePaint(0x2EFFFFFF, 2f))
    // 金手指触点仓
    val bay = RectF(wf * 0.09f, hf * 0.63f, wf * 0.91f, hf * 0.935f)
    canvas.drawRoundRect(bay, wf * 0.035f, wf * 0.035f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE60B0D10.toInt() })
    canvas.drawRoundRect(bay, wf * 0.035f, wf * 0.035f, strokePaint(0x40000000, 3f))
    val gold = gradientPaint(0f, bay.top, 0f, bay.bottom, 0xFFF0CE75.toInt(), 0xFFB4862F.toInt())
    val innerPad = bay.width() * 0.055f
    val slotW = (bay.width() - innerPad * 2f) / 5f
    for (i in 0 until 5) {
        val sx = bay.left + innerPad + i * slotW
        val lanePad = slotW * 0.10f
        val laneW = (slotW - lanePad * 3f) / 2f
        for (lane in 0 until 2) {
            val lx = sx + lanePad + lane * (laneW + lanePad)
            val topY = bay.top + bay.height() * 0.11f + (if (lane == 1) bay.height() * 0.065f else 0f)
            val bottomY = bay.bottom - bay.height() * 0.13f
            canvas.drawRoundRect(RectF(lx, topY, lx + laneW, bottomY), laneW * 0.36f, laneW * 0.36f, gold)
            canvas.drawRoundRect(RectF(lx + laneW * 0.26f, topY + 4f, lx + laneW * 0.74f, topY + bay.height() * 0.14f), 3f, 3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55FFFFFF })
        }
    }
    // 背面轻微偏光
    canvas.drawRoundRect(RectF(0f, 0f, wf, hf), radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, 0f, wf * 0.75f, hf * 0.55f, intArrayOf(0x22FFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP)
    })
}

private fun drawCaseFront(
    canvas: AndroidCanvas, w: Int, h: Int, platform: CollectionPlatform, title: String, cover: Bitmap?,
) {
    val ps5 = platform == CollectionPlatform.PS5
    val wf = w.toFloat()
    val hf = h.toFloat()
    val radius = wf * 0.022f
    val shellTop = if (ps5) 0xFFFFFFFF.toInt() else 0xFF2A6AE0.toInt()
    val shellBottom = if (ps5) 0xFFDCE2EA.toInt() else 0xFF123E92.toInt()
    canvas.drawRoundRect(RectF(0f, 0f, wf, hf), radius, radius, gradientPaint(0f, 0f, wf, hf, shellTop, shellBottom))
    val coverRect = RectF(wf * 0.032f, hf * 0.036f, wf * 0.968f, hf * 0.964f)
    val cr = wf * 0.012f
    drawArtwork(canvas, coverRect, cr, cover, platform, title, 4)
    // 顶部平台色带
    val banner = RectF(coverRect.left, coverRect.top, coverRect.right, coverRect.top + coverRect.height() * 0.125f)
    val bannerClip = Path().apply {
        addRoundRect(banner, floatArrayOf(cr, cr, cr, cr, 0f, 0f, 0f, 0f), Path.Direction.CW)
    }
    canvas.save()
    canvas.clipPath(bannerClip)
    if (ps5) {
        canvas.drawRect(banner, gradientPaint(banner.left, banner.top, banner.right, banner.bottom, 0xFFFBFCFD.toInt(), 0xFFE8EDF3.toInt()))
    } else {
        canvas.drawRect(banner, gradientPaint(banner.left, banner.top, banner.right, banner.bottom, 0xFF0A56C2.toInt(), 0xFF063B8C.toInt()))
    }
    canvas.restore()
    val ink = if (ps5) 0xFF0E1626.toInt() else 0xFFFFFFFF.toInt()
    val lp = textPaint(ink, banner.height() * 0.56f, true)
    canvas.drawText(platform.label, banner.right - wf * 0.045f - lp.measureText(platform.label), banner.top + banner.height() * 0.68f, lp)
    if (ps5) {
        canvas.drawRect(banner.left + wf * 0.04f, banner.top + banner.height() * 0.42f, banner.left + wf * 0.24f, banner.top + banner.height() * 0.47f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink })
    }
    // 底部细色条
    val stripColor = if (ps5) 0xFF111827.toInt() else 0xFF0A56C2.toInt()
    canvas.drawRect(coverRect.left, coverRect.bottom - coverRect.height() * 0.012f, coverRect.right, coverRect.bottom, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = stripColor })
    // 外壳塑料反光与描边
    canvas.drawRoundRect(RectF(0f, 0f, wf, hf), radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, 0f, wf * 0.6f, hf * 0.55f, intArrayOf(0x26FFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP)
    })
    canvas.drawRoundRect(RectF(3f, 3f, wf - 3f, hf - 3f), radius - 2f, radius - 2f, strokePaint(0x55FFFFFF, 3f))
}

private fun drawCaseBack(
    canvas: AndroidCanvas, w: Int, h: Int, platform: CollectionPlatform, title: String,
) {
    val ps5 = platform == CollectionPlatform.PS5
    val wf = w.toFloat()
    val hf = h.toFloat()
    val radius = wf * 0.022f
    val shellTop = if (ps5) 0xFFFFFFFF.toInt() else 0xFF2A6AE0.toInt()
    val shellBottom = if (ps5) 0xFFDCE2EA.toInt() else 0xFF123E92.toInt()
    canvas.drawRoundRect(RectF(0f, 0f, wf, hf), radius, radius, gradientPaint(0f, 0f, wf, hf, shellTop, shellBottom))
    val paper = RectF(wf * 0.045f, hf * 0.048f, wf * 0.955f, hf * 0.952f)
    val pr = wf * 0.012f
    canvas.drawRoundRect(paper, pr, pr, gradientPaint(paper.left, paper.top, paper.right, paper.bottom, 0xFFF8F9FB.toInt(), 0xFFE8EBEF.toInt()))
    canvas.save()
    canvas.clipPath(roundedClip(paper, pr))
    val bandH = paper.height() * 0.105f
    val bandTop = if (ps5) 0xFF1C2430.toInt() else 0xFF0A4DB3.toInt()
    val bandBottom = if (ps5) 0xFF0F1620.toInt() else 0xFF083A8A.toInt()
    val band = RectF(paper.left, paper.top, paper.right, paper.top + bandH)
    canvas.drawRect(band, gradientPaint(band.left, band.top, band.right, band.bottom, bandTop, bandBottom))
    val bandText = textPaint(0xFFFFFFFF.toInt(), bandH * 0.52f, true)
    canvas.drawText(platform.label, paper.left + wf * 0.035f, paper.top + bandH * 0.68f, bandText)
    val smallTxt = textPaint(0xFFE8ECF0.toInt(), bandH * 0.22f, false)
    canvas.drawText("BLU-RAY DISC", paper.right - wf * 0.035f - smallTxt.measureText("BLU-RAY DISC"), paper.top + bandH * 0.66f, smallTxt)
    val dark = 0xFF1F2937.toInt()
    val accent = if (ps5) dark else 0xFF0A4DB3.toInt()
    val tp = textPaint(dark, wf * 0.050f, true)
    val tLines = wrapText(title.ifBlank { "未命名游戏" }, tp, paper.width() - wf * 0.07f, 2)
    var ty = paper.top + bandH + hf * 0.072f
    for (line in tLines) {
        canvas.drawText(line, paper.left + wf * 0.035f, ty, tp)
        ty += tp.textSize * 1.24f
    }
    canvas.drawRect(paper.left + wf * 0.035f, ty - tp.textSize * 0.30f, paper.left + wf * 0.135f, ty - tp.textSize * 0.30f + 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })
    ty += hf * 0.038f
    // 简介占位文本条
    val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9CA3AF.toInt() }
    val lineH = hf * 0.012f
    val barLeft = paper.left + wf * 0.035f
    val maxW = paper.width() - wf * 0.07f
    val fractions = floatArrayOf(0.94f, 0.88f, 0.97f, 0.74f, 0.92f, 0.85f, 0.55f)
    for (i in fractions.indices) {
        canvas.drawRoundRect(RectF(barLeft, ty, barLeft + maxW * fractions[i], ty + lineH), lineH / 2f, lineH / 2f, barPaint)
        ty += lineH * 2.1f
    }
    for (i in 0 until 2) {
        canvas.drawRoundRect(RectF(barLeft, ty, barLeft + lineH * 2.1f, ty + lineH), 3f, 3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })
        canvas.drawRoundRect(RectF(barLeft + lineH * 3.2f, ty, barLeft + maxW * (if (i == 0) 0.62f else 0.48f), ty + lineH), lineH / 2f, lineH / 2f, barPaint)
        ty += lineH * 2.5f
    }
    // 底部：条码 + 评级框 + 光盘图标
    val bottomY = paper.bottom - hf * 0.105f
    val barcode = RectF(barLeft, bottomY, barLeft + wf * 0.30f, paper.bottom - hf * 0.028f)
    canvas.drawRoundRect(barcode, 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() })
    var bx = barcode.left + wf * 0.014f
    val barW = wf * 0.008f
    val widths = intArrayOf(2, 1, 1, 2, 1, 2, 1, 1, 2, 1, 1, 2, 1, 2, 1, 1, 2, 1, 2, 1, 1, 2, 1)
    for (mult in widths) {
        if (bx > barcode.right - wf * 0.02f) break
        canvas.drawRect(RectF(bx, barcode.top + barcode.height() * 0.14f, bx + barW * mult * 0.8f, barcode.bottom - barcode.height() * 0.14f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dark })
        bx += barW * (mult + 0.9f) * 0.9f
    }
    val rating = RectF(barLeft + wf * 0.33f, bottomY, barLeft + wf * 0.33f + hf * 0.075f, bottomY + hf * 0.075f)
    canvas.drawRoundRect(rating, 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })
    val rateP = textPaint(0xFFFFFFFF.toInt(), rating.height() * 0.45f, true).apply { textAlign = Paint.Align.CENTER }
    canvas.drawText(platform.label, rating.centerX(), rating.centerY() + rateP.textSize * 0.36f, rateP)
    val discCx = paper.right - wf * 0.115f
    val discCy = bottomY + hf * 0.038f
    val discR = wf * 0.062f
    canvas.drawCircle(discCx, discCy, discR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (ps5) 0xFFE5E7EB.toInt() else 0xFFDCE6F7.toInt() })
    canvas.drawCircle(discCx, discCy, discR * 0.86f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (ps5) 0xFF2F7DD1.toInt() else 0xFF7BA7F0.toInt() })
    canvas.drawCircle(discCx, discCy, discR * 0.28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF3F4F6.toInt() })
    canvas.drawCircle(discCx, discCy, discR * 0.11f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9CA3AF.toInt() })
    val tiny = textPaint(0xFF6B7280.toInt(), hf * 0.018f, false)
    canvas.drawText("FINCH COLLECTION", paper.right - wf * 0.035f - tiny.measureText("FINCH COLLECTION"), paper.bottom - hf * 0.015f, tiny)
    canvas.restore()
    canvas.drawRoundRect(RectF(3f, 3f, wf - 3f, hf - 3f), radius - 2f, radius - 2f, strokePaint(0x55FFFFFF, 3f))
}
