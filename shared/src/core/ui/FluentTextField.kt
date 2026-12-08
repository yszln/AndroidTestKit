package com.yszln.android.androidkit.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Fluent UI 风格输入框：32dp 紧凑行高、4dp 圆角、1dp 细边框；
 * 悬停时边框加深，聚焦时边框变主题色并在底部绘制 2dp 主题色强调线。
 * 标签显示在输入框上方（小号灰字），不再使用 Material 的浮动标签。
 * 参数与 Material 的 OutlinedTextField 常用部分保持一致，可直接替换。
 */
@Composable
fun FluentTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    interactionSource: MutableInteractionSource? = null
) {
    val colors = MaterialTheme.colorScheme
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val hovered by source.collectIsHoveredAsState()
    val shape = RoundedCornerShape(4.dp)
    val accent = if (isError) colors.error else colors.primary
    val borderColor = when {
        isError -> colors.error
        focused -> accent.copy(alpha = 0.6f)
        hovered -> colors.onSurfaceVariant
        else -> colors.outline
    }
    val merged = LocalTextStyle.current.merge(textStyle).let {
        it.copy(
            color = if (it.color == androidx.compose.ui.graphics.Color.Unspecified) colors.onSurface else it.color,
            fontSize = if (it.fontSize == androidx.compose.ui.unit.TextUnit.Unspecified) 12.5.sp else it.fontSize
        )
    }

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        readOnly = readOnly,
        textStyle = merged,
        cursorBrush = SolidColor(accent),
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        interactionSource = source,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        decorationBox = { inner ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.alpha(if (enabled) 1f else 0.5f)) {
                if (label != null) {
                    ProvideTextStyle(TextStyle(fontSize = 11.sp, color = colors.onSurfaceVariant)) { label() }
                }
                Row(
                    modifier = Modifier
                        .hoverable(source)
                        .background(colors.surface, shape)
                        .border(BorderStroke(1.dp, borderColor), shape)
                        .drawBehind {
                            if (focused || isError) {
                                val y = size.height - 1.dp.toPx()
                                drawLine(
                                    color = accent,
                                    start = Offset(3.dp.toPx(), y),
                                    end = Offset(size.width - 3.dp.toPx(), y),
                                    strokeWidth = 2.dp.toPx()
                                )
                            }
                        }
                        .defaultMinSize(minHeight = 32.dp)
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (leadingIcon != null) {
                        CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) { leadingIcon() }
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty() && placeholder != null) {
                            ProvideTextStyle(merged.copy(color = colors.onSurfaceVariant.copy(alpha = 0.65f))) { placeholder() }
                        }
                        inner()
                    }
                    if (trailingIcon != null) {
                        CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) { trailingIcon() }
                    }
                }
                if (supportingText != null) {
                    ProvideTextStyle(TextStyle(fontSize = 10.5.sp, color = if (isError) colors.error else colors.onSurfaceVariant)) { supportingText() }
                }
            }
        }
    )
}
