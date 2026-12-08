package com.yszln.android.androidkit.wireless.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.ConfigRepository
import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.device.service.AdbDeviceService
import com.yszln.android.androidkit.wireless.model.AdbMdnsServiceEntry
import kotlinx.coroutines.delay

class AdbWirelessService(
    private val adbDeviceService: AdbDeviceService,
    private val executor: ProcessExecutor,
    private val configRepository: ConfigRepository,
    private val logBus: LogBus
) {
    suspend fun connectWireless(rawEndpoint: String): Result<String> = runCatching {
        val adb = adbDeviceService.requireAdb()
        val endpoint = normalizeHostPort(rawEndpoint, defaultPort = 5555)
        val cmd = listOf(adb, "connect", endpoint)
        logBus.command("Wireless", cmd)

        val res = executor.execute(cmd, timeoutMs = 15_000L)
        val out = res.combinedOutput
        val lower = out.lowercase()
        val ok = res.isSuccess &&
            (lower.contains("connected to") || lower.contains("already connected to")) &&
            !lower.contains("cannot connect") &&
            !lower.contains("failed to connect")

        if (!ok) {
            logBus.error("Wireless", "连接 $endpoint 失败: $out")
            error(out.ifBlank { "无法连接到 $endpoint，请确认手机与电脑在同一局域网且已开启无线调试" })
        }

        configRepository.addWirelessHistory(endpoint)
        logBus.success("Wireless", "无线连接成功: $endpoint ($out)")
        out
    }

    suspend fun disconnectWireless(serial: String): Result<String> = runCatching {
        val adb = adbDeviceService.requireAdb()
        val cmd = listOf(adb, "disconnect", serial)
        logBus.command("Wireless", cmd)
        val out = executor.execute(cmd, timeoutMs = 10_000L).combinedOutput
        logBus.info("Wireless", out.ifBlank { "已断开无线连接: $serial" })
        out
    }

    suspend fun disconnectAllWireless(): Result<String> = runCatching {
        val adb = adbDeviceService.requireAdb()
        val cmd = listOf(adb, "disconnect")
        logBus.command("Wireless", cmd)
        val out = executor.execute(cmd, timeoutMs = 10_000L).combinedOutput
        logBus.info("Wireless", out.ifBlank { "已断开所有无线设备" })
        out
    }

    suspend fun switchUsbToWireless(device: AdbDevice, port: Int = 5555): Result<String> = runCatching {
        val adb = adbDeviceService.requireAdb()
        require(device.isOnline) { "设备当前不在线 (${device.state.label})，无法切换至无线模式" }

        val ip = device.ipAddress?.takeIf { it.isNotBlank() }
            ?: adbDeviceService.queryWlanIp(device.serial)
            ?: error("未能获取到设备 Wi-Fi IP 地址，请确认手机已连接与电脑同一局域网的 Wi-Fi")

        val tcpipCmd = listOf(adb, "-s", device.serial, "tcpip", port.toString())
        logBus.command("Wireless", tcpipCmd)
        val tcpRes = executor.execute(tcpipCmd, timeoutMs = 12_000L)
        val tcpOut = tcpRes.combinedOutput
        if (!tcpRes.isSuccess && !tcpOut.contains("restarting in TCP mode", ignoreCase = true)) {
            logBus.error("Wireless", "开启 TCP/IP 端口失败: $tcpOut")
            error("开启设备 TCP/IP 模式失败: $tcpOut")
        }

        delay(1_200L)

        val endpoint = "$ip:$port"
        val connectCmd = listOf(adb, "connect", endpoint)
        logBus.command("Wireless", connectCmd)
        val connRes = executor.execute(connectCmd, timeoutMs = 15_000L)
        val connOut = connRes.combinedOutput
        val ok = connRes.isSuccess &&
            (connOut.contains("connected to", true) || connOut.contains("already connected", true)) &&
            !connOut.contains("cannot connect", true) && !connOut.contains("failed to connect", true)

        if (!ok) {
            logBus.warn("Wireless", "已开启端口 $port，但自动连接 $endpoint 返回: $connOut")
            error("设备已开启端口 $port，但自动连接 $endpoint 失败 ($connOut)")
        }

        configRepository.addWirelessHistory(endpoint, device.displayName)
        logBus.success("Wireless", "设备 ${device.displayName} 已切换为无线连接 ($endpoint)，可拔掉数据线")
        endpoint
    }

    suspend fun pairWireless(rawEndpoint: String, pairingCode: String): Result<String> = runCatching {
        val adb = adbDeviceService.requireAdb()
        val endpoint = rawEndpoint.trim()
        val code = pairingCode.trim()
        require(endpoint.contains(":")) { "配对地址需包含端口号，例如 192.168.1.25:39123" }
        require(code.isNotEmpty()) { "请输入 6 位无线调试配对码" }

        logBus.command("Wireless", listOf(adb, "pair", endpoint, "******"))
        val res = executor.execute(listOf(adb, "pair", endpoint, code), timeoutMs = 20_000L)
        val out = res.combinedOutput
        if (!res.isSuccess || !out.contains("Successfully paired", ignoreCase = true)) {
            logBus.error("Wireless", "无线配对失败: $out")
            error(out.ifBlank { "配对失败，请确认手机配对弹窗未关闭且配对码未过期" })
        }

        logBus.success("Wireless", "无线配对成功: $out")
        val host = endpoint.substringBeforeLast(":")
        delay(600L)
        val connectSvc = listMdnsServices().getOrNull()?.firstOrNull {
            it.host == host && it.serviceType.contains("_adb-tls-connect._tcp")
        }
        if (connectSvc != null) {
            connectWireless(connectSvc.endpoint)
            return@runCatching "配对成功并已自动连接至 ${connectSvc.endpoint}"
        }
        out
    }

    suspend fun listMdnsServices(): Result<List<AdbMdnsServiceEntry>> = runCatching {
        val adb = adbDeviceService.requireAdb()
        val res = executor.execute(listOf(adb, "mdns", "services"), timeoutMs = 5_000L)
        if (!res.isSuccess) emptyList() else parseMdnsServicesOutput(res.stdout)
    }

    companion object {
        fun normalizeHostPort(raw: String, defaultPort: Int = 5555): String {
            val trimmed = raw.trim()
            require(trimmed.isNotEmpty()) { "请输入设备 IP 地址" }
            return if (trimmed.contains(":")) trimmed else "$trimmed:$defaultPort"
        }

        fun parseMdnsServicesOutput(output: String): List<AdbMdnsServiceEntry> {
            val result = mutableListOf<AdbMdnsServiceEntry>()
            output.lineSequence().forEach { rawLine ->
                val line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("List of discovered mdns services", true)) return@forEach
                val parts = line.split(Regex("""\s+"""))
                if (parts.size >= 3) {
                    val colon = parts[2].lastIndexOf(':')
                    if (colon > 0) {
                        val port = parts[2].substring(colon + 1).toIntOrNull()
                        if (port != null) {
                            result.add(AdbMdnsServiceEntry(parts[0], parts[1], parts[2].substring(0, colon), port))
                        }
                    }
                }
            }
            return result
        }
    }
}
