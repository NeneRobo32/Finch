package dev.cao.finch.ui.design

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.cao.finch.ui.liquid.LiquidButton
import dev.cao.finch.ui.theme.FinchShapes
import dev.cao.finch.ui.theme.LocalGlassEnabled
import dev.cao.finch.ui.theme.finchBundle
import dev.cao.finch.ui.theme.glassPalette

/**
 * Finch 控件库（2026-10 UI 重构）：
 * 所有按钮 / 筛选 / 输入 / 开关都从这里取，屏幕里不再直接用 Material 默认组件，
 * 保证 Liquid Glass 语言、圆角、动效、禁用态在整个 App 里一致。
 */

enum class FinchButtonVariant {
    /** 主题渐变实心：页面主操作（开玩、添加、同步） */
    Primary,

    /** 玻璃底 + 细描边：次级操作 */
    Glass,

    /** 纯文字：低优先级（取消、编辑、清除） */
    Ghost,

    /** 错误色实心：删除、退出等破坏性操作 */
    Danger,
}

/**
 * 内嵌平面玻璃：卡片 / 弹窗内部的次级控件（筛选胶囊、次级按钮、分段轨道）。
 *
 * 玻璃化打开时真的做折射采样：卡片会把自己的玻璃层导出成 [LocalFinchBackdrop]，
 * 所以这里的控件采到的是「父卡片的玻璃面」，折射区域对得上，不会像挖洞。
 * 关闭时退回半透明表面 + 细描边，色调与玻璃一致，同时省掉一层 RenderEffect。
 */
@Composable
fun InsetSurface(
    modifier: Modifier = Modifier,
    shape: Shape = FinchShapes.tile,
    enabled: Boolean = true,
    role: Role? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val semanticRole = role
    val withRole = if (semanticRole != null) {
        modifier.semantics { this.role = semanticRole }
    } else {
        modifier
    }
    if (LocalGlassEnabled.current) {
        GlassSurface(
            modifier = withRole,
            style = GlassStyle.Tile,
            shape = shape,
            enabled = enabled,
            onClick = onClick,
            content = content,
        )
        return
    }
    val scheme = MaterialTheme.colorScheme
    Box(
        withRole
            .clip(shape)
            .then(
                if (onClick != null) {
                    Modifier.finchClickable(enabled = enabled, role = semanticRole, onClick = onClick)
                } else {
                    Modifier
                }
            )
            .background(scheme.surfaceVariant.copy(alpha = if (enabled) 0.55f else 0.3f))
            .border(1.dp, scheme.outline.copy(alpha = 0.3f), shape),
        content = content,
    )
}

/**
 * 统一按钮：高度 46dp、胶囊形、按压缩放 + 涟漪。
 * @param loading 显示转圈并禁用点击（同步/保存中）
 */
