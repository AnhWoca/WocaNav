package com.wocami.wocanav.nav

import com.wocami.wocanav.data.Tile
import com.wocami.wocanav.nav.HazardKind.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HazardsTest {
    private fun p(north: Int, east: Int = 0) = Point(north / 111195.0, east / 111195.0)
    private fun route(vararg points: Point) = Route(points.toList(),
        listOf(Maneuver(points.lastIndex, "arrive", "", "", 0.0)), 120.0, 1000.0)
    private val fix = Fix(p(0), 0.0, 30)
    private fun hazard(kind: HazardKind, north: Int, east: Int = 0) = Hazard(kind, p(north, east))

    @Test fun routeUsesPolylineDistanceAheadAndRejectsOtherApproaches() {
        val path = route(p(-100), p(80), p(80, 400))
        val rail = hazard(RAIL, 94, 135)
        val light = hazard(LIGHT, 80, 43).copy(bearing = 270.0)
        val points = listOf(rail, light, hazard(LIGHT, 50, 13), hazard(RAIL, 50, 16),
            hazard(LIGHT, 35, 3).copy(bearing = 90.0), hazard(BUMP, -5))
        val result = hazardsAhead(fix.copy(bearing = null), points, path)
        assertEquals(listOf(HazardWarning(light, 123), HazardWarning(rail, 215)), result)
        assertTrue(hazardsAhead(fix, listOf(hazard(RAIL, 80, 240)), path).isEmpty())
        assertTrue(hazardsAhead(fix, listOf(hazard(LIGHT, 50, 11)), path).isNotEmpty())
    }

    @Test fun noRouteChecksConeAxisAndSignedDirection() {
        val light = hazard(LIGHT, 100, 40).copy(bearing = 184.0)
        val rail = hazard(RAIL, 180).copy(direction = 350.0)
        val candidates = listOf(light, rail, hazard(BUMP, -20), hazard(LIGHT, 35, 18),
            hazard(LIGHT, 60).copy(bearing = 88.0), hazard(RAIL, 120).copy(direction = 180.0))
        assertEquals(listOf(light, rail), hazardsAhead(fix, candidates).map { it.hazard })
        assertTrue(hazardsAhead(fix.copy(bearing = null), candidates).isEmpty())
    }

    @Test fun mergesOnlySameKindWithin25Metres() {
        val result = hazardsAhead(fix, listOf(hazard(LIGHT, 64), hazard(RAIL, 40),
            hazard(LIGHT, 40), hazard(LIGHT, 66), hazard(LIGHT, 40)))
        assertEquals(listOf(40, 40, 66), result.map { it.metres })
    }

    @Test fun inclusiveDistanceAndSpeedThresholds() {
        fun checkRange(kind: HazardKind, speed: Int, limit: Int) {
            val f = fix.copy(speed = speed)
            assertEquals(limit, hazardsAhead(f, listOf(hazard(kind, limit))).single().metres)
            assertTrue(hazardsAhead(f, listOf(hazard(kind, limit + 1))).isEmpty())
        }
        checkRange(LIGHT, 39, 150)
        checkRange(LIGHT, 40, 200)
        checkRange(RAIL, 15, 300)
        checkRange(BUMP, 25, 100)
        assertTrue(hazardsAhead(fix.copy(speed = 24), listOf(hazard(BUMP, 20))).isEmpty())
    }

    @Test fun corridorCoversLongSegmentsAndBothSidesOfTileEdges() {
        val path = route(p(20, 10), p(20, 6200))
        assertEquals((0..2).flatMap { x -> listOf(Tile(0, x), Tile(-1, x)) }.toSet() +
            setOf(Tile(0, -1), Tile(-1, -1)), Tile.corridor(path))
        assertFalse(Tile(-1, 0) in Tile.corridor(route(p(45, 50), p(45, 130))))
    }

    @Test fun cameraTurnAndSpeedingDeferThenReleaseOnceUnlessAlreadyPassed() {
        val q = HazardQueue()
        val h = HazardWarning(hazard(RAIL, 160), 160)
        val camera = Warning(Camera(p(120), null, "", "", "", ""), 120)
        val drive = DriveState(speed = 38)
        val blocked = drive.copy(camera = camera)
        val pulse = Alerts().update(blocked, 500)
        assertTrue(pulse > 0)
        assertNull(q.update(listOf(h), 0, blocked, pulse > 0))
        val turn = Guidance("left", "99", "m", "Đường A")
        assertNull(q.update(listOf(h), 1000, drive.copy(guidance = turn), false))
        assertNull(q.update(listOf(h), 2000, drive.copy(limit = Limit(30)), false))
        assertNull(q.update(listOf(h), 3000, drive, false, speaking = true))
        assertEquals(h, q.update(listOf(h), 4000, drive.copy(guidance = turn.copy(dist = "100")), false))
        assertEquals(h, q.visible(listOf(h), 4500))
        assertNull(q.update(listOf(h), 5000, drive, false))
        assertNull(q.visible(listOf(h), 9000))
        val next = HazardWarning(hazard(LIGHT, 90), 90)
        assertNull(q.update(listOf(next), 10_000, drive, true))
        assertNull(q.update(emptyList(), 11_000, drive, false))
        assertNull(q.update(listOf(h.copy(hazard = hazard(RAIL, 170))), 20_000, drive, false))
        assertEquals(next, q.update(listOf(next), 21_000, drive, false))
        q.update(emptyList(), 65_000, drive, false)
        assertEquals(h, q.update(listOf(h), 66_000, drive, false))
    }

    @Test fun bandGetsHazardTagAndKeepsTurnAndCamera() {
        val g = Guidance("right", "230", "m", "Đường A", "15:40", "5 km")
        for (kind in HazardKind.entries) {
            val warning = HazardWarning(hazard(kind, 90), 90)
            val state = DriveState(g, 30, bandHazard = warning, vibrate = kind.pulses,
                camera = Warning(Camera(p(500), null, "", "", "", ""), 500))
            val json = JSONObject(BandPayload.build(state))
            assertEquals(if (kind == RAIL) 2 else 1, json.getInt("vibrate"))
            assertEquals("5 km", json.getString("remain"))
            assertEquals(kind.key, json.getJSONObject("hz").getString("k"))
            assertEquals(90, json.getJSONObject("hz").getInt("d"))
            assertEquals("230", json.getString("dist"))
            assertEquals(g.street, json.getString("street"))
            assertEquals(500, json.getJSONObject("cam").getInt("d"))
            val free = JSONObject(BandPayload.build(state.copy(guidance = null)))
            assertEquals(kind.key, free.getJSONObject("hz").getString("k"))
            assertEquals("drive", free.getString("t"))
        }
    }
}
