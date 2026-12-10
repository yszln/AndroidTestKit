package com.yszln.android.androidkit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.model.DeviceToolType
import com.yszln.android.androidkit.core.model.DeviceToolWindowKey
import com.yszln.android.androidkit.core.service.ConfigRepository
import com.yszln.android.androidkit.core.service.JvmProcessExecutor
import com.yszln.android.androidkit.core.service.NotificationCenter
import com.yszln.android.androidkit.core.service.PackageIndexService
import com.yszln.android.androidkit.core.service.ToolWindowController
import com.yszln.android.androidkit.core.ui.DesktopDialogs
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.device.service.AdbDeviceService
import com.yszln.android.androidkit.device.service.DeviceController
import com.yszln.android.androidkit.debug.service.AppDebugService
import com.yszln.android.androidkit.emulator.model.AvdItem
import com.yszln.android.androidkit.emulator.service.AvdLifecycleService
import com.yszln.android.androidkit.emulator.service.EmulatorController
import com.yszln.android.androidkit.emulator.service.SystemImageScanner
import com.yszln.android.androidkit.environment.service.AdbEnvironmentService
import com.yszln.android.androidkit.environment.service.BundletoolDownloader
import com.yszln.android.androidkit.environment.service.CmdlineToolsInstaller
import com.yszln.android.androidkit.environment.service.EnvironmentController
import com.yszln.android.androidkit.environment.service.SdkManagerProcess
import com.yszln.android.androidkit.environment.service.SdkManagerService
import com.yszln.android.androidkit.environment.service.SdkToolLocator
import com.yszln.android.androidkit.filemanager.service.DeviceFileService
import com.yszln.android.androidkit.installer.model.PackageType
import com.yszln.android.androidkit.installer.service.AabBatchInstaller
import com.yszln.android.androidkit.installer.service.ApkBatchInstaller
import com.yszln.android.androidkit.installer.service.InstallerController
import com.yszln.android.androidkit.installer.service.PackageParserService
import com.yszln.android.androidkit.ios.model.IosDevice
import com.yszln.android.androidkit.ios.model.IosDeviceAction
import com.yszln.android.androidkit.ios.service.IosController
import com.yszln.android.androidkit.ios.service.IosDeviceService
import com.yszln.android.androidkit.ios.service.IosDriverChecker
import com.yszln.android.androidkit.ios.service.IosEnvironmentService
import com.yszln.android.androidkit.ios.service.IosFileController
import com.yszln.android.androidkit.ios.service.IosMirrorController
import com.yszln.android.androidkit.ios.service.IosToolsController
import com.yszln.android.androidkit.ios.service.IosUiState
import com.yszln.android.androidkit.ios.service.JvmIosProcessLauncher
import com.yszln.android.androidkit.ios.service.IosSyslogController
import com.yszln.android.androidkit.ios.service.IosToolLocator
import com.yszln.android.androidkit.keystore.service.KeystoreController
import com.yszln.android.androidkit.keystore.service.KeystoreDropHelper
import com.yszln.android.androidkit.keystore.service.KeystoreService
import com.yszln.android.androidkit.mirror.model.MirrorQualityPreset
import com.yszln.android.androidkit.mirror.service.DeviceMirrorController
import com.yszln.android.androidkit.mirror.service.DeviceMirrorService
import com.yszln.android.androidkit.toolbox.service.AppControlService
import com.yszln.android.androidkit.toolbox.service.ScreenRecordController
import com.yszln.android.androidkit.toolbox.service.ScreenRecordService
import com.yszln.android.androidkit.toolbox.service.ToolboxController
import com.yszln.android.androidkit.update.service.UpdateController
import com.yszln.android.androidkit.wireless.service.AdbWirelessService
import com.yszln.android.androidkit.wireless.service.WirelessController
import com.yszln.android.androidkit.wireless.service.WirelessQrPairingService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.awt.Desktop
import java.io.File

class AppCoordinator : ViewModel() {
    internal val updates = UpdateController(
        viewModelScope,
        com.yszln.android.androidkit.update.service.GitHubUpdateService(
            prefixes = {
                com.yszln.android.androidkit.environment.model.GithubMirror
                    .candidates(configRepository.config.value.githubMirror).map { it.prefix }
            }
        )
    )
    val logBus = LogBus()
    val notifications = NotificationCenter()
    val configRepository = ConfigRepository()
    private val processExecutor = JvmProcessExecutor()

