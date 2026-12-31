package dev.cao.finch.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import dev.cao.finch.ui.theme.finchBundle
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * 滑杆（v0.38 重做）：细胶囊轨道 + 白色圆旋钮。
 *
 * - 按住拖动时旋钮略微放大，并按拖动速度做果冻拉伸（沿轨道拉长、横向收窄）。
 * - 进度条与旋钮位置跟随弹簧，值变化有连贯的追赶感。
 * - 保留无障碍语义（progressBarRangeInfo + setProgress）。
 */
@Composable
fun FinchSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accentColor: Color = MaterialTheme.colorScheme.primary,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberFinchHaptics()
    val scope = rememberCoroutineScope()
    val span = (valueRange.endInclusive - valueRange.start).let { if (it == 0f) 1f else it }
    fun fractionOf(v: Float): Float = ((v - valueRange.start) / span).coerceIn(0f, 1f)

    val fraction = remember { Animatable(fractionOf(value)) }
    val press = remember { Animatable(0f) }
    var dragging by remember { mutableStateOf(false) }
    var dragVelocityPx by remember { mutableFloatStateOf(0f) }

    val density = LocalDensity.current
    val thumbPx = with(density) { 24.dp.toPx() }
    val trackPx = with(density) { 8.dp.toPx() }
    val trackColor = scheme.surfaceVariant.copy(alpha = 0.9f)
    val endColor = lerp(accentColor, scheme.tertiary, 0.45f)
    val thumbColor = if (finchBundle().isDark) Color(0xFFF2F4F3) else Color.White
    val currentOnValueChange by rememberUpdatedState(onValueChange)

    LaunchedEffect(value, dragging) {
        if (!dragging) {
            fraction.animateTo(fractionOf(value), FinchMotion.control())
        }
    }

    Box(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(
                    value.coerceIn(valueRange.start, valueRange.endInclusive),
                    valueRange,
                )
                if (!enabled) disabled()
                setProgress { newValue ->
                    if (!enabled) return@setProgress false
                    val v = newValue.coerceIn(valueRange.start, valueRange.endInclusive)
                    onValueChange(v)
                    true
                }
            }
            .pointerInput(enabled, valueRange, thumbPx) {
                if (!enabled) return@pointerInput
                val travel = (size.width - thumbPx).coerceAtLeast(1f)
                val left = thumbPx / 2f
                fun fractionAt(x: Float) = ((x - left) / travel).coerceIn(0f, 1f)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    dragging = true
                    scope.launch { press.animateTo(1f, FinchMotion.pressDown()) }
                    var lastX = down.position.x
                    var lastTime = down.uptimeMillis
                    var lastTick = (fractionAt(down.position.x) * 10f).toInt()
                    // 点按即跳转到手指位置
                    val p0 = fractionAt(down.position.x)
                    scope.launch(start = CoroutineStart.UNDISPATCHED) { fraction.snapTo(p0) }
                    currentOnValueChange(valueRange.start + p0 * span)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        val p = fractionAt(change.position.x)
                        val now = change.uptimeMillis
                        val dt = (now - lastTime).coerceAtLeast(1L) / 1000f
                        dragVelocityPx = (change.position.x - lastX) / dt
                        lastX = change.position.x
                        lastTime = now
                        scope.launch(start = CoroutineStart.UNDISPATCHED) { fraction.snapTo(p) }
                        if (change.position.x != change.previousPosition.x) {
                            currentOnValueChange(valueRange.start + p * span)
                        }
                        val tick = (p * 10f).toInt()
                        if (tick != lastTick) {
                            lastTick = tick
                            haptics(FinchHaptic.Tick)
                        }
                        change.consume()
                    }
                    dragging = false
                    dragVelocityPx = 0f
                    haptics(FinchHaptic.Confirm)
                    scope.launch { press.animateTo(0f, FinchMotion.pressRelease()) }
                }
            }
            .drawBehind {
                val p = fraction.value.coerceIn(0f, 1f)
                val cy = size.height / 2f
                val left = thumbPx / 2f
                val right = (size.width - thumbPx / 2f).coerceAtLeast(left + 1f)
                val spanPx = right - left
                // 轨道
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(left, cy - trackPx / 2f),
                    size = Size(spanPx, trackPx),
                    cornerRadius = CornerRadius(trackPx / 2f),
                )
                // 已选段
                val activeW = spanPx * p
                if (activeW > 0.5f) {
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(accentColor, endColor),
                            startX = left,
                            endX = right,
                        ),
                        topLeft = Offset(left, cy - trackPx / 2f),
                        size = Size(activeW.coerceAtLeast(trackPx), trackPx),
                        cornerRadius = CornerRadius(trackPx / 2f),
                    )
                }
                // 旋钮：按下放大 + 按速度果冻拉伸
                val cx = left + spanPx * p
                val grow = 1f + 0.12f * press.value.coerceIn(0f, 1f)
                val v = if (dragging) dragVelocityPx / thumbPx else fraction.velocity * spanPx / thumbPx
                val stretch = jellyStretch(v) * 0.6f
                val sx = ((1f + stretch) * grow).coerceAtLeast(0.3f)
                val sy = (jellyCrossScale(stretch) * grow).coerceAtLeast(0.3f)
                val baseR = thumbPx / 2f
                scale(sx, sy, pivot = Offset(cx, cy)) {
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.12f),
                        radius = baseR,
                        center = Offset(cx, cy + 1.dp.toPx()),
                    )
                    drawCircle(color = thumbColor, radius = baseR, center = Offset(cx, cy))
                    drawCircle(
                        color = accentColor,
                        radius = baseR - 2.dp.toPx(),
                        center = Offset(cx, cy),
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                }
            },
    )
}
