package com.yszln.android.androidkit

import com.yszln.android.androidkit.core.service.*
import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.device.model.*
import com.yszln.android.androidkit.device.service.*
import com.yszln.android.androidkit.wireless.service.*
import com.yszln.android.androidkit.installer.model.*
import com.yszln.android.androidkit.installer.service.*
import com.yszln.android.androidkit.keystore.model.*
import com.yszln.android.androidkit.keystore.service.*
import com.yszln.android.androidkit.environment.service.*
import com.yszln.android.androidkit.toolbox.service.*
import com.yszln.android.androidkit.emulator.model.*
import com.yszln.android.androidkit.emulator.service.*
import com.yszln.android.androidkit.filemanager.service.*
import com.yszln.android.androidkit.logcat.model.*
import com.yszln.android.androidkit.logcat.service.*
import com.yszln.android.androidkit.core.ui.WindowDropExtractor
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class AvdManagerServiceTest {

    @Test
    fun `scans installed SDK system images and manages full AVD create, running correlation, edit, and delete lifecycle`() = runBlocking {
        val tempRoot = Files.createTempDirectory("androidkit-avd-test").toFile()
        try {
            val fakeSdk = File(tempRoot, "sdk")
            val fakeAvdHome = File(tempRoot, "avd_home")

            // 1. Seed two system images in `<sdk>/system-images/...`
            val img34Dir = File(fakeSdk, "system-images/android-34/google_apis_playstore/x86_64").apply { mkdirs() }
            File(img34Dir, "source.properties").writeText("Pkg.Desc=Android SDK System Image\nAndroidVersion.ApiLevel=34\n")

            val img35Dir = File(fakeSdk, "system-images/android-35/google_apis/arm64-v8a").apply { mkdirs() }
            File(img35Dir, "source.properties").writeText("Pkg.Desc=Android SDK System Image\nAndroidVersion.ApiLevel=35\n")

            val noopExecutor = object : ProcessExecutor {
                override suspend fun execute(
                    command: List<String>,
                    workingDir: File?,
                    timeoutMs: Long,
                    onLine: ((String) -> Unit)?
                ): CommandResult = CommandResult(0, "", "")

                override suspend fun executeBinaryToFile(
                    command: List<String>,
                    outputFile: File,
                    timeoutMs: Long
                ): CommandResult = CommandResult(0, "", "")
            }

            val configRepo = ConfigRepository(tempRoot)
            val logBus = LogBus()
            val toolLocator = SdkToolLocator(configRepo, noopExecutor)
            val scanner = SystemImageScanner(toolLocator, logBus, sdkRootOverride = fakeSdk)
            val avdService = AvdLifecycleService(
                toolLocator = toolLocator,
                executor = noopExecutor,
                logBus = logBus,
                avdHomeOverride = fakeAvdHome,
                sdkRootOverride = fakeSdk
            )

            // Verify system image discovery & descending API sort
            val images = scanner.listInstalledImages()
            assertEquals(2, images.size)
            assertEquals(35, images[0].apiLevel)
            assertEquals("15", images[0].androidVersionName)
            assertEquals(34, images[1].apiLevel)
            assertEquals("Google Play", images[1].tagLabel)

            // 2. Create a new AVD
            val preset = HardwarePreset.BUILT_IN_PRESETS.first { it.id == "pixel_8" }
            val created = avdService.createAvd(
                CreateAvdRequest(
                    name = "QA Pixel 8 API 34",
                    displayName = "QA Pixel 8 (Android 14)",
                    systemImage = images[1],
                    preset = preset,
                    ramMb = 4096,
                    storageSizeGb = 8,
                    hardwareKeyboard = true
                )
            ).getOrThrow()

            assertEquals("QA_Pixel_8_API_34", created.name)
            assertEquals("QA Pixel 8 (Android 14)", created.displayName)
            assertEquals(34, created.apiLevel)
            assertEquals("14", created.androidVersion)
            assertEquals("x86_64", created.abi)
            assertEquals(1080, created.width)
            assertEquals(2400, created.height)
            assertEquals(4096, created.ramMb)
            assertFalse(created.isRunning)

            // Duplicate name must fail cleanly
            val dupAttempt = avdService.createAvd(
                CreateAvdRequest(
                    name = "QA Pixel 8 API 34",
                    displayName = "Duplicate",
                    systemImage = images[1],
                    preset = preset
                )
            )
            assertTrue(dupAttempt.isFailure)

            // 3. Correlate running state with active `emulator-5554` AdbDevice
            val runningEmuDevice = AdbDevice(
                serial = "emulator-5554",
                state = DeviceState.ONLINE,
                connectionType = ConnectionType.EMULATOR,
                avdName = "QA_Pixel_8_API_34"
            )
            val listedWhileRunning = avdService.listAvds(listOf(runningEmuDevice)).getOrThrow()
            assertEquals(1, listedWhileRunning.size)
            assertTrue(listedWhileRunning.first().isRunning)
            assertEquals("emulator-5554", listedWhileRunning.first().runningDeviceSerial)

            // Deleting a running AVD must be blocked
            assertTrue(avdService.deleteAvd(listedWhileRunning.first()).isFailure)

            // 4. Edit hardware configuration when stopped
            avdService.updateAvdConfig(
                UpdateAvdConfigRequest(
                    avdName = created.name,
                    displayName = "QA Pixel 8 Pro Upgraded",
                    ramMb = 6144,
                    storageSizeGb = 16,
                    width = 1344,
                    height = 2992,
                    densityDpi = 480,
                    hardwareKeyboard = false
                )
            ).getOrThrow()

            val updatedList = avdService.listAvds(emptyList()).getOrThrow()
            val updated = updatedList.single()
            assertEquals("QA Pixel 8 Pro Upgraded", updated.displayName)
            assertEquals(6144, updated.ramMb)
            assertEquals("16G", updated.dataPartitionSize)
            assertEquals(1344, updated.width)
            assertFalse(updated.hardwareKeyboard)

            // 5. Delete stopped AVD
            avdService.deleteAvd(updated).getOrThrow()
            assertTrue(avdService.listAvds(emptyList()).getOrThrow().isEmpty())
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
