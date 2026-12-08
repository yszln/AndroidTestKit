package com.yszln.android.androidkit.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Fluent 按钮圆角：4dp（Material 默认是胶囊形）。 */
val FluentButtonShape = RoundedCornerShape(4.dp)

private val FluentButtonPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)

@Composable
fun FluentButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = FluentButtonShape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = FluentButtonPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit
) = Button(onClick, modifier, enabled, shape, colors, elevation, border, contentPadding, interactionSource, content)

/**
 * Fluent 三级按钮体系：
 * - [FluentButton]：主按钮（实心主题色），每个区域只放一个主要操作；
 * - [FluentTonalButton] / [FluentOutlinedButton] / [FluentTextButton]：标准按钮，统一为「透明底 + 1dp 描边」，
 *   不再出现「有的只有文字、有的带边框」的混用。
 */
@Composable
private fun standardBorder(enabled: Boolean): BorderStroke =
    BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = if (enabled) 1f else 0.4f))

@Composable
fun FluentTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = FluentButtonShape,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = standardBorder(enabled),
    contentPadding: PaddingValues = FluentButtonPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit
) = OutlinedButton(onClick, modifier, enabled, shape, colors, elevation, border, contentPadding, interactionSource, content)

@Composable
fun FluentOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = FluentButtonShape,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = standardBorder(enabled),
    contentPadding: PaddingValues = FluentButtonPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit
) = OutlinedButton(onClick, modifier, enabled, shape, colors, elevation, border, contentPadding, interactionSource, content)

@Composable
fun FluentTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = FluentButtonShape,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = standardBorder(enabled),
    contentPadding: PaddingValues = FluentButtonPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit
) = OutlinedButton(onClick, modifier, enabled, shape, colors, elevation, border, contentPadding, interactionSource, content)
/** 带图标和文字的标准操作按钮（复制、打开目录等），28dp 高，描边颜色跟随功能色。 */
@Composable
fun FluentActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = FluentButtonShape,
        border = BorderStroke(1.dp, tint.copy(alpha = if (enabled) 0.45f else 0.2f)),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
        modifier = modifier.height(28.dp)
    ) {
        androidx.compose.material3.Icon(
            icon, null,
            Modifier.size(IconSize.Medium),
            tint = if (enabled) tint else androidx.compose.material3.LocalContentColor.current.copy(alpha = 0.4f)
        )
        androidx.compose.foundation.layout.Spacer(Modifier.width(4.dp))
        androidx.compose.material3.Text(label, fontSize = 11.5.sp, color = if (enabled) tint else androidx.compose.material3.LocalContentColor.current.copy(alpha = 0.4f))
    }
}