package dev.cao.finch.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.cao.finch.ui.theme.FinchShapes
import dev.cao.finch.ui.theme.finchBundle
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlinx.coroutines.launch

/** 一条应用内提示的数据快照；每次 [FinchToastState.show] 生成新的 id 以便重启倒计时与动画。 */
data class FinchToastData(
    val id: Int,
    val title: String,
    val message: String? = null,
    val icon: ImageVector? = null,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
    val durationMillis: Long = 2400L,
)

/**
 * 应用内通知状态（v0.38）：全 App 共享一份，放在 [FinchAppScaffold] 根部的 CompositionLocal 里。
 * 新提示会替换正在显示的提示并重新计时。
 */
@Stable
class FinchToastState {
    var current by mutableStateOf<FinchToastData?>(null)
        private set

    private var nextId = 0

    fun show(
        message: String,
        title: String = message,
        icon: ImageVector? = null,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        durationMillis: Long = 2400L,
    ) {
        nextId += 1
        current = FinchToastData(
            id = nextId,
            title = title,
            message = message,
            icon = icon,
            actionLabel = actionLabel,
            onAction = onAction,
            durationMillis = durationMillis,
        )
    }

    fun dismiss() {
        current = null
    }
}

val LocalFinchToast = compositionLocalOf<FinchToastState?> { null }

@Composable
fun rememberFinchToastState(): FinchToastState = remember { FinchToastState() }

/**
 * 顶部玻璃横幅通知：
 * - 从状态栏下沿滑入，带回弹；停留 [FinchToastData.durationMillis] 后自动收起。
 * - 按住横幅暂停倒计时（松手继续）；向上滑可提前收起。
 * - 轻点横幅执行动作（有 [FinchToastData.onAction] 时）或收起。
 */
@Composable
fun FinchToastHost(
    state: FinchToastState,
    modifier: Modifier = Modifier,
) {
    val presence = remember { Animatable(0f) }
    val drag = remember { Animatable(0f) }
    var shown by remember { mutableStateOf<FinchToastData?>(null) }
    var held by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val offY = with(density) { 120.dp.toPx() }
    val dismissDy = with(density) { 56.dp.toPx() }

    LaunchedEffect(state.current) {
        val target = state.current
        if (target != null) {
            shown = target
            drag.animateTo(0f, FinchMotion.control())
            presence.animateTo(1f, FinchMotion.bounce())
        } else {
            presence.animateTo(0f, FinchMotion.settle())
            if (state.current == null) shown = null
        }
    }

    val data = shown ?: return
    // 倒计时：按住时暂停；被新提示替换时这个 effect 自动取消
    LaunchedEffect(data.id) {
        var left = data.durationMillis
        while (left > 0L) {
            delay(50)
            if (!held) left -= 50
        }
        if (state.current?.id == data.id) state.dismiss()
    }

    Box(
        modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 8.dp, start = 12.dp, end = 12.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        val action = data.onAction
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .graphicsLayer {
                    val p = presence.value.coerceIn(0f, 1.2f)
                    val enter = (1f - p).coerceAtLeast(0f)
                    translationY = drag.value - enter * offY
                    alpha = p.coerceIn(0f, 1f)
                    val s = 0.92f + 0.08f * p.coerceIn(0f, 1f)
                    scaleX = s
                    scaleY = s
                }
                .pointerInput(data.id) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        held = true
                        var dragging = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val dy = change.position.y - down.position.y
                                if (!dragging && abs(dy) > viewConfiguration.touchSlop) dragging = true
                                if (dragging) {
                                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                        drag.snapTo(minOf(0f, dy))
                                    }
                                    change.consume()
                                }
                            }
                        } finally {
                            held = false
                        }
                        if (dragging) {
                            if (drag.value < -dismissDy) {
                                state.dismiss()
                            } else {
                                scope.launch { drag.animateTo(0f, FinchMotion.control()) }
                            }
                        }
                    }
                },
            style = GlassStyle.Chrome,
            shape = FinchShapes.card,
            onClick = {
                if (action != null) action() else state.dismiss()
            },
        ) {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val scheme = MaterialTheme.colorScheme
                Box(
                    Modifier
                        .size(36.dp)
                        .background(
                            scheme.primary.copy(alpha = if (finchBundle().isDark) 0.22f else 0.14f),
                            FinchShapes.thumb,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = data.icon ?: Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = data.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val message = data.message
                    if (!message.isNullOrEmpty() && message != data.title) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                val actionLabel = data.actionLabel
                if (actionLabel != null) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = finchBundle().accentText,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
