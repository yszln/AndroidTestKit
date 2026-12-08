package com.yszln.android.androidkit.device.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.ProcessExecutor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class DeviceCommand(val label: String, val args: List<String>) {
    PROPERTIES("系统属性", listOf("shell", "getprop")),
    BATTERY("电池状态", listOf("shell", "dumpsys", "battery")),
    STORAGE("存储空间", listOf("shell", "df", "-h")),
    MEMORY("内存信息", listOf("shell", "cat", "/proc/meminfo")),
    PACKAGES("第三方应用", listOf("shell", "pm", "list", "packages", "-3")),
    NETWORK("网络地址", listOf("shell", "ip", "addr"))
}

internal class DeviceCommandService(
    private val requireAdb: () -> String,
    private val executor: ProcessExecutor,
    private val log: LogBus
) {
    suspend fun execute(serial: String, action: DeviceCommand): String {
        val command = listOf(requireAdb(), "-s", serial) + action.args
        log.command("ADB", command)
        val result = executor.execute(command, timeoutMs = 15_000)
        if (result.timedOut) error("ADB 命令超时")
        check(result.isSuccess) { result.combinedOutput.ifBlank { "ADB 命令失败 (${result.exitCode})" } }
        return result.combinedOutput.take(64 * 1024).ifBlank { "命令执行完成，无输出。" }
    }
}

internal data class DeviceCommandOutput(val serial: String, val title: String, val text: String? = null)

internal class DeviceCommandController(private val scope: CoroutineScope, private val service: DeviceCommandService) {
    private val output = MutableStateFlow<DeviceCommandOutput?>(null)
    val state = output.asStateFlow()
    private var job: Job? = null

    fun run(serial: String, action: DeviceCommand) {
        close()
        val pending = DeviceCommandOutput(serial, action.label)
        output.value = pending
        job = scope.launch {
            val text = try {
                service.execute(serial, action)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.message ?: "ADB 命令执行失败"
            }
            output.compareAndSet(pending, pending.copy(text = text))
        }
    }

    fun close() {
        job?.cancel()
        output.value = null
    }
}
