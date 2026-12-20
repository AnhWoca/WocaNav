package com.wocami.wocanav.nav

import com.wocami.wocanav.data.NavBridge
import com.wocami.wocanav.data.Tile
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NavigationTest {
    @Test fun vietnameseWithNarrowSpacesAndAccents() {
        val g = MapsParser.parse("1,2\u202fkm", "Rẽ trái vào Lê Thánh Tôn", "", "8 phút · 3,2 km · 14:52")!!
        assertEquals(Guidance("left", "1,2", "km", "Lê Thánh Tôn", "14:52", "3,2 km"), g)
        assertEquals(1200, g.metres)
    }

    @Test fun englishBigTextAndEta() {
        val g = MapsParser.parse("120 m", "Broadway", "Turn slightly right onto Broadway", "12 min • 4.1 mi • ETA 2:45 PM")!!
        assertEquals(Guidance("slight-right", "120", "m", "Broadway", "2:45 PM", "4.1 mi"), g)
        assertEquals(120, g.metres)
        assertNull(MapsParser.parse("Đang tìm GPS", "Google Maps", "", ""))
    }

    @Test fun allArrowsAndPrecedence() {
        mapOf(
            "RẼ TRÁI" to "left", "Re phai" to "right", "Chếch sang trái" to "slight-left",
            "Rẽ hơi phải vào QL1" to "slight-right", "Hơi trái" to "slight-left",
            "Quay đầu xe" to "u-turn", "Tại vòng xuyến, rẽ phải" to "roundabout",
            "Bạn đã đến nơi" to "arrive", "Đi thẳng" to "straight",
            "Turn left onto Canal St" to "left", "Turn right" to "right", "Slight left" to "slight-left",
            "Bear right" to "slight-right", "Make a U-turn" to "u-turn",
            "At the roundabout, take the 2nd exit" to "roundabout", "Arrive at your destination" to "arrive",
            "Continue onto Elm St" to "straight", "Head north" to "straight"
        ).forEach { (text, arrow) -> assertEquals(text, arrow, MapsParser.keyword(text)) }
    }

    @Test fun textTeachesIconAndTakesPriority() {
        var learned: String? = null
        val g = MapsParser.parse("150 m", "Turn right onto Park Ave", "", "") {
            learned = it
            "left"
        }!!
        assertEquals("right", learned)
        assertEquals("right", g.arrow)
        val later = MapsParser.parse("80 m", "Park Ave", "", "") {
            assertNull(it)
            learned
        }!!
        assertEquals("right", later.arrow)
        assertEquals("", later.remain)
    }

    @Test fun etaDoesNotTrainArrivalOrReplaceStreet() {
        val g = MapsParser.parse("500 m", "Nguyễn Trãi", "", "Đến nơi lúc 14:52 · 3,2 km") {
            assertNull(it)
            "left"
        }!!
        assertEquals(Guidance("left", "500", "m", "Nguyễn Trãi", "14:52", "3,2 km"), g)
        val compact = MapsParser.parse("80 m · Turn right onto Main St", "2 min · 500 m · 8:30 AM", "", "")
        assertEquals(Guidance("right", "80", "m", "Main St", "8:30 AM", "500 m"), compact)
    }

    private val here = Point(21.01, 105.85)
    private val north = Fix(here, 0.0, 40)
    private fun way(a: Point, b: Point, one: Boolean = false) = Way(listOf(a, b), "primary", "50", one)
    private fun vertical(x: Double, one: Boolean = false) = way(
        here.copy(lat = here.lat + 0.01, lng = here.lng + x),
        here.copy(lat = here.lat - 0.01, lng = here.lng + x), one)

    @Test fun segmentProjectionBearingAndOneWay() {
        val crossing = way(here.copy(lng = 105.84), here.copy(lng = 105.86))
        val aligned = vertical(0.00019)
        val reverseOneWay = vertical(0.00001, true)
        val roads = listOf(crossing, aligned, reverseOneWay)
        assertSame(aligned, SpeedLimits.match(north, roads))
        assertSame(reverseOneWay, SpeedLimits.match(north.copy(bearing = 180.0), roads))
        assertSame(crossing, SpeedLimits.match(north.copy(bearing = null), roads))
        assertNull(SpeedLimits.match(north, listOf(vertical(0.00025))))
        assertNull(SpeedLimits.match(north, listOf(way(here, here))))
        assertNull(SpeedLimits.match(north, listOf(way(Point(21.02, 105.85), Point(21.03, 105.85)))))
    }

    @Test fun maxspeedFormatsAndEstimates() {
        assertEquals(50, SpeedLimits.numeric("50"))
        assertEquals(80, SpeedLimits.numeric("50 mph"))
        assertEquals(60, SpeedLimits.numeric("60 km/h"))
        assertNull(SpeedLimits.numeric("none"))
        fun rule(raw: String?, highway: String) =
            SpeedLimits.rule(Way(emptyList(), highway, raw), Vehicle.MOTORCYCLE).limit
        assertEquals(Limit(50, true), rule("VN:urban", "residential"))
        assertNull(rule("VN:urban", "motorway"))
        assertNull(rule("VN:rural", "motorway"))
        assertNull(rule(null, "motorway"))
        assertEquals(Limit(50, true), rule("signals", "primary"))
        assertEquals(Limit(50, true), rule(null, "trunk"))
        assertEquals(Limit(50, true), rule(null, "secondary"))
    }

    @Test fun prefetchPointsAlongCourse() {
        val tiles = Tile.ahead(north)
        assertEquals(4, tiles.size)
        assertEquals("21.0,105.84,21.02,105.86", tiles.first().bbox)
        assertTrue(tiles.drop(1).all { it.y == tiles.first().y + 1 })
        assertEquals(1, Tile.ahead(north.copy(bearing = null)).size)
    }

    private val camera = Camera(here.copy(lat = 21.013), 355.0, "speed_camera", "speed", "manual", "A")

    @Test fun nearestAheadRespectsBothConesAndRange() {
        val cameras = listOf(camera.copy(heading = 90.0), camera.copy(point = here.copy(lat = 21.009)),
            camera.copy(point = here.copy(lng = 105.851)), camera.copy(point = here.copy(lat = 21.017)))
        assertNull(nearestCamera(north, cameras))
        assertEquals(334, nearestCamera(north, cameras + camera)!!.metres)
        assertNull(nearestCamera(north.copy(bearing = null), listOf(camera)))
        val close = camera.copy(point = here.copy(lat = 21.011), heading = null)
        assertEquals(close, nearestCamera(north.copy(bearing = 359.0), listOf(camera, close))!!.camera)
    }

    @Test fun vibrationEdges() {
        val alerts = Alerts()
        fun turn(m: Int, speed: Int = 40, name: String = "A") =
            alerts.update(DriveState(Guidance("left", "$m", "m", name), speed), 500)
        assertEquals(1, turn(400))
        assertEquals(0, turn(100))
        assertEquals(2, turn(99))
        assertEquals(0, turn(90))
        assertEquals(1, turn(200, 61, "B"))
        assertEquals(2, turn(199, 61, "B"))
        fun cam(m: Int) = alerts.update(DriveState(speed = 40, camera = Warning(camera, m)), 500)
        assertEquals(listOf(0, 1, 0, 2, 0), listOf(600, 500, 300, 150, 50).map(::cam))
        alerts.update(DriveState(speed = 40), 500, here)
        assertEquals(0, cam(150))
        alerts.update(DriveState(speed = 40), 500, here.copy(lat = 21.03))
        assertEquals(1, cam(480))
    }

    @Test fun completePayloadsAndEscaping() {
        assertEquals("""{"t":"idle"}""", BandPayload.build(DriveState()))
        val basic = DriveState(speed = 53, limit = Limit(50, true))
        val drive = JSONObject(BandPayload.build(basic))
        assertEquals("drive", drive.getString("t"))
        assertTrue(drive.getBoolean("est"))
        assertFalse(drive.getBoolean("over"))
        assertTrue(drive.has("cam") && drive.isNull("cam"))
        val street = "Lê \"Thánh\" Tôn\nA"
        val nav = JSONObject(BandPayload.build(DriveState(Guidance("left", "120", "m", street, "14:52", "3,2 km"),
            56, Limit(50), Warning(camera, 350), 2)))
        assertEquals("nav", nav.getString("t"))
        assertEquals(street, nav.getString("street"))
        assertEquals("left", nav.getString("arrow"))
        assertEquals("120", nav.getString("dist"))
        assertEquals("m", nav.getString("unit"))
        assertEquals("14:52", nav.getString("eta"))
        assertEquals("3,2 km", nav.getString("remain"))
        assertEquals(56, nav.getInt("speed"))
        assertEquals(50, nav.getInt("limit"))
        assertTrue(nav.getBoolean("over"))
        assertFalse(nav.getBoolean("est"))
        assertEquals(2, nav.getInt("vibrate"))
        assertEquals(350, nav.getJSONObject("cam").getInt("d"))
        assertTrue(nav.getJSONObject("cam").isNull("limit"))
        val warning = JSONObject(BandPayload.build(DriveState(speed = 40, camera = Warning(camera.copy(limit = 60), 150), vibrate = 2)))
        assertEquals(2, warning.getInt("vibrate"))
        assertEquals(60, warning.getJSONObject("cam").getInt("limit"))
        assertTrue(warning.isNull("limit"))
    }

    @Test fun navBridgeEnvelopeAndInvalidRows() {
        val rows = NavBridge.parse("""{"version":6,"cameras":[
            {"lat":21.3,"lng":105.1,"source":"Waze","heading":0,"type":"traffic_camera","focus":"violations"},
            {"lat":21.4,"lng":105.2,"source":"police","heading":null},{"lat":91},{"name":"bad"}]}""")
        assertEquals(2, rows.size)
        assertEquals("waze", rows.first().source)
        assertEquals(0.0, rows.first().heading!!, 0.0)
        assertNull(rows.last().heading)
    }

    @Test fun simulationDistanceTurnsAndCamera() {
        assertTrue(HanoiDrive.length in 2800.0..3400.0)
        val samples = (0..320).map { HanoiDrive.sample(it.toDouble(), "13:45") }
        assertEquals(40, samples.first().first.speed)
        assertEquals(0, samples.last().first.speed)
        assertTrue(samples.map { it.second.street }.distinct().size >= 3)
        assertEquals("arrive", samples.last().second.arrow)
        val warnings = samples.mapNotNull { nearestCamera(it.first, listOf(HanoiDrive.camera)) }
        assertTrue(warnings.any { it.metres in 490..510 })
        assertTrue(warnings.any { it.metres in 140..160 })
    }
}
