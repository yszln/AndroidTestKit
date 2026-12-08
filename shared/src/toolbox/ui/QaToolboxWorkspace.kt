package com.yszln.android.androidkit.toolbox.ui

import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import com.yszln.android.androidkit.core.ui.IconSize
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.Apps
import fluent.ui.system.icons.regular.AppsSettings
import fluent.ui.system.icons.regular.ArrowReset
import fluent.ui.system.icons.regular.ArrowSync
import fluent.ui.system.icons.regular.Broom
import fluent.ui.system.icons.regular.DeleteDismiss
import fluent.ui.system.icons.regular.DeleteLines
import fluent.ui.system.icons.regular.Play
import fluent.ui.system.icons.regular.RecordStop
import fluent.ui.system.icons.regular.Screenshot
import fluent.ui.system.icons.regular.WindowConsole
import fluent.ui.system.icons.regular.Wrench
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.model.PackageIndexEntry
import com.yszln.android.androidkit.core.ui.PackageIndexTextField
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.device.service.DeviceCommand

@Composable
internal fun QaToolboxWorkspace(
    selectedDevices: List<AdbDevice>,
    packageNameInput: String,
    isRunningAction: Boolean,
    onPackageNameChange: (String) -> Unit,
    onLaunchApp: () -> Unit,
    onForceStopApp: () -> Unit,
    onClearData: () -> Unit,
    onUninstallApp: (keepData: Boolean) -> Unit,
    onOpenAppSettings: () -> Unit,
    onCaptureScreenshot: () -> Unit,
    onRebootDevice: (mode: String) -> Unit,
    onRestartAdb: () -> Unit,
    packageIndex: List<PackageIndexEntry> = emptyList(),
    isLoadingPackageIndex: Boolean = false,
    onRefreshPackageIndex: (force: Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    onDeviceCommand: (DeviceCommand) -> Unit
) {
    val selectedSerialsKey = selectedDevices.joinToString(",") { it.serial }
    LaunchedEffect(selectedSerialsKey) {
        if (selectedDevices.isNotEmpty()) {
            onRefreshPackageIndex(false)
        }
    }
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (selectedDevices.isEmpty()) {
            Text("设备已离线", style = MaterialTheme.typography.bodyMedium)
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("常用 ADB 命令", style = MaterialTheme.typography.titleSmall)
            DeviceCommand.entries.chunked(3).forEach { actions ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    actions.forEach { action ->
                        FluentOutlinedButton(
                            onClick = { onDeviceCommand(action) },
                            enabled = selectedDevices.isNotEmpty(),
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Icon(FluentIcons.Regular.WindowConsole, null, Modifier.size(IconSize.Medium))
                            Spacer(Modifier.width(5.dp))
                            Text(action.label, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(FluentIcons.Regular.Apps, null, Modifier.size(IconSize.Regular), tint = MaterialTheme.colorScheme.primary)
                    Text("应用管控", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }

                PackageIndexTextField(
                    value = packageNameInput,
                    onValueChange = onPackageNameChange,
                    packageIndex = packageIndex,
                    isLoadingIndex = isLoadingPackageIndex,
                    hasOnlineDevice = selectedDevices.isNotEmpty(),
                    label = { Text("目标应用包名 (Package Name，点击或输入打开应用索引 · 运行中优先)") },
                    placeholder = { Text("例如 com.example.myapp") },
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 13.5.sp),
                    onRequestRefreshIndex = onRefreshPackageIndex,
                    modifier = Modifier.fillMaxWidth()
                )

                val appEnabled = selectedDevices.isNotEmpty() && packageNameInput.isNotBlank() && !isRunningAction

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    QuickActionTile(FluentIcons.Regular.Play, "启动应用", "自动解析主入口并拉起 App", appEnabled, onClick = onLaunchApp, modifier = Modifier.weight(1f))
                    QuickActionTile(FluentIcons.Regular.RecordStop, "强行停止 (Force Stop)", "模拟冷启动前彻底杀进程", appEnabled, onClick = onForceStopApp, modifier = Modifier.weight(1f))
                    QuickActionTile(FluentIcons.Regular.Broom, "清空应用数据与缓存", "重置为首次安装纯净状态 (pm clear)", appEnabled, onClick = onClearData, modifier = Modifier.weight(1f))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    QuickActionTile(FluentIcons.Regular.AppsSettings, "打开手机应用详情页", "手机直达权限、通知与存储设置页", appEnabled, onClick = onOpenAppSettings, modifier = Modifier.weight(1f))
                    QuickActionTile(FluentIcons.Regular.DeleteLines, "保留数据卸载 (-k)", "卸载安装包但保留本地数据目录", appEnabled, onClick = { onUninstallApp(true) }, modifier = Modifier.weight(1f))
                    QuickActionTile(FluentIcons.Regular.DeleteDismiss, "彻底卸载应用", "完全移除被测包及全部数据", appEnabled, isDanger = true, onClick = { onUninstallApp(false) }, modifier = Modifier.weight(1f))
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(FluentIcons.Regular.Wrench, null, Modifier.size(IconSize.Regular), tint = MaterialTheme.colorScheme.secondary)
                    Text("设备截图与系统工具", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }

                val devEnabled = selectedDevices.isNotEmpty() && !isRunningAction
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    QuickActionTile(FluentIcons.Regular.Screenshot, "一键屏幕截图", "抓取原图保存至桌面并自动打开文件夹", devEnabled, onClick = onCaptureScreenshot, modifier = Modifier.weight(1f))
                    QuickActionTile(FluentIcons.Regular.ArrowReset, "正常重启设备", "执行 adb reboot 重启所选测试机", devEnabled, onClick = { onRebootDevice("") }, modifier = Modifier.weight(1f))
                    QuickActionTile(FluentIcons.Regular.ArrowSync, "重启本机 ADB 服务", "解决设备离线或连接卡死异常", !isRunningAction, onClick = onRestartAdb, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    isDanger: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedCard(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(8.dp), modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = when {
                        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        isDanger -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(IconSize.Regular)
                )
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = if (isDanger && enabled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            }
            Text(subtitle, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 16.sp)
        }
    }
}
