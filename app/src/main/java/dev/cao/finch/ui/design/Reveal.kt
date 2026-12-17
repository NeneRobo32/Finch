package dev.cao.finch.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay

/**
 * 进场动画：淡入 + 上浮 + 轻微放大，按序号依次错开。
 *
 * 「每次出现都播」：状态用 remember（不是 rememberSaveable）记账，所以
 * · LazyColumn 里滚出屏幕被回收的卡片，滑回来时会重新播一次；
 * · 切换 tab 回来后也会重新播。
 * 这正是想要的「下滑页面，新出现的卡片自己浮现」。
 *
 * 幅度是刻意做大的（上浮 [ENTER_OFFSET_Dp]dp + 从 [ENTER_SCALE] 放大到 1）：
 * 幅度小了在手机上几乎看不出来，等于没加。用 bouncy 弹簧收尾，落下时有一点回弹，
 * 卡片像被「放」到页面上而不是淡出来。
 *
 * ## 错开的序号怎么来（2026-12 修正）
 *
 * 以前靠调用方自己传 order：只有设置页老老实实写了 0..5，别的页全用默认 0，
 * 结果就是「设置页一张张浮现，其它页整批同时弹出」——同一个 App 两种进场。
 *
 * 现在只有列表滚动这种「本来就在依次出现」的场景才显式传 order；整页铺开的场景
 * 一律不用管，[FinchEnterScope] 会在内容里按出现顺序自动发号：
 *
 * ```
 * FinchEnterScope {
 *     FinchCard(...)      // 序号 0
 *     FinchCard(...)      // 序号 1
 *     UpcomingCard(...)   // 序号 2
 * }
 * ```
 *
 * 分组容器（[FinchCollapsibleGroup]、[FinchSheet]）会把内部消耗成**一个**序号，
 * 所以设置页展开一个分组时，组内卡片仍是一起出现——展开本身已经有高度/淡入补间了。
 *
 * 动画全部落在 graphicsLayer 上，不触发重新测量，滚动时不掉布局。
 */
fun Modifier.finchEnter(
    order: Int? = null,
    enabled: Boolean = true,
    /** 每张卡之间的错开延迟（毫秒） */
    step: Long = 60L,
): Modifier = composed {
    if (!enabled) return@composed this

    // 没显式给序号就从当层 [FinchEnterScope] 领一个（领不到 = 0，一起出现）
    val slot = LocalFinchEnterSlot.current
    // remember 只算一次：卡片自己什么时候领的号就定下来了，不会因为重组而变
    val effectiveOrder = remember(slot) { resolveEnterOrder(order, slot) }

    var shown by remember { mutableStateOf(false) }
    // translationY 的单位是像素，所以要按当前密度换算，不能写死 dp 数值
    val enterOffsetPx = with(LocalDensity.current) { ENTER_OFFSET_Dp.dp.toPx() }
    // 从透明态起步：进入组合后立刻置位，由 animateFloatAsState 补间到终态。
    // 延迟写在协程里而不是动画 spec 里，这样被打断时也不会停在半透明。
    // 错开延迟也跟随动画速度档位：快速档下 60ms×10 的排队会显得拖沓，
    // 档位本来就是「整体快慢」，不该只快动画、不错开。
    val scaledStep = FinchMotion.ms(step.toInt())
    LaunchedEffect(Unit) {
        val index = staggerIndex(effectiveOrder)
        // 跟随系统「移除动画」设置：系统动画倍率为 0 时不能还先藏 0–600ms 再突然出现。
        // Recomposer 会把 MotionDurationScale 放进效果协程的上下文里。
        val systemScale = currentCoroutineContext()[MotionDurationScale]?.scaleFactor ?: 1f
        val waitMs = index * scaledStep.toLong()
        if (waitMs > 0L && systemScale > 0f) {
            delay((waitMs * systemScale).toLong())
        }
        shown = true
    }

    val enterSpec = FinchMotion.bouncy<Float>()
    // 注意：局部名不能叫 alpha/scaleX 之类，否则在 graphicsLayer 的作用域里
    // 会被同名的接收者成员遮蔽（隐式接收者优先级高于外层局部变量）
    val alphaAnim by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = enterSpec,
        label = "finchEnterAlpha",
    )
    val offsetAnim by animateFloatAsState(
        targetValue = if (shown) 0f else enterOffsetPx,
        animationSpec = enterSpec,
        label = "finchEnterOffset",
    )
    val scaleAnim by animateFloatAsState(
        targetValue = if (shown) 1f else ENTER_SCALE,
        animationSpec = enterSpec,
        label = "finchEnterScale",
    )

    this.graphicsLayer {
        alpha = alphaAnim
        translationY = offsetAnim
        scaleX = scaleAnim
        scaleY = scaleAnim
    }
}

