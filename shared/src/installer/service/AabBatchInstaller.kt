package com.yszln.android.androidkit.installer.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.ConfigRepository
import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.installer.model.AabInstallMode
import com.yszln.android.androidkit.installer.model.DeviceInstallResult
import com.yszln.android.androidkit.installer.model.InstallOptions
import com.yszln.android.androidkit.keystore.model.KeystoreProfile
import com.yszln.android.androidkit.keystore.service.KeystoreService
import com.yszln.android.androidkit.environment.service.SdkToolLocator
import com.yszln.android.androidkit.toolbox.service.AppControlService
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.File
import java.util.UUID
import java.util.zip.ZipFile

class AabBatchInstaller(
    private val toolLocator: SdkToolLocator,
    private val keystoreService: KeystoreService,
    private val apkBatchInstaller: ApkBatchInstaller,
    private val appControlService: AppControlService,
    private val configRepository: ConfigRepository,
    private val executor: ProcessExecutor,
    private val logBus: LogBus
) {
    suspend fun installAabBatch(
        adbPath: String,
        aabFile: File,
        packageName: String,
        targets: List<AdbDevice>,
        options: InstallOptions,
        keystore: KeystoreProfile?,
        onStatusUpdate: (String) -> Unit
    ): List<DeviceInstallResult> {
        val profile = keystore
            ?: error("安装 AAB 必须指定自定义 Keystore 签名配置，请先新建或选择自定义签名方案")

        onStatusUpdate("正在校验自定义 Keystore 签名 (${profile.name}) ...")
        keystoreService.validateProfile(profile).getOrThrow()

        if (!toolLocator.inspectStatus().isBundletoolReady) {
            error("未检测到 bundletool，请一键下载官方 bundletool.jar 或在环境设置中指定")
        }

        val workId = UUID.randomUUID().toString().take(8)
        val apksFile = File(configRepository.tempDir, "bundle-$workId.apks")
        val extractedUniversalApk = File(configRepository.tempDir, "universal-$workId.apk")

        try {
            val effectiveKeyPass = profile.keyPassword.ifEmpty { profile.storePassword }
            val buildArgs = mutableListOf(
                "build-apks",
                "--bundle=${aabFile.absolutePath}",
                "--output=${apksFile.absolutePath}",
                "--overwrite",
                "--ks=${profile.keystorePath.trim()}",
                "--ks-pass=pass:${profile.storePassword}",
                "--ks-key-alias=${profile.keyAlias.trim()}",
                "--key-pass=pass:$effectiveKeyPass"
            )

            when (options.aabInstallMode) {
                AabInstallMode.DEVICE_OPTIMIZED -> {
                    if (targets.size == 1) {
                        buildArgs.add("--connected-device")
                        buildArgs.add("--device-id=${targets.first().serial}")
                        buildArgs.add("--adb=$adbPath")
                    }
                }
                AabInstallMode.UNIVERSAL -> buildArgs.add("--mode=universal")
                AabInstallMode.LOCAL_TESTING -> buildArgs.add("--local-testing")
            }

            val buildCmd = toolLocator.buildBundletoolCommand(*buildArgs.toTypedArray())
                ?: error("无法构建 bundletool 命令")

            onStatusUpdate("正在使用自定义签名 (${profile.name}) 构建 APKS 拆分包...")
            logBus.command("Bundletool", buildCmd)

            val buildRes = executor.execute(buildCmd, timeoutMs = 240_000L) { line ->
                if (line.isNotBlank()) logBus.info("Bundletool", line)
            }
            if (!buildRes.isSuccess || !apksFile.isFile) {
                val err = buildRes.combinedOutput.ifBlank { "bundletool build-apks 执行失败" }
                logBus.error("Bundletool", "构建 APKS 失败: $err")
                error("AAB 签名构建失败: $err")
            }

            if (options.aabInstallMode == AabInstallMode.UNIVERSAL) {
                onStatusUpdate("正在解压通用包并并发安装至 ${targets.size} 台设备...")
                extractUniversalApk(apksFile, extractedUniversalApk)
                return apkBatchInstaller.installApkBatch(adbPath, extractedUniversalApk, packageName, targets, options, onStatusUpdate)
            }

            onStatusUpdate("正在将拆分安装包下发至 ${targets.size} 台设备...")
            return coroutineScope {
                targets.map { device ->
                    async { installApksSingle(adbPath, apksFile, packageName, device, options) }
                }.awaitAll()
            }
        } finally {
            runCatching { apksFile.delete() }
            runCatching { extractedUniversalApk.delete() }
        }
    }

    private suspend fun installApksSingle(
        adbPath: String,
        apksFile: File,
        packageName: String,
        device: AdbDevice,
        options: InstallOptions
    ): DeviceInstallResult {
        val start = System.currentTimeMillis()
        val args = buildList {
            add("install-apks")
            add("--apks=${apksFile.absolutePath}")
            add("--device-id=${device.serial}")
            add("--adb=$adbPath")
            if (options.allowDowngrade) add("--allow-downgrade")
            if (options.allowTestPackages) add("--allow-test-only")
        }
        val cmd = toolLocator.buildBundletoolCommand(*args.toTypedArray())
            ?: return DeviceInstallResult(device.serial, device.displayName, false, "未找到 bundletool")

        logBus.command("Bundletool", cmd)
        var res = executor.execute(cmd, timeoutMs = 180_000L)
        var output = res.combinedOutput
        var uninstalledDueToConflict = false

        val isSigConflict = output.contains("INCOMPATIBLE", true) || output.contains("INCONSISTENT_CERTIFICATES", true)
        val isDowngrade = output.contains("VERSION_DOWNGRADE", true)

        if (!res.isSuccess &&
            options.uninstallFirstOnSignatureConflict &&
            packageName.isNotBlank() &&
            (isSigConflict || isDowngrade)
        ) {
            val reasonText = if (isSigConflict) "应用签名不一致冲突" else "版本号降级冲突"
            logBus.warn(
                "Bundletool",
                "[${device.displayName}] 检测到${reasonText} ($packageName)，正在自动卸载设备上的旧版本并重新安装..."
            )
            appControlService.uninstallPackage(device.serial, packageName, keepData = false)
            logBus.info("Bundletool", "[${device.displayName}] 旧版本 ($packageName) 卸载完成，正在重新下发 AAB 拆分包...")
            logBus.command("Bundletool", cmd)
            res = executor.execute(cmd, timeoutMs = 180_000L)
            output = res.combinedOutput
            uninstalledDueToConflict = true
        }

        val elapsed = System.currentTimeMillis() - start
        return if (res.isSuccess) {
            if (options.grantAllPermissions && packageName.isNotBlank()) {
                grantDeclaredPermissionsBestEffort(adbPath, device.serial, packageName)
            }
            if (options.autoLaunchAfterInstall && packageName.isNotBlank()) {
                appControlService.launchApp(device.serial, packageName)
            }
            val successMsg = if (uninstalledDueToConflict) {
                "检测到签名/版本冲突，已自动卸载旧版并完成 AAB 重装"
            } else {
                "AAB 安装成功"
            }
            logBus.success("Bundletool", "[${device.displayName}] $successMsg (${elapsed}ms)")
            DeviceInstallResult(device.serial, device.displayName, true, successMsg, output, elapsed)
        } else {
            val friendly = InstallErrorDiagnoser.diagnoseFailure(output)
            logBus.error("Bundletool", "[${device.displayName}] AAB 安装失败: $friendly")
            DeviceInstallResult(device.serial, device.displayName, false, friendly, output, elapsed)
        }
    }

    private suspend fun grantDeclaredPermissionsBestEffort(adbPath: String, serial: String, packageName: String) {
        val dump = executor.execute(
            listOf(adbPath, "-s", serial, "shell", "dumpsys package $packageName | grep 'android.permission.'"),
            timeoutMs = 6_000L
        )
        if (!dump.isSuccess) return
        val perms = Regex("""(android\.permission\.[A-Z0-9_]+)""").findAll(dump.stdout)
            .map { it.value }.distinct().take(25).toList()
        if (perms.isEmpty()) return
        executor.execute(listOf(adbPath, "-s", serial, "shell", perms.joinToString(";") { "pm grant $packageName $it 2>/dev/null" }), timeoutMs = 8_000L)
    }

    private fun extractUniversalApk(apksArchive: File, destApk: File) {
        ZipFile(apksArchive).use { zip ->
            val entry = zip.getEntry("universal.apk")
                ?: zip.entries().asSequence().firstOrNull { it.name.endsWith(".apk", true) }
                ?: error("未在生成的 .apks 中找到 universal.apk")
            zip.getInputStream(entry).use { input -> destApk.outputStream().use { out -> input.copyTo(out) } }
        }
    }
}
