package com.yszln.android.androidkit.ios.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yszln.android.androidkit.core.ui.DesktopDialogs
import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import com.yszln.android.androidkit.core.ui.FluentSelect
import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.FluentTextField
import com.yszln.android.androidkit.core.ui.InfoColors
import com.yszln.android.androidkit.ios.model.IosApp
import com.yszln.android.androidkit.ios.model.IosDevice
import com.yszln.android.androidkit.ios.model.IosFileDomain
import com.yszln.android.androidkit.ios.model.IosFileEntry
import com.yszln.android.androidkit.ios.service.IosFileController
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.ArrowDownload
import fluent.ui.system.icons.regular.ArrowUp
import fluent.ui.system.icons.regular.Delete
import fluent.ui.system.icons.regular.Document
import fluent.ui.system.icons.regular.Edit
import fluent.ui.system.icons.regular.Folder
import fluent.ui.system.icons.regular.FolderAdd
import fluent.ui.system.icons.regular.ArrowSync
import java.io.File
import java.awt.Desktop

private sealed interface FileDialog {
    data object NewFolder : FileDialog
    data class Rename(val entry: IosFileEntry) : FileDialog
    data class Delete(val entry: IosFileEntry) : FileDialog
}

/**
 * 文件页：相册与媒体（AFC）、崩溃日志、应用沙盒。
 * iOS 不开放任意目录：媒体域是 /var/mobile/Media；应用沙盒需要开发签名（可调试）的应用，
 * 其余应用只能访问启用文件共享的 Documents。
 */
@Composable
internal fun IosFilesTab(device: IosDevice, apps: List<IosApp>, files: IosFileController) {
    val state by files.state.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<FileDialog?>(null) }
    var bundleInput by remember(state.bundleId) { mutableStateOf(state.bundleId) }

    LaunchedEffect(device.udid) {
        files.reset()
        files.refresh()
    }

    val userApps = remember(apps) { apps.filter { it.isUserApp } }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
            FluentSelect(
                label = "位置",
                options = IosFileDomain.entries,
                selected = state.domain,
                optionText = { it.title },
                onSelect = files::setDomain,
                modifier = Modifier.width(170.dp)
            )
            if (state.needsBundle) {
                FluentSelect(
                    label = "应用",
                    options = userApps,
                    selected = userApps.firstOrNull { it.bundleId == state.bundleId },
                    optionText = { "${it.name}  (${it.bundleId})" },
                    onSelect = { bundleInput = it.bundleId; files.openApp(it.bundleId) },
                    modifier = Modifier.width(260.dp)
                )
                FluentTextField(
                    value = bundleInput,
                    onValueChange = { bundleInput = it },
                    placeholder = { Text("或输入 Bundle ID", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.width(220.dp)
                )
                FluentOutlinedButton({ files.openApp(bundleInput) }, enabled = bundleInput.isNotBlank()) { Text("进入", fontSize = 12.sp) }
            }
        }
        Text(state.domain.hint, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton({ files.goUp() }, enabled = state.path != "/", modifier = Modifier.size(28.dp)) {
                Icon(FluentIcons.Regular.ArrowUp, "上一级", Modifier.size(16.dp))
            }
            IconButton({ files.refresh() }, modifier = Modifier.size(28.dp)) {
                Icon(FluentIcons.Regular.ArrowSync, "刷新", Modifier.size(16.dp))
            }
            IconButton({ dialog = FileDialog.NewFolder }, enabled = state.busy == null, modifier = Modifier.size(28.dp)) {
                Icon(FluentIcons.Regular.FolderAdd, "新建文件夹", Modifier.size(16.dp))
            }
            FluentTextButton(
                {
                    val picked = DesktopDialogs.pickFilesOrDirectoriesForUpload("选择要上传的文件")
                    if (picked.isNotEmpty()) files.upload(picked)
                },
                enabled = state.busy == null
            ) { Text("上传文件", fontSize = 12.sp) }
            FluentTextButton(
                {
                    DesktopDialogs.pickDirectory("选择要上传的文件夹")?.let { files.upload(listOf(it)) }
                },
                enabled = state.busy == null
            ) { Text("上传文件夹", fontSize = 12.sp) }
            Spacer(Modifier.width(8.dp))
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                state.breadcrumbs.forEachIndexed { i, (label, path) ->
                    if (i > 0) Text("/", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        label,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clip(RoundedCornerShape(3.dp)).clickable { files.navigate(path) }.padding(horizontal = 3.dp)
                    )
                }
            }
            state.busy?.let {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isLoading && state.entries.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
                state.error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(state.error ?: "", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
                state.entries.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("目录为空", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    items(state.entries, key = { it.name }) { entry ->
                        FileRow(
                            entry = entry,
                            enabled = state.busy == null,
                            onOpen = { files.open(entry) },
                            onDownload = {
                                DesktopDialogs.pickDirectory("选择保存位置")?.let { dir ->
                                    files.download(entry, dir) { runCatching { Desktop.getDesktop().open(it) } }
                                }
                            },
                            onRename = { dialog = FileDialog.Rename(entry) },
                            onDelete = { dialog = FileDialog.Delete(entry) }
                        )
                    }
                }
            }
        }
    }

    when (val d = dialog) {
        FileDialog.NewFolder -> NameDialog("新建文件夹", "", "创建", { dialog = null }) { files.makeDirectory(it); dialog = null }
        is FileDialog.Rename -> NameDialog("重命名", d.entry.name, "确定", { dialog = null }) { files.rename(d.entry, it); dialog = null }
        is FileDialog.Delete -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("确认删除", fontWeight = FontWeight.Bold) },
            text = { Text("确定要删除「${d.entry.name}」${if (d.entry.isDir) "及其全部内容" else ""}吗？此操作不可恢复。") },
            confirmButton = {
                FluentButton(
                    onClick = { files.delete(d.entry); dialog = null },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("确认删除") }
            },
            dismissButton = { FluentTextButton({ dialog = null }) { Text("取消") } }
        )
        null -> Unit
    }

    state.preview?.let { preview ->
        AlertDialog(
            onDismissRequest = files::closePreview,
            title = { Text(preview.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).width(620.dp).verticalScroll(rememberScrollState())) {
                    if (preview.truncated) Text("文件较大，仅显示前 2 MB", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SelectionContainer { Text(preview.text, fontSize = 11.sp, fontFamily = FontFamily.Monospace) }
                }
            },
            confirmButton = { FluentButton(files::closePreview) { Text("关闭") } }
        )
    }
}

