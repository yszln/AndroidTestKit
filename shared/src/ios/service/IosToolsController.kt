package com.yszln.android.androidkit.ios.service

import com.yszln.android.androidkit.core.service.NotificationCenter
import com.yszln.android.androidkit.ios.model.IosDevice
import com.yszln.android.androidkit.ios.model.IosProcess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class IosToolsUiState(
    val processes: List<IosProcess> = emptyList(),
    val isLoadingProcesses: Boolean = false,
    val battery: Map<String, String> = emptyMap(),
    /** 是否允许通过 Wi-Fi 连接（无线调试的前提）；null 表示未读取。 */
    val wifiEnabled: Boolean? = null,
    val developerMode: Boolean? = null,
    val locationRunning: Boolean = false,
    val locationText: String = "",
    val pcapRunning: Boolean = false,
    val pcapPath: String? = null,
    val busy: String? = null
)

/** 工具页：进程、电池与设备设置、开发者环境、定位模拟与抓包。 */
class IosToolsController(
    private val scope: CoroutineScope,
    private val service: IosDeviceService,
    private val launcher: IosProcessLauncher,
    private val locator: IosToolLocator,
    private val notifications: NotificationCenter,
    private val deviceProvider: () -> IosDevice?,
    private val onDeviceRenamed: () -> Unit = {},
    private val captureDir: () -> File = {
        File(File(System.getProperty("user.home"), "Desktop").takeIf { it.isDirectory } ?: File(System.getProperty("user.home")), "AndroidKit-Captures")
    },
    private val openFolder: (File) -> Unit = {}
) {
    private val _state = MutableStateFlow(IosToolsUiState())
    val state: StateFlow<IosToolsUiState> = _state.asStateFlow()

    private var locationProc: IosProcessHandle? = null
    private var pcapProc: IosProcessHandle? = null

    private fun online(): IosDevice? {
        val dev = deviceProvider()?.takeIf { it.isOnline }
        if (dev == null) notifications.show("请先连接并选择一台在线的 iOS 设备", isError = true)
        return dev
    }

    /** 切换设备时清空与设备相关的数据并停止常驻任务。 */
    fun reset() {
        stopLocation(silent = true)
        stopPcap(silent = true)
        _state.update { IosToolsUiState() }
    }

    fun refreshProcesses() {
        val dev = online() ?: return
        _state.update { it.copy(isLoadingProcesses = true) }
        scope.launch {
            service.listProcesses(dev.udid)
                .onSuccess { list -> _state.update { it.copy(processes = list, isLoadingProcesses = false) } }
                .onFailure { e ->
                    _state.update { it.copy(isLoadingProcesses = false) }
                    notifications.show(e.message ?: "读取进程失败", isError = true)
                }
        }
    }

    fun killProcess(process: IosProcess) {
        val dev = online() ?: return
        runBusy("正在结束 ${process.name}") {
            service.killProcess(dev, process.pid)
                .onSuccess { notifications.show("已结束进程 ${process.name} (${process.pid})") }
                .onFailure { notifications.show(it.message ?: "结束进程失败", isError = true) }
            refreshProcesses()
        }
    }

    /** 读取电池、无线连接开关与开发者模式状态。 */
    fun refreshDeviceInfo() {
        val dev = online() ?: return
        scope.launch {
            service.batteryDetails(dev.udid).onSuccess { b -> _state.update { it.copy(battery = b) } }
            service.wifiConnectionsEnabled(dev.udid).onSuccess { v -> _state.update { it.copy(wifiEnabled = v) } }
            service.developerModeEnabled(dev.udid).onSuccess { v -> _state.update { it.copy(developerMode = v) } }
        }
    }

    fun setWifiConnections(enabled: Boolean) {
        val dev = online() ?: return
        runBusy("正在设置无线连接") {
            service.setWifiConnections(dev.udid, enabled)
                .onSuccess {
                    _state.update { it.copy(wifiEnabled = enabled) }
                    notifications.show(if (enabled) "已允许无线连接：保持设备与电脑在同一 Wi-Fi，拔掉数据线后会出现无线设备" else "已关闭无线连接")
                }
                .onFailure { notifications.show(it.message ?: "设置失败", isError = true) }
        }
    }

    fun rename(newName: String) {
        val dev = online() ?: return
        val name = newName.trim()
        if (name.isEmpty()) return
        runBusy("正在重命名") {
            service.renameDevice(dev.udid, name)
                .onSuccess {
                    notifications.show("设备已重命名为 $name")
                    onDeviceRenamed()
                }
                .onFailure { notifications.show(it.message ?: "重命名失败", isError = true) }
        }
    }

    fun sleep() {
        val dev = online() ?: return
        runBusy("正在休眠设备") {
            service.sleepDevice(dev.udid)
                .onSuccess { notifications.show("设备已休眠") }
                .onFailure { notifications.show(it.message ?: "休眠失败", isError = true) }
        }
    }

    fun enableDeveloperMode() {
        val dev = online() ?: return
        runBusy("正在开启开发者模式") {
            service.enableDeveloperMode(dev.udid)
                .onSuccess { notifications.show("已发送开启指令，设备将重启；重启后按提示确认开启开发者模式") }
                .onFailure { notifications.show(it.message ?: "开启开发者模式失败", isError = true) }
        }
    }

    fun mountDeveloperImage() {
        val dev = online() ?: return
        runBusy("正在挂载开发者镜像（首次需联网下载）") {
            service.mountDeveloperImage(dev)
                .onSuccess { notifications.show("开发者镜像已挂载") }
                .onFailure { notifications.show(it.message ?: "挂载失败", isError = true) }
        }
    }

    // ---------- 定位模拟（常驻进程，停止时恢复真实定位） ----------

    fun startLocation(latitude: Double, longitude: Double, label: String = "") {
        val dev = online() ?: return
        if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) {
            notifications.show("经纬度超出范围", isError = true)
            return
        }
        if (_state.value.locationRunning) stopLocation(silent = true)
        runBusy("正在设置模拟定位") {
            val command = locator.toolsCommand("location", "--udid", dev.udid, "--lat", latitude.toString(), "--lon", longitude.toString())
            startHold(command)
                .onSuccess { proc ->
                    locationProc = proc
                    val text = label.ifBlank { String.format(java.util.Locale.ROOT, "%.6f, %.6f", latitude, longitude) }
                    _state.update { it.copy(locationRunning = true, locationText = text) }
                    notifications.show("已模拟定位到 $text（停止后恢复真实定位）")
                }
                .onFailure {
                    notifications.show("${it.message}（模拟定位需要开启开发者模式并挂载开发者镜像）", isError = true)
                }
        }
    }

    fun stopLocation(silent: Boolean = false) {
        val proc = locationProc ?: return
        locationProc = null
        _state.update { it.copy(locationRunning = false, locationText = "") }
        scope.launch(Dispatchers.IO) {
            runCatching { proc.writeLine("quit"); proc.close(graceMs = 6_000L) }
            if (!silent) notifications.show("已恢复真实定位")
        }
    }

    // ---------- 网络抓包（pcap，可用 Wireshark 打开） ----------

    fun startPcap(process: String = "") {
        val dev = online() ?: return
        if (_state.value.pcapRunning) return
        val dir = captureDir().apply { mkdirs() }
        val ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
        val out = File(dir, "iOS_$ts.pcap")
        runBusy("正在启动抓包") {
            val args = buildList {
                addAll(listOf("pcap", "--udid", dev.udid, "--out", out.absolutePath))
                if (process.isNotBlank()) addAll(listOf("--process", process.trim()))
            }
            startHold(locator.toolsCommand(*args.toTypedArray()))
                .onSuccess { proc ->
                    pcapProc = proc
                    _state.update { it.copy(pcapRunning = true, pcapPath = out.absolutePath) }
                }
                .onFailure { notifications.show(it.message ?: "启动抓包失败", isError = true) }
        }
    }

    fun stopPcap(silent: Boolean = false) {
        val proc = pcapProc ?: return
        pcapProc = null
        val path = _state.value.pcapPath
        _state.update { it.copy(pcapRunning = false) }
        scope.launch(Dispatchers.IO) {
            runCatching { proc.writeLine("quit"); proc.close(graceMs = 6_000L) }
            if (!silent && path != null) {
                notifications.show("抓包已保存: $path")
                File(path).parentFile?.let(openFolder)
            }
        }
    }

    /** 启动常驻脚本并等待它输出第一行 JSON（表示已就绪）；进程在此之前退出则视为失败。 */
    private suspend fun startHold(command: List<String>): Result<IosProcessHandle> = withContext(Dispatchers.IO) {
        val proc = runCatching { launcher.launch(command) }.getOrElse { return@withContext Result.failure(it) }
        val line = runCatching { proc.stdout.bufferedReader(Charsets.UTF_8).readLine() }.getOrNull()
        if (line == null) {
            val reason = IosOutputParser.summarizeError(proc.stderrTail()).ifBlank { "进程已退出" }
            runCatching { proc.close(graceMs = 500L) }
            Result.failure(IllegalStateException(reason))
        } else {
            Result.success(proc)
        }
    }

    private fun runBusy(label: String, block: suspend () -> Unit) {
        _state.update { it.copy(busy = label) }
        scope.launch {
            try {
                block()
            } finally {
                _state.update { it.copy(busy = null) }
            }
        }
    }

    fun dispose() {
        stopLocation(silent = true)
        stopPcap(silent = true)
    }
}
