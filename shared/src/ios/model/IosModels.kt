package com.yszln.android.androidkit.ios.model

enum class IosDeviceState(val label: String) {
    READY("在线"),
    UNTRUSTED("未信任 (请在设备上点击「信任」并输入锁屏密码)"),
    ERROR("连接异常")
}

enum class IosConnection(val label: String) {
    USB("有线"),
    WIFI("无线")
}

data class IosDevice(
    val udid: String,
    val state: IosDeviceState = IosDeviceState.READY,
    val connection: IosConnection = IosConnection.USB,
    val name: String = "",
    val deviceClass: String = "",
    val productType: String = "",
    val osVersion: String = "",
    val buildVersion: String = "",
    val serialNumber: String = "",
    val modelNumber: String = "",
    val cpuArchitecture: String = "",
    val wifiAddress: String = "",
    val batteryLevel: Int? = null,
    val errorMessage: String = ""
) {
    val isOnline: Boolean get() = state == IosDeviceState.READY

    val displayName: String
        get() = name.ifBlank { productType.ifBlank { udid } }

    /** 系统主版本号，例如 "17.4.1" -> 17。无法解析时为 null。 */
    val osMajor: Int? get() = osVersion.substringBefore('.').toIntOrNull()

    val systemName: String
        get() = if (deviceClass.equals("iPad", ignoreCase = true) && (osMajor ?: 0) >= 13) "iPadOS" else "iOS"

    val subtitle: String
        get() = buildList {
            if (osVersion.isNotBlank()) add("$systemName $osVersion")
            if (productType.isNotBlank()) add(productType)
            batteryLevel?.let { add("电量 $it%") }
        }.joinToString(" · ").ifBlank { state.label }
}

data class IosApp(
    val bundleId: String,
    val name: String,
    val version: String = "",
    val build: String = "",
    /** User / System / Hidden */
    val type: String = "User"
) {
    val isUserApp: Boolean get() = type.equals("User", ignoreCase = true)
}

enum class IosLogLevel { DEBUG, INFO, NOTICE, ERROR, FAULT, OTHER }

data class IosLogEntry(
    val raw: String,
    val timestamp: String = "",
    val process: String = "",
    val pid: String = "",
    val level: IosLogLevel = IosLogLevel.OTHER,
    val message: String = raw
)

/** iOS 文件访问的「域」：不同入口对应不同的 AFC 服务。 */
enum class IosFileDomain(val id: String, val title: String, val hint: String) {
    MEDIA("media", "相册与媒体", "/var/mobile/Media（DCIM 照片、下载、录音等）"),
    CRASH("crash", "崩溃日志", "设备上的崩溃与诊断报告"),
    APP_DOCS("appdocs", "应用 Documents", "启用文件共享的应用，或开发签名应用的 Documents"),
    APP("app", "应用沙盒", "仅开发签名（可调试）的应用可访问完整沙盒")
}

data class IosFileEntry(
    val name: String,
    val isDir: Boolean,
    val isLink: Boolean = false,
    val size: Long = 0L,
    val mtime: String = ""
)

data class IosProcess(val pid: Int, val name: String)

/** 屏幕桥推送的 JSON 事件（见 ios_bridge.py）。 */
data class IosBridgeEvent(
    val event: String,
    val code: String = "",
    val command: String = "",
    val message: String = "",
    val mode: String = "",
    val wda: Boolean? = null,
    val state: String = "",
    val path: String = "",
    val frames: Int = 0,
    val fatal: Boolean = false
)

/** iOS 设备右键菜单触发的快捷操作。 */
enum class IosDeviceAction { INSTALL_IPA, SCREENSHOT, RESTART, SHUTDOWN }