    private val toolLocator = SdkToolLocator(configRepository, processExecutor)
    private val adbEnvService = AdbEnvironmentService(toolLocator, processExecutor, logBus)
    private val sdkManagerService = SdkManagerService(SdkManagerProcess(toolLocator, logBus), toolLocator, logBus)
    private val cmdlineToolsInstaller = CmdlineToolsInstaller(configRepository, logBus)
    private val bundletoolDownloader = BundletoolDownloader(configRepository, logBus)

    private val adbDeviceService = AdbDeviceService(toolLocator, processExecutor, logBus)
    internal val appDebug = AppDebugService(adbDeviceService::requireAdb, processExecutor)
    private val wirelessService = AdbWirelessService(adbDeviceService, processExecutor, configRepository, logBus)
    private val qrPairingService = WirelessQrPairingService(wirelessService, adbDeviceService, logBus)
    private val avdLifecycleService = AvdLifecycleService(toolLocator, processExecutor, logBus)
    private val imageScanner = SystemImageScanner(toolLocator, logBus)
    private val keystoreService = KeystoreService(processExecutor, logBus)
    private val appControlService = AppControlService(adbDeviceService, processExecutor, logBus)
    private val packageIndexService = PackageIndexService(toolLocator, processExecutor)
    private val parserService = PackageParserService(toolLocator, processExecutor, logBus)
    private val apkBatchInstaller = ApkBatchInstaller(
        appControlService = appControlService,
        executor = processExecutor,
        logBus = logBus,
        toolLocator = toolLocator,
        keystoreService = keystoreService,
        configRepository = configRepository
    )
    private val aabBatchInstaller = AabBatchInstaller(
        toolLocator, keystoreService, apkBatchInstaller, appControlService, configRepository, processExecutor, logBus
    )
    private val fileService = DeviceFileService(toolLocator, processExecutor, logBus)

    private val _installerWindowFocus = MutableStateFlow<Long?>(null)
    val installerWindowFocus: StateFlow<Long?> = _installerWindowFocus.asStateFlow()

    private val _darkTheme = MutableStateFlow(false)
    val darkTheme: StateFlow<Boolean> = _darkTheme.asStateFlow()

    val keystore = KeystoreController(keystoreService, configRepository, notifications, viewModelScope)

    val devices: DeviceController
    val installer: InstallerController
    val toolWindows: ToolWindowController
    val emulator: EmulatorController
    val wireless: WirelessController
    val toolbox: ToolboxController
    /** 设备管理页内嵌的真机镜像：跟随当前选中的在线设备自动串流，触控与按键默认不下发，由界面手动开启。 */
    val screenMirror: DeviceMirrorController

    /** ADB 录屏（screenrecord），同一时间只录制一台设备。 */
    val screenRecord = ScreenRecordController(
        scope = viewModelScope,
        service = ScreenRecordService(adbDeviceService::requireAdb, processExecutor, logBus),
        notifications = notifications
    )
    val environment: EnvironmentController

    private val iosLocator = IosToolLocator(File(configRepository.toolsDir, "ios"))
    private val iosDeviceService = IosDeviceService(iosLocator, processExecutor, logBus)

    /** iOS 设备：与 Android 设备并行的一套简化能力（信息、IPA 安装、应用管理、系统日志、截图、重启/关机）。 */
    val ios: IosController
    val iosSyslog = IosSyslogController(viewModelScope, iosDeviceService, notifications)
    private val iosLauncher = JvmIosProcessLauncher()
    private val iosOpenFolder: (File) -> Unit = { dir -> runCatching { if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(dir) } }

