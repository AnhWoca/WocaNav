package com.wocami.wocanav.nav

import kotlin.math.*

enum class MapStyle(val wire: String, val url: String) {
    LIGHT("light", "https://tiles.openfreemap.org/styles/positron"),
    DARK("dark", "https://tiles.openfreemap.org/styles/dark")
}

internal enum class MapTheme(val label: String) {
    LIGHT("Sáng"), DARK("Tối"), AUTO("Tự động");

    fun resolve(hour: Int): MapStyle = when (this) {
        LIGHT -> MapStyle.LIGHT
        DARK -> MapStyle.DARK
        // Replace these local hour boundaries with sunrise/sunset here if needed.
        AUTO -> if (hour in 6..17) MapStyle.LIGHT else MapStyle.DARK
    }
}

internal data class MapCamera(val position: Point, val bearing: Double, val zoom: Double) {
    // Move 67.6 projected pixels forward. MapLibre uses 512 px tiles at pixel ratio 1.
    fun center(): Point {
        val offset = HEIGHT * (0.63 - 0.5) * 2 * PI / (512 * 2.0.pow(zoom))
        val angle = Math.toRadians(bearing)
        val north = asinh(tan(Math.toRadians(position.lat))) + offset * cos(angle)
        val east = position.lng + Math.toDegrees(offset * sin(angle))
        return Point(Math.toDegrees(atan(sinh(north))), (east + 540) % 360 - 180)
    }

    companion object {
        const val WIDTH = 212
        const val HEIGHT = 520

        fun from(fix: Fix, lastCourse: Double) = MapCamera(fix.point,
            fix.bearing?.takeIf { fix.speed > 5 && it.isFinite() } ?: lastCourse,
            when {
                fix.speed < 30 -> 17.0
                fix.speed <= 60 -> 16.5
                else -> 16.0
            })
    }
}

internal fun leadMetres(speed: Int, latencyMs: Long?) =
    (speed / 3.6 * ((latencyMs ?: 1000L) / 1000.0 + 0.3)).coerceIn(0.0, 40.0)

internal fun MapCamera.ahead(lead: Double, turn: Turn?): MapCamera {
    if (lead <= 0) return this
    val angle = Math.toRadians(bearing)
    val next = Point(position.lat + lead * cos(angle) / 111195,
        position.lng + lead * sin(angle) / (111195 * cos(Math.toRadians(position.lat))))
    val rotation = if (turn == null || turn.metres >= lead) 0.0 else
        ((turn.nextBearing - bearing + 540) % 360 - 180) * (1 - turn.metres / lead)
    return copy(position = next, bearing = (bearing + rotation + 360) % 360)
}

/** One replaceable slot. Map notifications can republish the same GPS fix. */
internal class MapFrames {
    data class Frame(val camera: MapCamera, val fix: Fix)
    private var latest: Frame? = null
    private var course = 0.0
    private var lastFix: Long? = null
    private var cadence = MapCadence()

    fun offer(fix: Fix?, latencyMs: Long?) {
        latest = fix?.let {
            val camera = MapCamera.from(it, course)
            course = camera.bearing
            val lead = if (it.bearing == null) 0.0 else leadMetres(it.speed, latencyMs)
            Frame(camera.ahead(lead, it.turn), it)
        }
    }

    fun restart() {
        lastFix = null
        cadence = MapCadence()
    }

    fun take(now: Long, busy: Boolean): Frame? {
        val frame = latest ?: return null
        if (busy) return null
        if (frame.fix.speed > 5) {
            if (lastFix == frame.fix.arrivedAt) return null
        } else if (!cadence.due(frame.camera, now)) return null
        lastFix = frame.fix.arrivedAt
        cadence.started(frame.camera, now)
        return frame
    }
}

internal class MapCadence {
    private var previous: MapCamera? = null
    private var startedAt = 0L

    fun due(camera: MapCamera, now: Long): Boolean {
        val last = previous ?: return true
        return now - startedAt >= 5000 || last.position.distance(camera.position) > 12 ||
            angleDifference(last.bearing, camera.bearing) > 12
    }

    fun started(camera: MapCamera, now: Long) {
        previous = camera
        startedAt = now
    }
}