@Composable
fun FinchButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: FinchButtonVariant = FinchButtonVariant.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    /** 紧凑模式：列表行内的小操作（入库、关注），高度更矮 */
    compact: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val active = enabled && !loading
    // 系统字号放大时按钮跟着长高，避免定高把 labelLarge 的行高裁掉。
    val heightScale = LocalDensity.current.fontScale.coerceIn(1f, 2f)
    val buttonHeight = (if (compact) 36.dp else 48.dp) * heightScale
    val horizontalPadding = if (compact) 12.dp else 20.dp
    val content: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    strokeWidth = 2.dp,
                    color = buttonContentColor(variant),
                )
                Spacer(Modifier.width(8.dp))
            } else if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = buttonContentColor(variant))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = buttonContentColor(variant),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    when (variant) {
        FinchButtonVariant.Primary, FinchButtonVariant.Danger -> {
            val base = if (variant == FinchButtonVariant.Danger) scheme.error else scheme.primary
            val backdrop = LocalFinchBackdrop.current
            if (LocalGlassEnabled.current && backdrop != null) {
                // 主操作走官方 LiquidButton：玻璃折射 + 按下形变 + InteractiveHighlight；
                // 用主题色 tint（Hue + 75% 叠色）保留玻璃质感，同时保证白字对比度。
                LiquidButton(
                    onClick = onClick,
                    backdrop = backdrop,
                    enabled = active,
                    tint = base,
                    modifier = modifier
                        .shadow(
                            elevation = 10.dp,
                            shape = FinchShapes.pill,
                            ambientColor = base.copy(alpha = 0.35f),
                            spotColor = base.copy(alpha = 0.45f),
                        )
                        .alphaIf(!active, 0.45f),
                    height = buttonHeight,
                    horizontalPadding = horizontalPadding,
                ) { content() }
            } else {
                // 玻璃关闭、或弹层里没有可用采样源时走实色胶囊：不再创建离屏层，
                // 也避免 LiquidButton 在独立窗口里采样空 backdrop。
                Box(
                    modifier
                        .shadow(
                            elevation = if (active) 6.dp else 0.dp,
                            shape = FinchShapes.pill,
                            ambientColor = base.copy(alpha = 0.28f),
                            spotColor = base.copy(alpha = 0.32f),
                        )
                        .alphaIf(!active, 0.45f)
                        .clip(FinchShapes.pill)
                        .background(base)
                        .finchClickable(enabled = active, role = Role.Button, onClick = onClick)
                        .height(buttonHeight)
                        .padding(horizontal = horizontalPadding),
                    contentAlignment = Alignment.Center,
                ) { content() }
            }
        }

        FinchButtonVariant.Glass -> {
            InsetSurface(
                modifier = modifier.alphaIf(!active, 0.45f),
                shape = FinchShapes.pill,
                enabled = active,
                role = Role.Button,
                onClick = onClick,
            ) {
                Box(Modifier.padding(horizontal = horizontalPadding, vertical = if (compact) 8.dp else 13.dp)) { content() }
            }
        }

        FinchButtonVariant.Ghost -> {
            Box(
                modifier
                    .finchClickable(enabled = active, role = Role.Button, onClick = onClick)
                    .alphaIf(!active, 0.45f)
                    .clip(FinchShapes.pill)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) { content() }
        }
    }
}

@Composable
private fun buttonContentColor(variant: FinchButtonVariant): Color = when (variant) {
    FinchButtonVariant.Primary -> MaterialTheme.colorScheme.onPrimary
    FinchButtonVariant.Danger -> MaterialTheme.colorScheme.onError
    FinchButtonVariant.Glass, FinchButtonVariant.Ghost -> MaterialTheme.colorScheme.onSurface
}

/**
 * 图标按钮：默认玻璃圆底，[ghost] 时只有点击涟漪。
 * 视觉尺寸固定 40dp，保证顶栏左右一致；命中区仍按 48dp 给（[minimumInteractiveComponentSize] 只扩触摸范围，不放大圆底）。
 */
@Composable
fun FinchIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    ghost: Boolean = false,
    /** 内嵌场景（弹窗 / 卡片内部）用平面玻璃，避免越界采样 */
    flat: Boolean = false,
    enabled: Boolean = true,
) {
    // 40dp 的圆底在手指上偏小（审查 A3）：外挂一层 48dp 最小命中区，视觉不变；
    // 禁用态统一压淡，三个分支看起来一致。
    val base = modifier.minimumInteractiveComponentSize().alphaIf(!enabled, 0.4f)
    if (ghost) {
        IconButton(onClick = onClick, modifier = base.size(40.dp), enabled = enabled) {
            Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(22.dp))
        }
    } else if (flat) {
        InsetSurface(
            modifier = base.size(40.dp),
            shape = FinchShapes.pill,
            enabled = enabled,
            role = Role.Button,
            onClick = onClick,
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(21.dp))
            }
        }
    } else {
        GlassSurface(
            modifier = base.size(40.dp).semantics { role = Role.Button },
            style = GlassStyle.Tile,
            shape = FinchShapes.pill,
            enabled = enabled,
            onClick = onClick,
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(21.dp))
            }
        }
    }
}

