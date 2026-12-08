package com.yszln.android.androidkit.emulator.ui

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
import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import com.yszln.android.androidkit.core.ui.FluentSelect
import com.yszln.android.androidkit.core.ui.IconSize
import com.yszln.android.androidkit.core.ui.InfoChip
import com.yszln.android.androidkit.core.ui.InfoColors
import com.yszln.android.androidkit.emulator.model.SystemImageSpec
import com.yszln.android.androidkit.environment.model.HostAbi
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.ArrowDownload
import fluent.ui.system.icons.regular.CheckmarkCircle
import fluent.ui.system.icons.regular.DeveloperBoard
import fluent.ui.system.icons.regular.LockClosed
import fluent.ui.system.icons.regular.LockOpen

private data class QuickApi(val api: Int) {
    val label: String get() = "Android ${SystemImageSpec.apiToAndroidVersion(api)}  ·  API $api"
}

private enum class QuickImageType(val label: String, val tag: String, val google: Boolean) {
    AOSP("AOSP（无 Google 服务）", "default", false),
    APIS("Google APIs", "google_apis", true),
    PLAY("Google Play", "google_apis_playstore", true)
}

private val QuickApiList = (36 downTo 28).map(::QuickApi)

/**
 * 快速下载系统镜像：与 Android Studio 新建设备时一致，选择 Android 版本 / API 与镜像类型后一键下载。
 * ABI 按本机架构自动选择；含 Google 服务的镜像受「谷歌镜像锁定」约束，需先解锁。
 */
@Composable
fun QuickImageDownload(
    installedImages: List<SystemImageSpec>,
    googleImagesLocked: Boolean,
    isDownloading: Boolean,
    onDownload: (String) -> Unit,
    onUnlockGoogleImages: () -> Unit,
    modifier: Modifier = Modifier
) {
    var api by remember { mutableStateOf(QuickApiList.getOrNull(1) ?: QuickApiList.first()) }
    var type by remember { mutableStateOf(QuickImageType.AOSP) }
    val abi = HostAbi.runnableAbis.first()
    val sdkId = "system-images;android-${api.api};${type.tag};$abi"
    val installed = installedImages.any { it.sdkId == sdkId }
    val blocked = type.google && googleImagesLocked

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(FluentIcons.Regular.ArrowDownload, null, Modifier.size(IconSize.Regular), tint = MaterialTheme.colorScheme.primary)
                Text("快速下载系统镜像", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                InfoChip(FluentIcons.Regular.DeveloperBoard, abi, InfoColors.Abi, fontSize = 10.5.sp, iconSize = IconSize.Small)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                FluentSelect(
                    label = "Android 版本 / API",
                    options = QuickApiList,
                    selected = api,
                    optionText = { it.label },
                    onSelect = { api = it },
                    enabled = !isDownloading,
                    modifier = Modifier.weight(1f)
                )
                FluentSelect(
                    label = "镜像类型",
                    options = QuickImageType.entries,
                    selected = type,
                    optionText = { t -> if (t.google && googleImagesLocked) "🔒 ${t.label}" else t.label },
                    onSelect = { type = it },
                    enabled = !isDownloading,
                    modifier = Modifier.weight(1f)
                )
                when {
                    installed -> FluentOutlinedButton(onClick = {}, enabled = false, modifier = Modifier.height(32.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)) {
                        Icon(FluentIcons.Regular.CheckmarkCircle, null, Modifier.size(IconSize.Medium), tint = InfoColors.Android)
                        Spacer(Modifier.width(4.dp))
                        Text("已安装", fontSize = 12.sp)
                    }
                    blocked -> FluentOutlinedButton(onClick = onUnlockGoogleImages, enabled = !isDownloading, modifier = Modifier.height(32.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)) {
                        Icon(FluentIcons.Regular.LockOpen, null, Modifier.size(IconSize.Medium), tint = InfoColors.Abi)
                        Spacer(Modifier.width(4.dp))
                        Text("解锁谷歌镜像", fontSize = 12.sp)
                    }
                    else -> FluentButton(onClick = { onDownload(sdkId) }, enabled = !isDownloading, modifier = Modifier.height(32.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)) {
                        Icon(FluentIcons.Regular.ArrowDownload, null, Modifier.size(IconSize.Medium))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isDownloading) "下载中…" else "下载", fontSize = 12.sp)
                    }
                }
            }
            Text(
                if (blocked) "该类型包含 Google 服务，已被「谷歌镜像锁定」限制，点击右侧按钮解锁后再下载" else sdkId,
                fontSize = 10.5.sp,
                fontFamily = if (blocked) null else FontFamily.Monospace,
                color = if (blocked) InfoColors.Abi else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}