import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.CommandResult
import com.yszln.android.androidkit.core.service.NotificationCenter
import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.device.model.ConnectionType
import com.yszln.android.androidkit.device.model.DeviceState
import com.yszln.android.androidkit.toolbox.service.ScreenRecordController
import com.yszln.android.androidkit.toolbox.service.ScreenRecordPhase
import com.yszln.android.androidkit.toolbox.service.ScreenRecordService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.file.Files
import java.util.Collections
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScreenRecordTest {
    @Test
    fun `records until stop signal then pulls the video and cleans the device`() = runBlocking<Unit> {
        val tempDir = Files.createTempDirectory("androidkit-record-test").toFile()
        val commands = Collections.synchronizedList(mutableListOf<List<String>>())
        val stopSignal = CompletableDeferred<Unit>()
        val executor = object : ProcessExecutor {
            override suspend fun execute(command: List<String>, workingDir: File?, timeoutMs: Long, onLine: ((String) -> Unit)?): CommandResult {
                commands.add(command)
                when {
                    "screenrecord" in command && "--time-limit" in command -> stopSignal.await()
                    "pkill" in command -> stopSignal.complete(Unit)
                    "pull" in command -> File(command[5]).writeBytes(ByteArray(2048) { 7 })
                }
                return CommandResult(0, "", "")
            }

            override suspend fun executeBinaryToFile(command: List<String>, outputFile: File, timeoutMs: Long): CommandResult =
                error("not used")
        }
        val notifications = NotificationCenter()
        val opened = Collections.synchronizedList(mutableListOf<File>())
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = ScreenRecordController(
            scope = scope,
            service = ScreenRecordService({ "adb" }, executor, LogBus()),
            notifications = notifications,
            outputDir = { tempDir },
            openFolder = { opened.add(it) },
            minStopDelayMs = 0L
        )
        val phone = AdbDevice(serial = "R58M4123ABC", state = DeviceState.ONLINE, connectionType = ConnectionType.WIRED)

        controller.toggle(phone)
        withTimeout(5_000) { controller.state.first { it.phase == ScreenRecordPhase.RECORDING && it.serial == phone.serial } }
        controller.toggle(phone)
        withTimeout(5_000) { controller.state.first { it.phase == ScreenRecordPhase.IDLE } }

        val video = tempDir.listFiles().orEmpty().single { it.extension == "mp4" }
        assertEquals(2048L, video.length())
        assertEquals(listOf(tempDir), opened.toList())
        assertEquals(
            listOf("screenrecord", "pkill", "pull", "rm"),
            commands.map { c -> listOf("pkill", "pull", "rm", "screenrecord").first { it in c } }
        )
        assertTrue(commands.all { it.take(3) == listOf("adb", "-s", phone.serial) })
        scope.cancel()
        tempDir.deleteRecursively()
    }
}
