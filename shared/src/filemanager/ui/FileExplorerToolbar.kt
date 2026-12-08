package com.yszln.android.androidkit.filemanager.ui

import com.yszln.android.androidkit.core.ui.FluentTextField
import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import com.yszln.android.androidkit.core.ui.FluentTonalButton
import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.FluentDropdownMenu
import com.yszln.android.androidkit.core.ui.FluentMenuItem
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.ArrowSync
import fluent.ui.system.icons.regular.ArrowUp
import fluent.ui.system.icons.regular.ArrowUpload
import fluent.ui.system.icons.regular.Dismiss
import fluent.ui.system.icons.regular.FolderAdd
import fluent.ui.system.icons.regular.LockOpen
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.model.PackageIndexEntry
import com.yszln.android.androidkit.core.ui.DesktopDialogs
import com.yszln.android.androidkit.core.ui.PackageIndexTextField
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.filemanager.model.FileBookmark
import com.yszln.android.androidkit.filemanager.service.RemotePathParser

@Composable
fun FileExplorerToolbar(
    targetDevice: AdbDevice,
    currentPath: String,
    sandboxPackageInput: String,
    installedPackages: List<String>,
    packageIndex: List<PackageIndexEntry> = emptyList(),
    isLoadingPackageIndex: Boolean = false,
    searchQuery: String,
    isLoading: Boolean,
    isTransferring: Boolean,
    transferStatusText: String,
    isDraggingFile: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onSandboxPackageChange: (String) -> Unit,
    onLoadInstalledPackages: () -> Unit,
    onRefreshPackageIndex: (force: Boolean) -> Unit = { onLoadInstalledPackages() },
    onJumpToAppSandbox: (String) -> Unit,
    onEnableAdbRoot: () -> Unit,
    onNavigateToPath: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onRefresh: () -> Unit,
    onOpenNewFolder: () -> Unit,
    onUploadClick: (directories: Boolean) -> Unit
) {
    var pathInput by remember(currentPath) { mutableStateOf(currentPath) }
    var showUploadMenu by remember { mutableStateOf(false) }

    val effectivePackageIndex = remember(packageIndex, installedPackages) {
        if (packageIndex.isNotEmpty()) {
            packageIndex
        } else {
            installedPackages.map { PackageIndexEntry(packageName = it, isRunning = false) }
        }
    }

    val isOnline = targetDevice.isOnline
    val activeSandbox = remember(currentPath, sandboxPackageInput) {
        RemotePathParser.resolveSandboxContext(RemotePathParser.normalizeRemotePath(currentPath), sandboxPackageInput)
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (isDraggingFile) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            if (isDraggingFile) 2.dp else 1.dp,
            if (isDraggingFile) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = if (activeSandbox != null) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = if (activeSandbox != null) "ADB run-as (${activeSandbox.packageName})" else "ADB Sync 协议直连",
                        fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }

                IconButton(onClick = onNavigateUp, enabled = isOnline && currentPath != "/" && !isLoading, modifier = Modifier.size(32.dp)) {
                    Icon(FluentIcons.Regular.ArrowUp, "上级目录", Modifier.size(16.dp))
                }
                IconButton(onClick = onRefresh, enabled = isOnline && !isLoading, modifier = Modifier.size(32.dp)) {
                    if (isLoading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Icon(FluentIcons.Regular.ArrowSync, "刷新", Modifier.size(16.dp))
                }

                FluentTextField(
                    value = pathInput,
                    onValueChange = { pathInput = it },
                    singleLine = true,
                    placeholder = { Text("/", fontSize = 12.5.sp) },
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp),
                    modifier = Modifier.weight(1f)
                )

                FluentTonalButton(
                    onClick = { onNavigateToPath(pathInput) },
                    enabled = isOnline && pathInput.isNotBlank() && !isLoading,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) { Text("跳转", fontSize = 12.sp) }

                FluentOutlinedButton(
                    onClick = onEnableAdbRoot,
                    enabled = isOnline && !isLoading,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) { Text("ADB Root", fontSize = 12.sp) }

                FluentOutlinedButton(
                    onClick = onOpenNewFolder,
                    enabled = isOnline && !isTransferring,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(FluentIcons.Regular.FolderAdd, null, Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp)); Text("新建目录", fontSize = 12.sp)
                }

                Box {
                    FluentButton(
                        onClick = {
                            if (DesktopDialogs.usesWindowsFileDialogs) showUploadMenu = true else onUploadClick(false)
                        },
                        enabled = isOnline && !isTransferring,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(FluentIcons.Regular.ArrowUpload, null, Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("ADB 上传", fontSize = 12.sp)
                    }
                    FluentDropdownMenu(
                        expanded = showUploadMenu && isOnline && !isTransferring,
                        onDismissRequest = { showUploadMenu = false }
                    ) {
                        FluentMenuItem(
                            text = { Text("上传文件") },
                            onClick = {
                                showUploadMenu = false
                                onUploadClick(false)
                            }
                        )
                        FluentMenuItem(
                            text = { Text("上传目录") },
                            onClick = {
                                showUploadMenu = false
                                onUploadClick(true)
                            }
                        )
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PackageIndexTextField(
                    value = sandboxPackageInput,
                    onValueChange = onSandboxPackageChange,
                    packageIndex = effectivePackageIndex,
                    isLoadingIndex = isLoadingPackageIndex,
                    enabled = isOnline,
                    hasOnlineDevice = isOnline,
                    label = { Text("被测应用私有沙盒 (/data/data/<包名>，免 Root 支持 Debug 包)", fontSize = 11.sp) },
                    placeholder = { Text("输入或选择包名，如 com.example.app", fontSize = 12.sp) },
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                    onRequestRefreshIndex = onRefreshPackageIndex,
                    onPackageSelected = { pkg ->
                        onSandboxPackageChange(pkg)
                        onJumpToAppSandbox(pkg)
                    },
                    modifier = Modifier.weight(1f)
                )

                FluentTonalButton(
                    onClick = { onJumpToAppSandbox(sandboxPackageInput) },
                    enabled = isOnline && sandboxPackageInput.isNotBlank(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Icon(FluentIcons.Regular.LockOpen, null, Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp)); Text("进入应用沙盒", fontSize = 12.sp)
                }

                FluentTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("筛选当前目录名称...", fontSize = 12.sp) },
                    singleLine = true,
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }, modifier = Modifier.size(20.dp)) {
                                Icon(FluentIcons.Regular.Dismiss, null, Modifier.size(14.dp))
                            }
                        }
                    },
                    textStyle = LocalTextStyle.current.copy(fontSize = 12.sp),
                    modifier = Modifier.width(210.dp)
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("ADB 目录书签:", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FileBookmark.DEFAULT_QA_BOOKMARKS.forEach { bm ->
                    FilterChip(
                        selected = RemotePathParser.normalizeRemotePath(currentPath) == bm.path,
                        onClick = { onNavigateToPath(bm.path) },
                        enabled = isOnline,
                        label = { Text(bm.label, fontSize = 11.sp) }
                    )
                }
            }

            if (isDraggingFile) {
                Text("松开鼠标即可通过 ADB Sync 协议直接推送至设备当前目录: $currentPath", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            } else if (isTransferring && transferStatusText.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    Text(transferStatusText, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
