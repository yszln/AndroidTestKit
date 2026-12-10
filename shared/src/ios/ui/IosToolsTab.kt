package com.yszln.android.androidkit.ios.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import com.yszln.android.androidkit.core.ui.FluentSelect
import com.yszln.android.androidkit.core.ui.FluentSwitch
import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.FluentTextField
import com.yszln.android.androidkit.core.ui.InfoColors
import com.yszln.android.androidkit.ios.model.IosDevice
import com.yszln.android.androidkit.ios.model.IosProcess
import com.yszln.android.androidkit.ios.service.IosToolsController
import java.awt.Desktop
import java.io.File

private data class GeoPreset(val label: String, val lat: Double, val lon: Double)

private val GEO_PRESETS = listOf(
    GeoPreset("北京 天安门", 39.9087, 116.3975),
    GeoPreset("上海 外滩", 31.2400, 121.4900),
    GeoPreset("广州 小蛮腰", 23.1066, 113.3245),
    GeoPreset("深圳 市民中心", 22.5459, 114.0579),
    GeoPreset("杭州 西湖", 30.2460, 120.1490),
    GeoPreset("香港 维多利亚港", 22.2930, 114.1700),
    GeoPreset("东京 涩谷", 35.6595, 139.7005),
    GeoPreset("旧金山 金门大桥", 37.8199, -122.4783),
    GeoPreset("纽约 时代广场", 40.7580, -73.9855)
)

private val BATTERY_LABELS = listOf(
    "CurrentCapacity" to "当前电量 (%)",
    "CycleCount" to "循环次数",
    "IsCharging" to "充电中",
    "Voltage" to "电压 (mV)",
    "Temperature" to "温度 (÷100 °C)"
)

