package com.yszln.android.androidkit.ios.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.environment.model.GithubMirror
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.util.zip.ZipInputStream

data class IosEnvStatus(
    val driver: IosDriverStatus = IosDriverStatus.NOT_INSTALLED,
    val pythonReady: Boolean = false,
    val packageReady: Boolean = false
) {
    val toolsReady: Boolean get() = pythonReady && packageReady
    val allReady: Boolean get() = driver == IosDriverStatus.READY && toolsReady
}

object IosMirrors {
    const val PYTHON_VERSION = "3.12.8"

    /** 国内镜像在前，官方源兜底。 */
    val PYTHON_ZIP_URLS = listOf(
        "https://mirrors.huaweicloud.com/python/$PYTHON_VERSION/python-$PYTHON_VERSION-embed-amd64.zip",
        "https://registry.npmmirror.com/-/binary/python/$PYTHON_VERSION/python-$PYTHON_VERSION-embed-amd64.zip",
        "https://www.python.org/ftp/python/$PYTHON_VERSION/python-$PYTHON_VERSION-embed-amd64.zip"
    )

    /**
     * 注意：不要用 mirrors.aliyun.com/pypi/get-pip.py，那份是 pip 20.3.4 的陈旧版本，在 Python 3.12 上因缺少 distutils 直接失败。
     * 官方源在前，GitHub raw（含国内加速代理）兜底。
     */
    private const val GET_PIP_RAW = "https://raw.githubusercontent.com/pypa/get-pip/main/public/get-pip.py"
    val GET_PIP_URLS = listOf("https://bootstrap.pypa.io/get-pip.py") +
        GithubMirror.candidates(null).map { it.wrap(GET_PIP_RAW) }

    val PIP_INDEXES = listOf(
        "https://pypi.tuna.tsinghua.edu.cn/simple",
        "https://mirrors.aliyun.com/pypi/simple",
        "https://pypi.org/simple"
    )
}

