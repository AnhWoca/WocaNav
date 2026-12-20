package com.wocami.wocanav.nav

import com.wocami.wocanav.data.NavBridge
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MotorbikeTest {
    private val road = Way(emptyList(), "primary", "80")
    private fun limit(way: Way, vehicle: Vehicle = Vehicle.MOTORCYCLE) = SpeedLimits.rule(way, vehicle).limit

    @Test fun vehicleTableAndRoadClassification() {
        for (urban in listOf(null, true, false)) {
            for (vehicle in Vehicle.entries) {
                val way = road.copy(urban = urban, maxspeed = null)
                val low = if (vehicle == Vehicle.MOPED) 40 else if (urban == false) 60 else 50
                val high = if (vehicle == Vehicle.MOPED) 40 else low + 10
                assertEquals(Limit(low, true), limit(way, vehicle))
                assertEquals(Limit(low, true), limit(way.copy(lanes = 4), vehicle))
                assertEquals(Limit(low, true), limit(way.copy(oneway = true, lanes = 1), vehicle))
                assertEquals(Limit(high, true), limit(way.copy(oneway = true, lanes = 2), vehicle))
                assertEquals(Limit(high, true), limit(way.copy(dual = true), vehicle))
            }
        }
        assertEquals(Limit(70, true), limit(road.copy(maxspeed = "VN:rural", dual = true)))
    }

    @Test fun motorcycleWinsAndConditionalMustBeUnambiguous() {
        val way = road.copy(motorcycle = "35", conditional = "40 @ (motorcycle)", maxspeed = "45")
        assertEquals(Limit(35), limit(way))
        assertEquals(Limit(40), limit(way.copy(motorcycle = "signals")))
        assertEquals(Limit(30), limit(way.copy(motorcycle = null, conditional = "30 @ motorcycle")))
        for (other in listOf("20 @ (wet)", "20 @ (motorcycle AND wet)", "20 @ (motorcar)",
                "20 @ motorcycle; 30 @ wet", "20 @ (motorcycle", null))
            assertEquals(Limit(45), limit(way.copy(motorcycle = null, conditional = other)))
        assertEquals(Limit(50, true), limit(road))
        assertEquals(Limit(50), limit(road.copy(motorcycle = "60")))
        assertEquals(Limit(50), limit(road.copy(conditional = "60 @ (motorcycle)")))
        assertEquals(Limit(40, true), limit(road, Vehicle.MOPED))
        assertEquals(Limit(40), limit(road.copy(motorcycle = "50"), Vehicle.MOPED))
        assertEquals(Limit(30), limit(road.copy(maxspeed = "30"), Vehicle.MOPED))
    }

    @Test fun expresswaySuppressesEveryLimitAndAddsOnlyTheWarning() {
        for (vehicle in Vehicle.entries) {
            val rule = SpeedLimits.rule(road.copy(highway = "motorway", motorcycle = "40"), vehicle)
            assertTrue(rule.motorway)
            assertNull(rule.limit)
            val json = JSONObject(BandPayload.build(DriveState(speed = 60, limit = rule.limit, motorway = rule.motorway)))
            assertTrue(json.isNull("limit"))
            assertEquals("Xe máy không được đi cao tốc", json.getString("alert"))
            assertFalse(json.getBoolean("over"))
        }
        assertFalse(JSONObject(BandPayload.build(DriveState(speed = 30))).has("alert"))
    }

    @Test fun thresholdStrictlyGreaterForBandAndDriveState() {
        assertEquals(3, DriveState().threshold)
        for (margin in listOf(0, 3, 5)) {
            val at = DriveState(speed = 50 + margin, limit = Limit(50), threshold = margin)
            assertFalse(at.over)
            assertTrue(JSONObject(BandPayload.build(at.copy(speed = 51 + margin))).getBoolean("over"))
        }
    }

    @Test fun debugRideExercisesTheSelectedVehicleThresholdAndBan() {
        for (vehicle in Vehicle.entries) {
            fun at(s: Int) = SpeedLimits.rule(HanoiDrive.testRoad(s.toDouble()), vehicle)
            val max = if (vehicle == Vehicle.MOPED) 40 else 50
            assertEquals(Limit(max), at(0).limit)
            assertEquals(Limit(35), at(6).limit)
            assertTrue(DriveState(speed = 40, limit = at(9).limit).over)
            assertFalse(DriveState(speed = 40, limit = at(9).limit, threshold = 5).over)
            assertTrue(at(16).motorway)
            assertEquals(Limit(max, true), at(22).limit)
        }
    }

    @Test fun cameraVehiclePreferenceKeepsGenericAndUnknownRecords() {
        val rows = NavBridge.parse("""{"cameras":[
            {"lat":21,"lng":105,"limit":80,"motorcycle_limit":40},
            {"lat":21,"lng":105,"maxspeed":60,"maxspeed:motorcycle":50},
            {"lat":21,"lng":105,"limit":{"motorcycle":45,"car":70}},
            {"lat":21,"lng":105,"speed_limit":30},
            {"lat":21,"lng":105,"vehicle":"car"}]}""")
        assertEquals(listOf(40, 50, 45, 30, null), rows.map { it.limit })
    }
}
