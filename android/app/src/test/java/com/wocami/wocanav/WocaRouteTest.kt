package com.wocami.wocanav

import com.wocami.wocanav.nav.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalTime

class WocaRouteTest {
    private val raw by lazy { javaClass.getResourceAsStream("/valhalla-hcm.json")!!.bufferedReader().use { it.readText() } }
    private val route by lazy { Valhalla.parse(raw).first() }

    @Test fun parsesNativeVietnameseAndAlternates() {
        val routes = Valhalla.parse(raw)
        assertEquals(2, routes.size)
        assertEquals(3045.0, routes[1].metres, .001)
        assertEquals(1915.0, route.metres, .001)
        assertEquals(413.394, route.seconds, .001)
        assertEquals(74, route.points.size)
        assertEquals(Point(10.771984, 106.698372), route.points.first())
        assertEquals(Point(10.779990, 106.699179), route.points.last())
        assertEquals(10, route.steps.size)
        assertEquals("Rẽ phải vào Phan Chu Trinh", route.steps.first().instruction)
        assertEquals("Phan Chu Trinh", route.steps.first().street)
        assertEquals(listOf("right", "left", "right"), route.steps.take(3).map { it.arrow })
        assertEquals("arrive", route.steps.last().arrow)
        assertEquals(73, route.steps.last().index)
    }

    @Test fun joinsLegsAndKeepsIntermediateStop() {
        val json = JSONObject(raw)
        val legs = json.getJSONObject("trip").getJSONArray("legs")
        legs.put(legs.getJSONObject(0))
        val joined = Valhalla.parse(json.toString()).first()
        assertEquals(148, joined.points.size)
        assertEquals(75, joined.steps[10].index)
        assertTrue(joined.steps[9].stop)
        assertEquals("straight", joined.steps[9].arrow)
        assertEquals(listOf(joined.points[73]), Navigator(joined).update(joined.sample(0.0, 0)).remainingStops)
    }

    @Test fun scooterOptionsForBothVehicles() {
        for ((vehicle, speed) in listOf(Vehicle.MOTORCYCLE to 70, Vehicle.MOPED to 40)) {
            val request = Valhalla.request(HanoiDrive.points.take(3), vehicle)
            assertEquals("motor_scooter", request.getString("costing"))
            assertEquals(2, request.getInt("alternates"))
            assertEquals("vi-VN", request.getString("language"))
            assertEquals("kilometers", request.getString("units"))
            assertEquals(3, request.getJSONArray("locations").length())
            val costs = request.getJSONObject("costing_options").getJSONObject("motor_scooter")
            assertEquals(speed, costs.getInt("top_speed"))
            assertEquals(0, costs.getInt("use_highways"))
            assertEquals(0, costs.getInt("use_tolls"))
        }
    }

    @Test fun waypointShapesAndPersistence() {
        fun share(path: String) = MapsShare.parse("https://www.google.com/maps/dir/$path")!!
        val names = share("Ga+H%C3%A0+N%E1%BB%99i/21.03,105.85/H%E1%BB%93+T%C3%A2y/@21.02,105.8,12z/data=!4m2!3d10!4d11")
        assertEquals("Ga Hà Nội", names.origin)
        assertEquals(listOf("21.03,105.85"), names.waypoints)
        assertEquals("Hồ Tây", names.query)
        assertEquals(names, PlaceBook.decode(PlaceBook(home = names).encode()).home)
        assertNull(share("/Ga+Hanoi/21.02,105.84/").origin)
        assertNull(share("My+location/21.03,105.85/").origin)
        val api = share("?api=1&origin=10.77%2C106.69&waypoints=A%2FB%7C10.78%2C106.7&destination=Qu%E1%BA%ADn+1")
        assertEquals("10.77,106.69", api.origin)
        assertEquals(listOf("A/B", "10.78,106.7"), api.waypoints)
        assertEquals("Quận 1", api.query)
        assertNull(share("?api=1&origin=Your+location&destination=10.77,106.69").origin)
    }

    @Test fun forwardsCoordinatesInOrderWithoutGeocoding() = runBlocking {
        val place = MapsShare.parse("https://www.google.com/maps/dir/10,106/10.1,106/10.2,106/10.3,106")!!
        val engine = RouteProvider { points, _ ->
            assertEquals(listOf(10.0, 10.1, 10.2, 10.3), points.map { it.lat })
            listOf(route)
        }
        assertSame(route, previewRoute(place, null, engine, Vehicle.MOPED).route)
    }

