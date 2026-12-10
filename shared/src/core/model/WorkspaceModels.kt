package com.yszln.android.androidkit.core.model

import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.ios.model.IosDevice

/** 设备所属平台，决定可用的设备功能与窗口内容。 */
enum class DevicePlatform { ANDROID, IOS }

enum class DeviceToolType(
    val title: String,
    val platforms: Set<DevicePlatform>,
    private val iosTitle: String = title
) {
    MIRROR("真机控制", setOf(DevicePlatform.ANDROID)),
    LOGCAT("Logcat 日志", setOf(DevicePlatform.ANDROID, DevicePlatform.IOS), "系统日志"),
    FILES("文件管理", setOf(DevicePlatform.ANDROID, DevicePlatform.IOS)),
    ADB("ADB 调试", setOf(DevicePlatform.ANDROID)),
    APP_DEBUG("应用调试", setOf(DevicePlatform.ANDROID));

    fun supports(platform: DevicePlatform): Boolean = platform in platforms

    fun titleFor(platform: DevicePlatform): String = if (platform == DevicePlatform.IOS) iosTitle else title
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

    fun formatIosWindowTitle(device: IosDevice?, fallbackDevice: IosDevice, toolType: DeviceToolType): String {
        val current = device ?: fallbackDevice
        val name = current.displayName.ifBlank { fallbackDevice.displayName }
        val base = if (name == current.udid) current.udid else "$name (${current.udid})"
        val tag = if (device?.isOnline == true) base else "$base · 离线"
        return "【$tag】${toolType.titleFor(DevicePlatform.IOS)}"
    }
}
