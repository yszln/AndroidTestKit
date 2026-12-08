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

class AndroidKitCoreTest {

    @Test
    fun `parses wired, wireless, mDNS TLS, emulator, and unauthorized devices accurately`() {
        val sampleOutput = """
            List of devices attached
            R58M4123ABC            device usb:1-2 product:husky model:Pixel_8_Pro device:husky transport_id:1
            192.168.1.25:5555      device product:shennong model:23116PN5BC transport_id:2
            adb-R58M4123-x9z._adb-tls-connect._tcp device model:SM_S9280 transport_id:3
            emulator-5554          device product:sdk_gphone64_x86_64 model:sdk_gphone64_x86_64 transport_id:4
            ABCDEF987654           unauthorized usb:1-4 transport_id:5
            9988776655             no permissions (user in plugdev group; are your udev rules wrong?); see [http://developer.android.com]
        """.trimIndent()

        val devices = AdbOutputParser.parseDevicesOutput(sampleOutput)
        assertEquals(6, devices.size)

        val wired = devices[0]
        assertEquals("R58M4123ABC", wired.serial)
        assertEquals(ConnectionType.WIRED, wired.connectionType)
        assertEquals(DeviceState.ONLINE, wired.state)
        assertEquals("Pixel 8 Pro", wired.displayName)

        val wirelessIp = devices[1]
        assertEquals(ConnectionType.WIRELESS, wirelessIp.connectionType)
        assertEquals("192.168.1.25", wirelessIp.ipAddress)
        assertTrue(wirelessIp.isOnline)

        val wirelessTls = devices[2]
        assertEquals(ConnectionType.WIRELESS, wirelessTls.connectionType)
        assertTrue(wirelessTls.isOnline)

        val emulator = devices[3]
        assertEquals(ConnectionType.EMULATOR, emulator.connectionType)

        val unauth = devices[4]
        assertEquals(DeviceState.UNAUTHORIZED, unauth.state)
        assertFalse(unauth.isOnline)

        val noPerm = devices[5]
        assertEquals(DeviceState.NO_PERMISSIONS, noPerm.state)
    }

    @Test
    fun `parses enriched device properties and wlan0 IPv4`() {
        val base = AdbDevice(
            serial = "R58M4123ABC",
            state = DeviceState.ONLINE,
            connectionType = ConnectionType.WIRED
        )
        val probeStdout = """
            __BRAND__=Xiaomi
            __MODEL__=23116PN5BC
            __MKT1__=Xiaomi 14 Pro
            __MKT2__=
            __REL__=14
            __SDK__=34
            __ABI__=arm64-v8a
            __ABILIST__=arm64-v8a,armeabi-v7a,armeabi
            __WMSIZE__=Physical size: 1440x3200|Override size: 1080x2400|
            __WMDENS__=Physical density: 560|Override density: 420|
            __BAT__=  level: 87
            __WLAN__=    inet 192.168.31.88/24 brd 192.168.31.255 scope global wlan0
        """.trimIndent()

        val enriched = AdbOutputParser.parseDeviceDetailsOutput(base, probeStdout)
        assertEquals("Xiaomi 14 Pro", enriched.displayName)
        assertEquals("14", enriched.androidVersion)
        assertEquals(34, enriched.sdkInt)
        assertEquals("arm64-v8a", enriched.primaryAbi)
        assertEquals(listOf("arm64-v8a", "armeabi-v7a", "armeabi"), enriched.supportedAbis)
        assertEquals("1080x2400", enriched.resolution)
        assertEquals("420 dpi", enriched.densityDpi)
        assertEquals(87, enriched.batteryLevel)
        assertEquals("192.168.31.88", enriched.ipAddress)
    }

    @Test
    fun `parses adb mdns services output`() {
        val mdnsOut = """
            List of discovered mdns services
            studio-ab12cd34	_adb-tls-pairing._tcp.	192.168.1.56:39411
            adb-R58M4123-xyz	_adb-tls-connect._tcp.	192.168.1.56:43125
        """.trimIndent()

        val services = AdbWirelessService.parseMdnsServicesOutput(mdnsOut)
        assertEquals(2, services.size)
        assertEquals("studio-ab12cd34", services[0].instanceName)
        assertEquals("192.168.1.56:39411", services[0].endpoint)
        assertEquals(43125, services[1].port)
    }

