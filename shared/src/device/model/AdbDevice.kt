package com.yszln.android.androidkit.device.model

enum class ConnectionType(val label: String) {
    WIRED("有线"),
    WIRELESS("无线"),
    EMULATOR("模拟器")
}

enum class DeviceState(val rawState: String, val label: String) {
    ONLINE("device", "在线"),
    UNAUTHORIZED("unauthorized", "未授权 (请在手机点击允许USB调试)"),
    OFFLINE("offline", "离线"),
    AUTHORIZING("authorizing", "正在授权..."),
    RECOVERY("recovery", "Recovery 模式"),
    BOOTLOADER("bootloader", "Bootloader 模式"),
    SIDELOAD("sideload", "Sideload 模式"),
    NO_PERMISSIONS("no permissions", "权限不足"),
    UNKNOWN("unknown", "未知状态");

    companion object {
        fun fromRaw(raw: String): DeviceState {
            val normalized = raw.trim().lowercase()
            return entries.firstOrNull { it.rawState == normalized } ?: UNKNOWN
        }
    }
}

data class AdbDevice(
    val serial: String,
    val state: DeviceState,
    val connectionType: ConnectionType,
    val modelHint: String = "",
    val productHint: String = "",
    val transportId: String = "",
    val brand: String = "",
    val model: String = "",
    val marketingName: String = "",
    val androidVersion: String = "",
    val sdkInt: Int? = null,
    val primaryAbi: String = "",
    val supportedAbis: List<String> = emptyList(),
    val resolution: String = "",
    val densityDpi: String = "",
    val batteryLevel: Int? = null,
    val ipAddress: String? = null,
    val avdName: String = ""
) {
    val isOnline: Boolean get() = state == DeviceState.ONLINE

    val displayName: String
        get() {
            if (connectionType == ConnectionType.EMULATOR && avdName.isNotBlank()) {
                return avdName.replace('_', ' ')
            }
            if (marketingName.isNotBlank()) return marketingName
            val combined = listOf(brand.trim(), model.trim()).filter { it.isNotBlank() }.distinct().joinToString(" ")
            if (combined.isNotBlank()) return combined
            if (modelHint.isNotBlank()) return modelHint.replace('_', ' ')
            return serial
        }

    val subtitle: String
        get() = buildList {
            if (androidVersion.isNotBlank()) {
                val sdkPart = sdkInt?.let { " (API $it)" } ?: ""
                add("Android $androidVersion$sdkPart")
            }
            if (primaryAbi.isNotBlank()) add(primaryAbi)
            if (resolution.isNotBlank()) add(resolution)
            batteryLevel?.let { add("电量 $it%") }
        }.joinToString(" · ").ifBlank { state.label }

    companion object {
        private val IP_PORT_REGEX = Regex("""^\d{1,3}(?:\.\d{1,3}){3}:\d+$""")

        fun detectConnectionType(serial: String): ConnectionType {
            val trimmed = serial.trim()
            return when {
                trimmed.startsWith("emulator-", ignoreCase = true) -> ConnectionType.EMULATOR
                IP_PORT_REGEX.matches(trimmed) -> ConnectionType.WIRELESS
                trimmed.contains("._adb-tls-connect._tcp", ignoreCase = true) -> ConnectionType.WIRELESS
                trimmed.contains(":") && !trimmed.startsWith("usb:", ignoreCase = true) -> ConnectionType.WIRELESS
                else -> ConnectionType.WIRED
            }
        }
    }
}
