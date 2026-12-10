package com.yszln.android.androidkit.ios.service

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.NotificationCenter
import com.yszln.android.androidkit.ios.model.IosBridgeEvent
import com.yszln.android.androidkit.ios.model.IosDevice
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
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import org.jetbrains.skia.Image as SkiaImage

data class IosMirrorUiState(
    val running: Boolean = false,
    val mode: String = "",
    /** 设备上 WebDriverAgent 是否可用；只有可用时才能点按、滑动、按键与输入。 */
    val wdaAvailable: Boolean = false,
    val frameWidth: Int = 0,
    val frameHeight: Int = 0,
    val fps: Int = 8,
    val scalePercent: Int = 50,
    val error: String? = null,
    val isRecording: Boolean = false,
    val isStartingWda: Boolean = false,
    val statusText: String = ""
)

/**
 * iOS 屏幕镜像：驱动常驻的 `ios_bridge.py`。
 * 画面来自 DVT 截图（无需额外安装，需开发者模式）或 WebDriverAgent 截图；触控需要设备上运行 WebDriverAgent。
 * iOS 没有官方的输入注入通道，这是不装 WDA 时只能「查看」的原因。
 */
class IosMirrorController(
    private val scope: CoroutineScope,
    private val launcher: IosProcessLauncher,
    private val locator: IosToolLocator,
    private val deviceService: IosDeviceService,
    private val notifications: NotificationCenter,
    private val logBus: LogBus,
    private val outputDir: () -> File = {
        val desktop = File(System.getProperty("user.home"), "Desktop")
        File(if (desktop.isDirectory) desktop else File(System.getProperty("user.home")), "AndroidKit-Screenshots")
    },
    private val openFolder: (File) -> Unit = {},
    private val decode: (ByteArray) -> ImageBitmap? = { bytes ->
        runCatching { SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
    }
) {
    private val _state = MutableStateFlow(IosMirrorUiState())
    val state: StateFlow<IosMirrorUiState> = _state.asStateFlow()

    private val _frame = MutableStateFlow<ImageBitmap?>(null)
    val frame: StateFlow<ImageBitmap?> = _frame.asStateFlow()

    private var handle: IosProcessHandle? = null
    private var readerJob: Job? = null
    private var device: IosDevice? = null
    private var mountAttempted = false

    @Synchronized
    fun start(target: IosDevice) {
        if (!target.isOnline) return
        if (handle?.isAlive == true && device?.udid == target.udid) return
        stopInternal()
        device = target
        mountAttempted = false
        val s = _state.value
        val command = runCatching {
            locator.bridgeCommand(
                "--udid", target.udid,
                "--fps", s.fps.toString(),
                "--scale", (s.scalePercent / 100.0).toString()
            )
        }.getOrElse {
            _state.update { st -> st.copy(error = it.message) }
            return
        }
        val proc = runCatching { launcher.launch(command) }.getOrElse {
            _state.update { st -> st.copy(error = "无法启动屏幕桥：${it.message}") }
            return
        }
        handle = proc
        _state.update { it.copy(running = true, error = null, mode = "", statusText = "正在连接设备...", isRecording = false, wdaAvailable = false) }
        readerJob = scope.launch(Dispatchers.IO) {
            try {
                IosBridgeProtocol.readLoop(proc.stdout, ::onFrame, ::onEvent)
            } catch (e: Exception) {
                logBus.warn("iOS", "屏幕桥读取中断: ${e.message}")
            }
            val tail = proc.stderrTail().lines().lastOrNull { it.isNotBlank() }.orEmpty()
            _state.update {
                if (handle === proc) it.copy(running = false, isRecording = false, statusText = "", error = it.error ?: tail.ifBlank { "屏幕桥已退出" }) else it
            }
        }
    }

    @Synchronized
    fun stop() {
        stopInternal()
        _state.update { it.copy(running = false, isRecording = false, statusText = "", error = null) }
        _frame.value = null
    }

    private fun stopInternal() {
        val proc = handle ?: return
        handle = null
        runCatching { proc.writeLine(IosBridgeProtocol.command("quit")) }
        readerJob?.cancel()
        readerJob = null
        // 优雅退出可能要等待录屏收尾，放到后台线程避免卡住界面
        scope.launch(Dispatchers.IO) { runCatching { proc.close(graceMs = 4_000L) } }
    }

    private fun onFrame(jpeg: ByteArray) {
        val bitmap = decode(jpeg) ?: return
        _frame.value = bitmap
        _state.update {
            if (it.frameWidth == bitmap.width && it.frameHeight == bitmap.height && it.error == null && it.statusText.isEmpty()) it
            else it.copy(frameWidth = bitmap.width, frameHeight = bitmap.height, error = null, statusText = "")
        }
    }

    internal fun onEvent(e: IosBridgeEvent) {
        when (e.event) {
            "ready" -> _state.update { it.copy(mode = e.mode, wdaAvailable = e.wda ?: it.wdaAvailable, error = null) }
            "wda" -> _state.update { it.copy(wdaAvailable = e.state == "started" || it.wdaAvailable, isStartingWda = false) }
            "snap" -> {
                notifications.show("已保存截图: ${e.path}")
                File(e.path).parentFile?.let(openFolder)
            }
            "record" -> when (e.state) {
                "started" -> _state.update { it.copy(isRecording = true) }
                "stopped" -> {
                    _state.update { it.copy(isRecording = false) }
                    notifications.show("录屏已保存（${e.frames} 帧）: ${e.path}")
                    File(e.path).parentFile?.let(openFolder)
                }
            }
            "error" -> handleError(e)
        }
    }

    private fun handleError(e: IosBridgeEvent) {
        when (e.code) {
            "dvt" -> {
                _state.update { it.copy(error = e.message, statusText = "") }
                autoMountOnce()
            }
            "command" -> {
                _state.update { it.copy(isStartingWda = false) }
                notifications.show(commandErrorHint(e), isError = true)
            }
            else -> _state.update { it.copy(error = e.message, statusText = "") }
        }
    }

    private fun commandErrorHint(e: IosBridgeEvent): String {
        val needsWda = e.command in setOf("tap", "swipe", "long_press", "press", "type")
        return if (needsWda) "操作失败：设备上没有运行 WebDriverAgent（${e.message}）" else "操作失败：${e.message}"
    }

    /** 开发者镜像未挂载时（常见于 iOS 16 及以下）自动挂载一次，桥会自动重试 DVT。 */
    private fun autoMountOnce() {
        val target = device ?: return
        if (mountAttempted) return
        mountAttempted = true
        scope.launch {
            _state.update { it.copy(statusText = "正在挂载开发者镜像（首次需联网下载）...") }
            deviceService.mountDeveloperImage(target)
                .onSuccess { _state.update { it.copy(statusText = "") } }
                .onFailure {
                    _state.update { st -> st.copy(statusText = "") }
                    notifications.show(it.message ?: "挂载开发者镜像失败", isError = true)
                }
        }
    }

    // ---------- 控制 ----------

    private fun send(line: String): Boolean {
        val proc = handle?.takeIf { it.isAlive } ?: return false
        proc.writeLine(line)
        return true
    }

    fun tap(x: Double, y: Double) = control("tap", "x" to x, "y" to y)

    fun longPress(x: Double, y: Double, seconds: Double = 1.0) = control("long_press", "x" to x, "y" to y, "duration" to seconds)

    fun swipe(x1: Double, y1: Double, x2: Double, y2: Double, seconds: Double = 0.25) =
        control("swipe", "x1" to x1, "y1" to y1, "x2" to x2, "y2" to y2, "duration" to seconds)

    /** 硬件按键：home / volumeUp / volumeDown / lock。 */
    fun pressButton(name: String) = control("press", "name" to name)

    fun typeText(text: String) {
        if (text.isNotEmpty()) control("type", "text" to text)
    }

    private fun control(name: String, vararg fields: Pair<String, Any>) {
        if (!_state.value.wdaAvailable) {
            notifications.show("设备上没有运行 WebDriverAgent，只能查看画面。请先在「屏幕」页安装并启动 WDA", isError = true)
            return
        }
        send(IosBridgeProtocol.command(name, *fields))
    }

    fun setQuality(fps: Int, scalePercent: Int) {
        _state.update { it.copy(fps = fps, scalePercent = scalePercent) }
        send(IosBridgeProtocol.command("set", "fps" to fps, "scale" to scalePercent / 100.0))
    }

    /** 保存当前画面为原始分辨率 PNG。 */
    fun snapshot() {
        val dir = outputDir().apply { mkdirs() }
        val ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
        val safe = (device?.displayName ?: "iOS").replace(Regex("""[^\w\u4e00-\u9fa5\-]+"""), "_")
        if (!send(IosBridgeProtocol.command("snap", "path" to File(dir, "${safe}_$ts.png").absolutePath))) {
            notifications.show("屏幕尚未连接", isError = true)
        }
    }

    fun toggleRecord() {
        if (_state.value.isRecording) {
            send(IosBridgeProtocol.command("record_stop"))
            return
        }
        val dir = outputDir().apply { mkdirs() }
        val ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
        val safe = (device?.displayName ?: "iOS").replace(Regex("""[^\w\u4e00-\u9fa5\-]+"""), "_")
        if (!send(IosBridgeProtocol.command("record_start", "path" to File(dir, "${safe}_$ts.mp4").absolutePath, "fps" to 10))) {
            notifications.show("屏幕尚未连接", isError = true)
        }
    }

    /** 启动设备上已安装的 WebDriverAgent 测试运行器（如 com.facebook.WebDriverAgentRunner.xctrunner）。 */
    fun startWda(runnerBundleId: String) {
        _state.update { it.copy(isStartingWda = true) }
        if (!send(IosBridgeProtocol.command("wda_start", "bundle" to runnerBundleId))) {
            _state.update { it.copy(isStartingWda = false) }
            notifications.show("屏幕尚未连接", isError = true)
        }
    }

    fun dispose() {
        stop()
    }
}
