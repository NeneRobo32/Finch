package dev.cao.finch.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.cao.finch.ui.theme.finchBundle
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * 开关（v0.38 重做）：胶囊轨道 + 白色旋钮。
 *
 * - 点击切换或左右拖动：旋钮按速度做果冻拉伸（沿运动方向拉长、横向按体积收缩），
 *   到位后弹簧落定；按下时旋钮略微放大。
 * - 轨道颜色随旋钮实时位置在关/开色之间连续插值，不是到点突变。
 * - 触感：越过中线时轻刻度，切换完成确认。
 */
@Composable
fun FinchSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberFinchHaptics()
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(if (checked) 1f else 0f) }
    var dragging by remember { mutableStateOf(false) }
    var press by remember { mutableStateOf(false) }
    val currentChecked by rememberUpdatedState(checked)
    val currentOnCheckedChange by rememberUpdatedState(onCheckedChange)
    val pressAnim by animateFloatAsState(
        targetValue = if (press || dragging) 1f else 0f,
        animationSpec = FinchMotion.pressDown(),
        label = "switchPress",
    )

    val trackW = 52.dp
    val trackH = 32.dp
    val thumbSize = 26.dp
    val pad = 3.dp
    val density = LocalDensity.current
    val padPx = with(density) { pad.toPx() }
    val travelPx = with(density) { (trackW - thumbSize - pad * 2).toPx() }
    val thumbPx = with(density) { thumbSize.toPx() }
    val offTrack = scheme.surfaceVariant.copy(alpha = 0.9f)
    val onTrack = scheme.primary
    val outline = scheme.outline.copy(alpha = 0.25f)
    val thumbColor = if (finchBundle().isDark) Color(0xFFF2F4F3) else Color.White

    // 外部状态变化（含点击切换后）滑到目标位置
    LaunchedEffect(checked) {
        if (!dragging) {
            progress.animateTo(if (checked) 1f else 0f, FinchMotion.control())
        }
    }

    Box(
        modifier
            .size(trackW, trackH)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .drawBehind {
                val p = progress.value.coerceIn(0f, 1f)
                drawRoundRect(
                    color = lerp(offTrack, onTrack, p),
                    cornerRadius = CornerRadius(size.height / 2f),
                )
                val borderAlpha = (1f - p) * outline.alpha
                if (borderAlpha > 0.01f) {
                    drawRoundRect(
                        color = outline.copy(alpha = borderAlpha),
                        cornerRadius = CornerRadius(size.height / 2f),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }
            .pointerInput(enabled, travelPx) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    press = true
                    val startProgress = progress.value
                    var dragged = false
                    var crossed = startProgress >= 0.5f
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                val target = if (dragged) {
                                    if (progress.value >= 0.5f) 1f else 0f
                                } else {
                                    if (currentChecked) 0f else 1f
                                }
                                val newChecked = target == 1f
                                if (newChecked != currentChecked || !dragged) {
                                    haptics(FinchHaptic.Confirm)
                                    currentOnCheckedChange(newChecked)
                                }
                                dragging = false
                                press = false
                                scope.launch { progress.animateTo(target, FinchMotion.control()) }
                                change.consume()
                                break
                            }
                            val dx = change.position.x - down.position.x
                            if (!dragged && abs(dx) > viewConfiguration.touchSlop) {
                                dragged = true
                                dragging = true
                            }
                            if (dragged) {
                                val p = (startProgress + dx / travelPx).coerceIn(0f, 1f)
                                scope.launch(start = CoroutineStart.UNDISPATCHED) { progress.snapTo(p) }
                                val nowCrossed = p >= 0.5f
                                if (nowCrossed != crossed) {
                                    crossed = nowCrossed
                                    haptics(FinchHaptic.Tick)
                                }
                                change.consume()
                            }
                        }
                    } finally {
                        press = false
                        dragging = false
                    }
                }
            }
            .semantics {
                role = Role.Switch
                toggleableState = ToggleableState(checked)
                if (!enabled) disabled()
                onClick(label = null) {
                    if (enabled) {
                        haptics(FinchHaptic.Confirm)
                        currentOnCheckedChange(!currentChecked)
                    }
                    enabled
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .offset { IntOffset((padPx + progress.value * travelPx).roundToInt(), 0) }
                .size(thumbSize)
                .graphicsLayer {
                    val v = progress.velocity * travelPx / thumbPx
                    val stretch = jellyStretch(v) * 0.6f
                    val grow = 1f + 0.10f * pressAnim
                    scaleX = (1f + stretch).coerceAtLeast(0.3f) * grow
                    scaleY = jellyCrossScale(stretch).coerceAtLeast(0.3f) * grow
                    shape = CircleShape
                    shadowElevation = 2.dp.toPx()
                    clip = true
                }
                .background(thumbColor, CircleShape),
        )
    }
}
