package com.yszln.android.androidkit.mirror.service

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image as SkiaImage
import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.environment.service.SdkToolLocator
import com.yszln.android.androidkit.filemanager.service.AdbSyncClient
import com.yszln.android.androidkit.filemanager.service.AdbSyncProtocol
import com.yszln.android.androidkit.mirror.model.MirrorConnectionStatus
import com.yszln.android.androidkit.mirror.model.MirrorFrame
import com.yszln.android.androidkit.mirror.model.MirrorQualityPreset
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.*
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import javax.imageio.ImageIO

class DeviceMirrorService(
    private val toolLocator: SdkToolLocator,
    private val executor: ProcessExecutor,
    private val logBus: LogBus,
    private val syncClient: AdbSyncClient = AdbSyncClient(toolLocator, executor, logBus),
    serverHostOverride: String? = null,
    serverPortOverride: Int? = null,
    private val skipAgentProcessSpawn: Boolean = false
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val serverHost: String = serverHostOverride
        ?: System.getenv("ADB_SERVER_SOCKET")?.substringAfter("tcp:", "")?.substringBefore(":", "")
            ?.takeIf { it.isNotBlank() } ?: "127.0.0.1"

    private val serverPort: Int = serverPortOverride
        ?: System.getenv("ANDROID_ADB_SERVER_PORT")?.toIntOrNull()
        ?: System.getenv("ADB_SERVER_SOCKET")?.substringAfterLast(":", "")?.toIntOrNull()
        ?: 5037

    private val _status = MutableStateFlow(MirrorConnectionStatus.IDLE)
    val status: StateFlow<MirrorConnectionStatus> = _status.asStateFlow()

    private val _statusDetail = MutableStateFlow("")
    val statusDetail: StateFlow<String> = _statusDetail.asStateFlow()

    private val _currentFrame = MutableStateFlow<MirrorFrame?>(null)
    val currentFrame: StateFlow<MirrorFrame?> = _currentFrame.asStateFlow()

    private val _fps = MutableStateFlow(0)
    val fps: StateFlow<Int> = _fps.asStateFlow()

    private val _warningMessage = MutableStateFlow<String?>(null)
    val warningMessage: StateFlow<String?> = _warningMessage.asStateFlow()

    var onDeviceClipboardReceived: ((String) -> Unit)? = null

    private var sessionJob: Job? = null
    private var commandChannel: Channel<MirrorCommand>? = null

    @Volatile
    private var activeSocket: Socket? = null

    @Volatile
    private var activeSocketOut: DataOutputStream? = null

    @Volatile
    private var agentProcess: Process? = null

    @Volatile
    private var screenTurnedOffByMirror: Boolean = false

    fun startSession(
        deviceSerial: String,
        preset: MirrorQualityPreset,
        fixedSocketNameForTest: String? = null
    ) {
        stopSession(restoreScreenIfOff = false)
        _currentFrame.value = null
        _warningMessage.value = null
        _status.value = MirrorConnectionStatus.CONNECTING
        _statusDetail.value = "正在向手机部署镜像服务..."

        val cmdChan = Channel<MirrorCommand>(capacity = 256, onBufferOverflow = BufferOverflow.DROP_OLDEST)
        commandChannel = cmdChan

        sessionJob = scope.launch {
            val socketName = fixedSocketNameForTest
                ?: ("akit_mirror_" + UUID.randomUUID().toString().replace("-", "").take(10))

            try {
                if (!skipAgentProcessSpawn) {
                    val adb = toolLocator.resolveAdbExecutable()
                        ?: error("未检测到 adb，请先在「环境与 SDK」中配置 Android SDK")
                    val localAgentJar = extractEmbeddedAgentJar()
                    pushAgentToDevice(adb, deviceSerial, localAgentJar)

                    _statusDetail.value = "正在启动手机端实时投屏引擎..."
                    val agentCmd = listOf(
                        adb, "-s", deviceSerial, "shell",
                        "CLASSPATH=$REMOTE_AGENT_PATH",
                        "app_process", "/",
                        AGENT_MAIN_CLASS,
                        socketName,
                        preset.maxDimension.toString(),
                        preset.jpegQuality.toString(),
                        preset.maxFps.toString()
                    )
                    logBus.command("Mirror", agentCmd)

                    val readyDeferred = CompletableDeferred<Unit>()
                    val proc = ProcessBuilder(agentCmd).redirectErrorStream(true).start()
                    agentProcess = proc

                    launch {
                        runCatching {
                            proc.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                                lines.forEach { line ->
                                    if (line.contains("AKIT_AGENT_READY:")) {
                                        readyDeferred.complete(Unit)
                                    } else if (line.contains("AKIT_AGENT_ERR:")) {
                                        logBus.error("Mirror", "[$deviceSerial] $line")
                                    }
                                }
                            }
                        }
                        if (!readyDeferred.isCompleted) readyDeferred.complete(Unit)
                    }

                    withTimeoutOrNull(2_500L) { readyDeferred.await() }
                }

                _statusDetail.value = "正在建立 ADB 高速通道..."
                val socket = connectMirrorSocketWithRetry(deviceSerial, socketName)
                activeSocket = socket

                val dataIn = DataInputStream(BufferedInputStream(socket.getInputStream(), 131_072))
                val dataOut = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), 16_384))
                activeSocketOut = dataOut

                val deviceSdk = MirrorProtocol.readHandshake(dataIn)
                logBus.success("Mirror", "已连接真机控制通道 [$deviceSerial] (Android API $deviceSdk)")
                _status.value = MirrorConnectionStatus.STREAMING
                _statusDetail.value = ""

                val writerJob = launch {
                    val writeLock = Any()
                    for (cmd in cmdChan) {
                        if (!isActive) break
                        if (cmd is MirrorCommand.ScreenPower) {
                            screenTurnedOffByMirror = (cmd.mode == 0)
                        }
                        runCatching {
                            synchronized(writeLock) {
                                MirrorProtocol.writeCommand(dataOut, cmd)
                            }
                        }.onFailure { break }
                    }
                }

                readIncomingPacketsLoop(dataIn)
                writerJob.cancel()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: EOFException) {
                if (_status.value == MirrorConnectionStatus.STREAMING) {
                    _status.value = MirrorConnectionStatus.DISCONNECTED
                    _statusDetail.value = "真机投屏通道已断开"
                }
            } catch (e: Exception) {
                val msg = e.message ?: "启动真机控制失败"
                logBus.error("Mirror", "[$deviceSerial] $msg")
                _status.value = MirrorConnectionStatus.ERROR
                _statusDetail.value = msg
            } finally {
                _fps.value = 0
                closeActiveResources(restoreScreenIfOff = false)
            }
        }
    }

    fun sendCommand(command: MirrorCommand) {
        commandChannel?.trySend(command)
    }

    fun stopSession(restoreScreenIfOff: Boolean = true) {
        if (restoreScreenIfOff && screenTurnedOffByMirror) {
            activeSocketOut?.let { out ->
                runCatching { MirrorProtocol.writeCommand(out, MirrorCommand.ScreenPower(2)) }
            }
            screenTurnedOffByMirror = false
        }
        sessionJob?.cancel()
        sessionJob = null
        commandChannel?.close()
        commandChannel = null
        closeActiveResources(restoreScreenIfOff = false)
        _fps.value = 0
        if (_status.value == MirrorConnectionStatus.STREAMING || _status.value == MirrorConnectionStatus.CONNECTING) {
            _status.value = MirrorConnectionStatus.IDLE
            _statusDetail.value = ""
        }
    }

    fun dispose() {
        stopSession(restoreScreenIfOff = true)
        scope.cancel()
    }

    private fun closeActiveResources(restoreScreenIfOff: Boolean) {
        if (restoreScreenIfOff && screenTurnedOffByMirror) {
            activeSocketOut?.let { out ->
                runCatching { MirrorProtocol.writeCommand(out, MirrorCommand.ScreenPower(2)) }
            }
            screenTurnedOffByMirror = false
        }
        activeSocketOut = null
        activeSocket?.let { runCatching { it.close() } }
        activeSocket = null
        agentProcess?.let { proc ->
            runCatching { if (proc.isAlive) proc.destroyForcibly() }
        }
        agentProcess = null
    }

    private suspend fun readIncomingPacketsLoop(dataIn: DataInputStream) {
        var framesInWindow = 0
        var windowStartMs = System.currentTimeMillis()

        while (currentCoroutineContext().isActive) {
            val packet = MirrorProtocol.readNextPacket(dataIn)
            when (packet) {
                is MirrorIncomingPacket.FramePacket -> {
                    val bitmap = decodeJpegToImageBitmap(packet.jpegBytes) ?: continue

                    val now = System.currentTimeMillis()
                    _currentFrame.value = MirrorFrame(
                        bitmap = bitmap,
                        logicalWidth = packet.logicalWidth,
                        logicalHeight = packet.logicalHeight,
                        streamWidth = packet.streamWidth,
                        streamHeight = packet.streamHeight,
                        rotation = packet.rotation,
                        frameByteSize = packet.jpegBytes.size,
                        timestampMs = now
                    )

                    framesInWindow++
                    val elapsed = now - windowStartMs
                    if (elapsed >= 1_000L) {
                        _fps.value = ((framesInWindow * 1000L) / elapsed).toInt()
                        framesInWindow = 0
                        windowStartMs = now
                    }
                }

                is MirrorIncomingPacket.ClipboardPacket -> {
                    onDeviceClipboardReceived?.invoke(packet.text)
                }

                is MirrorIncomingPacket.WarningPacket -> {
                    _warningMessage.value = packet.message
                    logBus.info("Mirror", packet.message)
                }
            }
        }
    }

    private suspend fun connectMirrorSocketWithRetry(serial: String, socketName: String): Socket {
        var lastErr: Throwable? = null
        repeat(28) { attempt ->
            val sock = Socket()
            try {
                sock.tcpNoDelay = true
                sock.soTimeout = 0
                sock.connect(InetSocketAddress(serverHost, serverPort), 3_000)
                val out = sock.getOutputStream()
                val input = sock.getInputStream()
                AdbSyncProtocol.sendSmartRequest(out, input, "host:transport:$serial")
                AdbSyncProtocol.sendSmartRequest(out, input, "localabstract:$socketName")
                return sock
            } catch (t: Throwable) {
                lastErr = t
                runCatching { sock.close() }
                if (attempt < 27) delay(90L)
            }
        }
        throw IOException("无法连接手机端投屏通道 ($socketName): ${lastErr?.message}", lastErr)
    }

    private suspend fun pushAgentToDevice(adbPath: String, serial: String, localJar: File) {
        val syncOk = runCatching {
            syncClient.pushFileViaSync(serial, localJar, REMOTE_AGENT_PATH, 0b110_100_100)
        }.isSuccess
        if (!syncOk) {
            val res = executor.execute(
                listOf(adbPath, "-s", serial, "push", localJar.absolutePath, REMOTE_AGENT_PATH),
                timeoutMs = 15_000L
            )
            if (!res.isSuccess) {
                error("推送镜像组件至手机失败: ${res.combinedOutput}")
            }
        }
    }

    companion object {
        const val RESOURCE_AGENT_PATH = "mirror/akit-mirror-agent.jar"
        const val REMOTE_AGENT_PATH = "/data/local/tmp/akit-mirror-agent.jar"
        const val AGENT_MAIN_CLASS = "com.yszln.android.androidkit.agent.MirrorAgent"

        fun decodeJpegToImageBitmap(jpegBytes: ByteArray): ImageBitmap? {
            if (jpegBytes.isEmpty()) return null
            runCatching {
                return SkiaImage.makeFromEncoded(jpegBytes).toComposeImageBitmap()
            }
            return runCatching {
                ImageIO.read(ByteArrayInputStream(jpegBytes))?.toComposeImageBitmap()
            }.getOrNull()
        }

        @Volatile
        private var cachedExtractedJar: File? = null

        @Synchronized
        fun extractEmbeddedAgentJar(): File {
            cachedExtractedJar?.takeIf { it.isFile && it.length() > 1024L }?.let { return it }

            val stream = DeviceMirrorService::class.java.classLoader.getResourceAsStream(RESOURCE_AGENT_PATH)
                ?: Thread.currentThread().contextClassLoader?.getResourceAsStream(RESOURCE_AGENT_PATH)
                ?: error("未找到内置真机镜像组件资源 ($RESOURCE_AGENT_PATH)")

            val outFile = File(System.getProperty("java.io.tmpdir"), "akit-mirror-agent-v1.jar")
            stream.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            }
            cachedExtractedJar = outFile
            return outFile
        }
    }
}
