package com.yszln.android.androidkit.toolbox.service

import com.yszln.android.androidkit.core.model.PackageIndexEntry
import com.yszln.android.androidkit.core.service.NotificationCenter
import com.yszln.android.androidkit.core.service.PackageIndexService
import com.yszln.android.androidkit.device.model.AdbDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.awt.Desktop
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class ToolboxUiState(
    val targetPackageInput: String = "",
    val isRunningAction: Boolean = false,
    val packageIndex: List<PackageIndexEntry> = emptyList(),
    val isLoadingPackageIndex: Boolean = false
)

class ToolboxController(
    private val scope: CoroutineScope,
    private val appControlService: AppControlService,
    private val notifications: NotificationCenter,
    private val selectedDevicesProvider: () -> List<AdbDevice>,
    private val packageIndexService: PackageIndexService? = null,
    private val onAfterPackageMutation: () -> Unit = {},
    private val onRequestDeviceRefresh: () -> Unit = {}
) {
    private val _state = MutableStateFlow(ToolboxUiState())
    val state: StateFlow<ToolboxUiState> = _state.asStateFlow()

    private var indexJob: Job? = null
    private var lastIndexSerialsKey: String = ""
    private var lastIndexFetchMs: Long = 0L

    fun updateTargetPackage(packageName: String) {
        _state.update { it.copy(targetPackageInput = packageName) }
    }

    fun suggestTargetPackageIfEmpty(packageName: String) {
        if (packageName.isNotBlank()) {
            _state.update { it.copy(targetPackageInput = packageName) }
        }
    }

    fun invalidatePackageIndexCache() {
        lastIndexFetchMs = 0L
    }

    fun refreshPackageIndex(force: Boolean = false, devices: List<AdbDevice> = selectedDevicesProvider()) {
        val service = packageIndexService ?: return
        val serials = devices.filter { it.isOnline }.map { it.serial }.sorted()
        if (serials.isEmpty()) {
            lastIndexSerialsKey = ""
            _state.update { it.copy(packageIndex = emptyList(), isLoadingPackageIndex = false) }
            return
        }
        val key = serials.joinToString(",")
        val now = System.currentTimeMillis()
        if (!force &&
            key == lastIndexSerialsKey &&
            _state.value.packageIndex.isNotEmpty() &&
            now - lastIndexFetchMs < 2_500L
        ) {
            return
        }

        indexJob?.cancel()
        indexJob = scope.launch {
            _state.update { it.copy(isLoadingPackageIndex = true) }
            service.loadPackageIndexForDevices(serials)
                .onSuccess { list ->
                    lastIndexSerialsKey = key
                    lastIndexFetchMs = System.currentTimeMillis()
                    _state.update { it.copy(packageIndex = list, isLoadingPackageIndex = false) }
                }
                .onFailure {
                    _state.update { it.copy(isLoadingPackageIndex = false) }
                }
        }
    }

    private fun targetsOrWarn(devices: List<AdbDevice>? = null): List<AdbDevice>? {
        val list = devices ?: selectedDevicesProvider()
        if (list.isEmpty()) {
            notifications.show("请先在左侧选择至少一台在线设备", isError = true)
            return null
        }
        return list
    }

    fun uninstallOnSelected(packageName: String = _state.value.targetPackageInput, keepData: Boolean = false, devices: List<AdbDevice>? = null) {
        val targets = targetsOrWarn(devices) ?: return
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return notifications.show("请输入要卸载的应用包名", isError = true)

        scope.launch {
            _state.update { it.copy(isRunningAction = true) }
            var ok = 0
            var lastErr = ""
            for (dev in targets) {
                appControlService.uninstallPackage(dev.serial, pkg, keepData)
                    .onSuccess { ok++ }
                    .onFailure { lastErr = it.message.orEmpty() }
            }
            _state.update { it.copy(isRunningAction = false) }
            invalidatePackageIndexCache()
            notifications.show(
                if (ok == targets.size) "已在 $ok 台设备上卸载 $pkg" else "卸载完成：成功 $ok/${targets.size} 台 ($lastErr)",
                isError = ok == 0
            )
            onAfterPackageMutation()
        }
    }

    fun clearDataOnSelected(packageName: String = _state.value.targetPackageInput, devices: List<AdbDevice>? = null) {
        val targets = targetsOrWarn(devices) ?: return
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return notifications.show("请输入应用包名", isError = true)

        scope.launch {
            _state.update { it.copy(isRunningAction = true) }
            var ok = 0
            var lastErr = ""
            for (dev in targets) {
                appControlService.clearAppData(dev.serial, pkg)
                    .onSuccess { ok++ }
                    .onFailure { lastErr = it.message.orEmpty() }
            }
            _state.update { it.copy(isRunningAction = false) }
            invalidatePackageIndexCache()
            notifications.show(
                if (ok == targets.size) "已清空 $ok 台设备上的 $pkg 数据与缓存" else "清空结果：成功 $ok/${targets.size} 台 ($lastErr)",
                isError = ok == 0
            )
        }
    }

    fun forceStopOnSelected(packageName: String = _state.value.targetPackageInput, devices: List<AdbDevice>? = null) {
        val targets = targetsOrWarn(devices) ?: return
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return notifications.show("请输入应用包名", isError = true)

        scope.launch {
            _state.update { it.copy(isRunningAction = true) }
            targets.forEach { appControlService.forceStopApp(it.serial, pkg) }
            _state.update { it.copy(isRunningAction = false) }
            invalidatePackageIndexCache()
            notifications.show("已向 ${targets.size} 台设备发送强行停止 $pkg")
        }
    }

    fun launchOnSelected(packageName: String = _state.value.targetPackageInput, devices: List<AdbDevice>? = null) {
        val targets = targetsOrWarn(devices) ?: return
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return notifications.show("请输入应用包名", isError = true)

        scope.launch {
            _state.update { it.copy(isRunningAction = true) }
            var ok = 0
            var lastErr = ""
            for (dev in targets) {
                appControlService.launchApp(dev.serial, pkg)
                    .onSuccess { ok++ }
                    .onFailure { lastErr = it.message.orEmpty() }
            }
            _state.update { it.copy(isRunningAction = false) }
            invalidatePackageIndexCache()
            notifications.show(
                if (ok == targets.size) "已在 $ok 台设备上启动 $pkg" else "启动结果：成功 $ok/${targets.size} 台 ($lastErr)",
                isError = ok == 0
            )
        }
    }

    fun openAppDetailsOnSelected(packageName: String = _state.value.targetPackageInput, devices: List<AdbDevice>? = null) {
        val targets = targetsOrWarn(devices) ?: return
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return notifications.show("请输入应用包名", isError = true)
        scope.launch {
            targets.forEach { appControlService.openAppDetailsSettings(it.serial, pkg) }
            notifications.show("已在手机端打开 $pkg 系统应用详情页")
        }
    }

    fun captureScreenshotForDevices(targets: List<AdbDevice> = targetsOrWarn().orEmpty()) {
        val online = targets.filter { it.isOnline }
        if (online.isEmpty()) {
            notifications.show("目标设备不在线，无法截图", isError = true)
            return
        }
        scope.launch {
            _state.update { it.copy(isRunningAction = true) }
            val desktop = File(System.getProperty("user.home"), "Desktop")
            val saveDir = File(if (desktop.isDirectory) desktop else File(System.getProperty("user.home")), "AndroidKit-Screenshots")
            saveDir.mkdirs()

            val ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
            var savedFile: File? = null
            var ok = 0
            for (dev in online) {
                val safeName = dev.displayName.replace(Regex("""[^\w\u4e00-\u9fa5\-]+"""), "_")
                val out = File(saveDir, "${safeName}_$ts.png")
                appControlService.captureScreenshot(dev.serial, out).onSuccess { savedFile = it; ok++ }
            }
            _state.update { it.copy(isRunningAction = false) }
            val finalSaved = savedFile
            if (ok > 0 && finalSaved != null) {
                notifications.show("已截图保存至: ${finalSaved.parentFile.absolutePath}")
                runCatching { if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(finalSaved.parentFile) }
            } else {
                notifications.show("设备截图失败，请查看底部日志", isError = true)
            }
        }
    }

    fun rebootDevices(targets: List<AdbDevice> = targetsOrWarn().orEmpty(), mode: String = "") {
        val online = targets.filter { it.isOnline }
        if (online.isEmpty()) return
        scope.launch {
            online.forEach { appControlService.rebootDevice(it.serial, mode) }
            notifications.show("已向 ${online.size} 台设备发送重启指令")
            delay(1_500L)
            onRequestDeviceRefresh()
        }
    }
}
