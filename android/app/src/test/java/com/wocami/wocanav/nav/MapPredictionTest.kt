package com.wocami.wocanav.nav

import org.junit.Assert.*
import org.junit.Test

class MapPredictionTest {
    private val here = Point(21.0, 105.0)

    @Test fun leadUsesMillisecondsAndClamps() {
        assertEquals(0.0, leadMetres(-1, null), 0.0)
        assertEquals(0.0, leadMetres(0, 3000), 0.0)
        assertEquals(13.0, leadMetres(36, null), 0.001)
        assertEquals(8.0, leadMetres(36, 500), 0.001)
        assertEquals(40.0, leadMetres(72, 4000), 0.0)
    }

    @Test fun positionAlongOriginalCourseAndShortestTurnAcrossNorth() {
        for (bearing in listOf(0.0, 90.0, 141.5, 270.0, 350.0)) {
            val camera = MapCamera(here, bearing, 17.0)
            val next = camera.ahead(30.0, null)
            assertEquals(30.0, here.distance(next.position), 0.001)
            assertEquals(0.0, angleDifference(bearing, here.bearing(next.position)), 0.001)
        }
        val start = MapCamera(here, 350.0, 17.0)
        val half = start.ahead(20.0, Turn(10.0, 10.0))
        assertEquals(0.0, half.bearing, 0.001)
        assertEquals(350.0, here.bearing(half.position), 0.001)
        assertEquals(350.0, start.ahead(20.0, Turn(21.0, 10.0)).bearing, 0.001)
        assertEquals(10.0, start.ahead(20.0, Turn(0.0, 10.0)).bearing, 0.001)
    }

    @Test fun simulationSubtractsLeadBeforeRoundingAndExposesNextBearing() {
        val first = HanoiDrive.points[0].distance(HanoiDrive.points[1])
        val near = (first - 20.0) * 3.6 / 40
        val (fix, text) = HanoiDrive.sample(near, "10:00")
        assertEquals(20.0, fix.turn!!.metres, 0.001)
        assertEquals(HanoiDrive.points[1].bearing(HanoiDrive.points[2]), fix.turn!!.nextBearing, 0.001)
        assertEquals(10, text.metres)
        assertEquals(0, HanoiDrive.sample(near, "10:00", 2000).second.metres)
    }

    @Test fun busyQueueCoalescesFixesAndNeverRepeatsAMovingFix() {
        val frames = MapFrames()
        fun offer(time: Long, speed: Int = 6) = frames.offer(Fix(here, 60.0, speed, time), null)
        offer(10)
        assertEquals(10L, frames.take(10, false)!!.fix.arrivedAt)
        offer(1010)
        assertNull(frames.take(1010, true))
        offer(2010)
        offer(3010)
        assertEquals(3010L, frames.take(3100, false)!!.fix.arrivedAt)
        offer(3010)
        assertNull(frames.take(3200, false))
        offer(4010)
        assertNotNull(frames.take(4010, false))
        offer(5010, 0)
        assertNull(frames.take(5010, false))
        assertNotNull(frames.take(9010, false))
    }

    @Test fun rollingMedianIsCorrelatedByIdAndIgnoresDuplicateAndInvalidAcks() {
        val times = MapLatency()
        fun ack(id: Int, total: Long) =
            times.receive("""{"t":"ack","id":$id,"ms":42,"rx":12,"wr":30}""", 100 + total)
        assertNull(times.median)
        assertNull(ack(1, 50))
        for (id in 1..12) times.sent(id, 100, 20, 500)
        assertNull(times.receive("""{"t":"ack","id":2}""", 500))
        assertNull(times.receive("oops", 500))
        assertEquals("Bản đồ id=2 trễ tổng=900 ms (vẽ 20, gửi 500, vòng 42)", ack(2, 900))
        assertNull(ack(2, 110))
        ack(1, 1100)
        assertEquals(1000L, times.median)
        ack(3, 9900)
        assertEquals(1100L, times.median)
        for (id in 4..12) ack(id, 1000L + id)
        assertEquals(1009L, times.median)
    }
}
