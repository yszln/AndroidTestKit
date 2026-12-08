package com.yszln.android.androidkit.mirror.service

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

sealed interface MirrorIncomingPacket {
    data class FramePacket(
        val logicalWidth: Int,
        val logicalHeight: Int,
        val streamWidth: Int,
        val streamHeight: Int,
        val rotation: Int,
        val jpegBytes: ByteArray
    ) : MirrorIncomingPacket

    data class ClipboardPacket(val text: String) : MirrorIncomingPacket

    data class WarningPacket(val code: Int, val message: String) : MirrorIncomingPacket
}

sealed interface MirrorCommand {
    data class Touch(val action: Int, val normX: Float, val normY: Float) : MirrorCommand
    data class Key(val action: Int, val keyCode: Int, val metaState: Int = 0) : MirrorCommand
    data class Scroll(val normX: Float, val normY: Float, val hScroll: Float, val vScroll: Float) : MirrorCommand
    data class SetClipboard(val text: String, val pasteImmediately: Boolean) : MirrorCommand
    data object GetClipboard : MirrorCommand
    data class StatusBar(val mode: Int) : MirrorCommand
    data class Rotate(val mode: Int) : MirrorCommand
    data class VideoConfig(val maxDimension: Int, val jpegQuality: Int, val maxFps: Int) : MirrorCommand
    data class ScreenPower(val mode: Int) : MirrorCommand
    data object PingRefresh : MirrorCommand
}

object MirrorProtocol {
    const val MAGIC_HEADER = 0x414B4D31 // "AKM1"

    const val PACKET_FRAME: Byte = 1
    const val PACKET_CLIPBOARD: Byte = 2
    const val PACKET_WARNING: Byte = 3

    const val CMD_TOUCH: Byte = 1
    const val CMD_KEY: Byte = 2
    const val CMD_SCROLL: Byte = 3
    const val CMD_SET_CLIPBOARD: Byte = 4
    const val CMD_GET_CLIPBOARD: Byte = 5
    const val CMD_STATUS_BAR: Byte = 6
    const val CMD_ROTATE: Byte = 7
    const val CMD_VIDEO_CONFIG: Byte = 8
    const val CMD_SCREEN_POWER: Byte = 9
    const val CMD_PING_REFRESH: Byte = 10

    const val MAX_FRAME_BYTES = 12 * 1024 * 1024
    const val MAX_TEXT_BYTES = 1 * 1024 * 1024

    fun readHandshake(dataIn: DataInputStream): Int {
        val magic = dataIn.readInt()
        if (magic != MAGIC_HEADER) {
            throw IOException("非法的镜像握手协议头: 0x${magic.toString(16)}")
        }
        return dataIn.readInt() // device sdkInt
    }

    fun readNextPacket(dataIn: DataInputStream): MirrorIncomingPacket {
        return when (val type = dataIn.readByte()) {
            PACKET_FRAME -> {
                val logicalW = dataIn.readInt()
                val logicalH = dataIn.readInt()
                val streamW = dataIn.readInt()
                val streamH = dataIn.readInt()
                val rotation = dataIn.readInt()
                val len = dataIn.readInt()
                if (len <= 0 || len > MAX_FRAME_BYTES) {
                    throw IOException("异常的视频帧长度: $len")
                }
                val bytes = ByteArray(len)
                dataIn.readFully(bytes)
                MirrorIncomingPacket.FramePacket(
                    logicalWidth = logicalW,
                    logicalHeight = logicalH,
                    streamWidth = streamW,
                    streamHeight = streamH,
                    rotation = rotation,
                    jpegBytes = bytes
                )
            }

            PACKET_CLIPBOARD -> {
                val len = dataIn.readInt().coerceIn(0, MAX_TEXT_BYTES)
                val bytes = ByteArray(len)
                dataIn.readFully(bytes)
                MirrorIncomingPacket.ClipboardPacket(String(bytes, Charsets.UTF_8))
            }

            PACKET_WARNING -> {
                val code = dataIn.readInt()
                val len = dataIn.readInt().coerceIn(0, MAX_TEXT_BYTES)
                val bytes = ByteArray(len)
                dataIn.readFully(bytes)
                MirrorIncomingPacket.WarningPacket(code, String(bytes, Charsets.UTF_8))
            }

            else -> throw IOException("未知的数据包类型: $type")
        }
    }

    fun writeCommand(dataOut: DataOutputStream, cmd: MirrorCommand) {
        when (cmd) {
            is MirrorCommand.Touch -> {
                dataOut.writeByte(CMD_TOUCH.toInt())
                dataOut.writeByte(cmd.action)
                dataOut.writeFloat(cmd.normX)
                dataOut.writeFloat(cmd.normY)
            }

            is MirrorCommand.Key -> {
                dataOut.writeByte(CMD_KEY.toInt())
                dataOut.writeByte(cmd.action)
                dataOut.writeInt(cmd.keyCode)
                dataOut.writeInt(cmd.metaState)
            }

            is MirrorCommand.Scroll -> {
                dataOut.writeByte(CMD_SCROLL.toInt())
                dataOut.writeFloat(cmd.normX)
                dataOut.writeFloat(cmd.normY)
                dataOut.writeFloat(cmd.hScroll)
                dataOut.writeFloat(cmd.vScroll)
            }

            is MirrorCommand.SetClipboard -> {
                val utf8 = cmd.text.toByteArray(Charsets.UTF_8)
                dataOut.writeByte(CMD_SET_CLIPBOARD.toInt())
                dataOut.writeBoolean(cmd.pasteImmediately)
                dataOut.writeInt(utf8.size)
                dataOut.write(utf8)
            }

            MirrorCommand.GetClipboard -> {
                dataOut.writeByte(CMD_GET_CLIPBOARD.toInt())
            }

            is MirrorCommand.StatusBar -> {
                dataOut.writeByte(CMD_STATUS_BAR.toInt())
                dataOut.writeByte(cmd.mode)
            }

            is MirrorCommand.Rotate -> {
                dataOut.writeByte(CMD_ROTATE.toInt())
                dataOut.writeByte(cmd.mode)
            }

            is MirrorCommand.VideoConfig -> {
                dataOut.writeByte(CMD_VIDEO_CONFIG.toInt())
                dataOut.writeInt(cmd.maxDimension)
                dataOut.writeInt(cmd.jpegQuality)
                dataOut.writeInt(cmd.maxFps)
            }

            is MirrorCommand.ScreenPower -> {
                dataOut.writeByte(CMD_SCREEN_POWER.toInt())
                dataOut.writeByte(cmd.mode)
            }

            MirrorCommand.PingRefresh -> {
                dataOut.writeByte(CMD_PING_REFRESH.toInt())
            }
        }
        dataOut.flush()
    }
}