    /** iOS 屏幕镜像（截图流 + WebDriverAgent 控制）与录屏，仅在「屏幕」页期间运行。 */
    val iosMirror = IosMirrorController(viewModelScope, iosLauncher, iosLocator, iosDeviceService, notifications, logBus, openFolder = iosOpenFolder)
    val iosFiles = IosFileController(viewModelScope, iosDeviceService, notifications) { ios.state.value.activeDevice?.takeIf { it.isOnline }?.udid }
    val iosTools = IosToolsController(
        scope = viewModelScope,
        service = iosDeviceService,
        launcher = iosLauncher,
        locator = iosLocator,
        notifications = notifications,
        deviceProvider = { ios.state.value.activeDevice },
        onDeviceRenamed = { ios.refreshDevices(manual = true) },
        openFolder = iosOpenFolder
    )
    init {
        devices = DeviceController(
            scope = viewModelScope,
            adbDeviceService = adbDeviceService,
            configRepository = configRepository,
            notifications = notifications,
            onDevicesUpdated = { fetched ->
                emulator.refreshAvdList(fetched)
                installer.refreshInstalledVersions(fetched)
            },
            onActiveDeviceChanged = { _ -> }
        )

        installer = InstallerController(
            scope = viewModelScope,
            parserService = parserService,
            apkBatchInstaller = apkBatchInstaller,
            aabBatchInstaller = aabBatchInstaller,
            adbDeviceService = adbDeviceService,
            toolLocator = toolLocator,
            configRepository = configRepository,
            notifications = notifications,
            logBus = logBus,
            onPackageParsed = { info, shouldConsiderAutoInstall ->
                // 以最新加载的安装包为准更新签名匹配与关联包名
                val matchedKeystore = if (info.requiresCustomSigning || info.packageName.isNotBlank()) {
                    keystore.onPackageLoaded(info.packageName)
                } else {
                    null
                }
                toolbox.suggestTargetPackageIfEmpty(info.packageName)
                toolbox.invalidatePackageIndexCache()
                toolWindows.suggestSandboxPackageForOpenWindows(info.packageName)

                if (shouldConsiderAutoInstall) {
                    val targets = devices.selectedOnlineDevices()
                    val allDevs = devices.state.value.devices
                    when {
                        info.type == PackageType.APK && info.isSigned -> {
                            if (targets.isNotEmpty()) {
                                logBus.info("Install", "检测到 APK (${info.fileName}) 已有签名，自动开始安装至 ${targets.size} 台设备...")
                                installer.installCurrentPackage(
                                    targets = targets,
                                    keystoreProfile = null,
                                    allDevices = allDevs
                                )
                            } else {
                                logBus.info("Install", "已加载已签名 APK (${info.fileName})，勾选左侧在线设备后即可安装")
                            }
                        }

                        info.type == PackageType.APK && !info.isSigned -> {
                            if (matchedKeystore != null) {
                                if (targets.isNotEmpty()) {
                                    logBus.info(
                                        "Install",
                                        "检测到 APK (${info.fileName}) 未签名，已匹配包名 [${info.packageName}] 的保存签名，自动签名并安装..."
                                    )
                                    installer.installCurrentPackage(
                                        targets = targets,
                                        keystoreProfile = matchedKeystore,
                                        allDevices = allDevs,
                                        resolveKeystoreForAab = keystore::resolveAndSaveProfileForInstall
                                    )
                                } else {
                                    logBus.info("Install", "未签名 APK 已匹配签名配置 [${matchedKeystore.displayTitle}]，勾选在线设备后即可安装")
                                }
                            } else {
                                logBus.warn("Install", "检测到 APK (${info.fileName}) 无签名，已打开签名设置弹窗")
                                keystore.openPackageSigningDialog(info.packageName)
                            }
                        }

                        info.type == PackageType.AAB -> {
                            if (matchedKeystore != null) {
                                val bundletoolReady = toolLocator.resolveBundletoolJar() != null || toolLocator.resolveBundletoolCli() != null
                                if (targets.isNotEmpty() && bundletoolReady) {
                                    logBus.info(
                                        "Bundletool",
                                        "检测到 AAB (${info.fileName}) 已绑定签名 [${matchedKeystore.displayTitle}]，自动开始构建并安装..."
                                    )
                                    installer.installCurrentPackage(
                                        targets = targets,
                                        keystoreProfile = matchedKeystore,
                                        allDevices = allDevs,
                                        resolveKeystoreForAab = keystore::resolveAndSaveProfileForInstall
                                    )
                                } else if (!bundletoolReady) {
                                    logBus.warn("Bundletool", "已匹配 AAB 签名配置 [${matchedKeystore.displayTitle}]，请先下载 bundletool.jar 后安装")
                                } else {
                                    logBus.info("Bundletool", "已匹配 AAB 签名配置 [${matchedKeystore.displayTitle}]，勾选在线设备后即可安装")
                                }
                            } else {
                                logBus.info("Bundletool", "该 AAB 尚未绑定签名，已打开签名设置弹窗")
                                keystore.openPackageSigningDialog(info.packageName)
                            }
                        }
                    }
                }
            }
        )

        toolbox = ToolboxController(
            scope = viewModelScope,
            appControlService = appControlService,
            notifications = notifications,
            selectedDevicesProvider = { devices.selectedOnlineDevices() },
            packageIndexService = packageIndexService,
            onAfterPackageMutation = { installer.refreshInstalledVersions(devices.state.value.devices) },
            onRequestDeviceRefresh = { devices.refreshDevices(manual = false) }
        )

        toolWindows = ToolWindowController(
            toolLocator = toolLocator,
            processExecutor = processExecutor,
            fileService = fileService,
            logBus = logBus,
            mainNotifications = notifications,
            appControlService = appControlService,
            apkBatchInstaller = apkBatchInstaller,
            packageIndexService = packageIndexService,
            liveDeviceProvider = { serial ->
                devices.state.value.devices.firstOrNull { it.serial == serial }
            },
            onAfterPackageMutation = { installer.refreshInstalledVersions(devices.state.value.devices) },
            onRequestDeviceRefresh = { devices.refreshDevices(manual = false) },
            iosService = iosDeviceService,
            liveIosDeviceProvider = { udid -> ios.state.value.devices.firstOrNull { it.udid == udid } },
            suggestedPackageProvider = {
                installer.state.value.currentPackage?.packageName?.takeIf { it.isNotBlank() }
                    ?: toolbox.state.value.targetPackageInput
            }
        )

        screenMirror = DeviceMirrorController(
            scope = viewModelScope,
            mirrorService = DeviceMirrorService(toolLocator, processExecutor, logBus),
            appControlService = appControlService,
            apkBatchInstaller = apkBatchInstaller,
            fileService = fileService,
            toolLocator = toolLocator,
            notifications = notifications,
            deviceProvider = {
                val st = devices.state.value
                st.devices.firstOrNull { it.serial == st.activeSingleSerial } ?: error("当前没有选中的设备")
            }
        )
        screenMirror.setQualityPreset(MirrorQualityPreset.HD_1080P)
        ios = IosController(
            scope = viewModelScope,
            locator = iosLocator,
            deviceService = iosDeviceService,
            envService = IosEnvironmentService(iosLocator, IosDriverChecker(processExecutor), processExecutor, logBus),
            configRepository = configRepository,
            notifications = notifications,
            androidHasOnlineDevice = { devices.state.value.devices.any { it.isOnline } },
            openFolder = iosOpenFolder,
            onActiveDeviceChanged = {
                iosSyslog.stop()
                iosMirror.stop()
                iosFiles.reset()
                iosTools.reset()
            }
        )
        viewModelScope.launch {
            // iOS 工作台展示时，Android 镜像流没有可见画面，暂停以节省资源
            combine(
                devices.state.map { st -> st.devices.firstOrNull { it.serial == st.activeSingleSerial }?.takeIf { it.isOnline }?.serial },
                ios.state.map { it.showWorkspace }
            ) { serial, iosShown -> serial.takeIf { !iosShown } }
                .distinctUntilChanged()
                .collect { serial -> if (serial == null) screenMirror.stop() else screenMirror.start() }
        }

        emulator = EmulatorController(
            scope = viewModelScope,
            avdService = avdLifecycleService,
            imageScanner = imageScanner,
            sdkManagerService = sdkManagerService,
            notifications = notifications,
            onRequestDeviceRefresh = { devices.refreshDevices(manual = false) },
            currentDevicesProvider = { devices.state.value.devices }
        )
        wireless = WirelessController(
            scope = viewModelScope,
            wirelessService = wirelessService,
            qrPairingService = qrPairingService,
            configRepository = configRepository,
            notifications = notifications,
            onRequestDeviceRefresh = { devices.refreshDevices(manual = false) }
        )
        environment = EnvironmentController(
            scope = viewModelScope,
            configRepository = configRepository,
            toolLocator = toolLocator,
            adbEnvService = adbEnvService,
            sdkManagerService = sdkManagerService,
            cmdlineInstaller = cmdlineToolsInstaller,
            bundletoolDownloader = bundletoolDownloader,
            notifications = notifications,
            logBus = logBus,
            onEnvironmentChanged = {
                devices.refreshDevices(manual = false)
                emulator.refreshImages()
                installer.reloadCurrentIfPresent(devices.state.value.devices)
            }
        )

        viewModelScope.launch {
            environment.refreshToolsStatus(manual = true)
            environment.maybeStartSetupWizard()
            devices.refreshDevices(manual = true)
            devices.startAutoRefreshLoop { installer.state.value.isInstalling }
            ios.checkEnvironment()
            ios.startAutoRefreshLoop { installer.state.value.isInstalling }
        }
    }

