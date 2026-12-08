package com.yszln.android.androidkit.environment.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yszln.android.androidkit.core.ui.DesktopDialogs
import com.yszln.android.androidkit.core.ui.FluentActionButton
import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.FluentCheckbox
import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import com.yszln.android.androidkit.core.ui.FluentTextField
import com.yszln.android.androidkit.core.ui.IconSize
import com.yszln.android.androidkit.core.ui.InfoChip
import com.yszln.android.androidkit.core.ui.InfoColors
import com.yszln.android.androidkit.environment.model.EnvironmentUiState
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.Box
import fluent.ui.system.icons.regular.Certificate
import fluent.ui.system.icons.regular.CheckmarkCircle
import fluent.ui.system.icons.regular.Desktop
import fluent.ui.system.icons.regular.FolderOpen
import fluent.ui.system.icons.regular.Wrench
import fluent.ui.system.icons.regular.WindowConsole

private enum class SetupComponent(
    val title: String,
    val desc: String,
    val packageId: String?,
    val icon: ImageVector,
    val tint: Color
) {
    CMDLINE("Command-line Tools", "sdkmanager，用于下载其余组件", null, FluentIcons.Regular.Box, InfoColors.Package),
    PLATFORM_TOOLS("platform-tools", "ADB，连接和调试设备必需", "platform-tools", FluentIcons.Regular.WindowConsole, InfoColors.Resolution),
    EMULATOR("emulator", "Android 模拟器引擎", "emulator", FluentIcons.Regular.Desktop, InfoColors.Memory),
    BUNDLETOOL("Bundletool", "bundletool.jar，安装与签名 AAB 必需；已有可直接选择，不选才下载", null, FluentIcons.Regular.Certificate, InfoColors.Abi)
}

/**
 * 首次启动引导：
 * 第 1 步确认 SDK 根目录（按 ANDROID_HOME / adb 路径自动探测）；
 * 第 2 步勾选并下载安装缺失组件。任意一步都可以「跳过，稍后设置」。
 */
