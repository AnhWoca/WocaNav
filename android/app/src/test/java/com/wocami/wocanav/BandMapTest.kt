package com.wocami.wocanav

import com.wocami.wocanav.nav.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64
import kotlin.math.*

class BandMapTest {
    private val hanoi = Point(21.022173, 105.854453)

    @Test fun chunkBoundariesAndRoundTrip() {
        for (size in listOf(1, 2, 3, 4499, 4500, 4501, 9000, 24999, 25001)) {
            val source = ByteArray(size) { it.toByte() }
            val frame = BandImage.encode(73, source, Base64.getEncoder()::encodeToString)
            assertEquals((size + 4499) / 4500, frame.chunks.size)
            val parts = frame.chunks.mapIndexed { i, json ->
                val chunk = JSONObject(json)
                assertEquals("img", chunk.getString("t"))
                assertEquals(73, chunk.getInt("id"))
                assertEquals(i, chunk.getInt("i"))
                assertEquals(frame.chunks.size, chunk.getInt("n"))
                val part = chunk.getString("d")
                assertTrue(part.length in 1..6000)
                if (i < frame.chunks.lastIndex) assertEquals(6000, part.length)
                assertFalse(part.any { it.isWhitespace() })
                part
            }
            assertArrayEquals(source, Base64.getDecoder().decode(parts.joinToString("")))
        }
    }

    @Test fun projectedPositionUnderArrowAtEveryZoomAndHeading() {
        for (point in listOf(hanoi, Point(-33.9, 151.2), Point(64.5, 10.0))) {
            for (bearing in listOf(0.0, 34.0, 90.0, 180.0, 233.0, 270.0, 359.0)) {
                for (zoom in listOf(16.0, 16.5, 17.0)) {
                    val center = MapCamera(point, bearing, zoom).center()
                    // Independently project to Web Mercator world pixels, then rotate into screen space.
                    val world = 512 * 2.0.pow(zoom)
                    fun y(p: Point) = world * (0.5 - ln(tan(PI / 4 + p.lat * PI / 360)) / (2 * PI))
                    val dx = (point.lng - center.lng) * world / 360
                    val dy = y(point) - y(center)
                    val angle = Math.toRadians(bearing)
                    assertEquals(106.0, MapCamera.WIDTH / 2 + dx * cos(angle) + dy * sin(angle), 0.01)
                    assertEquals(327.6, MapCamera.HEIGHT / 2 - dx * sin(angle) + dy * cos(angle), 0.01)
                }
            }
        }
    }

    @Test fun courseAndZoomThresholds() {
        fun at(speed: Int, bearing: Double? = 80.0) = MapCamera.from(Fix(hanoi, bearing, speed), 42.0)
        assertEquals(42.0, at(5).bearing, 0.0)
        assertEquals(42.0, at(20, null).bearing, 0.0)
        assertEquals(80.0, at(6).bearing, 0.0)
        assertEquals(17.0, at(29).zoom, 0.0)
        assertEquals(16.5, at(30).zoom, 0.0)
        assertEquals(16.5, at(60).zoom, 0.0)
        assertEquals(16.0, at(61).zoom, 0.0)
    }

    @Test fun cadenceIsRelativeToLastRenderAndWrapsNorth() {
        val cadence = MapCadence()
        val start = MapCamera(Point(0.0, 0.0), 355.0, 17.0)
        fun north(metres: Double) = start.copy(position = Point(metres / 111195, 0.0))
        assertTrue(cadence.due(start, 100))
        cadence.started(start, 100)
        assertFalse(cadence.due(north(11.9), 1100))
        assertFalse(cadence.due(start.copy(bearing = 7.0), 5099))
        assertTrue(cadence.due(start.copy(bearing = 7.1), 1100))
        assertTrue(cadence.due(start, 5100))
        assertTrue(cadence.due(north(12.1), 1100))
        cadence.started(north(12.1), 1100)
        assertFalse(cadence.due(north(21.0), 5100))
    }

    @Test fun queuePrioritizesNavAndWaitsForWriteBeforeNextChunk() {
        val queue = BandSendQueue()
        val frame = BandImage(1, 5000, listOf("a", "b"))
        queue.replaceImage(frame)
        assertEquals("nav", queue.take("nav")!!.json)
        assertNull(queue.take(null))
        queue.written("nav")
        assertEquals("a", queue.take(null)!!.json)
        queue.written("unrelated")
        assertNull(queue.take("drive"))
        assertNull(queue.written("a"))
        assertEquals("drive", queue.take("drive")!!.json)
        queue.written("drive")
        val b = queue.take(null)!!
        assertEquals("b", b.json)
        queue.retry(b)
        assertEquals("b", queue.take(null)!!.json)
        assertTrue(queue.hasImage)
        assertSame(frame, queue.written("b"))
        assertFalse(queue.hasImage)
        assertNull(queue.take(null))
    }

    @Test fun staleChunksAreDiscardedEvenWithWriteInFlight() {
        val queue = BandSendQueue()
        queue.replaceImage(BandImage(1, 5000, listOf("old0", "old1")))
        assertEquals("old0", queue.take(null)!!.json)
        queue.replaceImage(BandImage(2, 5000, listOf("new0", "new1")))
        assertNull(queue.take(null))
        assertNull(queue.written("old0"))
        assertEquals("new0", queue.take(null)!!.json)
        queue.written("new0")
        queue.replaceImage(null)
        assertNull(queue.take(null))
        queue.take("nav")
        queue.clear()
        assertFalse(queue.busy)
    }

    @Test fun automaticThemeAndPayloads() {
        for (hour in 0..23) {
            assertEquals(if (hour in 6..17) MapStyle.LIGHT else MapStyle.DARK, MapTheme.AUTO.resolve(hour))
            assertEquals(MapStyle.DARK, MapTheme.DARK.resolve(hour))
            assertEquals(MapStyle.LIGHT, MapTheme.LIGHT.resolve(hour))
        }
        val drive = DriveState(speed = 40)
        val nav = drive.copy(guidance = HanoiDrive.sample(0.0, "09:00").second)
        assertEquals("light", JSONObject(BandPayload.build(drive, MapStyle.LIGHT)).getString("theme"))
        assertEquals("dark", JSONObject(BandPayload.build(nav, MapStyle.DARK)).getString("theme"))
        assertEquals("""{"t":"idle"}""", BandPayload.build(DriveState(), MapStyle.DARK))
    }
}
