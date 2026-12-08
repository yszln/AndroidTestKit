package com.yszln.android.androidkit.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yszln.android.androidkit.core.service.ConfigRepository
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.Broom
import fluent.ui.system.icons.regular.Copy
import fluent.ui.system.icons.regular.DeleteDismiss
import fluent.ui.system.icons.regular.Dismiss
import fluent.ui.system.icons.regular.Folder
import fluent.ui.system.icons.regular.FolderOpen
import fluent.ui.system.icons.regular.Settings
import fluent.ui.system.icons.regular.Warning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.io.File
import kotlin.random.Random

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format("%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}

/** 设置：数据管理（清除缓存 / 删除应用所有数据）。两项操作都需要二次确认，删除全部数据还需输入随机 4 位验证码。 */
@Composable
fun SettingsDialog(
    configRepository: ConfigRepository,
    onClearCache: () -> Unit,
    onWipeAllData: () -> Unit,
    configuredSdkRoot: String,
    onDeleteSdk: () -> Unit,
    onDismiss: () -> Unit
) {
    var refreshTick by remember { mutableIntStateOf(0) }
    val sizes by produceState(0L to 0L, refreshTick) {
        value = withContext(Dispatchers.IO) { configRepository.cacheSizeBytes() to configRepository.totalDataSizeBytes() }
    }
    var confirmCache by remember { mutableStateOf(false) }
    var confirmWipe by remember { mutableStateOf(false) }
    var confirmSdk by remember { mutableStateOf(false) }
    val sdkDir = configuredSdkRoot.trim().takeIf { it.isNotEmpty() }?.let(::File)
    val sdkSize by produceState(0L, refreshTick, configuredSdkRoot) {
        value = withContext(Dispatchers.IO) { sdkDir?.takeIf { it.isDirectory }?.let(configRepository::sizeOfPath) ?: 0L }
    }
    val dataDir = configRepository.dataDir

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier.width(560.dp)
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(FluentIcons.Regular.Settings, null, Modifier.size(IconSize.Large), tint = MaterialTheme.colorScheme.primary)
                    Text("设置", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(FluentIcons.Regular.Dismiss, "关闭", Modifier.size(IconSize.Regular))
                    }
                }

                Text("数据管理", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)

                // 数据目录：只显示目录名，完整路径通过按钮获取
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    InfoChip(FluentIcons.Regular.Folder, dataDir.name, InfoColors.Serial, fontSize = 11.sp, iconSize = IconSize.Small, monospace = true)
                    InfoChip(FluentIcons.Regular.Folder, "共 ${formatBytes(sizes.second)}", InfoColors.Size, fontSize = 11.sp, iconSize = IconSize.Small)
                    Spacer(Modifier.weight(1f))
                    FluentActionButton(FluentIcons.Regular.Copy, "复制路径", { DesktopDialogs.copyToClipboard(dataDir.absolutePath) }, tint = InfoColors.Resolution)
                    FluentActionButton(FluentIcons.Regular.FolderOpen, "打开目录", {
                        runCatching { if (dataDir.exists() && Desktop.isDesktopSupported()) Desktop.getDesktop().open(dataDir) }
                    }, tint = InfoColors.Abi)
                }

                DataActionRow(
                    icon = FluentIcons.Regular.Broom,
                    tint = InfoColors.Abi,
                    title = "清除缓存",
                    desc = "清除图标缓存、临时文件，以及安装包历史和无线连接历史。SDK 设置与签名配置不受影响。",
                    sizeText = "缓存 ${formatBytes(sizes.first)}",
                    actionLabel = "清除缓存",
                    onAction = { confirmCache = true }
                )
                DataActionRow(
                    icon = FluentIcons.Regular.DeleteDismiss,
                    tint = MaterialTheme.colorScheme.error,
                    title = "删除应用所有数据",
                    desc = "删除全部配置、签名配置及签名文件副本、已下载的工具，恢复为全新安装状态。Android SDK 本身不会被删除。",
                    sizeText = "共 ${formatBytes(sizes.second)}",
                    actionLabel = "删除全部数据",
                    onAction = { confirmWipe = true }
                )

                Text("Android SDK", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (sdkDir != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        InfoChip(FluentIcons.Regular.Folder, sdkDir.name.ifBlank { sdkDir.path }, InfoColors.Serial, fontSize = 11.sp, iconSize = IconSize.Small, monospace = true)
                        Spacer(Modifier.weight(1f))
                        FluentActionButton(FluentIcons.Regular.Copy, "复制路径", { DesktopDialogs.copyToClipboard(sdkDir.absolutePath) }, tint = InfoColors.Resolution)
                        FluentActionButton(FluentIcons.Regular.FolderOpen, "打开目录", {
                            runCatching { if (sdkDir.exists() && Desktop.isDesktopSupported()) Desktop.getDesktop().open(sdkDir) }
                        }, tint = InfoColors.Abi)
                    }
                }
                DataActionRow(
                    icon = FluentIcons.Regular.DeleteDismiss,
                    tint = MaterialTheme.colorScheme.error,
                    title = "删除 Android SDK",
                    desc = if (sdkDir != null) "清空本应用设置的 SDK 目录（platform-tools、模拟器、系统镜像等）。仅作用于该目录，不影响环境变量里的其它 SDK。"
                    else "尚未在本应用中设置 SDK 目录。请先在「环境SDK」中选择目录。",
                    sizeText = if (sdkDir != null) "共 ${formatBytes(sdkSize)}" else "未设置",
                    actionLabel = "删除 SDK",
                    enabled = sdkDir != null && sdkDir.isDirectory,
                    onAction = { confirmSdk = true }
                )
            }
        }
    }

    if (confirmCache) {
        AlertDialog(
            onDismissRequest = { confirmCache = false },
            icon = { Icon(FluentIcons.Regular.Broom, null, tint = InfoColors.Abi) },
            title = { Text("确认清除缓存？", fontWeight = FontWeight.SemiBold) },
            text = { Text("将清除图标缓存、临时文件、安装包历史和无线连接历史。此操作不会影响 SDK 设置与签名配置。", fontSize = 13.sp) },
            confirmButton = {
                FluentButton(onClick = {
                    confirmCache = false
                    onClearCache()
                    refreshTick++
                }) { Text("确认清除") }
            },
            dismissButton = { FluentOutlinedButton(onClick = { confirmCache = false }) { Text("取消") } }
        )
    }

    if (confirmWipe) {
        CodeConfirmDialog(
            title = "确认删除应用所有数据？",
            message = "将永久删除所有配置、签名配置与签名文件副本、已下载的工具，且无法恢复。删除后应用恢复为首次启动状态。",
            confirmLabel = "永久删除",
            onConfirm = { confirmWipe = false; onWipeAllData(); refreshTick++; onDismiss() },
            onDismiss = { confirmWipe = false }
        )
    }

    if (confirmSdk) {
        CodeConfirmDialog(
            title = "确认删除 Android SDK？",
            message = "将清空 SDK 目录「${File(configuredSdkRoot).name}」下的全部内容（platform-tools、模拟器、系统镜像、build-tools 等），且无法恢复。删除后需要重新下载。",
            confirmLabel = "永久删除 SDK",
            onConfirm = { confirmSdk = false; onDeleteSdk(); refreshTick++ },
            onDismiss = { confirmSdk = false }
        )
    }
}

