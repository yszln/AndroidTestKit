package com.yszln.android.androidkit.emulator.model

enum class EmulatorLaunchMode(val label: String, val description: String) {
    NORMAL("快速启动", "加载上次保存的快照高速启动"),
    COLD_BOOT("冷启动 (Cold Boot)", "不加载快照，完整执行 Android 系统冷开机 (-no-snapshot-load)"),
    WIPE_DATA("重置出厂并启动", "清空模拟器用户数据恢复出厂纯净态启动 (-wipe-data)")
}

data class SystemImageSpec(
    val sdkId: String,
    val apiLevel: Int,
    val androidVersionName: String,
    val tagId: String,
    val abi: String,
    val relativeSysDir: String
) {
    val tagLabel: String
        get() = when {
            tagId.contains("playstore", ignoreCase = true) -> "Google Play"
            tagId.contains("google_apis", ignoreCase = true) -> "Google APIs"
            tagId.contains("aosp_atd", ignoreCase = true) -> "ATD 自动化镜像"
            tagId == "default" -> "AOSP 标准版"
            else -> tagId
        }

    val displayTitle: String
        get() = "Android $androidVersionName (API $apiLevel) · $tagLabel · $abi"

    companion object {
        fun apiToAndroidVersion(api: Int): String = when (api) {
            36 -> "16"
            35 -> "15"
            34 -> "14"
            33 -> "13"
            32 -> "12L"
            31 -> "12"
            30 -> "11"
            29 -> "10"
            28 -> "9.0"
            27 -> "8.1"
            26 -> "8.0"
            25 -> "7.1"
            24 -> "7.0"
            else -> "API $api"
        }
    }
}

/** 预设机型的设备类型。 */
enum class PresetKind(val label: String) {
    SMALL("小屏手机"),
    PHONE("手机"),
    FOLDABLE("折叠屏"),
    TABLET("平板")
}

data class HardwarePreset(
    val id: String,
    val displayName: String,
    val width: Int,
    val height: Int,
    val densityDpi: Int,
    val defaultRamMb: Int = 4096,
    val kind: PresetKind = PresetKind.PHONE
) {
    /** 宽高比，形如 20:9、16:9；横向设备（宽>高）形如 1.2:1 的反向写法会被规整为长边:9。 */
    val aspectLabel: String
        get() {
            val longSide = maxOf(width, height).toDouble()
            val shortSide = minOf(width, height).toDouble()
            val r = longSide * 9.0 / shortSide
            val text = if (kotlin.math.abs(r - r.toInt()) < 0.05) r.toInt().toString() else String.format("%.1f", r)
            return "$text:9"
        }

    companion object {
        val BUILT_IN_PRESETS = listOf(
            HardwarePreset("pixel_8_pro", "Pixel 8 Pro", 1344, 2992, 480, 4096),
            HardwarePreset("pixel_8", "Pixel 8", 1080, 2400, 420, 4096),
            HardwarePreset("pixel_7", "Pixel 7", 1080, 2400, 420, 4096),
            HardwarePreset("medium_phone", "通用测试机 1080P (Medium Phone)", 1080, 2400, 420, 3072),
            HardwarePreset("compact_720p", "紧凑屏测试机 720P", 720, 1280, 320, 2048),
            HardwarePreset("pixel_tablet", "Pixel Tablet 11\"", 1600, 2560, 320, 4096, PresetKind.TABLET),
            HardwarePreset("small_400x800", "小屏 400×800", 400, 800, 240, 2048, PresetKind.SMALL),
            HardwarePreset("small_480x854", "小屏 480×854 (FWVGA)", 480, 854, 240, 2048, PresetKind.SMALL),
            HardwarePreset("small_540x960", "小屏 540×960 (qHD)", 540, 960, 240, 2048, PresetKind.SMALL),
            HardwarePreset("hd_plus_720x1600", "HD+ 720×1600", 720, 1600, 320, 3072),
            HardwarePreset("fhd_1080x1920", "FHD 1080×1920 (16:9)", 1080, 1920, 420, 3072),
            HardwarePreset("pixel_9", "Pixel 9", 1080, 2424, 422, 4096),
            HardwarePreset("pixel_9_pro", "Pixel 9 Pro", 1280, 2856, 495, 4096),
            HardwarePreset("qhd_plus_1440x3120", "QHD+ 1440×3120", 1440, 3120, 560, 6144),
            HardwarePreset("pixel_fold", "Pixel Fold (展开)", 2208, 1840, 420, 4096, PresetKind.FOLDABLE),
            HardwarePreset("pixel_9_pro_fold", "Pixel 9 Pro Fold (展开)", 2076, 2152, 408, 4096, PresetKind.FOLDABLE),
            HardwarePreset("tablet_7", "7\" 平板 800×1280", 800, 1280, 213, 2048, PresetKind.TABLET),
            HardwarePreset("tablet_8", "8\" 平板 1200×1920", 1200, 1920, 283, 3072, PresetKind.TABLET),
            HardwarePreset("tablet_13", "13\" 平板 2064×2752", 2064, 2752, 264, 6144, PresetKind.TABLET)
        )
    }
}
data class AvdItem(
    val name: String,
    val displayName: String,
    val iniFilePath: String,
    val avdFolderPath: String,
    val apiLevel: Int? = null,
    val androidVersion: String = "",
    val tagLabel: String = "",
    val abi: String = "",
    val width: Int? = null,
    val height: Int? = null,
    val densityDpi: Int? = null,
    val ramMb: Int? = null,
    val dataPartitionSize: String = "",
    val hardwareKeyboard: Boolean = true,
    val diskSizeBytes: Long = 0L,
    val runningDeviceSerial: String? = null
) {
    val isRunning: Boolean get() = !runningDeviceSerial.isNullOrBlank()

    val specSummary: String
        get() = buildList {
            if (androidVersion.isNotBlank()) {
                add("Android $androidVersion${apiLevel?.let { " (API $it)" }.orEmpty()}")
            }
            if (abi.isNotBlank()) add(abi)
            if (width != null && height != null) add("${width}x${height}")
            if (ramMb != null) add("${ramMb}MB")
        }.joinToString(" · ").ifBlank { "Android 虚拟设备" }
}

data class CreateAvdRequest(
    val name: String,
    val displayName: String,
    val systemImage: SystemImageSpec,
    val preset: HardwarePreset,
    val ramMb: Int = 4096,
    val storageSizeGb: Int = 8,
    val hardwareKeyboard: Boolean = true
)

data class UpdateAvdConfigRequest(
    val avdName: String,
    val displayName: String,
    val ramMb: Int,
    val storageSizeGb: Int,
    val width: Int,
    val height: Int,
    val densityDpi: Int,
    val hardwareKeyboard: Boolean
)