    /** 点击 Android 设备时调用：工作台切回 Android，同时释放 iOS 日志流。 */
    fun focusAndroidDevice(serial: String) {
        ios.blur()
        iosSyslog.stop()
        devices.focusDevice(serial)
    }

    fun focusIosDevice(udid: String) {
        ios.focusDevice(udid)
    }

    fun refreshAllDevices(manual: Boolean = true) {
        devices.refreshDevices(manual)
        ios.refreshDevices(manual)
    }

    fun pickAndInstallIpa() {
        pickIpaAndInstall(null)
    }

    /** 选择 .ipa 并安装到指定设备；[udid] 为空时安装到当前选中的 iOS 设备。 */
    private fun pickIpaAndInstall(udid: String?) {
        DesktopDialogs.pickFile("选择 iOS 安装包", listOf("ipa"), "iOS 安装包 (*.ipa)")?.let { ios.installIpaTo(udid, File(it)) }
    }

    /** iOS 设备右键菜单的动作入口。 */
    fun runIosDeviceAction(device: IosDevice, action: IosDeviceAction) {
        when (action) {
            IosDeviceAction.INSTALL_IPA -> pickIpaAndInstall(device.udid)
            IosDeviceAction.SCREENSHOT -> ios.screenshotOf(device.udid)
            IosDeviceAction.RESTART -> ios.restartOf(device.udid)
            IosDeviceAction.SHUTDOWN -> ios.shutdownOf(device.udid)
        }
    }

