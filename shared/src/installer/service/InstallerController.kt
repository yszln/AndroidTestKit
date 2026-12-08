package com.yszln.android.androidkit.installer.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.model.RecentPackageRecord
import com.yszln.android.androidkit.core.service.ConfigRepository
import com.yszln.android.androidkit.core.service.NotificationCenter
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.device.service.AdbDeviceService
import com.yszln.android.androidkit.environment.service.SdkToolLocator
import com.yszln.android.androidkit.installer.model.*
import com.yszln.android.androidkit.keystore.model.KeystoreProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class InstallerUiState(
    val currentPackage: ParsedPackageInfo? = null,
    val isParsing: Boolean = false,
    val installedVersionsBySerial: Map<String, String> = emptyMap(),
    val installOptions: InstallOptions = InstallOptions(),
    val isInstalling: Boolean = false,
    val installProgressText: String = "",
    val lastInstallResults: List<DeviceInstallResult> = emptyList()
)

class InstallerController(
    private val scope: CoroutineScope,
    private val parserService: PackageParserService,
    private val apkBatchInstaller: ApkBatchInstaller,
    private val aabBatchInstaller: AabBatchInstaller,
    private val adbDeviceService: AdbDeviceService,
    private val toolLocator: SdkToolLocator,
    private val configRepository: ConfigRepository,
    private val notifications: NotificationCenter,
    private val logBus: LogBus,
    private val onPackageParsed: (info: ParsedPackageInfo, shouldConsiderAutoInstall: Boolean) -> Unit = { _, _ -> }
) {
    private val _state = MutableStateFlow(
        InstallerUiState(
            installOptions = InstallOptions(
                replaceExisting = configRepository.config.value.defaultReplaceExisting,
                allowDowngrade = configRepository.config.value.defaultAllowDowngrade,
                grantAllPermissions = configRepository.config.value.defaultGrantPermissions,
                allowTestPackages = configRepository.config.value.defaultAllowTestOnly,
                autoLaunchAfterInstall = configRepository.config.value.defaultAutoLaunchAfterInstall ?: true,
                uninstallFirstOnSignatureConflict = configRepository.config.value.defaultUninstallOnConflict ?: true
            )
        )
    )
    val state: StateFlow<InstallerUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var installJob: Job? = null

    /**
     * 加载新的 APK 或 AAB 安装包：立即取消并覆盖任何正在解析或安装中的旧包任务，始终以最新拖入/选择的安装包为准。
     */
    fun loadPackage(
        filePath: String,
        currentDevices: List<AdbDevice>,
        autoInstallIfEligible: Boolean = true,
        bumpToTop: Boolean = true
    ) {
        loadJob?.cancel()
        if (autoInstallIfEligible && installJob?.isActive == true) {
            installJob?.cancel()
            installJob = null
            logBus.info("Install", "检测到拖入/选择新安装包，已中止旧包任务并以新安装包为准")
        }

        loadJob = scope.launch {
            _state.update {
                it.copy(
                    currentPackage = if (bumpToTop) null else it.currentPackage,
                    isParsing = true,
                    isInstalling = if (autoInstallIfEligible) false else it.isInstalling,
                    installProgressText = if (autoInstallIfEligible) "" else it.installProgressText,
                    lastInstallResults = if (autoInstallIfEligible) emptyList() else it.lastInstallResults,
                    installedVersionsBySerial = emptyMap()
                )
            }
            parserService.parsePackage(filePath)
                .onSuccess { info ->
                    val sigNote = if (info.type == PackageType.APK) {
                        if (info.isSigned) "已签名" else "未签名"
                    } else {
                        "AAB"
                    }
                    logBus.info(
                        "Parser",
                        "已加载安装包: ${info.fileName} (${info.packageName.ifBlank { "包名待解析" }} ${info.versionName} · $sigNote)"
                    )
                    _state.update { it.copy(currentPackage = info, isParsing = false) }
                    val cachedIconPath = withContext(Dispatchers.IO) {
                        configRepository.cachePackageIcon(info.filePath, info.iconBytes)
                    }
                    configRepository.recordRecentPackage(
                        record = RecentPackageRecord(
                            filePath = info.filePath,
                            appName = info.appName,
                            packageName = info.packageName,
                            versionName = info.versionName,
                            packageType = info.type.name,
                            iconCachePath = cachedIconPath,
                            versionCode = info.versionCode,
                            fileSizeBytes = info.fileSizeBytes,
                            minSdk = info.minSdk,
                            targetSdk = info.targetSdk,
                            supportedAbis = info.supportedAbis,
                            isSigned = info.isSigned
                        ),
                        bumpToTop = bumpToTop
                    )
                    refreshInstalledVersions(currentDevices)
                    onPackageParsed(info, autoInstallIfEligible)
                }
                .onFailure { e ->
                    if (e is CancellationException) throw e
                    _state.update { it.copy(isParsing = false) }
                    notifications.show(e.message ?: "无法读取安装包", isError = true)
                }
        }
    }

    /**
     * 在合并记录列表中展开查看某条历史包详情时，静默加载其完整信息与签名上下文，不改变列表顺序且不误触发自动安装。
     */
    fun previewPackageFromHistory(filePath: String, currentDevices: List<AdbDevice>) {
        if (_state.value.currentPackage?.filePath?.equals(filePath, ignoreCase = true) == true) return
        if (!File(filePath).isFile) return
        loadPackage(filePath, currentDevices, autoInstallIfEligible = false, bumpToTop = false)
    }

    fun reloadCurrentIfPresent(currentDevices: List<AdbDevice>) {
        _state.value.currentPackage?.let { loadPackage(it.filePath, currentDevices, autoInstallIfEligible = false, bumpToTop = false) }
    }

    suspend fun resolveRecentPackageIconBytes(record: RecentPackageRecord): ByteArray? = withContext(Dispatchers.IO) {
        if (record.iconCachePath.isNotBlank()) {
            val cached = File(record.iconCachePath)
            if (cached.isFile && cached.length() > 0L) {
                runCatching { cached.readBytes() }.getOrNull()?.let { return@withContext it }
            }
        }
        val pkgFile = File(record.filePath)
        if (!pkgFile.isFile) return@withContext null
        val extracted = PackageIconExtractor.extractIconBytes(pkgFile) ?: return@withContext null
        val savedCachePath = configRepository.cachePackageIcon(record.filePath, extracted)
        if (savedCachePath.isNotBlank()) {
            configRepository.updateRecentPackageIconCache(record.filePath, savedCachePath)
        }
        extracted
    }

    fun removeRecentPackage(filePath: String) {
        configRepository.removeRecentPackage(filePath)
        if (_state.value.currentPackage?.filePath?.equals(filePath, ignoreCase = true) == true) {
            _state.update { it.copy(currentPackage = null, lastInstallResults = emptyList(), installedVersionsBySerial = emptyMap()) }
        }
    }

    fun clearRecentPackages() {
        configRepository.clearRecentPackages()
        _state.update { it.copy(currentPackage = null, lastInstallResults = emptyList(), installedVersionsBySerial = emptyMap()) }
        notifications.show("已清空最近使用的安装包记录")
    }

    fun refreshInstalledVersions(devices: List<AdbDevice>) {
        val pkgName = _state.value.currentPackage?.packageName?.takeIf { it.isNotBlank() } ?: return
        val online = devices.filter { it.isOnline }
        if (online.isEmpty()) return

        scope.launch {
            val map = mutableMapOf<String, String>()
            for (dev in online) {
                adbDeviceService.getInstalledAppVersion(dev.serial, pkgName)?.let { map[dev.serial] = it }
            }
            if (_state.value.currentPackage?.packageName == pkgName) {
                _state.update { it.copy(installedVersionsBySerial = map) }
            }
        }
    }

    fun updateOptions(transform: (InstallOptions) -> InstallOptions) {
        _state.update { s ->
            val updated = transform(s.installOptions)
            configRepository.update { cfg ->
                cfg.copy(
                    defaultReplaceExisting = updated.replaceExisting,
                    defaultAllowDowngrade = updated.allowDowngrade,
                    defaultGrantPermissions = updated.grantAllPermissions,
                    defaultAllowTestOnly = updated.allowTestPackages,
                    defaultAutoLaunchAfterInstall = updated.autoLaunchAfterInstall,
                    defaultUninstallOnConflict = updated.uninstallFirstOnSignatureConflict
                )
            }
            s.copy(installOptions = updated)
        }
    }

    suspend fun installToTargetsDirect(
        pkg: ParsedPackageInfo,
        targets: List<AdbDevice>,
        options: InstallOptions,
        keystoreProfile: KeystoreProfile?,
        onStatusUpdate: (String) -> Unit = {}
    ): Result<List<DeviceInstallResult>> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(pkg.filePath)
            require(file.isFile) { "安装包不存在: ${pkg.filePath}" }
            val online = targets.filter { it.isOnline }
            require(online.isNotEmpty()) { "请至少选择一台在线设备" }
            val adbPath = toolLocator.resolveAdbExecutable()
                ?: error("未检测到 adb，请在「环境设置」中配置 Android SDK 根目录")

            when (pkg.type) {
                PackageType.APK -> apkBatchInstaller.installApkBatch(
                    adbPath = adbPath,
                    apkFile = file,
                    packageName = pkg.packageName,
                    targets = online,
                    options = options,
                    onStatusUpdate = onStatusUpdate,
                    isSigned = pkg.isSigned,
                    keystore = keystoreProfile
                )
                PackageType.AAB -> aabBatchInstaller.installAabBatch(
                    adbPath = adbPath,
                    aabFile = file,
                    packageName = pkg.packageName,
                    targets = online,
                    options = options,
                    keystore = keystoreProfile,
                    onStatusUpdate = onStatusUpdate
                )
            }
        }
    }

    fun installCurrentPackage(
        targets: List<AdbDevice>,
        keystoreProfile: KeystoreProfile?,
        allDevices: List<AdbDevice>,
        resolveKeystoreForAab: (suspend (packageName: String) -> Result<KeystoreProfile>)? = null
    ) {
        val pkg = _state.value.currentPackage ?: return notifications.show("请先选择或拖入 .apk / .aab 安装包", isError = true)
        if (targets.isEmpty()) return notifications.show("请在左侧设备列表中勾选至少一台在线设备", isError = true)

        installJob?.cancel()
        installJob = scope.launch {
            _state.update { it.copy(isInstalling = true, installProgressText = "正在准备安装任务...", lastInstallResults = emptyList()) }

            val effectiveKeystore: KeystoreProfile? = if (pkg.requiresCustomSigning && resolveKeystoreForAab != null) {
                _state.update { it.copy(installProgressText = "正在校验并保存包名签名配置...") }
                val resolved = resolveKeystoreForAab(pkg.packageName)
                if (resolved.isFailure) {
                    val err = resolved.exceptionOrNull()?.message ?: "签名配置校验未通过"
                    _state.update { it.copy(isInstalling = false, installProgressText = "") }
                    notifications.show(err, isError = true)
                    return@launch
                }
                resolved.getOrNull()
            } else {
                keystoreProfile
            }

            installToTargetsDirect(
                pkg = pkg,
                targets = targets,
                options = _state.value.installOptions,
                keystoreProfile = effectiveKeystore,
                onStatusUpdate = { msg -> _state.update { s -> s.copy(installProgressText = msg) } }
            ).onSuccess { results ->
                val ok = results.count { it.success }
                val fail = results.size - ok
                _state.update { it.copy(isInstalling = false, installProgressText = "", lastInstallResults = results) }
                notifications.show(
                    if (fail == 0) "全部安装成功（共 $ok 台设备）" else "安装完成：成功 $ok 台，失败 $fail 台",
                    isError = fail > 0
                )
                refreshInstalledVersions(allDevices)
            }.onFailure { e ->
                if (e is CancellationException) throw e
                _state.update { it.copy(isInstalling = false, installProgressText = "") }
                notifications.show(e.message ?: "安装任务执行失败", isError = true)
            }
        }
    }
}
