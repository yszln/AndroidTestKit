package com.yszln.android.androidkit.toolbox.service

import com.yszln.android.androidkit.core.service.NotificationCenter
import com.yszln.android.androidkit.device.model.AdbDevice
import kotlinx.coroutines.CoroutineScope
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

enum class ScreenRecordPhase { IDLE, RECORDING, SAVING }

data class ScreenRecordUiState(
    val serial: String? = null,
    val phase: ScreenRecordPhase = ScreenRecordPhase.IDLE,
    val elapsedSeconds: Int = 0
)

/** 同一时间只录制一台设备；点击一次开始，再点一次停止并保存。 */
class ScreenRecordController(
    private val scope: CoroutineScope,
    private val service: ScreenRecordService,
    private val notifications: NotificationCenter,
    private val outputDir: () -> File = ::defaultOutputDir,
    private val openFolder: (File) -> Unit = ::openInFileManager,
    private val minStopDelayMs: Long = 1_500L
) {
    private val _state = MutableStateFlow(ScreenRecordUiState())
    val state: StateFlow<ScreenRecordUiState> = _state.asStateFlow()

    @Volatile
    private var startedAtMs = 0L

    fun toggle(device: AdbDevice) {
        when (_state.value.phase) {
            ScreenRecordPhase.IDLE -> start(device)
            ScreenRecordPhase.RECORDING -> if (_state.value.serial == device.serial) stop()
            ScreenRecordPhase.SAVING -> Unit
        }
    }

    private fun start(device: AdbDevice) {
        if (!device.isOnline) {
            notifications.show("设备不在线，无法录屏", isError = true)
            return
        }
        val serial = device.serial
        startedAtMs = System.currentTimeMillis()
        _state.value = ScreenRecordUiState(serial, ScreenRecordPhase.RECORDING)

        val ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
        val safeName = device.displayName.replace(Regex("""[^\w\u4e00-\u9fa5\-]+"""), "_")
        val file = File(outputDir(), "${safeName}_$ts.mp4")

        scope.launch {
            val ticker = launch {
                while (true) {
                    delay(1_000L)
                    val seconds = ((System.currentTimeMillis() - startedAtMs) / 1_000L).toInt()
                    _state.update { it.copy(elapsedSeconds = seconds) }
                }
            }
            val result = service.record(serial, file)
            ticker.cancel()
            _state.value = ScreenRecordUiState()
            result
                .onSuccess {
                    notifications.show("录屏已保存至: ${it.absolutePath}")
                    runCatching { it.parentFile?.let(openFolder) }
                }
                .onFailure { notifications.show(it.message ?: "录屏失败", isError = true) }
        }
    }

    private fun stop() {
        val serial = _state.value.serial ?: return
        _state.update { it.copy(phase = ScreenRecordPhase.SAVING) }
        scope.launch {
            // 刚启动时手机端 screenrecord 可能还没起来，稍等再发停止信号。
            val wait = minStopDelayMs - (System.currentTimeMillis() - startedAtMs)
            if (wait > 0) delay(wait)
            if (!service.requestStop(serial)) {
                notifications.show("停止录屏失败，将在 ${ScreenRecordService.MAX_SECONDS} 秒上限后自动结束", isError = true)
            }
        }
    }

    private companion object {
        fun defaultOutputDir(): File {
            val home = File(System.getProperty("user.home"))
            val desktop = File(home, "Desktop")
            return File(if (desktop.isDirectory) desktop else home, "AndroidKit-Recordings")
        }

        fun openInFileManager(dir: File) {
            if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(dir)
        }
    }
}
