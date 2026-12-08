package com.yszln.android.androidkit

import com.yszln.android.androidkit.core.model.*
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
import com.yszln.android.androidkit.filemanager.model.*
import com.yszln.android.androidkit.filemanager.service.*
import com.yszln.android.androidkit.logcat.model.*
import com.yszln.android.androidkit.logcat.service.*
import com.yszln.android.androidkit.core.ui.WindowDropExtractor
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import kotlin.concurrent.thread
import kotlin.test.*

class LogcatAndFileServiceTest {

    @Test
    fun `parses threadtime logcat lines and filters by level, package PID, and crash`() {
        val crashLine = "11-30 15:22:08.123  4120  4155 E AndroidRuntime: FATAL EXCEPTION: main"
        val debugLine = "11-30 15:22:08.120  4120  4120 D NetworkClient: GET https://api.example.com/user 200"
        val otherAppLine = "11-30 15:22:08.125  8899  8910 I WifiService: scan completed"

        val e1 = LogcatLineParser.parseThreadtimeLine(1L, crashLine)
        val e2 = LogcatLineParser.parseThreadtimeLine(2L, debugLine)
        val e3 = LogcatLineParser.parseThreadtimeLine(3L, otherAppLine)

        assertEquals(LogcatPriority.ERROR, e1.priority)
        assertEquals("4120", e1.pid)
        assertEquals("AndroidRuntime", e1.tag)
        assertTrue(e1.isCrashRelated)

        val pids = LogcatLineParser.parsePidsOutput(
            output = "u0_a241       4120   812 15230120 184320 0 0 S com.yszln.demo",
            packageName = "com.yszln.demo"
        )
        assertEquals(setOf("4120"), pids)

        val pkgFilter = LogcatFilter(
            minPriority = LogcatPriority.DEBUG,
            packageNameFilter = "com.yszln.demo"
        )
        assertTrue(pkgFilter.matches(e1, pids))
        assertTrue(pkgFilter.matches(e2, pids))
        assertFalse(pkgFilter.matches(e3, pids))

        val crashOnlyFilter = pkgFilter.copy(onlyCrashAndAnr = true)
        assertTrue(crashOnlyFilter.matches(e1, pids))
        assertFalse(crashOnlyFilter.matches(e2, pids))
    }

    @Test
    fun `parses Android ls -la output with directories, symlinks, spaces, Chinese names, and restricted entries`() {
        val sampleLs = """
            total 96
            drwxrwx--x  4 root sdcard_rw    4096 2026-11-30 14:10 .
            drwxr-xr-x 22 root root         4096 2026-11-30 09:00 ..
            -rw-rw----  1 u0_a215 media_rw  2097152 2026-11-30 15:05 测试录屏 01 (final).mp4
            drwxrwx--x  3 u0_a215 media_rw     4096 2026-11-30 14:22 Download
            lrwxrwxrwx  1 root root              21 2024-01-01 08:00 sdcard_link -> /storage/emulated/0
            -rw-rw----  1 u0_a215 media_rw     1280 2026-11-30 15:12 crash_trace.log
            d?????????  ? ?    ?               ?                ? restricted_dir
        """.trimIndent()

        val entries = RemotePathParser.parseLsLaOutput("/sdcard", sampleLs)
        assertEquals(5, entries.size)

        assertEquals("Download", entries[0].name)
        assertEquals("/sdcard/Download", entries[0].fullPath)
        assertEquals(DeviceFileType.DIRECTORY, entries[0].type)

        assertEquals("restricted_dir", entries[1].name)
        assertTrue(entries[1].isDirectoryLike)

        assertEquals("sdcard_link", entries[2].name)
        assertEquals(DeviceFileType.SYMLINK, entries[2].type)
        assertEquals("/storage/emulated/0", entries[2].symlinkTarget)

        val logEntry = entries.first { it.name == "crash_trace.log" }
        assertTrue(logEntry.isPreviewableText)
        assertEquals(1280L, logEntry.sizeBytes)

        val videoEntry = entries.first { it.name == "测试录屏 01 (final).mp4" }
        assertEquals("/sdcard/测试录屏 01 (final).mp4", videoEntry.fullPath)
        assertEquals("2.00 MB", videoEntry.formattedSize)
    }