    @Test
    fun `builds standard Android 11 wireless QR payload and encodes QR matrix`() {
        val payload = QrCodeGenerator.buildAdbWifiQrPayload("studio-test1234", "654321")
        assertEquals("WIFI:T:ADB;S:studio-test1234;P:654321;;", payload)

        val matrix = QrCodeGenerator.encodeQrMatrix(payload, size = 55)
        assertTrue(matrix.width >= 29)
        assertEquals(matrix.width, matrix.height)
        val hasDarkModules = (0 until matrix.height).any { y ->
            (0 until matrix.width).any { x -> matrix.get(x, y) }
        }
        assertTrue(hasDarkModules)
    }

    @Test
    fun `builds adb install flags and masks keystore passwords in logs`() {
        val cmd = InstallErrorDiagnoser.buildAdbInstallCommand(
            adbPath = "adb",
            serial = "192.168.1.20:5555",
            apkPath = "/tmp/app debug.apk",
            options = InstallOptions(
                replaceExisting = true,
                allowDowngrade = true,
                grantAllPermissions = false,
                allowTestPackages = true
            )
        )
        assertEquals(listOf("adb", "-s", "192.168.1.20:5555", "install", "-r", "-d", "-t", "/tmp/app debug.apk"), cmd)

        val masked = ProcessExecutor.maskSensitiveArgs(
            listOf(
                "java", "-jar", "bundletool.jar", "build-apks",
                "--ks=/path/release.jks",
                "--ks-pass=pass:MySuperSecret123",
                "--key-pass=pass:MyKeySecret456"
            )
        )
        assertFalse(masked.contains("MySuperSecret123"))
        assertFalse(masked.contains("MyKeySecret456"))
        assertTrue(masked.contains("--ks-pass=pass:******"))
        assertTrue(masked.contains("--key-pass=pass:******"))
    }

    @Test
    fun `diagnoses common QA installation failures into actionable Chinese hints`() {
        val msg1 = InstallErrorDiagnoser.diagnoseFailure("adb: failed to install a.apk: Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE: Package signatures do not match]")
        assertTrue(msg1.contains("签名不一致"))

        val msg2 = InstallErrorDiagnoser.diagnoseFailure("Failure [INSTALL_FAILED_USER_RESTRICTED: Install canceled by user]")
        assertTrue(msg2.contains("手机端拒绝安装"))
    }

