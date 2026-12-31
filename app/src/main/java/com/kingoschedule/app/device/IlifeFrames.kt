package com.kingoschedule.app.device

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** 慧生活 798 饮水机 BLE 帧协议纯逻辑（5A A5 / type / len(BE) / body）。 */
object IlifeHex {
    private val HEX_DIGITS = "0123456789ABCDEF".toCharArray()

    fun parse(hex: String): ByteArray {
        val compact = hex.replace(Regex("[^0-9a-fA-F]"), "")
        if (compact.length % 2 != 0) throw IllegalArgumentException("奇数长度 hex: $hex")
        return ByteArray(compact.length / 2) { i ->
            ((Character.digit(compact[i * 2], 16) shl 4) + Character.digit(compact[i * 2 + 1], 16)).toByte()
        }
    }

    fun bytesToHex(bytes: ByteArray, from: Int = 0, to: Int = bytes.size): String {
        val sb = StringBuilder((to - from) * 2)
        for (i in from until to) {
            val v = bytes[i].toInt() and 0xFF
            sb.append(HEX_DIGITS[v ushr 4]).append(HEX_DIGITS[v and 0x0F])
        }
        return sb.toString()
    }
}

/**
 * `5A A5 | type(1) | len(2, BE) | ... | tail` 粘包/半包解码。
 * 帧总长 = len + 7；type == 4 的正文是 JSON。
 */
object IlifeFrameDecoder {
    private const val HEAD0 = 0x5A
    private const val HEAD1 = 0xA5
    private const val MIN_TAIL = 7

    data class Frame(
        val type: Int,
        val length: Int,
        val body: ByteArray,
        val raw: ByteArray
    ) {
        val bodyText: String get() = body.toString(Charsets.UTF_8).trim()
    }

    fun feed(buf: ByteArray): Pair<List<Frame>, ByteArray> {
        val frames = mutableListOf<Frame>()
        var rest = buf
        while (true) {
            val index = indexOfHead(rest)
            if (index < 0) return frames to ByteArray(0)
            rest = rest.copyOfRange(index, rest.size)
            if (rest.size < 5) return frames to rest
            val length = ((rest[3].toInt() and 0xFF) shl 8) or (rest[4].toInt() and 0xFF)
            val total = length + MIN_TAIL
            if (rest.size < total) return frames to rest
            val raw = rest.copyOfRange(0, total)
            frames += Frame(
                type = rest[2].toInt() and 0xFF,
                length = length,
                body = raw.copyOfRange(minOf(8, raw.size), raw.size),
                raw = raw
            )
            rest = rest.copyOfRange(total, rest.size)
        }
    }

    private fun indexOfHead(buf: ByteArray): Int {
        for (i in 0 until buf.size - 1) {
            if (buf[i].toInt() and 0xFF == HEAD0 && buf[i + 1].toInt() and 0xFF == HEAD1) return i
        }
        return -1
    }
}

/** 设备应答 JSON：code 0 成功 / -2 使用中 / 其它失败。 */
object IlifeDispenserAck {
    const val CODE_OK = 0
    const val CODE_IN_USE = -2
    const val FMV_THRESHOLD = 322

    data class Ack(
        val code: Int,
        val status: Int?,
        val fmv: Int?,
        val raw: String
    ) {
        val success: Boolean get() = code == CODE_OK
        val inUse: Boolean get() = code == CODE_IN_USE
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(frame: IlifeFrameDecoder.Frame): Ack? {
        if (frame.type != 4) return null
        return parseJson(frame.bodyText)
    }

    fun parseJson(text: String): Ack? = runCatching {
        val obj = json.parseToJsonElement(text) as? JsonObject ?: return null
        fun int(key: String): Int? = (obj[key] as? JsonPrimitive)?.intOrNull
        Ack(
            code = int("code") ?: Int.MIN_VALUE,
            status = int("status"),
            fmv = int("fmv"),
            raw = text
        )
    }.getOrNull()
}
