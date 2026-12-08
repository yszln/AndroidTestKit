package com.yszln.android.androidkit.emulator.service

import com.yszln.android.androidkit.emulator.model.AvdItem
import com.yszln.android.androidkit.emulator.model.CreateAvdRequest
import com.yszln.android.androidkit.emulator.model.SystemImageSpec
import java.io.File

object AvdIniCodec {

    fun sanitizeAvdName(raw: String): String {
        return raw.trim()
            .replace(' ', '_')
            .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
            .trim('_')
    }

    fun parseAvdFromIni(
        iniFile: File,
        avdHome: File,
        runningSerialByLowerName: Map<String, String>
    ): AvdItem? {
        if (!iniFile.isFile) return null
        val avdName = iniFile.nameWithoutExtension
        val rootIni = readIniMap(iniFile)

        val folder = rootIni["path"]?.let { File(it) }?.takeIf { it.isDirectory }
            ?: File(avdHome, "$avdName.avd")
        if (!folder.isDirectory) return null

        val cfgFile = File(folder, "config.ini")
        val cfg = if (cfgFile.isFile) readIniMap(cfgFile) else emptyMap()

        val displayName = cfg["avd.ini.displayname"]?.takeIf { it.isNotBlank() }
            ?: avdName.replace('_', ' ')

        val sysDir = cfg["image.sysdir.1"].orEmpty().replace('\\', '/')
        val apiFromSysDir = Regex("""android-(\d+)""").find(sysDir)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val apiFromTarget = Regex("""android-(\d+)""").find(rootIni["target"].orEmpty())?.groupValues?.getOrNull(1)?.toIntOrNull()
        val apiLevel = apiFromSysDir ?: apiFromTarget
        val androidVer = apiLevel?.let { SystemImageSpec.apiToAndroidVersion(it) }.orEmpty()

        val tagId = cfg["tag.id"].orEmpty()
        val tagLabel = when {
            tagId.contains("playstore", ignoreCase = true) -> "Google Play"
            tagId.contains("google_apis", ignoreCase = true) -> "Google APIs"
            tagId.isNotBlank() -> tagId
            else -> ""
        }

        val abi = cfg["abi.type"]?.takeIf { it.isNotBlank() }
            ?: cfg["hw.cpu.arch"]?.takeIf { it.isNotBlank() }
            ?: sysDir.trim('/').substringAfterLast('/', "")

        val width = cfg["hw.lcd.width"]?.toIntOrNull()
        val height = cfg["hw.lcd.height"]?.toIntOrNull()
        val density = cfg["hw.lcd.density"]?.toIntOrNull()
        val ramMb = cfg["hw.ramSize"]?.filter { it.isDigit() }?.toIntOrNull()
        val dataSize = cfg["disk.dataPartition.size"].orEmpty()
        val keyboard = !cfg["hw.keyboard"].equals("no", ignoreCase = true)
        val diskBytes = folder.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L

        return AvdItem(
            name = avdName,
            displayName = displayName,
            iniFilePath = iniFile.absolutePath,
            avdFolderPath = folder.absolutePath,
            apiLevel = apiLevel,
            androidVersion = androidVer,
            tagLabel = tagLabel,
            abi = abi,
            width = width,
            height = height,
            densityDpi = density,
            ramMb = ramMb,
            dataPartitionSize = dataSize,
            hardwareKeyboard = keyboard,
            diskSizeBytes = diskBytes,
            runningDeviceSerial = runningSerialByLowerName[avdName.lowercase()]
        )
    }

    fun readIniMap(file: File): LinkedHashMap<String, String> {
        val map = linkedMapOf<String, String>()
        if (!file.isFile) return map
        file.useLines(Charsets.UTF_8) { lines ->
            lines.forEach { raw ->
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) return@forEach
                val eq = line.indexOf('=')
                if (eq > 0) map[line.substring(0, eq).trim()] = line.substring(eq + 1).trim()
            }
        }
        return map
    }

    fun writeIniMap(file: File, map: Map<String, String>) {
        file.parentFile?.mkdirs()
        file.writeText(
            buildString { map.forEach { (k, v) -> append(k).append('=').appendLine(v) } },
            Charsets.UTF_8
        )
    }

    fun buildAvdConfigMap(
        base: Map<String, String>,
        avdName: String,
        req: CreateAvdRequest
    ): LinkedHashMap<String, String> {
        val img = req.systemImage
        val cpuArch = when {
            img.abi.contains("x86_64") -> "x86_64"
            img.abi.contains("x86") -> "x86"
            img.abi.contains("arm64") -> "arm64"
            else -> "arm"
        }
        val playStore = img.tagId.contains("playstore", ignoreCase = true)

        return LinkedHashMap<String, String>(base).apply {
            put("AvdId", avdName)
            put("avd.ini.displayname", req.displayName.trim().ifBlank { avdName.replace('_', ' ') })
            put("avd.ini.encoding", "UTF-8")
            put("PlayStore.enabled", if (playStore) "true" else "false")
            put("abi.type", img.abi)
            put("hw.cpu.arch", cpuArch)
            put("hw.cpu.ncore", "4")
            put("image.sysdir.1", img.relativeSysDir)
            put("tag.id", img.tagId)
            put("tag.display", img.tagLabel)
            put("hw.device.manufacturer", "Google")
            put("hw.device.name", req.preset.id)
            put("hw.lcd.width", req.preset.width.toString())
            put("hw.lcd.height", req.preset.height.toString())
            put("hw.lcd.density", req.preset.densityDpi.toString())
            put("hw.ramSize", req.ramMb.coerceIn(1024, 32768).toString())
            put("disk.dataPartition.size", "${req.storageSizeGb.coerceIn(2, 128)}G")
            put("hw.keyboard", if (req.hardwareKeyboard) "yes" else "no")
            put("hw.gpu.enabled", "yes")
            put("hw.gpu.mode", "auto")
            put("hw.mainKeys", "no")
            put("hw.sdCard", "yes")
            put("sdcard.size", "512M")
            put("hw.accelerometer", "yes")
            put("hw.audioInput", "yes")
            put("hw.battery", "yes")
            put("hw.camera.back", "virtualscene")
            put("hw.camera.front", "emulated")
            put("hw.gps", "yes")
            put("fastboot.forceColdBoot", "no")
        }
    }
}
