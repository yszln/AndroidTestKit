package com.yszln.android.androidkit.environment.ui

import com.yszln.android.androidkit.core.ui.FluentTextField
import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import com.yszln.android.androidkit.core.ui.FluentTonalButton
import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.IconSize
import com.yszln.android.androidkit.core.ui.InfoColors
import fluent.ui.system.icons.regular.Apps
import fluent.ui.system.icons.regular.ArrowSync
import fluent.ui.system.icons.regular.Box
import fluent.ui.system.icons.regular.Certificate
import fluent.ui.system.icons.regular.CloudArrowDown
import fluent.ui.system.icons.regular.Desktop
import fluent.ui.system.icons.regular.FolderOpen
import fluent.ui.system.icons.regular.WindowConsole
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.CheckmarkCircle
import fluent.ui.system.icons.regular.ErrorCircle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.yszln.android.androidkit.environment.model.EnvironmentUiState

@Composable
fun EnvironmentOverviewTab(
    state: EnvironmentUiState,
    sdkInput: String,
    bundletoolInput: String,
    defaultSdkPathHint: String,
    busy: Boolean,
    onSdkInputChange: (String) -> Unit,
    onBundletoolInputChange: (String) -> Unit,
    onSavePaths: () -> Unit,
    onDownloadCmdlineTools: () -> Unit,
    onInstallSdkPackages: (List<String>) -> Unit,
    onRestartAdb: () -> Unit,
    onStopAdb: () -> Unit,
    onSwitchToImages: () -> Unit,
    onDownloadBundletool: () -> Unit,
    sdkMirrorId: String,
    onSdkMirrorChange: (String) -> Unit,
    githubMirrorId: String,
    onGithubMirrorChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val status = state.toolsStatus
    val btnPad = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
    val btnMod = Modifier.height(28.dp)

    Column(
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        EnvSection(
            icon = FluentIcons.Regular.Apps,
            tint = InfoColors.Package,
            title = "Android SDK",
            subtitle = "根目录与基础组件"
        ) {
            SdkMirrorSelect(sdkMirrorId, onSdkMirrorChange, enabled = !busy)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FluentTextField(
                    value = sdkInput,
                    onValueChange = onSdkInputChange,
                    placeholder = {
                        Text(
                            if (status.sdkRootDir != null) "当前：${status.sdkRootDir}" else "留空自动探测 ANDROID_HOME，或下载至 $defaultSdkPathHint",
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                    modifier = Modifier.weight(1f)
                )
                FluentOutlinedButton(
                    onClick = { DesktopDialogs.pickDirectory("选择 Android SDK 根目录")?.let { onSdkInputChange(it.absolutePath) } },
                    enabled = !busy, modifier = btnMod, contentPadding = btnPad
                ) {
                    Icon(FluentIcons.Regular.FolderOpen, null, Modifier.size(IconSize.Medium))
                    Spacer(Modifier.width(4.dp))
                    Text("浏览", fontSize = 11.5.sp)
                }
                FluentButton(onClick = onSavePaths, enabled = !busy, modifier = btnMod, contentPadding = btnPad) {
                    Text("应用", fontSize = 11.5.sp)
                }
            }

            EnvToolRow(
                icon = FluentIcons.Regular.Box,
                tint = InfoColors.Package,
                title = "Command-line Tools",
                ready = status.isSdkManagerReady,
                path = status.sdkManagerExecutable,
                hint = "尚未安装 sdkmanager，可一键从 Google 官方下载"
            ) {
                if (!status.isSdkManagerReady) {
                    FluentButton(onClick = onDownloadCmdlineTools, enabled = !busy, modifier = btnMod, contentPadding = btnPad) {
                        Icon(FluentIcons.Regular.CloudArrowDown, null, Modifier.size(IconSize.Medium))
                        Spacer(Modifier.width(4.dp))
                        Text("下载初始化", fontSize = 11.5.sp)
                    }
                } else {
                    FluentOutlinedButton(onClick = onSwitchToImages, enabled = !busy, modifier = btnMod, contentPadding = btnPad) {
                        Text("组件与镜像", fontSize = 11.5.sp)
                    }
                }
            }

            EnvToolRow(
                icon = FluentIcons.Regular.WindowConsole,
                tint = InfoColors.Resolution,
                title = "ADB (platform-tools)",
                ready = status.isAdbReady,
                version = status.adbVersion,
                path = status.adbExecutable,
                hint = "未检测到 adb 可执行文件"
            ) {
                if (status.isAdbReady) {
                    FluentOutlinedButton(onClick = onRestartAdb, enabled = !busy, modifier = btnMod, contentPadding = btnPad) {
                        Icon(FluentIcons.Regular.ArrowSync, null, Modifier.size(IconSize.Medium))
                        Spacer(Modifier.width(4.dp))
                        Text("重启", fontSize = 11.5.sp)
                    }
                    FluentTextButton(onClick = onStopAdb, enabled = !busy, modifier = btnMod, contentPadding = btnPad) {
                        Text("停止", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.error)
                    }
                } else if (status.isSdkManagerReady) {
                    FluentTonalButton(onClick = { onInstallSdkPackages(listOf("platform-tools")) }, enabled = !busy, modifier = btnMod, contentPadding = btnPad) {
                        Text("安装", fontSize = 11.5.sp)
                    }
                }
            }

            EnvToolRow(
                icon = FluentIcons.Regular.Desktop,
                tint = InfoColors.Memory,
                title = "模拟器引擎 (emulator)",
                ready = status.isEmulatorReady,
                path = status.emulatorExecutable,
                hint = "未检测到 emulator 引擎"
            ) {
                if (status.isEmulatorReady) {
                    FluentTextButton(onClick = onSwitchToImages, enabled = !busy, modifier = btnMod, contentPadding = btnPad) {
                        Text("管理镜像", fontSize = 11.5.sp)
                    }
                } else if (status.isSdkManagerReady) {
                    FluentTonalButton(onClick = { onInstallSdkPackages(listOf("emulator")) }, enabled = !busy, modifier = btnMod, contentPadding = btnPad) {
                        Text("安装", fontSize = 11.5.sp)
                    }
                }
            }
        }

        EnvSection(
            icon = FluentIcons.Regular.Certificate,
            tint = InfoColors.Abi,
            title = "Bundletool",
            subtitle = "AAB 构建与签名"
        ) {
            GithubMirrorSelect(githubMirrorId, onGithubMirrorChange, enabled = !busy)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FluentTextField(
                    value = bundletoolInput,
                    onValueChange = onBundletoolInputChange,
                    placeholder = {
                        Text(
                            if (status.bundletoolJar != null || status.bundletoolCli != null) "当前：${status.bundletoolJar ?: status.bundletoolCli}"
                            else "留空使用默认 ~/.androidkit/tools/bundletool.jar",
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                    modifier = Modifier.weight(1f)
                )
                FluentOutlinedButton(
                    onClick = {
                        DesktopDialogs.pickFile("选择 bundletool-all.jar", listOf("jar"), "Bundletool JAR")?.let(onBundletoolInputChange)
                    },
                    enabled = !busy, modifier = btnMod, contentPadding = btnPad
                ) {
                    Icon(FluentIcons.Regular.FolderOpen, null, Modifier.size(IconSize.Medium))
                    Spacer(Modifier.width(4.dp))
                    Text("浏览", fontSize = 11.5.sp)
                }
            }
            EnvToolRow(
                icon = FluentIcons.Regular.Certificate,
                tint = InfoColors.Abi,
                title = "bundletool.jar",
                ready = status.isBundletoolReady,
                path = status.bundletoolJar ?: status.bundletoolCli,
                hint = "尚未配置，可一键下载官方版本"
            ) {
                FluentTonalButton(
                    onClick = onDownloadBundletool,
                    enabled = !busy && !state.isDownloadingBundletool,
                    modifier = btnMod, contentPadding = btnPad
                ) {
                    Icon(FluentIcons.Regular.CloudArrowDown, null, Modifier.size(IconSize.Medium))
                    Spacer(Modifier.width(4.dp))
                    Text(if (state.isDownloadingBundletool) "下载中 ${state.bundletoolPercent}%" else if (status.isBundletoolReady) "重新下载" else "下载", fontSize = 11.5.sp)
                }
            }
        }
    }
}