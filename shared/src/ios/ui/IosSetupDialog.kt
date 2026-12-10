package com.yszln.android.androidkit.ios.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.InfoColors
import com.yszln.android.androidkit.ios.service.IosDriverChecker
import com.yszln.android.androidkit.ios.service.IosDriverStatus
import com.yszln.android.androidkit.ios.service.IosUiState
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.CheckmarkCircle
import fluent.ui.system.icons.regular.ErrorCircle
import java.awt.Desktop
import java.net.URI

internal fun openExternalUrl(url: String) {
    runCatching { Desktop.getDesktop().browse(URI(url)) }.onFailure {
        runCatching { ProcessBuilder("explorer.exe", url).start() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IosSetupDialog(
    state: IosUiState,
    onRecheck: () -> Unit,
    onInstallTools: () -> Unit,
    onDismiss: () -> Unit
) {
    val env = state.env
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier.width(620.dp)
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("iOS 设备环境", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(
                    "支持 iOS 17 及以上的新设备。需要两部分：Apple 的 USB 驱动，以及本工具使用的命令行组件。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                SetupStep(
                    ok = env.driver == IosDriverStatus.READY,
                    title = "① Apple 设备驱动（iTunes 或「Apple 设备」应用）",
                    detail = env.driver.label
                ) {
                    if (env.driver != IosDriverStatus.READY) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            FluentOutlinedButton({ openExternalUrl(IosDriverChecker.STORE_URL) }) { Text("获取「Apple 设备」(微软商店)", fontSize = 12.sp) }
                            FluentOutlinedButton({ openExternalUrl(IosDriverChecker.ITUNES_URL) }) { Text("下载 iTunes", fontSize = 12.sp) }
                        }
                        Text(
                            if (env.driver == IosDriverStatus.SERVICE_STOPPED)
                                "驱动已安装但服务未运行：请在「服务」中启动 Apple Mobile Device Service，或重启电脑。"
                            else
                                "二选一安装即可（需要管理员权限）。安装完成后点击下方「重新检测」，必要时重启电脑。",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                SetupStep(
                    ok = env.toolsReady,
                    title = "② 命令行组件（嵌入式 Python + pymobiledevice3）",
                    detail = when {
                        env.toolsReady -> "已就绪"
                        env.pythonReady -> "Python 已安装，缺少 pymobiledevice3"
                        else -> "未安装"
                    }
                ) {
                    if (!env.toolsReady) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FluentButton(onInstallTools, enabled = !state.isInstallingEnv) {
                                Text(if (state.isInstallingEnv) "安装中..." else "一键下载安装", fontSize = 12.sp)
                            }
                            if (state.isInstallingEnv) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        }
                        if (state.envProgress.isNotBlank()) {
                            Text(
                                state.envProgress,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            "自动下载约 10 MB 的 Python 与 pymobiledevice3，安装到用户目录 ~/.androidkit/tools/ios，不影响本机 Python。",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)) {
                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("使用提示", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        Text("• 用数据线连接 iPhone / iPad，在设备上点击「信任」并输入锁屏密码。", fontSize = 11.sp)
                        Text("• 查看信息、安装 / 卸载 IPA、文件管理、系统日志、重启 / 关机无需额外设置。", fontSize = 11.sp)
                        Text("• 屏幕画面、截图、启动应用、定位模拟依赖开发者服务：在设备「设置 → 隐私与安全性 → 开发者模式」开启，并保持解锁（也可在「工具」页一键开启 / 挂载镜像）。", fontSize = 11.sp)
                        Text("• 在电脑上点按 / 滑动 / 按键 iOS 屏幕需要设备运行 WebDriverAgent（iOS 无官方触控注入通道），未运行时屏幕页仅可查看与录屏。", fontSize = 11.sp)
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    FluentTextButton(onRecheck, enabled = !state.isInstallingEnv) { Text("重新检测", fontSize = 12.sp) }
                    Spacer(Modifier.width(8.dp))
                    FluentButton(onDismiss, enabled = !state.isInstallingEnv) { Text("完成", fontSize = 12.sp) }
                }
            }
        }
    }
}

@Composable
private fun SetupStep(ok: Boolean, title: String, detail: String, actions: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    if (ok) FluentIcons.Regular.CheckmarkCircle else FluentIcons.Regular.ErrorCircle,
                    null,
                    Modifier.size(18.dp),
                    tint = if (ok) InfoColors.Android else MaterialTheme.colorScheme.error
                )
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(detail, fontSize = 11.5.sp, color = if (ok) InfoColors.Android else MaterialTheme.colorScheme.error)
            }
            actions()
        }
    }
}
