package com.yszln.android.androidkit.device.service

import com.yszln.android.androidkit.core.service.ConfigRepository
import com.yszln.android.androidkit.core.service.NotificationCenter
import com.yszln.android.androidkit.device.model.AdbDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class DeviceUiState(
    val devices: List<AdbDevice> = emptyList(),
    val selectedSerials: Set<String> = emptySet(),
    val activeSingleSerial: String? = null,
    val isRefreshing: Boolean = false
)

class DeviceController(
    private val scope: CoroutineScope,
    private val adbDeviceService: AdbDeviceService,
    private val configRepository: ConfigRepository,
    private val notifications: NotificationCenter,
    private val onDevicesUpdated: (List<AdbDevice>) -> Unit = {},
    private val onActiveDeviceChanged: (String?) -> Unit = {}
) {
    private val _state = MutableStateFlow(DeviceUiState())
    val state: StateFlow<DeviceUiState> = _state.asStateFlow()

    private var autoRefreshJob: Job? = null

    fun startAutoRefreshLoop(shouldSkipRefresh: () -> Boolean) {
        autoRefreshJob?.cancel()
        autoRefreshJob = scope.launch {
            while (isActive) {
                delay(4_000L)
                if (configRepository.config.value.autoRefreshDevices &&
                    !_state.value.isRefreshing &&
                    !shouldSkipRefresh()
                ) {
                    refreshDevices(manual = false)
                }
            }
        }
    }

    fun refreshDevices(manual: Boolean = true) {
        scope.launch {
            if (_state.value.isRefreshing) return@launch
            _state.update { it.copy(isRefreshing = true) }

            adbDeviceService.listDevices(logCommand = manual)
                .onSuccess { fetched ->
                    val onlineSerials = fetched.filter { it.isOnline }.map { it.serial }.toSet()
                    var activeChanged = false
                    var newActive: String? = null

                    _state.update { prev ->
                        val retained = prev.selectedSerials.intersect(onlineSerials)
                        val nextSelection = when {
                            retained.isNotEmpty() -> retained
                            prev.selectedSerials.isEmpty() && onlineSerials.isNotEmpty() -> setOf(onlineSerials.first())
                            else -> retained
                        }
                        val nextSingle = when {
                            prev.activeSingleSerial != null && prev.activeSingleSerial in onlineSerials -> prev.activeSingleSerial
                            nextSelection.isNotEmpty() -> nextSelection.first()
                            onlineSerials.isNotEmpty() -> onlineSerials.first()
                            else -> null
                        }
                        activeChanged = (prev.activeSingleSerial != nextSingle)
                        newActive = nextSingle
                        prev.copy(
                            devices = fetched,
                            selectedSerials = nextSelection,
                            activeSingleSerial = nextSingle,
                            isRefreshing = false
                        )
                    }
                    onDevicesUpdated(fetched)
                    if (activeChanged) onActiveDeviceChanged(newActive)
                }
                .onFailure { e ->
                    _state.update { it.copy(isRefreshing = false) }
                    if (manual) notifications.show(e.message ?: "刷新设备失败", isError = true)
                }
        }
    }

    fun focusDevice(serial: String, selectExclusively: Boolean = false) {
        val dev = _state.value.devices.firstOrNull { it.serial == serial } ?: return
        if (!dev.isOnline) return
        val changed = _state.value.activeSingleSerial != serial
        _state.update { prev ->
            val nextSel = if (selectExclusively) {
                setOf(serial)
            } else if (prev.selectedSerials.isEmpty()) {
                setOf(serial)
            } else {
                prev.selectedSerials + serial
            }
            prev.copy(activeSingleSerial = serial, selectedSerials = nextSel)
        }
        onDevicesUpdated(_state.value.devices)
        if (changed) onActiveDeviceChanged(serial)
    }

    fun toggleCheckboxSelection(serial: String) {
        _state.update { prev ->
            val dev = prev.devices.firstOrNull { it.serial == serial } ?: return@update prev
            if (!dev.isOnline) return@update prev
            val next = if (serial in prev.selectedSerials) prev.selectedSerials - serial else prev.selectedSerials + serial
            val nextSingle = when {
                serial in next -> serial
                next.isNotEmpty() -> next.first()
                else -> prev.activeSingleSerial
            }
            prev.copy(selectedSerials = next, activeSingleSerial = nextSingle)
        }
        onDevicesUpdated(_state.value.devices)
    }

    fun selectAllOnline() {
        _state.update { prev ->
            val allOnline = prev.devices.filter { it.isOnline }.map { it.serial }.toSet()
            prev.copy(selectedSerials = allOnline)
        }
    }

    fun setAutoRefresh(enabled: Boolean) {
        configRepository.update { it.copy(autoRefreshDevices = enabled) }
    }

    fun selectedOnlineDevices(): List<AdbDevice> {
        val s = _state.value
        return s.devices.filter { it.isOnline && it.serial in s.selectedSerials }
    }
}
