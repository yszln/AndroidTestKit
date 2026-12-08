package com.yszln.android.androidkit.core.model

/**
 * 设备已安装或正在运行的应用包名索引条目。
 *
 * @property packageName 应用包名（如 `com.example.app`）
 * @property isRunning 当前是否有进程在设备上运行
 * @property isForeground 当前是否处于设备前台焦点窗口
 * @property isThirdParty 是否为用户安装的三方应用
 */
data class PackageIndexEntry(
    val packageName: String,
    val isRunning: Boolean,
    val isForeground: Boolean = false,
    val isThirdParty: Boolean = true
)
