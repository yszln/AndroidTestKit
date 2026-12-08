package com.yszln.android.androidkit.toolbox.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.device.service.AdbDeviceService
import java.io.File

class AppControlService(
    private val adbDeviceService: AdbDeviceService,
    private val executor: ProcessExecutor,
    private val logBus: LogBus
) {
    suspend fun uninstallPackage(serial: String, packageName: String, keepData: Boolean = false): Result<String> = runCatching {
        val adb = adbDeviceService.requireAdb()
        val pkg = packageName.trim()
        require(pkg.isNotEmpty()) { "请输入要卸载的应用包名" }
        val cmd = buildList {
            add(adb); add("-s"); add(serial); add("uninstall")
            if (keepData) add("-k")
            add(pkg)
        }
        logBus.command("ADB", cmd)
        val res = executor.execute(cmd, timeoutMs = 25_000L)
        val out = res.combinedOutput
        if (!res.isSuccess || !out.contains("Success", ignoreCase = true)) {
            val hint = if (out.contains("DELETE_FAILED_INTERNAL_ERROR", true)) {
                "卸载失败：应用未安装或为不可卸载系统应用 ($out)"
            } else "卸载失败: $out"
            logBus.error("ADB", hint)
            error(hint)
        }
        logBus.success("ADB", "[$serial] 已卸载 $pkg")
        out
    }

    suspend fun clearAppData(serial: String, packageName: String): Result<String> = runCatching {
        val adb = adbDeviceService.requireAdb()
        val pkg = packageName.trim()
        require(pkg.isNotEmpty()) { "请输入应用包名" }
        val cmd = listOf(adb, "-s", serial, "shell", "pm", "clear", pkg)
        logBus.command("ADB", cmd)
        val res = executor.execute(cmd, timeoutMs = 15_000L)
        val out = res.combinedOutput
        if (!res.isSuccess || !out.contains("Success", ignoreCase = true)) {
            logBus.error("ADB", "清除应用数据失败: $out")
            error("清除数据失败（请确认应用已安装）: $out")
        }
        logBus.success("ADB", "[$serial] 已清空应用数据与缓存: $pkg")
        out
    }

    suspend fun forceStopApp(serial: String, packageName: String): Result<String> = runCatching {
        val adb = adbDeviceService.requireAdb()
        val pkg = packageName.trim()
        require(pkg.isNotEmpty()) { "请输入应用包名" }
        val cmd = listOf(adb, "-s", serial, "shell", "am", "force-stop", pkg)
        logBus.command("ADB", cmd)
        val res = executor.execute(cmd, timeoutMs = 10_000L)
        if (!res.isSuccess) error("强行停止失败: ${res.combinedOutput}")
        logBus.success("ADB", "[$serial] 已强行停止应用: $pkg")
        "已强行停止 $pkg"
    }

    suspend fun launchApp(serial: String, packageName: String): Result<String> = runCatching {
        val adb = adbDeviceService.requireAdb()
        val pkg = packageName.trim()
        require(pkg.isNotEmpty()) { "请输入应用包名" }

        val resolveRes = executor.execute(
            listOf(adb, "-s", serial, "shell", "cmd package resolve-activity --brief -c android.intent.category.LAUNCHER $pkg"),
            timeoutMs = 8_000L
        )
        val component = resolveRes.stdout.lineSequence()
            .map { it.trim() }
            .lastOrNull { it.contains("/") && !it.startsWith("priority=") }

        if (component != null) {
            val startCmd = listOf(adb, "-s", serial, "shell", "am", "start", "-n", component)
            logBus.command("ADB", startCmd)
            val startRes = executor.execute(startCmd, timeoutMs = 10_000L)
            if (startRes.isSuccess && !startRes.combinedOutput.contains("Error:", true)) {
                logBus.success("ADB", "[$serial] 已启动应用: $component")
                return@runCatching startRes.combinedOutput
            }
        }

        val monkeyCmd = listOf(adb, "-s", serial, "shell", "monkey", "-p", pkg, "-c", "android.intent.category.LAUNCHER", "1")
        logBus.command("ADB", monkeyCmd)
        val res = executor.execute(monkeyCmd, timeoutMs = 10_000L)
        if (!res.isSuccess || res.combinedOutput.contains("No activities found", true)) {
            error("无法启动应用 $pkg（可能无桌面入口或尚未安装）")
        }
        logBus.success("ADB", "[$serial] 已启动应用: $pkg")
        res.combinedOutput
    }

    suspend fun openAppDetailsSettings(serial: String, packageName: String): Result<String> = runCatching {
        val adb = adbDeviceService.requireAdb()
        val pkg = packageName.trim()
        require(pkg.isNotEmpty()) { "请输入应用包名" }
        val cmd = listOf(adb, "-s", serial, "shell", "am", "start", "-a", "android.settings.APPLICATION_DETAILS_SETTINGS", "-d", "package:$pkg")
        logBus.command("ADB", cmd)
        val res = executor.execute(cmd, timeoutMs = 10_000L)
        if (!res.isSuccess) error("打开应用详情页失败: ${res.combinedOutput}")
        logBus.success("ADB", "[$serial] 已在手机端打开 $pkg 系统应用详情页")
        res.combinedOutput
    }

    suspend fun captureScreenshot(serial: String, outputFile: File): Result<File> = runCatching {
        val adb = adbDeviceService.requireAdb()
        val cmd = listOf(adb, "-s", serial, "exec-out", "screencap", "-p")
        logBus.command("ADB", cmd)
        val res = executor.executeBinaryToFile(cmd, outputFile, timeoutMs = 20_000L)
        if (!res.isSuccess || !outputFile.exists() || outputFile.length() < 1024L) {
            outputFile.delete()
            error("截图失败: ${res.stderr.ifBlank { "生成图像为空" }}")
        }
        logBus.success("ADB", "[$serial] 截图已保存至: ${outputFile.absolutePath}")
        outputFile
    }

    /** 通过 adb input keyevent 向设备发送物理按键（主窗口无镜像会话时使用）。 */
    suspend fun sendKeyEvent(serial: String, keyCode: Int): Result<Unit> = runCatching {
        val adb = adbDeviceService.requireAdb()
        val res = executor.execute(listOf(adb, "-s", serial, "shell", "input", "keyevent", keyCode.toString()), timeoutMs = 5_000L)
        if (!res.isSuccess) error("发送按键失败: ${res.combinedOutput}")
    }

    suspend fun rebootDevice(serial: String, mode: String = ""): Result<Unit> = runCatching {
        val adb = adbDeviceService.requireAdb()
        val cmd = buildList {
            add(adb); add("-s"); add(serial); add("reboot")
            if (mode.isNotBlank()) add(mode)
        }
        logBus.command("ADB", cmd)
        val res = executor.execute(cmd, timeoutMs = 10_000L)
        if (!res.isSuccess) error("重启指令执行失败: ${res.combinedOutput}")
        logBus.success("ADB", "[$serial] 已发送重启指令 ${mode.ifBlank { "(正常重启)" }}")
    }
}
