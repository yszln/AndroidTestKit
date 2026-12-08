package com.yszln.android.androidkit.filemanager.service

import com.yszln.android.androidkit.filemanager.model.DeviceFileType
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object AdbSyncProtocol {
    const val ID_LIST = "LIST"
    const val ID_DENT = "DENT"
    const val ID_STAT = "STAT"
    const val ID_SEND = "SEND"
    const val ID_RECV = "RECV"
    const val ID_DATA = "DATA"
    const val ID_DONE = "DONE"
    const val ID_OKAY = "OKAY"
    const val ID_FAIL = "FAIL"

    const val SYNC_DATA_MAX = 64 * 1024

    private const val S_IFMT = 0xF000
    const val S_IFDIR = 0x4000
    const val S_IFREG = 0x8000
    const val S_IFLNK = 0xA000

    private val TIME_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault())

    data class RawDentEntry(val name: String, val mode: Int, val size: Long, val mtime: Long)
    data class StatResult(val mode: Int, val size: Long, val mtime: Long)

    fun encodeSmartRequest(payload: String): ByteArray {
        val body = payload.toByteArray(Charsets.UTF_8)
        val prefix = String.format("%04x", body.size).toByteArray(Charsets.US_ASCII)
        return prefix + body
    }

    fun sendSmartRequest(output: OutputStream, input: InputStream, payload: String) {
        output.write(encodeSmartRequest(payload))
        output.flush()

        val dataIn = DataInputStream(input)
        val statusBytes = ByteArray(4)
        dataIn.readFully(statusBytes)
        val status = String(statusBytes, Charsets.US_ASCII)
        if (status == ID_OKAY) return
        if (status == ID_FAIL) {
            val lenHex = ByteArray(4)
            dataIn.readFully(lenHex)
            val len = String(lenHex, Charsets.US_ASCII).toIntOrNull(16)?.coerceIn(0, 8192) ?: 0
            val reason = ByteArray(len)
            dataIn.readFully(reason)
            error("ADB 协议请求失败 ($payload): ${String(reason, Charsets.UTF_8)}")
        }
        error("未知 ADB Server 响应状态: $status")
    }

    fun sendSyncPacket(output: OutputStream, id: String, payload: ByteArray) {
        val header = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        header.put(id.toByteArray(Charsets.US_ASCII), 0, 4)
        header.putInt(payload.size)
        output.write(header.array())
        if (payload.isNotEmpty()) output.write(payload)
        output.flush()
    }

    fun sendSyncDataChunk(output: OutputStream, data: ByteArray, length: Int) {
        val header = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        header.put(ID_DATA.toByteArray(Charsets.US_ASCII), 0, 4)
        header.putInt(length)
        output.write(header.array())
        output.write(data, 0, length)
    }

    fun sendSyncDone(output: OutputStream, mtimeSeconds: Int) {
        val header = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        header.put(ID_DONE.toByteArray(Charsets.US_ASCII), 0, 4)
        header.putInt(mtimeSeconds)
        output.write(header.array())
    }

    fun readAsciiId(dataIn: DataInputStream): String {
        val buf = ByteArray(4)
        dataIn.readFully(buf)
        return String(buf, Charsets.US_ASCII)
    }

    fun readLittleEndianInt(dataIn: DataInputStream): Int {
        val buf = ByteArray(4)
        dataIn.readFully(buf)
        return ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN).int
    }

    fun modeToFileType(mode: Int): DeviceFileType = when (mode and S_IFMT) {
        S_IFDIR -> DeviceFileType.DIRECTORY
        S_IFREG -> DeviceFileType.FILE
        S_IFLNK -> DeviceFileType.SYMLINK
        else -> DeviceFileType.OTHER
    }

    fun formatPosixMode(mode: Int): String {
        val typeChar = when (mode and S_IFMT) {
            S_IFDIR -> 'd'; S_IFLNK -> 'l'; S_IFREG -> '-'
            0x2000 -> 'c'; 0x6000 -> 'b'; 0x1000 -> 'p'; 0xC000 -> 's'
            else -> '?'
        }
        val chars = CharArray(10)
        chars[0] = typeChar
        val flags = intArrayOf(0x0100, 0x0080, 0x0040, 0x0020, 0x0010, 0x0008, 0x0004, 0x0002, 0x0001)
        val symbols = charArrayOf('r', 'w', 'x', 'r', 'w', 'x', 'r', 'w', 'x')
        for (i in flags.indices) chars[i + 1] = if ((mode and flags[i]) != 0) symbols[i] else '-'
        return String(chars)
    }

    fun formatEpochSeconds(epochSec: Long): String {
        if (epochSec <= 0L) return "-"
        return runCatching { TIME_FORMATTER.format(Instant.ofEpochSecond(epochSec)) }.getOrDefault("-")
    }
}