/** 危险操作确认：说明 + 随机 4 位数字验证码，输入正确才能确认。每次打开都会重新生成验证码。 */
@Composable
private fun CodeConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val code = remember { String.format("%04d", Random.nextInt(10_000)) }
    var input by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(FluentIcons.Regular.Warning, null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(title, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(message, fontSize = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("请输入验证码", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Surface(shape = RoundedCornerShape(4.dp), color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f)) {
                        Text(
                            code,
                            fontSize = 18.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 4.sp,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                        )
                    }
                }
                FluentTextField(
                    value = input,
                    onValueChange = { input = it.filter(Char::isDigit).take(4) },
                    placeholder = { Text("输入上方 4 位数字") },
                    singleLine = true,
                    isError = input.length == 4 && input != code,
                    supportingText = if (input.length == 4 && input != code) ({ Text("验证码不正确") }) else null,
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            FluentButton(
                onClick = onConfirm,
                enabled = input == code,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) { Text(confirmLabel) }
        },
        dismissButton = { FluentOutlinedButton(onClick = onDismiss) { Text("取消") } }
    )
}
@Composable
private fun DataActionRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    desc: String,
    sizeText: String,
    actionLabel: String,
    onAction: () -> Unit,
    enabled: Boolean = true
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.25f))
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(Modifier.size(36.dp).background(tint.copy(alpha = 0.14f), RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(IconSize.Large), tint = tint)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(sizeText, fontSize = 10.5.sp, color = tint)
                }
                Text(desc, fontSize = 11.sp, lineHeight = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FluentActionButton(icon, actionLabel, onAction, tint = tint, enabled = enabled)
        }
    }
}