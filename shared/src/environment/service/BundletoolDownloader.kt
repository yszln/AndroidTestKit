package com.yszln.android.androidkit.environment.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.ConfigRepository
import com.yszln.android.androidkit.environment.model.GithubMirror
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URI

class BundletoolDownloader(
    private val configRepository: ConfigRepository,
    private val logBus: LogBus
) {
    /** 按「所选 GitHub 加速 → 其它加速 → 官方直连」的顺序依次尝试下载。 */
    suspend fun downloadOfficialBundletool(
        version: String = DEFAULT_VERSION,
        onProgress: (Int) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        val originalUrl = "https://github.com/google/bundletool/releases/download/$version/bundletool-all-$version.jar"
        val targetFile = File(configRepository.toolsDir, "bundletool.jar")
        val tempFile = File(configRepository.toolsDir, "bundletool.jar.part")

        var lastError: Throwable? = null
        for (mirror in GithubMirror.candidates(configRepository.config.value.githubMirror)) {
            val url = mirror.wrap(originalUrl)
            logBus.info("Bundletool", "下载 bundletool v$version（${mirror.label}）: $url")
            val result = runCatching { fetch(url, tempFile, onProgress) }
            if (result.isSuccess) {
                return@withContext runCatching {
                    if (targetFile.exists()) targetFile.delete()
                    check(tempFile.renameTo(targetFile)) { "无法保存 bundletool.jar 到 ${targetFile.absolutePath}" }
                    configRepository.update { it.copy(bundletoolPath = targetFile.absolutePath) }
                    logBus.success("Bundletool", "成功下载并配置 bundletool: ${targetFile.absolutePath}")
                    targetFile
                }.onFailure { e ->
                    tempFile.delete()
                    logBus.error("Bundletool", "保存 bundletool 失败: ${e.message}")
                }
            }
            lastError = result.exceptionOrNull()
            tempFile.delete()
            logBus.warn("Bundletool", "${mirror.label}下载失败: ${lastError?.message}")
        }
        val message = "下载 bundletool 失败: ${lastError?.message}。可手动下载后在「环境SDK」中指定 bundletool.jar"
        logBus.error("Bundletool", message)
        Result.failure(IllegalStateException(message, lastError))
    }

    private fun fetch(url: String, tempFile: File, onProgress: (Int) -> Unit) {
        var currentUrl = url
        var redirects = 0
        var connection: HttpURLConnection
        while (true) {
            connection = (URI(currentUrl).toURL().openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "AndroidKit-Desktop/1.0")
            }
            val code = connection.responseCode
            if (code in 301..308) {
                currentUrl = connection.getHeaderField("Location") ?: error("下载重定向缺少目标地址")
                if (++redirects > 5) error("下载重定向次数过多")
                continue
            }
            if (code != HttpURLConnection.HTTP_OK) error("HTTP 状态码: $code")
            break
        }

        val totalBytes = connection.contentLengthLong
        connection.inputStream.use { input ->
            tempFile.outputStream().use { output ->
                val buffer = ByteArray(32 * 1024)
                var downloaded = 0L
                var lastPct = -1
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    downloaded += read
                    if (totalBytes > 0) {
                        val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress(pct)
                        }
                    }
                }
            }
        }
        if (tempFile.length() < 1_000_000L) error("下载文件体积异常（可能返回了错误页面）")
    }

    companion object {
        const val DEFAULT_VERSION = "1.17.2"
    }
}