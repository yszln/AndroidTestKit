package com.yszln.android.androidkit.filemanager.ui

import com.yszln.android.androidkit.core.ui.FluentTextButton
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.AppGeneric
import fluent.ui.system.icons.regular.ArrowDownload
import fluent.ui.system.icons.regular.Copy
import fluent.ui.system.icons.regular.Delete
import fluent.ui.system.icons.regular.Document
import fluent.ui.system.icons.regular.Folder
import fluent.ui.system.icons.regular.FolderDocument
import fluent.ui.system.icons.regular.Image
import fluent.ui.system.icons.regular.Storage
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.ui.DesktopDialogs
import com.yszln.android.androidkit.filemanager.model.DeviceFileEntry
import com.yszln.android.androidkit.filemanager.model.DeviceFileType

@Composable
fun FileEntryRow(
    entry: DeviceFileEntry,
    isTransferring: Boolean,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    onPreview: () -> Unit,
    onDelete: () -> Unit
) {
    val icon = when {
        entry.type == DeviceFileType.DIRECTORY -> FluentIcons.Regular.Folder
        entry.type == DeviceFileType.SYMLINK && entry.isDirectoryLike -> FluentIcons.Regular.FolderDocument
        entry.isApkOrAab -> FluentIcons.Regular.AppGeneric
        entry.isPreviewableText -> FluentIcons.Regular.Document
        entry.extension in setOf("db", "sqlite", "sqlite3") -> FluentIcons.Regular.Storage
        entry.extension in setOf("png", "jpg", "jpeg", "webp", "gif", "mp4", "mkv") -> FluentIcons.Regular.Image
        else -> FluentIcons.Regular.Document
    }
    val iconTint = when {
        entry.isDirectoryLike -> MaterialTheme.colorScheme.primary
        entry.isApkOrAab -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = entry.isDirectoryLike || entry.isPreviewableText) { onOpen() }
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(2.6f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, null, tint = iconTint, modifier = Modifier.size(16.dp))
            Column {
                Text(
                    text = entry.name,
                    fontSize = 13.sp,
                    fontWeight = if (entry.isDirectoryLike) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                entry.symlinkTarget?.let { target ->
                    Text(
                        text = target,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Text(entry.formattedSize, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.8f))
        Text(entry.modifiedTime, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1.1f))
        Text(entry.permissions, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.9f))

        Row(modifier = Modifier.width(190.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            FluentTextButton(
                onClick = onDownload,
                enabled = !isTransferring,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                modifier = Modifier.height(28.dp)
            ) {
                Icon(FluentIcons.Regular.ArrowDownload, "下载", Modifier.size(14.dp))
                Spacer(Modifier.width(3.dp))
                Text("下载", fontSize = 11.5.sp)
            }

            if (entry.isPreviewableText) {
                FluentTextButton(
                    onClick = onPreview,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    modifier = Modifier.height(28.dp)
                ) {
                    Text("预览", fontSize = 11.5.sp)
                }
            }

            IconButton(onClick = { DesktopDialogs.copyToClipboard(entry.fullPath) }, modifier = Modifier.size(28.dp)) {
                Icon(FluentIcons.Regular.Copy, "复制路径", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            IconButton(onClick = onDelete, enabled = !isTransferring, modifier = Modifier.size(28.dp)) {
                Icon(FluentIcons.Regular.Delete, "删除", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}