@Composable
private fun FileRow(
    entry: IosFileEntry,
    enabled: Boolean,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable(onClick = onOpen)
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                if (entry.isDir) FluentIcons.Regular.Folder else FluentIcons.Regular.Document,
                null,
                Modifier.size(18.dp),
                tint = if (entry.isDir) InfoColors.Size else InfoColors.Serial
            )
            Text(entry.name, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(if (entry.isDir) "" else formatSize(entry.size), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(80.dp))
            Text(entry.mtime, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(140.dp))
            IconButton(onDownload, enabled = enabled, modifier = Modifier.size(26.dp)) {
                Icon(FluentIcons.Regular.ArrowDownload, "下载", Modifier.size(15.dp))
            }
            IconButton(onRename, enabled = enabled, modifier = Modifier.size(26.dp)) {
                Icon(FluentIcons.Regular.Edit, "重命名", Modifier.size(15.dp))
            }
            IconButton(onDelete, enabled = enabled, modifier = Modifier.size(26.dp)) {
                Icon(FluentIcons.Regular.Delete, "删除", Modifier.size(15.dp), tint = if (enabled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun NameDialog(title: String, initial: String, confirmLabel: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = { FluentTextField(text, { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { FluentButton({ onConfirm(text) }, enabled = text.isNotBlank()) { Text(confirmLabel) } },
        dismissButton = { FluentTextButton(onDismiss) { Text("取消") } }
    )
}

internal fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(java.util.Locale.ROOT, "%.1f KB", bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> String.format(java.util.Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024))
    else -> String.format(java.util.Locale.ROOT, "%.2f GB", bytes / (1024.0 * 1024 * 1024))
}
