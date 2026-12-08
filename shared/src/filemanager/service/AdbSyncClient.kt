package com.yszln.android.androidkit.filemanager.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.filemanager.model.DeviceFileEntry
import com.yszln.android.androidkit.filemanager.model.DeviceFileType
import com.yszln.android.androidkit.filemanager.service.AdbSyncProtocol.ID_DATA
import com.yszln.android.androidkit.filemanager.service.AdbSyncProtocol.ID_DENT
import com.yszln.android.androidkit.filemanager.service.AdbSyncProtocol.ID_DONE
import com.yszln.android.androidkit.filemanager.service.AdbSyncProtocol.ID_FAIL
import com.yszln.android.androidkit.filemanager.service.AdbSyncProtocol.ID_LIST
import com.yszln.android.androidkit.filemanager.service.AdbSyncProtocol.ID_OKAY
import com.yszln.android.androidkit.filemanager.service.AdbSyncProtocol.ID_RECV
import com.yszln.android.androidkit.filemanager.service.AdbSyncProtocol.ID_SEND
import com.yszln.android.androidkit.filemanager.service.AdbSyncProtocol.ID_STAT
import com.yszln.android.androidkit.filemanager.service.AdbSyncProtocol.SYNC_DATA_MAX
import com.yszln.android.androidkit.filemanager.service.AdbSyncProtocol.S_IFREG
import com.yszln.android.androidkit.environment.service.SdkToolLocator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

