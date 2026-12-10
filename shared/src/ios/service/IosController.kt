package com.yszln.android.androidkit.ios.service

import com.yszln.android.androidkit.core.service.ConfigRepository
import com.yszln.android.androidkit.core.service.NotificationCenter
import com.yszln.android.androidkit.ios.model.IosApp
import com.yszln.android.androidkit.ios.model.IosDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class IosUiState(
    val env: IosEnvStatus = IosEnvStatus(),
    val showEnvDialog: Boolean = false,
    val isInstallingEnv: Boolean = false,
    val envProgress: String = "",
    val devices: List<IosDevice> = emptyList(),
    val activeUdid: String? = null,
    /** 右侧工作台当前是否展示 iOS 设备（与 Android 设备二选一）。 */
    val focused: Boolean = false,
    val isRefreshing: Boolean = false,
    val apps: List<IosApp> = emptyList(),
    val isLoadingApps: Boolean = false,
    /** 正在执行的耗时操作描述（安装、截图等），为空表示空闲。 */
    val busyAction: String? = null
) {
    val activeDevice: IosDevice? get() = devices.firstOrNull { it.udid == activeUdid }
    val showWorkspace: Boolean get() = focused && activeDevice != null
}

class IosController(
    private val scope: CoroutineScope,
    private val locator: IosToolLocator,
    private val deviceService: IosDeviceService,
    private val envService: IosEnvironmentService,
    private val configRepository: ConfigRepository,
    private val notifications: NotificationCenter,
    private val androidHasOnlineDevice: () -> Boolean = { false },
    private val screenshotDir: () -> File = {
        val desktop = File(System.getProperty("user.home"), "Desktop")
        File(if (desktop.isDirectory) desktop else File(System.getProperty("user.home")), "AndroidKit-Screenshots")
    },
    private val openFolder: (File) -> Unit = {},
    private val onActiveDeviceChanged: (String?) -> Unit = {},
    private val retryFailedAfterMs: Long = 15_000L,
    private val pollIntervalMs: Long = 4_000L
) {
    private val _state = MutableStateFlow(IosUiState())
    val state: StateFlow<IosUiState> = _state.asStateFlow()

    private var pollJob: Job? = null

    /** 设备详情缓存：成功的详情一直复用直到设备拔出；失败结果短时间内不重复拉起（避免反复弹出「信任」提示）。 */
    private val detailCache = HashMap<String, IosDevice>()
    private val failedAt = HashMap<String, Long>()

    // ---- 环境 ----

    fun checkEnvironment() {
        scope.launch {
            val env = envService.status()
            _state.update { it.copy(env = env) }
            if (env.allReady) refreshDevices(manual = false)
        }
    }

    fun openEnvDialog() {
        _state.update { it.copy(showEnvDialog = true) }
        checkEnvironment()
    }

    fun closeEnvDialog() {
        if (_state.value.isInstallingEnv) return
        _state.update { it.copy(showEnvDialog = false) }
    }

    fun installTools() {
        if (_state.value.isInstallingEnv) return
        scope.launch {
            _state.update { it.copy(isInstallingEnv = true, envProgress = "准备中...") }
            val result = envService.installTools { line -> _state.update { it.copy(envProgress = line) } }
            val env = envService.status()
            _state.update { it.copy(isInstallingEnv = false, envProgress = "", env = env) }
            result
                .onSuccess {
                    notifications.show("iOS 命令行环境已就绪")
                    if (env.allReady) refreshDevices(manual = true)
                }
                .onFailure { notifications.show(it.message ?: "iOS 环境安装失败", isError = true) }
        }
    }

    // ---- 设备 ----

    fun startAutoRefreshLoop(shouldSkip: () -> Boolean = { false }) {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                delay(pollIntervalMs)
                val s = _state.value
                if (configRepository.config.value.autoRefreshDevices && locator.isReady() && !s.isRefreshing && !shouldSkip()) {
                    // 驱动没跑时不拉起 Python，避免空转
                    if (envService.isDriverReachable()) refreshDevices(manual = false)
                }
            }
        }
    }

    fun refreshDevices(manual: Boolean = true) {
        scope.launch { refreshDevicesNow(manual) }
    }

    internal suspend fun refreshDevicesNow(manual: Boolean) {
        if (!locator.isReady()) return
        if (_state.value.isRefreshing) return
        _state.update { it.copy(isRefreshing = true) }

        val listed = deviceService.listDevices(logCommand = manual).getOrElse { e ->
            _state.update { it.copy(isRefreshing = false) }
            if (manual) notifications.show(e.message ?: "刷新 iOS 设备失败", isError = true)
            return
        }

        val udids = listed.map { it.first }
        val connections = listed.toMap()
        detailCache.keys.retainAll(udids.toSet())
        failedAt.keys.retainAll(udids.toSet())
        val now = System.currentTimeMillis()

        val devices = coroutineScope {
            udids.map { udid ->
                async {
                    val cached = detailCache[udid]
                    val lastFail = failedAt[udid]
                    when {
                        !manual && cached != null && cached.isOnline -> cached
                        !manual && cached != null && lastFail != null && now - lastFail < retryFailedAfterMs -> cached
                        else -> deviceService.readDevice(udid).also { fresh ->
                            detailCache[udid] = fresh
                            if (fresh.isOnline) failedAt.remove(udid) else failedAt[udid] = System.currentTimeMillis()
                        }
                    }
                }
            }.awaitAll().map { it.copy(connection = connections[it.udid] ?: it.connection) }
        }

        var changedActive = false
        var newActive: String? = null
        _state.update { prev ->
            val online = devices.filter { it.isOnline }.map { it.udid }
            val keep = prev.activeUdid?.takeIf { it in online }
            val next = keep ?: online.firstOrNull()
            changedActive = next != prev.activeUdid
            newActive = next
            // 没有任何在线 Android 设备时，自动把工作台切到 iOS
            val autoFocus = next != null && !prev.focused && prev.activeUdid == null && !androidHasOnlineDevice()
            prev.copy(
                devices = devices,
                activeUdid = next,
                focused = if (next == null) false else prev.focused || autoFocus,
                isRefreshing = false,
                apps = if (changedActive) emptyList() else prev.apps
            )
        }
        if (changedActive) {
            onActiveDeviceChanged(newActive)
            if (newActive != null) loadApps()
        }
    }

    fun focusDevice(udid: String) {
        val dev = _state.value.devices.firstOrNull { it.udid == udid } ?: return
        if (!dev.isOnline) {
            notifications.show("设备 ${dev.displayName} 未就绪：${dev.state.label}", isError = true)
            return
        }
        val changed = _state.value.activeUdid != udid
        _state.update { it.copy(activeUdid = udid, focused = true, apps = if (changed) emptyList() else it.apps) }
        if (changed) onActiveDeviceChanged(udid)
        if (changed || _state.value.apps.isEmpty()) loadApps()
    }

    /** 用户切回 Android 设备时调用。 */
    fun blur() {
        if (_state.value.focused) _state.update { it.copy(focused = false) }
    }

    // ---- 应用与控制 ----

    fun loadApps() {
        val udid = _state.value.activeUdid ?: return
        scope.launch {
            _state.update { it.copy(isLoadingApps = true) }
            deviceService.listApps(udid)
                .onSuccess { apps -> _state.update { if (it.activeUdid == udid) it.copy(apps = apps, isLoadingApps = false) else it } }
                .onFailure { e ->
                    _state.update { it.copy(isLoadingApps = false) }
                    notifications.show(e.message ?: "读取应用列表失败", isError = true)
                }
        }
    }

    fun installIpa(file: File) = installIpaTo(null, file)

    /** 安装 IPA 到指定设备；[udid] 为空时安装到当前选中的设备。 */
    fun installIpaTo(udid: String?, file: File) {
        val dev = requireOnline(udid) ?: return
        runBusy("正在安装 ${file.name}") {
            deviceService.installIpa(dev.udid, file)
                .onSuccess {
                    notifications.show("已安装 ${file.name} 到 ${dev.displayName}")
                    if (_state.value.activeUdid == dev.udid) loadApps()
                }
                .onFailure { notifications.show(it.message ?: "安装失败", isError = true) }
        }
    }

    fun uninstall(app: IosApp) {
        val dev = requireActiveOnline() ?: return
        runBusy("正在卸载 ${app.name}") {
            deviceService.uninstall(dev.udid, app.bundleId)
                .onSuccess {
                    notifications.show("已卸载 ${app.name}")
                    loadApps()
                }
                .onFailure { notifications.show(it.message ?: "卸载失败", isError = true) }
        }
    }

    fun launch(app: IosApp) {
        val dev = requireActiveOnline() ?: return
        runBusy("正在启动 ${app.name}") {
            deviceService.launchApp(dev, app.bundleId)
                .onSuccess { notifications.show("已启动 ${app.name}") }
                .onFailure { notifications.show(it.message ?: "启动失败", isError = true) }
        }
    }

    fun killApp(app: IosApp) {
        val dev = requireActiveOnline() ?: return
        runBusy("正在强制停止 ${app.name}") {
            deviceService.killApp(dev, app.bundleId)
                .onSuccess { notifications.show("已强制停止 ${app.name}") }
                .onFailure { notifications.show(it.message ?: "强制停止失败", isError = true) }
        }
    }

    fun screenshot() = screenshotOf(null)

    fun screenshotOf(udid: String?) {
        val dev = requireOnline(udid) ?: return
        runBusy("正在截图") {
            val dir = screenshotDir()
            val ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
            val safeName = dev.displayName.replace(Regex("""[^\w\u4e00-\u9fa5\-]+"""), "_")
            deviceService.screenshot(dev, File(dir, "${safeName}_$ts.png"))
                .onSuccess {
                    notifications.show("已截图保存到: ${dir.absolutePath}")
                    openFolder(dir)
                }
                .onFailure { notifications.show(it.message ?: "截图失败", isError = true) }
        }
    }

    fun restart() = restartOf(null)

    fun restartOf(udid: String?) {
        val dev = requireOnline(udid) ?: return
        runBusy("正在重启设备") {
            deviceService.restart(dev.udid)
                .onSuccess { notifications.show("已向 ${dev.displayName} 发送重启指令") }
                .onFailure { notifications.show(it.message ?: "重启失败", isError = true) }
        }
    }

    fun shutdown() = shutdownOf(null)

    fun shutdownOf(udid: String?) {
        val dev = requireOnline(udid) ?: return
        runBusy("正在关机") {
            deviceService.shutdown(dev.udid)
                .onSuccess { notifications.show("已向 ${dev.displayName} 发送关机指令") }
                .onFailure { notifications.show(it.message ?: "关机失败", isError = true) }
        }
    }

    private fun requireActiveOnline(): IosDevice? = requireOnline(null)

    /** 取指定设备（为空则取当前选中设备），要求在线且没有其他耗时操作。 */
    private fun requireOnline(udid: String?): IosDevice? {
        val s = _state.value
        if (s.busyAction != null) {
            notifications.show("当前正在${s.busyAction}，请稍候", isError = true)
            return null
        }
        val target = if (udid == null) s.activeDevice else s.devices.firstOrNull { it.udid == udid }
        val dev = target?.takeIf { it.isOnline }
        if (dev == null) {
            notifications.show(if (udid == null) "请先连接并选择一台 iOS 设备" else "该 iOS 设备未就绪", isError = true)
        }
        return dev
    }

    private fun runBusy(label: String, block: suspend () -> Unit) {
        _state.update { it.copy(busyAction = label) }
        scope.launch {
            try {
                block()
            } finally {
                _state.update { it.copy(busyAction = null) }
            }
        }
    }

    fun dispose() {
        pollJob?.cancel()
    }
}