/**
 * 筛选胶囊：选中 = 主题色实心，未选中 = 玻璃底 + 细描边。
 * 主页筛选、日程数据源、平台选择统一用它。
 * 垂直内边距 12dp（原 8dp，审查 A3）：胶囊高约 44dp，接近 48dp 命中区，手指不用瞄准。
 */
@Composable
fun FinchChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
) {
    val scheme = MaterialTheme.colorScheme
    // 读屏需要知道每一枚筛选胶囊当前选没选中；未选中也要明确报 selected=false。
    val chipModifier = modifier.semantics { this.selected = selected }
    val textColor = if (selected) scheme.onPrimary else scheme.onSurfaceVariant
    val content: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leadingIcon != null) {
                Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(15.dp), tint = textColor)
                Spacer(Modifier.width(5.dp))
            }
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    if (selected) {
        Box(
            chipModifier
                .finchClickable(role = Role.Checkbox, onClick = onClick)
                .clip(FinchShapes.pill)
                .background(scheme.primary)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) { content() }
    } else {
        InsetSurface(
            modifier = chipModifier,
            shape = FinchShapes.pill,
            role = Role.Checkbox,
            onClick = onClick,
        ) {
            Box(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) { content() }
        }
    }
}

/**
 * 分段控件：胶囊玻璃容器 + 滑动高亮块。
 * 用于「月 / 年」这类 2~4 个固定选项的切换。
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
    val scheme = MaterialTheme.colorScheme
    val index = options.indexOf(selected).coerceAtLeast(0)
    val trackHeight = 46.dp * LocalDensity.current.fontScale.coerceIn(1f, 2f)
    BoxWithConstraints(modifier) {
        val cell = maxWidth / options.size
        val offset by animateDpAsState(
            targetValue = cell * index,
            animationSpec = FinchMotion.settle<androidx.compose.ui.unit.Dp>(),
            label = "segOffset",
        )
        InsetSurface(shape = FinchShapes.pill) {
            Box(Modifier.fillMaxWidth().height(trackHeight).padding(4.dp)) {
                Box(
                    Modifier
                        .offset { IntOffset(offset.roundToPx(), 0) }
                        .width(cell - 8.dp)
                        .fillMaxHeight()
                        .background(
                            Brush.linearGradient(
                                listOf(scheme.primary, lerp(scheme.primary, scheme.tertiary, 0.3f)),
                            ),
                            FinchShapes.pill,
                        ),
                )
                Row(Modifier.fillMaxSize().selectableGroup()) {
                    options.forEach { option ->
                        val isSelected = option == selected
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(FinchShapes.pill)
                                .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(option) }),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label(option),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isSelected) scheme.onPrimary else scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 统一输入框：透明底 + 玻璃描边 + 连续圆角；聚焦时描边转主题色 */