class AdbSyncClient(
    private val toolLocator: SdkToolLocator,
    private val executor: ProcessExecutor,
    private val logBus: LogBus,
    serverHostOverride: String? = null,
    serverPortOverride: Int? = null
) {
    private val serverHost: String = serverHostOverride
        ?: System.getenv("ADB_SERVER_SOCKET")?.substringAfter("tcp:", "")?.substringBefore(":", "")
            ?.takeIf { it.isNotBlank() } ?: "127.0.0.1"

    private val serverPort: Int = serverPortOverride
        ?: System.getenv("ANDROID_ADB_SERVER_PORT")?.toIntOrNull()
        ?: System.getenv("ADB_SERVER_SOCKET")?.substringAfterLast(":", "")?.toIntOrNull()
        ?: 5037

    private suspend fun openDeviceSocket(serial: String, timeoutMs: Int = 15_000): Socket {
        var socket = tryConnectServer(timeoutMs)
        if (socket == null) {
            val adb = toolLocator.resolveAdbExecutable() ?: error("未找到 adb 可执行文件，无法启动 ADB 服务")
            executor.execute(listOf(adb, "start-server"), timeoutMs = 12_000L)
            socket = tryConnectServer(timeoutMs) ?: error("无法连接本机 ADB Server ($serverHost:$serverPort)")
        }
        try {
            AdbSyncProtocol.sendSmartRequest(socket.getOutputStream(), socket.getInputStream(), "host:transport:$serial")
            return socket
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw e
        }
    }

    private fun tryConnectServer(timeoutMs: Int): Socket? = runCatching {
        Socket().apply {
            tcpNoDelay = true
            soTimeout = timeoutMs
            connect(InetSocketAddress(serverHost, serverPort), 4_000)
        }
    }.getOrNull()

    private suspend fun <T> withSyncSession(
        serial: String,
        timeoutMs: Int = 30_000,
        block: (DataInputStream, OutputStream) -> T
    ): T = withContext(Dispatchers.IO) {
        openDeviceSocket(serial, timeoutMs).use { socket ->
            val dataIn = DataInputStream(socket.getInputStream())
            val output = socket.getOutputStream()
            AdbSyncProtocol.sendSmartRequest(output, dataIn, "sync:")
            block(dataIn, output)
        }
    }

    suspend fun listDirectoryViaSync(serial: String, remoteDirPath: String): List<DeviceFileEntry> {
        val normDir = RemotePathParser.normalizeRemotePath(remoteDirPath)
        logBus.info("ADB-Sync", "[$serial] SYNC LIST $normDir")

        return withSyncSession(serial, timeoutMs = 20_000) { dataIn, output ->
            AdbSyncProtocol.sendSyncPacket(output, ID_LIST, normDir.toByteArray(Charsets.UTF_8))
            val rawItems = mutableListOf<AdbSyncProtocol.RawDentEntry>()

            while (true) {
                when (val id = AdbSyncProtocol.readAsciiId(dataIn)) {
                    ID_DENT -> {
                        val mode = AdbSyncProtocol.readLittleEndianInt(dataIn)
                        val size = AdbSyncProtocol.readLittleEndianInt(dataIn).toLong() and 0xFFFFFFFFL
                        val mtime = AdbSyncProtocol.readLittleEndianInt(dataIn).toLong() and 0xFFFFFFFFL
                        val nameLen = AdbSyncProtocol.readLittleEndianInt(dataIn)
                        if (nameLen < 0 || nameLen > 4096) error("ADB Sync 文件名长度非法 ($nameLen)")
                        val nameBytes = ByteArray(nameLen)
                        dataIn.readFully(nameBytes)
                        val name = String(nameBytes, Charsets.UTF_8)
                        if (name != "." && name != "..") rawItems.add(AdbSyncProtocol.RawDentEntry(name, mode, size, mtime))
                    }
                    ID_DONE -> {
                        dataIn.readFully(ByteArray(16))
                        break
                    }
                    ID_FAIL -> error("ADB Sync LIST 失败: ${readSyncFailReason(dataIn)}")
                    else -> error("未知 ADB Sync 标识: $id")
                }
            }

            rawItems.map { raw ->
                val fullPath = RemotePathParser.joinRemotePath(normDir, raw.name)
                val baseType = AdbSyncProtocol.modeToFileType(raw.mode)
                var effectiveSize = raw.size
                var symlinkPointsToDir = false

                if (baseType == DeviceFileType.SYMLINK) {
                    val stat = statInternal(dataIn, output, fullPath)
                    if (stat != null && stat.mode != 0) {
                        val targetType = AdbSyncProtocol.modeToFileType(stat.mode)
                        symlinkPointsToDir = (targetType == DeviceFileType.DIRECTORY)
                        if (targetType == DeviceFileType.FILE) effectiveSize = stat.size
                    } else {
                        symlinkPointsToDir = true
                    }
                }

                DeviceFileEntry(
                    name = raw.name,
                    fullPath = fullPath,
                    type = baseType,
                    sizeBytes = if (baseType == DeviceFileType.DIRECTORY || symlinkPointsToDir) null else effectiveSize,
                    permissions = AdbSyncProtocol.formatPosixMode(raw.mode),
                    modifiedTime = AdbSyncProtocol.formatEpochSeconds(raw.mtime),
                    symlinkTarget = if (baseType == DeviceFileType.SYMLINK) {
                        if (symlinkPointsToDir) "(软链接目录)" else "(软链接文件)"
                    } else null,
                    pointsToDirectory = baseType == DeviceFileType.DIRECTORY || symlinkPointsToDir
                )
            }.sortedWith(
                compareByDescending<DeviceFileEntry> { it.isDirectoryLike }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            )
        }
    }

    private fun statInternal(dataIn: DataInputStream, output: OutputStream, remotePath: String): AdbSyncProtocol.StatResult? =
        runCatching {
            AdbSyncProtocol.sendSyncPacket(output, ID_STAT, remotePath.toByteArray(Charsets.UTF_8))
            if (AdbSyncProtocol.readAsciiId(dataIn) != ID_STAT) return null
            val mode = AdbSyncProtocol.readLittleEndianInt(dataIn)
            val size = AdbSyncProtocol.readLittleEndianInt(dataIn).toLong() and 0xFFFFFFFFL
            val mtime = AdbSyncProtocol.readLittleEndianInt(dataIn).toLong() and 0xFFFFFFFFL
            AdbSyncProtocol.StatResult(mode, size, mtime)
        }.getOrNull()

    suspend fun pullFileViaSync(
        serial: String,
        remoteFilePath: String,
        localDestFile: File,
        expectedSize: Long? = null,
        onProgressBytes: (Long, Long?) -> Unit = { _, _ -> }
    ) {
        logBus.info("ADB-Sync", "[$serial] SYNC RECV $remoteFilePath -> ${localDestFile.absolutePath}")
        localDestFile.parentFile?.mkdirs()

        withSyncSession(serial, timeoutMs = 120_000) { dataIn, output ->
            AdbSyncProtocol.sendSyncPacket(output, ID_RECV, remoteFilePath.toByteArray(Charsets.UTF_8))
            var totalReceived = 0L
            localDestFile.outputStream().buffered(SYNC_DATA_MAX).use { fileOut ->
                val chunkBuf = ByteArray(SYNC_DATA_MAX)
                while (true) {
                    when (val id = AdbSyncProtocol.readAsciiId(dataIn)) {
                        ID_DATA -> {
                            var rem = AdbSyncProtocol.readLittleEndianInt(dataIn)
                            while (rem > 0) {
                                val r = dataIn.read(chunkBuf, 0, minOf(rem, chunkBuf.size))
                                if (r < 0) throw EOFException("ADB Sync RECV 连接中断")
                                fileOut.write(chunkBuf, 0, r)
                                rem -= r; totalReceived += r
                            }
                            onProgressBytes(totalReceived, expectedSize)
                        }
                        ID_DONE -> { AdbSyncProtocol.readLittleEndianInt(dataIn); break }
                        ID_FAIL -> error("ADB Sync 下载失败: ${readSyncFailReason(dataIn)}")
                        else -> error("ADB Sync RECV 收到未知帧: $id")
                    }
                }
            }
        }
        logBus.success("ADB-Sync", "下载完成: ${localDestFile.name}")
    }

    suspend fun readPreviewBytesViaSync(serial: String, remoteFilePath: String, maxBytes: Int = 128 * 1024): ByteArray {
        logBus.info("ADB-Sync", "[$serial] SYNC RECV (预览) $remoteFilePath")
        return withSyncSession(serial, timeoutMs = 20_000) { dataIn, output ->
            AdbSyncProtocol.sendSyncPacket(output, ID_RECV, remoteFilePath.toByteArray(Charsets.UTF_8))
            val bos = ByteArrayOutputStream()
            val chunkBuf = ByteArray(32 * 1024)
            while (bos.size() < maxBytes) {
                when (val id = AdbSyncProtocol.readAsciiId(dataIn)) {
                    ID_DATA -> {
                        var rem = AdbSyncProtocol.readLittleEndianInt(dataIn)
                        while (rem > 0) {
                            val r = dataIn.read(chunkBuf, 0, minOf(rem, chunkBuf.size))
                            if (r < 0) throw EOFException("ADB Sync RECV 中断")
                            val space = maxBytes - bos.size()
                            if (space > 0) bos.write(chunkBuf, 0, minOf(r, space))
                            rem -= r
                        }
                        if (bos.size() >= maxBytes) break
                    }
                    ID_DONE -> { AdbSyncProtocol.readLittleEndianInt(dataIn); break }
                    ID_FAIL -> error("ADB Sync 预览失败: ${readSyncFailReason(dataIn)}")
                    else -> error("ADB Sync RECV 未知帧: $id")
                }
            }
            bos.toByteArray()
        }
    }

    suspend fun pushFileViaSync(
        serial: String,
        localFile: File,
        remoteDestFilePath: String,
        posixPermissions: Int = 0b110_110_100,
        onProgressBytes: (Long, Long) -> Unit = { _, _ -> }
    ) {
        require(localFile.isFile) { "本地文件不存在: ${localFile.absolutePath}" }
        val totalSize = localFile.length()
        logBus.info("ADB-Sync", "[$serial] SYNC SEND ${localFile.name} ($totalSize B) -> $remoteDestFilePath")

        withSyncSession(serial, timeoutMs = 180_000) { dataIn, output ->
            val sendSpec = "$remoteDestFilePath,${S_IFREG or (posixPermissions and 0x0FFF)}"
            AdbSyncProtocol.sendSyncPacket(output, ID_SEND, sendSpec.toByteArray(Charsets.UTF_8))

            var sent = 0L
            val chunkBuf = ByteArray(SYNC_DATA_MAX)
            localFile.inputStream().buffered(SYNC_DATA_MAX).use { fileIn ->
                while (true) {
                    val readCount = fileIn.read(chunkBuf)
                    if (readCount <= 0) break
                    AdbSyncProtocol.sendSyncDataChunk(output, chunkBuf, readCount)
                    sent += readCount
                    onProgressBytes(sent, totalSize)
                }
            }

            AdbSyncProtocol.sendSyncDone(output, (localFile.lastModified() / 1000L).toInt())
            output.flush()

            when (val respId = AdbSyncProtocol.readAsciiId(dataIn)) {
                ID_OKAY -> AdbSyncProtocol.readLittleEndianInt(dataIn)
                ID_FAIL -> error("ADB Sync 上传失败: ${readSyncFailReason(dataIn)}")
                else -> error("ADB Sync SEND 收到未知状态: $respId")
            }
        }
        logBus.success("ADB-Sync", "上传完成: $remoteDestFilePath")
    }

    suspend fun runShellViaSocket(serial: String, shellCommand: String, timeoutMs: Int = 15_000): String =
        withContext(Dispatchers.IO) {
            openDeviceSocket(serial, timeoutMs).use { socket ->
                val input: InputStream = socket.getInputStream()
                AdbSyncProtocol.sendSmartRequest(socket.getOutputStream(), input, "shell:$shellCommand")
                input.bufferedReader(Charsets.UTF_8).readText()
            }
        }

    private fun readSyncFailReason(dataIn: DataInputStream): String {
        val len = AdbSyncProtocol.readLittleEndianInt(dataIn).coerceIn(0, 8192)
        val bytes = ByteArray(len)
        dataIn.readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }
}