    @Test
    fun `resolves app sandbox context and formats POSIX modes`() {
        val ctx = RemotePathParser.resolveSandboxContext("/data/data/com.yszln.demo/shared_prefs")
        assertNotNull(ctx)
        assertEquals("com.yszln.demo", ctx.packageName)
        assertNull(RemotePathParser.resolveSandboxContext("/storage/emulated/0/Download"))

        assertEquals("drwxr-xr-x", AdbSyncProtocol.formatPosixMode(AdbSyncProtocol.S_IFDIR or 0b111_101_101))
        assertEquals("-rw-rw-r--", AdbSyncProtocol.formatPosixMode(AdbSyncProtocol.S_IFREG or 0b110_110_100))
        assertEquals("lrwxrwxrwx", AdbSyncProtocol.formatPosixMode(AdbSyncProtocol.S_IFLNK or 0b111_111_111))

        val droppedUris = WindowDropExtractor.parseDroppedUriLines("file:///C:/test/demo%20app.apk\n# comment\n")
        assertEquals(1, droppedUris.size)
        assertEquals("demo app.apk", droppedUris.first().name)
    }

    @Test
    fun `executes ADB Sync LIST, SEND upload, and RECV download over real TCP ADB protocol socket`() = runBlocking {
        val tempDir = Files.createTempDirectory("androidkit-adbsync-test").toFile()
        val serverSocket = ServerSocket(0)
        val receivedUploadPayload = ByteArrayOutputStream()
        val downloadSampleBytes = "Hello from pure ADB Sync RECV binary stream!\n".toByteArray(Charsets.UTF_8)

        val serverThread = thread(start = true, isDaemon = true) {
            repeat(3) {
                val client = serverSocket.accept()
                client.use { sock ->
                    val dataIn = DataInputStream(sock.getInputStream())
                    val out = sock.getOutputStream()

                    // 1. Expect `host:transport:<serial>`
                    val req1 = readSmartFrame(dataIn)
                    assertTrue(req1.startsWith("host:transport:"))
                    out.write("OKAY".toByteArray(Charsets.US_ASCII))
                    out.flush()

                    // 2. Expect `sync:`
                    val req2 = readSmartFrame(dataIn)
                    assertEquals("sync:", req2)
                    out.write("OKAY".toByteArray(Charsets.US_ASCII))
                    out.flush()

                    // 3. Handle sync command
                    val syncId = AdbSyncProtocol.readAsciiId(dataIn)
                    val argLen = AdbSyncProtocol.readLittleEndianInt(dataIn)
                    val argBytes = ByteArray(argLen)
                    dataIn.readFully(argBytes)

                    when (syncId) {
                        AdbSyncProtocol.ID_LIST -> {
                            // Emit 1 directory `data` and 1 file `build.prop`, then `DONE`
                            writeDent(out, AdbSyncProtocol.S_IFDIR or 0b111_101_001, 4096, 1732950000, "data")
                            writeDent(out, AdbSyncProtocol.S_IFREG or 0b110_100_100, 2048, 1732950100, "build.prop")
                            val done = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
                            done.put("DONE".toByteArray(Charsets.US_ASCII))
                            done.putInt(0); done.putInt(0); done.putInt(0); done.putInt(0)
                            out.write(done.array())
                            out.flush()
                        }

                        AdbSyncProtocol.ID_SEND -> {
                            while (true) {
                                val chunkId = AdbSyncProtocol.readAsciiId(dataIn)
                                val chunkLen = AdbSyncProtocol.readLittleEndianInt(dataIn)
                                if (chunkId == AdbSyncProtocol.ID_DATA) {
                                    val buf = ByteArray(chunkLen)
                                    dataIn.readFully(buf)
                                    receivedUploadPayload.write(buf)
                                } else if (chunkId == AdbSyncProtocol.ID_DONE) {
                                    break
                                }
                            }
                            val okay = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
                            okay.put("OKAY".toByteArray(Charsets.US_ASCII))
                            okay.putInt(0)
                            out.write(okay.array())
                            out.flush()
                        }

                        AdbSyncProtocol.ID_RECV -> {
                            AdbSyncProtocol.sendSyncDataChunk(out, downloadSampleBytes, downloadSampleBytes.size)
                            AdbSyncProtocol.sendSyncDone(out, 0)
                            out.flush()
                        }
                    }
                }
            }
        }

        try {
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

            val configRepo = ConfigRepository(tempDir)
            val logBus = LogBus()
            val locator = SdkToolLocator(configRepo, noopExecutor)
            val syncClient = AdbSyncClient(
                toolLocator = locator,
                executor = noopExecutor,
                logBus = logBus,
                serverHostOverride = "127.0.0.1",
                serverPortOverride = serverSocket.localPort
            )
            val fileService = DeviceFileService(locator, noopExecutor, logBus, syncClient)

            // 1. Test SYNC LIST `/`
            val rootEntries = fileService.listDirectory("192.168.1.66:5555", "/").getOrThrow()
            assertEquals(2, rootEntries.size)
            assertEquals("data", rootEntries[0].name)
            assertTrue(rootEntries[0].isDirectoryLike)
            assertEquals("build.prop", rootEntries[1].name)

            // 2. Test SYNC SEND (upload)
            val uploadLocal = File(tempDir, "qa_payload.json").apply {
                writeText("{\"channel\":\"adb-sync-binary\"}", Charsets.UTF_8)
            }
            val pushRes = fileService.uploadFilesToDevice(
                serial = "192.168.1.66:5555",
                localFiles = listOf(uploadLocal),
                remoteDestinationDir = "/data/local/tmp"
            )
            assertTrue(pushRes.isSuccess)
            assertEquals("{\"channel\":\"adb-sync-binary\"}", receivedUploadPayload.toString(Charsets.UTF_8))

            // 3. Test SYNC RECV (download)
            val dlDir = File(tempDir, "pulled")
            val pulledFile = fileService.downloadEntryFromDevice(
                serial = "192.168.1.66:5555",
                entry = rootEntries[1],
                localDestinationDir = dlDir
            ).getOrThrow()
            assertEquals(String(downloadSampleBytes, Charsets.UTF_8), pulledFile.readText(Charsets.UTF_8))

            serverThread.join(5_000L)
        } finally {
            runCatching { serverSocket.close() }
            tempDir.deleteRecursively()
        }
    }

