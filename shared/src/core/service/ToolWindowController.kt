package com.yszln.android.androidkit.core.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.model.DevicePlatform
import com.yszln.android.androidkit.core.model.DeviceToolType
import com.yszln.android.androidkit.core.model.DeviceToolWindowKey
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.device.service.AdbDeviceService
import com.yszln.android.androidkit.device.service.DeviceCommandController
import com.yszln.android.androidkit.device.service.DeviceCommandService
import com.yszln.android.androidkit.environment.service.SdkToolLocator
import com.yszln.android.androidkit.filemanager.service.DeviceFileService
import com.yszln.android.androidkit.filemanager.service.FileExplorerController
import com.yszln.android.androidkit.installer.service.ApkBatchInstaller
import com.yszln.android.androidkit.ios.model.IosDevice
import com.yszln.android.androidkit.ios.model.IosFileDomain
import com.yszln.android.androidkit.ios.service.IosDeviceService
import com.yszln.android.androidkit.ios.service.IosFileController
import com.yszln.android.androidkit.ios.service.IosSyslogController
import com.yszln.android.androidkit.logcat.service.LogcatController
import com.yszln.android.androidkit.logcat.service.LogcatService
import com.yszln.android.androidkit.mirror.service.DeviceMirrorController
import com.yszln.android.androidkit.mirror.service.DeviceMirrorService
import com.yszln.android.androidkit.toolbox.service.AppControlService
import com.yszln.android.androidkit.toolbox.service.ToolboxController
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicInteger

/**
 * 独立子窗口会话。窗口按 `(设备标识, 功能)` 唯一：Android 用 serial，iOS 用 UDID。
 * 各平台的设备类型不同，因此 [initialDevice] 由具体会话类型持有。
 */
sealed interface ToolWindowSession {
    val key: DeviceToolWindowKey
    val notifications: NotificationCenter
    val focusRequestToken: Long
    val openSequence: Int

    val deviceSerial: String get() = key.deviceSerial
    val toolType: DeviceToolType get() = key.toolType
}

data class MirrorWindowSession(
    override val key: DeviceToolWindowKey,
    val initialDevice: AdbDevice,
    override val notifications: NotificationCenter,
    val service: DeviceMirrorService,
    val controller: DeviceMirrorController,
    internal val sessionScope: CoroutineScope,
    override val focusRequestToken: Long = 0L,
    override val openSequence: Int = 0
) : ToolWindowSession

data class LogcatWindowSession(
    override val key: DeviceToolWindowKey,
    val initialDevice: AdbDevice,
    override val notifications: NotificationCenter,
    val service: LogcatService,
    val controller: LogcatController,
    internal val sessionScope: CoroutineScope,
    override val focusRequestToken: Long = 0L,
    override val openSequence: Int = 0
) : ToolWindowSession

data class FileExplorerWindowSession(
    override val key: DeviceToolWindowKey,
    val initialDevice: AdbDevice,
    override val notifications: NotificationCenter,
    val controller: FileExplorerController,
    internal val sessionScope: CoroutineScope,
    override val focusRequestToken: Long = 0L,
    override val openSequence: Int = 0
) : ToolWindowSession

data class AdbWindowSession internal constructor(
    override val key: DeviceToolWindowKey,
    val initialDevice: AdbDevice,
    override val notifications: NotificationCenter,
    internal val toolbox: ToolboxController,
    internal val commands: DeviceCommandController,
    internal val sessionScope: CoroutineScope,
    override val focusRequestToken: Long = 0L,
    override val openSequence: Int = 0
) : ToolWindowSession

data class AppDebugWindowSession(
    override val key: DeviceToolWindowKey,
    val initialDevice: AdbDevice,
    override val notifications: NotificationCenter,
    override val focusRequestToken: Long = 0L,
    override val openSequence: Int = 0
) : ToolWindowSession

/** iOS 系统日志窗口（`syslog live`）。 */
data class IosLogWindowSession(
    override val key: DeviceToolWindowKey,
    val initialDevice: IosDevice,
    override val notifications: NotificationCenter,
    val syslog: IosSyslogController,
    internal val sessionScope: CoroutineScope,
    override val focusRequestToken: Long = 0L,
    override val openSequence: Int = 0
) : ToolWindowSession

