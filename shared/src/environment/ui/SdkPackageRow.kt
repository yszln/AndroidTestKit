package com.yszln.android.androidkit.environment.ui

import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import com.yszln.android.androidkit.core.ui.FluentTonalButton
import com.yszln.android.androidkit.core.ui.FluentButton
import androidx.compose.foundation.BorderStroke
import com.yszln.android.androidkit.core.ui.IconSize
import com.yszln.android.androidkit.core.ui.InfoChip
import com.yszln.android.androidkit.core.ui.InfoColors
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.ArrowDownload
import fluent.ui.system.icons.regular.DeveloperBoard
import fluent.ui.system.icons.regular.LockClosed
import fluent.ui.system.icons.regular.Shield
import fluent.ui.system.icons.regular.CheckmarkCircle
import fluent.ui.system.icons.regular.CloudArrowDown
import fluent.ui.system.icons.regular.Delete
import fluent.ui.system.icons.regular.NumberSymbol
import fluent.ui.system.icons.regular.Tag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.environment.model.SdkPackage

@Composable
fun SdkPackageRow(
    pkg: SdkPackage,
    enabled: Boolean,
    locked: Boolean = false,
    onInstall: () -> Unit,
    onUninstall: () -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmDelete by remember { mutableStateOf(false) }

    val installedColor = InfoColors.Android
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (pkg.isInstalled) installedColor.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                if (pkg.isInstalled) FluentIcons.Regular.CheckmarkCircle else FluentIcons.Regular.CloudArrowDown,
                null,
                Modifier.size(IconSize.Regular),
                tint = if (pkg.isInstalled) installedColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    pkg.description.ifBlank { pkg.id },
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    InfoChip(
                        FluentIcons.Regular.Tag,
                        if (pkg.extensionLevel > 0) "v${pkg.version} · ext${pkg.extensionLevel}" else "v${pkg.version}",
                        InfoColors.Sdk, fontSize = 10.sp, iconSize = IconSize.Small
                    )
                    if (pkg.systemImageTag != null) {
                        InfoChip(
                            if (pkg.isGoogleServices && locked && !pkg.isInstalled) FluentIcons.Regular.LockClosed else FluentIcons.Regular.Shield,
                            pkg.systemImageTagLabel, InfoColors.Tag, fontSize = 10.sp, iconSize = IconSize.Small
                        )
                        pkg.systemImageAbi?.let {
                            InfoChip(FluentIcons.Regular.DeveloperBoard, it, InfoColors.Abi, fontSize = 10.sp, iconSize = IconSize.Small)
                        }
                    } else {
                        InfoChip(
                            FluentIcons.Regular.NumberSymbol, pkg.id, InfoColors.Serial,
                            fontSize = 10.sp, iconSize = IconSize.Small, monospace = true,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }
            }
            if (pkg.isInstalled) {
                FluentOutlinedButton(
                    onClick = { confirmDelete = true },
                    enabled = enabled,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(26.dp)
                ) {
                    Icon(FluentIcons.Regular.Delete, null, Modifier.size(IconSize.Small), tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(3.dp))
                    Text("卸载", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                }
            } else if (locked) {
                FluentTonalButton(
                    onClick = {},
                    enabled = false,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(26.dp)
                ) {
                    Icon(FluentIcons.Regular.LockClosed, null, Modifier.size(IconSize.Small))
                    Spacer(Modifier.width(3.dp))
                    Text("已锁定", fontSize = 11.sp)
                }
            } else {
                FluentTonalButton(
                    onClick = onInstall,
                    enabled = enabled,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(26.dp)
                ) {
                    Icon(FluentIcons.Regular.ArrowDownload, null, Modifier.size(IconSize.Small))
                    Spacer(Modifier.width(3.dp))
                    Text("安装", fontSize = 11.sp)
                }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("确认卸载", fontWeight = FontWeight.Bold) },
            text = { Text("确定要卸载「${pkg.description.ifBlank { pkg.id }}」(${pkg.id}) 吗？基于该镜像创建的模拟器将无法启动。") },
            confirmButton = {
                FluentButton(
                    onClick = { confirmDelete = false; onUninstall() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("确认卸载") }
            },
            dismissButton = { FluentTextButton(onClick = { confirmDelete = false }) { Text("取消") } }
        )
    }
}
