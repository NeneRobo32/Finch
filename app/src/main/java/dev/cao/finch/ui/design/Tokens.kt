package dev.cao.finch.ui.design

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/**
 * Finch 设计变量（2026-10 UI 重构）。
 *
 * 目标：全 App 只认这一份间距 / 动效 / 圆角口径，屏幕里不再出现零散的 dp 与 spring 参数。
 * 圆角统一在 [dev.cao.finch.ui.theme.FinchShapes]（连续曲率），这里只放间距与动效。
 */
object FinchSpace {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp

    /** 屏幕左右留白（所有 tab 页统一） */
    val screen = 18.dp

    /** 悬浮底栏 + 导航栏占位：所有可滚动页面底部统一让位，最后一张卡不会被压住 */
    val bottomBarClearance = 132.dp

    /** FAB 距底距离：压在底栏上方一指，跟 [bottomBarClearance] 同一个基准，别再写 108.dp */
    val fabOffset = bottomBarClearance - 24.dp

    /** Snackbar 距底距离：底栏之上再让出一条，免得被 FAB 和底栏夹住 */
    val snackbarClearance = bottomBarClearance + 40.dp

    /** 悬浮按钮直径：列表底部要给 FAB 留出的额外高度 */
    val fabSize = 56.dp
}

/**
 * 动效口径（Material 3 Expressive 思路）：
 * - press：按下即收紧，抬起回弹，不抢注意力；
 * - enter：列表/卡片入场，轻微过冲；
 * - page：页面级转场，几乎不过冲，避免晕；
 * - settle：数值/尺寸变化，快速到位；
 * - bouncy：强调时刻（计时中、通关彩带前的 hero）才用。
 *
 * 2026-12 统一节奏：所有档位都读 [current]（设置 → 实验性功能 → 动画速度）。
 * 弹簧的刚度按档位线性放大，
 * 淡入淡出/尺寸补间这类**时长型**动效一律走 [ms]，不再在屏幕里散写 tween(160) 之类字面量。
 * 换档位只改倍率，各处的相对快慢关系保持不变，所以「优雅」下整页是同一套呼吸，
 * 而不是只有设置页好看。
 */
object FinchMotion {
    /**
     * 当前档位，默认「优雅」（预览画廊、单元测试没初始化时也是一套自洽的手感，
     * 不会退化成 0 时长）。底层是 snapshot state：设置页切换档位后，
     * 所有读过它的可组合项都会重组，立刻换上新节奏，不需要重启页面。
     *
     * 初值由 MainActivity 在 setContent 之前从 SettingsStore 写入（不在组合期写入，
     * 避免「组合中写状态」引发的额外重组）。
     */
    var current: FinchAnimationSpeed by mutableStateOf(FinchAnimationSpeed.ELEGANT)

    /** 基准毫秒 → 当前档位毫秒（唯一换算入口，见 [scaledMillis]） */
    fun ms(baseMs: Int): Int = scaledMillis(baseMs, current)

    /** 弹簧刚度按档位缩放：倍率越小越「快」 */
    private fun stiffness(base: Float): Float = base / current.timeScale

    fun <T> press(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.78f, stiffness = stiffness(900f))

    fun <T> enter(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.88f, stiffness = stiffness(480f), visibilityThreshold = null)

    fun <T> page(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.9f, stiffness = stiffness(360f), visibilityThreshold = null)

    fun <T> settle(): FiniteAnimationSpec<T> =
        spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = stiffness(Spring.StiffnessMediumLow),
        )

    fun <T> bouncy(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.6f, stiffness = stiffness(260f), visibilityThreshold = null)

    /** 带一点俏皮过冲的短弹：数字换值、封面放大到位这类「咔」一下就结束的变化 */
    fun <T> pop(): FiniteAnimationSpec<T> =
        spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = stiffness(Spring.StiffnessMedium),
        )

    /** IntOffset 页面转场用（spring 的 visibilityThreshold 对 IntOffset 无意义，置空） */
    fun pageOffset(): FiniteAnimationSpec<androidx.compose.ui.unit.IntOffset> =
        spring(dampingRatio = 0.9f, stiffness = stiffness(360f), visibilityThreshold = null)

    // ---- 时长型动效的基准表（屏幕里一律写 FinchMotion.ms(BASE_*)，不写死毫秒）----

    /** 折叠分组展开：主力动效，撑起「别的地方都太快」的那一档 */
    const val BASE_EXPAND = 220

    /** 折叠分组收起：比展开略快，收是「让开」不是「表演」 */
    const val BASE_COLLAPSE = 170

    /** 淡入（与位移/尺寸同屏时用，比位移略快） */
    const val BASE_FADE_IN = 180

    /** 淡出 */
    const val BASE_FADE_OUT = 130

    /** 页面转场：退出侧位移 */
    const val BASE_PAGE_OUT = 220

    /** 页面转场：内容位移（详情页横滑等） */
    const val BASE_PAGE_SLIDE = 200

    /** 强调型进场（数字翻动、榜单换周） */
    const val BASE_EMPHASIS = 260
}

/**
 * 统一点击反馈：光泽涟漪 + 按压缩放（0.97）。
 * 与 [androidx.compose.foundation.clickable] 用法一致，长按可选。
 */
fun Modifier.finchClickable(
    enabled: Boolean = true,
    role: Role? = null,
    onClickLabel: String? = null,
    onLongClickLabel: String? = null,
    interactionSource: MutableInteractionSource? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
): Modifier = composed {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    // 保留 graphicsLayer（按压/抬手时切换 modifier 链会重置手势），但把 State 的读取
    // 留在绘制阶段：弹簧每帧只失效图层，不再让整个点击链逐帧重组。
    val scale = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = FinchMotion.press(),
        label = "finchPress",
    )
    this
        .graphicsLayer {
            val value = scale.value
            scaleX = value
            scaleY = value
        }
        .then(
            if (onLongClick != null) {
                Modifier.combinedClickable(
                    enabled = enabled,
                    onClickLabel = onClickLabel,
                    role = role,
                    onLongClickLabel = onLongClickLabel,
                    onLongClick = onLongClick,
                    onClick = onClick,
                    interactionSource = source,
                    indication = ripple(),
                )
            } else {
                Modifier.combinedClickable(
                    enabled = enabled,
                    onClickLabel = onClickLabel,
                    role = role,
                    onClick = onClick,
                    interactionSource = source,
                    indication = ripple(),
                )
            }
        )
}
