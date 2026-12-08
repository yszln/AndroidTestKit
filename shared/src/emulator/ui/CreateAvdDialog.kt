package com.yszln.android.androidkit.emulator.ui

import com.yszln.android.androidkit.core.ui.FluentTextField
import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.FluentCheckbox
import com.yszln.android.androidkit.core.ui.FluentRadioButton
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.ArrowSync
import fluent.ui.system.icons.regular.Desktop
import fluent.ui.system.icons.regular.Dismiss
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yszln.android.androidkit.emulator.model.CreateAvdRequest
import com.yszln.android.androidkit.emulator.model.HardwarePreset
import com.yszln.android.androidkit.emulator.model.SystemImageSpec
import com.yszln.android.androidkit.environment.model.EnvironmentSection

@Composable
fun CreateAvdDialog(
    sdkRootDir: String?,
    installedImages: List<SystemImageSpec>,
    isCreating: Boolean,
    isDownloadingImage: Boolean,
    downloadImageStatus: String,
    onRefreshImages: () -> Unit,
    onDownloadSystemImage: (String) -> Unit,
    googleImagesLocked: Boolean = true,
    onUnlockGoogleImages: () -> Unit = {},
    onOpenEnvironment: (EnvironmentSection) -> Unit,
    onCreate: (CreateAvdRequest, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedImage by remember(installedImages) { mutableStateOf(installedImages.firstOrNull()) }
    var selectedPreset by remember { mutableStateOf(HardwarePreset.BUILT_IN_PRESETS.first { it.id == "pixel_8" }) }
    var customName by remember(selectedPreset, selectedImage) {
        val apiPart = selectedImage?.apiLevel?.let { "_API_$it" } ?: ""
        mutableStateOf("${selectedPreset.id.replaceFirstChar { it.uppercase() }}$apiPart")
    }
    var ramMbInput by remember { mutableStateOf("4096") }
    var storageGbInput by remember { mutableStateOf("8") }
    var enableKeyboard by remember { mutableStateOf(true) }
    var launchImmediately by remember { mutableStateOf(true) }

    Dialog(
        onDismissRequest = { if (!isCreating && !isDownloadingImage) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier.width(660.dp).heightIn(min = 480.dp, max = 760.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(FluentIcons.Regular.Desktop, null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text("新建 Android 模拟器 (AVD)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (!sdkRootDir.isNullOrBlank()) "Android SDK: $sdkRootDir" else "未检测到 SDK 目录，请先在环境设置中指定",
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = if (!sdkRootDir.isNullOrBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FluentTextButton(onClick = { onOpenEnvironment(EnvironmentSection.SDK_PACKAGES) }, enabled = !isDownloadingImage) {
                            Text("管理镜像", fontSize = 12.sp)
                        }
                        FluentTextButton(onClick = onRefreshImages, enabled = !isDownloadingImage) {
                            Icon(FluentIcons.Regular.ArrowSync, null, Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("刷新镜像", fontSize = 12.sp)
                        }
                        IconButton(onClick = onDismiss, enabled = !isCreating && !isDownloadingImage) {
                            Icon(FluentIcons.Regular.Dismiss, "关闭")
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                Column(
                    modifier = Modifier.weight(1f, fill = false).fillMaxWidth()
                        .verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("1. 选择 Android 系统镜像", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                    QuickImageDownload(
                        installedImages = installedImages,
                        googleImagesLocked = googleImagesLocked,
                        isDownloading = isDownloadingImage,
                        onDownload = onDownloadSystemImage,
                        onUnlockGoogleImages = onUnlockGoogleImages
                    )
                    if (installedImages.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("当前 SDK 目录下尚未安装模拟器系统镜像 (system-images)。", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = MaterialTheme.colorScheme.onErrorContainer)
                                if (sdkRootDir.isNullOrBlank()) {
                                    FluentButton(onClick = { onOpenEnvironment(EnvironmentSection.OVERVIEW) }) { Text("配置或下载 Android SDK", fontSize = 12.sp) }
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            installedImages.forEach { img ->
                                val chosen = selectedImage?.sdkId == img.sdkId
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                                    color = if (chosen) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { selectedImage = img }
                                ) {
                                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FluentRadioButton(selected = chosen, onClick = { selectedImage = img }, modifier = Modifier.size(18.dp))
                                        Text(img.displayTitle, fontSize = 13.sp, fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal)
                                    }
                                }
                            }
                        }
                    }

                    if (isDownloadingImage || downloadImageStatus.isNotBlank()) {
                        Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)) {
                            Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (isDownloadingImage) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text(downloadImageStatus, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }

                    Text("2. 选择机型尺寸预设", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                    HardwarePresetPicker(
                        selected = selectedPreset,
                        onSelect = {
                            selectedPreset = it
                            ramMbInput = it.defaultRamMb.toString()
                        }
                    )
                    Text("3. 名称与资源分配", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        FluentTextField(value = customName, onValueChange = { customName = it }, label = { Text("模拟器名称") }, singleLine = true, modifier = Modifier.weight(1.8f))
                        FluentTextField(value = ramMbInput, onValueChange = { ramMbInput = it.filter(Char::isDigit).take(5) }, label = { Text("内存 (MB)") }, singleLine = true, modifier = Modifier.weight(0.9f))
                        FluentTextField(value = storageGbInput, onValueChange = { storageGbInput = it.filter(Char::isDigit).take(3) }, label = { Text("存储 (GB)") }, singleLine = true, modifier = Modifier.weight(0.8f))
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { enableKeyboard = !enableKeyboard }) {
                            FluentCheckbox(checked = enableKeyboard, onCheckedChange = { enableKeyboard = it }, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("支持电脑键盘输入", fontSize = 12.5.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { launchImmediately = !launchImmediately }) {
                            FluentCheckbox(checked = launchImmediately, onCheckedChange = { launchImmediately = it }, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("创建后立即打开模拟器", fontSize = 12.5.sp)
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FluentTextButton(onClick = onDismiss, enabled = !isCreating) { Text("取消") }
                    Spacer(Modifier.width(8.dp))
                    FluentButton(
                        onClick = {
                            val img = selectedImage ?: return@FluentButton
                            onCreate(
                                CreateAvdRequest(
                                    name = customName.trim(),
                                    displayName = customName.trim(),
                                    systemImage = img,
                                    preset = selectedPreset,
                                    ramMb = ramMbInput.toIntOrNull() ?: 4096,
                                    storageSizeGb = storageGbInput.toIntOrNull() ?: 8,
                                    hardwareKeyboard = enableKeyboard
                                ),
                                launchImmediately
                            )
                        },
                        enabled = !isCreating && selectedImage != null && customName.isNotBlank()
                    ) {
                        Text(if (isCreating) "正在创建..." else "立即创建模拟器")
                    }
                }
            }
        }
    }
}
