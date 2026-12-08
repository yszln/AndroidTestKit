package com.yszln.android.androidkit.environment.ui

import com.yszln.android.androidkit.core.ui.FluentTextField
import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import com.yszln.android.androidkit.core.ui.FluentTonalButton
import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.FluentCheckbox
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.ArrowSync
import fluent.ui.system.icons.regular.CloudArrowDown
import androidx.compose.foundation.clickable
import com.yszln.android.androidkit.core.ui.AndroidRobotIcon
import com.yszln.android.androidkit.core.ui.FluentSwitch
import com.yszln.android.androidkit.core.ui.IconSize
import com.yszln.android.androidkit.core.ui.InfoChip
import com.yszln.android.androidkit.core.ui.InfoColors
import com.yszln.android.androidkit.emulator.model.SystemImageSpec
import fluent.ui.system.icons.regular.ChevronDown
import fluent.ui.system.icons.regular.ChevronRight
import fluent.ui.system.icons.regular.LockClosed
import fluent.ui.system.icons.regular.LockOpen
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.environment.model.EnvironmentUiState
import com.yszln.android.androidkit.environment.model.ImageFormFactor
import com.yszln.android.androidkit.environment.model.SdkPackage
import com.yszln.android.androidkit.environment.model.SdkPackageCategory

