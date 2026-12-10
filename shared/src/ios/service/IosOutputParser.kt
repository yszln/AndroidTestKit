package com.yszln.android.androidkit.ios.service

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yszln.android.androidkit.ios.model.IosApp
import com.yszln.android.androidkit.ios.model.IosConnection
import com.yszln.android.androidkit.ios.model.IosDevice
import com.yszln.android.androidkit.ios.model.IosFileEntry
import com.yszln.android.androidkit.ios.model.IosProcess
import com.yszln.android.androidkit.ios.model.IosDeviceState
import com.yszln.android.androidkit.ios.model.IosLogEntry
import com.yszln.android.androidkit.ios.model.IosLogLevel

/** 解析 `pymobiledevice3` 命令行输出（JSON 与 syslog 文本行）。全部为纯函数，便于单元测试。 */
object IosOutputParser {

    /** 兼容前后混入日志文本的情况，截取第一个 JSON 对象或数组。 */
    private fun parseJson(text: String): JsonElement? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        runCatching { return JsonParser.parseString(trimmed) }
        val start = trimmed.indexOfFirst { it == '[' || it == '{' }
        if (start < 0) return null
        val closer = if (trimmed[start] == '[') ']' else '}'
        val end = trimmed.lastIndexOf(closer)
        if (end <= start) return null
        return runCatching { JsonParser.parseString(trimmed.substring(start, end + 1)) }.getOrNull()
    }

    private fun JsonObject.str(key: String): String =
        get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

    /** `usbmux list --simple` 输出：UDID 字符串数组（兼容对象数组）。 */
    fun parseUdidList(text: String): List<String> {
        val array = parseJson(text) as? JsonArray ?: return emptyList()
        return array.mapNotNull { el ->
            when {
                el.isJsonPrimitive -> el.asString
                el.isJsonObject -> el.asJsonObject.str("Identifier").ifBlank { el.asJsonObject.str("UniqueDeviceID") }
                else -> null
            }?.trim()?.takeIf { it.isNotEmpty() }
        }.distinct()
    }

    /** `lockdown info` 输出的全部键值转换为 [IosDevice]。 */
    fun parseDeviceInfo(udid: String, text: String): IosDevice? {
        val obj = parseJson(text) as? JsonObject ?: return null
        return IosDevice(
            udid = udid,
            state = IosDeviceState.READY,
            name = obj.str("DeviceName"),
            deviceClass = obj.str("DeviceClass"),
            productType = obj.str("ProductType"),
            osVersion = obj.str("ProductVersion"),
            buildVersion = obj.str("BuildVersion"),
            serialNumber = obj.str("SerialNumber"),
            modelNumber = obj.str("ModelNumber"),
            cpuArchitecture = obj.str("CPUArchitecture"),
            wifiAddress = obj.str("WiFiAddress")
        )
    }

    /** `lockdown get com.apple.mobile.battery BatteryCurrentCapacity` 输出：0-100 的整数。 */
    fun parseBatteryLevel(text: String): Int? =
        Regex("""\d{1,3}""").find(text.trim())?.value?.toIntOrNull()?.takeIf { it in 0..100 }

    /** `apps list` 输出：bundleId -> 应用信息的字典。 */
    fun parseApps(text: String): List<IosApp> {
        val obj = parseJson(text) as? JsonObject ?: return emptyList()
        return obj.entrySet().mapNotNull { (bundleId, value) ->
            val info = value as? JsonObject ?: return@mapNotNull null
            val name = info.str("CFBundleDisplayName").ifBlank { info.str("CFBundleName") }.ifBlank { bundleId }
            IosApp(
                bundleId = bundleId,
                name = name,
                version = info.str("CFBundleShortVersionString"),
                build = info.str("CFBundleVersion"),
                type = info.str("ApplicationType").ifBlank { "User" }
            )
        }.sortedWith(compareBy<IosApp> { !it.isUserApp }.thenBy { it.name.lowercase() })
    }

    /** `ios_tools.py devices` 输出：[{"udid":..,"connection":"USB"|"Network"}]；同一设备同时有线与无线时取有线。 */
    fun parseDeviceList(text: String): List<Pair<String, IosConnection>> {
        val array = parseJson(text) as? JsonArray ?: return emptyList()
        val byUdid = LinkedHashMap<String, IosConnection>()
        array.forEach { el ->
            val obj = el as? JsonObject ?: return@forEach
            val udid = obj.str("udid").trim().ifEmpty { return@forEach }
            val connection = if (obj.str("connection").equals("USB", ignoreCase = true)) IosConnection.USB else IosConnection.WIFI
            if (byUdid[udid] != IosConnection.USB) byUdid[udid] = connection
        }
        return byUdid.map { it.key to it.value }
    }

    /** `ios_tools.py fs ... ls` 输出：{"path":..,"entries":[{name,isDir,isLink,size,mtime}]}。 */
    fun parseFileList(text: String): List<IosFileEntry> {
        val entries = (parseJson(text) as? JsonObject)?.getAsJsonArray("entries") ?: return emptyList()
        return entries.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val name = o.str("name").ifEmpty { return@mapNotNull null }
            IosFileEntry(
                name = name,
                isDir = o.get("isDir")?.asBoolean ?: false,
                isLink = o.get("isLink")?.asBoolean ?: false,
                size = o.get("size")?.takeIf { it.isJsonPrimitive }?.asLong ?: 0L,
                mtime = o.str("mtime").replace('T', ' ')
            )
        }
    }

    /** `ios_tools.py fs ... cat` 输出：{"text":..,"truncated":bool}。 */
    fun parseCat(text: String): Pair<String, Boolean>? {
        val o = parseJson(text) as? JsonObject ?: return null
        return o.str("text") to (o.get("truncated")?.asBoolean ?: false)
    }

    /** `processes ps` 输出：{pid: {ProcessName: ..}}。 */
    fun parseProcesses(text: String): List<IosProcess> {
        val obj = parseJson(text) as? JsonObject ?: return emptyList()
        return obj.entrySet().mapNotNull { (pid, value) ->
            val id = pid.toIntOrNull() ?: return@mapNotNull null
            val info = value as? JsonObject
            val name = info?.str("ProcessName").orEmpty().ifBlank { info?.str("RealAppName").orEmpty() }
            IosProcess(id, name.ifBlank { "(未知)" })
        }.sortedBy { it.name.lowercase() }
    }

    /** 把 JSON 对象最外层的基础类型字段展开为键值表（电池、诊断信息展示用）。 */
    fun parseFlatJson(text: String): Map<String, String> {
        val obj = parseJson(text) as? JsonObject ?: return emptyMap()
        val result = LinkedHashMap<String, String>()
        obj.entrySet().forEach { (k, v) -> if (v.isJsonPrimitive) result[k] = v.asString }
        return result
    }

    private val SYSLOG_REGEX = Regex(
        """^(\d{4}-\d{2}-\d{2}[ T]\d{2}:\d{2}:\d{2}(?:[.,]\d+)?(?:Z|[+-]\d{2}:?\d{2})?)\s+(.*?)(?:\{([^}]*)})?\[(\d+)]\s+<(\w+)>:\s?(.*)$"""
    )

    /** `syslog live` 的文本行：`时间 进程{镜像}[pid] <LEVEL>: 内容`。无法匹配时保留整行。 */
    fun parseSyslogLine(raw: String): IosLogEntry {
        val line = raw.trimEnd()
        val m = SYSLOG_REGEX.matchEntire(line) ?: return IosLogEntry(raw = line)
        val level = when (m.groupValues[5].uppercase()) {
            "DEBUG" -> IosLogLevel.DEBUG
            "INFO" -> IosLogLevel.INFO
            "NOTICE" -> IosLogLevel.NOTICE
            "ERROR" -> IosLogLevel.ERROR
            "FAULT" -> IosLogLevel.FAULT
            else -> IosLogLevel.OTHER
        }
        return IosLogEntry(
            raw = line,
            timestamp = m.groupValues[1],
            process = m.groupValues[2],
            pid = m.groupValues[4],
            level = level,
            message = m.groupValues[6]
        )
    }

    private val TRUST_KEYWORDS = listOf(
        "pairing", "pair record", "trust", "passwordprotected", "passcode",
        "userdeniedpairing", "invalidhostid", "notpaired"
    )

    /** 根据失败输出判断设备是否只是尚未信任此电脑。 */
    fun looksLikeTrustProblem(output: String): Boolean {
        val lower = output.lowercase()
        return TRUST_KEYWORDS.any { it in lower }
    }

    /** 取输出中最有信息量的一行用于界面提示（跳过 Traceback 帧与空行）。 */
    fun summarizeError(output: String): String {
        val lines = output.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val meaningful = lines.lastOrNull { line ->
            !line.startsWith("File ") && !line.startsWith("Traceback") && !line.startsWith("^") && !line.startsWith("Run again")
        } ?: lines.lastOrNull().orEmpty()
        return meaningful.replace(Regex("""^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}\s+\S+\s+\S+\s+"""), "").take(240)
    }
}
