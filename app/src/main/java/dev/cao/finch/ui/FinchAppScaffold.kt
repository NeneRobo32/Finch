package dev.cao.finch.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dev.cao.finch.ui.design.FinchBackdrop
import dev.cao.finch.ui.design.FinchIcons
import dev.cao.finch.ui.design.FinchBottomBar
import dev.cao.finch.ui.design.FinchMotion
import dev.cao.finch.ui.design.FinchSpace
import dev.cao.finch.ui.design.FinchToastHost
import dev.cao.finch.ui.design.FinchTab
import dev.cao.finch.ui.design.LocalFinchBackdrop
import dev.cao.finch.ui.design.LocalFinchToast
import dev.cao.finch.ui.design.rememberFinchToastState
import dev.cao.finch.ui.gamedetail.PlatinumCelebrationOverlay
import dev.cao.finch.ui.theme.AnimationSpeedState
import dev.cao.finch.ui.theme.BackgroundState
import dev.cao.finch.ui.theme.BackgroundStyle
import dev.cao.finch.ui.theme.FinchThemeState
import dev.cao.finch.ui.theme.GlassState
import dev.cao.finch.ui.theme.ThemeState

/**
 * 底部五个 tab。图标选中态用实心、未选中用描边，和底栏的玻璃胶囊一起形成层级。
 * v0.29.1：愿望单不再是独立 tab，改成日程页里的子视图（点「愿望单」条进入）。
 */
enum class Tab(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val selectedIcon: androidx.compose.ui.graphics.vector.ImageVector) {
    Home("主页", FinchIcons.Home, FinchIcons.HomeSelected),
    Upcoming("日程", FinchIcons.Calendar, FinchIcons.CalendarSelected),
    History("记录", FinchIcons.History, FinchIcons.HistorySelected),
    Stats("总结", FinchIcons.Chart, FinchIcons.ChartSelected),
    Import("设置", FinchIcons.Settings, FinchIcons.SettingsSelected),
}

/**
 * 应用外壳（2026-10 UI 重构）：
 * ① 静态氛围背景层（唯一被玻璃采样的层，滚动/动画不闪）
 * ② 内容层（五 tab 交叉淡入，各屏自己处理状态栏 insets）
 * ③ 悬浮玻璃底栏（颜色跟主题走）
 * ④ 通过 [LocalFinchBackdrop] 把采样源下发给所有 GlassSurface，屏幕不再手动传 backdrop。
 */
