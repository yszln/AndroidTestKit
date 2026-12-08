package com.yszln.android.androidkit

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.CommandResult
import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.debug.service.AppDebugService
import com.yszln.android.androidkit.debug.service.DebugDataKind
import com.yszln.android.androidkit.debug.service.parsePreferences
import com.yszln.android.androidkit.debug.service.readSqlite
import com.yszln.android.androidkit.device.service.DeviceCommand
import com.yszln.android.androidkit.device.service.DeviceCommandService
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class DeviceManagementTest {
    @Test
    fun `runs device commands only for the requested serial and checks run-as first`() = runBlocking {
        val commands = mutableListOf<List<String>>()
        val executor = object : ProcessExecutor {
            override suspend fun execute(command: List<String>, workingDir: File?, timeoutMs: Long, onLine: ((String) -> Unit)?): CommandResult {
                commands.add(command)
                return when {
                    command.last().endsWith(" id") -> CommandResult(1, "", "package not debuggable")
                    else -> CommandResult(0, "level: 75", "")
                }
            }

            override suspend fun executeBinaryToFile(command: List<String>, outputFile: File, timeoutMs: Long): CommandResult =
                error("Private data must be gated by run-as")
        }
        val deviceCommands = DeviceCommandService({ "adb" }, executor, LogBus())
        assertEquals("level: 75", deviceCommands.execute("device-1", DeviceCommand.BATTERY))
        val debug = AppDebugService({ "adb" }, executor)
        assertFails { debug.inspect("device-2", "example.app") }
        assertFails { debug.inspect("device-2", "example.app; getprop") }
        assertEquals(
            listOf(listOf("adb", "-s", "device-1", "shell", "dumpsys", "battery"), listOf("adb", "-s", "device-2", "shell", "run-as example.app id")),
            commands
        )
    }

    @Test
    fun `reads preferences types and values`() {
        val xml = """<map><int name="count" value="4"/><string name="label">A &amp; B</string><set name="tags"><string>a</string><string>b</string></set></map>"""
        val table = parsePreferences(xml.toByteArray())
        assertEquals(listOf(listOf("count", "int", "4"), listOf("label", "string", "A & B"), listOf("tags", "set", "a\nb")), table.rows)
    }

    @Test
    fun `loads preference files from a debuggable app using binary ADB output`() = runBlocking {
        val executor = object : ProcessExecutor {
            override suspend fun execute(command: List<String>, workingDir: File?, timeoutMs: Long, onLine: ((String) -> Unit)?): CommandResult {
                val output = when {
                    command.last().endsWith(" id") -> "uid=10000"
                    "find shared_prefs" in command.last() -> "shared_prefs/settings.xml\n"
                    else -> ""
                }
                return CommandResult(0, output, "")
            }

            override suspend fun executeBinaryToFile(command: List<String>, outputFile: File, timeoutMs: Long): CommandResult {
                assertEquals(listOf("adb", "-s", "serial", "shell", "-T"), command.dropLast(1))
                assertTrue(command.last().endsWith("'shared_prefs/settings.xml'"))
                outputFile.writeText("""<map><boolean name="enabled" value="true"/></map>""")
                return CommandResult(0, "", "")
            }
        }
        val debug = AppDebugService({ "adb" }, executor)
        val app = debug.inspect("serial", "example.app")
        assertEquals(listOf(listOf("enabled", "boolean", "true")), debug.readText(app, DebugDataKind.PREFERENCES, "settings.xml").rows)
    }

    @Test
    fun `reads quoted SQLite table names and pages without treating blobs as text`() {
        val db = Files.createTempFile("androidkit-db-test-", ".db").toFile()
        try {
            Class.forName("org.sqlite.JDBC")
            DriverManager.getConnection("jdbc:sqlite:${db.absolutePath}").use { connection ->
                connection.createStatement().use {
                    it.executeUpdate("""CREATE TABLE "test "" table" (id INTEGER PRIMARY KEY, payload BLOB)""")
                    it.executeUpdate("""WITH RECURSIVE n(x) AS (SELECT 1 UNION ALL SELECT x + 1 FROM n WHERE x < 102) INSERT INTO "test "" table" SELECT x, X'0102' FROM n""")
                }
            }
            val first = checkNotNull(readSqlite(db, null, 0).data)
            assertTrue(first.hasMore)
            assertEquals(100, first.rows.size)
            val next = checkNotNull(readSqlite(db, "test \" table", 1).data)
            assertFalse(next.hasMore)
            assertEquals(listOf("101", "BLOB (2 字节)"), next.rows.first())
        } finally {
            db.delete()
        }
    }
}
