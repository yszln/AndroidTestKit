package com.yszln.android.androidkit.filemanager.ui

import com.yszln.android.androidkit.core.ui.FluentTextField
import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.FluentButton
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.Copy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.ui.DesktopDialogs
import com.yszln.android.androidkit.filemanager.model.DeviceFileEntry

@Composable
fun CreateRemoteFolderDialog(
    currentPath: String,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var folderName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("通过 ADB 新建设备文件夹", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("将在 $currentPath 下创建新目录:", fontSize = 12.5.sp)
                FluentTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    label = { Text("文件夹名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            FluentButton(
                onClick = { onCreate(folderName) },
                enabled = folderName.isNotBlank() && !folderName.contains('/')
            ) { Text("创建") }
        },
        dismissButton = {
            FluentTextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun ConfirmDeleteEntryDialog(
    target: DeviceFileEntry,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("确认通过 ADB 删除设备文件", fontWeight = FontWeight.SemiBold) },
        text = { Text("确定要从测试设备永久删除「${target.fullPath}」吗？此操作不可恢复。") },
        confirmButton = {
            FluentButton(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) { Text("确认删除") }
        },
        dismissButton = {
            FluentTextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun RemoteTextPreviewDialog(
    title: String,
    content: String,
    onClose: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ADB 文件预览: $title",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                FluentTextButton(onClick = { DesktopDialogs.copyToClipboard(content) }) {
                    Icon(FluentIcons.Regular.Copy, null, Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("复制全文", fontSize = 12.sp)
                }
            }
        },
        text = {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.width(680.dp).heightIn(min = 240.dp, max = 480.dp)
            ) {
                SelectionContainer {
                    Text(
                        text = content.ifEmpty { "(空文件)" },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)
                    )
                }
            }
        },
        confirmButton = {
            FluentButton(onClick = onClose) { Text("关闭") }
        }
    )
}
