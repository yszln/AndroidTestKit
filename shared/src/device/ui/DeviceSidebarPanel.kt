package com.yszln.android.androidkit.device.ui

import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.FluentActionButton
import com.yszln.android.androidkit.core.ui.FluentSwitch
import com.yszln.android.androidkit.core.ui.IconSize
import com.yszln.android.androidkit.core.ui.InfoColors
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.Add
import fluent.ui.system.icons.regular.ArrowSync
import fluent.ui.system.icons.regular.Desktop
import fluent.ui.system.icons.regular.LinkAdd
import fluent.ui.system.icons.regular.Phone
import fluent.ui.system.icons.regular.PhoneLaptop
import fluent.ui.system.icons.regular.PhoneLinkSetup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.model.DeviceToolType
import com.yszln.android.androidkit.core.model.DeviceToolWindowKey
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.device.model.ConnectionType
import com.yszln.android.androidkit.emulator.model.AvdItem
import com.yszln.android.androidkit.emulator.model.EmulatorLaunchMode
import com.yszln.android.androidkit.emulator.ui.AvdItemCard
import com.yszln.android.androidkit.ios.model.IosDevice
import com.yszln.android.androidkit.ios.model.IosDeviceAction
import com.yszln.android.androidkit.ios.ui.IosDeviceCard

private enum class SidebarMode { CONNECTED_DEVICES, EMULATORS }

