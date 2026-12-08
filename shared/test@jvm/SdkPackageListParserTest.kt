package com.yszln.android.androidkit

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.CommandResult
import com.yszln.android.androidkit.core.service.ConfigRepository
import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.environment.model.SdkPackageCategory
import com.yszln.android.androidkit.environment.service.AdbEnvironmentService
import com.yszln.android.androidkit.environment.service.SdkPackageListParser
import com.yszln.android.androidkit.environment.service.SdkToolLocator
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class SdkPackageListParserTest {

    @Test
    fun `merges installed and available packages and categorizes them`() {
        val out = """
            Installed packages:
              Path                 | Version | Description          | Location
              -------              | ------- | -------              | -------
              platform-tools       | 35.0.2  | Platform-Tools       | platform-tools
              system-images;android-34;google_apis;x86_64 | 14 | Google APIs Intel x86_64 | system-images/android-34/google_apis/x86_64

            Available Packages:
              Path                 | Version | Description
              -------              | ------- | -------
              emulator             | 35.1.20 | Android Emulator
              platform-tools       | 35.0.2  | Platform-Tools
              system-images;android-35;google_apis;x86_64 | 9 | Google APIs Intel x86_64
        """.trimIndent()

        val list = SdkPackageListParser.parse(out)
        assertEquals(4, list.size)
        assertTrue(list.first { it.id == "platform-tools" }.isInstalled)
        assertFalse(list.first { it.id == "emulator" }.isInstalled)

        val images = list.filter { it.category == SdkPackageCategory.SYSTEM_IMAGE }
        assertEquals(listOf(35, 34), images.map { it.apiLevel })
        assertTrue(images.last().isInstalled)
    }

    @Test
    fun `unified environment resolves sdk, adb, emulator, sdkmanager and restarts adb server`() = runBlocking {
        val tempRoot = Files.createTempDirectory("androidkit-env-test").toFile()
        try {
            val isWin = System.getProperty("os.name").orEmpty().lowercase().contains("win")
            val sdkDir = File(tempRoot, "sdk")
            File(sdkDir, "platform-tools").apply { mkdirs() }
                .let { File(it, if (isWin) "adb.exe" else "adb").writeText("stub") }
            File(sdkDir, "emulator").apply { mkdirs() }
                .let { File(it, if (isWin) "emulator.exe" else "emulator").writeText("stub") }
            File(sdkDir, "cmdline-tools/latest/bin").apply { mkdirs() }.let {
                File(it, if (isWin) "sdkmanager.bat" else "sdkmanager").writeText("stub")
                File(it, if (isWin) "avdmanager.bat" else "avdmanager").writeText("stub")
            }

            val executedCommands = mutableListOf<List<String>>()
            val fakeExecutor = object : ProcessExecutor {
                override suspend fun execute(
                    command: List<String>,
                    workingDir: File?,
                    timeoutMs: Long,
                    onLine: ((String) -> Unit)?
                ): CommandResult {
                    executedCommands.add(command)
                    return if (command.lastOrNull() == "version") {
                        CommandResult(0, "Android Debug Bridge version 1.0.41", "")
                    } else {
                        CommandResult(0, "* daemon started successfully", "")
                    }
                }

                override suspend fun executeBinaryToFile(
                    command: List<String>,
                    outputFile: File,
                    timeoutMs: Long
                ): CommandResult = CommandResult(0, "", "")
            }

            val configRepo = ConfigRepository(tempRoot)
            configRepo.update { it.copy(sdkRootPath = sdkDir.absolutePath) }
            val locator = SdkToolLocator(configRepo, fakeExecutor)
            val status = locator.inspectStatus()

            assertTrue(status.isSdkRootReady)
            assertTrue(status.isAdbReady)
            assertTrue(status.isEmulatorReady)
            assertTrue(status.isSdkManagerReady)
            assertEquals("Android Debug Bridge version 1.0.41", status.adbVersion)

            val adbEnv = AdbEnvironmentService(locator, fakeExecutor, LogBus())
            assertTrue(adbEnv.restartServer().isSuccess)
            assertTrue(executedCommands.any { it.contains("kill-server") })
            assertTrue(executedCommands.any { it.contains("start-server") })
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
