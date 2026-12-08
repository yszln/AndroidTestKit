package com.yszln.android.androidkit.environment.model

/**
 * 本机 CPU 架构与可运行的模拟器镜像 ABI。
 * x86/x64 主机只能硬件加速运行 x86、x86_64 镜像；ARM 主机（Apple 芯片、Windows on ARM）只能运行 arm64-v8a 镜像。
 * 其它 ABI（如 armeabi-v7a）在现代模拟器上无法正常运行。
 */
object HostAbi {
    val isArmHost: Boolean = System.getProperty("os.arch").orEmpty().lowercase().let { it.contains("aarch64") || it.contains("arm") }

    val runnableAbis: Set<String> = if (isArmHost) setOf("arm64-v8a") else setOf("x86_64", "x86")

    fun isRunnable(abi: String?): Boolean = abi.isNullOrBlank() || abi in runnableAbis
}

/** 系统镜像设备形态，与 Android Studio 的分类一致；默认只显示手机和平板。 */
enum class ImageFormFactor(val label: String) {
    PHONE("手机和平板"),
    WEAR("Wear OS"),
    TV("电视"),
    AUTOMOTIVE("车机"),
    DESKTOP("桌面"),
    OTHER("其它")
}

enum class SdkPackageCategory(val label: String) {
    SYSTEM_IMAGE("系统镜像"),
    TOOLS("基础工具"),
    PLATFORM("SDK Platform"),
    OTHER("其它")
}

data class SdkPackage(
    val id: String,
    val version: String,
    val description: String,
    val isInstalled: Boolean
) {
    val category: SdkPackageCategory
        get() = when {
            id.startsWith("system-images;") -> SdkPackageCategory.SYSTEM_IMAGE
            id.startsWith("platforms;") -> SdkPackageCategory.PLATFORM
            id == "platform-tools" || id == "emulator" ||
                id.startsWith("cmdline-tools;") || id.startsWith("build-tools;") -> SdkPackageCategory.TOOLS
            else -> SdkPackageCategory.OTHER
        }

    val apiLevel: Int?
        get() = Regex("""android-(\d+)""").find(id)?.groupValues?.getOrNull(1)?.toIntOrNull()

    /** 系统镜像 ID 形如 system-images;android-34;google_apis_playstore;arm64-v8a。 */
    val systemImageTag: String?
        get() = if (id.startsWith("system-images;")) id.split(";").getOrNull(2) else null

    val systemImageAbi: String?
        get() = if (id.startsWith("system-images;")) id.split(";").getOrNull(3) else null

    /** 包含 Google 服务（Google APIs / Google Play 等）的镜像。 */
    val isGoogleServices: Boolean
        get() = systemImageTag?.contains("google", ignoreCase = true) == true

    /** 扩展级别：android-34-ext10 → 10；无扩展为 0。 */
    val extensionLevel: Int
        get() = Regex("""android-\d+(?:\.\d+)?-ext(\d+)""").find(id)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0

    /** 次版本：android-36.1 → 1；无则 0。 */
    val minorApi: Int
        get() = Regex("""android-\d+\.(\d+)""").find(id)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0

    /** 去重键：系统镜像按「API + 类型 + ABI」归并（忽略扩展级别），其它包按 ID。 */
    val dedupKey: String
        get() = if (systemImageTag != null) "img;$apiLevel;$systemImageTag;$systemImageAbi" else id

    /** 同键下的新旧排序：次版本 > 扩展级别 > 修订号。 */
    internal fun isNewerThan(other: SdkPackage): Boolean {
        if (minorApi != other.minorApi) return minorApi > other.minorApi
        if (extensionLevel != other.extensionLevel) return extensionLevel > other.extensionLevel
        return compareVersions(version, other.version) > 0
    }

    /** ATD（Automated Test Device）镜像为无界面的 CI 专用镜像，无法作为普通模拟器使用。 */
    val isAutomatedTestDevice: Boolean
        get() = systemImageTag?.contains("atd", ignoreCase = true) == true

    /** 系统镜像是否能在本机正常运行：ABI 与主机架构匹配，且不是无界面的 ATD 镜像；非系统镜像恒为 true。 */
    val isRunnableOnHost: Boolean
        get() = systemImageTag == null || (HostAbi.isRunnable(systemImageAbi) && !isAutomatedTestDevice)

    val formFactor: ImageFormFactor
        get() {
            val tag = systemImageTag?.lowercase().orEmpty()
            return when {
                tag.contains("wear") -> ImageFormFactor.WEAR
                Regex("(^|[-_])tv($|[-_])").containsMatchIn(tag) -> ImageFormFactor.TV
                tag.contains("automotive") -> ImageFormFactor.AUTOMOTIVE
                tag.contains("desktop") -> ImageFormFactor.DESKTOP
                tag.contains("xr") || tag.contains("glasses") -> ImageFormFactor.OTHER
                else -> ImageFormFactor.PHONE
            }
        }

    val systemImageTagLabel: String
        get() = when (val tag = systemImageTag.orEmpty()) {
            "" -> ""
            "android-wear" -> "Wear OS"
            "android-wear-cn" -> "Wear OS (中国)"
            "android-tv" -> "Android TV"
            "google-tv" -> "Google TV"
            "android-automotive" -> "车机"
            "android-automotive-playstore" -> "车机 Play"
            "android-desktop" -> "桌面"
            "default" -> "AOSP"
            "google_apis" -> "Google APIs"
            "google_apis_playstore" -> "Google Play"
            "google_apis_playstore_tablet", "google_apis_tablet" -> "Google 平板"
            "aosp_atd" -> "AOSP ATD"
            "google_atd" -> "Google ATD"
            else -> tag
        }
}

