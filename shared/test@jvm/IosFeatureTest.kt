import androidx.compose.ui.graphics.ImageBitmap
import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.CommandResult
import com.yszln.android.androidkit.core.service.NotificationCenter
import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.ios.model.IosConnection
import com.yszln.android.androidkit.ios.model.IosDevice
import com.yszln.android.androidkit.ios.model.IosFileDomain
import com.yszln.android.androidkit.ios.service.IosBridgeProtocol
import com.yszln.android.androidkit.ios.service.IosDeviceService
import com.yszln.android.androidkit.ios.service.IosFileController
import com.yszln.android.androidkit.ios.service.IosMirrorController
import com.yszln.android.androidkit.ios.service.IosOutputParser
import com.yszln.android.androidkit.ios.service.IosProcessHandle
import com.yszln.android.androidkit.ios.service.IosProcessLauncher
import com.yszln.android.androidkit.ios.service.IosToolLocator
import com.yszln.android.androidkit.ios.service.IosToolsController
import com.yszln.android.androidkit.ios.service.JvmIosProcessLauncher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.nio.file.Files
import java.util.Collections
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private fun toolsDir(): File {
    val dir = Files.createTempDirectory("androidkit-ios-feature").toFile()
    File(dir, "python/Lib/site-packages/pymobiledevice3").mkdirs()
    File(dir, "python/python.exe").writeText("")
    File(dir, "python/Lib/site-packages/pymobiledevice3/__init__.py").writeText("")
    return dir
}

private fun message(type: Char, payload: ByteArray): ByteArray {
    val out = ByteArrayOutputStream()
    DataOutputStream(out).apply { writeByte(type.code); writeInt(payload.size); write(payload) }
    return out.toByteArray()
}

/** 假子进程：stdout 由测试通过管道写入，stdin 写入的行被记录。 */
private class FakeHandle : IosProcessHandle {
    private val pipeIn = PipedInputStream(1 shl 20)
    val pipeOut = PipedOutputStream(pipeIn)
    val lines: MutableList<String> = Collections.synchronizedList(mutableListOf())
    @Volatile var closed = false
    var stderr = ""
    override val stdout: InputStream get() = pipeIn
    override val isAlive: Boolean get() = !closed
    override fun writeLine(line: String) { lines.add(line) }
    override fun stderrTail(): String = stderr
    override fun close(graceMs: Long) { closed = true; runCatching { pipeOut.close() } }
}

private class FakeExecutor(var handler: (List<String>) -> CommandResult = { CommandResult(0, "", "") }) : ProcessExecutor {
    val commands: MutableList<List<String>> = Collections.synchronizedList(mutableListOf())
    override suspend fun execute(command: List<String>, workingDir: File?, timeoutMs: Long, onLine: ((String) -> Unit)?): CommandResult {
        commands.add(command)
        return handler(command)
    }
    override suspend fun executeBinaryToFile(command: List<String>, outputFile: File, timeoutMs: Long): CommandResult = error("unused")
}

class IosFeatureTest {

    @Test
    fun `parses device list preferring wired connection and tolerating junk`() {
        val parsed = IosOutputParser.parseDeviceList(
            """[{"udid":"A","connection":"Network"},{"udid":"A","connection":"USB"},{"udid":"B","connection":"Network"},{"nope":1},"x"]"""
        )
        assertEquals(listOf("A" to IosConnection.USB, "B" to IosConnection.WIFI), parsed)
        assertTrue(IosOutputParser.parseDeviceList("[]").isEmpty())
    }

    @Test
    fun `parses file listings, text preview, processes and flat json`() {
        val files = IosOutputParser.parseFileList(
            """{"path":"/","entries":[{"name":"DCIM","isDir":true,"isLink":false,"size":0,"mtime":"2026-01-02T03:04:05"},{"name":"a.txt","isDir":false,"size":12,"mtime":""}]}"""
        )
        assertEquals(listOf("DCIM", "a.txt"), files.map { it.name })
        assertTrue(files[0].isDir)
        assertEquals("2026-01-02 03:04:05", files[0].mtime)
        assertEquals(12L, files[1].size)

        assertEquals("你好" to true, IosOutputParser.parseCat("""{"path":"/x","truncated":true,"text":"你好"}"""))

        val procs = IosOutputParser.parseProcesses("""{"123":{"ProcessName":"SpringBoard"},"45":{"ProcessName":"backboardd"},"x":{}}""")
        assertEquals(listOf("backboardd" to 45, "SpringBoard" to 123), procs.map { it.name to it.pid })

        assertEquals(mapOf("CycleCount" to "312", "IsCharging" to "true"), IosOutputParser.parseFlatJson("""{"CycleCount":312,"IsCharging":true,"Nested":{"a":1}}"""))
    }