@Composable
fun FinchAppScaffold(
    viewModel: FinchViewModel = viewModel(),
    addViewModel: AddGameViewModel = viewModel(),
    themeState: ThemeState? = null,
    finchThemeState: FinchThemeState? = null,
    glassState: GlassState? = null,
    animationSpeedState: AnimationSpeedState? = null,
    backgroundState: BackgroundState? = null,
    initialGameId: Long? = null,
    initialGameToken: Long = -1L,
    onInitialGameConsumed: () -> Unit = {},
) {
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    BackHandler(enabled = tab != Tab.Home) { tab = Tab.Home }

    // v0.38：底栏随正文滚动收起。正文向下滚过阈值 → 整条底栏缩成当前 tab 的圆形玻璃钮；
    // 向上滚一点、切换 tab 或点圆钮都会展开。滚动事件由内容层统一拦截（任何 tab 里的列表都能触发）。
    val dockCollapse = remember { Animatable(0f) }
    val dockScope = rememberCoroutineScope()
    var dockCollapsed by remember { mutableStateOf(false) }
    val dockThreshold = with(LocalDensity.current) { 30.dp.toPx() }
    fun expandDock() {
        if (dockCollapsed) dockCollapsed = false
        if (dockCollapse.value != 0f || dockCollapse.targetValue != 0f) {
            dockScope.launch { dockCollapse.animateTo(0f, FinchMotion.page()) }
        }
    }
    LaunchedEffect(tab) { expandDock() }
    val dockScrollConnection = remember(dockScope, dockThreshold) {
        object : NestedScrollConnection {
            private var accumulated = 0f
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                val dy = consumed.y
                if (dy == 0f) return Offset.Zero
                if (accumulated != 0f && (accumulated > 0f) != (dy > 0f)) accumulated = 0f
                accumulated += dy
                // consumed.y < 0：正文向下滚动（手指上滑）→ 收起；> 0：回滚 → 展开
                if (!dockCollapsed && accumulated < -dockThreshold) {
                    dockCollapsed = true
                    dockScope.launch { dockCollapse.animateTo(1f, FinchMotion.page()) }
                } else if (dockCollapsed && accumulated > dockThreshold) {
                    dockCollapsed = false
                    dockScope.launch { dockCollapse.animateTo(0f, FinchMotion.page()) }
                }
                return Offset.Zero
            }
        }
    }
    // 两个采样源：
    // · backgroundBackdrop 只录静态氛围光，给卡片玻璃用（卡片在内容层里，若也采样内容层会自采样递归）
    // · glassBackdrop = 氛围光 + 内容层，只给底栏用，这样底栏能真正透出滚动到它身后的卡片
    val backgroundBackdrop = rememberLayerBackdrop()
    val contentBackdrop = rememberLayerBackdrop()
    val glassBackdrop = rememberCombinedBackdrop(backgroundBackdrop, contentBackdrop)
    val toastState = rememberFinchToastState()

    CompositionLocalProvider(
        LocalFinchBackdrop provides backgroundBackdrop,
        LocalFinchToast provides toastState,
    ) {
        Box(Modifier.fillMaxSize()) {
            // ① 背景层：玻璃的采样源。换背景 = 换玻璃下面透出来的东西，
            //    所以自定义图片/粒子星空都挂在这一层（静态一帧，采样不会逐帧重录）
            Box(
                Modifier
                    .fillMaxSize()
                    .layerBackdrop(backgroundBackdrop),
            ) {
                FinchBackdrop(
                    style = backgroundState?.style ?: BackgroundStyle.AURORA,
                    imagePath = backgroundState?.imagePath.orEmpty(),
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // ② 内容层
            Box(
                Modifier
                    .fillMaxSize()
                    .nestedScroll(dockScrollConnection)
                    .layerBackdrop(contentBackdrop),
            ) {
                // 每个 Tab 一棵独立的保存树：切走再切回来，列表滚动位置、展开状态、
                // 搜索框内容都还在（原来每次切 Tab 都从零重建，等于把用户的位置丢了）。
                val saveableStateHolder = rememberSaveableStateHolder()
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        // v0.38：深景淡入换页——旧页轻缩淡出，新页自 95% 舒展并淡入
                        (fadeIn(FinchMotion.page<Float>()) + scaleIn(
                            animationSpec = FinchMotion.page<Float>(),
                            initialScale = 0.95f,
                            transformOrigin = TransformOrigin(0.5f, 0.45f),
                        )) togetherWith
                            (fadeOut(tween(FinchMotion.ms(FinchMotion.BASE_FADE_OUT))) + scaleOut(
                                animationSpec = tween(FinchMotion.ms(FinchMotion.BASE_PAGE_OUT)),
                                targetScale = 1.03f,
                                transformOrigin = TransformOrigin(0.5f, 0.45f),
                            ))
                    },
                    label = "tabContent",
                ) { t ->
                    saveableStateHolder.SaveableStateProvider(t.name) {
                        Box(Modifier.fillMaxSize()) {
                            when (t) {
                                Tab.Home -> HomeScreen(
                                    viewModel = viewModel,
                                    addViewModel = addViewModel,
                                    initialGameId = initialGameId,
                                    initialGameToken = initialGameToken,
                                    onInitialGameConsumed = onInitialGameConsumed,
                                )
                                Tab.Upcoming -> UpcomingScreen()
                                Tab.History -> HistoryScreen(viewModel)
                                Tab.Stats -> StatsScreen(viewModel)
                                Tab.Import -> ImportScreen(
                                    viewModel = viewModel,
                                    themeState = themeState,
                                    finchThemeState = finchThemeState,
                                    glassState = glassState,
                                    animationSpeedState = animationSpeedState,
                                    backgroundState = backgroundState,
                                )
                            }
                        }
                    }
                }
            }

            // ③ 悬浮玻璃底栏
            FinchBottomBar(
                tabs = remember {
                    Tab.entries.map { FinchTab(it.label, it.icon, it.selectedIcon) }
                },
                selectedIndex = tab.ordinal,
                onSelect = { tab = Tab.entries[it] },
                backdrop = glassBackdrop,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = FinchSpace.screen, vertical = 10.dp),
                collapseProgress = { dockCollapse.value },
                onExpand = { expandDock() },
            )

            // ③.5 应用内通知：顶部滑入的玻璃横幅，点按/上滑收起，按住暂停倒计时
            FinchToastHost(
                state = toastState,
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
            )

            // ④ 白金庆祝（v0.27）：挂在最外层，所以不管当时停在哪个 tab 都能弹出来
            val celebrating by viewModel.platinumCelebration.collectAsState()
            celebrating?.let { game ->
                PlatinumCelebrationOverlay(
                    gameName = game.name,
                    onDone = { viewModel.markPlatinumCelebrated(game.id) },
                )
            }
        }
    }
}
