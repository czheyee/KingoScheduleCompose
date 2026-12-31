package com.kingoschedule.app

import com.kingoschedule.app.device.IlifeDispenserAck
import com.kingoschedule.app.device.IlifeFrameDecoder
import com.kingoschedule.app.device.IlifeHex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IlifeFramesTest {

    @Test
    fun frameDecoder_splitsMtAndHalvesFrames() {
        val body = """{"code":0}""".toByteArray()
        val header = byteArrayOf(0x5A, 0xA5.toByte(), 0x04, 0x00, body.size.toByte())
        val frame = header + body + byteArrayOf(0x00, 0x00)
        val (firstFrames, firstRest) = IlifeFrameDecoder.feed(frame.copyOfRange(0, 3))
        assertTrue(firstFrames.isEmpty())
        assertEquals(3, firstRest.size)

        val (frames, rest) = IlifeFrameDecoder.feed(firstRest + frame.copyOfRange(3, frame.size) + frame)
        assertTrue(rest.isEmpty())
        assertEquals(2, frames.size)
        assertTrue(frames.all { it.type == 4 })
        assertEquals(body.size, frames[0].length)
        assertEquals(17, frames[0].raw.size)
    }

    @Test
    fun ackParserReadsCodeAndFmv() {
        assertEquals(4, IlifeHex.parse("5aa5 00 0A").size)
        val frame = IlifeFrameDecoder.Frame(
            type = 4,
            length = 0,
            body = """{"code":0,"status":1,"fmv":323}""".toByteArray(),
            raw = byteArrayOf()
        )
        val ack = IlifeDispenserAck.parse(frame)
        assertTrue(ack != null && ack.success)
        assertFalse(ack!!.inUse)
        assertEquals(323, ack.fmv)
    }
}