    private fun readSmartFrame(dataIn: DataInputStream): String {
        val hex = ByteArray(4)
        dataIn.readFully(hex)
        val len = String(hex, Charsets.US_ASCII).toInt(16)
        val body = ByteArray(len)
        dataIn.readFully(body)
        return String(body, Charsets.UTF_8)
    }

    private fun writeDent(out: java.io.OutputStream, mode: Int, size: Int, mtime: Int, name: String) {
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        val buf = ByteBuffer.allocate(20 + nameBytes.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("DENT".toByteArray(Charsets.US_ASCII))
        buf.putInt(mode)
        buf.putInt(size)
        buf.putInt(mtime)
        buf.putInt(nameBytes.size)
        buf.put(nameBytes)
        out.write(buf.array())
    }

    @Test
    fun `manages multi-device Logcat and File windows with per-device feature uniqueness and device-emphasized titles`() {
        val tempDir = Files.createTempDirectory("androidkit-toolwindows-test").toFile()
        try {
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

            val configRepo = ConfigRepository(tempDir)
            val logBus = LogBus()
            val notifications = NotificationCenter()
            val locator = SdkToolLocator(configRepo, noopExecutor)
            val fileService = DeviceFileService(locator, noopExecutor, logBus)
            val controller = ToolWindowController(
                toolLocator = locator,
                processExecutor = noopExecutor,
                fileService = fileService,
                logBus = logBus,
                mainNotifications = notifications,
                suggestedPackageProvider = { "com.yszln.demo" },
                autoStartOnOpen = false
            )

            val phoneA = AdbDevice(
                serial = "R58M4123ABC",
                state = DeviceState.ONLINE,
                connectionType = ConnectionType.WIRED,
                marketingName = "Xiaomi 14 Pro"
            )
            val phoneB = AdbDevice(
                serial = "192.168.1.66:5555",
                state = DeviceState.ONLINE,
                connectionType = ConnectionType.WIRELESS
            )
            val offlinePhone = AdbDevice(
                serial = "OFFLINE_001",
                state = DeviceState.OFFLINE,
                connectionType = ConnectionType.WIRED,
                marketingName = "Pixel 7"
            )

            // Offline device should not open a new window
            assertFalse(controller.openOrFocus(offlinePhone, DeviceToolType.LOGCAT))
            assertTrue(controller.sessions.value.isEmpty())
            assertEquals(true, notifications.banner.value?.isError)

            // Open Logcat + Files for Phone A, and Logcat for Phone B simultaneously
            assertTrue(controller.openOrFocus(phoneA, DeviceToolType.LOGCAT))
            assertTrue(controller.openOrFocus(phoneA, DeviceToolType.FILES))
            assertTrue(controller.openOrFocus(phoneB, DeviceToolType.LOGCAT))
            assertEquals(3, controller.sessions.value.size)
            assertTrue(controller.isOpen(phoneA.serial, DeviceToolType.LOGCAT))
            assertTrue(controller.isOpen(phoneA.serial, DeviceToolType.FILES))
            assertTrue(controller.isOpen(phoneB.serial, DeviceToolType.LOGCAT))
            assertFalse(controller.isOpen(phoneB.serial, DeviceToolType.FILES))

            // Clicking same feature on same device must NOT open a duplicate window; instead requests focus
            assertFalse(controller.openOrFocus(phoneA, DeviceToolType.LOGCAT))
            assertEquals(3, controller.sessions.value.size)
            val phoneALogcat = controller.sessions.value.first {
                it.key == DeviceToolWindowKey(phoneA.serial, DeviceToolType.LOGCAT)
            }
            assertEquals(1L, phoneALogcat.focusRequestToken)

            // Verify window titles emphasize the device first
            assertEquals(
                "【Xiaomi 14 Pro (R58M4123ABC)】Logcat 日志",
                DeviceToolWindowTitleFormatter.formatWindowTitle(phoneA, phoneA, DeviceToolType.LOGCAT)
            )
            assertEquals(
                "【192.168.1.66:5555】文件管理",
                DeviceToolWindowTitleFormatter.formatWindowTitle(phoneB, phoneB, DeviceToolType.FILES)
            )
            assertEquals(
                "【Xiaomi 14 Pro (R58M4123ABC) · 离线】Logcat 日志",
                DeviceToolWindowTitleFormatter.formatWindowTitle(null, phoneA, DeviceToolType.LOGCAT)
            )

            // Closing one window keeps others open and allows reopening later
            controller.close(DeviceToolWindowKey(phoneA.serial, DeviceToolType.LOGCAT))
            assertEquals(2, controller.sessions.value.size)
            assertFalse(controller.isOpen(phoneA.serial, DeviceToolType.LOGCAT))
            assertTrue(controller.openOrFocus(phoneA, DeviceToolType.LOGCAT))
            assertEquals(3, controller.sessions.value.size)

            assertTrue(controller.openOrFocus(phoneA, DeviceToolType.ADB))
            assertTrue(controller.openOrFocus(phoneB, DeviceToolType.ADB))
            assertTrue(controller.openOrFocus(phoneA, DeviceToolType.APP_DEBUG))
            assertFalse(controller.openOrFocus(phoneA, DeviceToolType.APP_DEBUG))
            val debugKey = DeviceToolWindowKey(phoneA.serial, DeviceToolType.APP_DEBUG)
            assertEquals(1L, controller.sessions.value.single { it.key == debugKey }.focusRequestToken)
            assertEquals(6, controller.sessions.value.size)
            controller.close(DeviceToolWindowKey(phoneA.serial, DeviceToolType.ADB))
            assertTrue(controller.isOpen(phoneB.serial, DeviceToolType.ADB))
            assertTrue(controller.isOpen(phoneA.serial, DeviceToolType.APP_DEBUG))

            controller.closeAll()
            assertTrue(controller.sessions.value.isEmpty())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
