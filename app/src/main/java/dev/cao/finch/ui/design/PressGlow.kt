package dev.cao.finch.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 按压柔光（v0.37）：
 * 衰减曲线与「柔光跟手」的思路参考 mochi-compose（Apache-2.0），这里按 Finch 的主题与指针链重新实现。
 *
 * 按住玻璃面板 / 按钮时，以手指为中心亮起一团柔和的体积光，光心用带阻尼的弹簧追着手指跑，
 * 抬手后柔和散开；配合 [BlendMode.Plus] 叠加，不描边、不压暗文字。
 *
 * 与普通涟漪的区别：涟漪是「点击反馈」（半透明色块），这里是「光」（加亮）——
 * 中心最亮、到半径边缘自然衰减到 0，在深色/浅色/彩色玻璃上都能看出层次。
 *
 * 只读指针、不消费事件，可以和 clickable / selectable 叠在一起。
 */
@Stable
class PressGlowState internal constructor(private val scope: CoroutineScope) {
    internal val intensity = Animatable(0f)
    internal val radius = Animatable(0f, 0.01f)
    internal val center = Animatable(Offset.Zero, Offset.VectorConverter)

    private var intensityJob: Job? = null
    private var radiusJob: Job? = null
    private var centerJob: Job? = null

    /** 是否正在发光（供绘制阶段提前跳过） */
    val active: Boolean get() = intensity.value > 0.004f

    /** 按下：光心瞬移到手指位置，亮度与半径同时展开 */
    fun press(at: Offset, targetRadius: Float) {
        intensityJob?.cancel()
        radiusJob?.cancel()
        centerJob?.cancel()
        scope.launch(start = CoroutineStart.UNDISPATCHED) { center.snapTo(at) }
        radiusJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            radius.snapTo(targetRadius * 0.35f)
            radius.animateTo(targetRadius, glowSpring(damping = 1f, stiffness = 520f))
        }
        intensityJob = scope.launch {
            intensity.animateTo(1f, glowSpring(damping = 1f, stiffness = 720f))
        }
    }

    /** 手指移动：光心带阻尼地追过去（跟得比手指慢半拍，停下有轻微回弹） */
    fun moveTo(position: Offset) {
        centerJob?.cancel()
        centerJob = scope.launch {
            center.animateTo(
                position,
                glowSpring(damping = 0.78f, stiffness = 385f, visibility = Offset.VisibilityThreshold),
            )
        }
    }

    /** 抬手 / 取消：柔和收光 */
    fun release() {
        intensityJob?.cancel()
        intensityJob = scope.launch {
            intensity.animateTo(0f, glowSpring(damping = 1f, stiffness = 420f))
        }
    }

    /** 节点离屏或禁用时立即熄灭，避免残留常亮 */
    internal fun cancel() {
        intensityJob?.cancel()
        radiusJob?.cancel()
        centerJob?.cancel()
        scope.launch(start = CoroutineStart.UNDISPATCHED) { intensity.snapTo(0f) }
    }

    private fun <T> glowSpring(
        damping: Float,
        stiffness: Float,
        visibility: T? = null,
    ) = spring<T>(
        dampingRatio = damping,
        stiffness = stiffness,
        visibilityThreshold = visibility,
    )
}

/** 按压柔光的尺寸与颜色口径 */
object PressGlowDefaults {
    /** 小控件的光晕半径下限 */
    val MinRadius = 40.dp

    /** 大面积表面的光晕半径上限，避免整块发白 */
    val MaxRadius = 160.dp

    /**
     * 按元素大小算光晕半径：短边 × 1.2 + 长边 × 0.15，限制在 [MinRadius]..[MaxRadius]。
     * 主要看短边：又宽又矮的按钮光不会铺满整行；大面板封顶，不会整块发白。
     */
    fun radius(width: Float, height: Float, density: Density): Float = with(density) {
        val short = min(width, height)
        val long = max(width, height)
        (short * 1.2f + long * 0.15f).coerceIn(MinRadius.toPx(), MaxRadius.toPx())
    }

    /** 浅色 / 深色主题下的柔光颜色（alpha 即峰值权重） */
    fun color(dark: Boolean): Color =
        Color.White.copy(alpha = if (dark) 0.34f else 0.46f)
}

/** 柔光衰减：0.85·exp(−r³·1.6)，中心饱满、边缘完全融到 0，没有硬边 */
private const val GLOW_STOPS = 12
private const val GLOW_STEP = 0.16f
private const val GLOW_END = (GLOW_STOPS - 1) * GLOW_STEP
private const val GLOW_WEIGHT = 0.42f

private val glowPositions = FloatArray(GLOW_STOPS) { i -> (i * GLOW_STEP) / GLOW_END }
private val glowWeights = FloatArray(GLOW_STOPS) { i ->
    if (i == GLOW_STOPS - 1) {
        0f
    } else {
        val u = i * GLOW_STEP
        (0.85f * exp(-(u * u * u) * 1.6f)).coerceIn(0f, 1f)
    }
}

/**
 * 在 DrawScope 里画当前柔光。颜色只取 RGB，峰值亮度由 [PressGlowDefaults.color] 的 alpha 控制。
 * 读取 [PressGlowState] 的状态都在绘制阶段，动画每帧只重画、不重组。
 */
fun DrawScope.drawPressGlow(
    state: PressGlowState,
    color: Color = Color.White,
) {
    val amount = state.intensity.value
    if (amount <= 0.004f) return
    val glowRadius = state.radius.value.coerceAtLeast(1f)
    val peak = (color.alpha * amount * GLOW_WEIGHT).coerceIn(0f, 1f)
    if (peak <= 0.002f) return
    val stops = Array(GLOW_STOPS) { i ->
        glowPositions[i] to color.copy(alpha = glowWeights[i] * peak)
    }
    drawRect(
        brush = Brush.radialGradient(colorStops = stops, center = state.center.value, radius = glowRadius),
        blendMode = BlendMode.Plus,
    )
}

/** 创建并记住一处按压柔光状态（委托 [rememberCoroutineScope] 跑弹簧） */
@Composable
fun rememberPressGlowState(): PressGlowState {
    val scope = rememberCoroutineScope()
    return remember(scope) { PressGlowState(scope) }
}

/**
 * 监听按下 / 拖动 / 抬手，驱动 [state]。
 * 放在 Initial 阶段只读不消费：滚动容器里的点击、长按、子节点手势都不受影响。
 * 放在 clickable 之前即可（点击判定随意）。
 */
fun Modifier.finchPressGlow(
    state: PressGlowState,
    enabled: Boolean = true,
): Modifier = if (!enabled) {
    this
} else {
    composed {
        pointerInput(state) {
            awaitPointerEventScope {
                var active: PointerInputChange? = null
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val tracking = active
                    if (tracking == null) {
                        val down = event.changes.firstOrNull { it.pressed && !it.previousPressed }
                        if (down != null) {
                            active = down
                            state.press(
                                at = down.position,
                                targetRadius = PressGlowDefaults.radius(
                                    width = size.width.toFloat(),
                                    height = size.height.toFloat(),
                                    density = this,
                                ),
                            )
                        }
                    } else {
                        val change = event.changes.firstOrNull { it.id == tracking.id }
                        if (change == null || !change.pressed) {
                            active = null
                            state.release()
                        } else if (change.position != tracking.position) {
                            active = change
                            state.moveTo(change.position)
                        }
                    }
                }
            }
        }
    }
}
