package com.yszln.android.androidkit.logcat.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.model.PackageIndexEntry
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.logcat.model.LogcatEntry
import com.yszln.android.androidkit.logcat.model.LogcatFilter

@Composable
fun LogcatWorkspace(
    targetDevice: AdbDevice,
    entries: List<LogcatEntry>,
    resolvedPids: Set<String>,
    filter: LogcatFilter,
    isStreaming: Boolean,
    isPaused: Boolean,
    suggestedPackageName: String,
    packageIndex: List<PackageIndexEntry> = emptyList(),
    isLoadingPackageIndex: Boolean = false,
    onRefreshPackageIndex: (force: Boolean) -> Unit = {},
    onStartOrReconnect: () -> Unit,
    onTogglePause: () -> Unit,
    onStop: () -> Unit,
    onClearLocal: () -> Unit,
    onClearDeviceBuffer: () -> Unit,
    onUpdateFilter: ((LogcatFilter) -> LogcatFilter) -> Unit,
    onExportFilteredLogs: (List<LogcatEntry>) -> Unit,
    modifier: Modifier = Modifier
) {
    var autoScroll by remember { mutableStateOf(true) }
    var stoppedManually by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val filteredEntries = remember(entries, filter, resolvedPids) {
        entries.filter { filter.matches(it, resolvedPids) }
    }

    LaunchedEffect(targetDevice.serial, targetDevice.isOnline) {
        if (targetDevice.isOnline && !isStreaming && !stoppedManually) {
            onStartOrReconnect()
        }
    }

    LaunchedEffect(filteredEntries.size, autoScroll, isPaused) {
        if (autoScroll && !isPaused && filteredEntries.isNotEmpty()) {
            listState.scrollToItem(filteredEntries.lastIndex)
        }
    }

    Column(modifier = modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LogcatFilterHeader(
            targetDevice = targetDevice,
            totalCount = entries.size,
            filteredEntries = filteredEntries,
            resolvedPids = resolvedPids,
            filter = filter,
            isStreaming = isStreaming,
            isPaused = isPaused,
            autoScroll = autoScroll,
            suggestedPackageName = suggestedPackageName,
            packageIndex = packageIndex,
            isLoadingPackageIndex = isLoadingPackageIndex,
            onRefreshPackageIndex = onRefreshPackageIndex,
            onAutoScrollChange = { autoScroll = it },
            onStartOrReconnect = {
                stoppedManually = false
                onStartOrReconnect()
            },
            onTogglePause = onTogglePause,
            onStop = {
                stoppedManually = true
                onStop()
            },
            onClearLocal = onClearLocal,
            onClearDeviceBuffer = onClearDeviceBuffer,
            onUpdateFilter = onUpdateFilter,
            onExportFilteredLogs = onExportFilteredLogs
        )

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = Color(0xFF0F141A),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            when {
                filteredEntries.isNotEmpty() -> {
                    SelectionContainer {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            items(filteredEntries, key = { it.id }) { entry ->
                                LogcatEntryRow(
                                    entry = entry,
                                    onFilterByTag = { tag -> onUpdateFilter { it.copy(tagFilter = tag) } }
                                )
                            }
                        }
                    }
                }
                !targetDevice.isOnline && entries.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "设备 ${targetDevice.displayName} (${targetDevice.serial}) 当前已离线，重连后将自动恢复采集",
                            color = Color(0xFF8B949E),
                            fontSize = 13.sp
                        )
                    }
                }
                else -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            if (entries.isEmpty()) "等待设备输出 Logcat 日志..."
                            else "当前过滤条件下暂无匹配日志（共缓存 ${entries.size} 条）",
                            color = Color(0xFF8B949E),
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}
