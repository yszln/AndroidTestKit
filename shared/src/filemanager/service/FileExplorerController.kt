package com.yszln.android.androidkit.filemanager.service

import com.yszln.android.androidkit.core.model.PackageIndexEntry
import com.yszln.android.androidkit.core.service.NotificationCenter
import com.yszln.android.androidkit.core.service.PackageIndexService
import com.yszln.android.androidkit.core.ui.DesktopDialogs
import com.yszln.android.androidkit.filemanager.model.DeviceFileEntry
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

data class FileExplorerUiState(
    val currentPath: String = "/",
    val sandboxPackageInput: String = "",
    val installedPackages: List<String> = emptyList(),
    val packageIndex: List<PackageIndexEntry> = emptyList(),
    val isLoadingPackageIndex: Boolean = false,
    val entries: List<DeviceFileEntry> = emptyList(),
    val isLoading: Boolean = false,
    val isTransferring: Boolean = false,
    val transferStatusText: String = "",
    val errorMessage: String? = null,
    val previewTitle: String? = null,
    val previewContent: String? = null
)

class FileExplorerController(
    private val scope: CoroutineScope,
    private val fileService: DeviceFileService,
    private val notifications: NotificationCenter,
    private val packageIndexService: PackageIndexService? = null,
    private val activeSerialProvider: () -> String?
) {
    private val _state = MutableStateFlow(FileExplorerUiState())
    val state: StateFlow<FileExplorerUiState> = _state.asStateFlow()

    private var indexJob: Job? = null
    private var lastIndexSerial: String = ""
    private var lastIndexFetchMs: Long = 0L

    fun resetEntriesOnDeviceChange() {
        _state.update { it.copy(entries = emptyList(), errorMessage = null) }
    }

    fun updateSandboxPackageInput(pkg: String) {
        _state.update { it.copy(sandboxPackageInput = pkg) }
    }

    fun suggestSandboxPackageIfEmpty(pkg: String) {
        if (pkg.isNotBlank() && _state.value.sandboxPackageInput.isBlank()) {
            _state.update { it.copy(sandboxPackageInput = pkg) }
        }
    }

    fun loadInstalledPackages() {
        refreshPackageIndex(force = true)
    }

    fun refreshPackageIndex(force: Boolean = false) {
        val serial = activeSerialProvider()?.trim().orEmpty()
        if (serial.isEmpty()) return

        val now = System.currentTimeMillis()
        if (!force &&
            serial == lastIndexSerial &&
            _state.value.packageIndex.isNotEmpty() &&
            now - lastIndexFetchMs < 2_500L
        ) {
            return
        }

        indexJob?.cancel()
        indexJob = scope.launch {
            _state.update { it.copy(isLoadingPackageIndex = true) }
            val indexService = packageIndexService
            if (indexService != null) {
                indexService.loadPackageIndex(serial)
                    .onSuccess { list ->
                        lastIndexSerial = serial
                        lastIndexFetchMs = System.currentTimeMillis()
                        _state.update {
                            it.copy(
                                packageIndex = list,
                                installedPackages = list.map { entry -> entry.packageName },
                                isLoadingPackageIndex = false
                            )
                        }
                    }
                    .onFailure {
                        _state.update { it.copy(isLoadingPackageIndex = false) }
                    }
            } else {
                fileService.listThirdPartyPackages(serial)
                    .onSuccess { pkgs ->
                        lastIndexSerial = serial
                        lastIndexFetchMs = System.currentTimeMillis()
                        _state.update {
                            it.copy(
                                installedPackages = pkgs,
                                packageIndex = pkgs.map { p -> PackageIndexEntry(packageName = p, isRunning = false) },
                                isLoadingPackageIndex = false
                            )
                        }
                    }
                    .onFailure {
                        _state.update { it.copy(isLoadingPackageIndex = false) }
                    }
            }
        }
    }

    fun jumpToAppSandbox(packageName: String) {
        val clean = packageName.trim()
        if (clean.isEmpty()) return
        _state.update { it.copy(sandboxPackageInput = clean) }
        navigatePath("/data/data/$clean")
    }

    fun enableAdbRoot(serialOverride: String? = null, shouldRefreshCurrent: Boolean = true) {
        val serial = serialOverride ?: activeSerialProvider() ?: return
        scope.launch {
            fileService.enableAdbRoot(serial)
                .onSuccess { msg ->
                    notifications.show(msg)
                    delay(800L)
                    if (shouldRefreshCurrent) refreshDirectory()
                }
                .onFailure { e -> notifications.show(e.message ?: "ADB Root 失败", isError = true) }
        }
    }

    fun navigatePath(targetPath: String) {
        val norm = RemotePathParser.normalizeRemotePath(targetPath)
        _state.update { it.copy(currentPath = norm, errorMessage = null) }
        refreshDirectory(norm)
    }

    fun navigateUp() {
        navigatePath(RemotePathParser.parentRemotePath(_state.value.currentPath))
    }

    fun refreshDirectory(pathOverride: String? = null) {
        val serial = activeSerialProvider() ?: return
        val path = pathOverride ?: _state.value.currentPath
        val runAs = _state.value.sandboxPackageInput
        scope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            fileService.listDirectory(serial, path, runAs)
                .onSuccess { list ->
                    _state.update {
                        it.copy(
                            currentPath = RemotePathParser.normalizeRemotePath(path),
                            entries = list,
                            isLoading = false,
                            errorMessage = null
                        )
                    }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(entries = emptyList(), isLoading = false, errorMessage = e.message ?: "无法读取该目录")
                    }
                }
        }
    }

    fun pickAndUploadToCurrentDir(directories: Boolean) {
        val title = when {
            directories -> "选择要上传的本地目录"
            DesktopDialogs.usesWindowsFileDialogs -> "选择要上传的本地文件"
            else -> "选择要上传的本地文件或目录"
        }
        val picked = DesktopDialogs.pickFilesOrDirectoriesForUpload(title, directories)
        if (picked.isNotEmpty()) uploadLocalFiles(picked)
    }

    fun uploadLocalFiles(localFiles: List<File>) {
        val serial = activeSerialProvider() ?: return notifications.show("请先选择一台在线设备再上传文件", isError = true)
        val destDir = _state.value.currentPath
        val runAs = _state.value.sandboxPackageInput

        scope.launch {
            _state.update { it.copy(isTransferring = true, transferStatusText = "正在通过 ADB Sync 上传 ${localFiles.size} 个项目至 $destDir ...") }
            fileService.uploadFilesToDevice(serial, localFiles, destDir, runAs) { prog ->
                _state.update { s -> s.copy(transferStatusText = prog) }
            }.onSuccess { msg ->
                _state.update { it.copy(isTransferring = false, transferStatusText = "") }
                notifications.show(msg)
                refreshDirectory(destDir)
            }.onFailure { e ->
                _state.update { it.copy(isTransferring = false, transferStatusText = "") }
                notifications.show(e.message ?: "ADB 上传文件失败", isError = true)
            }
        }
    }

    fun downloadEntry(entry: DeviceFileEntry) {
        val serial = activeSerialProvider() ?: return
        val localDir = DesktopDialogs.pickDirectory("选择电脑本地保存目录 — 通过 ADB 从手机拉取文件") ?: return
        val runAs = _state.value.sandboxPackageInput

        scope.launch {
            _state.update { it.copy(isTransferring = true, transferStatusText = "正在通过 ADB Sync 下载 ${entry.name} ...") }
            fileService.downloadEntryFromDevice(serial, entry, localDir, runAs) { prog ->
                _state.update { s -> s.copy(transferStatusText = prog) }
            }.onSuccess { saved ->
                _state.update { it.copy(isTransferring = false, transferStatusText = "") }
                notifications.show("已通过 ADB 下载至: ${saved.absolutePath}")
                runCatching { if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(localDir) }
            }.onFailure { e ->
                _state.update { it.copy(isTransferring = false, transferStatusText = "") }
                notifications.show(e.message ?: "ADB 下载失败", isError = true)
            }
        }
    }

    fun previewTextFile(entry: DeviceFileEntry) {
        val serial = activeSerialProvider() ?: return
        val runAs = _state.value.sandboxPackageInput
        scope.launch {
            _state.update { it.copy(isTransferring = true, transferStatusText = "正在通过 ADB 读取文件预览 ${entry.name} ...") }
            fileService.readRemoteTextPreview(serial, entry, runAs)
                .onSuccess { text ->
                    _state.update { it.copy(isTransferring = false, transferStatusText = "", previewTitle = entry.fullPath, previewContent = text) }
                }
                .onFailure { e ->
                    _state.update { it.copy(isTransferring = false, transferStatusText = "") }
                    notifications.show(e.message ?: "读取预览失败", isError = true)
                }
        }
    }

    fun closePreview() {
        _state.update { it.copy(previewTitle = null, previewContent = null) }
    }

    fun createFolder(folderName: String) {
        val serial = activeSerialProvider() ?: return
        val parent = _state.value.currentPath
        val runAs = _state.value.sandboxPackageInput
        scope.launch {
            fileService.createRemoteDirectory(serial, parent, folderName, runAs)
                .onSuccess { notifications.show("已新建文件夹: $folderName"); refreshDirectory(parent) }
                .onFailure { e -> notifications.show(e.message ?: "新建文件夹失败", isError = true) }
        }
    }

    fun deleteEntry(entry: DeviceFileEntry) {
        val serial = activeSerialProvider() ?: return
        val runAs = _state.value.sandboxPackageInput
        scope.launch {
            fileService.deleteRemoteEntry(serial, entry, runAs)
                .onSuccess { notifications.show("已删除: ${entry.name}"); refreshDirectory() }
                .onFailure { e -> notifications.show(e.message ?: "删除失败", isError = true) }
        }
    }
}