/** 工具页：设备设置、开发者环境、定位模拟、抓包与进程管理。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IosToolsTab(device: IosDevice, tools: IosToolsController) {
    val state by tools.state.collectAsStateWithLifecycle()
    var processFilter by remember { mutableStateOf("") }
    var renameDialog by remember { mutableStateOf(false) }
    var pendingKill by remember { mutableStateOf<IosProcess?>(null) }
    var lat by remember { mutableStateOf("39.9087") }
    var lon by remember { mutableStateOf("116.3975") }
    var pcapProcess by remember { mutableStateOf("") }

    LaunchedEffect(device.udid) {
        tools.refreshDeviceInfo()
        tools.refreshProcesses()
    }

    val processes = remember(state.processes, processFilter) {
        state.processes.filter {
            processFilter.isBlank() || it.name.contains(processFilter, true) || it.pid.toString() == processFilter.trim()
        }
    }
    val busy = state.busy != null

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Section("设备") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FluentOutlinedButton({ renameDialog = true }, enabled = !busy) { Text("重命名设备", fontSize = 12.sp) }
                    FluentOutlinedButton(tools::sleep, enabled = !busy) { Text("休眠", fontSize = 12.sp) }
                    FluentOutlinedButton(tools::refreshDeviceInfo) { Text("刷新状态", fontSize = 12.sp) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("允许无线连接", fontSize = 12.sp)
                    FluentSwitch(checked = state.wifiEnabled == true, onCheckedChange = { if (!busy) tools.setWifiConnections(it) })
                    Text(
                        "开启后让设备与电脑处于同一 Wi-Fi，拔掉数据线即可无线使用",
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val shown = BATTERY_LABELS.mapNotNull { (key, label) -> state.battery[key]?.let { label to it } }
                if (shown.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        shown.forEach { (label, value) ->
                            Row {
                                Text("$label：", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(value, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
        }
        item {
            Section("开发者环境") {
                Text(
                    "截图、启动应用、结束进程、定位模拟依赖开发者服务。",
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "开发者模式：" + when (state.developerMode) {
                            true -> "已开启"
                            false -> "未开启"
                            null -> "未知"
                        },
                        fontSize = 12.sp,
                        color = if (state.developerMode == true) InfoColors.Android else MaterialTheme.colorScheme.onSurface
                    )
                    FluentOutlinedButton(tools::enableDeveloperMode, enabled = !busy && state.developerMode != true) {
                        Text("开启开发者模式", fontSize = 12.sp)
                    }
                    FluentOutlinedButton(tools::mountDeveloperImage, enabled = !busy) { Text("挂载开发者镜像", fontSize = 12.sp) }
                }
            }
        }
        item {
            Section("定位模拟") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FluentSelect(
                        label = "常用位置",
                        options = GEO_PRESETS,
                        selected = null,
                        optionText = { it.label },
                        onSelect = { lat = it.lat.toString(); lon = it.lon.toString() },
                        modifier = Modifier.width(170.dp)
                    )
                    FluentTextField(lat, { lat = it }, label = { Text("纬度", fontSize = 11.sp) }, singleLine = true, modifier = Modifier.width(130.dp))
                    FluentTextField(lon, { lon = it }, label = { Text("经度", fontSize = 11.sp) }, singleLine = true, modifier = Modifier.width(130.dp))
                    if (state.locationRunning) {
                        FluentOutlinedButton({ tools.stopLocation() }) { Text("停止并恢复真实定位", fontSize = 12.sp) }
                    } else {
                        FluentButton(
                            {
                                val la = lat.trim().toDoubleOrNull()
                                val lo = lon.trim().toDoubleOrNull()
                                if (la != null && lo != null) tools.startLocation(la, lo)
                            },
                            enabled = !busy && lat.trim().toDoubleOrNull() != null && lon.trim().toDoubleOrNull() != null
                        ) { Text("开始模拟", fontSize = 12.sp) }
                    }
                }
                if (state.locationRunning) {
                    Text("正在模拟：${state.locationText}（关闭应用或切换设备也会恢复真实定位）", fontSize = 11.sp, color = InfoColors.Android)
                }
            }
        }
        item {
            Section("网络抓包") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FluentTextField(
                        pcapProcess, { pcapProcess = it },
                        placeholder = { Text("仅抓取某进程（名称或 PID，可留空）", fontSize = 11.sp) },
                        singleLine = true, enabled = !state.pcapRunning,
                        modifier = Modifier.width(280.dp)
                    )
                    if (state.pcapRunning) {
                        FluentOutlinedButton({ tools.stopPcap() }) { Text("停止并保存", fontSize = 12.sp) }
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    } else {
                        FluentButton({ tools.startPcap(pcapProcess) }, enabled = !busy) { Text("开始抓包", fontSize = 12.sp) }
                    }
                }
                state.pcapPath?.let { path ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(path, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (!state.pcapRunning) FluentTextButton({ runCatching { Desktop.getDesktop().open(File(path).parentFile) } }) { Text("打开目录", fontSize = 11.sp) }
                    }
                }
                Text("保存为 .pcap，可用 Wireshark 打开。", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Section("进程") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FluentTextField(
                        processFilter, { processFilter = it },
                        placeholder = { Text("按名称或 PID 过滤", fontSize = 11.sp) },
                        singleLine = true, modifier = Modifier.weight(1f)
                    )
                    FluentTextButton(tools::refreshProcesses, enabled = !state.isLoadingProcesses) { Text("刷新", fontSize = 12.sp) }
                    if (state.isLoadingProcesses) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                }
            }
        }
        items(processes, key = { it.pid }) { p ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(p.pid.toString(), Modifier.width(64.dp), fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(p.name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                FluentTextButton({ pendingKill = p }, enabled = !busy) { Text("结束", fontSize = 11.sp, color = MaterialTheme.colorScheme.error) }
            }
        }
    }

    if (renameDialog) {
        var name by remember { mutableStateOf(device.name) }
        AlertDialog(
            onDismissRequest = { renameDialog = false },
            title = { Text("重命名设备", fontWeight = FontWeight.Bold) },
            text = { FluentTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { FluentButton({ tools.rename(name); renameDialog = false }, enabled = name.isNotBlank()) { Text("确定") } },
            dismissButton = { FluentTextButton({ renameDialog = false }) { Text("取消") } }
        )
    }

    pendingKill?.let { p ->
        AlertDialog(
            onDismissRequest = { pendingKill = null },
            title = { Text("结束进程", fontWeight = FontWeight.Bold) },
            text = { Text("确定要结束「${p.name}」(PID ${p.pid}) 吗？结束系统进程可能导致设备界面重启。") },
            confirmButton = {
                FluentButton(
                    { tools.killProcess(p); pendingKill = null },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("确认结束") }
            },
            dismissButton = { FluentTextButton({ pendingKill = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}
