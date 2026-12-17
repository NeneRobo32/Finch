package dev.cao.finch.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dev.cao.finch.ui.design.FinchBackdrop
import dev.cao.finch.ui.design.FinchBottomBar
import dev.cao.finch.ui.design.FinchMotion
import dev.cao.finch.ui.design.FinchSpace
import dev.cao.finch.ui.design.FinchTab
import dev.cao.finch.ui.design.LocalFinchBackdrop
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
    Home("主页", Icons.Outlined.Home, Icons.Filled.Home),
    Upcoming("日程", Icons.Outlined.CalendarMonth, Icons.Filled.CalendarMonth),
    History("记录", Icons.Outlined.History, Icons.Filled.History),
    Stats("总结", Icons.Outlined.BarChart, Icons.Filled.BarChart),
    Import("设置", Icons.Outlined.Tune, Icons.Filled.Tune),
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
    // 两个采样源：
    // · backgroundBackdrop 只录静态氛围光，给卡片玻璃用（卡片在内容层里，若也采样内容层会自采样递归）
    // · glassBackdrop = 氛围光 + 内容层，只给底栏用，这样底栏能真正透出滚动到它身后的卡片
    val backgroundBackdrop = rememberLayerBackdrop()
    val contentBackdrop = rememberLayerBackdrop()
    val glassBackdrop = rememberCombinedBackdrop(backgroundBackdrop, contentBackdrop)

    CompositionLocalProvider(LocalFinchBackdrop provides backgroundBackdrop) {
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
                    .layerBackdrop(contentBackdrop),
            ) {
                // 每个 Tab 一棵独立的保存树：切走再切回来，列表滚动位置、展开状态、
                // 搜索框内容都还在（原来每次切 Tab 都从零重建，等于把用户的位置丢了）。
                val saveableStateHolder = rememberSaveableStateHolder()
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        (fadeIn(FinchMotion.page<Float>()) + slideInVertically(
                            animationSpec = FinchMotion.pageOffset(),
                            initialOffsetY = { it / 60 },
                        )) togetherWith
                            (fadeOut(tween(FinchMotion.ms(FinchMotion.BASE_FADE_OUT))) +
                                slideOutVertically(
                                    animationSpec = tween(FinchMotion.ms(FinchMotion.BASE_PAGE_OUT)),
                                    targetOffsetY = { -it / 80 },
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