@Composable
fun SetupWizardDialog(
    state: EnvironmentUiState,
    defaultSdkPathHint: String,
    onConfirmSdkPath: (String) -> Unit,
    onInstall: (needCmdlineTools: Boolean, packageIds: List<String>, needBundletool: Boolean) -> Unit,
    sdkMirrorId: String,
    onSdkMirrorChange: (String) -> Unit,
    githubMirrorId: String,
    onGithubMirrorChange: (String) -> Unit,
    onPickBundletool: (String) -> Unit,
    onFinish: () -> Unit,
    onOpenFullEnvironment: () -> Unit
) {
    var step by remember { mutableIntStateOf(0) }
    var sdkInput by remember(state.wizardDetectedPath) { mutableStateOf(state.wizardDetectedPath ?: defaultSdkPathHint) }
    val status = state.toolsStatus
    val busy = state.isWorking

    fun isInstalled(c: SetupComponent) = when (c) {
        SetupComponent.CMDLINE -> status.isSdkManagerReady
        SetupComponent.PLATFORM_TOOLS -> status.isAdbReady
        SetupComponent.EMULATOR -> status.isEmulatorReady
        SetupComponent.BUNDLETOOL -> status.isBundletoolReady
    }

    val missing = SetupComponent.entries.filter { !isInstalled(it) }
    var selected by remember(missing.map { it.name }) { mutableStateOf(missing.toSet()) }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier.width(560.dp)
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(FluentIcons.Regular.Wrench, null, Modifier.size(IconSize.Large), tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text("欢迎使用安卓工具箱", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("先配置 Android SDK 环境，也可以跳过稍后在「环境SDK」中设置", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                StepIndicator(step)

                if (step == 0) {
                    PathStep(
                        state = state,
                        sdkInput = sdkInput,
                        defaultSdkPathHint = defaultSdkPathHint,
                        onSdkInputChange = { sdkInput = it },
                        sdkMirrorId = sdkMirrorId,
                        onSdkMirrorChange = onSdkMirrorChange,
                        githubMirrorId = githubMirrorId,
                        onGithubMirrorChange = onGithubMirrorChange
                    )
                } else {
                    ComponentStep(
                        components = SetupComponent.entries,
                        isInstalled = ::isInstalled,
                        selected = selected,
                        onToggle = { c -> selected = if (c in selected) selected - c else selected + c },
                        busy = busy,
                        sdkRoot = status.sdkRootDir,
                        onPickBundletool = {
                            DesktopDialogs.pickFile("选择 bundletool-all.jar", listOf("jar"), "Bundletool JAR")?.let(onPickBundletool)
                        }
                    )
                }

                if (busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                if (state.statusText.isNotBlank() && step == 1) {
                    Text(
                        state.statusText,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FluentOutlinedButton(onClick = onFinish, enabled = !busy) { Text("跳过，稍后设置", fontSize = 12.sp) }
                    Spacer(Modifier.weight(1f))
                    if (step == 0) {
                        FluentButton(
                            onClick = { onConfirmSdkPath(sdkInput); step = 1 },
                            enabled = sdkInput.isNotBlank()
                        ) { Text("确定", fontSize = 12.sp) }
                    } else {
                        FluentOutlinedButton(onClick = { step = 0 }, enabled = !busy) { Text("上一步", fontSize = 12.sp) }
                        val picked = missing.filter { it in selected }
                        if (missing.isNotEmpty()) {
                            FluentButton(
                                onClick = {
                                    onInstall(
                                        // 未安装 sdkmanager 时，安装任何其它组件前都必须先下载它
                                        !isInstalled(SetupComponent.CMDLINE) && picked.any { it.packageId != null },
                                        picked.mapNotNull { it.packageId },
                                        SetupComponent.BUNDLETOOL in picked
                                    )
                                },
                                enabled = !busy && picked.isNotEmpty()
                            ) { Text(if (busy) "安装中…" else "下载并安装所选 (${picked.size})", fontSize = 12.sp) }
                        }
                        FluentButton(onClick = onFinish, enabled = !busy) {
                            Text(if (missing.isEmpty()) "完成" else "完成配置", fontSize = 12.sp)
                        }
                    }
                }
                if (step == 1) {
                    Text(
                        "更多镜像、Bundletool 等可在「环境SDK」中继续管理",
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun StepIndicator(step: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("1  SDK 目录", "2  下载组件").forEachIndexed { i, label ->
            val active = i == step
            val done = i < step
            val color = if (active || done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(8.dp).background(color.copy(alpha = if (active || done) 1f else 0.4f), CircleShape))
                Text(label, fontSize = 12.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, color = color)
            }
            if (i == 0) Box(Modifier.width(28.dp).height(1.dp).background(MaterialTheme.colorScheme.outline))
        }
    }
}

@Composable
private fun PathStep(
    state: EnvironmentUiState,
    sdkInput: String,
    defaultSdkPathHint: String,
    onSdkInputChange: (String) -> Unit,
    sdkMirrorId: String,
    onSdkMirrorChange: (String) -> Unit,
    githubMirrorId: String,
    onGithubMirrorChange: (String) -> Unit
) {
    val detected = state.wizardDetectedPath
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (detected != null) {
            Surface(shape = RoundedCornerShape(6.dp), color = InfoColors.Android.copy(alpha = 0.12f)) {
                Row(
                    Modifier.fillMaxWidth().padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(FluentIcons.Regular.CheckmarkCircle, null, Modifier.size(IconSize.Regular), tint = InfoColors.Android)
                    Column {
                        Text("已自动检测到 Android SDK", fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                        Text(state.wizardDetectedSource, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        } else {
            Surface(shape = RoundedCornerShape(6.dp), color = InfoColors.Abi.copy(alpha = 0.12f)) {
                Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("未在 ANDROID_HOME 或 adb 路径中找到 SDK", fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    Text("可以手动选择已有 SDK 目录，或使用推荐目录并在下一步直接下载安装", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            FluentTextField(
                value = sdkInput,
                onValueChange = onSdkInputChange,
                label = { Text("Android SDK 根目录") },
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                modifier = Modifier.weight(1f)
            )
            FluentOutlinedButton(
                onClick = { DesktopDialogs.pickDirectory("选择 Android SDK 根目录")?.let { onSdkInputChange(it.absolutePath) } },
                modifier = Modifier.height(32.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
            ) {
                Icon(FluentIcons.Regular.FolderOpen, null, Modifier.size(IconSize.Medium))
                Spacer(Modifier.width(4.dp))
                Text("浏览", fontSize = 11.5.sp)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SdkMirrorSelect(sdkMirrorId, onSdkMirrorChange, modifier = Modifier.weight(1f))
            GithubMirrorSelect(githubMirrorId, onGithubMirrorChange, modifier = Modifier.weight(1f))
        }
        if (detected == null || sdkInput != detected) {
            Text(
                if (sdkInput == defaultSdkPathHint) "将使用推荐目录；目录不存在时会在下载组件时自动创建"
                else "目录不存在时会在下载组件时自动创建",
                fontSize = 10.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ComponentStep(
    components: List<SetupComponent>,
    isInstalled: (SetupComponent) -> Boolean,
    selected: Set<SetupComponent>,
    onToggle: (SetupComponent) -> Unit,
    busy: Boolean,
    sdkRoot: String?,
    onPickBundletool: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (sdkRoot != null) {
            InfoChip(FluentIcons.Regular.FolderOpen, java.io.File(sdkRoot).name.ifBlank { sdkRoot }, InfoColors.Serial, fontSize = 11.sp, iconSize = IconSize.Small)
        }
        components.forEach { c ->
            val installed = isInstalled(c)
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        Modifier.size(32.dp).background(c.tint.copy(alpha = 0.14f), RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center
                    ) { Icon(c.icon, null, Modifier.size(IconSize.Regular), tint = c.tint) }
                    Column(Modifier.weight(1f)) {
                        Text(c.title, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                        Text(c.desc, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (installed) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(FluentIcons.Regular.CheckmarkCircle, null, Modifier.size(IconSize.Regular), tint = InfoColors.Android)
                            Text("已安装", fontSize = 11.sp, color = InfoColors.Android)
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("未安装", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                            if (c == SetupComponent.BUNDLETOOL) {
                                // 已有 bundletool.jar 时直接选择，不选才下载
                                FluentActionButton(FluentIcons.Regular.FolderOpen, "选择已有", onPickBundletool, enabled = !busy, tint = InfoColors.Resolution)
                            }
                            FluentCheckbox(checked = c in selected, onCheckedChange = { onToggle(c) }, enabled = !busy)
                        }
                    }
                }
            }
        }
    }
}