@Composable
fun DeviceSidebarPanel(
    devices: List<AdbDevice>,
    avdList: List<AvdItem>,
    selectedSerials: Set<String>,
    activeSingleSerial: String?,
    openWindowKeys: Set<DeviceToolWindowKey>,
    installedVersions: Map<String, String>,
    isRefreshing: Boolean,
    switchingUsbSerial: String?,
    autoRefresh: Boolean,
    onOpenConnectDialog: () -> Unit,
    onOpenCreateAvdDialog: () -> Unit,
    onRefresh: () -> Unit,
    onFocusDevice: (String) -> Unit,
    onToggleSelectCheckbox: (String) -> Unit,
    onSelectAll: () -> Unit,
    onAutoRefreshChange: (Boolean) -> Unit,
    onOpenDeviceInstaller: (AdbDevice) -> Unit,
    onOpenDeviceToolWindow: (AdbDevice, DeviceToolType) -> Unit,
    onScreenshotDevice: (AdbDevice) -> Unit,
    onSwitchUsbToWireless: (AdbDevice) -> Unit,
    onDisconnectWireless: (String) -> Unit,
    onDisconnectAllWireless: () -> Unit,
    onStopEmulatorBySerial: (String) -> Unit,
    onEnableAdbRootDevice: (AdbDevice) -> Unit,
    onRebootDevice: (AdbDevice, String) -> Unit,
    onLaunchAvd: (String, EmulatorLaunchMode) -> Unit,
    onStopAvd: (AvdItem) -> Unit,
    onEditAvdConfig: (AvdItem) -> Unit,
    onDeleteAvd: (AvdItem) -> Unit,
    onOpenAvdFolder: (AvdItem) -> Unit,
    onOpenAvdInstaller: (AvdItem) -> Unit,
    onOpenAvdToolWindow: (AvdItem, DeviceToolType) -> Unit,
    modifier: Modifier = Modifier,
    iosDevices: List<IosDevice> = emptyList(),
    activeIosUdid: String? = null,
    onFocusIosDevice: (String) -> Unit = {},
    onIosOpenTool: (IosDevice, DeviceToolType) -> Unit = { _, _ -> },
    onIosAction: (IosDevice, IosDeviceAction) -> Unit = { _, _ -> }
) {
    var sidebarMode by remember { mutableStateOf(SidebarMode.CONNECTED_DEVICES) }
    var pendingDeleteAvd by remember { mutableStateOf<AvdItem?>(null) }

    val onlineCount = devices.count { it.isOnline } + iosDevices.count { it.isOnline }
    val totalCount = devices.size + iosDevices.size
    val runningAvdCount = avdList.count { it.isRunning }
    val hasWireless = devices.any { it.connectionType == ConnectionType.WIRELESS }

    Surface(modifier = modifier.fillMaxHeight(), color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
        Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(FluentIcons.Regular.PhoneLaptop, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Text("设备管理", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (sidebarMode == SidebarMode.CONNECTED_DEVICES && devices.count { it.isOnline } > 1) {
                        FluentTextButton(
                            onClick = onSelectAll,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text("全选批量", fontSize = 11.5.sp)
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SidebarSegment(
                        selected = sidebarMode == SidebarMode.CONNECTED_DEVICES,
                        label = "已连设备 ($onlineCount/$totalCount)",
                        icon = FluentIcons.Regular.Phone,
                        onClick = { sidebarMode = SidebarMode.CONNECTED_DEVICES },
                        modifier = Modifier.weight(1f)
                    )
                    SidebarSegment(
                        selected = sidebarMode == SidebarMode.EMULATORS,
                        label = "模拟器 ($runningAvdCount/${avdList.size})",
                        icon = FluentIcons.Regular.Desktop,
                        onClick = { sidebarMode = SidebarMode.EMULATORS },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 紧凑工具行：连接/新建、刷新 + 自动刷新开关
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val isDeviceMode = sidebarMode == SidebarMode.CONNECTED_DEVICES
                FluentActionButton(
                    icon = if (isDeviceMode) FluentIcons.Regular.LinkAdd else FluentIcons.Regular.Add,
                    label = if (isDeviceMode) "连接设备" else "新建模拟器",
                    onClick = if (isDeviceMode) onOpenConnectDialog else onOpenCreateAvdDialog
                )
                if (isRefreshing) {
                    Row(Modifier.height(28.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(IconSize.Medium), strokeWidth = 1.5.dp)
                        Spacer(Modifier.width(4.dp))
                        Text("刷新中", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    FluentActionButton(FluentIcons.Regular.ArrowSync, "刷新", onRefresh, tint = InfoColors.Network)
                }
                Spacer(Modifier.weight(1f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { onAutoRefreshChange(!autoRefresh) }.padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text("自动刷新", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FluentSwitch(checked = autoRefresh, onCheckedChange = onAutoRefreshChange)
                }
            }

            if (sidebarMode == SidebarMode.CONNECTED_DEVICES) {
                if (devices.isEmpty() && iosDevices.isEmpty()) {
                    SidebarEmptyHint(
                        icon = FluentIcons.Regular.PhoneLinkSetup,
                        title = "当前暂无已连接设备",
                        body = "• 有线连接：插上数据线并开启「USB 调试」\n• 无线连接：点击上方「连接设备」\n• 虚拟设备：切至上方「模拟器」启动或新建\n• iOS 设备：点击左侧导航栏「iOS环境」完成驱动与组件准备",
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Text("右键设备打开菜单（安装 / 独立日志窗口 / 文件窗口等）", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(devices, key = { it.serial }) { dev ->
                            val openTools = remember(openWindowKeys, dev.serial) {
                                DeviceToolType.entries.filterTo(mutableSetOf()) {
                                    DeviceToolWindowKey(dev.serial, it) in openWindowKeys
                                }
                            }
                            ConnectedDeviceCard(
                                device = dev,
                                isBatchChecked = dev.serial in selectedSerials,
                                isActiveFocused = dev.serial == activeSingleSerial,
                                openToolTypes = openTools,
                                installedVersion = installedVersions[dev.serial],
                                isSwitchingWireless = switchingUsbSerial == dev.serial,
                                onFocus = { onFocusDevice(dev.serial) },
                                onToggleCheckbox = { onToggleSelectCheckbox(dev.serial) },
                                onOpenInstaller = { onOpenDeviceInstaller(dev) },
                                onOpenToolWindow = { tool -> onOpenDeviceToolWindow(dev, tool) },
                                onScreenshot = { onScreenshotDevice(dev) },
                                onSwitchToWireless = { onSwitchUsbToWireless(dev) },
                                onDisconnectWireless = { onDisconnectWireless(dev.serial) },
                                onStopEmulator = { onStopEmulatorBySerial(dev.serial) },
                                onEnableAdbRoot = { onEnableAdbRootDevice(dev) },
                                onReboot = { mode -> onRebootDevice(dev, mode) }
                            )
                        }
                        if (iosDevices.isNotEmpty()) {
                            item(key = "ios-header") {
                                Text("iOS 设备", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            items(iosDevices, key = { "ios-" + it.udid }) { dev ->
                                val openTools = remember(openWindowKeys, dev.udid) {
                                    DeviceToolType.entries.filterTo(mutableSetOf()) {
                                        DeviceToolWindowKey(dev.udid, it) in openWindowKeys
                                    }
                                }
                                IosDeviceCard(
                                    device = dev,
                                    isActiveFocused = dev.udid == activeIosUdid,
                                    openToolTypes = openTools,
                                    onFocus = { onFocusIosDevice(dev.udid) },
                                    onOpenTool = { tool -> onIosOpenTool(dev, tool) },
                                    onAction = { action -> onIosAction(dev, action) }
                                )
                            }
                        }
                    }
                }
            } else {
                if (avdList.isEmpty()) {
                    SidebarEmptyHint(
                        icon = FluentIcons.Regular.Desktop,
                        title = "本机暂无已创建的模拟器",
                        body = "点击上方「新建模拟器」即可基于本机 Android SDK 镜像快速创建虚拟测试设备",
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Text("点击打开/关闭模拟器 · 右键可冷启动、重置、改配、删除或打开日志窗口", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(avdList, key = { it.name }) { avd ->
                            val openTools = remember(openWindowKeys, avd.runningDeviceSerial) {
                                val serial = avd.runningDeviceSerial ?: return@remember emptySet()
                                DeviceToolType.entries.filterTo(mutableSetOf()) {
                                    DeviceToolWindowKey(serial, it) in openWindowKeys
                                }
                            }
                            AvdItemCard(
                                avd = avd,
                                isActiveFocused = avd.isRunning && avd.runningDeviceSerial == activeSingleSerial,
                                openToolTypes = openTools,
                                onFocusRunning = { avd.runningDeviceSerial?.let(onFocusDevice) },
                                onLaunch = { mode -> onLaunchAvd(avd.name, mode) },
                                onStop = { onStopAvd(avd) },
                                onEditConfig = { onEditAvdConfig(avd) },
                                onOpenFolder = { onOpenAvdFolder(avd) },
                                onRequestDelete = { pendingDeleteAvd = avd },
                                onOpenInstaller = { onOpenAvdInstaller(avd) },
                                onOpenToolWindow = { tool -> onOpenAvdToolWindow(avd, tool) },
                                onScreenshotRunning = {
                                    devices.firstOrNull { it.serial == avd.runningDeviceSerial }?.let(onScreenshotDevice)
                                }
                            )
                        }
                    }
                }
            }

            if (hasWireless) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    FluentTextButton(onClick = onDisconnectAllWireless, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp), modifier = Modifier.height(26.dp)) {
                        Text("断开无线", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    pendingDeleteAvd?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteAvd = null },
            title = { Text("确认删除模拟器", fontWeight = FontWeight.Bold) },
            text = { Text("确定要永久删除模拟器「${target.displayName} (${target.name})」及其所有数据文件吗？此操作不可恢复。") },
            confirmButton = {
                FluentButton(
                    onClick = { pendingDeleteAvd = null; onDeleteAvd(target) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("确认删除") }
            },
            dismissButton = {
                FluentTextButton(onClick = { pendingDeleteAvd = null }) { Text("取消") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SidebarIconAction(icon: ImageVector, tooltip: String, tint: Color, onClick: () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below, 4.dp),
        tooltip = { PlainTooltip { Text(tooltip) } },
        state = rememberTooltipState()
    ) {
        IconButton(onClick = onClick, modifier = Modifier.size(28.dp)) {
            Icon(icon, tooltip, Modifier.size(16.dp), tint = tint)
        }
    }
}

@Composable
private fun SidebarSegment(
    selected: Boolean,
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
        shadowElevation = if (selected) 1.dp else 0.dp,
        modifier = modifier.clip(RoundedCornerShape(4.dp)).clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SidebarEmptyHint(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
            Icon(icon, null, modifier = Modifier.size(46.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(body, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 18.sp)
        }
    }
}
