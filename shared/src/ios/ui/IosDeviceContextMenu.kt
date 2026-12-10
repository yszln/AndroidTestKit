package com.yszln.android.androidkit.ios.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.model.DevicePlatform
import com.yszln.android.androidkit.core.model.DeviceToolType
import com.yszln.android.androidkit.core.ui.DesktopDialogs
import com.yszln.android.androidkit.core.ui.FluentDropdownMenu
import com.yszln.android.androidkit.core.ui.FluentMenuDivider
import com.yszln.android.androidkit.core.ui.FluentMenuItem
import com.yszln.android.androidkit.ios.model.IosDevice
import com.yszln.android.androidkit.ios.model.IosDeviceAction
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.ArrowReset
import fluent.ui.system.icons.regular.Copy
import fluent.ui.system.icons.regular.DocumentText
import fluent.ui.system.icons.regular.FolderOpen
import fluent.ui.system.icons.regular.Open
import fluent.ui.system.icons.regular.PhoneUpdate
import fluent.ui.system.icons.regular.Power
import fluent.ui.system.icons.regular.Screenshot

/**
 * iOS 设备右键菜单。只保留 iOS 能实现的功能：安装 IPA、系统日志与文件窗口、截图、重启/关机、复制信息。
 * 安卓专有功能（ADB Root、无线切换、模拟器、ADB 调试、应用调试、APK/AAB 安装）不在此列出。
 */
@Composable
fun IosDeviceContextMenu(
    device: IosDevice,
    expanded: Boolean,
    offset: DpOffset,
    openToolTypes: Set<DeviceToolType>,
    onDismiss: () -> Unit,
    onOpenTool: (DeviceToolType) -> Unit,
    onAction: (IosDeviceAction) -> Unit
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
                device.udid,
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
            text = { Text("安装 IPA 安装包", fontSize = 12.5.sp) },
            onClick = { onDismiss(); onAction(IosDeviceAction.INSTALL_IPA) }
        )

        IosToolItem(DeviceToolType.LOGCAT, FluentIcons.Regular.DocumentText, device.isOnline, openToolTypes, onDismiss, onOpenTool)
        IosToolItem(DeviceToolType.FILES, FluentIcons.Regular.FolderOpen, device.isOnline, openToolTypes, onDismiss, onOpenTool)

        FluentMenuDivider()

        FluentMenuItem(
            enabled = device.isOnline,
            leadingIcon = { Icon(FluentIcons.Regular.Screenshot, null, Modifier.size(16.dp)) },
            text = { Text("一键屏幕截图", fontSize = 12.5.sp) },
            onClick = { onDismiss(); onAction(IosDeviceAction.SCREENSHOT) }
        )
        FluentMenuItem(
            enabled = device.isOnline,
            leadingIcon = { Icon(FluentIcons.Regular.ArrowReset, null, Modifier.size(16.dp)) },
            text = { Text("重启设备", fontSize = 12.5.sp) },
            onClick = { onDismiss(); onAction(IosDeviceAction.RESTART) }
        )
        FluentMenuItem(
            enabled = device.isOnline,
            leadingIcon = { Icon(FluentIcons.Regular.Power, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp)) },
            text = { Text("关机", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error) },
            onClick = { onDismiss(); onAction(IosDeviceAction.SHUTDOWN) }
        )

        FluentMenuDivider()

        FluentMenuItem(
            leadingIcon = { Icon(FluentIcons.Regular.Copy, null, Modifier.size(16.dp)) },
            text = { Text("复制设备 UDID", fontSize = 12.5.sp) },
            onClick = { onDismiss(); DesktopDialogs.copyToClipboard(device.udid) }
        )
        if (device.wifiAddress.isNotBlank()) {
            FluentMenuItem(
                leadingIcon = { Icon(FluentIcons.Regular.Copy, null, Modifier.size(16.dp)) },
                text = { Text("复制设备 IP (${device.wifiAddress})", fontSize = 12.5.sp) },
                onClick = { onDismiss(); DesktopDialogs.copyToClipboard(device.wifiAddress) }
            )
        }
    }
}

@Composable
private fun IosToolItem(
    tool: DeviceToolType,
    icon: ImageVector,
    online: Boolean,
    openToolTypes: Set<DeviceToolType>,
    onDismiss: () -> Unit,
    onOpenTool: (DeviceToolType) -> Unit
) {
    val isOpen = tool in openToolTypes
    FluentMenuItem(
        enabled = online || isOpen,
        leadingIcon = { Icon(icon, null, Modifier.size(16.dp)) },
        trailingIcon = { Icon(FluentIcons.Regular.Open, null, Modifier.size(14.dp)) },
        text = {
            val name = tool.titleFor(DevicePlatform.IOS)
            Text(
                if (isOpen) "定位$name 窗口" else "打开$name 窗口",
                fontSize = 12.5.sp,
                fontWeight = if (isOpen) FontWeight.Bold else FontWeight.Normal
            )
        },
        onClick = { onDismiss(); onOpenTool(tool) }
    )
}
