package com.yszln.android.androidkit.core.service

import com.google.gson.GsonBuilder
import com.yszln.android.androidkit.core.model.AppConfig
import com.yszln.android.androidkit.core.model.RecentPackageRecord
import com.yszln.android.androidkit.core.model.WirelessEndpoint
import com.yszln.android.androidkit.keystore.model.KeystoreProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

class ConfigRepository(
    private val configDir: File = File(System.getProperty("user.home"), ".androidkit")
) {
    private val gson = GsonBuilder().setPrettyPrinting().create()
    private val configFile = File(configDir, "config.json")

    private val _config = MutableStateFlow(loadFromDisk())
    val config: StateFlow<AppConfig> = _config.asStateFlow()

    val toolsDir: File
        get() = File(configDir, "tools").apply { mkdirs() }

    val tempDir: File
        get() = File(configDir, "temp").apply { mkdirs() }

    val iconsDir: File
        get() = File(configDir, "icons").apply { mkdirs() }

    val keystoresDir: File
        get() = File(configDir, "keystores").apply { mkdirs() }

    private fun loadFromDisk(): AppConfig = runCatching {
        if (!configFile.exists()) AppConfig()
        else {
            val parsed = gson.fromJson(configFile.readText(Charsets.UTF_8), AppConfig::class.java) ?: AppConfig()
            sanitizeLoadedConfig(parsed)
        }
    }.getOrDefault(AppConfig())

    @Suppress("SENSELESS_COMPARISON")
    private fun sanitizeLoadedConfig(raw: AppConfig): AppConfig {
        val cleanProfiles = (raw.keystoreProfiles ?: emptyList()).mapNotNull { p ->
            if (p == null) return@mapNotNull null
            val id = (p.id as String?)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val path = (p.keystorePath as String?).orEmpty()
            val storePass = (p.storePassword as String?).orEmpty()
            val alias = (p.keyAlias as String?).orEmpty()
            val keyPass = (p.keyPassword as String?)?.ifEmpty { storePass } ?: storePass
            val pkg = (p.packageName as String?).orEmpty().trim()
            val name = (p.name as String?).orEmpty().trim()
            val ts = if (p.updatedAt > 0L) p.updatedAt else System.currentTimeMillis()
            KeystoreProfile(
                id = id,
                name = name,
                keystorePath = path,
                storePassword = storePass,
                keyAlias = alias,
                keyPassword = keyPass,
                packageName = pkg,
                updatedAt = ts
            )
        }
        val cleanRecents = (raw.recentPackages ?: emptyList()).mapNotNull { r ->
            if (r == null) return@mapNotNull null
            val fp = (r.filePath as String?)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            RecentPackageRecord(
                filePath = fp,
                appName = (r.appName as String?).orEmpty(),
                packageName = (r.packageName as String?).orEmpty(),
                versionName = (r.versionName as String?).orEmpty(),
                packageType = (r.packageType as String?)?.ifBlank { "APK" } ?: "APK",
                iconCachePath = (r.iconCachePath as String?).orEmpty(),
                lastUsedAt = if (r.lastUsedAt > 0L) r.lastUsedAt else System.currentTimeMillis(),
                versionCode = r.versionCode,
                fileSizeBytes = if (r.fileSizeBytes > 0L) r.fileSizeBytes else 0L,
                minSdk = (r.minSdk as String?).orEmpty(),
                targetSdk = (r.targetSdk as String?).orEmpty(),
                supportedAbis = r.supportedAbis ?: emptyList(),
                isSigned = r.isSigned ?: true
            )
        }
        return raw.copy(
            sdkRootPath = (raw.sdkRootPath as String?).orEmpty(),
            bundletoolPath = (raw.bundletoolPath as String?).orEmpty(),
            javaPath = (raw.javaPath as String?).orEmpty(),
            keystoreProfiles = cleanProfiles,
            wirelessHistory = raw.wirelessHistory ?: emptyList(),
            recentPackages = cleanRecents,
            defaultAutoLaunchAfterInstall = raw.defaultAutoLaunchAfterInstall ?: true,
            defaultUninstallOnConflict = raw.defaultUninstallOnConflict ?: true
        )
    }

    @Synchronized
    fun update(transform: (AppConfig) -> AppConfig): AppConfig {
        val updated = transform(_config.value)
        _config.value = updated
        saveToDisk(updated)
        return updated
    }

    private fun saveToDisk(config: AppConfig) {
        try {
            configDir.mkdirs()
            val tempFile = File(configDir, "config.json.tmp")
            tempFile.writeText(gson.toJson(config), Charsets.UTF_8)
            if (configFile.exists()) configFile.delete()
            tempFile.renameTo(configFile)
        } catch (_: Exception) {
            runCatching {
                configDir.mkdirs()
                configFile.writeText(gson.toJson(config), Charsets.UTF_8)
            }
        }
    }

    /** 应用数据目录（配置、图标缓存、临时文件、签名文件、下载的工具）。 */
    val dataDir: File get() = configDir

    fun sizeOfPath(f: File): Long = sizeOf(f)

    private fun sizeOf(f: File): Long =
        if (!f.exists()) 0L else if (f.isFile) f.length() else f.listFiles()?.sumOf { sizeOf(it) } ?: 0L

    /** 缓存体积：图标缓存 + 临时文件。 */
    fun cacheSizeBytes(): Long = sizeOf(File(configDir, "icons")) + sizeOf(File(configDir, "temp"))

    /** 应用数据总体积。 */
    fun totalDataSizeBytes(): Long = sizeOf(configDir)

    /**
     * 清除缓存：删除图标缓存与临时文件，并清空安装包历史与无线连接历史。
     * 保留 SDK 路径等设置、签名配置和已下载的工具。
     */
    @Synchronized
    fun clearCache() {
        File(configDir, "icons").deleteRecursively()
        File(configDir, "temp").deleteRecursively()
        update { it.copy(recentPackages = emptyList(), wirelessHistory = emptyList()) }
    }

    /**
     * 删除应用所有数据：配置、签名配置及其副本、下载的工具、图标缓存与临时文件，恢复为全新安装状态。
     * 不会删除 Android SDK 本身，也不会删除应用目录之外的文件。
     */
    @Synchronized
    fun wipeAllData() {
        configDir.deleteRecursively()
        _config.value = AppConfig()
    }

    fun findKeystoreForPackage(packageName: String): KeystoreProfile? {
        val clean = packageName.trim()
        if (clean.isEmpty()) return null
        return _config.value.keystoreProfiles
            .filter { it.packageName == clean }
            .maxByOrNull { it.updatedAt }
    }

    fun upsertKeystoreProfile(profile: KeystoreProfile, selectIt: Boolean = true): KeystoreProfile {
        val stamped = profile.copy(
            packageName = profile.packageName.trim(),
            name = profile.name.trim(),
            keystorePath = profile.keystorePath.trim(),
            keyAlias = profile.keyAlias.trim(),
            keyPassword = profile.keyPassword.ifEmpty { profile.storePassword },
            updatedAt = System.currentTimeMillis()
        )
        update { current ->
            val byIdIdx = current.keystoreProfiles.indexOfFirst { it.id == stamped.id }
            val byPkgIdx = if (byIdIdx < 0 && stamped.packageName.isNotEmpty()) {
                current.keystoreProfiles.indexOfFirst { it.packageName == stamped.packageName }
            } else -1

            val targetIdx = if (byIdIdx >= 0) byIdIdx else byPkgIdx
            val finalEntry = if (targetIdx >= 0) {
                stamped.copy(id = current.keystoreProfiles[targetIdx].id)
            } else {
                stamped
            }

            val next = if (targetIdx >= 0) {
                current.keystoreProfiles.toMutableList().apply { set(targetIdx, finalEntry) }
            } else {
                listOf(finalEntry) + current.keystoreProfiles
            }
            current.copy(
                keystoreProfiles = next,
                selectedKeystoreId = if (selectIt) finalEntry.id else current.selectedKeystoreId ?: finalEntry.id
            )
        }
        return _config.value.keystoreProfiles.firstOrNull {
            it.id == stamped.id || (stamped.packageName.isNotEmpty() && it.packageName == stamped.packageName)
        } ?: stamped
    }

    fun saveKeystoreProfile(profile: KeystoreProfile, selectIt: Boolean = true) {
        upsertKeystoreProfile(profile, selectIt)
    }

    fun deleteKeystoreProfile(id: String) {
        update { current ->
            val next = current.keystoreProfiles.filterNot { it.id == id }
            val selected = if (current.selectedKeystoreId == id) next.firstOrNull()?.id else current.selectedKeystoreId
            current.copy(keystoreProfiles = next, selectedKeystoreId = selected)
        }
    }

    fun selectKeystoreProfile(id: String?) {
        update { it.copy(selectedKeystoreId = id) }
    }

    fun addWirelessHistory(address: String, deviceName: String = "") {
        val clean = address.trim()
        if (clean.isEmpty()) return
        update { current ->
            val prev = current.wirelessHistory.firstOrNull { it.address == clean }
            val entry = WirelessEndpoint(clean, deviceName.ifBlank { prev?.deviceName.orEmpty() })
            val filtered = current.wirelessHistory.filterNot { it.address == clean }
            current.copy(wirelessHistory = (listOf(entry) + filtered).take(15))
        }
    }

    fun removeWirelessHistory(address: String) {
        update { current -> current.copy(wirelessHistory = current.wirelessHistory.filterNot { it.address == address }) }
    }

    fun cachePackageIcon(filePath: String, iconBytes: ByteArray?): String {
        if (iconBytes == null || iconBytes.isEmpty()) return ""
        return runCatching {
            val digest = java.security.MessageDigest.getInstance("SHA-1")
                .digest(filePath.trim().lowercase().toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
                .take(20)
            val outFile = File(iconsDir, "pkg_$digest.icon")
            outFile.writeBytes(iconBytes)
            outFile.absolutePath
        }.getOrDefault("")
    }

    fun recordRecentPackage(record: RecentPackageRecord, bumpToTop: Boolean = true) {
        update { current ->
            val existingIdx = current.recentPackages.indexOfFirst { it.filePath.equals(record.filePath, ignoreCase = true) }
            val existing = current.recentPackages.getOrNull(existingIdx)
            val mergedRecord = if (record.iconCachePath.isBlank() && existing != null && existing.iconCachePath.isNotBlank()) {
                record.copy(iconCachePath = existing.iconCachePath)
            } else {
                record
            }
            if (!bumpToTop && existingIdx >= 0) {
                val keptOrder = current.recentPackages.toMutableList().apply {
                    set(existingIdx, mergedRecord.copy(lastUsedAt = existing!!.lastUsedAt))
                }
                current.copy(recentPackages = keptOrder)
            } else {
                val filtered = current.recentPackages.filterNot { it.filePath.equals(record.filePath, ignoreCase = true) }
                current.copy(recentPackages = (listOf(mergedRecord) + filtered).take(25))
            }
        }
    }

    fun updateRecentPackageIconCache(filePath: String, iconCachePath: String) {
        val cleanPath = filePath.trim()
        if (cleanPath.isEmpty() || iconCachePath.isBlank()) return
        update { current ->
            val idx = current.recentPackages.indexOfFirst { it.filePath.equals(cleanPath, ignoreCase = true) }
            if (idx < 0) return@update current
            if (current.recentPackages[idx].iconCachePath == iconCachePath) return@update current
            val updatedList = current.recentPackages.toMutableList().apply {
                set(idx, this[idx].copy(iconCachePath = iconCachePath))
            }
            current.copy(recentPackages = updatedList)
        }
    }

    fun removeRecentPackage(filePath: String) {
        val clean = filePath.trim()
        if (clean.isEmpty()) return
        val removed = _config.value.recentPackages.filter { it.filePath.equals(clean, ignoreCase = true) }
        update { current ->
            current.copy(
                recentPackages = current.recentPackages.filterNot { it.filePath.equals(clean, ignoreCase = true) }
            )
        }
        removed.forEach { rec ->
            if (rec.iconCachePath.isNotBlank()) {
                runCatching {
                    val f = File(rec.iconCachePath)
                    if (f.parentFile?.canonicalPath == iconsDir.canonicalPath) f.delete()
                }
            }
        }
    }

    fun clearRecentPackages() {
        update { current ->
            current.copy(recentPackages = emptyList())
        }
        runCatching {
            iconsDir.listFiles()?.forEach { it.delete() }
        }
    }
}
