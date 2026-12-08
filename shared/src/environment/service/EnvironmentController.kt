package com.yszln.android.androidkit.environment.service

import com.yszln.android.androidkit.environment.model.ImageFormFactor
import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.ConfigRepository
import com.yszln.android.androidkit.core.service.NotificationCenter
import com.yszln.android.androidkit.environment.model.EnvironmentSection
import com.yszln.android.androidkit.environment.model.EnvironmentUiState
import com.yszln.android.androidkit.environment.model.ResolvedToolsStatus
import com.yszln.android.androidkit.environment.model.SdkPackage
import com.yszln.android.androidkit.environment.model.SdkPackageCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

class EnvironmentController(
    private val scope: CoroutineScope,
    private val configRepository: ConfigRepository,
    private val toolLocator: SdkToolLocator,
    private val adbEnvService: AdbEnvironmentService,
    private val sdkManagerService: SdkManagerService,
    private val cmdlineInstaller: CmdlineToolsInstaller,
    private val bundletoolDownloader: BundletoolDownloader,
    private val notifications: NotificationCenter,
    private val logBus: LogBus,
    private val onEnvironmentChanged: () -> Unit = {}
) {
    private val _state = MutableStateFlow(EnvironmentUiState())
    val state: StateFlow<EnvironmentUiState> = _state.asStateFlow()

    val defaultRecommendedSdkPath: String
        get() = toolLocator.defaultRecommendedSdkDir().absolutePath

    suspend fun refreshToolsStatus(manual: Boolean = false): ResolvedToolsStatus {
        val status = toolLocator.inspectStatus()
        _state.update { it.copy(toolsStatus = status) }
        if (!status.isAdbReady) {
            logBus.warn("Environment", "尚未检测到 Android SDK / adb，请点击右上角「环境与 SDK」配置或一键下载")
        } else if (manual) {
            logBus.info("Environment", "环境已就绪: ${status.adbVersion ?: status.adbExecutable}")
        }
        return status
    }

    fun open(
        section: EnvironmentSection = EnvironmentSection.OVERVIEW,
        category: SdkPackageCategory? = null
    ) {
        scope.launch {
            val status = toolLocator.inspectStatus()
            _state.update {
                it.copy(
                    visible = true,
                    activeSection = section,
                    toolsStatus = status,
                    category = category ?: it.category,
                    loadError = null
                )
            }
            if (section == EnvironmentSection.SDK_PACKAGES && status.isSdkManagerReady && _state.value.packages.isEmpty()) {
                reloadPackages()
            }
        }
    }

    fun close() {
        if (_state.value.isWorking || _state.value.isDownloadingBundletool) return
        _state.update { it.copy(visible = false) }
    }

    fun selectSection(section: EnvironmentSection) {
        _state.update { it.copy(activeSection = section) }
        if (section == EnvironmentSection.SDK_PACKAGES &&
            _state.value.toolsStatus.isSdkManagerReady &&
            _state.value.packages.isEmpty()
        ) {
            reloadPackages()
        }
    }

    /** 首次启动（且未配置过 SDK）时弹出环境引导，并预先探测 SDK 根目录。 */
    fun maybeStartSetupWizard() {
        scope.launch {
            val cfg = configRepository.config.value
            if (cfg.onboardingCompleted || cfg.sdkRootPath.isNotBlank()) return@launch
            val detected = toolLocator.detectSdkRootWithSource()
            val status = toolLocator.inspectStatus()
            _state.update {
                it.copy(
                    showSetupWizard = true,
                    toolsStatus = status,
                    wizardDetectedPath = detected?.first?.absolutePath,
                    wizardDetectedSource = detected?.second.orEmpty()
                )
            }
        }
    }

    /** 引导第 1 步确认：保存 SDK 根目录（留空则使用推荐目录）并刷新环境状态。 */
    fun confirmWizardSdkPath(path: String) {
        val target = path.trim().ifEmpty { defaultRecommendedSdkPath }
        configRepository.update { it.copy(sdkRootPath = target) }
        scope.launch {
            refreshToolsStatus()
            onEnvironmentChanged()
        }
    }

    /** 引导第 2 步：先按需下载 Command-line Tools，再用 sdkmanager 安装所选组件。 */
    /** 直接指定已有的 bundletool.jar（不再下载）。 */
    fun setBundletoolPath(path: String) {
        configRepository.update { it.copy(bundletoolPath = path.trim()) }
        scope.launch { refreshToolsStatus() }
    }

    fun setGithubMirror(mirrorId: String) {
        configRepository.update { it.copy(githubMirror = mirrorId) }
    }

    fun setSdkMirror(mirrorId: String) {
        configRepository.update { it.copy(sdkMirror = mirrorId) }
        _state.update { it.copy(packages = emptyList()) }
    }

    fun installWizardComponents(needCmdlineTools: Boolean, packageIds: List<String>, needBundletool: Boolean = false) {
        if (!needCmdlineTools && packageIds.isEmpty() && !needBundletool) return
        runWork("安装所选 SDK 组件") { progress ->
            val root = File(configRepository.config.value.sdkRootPath.trim().ifEmpty { defaultRecommendedSdkPath })
            if (needCmdlineTools) {
                val r = cmdlineInstaller.install(root, progress)
                if (r.isFailure) return@runWork Result.failure(r.exceptionOrNull() ?: IllegalStateException("下载 Command-line Tools 失败"))
            }
            if (packageIds.isNotEmpty()) {
                val r = sdkManagerService.install(packageIds, progress)
                if (r.isFailure) return@runWork r
            }
            if (needBundletool) {
                bundletoolDownloader.downloadOfficialBundletool { pct -> progress("正在下载 bundletool.jar ($pct%)...") }
                    .map { }
            } else Result.success(Unit)
        }
    }

    /**
     * 删除本应用中指定的 SDK 目录。只允许删除「用户在本应用里设置的、且看起来像 SDK 的目录」，
     * 拒绝盘符根目录与用户主目录；删除前先停止 ADB 服务以释放文件占用。
     */
    fun deleteConfiguredSdk(onDone: () -> Unit = {}) {
        scope.launch {
            if (_state.value.isWorking) return@launch
            val configured = configRepository.config.value.sdkRootPath.trim()
            val dir = configured.takeIf { it.isNotEmpty() }?.let(::File)
            val home = File(System.getProperty("user.home").orEmpty())
            val looksLikeSdk = dir != null && listOf("platform-tools", "emulator", "cmdline-tools", "system-images", "build-tools", "platforms")
                .any { File(dir, it).exists() }
            if (dir == null || !dir.isDirectory || dir.parentFile == null || dir == home || !looksLikeSdk) {
                notifications.show("未找到可删除的 SDK 目录（需先在本应用中设置 SDK 目录）", isError = true)
                return@launch
            }
            _state.update { it.copy(isWorking = true, statusText = "正在删除 SDK ...") }
            runCatching { adbEnvService.killServer() }
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                dir.listFiles()?.forEach { it.deleteRecursively() }
                dir.listFiles().isNullOrEmpty()
            }
            val status = toolLocator.inspectStatus()
            _state.update { it.copy(isWorking = false, toolsStatus = status, packages = emptyList(), statusText = if (ok) "SDK 已删除" else "部分文件无法删除（可能被占用）") }
            notifications.show(if (ok) "SDK 已删除，目录已清空" else "SDK 部分文件无法删除，请关闭相关程序后重试", isError = !ok)
            onEnvironmentChanged()
            onDone()
        }
    }

    /** 完成或跳过引导：不再自动弹出，之后可在「环境SDK」中随时配置。 */
    fun finishSetupWizard() {
        if (_state.value.isWorking) return
        configRepository.update { it.copy(onboardingCompleted = true) }
        _state.update { it.copy(showSetupWizard = false) }
    }

    fun setCategory(category: SdkPackageCategory) = _state.update { it.copy(category = category) }
    fun setQuery(query: String) = _state.update { it.copy(query = query) }
    fun setInstalledOnly(value: Boolean) = _state.update { it.copy(installedOnly = value) }
    fun setImageFormFactor(value: ImageFormFactor) = _state.update { it.copy(imageFormFactor = value) }
    fun setGoogleImagesLocked(value: Boolean) = _state.update { it.copy(googleImagesLocked = value) }

    fun savePaths(sdkRootPath: String, bundletoolPath: String, onSaved: () -> Unit = {}) {
        configRepository.update {
            it.copy(
                sdkRootPath = sdkRootPath.trim(),
                bundletoolPath = bundletoolPath.trim()
            )
        }
        _state.update { it.copy(packages = emptyList(), loadError = null) }
        scope.launch {
            val status = refreshToolsStatus(manual = true)
            notifications.show("已应用环境路径配置")
            onEnvironmentChanged()
            onSaved()
            if (_state.value.activeSection == EnvironmentSection.SDK_PACKAGES && status.isSdkManagerReady) {
                reloadPackages()
            }
        }
    }

    fun restartAdbServer() {
        runWork("重启 ADB 服务") {
            adbEnvService.restartServer().map { }
        }
    }

    fun stopAdbServer() {
        runWork("停止 ADB 服务") {
            adbEnvService.killServer().map { }
        }
    }

    fun downloadCmdlineTools(targetSdkRootInput: String = "") {
        runWork("下载初始化 Android SDK (Command-line Tools)") { progress ->
            val root = targetSdkRootInput.trim().takeIf { it.isNotEmpty() }?.let(::File)
                ?: _state.value.toolsStatus.sdkRootDir?.let(::File)
                ?: configRepository.config.value.sdkRootPath.trim().takeIf { it.isNotEmpty() }?.let(::File)
                ?: toolLocator.defaultRecommendedSdkDir()
            cmdlineInstaller.install(root, progress).map { }
        }
    }

    fun installSdkPackages(ids: List<String>) {
        if (ids.isEmpty()) return
        runWork("安装 ${ids.joinToString()}") { progress ->
            sdkManagerService.install(ids, progress)
        }
    }

    fun installBasics() = installSdkPackages(listOf("platform-tools", "emulator"))

    fun installPackage(pkg: SdkPackage) {
        if (pkg.isGoogleServices && _state.value.googleImagesLocked) {
            _state.update { it.copy(statusText = "该镜像包含 Google 服务，请先关闭「谷歌镜像锁定」后再下载") }
            return
        }
        installSdkPackages(listOf(pkg.id))
    }

    fun uninstallPackage(pkg: SdkPackage) {
        runWork("卸载 ${pkg.id}") { progress ->
            sdkManagerService.uninstall(listOf(pkg.id), progress)
        }
    }

    fun acceptLicenses() {
        runWork("接受全部 SDK 许可协议") { progress ->
            sdkManagerService.acceptLicenses(progress)
        }
    }

    fun reloadPackages() {
        scope.launch {
            if (_state.value.isLoadingPackages || _state.value.isWorking) return@launch
            val status = toolLocator.inspectStatus()
            _state.update { it.copy(toolsStatus = status) }
            if (!status.isSdkManagerReady) return@launch

            _state.update { it.copy(isLoadingPackages = true, loadError = null, statusText = "正在获取 SDK 包与镜像列表 ...") }
            sdkManagerService.listPackages { line -> _state.update { it.copy(statusText = line) } }
                .onSuccess { list ->
                    _state.update { it.copy(isLoadingPackages = false, packages = list, statusText = "共加载 ${list.size} 个 SDK 组件与镜像") }
                }
                .onFailure { e ->
                    _state.update { it.copy(isLoadingPackages = false, loadError = e.message, statusText = "") }
                }
        }
    }

    fun downloadBundletool(onDownloaded: () -> Unit = {}) {
        scope.launch {
            if (_state.value.isDownloadingBundletool) return@launch
            _state.update { it.copy(isDownloadingBundletool = true, bundletoolPercent = 0, statusText = "正在下载官方 bundletool.jar ...") }
            bundletoolDownloader.downloadOfficialBundletool { pct ->
                _state.update { it.copy(bundletoolPercent = pct, statusText = "正在下载 bundletool.jar ($pct%)...") }
            }.onSuccess { file ->
                val status = toolLocator.inspectStatus()
                _state.update { it.copy(isDownloadingBundletool = false, toolsStatus = status, statusText = "bundletool.jar 下载完成") }
                notifications.show("已自动下载并配置 bundletool.jar (${file.name})")
                onDownloaded()
            }.onFailure { e ->
                _state.update { it.copy(isDownloadingBundletool = false, statusText = e.message.orEmpty()) }
                notifications.show(e.message ?: "下载 bundletool 失败", isError = true)
            }
        }
    }

    private fun runWork(title: String, block: suspend (progress: (String) -> Unit) -> Result<Unit>) {
        scope.launch {
            if (_state.value.isWorking) return@launch
            _state.update { it.copy(isWorking = true, loadError = null, statusText = "$title ...") }
            val result = block { line -> _state.update { it.copy(statusText = line) } }
            val status = toolLocator.inspectStatus()
            result
                .onSuccess {
                    _state.update { it.copy(isWorking = false, toolsStatus = status, statusText = "$title 完成") }
                    notifications.show("$title 完成")
                }
                .onFailure { e ->
                    _state.update { it.copy(isWorking = false, toolsStatus = status, statusText = e.message.orEmpty()) }
                    notifications.show(e.message ?: "$title 失败", isError = true)
                }
            onEnvironmentChanged()
            if (status.isSdkManagerReady &&
                (_state.value.activeSection == EnvironmentSection.SDK_PACKAGES || _state.value.packages.isNotEmpty())
            ) {
                reloadPackages()
            }
        }
    }
}
