package com.yszln.android.androidkit.installer.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.installer.model.PackageType
import com.yszln.android.androidkit.installer.model.ParsedPackageInfo
import com.yszln.android.androidkit.environment.service.SdkToolLocator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.dongliu.apk.parser.ApkFile
import java.io.File
import java.util.Locale
import java.util.zip.ZipFile

class PackageParserService(
    private val toolLocator: SdkToolLocator,
    private val executor: ProcessExecutor,
    private val logBus: LogBus
) {
    suspend fun parsePackage(filePath: String): Result<ParsedPackageInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(filePath.trim())
            require(file.isFile) { "安装包文件不存在: ${file.path}" }
            val type = PackageType.fromFileName(file.name)
                ?: error("不支持的文件格式 (${file.extension})，请选择 .apk 或 .aab 文件")

            when (type) {
                PackageType.APK -> parseApk(file)
                PackageType.AAB -> parseAab(file)
            }
        }.onFailure { e ->
            logBus.error("Parser", "解析安装包失败: ${e.message}")
        }
    }

    private fun parseApk(file: File): ParsedPackageInfo {
        val abis = extractZipAbis(file, libSegment = "lib/")
        val iconBytes = PackageIconExtractor.extractIconBytes(file)
        val signed = hasApkSignature(file)
        return ApkFile(file).use { apkFile ->
            apkFile.preferredLocale = Locale.SIMPLIFIED_CHINESE
            val meta = apkFile.apkMeta

            ParsedPackageInfo(
                filePath = file.absolutePath,
                fileName = file.name,
                fileSizeBytes = file.length(),
                type = PackageType.APK,
                appName = meta.label.orEmpty(),
                packageName = meta.packageName.orEmpty(),
                versionName = meta.versionName.orEmpty(),
                versionCode = meta.versionCode,
                minSdk = meta.minSdkVersion.orEmpty(),
                targetSdk = meta.targetSdkVersion.orEmpty(),
                supportedAbis = abis,
                permissions = meta.usesPermissions.filterNotNull(),
                iconBytes = iconBytes,
                isSigned = signed,
                parseWarning = if (!signed) "检测到该 APK 尚未签名，将走自定义/随机签名流程签名后安装" else null
            )
        }
    }

    private suspend fun parseAab(file: File): ParsedPackageInfo {
        val abis = extractZipAbis(file, libSegment = "/lib/")
        val dumpCmd = toolLocator.buildBundletoolCommand("dump", "manifest", "--bundle=${file.absolutePath}")

        if (dumpCmd != null) {
            val res = executor.execute(dumpCmd, timeoutMs = 20_000L)
            if (res.isSuccess && res.stdout.isNotBlank()) {
                val xml = res.stdout
                val pkg = Regex("""\bpackage="([^"]+)"""").find(xml)?.groupValues?.getOrNull(1).orEmpty()
                val vCode = Regex("""android:versionCode="(\d+)"""").find(xml)?.groupValues?.getOrNull(1)?.toLongOrNull()
                val vName = Regex("""android:versionName="([^"]+)"""").find(xml)?.groupValues?.getOrNull(1).orEmpty()
                val minSdk = Regex("""android:minSdkVersion="([^"]+)"""").find(xml)?.groupValues?.getOrNull(1).orEmpty()
                val targetSdk = Regex("""android:targetSdkVersion="([^"]+)"""").find(xml)?.groupValues?.getOrNull(1).orEmpty()
                val label = Regex("""<application[^>]*android:label="([^"@][^"]*)"""").find(xml)?.groupValues?.getOrNull(1).orEmpty()
                val iconRefName = Regex("""<application[^>]*android:icon="@(?:mipmap|drawable)/([^"]+)"""")
                    .find(xml)?.groupValues?.getOrNull(1).orEmpty()
                val perms = Regex("""<uses-permission[^>]*android:name="([^"]+)"""").findAll(xml)
                    .mapNotNull { it.groupValues.getOrNull(1) }.distinct().toList()
                val iconBytes = PackageIconExtractor.extractIconBytes(file, preferredIconNameHint = iconRefName)

                return ParsedPackageInfo(
                    filePath = file.absolutePath,
                    fileName = file.name,
                    fileSizeBytes = file.length(),
                    type = PackageType.AAB,
                    appName = label.ifBlank { file.nameWithoutExtension },
                    packageName = pkg,
                    versionName = vName,
                    versionCode = vCode,
                    minSdk = minSdk,
                    targetSdk = targetSdk,
                    supportedAbis = abis,
                    permissions = perms,
                    iconBytes = iconBytes
                )
            }
        }

        val iconBytes = PackageIconExtractor.extractIconBytes(file)
        val fallbackMeta = extractAabManifestMetaFallback(file)
        return ParsedPackageInfo(
            filePath = file.absolutePath,
            fileName = file.name,
            fileSizeBytes = file.length(),
            type = PackageType.AAB,
            appName = file.nameWithoutExtension,
            packageName = fallbackMeta.first,
            versionName = fallbackMeta.second,
            supportedAbis = abis,
            iconBytes = iconBytes,
            parseWarning = if (dumpCmd == null) "尚未配置 bundletool.jar（已预提取包名，安装前请一键下载官方 bundletool）"
            else "无法通过 bundletool 读取完整 AAB 清单信息"
        )
    }

    /**
     * 当尚未配置 `bundletool.jar` 时，直接从 AAB 内 `base/manifest/AndroidManifest.xml` (Protobuf 格式)
     * 零依赖提取 `package` 与 `versionName`，确保首次拖入即可匹配「包名-签名-密码」数据库。
     */
    private fun extractAabManifestMetaFallback(file: File): Pair<String, String> = runCatching {
        ZipFile(file).use { zip ->
            val entry = zip.getEntry("base/manifest/AndroidManifest.xml") ?: return@use "" to ""
            val bytes = zip.getInputStream(entry).use { input ->
                val maxRead = 64 * 1024
                val buf = ByteArray(minOf(entry.size.coerceAtLeast(0L).toInt().let { if (it == 0) maxRead else it }, maxRead))
                var offset = 0
                while (offset < buf.size) {
                    val read = input.read(buf, offset, buf.size - offset)
                    if (read <= 0) break
                    offset += read
                }
                if (offset == buf.size) buf else buf.copyOf(offset)
            }
            val pkg = findProtobufXmlAttributeValue(bytes, "package")
                .takeIf { Regex("""^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z0-9_]+)+$""").matches(it) }
                .orEmpty()
            val verName = findProtobufXmlAttributeValue(bytes, "versionName")
            pkg to verName
        }
    }.getOrDefault("" to "")

    private fun findProtobufXmlAttributeValue(data: ByteArray, attrName: String): String {
        val nameBytes = attrName.toByteArray(Charsets.UTF_8)
        // AAPT2 Resources.XmlAttribute: field 2 (0x12) = name, field 3 (0x1A) = value
        val pattern = ByteArray(2 + nameBytes.size + 1)
        pattern[0] = 0x12
        pattern[1] = nameBytes.size.toByte()
        System.arraycopy(nameBytes, 0, pattern, 2, nameBytes.size)
        pattern[pattern.lastIndex] = 0x1A

        outer@ for (i in 0..(data.size - pattern.size - 2)) {
            for (j in pattern.indices) {
                if (data[i + j] != pattern[j]) continue@outer
            }
            var pos = i + pattern.size
            var strLen = 0
            var shift = 0
            while (pos < data.size && shift < 28) {
                val b = data[pos].toInt() and 0xFF
                pos++
                strLen = strLen or ((b and 0x7F) shl shift)
                if ((b and 0x80) == 0) break
                shift += 7
            }
            if (strLen in 1..256 && pos + strLen <= data.size) {
                return String(data, pos, strLen, Charsets.UTF_8).trim()
            }
        }
        return ""
    }

    private fun extractZipAbis(file: File, libSegment: String): List<String> = runCatching {
        val found = linkedSetOf<String>()
        ZipFile(file).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val name = entries.nextElement().name
                if (libSegment == "lib/") {
                    if (name.startsWith("lib/") && name.endsWith(".so")) {
                        val parts = name.split('/')
                        if (parts.size >= 3) found.add(parts[1])
                    }
                } else {
                    val idx = name.indexOf("/lib/")
                    if (idx >= 0 && name.endsWith(".so")) {
                        val abi = name.substring(idx + 5).substringBefore('/', "")
                        if (abi.isNotBlank()) found.add(abi)
                    }
                }
            }
        }
        found.toList()
    }.getOrDefault(emptyList())

    companion object {
        private val APK_SIG_BLOCK_MAGIC = "APK Sig Block 42".toByteArray(Charsets.US_ASCII)

        //检测 `.apk` 是否已签名：兼容 V1 JAR 签名 (`META-INF/*.RSA|DSA|EC`) 与 V2/V3/V4 `APK Sig Block 42`。
        fun hasApkSignature(file: File): Boolean {
            if (!file.isFile) return false
            val hasV1 = runCatching {
                ZipFile(file).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.isDirectory || entry.size <= 0L) continue
                        val nameUpper = entry.name.uppercase(Locale.ROOT)
                        if (nameUpper.startsWith("META-INF/") &&
                            nameUpper.indexOf('/', 9) < 0 &&
                            (nameUpper.endsWith(".RSA") || nameUpper.endsWith(".DSA") || nameUpper.endsWith(".EC"))
                        ) {
                            return@use true
                        }
                    }
                    false
                }
            }.getOrDefault(false)
            if (hasV1) return true

            return hasApkSigningBlockV2Plus(file)
        }

        private fun hasApkSigningBlockV2Plus(file: File): Boolean = runCatching {
            java.io.RandomAccessFile(file, "r").use { raf ->
                val fileLen = raf.length()
                if (fileLen < 54L) return@use false
                val maxTail = minOf(fileLen, 65557L).toInt()
                val tail = ByteArray(maxTail)
                raf.seek(fileLen - maxTail)
                raf.readFully(tail)

                var eocdIdx = -1
                for (i in (tail.size - 22) downTo 0) {
                    if (tail[i] == 0x50.toByte() &&
                        tail[i + 1] == 0x4B.toByte() &&
                        tail[i + 2] == 0x05.toByte() &&
                        tail[i + 3] == 0x06.toByte()
                    ) {
                        val commentLen = ((tail[i + 20].toInt() and 0xFF) or ((tail[i + 21].toInt() and 0xFF) shl 8))
                        if (i + 22 + commentLen == tail.size) {
                            eocdIdx = i
                            break
                        }
                    }
                }
                if (eocdIdx < 0) {
                    for (i in (tail.size - 22) downTo 0) {
                        if (tail[i] == 0x50.toByte() &&
                            tail[i + 1] == 0x4B.toByte() &&
                            tail[i + 2] == 0x05.toByte() &&
                            tail[i + 3] == 0x06.toByte()
                        ) {
                            eocdIdx = i
                            break
                        }
                    }
                }
                if (eocdIdx < 0) return@use false

                val cdOffset = (tail[eocdIdx + 16].toLong() and 0xFFL) or
                    ((tail[eocdIdx + 17].toLong() and 0xFFL) shl 8) or
                    ((tail[eocdIdx + 18].toLong() and 0xFFL) shl 16) or
                    ((tail[eocdIdx + 19].toLong() and 0xFFL) shl 24)

                if (cdOffset < 32L || cdOffset > fileLen) return@use false
                val magicBuf = ByteArray(16)
                raf.seek(cdOffset - 16L)
                raf.readFully(magicBuf)
                magicBuf.contentEquals(APK_SIG_BLOCK_MAGIC)
            }
        }.getOrDefault(false)
    }
}