@Composable
fun FinchTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    leadingIcon: ImageVector? = null,
    trailing: @Composable (() -> Unit)? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 6,
    password: Boolean = false,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val scheme = MaterialTheme.colorScheme
    val glass = glassPalette()
    // 玻璃化打开时输入框不再自己铺底色：让父卡片的玻璃面透上来，
    // 只留一条更亮的边，视觉上是「刻在玻璃上」，而不是在玻璃上贴了块不透明色板。
    val glassOn = LocalGlassEnabled.current
    OutlinedTextField(        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        label = label?.let { { Text(it, style = MaterialTheme.typography.labelMedium) } },
        placeholder = placeholder?.let { { Text(it, style = MaterialTheme.typography.bodyLarge) } },
        leadingIcon = leadingIcon?.let { { Icon(it, contentDescription = null, modifier = Modifier.size(20.dp)) } },
        trailingIcon = trailing,
        textStyle = MaterialTheme.typography.bodyLarge,
        shape = FinchShapes.field,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = scheme.onSurface,
            unfocusedTextColor = scheme.onSurface,
            disabledTextColor = scheme.onSurfaceVariant,
            focusedContainerColor = if (glassOn) scheme.surface.copy(alpha = 0.18f) else Color.Transparent,
            unfocusedContainerColor = if (glassOn) {
                scheme.surface.copy(alpha = 0.14f)
            } else {
                scheme.surfaceVariant.copy(alpha = 0.35f)
            },
            disabledContainerColor = Color.Transparent,
            cursorColor = scheme.primary,
            focusedBorderColor = scheme.primary.copy(alpha = 0.85f),
            unfocusedBorderColor = if (glassOn) {
                glass.edge.copy(alpha = 0.42f)
            } else {
                // 装饰用的 outline 在浅底上本身只有约 1.8:1，再乘 0.55 几乎消失；
                // 输入框边界用更深的 onSurfaceVariant，混合后仍能到约 3:1。
                scheme.onSurfaceVariant.copy(alpha = 0.7f)
            },
            disabledBorderColor = glass.edge.copy(alpha = 0.2f),
            focusedLabelColor = scheme.primary,
            unfocusedLabelColor = scheme.onSurfaceVariant,
            focusedPlaceholderColor = scheme.onSurfaceVariant.copy(alpha = 0.7f),
            unfocusedPlaceholderColor = scheme.onSurfaceVariant.copy(alpha = 0.7f),
            focusedLeadingIconColor = scheme.primary,
            unfocusedLeadingIconColor = scheme.onSurfaceVariant,
            focusedTrailingIconColor = scheme.onSurfaceVariant,
            unfocusedTrailingIconColor = scheme.onSurfaceVariant,
        ),
    )
}

/** 开关：Material3 Switch 轨道整条可点，自带 checked 语义与 48dp 命中区；颜色跟主题走。 */
@Composable
fun FinchSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = scheme.onPrimary,
            checkedTrackColor = scheme.primary,
            checkedBorderColor = scheme.primary,
            checkedIconColor = scheme.onPrimary,
            uncheckedThumbColor = scheme.onSurfaceVariant,
            uncheckedTrackColor = scheme.surfaceVariant.copy(alpha = 0.8f),
            uncheckedBorderColor = scheme.outline,
            uncheckedIconColor = Color.Transparent,
        ),
    )
}

/** 滑杆：Material3 Slider，自带进度语义与完整的触摸/读屏操作。 */
@Composable
fun FinchSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accentColor: Color = MaterialTheme.colorScheme.primary,
) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        valueRange = valueRange,
        colors = SliderDefaults.colors(
            thumbColor = accentColor,
            activeTrackColor = accentColor,
            inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
        ),
    )
}

@Composable
fun FinchCheckbox(    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    Checkbox(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = CheckboxDefaults.colors(
            checkedColor = scheme.primary,
            checkmarkColor = scheme.onPrimary,
            // outline 在浅底上只有约 1.8:1；未选中框也是需要被看见的交互边界。
            uncheckedColor = scheme.onSurfaceVariant,
        ),
    )
}

/** 进度条：圆角轨道 + 主题渐变，数值变化走弹簧 */
@Composable
fun FinchProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 10.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
) {
    val safeProgress = progress.coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = safeProgress,
        animationSpec = FinchMotion.enter<Float>(),
        label = "finchProgress",
    )
    Box(
        modifier
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(safeProgress, 0f..1f, 0)
            }
            .fillMaxWidth()
            .height(height)
            .clip(FinchShapes.pill)
            .background(trackColor),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(animated.coerceAtLeast(if (animated > 0f) 0.02f else 0f))
                .clip(FinchShapes.pill)
                .background(
                    Brush.horizontalGradient(
                        listOf(color, lerp(color, MaterialTheme.colorScheme.tertiary, 0.45f)),
                    )
                ),
        )
    }
}

