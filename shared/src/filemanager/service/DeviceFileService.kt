package com.yszln.android.androidkit.filemanager.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.filemanager.model.DeviceFileEntry
import com.yszln.android.androidkit.filemanager.model.DeviceFileType
import com.yszln.android.androidkit.filemanager.service.RemotePathParser.joinRemotePath
import com.yszln.android.androidkit.filemanager.service.RemotePathParser.normalizeRemotePath
import com.yszln.android.androidkit.filemanager.service.RemotePathParser.resolveSandboxContext
import com.yszln.android.androidkit.filemanager.service.RemotePathParser.shellSingleQuote
import com.yszln.android.androidkit.environment.service.SdkToolLocator
import java.io.File
import java.util.UUID

class DeviceFileService(
    private val toolLocator: SdkToolLocator,
    private val executor: ProcessExecutor,
    private val logBus: LogBus,
    private val syncClient: AdbSyncClient = AdbSyncClient(toolLocator, executor, logBus)
) {
    private fun requireAdb(): String = toolLocator.resolveAdbExecutable()
        ?: throw IllegalStateException("未检测到 adb，请在「环境设置」中配置 Android SDK 根目录")

    suspend fun listDirectory(serial: String, rawPath: String, explicitRunAsPackage: String = ""): Result<List<DeviceFileEntry>> =
        runCatching {
            val normalizedDir = normalizeRemotePath(rawPath)
            val sandbox = resolveSandboxContext(normalizedDir, explicitRunAsPackage)

            if (sandbox != null) {
                val syncAttempt = runCatching { syncClient.listDirectoryViaSync(serial, normalizedDir) }.getOrNull()
                if (!syncAttempt.isNullOrEmpty()) return@runCatching syncAttempt
                return@runCatching listViaRunAs(serial, sandbox.packageName, normalizedDir)
            }

            if (normalizedDir == "/data/data" || normalizedDir == "/data/user/0") {
                val syncAttempt = runCatching { syncClient.listDirectoryViaSync(serial, normalizedDir) }.getOrNull()
                if (!syncAttempt.isNullOrEmpty()) return@runCatching syncAttempt
                return@runCatching listInstalledPackagesAsDirectories(serial, normalizedDir)
            }

            val syncEntries = runCatching { syncClient.listDirectoryViaSync(serial, normalizedDir) }.getOrNull()
            if (!syncEntries.isNullOrEmpty()) return@runCatching syncEntries

            val lsTarget = if (normalizedDir == "/") "/" else "$normalizedDir/"
            val shellOut = runCatching {
                syncClient.runShellViaSocket(serial, "ls -la ${shellSingleQuote(lsTarget)}")
            }.getOrElse {
                executor.execute(listOf(requireAdb(), "-s", serial, "shell", "ls -la ${shellSingleQuote(lsTarget)}")).combinedOutput
            }

            if (shellOut.contains("Permission denied", true) && shellOut.lines().count { it.isNotBlank() } <= 1) {
                if (normalizedDir == "/data") {
                    return@runCatching listOf(
                        DeviceFileEntry("data", "/data/data", DeviceFileType.DIRECTORY, null, "drwxrwx--x", "-", "应用私有沙盒目录 (点击查看已装包)"),
                        DeviceFileEntry("local", "/data/local", DeviceFileType.DIRECTORY, null, "drwxr-x--x", "-")
                    )
                }
                error("ADB 权限受限 ($normalizedDir)：非 Root 设备无法直接列举该系统目录。查看被测 App 内部私有文件请进入 /data/data/<包名>（Debug 包自动启用 run-as）")
            }
            if (shellOut.contains("No such file or directory", true) && shellOut.lines().count { it.isNotBlank() } <= 1) {
                error("设备路径不存在: $normalizedDir")
            }
            syncEntries ?: RemotePathParser.parseLsLaOutput(normalizedDir, shellOut)
        }

    suspend fun listThirdPartyPackages(serial: String): Result<List<String>> = runCatching {
        val out = runCatching { syncClient.runShellViaSocket(serial, "pm list packages -3") }
            .getOrElse { executor.execute(listOf(requireAdb(), "-s", serial, "shell", "pm list packages -3")).stdout }
        out.lineSequence().map { it.trim() }.filter { it.startsWith("package:") }
            .map { it.removePrefix("package:").trim() }.filter { it.isNotBlank() }.sorted().toList()
    }

    private suspend fun listInstalledPackagesAsDirectories(serial: String, parentDir: String): List<DeviceFileEntry> {
        logBus.info("ADB-RunAs", "[$serial] 枚举 $parentDir 已安装三方应用包列表")
        return listThirdPartyPackages(serial).getOrDefault(emptyList()).map { pkg ->
            DeviceFileEntry(pkg, joinRemotePath(parentDir, pkg), DeviceFileType.DIRECTORY, null, "drwx------", "-", "应用沙盒 (Debug 包支持 run-as)")
        }
    }

    private suspend fun listViaRunAs(serial: String, packageName: String, fullDirPath: String): List<DeviceFileEntry> {
        val quoted = shellSingleQuote(if (fullDirPath.endsWith("/")) fullDirPath else "$fullDirPath/")
        val cmdStr = "run-as $packageName ls -la $quoted"
        logBus.info("ADB-RunAs", "[$serial] $cmdStr")

        val out = runCatching { syncClient.runShellViaSocket(serial, cmdStr) }
            .getOrElse { executor.execute(listOf(requireAdb(), "-s", serial, "shell", cmdStr)).combinedOutput }

        if (out.contains("not debuggable", true)) {
            error("应用 $packageName 非 debuggable 测试包，系统禁止非 Root 设备通过 run-as 访问私有沙盒")
        }
        if (out.contains("unknown package", true) || out.contains("Package '", true)) {
            error("设备上未安装应用 $packageName: ${out.trim()}")
        }
        if (out.contains("Permission denied", true) || out.contains("No such file", true)) {
            error("ADB run-as 读取失败: ${out.trim()}")
        }
        return RemotePathParser.parseLsLaOutput(fullDirPath, out)
    }

    suspend fun uploadFilesToDevice(
        serial: String,
        localFiles: List<File>,
        remoteDestinationDir: String,
        explicitRunAsPackage: String = "",
        onProgress: (String) -> Unit = {}
    ): Result<String> = runCatching {
        require(localFiles.isNotEmpty()) { "未选择要上传的本地文件" }
        val targetDir = normalizeRemotePath(remoteDestinationDir)
        val sandbox = resolveSandboxContext(targetDir, explicitRunAsPackage)
        var count = 0
        for (local in localFiles) {
            require(local.exists()) { "本地文件不存在: ${local.absolutePath}" }
            count += if (sandbox != null) uploadViaRunAsStaging(serial, sandbox.packageName, local, targetDir, onProgress)
            else uploadViaSyncRecursive(serial, local, targetDir, onProgress)
        }
        "已通过 ADB 协议成功上传 $count 个文件至 $targetDir"
    }

    private suspend fun uploadViaSyncRecursive(serial: String, local: File, remoteParent: String, onProgress: (String) -> Unit): Int {
        val remoteTarget = joinRemotePath(remoteParent, local.name)
        if (local.isDirectory) {
            syncClient.runShellViaSocket(serial, "mkdir -p ${shellSingleQuote(remoteTarget)}")
            return local.listFiles().orEmpty().sumOf { uploadViaSyncRecursive(serial, it, remoteTarget, onProgress) }
        }
        val perm = if (local.name.endsWith(".sh")) 0b111_101_101 else 0b110_110_100
        syncClient.pushFileViaSync(serial, local, remoteTarget, perm) { sent, total ->
            val pct = if (total > 0) ((sent * 100L) / total).toInt() else 100
            onProgress("ADB Sync 上传 ${local.name}: ${DeviceFileEntry.formatByteCount(sent)} / ${DeviceFileEntry.formatByteCount(total)} ($pct%)")
        }
        return 1
    }

    private suspend fun uploadViaRunAsStaging(serial: String, pkg: String, local: File, remoteSandboxDir: String, onProgress: (String) -> Unit): Int {
        val remoteTarget = joinRemotePath(remoteSandboxDir, local.name)
        if (local.isDirectory) {
            syncClient.runShellViaSocket(serial, "run-as $pkg mkdir -p ${shellSingleQuote(remoteTarget)}")
            return local.listFiles().orEmpty().sumOf { uploadViaRunAsStaging(serial, pkg, it, remoteTarget, onProgress) }
        }
        val stage = "/data/local/tmp/.akit_push_${UUID.randomUUID().toString().take(8)}"
        try {
            syncClient.pushFileViaSync(serial, local, stage, 0b110_110_110) { sent, total ->
                val pct = if (total > 0) ((sent * 100L) / total).toInt() else 100
                onProgress("ADB Sync + run-as 写入沙盒 ${local.name} ($pct%)...")
            }
            val cpOut = syncClient.runShellViaSocket(serial, "chmod 666 ${shellSingleQuote(stage)} && run-as $pkg cp ${shellSingleQuote(stage)} ${shellSingleQuote(remoteTarget)}")
            if (cpOut.contains("denied", true) || cpOut.contains("not debuggable", true)) error("写入沙盒失败: ${cpOut.trim()}")
            logBus.success("ADB-RunAs", "已写入应用沙盒: $remoteTarget")
            return 1
        } finally {
            runCatching { syncClient.runShellViaSocket(serial, "rm -f ${shellSingleQuote(stage)}") }
        }
    }

    suspend fun downloadEntryFromDevice(
        serial: String,
        entry: DeviceFileEntry,
        localDestinationDir: File,
        explicitRunAsPackage: String = "",
        onProgress: (String) -> Unit = {}
    ): Result<File> = runCatching {
        localDestinationDir.mkdirs()
        val dest = File(localDestinationDir, entry.name)
        val sandboxPkg = resolveSandboxContext(entry.fullPath, explicitRunAsPackage)?.packageName.orEmpty()
        if (entry.isDirectoryLike) pullDirectoryRecursive(serial, entry.fullPath, dest, sandboxPkg, onProgress)
        else pullSingleFile(serial, entry, dest, sandboxPkg, onProgress)
        dest
    }

    private suspend fun pullSingleFile(serial: String, entry: DeviceFileEntry, dest: File, sandboxPkg: String, onProgress: (String) -> Unit) {
        if (sandboxPkg.isNotBlank()) {
            val directOk = runCatching {
                syncClient.pullFileViaSync(serial, entry.fullPath, dest, entry.sizeBytes) { recv, _ ->
                    onProgress("ADB Sync 下载 ${entry.name}: ${DeviceFileEntry.formatByteCount(recv)}")
                }
            }.isSuccess
            if (!directOk) {
                onProgress("ADB run-as 导出沙盒文件 ${entry.name} ...")
                val res = executor.executeBinaryToFile(listOf(requireAdb(), "-s", serial, "exec-out", "run-as", sandboxPkg, "cat", entry.fullPath), dest, 120_000L)
                if (!res.isSuccess) error("ADB run-as 下载失败: ${res.stderr}")
            }
        } else {
            syncClient.pullFileViaSync(serial, entry.fullPath, dest, entry.sizeBytes) { recv, total ->
                val pct = if (total != null && total > 0) " (${((recv * 100L) / total).toInt()}%)" else ""
                onProgress("ADB Sync 下载 ${entry.name}: ${DeviceFileEntry.formatByteCount(recv)}$pct")
            }
        }
    }

    private suspend fun pullDirectoryRecursive(serial: String, remoteDir: String, localDir: File, sandboxPkg: String, onProgress: (String) -> Unit) {
        localDir.mkdirs()
        for (child in listDirectory(serial, remoteDir, sandboxPkg).getOrDefault(emptyList())) {
            val childLocal = File(localDir, child.name)
            if (child.isDirectoryLike) {
                if (child.type != DeviceFileType.SYMLINK) pullDirectoryRecursive(serial, child.fullPath, childLocal, sandboxPkg, onProgress)
            } else {
                pullSingleFile(serial, child, childLocal, sandboxPkg, onProgress)
            }
        }
    }

    suspend fun createRemoteDirectory(serial: String, parentDir: String, newFolderName: String, explicitRunAs: String = ""): Result<String> = runCatching {
        val clean = newFolderName.trim().trim('/')
        require(clean.isNotEmpty() && !clean.contains('/')) { "请输入合法的文件夹名称" }
        val full = joinRemotePath(parentDir, clean)
        val sandbox = resolveSandboxContext(full, explicitRunAs)
        val cmd = if (sandbox != null) "run-as ${sandbox.packageName} mkdir -p ${shellSingleQuote(full)}" else "mkdir -p ${shellSingleQuote(full)}"
        logBus.info("ADB-File", "[$serial] shell:$cmd")
        val out = syncClient.runShellViaSocket(serial, cmd)
        if (out.contains("denied", true) || out.contains("Read-only", true)) error("创建目录失败: ${out.trim()}")
        full
    }

    suspend fun deleteRemoteEntry(serial: String, entry: DeviceFileEntry, explicitRunAs: String = ""): Result<Unit> = runCatching {
        val target = normalizeRemotePath(entry.fullPath)
        require(target !in PROTECTED_PATHS) { "禁止删除系统核心挂载目录: $target" }
        val sandbox = resolveSandboxContext(target, explicitRunAs)
        val cmd = if (sandbox != null) "run-as ${sandbox.packageName} rm -rf ${shellSingleQuote(target)}" else "rm -rf ${shellSingleQuote(target)}"
        logBus.info("ADB-File", "[$serial] shell:$cmd")
        val out = syncClient.runShellViaSocket(serial, cmd)
        if (out.contains("Permission denied", true) || out.contains("Read-only", true)) error("删除失败: ${out.trim()}")
    }

    suspend fun readRemoteTextPreview(serial: String, entry: DeviceFileEntry, explicitRunAs: String = "", maxBytes: Int = 128 * 1024): Result<String> = runCatching {
        val sandbox = resolveSandboxContext(entry.fullPath, explicitRunAs)
        val content = if (sandbox != null) {
            runCatching { String(syncClient.readPreviewBytesViaSync(serial, entry.fullPath, maxBytes), Charsets.UTF_8) }.getOrNull()
                ?: syncClient.runShellViaSocket(serial, "run-as ${sandbox.packageName} head -c $maxBytes ${shellSingleQuote(entry.fullPath)}")
        } else {
            String(syncClient.readPreviewBytesViaSync(serial, entry.fullPath, maxBytes), Charsets.UTF_8)
        }
        val note = if ((entry.sizeBytes ?: 0L) > maxBytes) "\n\n--- [ADB Sync 预览仅加载前 ${maxBytes / 1024} KB，完整文件请点击下载] ---" else ""
        content + note
    }

    suspend fun enableAdbRoot(serial: String): Result<String> = runCatching {
        val cmd = listOf(requireAdb(), "-s", serial, "root")
        logBus.command("ADB", cmd)
        val out = executor.execute(cmd, timeoutMs = 12_000L).combinedOutput.trim()
        if (out.contains("cannot run as root in production builds", true)) {
            error("当前设备为正式版系统固件 (user build)，不支持 adb root；查看 Debug 应用私有目录请直接进入 /data/data/<包名>")
        }
        logBus.success("ADB", "[$serial] $out")
        out.ifBlank { "已执行 adb root" }
    }

    companion object {
        private val PROTECTED_PATHS = setOf("/", "/sdcard", "/storage", "/storage/emulated", "/storage/emulated/0", "/data", "/data/data", "/system")
    }
}
