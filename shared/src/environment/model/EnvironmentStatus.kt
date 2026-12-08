package com.yszln.android.androidkit.environment.model

enum class EnvironmentSection(val label: String) {
    OVERVIEW("环境状态与路径"),
    SDK_PACKAGES("SDK 组件与系统镜像")
}

data class ResolvedToolsStatus(
    val sdkRootDir: String? = null,
    val adbExecutable: String? = null,
    val adbVersion: String? = null,
    val emulatorExecutable: String? = null,
    val sdkManagerExecutable: String? = null,
    val avdManagerExecutable: String? = null,
    val javaExecutable: String? = null,
    val bundletoolJar: String? = null,
    val bundletoolCli: String? = null
) {
    val isSdkRootReady: Boolean get() = !sdkRootDir.isNullOrBlank()
    val isAdbReady: Boolean get() = !adbExecutable.isNullOrBlank()
    val isEmulatorReady: Boolean get() = !emulatorExecutable.isNullOrBlank()
    val isSdkManagerReady: Boolean get() = !sdkManagerExecutable.isNullOrBlank()
    val isBundletoolReady: Boolean get() = !bundletoolJar.isNullOrBlank() || !bundletoolCli.isNullOrBlank()
}
