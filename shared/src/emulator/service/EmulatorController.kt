package com.yszln.android.androidkit.emulator.service

import com.yszln.android.androidkit.core.service.NotificationCenter
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.emulator.model.*
import com.yszln.android.androidkit.environment.service.SdkManagerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.awt.Desktop
import java.io.File

data class EmulatorUiState(
    val avdList: List<AvdItem> = emptyList(),
    val installedImages: List<SystemImageSpec> = emptyList(),
    val showCreateDialog: Boolean = false,
    val isCreating: Boolean = false,
    val isDownloadingImage: Boolean = false,
    val downloadImageStatus: String = "",
    val editingAvd: AvdItem? = null
)

class EmulatorController(
    private val scope: CoroutineScope,
    private val avdService: AvdLifecycleService,
    private val imageScanner: SystemImageScanner,
    private val sdkManagerService: SdkManagerService,
    private val notifications: NotificationCenter,
    private val onRequestDeviceRefresh: () -> Unit,
    private val currentDevicesProvider: () -> List<AdbDevice>
) {
    private val _state = MutableStateFlow(EmulatorUiState())
    val state: StateFlow<EmulatorUiState> = _state.asStateFlow()

    fun refreshAvdList(devicesSnapshot: List<AdbDevice> = currentDevicesProvider()) {
        scope.launch {
            avdService.listAvds(devicesSnapshot).onSuccess { list ->
                _state.update { it.copy(avdList = list) }
            }
        }
    }

    fun openCreateDialog(onBeforeOpen: suspend () -> Unit = {}) {
        scope.launch {
            onBeforeOpen()
            val images = imageScanner.listInstalledImages()
            _state.update {
                it.copy(installedImages = images, showCreateDialog = true, downloadImageStatus = "")
            }
        }
    }

    fun refreshImages() {
        scope.launch {
            val images = imageScanner.listInstalledImages()
            _state.update { it.copy(installedImages = images) }
        }
    }

    fun closeCreateDialog() {
        _state.update { it.copy(showCreateDialog = false, downloadImageStatus = "") }
    }

    fun downloadImage(sdkId: String) {
        scope.launch {
            if (_state.value.isDownloadingImage) return@launch
            _state.update { it.copy(isDownloadingImage = true, downloadImageStatus = "正在下载镜像 $sdkId ...") }
            sdkManagerService.install(listOf(sdkId)) { line ->
                _state.update { it.copy(downloadImageStatus = line) }
            }.onSuccess {
                val images = imageScanner.listInstalledImages()
                _state.update {
                    it.copy(
                        isDownloadingImage = false,
                        installedImages = images,
                        downloadImageStatus = "镜像下载完成，请在上方列表中勾选创建"
                    )
                }
                notifications.show("系统镜像下载完成: $sdkId")
            }.onFailure { e ->
                _state.update {
                    it.copy(isDownloadingImage = false, downloadImageStatus = e.message ?: "下载失败")
                }
                notifications.show(e.message ?: "下载系统镜像失败", isError = true)
            }
        }
    }

    fun createAvd(request: CreateAvdRequest, launchAfterCreate: Boolean) {
        scope.launch {
            _state.update { it.copy(isCreating = true) }
            avdService.createAvd(request)
                .onSuccess { created ->
                    _state.update { it.copy(isCreating = false, showCreateDialog = false) }
                    notifications.show("成功创建模拟器: ${created.displayName}")
                    refreshAvdList()
                    if (launchAfterCreate) launchAvd(created.name, EmulatorLaunchMode.NORMAL)
                }
                .onFailure { e ->
                    _state.update { it.copy(isCreating = false) }
                    notifications.show(e.message ?: "创建模拟器失败", isError = true)
                }
        }
    }

    fun launchAvd(avdName: String, mode: EmulatorLaunchMode = EmulatorLaunchMode.NORMAL) {
        scope.launch {
            avdService.launchAvd(avdName, mode)
                .onSuccess {
                    notifications.show("正在启动模拟器 $avdName (${mode.label})，开机后自动上线")
                    delay(2_500L)
                    onRequestDeviceRefresh()
                }
                .onFailure { e -> notifications.show(e.message ?: "启动模拟器失败", isError = true) }
        }
    }

    fun stopBySerial(serial: String) {
        scope.launch {
            avdService.stopEmulatorBySerial(serial)
                .onSuccess {
                    notifications.show("正在关闭模拟器 ($serial)...")
                    delay(1_500L)
                    onRequestDeviceRefresh()
                }
                .onFailure { e -> notifications.show(e.message ?: "关闭模拟器失败", isError = true) }
        }
    }

    fun stopAvd(avd: AvdItem) {
        avd.runningDeviceSerial?.let { stopBySerial(it) }
    }

    fun openEditDialog(avd: AvdItem) {
        if (avd.isRunning) {
            notifications.show("请先关闭模拟器「${avd.displayName}」后再修改配置", isError = true)
            return
        }
        _state.update { it.copy(editingAvd = avd) }
    }

    fun closeEditDialog() {
        _state.update { it.copy(editingAvd = null) }
    }

    fun saveConfig(request: UpdateAvdConfigRequest) {
        scope.launch {
            avdService.updateAvdConfig(request)
                .onSuccess {
                    _state.update { it.copy(editingAvd = null) }
                    notifications.show("已保存模拟器配置: ${request.displayName}")
                    refreshAvdList()
                }
                .onFailure { e -> notifications.show(e.message ?: "保存配置失败", isError = true) }
        }
    }

    fun deleteAvd(avd: AvdItem) {
        scope.launch {
            avdService.deleteAvd(avd)
                .onSuccess {
                    notifications.show("已删除模拟器: ${avd.displayName}")
                    refreshAvdList()
                }
                .onFailure { e -> notifications.show(e.message ?: "删除失败", isError = true) }
        }
    }

    fun openFolderInExplorer(avd: AvdItem) {
        runCatching {
            val dir = File(avd.avdFolderPath)
            if (dir.exists() && Desktop.isDesktopSupported()) Desktop.getDesktop().open(dir)
        }
    }
}
