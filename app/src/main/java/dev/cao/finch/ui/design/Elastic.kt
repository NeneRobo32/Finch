package dev.cao.finch.ui.design

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView

/**
 * 弹性形变工具（v0.38）：
 * 水滴 / 果冻拉伸、图标回弹、触感反馈，全部按 Finch 自己的动效口径实现。
 */

/** 速度 → 拉伸量：速度越快拉得越长，正向最快 +16%、反向最多 -10%，避免夸张失真 */
fun jellyStretch(velocity: Float): Float = (velocity * 0.045f).coerceIn(-0.10f, 0.16f)

/** 沿运动方向拉长时，另一方向按体积守恒收缩到多少 */
fun jellyCrossScale(stretch: Float): Float = 1f / (1f + stretch * 0.6f)

/**
 * 图标 / 小元素的点击回弹：触发值变化时先快速压到 (1 - depth)，再带一点过冲弹回 1。
 * 首次组合不触发；`null` / `false` 不触发。只在 graphicsLayer 上做，不触发重新测量。
 */
fun Modifier.finchBounce(trigger: Any?, depth: Float = 0.2f): Modifier = composed {
    val scale = remember { Animatable(1f) }
    var lastTrigger by remember { mutableStateOf<Any?>(null) }
    var initialized by remember { mutableStateOf(false) }
    LaunchedEffect(trigger) {
        if (!initialized) {
            initialized = true
            lastTrigger = trigger
            return@LaunchedEffect
        }
        if (trigger == null || trigger == false || trigger == lastTrigger) return@LaunchedEffect
        lastTrigger = trigger
        scale.animateTo(1f - depth.coerceIn(0f, 0.5f), tween(70))
        scale.animateTo(1f, FinchMotion.bounce())
    }
    graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/** 应用内触感类型：轻刻度（分段/滑杆经过）、确认（开/关、切换）、长按 */
enum class FinchHaptic { Tick, Confirm, LongPress }

@Composable
fun rememberFinchHaptics(): (FinchHaptic) -> Unit {
    val view = LocalView.current
    return remember(view) {
        { kind ->
            val constant = when (kind) {
                FinchHaptic.Tick -> HapticFeedbackConstants.CLOCK_TICK
                FinchHaptic.Confirm -> if (Build.VERSION.SDK_INT >= 30) {
                    HapticFeedbackConstants.CONFIRM
                } else {
                    HapticFeedbackConstants.VIRTUAL_KEY
                }
                FinchHaptic.LongPress -> HapticFeedbackConstants.LONG_PRESS
            }
            view.performHapticFeedback(constant)
        }
    }
}

/** 不做无害的视图引用，方便测试里显式换掉触感 */
internal fun View.tryPerformHaptic(constant: Int) {
    performHapticFeedback(constant)
}
