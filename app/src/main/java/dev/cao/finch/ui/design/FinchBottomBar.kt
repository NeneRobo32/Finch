package dev.cao.finch.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import dev.cao.finch.ui.liquid.LiquidBottomTab
import dev.cao.finch.ui.liquid.LiquidBottomTabs
import dev.cao.finch.ui.theme.FinchShapes
import dev.cao.finch.ui.theme.LocalGlassEnabled
import dev.cao.finch.ui.theme.finchBundle

/** 底栏的一项：选中/未选中用不同图标（描边 → 实心），视觉层级更明确 */
data class FinchTab(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector = icon,
)

/**
 * 统一悬浮底栏：Liquid Glass 胶囊（Kyant0/backdrop 的 LiquidBottomTabs 配方），
 * 颜色跟主题走，不再是写死的 iOS 蓝。
 *
 * 「实验性功能 → 全面玻璃化」关闭时换成同尺寸的实色胶囊（[SolidBottomBar]）：
 * 布局、单击反馈、选中态完全一致，只是不采样背景。
 *
 * v0.38 新增**滚动收起**：正文向下滚动超过阈值时，整条底栏缩小并淡出，同时从选中 tab 的位置
 * 冒出一颗圆形玻璃按钮（只显示当前 tab 的图标），点一下就展开回来。收起进度由外层
 * 通过 [collapseProgress] 传入（0 展开 ~ 1 收起），这样滚动、切 tab、点圆钮都走同一根弹簧。
 */
