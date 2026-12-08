package com.yszln.android.androidkit.emulator.ui

import com.yszln.android.androidkit.core.ui.FluentTextField
import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.FluentCheckbox
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.emulator.model.AvdItem
import com.yszln.android.androidkit.emulator.model.UpdateAvdConfigRequest

@Composable
fun EditAvdConfigDialog(
    avd: AvdItem,
    onSave: (UpdateAvdConfigRequest) -> Unit,
    onDismiss: () -> Unit
) {
    var displayName by remember(avd) { mutableStateOf(avd.displayName) }
    var ramMb by remember(avd) { mutableStateOf((avd.ramMb ?: 4096).toString()) }
    val defaultStorageGb = remember(avd) {
        Regex("""(\d+)""").find(avd.dataPartitionSize)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?.let { if (it > 512) it / 1024 else it } ?: 8
    }
    var storageGb by remember(avd) { mutableStateOf(defaultStorageGb.toString()) }
    var width by remember(avd) { mutableStateOf((avd.width ?: 1080).toString()) }
    var height by remember(avd) { mutableStateOf((avd.height ?: 2400).toString()) }
    var density by remember(avd) { mutableStateOf((avd.densityDpi ?: 420).toString()) }
    var keyboard by remember(avd) { mutableStateOf(avd.hardwareKeyboard) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("管理模拟器配置: ${avd.name}", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.width(460.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FluentTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("显示名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FluentTextField(
                        value = ramMb,
                        onValueChange = { ramMb = it.filter(Char::isDigit).take(5) },
                        label = { Text("运行内存 (MB)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FluentTextField(
                        value = storageGb,
                        onValueChange = { storageGb = it.filter(Char::isDigit).take(3) },
                        label = { Text("内部存储 (GB)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FluentTextField(
                        value = width,
                        onValueChange = { width = it.filter(Char::isDigit).take(4) },
                        label = { Text("宽度 (px)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FluentTextField(
                        value = height,
                        onValueChange = { height = it.filter(Char::isDigit).take(4) },
                        label = { Text("高度 (px)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FluentTextField(
                        value = density,
                        onValueChange = { density = it.filter(Char::isDigit).take(3) },
                        label = { Text("密度 (DPI)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { keyboard = !keyboard }
                ) {
                    FluentCheckbox(checked = keyboard, onCheckedChange = { keyboard = it }, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("启用物理键盘输入支持", fontSize = 12.5.sp)
                }
            }
        },
        confirmButton = {
            FluentButton(
                onClick = {
                    onSave(
                        UpdateAvdConfigRequest(
                            avdName = avd.name,
                            displayName = displayName,
                            ramMb = ramMb.toIntOrNull() ?: 4096,
                            storageSizeGb = storageGb.toIntOrNull() ?: 8,
                            width = width.toIntOrNull() ?: 1080,
                            height = height.toIntOrNull() ?: 2400,
                            densityDpi = density.toIntOrNull() ?: 420,
                            hardwareKeyboard = keyboard
                        )
                    )
                }
            ) {
                Text("保存配置")
            }
        },
        dismissButton = {
            FluentTextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
