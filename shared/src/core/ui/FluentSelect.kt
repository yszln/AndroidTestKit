package com.yszln.android.androidkit.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.ChevronDown

/** Fluent 风格下拉选择框：32dp 高，标签在上方，点击弹出 [FluentDropdownMenu]。 */
@Composable
fun <T> FluentSelect(
    label: String,
    options: List<T>,
    selected: T?,
    optionText: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    optionEnabled: (T) -> Boolean = { true }
) {
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(4.dp)
    Column(modifier.alpha(if (enabled) 1f else 0.5f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box {
            Row(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surface, shape)
                    .border(BorderStroke(1.dp, if (open) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline), shape)
                    .clip(shape)
                    .clickable(enabled = enabled) { open = true }
                    .defaultMinSize(minHeight = 32.dp)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    selected?.let(optionText) ?: "请选择",
                    fontSize = 12.5.sp,
                    modifier = Modifier.weight(1f),
                    maxLines = 1
                )
                Icon(FluentIcons.Regular.ChevronDown, null, Modifier.size(IconSize.Medium), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FluentDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { opt ->
                    FluentMenuItem(
                        text = {
                            Text(
                                optionText(opt),
                                fontWeight = if (opt == selected) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal
                            )
                        },
                        enabled = optionEnabled(opt),
                        onClick = { open = false; onSelect(opt) }
                    )
                }
            }
        }
    }
}