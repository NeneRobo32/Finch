package dev.cao.finch.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.cao.finch.ui.theme.FinchShapes
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * 分段控件（v0.38 重做）：胶囊玻璃轨道 + 果冻滑块。
 *
 * - 轻点切换：滑块按 0.34s 弹簧滑过去，前沿先到、后沿慢半拍（[FinchMotion.trail]），
 *   移动过程中拉长变薄，到位收回成单块胶囊——像一滴被拉长的水银。
 * - 按住拖动：手指在轨道上滑过每一段，滑块跟手、文字实时交叉变粗，越过分段轻震一下。
 * - 选中与未选中的文字用双层叠放做字重/颜色连续过渡，而不是瞬切。
 */
@Composable
fun <T> FinchSegmented(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    val n = options.size
    val scheme = MaterialTheme.colorScheme
    val selectedIndex = options.indexOf(selected).coerceAtLeast(0)
    val haptics = rememberFinchHaptics()
    val scope = rememberCoroutineScope()
    val heightScale = LocalDensity.current.fontScale.coerceIn(1f, 2f)
    val trackHeight = 46.dp * heightScale
    val padPx = with(LocalDensity.current) { 4.dp.toPx() }

    val front = remember { Animatable(selectedIndex.toFloat()) }
    val back = remember { Animatable(selectedIndex.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    var press by remember { mutableStateOf(false) }
    val currentSelected by rememberUpdatedState(selectedIndex)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentOptions by rememberUpdatedState(options)

    LaunchedEffect(selectedIndex) {
        if (!dragging) {
            scope.launch { front.animateTo(selectedIndex.toFloat(), FinchMotion.control()) }
            scope.launch { back.animateTo(selectedIndex.toFloat(), FinchMotion.trail()) }
        }
    }

    val gradStart = scheme.primary
    val gradEnd = lerp(scheme.primary, scheme.tertiary, 0.3f)

    InsetSurface(shape = FinchShapes.pill) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .pointerInput(n) {
                    if (n <= 1) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val innerWidth = (size.width - padPx * 2f).coerceAtLeast(1f)
                        val cell = innerWidth / n
                        val startX = down.position.x
                        var draggingNow = false
                        var lastIndex = ((down.position.x - padPx) / cell).coerceIn(0f, (n - 1).toFloat()).roundToInt()
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            val dx = change.position.x - startX
                            if (!draggingNow && abs(dx) > viewConfiguration.touchSlop) {
                                draggingNow = true
                                dragging = true
                                press = true
                            }
                            if (draggingNow) {
                                val frac = ((change.position.x - padPx) / cell).coerceIn(0f, (n - 1).toFloat())
                                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    front.snapTo(frac)
                                    back.snapTo(frac)
                                }
                                val nearest = frac.roundToInt()
                                if (nearest != lastIndex) {
                                    lastIndex = nearest
                                    haptics(FinchHaptic.Tick)
                                }
                                change.consume()
                            }
                            if (!change.pressed) {
                                if (draggingNow) {
                                    val target = ((change.position.x - padPx) / cell)
                                        .coerceIn(0f, (n - 1).toFloat())
                                        .roundToInt()
                                    dragging = false
                                    press = false
                                    scope.launch { front.animateTo(target.toFloat(), FinchMotion.control()) }
                                    scope.launch { back.animateTo(target.toFloat(), FinchMotion.trail()) }
                                    if (target != currentSelected) {
                                        haptics(FinchHaptic.Confirm)
                                        currentOnSelect(currentOptions[target])
                                    }
                                }
                                break
                            }
                        }
                    }
                }
                .padding(4.dp)
                .drawBehind {
                    val lo = min(front.value, back.value).coerceIn(0f, (n - 1).toFloat())
                    val hi = max(front.value, back.value).coerceIn(0f, (n - 1).toFloat())
                    val cell = size.width / n
                    val left = lo * cell
                    val right = (hi + 1f) * cell
                    val grow = if (dragging || press) 1.05f else 1f
                    val cy = size.height / 2f
                    val cx = (left + right) / 2f
                    val mx = (right - left) / 2f
                    val my = (size.height / 2f) * grow
                    // 用圆角矩形近似 G2 胶囊；移动中纵向略膨胀、横向拉长
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(gradStart, gradEnd),
                            startX = left,
                            endX = right,
                        ),
                        topLeft = Offset(cx - mx, cy - my),
                        size = Size(right - left, my * 2f),
                        cornerRadius = CornerRadius(min(mx, my)),
                    )
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(Modifier.fillMaxSize().selectableGroup()) {
                options.forEachIndexed { index, option ->
                    val isSelected = index == selectedIndex
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(FinchShapes.pill)
                            .selectable(
                                selected = isSelected,
                                role = Role.Tab,
                                interactionSource = null,
                                indication = null,
                                onClick = {
                                    if (!isSelected) {
                                        haptics(FinchHaptic.Confirm)
                                        onSelect(option)
                                    }
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        // 选中进度：滑块中心离本段越近越接近 1（供字重/颜色连续过渡）
                        val text = label(option)
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = text,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onPrimary,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.graphicsLayer {
                                    val p = (1f - abs(front.value.coerceIn(0f, (n - 1).toFloat()) - index.toFloat()))
                                        .coerceIn(0f, 1f)
                                    alpha = p
                                },
                            )
                            Text(
                                text = text,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.graphicsLayer {
                                    val p = (1f - abs(front.value.coerceIn(0f, (n - 1).toFloat()) - index.toFloat()))
                                        .coerceIn(0f, 1f)
                                    alpha = 1f - p
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
