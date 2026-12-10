package com.yszln.android.androidkit.ios.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.FluentTextField
import com.yszln.android.androidkit.core.ui.InfoColors
import com.yszln.android.androidkit.ios.model.IosApp
import com.yszln.android.androidkit.ios.model.IosDevice
import com.yszln.android.androidkit.ios.model.IosLogLevel
import com.yszln.android.androidkit.ios.service.IosController
import com.yszln.android.androidkit.ios.service.IosFileController
import com.yszln.android.androidkit.ios.service.IosMirrorController
import com.yszln.android.androidkit.ios.service.IosSyslogController
import com.yszln.android.androidkit.ios.service.IosSyslogUiState
import com.yszln.android.androidkit.ios.service.IosToolsController
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.ArrowSync
import fluent.ui.system.icons.regular.Camera
import fluent.ui.system.icons.regular.Delete
import fluent.ui.system.icons.regular.PhoneUpdate
import fluent.ui.system.icons.regular.Play
import fluent.ui.system.icons.regular.Power

private enum class IosTab(val title: String) {
    OVERVIEW("概览"),
    SCREEN("屏幕"),
    APPS("应用"),
    FILES("文件"),
    LOGS("系统日志"),
    TOOLS("工具")
}

@Composable
fun IosWorkspace(
    device: IosDevice,
    ios: IosController,
    mirror: IosMirrorController,
    syslog: IosSyslogController,
    files: IosFileController,
    tools: IosToolsController,
    onPickIpa: () -> Unit,
    onStartLog: () -> Unit
) {
    val state by ios.state.collectAsStateWithLifecycle()
    val logState by syslog.state.collectAsStateWithLifecycle()
    var tab by remember(device.udid) { mutableStateOf(IosTab.OVERVIEW) }
    val busyAction = state.busyAction

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                device.displayName,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            IosBadge()
            Text(device.connection.label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (busyAction != null) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                Text(busyAction, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { ios.refreshDevices(manual = true) }, modifier = Modifier.size(28.dp)) {
                Icon(FluentIcons.Regular.ArrowSync, "刷新设备信息", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IosTab.entries.forEach { t ->
                val selected = t == tab
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else Color.Transparent,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { tab = t }
                ) {
                    Text(
                        t.title,
                        fontSize = 12.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                IosTab.OVERVIEW -> OverviewTab(device, busyAction == null, onPickIpa, ios::screenshot, ios::restart, ios::shutdown)
                IosTab.SCREEN -> IosScreenTab(device, state.apps, mirror, onInstallWda = onPickIpa)
                IosTab.APPS -> AppsTab(state.apps, state.isLoadingApps, busyAction == null, ios::loadApps, ios::launch, ios::killApp, ios::uninstall)
                IosTab.FILES -> IosFilesTab(device, state.apps, files)
                IosTab.LOGS -> LogsTab(logState, onStartLog, syslog::stop, syslog::clear, syslog::setFilter)
                IosTab.TOOLS -> IosToolsTab(device, tools)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverviewTab(
    device: IosDevice,
    idle: Boolean,
    onPickIpa: () -> Unit,
    onScreenshot: () -> Unit,
    onRestart: () -> Unit,
    onShutdown: () -> Unit
) {
    var pendingPower by remember(device.udid) { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DeviceInfoCard(device)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton(FluentIcons.Regular.PhoneUpdate, "安装 IPA", InfoColors.Package, idle, onPickIpa)
            ActionButton(FluentIcons.Regular.Camera, "截图", InfoColors.Resolution, idle, onScreenshot)
            ActionButton(FluentIcons.Regular.ArrowSync, "重启设备", InfoColors.Abi, idle) { pendingPower = "restart" }
            ActionButton(FluentIcons.Regular.Power, "关机", InfoColors.BatteryLow, idle) { pendingPower = "shutdown" }
        }
        Text(
            "可把 .ipa 文件直接拖入窗口安装。截图与启动应用依赖开发者模式（见「工具」页）。",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    pendingPower?.let { action ->
        val label = if (action == "restart") "重启" else "关机"
        AlertDialog(
            onDismissRequest = { pendingPower = null },
            title = { Text("确认$label", fontWeight = FontWeight.Bold) },
            text = { Text("确定要让「${device.displayName}」$label 吗？") },
            confirmButton = {
                FluentButton(
                    onClick = {
                        pendingPower = null
                        if (action == "restart") onRestart() else onShutdown()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("确认$label") }
            },
            dismissButton = { FluentTextButton(onClick = { pendingPower = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun ActionButton(icon: ImageVector, label: String, tint: Color, enabled: Boolean, onClick: () -> Unit) {
    FluentOutlinedButton(
        onClick,
        Modifier.width(132.dp).height(34.dp),
        enabled = enabled,
        shape = RoundedCornerShape(4.dp),
        contentPadding = PaddingValues(horizontal = 10.dp)
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = if (enabled) tint else LocalContentColor.current)
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 12.5.sp, maxLines = 1, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun DeviceInfoCard(device: IosDevice) {
    val rows = listOf(
        "系统" to listOf(device.systemName, device.osVersion, device.buildVersion.takeIf { it.isNotBlank() }?.let { "($it)" }.orEmpty())
            .filter { it.isNotBlank() }.joinToString(" "),
        "型号" to listOf(device.productType, device.modelNumber).filter { it.isNotBlank() }.joinToString(" / "),
        "序列号" to device.serialNumber,
        "UDID" to device.udid,
        "架构" to device.cpuArchitecture,
        "电量" to device.batteryLevel?.let { "$it%" }.orEmpty(),
        "Wi-Fi 地址" to device.wifiAddress,
        "连接方式" to device.connection.label
    ).filter { it.second.isNotBlank() }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        SelectionContainer {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                rows.forEach { (label, value) ->
                    Row(verticalAlignment = Alignment.Top) {
                        Text(label, Modifier.width(72.dp), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            value,
                            fontSize = 12.sp,
                            fontFamily = if (label == "UDID" || label == "序列号") FontFamily.Monospace else null,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppsTab(
    apps: List<IosApp>,
    isLoading: Boolean,
    idle: Boolean,
    onReload: () -> Unit,
    onLaunch: (IosApp) -> Unit,
    onKill: (IosApp) -> Unit,
    onUninstall: (IosApp) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }
    var pendingUninstall by remember { mutableStateOf<IosApp?>(null) }
    val visible = remember(apps, query, showSystem) {
        apps.filter { (showSystem || it.isUserApp) && (query.isBlank() || it.name.contains(query, true) || it.bundleId.contains(query, true)) }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FluentTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索应用名称或包名", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            FluentTextButton(onClick = { showSystem = !showSystem }) {
                Text(if (showSystem) "隐藏系统应用" else "显示系统应用", fontSize = 12.sp)
            }
            FluentTextButton(onClick = onReload, enabled = !isLoading) { Text("刷新列表", fontSize = 12.sp) }
        }
        when {
            isLoading && apps.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
            visible.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (apps.isEmpty()) "暂无应用数据" else "没有匹配的应用",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            else -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(visible, key = { it.bundleId }) { app ->
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(app.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOf(app.bundleId, app.version).filter { it.isNotBlank() }.joinToString("  ·  "),
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onLaunch(app) }, enabled = idle, modifier = Modifier.size(28.dp)) {
                                Icon(FluentIcons.Regular.Play, "启动", Modifier.size(16.dp), tint = if (idle) InfoColors.Android else LocalContentColor.current)
                            }
                            FluentTextButton(onClick = { onKill(app) }, enabled = idle, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                Text("强停", fontSize = 11.sp)
                            }
                            if (app.isUserApp) {
                                IconButton(onClick = { pendingUninstall = app }, enabled = idle, modifier = Modifier.size(28.dp)) {
                                    Icon(FluentIcons.Regular.Delete, "卸载", Modifier.size(16.dp), tint = if (idle) MaterialTheme.colorScheme.error else LocalContentColor.current)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingUninstall?.let { app ->
        AlertDialog(
            onDismissRequest = { pendingUninstall = null },
            title = { Text("确认卸载", fontWeight = FontWeight.Bold) },
            text = { Text("确定要卸载「${app.name}」(${app.bundleId}) 并删除其数据吗？") },
            confirmButton = {
                FluentButton(
                    onClick = { pendingUninstall = null; onUninstall(app) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("确认卸载") }
            },
            dismissButton = { FluentTextButton(onClick = { pendingUninstall = null }) { Text("取消") } }
        )
    }
}

@Composable
internal fun LogsTab(
    syslog: IosSyslogUiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onClear: () -> Unit,
    onFilterChange: (String) -> Unit
) {
    val entries = syslog.visibleEntries
    val listState = rememberLazyListState()
    LaunchedEffect(entries.size, syslog.isRunning) {
        if (syslog.isRunning && entries.isNotEmpty()) listState.scrollToItem(entries.lastIndex)
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (syslog.isRunning) {
                FluentOutlinedButton(onStop) { Text("停止", fontSize = 12.sp) }
            } else {
                FluentButton(onStart) { Text("开始抓取", fontSize = 12.sp) }
            }
            FluentTextButton(onClear) { Text("清空", fontSize = 12.sp) }
            FluentTextField(
                value = syslog.filter,
                onValueChange = onFilterChange,
                placeholder = { Text("过滤关键字（进程名 / 内容）", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Text("${entries.size} 行", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxSize()
        ) {
            if (entries.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        if (syslog.isRunning) "等待日志输出..." else "点击「开始抓取」查看设备系统日志",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                SelectionContainer {
                    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 4.dp), state = listState) {
                        items(entries.size) { i ->
                            val e = entries[i]
                            val color = when (e.level) {
                                IosLogLevel.ERROR, IosLogLevel.FAULT -> MaterialTheme.colorScheme.error
                                IosLogLevel.DEBUG -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            Text(e.raw, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = color, lineHeight = 15.sp)
                        }
                    }
                }
            }
        }
    }
}
