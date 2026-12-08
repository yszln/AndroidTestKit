package com.yszln.android.androidkit.logcat.service

import com.yszln.android.androidkit.core.model.PackageIndexEntry
import com.yszln.android.androidkit.core.service.NotificationCenter
import com.yszln.android.androidkit.core.service.PackageIndexService
import com.yszln.android.androidkit.core.ui.DesktopDialogs
import com.yszln.android.androidkit.logcat.model.LogcatEntry
import com.yszln.android.androidkit.logcat.model.LogcatFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class LogcatUiState(
    val filter: LogcatFilter = LogcatFilter(),
    val isPaused: Boolean = false,
    val packageIndex: List<PackageIndexEntry> = emptyList(),
    val isLoadingPackageIndex: Boolean = false
)

class LogcatController(
    private val scope: CoroutineScope,
    private val logcatService: LogcatService,
    private val notifications: NotificationCenter,
    private val packageIndexService: PackageIndexService? = null,
    private val activeSerialProvider: () -> String?
) {
    private val _state = MutableStateFlow(LogcatUiState())
    val state: StateFlow<LogcatUiState> = _state.asStateFlow()

    val entries: StateFlow<List<LogcatEntry>> = logcatService.entries
    val isStreaming: StateFlow<Boolean> = logcatService.isStreaming
    val resolvedPids: StateFlow<Set<String>> = logcatService.resolvedPackagePids

    private var indexJob: Job? = null
    private var lastIndexSerial: String = ""
    private var lastIndexFetchMs: Long = 0L

    fun startForActiveDevice() {
        val serial = activeSerialProvider() ?: run {
            notifications.show("请先连接并选择一台在线设备", isError = true)
            return
        }
        _state.update { it.copy(isPaused = false) }
        logcatService.startStreaming(serial, _state.value.filter.packageNameFilter)
        refreshPackageIndex(force = false)
    }

    fun refreshPackageIndex(force: Boolean = false) {
        val service = packageIndexService ?: return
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
            service.loadPackageIndex(serial)
                .onSuccess { list ->
                    lastIndexSerial = serial
                    lastIndexFetchMs = System.currentTimeMillis()
                    _state.update { it.copy(packageIndex = list, isLoadingPackageIndex = false) }
                }
                .onFailure {
                    _state.update { it.copy(isLoadingPackageIndex = false) }
                }
        }
    }

    fun togglePause() {
        val next = !_state.value.isPaused
        _state.update { it.copy(isPaused = next) }
        logcatService.setPaused(next)
    }

    fun stop() {
        _state.update { it.copy(isPaused = false) }
        logcatService.stopStreaming(clearEntries = false)
    }

    fun clearLocal() = logcatService.clearLocalEntries()

    fun clearDeviceBuffer() {
        val serial = activeSerialProvider() ?: return
        scope.launch {
            logcatService.clearDeviceLogcatBuffer(serial)
                .onSuccess { notifications.show("已清空手机 Logcat 缓冲区") }
                .onFailure { notifications.show(it.message ?: "清空日志缓冲失败", isError = true) }
        }
    }

    fun updateFilter(transform: (LogcatFilter) -> LogcatFilter) {
        val prevPkg = _state.value.filter.packageNameFilter
        _state.update { it.copy(filter = transform(it.filter)) }
        val nextPkg = _state.value.filter.packageNameFilter
        val serial = activeSerialProvider()
        if (prevPkg != nextPkg && serial != null && isStreaming.value) {
            logcatService.updateMonitoredPackage(serial, nextPkg)
        }
    }

    fun exportFilteredLogs(entriesToSave: List<LogcatEntry>) {
        if (entriesToSave.isEmpty()) return
        val ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
        val saveFile = DesktopDialogs.pickSaveFile("导出 Logcat 日志文件", "logcat_$ts.log") ?: return
        scope.launch {
            logcatService.exportEntriesToFile(entriesToSave, saveFile)
                .onSuccess { out -> notifications.show("日志已导出至: ${out.absolutePath}") }
                .onFailure { e -> notifications.show(e.message ?: "导出日志失败", isError = true) }
        }
    }

    fun dispose() = logcatService.stopStreaming(clearEntries = false)
}