/**
 * 同层错开发号器：被 [FinchEnterScope] 的每个直接子节点共享，按出现顺序发号。
 *
 * 「直接子节点」由 Compose 的组合顺序决定——[finchEnter] 在节点组合时领号，
 * 所以同一层里的卡片拿到 0、1、2…；内容换了（比如列表从空变满）会重新领。
 */
class FinchEnterSlots {
    private var counter = 0

    /** 首帧那一批还在组合中：这期间领号才排队 */
    internal var bursting: Boolean = true

    /** 领号；不在首帧批次里就返回 0（后来的卡片不排队，免得滚到后面延迟越来越大） */
    internal fun next(): Int = if (bursting) counter++ else 0
}

/**
 * 解析一张卡片最终用第几号出场（纯函数，单测直接调）。
 *
 * - 调用方显式给了序号 → 就用它，且**不消耗**作用域名额；
 * - 否则向外层作用域领一个；没有作用域 → 0（一起出现）。
 *
 * 这条链上踩过两次坑，所以单独抽出来测：`FinchCard` 曾把 null 补成 0
 * （把作用域发的号吞掉，整页一起弹出），`FinchCollapsibleGroup` 曾把
 * null 当成「不加动画」（设置页干脆没进场）。
 */
internal fun resolveEnterOrder(explicit: Int?, slot: FinchEnterSlots?): Int =
    explicit ?: slot?.next() ?: 0

/** 序号上限对应的延迟：超过 [MAX_STAGGER] 就不再往后排 */
internal fun staggerIndex(raw: Int): Int = raw.coerceIn(0, MAX_STAGGER)

/**
 * 当前层的发号器。为 null 表示「不参与发号」：
 * [finchEnter] 退回序号 0，也就是和同层其它卡片一起出现。
 */
private val LocalFinchEnterSlot = compositionLocalOf<FinchEnterSlots?> { null }

/**
 * 给一段整页铺开的内容自动错开进场序号。
 *
 * 只在「一批卡片同时出现」的那一层用一次；卡片内部、列表 item 里不要再嵌套，
 * 否则嵌套层的序号又从 0 开始，错开会重叠。列表滚动本来就在依次出现，不用包。
 */
@Composable
fun FinchEnterScope(content: @Composable () -> Unit) {
    val slots = remember { FinchEnterSlots() }
    // 只在**首帧那一批**里发号：整页铺开的卡片都在这一批组合完成，依次拿 0、1、2…；
    // 首帧之后才组合出来的卡片（LazyColumn 往下滚、异步数据到位）一律拿 0，
    // 既不排队也不延迟——否则滚到第 20 张时它要等 20×60ms，像卡住。
    LaunchedEffect(slots) {
        androidx.compose.runtime.withFrameNanos { }
        slots.bursting = false
    }
    CompositionLocalProvider(LocalFinchEnterSlot provides slots) {
        content()
    }
}

/**
 * 分组容器用：把 [content] 里所有 [finchEnter] 折叠成**一个**序号，
 * 让整个分组作为一张卡片参与外层的错开，而不是把组内内容拆成慢动作排练。
 *
 * 做法是把发号器换成 null——组内卡片领不到号，全部按 0 一起出现；
 * 外层已经把「这一组」算作一个槽位了（容器自己带 [finchEnter]）。
 */
@Composable
internal fun FinchEnterGrouped(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalFinchEnterSlot provides null) {
        content()
    }
}

/** 起点在下方多少 dp 处 */
private const val ENTER_OFFSET_Dp = 42f

/** 起点缩放：0.88 = 从「小一圈」放到原尺寸，比 0.95 明显得多 */
private const val ENTER_SCALE = 0.88f

/** 错开上限：再靠后的卡片也一起进场，不让长列表等太久 */
internal const val MAX_STAGGER = 10