    @Test fun offRouteNeedsFiveContinuousSecondsBeyondFortyMetres() {
        val detector = OffRoute()
        assertFalse(detector.update(41.0, 0))
        assertFalse(detector.update(41.0, 4999))
        assertFalse(detector.update(40.0, 5000))
        assertFalse(detector.update(41.0, 6000))
        assertTrue(detector.update(41.0, 11000))
        assertFalse(detector.update(39.0, 11001))
    }

    @Test fun distancesFollowPolylineAndSimulation() {
        val navigator = Navigator(route)
        val start = navigator.update(route.sample(0.0, 0), LocalTime.NOON)
        assertEquals(60, start.guidance.metres)
        assertEquals("12:06", start.guidance.eta)
        assertEquals("1,9 km", start.guidance.remain)
        assertEquals(30, route.sample(45.0, 5400).speed)
        assertEquals(20, navigator.update(route.sample(45.0, 5400)).guidance.metres)
        val next = navigator.update(route.sample(82.0, 9840))
        assertEquals("left", next.guidance.arrow)
        assertEquals(130, next.guidance.metres)
        assertTrue(next.seconds < start.seconds)
        assertEquals(82.0, route.project(route.sample(82.0, 0).point).along, .01)
    }

    @Test fun announceOncePerStageAndSkipStalePrompts() {
        val voice = Announcements()
        fun say(d: Int, i: Int = 0) = voice.next(i, d.toDouble(), "Rẽ trái")
        assertNull(say(301))
        assertEquals("Sau 300 mét, rẽ trái", say(300))
        assertNull(say(290))
        assertEquals("Sau 100 mét, rẽ trái", say(100))
        assertNull(say(101))
        assertEquals("Rẽ trái", say(15))
        assertNull(say(8))
        assertEquals("Rẽ trái", say(5, 1))
        assertNull(say(80, 1))
    }

    @Test fun arrivalWithinThirtyMetresSpeaksOnceAndUsesBandIcon() {
        val navigator = Navigator(route)
        assertFalse(navigator.update(route.sample(route.length - 35, 0)).arrived)
        val arrived = navigator.update(route.sample(route.length - 29, 1000))
        assertTrue(arrived.arrived)
        assertEquals(ARRIVED, arrived.speech)
        assertEquals("arrive", JSONObject(BandPayload.build(DriveState(arrived.guidance))).getString("arrow"))
        assertNull(navigator.update(route.sample(route.length, 2000)).speech)
    }

    @Test fun simulateBothCompletePolylinesAtThirtyKmh() {
        for (r in Valhalla.parse(raw)) {
            val nav = Navigator(r)
            val turns = mutableListOf<String>()
            var previous = r.sample(0.0, 0)
            val start = LocalTime.NOON
            for (second in 0L..(r.length * 3.6 / 30).toLong() + 1L) {
                val fix = r.sample(second * 30.0 / 3.6, second * 1000)
                assertTrue(previous.point.distance(fix.point) <= 8.34)
                previous = fix
                val progress = nav.update(fix, start.plusSeconds(second))
                assertFalse(progress.offRoute)
                if (progress.arrived) break
                if (turns.lastOrNull() != progress.guidance.street) turns += progress.guidance.street
            }
            assertTrue(previous.point.distance(r.points.last()) <= 30)
            assertEquals(r.steps.map { it.street }.filterIndexed { i, street -> i == 0 || r.steps[i-1].street != street }, turns)
        }
    }

    @Test fun gpsGapRestartsOffRouteClockAndThenChipUsesTheDistanceBetweenTurns() {
        val nav = Navigator(route)
        val sample = route.sample(route.offsets[56] - 120, 0)
        assertEquals("Công trường Công xã Paris", nav.update(sample).next?.street)
        val far = sample.copy(point = Point(10.78, 106.72))
        assertFalse(nav.update(far).offRoute)
        nav.lostFix()
        assertFalse(nav.update(far.copy(arrivedAt = 15000)).offRoute)
        assertTrue(nav.update(far.copy(arrivedAt = 20000)).offRoute)
        assertFalse(nav.update(sample.copy(arrivedAt = 21000)).offRoute)
    }

    @Test fun photonCoordinatesUseLongitudeFirstAndStayInVietnam() {
        val body = """{"features":[{"properties":{"name":"Chợ Bến Thành","countrycode":"VN","district":"Bến Thành"},
          "geometry":{"coordinates":[106.6980365,10.7725301]}},{"properties":{"countrycode":"KH"}}]}"""
        val place = PlaceSearch.features(body).single()
        assertEquals(Point(10.7725301, 106.6980365), place.point)
        assertEquals("Chợ Bến Thành", place.name)
    }
}
