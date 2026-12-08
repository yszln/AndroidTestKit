package com.yszln.android.androidkit.core.model

import com.yszln.android.androidkit.keystore.model.KeystoreProfile

data class WirelessEndpoint(
    val address: String,
    val deviceName: String = "",
    val lastConnectedAt: Long = System.currentTimeMillis()
)

data class RecentPackageRecord(
    val filePath: String,
    val appName: String = "",
    val packageName: String = "",
    val versionName: String = "",
    val packageType: String = "APK",
    val iconCachePath: String = "",
    val lastUsedAt: Long = System.currentTimeMillis(),
    val versionCode: Long? = null,
    val fileSizeBytes: Long = 0L,
    val minSdk: String = "",
    val targetSdk: String = "",
    val supportedAbis: List<String> = emptyList(),
    val isSigned: Boolean? = true
) {
    val formattedSize: String
        get() {
            val effectiveBytes = if (fileSizeBytes > 0L) fileSizeBytes else java.io.File(filePath).takeIf { it.isFile }?.length() ?: 0L
            if (effectiveBytes <= 0L) return ""
            val mb = effectiveBytes / (1024.0 * 1024.0)
            return if (mb >= 1.0) String.format("%.2f MB", mb)
            else String.format("%.1f KB", effectiveBytes / 1024.0)
        }
}

data class AppConfig(
    val sdkRootPath: String = "",
    val bundletoolPath: String = "",
    /** SDK 下载源 ID（见 SdkMirror），默认国内镜像（腾讯云）。 */
    val sdkMirror: String = "tencent",
    /** GitHub 加速代理 ID（见 GithubMirror），默认国内代理。 */
    val githubMirror: String = "ghproxy",
    val javaPath: String = "",
    val keystoreProfiles: List<KeystoreProfile> = emptyList(),
    val selectedKeystoreId: String? = null,
    val wirelessHistory: List<WirelessEndpoint> = emptyList(),
    val recentPackages: List<RecentPackageRecord> = emptyList(),
    /** 是否已完成（或跳过）首次启动的环境引导。 */
    val onboardingCompleted: Boolean = false,
    val autoRefreshDevices: Boolean = true,
    val defaultReplaceExisting: Boolean = true,
    val defaultAllowDowngrade: Boolean = true,
    val defaultGrantPermissions: Boolean = true,
    val defaultAllowTestOnly: Boolean = true,
    val defaultAutoLaunchAfterInstall: Boolean? = true,
    val defaultUninstallOnConflict: Boolean? = true
)
