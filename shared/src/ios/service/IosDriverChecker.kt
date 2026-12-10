package com.yszln.android.androidkit.ios.service

import com.yszln.android.androidkit.core.service.ProcessExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

enum class IosDriverStatus(val label: String) {
    READY("已就绪"),
    SERVICE_STOPPED("已安装，但 Apple Mobile Device Service 未运行"),
    NOT_INSTALLED("未安装 iTunes / Apple 设备")
}

/**
 * Windows 下 iOS 设备的 USB 驱动与 usbmuxd 服务由 iTunes（或微软商店的「Apple 设备」应用）提供，
 * 服务监听 127.0.0.1:27015。这里只做检测，安装需要用户授权管理员权限。
 */
class IosDriverChecker(
    private val executor: ProcessExecutor,
    private val usbmuxHost: String = "127.0.0.1",
    private val usbmuxPort: Int = 27015
) {
    suspend fun check(): IosDriverStatus {
        if (isUsbmuxReachable()) return IosDriverStatus.READY
        val result = executor.execute(listOf("sc", "query", SERVICE_NAME), timeoutMs = 5_000L)
        return if (result.exitCode == 0 && result.stdout.contains("SERVICE_NAME", ignoreCase = true)) {
            IosDriverStatus.SERVICE_STOPPED
        } else {
            IosDriverStatus.NOT_INSTALLED
        }
    }

    suspend fun isUsbmuxReachable(timeoutMs: Int = 800): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            Socket().use { it.connect(InetSocketAddress(usbmuxHost, usbmuxPort), timeoutMs) }
        }.isSuccess
    }

    companion object {
        const val SERVICE_NAME = "Apple Mobile Device Service"
        const val STORE_URL = "ms-windows-store://pdp/?productid=9NP83LWLPZ9K"
        const val ITUNES_URL = "https://www.apple.com/itunes/download/win64"
    }
}