/**
 * 小徽章：倒计时、已在库、平台等元信息。
 * 文字用 [dev.cao.finch.ui.theme.FinchColorScheme.accentText]（11sp 上 primary 对比度不够，审查 A2），
 * 底色仍是 primary 的淡色，观感不变。
 */
@Composable
fun FinchBadge(
    text: String,
    modifier: Modifier = Modifier,
    tint: Color = finchBundle().accentText,
) {
    Box(
        modifier
            .clip(FinchShapes.pill)
            .background(tint.copy(alpha = 0.14f))
            .border(1.dp, tint.copy(alpha = 0.2f), FinchShapes.pill)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
    }
}

/** 分隔线：比 Material 默认更细更淡，玻璃卡里不抢眼 */
@Composable
fun FinchDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
    )
}

/** 五星评分：可点选、可取消（再点一次当前星） */
@Composable
fun FinchStars(
    rating: Int?,
    onRate: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    starSize: androidx.compose.ui.unit.Dp = 30.dp,
    /** 每颗星的无障碍描述；@Composable 便于调用方用 stringResource（配置变化可刷新） */
    starDescription: (@Composable (star: Int, selected: Boolean) -> String?)? = null,
) {
    val gold = Color(0xFFF5B301)
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        (1..5).forEach { star ->
            val on = rating != null && star <= rating
            val desc = starDescription?.invoke(star, on)
            Box(
                Modifier
                    // 星星 30dp + 8dp 内衬 = 38dp，仍差一点到 48dp 命中区（审查 A3）
                    .minimumInteractiveComponentSize()
                    .size(starSize + 8.dp)
                    .clip(CircleShape)
                    .finchClickable(onClick = { onRate(if (rating == star) null else star) }),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (on) Icons.Filled.Star else Icons.Filled.StarBorder,
                    contentDescription = desc,
                    tint = if (on) gold else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.size(starSize),
                )
            }
        }
    }
}

/**
 * 悬浮主按钮（添加游戏等）：玻璃胶囊 + 主题渐变图标底。
 * @param label 为空时是圆形 FAB
 */
@Composable
fun FinchFab(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val base = scheme.primary
    val end = lerp(scheme.primary, scheme.tertiary, 0.4f)
    // 悬浮在内容之上：不再做 backdrop 采样（玻璃会采到根背景而不是卡片，像挖了个洞），
    // 直接用主色渐变 + 阴影，和主按钮同一套强调色。
    Box(
        modifier
            .finchClickable(onClick = onClick)
            .shadow(
                elevation = 14.dp,
                shape = FinchShapes.pill,
                ambientColor = base.copy(alpha = 0.35f),
                spotColor = base.copy(alpha = 0.45f),
            )
            .clip(FinchShapes.pill)
            .background(Brush.linearGradient(listOf(base, end))),
    ) {
        Row(
            // 直径走 FinchSpace.fabSize（审查 C4：这里原来写死 56.dp）
            Modifier.height(FinchSpace.fabSize).padding(horizontal = if (label == null) 0.dp else 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (label == null) {
                Box(Modifier.width(FinchSpace.fabSize), contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = contentDescription, tint = scheme.onPrimary, modifier = Modifier.size(26.dp))
                }
            } else {
                Icon(icon, contentDescription = contentDescription, tint = scheme.onPrimary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onPrimary,
                )
            }
        }
    }
}

/** 加载态：与空状态同一视觉重量，不突然跳出一个大转圈 */
@Composable
fun FinchLoading(modifier: Modifier = Modifier, label: String = "加载中…") {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(
            modifier = Modifier.size(26.dp),
            strokeWidth = 2.5.dp,
            color = MaterialTheme.colorScheme.primary,
            trackColor = glassPalette().overlay,
        )
        Spacer(Modifier.height(12.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ===== 内部小工具 =====

private fun Modifier.alphaIf(condition: Boolean, alpha: Float): Modifier =
    if (condition) this.alpha(alpha) else this
