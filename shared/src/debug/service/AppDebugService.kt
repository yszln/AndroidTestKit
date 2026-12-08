package com.yszln.android.androidkit.debug.service

import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.filemanager.service.RemotePathParser.shellSingleQuote
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.w3c.dom.Element

internal enum class DebugDataKind(val label: String, val directory: String) {
    PREFERENCES("SharedPreferences", "shared_prefs"),
    DATABASE("SQLite", "databases"),
    FILES("私有文件", "files")
}

internal data class DebugAppData(val serial: String, val packageName: String, val files: Map<DebugDataKind, List<String>>)
internal data class DebugTable(val columns: List<String>, val rows: List<List<String>>, val hasMore: Boolean = false)
internal data class DebugDatabase(val tables: List<String>, val selectedTable: String?, val data: DebugTable?)

internal class AppDebugService(private val requireAdb: () -> String, private val executor: ProcessExecutor) {
    suspend fun listApps(serial: String): List<String> {
        val result = executor.execute(listOf(requireAdb(), "-s", serial, "shell", "pm list packages -3"), timeoutMs = 10_000)
        check(result.isSuccess) { "无法读取设备应用列表" }
        return result.stdout.lineSequence().filter { it.startsWith("package:") }
            .map { it.removePrefix("package:").trim() }.filter(packagePattern::matches).distinct().sorted().toList()
    }

    suspend fun inspect(serial: String, packageName: String): DebugAppData {
        require(packagePattern.matches(packageName)) { "请输入有效的应用包名" }
        val access = executor.execute(adb(serial, "run-as $packageName id"), timeoutMs = 10_000)
        check(access.isSuccess) { "无法读取此应用的私有数据。请确认应用已安装且允许调试。\n${access.combinedOutput.take(300)}" }
        val files = DebugDataKind.entries.associateWith { kind ->
            val directory = kind.directory
            val script = "if [ -d $directory ]; then find $directory -maxdepth 1 -type f -print; fi"
            val result = executor.execute(
                adb(serial, "run-as $packageName sh -c ${shellSingleQuote(script)}"), timeoutMs = 10_000
            )
            check(result.isSuccess) { "无法列出 $directory 中的文件" }
            result.stdout.lineSequence().filter { it.startsWith("$directory/") }
                .map { it.removePrefix("$directory/") }
                .filter { it.isNotBlank() && it != "." && it != ".." && '/' !in it }
                .filter {
                    when (kind) {
                        DebugDataKind.PREFERENCES -> it.endsWith(".xml", ignoreCase = true)
                        DebugDataKind.DATABASE -> listOf("-wal", "-shm", "-journal").none(it::endsWith)
                        DebugDataKind.FILES -> it.substringAfterLast('.', "").lowercase() in textExtensions
                    }
                }.distinct().sorted().toList()
        }
        return DebugAppData(serial, packageName, files)
    }

    suspend fun readText(app: DebugAppData, kind: DebugDataKind, file: String): DebugTable = withContext(Dispatchers.IO) {
        require(kind != DebugDataKind.DATABASE)
        withSnapshot(app, kind, file) { snapshot ->
            if (kind == DebugDataKind.PREFERENCES) {
                parsePreferences(snapshot.readBytes())
            } else {
                val rows = snapshot.useLines { lines -> lines.take(501).map { listOf(it.take(2000)) }.toList() }
                DebugTable(listOf("内容"), rows.take(500), rows.size > 500)
            }
        }
    }

    suspend fun readDatabase(app: DebugAppData, file: String, table: String? = null, page: Int = 0): DebugDatabase =
        withContext(Dispatchers.IO) {
            withSnapshot(app, DebugDataKind.DATABASE, file) { snapshot ->
                readSqlite(snapshot, table, page)
            }
        }

