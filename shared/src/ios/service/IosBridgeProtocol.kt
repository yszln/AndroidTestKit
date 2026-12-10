package com.yszln.android.androidkit.ios.service

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yszln.android.androidkit.ios.model.IosBridgeEvent
import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream

/**
 * 屏幕桥（ios_bridge.py）的二进制协议：重复的 `[1 字节类型][4 字节大端长度][负载]`。
 * 类型 `F` = JPEG 帧，类型 `E` = UTF-8 JSON 事件。
 */
object IosBridgeProtocol {
    const val TYPE_FRAME = 'F'.code
    const val TYPE_EVENT = 'E'.code
    private const val MAX_PAYLOAD = 64 * 1024 * 1024

    /** 持续读取直到流结束；遇到未知类型或超长负载视为协议损坏并抛出异常。 */
    fun readLoop(input: InputStream, onFrame: (ByteArray) -> Unit, onEvent: (IosBridgeEvent) -> Unit) {
        val data = DataInputStream(input.buffered(64 * 1024))
        while (true) {
            val type = try {
                data.readUnsignedByte()
            } catch (_: EOFException) {
                return
            }
            val length = data.readInt()
            if (length < 0 || length > MAX_PAYLOAD) throw java.io.IOException("屏幕桥协议异常：负载长度 $length")
            val payload = ByteArray(length)
            data.readFully(payload)
            when (type) {
                TYPE_FRAME -> onFrame(payload)
                TYPE_EVENT -> parseEvent(String(payload, Charsets.UTF_8))?.let(onEvent)
                else -> throw java.io.IOException("屏幕桥协议异常：未知类型 $type")
            }
        }
    }

    fun parseEvent(json: String): IosBridgeEvent? {
        val obj = runCatching { JsonParser.parseString(json) as? JsonObject }.getOrNull() ?: return null
        fun str(key: String) = obj.get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        return IosBridgeEvent(
            event = str("event"),
            code = str("code"),
            command = str("command"),
            message = str("message"),
            mode = str("mode"),
            wda = obj.get("wda")?.takeIf { it.isJsonPrimitive }?.asBoolean,
            state = str("state"),
            path = str("path"),
            frames = obj.get("frames")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0,
            fatal = obj.get("fatal")?.takeIf { it.isJsonPrimitive }?.asBoolean ?: false
        )
    }

    /** 构造发往桥的 JSON 指令行。 */
    fun command(name: String, vararg fields: Pair<String, Any>): String {
        val obj = JsonObject()
        obj.addProperty("cmd", name)
        fields.forEach { (key, value) ->
            when (value) {
                is Number -> obj.addProperty(key, value)
                is Boolean -> obj.addProperty(key, value)
                else -> obj.addProperty(key, value.toString())
            }
        }
        return obj.toString()
    }
}