/** 一键准备 iOS 命令行环境：下载嵌入式 Python -> 引导 pip -> 安装 pymobiledevice3。 */
class IosEnvironmentService(
    private val locator: IosToolLocator,
    private val driverChecker: IosDriverChecker,
    private val executor: ProcessExecutor,
    private val logBus: LogBus,
    private val pythonZipUrls: List<String> = IosMirrors.PYTHON_ZIP_URLS,
    private val getPipUrls: List<String> = IosMirrors.GET_PIP_URLS,
    private val pipIndexes: List<String> = IosMirrors.PIP_INDEXES
) {
    suspend fun status(): IosEnvStatus = IosEnvStatus(
        driver = driverChecker.check(),
        pythonReady = locator.isPythonReady(),
        packageReady = locator.isPackageReady()
    )

    suspend fun isDriverReachable(): Boolean = driverChecker.isUsbmuxReachable()

    suspend fun installTools(onProgress: (String) -> Unit): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            locator.iosDir.mkdirs()

            if (!locator.isPythonReady()) {
                onProgress("正在下载 Python 运行环境 (约 10 MB)...")
                val zip = File(locator.iosDir, "python-embed.zip.part")
                downloadFirst(pythonZipUrls, zip, minBytes = 3_000_000L, label = "Python") { pct ->
                    onProgress("正在下载 Python 运行环境 $pct%")
                }
                onProgress("正在解压 Python...")
                locator.pythonDir.deleteRecursively()
                unzipSafely(zip, locator.pythonDir)
                zip.delete()
                patchPthFiles(locator.pythonDir)
                check(locator.isPythonReady()) { "解压后未找到 python.exe" }
                logBus.success("iOS", "Python 运行环境已就绪: ${locator.pythonDir.absolutePath}")
            }

            if (!locator.isPipReady()) {
                onProgress("正在安装 pip...")
                val getPip = File(locator.iosDir, "get-pip.py")
                var lastError = ""
                // 逐个来源「下载 + 执行」，任一成功即可（避免下载到了却无法运行的陈旧脚本）
                val ok = getPipUrls.any { url ->
                    val downloaded = runCatching {
                        logBus.info("iOS", "下载 get-pip: $url")
                        IosDownloader.fetch(url, getPip, 100_000L) {}
                    }.onFailure {
                        lastError = it.message.orEmpty()
                        getPip.delete()
                        logBus.warn("iOS", "get-pip 下载失败: ${it.message}")
                    }.isSuccess
                    downloaded && pipIndexes.any { index ->
                        val result = executor.execute(
                            locator.pythonCommand(getPip.absolutePath, "--no-warn-script-location", "-i", index),
                            timeoutMs = PIP_TIMEOUT_MS
                        ) { line -> onProgress(line.trim().take(120)) }
                        if (!result.isSuccess) lastError = result.combinedOutput.takeLast(400)
                        result.isSuccess && locator.isPipReady()
                    }
                }
                getPip.delete()
                check(ok) { "安装 pip 失败: $lastError" }
            }

            if (!locator.isPackageReady()) {
                onProgress("正在安装 pymobiledevice3 (首次约 1~3 分钟)...")
                var lastError = ""
                val ok = pipIndexes.any { index ->
                    logBus.info("iOS", "pip install pymobiledevice3 (源: $index)")
                    val result = executor.execute(
                        locator.pythonCommand(
                            "-m", "pip", "install", "--no-warn-script-location",
                            "--disable-pip-version-check", "-i", index, "pymobiledevice3"
                        ),
                        timeoutMs = PIP_TIMEOUT_MS
                    ) { line -> onProgress(line.trim().take(120)) }
                    if (!result.isSuccess) lastError = result.combinedOutput.takeLast(400)
                    result.isSuccess && locator.isPackageReady()
                }
                check(ok) { "安装 pymobiledevice3 失败: $lastError" }
                logBus.success("iOS", "pymobiledevice3 安装完成")
            }
            Unit
        }.onFailure { logBus.error("iOS", it.message ?: "iOS 环境安装失败") }
    }

    private fun downloadFirst(
        urls: List<String>,
        target: File,
        minBytes: Long,
        label: String,
        onProgress: (Int) -> Unit
    ) {
        var lastError: Throwable? = null
        for (url in urls) {
            logBus.info("iOS", "下载 $label: $url")
            val result = runCatching { IosDownloader.fetch(url, target, minBytes, onProgress) }
            if (result.isSuccess) return
            lastError = result.exceptionOrNull()
            target.delete()
            logBus.warn("iOS", "$label 下载失败: ${lastError?.message}")
        }
        throw IllegalStateException("下载 $label 失败: ${lastError?.message}", lastError)
    }

    companion object {
        private const val PIP_TIMEOUT_MS = 20 * 60_000L

        /** 嵌入式 Python 默认禁用 site，需启用并加入 site-packages 才能使用 pip 安装的包。 */
        fun patchPthContent(original: String): String {
            val lines = original.lines().map { it.trimEnd('\r') }.toMutableList()
            val siteIdx = lines.indexOfFirst { it.trim().trimStart('#').trim() == "import site" }
            if (siteIdx >= 0) lines[siteIdx] = "import site" else lines.add("import site")
            if (lines.none { it.trim().equals("Lib\\site-packages", ignoreCase = true) }) {
                lines.add(maxOf(siteIdx, 0), "Lib\\site-packages")
            }
            return lines.filter { it.isNotBlank() }.joinToString("\r\n", postfix = "\r\n")
        }

        internal fun patchPthFiles(pythonDir: File) {
            pythonDir.listFiles { f -> f.name.endsWith("._pth") }?.forEach { f ->
                f.writeText(patchPthContent(f.readText()))
            }
        }

        /** 解压并阻止 zip 条目逃逸出目标目录。 */
        internal fun unzipSafely(zip: File, dest: File) {
            dest.mkdirs()
            val base = dest.canonicalFile
            ZipInputStream(zip.inputStream().buffered()).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val out = File(base, entry.name).canonicalFile
                    require(out.path == base.path || out.path.startsWith(base.path + File.separator)) {
                        "压缩包包含非法路径: ${entry.name}"
                    }
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { zis.copyTo(it) }
                    }
                }
            }
        }
    }
}

internal object IosDownloader {
    fun fetch(url: String, target: File, minBytes: Long, onProgress: (Int) -> Unit) {
        var currentUrl = url
        var redirects = 0
        var connection: HttpURLConnection
        while (true) {
            connection = (URI(currentUrl).toURL().openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 60_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "AndroidKit-Desktop/1.0")
            }
            val code = connection.responseCode
            if (code in 301..308) {
                val location = connection.getHeaderField("Location") ?: error("下载重定向缺少目标地址")
                currentUrl = URI(currentUrl).resolve(location).toString()
                if (++redirects > 5) error("下载重定向次数过多")
                continue
            }
            if (code != HttpURLConnection.HTTP_OK) error("HTTP 状态码: $code")
            break
        }
        val total = connection.contentLengthLong
        target.parentFile?.mkdirs()
        connection.inputStream.use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(32 * 1024)
                var downloaded = 0L
                var lastPct = -1
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    downloaded += read
                    if (total > 0) {
                        val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress(pct)
                        }
                    }
                }
            }
        }
        if (target.length() < minBytes) error("下载文件体积异常（可能返回了错误页面）")
    }
}