data class EnvironmentUiState(
    val visible: Boolean = false,
    val activeSection: EnvironmentSection = EnvironmentSection.OVERVIEW,
    val toolsStatus: ResolvedToolsStatus = ResolvedToolsStatus(),
    val packages: List<SdkPackage> = emptyList(),
    val isLoadingPackages: Boolean = false,
    val isWorking: Boolean = false,
    val isDownloadingBundletool: Boolean = false,
    val bundletoolPercent: Int = 0,
    val statusText: String = "",
    val loadError: String? = null,
    val category: SdkPackageCategory = SdkPackageCategory.SYSTEM_IMAGE,
    val query: String = "",
    val installedOnly: Boolean = false,
    /** 谷歌镜像锁定：默认开启，开启时含 Google 服务的系统镜像不可下载。 */
    val googleImagesLocked: Boolean = true,
    /** 系统镜像设备形态筛选，默认手机和平板。 */
    val imageFormFactor: ImageFormFactor = ImageFormFactor.PHONE,
    /** 首次启动环境引导。 */
    val showSetupWizard: Boolean = false,
    val wizardDetectedPath: String? = null,
    val wizardDetectedSource: String = ""
) {
    /**
     * 同一个包 ID 可能同时出现在「已安装」与「可用」列表（如已装 v7、可用 v8），
     * 这里按 ID 去重只保留最新版本；只要任一版本已安装即视为已安装。
     */
    val dedupedPackages: List<SdkPackage>
        get() = packages.groupBy { it.dedupKey }.map { (_, list) ->
            fun List<SdkPackage>.newest() = reduce { a, b -> if (b.isNewerThan(a)) b else a }
            val installed = list.filter { it.isInstalled }
            if (installed.isEmpty()) {
                list.newest()
            } else {
                // 已装的优先；同一个包 ID 若有更新的修订版，显示最新修订并标记为已安装
                val base = installed.newest()
                list.filter { it.id == base.id }.newest().let { if (it.isInstalled) it else it.copy(isInstalled = true) }
            }
        }

    val hasBasicsInstalled: Boolean
        get() = toolsStatus.isAdbReady && toolsStatus.isEmulatorReady

    val visiblePackages: List<SdkPackage>
        get() = dedupedPackages.filter { pkg ->
            pkg.category == category &&
                // 过滤掉本机无法运行的系统镜像（已安装的保留，便于卸载）
                (pkg.isRunnableOnHost || pkg.isInstalled) &&
                (pkg.systemImageTag == null || pkg.formFactor == imageFormFactor) &&
                (!installedOnly || pkg.isInstalled) &&
                (query.isBlank() || pkg.id.contains(query.trim(), true) || pkg.description.contains(query.trim(), true))
        }
}

/** 按数字段比较版本号（"8" > "7"，"35.0.1" > "35.0.0"），非数字后缀忽略。 */
internal fun compareVersions(a: String, b: String): Int {
    fun parts(v: String) = Regex("""\d+""").findAll(v).map { it.value.toLongOrNull() ?: 0L }.toList()
    val pa = parts(a)
    val pb = parts(b)
    for (i in 0 until maxOf(pa.size, pb.size)) {
        val c = (pa.getOrElse(i) { 0L }).compareTo(pb.getOrElse(i) { 0L })
        if (c != 0) return c
    }
    return 0
}