package com.yszln.android.androidkit.installer.service

import com.yszln.android.androidkit.installer.model.InstallOptions

object InstallErrorDiagnoser {

    fun buildAdbInstallCommand(
        adbPath: String,
        serial: String,
        apkPath: String,
        options: InstallOptions
    ): List<String> = buildList {
        add(adbPath); add("-s"); add(serial); add("install")
        if (options.replaceExisting) add("-r")
        if (options.allowDowngrade) add("-d")
        if (options.grantAllPermissions) add("-g")
        if (options.allowTestPackages) add("-t")
        add(apkPath)
    }

    fun diagnoseFailure(rawOutput: String): String {
        val out = rawOutput.trim()
        return when {
            out.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE", true) ->
                "签名不一致 (UPDATE_INCOMPATIBLE)：设备已装同包名不同签名旧包，请开启「冲突时自动卸载重装」或先卸载旧版"
            out.contains("INSTALL_FAILED_VERSION_DOWNGRADE", true) ->
                "版本降级受阻 (VERSION_DOWNGRADE)：设备已安装更高版本，请开启「冲突时自动卸载重装」或先卸载旧版"
            out.contains("INSTALL_FAILED_USER_RESTRICTED", true) ->
                "手机端拒绝安装 (USER_RESTRICTED)：请在手机屏幕弹窗点击允许，或在开发者选项开启「USB 安装」"
            out.contains("INSTALL_FAILED_NO_MATCHING_ABIS", true) ->
                "CPU 架构不兼容 (NO_MATCHING_ABIS)：安装包 native 库架构与目标设备不匹配"
            out.contains("INSTALL_FAILED_OLDER_SDK", true) ->
                "系统版本过低 (OLDER_SDK)：目标设备 Android API 低于安装包要求的 minSdkVersion"
            out.contains("INSTALL_FAILED_INSUFFICIENT_STORAGE", true) ->
                "设备存储空间不足 (INSUFFICIENT_STORAGE)：请清理手机存储空间后重试"
            out.contains("INSTALL_FAILED_TEST_ONLY", true) ->
                "测试专用包受限 (TEST_ONLY)：请勾选安装选项中的「允许 testOnly 包 (-t)」"
            out.contains("INSTALL_PARSE_FAILED_NO_CERTIFICATES", true) ||
                out.contains("INSTALL_PARSE_FAILED_BAD_PACKAGE_NAME", true) ->
                "安装包未签名或签名损坏：请检查 APK 签名或 AAB 所选 Keystore 配置"
            out.contains("INSTALL_FAILED_VERIFICATION_FAILURE", true) ->
                "系统安全验证拦截 (VERIFICATION_FAILURE)：建议关闭开发者选项中的「监控 ADB 安装应用」"
            else -> {
                val failureMatch = Regex("""Failure \[([^\]]+)\]""").find(out)?.groupValues?.getOrNull(1)
                if (failureMatch != null) "安装失败 [$failureMatch]"
                else out.lineSequence().lastOrNull { it.isNotBlank() } ?: "安装失败"
            }
        }
    }
}
