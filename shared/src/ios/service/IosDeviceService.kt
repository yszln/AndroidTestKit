package com.yszln.android.androidkit.ios.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.CommandResult
import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.ios.model.IosApp
import com.yszln.android.androidkit.ios.model.IosConnection
import com.yszln.android.androidkit.ios.model.IosFileDomain
import com.yszln.android.androidkit.ios.model.IosFileEntry
import com.yszln.android.androidkit.ios.model.IosProcess
import com.yszln.android.androidkit.ios.model.IosDevice
import com.yszln.android.androidkit.ios.model.IosDeviceState
import java.io.File

/** 通过 `pymobiledevice3` 命令行与 iOS 设备交互。所有外部进程调用均走 [ProcessExecutor]，便于测试。 */
class IosDeviceService(
    private val locator: IosToolLocator,
    private val executor: ProcessExecutor,
    private val logBus: LogBus
) {
    private suspend fun run(
        args: List<String>,
        udid: String? = null,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        logCommand: Boolean = true,
        onLine: ((String) -> Unit)? = null
    ): CommandResult {
        val full = locator.cliCommand(*args.toTypedArray()) + (udid?.let { listOf("--udid", it) } ?: emptyList())
        if (logCommand) logBus.command("iOS", listOf("pymobiledevice3") + args + (udid?.let { listOf("--udid", it) } ?: emptyList()))
        return executor.execute(full, timeoutMs = timeoutMs, onLine = onLine)
    }

    private suspend fun runTool(
        args: List<String>,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        logCommand: Boolean = true,
        onLine: ((String) -> Unit)? = null
    ): CommandResult {
        if (logCommand) logBus.command("iOS", listOf("ios_tools.py") + args)
        return executor.execute(locator.toolsCommand(*args.toTypedArray()), timeoutMs = timeoutMs, onLine = onLine)
    }

    private fun CommandResult.failure(prefix: String): Throwable =
        IllegalStateException("$prefix: ${IosOutputParser.summarizeError(combinedOutput).ifBlank { "退出码 $exitCode" }}")

    /** 当前连接的设备（有线与无线）。单个 Python 进程完成，适合轮询。 */
    suspend fun listDevices(logCommand: Boolean = false): Result<List<Pair<String, IosConnection>>> {
        val r = runTool(listOf("devices"), logCommand = logCommand, timeoutMs = 20_000L)
        if (!r.isSuccess) return Result.failure(r.failure("读取 iOS 设备列表失败"))
        return Result.success(IosOutputParser.parseDeviceList(r.stdout))
    }
    /** 读取单台设备的详细信息。未信任或异常时返回带状态的占位设备，不抛异常。 */
    suspend fun readDevice(udid: String): IosDevice {
        val info = run(listOf("lockdown", "info"), udid, timeoutMs = 45_000L)
        if (!info.isSuccess) {
            val state = if (IosOutputParser.looksLikeTrustProblem(info.combinedOutput)) IosDeviceState.UNTRUSTED else IosDeviceState.ERROR
            return IosDevice(udid = udid, state = state, errorMessage = IosOutputParser.summarizeError(info.combinedOutput))
        }
        val device = IosOutputParser.parseDeviceInfo(udid, info.stdout)
            ?: return IosDevice(udid = udid, state = IosDeviceState.ERROR, errorMessage = "无法解析设备信息")
        return device.copy(batteryLevel = readBattery(udid))
    }

    suspend fun readBattery(udid: String): Int? {
        val r = run(listOf("lockdown", "get", "com.apple.mobile.battery", "BatteryCurrentCapacity"), udid, timeoutMs = 20_000L, logCommand = false)
        return if (r.isSuccess) IosOutputParser.parseBatteryLevel(r.stdout) else null
    }

    suspend fun listApps(udid: String): Result<List<IosApp>> {
        val r = run(listOf("apps", "list"), udid, timeoutMs = 60_000L)
        if (!r.isSuccess) return Result.failure(r.failure("读取应用列表失败"))
        return Result.success(IosOutputParser.parseApps(r.stdout))
    }

    suspend fun installIpa(udid: String, ipa: File): Result<Unit> {
        if (!ipa.isFile) return Result.failure(IllegalArgumentException("安装包不存在: ${ipa.absolutePath}"))
        if (!ipa.name.endsWith(".ipa", ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("iOS 仅支持安装 .ipa 文件"))
        }
        val r = run(listOf("apps", "install", ipa.absolutePath), udid, timeoutMs = 10 * 60_000L)
        return if (r.isSuccess) Result.success(Unit) else Result.failure(r.failure("安装失败"))
    }

    suspend fun uninstall(udid: String, bundleId: String): Result<Unit> {
        val r = run(listOf("apps", "uninstall", bundleId), udid, timeoutMs = 120_000L)
        return if (r.isSuccess) Result.success(Unit) else Result.failure(r.failure("卸载失败"))
    }

    suspend fun restart(udid: String): Result<Unit> {
        val r = run(listOf("diagnostics", "restart"), udid, timeoutMs = 30_000L)
        return if (r.isSuccess) Result.success(Unit) else Result.failure(r.failure("重启失败"))
    }

    suspend fun shutdown(udid: String): Result<Unit> {
        val r = run(listOf("diagnostics", "shutdown"), udid, timeoutMs = 30_000L)
        return if (r.isSuccess) Result.success(Unit) else Result.failure(r.failure("关机失败"))
    }

    /** 启动应用。依赖开发者模式与开发者镜像：首次失败时自动挂载镜像后重试一次。 */
    suspend fun launchApp(device: IosDevice, bundleId: String): Result<String> {
        val result = runDeveloperCommand(device, listOf("developer", "dvt", "launch", bundleId))
        return result.map { it.stdout.trim().ifBlank { "已启动 $bundleId" } }
    }

    suspend fun screenshot(device: IosDevice, outFile: File): Result<File> {
        outFile.parentFile?.mkdirs()
        val result = runDeveloperCommand(device, listOf("developer", "dvt", "screenshot", outFile.absolutePath))
        return result.mapCatching {
            check(outFile.isFile && outFile.length() > 0L) { "截图文件未生成" }
            outFile
        }
    }

    private suspend fun runDeveloperCommand(device: IosDevice, args: List<String>): Result<CommandResult> {
        // iOS 17+ 开发者服务需要隧道；--userspace 在进程内建立，无需管理员权限。
        val tunnelArgs = if ((device.osMajor ?: 0) >= 17) listOf("--userspace") else emptyList()
        var r = run(args + tunnelArgs, device.udid, timeoutMs = 90_000L)
        if (!r.isSuccess) {
            logBus.info("iOS", "开发者服务不可用，尝试自动挂载开发者镜像后重试...")
            val mount = run(listOf("mounter", "auto-mount") + tunnelArgs, device.udid, timeoutMs = 10 * 60_000L)
            if (mount.isSuccess) r = run(args + tunnelArgs, device.udid, timeoutMs = 90_000L)
        }
        if (r.isSuccess) return Result.success(r)
        val summary = IosOutputParser.summarizeError(r.combinedOutput)
        return Result.failure(
            IllegalStateException("${summary.ifBlank { "执行失败" }}（请确认设备已开启「设置 → 隐私与安全性 → 开发者模式」并保持解锁）")
        )
    }

    // ---------- 文件（AFC / 崩溃日志 / 应用沙盒） ----------

    private fun fsArgs(udid: String, domain: IosFileDomain, bundle: String, op: String, vararg params: String): List<String> =
        buildList {
            add("fs"); add("--udid"); add(udid); add("--domain"); add(domain.id)
            if (bundle.isNotBlank()) { add("--bundle"); add(bundle) }
            add(op); addAll(params)
        }

    suspend fun fsList(udid: String, domain: IosFileDomain, bundle: String, path: String): Result<List<IosFileEntry>> {
        val r = runTool(fsArgs(udid, domain, bundle, "ls", path), timeoutMs = 90_000L, logCommand = false)
        return if (r.isSuccess) Result.success(IosOutputParser.parseFileList(r.stdout)) else Result.failure(r.failure("读取目录失败"))
    }

    suspend fun fsReadText(udid: String, domain: IosFileDomain, bundle: String, path: String): Result<Pair<String, Boolean>> {
        val r = runTool(fsArgs(udid, domain, bundle, "cat", path), timeoutMs = 90_000L, logCommand = false)
        if (!r.isSuccess) return Result.failure(r.failure("读取文件失败"))
        return IosOutputParser.parseCat(r.stdout)?.let { Result.success(it) } ?: Result.failure(IllegalStateException("无法解析文件内容"))
    }

    /** 下载文件到 [local]；目录则下载到 [local] 目录之内（保留原目录名）。 */
    suspend fun fsPull(udid: String, domain: IosFileDomain, bundle: String, remote: String, local: File): Result<Unit> =
        fsSimple("下载失败", fsArgs(udid, domain, bundle, "pull", remote, local.absolutePath), 30 * 60_000L)

    /** 上传文件到 [remote]；本地为目录时 [remote] 是目标目录。 */
    suspend fun fsPush(udid: String, domain: IosFileDomain, bundle: String, local: File, remote: String): Result<Unit> =
        fsSimple("上传失败", fsArgs(udid, domain, bundle, "push", local.absolutePath, remote), 30 * 60_000L)

    suspend fun fsRemove(udid: String, domain: IosFileDomain, bundle: String, path: String): Result<Unit> =
        fsSimple("删除失败", fsArgs(udid, domain, bundle, "rm", path), 5 * 60_000L)

    suspend fun fsMkdir(udid: String, domain: IosFileDomain, bundle: String, path: String): Result<Unit> =
        fsSimple("新建文件夹失败", fsArgs(udid, domain, bundle, "mkdir", path), 60_000L)

    suspend fun fsRename(udid: String, domain: IosFileDomain, bundle: String, from: String, to: String): Result<Unit> =
        fsSimple("重命名失败", fsArgs(udid, domain, bundle, "mv", from, to), 60_000L)

    private suspend fun fsSimple(prefix: String, args: List<String>, timeoutMs: Long): Result<Unit> {
        val r = runTool(args, timeoutMs = timeoutMs)
        return if (r.isSuccess) Result.success(Unit) else Result.failure(r.failure(prefix))
    }

    // ---------- 设备与进程 ----------

    suspend fun listProcesses(udid: String): Result<List<IosProcess>> {
        val r = run(listOf("processes", "ps"), udid, timeoutMs = 60_000L, logCommand = false)
        return if (r.isSuccess) Result.success(IosOutputParser.parseProcesses(r.stdout)) else Result.failure(r.failure("读取进程列表失败"))
    }

    suspend fun killProcess(device: IosDevice, pid: Int): Result<Unit> =
        runDeveloperCommand(device, listOf("developer", "dvt", "kill", pid.toString())).map { }

    suspend fun killApp(device: IosDevice, bundleId: String): Result<Unit> =
        runDeveloperCommand(device, listOf("developer", "dvt", "pkill", bundleId, "--bundle")).map { }

    /** 电池详情（IORegistry）。 */
    suspend fun batteryDetails(udid: String): Result<Map<String, String>> {
        val r = run(listOf("diagnostics", "battery", "single"), udid, timeoutMs = 45_000L, logCommand = false)
        return if (r.isSuccess) Result.success(IosOutputParser.parseFlatJson(r.stdout)) else Result.failure(r.failure("读取电池信息失败"))
    }

    suspend fun renameDevice(udid: String, name: String): Result<Unit> {
        val r = run(listOf("lockdown", "device-name", name), udid, timeoutMs = 30_000L)
        return if (r.isSuccess) Result.success(Unit) else Result.failure(r.failure("重命名失败"))
    }

    suspend fun sleepDevice(udid: String): Result<Unit> {
        val r = run(listOf("diagnostics", "sleep"), udid, timeoutMs = 30_000L)
        return if (r.isSuccess) Result.success(Unit) else Result.failure(r.failure("休眠失败"))
    }

    /** 是否允许此电脑通过 Wi-Fi 连接设备（无线调试的前提，需设备与电脑在同一局域网）。 */
    suspend fun wifiConnectionsEnabled(udid: String): Result<Boolean> {
        val r = run(listOf("lockdown", "wifi-connections"), udid, timeoutMs = 30_000L, logCommand = false)
        if (!r.isSuccess) return Result.failure(r.failure("读取无线连接状态失败"))
        return Result.success(r.stdout.contains("true", ignoreCase = true))
    }

    suspend fun setWifiConnections(udid: String, enabled: Boolean): Result<Unit> {
        val r = run(listOf("lockdown", "wifi-connections", if (enabled) "on" else "off"), udid, timeoutMs = 30_000L)
        return if (r.isSuccess) Result.success(Unit) else Result.failure(r.failure("设置无线连接失败"))
    }

    suspend fun developerModeEnabled(udid: String): Result<Boolean> {
        val r = run(listOf("amfi", "developer-mode-status"), udid, timeoutMs = 30_000L, logCommand = false)
        if (!r.isSuccess) return Result.failure(r.failure("读取开发者模式状态失败"))
        return Result.success(r.stdout.trim().equals("true", ignoreCase = true))
    }

    /** 开启开发者模式（设备会重启）。 */
    suspend fun enableDeveloperMode(udid: String): Result<Unit> {
        val r = run(listOf("amfi", "enable-developer-mode"), udid, timeoutMs = 60_000L)
        return if (r.isSuccess) Result.success(Unit) else Result.failure(r.failure("开启开发者模式失败"))
    }

    /** 下载并挂载开发者镜像（需联网，首次可能较慢）。 */
    suspend fun mountDeveloperImage(device: IosDevice): Result<Unit> {
        val tunnelArgs = if ((device.osMajor ?: 0) >= 17) listOf("--userspace") else emptyList()
        val r = run(listOf("mounter", "auto-mount") + tunnelArgs, device.udid, timeoutMs = 10 * 60_000L)
        return if (r.isSuccess) Result.success(Unit) else Result.failure(r.failure("挂载开发者镜像失败"))
    }
    /** 持续输出系统日志，直到协程被取消。每一行通过 [onLine] 回调。 */
    suspend fun streamSyslog(udid: String, onLine: (String) -> Unit): CommandResult =
        run(listOf("syslog", "live"), udid, timeoutMs = SYSLOG_MAX_MS, onLine = onLine)

    companion object {
        private const val DEFAULT_TIMEOUT_MS = 60_000L
        private const val SYSLOG_MAX_MS = 24 * 60 * 60_000L
    }
}
