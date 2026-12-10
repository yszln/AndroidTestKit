import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.CommandResult
import com.yszln.android.androidkit.core.service.ConfigRepository
import com.yszln.android.androidkit.core.service.NotificationCenter
import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.ios.model.IosDevice
import com.yszln.android.androidkit.ios.model.IosDeviceState
import com.yszln.android.androidkit.ios.model.IosLogLevel
import com.yszln.android.androidkit.ios.service.IosController
import com.yszln.android.androidkit.ios.service.IosDeviceService
import com.yszln.android.androidkit.ios.service.IosDriverChecker
import com.yszln.android.androidkit.ios.service.IosDriverStatus
import com.yszln.android.androidkit.ios.service.IosEnvironmentService
import com.yszln.android.androidkit.ios.service.IosOutputParser
import com.yszln.android.androidkit.ios.service.IosSyslogController
import com.yszln.android.androidkit.ios.service.IosToolLocator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.net.ServerSocket
import java.nio.file.Files
import java.util.Collections
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val LOCKDOWN_JSON = """{
  "DeviceName": "Darren 的 iPhone", "ProductType": "iPhone15,2", "ProductVersion": "17.4.1",
  "BuildVersion": "21E236", "DeviceClass": "iPhone", "SerialNumber": "F2LXXXX", "UniqueDeviceID": "00008110-AAAA"
}"""

private const val APPS_JSON = """{
  "com.apple.mobilesafari": {"CFBundleDisplayName": "Safari", "ApplicationType": "System", "CFBundleShortVersionString": "17.4"},
  "com.demo.zeta": {"CFBundleDisplayName": "Zeta", "ApplicationType": "User", "CFBundleShortVersionString": "1.2", "CFBundleVersion": "34"},
  "com.demo.alpha": {"CFBundleName": "Alpha", "ApplicationType": "User"}
}"""

private fun fakeToolsDir(): File {
    val dir = Files.createTempDirectory("androidkit-ios-test").toFile()
    File(dir, "python").mkdirs()
    File(dir, "python/python.exe").writeText("")
    File(dir, "python/Lib/site-packages/pymobiledevice3").mkdirs()
    File(dir, "python/Lib/site-packages/pymobiledevice3/__init__.py").writeText("")
    return dir
}

private class FakeIosExecutor(
    var onCommand: (List<String>) -> CommandResult = { CommandResult(0, "", "") }
) : ProcessExecutor {
    val commands: MutableList<List<String>> = Collections.synchronizedList(mutableListOf())

    override suspend fun execute(command: List<String>, workingDir: File?, timeoutMs: Long, onLine: ((String) -> Unit)?): CommandResult {
        commands.add(command)
        val result = onCommand(command)
        result.stdout.lines().filter { it.isNotBlank() }.forEach { onLine?.invoke(it) }
        return result
    }

    override suspend fun executeBinaryToFile(command: List<String>, outputFile: File, timeoutMs: Long): CommandResult =
        error("not used")
}

class IosSupportTest {

    @Test
    fun `parses usbmux udid list and tolerates noise or object entries`() {
        assertEquals(listOf("A1", "B2"), IosOutputParser.parseUdidList("""["A1", "B2", "A1"]"""))
        assertEquals(listOf("00008110-X"), IosOutputParser.parseUdidList("""log line
            [{"Identifier": "00008110-X", "DeviceName": "n"}]
            trailing"""))
        assertTrue(IosOutputParser.parseUdidList("").isEmpty())
        assertTrue(IosOutputParser.parseUdidList("not json").isEmpty())
    }

    @Test
    fun `maps lockdown values to a device with iOS and iPadOS names`() {
        val phone = IosOutputParser.parseDeviceInfo("U1", LOCKDOWN_JSON)!!
        assertEquals("Darren 的 iPhone", phone.displayName)
        assertEquals(17, phone.osMajor)
        assertEquals("iOS", phone.systemName)
        assertEquals("iOS 17.4.1 · iPhone15,2", phone.subtitle)
        assertEquals("iPadOS", phone.copy(deviceClass = "iPad").systemName)
        assertEquals("U2", IosDevice(udid = "U2").displayName)
        assertNull(IosOutputParser.parseDeviceInfo("U1", "garbage"))
    }