    @Test
    fun `aab installation strictly requires custom keystore profile`() = runBlocking {
        val tempRoot = Files.createTempDirectory("androidkit-test").toFile()
        try {
            val isWin = System.getProperty("os.name").lowercase().contains("win")
            val adbExeName = if (isWin) "adb.exe" else "adb"
            val fakePlatformTools = File(tempRoot, "platform-tools").apply { mkdirs() }
            File(fakePlatformTools, adbExeName).apply { writeText("stub") }
            val fakeAab = File(tempRoot, "sample.aab").apply { writeBytes(ByteArray(32)) }

            val configRepo = ConfigRepository(tempRoot)
            configRepo.update { it.copy(sdkRootPath = tempRoot.absolutePath) }
            val logBus = LogBus()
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
            val locator = SdkToolLocator(configRepo, noopExecutor)
            val keystoreService = KeystoreService()
            val adbService = AdbDeviceService(locator, noopExecutor, logBus)
            val appControl = AppControlService(adbService, noopExecutor, logBus)
            val apkInstaller = ApkBatchInstaller(appControl, noopExecutor, logBus)
            val installer = AabBatchInstaller(locator, keystoreService, apkInstaller, appControl, configRepo, noopExecutor, logBus)

            val aabInfo = ParsedPackageInfo(
                filePath = fakeAab.absolutePath,
                fileName = "sample.aab",
                fileSizeBytes = 32L,
                type = PackageType.AAB
            )
            val onlineDevice = AdbDevice(
                serial = "192.168.1.88:5555",
                state = DeviceState.ONLINE,
                connectionType = ConnectionType.WIRELESS
            )

            val res = runCatching {
                installer.installAabBatch(
                    adbPath = "adb",
                    aabFile = fakeAab,
                    packageName = "com.demo",
                    targets = listOf(onlineDevice),
                    options = InstallOptions(),
                    keystore = null,
                    onStatusUpdate = {}
                )
            }
            assertTrue(res.isFailure)
            assertTrue(res.exceptionOrNull()?.message.orEmpty().contains("自定义 Keystore"))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `validates real PKCS12 custom keystore and discovers aliases`() = runBlocking {
        val tempDir = Files.createTempDirectory("androidkit-ks-test").toFile()
        try {
            val ksFile = File(tempDir, "qa-custom.p12")
            val javaHome = System.getProperty("java.home")
            val isWin = System.getProperty("os.name").lowercase().contains("win")
            val keytool = File(javaHome, "bin/" + if (isWin) "keytool.exe" else "keytool").absolutePath

            val genRes = JvmProcessExecutor().execute(
                listOf(
                    keytool, "-genkeypair",
                    "-keystore", ksFile.absolutePath,
                    "-storetype", "PKCS12",
                    "-storepass", "qapass123",
                    "-alias", "qa_release_key",
                    "-keyalg", "RSA",
                    "-keysize", "2048",
                    "-validity", "365",
                    "-dname", "CN=AndroidKitQA, OU=QA, O=Test, L=SH, S=SH, C=CN"
                )
            )
            assertTrue(genRes.isSuccess, "keytool should generate test keystore: ${genRes.combinedOutput}")

            val ksService = KeystoreService()
            val aliases = ksService.loadKeyAliases(ksFile.absolutePath, "qapass123").getOrThrow()
            assertEquals(listOf("qa_release_key"), aliases)

            val validProfile = KeystoreProfile(
                id = "1",
                name = "QA Custom Key",
                keystorePath = ksFile.absolutePath,
                storePassword = "qapass123",
                keyAlias = "qa_release_key",
                keyPassword = "qapass123"
            )
            assertTrue(ksService.validateProfile(validProfile).isSuccess)

            val wrongPasswordProfile = validProfile.copy(storePassword = "wrongpass")
            assertTrue(ksService.validateProfile(wrongPasswordProfile).isFailure)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `ranks running app packages first, filters out system apps, and caps package index suggestions at 20`() = runBlocking {
        val installed3p = (1..25).joinToString("\n") { idx ->
            "package:com.yszln.sample%02d".format(idx)
        }
        val snapshotWithLiveDemo = """
            __AKIT_TOP__
              mCurrentFocus=Window{1a2b3c u0 com.yszln.sample18/com.yszln.sample18.MainActivity}
              mFocusedApp=ActivityRecord{9f8e7d u0 com.android.settings/.Settings}
            __AKIT_PROC__
            USER           PID  PPID     VSZ    RSS WCHAN            ADDR S NAME
            root             1     0   16840   4120 do_epoll_wait       0 S init
            system         612     1 1245120  54120 do_ioctl            0 S surfaceflinger
            root           890     2       0      0 worker_thread       0 I [kworker/u16:2]
            u0_a218      14520   780 16520100 215000 do_epoll_wait      0 S com.yszln.sample18
            u0_a205      15110   780 15100200 162000 do_epoll_wait      0 S com.yszln.sample05:push
            u0_a142      16200   780 14800000 150000 do_epoll_wait      0 S com.android.chrome
            system       17100   780 14200000 130000 do_epoll_wait      0 S com.android.settings
            u0_a299      18900   780 15200000 140000 do_epoll_wait      0 S com.zzz.demo.live
            __AKIT_3P__
            $installed3p
            package:com.aaa.demo.idle
            package:com.zzz.demo.live
        """.trimIndent() + "\n"

        val parsed = PackageIndexService.parsePackageIndexSnapshot(snapshotWithLiveDemo)
        // Native daemons and system apps (even running ones like chrome/settings) must be excluded
        assertFalse(parsed.any { it.packageName == "surfaceflinger" || it.packageName == "init" })
        assertFalse(parsed.any { it.packageName.startsWith("com.android.") })

        val top20 = PackageIndexService.filterAndRank(parsed, query = "")
        assertEquals(20, top20.size, "Unfiltered dropdown must display at most 20 packages")

        // First 3 must all be the running third-party apps (foreground sample18 first, then running 3P apps)
        assertEquals(
            listOf("com.yszln.sample18", "com.yszln.sample05", "com.zzz.demo.live"),
            top20.take(3).map { it.packageName }
        )
        assertTrue(top20.take(3).all { it.isRunning })
        assertTrue(top20.first().isForeground)
        assertTrue(top20.drop(3).none { it.isRunning })

        // filterAndRank also strips any explicit non-third-party entries
        val withSysInjected = parsed + com.yszln.android.androidkit.core.model.PackageIndexEntry(
            packageName = "com.android.systemui",
            isRunning = true,
            isThirdParty = false
        )
        assertFalse(
            PackageIndexService.filterAndRank(withSysInjected, query = "android").any { it.packageName == "com.android.systemui" }
        )

        // Filtered query must STILL keep running apps ahead of alphabetically earlier idle apps
        val demoFiltered = PackageIndexService.filterAndRank(parsed, query = "demo")
        assertEquals(listOf("com.zzz.demo.live", "com.aaa.demo.idle"), demoFiltered.map { it.packageName })
        assertTrue(demoFiltered[0].isRunning)
        assertFalse(demoFiltered[1].isRunning)

        // Multi-device index merge via PackageIndexService: running on ANY selected device ranks first
        val tempRoot = Files.createTempDirectory("androidkit-pkgidx-test").toFile()
        try {
            val isWin = System.getProperty("os.name").lowercase().contains("win")
            val adbExeName = if (isWin) "adb.exe" else "adb"
            File(tempRoot, "platform-tools").apply { mkdirs() }.let { File(it, adbExeName).writeText("stub") }
            val configRepo = ConfigRepository(tempRoot).also {
                it.update { cfg -> cfg.copy(sdkRootPath = tempRoot.absolutePath) }
            }
            val mockExecutor = object : ProcessExecutor {
                override suspend fun execute(
                    command: List<String>,
                    workingDir: File?,
                    timeoutMs: Long,
                    onLine: ((String) -> Unit)?
                ): CommandResult {
                    val serial = command.getOrNull(command.indexOf("-s") + 1).orEmpty()
                    val out = if (serial == "DEV_A") {
                        """
                        __AKIT_PROC__
                        u0_a101 2001 700 1 1 S com.yszln.only_on_a
                        system  1100 700 1 1 S com.android.phone
                        __AKIT_3P__
                        package:com.yszln.idle_app
                        package:com.yszln.only_on_a
                        package:com.yszln.only_on_b
                        """.trimIndent()
                    } else {
                        """
                        __AKIT_PROC__
                        u0_a102 2002 700 1 1 S com.yszln.only_on_b
                        __AKIT_3P__
                        package:com.yszln.idle_app
                        package:com.yszln.only_on_b
                        """.trimIndent()
                    }
                    return CommandResult(0, out, "")
                }

                override suspend fun executeBinaryToFile(
                    command: List<String>,
                    outputFile: File,
                    timeoutMs: Long
                ): CommandResult = CommandResult(0, "", "")
            }

            val locator = SdkToolLocator(configRepo, mockExecutor)
            val indexService = PackageIndexService(locator, mockExecutor)
            val merged = indexService.loadPackageIndexForDevices(listOf("DEV_A", "DEV_B")).getOrThrow()
            assertEquals(
                listOf("com.yszln.only_on_a", "com.yszln.only_on_b", "com.yszln.idle_app"),
                merged.map { it.packageName }
            )
            assertTrue(merged[0].isRunning)
            assertTrue(merged[1].isRunning)
            assertFalse(merged[2].isRunning)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `persists package-keystore-password database, auto-matches by package name, and parses dropped password files`() {
        val tempDir = Files.createTempDirectory("androidkit-pkg-ks-db").toFile()
        try {
            val repo = ConfigRepository(tempDir)
            val firstSave = KeystoreProfile(
                id = "ks-1",
                packageName = "com.yszln.shop",
                name = "Shop Release",
                keystorePath = "/keys/shop.jks",
                storePassword = "initStorePass",
                keyAlias = "shop_alias",
                keyPassword = "initKeyPass"
            )
            repo.upsertKeystoreProfile(firstSave)

            // Subsequent lookup by package name returns saved credentials by default
            val matched = repo.findKeystoreForPackage("com.yszln.shop")
            assertNotNull(matched)
            assertEquals("/keys/shop.jks", matched.keystorePath)
            assertEquals("initStorePass", matched.storePassword)
            assertEquals("shop_alias", matched.keyAlias)

            // Updating credentials for the same package updates in place without creating duplicates
            repo.upsertKeystoreProfile(
                KeystoreProfile(
                    id = "new-random-id",
                    packageName = "com.yszln.shop",
                    name = "Shop Release v2",
                    keystorePath = "/keys/shop_v2.p12",
                    storePassword = "updatedPass888",
                    keyAlias = "shop_v2",
                    keyPassword = ""
                )
            )
            assertEquals(1, repo.config.value.keystoreProfiles.size)
            val updated = repo.findKeystoreForPackage("com.yszln.shop")
            assertNotNull(updated)
            assertEquals("ks-1", updated.id)
            assertEquals("/keys/shop_v2.p12", updated.keystorePath)
            assertEquals("updatedPass888", updated.storePassword)
            assertEquals("updatedPass888", updated.keyPassword)

            // Verify dropped plain-text password file parsing
            val plainPwdFile = File(tempDir, "pwd.txt").apply { writeText("  MyPlainSecret2026 \n", Charsets.UTF_8) }
            val parsedPlain = KeystoreDropHelper.parsePasswordFile(plainPwdFile).getOrThrow()
            assertEquals("MyPlainSecret2026", parsedPlain.storePassword)
            assertEquals("MyPlainSecret2026", parsedPlain.keyPassword)

            // Verify dropped keystore.properties key-value password file parsing
            val propsFile = File(tempDir, "signing.properties").apply {
                writeText(
                    """
                    # Release signing credentials
                    storePassword=StoreSecret_ABC
                    keyPassword=KeySecret_XYZ
                    keyAlias=prod_release_key
                    """.trimIndent(),
                    Charsets.UTF_8
                )
            }
            val parsedProps = KeystoreDropHelper.parsePasswordFile(propsFile).getOrThrow()
            assertEquals("StoreSecret_ABC", parsedProps.storePassword)
            assertEquals("KeySecret_XYZ", parsedProps.keyPassword)
            assertEquals("prod_release_key", parsedProps.keyAlias)

            // Verify recent package list recording, individual deletion, and clear all
            repo.recordRecentPackage(com.yszln.android.androidkit.core.model.RecentPackageRecord("/tmp/a.apk", "AppA", "com.a", "1.0", "APK"))
            repo.recordRecentPackage(com.yszln.android.androidkit.core.model.RecentPackageRecord("/tmp/b.aab", "AppB", "com.b", "2.0", "AAB"))
            assertEquals(listOf("/tmp/b.aab", "/tmp/a.apk"), repo.config.value.recentPackages.map { it.filePath })
            repo.removeRecentPackage("/tmp/b.aab")
            assertEquals(listOf("/tmp/a.apk"), repo.config.value.recentPackages.map { it.filePath })
            repo.clearRecentPackages()
            assertTrue(repo.config.value.recentPackages.isEmpty())

            // Verify AAB Adaptive Icon extraction and Skia bitmap decoding
            val samplePng = java.io.ByteArrayOutputStream().also { baos ->
                val img = java.awt.image.BufferedImage(108, 108, java.awt.image.BufferedImage.TYPE_INT_ARGB)
                val g = img.createGraphics()
                g.color = java.awt.Color(0x2D, 0xA4, 0x4E)
                g.fillOval(18, 18, 72, 72)
                g.dispose()
                javax.imageio.ImageIO.write(img, "png", baos)
            }.toByteArray()
            val fakeAdaptiveAab = File(tempDir, "adaptive-demo.aab")
            java.util.zip.ZipOutputStream(fakeAdaptiveAab.outputStream()).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("base/res/mipmap-xxxhdpi-v4/ic_launcher_foreground.png"))
                zos.write(samplePng)
                zos.closeEntry()
            }
            val extractedIcon = PackageIconExtractor.extractIconBytes(fakeAdaptiveAab)
            assertNotNull(extractedIcon)
            assertNotNull(com.yszln.android.androidkit.core.ui.DesktopDialogs.decodeImageBitmapOrNull(extractedIcon))

            // Verify Android Studio rule random keystore generation and automatic package binding
            val ksService = KeystoreService()
            val generatedProfile = runBlocking {
                ksService.generateAndroidStudioKeystore(
                    outputDir = File(tempDir, "as-random-ks"),
                    packageName = "com.yszln.autobind"
                ).getOrThrow()
            }
            assertEquals("com.yszln.autobind", generatedProfile.packageName)
            assertEquals("key0", generatedProfile.keyAlias)
            assertEquals(12, generatedProfile.storePassword.length)
            assertTrue(File(generatedProfile.keystorePath).isFile)
            assertTrue(runBlocking { ksService.validateProfile(generatedProfile) }.isSuccess)
            repo.upsertKeystoreProfile(generatedProfile)
            assertEquals(generatedProfile.keystorePath, repo.findKeystoreForPackage("com.yszln.autobind")?.keystorePath)

            // Verify APK signature detection (unsigned vs V1 vs V2 APK Sig Block 42) and default install options
            val defaultOpts = InstallOptions()
            assertTrue(defaultOpts.autoLaunchAfterInstall, "Auto-launch after install must default to true")
            assertTrue(defaultOpts.uninstallFirstOnSignatureConflict, "Auto-uninstall on signature conflict must default to true")

            val unsignedApk = File(tempDir, "unsigned.apk")
            java.util.zip.ZipOutputStream(unsignedApk.outputStream()).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("classes.dex"))
                zos.write("dex".toByteArray())
                zos.closeEntry()
            }
            assertFalse(PackageParserService.hasApkSignature(unsignedApk))

            val v1SignedApk = File(tempDir, "v1-signed.apk")
            java.util.zip.ZipOutputStream(v1SignedApk.outputStream()).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("META-INF/CERT.RSA"))
                zos.write(byteArrayOf(0x30, 0x01, 0x02))
                zos.closeEntry()
            }
            assertTrue(PackageParserService.hasApkSignature(v1SignedApk))
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
