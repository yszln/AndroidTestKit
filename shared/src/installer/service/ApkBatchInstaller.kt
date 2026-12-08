package com.yszln.android.androidkit.installer.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.ConfigRepository
import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.environment.service.SdkToolLocator
import com.yszln.android.androidkit.installer.model.DeviceInstallResult
import com.yszln.android.androidkit.installer.model.InstallOptions
import com.yszln.android.androidkit.keystore.model.KeystoreProfile
import com.yszln.android.androidkit.keystore.service.KeystoreService
import com.yszln.android.androidkit.toolbox.service.AppControlService
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.File
import java.util.UUID

class ApkBatchInstaller(
    private val appControlService: AppControlService,
    private val executor: ProcessExecutor,
    private val logBus: LogBus,
    private val toolLocator: SdkToolLocator? = null,
    private val keystoreService: KeystoreService? = null,
    private val configRepository: ConfigRepository? = null
) {
    suspend fun installApkBatch(
        adbPath: String,
        apkFile: File,
        packageName: String,
        targets: List<AdbDevice>,
        options: InstallOptions,
        onStatusUpdate: (String) -> Unit,
        isSigned: Boolean = true,
        keystore: KeystoreProfile? = null
    ): List<DeviceInstallResult> {
        var tempSignedApk: File? = null
        try {
            val effectiveApk = if (!isSigned) {
                val profile = keystore
                    ?: error("该 APK 未包含签名，请先选择、自定义或随机生成签名配置")
                onStatusUpdate("正在校验签名配置 (${profile.displayTitle}) 并为未签名 APK 签名...")
                keystoreService?.validateProfile(profile)?.getOrThrow()
                val signed = signUnsignedApk(apkFile, profile, onStatusUpdate)
                tempSignedApk = signed
                signed
            } else {
                apkFile
            }

            return coroutineScope {
                onStatusUpdate("正在向 ${targets.size} 台设备并发安装 ${apkFile.name} ...")
                targets.map { device ->
                    async { installSingleApk(adbPath, effectiveApk, packageName, device, options) }
                }.awaitAll()
            }
        } finally {
            tempSignedApk?.let { runCatching { it.delete() } }
        }
    }

    private suspend fun signUnsignedApk(
        unsignedApk: File,
        profile: KeystoreProfile,
        onStatusUpdate: (String) -> Unit
    ): File {
        val workDir = configRepository?.tempDir ?: File(System.getProperty("java.io.tmpdir"))
        workDir.mkdirs()
        val signedOut = File(workDir, "signed-${UUID.randomUUID().toString().take(8)}.apk")
        val effectiveKeyPass = profile.keyPassword.ifEmpty { profile.storePassword }

        val apksignerCmd = toolLocator?.buildApksignerCommand(
            "sign",
            "--ks", profile.keystorePath.trim(),
            "--ks-pass=pass:${profile.storePassword}",
            "--ks-key-alias", profile.keyAlias.trim(),
            "--key-pass=pass:$effectiveKeyPass",
            "--out", signedOut.absolutePath,
            unsignedApk.absolutePath
        )

        if (apksignerCmd != null) {
            onStatusUpdate("正在使用 apksigner 为未签名 APK 注入签名 (${profile.displayTitle})...")
            logBus.command("ApkSigner", apksignerCmd)
            val res = executor.execute(apksignerCmd, timeoutMs = 120_000L)
            if (res.isSuccess && signedOut.isFile && signedOut.length() > 0L) {
                logBus.success("ApkSigner", "已使用 [${profile.displayTitle}] 完成 APK (V1+V2+) 签名")
                return signedOut
            }
            runCatching { signedOut.delete() }
            val err = res.combinedOutput.ifBlank { "apksigner 执行失败" }
            logBus.error("ApkSigner", "APK 签名失败: $err")
            error("未签名 APK 签名失败: $err")
        }

        val jarsigner = toolLocator?.resolveJarsignerExecutable()
            ?: error("未检测到 Android SDK build-tools (apksigner) 或 JDK jarsigner，请在「环境设置」中安装 Build-Tools 以为未签名 APK 签名")

        unsignedApk.copyTo(signedOut, overwrite = true)
        val jarsignerCmd = listOf(
            jarsigner,
            "-keystore", profile.keystorePath.trim(),
            "-storepass", profile.storePassword,
            "-keypass", effectiveKeyPass,
            "-sigalg", "SHA256withRSA",
            "-digestalg", "SHA-256",
            signedOut.absolutePath,
            profile.keyAlias.trim()
        )
        onStatusUpdate("正在使用 jarsigner 为未签名 APK 注入签名 (${profile.displayTitle})...")
        logBus.command("JarSigner", jarsignerCmd)
        val res = executor.execute(jarsignerCmd, timeoutMs = 120_000L)
        if (!res.isSuccess || !signedOut.isFile) {
            runCatching { signedOut.delete() }
            val err = res.combinedOutput.ifBlank { "jarsigner 执行失败" }
            logBus.error("JarSigner", "APK 签名失败: $err")
            error("未签名 APK 签名失败: $err")
        }
        logBus.success("JarSigner", "已使用 [${profile.displayTitle}] 完成 APK 签名（建议在环境设置安装 Build-Tools 以启用 V2+ 签名）")
        return signedOut
    }

    private suspend fun installSingleApk(
        adbPath: String,
        apkFile: File,
        packageName: String,
        device: AdbDevice,
        options: InstallOptions
    ): DeviceInstallResult {
        val start = System.currentTimeMillis()
        val cmd = InstallErrorDiagnoser.buildAdbInstallCommand(adbPath, device.serial, apkFile.absolutePath, options)
        logBus.command("Install", cmd)

        var res = executor.execute(cmd, timeoutMs = 180_000L)
        var output = res.combinedOutput
        var uninstalledDueToConflict = false

        val isSignatureConflict = output.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE", true) ||
            output.contains("INSTALL_PARSE_FAILED_INCONSISTENT_CERTIFICATES", true) ||
            output.contains("INSTALL_FAILED_SHARED_USER_INCOMPATIBLE", true)
        val isDowngradeConflict = output.contains("INSTALL_FAILED_VERSION_DOWNGRADE", true)

        if ((!res.isSuccess || !output.contains("Success", true)) &&
            options.uninstallFirstOnSignatureConflict &&
            packageName.isNotBlank() &&
            (isSignatureConflict || isDowngradeConflict)
        ) {
            val reasonText = if (isSignatureConflict) "应用签名不一致冲突" else "版本号降级冲突"
            logBus.warn(
                "Install",
                "[${device.displayName}] 检测到${reasonText} ($packageName)，正在自动卸载设备上的旧版本并重新安装..."
            )
            appControlService.uninstallPackage(device.serial, packageName, keepData = false)
            logBus.info("Install", "[${device.displayName}] 旧版本 ($packageName) 卸载完成，正在重新执行安装...")
            logBus.command("Install", cmd)
            res = executor.execute(cmd, timeoutMs = 180_000L)
            output = res.combinedOutput
            uninstalledDueToConflict = true
        }

        val elapsed = System.currentTimeMillis() - start
        val ok = res.isSuccess && output.contains("Success", true) && !output.contains("Failure [", true)
        return if (ok) {
            val successMsg = if (uninstalledDueToConflict) {
                "检测到签名/版本冲突，已自动卸载旧版并重装成功"
            } else {
                "安装成功"
            }
            logBus.success("Install", "[${device.displayName}] $successMsg (${elapsed}ms)")
            if (options.autoLaunchAfterInstall && packageName.isNotBlank()) {
                appControlService.launchApp(device.serial, packageName)
            }
            DeviceInstallResult(device.serial, device.displayName, true, successMsg, output, elapsed)
        } else {
            val friendly = InstallErrorDiagnoser.diagnoseFailure(output)
            logBus.error("Install", "[${device.displayName}] 安装失败: $friendly")
            DeviceInstallResult(device.serial, device.displayName, false, friendly, output, elapsed)
        }
    }
}