    @Test
    fun `bridge protocol reads frames and events and rejects corrupt streams`() {
        val frame = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)
        val stream = message('F', frame) +
            message('E', """{"event":"ready","mode":"dvt","wda":true}""".toByteArray()) +
            message('E', """{"event":"error","code":"command","command":"tap","message":"boom"}""".toByteArray())
        val frames = mutableListOf<ByteArray>()
        val events = mutableListOf<com.yszln.android.androidkit.ios.model.IosBridgeEvent>()
        IosBridgeProtocol.readLoop(ByteArrayInputStream(stream), { frames.add(it) }, { events.add(it) })
        assertEquals(1, frames.size)
        assertTrue(frames[0].contentEquals(frame))
        assertEquals(listOf("ready", "error"), events.map { it.event })
        assertEquals(true, events[0].wda)
        assertEquals("tap", events[1].command)

        assertFailsWith<java.io.IOException> { IosBridgeProtocol.readLoop(ByteArrayInputStream(message('Z', ByteArray(1))), {}, {}) }
        assertFailsWith<java.io.IOException> {
            IosBridgeProtocol.readLoop(ByteArrayInputStream(byteArrayOf('F'.code.toByte(), 0x7F, 0, 0, 0)), {}, {})
        }
        assertEquals("""{"cmd":"tap","x":0.5,"y":0.25}""", IosBridgeProtocol.command("tap", "x" to 0.5, "y" to 0.25))
    }

    @Test
    fun `bundled python scripts are extracted and kept in sync`() {
        val locator = IosToolLocator(toolsDir())
        val bridge = locator.script("ios_bridge.py")
        val tools = locator.script("ios_tools.py")
        assertTrue(bridge.readText().contains("def emit"))
        assertTrue(tools.readText().contains("def cmd_fs"))
        bridge.writeText("tampered")
        assertTrue(locator.script("ios_bridge.py").readText().contains("def emit"), "被改动的脚本应被还原")
        assertTrue(locator.toolsCommand("devices").containsAll(listOf("-X", "utf8", "-u", tools.absolutePath, "devices")))
    }

    @Test
    fun `file operations build the right tool commands and surface friendly errors`() = runBlocking<Unit> {
        val locator = IosToolLocator(toolsDir())
        val executor = FakeExecutor { cmd ->
            when {
                "ls" in cmd -> CommandResult(0, """{"path":"/DCIM","entries":[{"name":"100APPLE","isDir":true,"size":0,"mtime":""}]}""", "")
                "rm" in cmd && "--bundle" in cmd -> CommandResult(1, "", "InstallationLookupFailed: no")
                else -> CommandResult(0, """{"ok":true}""", "")
            }
        }
        val service = IosDeviceService(locator, executor, LogBus())
        val entries = service.fsList("U1", IosFileDomain.MEDIA, "", "/DCIM").getOrThrow()
        assertEquals("100APPLE", entries.single().name)
        val ls = executor.commands.single()
        assertEquals(listOf("fs", "--udid", "U1", "--domain", "media", "ls", "/DCIM"), ls.takeLast(7))

        assertTrue(service.fsMkdir("U1", IosFileDomain.APP_DOCS, "com.demo", "/Documents/new").isSuccess)
        val mkdir = executor.commands.last()
        assertEquals(listOf("--domain", "appdocs", "--bundle", "com.demo", "mkdir", "/Documents/new"), mkdir.takeLast(6))

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val notes = NotificationCenter()
            val controller = IosFileController(scope, service, notes) { "U1" }
            controller.setDomain(IosFileDomain.APP)
            controller.openApp("com.demo")
            withTimeout(10_000) { controller.state.first { !it.isLoading && it.bundleId == "com.demo" } }
            controller.delete(com.yszln.android.androidkit.ios.model.IosFileEntry("x", false))
            val banner = withTimeout(10_000) { notes.banner.first { it != null } }
            assertTrue(banner!!.message.contains("开发签名"), banner.message)
            assertTrue(banner.isError)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `file controller joins paths and navigates up`() = runBlocking<Unit> {
        val locator = IosToolLocator(toolsDir())
        val executor = FakeExecutor { CommandResult(0, """{"path":"/","entries":[]}""", "") }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val c = IosFileController(scope, IosDeviceService(locator, executor, LogBus()), NotificationCenter()) { "U1" }
            assertEquals("/a", c.join("/", "a"))
            assertEquals("/a/b", c.join("/a", "b"))
            c.navigate("/DCIM/100APPLE")
            withTimeout(10_000) { c.state.first { it.path == "/DCIM/100APPLE" && !it.isLoading } }
            assertEquals(listOf("根目录" to "/", "DCIM" to "/DCIM", "100APPLE" to "/DCIM/100APPLE"), c.state.value.breadcrumbs)
            c.goUp()
            withTimeout(10_000) { c.state.first { it.path == "/DCIM" && !it.isLoading } }
            c.goUp(); c.goUp()
            withTimeout(10_000) { c.state.first { it.path == "/" && !it.isLoading } }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `mirror controller decodes frames, tracks wda and only forwards control when wda is available`() = runBlocking<Unit> {
        val locator = IosToolLocator(toolsDir())
        val handle = FakeHandle()
        val launched = mutableListOf<List<String>>()
        val launcher = IosProcessLauncher { cmd -> launched.add(cmd); handle }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val notes = NotificationCenter()
        try {
            val mirror = IosMirrorController(
                scope = scope, launcher = launcher, locator = locator,
                deviceService = IosDeviceService(locator, FakeExecutor(), LogBus()),
                notifications = notes, logBus = LogBus(),
                decode = { ImageBitmap(40, 80) }
            )
            val device = IosDevice(udid = "00008110-AAAA", osVersion = "17.4", name = "iPhone")
            mirror.start(device)
            assertTrue(launched.single().containsAll(listOf("--udid", "00008110-AAAA", "--fps", "8", "--scale", "0.5")))
            assertTrue(launched.single().any { it.endsWith("ios_bridge.py") })

            // 没有 WDA：控制被拒绝且不写入桥
            mirror.tap(0.5, 0.5)
            assertTrue(handle.lines.none { it.contains("\"tap\"") })
            assertTrue(notes.banner.value?.isError == true)

            handle.pipeOut.write(message('F', byteArrayOf(1, 2, 3)))
            handle.pipeOut.write(message('E', """{"event":"ready","mode":"dvt","wda":true}""".toByteArray()))
            handle.pipeOut.flush()
            val s = withTimeout(10_000) { mirror.state.first { it.wdaAvailable && it.frameWidth == 40 } }
            assertEquals("dvt", s.mode)
            assertNotNull(mirror.frame.value)

            mirror.tap(0.5, 0.25)
            mirror.swipe(0.5, 0.7, 0.5, 0.3)
            mirror.pressButton("home")
            mirror.setQuality(5, 100)
            assertEquals(
                listOf(
                    """{"cmd":"tap","x":0.5,"y":0.25}""",
                    """{"cmd":"swipe","x1":0.5,"y1":0.7,"x2":0.5,"y2":0.3,"duration":0.25}""",
                    """{"cmd":"press","name":"home"}""",
                    """{"cmd":"set","fps":5,"scale":1.0}"""
                ),
                handle.lines.toList()
            )

            // 开发者服务不可用：只提示，等待自动挂载后桥自行重试
            handle.pipeOut.write(message('E', """{"event":"error","code":"dvt","message":"开发者截图服务不可用"}""".toByteArray()))
            handle.pipeOut.flush()
            withTimeout(10_000) { mirror.state.first { it.error?.contains("开发者截图服务不可用") == true } }

            mirror.stop()
            assertTrue(handle.lines.last().contains("\"quit\""))
            assertEquals(null, mirror.frame.value)
        } finally {
            handle.close()
            scope.cancel()
        }
    }

    @Test
    fun `tools controller holds location simulation until stopped and reports startup failures`() = runBlocking<Unit> {
        val locator = IosToolLocator(toolsDir())
        val good = FakeHandle()
        val bad = FakeHandle().apply { stderr = "DeveloperModeIsNotEnabledError: enable developer mode" }
        val launches = mutableListOf<List<String>>()
        var next: FakeHandle = good
        val launcher = IosProcessLauncher { cmd -> launches.add(cmd); next }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val notes = NotificationCenter()
        try {
            val device = IosDevice(udid = "U1", osVersion = "17.4")
            val tools = IosToolsController(
                scope = scope, service = IosDeviceService(locator, FakeExecutor(), LogBus()), launcher = launcher, locator = locator,
                notifications = notes, deviceProvider = { device }
            )
            good.pipeOut.write("""{"ok": true, "state": "running"}""".toByteArray() + '\n'.code.toByte())
            good.pipeOut.flush()
            tools.startLocation(39.9087, 116.3975, "北京")
            withTimeout(10_000) { tools.state.first { it.locationRunning } }
            assertEquals("北京", tools.state.value.locationText)
            val cmd = launches.single()
            assertEquals(listOf("location", "--udid", "U1", "--lat", "39.9087", "--lon", "116.3975"), cmd.takeLast(7))

            tools.stopLocation()
            withTimeout(10_000) { tools.state.first { !it.locationRunning } }
            val waited = withTimeout(10_000) { while (good.lines.isEmpty()) delay(20); good.lines.toList() }
            assertEquals(listOf("quit"), waited)

            // 进程在就绪前就退出（例如未开启开发者模式）：不进入运行状态并提示原因
            bad.close()
            next = bad
            tools.startLocation(1.0, 2.0)
            val banner = withTimeout(10_000) { notes.banner.first { it?.message?.contains("DeveloperModeIsNotEnabledError") == true } }
            assertTrue(banner!!.isError)
            assertFalse(tools.state.value.locationRunning)

            tools.startLocation(120.0, 2.0)
            assertTrue(notes.banner.value!!.message.contains("超出范围"))
        } finally {
            scope.cancel()
        }
    }

    /** 端到端：真实的 ios_bridge.py（--fake 合成画面）经 Kotlin 协议解析器读取。仅在设置了 ANDROIDKIT_TEST_PYTHON 时运行。 */
    @Test
    fun `real bridge script streams frames and records in fake mode`() = runBlocking<Unit> {
        val python = System.getenv("ANDROIDKIT_TEST_PYTHON")?.let(::File)?.takeIf { it.isFile } ?: return@runBlocking
        val dir = toolsDir()
        val locator = IosToolLocator(dir)
        val script = locator.script("ios_bridge.py")
        val handle = JvmIosProcessLauncher().launch(listOf(python.absolutePath, "-X", "utf8", "-u", script.absolutePath, "--fake", "--fps", "10"))
        val frames = java.util.concurrent.atomic.AtomicInteger()
        val events = Collections.synchronizedList(mutableListOf<com.yszln.android.androidkit.ios.model.IosBridgeEvent>())
        val reader = Thread { runCatching { IosBridgeProtocol.readLoop(handle.stdout, { frames.incrementAndGet() }, { events.add(it) }) } }
        reader.start()
        try {
            val video = File(dir, "rec.mp4")
            handle.writeLine(IosBridgeProtocol.command("record_start", "path" to video.absolutePath, "fps" to 10))
            handle.writeLine(IosBridgeProtocol.command("tap", "x" to 0.5, "y" to 0.5))
            withTimeout(20_000) { while (frames.get() < 8) delay(50) }
            handle.writeLine(IosBridgeProtocol.command("record_stop"))
            withTimeout(20_000) { while (events.none { it.event == "record" && it.state == "stopped" }) delay(50) }
            assertTrue(events.any { it.event == "ready" && it.wda == true })
            assertTrue(events.any { it.event == "fake" })
            assertTrue(video.length() > 1000, "mp4 应已生成")
        } finally {
            handle.writeLine(IosBridgeProtocol.command("quit"))
            handle.close(5_000)
        }
    }
}
