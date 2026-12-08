package com.yszln.android.androidkit.installer.ui

import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.FluentActionButton
import com.yszln.android.androidkit.core.ui.IconSize
import com.yszln.android.androidkit.core.ui.InfoChip
import com.yszln.android.androidkit.core.ui.InfoChipFlow
import com.yszln.android.androidkit.core.ui.InfoColors
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import java.awt.Desktop
import fluent.ui.system.icons.regular.Apps
import fluent.ui.system.icons.regular.Box
import fluent.ui.system.icons.regular.Certificate
import fluent.ui.system.icons.regular.Clock
import fluent.ui.system.icons.regular.Database
import fluent.ui.system.icons.regular.DeleteDismiss
import fluent.ui.system.icons.regular.DeveloperBoard
import fluent.ui.system.icons.regular.Document
import fluent.ui.system.icons.regular.FolderOpen
import fluent.ui.system.icons.regular.Phone
import fluent.ui.system.icons.regular.Sparkle
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.AppGeneric
import fluent.ui.system.icons.regular.Broom
import fluent.ui.system.icons.regular.ChevronDown
import fluent.ui.system.icons.regular.ChevronUp
import fluent.ui.system.icons.regular.Copy
import fluent.ui.system.icons.regular.Delete
import fluent.ui.system.icons.regular.PhoneUpdate
import fluent.ui.system.icons.regular.Play
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.model.RecentPackageRecord
import com.yszln.android.androidkit.core.ui.DesktopDialogs
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.installer.model.PackageType
import com.yszln.android.androidkit.installer.model.ParsedPackageInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val RecordTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm")

/**
 * 合并「安装包版本详细信息」与「历史文件记录」的单条可扩展卡片：
 * - 主行左侧展示解析出的真实 APK/AAB 应用图标，中间展示名称/版本概览，右侧直接展示「详情展开/收起」、「安装」与「删除」按钮。
 * - 展开态下展示完整版本号 (`versionName / versionCode`)、SDK (`minSdk / targetSdk`)、ABI 架构与兼容性预警、完整路径、快捷应用管控，以及可选的签名配置插槽。
 */
