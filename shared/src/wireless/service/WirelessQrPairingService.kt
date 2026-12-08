package com.yszln.android.androidkit.wireless.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.device.service.AdbDeviceService
import com.yszln.android.androidkit.wireless.model.QrPairingState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import javax.jmdns.JmDNS
import javax.jmdns.ServiceEvent
import javax.jmdns.ServiceListener
import kotlin.random.Random

class WirelessQrPairingService(
    private val wirelessService: AdbWirelessService,
    private val adbDeviceService: AdbDeviceService,
    private val logBus: LogBus
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<QrPairingState>(QrPairingState.Idle)
    val state: StateFlow<QrPairingState> = _state.asStateFlow()

    private var activeSessionJob: Job? = null
    private val jmdnsInstances = mutableListOf<JmDNS>()
    private val pairingMutex = Mutex()
    private val discoveredConnectEndpoints = ConcurrentHashMap<String, String>()

    fun startNewQrSession() {
        stopSession(resetToIdle = false)

        val serviceName = "studio-${QrCodeGenerator.randomToken(8)}"
        val password = Random.nextInt(100_000, 999_999).toString()
        val payload = QrCodeGenerator.buildAdbWifiQrPayload(serviceName, password)
        val matrix = QrCodeGenerator.encodeQrMatrix(payload, size = 65)
        val lanIps = QrCodeGenerator.detectBindableLanInetAddresses().map { it.hostAddress }

        _state.value = QrPairingState.WaitingForScan(serviceName, password, payload, matrix, lanIps)
        logBus.info("Wireless", "已生成配对二维码 ($serviceName, 本机局域网IP: ${lanIps.joinToString().ifBlank { "未检测到" }})")

        activeSessionJob = scope.launch {
            var handled = false

            suspend fun onPairingFound(host: String, port: Int, source: String) {
                pairingMutex.withLock {
                    if (handled) return
                    handled = true
                }
                val pairEndpoint = "$host:$port"
                logBus.info("Wireless", "[$source] 检测到手机扫码配对广播: $pairEndpoint")
                _state.value = QrPairingState.Pairing(pairEndpoint, matrix)

                val pairRes = wirelessService.pairWireless(pairEndpoint, password)
                if (pairRes.isFailure) {
                    _state.value = QrPairingState.Failed(pairRes.exceptionOrNull()?.message ?: "无线配对失败")
                    cleanupJmdns()
                    return
                }

                _state.value = QrPairingState.Connecting(host, matrix)
                val connected = autoConnectAfterPair(host)
                cleanupJmdns()
                _state.value = if (connected != null) {
                    QrPairingState.PairedSuccess(connected, "扫码配对并无线连接成功 ($connected)")
                } else {
                    QrPairingState.PairedSuccess(host, "扫码配对成功！若未自动上线，请在 IP 直连中输入手机无线调试地址连接")
                }
            }

            startJmdnsListeners(serviceName) { host, port ->
                scope.launch { onPairingFound(host, port, "JmDNS") }
            }

            val startMs = System.currentTimeMillis()
            while (isActive && !handled && System.currentTimeMillis() - startMs < 180_000L) {
                val mdnsList = wirelessService.listMdnsServices().getOrDefault(emptyList())
                mdnsList.filter { it.serviceType.contains("_adb-tls-connect._tcp") }.forEach {
                    discoveredConnectEndpoints[it.host] = it.endpoint
                }
                val match = mdnsList.firstOrNull {
                    it.serviceType.contains("_adb-tls-pairing._tcp") && it.instanceName.contains(serviceName, true)
                }
                if (match != null) {
                    onPairingFound(match.host, match.port, "ADB-mDNS")
                    break
                }
                delay(1_200L)
            }

            if (!handled && isActive) {
                cleanupJmdns()
                _state.value = QrPairingState.Failed("二维码已超时（3分钟未扫码），请点击刷新二维码重试")
            }
        }
    }

    private suspend fun autoConnectAfterPair(host: String): String? {
        repeat(8) {
            val alreadyOnline = adbDeviceService.listDevices().getOrDefault(emptyList())
                .firstOrNull { it.isOnline && (it.ipAddress == host || it.serial.startsWith("$host:")) }
            if (alreadyOnline != null) return alreadyOnline.serial

            discoveredConnectEndpoints[host]?.let { ep ->
                if (wirelessService.connectWireless(ep).isSuccess) return ep
            }
            val mdnsConn = wirelessService.listMdnsServices().getOrDefault(emptyList())
                .firstOrNull { it.host == host && it.serviceType.contains("_adb-tls-connect._tcp") }
            if (mdnsConn != null && wirelessService.connectWireless(mdnsConn.endpoint).isSuccess) {
                return mdnsConn.endpoint
            }
            delay(800L)
        }
        return null
    }

    private suspend fun startJmdnsListeners(
        expectedServiceName: String,
        onFound: (host: String, port: Int) -> Unit
    ) = withContext(Dispatchers.IO) {
        discoveredConnectEndpoints.clear()
        val addrs = QrCodeGenerator.detectBindableLanInetAddresses()
        val targets = if (addrs.isNotEmpty()) addrs else listOfNotNull(runCatching { InetAddress.getLocalHost() }.getOrNull())

        targets.forEach { addr ->
            runCatching {
                val jmdns = JmDNS.create(addr, "androidkit-${addr.hostAddress.replace('.', '-')}")
                synchronized(jmdnsInstances) { jmdnsInstances.add(jmdns) }

                jmdns.addServiceListener("_adb-tls-pairing._tcp.local.", object : ServiceListener {
                    override fun serviceAdded(e: ServiceEvent) = jmdns.requestServiceInfo(e.type, e.name, 1_500L)
                    override fun serviceRemoved(e: ServiceEvent) = Unit
                    override fun serviceResolved(e: ServiceEvent) {
                        val info = e.info ?: return
                        if (!e.name.contains(expectedServiceName, true)) return
                        val host = info.inet4Addresses.firstOrNull()?.hostAddress
                            ?: info.inetAddresses.firstOrNull()?.hostAddress ?: return
                        if (info.port > 0) onFound(host, info.port)
                    }
                })

                jmdns.addServiceListener("_adb-tls-connect._tcp.local.", object : ServiceListener {
                    override fun serviceAdded(e: ServiceEvent) = jmdns.requestServiceInfo(e.type, e.name, 1_500L)
                    override fun serviceRemoved(e: ServiceEvent) = Unit
                    override fun serviceResolved(e: ServiceEvent) {
                        val info = e.info ?: return
                        val host = info.inet4Addresses.firstOrNull()?.hostAddress ?: return
                        if (info.port > 0) discoveredConnectEndpoints[host] = "$host:${info.port}"
                    }
                })
            }
        }
    }

    fun stopSession(resetToIdle: Boolean = true) {
        activeSessionJob?.cancel()
        activeSessionJob = null
        scope.launch { cleanupJmdns() }
        if (resetToIdle) _state.value = QrPairingState.Idle
    }

    private suspend fun cleanupJmdns() = withContext(Dispatchers.IO) {
        val copy = synchronized(jmdnsInstances) { jmdnsInstances.toList().also { jmdnsInstances.clear() } }
        copy.forEach { runCatching { it.close() } }
    }
}
