package com.yszln.android.androidkit.installer.model

enum class PackageType(val extension: String, val label: String) {
    APK("apk", "APK 安装包"),
    AAB("aab", "AAB 应用束 (App Bundle)");

    companion object {
        fun fromFileName(name: String): PackageType? {
            val lower = name.trim().lowercase()
            return when {
                lower.endsWith(".apk") -> APK
                lower.endsWith(".aab") -> AAB
                else -> null
            }
        }
    }
}

enum class AabInstallMode(val label: String, val description: String) {
    DEVICE_OPTIMIZED("按设备配置下发 (推荐)", "根据目标设备的 ABI、屏幕密度和语言构建精简拆分 APK 并安装"),
    UNIVERSAL("通用全量包 (Universal)", "生成包含所有资源与 ABI 的通用单 APK 安装"),
    LOCAL_TESTING("本地测试模式 (--local-testing)", "启用 Play Feature Delivery 本地测试模式，便于测试动态特性模块")
}

data class InstallOptions(
    val replaceExisting: Boolean = true,
    val allowDowngrade: Boolean = true,
    val grantAllPermissions: Boolean = true,
    val allowTestPackages: Boolean = true,
    val aabInstallMode: AabInstallMode = AabInstallMode.DEVICE_OPTIMIZED,
    val autoLaunchAfterInstall: Boolean = true,
    val uninstallFirstOnSignatureConflict: Boolean = true
)

data class ParsedPackageInfo(
    val filePath: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val type: PackageType,
    val appName: String = "",
    val packageName: String = "",
    val versionName: String = "",
    val versionCode: Long? = null,
    val minSdk: String = "",
    val targetSdk: String = "",
    val supportedAbis: List<String> = emptyList(),
    val permissions: List<String> = emptyList(),
    val iconBytes: ByteArray? = null,
    val isSigned: Boolean = true,
    val parseWarning: String? = null
) {
    /**
     * AAB 包以及未签名的 APK 包均需走签名配置流程。
     */
    val requiresCustomSigning: Boolean
        get() = type == PackageType.AAB || !isSigned
    val formattedSize: String
        get() {
            val mb = fileSizeBytes / (1024.0 * 1024.0)
            return if (mb >= 1.0) String.format("%.2f MB", mb)
            else String.format("%.1f KB", fileSizeBytes / 1024.0)
        }
}

data class DeviceInstallResult(
    val deviceSerial: String,
    val deviceName: String,
    val success: Boolean,
    val message: String,
    val rawOutput: String = "",
    val durationMs: Long = 0L
)
