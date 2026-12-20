package com.wocami.wocanav

import com.wocami.wocanav.BandAlerts.Source
import com.wocami.wocanav.protocol.XiaomiCommands
import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime

class BandAlertsTest {
    private val log = mutableListOf<String>()
    private val sent = mutableListOf<XiaomiCommands.Parsed>()
    private val alerts = BandAlerts { log.add(it) }.apply {
        send = { bytes, _ -> sent.add(XiaomiCommands.parse(bytes)!!) }
    }

    private fun post(key: String, text: String, ms: Long = 0, suppress: Boolean = false) =
        alerts.message("pkg", "App", "An", text, key, ZonedDateTime.now(), ms, suppress)

    @Test fun filtersAndTruncatesWithoutSplittingSurrogates() {
        post("empty", "  ")
        post("nav", "b", suppress = true)
        alerts.removed("empty")
        alerts.removed("nav")
        val body = "a".repeat(199) + "😀"
        post("k", body + "!")
        post("k", body + "!", 4999)
        assertEquals(1, sent.size)
        assertEquals(body, sent.single().message.message(9)!!.message(3)!!.message(1)!!.bytes(5)!!.decodeToString())
        post("k", body + "!", 5000)
        post("k", "new", 5001)
        post("other", "new", 5002)
        assertEquals(4, sent.size)
    }

    @Test fun ignoresInterleavedDuplicatesWithinFiveSeconds() {
        post("k", "one")
        post("k", "two", 100)
        post("k", "one", 200)
        assertEquals(2, sent.size)
        assertEquals(1, sent.map { it.message.message(9)!!.message(3)!!.message(1)!!.long(7) }.distinct().size)
    }

    @Test fun matchingDeleteDespiteHashCollisionAndListenerReconnection() {
        post("Aa", "a")
        post("BB", "b")
        val ids = sent.map { it.message.message(9)!!.message(3)!!.message(1)!!.long(7) }
        assertNotEquals(ids.first(), ids.last())
        alerts.reconcile(setOf("Aa"))
        alerts.removed("BB")
        assertEquals(listOf(0, 0, 1), sent.map { it.subtype })
        val deletion = sent.last().message.message(9)!!.message(4)!!.message(1)!!
        assertEquals(ids.last(), deletion.long(1))
        assertEquals("BB", deletion.bytes(4)!!.decodeToString())
    }

    @Test fun offlineEventsAreNeverReplayedOrDeleted() {
        val deliver = alerts.send
        alerts.send = null
        post("lost", "text")
        alerts.incoming(Source.PHONE, "An", "")
        alerts.send = deliver
        alerts.removed("lost")
        alerts.end(Source.PHONE)
        assertTrue(sent.isEmpty())
        assertEquals(2, log.size)
    }

    @Test fun onlyCurrentCallMayBeEnded() {
        alerts.incoming(Source.ZALO, "An", "Zalo", "z")
        alerts.incoming(Source.ZALO, "An", "Zalo", "z")
        alerts.end(Source.PHONE)
        assertEquals(Source.ZALO, alerts.ringing)
        alerts.removed("z")
        assertNull(alerts.ringing)
        alerts.incoming(Source.PHONE, "Hoa", "123")
        alerts.incoming(Source.TEST, "An", "")
        alerts.end(Source.TEST)
        alerts.removed("z")
        assertEquals(Source.PHONE, alerts.ringing)
        alerts.end(Source.PHONE)
        assertEquals(listOf(0, 1, 0, 1), sent.map { it.subtype })
        alerts.incoming(Source.TEST, "An", "")
        alerts.disconnected()
        assertNull(alerts.ringing)
    }

    @Test fun mapPausesOnlyForForwardedAlertsAndResumesAfterDismissal() {
        post("silent", "skip", suppress = true)
        assertFalse(alerts.blocksMap(0))
        post("one", "first")
        post("two", "second")
        alerts.removed("one")
        assertTrue(alerts.blocksMap(100))
        alerts.dismissed(listOf("two".hashCode().toUInt().toLong()))
        assertFalse(alerts.blocksMap(200))
        alerts.incoming(Source.PHONE, "An", "")
        assertTrue(alerts.blocksMap(300))
        alerts.end(Source.PHONE)
        assertFalse(alerts.blocksMap(400))
        post("three", "third")
        alerts.disconnected()
        assertFalse(alerts.blocksMap(500))
    }
}
