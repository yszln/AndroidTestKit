package com.yszln.android.androidkit.device.service

import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.device.model.ConnectionType
import com.yszln.android.androidkit.device.model.DeviceState

object AdbOutputParser {

    fun parseDevicesOutput(output: String): List<AdbDevice> {
        val devices = mutableListOf<AdbDevice>()
        output.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() ||
                line.startsWith("List of devices attached", ignoreCase = true) ||
                line.startsWith("*")
            ) {
                return@forEach
            }

            val tokens = line.split(Regex("""\s+"""))
            if (tokens.size < 2) return@forEach

            val serial = tokens[0]
            val (state, kvStartIndex) = if (tokens.size >= 3 &&
                tokens[1].equals("no", ignoreCase = true) &&
                tokens[2].startsWith("permissions", ignoreCase = true)
            ) {
                DeviceState.NO_PERMISSIONS to 3
            } else {
                DeviceState.fromRaw(tokens[1]) to 2
            }

            val attrs = mutableMapOf<String, String>()
            for (i in kvStartIndex until tokens.size) {
                val token = tokens[i]
                val sep = token.indexOf(':')
                if (sep > 0 && sep < token.length - 1) {
                    attrs[token.substring(0, sep)] = token.substring(sep + 1)
                }
            }

            val connType = AdbDevice.detectConnectionType(serial)
            val inferredIp = if (connType == ConnectionType.WIRELESS && serial.contains(":")) {
                val hostPart = serial.substringBefore(":")
                if (hostPart.matches(Regex("""^\d{1,3}(?:\.\d{1,3}){3}$"""))) hostPart else null
            } else null

            devices.add(
                AdbDevice(
                    serial = serial,
                    state = state,
                    connectionType = connType,
                    modelHint = attrs["model"].orEmpty(),
                    productHint = attrs["product"].orEmpty(),
                    transportId = attrs["transport_id"].orEmpty(),
                    ipAddress = inferredIp
                )
            )
        }
        return devices
    }

    fun parseDeviceDetailsOutput(base: AdbDevice, shellOutput: String): AdbDevice {
        val kv = mutableMapOf<String, String>()
        shellOutput.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("__") && trimmed.contains("__=")) {
                val idx = trimmed.indexOf('=')
                if (idx > 0) kv[trimmed.substring(0, idx)] = trimmed.substring(idx + 1).trim()
            }
        }

        val brand = kv["__BRAND__"].orEmpty()
        val model = kv["__MODEL__"].orEmpty()
        val marketing = kv["__MKT1__"]?.takeIf { it.isNotBlank() } ?: kv["__MKT2__"].orEmpty()
        val release = kv["__REL__"].orEmpty()
        val sdk = kv["__SDK__"]?.toIntOrNull()
        val primaryAbi = kv["__ABI__"].orEmpty()
        val abis = kv["__ABILIST__"].orEmpty().split(',').map { it.trim() }.filter { it.isNotBlank() }

        val wmSizeRaw = kv["__WMSIZE__"].orEmpty()
        val overrideSize = Regex("""Override size:\s*(\d+x\d+)""").find(wmSizeRaw)?.groupValues?.getOrNull(1)
        val physicalSize = Regex("""Physical size:\s*(\d+x\d+)""").find(wmSizeRaw)?.groupValues?.getOrNull(1)

        val wmDensRaw = kv["__WMDENS__"].orEmpty()
        val overrideDens = Regex("""Override density:\s*(\d+)""").find(wmDensRaw)?.groupValues?.getOrNull(1)
        val physicalDens = Regex("""Physical density:\s*(\d+)""").find(wmDensRaw)?.groupValues?.getOrNull(1)

        val battery = kv["__BAT__"]?.let {
            Regex("""level:\s*(\d+)""").find(it)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }

        val wlanIp = extractIpv4FromOutput(kv["__WLAN__"].orEmpty()) ?: base.ipAddress
        val avdName = kv["__AVD1__"]?.takeIf { it.isNotBlank() }
            ?: kv["__AVD2__"]?.takeIf { it.isNotBlank() }
            ?: base.avdName

        return base.copy(
            brand = brand,
            model = model,
            marketingName = marketing,
            androidVersion = release,
            sdkInt = sdk,
            primaryAbi = primaryAbi,
            supportedAbis = if (abis.isNotEmpty()) abis else listOfNotNull(primaryAbi.takeIf { it.isNotBlank() }),
            resolution = overrideSize ?: physicalSize.orEmpty(),
            densityDpi = (overrideDens ?: physicalDens)?.let { "$it dpi" }.orEmpty(),
            batteryLevel = battery,
            ipAddress = wlanIp,
            avdName = avdName
        )
    }

    fun extractIpv4FromOutput(text: String): String? {
        for (pattern in listOf("""inet\s+(\d{1,3}(?:\.\d{1,3}){3})""", """src\s+(\d{1,3}(?:\.\d{1,3}){3})""")) {
            val ip = Regex(pattern).find(text)?.groupValues?.getOrNull(1)
            if (ip != null && !ip.startsWith("127.")) return ip
        }
        return null
    }
}
