package com.yszln.android.androidkit.logcat.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.logcat.model.LogcatEntry
import com.yszln.android.androidkit.environment.service.SdkToolLocator
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.concurrent.atomic.AtomicLong

class LogcatService(
    private val toolLocator: SdkToolLocator,
    private val executor: ProcessExecutor,
    private val logBus: LogBus,
    private val maxBufferEntries: Int = 5000
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val idCounter = AtomicLong(0L)

    private val _entries = MutableStateFlow<List<LogcatEntry>>(emptyList())
    val entries: StateFlow<List<LogcatEntry>> = _entries.asStateFlow()

    private val _isStreaming = MutableStateFlow(false)
    val isStreaming: StateFlow<Boolean> = _isStreaming.asStateFlow()

    private val _activeDeviceSerial = MutableStateFlow<String?>(null)
    val activeDeviceSerial: StateFlow<String?> = _activeDeviceSerial.asStateFlow()

    private val _resolvedPackagePids = MutableStateFlow<Set<String>>(emptySet())
    val resolvedPackagePids: StateFlow<Set<String>> = _resolvedPackagePids.asStateFlow()

    private var streamJob: Job? = null
    private var pidMonitorJob: Job? = null
    @Volatile
    private var currentProcess: Process? = null
    @Volatile
    private var isPaused: Boolean = false

    fun startStreaming(deviceSerial: String, monitoredPackage: String = "") {
        val adb = toolLocator.resolveAdbExecutable() ?: run {
            logBus.error("Logcat", "未检测到 adb，无法启动 Logcat")
            return
        }

        if (_isStreaming.value && _activeDeviceSerial.value == deviceSerial) {
            isPaused = false
            updateMonitoredPackage(deviceSerial, monitoredPackage)
            return
        }

        stopStreaming(clearEntries = _activeDeviceSerial.value != deviceSerial)
        _activeDeviceSerial.value = deviceSerial
        isPaused = false
        _isStreaming.value = true
        updateMonitoredPackage(deviceSerial, monitoredPackage)

        streamJob = scope.launch {
            val cmd = listOf(adb, "-s", deviceSerial, "logcat", "-v", "threadtime", "-T", "600")
            logBus.command("Logcat", cmd)

            val process = try {
                ProcessBuilder(cmd).redirectErrorStream(true).start()
            } catch (e: Exception) {
                logBus.error("Logcat", "启动 Logcat 失败: ${e.message}")
                _isStreaming.value = false
                return@launch
            }
            currentProcess = process

            val pendingBatch = ArrayList<LogcatEntry>(128)
            var lastFlushMs = System.currentTimeMillis()

            fun flushBatch() {
                if (pendingBatch.isEmpty()) return
                val toAdd = pendingBatch.toList()
                pendingBatch.clear()
                lastFlushMs = System.currentTimeMillis()
                _entries.update { existing ->
                    val combined = existing + toAdd
                    if (combined.size > maxBufferEntries) combined.takeLast(maxBufferEntries) else combined
                }
            }

            try {
                process.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    while (isActive) {
                        val line = reader.readLine() ?: break
                        if (isPaused || line.isBlank() || line.startsWith("--------- beginning of")) continue
                        pendingBatch.add(LogcatLineParser.parseThreadtimeLine(idCounter.incrementAndGet(), line))
                        val now = System.currentTimeMillis()
                        if (pendingBatch.size >= 80 || now - lastFlushMs >= 90L || !reader.ready()) flushBatch()
                    }
                }
                flushBatch()
            } catch (_: Exception) {
            } finally {
                if (process.isAlive) process.destroyForcibly()
                if (currentProcess === process) {
                    currentProcess = null
                    _isStreaming.value = false
                }
            }
        }
    }

    fun updateMonitoredPackage(deviceSerial: String, packageName: String) {
        pidMonitorJob?.cancel()
        val pkg = packageName.trim()
        if (pkg.isEmpty()) {
            _resolvedPackagePids.value = emptySet()
            return
        }
        pidMonitorJob = scope.launch {
            while (isActive && _isStreaming.value) {
                val adb = toolLocator.resolveAdbExecutable() ?: break
                val res = executor.execute(
                    listOf(adb, "-s", deviceSerial, "shell", "pidof $pkg 2>/dev/null || ps -A 2>/dev/null | grep '$pkg'"),
                    timeoutMs = 4_000L
                )
                if (res.isSuccess && res.stdout.isNotBlank()) {
                    val pids = LogcatLineParser.parsePidsOutput(res.stdout, pkg)
                    if (pids.isNotEmpty()) {
                        _resolvedPackagePids.update { prev -> (prev + pids).toList().takeLast(12).toSet() }
                    }
                }
                delay(2_500L)
            }
        }
    }

    fun setPaused(paused: Boolean) { isPaused = paused }

    fun stopStreaming(clearEntries: Boolean = false) {
        streamJob?.cancel(); streamJob = null
        pidMonitorJob?.cancel(); pidMonitorJob = null
        currentProcess?.let { runCatching { it.destroyForcibly() } }
        currentProcess = null
        _isStreaming.value = false
        if (clearEntries) {
            _entries.value = emptyList()
            _resolvedPackagePids.value = emptySet()
        }
    }

    fun clearLocalEntries() { _entries.value = emptyList() }

    fun dispose() {
        stopStreaming(clearEntries = true)
        scope.cancel()
    }

    suspend fun clearDeviceLogcatBuffer(deviceSerial: String): Result<Unit> = runCatching {
        val adb = toolLocator.resolveAdbExecutable() ?: error("未检测到 adb")
        val cmd = listOf(adb, "-s", deviceSerial, "logcat", "-c")
        logBus.command("Logcat", cmd)
        executor.execute(cmd, timeoutMs = 8_000L)
        _entries.value = emptyList()
        logBus.info("Logcat", "已清空设备 [$deviceSerial] 的系统 Logcat 缓冲区")
    }

    suspend fun exportEntriesToFile(entriesToExport: List<LogcatEntry>, outputFile: File): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                outputFile.parentFile?.mkdirs()
                outputFile.bufferedWriter(Charsets.UTF_8).use { writer ->
                    entriesToExport.forEach { writer.write(it.rawLine); writer.newLine() }
                }
                logBus.success("Logcat", "已导出 ${entriesToExport.size} 条日志至: ${outputFile.absolutePath}")
                outputFile
            }
        }
}