@Composable
fun MergedPackageRecordCard(
    record: RecentPackageRecord,
    liveParsedInfo: ParsedPackageInfo?,
    isLatest: Boolean,
    isExpanded: Boolean,
    selectedDevices: List<AdbDevice>,
    hasReadySigningForActive: Boolean,
    isInstallingThis: Boolean,
    installProgressText: String,
    onToggleExpand: () -> Unit,
    onInstallClick: () -> Unit,
    onRemoveClick: () -> Unit,
    onResolveIconBytes: suspend (RecentPackageRecord) -> ByteArray?,
    onQuickLaunch: (String) -> Unit,
    onQuickClearData: (String) -> Unit,
    onQuickUninstall: (String) -> Unit,
    signingContent: (@Composable () -> Unit)? = null
) {
    val fileObj = remember(record.filePath) { File(record.filePath) }
    val exists = fileObj.isFile

    val appName = liveParsedInfo?.appName?.takeIf { it.isNotBlank() } ?: record.appName
    val packageName = liveParsedInfo?.packageName?.takeIf { it.isNotBlank() } ?: record.packageName
    val versionName = liveParsedInfo?.versionName?.takeIf { it.isNotBlank() } ?: record.versionName
    val versionCode = liveParsedInfo?.versionCode ?: record.versionCode
    val minSdk = liveParsedInfo?.minSdk?.takeIf { it.isNotBlank() } ?: record.minSdk
    val targetSdk = liveParsedInfo?.targetSdk?.takeIf { it.isNotBlank() } ?: record.targetSdk
    val supportedAbis = liveParsedInfo?.supportedAbis?.takeIf { it.isNotEmpty() } ?: record.supportedAbis
    val sizeText = liveParsedInfo?.formattedSize ?: record.formattedSize
    val isAab = liveParsedInfo?.type == PackageType.AAB ||
        record.packageType.equals("AAB", ignoreCase = true) ||
        record.filePath.endsWith(".aab", ignoreCase = true)
    val isSigned = liveParsedInfo?.isSigned ?: (record.isSigned ?: true)
    val requiresCustomSigning = isAab || !isSigned
    val parseWarning = liveParsedInfo?.parseWarning

    val formattedTime = remember(record.lastUsedAt) {
        runCatching {
            Instant.ofEpochMilli(record.lastUsedAt).atZone(ZoneId.systemDefault()).format(RecordTimeFormatter)
        }.getOrDefault("")
    }

    val liveIconBytes = liveParsedInfo?.iconBytes
    val iconBitmap by produceState<ImageBitmap?>(
        initialValue = DesktopDialogs.decodeImageBitmapOrNull(liveIconBytes),
        key1 = record.filePath,
        key2 = record.iconCachePath,
        key3 = liveIconBytes
    ) {
        if (liveIconBytes != null) {
            val decoded = withContext(Dispatchers.Default) {
                DesktopDialogs.decodeImageBitmapOrNull(liveIconBytes)
            }
            if (decoded != null) {
                value = decoded
                return@produceState
            }
        }
        val rawBytes = onResolveIconBytes(record)
        value = withContext(Dispatchers.Default) {
            DesktopDialogs.decodeImageBitmapOrNull(rawBytes)
        }
    }

    val incompatibleDevices = remember(supportedAbis, selectedDevices) {
        if (supportedAbis.isEmpty()) emptyList()
        else selectedDevices.filter { dev ->
            dev.supportedAbis.isNotEmpty() && dev.supportedAbis.none { it in supportedAbis }
        }
    }

    // 若已加载该包且需要签名但尚未配置签名，禁用直装引导先填展开的签名面板
    val missingSigningOnActive = liveParsedInfo != null && requiresCustomSigning && !hasReadySigningForActive
    val canClickInstall = exists && selectedDevices.isNotEmpty() && !isInstallingThis && !missingSigningOnActive

    Surface(
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isExpanded -> MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
                !exists -> MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
            }
        ),
        color = when {
            isExpanded -> MaterialTheme.colorScheme.surface
            !exists -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.14f)
            else -> MaterialTheme.colorScheme.surface
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 主行：仅展示 名称 / 版本 / 包名 / 时间；其余信息与操作收进详情面板
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleExpand() }
                    .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        val bmp = iconBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp,
                                contentDescription = appName.ifBlank { fileObj.name },
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(30.dp).clip(RoundedCornerShape(4.dp))
                            )
                        } else {
                            Icon(
                                imageVector = FluentIcons.Regular.AppGeneric,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = appName.ifBlank { fileObj.name.ifBlank { record.filePath } },
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (versionName.isNotBlank() || versionCode != null) {
                            Text(
                                text = buildString {
                                    if (versionName.isNotBlank()) append("v$versionName")
                                    if (versionCode != null) append(" ($versionCode)")
                                },
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                        // 仅在异常时才露出的小标记
                        if (!exists) {
                            Text("文件已不存在", fontSize = 9.sp, color = MaterialTheme.colorScheme.error)
                        } else if (requiresCustomSigning && !isAab) {
                            Text("未签名", fontSize = 9.sp, color = MaterialTheme.colorScheme.error)
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        InfoChip(
                            icon = FluentIcons.Regular.Box,
                            text = packageName.ifBlank { fileObj.name },
                            tint = InfoColors.Package,
                            fontSize = 11.sp,
                            iconSize = 12.dp,
                            monospace = true,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (formattedTime.isNotEmpty()) {
                            InfoChip(
                                icon = FluentIcons.Regular.Clock,
                                text = formattedTime,
                                tint = InfoColors.Time,
                                fontSize = 10.5.sp,
                                iconSize = 11.dp
                            )
                        }
                    }
                }

                // 右侧仅保留：安装 + 展开箭头
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    FluentButton(
                        onClick = onInstallClick,
                        enabled = canClickInstall,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier.height(26.dp)
                    ) {
                        if (isInstallingThis) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 1.5.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("安装中", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(FluentIcons.Regular.PhoneUpdate, null, Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            val btnLabel = when {
                                !exists -> "已失效"
                                selectedDevices.isEmpty() -> "请选设备"
                                missingSigningOnActive -> "需配签名"
                                !isAab && !isSigned -> "签名安装"
                                else -> "安装"
                            }
                            Text(btnLabel, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    IconButton(onClick = onToggleExpand, modifier = Modifier.size(24.dp)) {
                        Icon(
                            imageVector = if (isExpanded) FluentIcons.Regular.ChevronUp else FluentIcons.Regular.ChevronDown,
                            contentDescription = if (isExpanded) "收起详细信息" else "展开详细信息",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            if (isInstallingThis && installProgressText.isNotBlank()) {
                Text(
                    text = installProgressText,
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 56.dp, end = 12.dp, bottom = 6.dp)
                )
            }

            // 展开的详细信息面板（默认最新一条展开，其余收起，可随时手动展开/隐藏）
            if (isExpanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.16f))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 参数：图标 + 简化文本，不同参数不同颜色
                    InfoChipFlow {
                        InfoChip(
                            if (isAab) FluentIcons.Regular.Apps else FluentIcons.Regular.AppGeneric,
                            if (isAab) "AAB" else "APK", InfoColors.Package, fontSize = 11.sp, iconSize = 12.dp
                        )
                        if (!isAab) {
                            InfoChip(
                                FluentIcons.Regular.Certificate,
                                if (isSigned) "已签名" else "未签名",
                                if (isSigned) InfoColors.Android else InfoColors.Sign,
                                fontSize = 11.sp, iconSize = 12.dp
                            )
                        }
                        if (minSdk.isNotBlank() || targetSdk.isNotBlank()) {
                            InfoChip(
                                FluentIcons.Regular.Phone,
                                "${minSdk.ifBlank { "-" }} → ${targetSdk.ifBlank { "-" }}",
                                InfoColors.Sdk, fontSize = 11.sp, iconSize = 12.dp
                            )
                        }
                        InfoChip(
                            FluentIcons.Regular.DeveloperBoard,
                            if (supportedAbis.isNotEmpty()) supportedAbis.joinToString(", ") else "通用",
                            InfoColors.Abi, fontSize = 11.sp, iconSize = 12.dp
                        )
                        if (sizeText.isNotBlank()) {
                            InfoChip(FluentIcons.Regular.Database, sizeText, InfoColors.Size, fontSize = 11.sp, iconSize = 12.dp)
                        }
                        if (isLatest) {
                            InfoChip(FluentIcons.Regular.Sparkle, "最新", InfoColors.Tag, fontSize = 11.sp, iconSize = 12.dp)
                        }
                    }

                    // 文件：仅显示文件名，完整路径通过「复制路径 / 打开目录」获取
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        InfoChip(
                            FluentIcons.Regular.Document, fileObj.name.ifBlank { "-" }, InfoColors.Serial,
                            fontSize = 11.sp, iconSize = 12.dp, monospace = true,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.width(4.dp))
                        FluentActionButton(FluentIcons.Regular.Copy, "复制路径", { DesktopDialogs.copyToClipboard(record.filePath) }, tint = InfoColors.Resolution)
                        FluentActionButton(FluentIcons.Regular.FolderOpen, "打开目录", tint = InfoColors.Abi, onClick = {
                            runCatching {
                                val dir = fileObj.parentFile
                                if (dir != null && dir.exists() && Desktop.isDesktopSupported()) Desktop.getDesktop().open(dir)
                            }
                        })
                        if (packageName.isNotBlank()) {
                            FluentActionButton(FluentIcons.Regular.Box, "复制包名", { DesktopDialogs.copyToClipboard(packageName) }, tint = InfoColors.Memory)
                        }
                    }

                    // 快捷操作：紧凑文字按钮，按语义着色
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (packageName.isNotBlank()) {
                            CompactTextAction(FluentIcons.Regular.Play, "启动", InfoColors.Android) { onQuickLaunch(packageName) }
                            CompactTextAction(FluentIcons.Regular.Broom, "清数据", InfoColors.Abi) { onQuickClearData(packageName) }
                            CompactTextAction(FluentIcons.Regular.Delete, "卸载", InfoColors.Sign) { onQuickUninstall(packageName) }
                        }
                        Spacer(Modifier.weight(1f))
                        CompactTextAction(FluentIcons.Regular.DeleteDismiss, "删除记录", MaterialTheme.colorScheme.error, onRemoveClick)
                    }
                    parseWarning?.let { warn ->
                        Text("提示: $warn", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                    }

                    if (incompatibleDevices.isNotEmpty()) {
                        Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.errorContainer) {
                            Text(
                                text = "架构兼容性提醒：所选设备 [${incompatibleDevices.joinToString { "${it.displayName}(${it.primaryAbi})" }}] 与安装包 ABI (${supportedAbis.joinToString()}) 不匹配，安装可能失败！",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    signingContent?.invoke()
                }
            }
        }
    }
}

@Composable
private fun CompactIconAction(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(22.dp)) {
        Icon(icon, contentDescription = description, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun CompactTextAction(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    FluentActionButton(icon, label, onClick, tint = color)
}