@Composable
fun FinchBottomBar(
    tabs: List<FinchTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    collapseProgress: () -> Float = { 0f },
    onExpand: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val bundle = finchBundle()
    val glassOn = LocalGlassEnabled.current
    // 系统大字模式下底栏跟着长高（最多 1.35 倍），给 11sp 标签留出呼吸空间，避免定高裁字。
    val barHeight = 64.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.35f)
    val collapsed by remember { derivedStateOf { collapseProgress() >= 0.995f } }
    val compactShown by remember { derivedStateOf { collapseProgress() > 0.02f } }
    val safeSelected = selectedIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
    val haptics = rememberFinchHaptics()
    val latestSelected by rememberUpdatedState(selectedIndex)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val selectWithHaptic: (Int) -> Unit = remember {
        { idx ->
            if (idx != latestSelected) haptics(FinchHaptic.Confirm)
            latestOnSelect(idx)
        }
    }

    BoxWithConstraints(
        modifier.height(barHeight),
        contentAlignment = Alignment.TopStart,
    ) {
        val fullWidth = maxWidth
        if (!collapsed) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(barHeight)
                    .graphicsLayer {
                        val p = collapseProgress().coerceIn(0f, 1f)
                        val s = 1f - 0.30f * p
                        scaleX = s
                        scaleY = s
                        alpha = 1f - p
                        translationY = 18.dp.toPx() * p
                    },
            ) {
                if (!glassOn) {
                    SolidBottomBar(
                        tabs = tabs,
                        selectedIndex = selectedIndex,
                        onSelect = selectWithHaptic,
                        modifier = Modifier.fillMaxWidth(),
                        barHeight = barHeight,
                    )
                } else {
                    LiquidBottomTabs(
                        selectedTabIndex = { selectedIndex },
                        onTabSelected = selectWithHaptic,
                        backdrop = backdrop,
                        tabsCount = tabs.size,
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = scheme.primary,
                        // 透明玻璃：底栏采样「氛围光 + 内容层」，遮罩 alpha 压到最低一档才真透出背后的卡片
                        containerColor = scheme.surface.copy(alpha = if (bundle.isDark) 0.10f else 0.16f),
                        isLightTheme = !bundle.isDark,
                        height = barHeight,
                    ) {
                        tabs.forEachIndexed { index, tab ->
                            val selected = index == selectedIndex
                            LiquidBottomTab(
                                selected = selected,
                                onClick = { selectWithHaptic(index) },
                                modifier = Modifier.fillMaxHeight(),
                            ) {
                                val selectedColor = bundle.accentText
                                TabIcon(tab, selected, selectedColor, scheme.onSurfaceVariant)
                                TabLabel(tab.label, selected, selectedColor, scheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        // 收起后的圆形玻璃按钮：固定落在「当前选中 tab」的正上方，看起来就是底栏缩成了当前 tab
        if (compactShown && tabs.isNotEmpty()) {
            val tabWidth = (fullWidth - 8.dp) / tabs.size
            val centerX = 4.dp + tabWidth * (safeSelected + 0.5f)
            Box(
                Modifier
                    .offset { IntOffset((centerX - barHeight / 2).roundToPx(), 0) }
                    .size(barHeight)
                    .graphicsLayer {
                        val p = ((collapseProgress() - 0.25f) / 0.75f).coerceIn(0f, 1f)
                        alpha = p
                        val s = 0.55f + 0.45f * p
                        scaleX = s
                        scaleY = s
                    },
            ) {
                val tab = tabs[safeSelected]
                val content = @Composable {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        TabIcon(tab, selected = true, accent = bundle.accentText, idle = scheme.onSurfaceVariant)
                    }
                }
                if (glassOn) {
                    GlassSurface(
                        modifier = Modifier.fillMaxSize(),
                        style = GlassStyle.Chrome,
                        shape = FinchShapes.pill,
                        backdrop = backdrop,
                        onClick = if (collapsed) onExpand else null,
                        content = { content() },
                    )
                } else {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clip(FinchShapes.pill)
                            .background(scheme.surface.copy(alpha = if (bundle.isDark) 0.86f else 0.92f))
                            .border(1.dp, scheme.outline.copy(alpha = 0.25f), FinchShapes.pill)
                            .then(
                                if (collapsed) {
                                    Modifier.finchClickable(role = Role.Button, onClick = onExpand)
                                } else {
                                    Modifier
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) { content() }
                }
            }
        }
    }
}

/**
 * 玻璃关闭时的底栏：与 LiquidBottomTabs 一样的基准 64dp 高、4dp 内缩、胶囊外形，
 * 选中项用一层淡主题色底代替玻璃滑块，切换不跳动。
 */
@Composable
private fun SolidBottomBar(
    tabs: List<FinchTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    barHeight: Dp = 64.dp,
) {
    val scheme = MaterialTheme.colorScheme
    val bundle = finchBundle()
    val shape = RoundedCornerShape(percent = 50)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
            .height(barHeight)
            .clip(shape)
            .background(scheme.surface.copy(alpha = if (bundle.isDark) 0.86f else 0.92f))
            .border(1.dp, scheme.outline.copy(alpha = if (bundle.isDark) 0.28f else 0.18f), shape)
            .padding(4.dp),
    ) {
        tabs.forEachIndexed { index, tab ->
            val selected = index == selectedIndex
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(shape)
                    .then(
                        if (selected) {
                            Modifier.background(scheme.primary.copy(alpha = if (bundle.isDark) 0.20f else 0.13f))
                        } else {
                            Modifier
                        },
                    )
                    .selectable(
                        selected = selected,
                        role = Role.Tab,
                        onClick = { onSelect(index) },
                    ),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TabIcon(tab, selected, bundle.accentText, scheme.onSurfaceVariant)
                TabLabel(tab.label, selected, bundle.accentText, scheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun TabIcon(tab: FinchTab, selected: Boolean, accent: Color, idle: Color) {
    Icon(
        imageVector = if (selected) tab.selectedIcon else tab.icon,
        contentDescription = null, // 下方 label 提供语义
        tint = if (selected) accent else idle,
        modifier = Modifier
            .size(24.dp)
            .finchBounce(trigger = if (selected) tab else null, depth = 0.16f),
    )
}

@Composable
private fun TabLabel(text: String, selected: Boolean, accent: Color, idle: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        color = if (selected) accent else idle,
        maxLines = 1,
    )
}
