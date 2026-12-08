package com.yszln.android.androidkit.environment.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.ConfigRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.yszln.android.androidkit.environment.model.SdkMirror
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.util.zip.ZipInputStream

/** 从 Google 官方仓库下载 Command-line Tools，解压到 `<sdk>/cmdline-tools/latest`。 */
class CmdlineToolsInstaller(
    private val configRepository: ConfigRepository,
    private val logBus: LogBus
) {
    suspend fun install(sdkRoot: File, onProgress: (String) -> Unit): Result<File> = withContext(Dispatchers.IO) {
        val zipFile = File(configRepository.tempDir, "cmdline-tools.zip.part")
        runCatching {
            sdkRoot.mkdirs()
            check(sdkRoot.isDirectory) { "无法创建 SDK 目录: ${sdkRoot.absolutePath}" }

            val sources = SdkMirror.candidates(configRepository.config.value.sdkMirror)
            var lastError: Throwable? = null
            var ok = false
            for (source in sources) {
                val url = downloadUrl(source.baseUrl)
                logBus.info("SDK", "下载 Command-line Tools（${source.label}）: $url")
                onProgress("正在从${source.label}下载 Command-line Tools ...")
                val r = runCatching { download(url, zipFile, onProgress) }
                if (r.isSuccess) { ok = true; break }
                lastError = r.exceptionOrNull()
                logBus.warn("SDK", "${source.label}下载失败: ${lastError?.message}")
                zipFile.delete()
            }
            if (!ok) throw (lastError ?: IllegalStateException("下载 Command-line Tools 失败"))

            onProgress("正在解压 Command-line Tools ...")
            val latestDir = File(sdkRoot, "cmdline-tools/latest").apply { mkdirs() }
            extract(zipFile, latestDir)

            configRepository.update { it.copy(sdkRootPath = sdkRoot.absolutePath) }
            logBus.success("SDK", "Command-line Tools 已安装到 ${latestDir.absolutePath}")
            sdkRoot
        }.onFailure { e ->
            logBus.error("SDK", "安装 Command-line Tools 失败: ${e.message}")
        }.also { zipFile.delete() }
    }

    private fun downloadUrl(baseUrl: String): String {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        val platform = when {
            os.contains("win") -> "win"
            os.contains("mac") -> "mac"
            else -> "linux"
        }
        return "${baseUrl}commandlinetools-$platform-$TOOLS_BUILD_ID" + "_latest.zip"
    }

    private fun download(url: String, target: File, onProgress: (String) -> Unit) {
        val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            setRequestProperty("User-Agent", "AndroidKit-Desktop/1.0")
        }
        check(conn.responseCode == HttpURLConnection.HTTP_OK) { "下载失败，HTTP 状态码: ${conn.responseCode}" }
        val total = conn.contentLengthLong
        conn.inputStream.use { input ->
            target.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                var lastPct = -1
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    done += n
                    val pct = if (total > 0) (done * 100 / total).toInt() else -1
                    if (pct != lastPct) {
                        lastPct = pct
                        onProgress(if (pct >= 0) "正在下载 Command-line Tools ... $pct%" else "正在下载 Command-line Tools ...")
                    }
                }
            }
        }
        check(target.length() > 1_000_000L) { "下载文件体积异常，请检查网络" }
    }

    private fun extract(zip: File, latestDir: File) {
        val rootCanonical = latestDir.canonicalPath + File.separator
        ZipInputStream(zip.inputStream().buffered()).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val rel = entry.name.removePrefix("cmdline-tools/")
                if (rel.isEmpty() || !entry.name.startsWith("cmdline-tools/")) continue
                val dest = File(latestDir, rel)
                check(dest.canonicalPath.startsWith(rootCanonical)) { "压缩包包含非法路径: ${entry.name}" }
                if (entry.isDirectory) {
                    dest.mkdirs()
                } else {
                    dest.parentFile?.mkdirs()
                    dest.outputStream().use { zis.copyTo(it) }
                    dest.setExecutable(true)
                }
            }
        }
    }

    companion object {
        const val TOOLS_BUILD_ID = "11076708"
    }
}
