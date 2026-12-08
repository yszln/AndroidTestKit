package com.yszln.android.androidkit.device.ui

import com.yszln.android.androidkit.core.ui.FluentDropdownMenu
import com.yszln.android.androidkit.core.ui.FluentMenuItem
import com.yszln.android.androidkit.core.ui.FluentMenuDivider
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.ArrowReset
import fluent.ui.system.icons.regular.Bug
import fluent.ui.system.icons.regular.Copy
import fluent.ui.system.icons.regular.DocumentText
import fluent.ui.system.icons.regular.FolderOpen
import fluent.ui.system.icons.regular.LinkDismiss
import fluent.ui.system.icons.regular.Open
import fluent.ui.system.icons.regular.PhoneUpdate
import fluent.ui.system.icons.regular.Power
import fluent.ui.system.icons.regular.Screenshot
import fluent.ui.system.icons.regular.ShieldKeyhole
import fluent.ui.system.icons.regular.WiFi1
import fluent.ui.system.icons.regular.WindowConsole
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.model.DeviceToolType
import com.yszln.android.androidkit.core.ui.DesktopDialogs
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.device.model.ConnectionType

@Composable
fun ConnectedDeviceContextMenu(
    device: AdbDevice,
    expanded: Boolean,
    offset: DpOffset,
    openToolTypes: Set<DeviceToolType>,
    onDismiss: () -> Unit,
    onOpenInstaller: () -> Unit,
    onOpenToolWindow: (DeviceToolType) -> Unit,
    onScreenshot: () -> Unit,
    onSwitchToWireless: () -> Unit,
    onDisconnectWireless: () -> Unit,
    onStopEmulator: () -> Unit,
    onEnableAdbRoot: () -> Unit,
    onReboot: (String) -> Unit
) {
    FluentDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        offset = offset,
        modifier = Modifier.width(245.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
            Text(device.displayName, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${device.serial} (${device.connectionType.label})",
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        FluentMenuDivider()

        FluentMenuItem(
            enabled = device.isOnline,
            leadingIcon = { Icon(FluentIcons.Regular.PhoneUpdate, null, Modifier.size(16.dp)) },
            text = {
                Text(
                    "安装应用 (APK / AAB)",
                    fontSize = 12.5.sp
                )
            },
            onClick = { onDismiss(); onOpenInstaller() }
        )
        FluentMenuItem(
            enabled = device.isOnline || DeviceToolType.LOGCAT in openToolTypes,
            leadingIcon = { Icon(FluentIcons.Regular.DocumentText, null, Modifier.size(16.dp)) },
            trailingIcon = { Icon(FluentIcons.Regular.Open, null, Modifier.size(14.dp)) },
            text = {
                val isOpen = DeviceToolType.LOGCAT in openToolTypes
                Text(
                    if (isOpen) "定位 Logcat 日志窗口" else "打开 Logcat 实时日志",
                    fontSize = 12.5.sp,
                    fontWeight = if (isOpen) FontWeight.Bold else FontWeight.Normal
                )
            },
            onClick = { onDismiss(); onOpenToolWindow(DeviceToolType.LOGCAT) }
        )
        FluentMenuItem(
            enabled = device.isOnline || DeviceToolType.FILES in openToolTypes,
            leadingIcon = { Icon(FluentIcons.Regular.FolderOpen, null, Modifier.size(16.dp)) },
            trailingIcon = { Icon(FluentIcons.Regular.Open, null, Modifier.size(14.dp)) },
            text = {
                val isOpen = DeviceToolType.FILES in openToolTypes
                Text(
                    if (isOpen) "定位 ADB 文件管理窗口" else "打开 ADB 文件管理",
                    fontSize = 12.5.sp,
                    fontWeight = if (isOpen) FontWeight.Bold else FontWeight.Normal
                )
            },
            onClick = { onDismiss(); onOpenToolWindow(DeviceToolType.FILES) }
        )
        FluentMenuItem(
            enabled = device.isOnline || DeviceToolType.ADB in openToolTypes,
            leadingIcon = { Icon(FluentIcons.Regular.WindowConsole, null, Modifier.size(16.dp)) },
            trailingIcon = { Icon(FluentIcons.Regular.Open, null, Modifier.size(14.dp)) },
            text = { Text("ADB 调试", fontSize = 12.5.sp) },
            onClick = { onDismiss(); onOpenToolWindow(DeviceToolType.ADB) }
        )
        FluentMenuItem(
            enabled = device.isOnline || DeviceToolType.APP_DEBUG in openToolTypes,
            leadingIcon = { Icon(FluentIcons.Regular.Bug, null, Modifier.size(16.dp)) },
            trailingIcon = { Icon(FluentIcons.Regular.Open, null, Modifier.size(14.dp)) },
            text = { Text("应用调试", fontSize = 12.5.sp) },
            onClick = { onDismiss(); onOpenToolWindow(DeviceToolType.APP_DEBUG) }
        )

        FluentMenuDivider()

        FluentMenuItem(
            enabled = device.isOnline,
            leadingIcon = { Icon(FluentIcons.Regular.Screenshot, null, Modifier.size(16.dp)) },
            text = { Text("一键屏幕截图", fontSize = 12.5.sp) },
            onClick = { onDismiss(); onScreenshot() }
        )

        if (device.connectionType == ConnectionType.WIRED && device.isOnline) {
            FluentMenuItem(
                leadingIcon = { Icon(FluentIcons.Regular.WiFi1, null, Modifier.size(16.dp)) },
                text = { Text("USB 转无线连接 (5555)", fontSize = 12.5.sp) },
                onClick = { onDismiss(); onSwitchToWireless() }
            )
        }
        if (device.connectionType == ConnectionType.WIRELESS) {
            FluentMenuItem(
                leadingIcon = { Icon(FluentIcons.Regular.LinkDismiss, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp)) },
                text = { Text("断开无线连接", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error) },
                onClick = { onDismiss(); onDisconnectWireless() }
            )
        }
        if (device.connectionType == ConnectionType.EMULATOR) {
            FluentMenuItem(
                leadingIcon = { Icon(FluentIcons.Regular.Power, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp)) },
                text = { Text("关闭模拟器", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error) },
                onClick = { onDismiss(); onStopEmulator() }
            )
        }

        FluentMenuItem(
            enabled = device.isOnline,
            leadingIcon = { Icon(FluentIcons.Regular.ShieldKeyhole, null, Modifier.size(16.dp)) },
            text = { Text("ADB Root 提权", fontSize = 12.5.sp) },
            onClick = { onDismiss(); onEnableAdbRoot() }
        )
        FluentMenuItem(
            enabled = device.isOnline,
            leadingIcon = { Icon(FluentIcons.Regular.ArrowReset, null, Modifier.size(16.dp)) },
            text = { Text("重启设备", fontSize = 12.5.sp) },
            onClick = { onDismiss(); onReboot("") }
        )

        FluentMenuDivider()

        FluentMenuItem(
            leadingIcon = { Icon(FluentIcons.Regular.Copy, null, Modifier.size(16.dp)) },
            text = { Text("复制设备序列号", fontSize = 12.5.sp) },
            onClick = { onDismiss(); DesktopDialogs.copyToClipboard(device.serial) }
        )
        if (!device.ipAddress.isNullOrBlank()) {
            FluentMenuItem(
                leadingIcon = { Icon(FluentIcons.Regular.Copy, null, Modifier.size(16.dp)) },
                text = { Text("复制设备 IP (${device.ipAddress})", fontSize = 12.5.sp) },
                onClick = { onDismiss(); DesktopDialogs.copyToClipboard(device.ipAddress) }
            )
        }
    }
}
