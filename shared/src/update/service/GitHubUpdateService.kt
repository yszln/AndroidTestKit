package com.yszln.android.androidkit.update.service

import com.google.gson.Gson
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

internal data class UpdateRelease(
    val version: String,
    val installerUrl: String?,
    val portableUrl: String?
)

internal class GitHubUpdateService(
    private val repository: String = System.getProperty("androidkit.github.repository", ""),
    /** GitHub 加速代理前缀，按尝试顺序排列；空字符串表示直连官方。默认直连（测试使用）。 */
    private val prefixes: () -> List<String> = { listOf("") },
    private val request: (URI) -> String? = ::fetchRelease
) {
    val canCheck = repository.matches(Regex("[A-Za-z0-9-]+/[A-Za-z0-9_.-]+")) &&
        repository.substringAfter('/') !in listOf(".", "..")

    suspend fun check(currentVersion: String): UpdateRelease? = runInterruptible(Dispatchers.IO) {
        val current = parseVersion(currentVersion) ?: error("Invalid current version")
        check(canCheck)
        val apiUrl = "https://api.github.com/repos/$repository/releases/latest"
        val candidates = prefixes().ifEmpty { listOf("") }
        var response: String? = null
        var lastError: Exception? = null
        for (prefix in candidates) {
            val r = runCatching { request(URI(prefix + apiUrl)) }
            r.exceptionOrNull()?.let { lastError = it as? Exception ?: RuntimeException(it); return@let }
            if (r.getOrNull() != null) { response = r.getOrNull(); break }
        }
        if (response == null) {
            if (lastError is UpdateRequestException) throw lastError as UpdateRequestException
            if (lastError != null) throw UpdateRequestException("无法连接 GitHub，请检查网络或在「环境SDK」中切换 GitHub 加速。")
            throw UpdateRequestException("仓库不可访问，或尚未发布正式版本。")
        }
        val release = Gson().fromJson(response, Release::class.java) ?: error("Empty release response")
        if (release.draft || release.prerelease) throw UpdateRequestException("GitHub 尚未提供正式版本。")
        val tag = release.tag_name?.takeIf { it.startsWith('v') }
            ?: throw UpdateRequestException("GitHub 发布标签格式无效。")
        val version = tag.removePrefix("v")
        val latest = parseVersion(version) ?: throw UpdateRequestException("GitHub 发布标签格式无效。")
        if (latest <= current) return@runInterruptible null

        fun assetUrl(suffix: String): String? {
            val filename = "AndroidKit-$version-windows-$suffix"
            return release.assets.orEmpty().firstOrNull { it.name == filename && it.state == "uploaded" }
                ?.let { candidates.first() + "https://github.com/$repository/releases/download/$tag/$filename" }
        }
        val installer = assetUrl("setup.exe")
        val portable = assetUrl("portable.zip")
        if (installer == null && portable == null) throw UpdateRequestException("新版本尚未提供 Windows 下载包。")
        UpdateRelease(version, installer, portable)
    }

    private class Release(
        val tag_name: String?,
        val draft: Boolean,
        val prerelease: Boolean,
        val assets: List<Asset>?
    )

    private class Asset(val name: String?, val state: String?)
}

internal class UpdateRequestException(message: String) : IOException(message)

private val versionPattern = Regex("(0|[1-9][0-9]{0,2})\\.(0|[1-9][0-9]{0,2})\\.(0|[1-9][0-9]{0,4})")

private fun parseVersion(value: String): Long? {
    val match = versionPattern.matchEntire(value) ?: return null
    val (major, minor, patch) = match.groupValues.drop(1).map(String::toInt)
    if (major > 255 || minor > 255 || patch > 65535) return null
    return major * 16777216L + minor * 65536L + patch
}

private fun fetchRelease(uri: URI): String? {
    val request = HttpRequest.newBuilder(uri)
        .timeout(Duration.ofSeconds(15))
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", "AndroidKit")
        .build()
    val response = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build()
        .send(request, HttpResponse.BodyHandlers.ofString())
    return when (response.statusCode()) {
        200 -> response.body()
        404 -> null
        403, 429 -> throw UpdateRequestException("GitHub 暂时限制访问，请稍后重试。")
        else -> throw UpdateRequestException("GitHub 返回 HTTP ${response.statusCode()}。")
    }
}
