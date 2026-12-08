package com.yszln.android.androidkit.filemanager.ui

import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.FolderArrowUp
import fluent.ui.system.icons.regular.FolderProhibited
import fluent.ui.system.icons.regular.LinkDismiss
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.model.PackageIndexEntry
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.filemanager.model.DeviceFileEntry
import com.yszln.android.androidkit.filemanager.service.RemotePathParser

@Composable
fun FileExplorerWorkspace(
    targetDevice: AdbDevice,
    currentPath: String,
    sandboxPackageInput: String,
    installedPackages: List<String>,
    packageIndex: List<PackageIndexEntry> = emptyList(),
    isLoadingPackageIndex: Boolean = false,
    entries: List<DeviceFileEntry>,
    isLoading: Boolean,
    isTransferring: Boolean,
    transferStatusText: String,
    errorMessage: String?,
    isDraggingFile: Boolean,
    previewTitle: String?,
    previewContent: String?,
    onSandboxPackageChange: (String) -> Unit,
    onLoadInstalledPackages: () -> Unit,
    onRefreshPackageIndex: (force: Boolean) -> Unit = { onLoadInstalledPackages() },
    onJumpToAppSandbox: (String) -> Unit,
    onEnableAdbRoot: () -> Unit,
    onNavigateToPath: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onRefresh: () -> Unit,
    onUploadClick: (directories: Boolean) -> Unit,
    onDownloadEntry: (DeviceFileEntry) -> Unit,
    onPreviewEntry: (DeviceFileEntry) -> Unit,
    onClosePreview: () -> Unit,
    onCreateDirectory: (String) -> Unit,
    onDeleteEntry: (DeviceFileEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var pendingDeleteEntry by remember { mutableStateOf<DeviceFileEntry?>(null) }

    LaunchedEffect(targetDevice.serial, targetDevice.isOnline) {
        if (targetDevice.isOnline && entries.isEmpty() && errorMessage == null && !isLoading) onRefresh()
    }

    val displayedEntries = remember(entries, searchQuery) {
        if (searchQuery.isBlank()) entries
        else entries.filter { it.name.contains(searchQuery.trim(), ignoreCase = true) }
    }

    Column(modifier = modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FileExplorerToolbar(
            targetDevice = targetDevice,
            currentPath = currentPath,
            sandboxPackageInput = sandboxPackageInput,
            installedPackages = installedPackages,
            packageIndex = packageIndex,
            isLoadingPackageIndex = isLoadingPackageIndex,
            searchQuery = searchQuery,
            isLoading = isLoading,
            isTransferring = isTransferring,
            transferStatusText = transferStatusText,
            isDraggingFile = isDraggingFile,
            onSearchQueryChange = { searchQuery = it },
            onSandboxPackageChange = onSandboxPackageChange,
            onLoadInstalledPackages = onLoadInstalledPackages,
            onRefreshPackageIndex = onRefreshPackageIndex,
            onJumpToAppSandbox = onJumpToAppSandbox,
            onEnableAdbRoot = onEnableAdbRoot,
            onNavigateToPath = onNavigateToPath,
            onNavigateUp = onNavigateUp,
            onRefresh = onRefresh,
            onOpenNewFolder = { showNewFolderDialog = true },
            onUploadClick = onUploadClick
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            PathBreadcrumbs(currentPath = currentPath, onNavigate = onNavigateToPath)
            val dirCount = displayedEntries.count { it.isDirectoryLike }
            val fileCount = displayedEntries.size - dirCount
            Text(
                text = "共 $dirCount 个目录，$fileCount 个文件 · 支持直接将本地文件/目录拖入本窗口上传",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("名称", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(2.6f))
                    Text("大小", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(0.8f))
                    Text("修改时间", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1.1f))
                    Text("POSIX 权限", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(0.9f))
                    Text("ADB 操作", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(190.dp))
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                when {
                    !targetDevice.isOnline && entries.isEmpty() -> {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(FluentIcons.Regular.LinkDismiss, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(36.dp))
                                Text(
                                    "设备 ${targetDevice.displayName} (${targetDevice.serial}) 当前已断开连接",
                                    color = MaterialTheme.colorScheme.error,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text("重新连接设备后将自动加载目录", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                            }
                        }
                    }
                    errorMessage != null -> {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(FluentIcons.Regular.FolderProhibited, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(38.dp))
                                Text(errorMessage, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    FluentOutlinedButton(onClick = { onNavigateToPath("/") }) { Text("返回系统根目录 (/)") }
                                    FluentOutlinedButton(onClick = { onNavigateToPath("/data/data") }) { Text("查看应用沙盒 (/data/data)") }
                                }
                            }
                        }
                    }
                    displayedEntries.isEmpty() && !isLoading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("当前目录为空", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        }
                    }
                    else -> {
                        LazyColumn(Modifier.fillMaxSize()) {
                            if (currentPath != "/") {
                                item(key = "__parent_up__") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clickable(enabled = targetDevice.isOnline) { onNavigateUp() }.padding(horizontal = 14.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(FluentIcons.Regular.FolderArrowUp, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                        Text(".. (返回上一级目录)", fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                                }
                            }
                            items(displayedEntries, key = { it.fullPath }) { entry ->
                                FileEntryRow(
                                    entry = entry,
                                    isTransferring = isTransferring || !targetDevice.isOnline,
                                    onOpen = {
                                        if (targetDevice.isOnline) {
                                            if (entry.isDirectoryLike) onNavigateToPath(entry.fullPath)
                                            else if (entry.isPreviewableText) onPreviewEntry(entry)
                                        }
                                    },
                                    onDownload = { onDownloadEntry(entry) },
                                    onPreview = { onPreviewEntry(entry) },
                                    onDelete = { pendingDeleteEntry = entry }
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewFolderDialog) {
        CreateRemoteFolderDialog(
            currentPath = currentPath,
            onCreate = { name -> showNewFolderDialog = false; onCreateDirectory(name) },
            onDismiss = { showNewFolderDialog = false }
        )
    }

    pendingDeleteEntry?.let { target ->
        ConfirmDeleteEntryDialog(
            target = target,
            onConfirm = { pendingDeleteEntry = null; onDeleteEntry(target) },
            onDismiss = { pendingDeleteEntry = null }
        )
    }

    if (previewTitle != null && previewContent != null) {
        RemoteTextPreviewDialog(title = previewTitle, content = previewContent, onClose = onClosePreview)
    }
}

@Composable
private fun PathBreadcrumbs(currentPath: String, onNavigate: (String) -> Unit) {
    val segments = RemotePathParser.normalizeRemotePath(currentPath).split('/').filter { it.isNotBlank() }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = "根目录 /",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { onNavigate("/") }.padding(horizontal = 4.dp, vertical = 2.dp)
        )
        var running = ""
        segments.forEachIndexed { idx, seg ->
            running += "/$seg"
            val targetPath = running
            Text("›", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = seg,
                fontSize = 12.sp,
                color = if (idx == segments.lastIndex) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                fontWeight = if (idx == segments.lastIndex) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { onNavigate(targetPath) }.padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
    }
}
