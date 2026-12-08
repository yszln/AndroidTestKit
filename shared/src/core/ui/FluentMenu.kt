package com.yszln.android.androidkit.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupProperties

/** 全局图标尺寸档位：同级别图标使用同一档位。 */
object IconSize {
    /** 徽章、紧凑按钮内的小图标 */
    val Small = 12.dp
    /** 按钮文字旁的行内图标 */
    val Medium = 14.dp
    /** 菜单项、工具栏、图标按钮 */
    val Regular = 16.dp
    /** 导航栏等大图标 */
    val Large = 20.dp
}

/**
 * Fluent UI 风格弹出菜单：8dp 圆角、1dp 细边框、柔和阴影、紧凑内边距。
 * 与 Material 的 [DropdownMenu] 参数保持一致，可直接替换。
 */
@Composable
fun FluentDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    properties: PopupProperties = PopupProperties(focusable = true),
    content: @Composable ColumnScope.() -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier.defaultMinSize(minWidth = 180.dp),
        offset = offset,
        properties = properties,
        shape = RoundedCornerShape(8.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Box(Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
            androidx.compose.foundation.layout.Column(content = content)
        }
    }
}

/**
 * Fluent UI 风格菜单项：32dp 行高、4dp 圆角、悬停高亮；
 * 前置图标统一占 16dp 宽，保证文字左对齐，与 Material 的 DropdownMenuItem 参数一致。
 */
@Composable
fun FluentMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(4.dp)
    val contentColor = MaterialTheme.colorScheme.onSurface
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 32.dp)
            .clip(shape)
            .background(if (hovered && enabled) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f) else androidx.compose.ui.graphics.Color.Transparent)
            .hoverable(interaction, enabled)
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .alpha(if (enabled) 1f else 0.4f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            Box(Modifier.size(IconSize.Regular), contentAlignment = Alignment.Center) {
                leadingIcon?.invoke()
            }
            Box(Modifier.weight(1f)) {
                ProvideTextStyle(TextStyle(fontSize = 12.5.sp)) { text() }
            }
            if (trailingIcon != null) {
                Box(Modifier.size(IconSize.Small + 2.dp), contentAlignment = Alignment.Center) {
                    CompositionLocalProvider(LocalContentColor provides contentColor.copy(alpha = 0.5f)) { trailingIcon() }
                }
            }
        }
    }
}

/** 菜单分隔线：左右留白，颜色更淡。 */
@Composable
fun FluentMenuDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
    )
}