    @Test
    fun `parses battery level only inside 0 to 100`() {
        assertEquals(87, IosOutputParser.parseBatteryLevel("87\n"))
        assertNull(IosOutputParser.parseBatteryLevel("null"))
        assertNull(IosOutputParser.parseBatteryLevel("4096"))
    }

    @Test
    fun `parses app list with user apps first and name fallbacks`() {
        val apps = IosOutputParser.parseApps(APPS_JSON)
        assertEquals(listOf("Alpha", "Zeta", "Safari"), apps.map { it.name })
        val zeta = apps.first { it.bundleId == "com.demo.zeta" }
        assertEquals("1.2", zeta.version)
        assertEquals("34", zeta.build)
        assertFalse(apps.first { it.bundleId == "com.apple.mobilesafari" }.isUserApp)
    }

    @Test
    fun `parses syslog lines and keeps unknown lines raw`() {
        val line = "2026-12-10 16:04:37.123456+08:00 SpringBoard{SpringBoardFoundation}[123] <ERROR>: boom happened"
        val entry = IosOutputParser.parseSyslogLine(line)
        assertEquals("SpringBoard", entry.process)
        assertEquals("123", entry.pid)
        assertEquals(IosLogLevel.ERROR, entry.level)
        assertEquals("boom happened", entry.message)

        val plain = IosOutputParser.parseSyslogLine("2026-12-10 16:04:37 kernel[0] <NOTICE>: hello")
        assertEquals("kernel", plain.process)
        assertEquals(IosLogLevel.NOTICE, plain.level)

        val raw = IosOutputParser.parseSyslogLine("something unexpected")
        assertEquals(IosLogLevel.OTHER, raw.level)
        assertEquals("something unexpected", raw.message)
    }

    @Test
    fun `classifies trust problems and summarizes tracebacks`() {
        assertTrue(IosOutputParser.looksLikeTrustProblem("PairingDialogResponsePendingError"))
        assertTrue(IosOutputParser.looksLikeTrustProblem("device is PasswordProtected"))
        assertFalse(IosOutputParser.looksLikeTrustProblem("Failed to connect to usbmuxd socket"))
        val summary = IosOutputParser.summarizeError(
            "Traceback (most recent call last):\n  File \"x.py\", line 1\nNoDeviceConnectedError: no device\n"
        )
        assertEquals("NoDeviceConnectedError: no device", summary)
    }

    @Test
    fun `patches embedded python pth to enable site and site-packages`() {
        val patched = IosEnvironmentService.patchPthContent("python312.zip\r\n.\r\n\r\n# Uncomment to run site.main() automatically\r\n#import site\r\n")
        val lines = patched.lines().filter { it.isNotBlank() }
        assertTrue("import site" in lines)
        assertTrue("Lib\\site-packages" in lines)
        assertTrue("python312.zip" in lines)
        assertFalse("#import site" in lines)
        // 幂等
        assertEquals(patched, IosEnvironmentService.patchPthContent(patched))
    }

