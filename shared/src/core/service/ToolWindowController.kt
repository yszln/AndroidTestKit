package com.yszln.android.androidkit.core.service

import com.yszln.android.androidkit.console.service.LogBus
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

sealed interface ToolWindowSession {
    val key: DeviceToolWindowKey
    val initialDevice: AdbDevice
    val notifications: NotificationCenter
    val focusRequestToken: Long
    val openSequence: Int

    val deviceSerial: String get() = key.deviceSerial
    val toolType: DeviceToolType get() = key.toolType
}

data class MirrorWindowSession(
    override val key: DeviceToolWindowKey,
    override val initialDevice: AdbDevice,
    override val notifications: NotificationCenter,
    val service: DeviceMirrorService,
    val controller: DeviceMirrorController,
    internal val sessionScope: CoroutineScope,
    override val focusRequestToken: Long = 0L,
    override val openSequence: Int = 0
) : ToolWindowSession

data class LogcatWindowSession(
    override val key: DeviceToolWindowKey,
    override val initialDevice: AdbDevice,
    override val notifications: NotificationCenter,
    val service: LogcatService,
    val controller: LogcatController,
    internal val sessionScope: CoroutineScope,
    override val focusRequestToken: Long = 0L,
    override val openSequence: Int = 0
) : ToolWindowSession

data class FileExplorerWindowSession(
    override val key: DeviceToolWindowKey,
    override val initialDevice: AdbDevice,
    override val notifications: NotificationCenter,
    val controller: FileExplorerController,
    internal val sessionScope: CoroutineScope,
    override val focusRequestToken: Long = 0L,
    override val openSequence: Int = 0
) : ToolWindowSession

data class AdbWindowSession internal constructor(
    override val key: DeviceToolWindowKey,
    override val initialDevice: AdbDevice,
    override val notifications: NotificationCenter,
    internal val toolbox: ToolboxController,
    internal val commands: DeviceCommandController,
    internal val sessionScope: CoroutineScope,
    override val focusRequestToken: Long = 0L,
    override val openSequence: Int = 0
) : ToolWindowSession

data class AppDebugWindowSession(
    override val key: DeviceToolWindowKey,
    override val initialDevice: AdbDevice,
    override val notifications: NotificationCenter,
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
    private val onRequestDeviceRefresh: () -> Unit = {}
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
     * Opens a standalone window for `(device.serial, toolType)` if not already open.
     * If already open for the same device and tool type, does NOT open a duplicate window;
     * instead increments `focusRequestToken` so the UI brings the existing window to front.
     *
     * @return true if a new window was created, false if an existing window was focused or blocked.
     */
    fun openOrFocus(device: AdbDevice, toolType: DeviceToolType): Boolean {
        val targetKey = DeviceToolWindowKey(device.serial, toolType)
        val existing = _sessions.value.firstOrNull { it.key == targetKey }
        if (existing != null) {
            _sessions.update { list ->
                list.map { session ->
                    if (session.key != targetKey) session
                    else when (session) {
                        is MirrorWindowSession -> session.copy(
                            initialDevice = if (device.isOnline) device else session.initialDevice,
                            focusRequestToken = session.focusRequestToken + 1L
                        )
                        is LogcatWindowSession -> session.copy(
                            initialDevice = if (device.isOnline) device else session.initialDevice,
                            focusRequestToken = session.focusRequestToken + 1L
                        )
                        is FileExplorerWindowSession -> session.copy(
                            initialDevice = if (device.isOnline) device else session.initialDevice,
                            focusRequestToken = session.focusRequestToken + 1L
                        )
                        is AdbWindowSession -> session.copy(
                            initialDevice = if (device.isOnline) device else session.initialDevice,
                            focusRequestToken = session.focusRequestToken + 1L
                        )
                        is AppDebugWindowSession -> session.copy(
                            initialDevice = if (device.isOnline) device else session.initialDevice,
                            focusRequestToken = session.focusRequestToken + 1L
                        )
                    }
                }
            }
            return false
        }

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
        }
    }
}
