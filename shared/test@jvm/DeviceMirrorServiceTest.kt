package com.yszln.android.androidkit

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.model.DeviceToolType
import com.yszln.android.androidkit.core.model.DeviceToolWindowKey
import com.yszln.android.androidkit.core.model.DeviceToolWindowTitleFormatter
import com.yszln.android.androidkit.core.service.*
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.device.model.ConnectionType
import com.yszln.android.androidkit.device.model.DeviceState
import com.yszln.android.androidkit.environment.service.SdkToolLocator
import com.yszln.android.androidkit.filemanager.service.DeviceFileService
import com.yszln.android.androidkit.mirror.model.AndroidKeyCodes
import com.yszln.android.androidkit.mirror.model.MirrorConnectionStatus
import com.yszln.android.androidkit.mirror.model.MirrorQualityPreset
import com.yszln.android.androidkit.mirror.service.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.ServerSocket
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import kotlin.concurrent.thread
import kotlin.test.*

class DeviceMirrorServiceTest {

    @Test
    fun `extracts embedded MirrorAgent jar containing valid Android classes_dex`() {
        val jarFile = DeviceMirrorService.extractEmbeddedAgentJar()
        assertTrue(jarFile.isFile && jarFile.length() > 2048L, "Embedded agent JAR should exist and be non-trivial")

        ZipFile(jarFile).use { zip ->
            val dexEntry = zip.getEntry("classes.dex")
            assertNotNull(dexEntry, "Agent JAR must package classes.dex for Android app_process")
            val header = ByteArray(4)
            zip.getInputStream(dexEntry).use { input ->
                assertEquals(4, input.read(header))
            }
            // Standard DEX magic starts with "dex\n"
            assertEquals("dex\n", String(header, Charsets.US_ASCII))
        }
    }

    @Test
    fun `maps ASCII, uppercase Shift, and Chinese characters accurately`() {
        val lower = MirrorKeyMapper.mapCharToAction('k')
        assertEquals(MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_A + ('k' - 'a'), 0), lower)

