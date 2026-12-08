package com.yszln.android.androidkit.wireless.service

import com.yszln.android.androidkit.core.service.ConfigRepository
import com.yszln.android.androidkit.core.service.NotificationCenter
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.wireless.model.QrPairingState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WirelessUiState(
    val showConnectDialog: Boolean = false,
    val isBusy: Boolean = false,
    val switchingUsbSerial: String? = null
)

class WirelessController(
    private val scope: CoroutineScope,
    private val wirelessService: AdbWirelessService,
    private val qrPairingService: WirelessQrPairingService,
    private val configRepository: ConfigRepository,
    private val notifications: NotificationCenter,
    private val onRequestDeviceRefresh: () -> Unit
) {
    private val _state = MutableStateFlow(WirelessUiState())
    val state: StateFlow<WirelessUiState> = _state.asStateFlow()

    val qrState: StateFlow<QrPairingState> = qrPairingService.state

    init {
        scope.launch {
            qrPairingService.state.collect { qr ->
                if (qr is QrPairingState.PairedSuccess) {
                    notifications.show(qr.message)
                    onRequestDeviceRefresh()
                }
            }
        }
    }

    fun openConnectDialog() {
        _state.update { it.copy(showConnectDialog = true) }
        if (qrState.value is QrPairingState.Idle || qrState.value is QrPairingState.Failed) {
            qrPairingService.startNewQrSession()
        }
    }

    fun closeConnectDialog() {
        _state.update { it.copy(showConnectDialog = false) }
        qrPairingService.stopSession(resetToIdle = true)
    }

    fun startQrPairing() = qrPairingService.startNewQrSession()

    fun connectByIp(endpoint: String) {
        scope.launch {
            _state.update { it.copy(isBusy = true) }
            wirelessService.connectWireless(endpoint)
                .onSuccess { out ->
                    notifications.show("无线连接成功: $out")
                    onRequestDeviceRefresh()
                }
                .onFailure { e -> notifications.show(e.message ?: "无线连接失败", isError = true) }
            _state.update { it.copy(isBusy = false) }
        }
    }

    fun pairWithCode(pairEndpoint: String, code: String, optionalConnectEndpoint: String = "") {
        scope.launch {
            _state.update { it.copy(isBusy = true) }
            wirelessService.pairWireless(pairEndpoint, code)
                .onSuccess { msg ->
                    if (optionalConnectEndpoint.isNotBlank()) {
                        wirelessService.connectWireless(optionalConnectEndpoint)
                    }
                    notifications.show(msg)
                    onRequestDeviceRefresh()
                }
                .onFailure { e -> notifications.show(e.message ?: "配对码配对失败", isError = true) }
            _state.update { it.copy(isBusy = false) }
        }
    }

    fun switchUsbToWireless(device: AdbDevice, port: Int = 5555) {
        scope.launch {
            _state.update { it.copy(switchingUsbSerial = device.serial) }
            wirelessService.switchUsbToWireless(device, port)
                .onSuccess { endpoint ->
                    notifications.show("${device.displayName} 已开启无线连接 ($endpoint)，可拔掉 USB 线")
                    onRequestDeviceRefresh()
                }
                .onFailure { e -> notifications.show(e.message ?: "切换无线失败", isError = true) }
            _state.update { it.copy(switchingUsbSerial = null) }
        }
    }

    fun disconnectDevice(serial: String) {
        scope.launch {
            wirelessService.disconnectWireless(serial)
                .onSuccess {
                    notifications.show("已断开无线设备: $serial")
                    onRequestDeviceRefresh()
                }
                .onFailure { e -> notifications.show(e.message ?: "断开连接失败", isError = true) }
        }
    }

    fun disconnectAll() {
        scope.launch {
            wirelessService.disconnectAllWireless()
                .onSuccess {
                    notifications.show("已断开全部无线设备")
                    onRequestDeviceRefresh()
                }
                .onFailure { e -> notifications.show(e.message ?: "断开失败", isError = true) }
        }
    }

    fun removeHistory(address: String) = configRepository.removeWirelessHistory(address)

    fun dispose() = qrPairingService.stopSession(resetToIdle = false)
}