    @Test
    fun `unzip rejects entries that escape the target directory`() {
        val dir = Files.createTempDirectory("androidkit-zip-test").toFile()
        val zip = File(dir, "evil.zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("../escaped.txt"))
            z.write(1)
            z.closeEntry()
        }
        val target = File(dir, "out")
        assertFailsWith<IllegalArgumentException> { IosEnvironmentService.unzipSafely(zip, target) }
        assertFalse(File(dir, "escaped.txt").exists())

        val good = File(dir, "good.zip")
        ZipOutputStream(good.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("python.exe"))
            z.write(7)
            z.closeEntry()
        }
        IosEnvironmentService.unzipSafely(good, File(dir, "ok"))
        assertTrue(File(dir, "ok/python.exe").isFile)
    }

    @Test
    fun `driver checker reports ready when usbmux port is reachable`() = runBlocking<Unit> {
        ServerSocket(0).use { server ->
            val executor = FakeIosExecutor { CommandResult(1060, "", "") }
            assertEquals(IosDriverStatus.READY, IosDriverChecker(executor, "127.0.0.1", server.localPort).check())
        }
        val closedPort = ServerSocket(0).use { it.localPort }
        val notInstalled = FakeIosExecutor { CommandResult(1060, "", "service does not exist") }
        assertEquals(IosDriverStatus.NOT_INSTALLED, IosDriverChecker(notInstalled, "127.0.0.1", closedPort).check())
        val stopped = FakeIosExecutor { CommandResult(0, "SERVICE_NAME: Apple Mobile Device Service\n STATE : 1 STOPPED", "") }
        assertEquals(IosDriverStatus.SERVICE_STOPPED, IosDriverChecker(stopped, "127.0.0.1", closedPort).check())
    }

    @Test
    fun `device service reads info and battery with udid and utf8 flags`() = runBlocking<Unit> {
        val locator = IosToolLocator(fakeToolsDir())
        val executor = FakeIosExecutor { cmd ->
            when {
                "info" in cmd -> CommandResult(0, LOCKDOWN_JSON, "")
                "get" in cmd -> CommandResult(0, "87\n", "")
                else -> CommandResult(0, "", "")
            }
        }
        val device = IosDeviceService(locator, executor, LogBus()).readDevice("00008110-AAAA")
        assertEquals(IosDeviceState.READY, device.state)
        assertEquals(87, device.batteryLevel)
        val infoCmd = executor.commands.first { "info" in it }
        assertTrue(infoCmd.containsAll(listOf("-X", "utf8", "-u", "-m", "pymobiledevice3", "--no-color", "lockdown", "info")))
        assertEquals("00008110-AAAA", infoCmd[infoCmd.indexOf("--udid") + 1])
    }

    @Test
    fun `device service marks an unpaired device as untrusted instead of failing`() = runBlocking<Unit> {
        val executor = FakeIosExecutor { CommandResult(1, "", "PairingDialogResponsePendingError: user has not accepted") }
        val device = IosDeviceService(IosToolLocator(fakeToolsDir()), executor, LogBus()).readDevice("U1")
        assertEquals(IosDeviceState.UNTRUSTED, device.state)
        assertFalse(device.isOnline)
    }

    @Test
    fun `install only accepts existing ipa files`() = runBlocking<Unit> {
        val executor = FakeIosExecutor()
        val service = IosDeviceService(IosToolLocator(fakeToolsDir()), executor, LogBus())
        val dir = Files.createTempDirectory("androidkit-ipa").toFile()
        assertTrue(service.installIpa("U1", File(dir, "missing.ipa")).isFailure)
        val apk = File(dir, "app.apk").apply { writeText("x") }
        assertTrue(service.installIpa("U1", apk).isFailure)
        val ipa = File(dir, "app.ipa").apply { writeText("x") }
        assertTrue(service.installIpa("U1", ipa).isSuccess)
        assertEquals(1, executor.commands.size)
        assertTrue(executor.commands.single().containsAll(listOf("apps", "install", ipa.absolutePath)))
    }

    @Test
    fun `screenshot on iOS 17 uses userspace tunnel and mounts the developer image once on failure`() = runBlocking<Unit> {
        val dir = Files.createTempDirectory("androidkit-shot").toFile()
        val out = File(dir, "shot.png")
        var shotAttempts = 0
        val executor = FakeIosExecutor { cmd ->
            when {
                "screenshot" in cmd -> {
                    shotAttempts++
                    if (shotAttempts == 1) CommandResult(1, "", "InvalidServiceError: developer image not mounted")
                    else {
                        File(cmd[cmd.indexOf("screenshot") + 1]).writeBytes(byteArrayOf(1, 2, 3))
                        CommandResult(0, "", "")
                    }
                }
                else -> CommandResult(0, "", "")
            }
        }
        val service = IosDeviceService(IosToolLocator(fakeToolsDir()), executor, LogBus())
        val device = IosOutputParser.parseDeviceInfo("U1", LOCKDOWN_JSON)!!
        val result = service.screenshot(device, out)
        assertTrue(result.isSuccess, result.exceptionOrNull()?.message)
        assertEquals(3, executor.commands.size)
        assertTrue(executor.commands.all { "--userspace" in it })
        assertTrue("auto-mount" in executor.commands[1])

        // iOS 16 不需要隧道参数
        executor.commands.clear()
        shotAttempts = 1
        service.screenshot(device.copy(osVersion = "16.7"), out)
        assertTrue(executor.commands.none { "--userspace" in it })
    }

    @Test
    fun `controller lists devices, caches details and auto focuses when no Android device is online`() = runBlocking<Unit> {
        val tools = fakeToolsDir()
        val locator = IosToolLocator(tools)
        val executor = FakeIosExecutor { cmd ->
            when {
                "devices" in cmd -> CommandResult(0, """[{"udid":"00008110-AAAA","connection":"USB"}]""", "")
                "info" in cmd -> CommandResult(0, LOCKDOWN_JSON, "")
                "get" in cmd -> CommandResult(0, "55", "")
                "apps" in cmd -> CommandResult(0, APPS_JSON, "")
                else -> CommandResult(0, "", "")
            }
        }
        val config = ConfigRepository(Files.createTempDirectory("androidkit-ios-config").toFile())
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val controller = IosController(
                scope = scope,
                locator = locator,
                deviceService = IosDeviceService(locator, executor, LogBus()),
                envService = IosEnvironmentService(locator, IosDriverChecker(executor), executor, LogBus()),
                configRepository = config,
                notifications = NotificationCenter(),
                androidHasOnlineDevice = { false }
            )
            controller.refreshDevices(manual = false)
            val state = withTimeout(10_000) { controller.state.first { it.showWorkspace && it.apps.isNotEmpty() } }
            assertEquals("00008110-AAAA", state.activeUdid)
            assertEquals(55, state.activeDevice?.batteryLevel)
            assertEquals(3, state.apps.size)

            controller.refreshDevicesNow(manual = false)
            assertEquals(1, executor.commands.count { "info" in it }, "已成功的设备详情应被缓存，不重复拉起 Python")

            controller.blur()
            assertFalse(controller.state.value.showWorkspace)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `controller does not steal focus from an online Android device`() = runBlocking<Unit> {
        val locator = IosToolLocator(fakeToolsDir())
        val executor = FakeIosExecutor { cmd ->
            when {
                "devices" in cmd -> CommandResult(0, """[{"udid":"U1","connection":"Network"}]""", "")
                "info" in cmd -> CommandResult(0, LOCKDOWN_JSON, "")
                else -> CommandResult(0, "{}", "")
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val controller = IosController(
                scope = scope,
                locator = locator,
                deviceService = IosDeviceService(locator, executor, LogBus()),
                envService = IosEnvironmentService(locator, IosDriverChecker(executor), executor, LogBus()),
                configRepository = ConfigRepository(Files.createTempDirectory("androidkit-ios-config2").toFile()),
                notifications = NotificationCenter(),
                androidHasOnlineDevice = { true }
            )
            controller.refreshDevices(manual = false)
            val state = withTimeout(10_000) { controller.state.first { it.devices.isNotEmpty() && !it.isRefreshing } }
            assertFalse(state.focused)
            controller.focusDevice("U1")
            assertTrue(controller.state.value.showWorkspace)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `syslog controller keeps only the newest entries and filters case-insensitively`() = runBlocking<Unit> {
        val executor = FakeIosExecutor()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val controller = IosSyslogController(
                scope = scope,
                service = IosDeviceService(IosToolLocator(fakeToolsDir()), executor, LogBus()),
                notifications = NotificationCenter(),
                maxEntries = 3
            )
            controller.appendLines(listOf("l1", "l2 SpringBoard", "l3", "l4 springboard"))
            assertEquals(listOf("l2 SpringBoard", "l3", "l4 springboard"), controller.state.value.entries.map { it.raw })
            controller.setFilter("SPRINGBOARD")
            assertEquals(2, controller.state.value.visibleEntries.size)
            controller.clear()
            assertTrue(controller.state.value.entries.isEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `syslog streaming batches lines from the process`() = runBlocking<Unit> {
        val executor = FakeIosExecutor { cmd ->
            if ("syslog" in cmd) CommandResult(0, "2026-12-10 16:04:37 app[1] <INFO>: one\n2026-12-10 16:04:38 app[1] <INFO>: two\n", "")
            else CommandResult(0, "", "")
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val controller = IosSyslogController(
                scope = scope,
                service = IosDeviceService(IosToolLocator(fakeToolsDir()), executor, LogBus()),
                notifications = NotificationCenter(),
                flushIntervalMs = 10L
            )
            controller.start("U1")
            val state = withTimeout(10_000) { controller.state.first { it.entries.size == 2 } }
            assertEquals(listOf("one", "two"), state.entries.map { it.message })
            assertTrue(executor.commands.single { "syslog" in it }.containsAll(listOf("syslog", "live", "--udid", "U1")))
        } finally {
            scope.cancel()
        }
    }
}
