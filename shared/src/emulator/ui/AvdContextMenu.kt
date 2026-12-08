package com.yszln.android.androidkit.emulator.ui

import com.yszln.android.androidkit.core.ui.FluentDropdownMenu
import com.yszln.android.androidkit.core.ui.FluentMenuItem
import com.yszln.android.androidkit.core.ui.FluentMenuDivider
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.Broom
import fluent.ui.system.icons.regular.Bug
import fluent.ui.system.icons.regular.Delete
import fluent.ui.system.icons.regular.DocumentText
import fluent.ui.system.icons.regular.Folder
import fluent.ui.system.icons.regular.FolderOpen
import fluent.ui.system.icons.regular.Open
import fluent.ui.system.icons.regular.Options
import fluent.ui.system.icons.regular.PhoneUpdate
import fluent.ui.system.icons.regular.Play
import fluent.ui.system.icons.regular.Power
import fluent.ui.system.icons.regular.Replay
import fluent.ui.system.icons.regular.Screenshot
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
import com.yszln.android.androidkit.emulator.model.AvdItem
import com.yszln.android.androidkit.emulator.model.EmulatorLaunchMode

@Composable
fun AvdContextMenu(
    avd: AvdItem,
    expanded: Boolean,
    offset: DpOffset,
    openToolTypes: Set<DeviceToolType>,
    onDismiss: () -> Unit,
    onLaunch: (EmulatorLaunchMode) -> Unit,
    onStop: () -> Unit,
    onEditConfig: () -> Unit,
    onOpenFolder: () -> Unit,
    onRequestDelete: () -> Unit,
    onOpenInstaller: () -> Unit,
    onOpenToolWindow: (DeviceToolType) -> Unit,
    onScreenshotRunning: () -> Unit
) {
    FluentDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        offset = offset,
        modifier = Modifier.width(245.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
            Text(avd.displayName, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (avd.isRunning) "状态: 运行中 (${avd.runningDeviceSerial})" else "状态: 已关闭 (${avd.name})",
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        FluentMenuDivider()

        if (avd.isRunning) {
            FluentMenuItem(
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
                leadingIcon = { Icon(FluentIcons.Regular.WindowConsole, null, Modifier.size(16.dp)) },
                trailingIcon = { Icon(FluentIcons.Regular.Open, null, Modifier.size(14.dp)) },
                text = { Text("ADB 调试", fontSize = 12.5.sp) },
                onClick = { onDismiss(); onOpenToolWindow(DeviceToolType.ADB) }
            )
            FluentMenuItem(
                leadingIcon = { Icon(FluentIcons.Regular.Bug, null, Modifier.size(16.dp)) },
                trailingIcon = { Icon(FluentIcons.Regular.Open, null, Modifier.size(14.dp)) },
                text = { Text("应用调试", fontSize = 12.5.sp) },
                onClick = { onDismiss(); onOpenToolWindow(DeviceToolType.APP_DEBUG) }
            )
            FluentMenuDivider()
            FluentMenuItem(
                leadingIcon = { Icon(FluentIcons.Regular.Screenshot, null, Modifier.size(16.dp)) },
                text = { Text("一键屏幕截图", fontSize = 12.5.sp) },
                onClick = { onDismiss(); onScreenshotRunning() }
            )
            FluentMenuItem(
                leadingIcon = { Icon(FluentIcons.Regular.Power, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp)) },
                text = { Text("关闭模拟器", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error) },
                onClick = { onDismiss(); onStop() }
            )
        } else {
            FluentMenuItem(
                leadingIcon = { Icon(FluentIcons.Regular.Play, null, Modifier.size(16.dp)) },
                text = { Text("快速启动模拟器", fontSize = 12.5.sp) },
                onClick = { onDismiss(); onLaunch(EmulatorLaunchMode.NORMAL) }
            )
            FluentMenuItem(
                leadingIcon = { Icon(FluentIcons.Regular.Replay, null, Modifier.size(16.dp)) },
                text = { Text("冷启动 (不加载快照)", fontSize = 12.5.sp) },
                onClick = { onDismiss(); onLaunch(EmulatorLaunchMode.COLD_BOOT) }
            )
            FluentMenuItem(
                leadingIcon = { Icon(FluentIcons.Regular.Broom, null, Modifier.size(16.dp)) },
                text = { Text("重置出厂数据并启动", fontSize = 12.5.sp) },
                onClick = { onDismiss(); onLaunch(EmulatorLaunchMode.WIPE_DATA) }
            )
            FluentMenuDivider()
            FluentMenuItem(
                leadingIcon = { Icon(FluentIcons.Regular.Options, null, Modifier.size(16.dp)) },
                text = { Text("修改硬件配置 (内存/分辨率)", fontSize = 12.5.sp) },
                onClick = { onDismiss(); onEditConfig() }
            )
        }

        FluentMenuDivider()

        FluentMenuItem(
            leadingIcon = { Icon(FluentIcons.Regular.Folder, null, Modifier.size(16.dp)) },
            text = { Text("打开模拟器本地目录", fontSize = 12.5.sp) },
            onClick = { onDismiss(); onOpenFolder() }
        )

        if (!avd.isRunning) {
            FluentMenuItem(
                leadingIcon = { Icon(FluentIcons.Regular.Delete, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp)) },
                text = { Text("删除模拟器", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error) },
                onClick = { onDismiss(); onRequestDelete() }
            )
        }
    }
}
