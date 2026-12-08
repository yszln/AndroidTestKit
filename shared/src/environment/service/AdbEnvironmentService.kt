package com.yszln.android.androidkit.environment.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.ProcessExecutor

/** 管理本机 ADB Server 守护进程生命周期（启动 / 停止 / 重启）。 */
class AdbEnvironmentService(
    private val toolLocator: SdkToolLocator,
    private val executor: ProcessExecutor,
    private val logBus: LogBus
) {
    fun requireAdb(): String {
        return toolLocator.resolveAdbExecutable()
            ?: throw IllegalStateException("未检测到 adb，请在右上角「环境与 SDK」中配置或一键下载 Android SDK")
    }

    suspend fun startServer(): Result<String> = runCatching {
        val adb = requireAdb()
        val cmd = listOf(adb, "start-server")
        logBus.command("ADB", cmd)
        val res = executor.execute(cmd, timeoutMs = 15_000L)
        if (!res.isSuccess) error("启动 ADB 服务失败: ${res.combinedOutput}")
        logBus.success("ADB", "ADB 服务已启动")
        res.combinedOutput.ifBlank { "ADB 服务已启动" }
    }

    suspend fun killServer(): Result<String> = runCatching {
        val adb = requireAdb()
        val cmd = listOf(adb, "kill-server")
        logBus.command("ADB", cmd)
        executor.execute(cmd, timeoutMs = 10_000L)
        logBus.info("ADB", "ADB 服务已停止")
        "ADB 服务已停止"
    }

    suspend fun restartServer(): Result<String> = runCatching {
        val adb = requireAdb()
        logBus.info("ADB", "正在重启 ADB 服务...")
        val killCmd = listOf(adb, "kill-server")
        logBus.command("ADB", killCmd)
        executor.execute(killCmd, timeoutMs = 10_000L)

        val startCmd = listOf(adb, "start-server")
        logBus.command("ADB", startCmd)
        val res = executor.execute(startCmd, timeoutMs = 15_000L)
        if (!res.isSuccess) error("ADB 服务启动失败: ${res.combinedOutput}")
        logBus.success("ADB", "ADB 服务已重启")
        res.combinedOutput.ifBlank { "ADB 服务已重启" }
    }
}
