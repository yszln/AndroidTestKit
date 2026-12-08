package com.yszln.android.androidkit.environment.service

import com.yszln.android.androidkit.console.service.LogBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.yszln.android.androidkit.environment.model.SdkMirror
import java.io.File

data class SdkManagerRunResult(val exitCode: Int, val output: String, val timedOut: Boolean)

/** 以流式输出方式运行 sdkmanager，并自动应答 y（接受协议/确认安装）。 */
class SdkManagerProcess(
    private val toolLocator: SdkToolLocator,
    private val logBus: LogBus
) {
    suspend fun run(
        args: List<String>,
        timeoutMs: Long,
        autoAnswerYes: Boolean,
        onLine: (String) -> Unit = {}
    ): SdkManagerRunResult = withContext(Dispatchers.IO) {
        val exe = toolLocator.resolveSdkManagerExecutable()
            ?: error("未找到 sdkmanager，请先下载初始化 Command-line Tools")
        val root = toolLocator.resolveAndroidSdkRoot()
            ?: error("尚未配置 Android SDK 根目录")

        val mirror = pickAvailableMirror()
        val cmd = listOf(exe, "--sdk_root=${root.absolutePath}") + args
        logBus.command("SDK", cmd)
        mirror?.let { logBus.info("SDK", "使用下载源: ${it.label} (${it.baseUrl})") }

        val process = ProcessBuilder(cmd).apply {
            applyJavaHome(environment())
            // 通过 SDK_TEST_BASE_URL 让 sdkmanager 改用镜像站的仓库地址（须以 / 结尾）；官方源则不设置
            if (mirror != null && !mirror.isOfficial) environment()["SDK_TEST_BASE_URL"] = mirror.baseUrl else environment().remove("SDK_TEST_BASE_URL")
            redirectErrorStream(true)
        }.start()

        if (autoAnswerYes) {
            runCatching {
                process.outputStream.writer().use { w -> repeat(60) { w.write("y\n") } }
            }
        } else {
            runCatching { process.outputStream.close() }
        }

        val buffer = StringBuilder()
        var timedOut = false
        coroutineScope {
            val watchdog = launch {
                delay(timeoutMs)
                timedOut = true
                process.destroyForcibly()
            }
            process.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.forEach { raw ->
                    val line = raw.trim()
                    if (line.isNotEmpty()) {
                        buffer.appendLine(line)
                        onLine(line)
                    }
                }
            }
            watchdog.cancel()
        }
        val code = runCatching { process.waitFor() }.getOrDefault(-1)
        SdkManagerRunResult(code, buffer.toString(), timedOut)
    }

    /**
     * 按「所选 → 腾讯云 → 其它国内镜像 → 官方」的顺序探测第一个可访问的下载源（读取 repository2-3.xml），
     * 结果缓存 10 分钟，避免每次调用都探测。全部不可达时返回 null（不设置环境变量，由 sdkmanager 直连官方）。
     */
    private suspend fun pickAvailableMirror(): SdkMirror? {
        val selected = toolLocator.currentMirror()
        cached?.let { (id, at, m) -> if (id == selected.id && System.currentTimeMillis() - at < 600_000L) return m }
        for (candidate in SdkMirror.candidates(selected.id)) {
            if (probe(candidate)) {
                if (candidate != selected) logBus.warn("SDK", "${selected.label}不可用，已自动切换到${candidate.label}")
                cached = Triple(selected.id, System.currentTimeMillis(), candidate)
                return candidate
            }
            logBus.warn("SDK", "下载源 ${candidate.label} 无法访问，尝试下一个")
        }
        cached = Triple(selected.id, System.currentTimeMillis(), null)
        return null
    }

    private suspend fun probe(mirror: SdkMirror): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val conn = java.net.URI(mirror.probeUrl).toURL().openConnection() as java.net.HttpURLConnection
            conn.requestMethod = "HEAD"
            conn.connectTimeout = 6_000
            conn.readTimeout = 6_000
            conn.setRequestProperty("User-Agent", "AndroidKit-Desktop/1.0")
            conn.responseCode in 200..299
        }.getOrDefault(false)
    }

    private var cached: Triple<String, Long, SdkMirror?>? = null

    private fun applyJavaHome(env: MutableMap<String, String>) {
        val current = env["JAVA_HOME"].orEmpty()
        if (current.isNotBlank() && File(current).isDirectory) return
        val javaHome = toolLocator.resolveJavaExecutable()
            ?.let { File(it).parentFile?.parentFile }
            ?.takeIf { it.isDirectory }
            ?: return
        env["JAVA_HOME"] = javaHome.absolutePath
    }
}