    fun openIosToolWindow(device: IosDevice, toolType: DeviceToolType) {
        toolWindows.openOrFocusIos(device, toolType)
    }

    fun startIosLog() {
        ios.state.value.activeDevice?.takeIf { it.isOnline }?.let { iosSyslog.start(it.udid) }
    }

    fun clearCache() {
        configRepository.clearCache()
        notifications.show("缓存已清除")
    }

    /** 删除应用所有数据后恢复为首次启动状态，并重新弹出环境引导。 */
    fun wipeAllData() {
        configRepository.wipeAllData()
        notifications.show("应用数据已全部删除")
        viewModelScope.launch { environment.maybeStartSetupWizard() }
    }

    fun openInstallerWindow() {
        _installerWindowFocus.value = (_installerWindowFocus.value ?: -1L) + 1L
    }

    fun closeInstallerWindow() {
        _installerWindowFocus.value = null
    }

    fun sendDeviceKey(keyCode: Int) {
        val dev = devices.state.value.let { st -> st.devices.firstOrNull { it.serial == st.activeSingleSerial } }
            ?.takeIf { it.isOnline } ?: return
        viewModelScope.launch {
            appControlService.sendKeyEvent(dev.serial, keyCode).onFailure { notifications.show(it.message ?: "发送按键失败", isError = true) }
        }
    }

    fun openActiveDeviceToolWindow(toolType: DeviceToolType) {
        val serial = devices.state.value.activeSingleSerial
        val activeDev = devices.state.value.devices.firstOrNull { it.serial == serial }
        if (activeDev == null) {
            notifications.show("请先连接并选择一台在线设备", isError = true)
            return
        }
        toolWindows.openOrFocus(activeDev, toolType)
    }

    fun openDeviceToolWindow(device: AdbDevice, toolType: DeviceToolType) {
        toolWindows.openOrFocus(device, toolType)
    }

    fun openAvdToolWindow(avd: AvdItem, toolType: DeviceToolType) {
        val serial = avd.runningDeviceSerial ?: return
        devices.state.value.devices.firstOrNull { it.serial == serial }?.let { openDeviceToolWindow(it, toolType) }
    }

