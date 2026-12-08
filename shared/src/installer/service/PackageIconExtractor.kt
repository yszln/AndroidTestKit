package com.yszln.android.androidkit.installer.service

import net.dongliu.apk.parser.ApkFile
import org.jetbrains.skia.Image as SkiaImage
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * 从 `.apk` 或 `.aab` 安装包中提取应用启动图标（支持 PNG / WebP / JPG、Android 8.0+ Adaptive Icon 前景背景合成及资源混淆包兜底）。
 */
object PackageIconExtractor {

    private val RASTER_EXTENSIONS = setOf("png", "webp", "jpg", "jpeg")
    private val EXCLUDED_KEYWORDS = listOf("notification", "stat_sys", "ic_stat", "splash", "banner", "abc_", "design_", "mtrl_", "common_google")

    fun extractIconBytes(file: File, preferredIconNameHint: String = ""): ByteArray? {
        if (!file.isFile) return null
        val ext = file.extension.lowercase(Locale.ROOT)
        return when (ext) {
            "apk" -> extractFromApk(file, preferredIconNameHint)
            "aab" -> extractFromZipArchive(file, preferredIconNameHint)
            else -> extractFromZipArchive(file, preferredIconNameHint)
        }
    }

    private fun extractFromApk(file: File, hint: String): ByteArray? {
        var manifestIconBaseName = hint.trim()
        val fromApkParser = runCatching {
            ApkFile(file).use { apk ->
                apk.preferredLocale = Locale.SIMPLIFIED_CHINESE
                val metaIconPath = apk.apkMeta.icon.orEmpty()
                if (manifestIconBaseName.isEmpty() && metaIconPath.isNotBlank()) {
                    manifestIconBaseName = baseResourceName(metaIconPath)
                }

                val validFaces = apk.allIcons.orEmpty().filter { face ->
                    val path = face.path.orEmpty()
                    val data = face.data
                    data != null && data.isNotEmpty() &&
                        !path.endsWith(".xml", ignoreCase = true) &&
                        !path.endsWith(".9.png", ignoreCase = true) &&
                        canDecodeImage(data)
                }

                val standalone = validFaces
                    .filter { face ->
                        val p = face.path.orEmpty().lowercase(Locale.ROOT)
                        !p.contains("foreground") && !p.contains("background") && !p.contains("monochrome")
                    }
                    .maxByOrNull { it.data.size }

                if (standalone != null) return@use standalone.data

                val fg = validFaces.filter { it.path.orEmpty().contains("foreground", ignoreCase = true) }
                    .maxByOrNull { it.data.size }
                val bg = validFaces.filter { it.path.orEmpty().contains("background", ignoreCase = true) }
                    .maxByOrNull { it.data.size }
                if (fg != null) {
                    return@use composeAdaptiveIconBytes(fg.data, bg?.data)
                }
                null
            }
        }.getOrNull()

        return fromApkParser ?: extractFromZipArchive(file, manifestIconBaseName)
    }

