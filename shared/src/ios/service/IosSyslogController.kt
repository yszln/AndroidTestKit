package com.yszln.android.androidkit.ios.service

import com.yszln.android.androidkit.core.service.NotificationCenter
import com.yszln.android.androidkit.ios.model.IosLogEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class IosSyslogUiState(
    val udid: String? = null,
    val isRunning: Boolean = false,
    val entries: List<IosLogEntry> = emptyList(),
    val filter: String = ""
) {
    val visibleEntries: List<IosLogEntry>
        get() = if (filter.isBlank()) entries else entries.filter { it.raw.contains(filter, ignoreCase = true) }
}

/** iOS 系统日志（`syslog live`）：行先入队，按固定节拍批量刷新状态，避免高频日志拖垮界面。 */
class IosSyslogController(
    private val scope: CoroutineScope,
    private val service: IosDeviceService,
    private val notifications: NotificationCenter,
    private val maxEntries: Int = 5_000,
    private val flushIntervalMs: Long = 150L
) {
    private val _state = MutableStateFlow(IosSyslogUiState())
    val state: StateFlow<IosSyslogUiState> = _state.asStateFlow()

    private var streamJob: Job? = null
    private var flushJob: Job? = null

    fun start(udid: String) {
        stop()
        val queue = Channel<String>(Channel.UNLIMITED)
        _state.update { it.copy(udid = udid, isRunning = true) }

        flushJob = scope.launch {
            while (isActive) {
                val first = queue.receiveCatching().getOrNull() ?: break
                val batch = ArrayList<String>(64)
                batch.add(first)
                delay(flushIntervalMs)
                while (batch.size < MAX_BATCH) {
                    batch.add(queue.tryReceive().getOrNull() ?: break)
                }
                appendLines(batch)
            }
        }
        streamJob = scope.launch {
            val result = service.streamSyslog(udid) { line -> if (line.isNotBlank()) queue.trySend(line) }
            queue.close()
            _state.update { it.copy(isRunning = false) }
            if (!result.isSuccess && isActive && !result.timedOut) {
                notifications.show("iOS 日志已中断：${IosOutputParser.summarizeError(result.combinedOutput).ifBlank { "退出码 ${result.exitCode}" }}", isError = true)
            }
        }
    }

    fun stop() {
        streamJob?.cancel()
        flushJob?.cancel()
        streamJob = null
        flushJob = null
        _state.update { it.copy(isRunning = false) }
    }

    fun clear() = _state.update { it.copy(entries = emptyList()) }

    fun setFilter(text: String) = _state.update { it.copy(filter = text) }

    internal fun appendLines(lines: List<String>) {
        val parsed = lines.map(IosOutputParser::parseSyslogLine)
        _state.update { s ->
            val merged = s.entries + parsed
            s.copy(entries = if (merged.size > maxEntries) merged.takeLast(maxEntries) else merged)
        }
    }

    fun dispose() = stop()

    private companion object {
        const val MAX_BATCH = 2_000
    }
}
