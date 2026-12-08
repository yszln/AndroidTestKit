package com.yszln.android.androidkit.logcat.ui

import com.yszln.android.androidkit.core.ui.FluentTextField
import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import com.yszln.android.androidkit.core.ui.FluentTonalButton
import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.FluentCheckbox
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.Bug
import fluent.ui.system.icons.regular.Copy
import fluent.ui.system.icons.regular.DeleteLines
import fluent.ui.system.icons.regular.Dismiss
import fluent.ui.system.icons.regular.Eraser
import fluent.ui.system.icons.regular.Pause
import fluent.ui.system.icons.regular.Play
import fluent.ui.system.icons.regular.Save
import fluent.ui.system.icons.regular.Stop
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.model.PackageIndexEntry
import com.yszln.android.androidkit.core.ui.DesktopDialogs
import com.yszln.android.androidkit.core.ui.PackageIndexTextField
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.logcat.model.LogcatEntry
import com.yszln.android.androidkit.logcat.model.LogcatFilter
import com.yszln.android.androidkit.logcat.model.LogcatPriority

@Composable
fun LogcatFilterHeader(
    targetDevice: AdbDevice,
    totalCount: Int,
    filteredEntries: List<LogcatEntry>,
    resolvedPids: Set<String>,
    filter: LogcatFilter,
    isStreaming: Boolean,
    isPaused: Boolean,
    autoScroll: Boolean,
    suggestedPackageName: String,
    packageIndex: List<PackageIndexEntry> = emptyList(),
    isLoadingPackageIndex: Boolean = false,
    onRefreshPackageIndex: (force: Boolean) -> Unit = {},
    onAutoScrollChange: (Boolean) -> Unit,
    onStartOrReconnect: () -> Unit,
    onTogglePause: () -> Unit,
    onStop: () -> Unit,
    onClearLocal: () -> Unit,
    onClearDeviceBuffer: () -> Unit,
    onUpdateFilter: ((LogcatFilter) -> LogcatFilter) -> Unit,
    onExportFilteredLogs: (List<LogcatEntry>) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val (statusColor, statusText) = when {
                        !targetDevice.isOnline -> Color(0xFFD93025) to "设备已离线"
                        !isStreaming -> Color(0xFF8C959F) to "已停止"
                        isPaused -> Color(0xFFE3B341) to "已暂停"
                        else -> Color(0xFF2DA44E) to "实时采集中"
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = statusColor.copy(alpha = 0.12f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor))
                            Text(statusText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = statusColor)
                        }
                    }
                    Text(
                        text = "显示 ${filteredEntries.size} / $totalCount 条日志",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val hasDev = targetDevice.isOnline
                    if (!isStreaming) {
                        FluentButton(onClick = onStartOrReconnect, enabled = hasDev, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                            Icon(FluentIcons.Regular.Play, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("启动采集", fontSize = 12.sp)
                        }
                    } else {
                        FluentTonalButton(onClick = onTogglePause, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                            Icon(if (isPaused) FluentIcons.Regular.Play else FluentIcons.Regular.Pause, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp)); Text(if (isPaused) "继续" else "暂停", fontSize = 12.sp)
                        }
                        FluentOutlinedButton(onClick = onStop, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                            Icon(FluentIcons.Regular.Stop, null, Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)); Text("停止", fontSize = 12.sp)
                        }
                    }
                    FluentOutlinedButton(onClick = onClearLocal, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                        Icon(FluentIcons.Regular.Eraser, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("清屏", fontSize = 12.sp)
                    }
                    FluentOutlinedButton(onClick = onClearDeviceBuffer, enabled = hasDev, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                        Icon(FluentIcons.Regular.DeleteLines, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("清空手机缓冲", fontSize = 12.sp)
                    }
                    FluentOutlinedButton(onClick = { onExportFilteredLogs(filteredEntries) }, enabled = filteredEntries.isNotEmpty(), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                        Icon(FluentIcons.Regular.Save, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("导出日志", fontSize = 12.sp)
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PackageIndexTextField(
                    value = filter.packageNameFilter,
                    onValueChange = { v -> onUpdateFilter { it.copy(packageNameFilter = v) } },
                    packageIndex = packageIndex,
                    isLoadingIndex = isLoadingPackageIndex,
                    hasOnlineDevice = targetDevice.isOnline,
                    label = {
                        val pidSuffix = if (filter.packageNameFilter.isNotBlank() && resolvedPids.isNotEmpty()) " (PID: ${resolvedPids.joinToString(",")})" else ""
                        Text("应用包名过滤$pidSuffix", fontSize = 11.5.sp)
                    },
                    placeholder = { Text("如 com.example.app", fontSize = 12.sp) },
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                    extraTrailingContent = if (suggestedPackageName.isNotBlank()) {
                        {
                            FluentTextButton(
                                onClick = { onUpdateFilter { it.copy(packageNameFilter = suggestedPackageName) } },
                                contentPadding = PaddingValues(horizontal = 6.dp)
                            ) {
                                Text("填入当前包", fontSize = 11.sp)
                            }
                        }
                    } else null,
                    onRequestRefreshIndex = onRefreshPackageIndex,
                    modifier = Modifier.weight(1.25f)
                )

                FluentTextField(
                    value = filter.tagFilter,
                    onValueChange = { v -> onUpdateFilter { it.copy(tagFilter = v) } },
                    label = { Text("Tag 过滤", fontSize = 11.5.sp) },
                    singleLine = true,
                    trailingIcon = {
                        if (filter.tagFilter.isNotEmpty()) {
                            IconButton(onClick = { onUpdateFilter { it.copy(tagFilter = "") } }, modifier = Modifier.size(22.dp)) {
                                Icon(FluentIcons.Regular.Dismiss, null, Modifier.size(14.dp))
                            }
                        }
                    },
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                    modifier = Modifier.weight(0.9f)
                )

                FluentTextField(
                    value = filter.keyword,
                    onValueChange = { v -> onUpdateFilter { it.copy(keyword = v) } },
                    label = { Text("内容关键字搜索", fontSize = 11.5.sp) },
                    singleLine = true,
                    trailingIcon = {
                        if (filter.keyword.isNotEmpty()) {
                            IconButton(onClick = { onUpdateFilter { it.copy(keyword = "") } }, modifier = Modifier.size(22.dp)) {
                                Icon(FluentIcons.Regular.Dismiss, null, Modifier.size(14.dp))
                            }
                        }
                    },
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                    modifier = Modifier.weight(1.2f)
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("最低级别:", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LogcatPriority.entries.forEach { level ->
                        FilterChip(
                            selected = filter.minPriority == level,
                            onClick = { onUpdateFilter { it.copy(minPriority = level) } },
                            label = { Text(level.code.toString(), fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    FilterChip(
                        selected = filter.onlyCrashAndAnr,
                        onClick = { onUpdateFilter { it.copy(onlyCrashAndAnr = !it.onlyCrashAndAnr) } },
                        leadingIcon = {
                            Icon(FluentIcons.Regular.Bug, null, Modifier.size(14.dp), tint = if (filter.onlyCrashAndAnr) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        },
                        label = { Text("仅看 Crash / ANR", fontSize = 12.sp, color = if (filter.onlyCrashAndAnr) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FluentTextButton(
                        onClick = { DesktopDialogs.copyToClipboard(filteredEntries.joinToString("\n") { it.rawLine }) },
                        enabled = filteredEntries.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(FluentIcons.Regular.Copy, null, Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)); Text("复制当前日志", fontSize = 12.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { onAutoScrollChange(!autoScroll) }) {
                        FluentCheckbox(checked = autoScroll, onCheckedChange = onAutoScrollChange, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp)); Text("跟随最新日志", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
