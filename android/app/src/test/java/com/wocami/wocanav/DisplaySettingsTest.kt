package com.wocami.wocanav

import com.wocami.wocanav.nav.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DisplaySettingsTest {
    private val here = Point(21.0, 105.0)
    private val camera = Camera(Point(21.0065, 105.0), null, "speed_camera", "speed", "manual", "")
    private val drive = DriveState(Guidance("right", "32", "m", "Huế"), 54, Limit(50), Warning(camera, 300))

    @Test fun displayFlagsDoNotDisableSpeedRules() {
        val prefs = DisplaySettings(position = 2, speed = false, limit = false, camera = false, map = false)
        val payload = prefs.payload(drive, MapStyle.DARK)
        val msg = JSONObject(payload.json())
        assertEquals("bike", msg.getString("puck"))
        assertEquals("dark", msg.getString("theme"))
        assertFalse(msg.getBoolean("showMap"))
        assertTrue(msg.getBoolean("over"))
        assertTrue(msg.isNull("speed") && msg.isNull("limit") && msg.isNull("cam"))
        assertNull(payload.visibleSpeed)
        assertNull(payload.visibleLimit)
        assertNull(payload.visibleCamera)
        assertEquals(54, drive.speed)
    }

    @Test fun orientationAndZoomApplyAfterPrediction() {
        val original = MapCamera(here, 123.0, 16.5)
        val ahead = original.ahead(20.0, null)
        val north = DisplaySettings(north = true, zoom = 2).cameraFor(ahead)
        assertEquals(0.0, north.bearing, 0.0)
        assertEquals(17.25, north.zoom, 0.0)
        assertEquals(ahead.position, north.position)
        assertEquals(original, DisplaySettings().cameraFor(original))
    }

    @Test fun thresholdsAndSilentMilestonesAreEdgeTriggered() {
        val alerts = Alerts()
        val patterns = Patterns(turns = listOf(3,0,2), over = 1)
        fun at(m: Int, speed: Int = 30) = alerts.update(
            drive.copy(guidance = drive.guidance!!.copy(dist = "$m"), camera = null, speed = speed), 500, here, patterns)
        assertEquals(listOf(0,3,0,0,0,2,0), listOf(300,200,199,100,51,50,30).map { at(it) })
        assertEquals(1, at(25,54))
        assertEquals(0, at(20,55))
        assertEquals(0, at(15,53))
        assertEquals(1, at(10,56))
    }

    @Test fun distantCameraCanWarnAt800WithoutRepeatedPulses() {
        val fix = Fix(here,0.0,40)
        assertNull(nearestCamera(fix,listOf(camera)))
        val warning = requireNotNull(nearestCamera(fix,listOf(camera),800))
        val alerts = Alerts()
        val prefs = Patterns(camera = 3)
        fun pulse() = alerts.update(DriveState(speed = 40, camera = warning),800,here,prefs)
        assertEquals(3,pulse())
        assertEquals(0,pulse())
        assertEquals(3, JSONObject(BandPayload(DriveState(vibrate = 3)).json()).getInt("vibrate"))
    }
}
