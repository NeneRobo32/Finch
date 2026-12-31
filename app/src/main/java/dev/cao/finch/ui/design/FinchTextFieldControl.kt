package dev.cao.finch.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.cao.finch.ui.theme.FinchShapes
import dev.cao.finch.ui.theme.LocalGlassEnabled
import dev.cao.finch.ui.theme.finchBundle
import dev.cao.finch.ui.theme.glassPalette

/**
 * 统一输入框（v0.38 重做）：不再套 Material OutlinedTextField。
 *
 * - 单行是完整胶囊、多行是 16dp 连续圆角，玻璃化打开时让父卡片玻璃透上来，
 *   只留一条竖向渐变光边（与玻璃卡片同一种描边语言）。
 * - 聚焦时描边与行首图标渐变为主题色，底色略微提亮；标签常驻在框内上方一行小字。
 * - 右侧：聚焦且有内容时出现清空圆钮；密码框自带明/暗切换；也可传入自定义尾插槽。
 */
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
    val glassOn = LocalGlassEnabled.current
    val dark = finchBundle().isDark
    var focused by remember { mutableStateOf(false) }
    var revealed by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val focusProgress by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = FinchMotion.control(),
        label = "fieldFocus",
    )
    val placeholderAlpha by animateFloatAsState(
        targetValue = if (value.isEmpty()) 1f else 0f,
        animationSpec = FinchMotion.settle(),
        label = "fieldPlaceholder",
    )

    val shape = if (singleLine) FinchShapes.pill else FinchShapes.field
    val edge = if (glassOn) glass.edge.copy(alpha = 0.46f) else scheme.onSurfaceVariant.copy(alpha = 0.62f)
    val borderColor = lerp(edge, scheme.primary.copy(alpha = 0.92f), focusProgress)
    val borderBrush = Brush.verticalGradient(
        0f to borderColor.copy(alpha = (borderColor.alpha * 1.2f).coerceAtMost(1f)),
        0.45f to borderColor.copy(alpha = borderColor.alpha * 0.6f),
        1f to borderColor.copy(alpha = borderColor.alpha * 0.95f),
    )
    val baseFill = if (glassOn) {
        scheme.surface.copy(alpha = if (dark) 0.14f else 0.18f)
    } else {
        scheme.surfaceVariant.copy(alpha = 0.4f)
    }
    val container = lerp(baseFill, scheme.primary.copy(alpha = if (dark) 0.12f else 0.07f), focusProgress)
    val iconColor = lerp(scheme.onSurfaceVariant, scheme.primary, focusProgress)
    val clearVisible = value.isNotEmpty() && focused && enabled

    Box(
        modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .clip(shape)
            .background(container, shape)
            .border(1.dp, borderBrush, shape)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    // 只请求焦点，不消费触摸：文字选择、尾部按钮照常工作
                    focusRequester.requestFocus()
                }
            },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(
                    start = if (leadingIcon != null) 14.dp else 18.dp,
                    end = if (trailing != null || password || clearVisible) 6.dp else 16.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(FinchSpace.sm))
            }
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                if (label != null) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = lerp(scheme.onSurfaceVariant, scheme.primary, focusProgress),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                    if (placeholder != null) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.graphicsLayer { alpha = placeholderAlpha },
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .onFocusChanged { focused = it.isFocused },
                        enabled = enabled,
                        singleLine = singleLine,
                        minLines = minLines,
                        maxLines = maxLines,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                        cursorBrush = SolidColor(scheme.primary),
                        visualTransformation = if (password && !revealed) {
                            PasswordVisualTransformation()
                        } else {
                            VisualTransformation.None
                        },
                        keyboardOptions = keyboardOptions,
                        keyboardActions = keyboardActions,
                        decorationBox = { inner ->
                            Box(
                                Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.CenterStart,
                            ) { inner() }
                        },
                    )
                }
            }
            if (password) {
                FieldTailButton(
                    icon = if (revealed) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    description = if (revealed) "隐藏密码" else "显示密码",
                    onClick = { revealed = !revealed },
                )
            } else if (clearVisible && trailing == null) {
                FieldTailButton(
                    icon = Icons.Filled.Close,
                    description = "清空",
                    onClick = { onValueChange("") },
                )
            }
            if (trailing != null) {
                Box(Modifier.padding(start = 4.dp), contentAlignment = Alignment.Center) { trailing() }
            }
        }
    }
}

@Composable
private fun FieldTailButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .semantics { contentDescription = description }
            .then(
                Modifier.finchClickable(role = Role.Button, onClick = onClick),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}
