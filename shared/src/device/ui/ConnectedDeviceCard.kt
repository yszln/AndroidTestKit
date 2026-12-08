package com.yszln.android.androidkit.device.ui

import com.yszln.android.androidkit.core.ui.AndroidRobotIcon
import com.yszln.android.androidkit.core.ui.FluentCheckbox
import com.yszln.android.androidkit.core.ui.InfoChip
import com.yszln.android.androidkit.core.ui.InfoChipFlow
import com.yszln.android.androidkit.core.ui.InfoColors
import fluent.ui.system.icons.regular.Battery0
import fluent.ui.system.icons.regular.Battery10
import fluent.ui.system.icons.regular.Battery5
import fluent.ui.system.icons.regular.DeveloperBoard
import fluent.ui.system.icons.regular.NumberSymbol
import fluent.ui.system.icons.regular.Phone
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.Desktop
import fluent.ui.system.icons.regular.MoreVertical
import fluent.ui.system.icons.regular.UsbPlug
import fluent.ui.system.icons.regular.WiFi1
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.model.DeviceToolType
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.device.model.ConnectionType
import com.yszln.android.androidkit.device.model.DeviceState

@Composable
fun ConnectedDeviceCard(
    device: AdbDevice,
    isBatchChecked: Boolean,
    isActiveFocused: Boolean,
    openToolTypes: Set<DeviceToolType>,
    installedVersion: String?,
    isSwitchingWireless: Boolean,
    onFocus: () -> Unit,
    onToggleCheckbox: () -> Unit,
    onOpenInstaller: () -> Unit,
    onOpenToolWindow: (DeviceToolType) -> Unit,
    onScreenshot: () -> Unit,
    onSwitchToWireless: () -> Unit,
    onDisconnectWireless: () -> Unit,
    onStopEmulator: () -> Unit,
    onEnableAdbRoot: () -> Unit,
    onReboot: (String) -> Unit
) {
    val density = LocalDensity.current
    var menuExpanded by remember { mutableStateOf(false) }
    var menuOffset by remember { mutableStateOf(DpOffset.Zero) }

    val borderColor = when {
        isActiveFocused -> MaterialTheme.colorScheme.primary
        !device.isOnline -> MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
        isBatchChecked -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
    }
    val containerColor = when {
        isActiveFocused -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        isBatchChecked -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.18f)
        else -> MaterialTheme.colorScheme.surface
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(if (isActiveFocused) 1.8.dp else 1.dp, borderColor),
            color = containerColor,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .pointerInput(device.serial) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                event.changes.firstOrNull()?.position?.let { pos ->
                                    with(density) { menuOffset = DpOffset(pos.x.toDp(), pos.y.toDp()) }
                                }
                                event.changes.forEach { it.consume() }
                                menuExpanded = true
                            }
                        }
                    }
                }
                .clickable(enabled = device.isOnline) { onFocus() }
        ) {
            Column(
                modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FluentCheckbox(
                        checked = isBatchChecked,
                        onCheckedChange = { onToggleCheckbox() },
                        enabled = device.isOnline,
                        modifier = Modifier.size(18.dp)
                    )

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = device.displayName,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            ConnectionTypeBadge(device.connectionType)
                        }
                        InfoChipFlow {
                            InfoChip(FluentIcons.Regular.NumberSymbol, device.serial, InfoColors.Serial, fontSize = 9.5.sp, monospace = true)
                            if (device.connectionType == ConnectionType.WIRED && !device.ipAddress.isNullOrBlank()) {
                                InfoChip(FluentIcons.Regular.WiFi1, device.ipAddress, InfoColors.Network, fontSize = 9.5.sp, monospace = true)
                            }
                        }
                    }

                    if (isSwitchingWireless) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 1.5.dp)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            IconButton(
                                onClick = { menuOffset = DpOffset(180.dp, 28.dp); menuExpanded = true },
                                modifier = Modifier.size(22.dp)
                            ) {
                                Icon(FluentIcons.Regular.MoreVertical, "设备菜单", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                if (device.isOnline) {
                    InfoChipFlow(modifier = Modifier.padding(start = 24.dp)) {
                        if (device.androidVersion.isNotBlank()) {
                            // 系统版本：保持较大字号，API 级别放在其后
                            InfoChip(
                                AndroidRobotIcon, device.androidVersion, InfoColors.Android,
                                fontSize = 11.5.sp, iconSize = 13.dp,
                                textColor = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        device.sdkInt?.let {
                            InfoChip(FluentIcons.Regular.Phone, "API $it", InfoColors.Sdk, fontSize = 9.5.sp, iconSize = 10.dp)
                        }
                        if (device.primaryAbi.isNotBlank()) {
                            InfoChip(FluentIcons.Regular.DeveloperBoard, device.primaryAbi, InfoColors.Abi, fontSize = 9.5.sp, iconSize = 10.dp)
                        }
                        if (device.resolution.isNotBlank()) {
                            InfoChip(FluentIcons.Regular.Desktop, device.resolution, InfoColors.Resolution, fontSize = 9.5.sp, iconSize = 10.dp)
                        }
                        device.batteryLevel?.let { level ->
                            val icon = when {
                                level <= 15 -> FluentIcons.Regular.Battery0
                                level <= 60 -> FluentIcons.Regular.Battery5
                                else -> FluentIcons.Regular.Battery10
                            }
                            InfoChip(
                                icon, "$level%",
                                if (level <= 15) InfoColors.BatteryLow else InfoColors.BatteryOk,
                                fontSize = 9.5.sp, iconSize = 10.dp
                            )
                        }
                    }
                    if (installedVersion != null || openToolTypes.isNotEmpty()) {
                        Row(
                            modifier = Modifier.padding(start = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (installedVersion != null) {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
                                ) {
                                    Text(
                                        text = "已装版本: $installedVersion",
                                        fontSize = 9.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            openToolTypes.forEach { tool ->
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { onOpenToolWindow(tool) }
                                ) {
                                    Text(
                                        text = "${tool.title}窗口",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(start = 24.dp)
                    ) {
                        Box(
                            modifier = Modifier.size(6.dp).clip(CircleShape).background(
                                if (device.state == DeviceState.UNAUTHORIZED) Color(0xFFF29900) else MaterialTheme.colorScheme.error
                            )
                        )
                        Text(device.state.label, fontSize = 10.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        ConnectedDeviceContextMenu(
            device = device,
            expanded = menuExpanded,
            offset = menuOffset,
            openToolTypes = openToolTypes,
            onDismiss = { menuExpanded = false },
            onOpenInstaller = onOpenInstaller,
            onOpenToolWindow = onOpenToolWindow,
            onScreenshot = onScreenshot,
            onSwitchToWireless = onSwitchToWireless,
            onDisconnectWireless = onDisconnectWireless,
            onStopEmulator = onStopEmulator,
            onEnableAdbRoot = onEnableAdbRoot,
            onReboot = onReboot
        )
    }
}

@Composable
internal fun ConnectionTypeBadge(type: ConnectionType) {
    val (bg, fg, icon) = when (type) {
        ConnectionType.WIRED -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            FluentIcons.Regular.UsbPlug
        )
        ConnectionType.WIRELESS -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            FluentIcons.Regular.WiFi1
        )
        ConnectionType.EMULATOR -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onSurface,
            FluentIcons.Regular.Desktop
        )
    }
    Surface(shape = RoundedCornerShape(4.dp), color = bg) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(9.dp))
            Text(type.label, fontSize = 9.sp, color = fg, fontWeight = FontWeight.Medium)
        }
    }
}
