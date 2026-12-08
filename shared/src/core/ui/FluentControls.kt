package com.yszln.android.androidkit.core.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/**
 * Fluent UI 风格复选框：16dp 圆角方框，选中时填充主题色并绘制白色对勾。
 * 外层命中区域至少 20dp，避免被调用方的 size 约束裁切。
 */
@Composable
fun FluentCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val fill by animateColorAsState(if (checked) (if (hovered) colors.primary.copy(alpha = 0.88f) else colors.primary) else colors.surface)
    val borderColor by animateColorAsState(
        when {
            checked -> colors.primary
            hovered -> colors.onSurface
            else -> colors.onSurfaceVariant
        }
    )
    val base = modifier
        .defaultMinSize(20.dp, 20.dp)
        .alpha(if (enabled) 1f else 0.4f)
        .hoverable(interaction)
    Box(
        modifier = if (onCheckedChange != null) {
            base.toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                interactionSource = interaction,
                indication = null,
                onValueChange = onCheckedChange
            )
        } else base,
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .requiredSize(16.dp)
                .background(fill, RoundedCornerShape(3.dp))
                .border(BorderStroke(1.dp, borderColor), RoundedCornerShape(3.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                val tick = colors.onPrimary
                Canvas(Modifier.requiredSize(16.dp)) {
                    val w = size.width
                    val h = size.height
                    val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    val path = androidx.compose.ui.graphics.Path().apply {
                        moveTo(w * 0.25f, h * 0.52f)
                        lineTo(w * 0.43f, h * 0.70f)
                        lineTo(w * 0.76f, h * 0.32f)
                    }
                    drawPath(path, tick, style = stroke)
                }
            }
        }
    }
}

/**
 * Fluent UI 风格开关：固定 40x20dp 胶囊轨道。
 * 关闭时为描边轨道 + 深色滑块，开启时为主题色填充 + 白色滑块。
 * 尺寸固定，不受外部高度约束影响，避免显示不完整。
 */
@Composable
fun FluentSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val trackColor by animateColorAsState(if (checked) (if (hovered) colors.primary.copy(alpha = 0.88f) else colors.primary) else colors.surface)
    val borderColor by animateColorAsState(
        when {
            checked -> colors.primary
            hovered -> colors.onSurface
            else -> colors.onSurfaceVariant
        }
    )
    val thumbColor by animateColorAsState(if (checked) colors.onPrimary else colors.onSurfaceVariant)
    val thumbSize = if (checked) 12.dp else 12.dp
    val thumbOffset by animateDpAsState(if (checked) 22.dp else 4.dp, tween(120))
    val base = modifier
        .requiredSize(40.dp, 20.dp)
        .alpha(if (enabled) 1f else 0.4f)
        .hoverable(interaction)
    Box(
        modifier = if (onCheckedChange != null) {
            base.toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interaction,
                indication = null,
                onValueChange = onCheckedChange
            )
        } else base
    ) {
        Box(
            Modifier
                .requiredSize(40.dp, 20.dp)
                .background(trackColor, CircleShape)
                .border(BorderStroke(1.dp, borderColor), CircleShape)
        )
        Box(
            Modifier
                .offset(x = thumbOffset, y = 4.dp)
                .requiredSize(thumbSize)
                .background(thumbColor, CircleShape)
        )
    }
}

/** Fluent UI 风格单选框：16dp 圆环，选中时主题色描边 + 8dp 圆点。 */
@Composable
fun FluentRadioButton(
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val borderColor by animateColorAsState(
        when {
            selected -> colors.primary
            hovered -> colors.onSurface
            else -> colors.onSurfaceVariant
        }
    )
    val base = modifier
        .defaultMinSize(20.dp, 20.dp)
        .alpha(if (enabled) 1f else 0.4f)
        .hoverable(interaction)
    Box(
        modifier = if (onClick != null) {
            base.selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
        } else base,
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .requiredSize(16.dp)
                .background(colors.surface, CircleShape)
                .border(BorderStroke(1.dp, borderColor), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Box(Modifier.requiredSize(8.dp).background(colors.primary, CircleShape))
            }
        }
    }
}
