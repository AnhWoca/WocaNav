package com.wocami.wocanav.nav

import kotlin.math.*

data class Point(val lat: Double, val lng: Double) {
    fun east(p: Point) = (p.lng - lng) * 111195 * cos(Math.toRadians(lat))
    fun north(p: Point) = (p.lat - lat) * 111195
    fun distance(p: Point) = hypot(east(p), north(p))
    fun bearing(p: Point) = (Math.toDegrees(atan2(east(p), north(p))) + 360) % 360
}

data class Turn(val metres: Double, val nextBearing: Double)
data class Fix(val point: Point, val bearing: Double?, val speed: Int,
               val arrivedAt: Long = 0, val turn: Turn? = null)
data class Way(val nodes: List<Point>, val highway: String, val maxspeed: String?,
               val oneway: Boolean = false, val urban: Boolean? = null,
               val motorcycle: String? = null, val conditional: String? = null,
               val dual: Boolean = false, val lanes: Int? = null) {
    val divided get() = dual || (oneway && (lanes ?: 0) >= 2)
}
data class Limit(val value: Int, val estimated: Boolean = false)

enum class Vehicle(val label: String, val maximum: Int) {
    MOTORCYCLE("Mô tô (trên 50 cc)", 70),
    MOPED("Xe gắn máy (đến 50 cc)", 40)
}

const val MOTORWAY_ALERT = "Xe máy không được đi cao tốc"
data class RoadRule(val limit: Limit?, val motorway: Boolean = false)

object SpeedLimits {
    // TT 38/2024/TT-BGTVT (VBHN 74/2026/VBHN-TT-BXD), Điều 4 khoản 2,
    // Điều 6 bảng 1–2 và Điều 7: defaults where no speed sign is posted.
    // We don't fetch large landuse/place polygons for every tile. Without explicit
    // zone evidence assume khu đông dân cư. Capping OSM is a conservative app policy.
    fun maximum(vehicle: Vehicle, urban: Boolean?, divided: Boolean): Int = when {
        vehicle == Vehicle.MOPED -> vehicle.maximum
        urban == false -> if (divided) 70 else 60
        else -> if (divided) 60 else 50
    }

    private val number = Regex("""(\d+(?:\.\d+)?)\s*(mph|km/h|kmh|kph)?""")
    private val motorcycleOnly = Regex("""([^@;]+)@\s*(?:motorcycle|\(\s*motorcycle\s*\))""", RegexOption.IGNORE_CASE)

    fun numeric(raw: String?): Int? {
        val match = number.matchEntire(raw?.trim()?.lowercase() ?: return null) ?: return null
        val n = match.groupValues[1].toDouble() * if (match.groupValues[2] == "mph") 1.609344 else 1.0
        return n.takeIf { it in 1.0..300.0 }?.roundToInt()
    }

    fun motorcycleLimit(direct: String?, conditional: String?): Int? = numeric(direct)
        ?: numeric(motorcycleOnly.matchEntire(conditional.orEmpty().trim())?.groupValues?.get(1))

    fun rule(way: Way, vehicle: Vehicle): RoadRule {
        // Luật 36/2024/QH15, Điều 25 khoản 3.
        if (way.highway == "motorway") return RoadRule(null, motorway = true)
        val urban = when (way.maxspeed?.trim()?.lowercase()) {
            "vn:urban" -> true
            "vn:rural" -> false
            else -> way.urban
        }
        val cap = maximum(vehicle, urban, way.divided)
        val bike = motorcycleLimit(way.motorcycle, way.conditional)
        val value = bike ?: numeric(way.maxspeed) ?: return RoadRule(Limit(cap, true))
        return RoadRule(Limit(minOf(value, cap), estimated = value > cap && bike == null))
    }

    fun match(fix: Fix, ways: Iterable<Way>): Way? {
        var best: Way? = null
        var bestScore = Double.POSITIVE_INFINITY
        val p = fix.point
        for (way in ways) for (i in 1 until way.nodes.size) {
            val a = way.nodes[i - 1]
            val b = way.nodes[i]
            val x = p.east(a)
            val y = p.north(a)
            val dx = p.east(b) - x
            val dy = p.north(b) - y
            val length2 = dx * dx + dy * dy
            if (length2 == 0.0) continue
            val t = (-(x * dx + y * dy) / length2).coerceIn(0.0, 1.0)
            val distance = hypot(x + t * dx, y + t * dy)
            if (distance > 25) continue
            val angle = fix.bearing?.let { angleDifference(it, a.bearing(b)) } ?: 0.0
            val aligned = angle <= 45 || (!way.oneway && angle >= 135)
            val score = distance + if (aligned) 0 else 26
            if (score < bestScore) {
                bestScore = score
                best = way
            }
        }
        return best
    }
}

internal fun angleDifference(a: Double, b: Double) = abs((a - b + 540) % 360 - 180)

data class Camera(val point: Point, val heading: Double?, val type: String, val focus: String,
                  val source: String, val name: String, val limit: Int? = null)
data class Warning(val camera: Camera, val metres: Int)

fun nearestCamera(fix: Fix, cameras: Iterable<Camera>, radius: Int = 600): Warning? {
    val course = fix.bearing ?: return null
    return cameras.asSequence().mapNotNull { camera ->
        val d = fix.point.distance(camera.point)
        if (d > radius || angleDifference(course, fix.point.bearing(camera.point)) > 30 ||
            (camera.heading != null && angleDifference(course, camera.heading) > 60)) null
        else Warning(camera, d.roundToInt())
    }.minByOrNull { it.metres }
}
