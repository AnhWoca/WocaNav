package com.wocami.wocanav.protocol

import com.wocami.wocanav.protocol.NotificationProtocol.Reply
import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime

class NotificationProtocolTest {
    private val time = ZonedDateTime.parse("2026-12-20T09:08:07+07:00")
    private fun content(bytes: ByteArray): ProtoMessage {
        val cmd = ProtoMessage.parse(bytes)
        assertEquals(7L, cmd.long(1))
        assertEquals(0L, cmd.long(2))
        return cmd.message(9)!!.message(3)!!.message(1)!!
    }

    @Test fun normalMessageUsesLocalTimeAndUnsignedId() {
        val data = content(NotificationProtocol.message("com.zing.zalo", "Zalo", "Hà", "Chào 👋", time, -1, "k"))
        assertEquals(listOf("com.zing.zalo", "Zalo", "Hà", "", "Chào 👋", "20261220T090807"),
            (1..6).map { data.bytes(it)!!.decodeToString() })
        assertEquals(0xffff_ffffL, data.long(7))
        assertNull(data.long(8))
        assertEquals("k", data.bytes(12)!!.decodeToString())
        assertNull(data.long(13))
        val delete = XiaomiCommands.parse(NotificationProtocol.dismiss("com.zing.zalo", -1, "k"))!!
        assertEquals(1, delete.subtype)
        val ref = delete.message.message(9)!!.message(4)!!.message(1)!!
        assertEquals("com.zing.zalo", ref.bytes(2)!!.decodeToString())
        assertEquals("k", ref.bytes(4)!!.decodeToString())
        assertEquals(Reply.Dismiss(listOf(0xffff_ffffL)), NotificationProtocol.reply(delete))
    }

    @Test fun callHasDedicatedIdentityAndNoSmsReply() {
        val data = content(NotificationProtocol.incoming("Nguyễn Văn A", "+84901", time))
        assertEquals(listOf("phone", "phone", "Nguyễn Văn A", "", "+84901", "20261220T090807"),
            (1..6).map { data.bytes(it)!!.decodeToString() })
        assertEquals(0L, data.long(7))
        assertEquals(1L, data.long(8))
        assertEquals(0L, data.long(11))
        assertNull(data.bytes(12))
        assertEquals("080710014a0d220b0a090800120570686f6e65", NotificationProtocol.endCall().toHex())
    }

    private fun reply(hex: String) = NotificationProtocol.reply(XiaomiCommands.parse(hex.hexToBytes())!!)

    @Test fun controlsAreOnlyForTypeSevenAndSuccessfulCommands() {
        assertEquals(Reply.Reject, reply("08071002"))
        assertEquals(Reply.Mute, reply("08071005"))
        assertNull(reply("08141002"))
        assertEquals(Reply.Other, reply("08071002a00601"))
        assertEquals(Reply.Other, reply("080710024a0100"))
        assertEquals(Reply.Other, reply("0807100d"))
    }

    @Test fun optionalIconHandshake() {
        assertEquals(Reply.IconQuery("abc"), reply("080710104a088201050a03616263"))
        assertEquals(Reply.IconRequest(0, 2, 64), reply("0807100f4a087a06080010021840"))
    }

    @Test fun iconWireFixtures() {
        assertEquals("0807100f4a0772050a03616263", NotificationProtocol.iconReply("abc").toHex())
        assertEquals(Reply.IconRequest(0, 8, 128), reply("0807100f4a097a0718800110080800"))
        assertEquals(Reply.IconRequest(1, 99, null), reply("0807100f4a067a0408011063"))
        assertEquals(Reply.IconRequest(null, null, null), reply("0807100f4a027a00"))
        assertEquals(Reply.Other, reply("0807100f4a037a0118"))
        assertEquals(Reply.Other, reply("0807100f4a087a06080010021840a00601"))
        assertNull(IconFormat.from(99))
        assertNull(IconFormat.from(0x100000002L))
        assertNull(IconFormat.from(null))
    }

    @Test fun iconPixelsAreRowMajorWithNoHeaderOrPadding() {
        val pixels = intArrayOf(0x80ff0000.toInt(), 0xff00ff00.toInt(), 0x400000ff, 0x7f123456)
        val expected = mapOf(
            0L to "00f8e0071f00aa11", 1L to "f80007e0001f11aa",
            2L to "0000ff8000ff00ffff0000405634127f", 3L to "0000ff8000ff00ffff0000405634127f",
            7L to "00f880e007ff1f0040aa117f", 8L to "1f0080e007ff00f840a2517f",
        )
        for ((id, hex) in expected) {
            val format = IconFormat.from(id)!!
            assertEquals(format.name, hex, format.encode(pixels, 2).toHex())
            assertEquals(64 * 64 * (hex.length / 8), format.encode(IntArray(64 * 64), 64).size)
        }
        assertThrows(IllegalArgumentException::class.java) { IconFormat.RGB565_LE.encode(pixels, 3) }
        assertThrows(IllegalArgumentException::class.java) { IconFormat.RGB565_LE.encode(IntArray(0), 0) }
    }
}
