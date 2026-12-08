package com.yszln.android.androidkit.device.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.environment.service.SdkToolLocator
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

class AdbDeviceService(
    private val toolLocator: SdkToolLocator,
    private val executor: ProcessExecutor,
    private val logBus: LogBus
) {
    fun requireAdb(): String {
        return toolLocator.resolveAdbExecutable()
            ?: throw IllegalStateException("未检测到 adb，请在右上角「环境设置」中配置 Android SDK 根目录")
    }

    suspend fun listDevices(logCommand: Boolean = false): Result<List<AdbDevice>> = runCatching {
        val adb = requireAdb()
        val cmd = listOf(adb, "devices", "-l")
        if (logCommand) logBus.command("ADB", cmd)
        val res = executor.execute(cmd, timeoutMs = 10_000L)
        if (!res.isSuccess) {
            error("获取设备列表失败: ${res.combinedOutput.ifBlank { "exitCode=${res.exitCode}" }}")
        }

        val basicDevices = AdbOutputParser.parseDevicesOutput(res.stdout)
        coroutineScope {
            basicDevices.map { dev ->
                async { if (dev.isOnline) enrichOnlineDevice(adb, dev) else dev }
            }.awaitAll()
        }
    }

    private suspend fun enrichOnlineDevice(adb: String, base: AdbDevice): AdbDevice {
        val probeScript = buildString {
            append("echo __BRAND__=\$(getprop ro.product.brand);")
            append("echo __MODEL__=\$(getprop ro.product.model);")
            append("echo __MKT1__=\$(getprop ro.product.marketname);")
            append("echo __MKT2__=\$(getprop ro.config.marketing_name);")
            append("echo __REL__=\$(getprop ro.build.version.release);")
            append("echo __SDK__=\$(getprop ro.build.version.sdk);")
            append("echo __ABI__=\$(getprop ro.product.cpu.abi);")
            append("echo __ABILIST__=\$(getprop ro.product.cpu.abilist);")
            append("echo __WMSIZE__=\$(wm size 2>/dev/null | tr '\\n' '|');")
            append("echo __WMDENS__=\$(wm density 2>/dev/null | tr '\\n' '|');")
            append("echo __BAT__=\$(dumpsys battery 2>/dev/null | grep -m 1 'level:');")
            append("echo __WLAN__=\$(ip -f inet addr show wlan0 2>/dev/null | grep 'inet ');")
            append("echo __AVD1__=\$(getprop ro.boot.qemu.avd_name);")
            append("echo __AVD2__=\$(getprop ro.kernel.qemu.avd_name);")
        }

        val res = executor.execute(listOf(adb, "-s", base.serial, "shell", probeScript), timeoutMs = 6_000L)
        if (!res.isSuccess && res.stdout.isBlank()) return base
        return AdbOutputParser.parseDeviceDetailsOutput(base, res.stdout)
    }

    suspend fun queryWlanIp(serial: String): String? {
        val adb = toolLocator.resolveAdbExecutable() ?: return null
        val res = executor.execute(
            listOf(adb, "-s", serial, "shell", "ip -f inet addr show wlan0 2>/dev/null || ip route 2>/dev/null"),
            timeoutMs = 5_000L
        )
        return AdbOutputParser.extractIpv4FromOutput(res.stdout)
    }

    suspend fun getInstalledAppVersion(serial: String, packageName: String): String? {
        val adb = toolLocator.resolveAdbExecutable() ?: return null
        if (packageName.isBlank()) return null
        val res = executor.execute(
            listOf(adb, "-s", serial, "shell", "dumpsys package ${packageName.trim()} | grep -E 'versionName=|versionCode='"),
            timeoutMs = 6_000L
        )
        if (!res.isSuccess || res.stdout.isBlank()) return null
        val vName = Regex("""versionName=([^\s]+)""").find(res.stdout)?.groupValues?.getOrNull(1)
        val vCode = Regex("""versionCode=(\d+)""").find(res.stdout)?.groupValues?.getOrNull(1)
        if (vName == null && vCode == null) return null
        return "${vName ?: "?"}${vCode?.let { " ($it)" }.orEmpty()}"
    }
}
