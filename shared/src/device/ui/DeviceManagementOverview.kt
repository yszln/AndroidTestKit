package com.yszln.android.androidkit.device.ui

import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.AndroidRobotIcon
import com.yszln.android.androidkit.core.ui.InfoColors
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import fluent.ui.system.icons.regular.Add
import fluent.ui.system.icons.regular.Battery5
import fluent.ui.system.icons.regular.Desktop
import fluent.ui.system.icons.regular.DeveloperBoard
import fluent.ui.system.icons.regular.LinkAdd
import fluent.ui.system.icons.regular.NumberSymbol
import fluent.ui.system.icons.regular.Phone
import fluent.ui.system.icons.regular.WiFi1
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.ArrowSync
import fluent.ui.system.icons.regular.Bug
import fluent.ui.system.icons.regular.FolderOpen
import fluent.ui.system.icons.regular.PhoneUpdate
import fluent.ui.system.icons.regular.TextBulletListSquare
import fluent.ui.system.icons.regular.WindowConsole
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.model.DeviceToolType
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.mirror.model.MirrorFrame
import com.yszln.android.androidkit.mirror.model.MirrorUiState
import com.yszln.android.androidkit.mirror.service.DeviceMirrorController
import com.yszln.android.androidkit.toolbox.service.ScreenRecordUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DeviceManagementOverview(
    device: AdbDevice?,
    mirrorState: MirrorUiState,
    mirrorFrame: MirrorFrame?,
    mirror: DeviceMirrorController,
    recordState: ScreenRecordUiState,
    onToggleRecord: () -> Unit,
    onDeviceKey: (Int) -> Unit,
    onOpenInstaller: () -> Unit,
    onOpenTool: (DeviceToolType) -> Unit,
    onScreenshot: () -> Unit,
    onRefresh: () -> Unit,
    onOpenConnectDialog: () -> Unit = {},
    onOpenCreateAvdDialog: () -> Unit = {}
) {
    val online = device?.isOnline == true
    // 控制默认开启；切换设备后重置为开启。
    var controlEnabled by remember(device?.serial) { mutableStateOf(true) }
    // 屏幕高度随可用高度自适应（宽高比 1:2），避免纵向放不下；右侧空间用来放设备信息与功能入口。
    BoxWithConstraints(Modifier.fillMaxSize().padding(16.dp)) {
        val previewHeight = maxHeight.coerceIn(300.dp, 760.dp)
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            DeviceScreenPanel(
                device = device,
                mirrorState = mirrorState,
                frame = mirrorFrame,
                mirror = mirror,
                recordState = recordState,
                onToggleRecord = onToggleRecord,
                controlEnabled = controlEnabled,
                onControlEnabledChange = { controlEnabled = it },
                onFallbackKey = onDeviceKey,
                onScreenshot = onScreenshot,
                previewHeight = previewHeight
            )
            Column(
                Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 标题区：名称 + 连接方式 + 状态，右侧刷新
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // 名称优先占用剩余宽度，最多两行，避免被徽章挤成省略号
                        Text(
                            device?.displayName ?: "设备工作台",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (device != null) {
                            ConnectionTypeBadge(device.connectionType)
                            DeviceStateBadge(device)
                        }
                    }
                    IconButton(onClick = onRefresh, modifier = Modifier.size(28.dp)) {
                        Icon(FluentIcons.Regular.ArrowSync, "刷新设备信息", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (device == null) {
                    GenericWorkbenchInfo(
                        onOpenConnectDialog = onOpenConnectDialog,
                        onOpenCreateAvdDialog = onOpenCreateAvdDialog,
                        onOpenInstaller = onOpenInstaller
                    )
                } else {
                    SectionTitle("设备信息")
                    DeviceInfoSummary(device, Modifier.fillMaxWidth())
                    SectionTitle("快捷功能")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DeviceAction(FluentIcons.Regular.PhoneUpdate, "应用安装", InfoColors.Package, true, onOpenInstaller)
                        DeviceAction(FluentIcons.Regular.WindowConsole, "ADB 调试", InfoColors.Serial, online) { onOpenTool(DeviceToolType.ADB) }
                        DeviceAction(FluentIcons.Regular.Bug, "应用调试", InfoColors.Abi, online) { onOpenTool(DeviceToolType.APP_DEBUG) }
                        DeviceAction(FluentIcons.Regular.TextBulletListSquare, "Logcat", InfoColors.Resolution, online) { onOpenTool(DeviceToolType.LOGCAT) }
                        DeviceAction(FluentIcons.Regular.FolderOpen, "文件管理", InfoColors.Size, online) { onOpenTool(DeviceToolType.FILES) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun DeviceStateBadge(device: AdbDevice) {
    val color = if (device.isOnline) InfoColors.Android else MaterialTheme.colorScheme.error
    Surface(shape = RoundedCornerShape(4.dp), color = color.copy(alpha = 0.14f)) {
        Row(
            Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box(Modifier.size(5.dp).clip(CircleShape).background(color))
            Text(device.state.label.substringBefore(' '), fontSize = 9.sp, fontWeight = FontWeight.Medium, color = color)
        }
    }
}
@Composable
private fun DeviceAction(icon: ImageVector, label: String, tint: Color, enabled: Boolean, onClick: () -> Unit) {
    FluentOutlinedButton(
        onClick,
        Modifier.width(132.dp).height(34.dp),
        enabled = enabled,
        shape = RoundedCornerShape(4.dp),
        contentPadding = PaddingValues(horizontal = 10.dp)
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = if (enabled) tint else LocalContentColor.current)
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 12.5.sp, maxLines = 1, modifier = Modifier.weight(1f))
    }
}

/** 设备参数：图标列 / 标签列 / 数值列各自对齐，图标按参数类型着色，可选中复制。 */
@Composable
private fun DeviceInfoSummary(device: AdbDevice, modifier: Modifier = Modifier) {
    class Row3(val icon: ImageVector, val tint: Color, val label: String, val value: String, val mono: Boolean = false)
    val rows = listOf(
        Row3(FluentIcons.Regular.NumberSymbol, InfoColors.Serial, "序列号", device.serial, true),
        Row3(FluentIcons.Regular.Phone, InfoColors.Resolution, "型号", device.model.ifBlank { device.modelHint }),
        Row3(
            AndroidRobotIcon, InfoColors.Android, "系统",
            listOf(device.androidVersion, device.sdkInt?.let { "(API $it)" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" ")
        ),
        Row3(FluentIcons.Regular.DeveloperBoard, InfoColors.Abi, "架构", device.supportedAbis.joinToString().ifBlank { device.primaryAbi }, true),
        Row3(
            FluentIcons.Regular.Desktop, InfoColors.Sdk, "屏幕",
            listOf(device.resolution, device.densityDpi.takeIf { it.isNotBlank() }?.let { "${it}dpi" }.orEmpty())
                .filter { it.isNotBlank() }.joinToString("  ·  ")
        ),
        Row3(
            FluentIcons.Regular.Battery5,
            if ((device.batteryLevel ?: 100) <= 15) InfoColors.BatteryLow else InfoColors.BatteryOk,
            "电量", device.batteryLevel?.let { "$it%" }.orEmpty()
        ),
        Row3(FluentIcons.Regular.WiFi1, InfoColors.Network, "IP", device.ipAddress.orEmpty(), true)
    ).filter { it.value.isNotBlank() }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        SelectionContainer {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rows.forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(r.icon, null, Modifier.size(14.dp), tint = r.tint)
                        Spacer(Modifier.width(8.dp))
                        Text(r.label, Modifier.width(44.dp), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            r.value,
                            fontSize = 12.sp,
                            fontFamily = if (r.mono) FontFamily.Monospace else null,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

/** 未选中设备时的通用工作台信息：连接方式与快捷入口。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenericWorkbenchInfo(
    onOpenConnectDialog: () -> Unit,
    onOpenCreateAvdDialog: () -> Unit,
    onOpenInstaller: () -> Unit
) {
    SectionTitle("连接方式")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("• Android 有线：数据线连接并开启「USB 调试」", fontSize = 12.sp)
        Text("• Android 无线：点击「连接设备」，扫码或输入配对码", fontSize = 12.sp)
        Text("• Android 模拟器：点击「新建模拟器」创建并启动", fontSize = 12.sp)
        Text("• iOS：先完成「iOS 环境」，用数据线连接后在设备上点击「信任」", fontSize = 12.sp)
    }

    SectionTitle("快捷入口")
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DeviceAction(FluentIcons.Regular.LinkAdd, "连接设备", InfoColors.Network, true, onOpenConnectDialog)
        DeviceAction(FluentIcons.Regular.Add, "新建模拟器", InfoColors.Sdk, true, onOpenCreateAvdDialog)
        DeviceAction(FluentIcons.Regular.PhoneUpdate, "应用安装", InfoColors.Package, true, onOpenInstaller)
    }
}
