package com.yszln.android.androidkit.core.model

import com.yszln.android.androidkit.device.model.AdbDevice

enum class DeviceToolType(val title: String) {
    MIRROR("真机控制"),
    LOGCAT("Logcat 日志"),
    FILES("文件管理"),
    ADB("ADB 调试"),
    APP_DEBUG("应用调试")
}

data class DeviceToolWindowKey(
    val deviceSerial: String,
    val toolType: DeviceToolType
)

data class StatusBanner(
    val message: String,
    val isError: Boolean = false
)

object DeviceToolWindowTitleFormatter {

    fun formatDeviceTag(device: AdbDevice?, fallbackDevice: AdbDevice): String {
        val current = device ?: fallbackDevice
        val name = current.displayName.ifBlank { fallbackDevice.displayName }.ifBlank { fallbackDevice.serial }
        val serial = current.serial.ifBlank { fallbackDevice.serial }
        val base = if (name.equals(serial, ignoreCase = true)) serial else "$name ($serial)"
        val isOnline = device?.isOnline == true
        return if (isOnline) base else "$base · 离线"
    }

    fun formatWindowTitle(device: AdbDevice?, fallbackDevice: AdbDevice, toolType: DeviceToolType): String {
        val deviceTag = formatDeviceTag(device, fallbackDevice)
        return "【$deviceTag】${toolType.title}"
    }
}