    fun extractFromZipArchive(file: File, preferredBaseName: String = ""): ByteArray? = runCatching {
        ZipFile(file).use { zip ->
            val cleanPreferred = preferredBaseName.trim().lowercase(Locale.ROOT)
            val allEntries = zip.entries().asSequence()
                .filter { !it.isDirectory && it.size in 64L..(2L * 1024L * 1024L) }
                .toList()

            val imageEntries = allEntries.filter { entry ->
                val lower = entry.name.lowercase(Locale.ROOT)
                if (lower.endsWith(".9.png") || lower.startsWith("meta-inf/") || lower.startsWith("assets/")) {
                    false
                } else {
                    val ext = lower.substringAfterLast('.', "")
                    ext in RASTER_EXTENSIONS ||
                        ((lower.startsWith("res/") || lower.startsWith("base/res/") || lower.startsWith("r/")) && ext.isEmpty())
                }
            }

            // 1. 优先查找完整的非分层启动器图标（如 mipmap-xxxhdpi/ic_launcher.webp / .png）
            val standaloneCandidates = imageEntries
                .mapNotNull { entry ->
                    val score = scoreStandaloneIcon(entry, cleanPreferred)
                    if (score > 0) entry to score else null
                }
                .sortedByDescending { it.second }

            for ((entry, _) in standaloneCandidates) {
                val bytes = readZipBytes(zip, entry) ?: continue
                if (canDecodeImage(bytes)) return@use bytes
            }

            // 2. 现代 Android (minSdk >= 26) 自适应图标：合成 *_foreground 与可选 *_background
            val fgCandidates = imageEntries
                .filter { entry ->
                    val base = baseResourceName(entry.name).lowercase(Locale.ROOT)
                    (base.contains("foreground") || (cleanPreferred.isNotEmpty() && base == "${cleanPreferred}_foreground")) &&
                        (base.contains("launcher") || base.contains("icon") || base.contains("logo") || entry.name.contains("/mipmap", ignoreCase = true))
                }
                .sortedByDescending { densityScore(it.name) * 10_000L + it.size.coerceAtMost(9_999L) }

            if (fgCandidates.isNotEmpty()) {
                val bestFgEntry = fgCandidates.firstOrNull { entry ->
                    readZipBytes(zip, entry)?.let(::canDecodeImage) == true
                }
                if (bestFgEntry != null) {
                    val fgBytes = readZipBytes(zip, bestFgEntry)!!
                    val fgPrefix = baseResourceName(bestFgEntry.name).lowercase(Locale.ROOT).removeSuffix("_foreground")
                    val bestBgEntry = imageEntries
                        .filter { entry ->
                            val base = baseResourceName(entry.name).lowercase(Locale.ROOT)
                            base == "${fgPrefix}_background" || base == "ic_launcher_background"
                        }
                        .sortedByDescending { densityScore(it.name) * 10_000L + it.size.coerceAtMost(9_999L) }
                        .firstOrNull()
                    val bgBytes = bestBgEntry?.let { readZipBytes(zip, it) }?.takeIf(::canDecodeImage)
                    return@use composeAdaptiveIconBytes(fgBytes, bgBytes)
                }
            }

            // 3. 任何位于 mipmap-* 目录下的非背景/单色图像（mipmap 专用于存放启动图标）
            val anyMipmap = imageEntries
                .filter { entry ->
                    val lower = entry.name.lowercase(Locale.ROOT)
                    lower.contains("mipmap") && !lower.contains("background") && !lower.contains("monochrome")
                }
                .sortedByDescending { densityScore(it.name) * 10_000L + it.size.coerceAtMost(9_999L) }

            for (entry in anyMipmap) {
                val bytes = readZipBytes(zip, entry) ?: continue
                if (canDecodeImage(bytes)) return@use bytes
            }

            // 4. 资源混淆兜底（如 AndResGuard 的 r/a/a.png）：扫描正方形合理尺寸图标
            val obfuscatedCandidates = imageEntries
                .filter { it.size in 512L..(256L * 1024L) }
                .sortedByDescending { it.size }
                .take(40)

            var bestSquareBytes: ByteArray? = null
            var bestSquareWidth = 0
            for (entry in obfuscatedCandidates) {
                val bytes = readZipBytes(zip, entry) ?: continue
                val dims = decodeDimensions(bytes) ?: continue
                if (dims.first == dims.second && dims.first in 64..512 && dims.first > bestSquareWidth) {
                    bestSquareWidth = dims.first
                    bestSquareBytes = bytes
                    if (bestSquareWidth >= 144) break
                }
            }
            bestSquareBytes
        }
    }.getOrNull()

