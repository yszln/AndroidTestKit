package com.yszln.android.androidkit.emulator.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.device.model.ConnectionType
import com.yszln.android.androidkit.emulator.model.AvdItem
import com.yszln.android.androidkit.emulator.model.CreateAvdRequest
import com.yszln.android.androidkit.emulator.model.EmulatorLaunchMode
import com.yszln.android.androidkit.emulator.model.UpdateAvdConfigRequest
import com.yszln.android.androidkit.environment.service.SdkToolLocator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class AvdLifecycleService(
    private val toolLocator: SdkToolLocator,
    private val executor: ProcessExecutor,
    private val logBus: LogBus,
    private val avdHomeOverride: File? = null,
    private val sdkRootOverride: File? = null
) {
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun resolveAvdHome(): File = avdHomeOverride ?: toolLocator.resolveAvdHomeDir()
    private fun resolveSdkRoot(): File? = sdkRootOverride ?: toolLocator.resolveAndroidSdkRoot()

    suspend fun listAvds(currentDevices: List<AdbDevice>): Result<List<AvdItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val avdHome = resolveAvdHome()
            if (!avdHome.isDirectory) return@runCatching emptyList()

            val runningMap = mutableMapOf<String, String>()
            for (dev in currentDevices.filter { it.connectionType == ConnectionType.EMULATOR }) {
                val resolvedName = dev.avdName.takeIf { it.isNotBlank() } ?: queryEmulatorAvdName(dev.serial).orEmpty()
                if (resolvedName.isNotBlank()) runningMap[resolvedName.lowercase()] = dev.serial
            }

            val iniFiles = avdHome.listFiles { f -> f.isFile && f.name.endsWith(".ini", ignoreCase = true) }.orEmpty()
            iniFiles.mapNotNull { AvdIniCodec.parseAvdFromIni(it, avdHome, runningMap) }
                .sortedWith(
                    compareByDescending<AvdItem> { it.isRunning }
                        .thenByDescending { it.apiLevel ?: 0 }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.displayName }
                )
        }
    }

    suspend fun createAvd(request: CreateAvdRequest): Result<AvdItem> = withContext(Dispatchers.IO) {
        runCatching {
            val avdName = AvdIniCodec.sanitizeAvdName(request.name)
            require(avdName.isNotEmpty()) { "请输入合法的模拟器标识名称（字母、数字、下划线）" }

            val avdHome = resolveAvdHome().apply { mkdirs() }
            val iniFile = File(avdHome, "$avdName.ini")
            val avdFolder = File(avdHome, "$avdName.avd")
            require(!iniFile.exists() && !avdFolder.exists()) { "已存在同名模拟器 '$avdName'，请更换名称" }

            val avdManager = toolLocator.resolveAvdManagerExecutable()
            var createdByCli = false
            if (avdManager != null && avdHomeOverride == null) {
                logBus.info("Emulator", "正在调用 avdmanager 创建模拟器: $avdName")
                val proc = runCatching {
                    ProcessBuilder(listOf(avdManager, "create", "avd", "-n", avdName, "-k", request.systemImage.sdkId, "--force"))
                        .redirectErrorStream(true).start()
                }.getOrNull()
                if (proc != null) {
                    runCatching { proc.outputStream.writer().use { it.write("no\n"); it.flush() } }
                    val out = runCatching { proc.inputStream.bufferedReader().readText() }.getOrDefault("")
                    if (runCatching { proc.waitFor() }.getOrDefault(-1) == 0 && avdFolder.isDirectory) {
                        createdByCli = true
                    } else {
                        logBus.warn("Emulator", "切换至内置标准 AVD 配置生成器: ${out.trim()}")
                    }
                }
            }

            avdFolder.mkdirs()
            if (!createdByCli || !iniFile.isFile) {
                iniFile.writeText(
                    buildString {
                        appendLine("avd.ini.encoding=UTF-8")
                        appendLine("path=${avdFolder.absolutePath}")
                        appendLine("path.rel=avd/$avdName.avd")
                        appendLine("target=android-${request.systemImage.apiLevel}")
                    },
                    Charsets.UTF_8
                )
            }

            val configFile = File(avdFolder, "config.ini")
            val existing = if (configFile.isFile) AvdIniCodec.readIniMap(configFile) else linkedMapOf()
            AvdIniCodec.writeIniMap(configFile, AvdIniCodec.buildAvdConfigMap(existing, avdName, request))

            logBus.success("Emulator", "成功创建模拟器: ${request.displayName.ifBlank { avdName }} ($avdName)")
            AvdIniCodec.parseAvdFromIni(iniFile, avdHome, emptyMap()) ?: error("模拟器配置生成后校验未通过")
        }
    }

    suspend fun launchAvd(avdName: String, mode: EmulatorLaunchMode = EmulatorLaunchMode.NORMAL): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val emulatorExe = toolLocator.resolveEmulatorExecutable()
                    ?: error("未找到 emulator 可执行文件，请在「环境设置」中检查 Android SDK 根目录")

                val cmd = buildList {
                    add(emulatorExe); add("-avd"); add(avdName)
                    when (mode) {
                        EmulatorLaunchMode.NORMAL -> Unit
                        EmulatorLaunchMode.COLD_BOOT -> add("-no-snapshot-load")
                        EmulatorLaunchMode.WIPE_DATA -> add("-wipe-data")
                    }
                }
                logBus.command("Emulator", cmd)

                val sdkRoot = resolveSdkRoot()
                val process = ProcessBuilder(cmd).apply {
                    if (sdkRoot != null && sdkRoot.isDirectory) {
                        directory(File(sdkRoot, "emulator").takeIf { it.isDirectory } ?: sdkRoot)
                        environment()["ANDROID_SDK_ROOT"] = sdkRoot.absolutePath
                        environment()["ANDROID_HOME"] = sdkRoot.absolutePath
                    }
                    environment()["ANDROID_AVD_HOME"] = resolveAvdHome().absolutePath
                    redirectErrorStream(true)
                }.start()

                bgScope.launch {
                    runCatching {
                        process.inputStream.bufferedReader().useLines { lines ->
                            lines.forEach { line ->
                                if (line.contains("ERROR", true) || line.contains("FATAL", true)) {
                                    logBus.error("Emulator", "[$avdName] $line")
                                }
                            }
                        }
                    }
                }
                logBus.success("Emulator", "已启动模拟器 [$avdName] (${mode.label})")
            }
        }

    suspend fun stopEmulatorBySerial(serial: String): Result<Unit> = runCatching {
        val adb = toolLocator.resolveAdbExecutable() ?: error("未检测到 adb")
        val cmd = listOf(adb, "-s", serial, "emu", "kill")
        logBus.command("Emulator", cmd)
        val res = executor.execute(cmd, timeoutMs = 10_000L)
        if (!res.isSuccess && !res.combinedOutput.contains("OK", ignoreCase = true)) {
            error("关闭模拟器失败: ${res.combinedOutput}")
        }
        logBus.success("Emulator", "已向模拟器 [$serial] 发送关闭指令")
    }

    suspend fun updateAvdConfig(request: UpdateAvdConfigRequest): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val configFile = File(File(resolveAvdHome(), "${request.avdName}.avd"), "config.ini")
            require(configFile.isFile) { "未找到模拟器配置文件: ${configFile.absolutePath}" }

            val map = AvdIniCodec.readIniMap(configFile)
            map["avd.ini.displayname"] = request.displayName.trim().ifBlank { request.avdName }
            map["hw.ramSize"] = request.ramMb.coerceIn(1024, 32768).toString()
            map["disk.dataPartition.size"] = "${request.storageSizeGb.coerceIn(2, 128)}G"
            map["hw.lcd.width"] = request.width.coerceIn(320, 4096).toString()
            map["hw.lcd.height"] = request.height.coerceIn(320, 4096).toString()
            map["hw.lcd.density"] = request.densityDpi.coerceIn(120, 640).toString()
            map["hw.keyboard"] = if (request.hardwareKeyboard) "yes" else "no"
            AvdIniCodec.writeIniMap(configFile, map)
            logBus.success("Emulator", "已保存模拟器 [${request.displayName}] 硬件配置")
        }
    }

    suspend fun deleteAvd(avd: AvdItem): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(!avd.isRunning) { "模拟器「${avd.displayName}」正在运行，请先关闭后再删除" }
            val iniFile = File(avd.iniFilePath)
            val folder = File(avd.avdFolderPath)
            if (iniFile.exists()) check(iniFile.delete()) { "无法删除配置文件 ${iniFile.name}" }
            if (folder.exists()) check(folder.deleteRecursively()) { "无法完全删除目录 ${folder.absolutePath}" }
            logBus.success("Emulator", "已删除模拟器: ${avd.displayName} (${avd.name})")
        }
    }

    private suspend fun queryEmulatorAvdName(serial: String): String? {
        val adb = toolLocator.resolveAdbExecutable() ?: return null
        val res = executor.execute(listOf(adb, "-s", serial, "emu", "avd", "name"), timeoutMs = 3_000L)
        if (!res.isSuccess) return null
        return res.stdout.lineSequence().map { it.trim() }
            .firstOrNull { it.isNotEmpty() && !it.equals("OK", ignoreCase = true) }
    }
}