@Composable
fun SdkPackagesTab(
    state: EnvironmentUiState,
    busy: Boolean,
    onDownloadCmdlineTools: () -> Unit,
    onInstallBasics: () -> Unit,
    onAcceptLicenses: () -> Unit,
    onReload: () -> Unit,
    onSelectCategory: (SdkPackageCategory) -> Unit,
    onQueryChange: (String) -> Unit,
    onInstalledOnlyChange: (Boolean) -> Unit,
    onGoogleImagesLockedChange: (Boolean) -> Unit,
    onImageFormFactorChange: (ImageFormFactor) -> Unit,
    onInstall: (SdkPackage) -> Unit,
    onUninstall: (SdkPackage) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!state.toolsStatus.isSdkManagerReady) {
        Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(24.dp)
            ) {
                Icon(FluentIcons.Regular.CloudArrowDown, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                Text("尚未检测到 sdkmanager 命令行工具", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    "请先下载 Google 官方 Command-line Tools 初始化 Android SDK，完成后即可在此自由下载、更新或删除模拟器系统镜像与 SDK 组件。",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FluentButton(onClick = onDownloadCmdlineTools, enabled = !busy) {
                    Text("一键下载 Command-line Tools")
                }
            }
        }
        return
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SdkPackageCategory.entries.forEach { cat ->
                FilterChip(
                    selected = state.category == cat,
                    onClick = { onSelectCategory(cat) },
                    label = { Text(cat.label, fontSize = 11.5.sp) },
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.height(28.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            if (!state.hasBasicsInstalled) {
                FluentTonalButton(
                    onClick = onInstallBasics,
                    enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(28.dp)
                ) { Text("安装 ADB + 模拟器", fontSize = 11.5.sp) }
            }
            FluentOutlinedButton(
                onClick = onAcceptLicenses,
                enabled = !busy,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.height(28.dp)
            ) { Text("接受全部协议", fontSize = 11.5.sp) }
            FluentTextButton(
                onClick = onReload, enabled = !busy,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(28.dp)
            ) {
                Icon(FluentIcons.Regular.ArrowSync, null, Modifier.size(IconSize.Medium))
                Spacer(Modifier.width(4.dp))
                Text("刷新", fontSize = 11.5.sp)
            }
        }

        if (state.category == SdkPackageCategory.SYSTEM_IMAGE) {
            // 设备形态：默认手机和平板；没有可用镜像的形态不显示（当前选中项除外）
            val formCounts = remember(state.packages) {
                state.dedupedPackages
                    .filter { it.systemImageTag != null && (it.isRunnableOnHost || it.isInstalled) }
                    .groupingBy { it.formFactor }.eachCount()
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("设备类型", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ImageFormFactor.entries
                    .filter { it == state.imageFormFactor || it == ImageFormFactor.PHONE || (formCounts[it] ?: 0) > 0 }
                    .forEach { ff ->
                        FilterChip(
                            selected = state.imageFormFactor == ff,
                            onClick = { onImageFormFactorChange(ff) },
                            label = { Text("${ff.label} ${formCounts[ff] ?: 0}", fontSize = 11.5.sp) },
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier.height(26.dp)
                        )
                    }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            FluentTextField(
                value = state.query,
                onValueChange = onQueryChange,
                placeholder = { Text("搜索镜像 API / 架构 (arm64, x86_64) / 组件包名", fontSize = 12.sp) },
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(fontSize = 12.sp),
                modifier = Modifier.weight(1f)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clip(RoundedCornerShape(4.dp))
                    .clickable { onInstalledOnlyChange(!state.installedOnly) }
                    .padding(horizontal = 4.dp)
            ) {
                FluentCheckbox(checked = state.installedOnly, onCheckedChange = onInstalledOnlyChange)
                Text("仅看已安装", fontSize = 12.sp)
            }
            if (state.category == SdkPackageCategory.SYSTEM_IMAGE) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.clip(RoundedCornerShape(4.dp))
                        .clickable { onGoogleImagesLockedChange(!state.googleImagesLocked) }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Icon(
                        if (state.googleImagesLocked) FluentIcons.Regular.LockClosed else FluentIcons.Regular.LockOpen,
                        null, Modifier.size(IconSize.Regular),
                        tint = if (state.googleImagesLocked) InfoColors.Abi else InfoColors.Android
                    )
                    Text("谷歌镜像锁定", fontSize = 12.sp)
                    FluentSwitch(checked = state.googleImagesLocked, onCheckedChange = onGoogleImagesLockedChange)
                }
            }
        }

        val items = state.visiblePackages
        if (items.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    if (state.packages.isEmpty()) "点击右上角「刷新」加载远程与本地 SDK 包列表（需联网）" else "没有符合筛选条件的组件或镜像",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            val isImages = state.category == SdkPackageCategory.SYSTEM_IMAGE
            // 按 Android 版本分组（新版本在前）；其余分类不分组
            val groups = remember(items, isImages) {
                if (isImages) items.groupBy { it.apiLevel ?: -1 }.toSortedMap(compareByDescending { it }).toList()
                else emptyList()
            }
            val expandOverride = remember { mutableStateMapOf<Int, Boolean>() }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isImages) {
                    groups.forEach { (api, list) ->
                        val expanded = expandOverride[api] ?: (list.any { it.isInstalled } || state.query.isNotBlank())
                        item(key = "group-$api") {
                            ImageGroupHeader(
                                api = api,
                                total = list.size,
                                installed = list.count { it.isInstalled },
                                lockedCount = if (state.googleImagesLocked) list.count { it.isGoogleServices && !it.isInstalled } else 0,
                                expanded = expanded,
                                onToggle = { expandOverride[api] = !expanded }
                            )
                        }
                        if (expanded) {
                            items(list, key = { it.id }) { pkg ->
                                SdkPackageRow(
                                    pkg = pkg,
                                    enabled = !busy,
                                    locked = state.googleImagesLocked && pkg.isGoogleServices,
                                    onInstall = { onInstall(pkg) },
                                    onUninstall = { onUninstall(pkg) },
                                    modifier = Modifier.padding(start = 14.dp)
                                )
                            }
                        }
                    }
                } else {
                    items(items, key = { it.id }) { pkg ->
                        SdkPackageRow(
                            pkg = pkg,
                            enabled = !busy,
                            onInstall = { onInstall(pkg) },
                            onUninstall = { onUninstall(pkg) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ImageGroupHeader(
    api: Int,
    total: Int,
    installed: Int,
    lockedCount: Int,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val title = if (api < 0) "其它版本" else "Android ${SystemImageSpec.apiToAndroidVersion(api)}"
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { onToggle() }
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                if (expanded) FluentIcons.Regular.ChevronDown else FluentIcons.Regular.ChevronRight,
                null, Modifier.size(IconSize.Regular), tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            InfoChip(AndroidRobotIcon, title, InfoColors.Android, fontSize = 12.5.sp, iconSize = 14.dp, textColor = MaterialTheme.colorScheme.onSurface)
            if (api >= 0) {
                Text("API $api", fontSize = 10.5.sp, color = InfoColors.Sdk)
            }
            Spacer(Modifier.weight(1f))
            if (lockedCount > 0) {
                InfoChip(FluentIcons.Regular.LockClosed, "$lockedCount 个已锁定", InfoColors.Abi, fontSize = 10.5.sp, iconSize = IconSize.Small)
            }
            Text(
                if (installed > 0) "已安装 $installed / 共 $total" else "共 $total",
                fontSize = 10.5.sp,
                color = if (installed > 0) InfoColors.Android else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}