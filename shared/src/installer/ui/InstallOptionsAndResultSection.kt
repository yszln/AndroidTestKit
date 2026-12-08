package com.yszln.android.androidkit.installer.ui

import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.FluentCheckbox
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.CheckmarkCircle
import fluent.ui.system.icons.regular.ErrorCircle
import fluent.ui.system.icons.regular.Options
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.installer.model.AabInstallMode
import com.yszln.android.androidkit.installer.model.DeviceInstallResult
import com.yszln.android.androidkit.installer.model.InstallOptions

/**
 * 独立的「安装参数设置」弹窗界面。
 */
@Composable
fun InstallOptionsDialog(
    options: InstallOptions,
    onOptionsChange: ((InstallOptions) -> InstallOptions) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(FluentIcons.Regular.Options, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("安装参数与策略设置", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            }
        },
        text = {
            Column(
                modifier = Modifier.width(520.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "ADB 安装参数",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SettingCheckRow(
                            checked = options.replaceExisting,
                            title = "覆盖安装并保留应用数据 (-r)",
                            subtitle = "设备已安装同签名应用时直接覆盖升级，保留内部沙盒数据",
                            onCheckedChange = { v -> onOptionsChange { it.copy(replaceExisting = v) } }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                        SettingCheckRow(
                            checked = options.allowDowngrade,
                            title = "允许版本号降级安装 (-d)",
                            subtitle = "允许覆盖安装比设备上已有版本更低的测试包",
                            onCheckedChange = { v -> onOptionsChange { it.copy(allowDowngrade = v) } }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                        SettingCheckRow(
                            checked = options.grantAllPermissions,
                            title = "自动授予全部运行时权限 (-g)",
                            subtitle = "安装完成后自动授予清单声明的危险权限，免去手动点授权弹窗",
                            onCheckedChange = { v -> onOptionsChange { it.copy(grantAllPermissions = v) } }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                        SettingCheckRow(
                            checked = options.allowTestPackages,
                            title = "允许安装 testOnly 测试包 (-t)",
                            subtitle = "支持直接安装 Android Studio Run 构建出的 testOnly 调试包",
                            onCheckedChange = { v -> onOptionsChange { it.copy(allowTestPackages = v) } }
                        )
                    }
                }

                Text(
                    text = "冲突处理与自动化策略",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SettingCheckRow(
                            checked = options.uninstallFirstOnSignatureConflict,
                            title = "签名或降级冲突时自动卸载旧版重装",
                            subtitle = "检测到签名不一致时自动卸载旧包并重装，同时在底部日志中明确告知",
                            onCheckedChange = { v -> onOptionsChange { it.copy(uninstallFirstOnSignatureConflict = v) } }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                        SettingCheckRow(
                            checked = options.autoLaunchAfterInstall,
                            title = "安装完成后自动启动应用",
                            subtitle = "APK / AAB 安装成功后自动解析主入口并在目标设备上拉起应用",
                            onCheckedChange = { v -> onOptionsChange { it.copy(autoLaunchAfterInstall = v) } }
                        )
                    }
                }

                Text(
                    text = "AAB 默认构建下发模式",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AabInstallMode.entries.forEach { mode ->
                            FilterChip(
                                selected = options.aabInstallMode == mode,
                                onClick = { onOptionsChange { it.copy(aabInstallMode = mode) } },
                                label = { Text(mode.label, fontSize = 12.sp) }
                            )
                        }
                    }
                    Text(
                        text = options.aabInstallMode.description,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            FluentButton(onClick = onDismiss) {
                Text("完成")
            }
        }
    )
}

/**
 * 安装执行完成后的结果明细卡片。
 */
@Composable
fun InstallResultsCard(
    installResults: List<DeviceInstallResult>
) {
    if (installResults.isEmpty()) return

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("本次安装结果明细", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            installResults.forEach { res ->
                val bg = if (res.success) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                Surface(shape = RoundedCornerShape(8.dp), color = bg, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (res.success) FluentIcons.Regular.CheckmarkCircle else FluentIcons.Regular.ErrorCircle,
                            contentDescription = null,
                            tint = if (res.success) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${res.deviceName} (${res.deviceSerial}) · 耗时 ${String.format("%.1f", res.durationMs / 1000.0)}s",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                            Text(res.message, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingCheckRow(
    checked: Boolean,
    title: String,
    subtitle: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FluentCheckbox(checked = checked, onCheckedChange = onCheckedChange, modifier = Modifier.size(18.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
