package com.yszln.android.androidkit.environment.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.environment.model.SdkPackage

class SdkManagerService(
    private val process: SdkManagerProcess,
    private val toolLocator: SdkToolLocator,
    private val logBus: LogBus
) {
    fun hasSdkManager(): Boolean = toolLocator.resolveSdkManagerExecutable() != null

    suspend fun listPackages(onLine: (String) -> Unit = {}): Result<List<SdkPackage>> = runCatching {
        val res = process.run(listOf("--list"), timeoutMs = 240_000L, autoAnswerYes = false, onLine = onLine)
        check(!res.timedOut) { "获取 SDK 包列表超时，请检查网络" }
        val packages = SdkPackageListParser.parse(res.output)
        check(res.exitCode == 0 || packages.isNotEmpty()) { "获取 SDK 包列表失败: ${res.output.lines().lastOrNull().orEmpty()}" }
        packages
    }

    suspend fun install(ids: List<String>, onLine: (String) -> Unit = {}): Result<Unit> = runCatching {
        require(ids.isNotEmpty()) { "未选择要安装的 SDK 包" }
        val res = process.run(ids, timeoutMs = 3_600_000L, autoAnswerYes = true, onLine = onLine)
        check(!res.timedOut) { "安装超时" }
        check(res.exitCode == 0) { "安装失败: ${res.output.lines().lastOrNull { it.isNotBlank() }.orEmpty()}" }
        logBus.success("SDK", "已安装: ${ids.joinToString()}")
    }

    suspend fun uninstall(ids: List<String>, onLine: (String) -> Unit = {}): Result<Unit> = runCatching {
        require(ids.isNotEmpty()) { "未选择要卸载的 SDK 包" }
        val res = process.run(listOf("--uninstall") + ids, timeoutMs = 600_000L, autoAnswerYes = true, onLine = onLine)
        check(!res.timedOut) { "卸载超时" }
        check(res.exitCode == 0) { "卸载失败: ${res.output.lines().lastOrNull { it.isNotBlank() }.orEmpty()}" }
        logBus.success("SDK", "已卸载: ${ids.joinToString()}")
    }

    suspend fun acceptLicenses(onLine: (String) -> Unit = {}): Result<Unit> = runCatching {
        val res = process.run(listOf("--licenses"), timeoutMs = 300_000L, autoAnswerYes = true, onLine = onLine)
        check(res.exitCode == 0) { "接受协议失败: ${res.output.lines().lastOrNull { it.isNotBlank() }.orEmpty()}" }
        logBus.success("SDK", "已接受全部 SDK 许可协议")
    }
}