/** iOS 文件管理窗口（相册、崩溃日志、应用沙盒）。 */
data class IosFilesWindowSession(
    override val key: DeviceToolWindowKey,
    val initialDevice: IosDevice,
    override val notifications: NotificationCenter,
    val service: IosDeviceService,
    val files: IosFileController,
    internal val sessionScope: CoroutineScope,
    override val focusRequestToken: Long = 0L,
    override val openSequence: Int = 0
) : ToolWindowSession

class ToolWindowController(
    private val toolLocator: SdkToolLocator,
    private val processExecutor: ProcessExecutor,
    private val fileService: DeviceFileService,
    private val logBus: LogBus,
    private val mainNotifications: NotificationCenter,
    private val appControlService: AppControlService = AppControlService(
        AdbDeviceService(toolLocator, processExecutor, logBus),
        processExecutor,
        logBus
    ),
    private val apkBatchInstaller: ApkBatchInstaller = ApkBatchInstaller(appControlService, processExecutor, logBus),
    private val packageIndexService: PackageIndexService = PackageIndexService(toolLocator, processExecutor),
    private val liveDeviceProvider: (String) -> AdbDevice? = { null },
    private val suggestedPackageProvider: () -> String = { "" },
    private val sessionDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val autoStartOnOpen: Boolean = true,
    private val onAfterPackageMutation: () -> Unit = {},
    private val onRequestDeviceRefresh: () -> Unit = {},
    /** iOS 窗口依赖的服务；为 null 时 iOS 窗口不可用。 */
    private val iosService: IosDeviceService? = null,
    private val liveIosDeviceProvider: (String) -> IosDevice? = { null }
) {
    private val deviceCommandService = DeviceCommandService(
        AdbDeviceService(toolLocator, processExecutor, logBus)::requireAdb,
        processExecutor,
        logBus
    )
    private val sequenceCounter = AtomicInteger(0)
    private val _sessions = MutableStateFlow<List<ToolWindowSession>>(emptyList())
    val sessions: StateFlow<List<ToolWindowSession>> = _sessions.asStateFlow()

    /**
     * 打开 Android 设备的独立窗口。同一 `(serial, toolType)` 已存在时不重复创建，
     * 而是递增 `focusRequestToken`，由界面把已有窗口恢复并置顶。
     *
     * @return true 表示新建了窗口，false 表示聚焦了已有窗口或被拦截。
     */
    fun openOrFocus(device: AdbDevice, toolType: DeviceToolType): Boolean {
        val targetKey = DeviceToolWindowKey(device.serial, toolType)
        if (refocusExisting(targetKey, android = device)) return false

        if (!device.isOnline) {
            mainNotifications.show("设备 ${device.displayName} 当前未就绪 (${device.state.label})", isError = true)
            return false
        }

        val windowNotifications = NotificationCenter()
        val seq = sequenceCounter.getAndIncrement()

        val newSession: ToolWindowSession = when (toolType) {
            DeviceToolType.MIRROR -> {
                val sessionScope = CoroutineScope(SupervisorJob() + sessionDispatcher)
                val service = DeviceMirrorService(toolLocator, processExecutor, logBus)
                val controller = DeviceMirrorController(
                    scope = sessionScope,
                    mirrorService = service,
                    appControlService = appControlService,
                    apkBatchInstaller = apkBatchInstaller,
                    fileService = fileService,
                    toolLocator = toolLocator,
                    notifications = windowNotifications,
                    deviceProvider = { liveDeviceProvider(device.serial) ?: device }
                )
                if (autoStartOnOpen) {
                    controller.start()
                }
                MirrorWindowSession(
                    key = targetKey,
                    initialDevice = device,
                    notifications = windowNotifications,
                    service = service,
                    controller = controller,
                    sessionScope = sessionScope,
                    openSequence = seq
                )
            }

            DeviceToolType.LOGCAT -> {
                val sessionScope = CoroutineScope(SupervisorJob() + sessionDispatcher)
                val service = LogcatService(toolLocator, processExecutor, logBus)
                val controller = LogcatController(
                    scope = sessionScope,
                    logcatService = service,
                    notifications = windowNotifications,
                    packageIndexService = packageIndexService
                ) { device.serial }
                if (autoStartOnOpen) {
                    controller.startForActiveDevice()
                }
                LogcatWindowSession(
                    key = targetKey,
                    initialDevice = device,
                    notifications = windowNotifications,
                    service = service,
                    controller = controller,
                    sessionScope = sessionScope,
                    openSequence = seq
                )
            }

            DeviceToolType.FILES -> {
                val sessionScope = CoroutineScope(SupervisorJob() + sessionDispatcher)
                val controller = FileExplorerController(
                    scope = sessionScope,
                    fileService = fileService,
                    notifications = windowNotifications,
                    packageIndexService = packageIndexService
                ) { device.serial }
                val suggestedPkg = suggestedPackageProvider().trim()
                if (suggestedPkg.isNotEmpty()) {
                    controller.suggestSandboxPackageIfEmpty(suggestedPkg)
                }
                if (autoStartOnOpen) {
                    controller.refreshDirectory()
                    controller.refreshPackageIndex()
                }
                FileExplorerWindowSession(
                    key = targetKey,
                    initialDevice = device,
                    notifications = windowNotifications,
                    controller = controller,
                    sessionScope = sessionScope,
                    openSequence = seq
                )
            }

            DeviceToolType.ADB -> {
                val sessionScope = CoroutineScope(SupervisorJob() + sessionDispatcher)
                val toolbox = ToolboxController(
                    scope = sessionScope,
                    appControlService = appControlService,
                    notifications = windowNotifications,
                    selectedDevicesProvider = {
                        listOfNotNull(liveDeviceProvider(device.serial)?.takeIf { it.isOnline })
                    },
                    packageIndexService = packageIndexService,
                    onAfterPackageMutation = onAfterPackageMutation,
                    onRequestDeviceRefresh = onRequestDeviceRefresh
                )
                toolbox.updateTargetPackage(suggestedPackageProvider())
                AdbWindowSession(
                    key = targetKey,
                    initialDevice = device,
                    notifications = windowNotifications,
                    toolbox = toolbox,
                    commands = DeviceCommandController(sessionScope, deviceCommandService),
                    sessionScope = sessionScope,
                    openSequence = seq
                )
            }

            DeviceToolType.APP_DEBUG -> AppDebugWindowSession(
                key = targetKey,
                initialDevice = device,
                notifications = windowNotifications,
                openSequence = seq
            )
        }

        _sessions.update { it + newSession }
        return true
    }

    /**
     * 打开 iOS 设备的独立窗口。仅支持平台声明支持 iOS 的功能；其余功能直接提示不可用。
     */
    fun openOrFocusIos(device: IosDevice, toolType: DeviceToolType): Boolean {
        if (!toolType.supports(DevicePlatform.IOS)) {
            mainNotifications.show("「${toolType.titleFor(DevicePlatform.IOS)}」不支持 iOS 设备", isError = true)
            return false
        }
        val targetKey = DeviceToolWindowKey(device.udid, toolType)
        if (refocusExisting(targetKey, ios = device)) return false

        if (!device.isOnline) {
            mainNotifications.show("设备 ${device.displayName} 当前未就绪：${device.state.label}", isError = true)
            return false
        }
        val service = iosService ?: run {
            mainNotifications.show("iOS 工具尚未初始化", isError = true)
            return false
        }

        val udid = device.udid
        val windowNotifications = NotificationCenter()
        val sessionScope = CoroutineScope(SupervisorJob() + sessionDispatcher)
        val seq = sequenceCounter.getAndIncrement()

        val newSession: ToolWindowSession = when (toolType) {
            DeviceToolType.LOGCAT -> {
                val syslog = IosSyslogController(sessionScope, service, windowNotifications)
                if (autoStartOnOpen) syslog.start(udid)
                IosLogWindowSession(
                    key = targetKey,
                    initialDevice = device,
                    notifications = windowNotifications,
                    syslog = syslog,
                    sessionScope = sessionScope,
                    openSequence = seq
                )
            }

            DeviceToolType.FILES -> {
                val files = IosFileController(sessionScope, service, windowNotifications) {
                    liveIosDeviceProvider(udid)?.takeIf { it.isOnline }?.udid
                }
                if (autoStartOnOpen) files.setDomain(IosFileDomain.MEDIA)
                IosFilesWindowSession(
                    key = targetKey,
                    initialDevice = device,
                    notifications = windowNotifications,
                    service = service,
                    files = files,
                    sessionScope = sessionScope,
                    openSequence = seq
                )
            }

            else -> {
                sessionScope.cancel()
                return false
            }
        }

        _sessions.update { it + newSession }
        return true
    }

    /** 已存在同 key 窗口时递增聚焦令牌并刷新设备快照。返回 true 表示已处理。 */
    private fun refocusExisting(key: DeviceToolWindowKey, android: AdbDevice? = null, ios: IosDevice? = null): Boolean {
        if (_sessions.value.none { it.key == key }) return false
        _sessions.update { list ->
            list.map { session -> if (session.key == key) session.refocused(android, ios) else session }
        }
        return true
    }

    private fun ToolWindowSession.refocused(android: AdbDevice?, ios: IosDevice?): ToolWindowSession {
        val onlineAndroid = android?.takeIf { it.isOnline }
        val onlineIos = ios?.takeIf { it.isOnline }
        return when (this) {
            is MirrorWindowSession -> copy(
                initialDevice = onlineAndroid ?: initialDevice,
                focusRequestToken = focusRequestToken + 1L
            )
            is LogcatWindowSession -> copy(
                initialDevice = onlineAndroid ?: initialDevice,
                focusRequestToken = focusRequestToken + 1L
            )
            is FileExplorerWindowSession -> copy(
                initialDevice = onlineAndroid ?: initialDevice,
                focusRequestToken = focusRequestToken + 1L
            )
            is AdbWindowSession -> copy(
                initialDevice = onlineAndroid ?: initialDevice,
                focusRequestToken = focusRequestToken + 1L
            )
            is AppDebugWindowSession -> copy(
                initialDevice = onlineAndroid ?: initialDevice,
                focusRequestToken = focusRequestToken + 1L
            )
            is IosLogWindowSession -> copy(
                initialDevice = onlineIos ?: initialDevice,
                focusRequestToken = focusRequestToken + 1L
            )
            is IosFilesWindowSession -> copy(
                initialDevice = onlineIos ?: initialDevice,
                focusRequestToken = focusRequestToken + 1L
            )
        }
    }

    fun isOpen(deviceSerial: String, toolType: DeviceToolType): Boolean {
        val targetKey = DeviceToolWindowKey(deviceSerial, toolType)
        return _sessions.value.any { it.key == targetKey }
    }

    fun close(key: DeviceToolWindowKey) {
        var removed: ToolWindowSession? = null
        _sessions.update { list ->
            removed = list.firstOrNull { it.key == key }
            list.filterNot { it.key == key }
        }
        removed?.let(::disposeSession)
    }

    fun closeAll() {
        val all = _sessions.value
        _sessions.value = emptyList()
        all.forEach(::disposeSession)
    }

    fun suggestSandboxPackageForOpenWindows(packageName: String) {
        if (packageName.isBlank()) return
        _sessions.value.filterIsInstance<FileExplorerWindowSession>().forEach { session ->
            session.controller.suggestSandboxPackageIfEmpty(packageName)
        }
    }

    fun refreshFileWindowIfOpen(deviceSerial: String) {
        _sessions.value
            .filterIsInstance<FileExplorerWindowSession>()
            .firstOrNull { it.deviceSerial == deviceSerial }
            ?.controller
            ?.refreshDirectory()
    }

    private fun disposeSession(session: ToolWindowSession) {
        when (session) {
            is MirrorWindowSession -> {
                session.controller.dispose()
                session.sessionScope.cancel()
            }
            is LogcatWindowSession -> {
                session.controller.dispose()
                session.service.dispose()
                session.sessionScope.cancel()
            }
            is FileExplorerWindowSession -> {
                session.sessionScope.cancel()
            }
            is AdbWindowSession -> session.sessionScope.cancel()
            is AppDebugWindowSession -> Unit
            is IosLogWindowSession -> {
                session.syslog.dispose()
                session.sessionScope.cancel()
            }
            is IosFilesWindowSession -> session.sessionScope.cancel()
        }
    }
}
