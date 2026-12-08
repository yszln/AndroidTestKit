package com.yszln.android.androidkit.environment.ui

import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.FluentButton
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.Dismiss
import fluent.ui.system.icons.regular.Wrench
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import com.yszln.android.androidkit.core.ui.IconSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yszln.android.androidkit.environment.model.EnvironmentSection
import com.yszln.android.androidkit.environment.model.ImageFormFactor
import com.yszln.android.androidkit.environment.model.EnvironmentUiState
import com.yszln.android.androidkit.environment.model.SdkPackage
import com.yszln.android.androidkit.environment.model.SdkPackageCategory

@Composable
fun EnvironmentDialog(
    state: EnvironmentUiState,
    configuredSdkRootPath: String,
    configuredBundletoolPath: String,
    defaultSdkPathHint: String,
    onSelectSection: (EnvironmentSection) -> Unit,
    onSavePaths: (sdkRootPath: String, bundletoolPath: String) -> Unit,
    onDownloadCmdlineTools: (targetSdkRootInput: String) -> Unit,
    onInstallSdkPackages: (List<String>) -> Unit,
    onInstallBasics: () -> Unit,
    onRestartAdb: () -> Unit,
    onStopAdb: () -> Unit,
    onAcceptLicenses: () -> Unit,
    onReloadPackages: () -> Unit,
    onSelectCategory: (SdkPackageCategory) -> Unit,
    onQueryChange: (String) -> Unit,
    onInstalledOnlyChange: (Boolean) -> Unit,
    onGoogleImagesLockedChange: (Boolean) -> Unit,
    onImageFormFactorChange: (ImageFormFactor) -> Unit,
    onInstallPackage: (SdkPackage) -> Unit,
    onUninstallPackage: (SdkPackage) -> Unit,
    onDownloadBundletool: () -> Unit,
    sdkMirrorId: String,
    onSdkMirrorChange: (String) -> Unit,
    githubMirrorId: String,
    onGithubMirrorChange: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var sdkInput by remember(configuredSdkRootPath) { mutableStateOf(configuredSdkRootPath) }
    var bundletoolInput by remember(configuredBundletoolPath) { mutableStateOf(configuredBundletoolPath) }
    val busy = state.isWorking || state.isLoadingPackages || state.isDownloadingBundletool

    Dialog(
        onDismissRequest = { if (!state.isWorking && !state.isDownloadingBundletool) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier.width(780.dp).height(640.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(FluentIcons.Regular.Wrench, null, Modifier.size(IconSize.Large), tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text("环境与 SDK", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "SDK 路径 · ADB 服务 · 模拟器镜像 · Bundletool",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, enabled = !state.isWorking && !state.isDownloadingBundletool, modifier = Modifier.size(28.dp)) {
                        Icon(FluentIcons.Regular.Dismiss, "关闭", Modifier.size(IconSize.Regular))
                    }
                }

                // Fluent Pivot 标签：选中项下方 2dp 主题色下划线
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    EnvironmentSection.entries.forEach { sec ->
                        val selected = state.activeSection == sec
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { onSelectSection(sec) }
                        ) {
                            Text(
                                sec.label,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                            )
                            Box(
                                Modifier.width(24.dp).height(2.dp).background(
                                    if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    RoundedCornerShape(1.dp)
                                )
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), modifier = Modifier.offset(y = (-12).dp))
                when (state.activeSection) {
                    EnvironmentSection.OVERVIEW -> EnvironmentOverviewTab(
                        state = state,
                        sdkInput = sdkInput,
                        bundletoolInput = bundletoolInput,
                        defaultSdkPathHint = defaultSdkPathHint,
                        busy = busy,
                        onSdkInputChange = { sdkInput = it },
                        onBundletoolInputChange = { bundletoolInput = it },
                        onSavePaths = { onSavePaths(sdkInput, bundletoolInput) },
                        onDownloadCmdlineTools = { onDownloadCmdlineTools(sdkInput) },
                        onInstallSdkPackages = onInstallSdkPackages,
                        onRestartAdb = onRestartAdb,
                        onStopAdb = onStopAdb,
                        onSwitchToImages = { onSelectSection(EnvironmentSection.SDK_PACKAGES) },
                        onDownloadBundletool = onDownloadBundletool,
                        sdkMirrorId = sdkMirrorId,
                        onSdkMirrorChange = onSdkMirrorChange,
                        githubMirrorId = githubMirrorId,
                        onGithubMirrorChange = onGithubMirrorChange,
                        modifier = Modifier.weight(1f)
                    )

                    EnvironmentSection.SDK_PACKAGES -> SdkPackagesTab(
                        state = state,
                        busy = busy,
                        onDownloadCmdlineTools = { onDownloadCmdlineTools(sdkInput) },
                        onInstallBasics = onInstallBasics,
                        onAcceptLicenses = onAcceptLicenses,
                        onReload = onReloadPackages,
                        onSelectCategory = onSelectCategory,
                        onQueryChange = onQueryChange,
                        onInstalledOnlyChange = onInstalledOnlyChange,
                        onGoogleImagesLockedChange = onGoogleImagesLockedChange,
                        onImageFormFactorChange = onImageFormFactorChange,
                        onInstall = onInstallPackage,
                        onUninstall = onUninstallPackage,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = state.loadError ?: state.statusText.ifBlank {
                            state.toolsStatus.sdkRootDir?.let { "当前生效 SDK: $it" } ?: "尚未检测到 Android SDK"
                        },
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = if (state.loadError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.activeSection == EnvironmentSection.OVERVIEW &&
                            (sdkInput != configuredSdkRootPath || bundletoolInput != configuredBundletoolPath)
                        ) {
                            FluentButton(onClick = { onSavePaths(sdkInput, bundletoolInput) }, enabled = !busy) {
                                Text("保存路径变更", fontSize = 12.sp)
                            }
                        }
                        FluentTextButton(onClick = onDismiss, enabled = !state.isWorking && !state.isDownloadingBundletool) {
                            Text("关闭", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}
