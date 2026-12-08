package com.yszln.android.androidkit.environment.service

import com.yszln.android.androidkit.core.service.ConfigRepository
import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.environment.model.ResolvedToolsStatus
import java.io.File

class SdkToolLocator(
    private val configRepository: ConfigRepository,
    private val executor: ProcessExecutor
) {
    private val isWindows: Boolean =
        System.getProperty("os.name").orEmpty().lowercase().contains("win")

    /** 当前选择的 SDK 下载源。 */
    fun currentMirror(): com.yszln.android.androidkit.environment.model.SdkMirror =
        com.yszln.android.androidkit.environment.model.SdkMirror.fromId(configRepository.config.value.sdkMirror)

    fun defaultRecommendedSdkDir(): File {
        val localAppData = System.getenv("LOCALAPPDATA").orEmpty()
        return if (isWindows && localAppData.isNotBlank()) File(localAppData, "Android/Sdk")
        else File(System.getProperty("user.home"), "Android/Sdk")
    }

    /** 用户是否在本应用中指定了 SDK 目录。指定后所有工具只从该目录解析，不再回退到环境变量或 PATH。 */
    fun isSdkRootConfigured(): Boolean = configRepository.config.value.sdkRootPath.isNotBlank()

    fun resolveAndroidSdkRoot(): File? {
        val configuredSdk = configRepository.config.value.sdkRootPath.trim()
        if (configuredSdk.isNotEmpty()) {
            // 已指定目录：即使它是空目录或尚不存在，也严格以它为准
            val dir = File(configuredSdk)
            if (dir.name.equals("platform-tools", ignoreCase = true) && dir.parentFile != null) {
                return dir.parentFile
            }
            return dir
        }

        val exeName = if (isWindows) "adb.exe" else "adb"
        val userHome = System.getProperty("user.home").orEmpty()
        val localAppData = System.getenv("LOCALAPPDATA").orEmpty()

        val candidates = buildList {
            System.getenv("ANDROID_HOME")?.takeIf { it.isNotBlank() }?.let { add(File(it)) }
            System.getenv("ANDROID_SDK_ROOT")?.takeIf { it.isNotBlank() }?.let { add(File(it)) }
            if (localAppData.isNotBlank()) add(File(localAppData, "Android/Sdk"))
            if (userHome.isNotBlank()) {
                add(File(userHome, "Dev/SDK"))
                add(File(userHome, "AppData/Local/Android/Sdk"))
                add(File(userHome, "Library/Android/sdk"))
                add(File(userHome, "Android/Sdk"))
            }
            val pathEnv = System.getenv("PATH").orEmpty()
            pathEnv.split(File.pathSeparator).filter { it.isNotBlank() }.forEach { rawDir ->
                val d = File(rawDir.trim('"'))
                if (d.name.equals("platform-tools", ignoreCase = true) && File(d, exeName).isFile) {
                    d.parentFile?.let { add(it) }
                }
            }
        }

        return candidates.firstOrNull { dir ->
            dir.isDirectory && (
                File(dir, "platform-tools").isDirectory ||
                    File(dir, "emulator").isDirectory ||
                    File(dir, "cmdline-tools").isDirectory ||
                    File(dir, "system-images").isDirectory
                )
        }
    }

    /**
     * 首次引导用：按「ANDROID_HOME → ANDROID_SDK_ROOT → PATH 中的 adb → 常见默认目录」依次探测 SDK 根目录，
     * 不读取用户已保存的配置。返回目录及其来源说明。
     */
    fun detectSdkRootWithSource(): Pair<File, String>? {
        val exeName = if (isWindows) "adb.exe" else "adb"
        val userHome = System.getProperty("user.home").orEmpty()
        val localAppData = System.getenv("LOCALAPPDATA").orEmpty()
        fun looksLikeSdk(dir: File) = dir.isDirectory && (
            File(dir, "platform-tools").isDirectory || File(dir, "emulator").isDirectory ||
                File(dir, "cmdline-tools").isDirectory || File(dir, "system-images").isDirectory
            )

        val candidates = mutableListOf<Pair<File, String>>()
        System.getenv("ANDROID_HOME")?.takeIf { it.isNotBlank() }?.let { candidates += File(it) to "环境变量 ANDROID_HOME" }
        System.getenv("ANDROID_SDK_ROOT")?.takeIf { it.isNotBlank() }?.let { candidates += File(it) to "环境变量 ANDROID_SDK_ROOT" }
        System.getenv("PATH").orEmpty().split(File.pathSeparator).filter { it.isNotBlank() }.forEach { raw ->
            val d = File(raw.trim('"'))
            if (File(d, exeName).isFile) {
                // adb 位于 <sdk>/platform-tools 下，其父目录即 SDK 根目录
                d.parentFile?.let { candidates += it to "PATH 中的 adb (${File(d, exeName).absolutePath})" }
            }
        }
        if (localAppData.isNotBlank()) candidates += File(localAppData, "Android/Sdk") to "默认安装位置"
        if (userHome.isNotBlank()) {
            candidates += File(userHome, "Library/Android/sdk") to "默认安装位置"
            candidates += File(userHome, "Android/Sdk") to "默认安装位置"
        }
        return candidates.firstOrNull { (dir, _) -> looksLikeSdk(dir) }
    }

    fun resolveAdbExecutable(): String? {
        val exeName = if (isWindows) "adb.exe" else "adb"
        resolveAndroidSdkRoot()?.let { sdk ->
            val inPlatformTools = File(sdk, "platform-tools/$exeName")
            if (inPlatformTools.isFile) return inPlatformTools.absolutePath
            val direct = File(sdk, exeName)
            if (direct.isFile) return direct.absolutePath
        }
        // 已指定 SDK 目录时不使用 PATH 里的 adb
        if (isSdkRootConfigured()) return null
        return findOnPath(listOf(exeName), checkCanExecute = true)
    }

    fun resolveEmulatorExecutable(): String? {
        val exeName = if (isWindows) "emulator.exe" else "emulator"
        resolveAndroidSdkRoot()?.let { sdk ->
            val emu = File(sdk, "emulator/$exeName")
            if (emu.isFile) return emu.absolutePath
        }
        if (isSdkRootConfigured()) return null
        return findOnPath(listOf(exeName))
    }

    fun resolveAvdManagerExecutable(): String? {
        val script = if (isWindows) "avdmanager.bat" else "avdmanager"
        return findInCmdlineTools(script, checkLegacyTools = true)
    }

    fun resolveSdkManagerExecutable(): String? {
        val script = if (isWindows) "sdkmanager.bat" else "sdkmanager"
        return findInCmdlineTools(script, checkLegacyTools = false)
    }

    fun resolveAvdHomeDir(): File {
        System.getenv("ANDROID_AVD_HOME")?.takeIf { it.isNotBlank() }?.let { return File(it) }
        System.getenv("ANDROID_PREFS_ROOT")?.takeIf { it.isNotBlank() }?.let { return File(it, ".android/avd") }
        System.getenv("ANDROID_SDK_HOME")?.takeIf { it.isNotBlank() }?.let { return File(it, ".android/avd") }
        return File(System.getProperty("user.home"), ".android/avd")
    }

    fun resolveJavaExecutable(): String? {
        val configured = configRepository.config.value.javaPath.trim()
        if (configured.isNotEmpty() && File(configured).isFile) return File(configured).absolutePath

        val exeName = if (isWindows) "java.exe" else "java"
        for (home in listOf(System.getProperty("java.home").orEmpty(), System.getenv("JAVA_HOME").orEmpty())) {
            if (home.isNotBlank()) {
                val f = File(home, "bin/$exeName")
                if (f.isFile) return f.absolutePath
            }
        }
        return findOnPath(listOf(exeName))
    }

    fun resolveBundletoolJar(): String? {
        val configured = configRepository.config.value.bundletoolPath.trim()
        if (configured.isNotEmpty()) {
            val f = File(configured)
            if (f.isFile && f.name.lowercase().endsWith(".jar")) return f.absolutePath
        }
        val defaultJar = File(configRepository.toolsDir, "bundletool.jar")
        if (defaultJar.isFile && defaultJar.length() > 100_000L) return defaultJar.absolutePath

        for (dir in listOf(configRepository.toolsDir, File("tools"))) {
            val found = dir.takeIf { it.isDirectory }?.listFiles()?.firstOrNull {
                it.isFile && it.name.lowercase().startsWith("bundletool") && it.name.lowercase().endsWith(".jar")
            }
            if (found != null) return found.absolutePath
        }
        return null
    }

    fun resolveBundletoolCli(): String? {
        val configured = configRepository.config.value.bundletoolPath.trim()
        if (configured.isNotEmpty()) {
            val f = File(configured)
            if (f.isFile && !f.name.lowercase().endsWith(".jar")) return f.absolutePath
        }
        val names = if (isWindows) listOf("bundletool.bat", "bundletool.cmd", "bundletool.exe") else listOf("bundletool")
        return findOnPath(names)
    }

    fun buildBundletoolCommand(vararg args: String): List<String>? {
        resolveBundletoolJar()?.let { jar ->
            return listOf(resolveJavaExecutable() ?: "java", "-jar", jar) + args.toList()
        }
        resolveBundletoolCli()?.let { cli ->
            return listOf(cli) + args.toList()
        }
        return null
    }

    /**
     * 构建 Android SDK `apksigner` 命令（优先使用最高版本 `build-tools/<ver>/lib/apksigner.jar` 配合 java 执行）。
     */
    fun buildApksignerCommand(vararg args: String): List<String>? {
        val sdk = resolveAndroidSdkRoot()
        if (sdk != null) {
            val buildToolsDir = File(sdk, "build-tools")
            if (buildToolsDir.isDirectory) {
                val subDirs = buildToolsDir.listFiles()
                    ?.filter { it.isDirectory }
                    ?.sortedByDescending { it.name }
                    .orEmpty()
                for (verDir in subDirs) {
                    val jar = File(verDir, "lib/apksigner.jar")
                    if (jar.isFile) {
                        return listOf(resolveJavaExecutable() ?: "java", "-jar", jar.absolutePath) + args.toList()
                    }
                    val script = File(verDir, if (isWindows) "apksigner.bat" else "apksigner")
                    if (script.isFile) {
                        return listOf(script.absolutePath) + args.toList()
                    }
                }
            }
        }
        if (isSdkRootConfigured()) return null
        val pathNames = if (isWindows) listOf("apksigner.bat", "apksigner.cmd", "apksigner.exe") else listOf("apksigner")
        findOnPath(pathNames)?.let { cli ->
            return listOf(cli) + args.toList()
        }
        return null
    }

    fun resolveJarsignerExecutable(): String? {
        val exeName = if (isWindows) "jarsigner.exe" else "jarsigner"
        val configuredJava = configRepository.config.value.javaPath.trim()
        if (configuredJava.isNotEmpty()) {
            val sibling = File(configuredJava).parentFile?.resolve(exeName)
            if (sibling != null && sibling.isFile) return sibling.absolutePath
        }
        for (home in listOf(System.getProperty("java.home").orEmpty(), System.getenv("JAVA_HOME").orEmpty())) {
            if (home.isNotBlank()) {
                val f = File(home, "bin/$exeName")
                if (f.isFile) return f.absolutePath
            }
        }
        return findOnPath(listOf(exeName))
    }

    suspend fun inspectStatus(): ResolvedToolsStatus {
        val adb = resolveAdbExecutable()
        val adbVer = if (adb != null) {
            val res = executor.execute(listOf(adb, "version"), timeoutMs = 8_000L)
            if (res.isSuccess) res.stdout.lineSequence().firstOrNull()?.trim() else null
        } else null

        return ResolvedToolsStatus(
            sdkRootDir = resolveAndroidSdkRoot()?.absolutePath,
            adbExecutable = adb,
            adbVersion = adbVer,
            emulatorExecutable = resolveEmulatorExecutable(),
            sdkManagerExecutable = resolveSdkManagerExecutable(),
            avdManagerExecutable = resolveAvdManagerExecutable(),
            javaExecutable = resolveJavaExecutable(),
            bundletoolJar = resolveBundletoolJar(),
            bundletoolCli = resolveBundletoolCli()
        )
    }

    private fun findInCmdlineTools(scriptName: String, checkLegacyTools: Boolean): String? {
        val sdk = resolveAndroidSdkRoot() ?: return null
        val latest = File(sdk, "cmdline-tools/latest/bin/$scriptName")
        if (latest.isFile) return latest.absolutePath

        val cmdlineDir = File(sdk, "cmdline-tools")
        if (cmdlineDir.isDirectory) {
            val versioned = cmdlineDir.listFiles()
                ?.filter { it.isDirectory && it.name != "latest" }
                ?.sortedByDescending { it.name }
                ?.map { File(it, "bin/$scriptName") }
                ?.firstOrNull { it.isFile }
            if (versioned != null) return versioned.absolutePath
        }
        if (checkLegacyTools) {
            val legacy = File(sdk, "tools/bin/$scriptName")
            if (legacy.isFile) return legacy.absolutePath
        }
        return null
    }

    private fun findOnPath(names: List<String>, checkCanExecute: Boolean = false): String? {
        val pathEnv = System.getenv("PATH").orEmpty()
        for (dir in pathEnv.split(File.pathSeparator).filter { it.isNotBlank() }) {
            for (name in names) {
                val f = File(dir.trim('"'), name)
                if (f.isFile && (!checkCanExecute || f.canExecute())) return f.absolutePath
            }
        }
        return null
    }
}