    fun closeToolWindow(key: DeviceToolWindowKey) {
        toolWindows.close(key)
    }

    fun openDeviceInstaller(device: AdbDevice) {
        if (!device.isOnline) {
            notifications.show("设备 ${device.displayName} 当前未就绪 (${device.state.label})", isError = true)
            return
        }
        ios.blur()
        devices.focusDevice(device.serial, selectExclusively = true)
        openInstallerWindow()
    }

    fun openAvdInstaller(avd: AvdItem) {
        val serial = avd.runningDeviceSerial ?: return
        devices.state.value.devices.firstOrNull { it.serial == serial }?.let(::openDeviceInstaller)
    }

    fun enableAdbRootForDevice(device: AdbDevice) {
        viewModelScope.launch {
            fileService.enableAdbRoot(device.serial)
                .onSuccess { msg ->
                    notifications.show(msg)
                    delay(800L)
                    toolWindows.refreshFileWindowIfOpen(device.serial)
                }
                .onFailure { e -> notifications.show(e.message ?: "ADB Root 失败", isError = true) }
        }
    }

    fun handleWindowDroppedFiles(dropped: List<File>) {
        if (dropped.isEmpty()) return
        val pkg = dropped.firstOrNull { KeystoreDropHelper.isApkOrAabFile(it) }
        val ipa = dropped.firstOrNull { it.isFile && it.extension.equals("ipa", ignoreCase = true) }
        if (pkg == null && ipa != null) {
            if (resolveIosWorkspace(ios.state.value, activeAndroidDevice()) != null) ios.installIpa(ipa)
            else notifications.show("请先在左侧选中一台 iOS 设备，再拖入 .ipa 文件安装", isError = true)
            return
        }
        val ks = dropped.firstOrNull { KeystoreDropHelper.isKeystoreFile(it) }
        val pwdFile = dropped.firstOrNull { it != pkg && it != ks && KeystoreDropHelper.isLikelyPasswordTextFile(it) }

        when {
            pkg != null -> {
                openInstallerWindow()
                installer.loadPackage(pkg.absolutePath, devices.state.value.devices)
                if (ks != null) keystore.applyDroppedKeystoreFile(ks)
                if (pwdFile != null) keystore.applyDroppedPasswordFile(pwdFile)
            }

            ks != null -> {
                openInstallerWindow()
                keystore.applyDroppedKeystoreFile(ks)
                if (pwdFile != null) keystore.applyDroppedPasswordFile(pwdFile)
                notifications.show("已拖入签名文件: ${ks.name}")
            }

            pwdFile != null -> {
                openInstallerWindow()
                keystore.applyDroppedPasswordFile(pwdFile)
            }

            else -> {
                val otherFile = dropped.firstOrNull { it.isFile }
                if (otherFile != null) {
                    openInstallerWindow()
                    installer.loadPackage(otherFile.absolutePath, devices.state.value.devices)
                } else {
                    notifications.show("若需向手机上传文件或文件夹，请打开对应设备的「文件管理」独立窗口后拖入", isError = true)
                }
            }
        }
    }

    fun toggleDarkTheme() { _darkTheme.value = !_darkTheme.value }

    private fun activeAndroidDevice(): AdbDevice? =
        devices.state.value.let { st -> st.devices.firstOrNull { it.serial == st.activeSingleSerial } }

    fun dispose() {
        toolWindows.closeAll()
        screenMirror.dispose()
        wireless.dispose()
        iosSyslog.dispose()
        iosMirror.dispose()
        iosTools.dispose()
        ios.dispose()
    }

    override fun onCleared() {
        super.onCleared()
        dispose()
    }
}

/**
 * 右侧工作台应展示的 iOS 设备。规则：选中且在线的 iOS 设备；若没有选中的 Android 设备，
 * 则自动展示在线的 iOS 设备（即只连接了 iOS 时，默认页直接显示 iOS 工作台）。
 */
fun resolveIosWorkspace(ios: IosUiState, activeAndroid: AdbDevice?): IosDevice? =
    ios.activeDevice?.takeIf { it.isOnline && (ios.showWorkspace || activeAndroid == null) }
