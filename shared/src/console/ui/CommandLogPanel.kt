package com.yszln.android.androidkit.console.ui

import com.yszln.android.androidkit.core.ui.FluentTextButton
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.Copy
import fluent.ui.system.icons.regular.DeleteLines
import fluent.ui.system.icons.regular.WindowConsole
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.console.model.CommandLogEntry
import com.yszln.android.androidkit.console.model.LogLevel
import com.yszln.android.androidkit.core.ui.DesktopDialogs

@Composable
fun CommandLogPanel(
    logs: List<CommandLogEntry>,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) listState.animateScrollToItem(logs.lastIndex)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .padding(horizontal = 14.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Icon(
                        FluentIcons.Regular.WindowConsole,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "实时命令与执行日志 (${logs.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    FluentTextButton(
                        onClick = {
                            val allText = logs.joinToString("\n") { "[${it.timestamp}] [${it.tag}] ${it.message}" }
                            DesktopDialogs.copyToClipboard(allText)
                        },
                        enabled = logs.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(26.dp)
                    ) {
                        Icon(FluentIcons.Regular.Copy, null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("复制日志", fontSize = 11.5.sp)
                    }
                    FluentTextButton(
                        onClick = onClear,
                        enabled = logs.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(26.dp)
                    ) {
                        Icon(FluentIcons.Regular.DeleteLines, null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("清空", fontSize = 11.5.sp)
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            if (logs.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                    Text(
                        "等待命令执行... 所有 ADB、无线配对、模拟器及安装操作日志将实时输出在此处。",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                SelectionContainer {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        items(logs, key = { it.id }) { entry ->
                            val msgColor = when (entry.level) {
                                LogLevel.COMMAND -> MaterialTheme.colorScheme.primary
                                LogLevel.SUCCESS -> MaterialTheme.colorScheme.secondary
                                LogLevel.WARNING -> if (isDark) Color(0xFFE3B341) else Color(0xFFB7791F)
                                LogLevel.ERROR -> MaterialTheme.colorScheme.error
                                LogLevel.INFO -> MaterialTheme.colorScheme.onSurface
                            }
                            val metaColor = MaterialTheme.colorScheme.onSurfaceVariant
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(SpanStyle(color = metaColor)) {
                                        append("${entry.timestamp} [${entry.tag}] ")
                                    }
                                    withStyle(SpanStyle(color = msgColor)) {
                                        append(entry.message)
                                    }
                                },
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
