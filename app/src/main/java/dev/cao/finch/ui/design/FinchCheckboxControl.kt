package dev.cao.finch.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp

/**
 * 圆形勾选框（v0.38 重做）：
 * 未选中是 1.5dp 细圈；选中时主色圆从中心放大填满，对勾沿路径一笔画出并带回弹。
 * 24dp 视觉尺寸，外层补足 48dp 触摸热区。
 */
@Composable
fun FinchCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accentColor: Color = MaterialTheme.colorScheme.primary,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberFinchHaptics()
    val fill = remember { Animatable(if (checked) 1f else 0f) }
    val check = remember { Animatable(if (checked) 1f else 0f) }
    LaunchedEffect(checked) {
        if (checked) {
            fill.animateTo(1f, FinchMotion.control())
            check.animateTo(1f, FinchMotion.bounce())
        } else {
            check.animateTo(0f, FinchMotion.control())
            fill.animateTo(0f, FinchMotion.control())
        }
    }
    val interactive = onCheckedChange != null
    Box(
        modifier
            .minimumInteractiveComponentSize()
            .size(24.dp)
            .clip(CircleShape)
            .then(
                if (interactive) {
                    Modifier.finchClickable(
                        enabled = enabled,
                        role = Role.Checkbox,
                        onClick = {
                            if (enabled) {
                                haptics(FinchHaptic.Confirm)
                                onCheckedChange?.invoke(!checked)
                            }
                        },
                    )
                } else {
                    Modifier
                },
            )
            .semantics {
                toggleableState = ToggleableState(checked)
                if (!enabled) disabled()
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val f = fill.value.coerceIn(0f, 1f)
            val c = check.value.coerceIn(0f, 1f)
            val w = size.width
            val h = size.height
            val r = size.minDimension / 2f
            val ring = scheme.onSurfaceVariant.copy(alpha = 0.5f * (1f - f))
            if (ring.alpha > 0.01f) {
                drawCircle(
                    color = ring,
                    radius = r - 1.dp.toPx(),
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }
            if (f > 0.001f) {
                drawCircle(color = accentColor, radius = r * f)
            }
            if (c > 0.001f) {
                val path = Path().apply {
                    moveTo(w * 0.27f, h * 0.52f)
                    lineTo(w * 0.44f, h * 0.69f)
                    lineTo(w * 0.74f, h * 0.35f)
                }
                val measure = PathMeasure()
                measure.setPath(path, false)
                val drawn = Path()
                measure.getSegment(0f, measure.length * c, drawn, true)
                drawPath(
                    path = drawn,
                    color = scheme.onPrimary,
                    style = Stroke(
                        width = 2.2.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }
    }
}
