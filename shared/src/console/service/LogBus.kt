package com.yszln.android.androidkit.console.service

import com.yszln.android.androidkit.console.model.CommandLogEntry
import com.yszln.android.androidkit.console.model.LogLevel
import com.yszln.android.androidkit.core.service.ProcessExecutor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicLong

class LogBus(private val maxEntries: Int = 500) {
    private val counter = AtomicLong(0L)
    private val formatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")

    private val _logs = MutableStateFlow<List<CommandLogEntry>>(emptyList())
    val logs: StateFlow<List<CommandLogEntry>> = _logs.asStateFlow()

    fun log(level: LogLevel, tag: String, message: String) {
        val clean = message.trim()
        if (clean.isEmpty()) return
        val entry = CommandLogEntry(
            id = counter.incrementAndGet(),
            timestamp = LocalTime.now().format(formatter),
            level = level,
            tag = tag,
            message = clean
        )
        _logs.update { current ->
            val next = current + entry
            if (next.size > maxEntries) next.takeLast(maxEntries) else next
        }
    }

    fun info(tag: String, message: String) = log(LogLevel.INFO, tag, message)
    fun command(tag: String, command: List<String>) =
        log(LogLevel.COMMAND, tag, "$ ${ProcessExecutor.maskSensitiveArgs(command)}")
    fun success(tag: String, message: String) = log(LogLevel.SUCCESS, tag, message)
    fun warn(tag: String, message: String) = log(LogLevel.WARNING, tag, message)
    fun error(tag: String, message: String) = log(LogLevel.ERROR, tag, message)

    fun clear() {
        _logs.value = emptyList()
    }
}