        val upper = MirrorKeyMapper.mapCharToAction('K')
        assertEquals(
            MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_A + ('K' - 'A'), AndroidKeyCodes.META_SHIFT_ON),
            upper
        )

        val chinese = MirrorKeyMapper.mapCharToAction('测')
        assertEquals(MappedKeyAction.PasteLiteralText("测"), chinese)
    }

    @Test
    fun `streams live JPEG frames and exchanges full-duplex touch, key, clipboard, and screen-power commands over ADB socket`() = runBlocking {
        val tempDir = Files.createTempDirectory("androidkit-mirror-test").toFile()
        val serverSocket = ServerSocket(0)
        val receivedCommands = CopyOnWriteArrayList<String>()

        // Generate a real 360x720 sample JPEG frame
        val sampleJpegBytes = ByteArrayOutputStream().also { baos ->
            val img = BufferedImage(360, 720, BufferedImage.TYPE_INT_RGB).apply {
                val g = createGraphics()
                g.color = Color(0x1E, 0x88, 0xE5)
                g.fillRect(0, 0, 360, 720)
                g.dispose()
            }
            ImageIO.write(img, "jpg", baos)
        }.toByteArray()

        val serverThread = thread(start = true, isDaemon = true) {
            serverSocket.accept().use { sock ->
                val dataIn = DataInputStream(sock.getInputStream())
                val rawOut = sock.getOutputStream()
                val dataOut = DataOutputStream(rawOut)

                // 1. ADB transport + localabstract negotiation
                val req1 = readSmartFrame(dataIn)
                assertEquals("host:transport:R58M4123ABC", req1)
                rawOut.write("OKAY".toByteArray(Charsets.US_ASCII))
                rawOut.flush()

                val req2 = readSmartFrame(dataIn)
                assertEquals("localabstract:akit_mirror_test01", req2)
                rawOut.write("OKAY".toByteArray(Charsets.US_ASCII))
                rawOut.flush()

                // 2. Send AKM1 handshake + 1 video frame + 1 clipboard packet + 1 warning packet
                dataOut.writeInt(MirrorProtocol.MAGIC_HEADER)
                dataOut.writeInt(35) // Android 15
                dataOut.writeByte(MirrorProtocol.PACKET_FRAME.toInt())
                dataOut.writeInt(1080)
                dataOut.writeInt(2400)
                dataOut.writeInt(360)
                dataOut.writeInt(720)
                dataOut.writeInt(0)
                dataOut.writeInt(sampleJpegBytes.size)
                dataOut.write(sampleJpegBytes)

                val clipUtf8 = "来自真机的验证码 839201".toByteArray(Charsets.UTF_8)
                dataOut.writeByte(MirrorProtocol.PACKET_CLIPBOARD.toInt())
                dataOut.writeInt(clipUtf8.size)
                dataOut.write(clipUtf8)

                val warnUtf8 = "模拟点击需开启安全设置".toByteArray(Charsets.UTF_8)
                dataOut.writeByte(MirrorProtocol.PACKET_WARNING.toInt())
                dataOut.writeInt(1)
                dataOut.writeInt(warnUtf8.size)
                dataOut.write(warnUtf8)
                dataOut.flush()

                // 3. Read outgoing control commands from desktop until ScreenPower(2) restore on close
                while (true) {
                    val cmdType = try {
                        dataIn.readByte()
                    } catch (_: Exception) {
                        break
                    }
                    when (cmdType) {
                        MirrorProtocol.CMD_TOUCH -> {
                            val action = dataIn.readByte().toInt()
                            val nx = dataIn.readFloat()
                            val ny = dataIn.readFloat()
                            receivedCommands.add(String.format(java.util.Locale.US, "TOUCH:%d:%.2f,%.2f", action, nx, ny))
                        }
                        MirrorProtocol.CMD_KEY -> {
                            val action = dataIn.readByte().toInt()
                            val keyCode = dataIn.readInt()
                            val meta = dataIn.readInt()
                            receivedCommands.add("KEY:$action:$keyCode:$meta")
                        }
                        MirrorProtocol.CMD_SET_CLIPBOARD -> {
                            val paste = dataIn.readBoolean()
                            val len = dataIn.readInt()
                            val buf = ByteArray(len)
                            dataIn.readFully(buf)
                            receivedCommands.add("CLIP:$paste:${String(buf, Charsets.UTF_8)}")
                        }
                        MirrorProtocol.CMD_SCREEN_POWER -> {
                            val mode = dataIn.readByte().toInt()
                            receivedCommands.add("POWER:$mode")
                            if (mode == 2) break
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
            var receivedDeviceClipboard: String? = null

            val mirrorService = DeviceMirrorService(
                toolLocator = locator,
                executor = noopExecutor,
                logBus = logBus,
                serverHostOverride = "127.0.0.1",
                serverPortOverride = serverSocket.localPort,
                skipAgentProcessSpawn = true
            ).apply {
                onDeviceClipboardReceived = { receivedDeviceClipboard = it }
            }

            mirrorService.startSession(
                deviceSerial = "R58M4123ABC",
                preset = MirrorQualityPreset.BALANCED_720P,
                fixedSocketNameForTest = "akit_mirror_test01"
            )

            withTimeout(5_000L) {
                while (mirrorService.currentFrame.value == null ||
                    receivedDeviceClipboard == null ||
                    mirrorService.warningMessage.value == null
                ) {
                    delay(25L)
                }
            }

            assertEquals(MirrorConnectionStatus.STREAMING, mirrorService.status.value)
            val frame = assertNotNull(mirrorService.currentFrame.value)
            assertEquals(1080, frame.logicalWidth)
            assertEquals(2400, frame.logicalHeight)
            assertEquals(360, frame.bitmap.width)
            assertEquals(720, frame.bitmap.height)
            assertEquals("来自真机的验证码 839201", receivedDeviceClipboard)
            assertEquals("模拟点击需开启安全设置", mirrorService.warningMessage.value)

            // Send touch, Home key, Chinese clipboard paste, and turn screen off
            mirrorService.sendCommand(MirrorCommand.Touch(AndroidKeyCodes.TOUCH_DOWN, 0.50f, 0.25f))
            mirrorService.sendCommand(MirrorCommand.Key(AndroidKeyCodes.ACTION_CLICK, AndroidKeyCodes.KEYCODE_HOME, 0))
            mirrorService.sendCommand(MirrorCommand.SetClipboard("你好AndroidKit", pasteImmediately = true))
            mirrorService.sendCommand(MirrorCommand.ScreenPower(0))

            withTimeout(3_000L) {
                while (receivedCommands.size < 4) delay(20L)
            }

            // Stopping session must automatically restore ScreenPower(2) since screen was turned off
            mirrorService.dispose()
            serverThread.join(3_000L)

            assertTrue(receivedCommands.any { it.startsWith("TOUCH:0:0.50,0.25") })
            assertTrue(receivedCommands.contains("KEY:2:${AndroidKeyCodes.KEYCODE_HOME}:0"))
            assertTrue(receivedCommands.contains("CLIP:true:你好AndroidKit"))
            assertTrue(receivedCommands.contains("POWER:0"))
            assertEquals("POWER:2", receivedCommands.last())

            // Verify Mirror window uniqueness & title formatting
            val phone = AdbDevice("R58M4123ABC", DeviceState.ONLINE, ConnectionType.WIRED, marketingName = "Xiaomi 14 Pro")
            assertEquals(
                "【Xiaomi 14 Pro (R58M4123ABC)】真机控制",
                DeviceToolWindowTitleFormatter.formatWindowTitle(phone, phone, DeviceToolType.MIRROR)
            )
            val windowController = ToolWindowController(
                toolLocator = locator,
                processExecutor = noopExecutor,
                fileService = DeviceFileService(locator, noopExecutor, logBus),
                logBus = logBus,
                mainNotifications = NotificationCenter(),
                autoStartOnOpen = false
            )
            assertTrue(windowController.openOrFocus(phone, DeviceToolType.MIRROR))
            assertTrue(windowController.openOrFocus(phone, DeviceToolType.LOGCAT))
            assertFalse(windowController.openOrFocus(phone, DeviceToolType.MIRROR))
            assertEquals(2, windowController.sessions.value.size)
            assertEquals(
                1L,
                windowController.sessions.value.first { it.key == DeviceToolWindowKey(phone.serial, DeviceToolType.MIRROR) }.focusRequestToken
            )
            windowController.closeAll()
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
}