    private suspend fun <T> withSnapshot(
        app: DebugAppData,
        kind: DebugDataKind,
        file: String,
        read: (File) -> T
    ): T {
        require(file in app.files[kind].orEmpty())
        val tempDir = Files.createTempDirectory("androidkit-debug-").toFile()
        try {
            val local = tempDir.resolve("snapshot")
            val remote = "${kind.directory}/$file"
            val limit = if (kind == DebugDataKind.DATABASE) 128 * 1024 * 1024 else 1024 * 1024
            copy(app, remote, local, limit)
            if (kind == DebugDataKind.DATABASE) {
                for (suffix in listOf("-wal", "-journal")) {
                    val sidecar = "$remote$suffix"
                    val probe = executor.execute(
                        adb(app.serial, "run-as ${app.packageName} sh -c ${shellSingleQuote("if [ -f ${shellSingleQuote(sidecar)} ]; then echo present; fi")}"),
                        timeoutMs = 10_000
                    )
                    check(probe.isSuccess) { "无法检查 SQLite 辅助文件" }
                    if (probe.stdout.trim() == "present") copy(app, sidecar, tempDir.resolve("snapshot$suffix"), limit)
                }
            }
            return read(local)
        } finally {
            tempDir.listFiles()?.forEach { it.delete() }
            tempDir.delete()
        }
    }

    private suspend fun copy(app: DebugAppData, path: String, target: File, limit: Int) {
        val read = "run-as ${app.packageName} head -c ${limit + 1} ${shellSingleQuote(path)}"
        val result = executor.executeBinaryToFile(adb(app.serial, read, "shell", "-T"), target, 30_000)
        check(result.isSuccess) { "读取私有文件失败" }
        check(target.length() <= limit) { "文件超过 ${limit / (1024 * 1024)} MB，无法预览" }
    }

    private fun adb(serial: String, command: String, vararg shell: String): List<String> =
        listOf(requireAdb(), "-s", serial) + shell.toList().ifEmpty { listOf("shell") } + command
}

private val packagePattern = Regex("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)*")
private val textExtensions = setOf("txt", "json", "xml", "csv", "log", "properties", "ini")

internal fun parsePreferences(xml: ByteArray): DebugTable {
    val factory = DocumentBuilderFactory.newInstance().apply {
        setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "")
        setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
    }
    val root = factory.newDocumentBuilder().parse(ByteArrayInputStream(xml)).documentElement
    check(root.tagName == "map") { "此文件不是 SharedPreferences XML" }
    val nodes = root.childNodes
    val entries = (0 until nodes.length).asSequence().mapNotNull { nodes.item(it) as? Element }.take(501).toList()
    val rows = entries.take(500).map { element ->
        val value = when (element.tagName) {
            "string" -> element.textContent
            "set" -> element.getElementsByTagName("string").let { strings ->
                (0 until strings.length).joinToString("\n") { strings.item(it).textContent }
            }
            "null" -> "NULL"
            else -> element.getAttribute("value")
        }
        listOf(element.getAttribute("name"), element.tagName, value.take(4000))
    }
    return DebugTable(listOf("键", "类型", "值"), rows, entries.size > 500)
}

internal fun readSqlite(file: File, requestedTable: String?, page: Int): DebugDatabase {
    require(page >= 0)
    Class.forName("org.sqlite.JDBC")
    DriverManager.getConnection("jdbc:sqlite:${file.toURI()}?mode=rw").use { connection ->
        connection.createStatement().use { statement ->
            statement.execute("PRAGMA trusted_schema=OFF")
            statement.execute("PRAGMA query_only=ON")
            val tables = statement.executeQuery("SELECT name FROM pragma_table_list WHERE schema = 'main' AND type = 'table' AND name NOT GLOB 'sqlite_*' ORDER BY name").use { rows ->
                buildList { while (rows.next()) add(rows.getString(1)) }
            }
            val table = requestedTable ?: tables.firstOrNull()
            if (table == null) return DebugDatabase(tables, null, null)
            check(table in tables) { "数据表已变化，请重新打开数据库" }
            val quotedTable = "\"${table.replace("\"", "\"\"")}\""
            val data = statement.executeQuery("SELECT * FROM main.$quotedTable LIMIT 101 OFFSET ${page.toLong() * 100}").use { result ->
                val columns = (1..result.metaData.columnCount).map(result.metaData::getColumnLabel)
                val rows = buildList {
                    while (size < 101 && result.next()) {
                        add(columns.indices.map { index ->
                            when (val value = result.getObject(index + 1)) {
                                null -> "NULL"
                                is ByteArray -> "BLOB (${value.size} 字节)"
                                else -> value.toString().take(4000)
                            }
                        })
                    }
                }
                DebugTable(columns, rows.take(100), rows.size > 100)
            }
            return DebugDatabase(tables, table, data)
        }
    }
}