    /**
     * 将 Adaptive Icon 的前景层（108dp 含外圈 1/6 安全出血边距）与可选背景层合成为标准方形 PNG 字节流。
     */
    private fun composeAdaptiveIconBytes(fgBytes: ByteArray, bgBytes: ByteArray?): ByteArray {
        return runCatching {
            val fgImg = SkiaImage.makeFromEncoded(fgBytes)
            val bgImg = bgBytes?.let { runCatching { SkiaImage.makeFromEncoded(it) }.getOrNull() }

            val targetSize = fgImg.width.coerceIn(128, 256)
            val surface = Surface.makeRasterN32Premul(targetSize, targetSize)
            val canvas = surface.canvas
            val dstRect = Rect.makeLTRB(0f, 0f, targetSize.toFloat(), targetSize.toFloat())

            if (bgImg != null) {
                val bgInsetX = bgImg.width * 0.15f
                val bgInsetY = bgImg.height * 0.15f
                val bgSrc = Rect.makeLTRB(bgInsetX, bgInsetY, bgImg.width - bgInsetX, bgImg.height - bgInsetY)
                canvas.drawImageRect(bgImg, bgSrc, dstRect)
            } else {
                // 若背景在 XML 中为纯色资源，提供干净柔和的白色衬底避免深浅主题下透明前景失真
                val bgPaint = Paint().apply {
                    color = 0xFFFFFFFF.toInt()
                    isAntiAlias = true
                }
                canvas.drawRect(dstRect, bgPaint)
            }

            // Adaptive Icon 官方规范外圈各约 16.6% 为出血区，适度裁剪 14% 使主体饱满清晰
            val fgInsetX = fgImg.width * 0.14f
            val fgInsetY = fgImg.height * 0.14f
            val fgSrc = Rect.makeLTRB(fgInsetX, fgInsetY, fgImg.width - fgInsetX, fgImg.height - fgInsetY)
            canvas.drawImageRect(fgImg, fgSrc, dstRect)

            val snapshot = surface.makeImageSnapshot()
            val encoded = snapshot.encodeToData()?.bytes
            snapshot.close()
            surface.close()
            bgImg?.close()
            fgImg.close()
            if (encoded != null && encoded.isNotEmpty()) encoded else fgBytes
        }.getOrDefault(fgBytes)
    }

    private fun scoreStandaloneIcon(entry: ZipEntry, preferredBaseName: String): Int {
        val fullLower = entry.name.lowercase(Locale.ROOT)
        val base = baseResourceName(fullLower)
        if (base.contains("foreground") || base.contains("background") || base.contains("monochrome")) return 0
        if (EXCLUDED_KEYWORDS.any { base.contains(it) }) return 0

        val isMipmap = fullLower.contains("/mipmap") || fullLower.startsWith("mipmap")
        val isDrawable = fullLower.contains("/drawable") || fullLower.startsWith("drawable")

        val nameScore = when {
            preferredBaseName.isNotEmpty() && base == preferredBaseName -> 1000
            preferredBaseName.isNotEmpty() && base == "${preferredBaseName}_round" -> 980
            base == "ic_launcher" -> 900
            base == "ic_launcher_round" -> 880
            base == "app_icon" || base == "ic_app" || base == "launcher_icon" -> 820
            base == "icon" || base == "logo" || base == "ic_logo" || base == "app_logo" -> if (isMipmap || isDrawable) 760 else 0
            base.contains("ic_launcher") || base.contains("app_icon") -> 700
            else -> 0
        }
        if (nameScore == 0) return 0

        val dirBonus = when {
            isMipmap -> 300
            isDrawable -> 100
            else -> 0
        }
        return nameScore + dirBonus + densityScore(fullLower) * 25
    }

    private fun densityScore(pathLower: String): Int = when {
        pathLower.contains("xxxhdpi") -> 6
        pathLower.contains("xxhdpi") -> 5
        pathLower.contains("xhdpi") -> 4
        pathLower.contains("hdpi") -> 3
        pathLower.contains("mdpi") -> 2
        pathLower.contains("anydpi") -> 1
        else -> 2
    }

    private fun baseResourceName(path: String): String {
        val fileName = path.substringAfterLast('/')
        return fileName.substringBefore('.')
    }

    private fun readZipBytes(zip: ZipFile, entry: ZipEntry): ByteArray? = runCatching {
        zip.getInputStream(entry).use { it.readBytes() }
    }.getOrNull()

    private fun canDecodeImage(bytes: ByteArray): Boolean =
        decodeDimensions(bytes) != null

    private fun decodeDimensions(bytes: ByteArray): Pair<Int, Int>? = runCatching {
        val img = SkiaImage.makeFromEncoded(bytes)
        val w = img.width
        val h = img.height
        img.close()
        if (w > 0 && h > 0) w to h else null
    }.getOrNull()
}
