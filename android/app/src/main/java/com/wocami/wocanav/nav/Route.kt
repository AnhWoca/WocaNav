package com.wocami.wocanav.nav

import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.*

fun interface RouteProvider {
    suspend fun route(locations: List<Point>, vehicle: Vehicle): List<Route>
}

data class Maneuver(val index: Int, val arrow: String, val street: String, val instruction: String,
                    val secondsLeft: Double, val stop: Boolean = false)

class Route(val points: List<Point>, val steps: List<Maneuver>, val seconds: Double, val metres: Double) {
    val offsets = DoubleArray(points.size)
    init {
        require(points.size >= 2 && steps.isNotEmpty())
        for (i in 1..points.lastIndex) offsets[i] = offsets[i - 1] + points[i - 1].distance(points[i])
        require(offsets.last() > 0 && steps.last().index == points.lastIndex)
    }

    val length get() = offsets.last()
    fun at(step: Maneuver) = offsets[step.index]

    fun sample(metres: Double, now: Long, speed: Int = 30): Fix {
        val d = metres.coerceIn(0.0, length)
        val found = offsets.binarySearch(d)
        val i = (if (found >= 0) found else -found - 2).coerceIn(0, points.lastIndex - 1)
        val a = points[i]
        val b = points[i + 1]
        val f = (d - offsets[i]) / (offsets[i + 1] - offsets[i]).coerceAtLeast(.001)
        return Fix(Point(a.lat + (b.lat - a.lat) * f, a.lng + (b.lng - a.lng) * f),
            a.bearing(b), if (d < length) speed else 0, now)
    }

    // Prefer the nearby continuation at a crossing. Still measure actual perpendicular
    // error against the whole route, even when the rider rejoins it much farther ahead.
    fun project(p: Point, previous: Double? = null): Projection {
        var best = Double.POSITIVE_INFINITY
        var along = 0.0
        var nearest = Double.POSITIVE_INFINITY
        val eastScale = 111195 * cos(Math.toRadians(p.lat))
        var x = (points.first().lng - p.lng) * eastScale
        var y = p.north(points.first())
        for (i in 1..points.lastIndex) {
            val bx = (points[i].lng - p.lng) * eastScale
            val by = p.north(points[i])
            val dx = bx - x
            val dy = by - y
            val t = (-(x * dx + y * dy) / (dx * dx + dy * dy).coerceAtLeast(.00001)).coerceIn(0.0, 1.0)
            val distance = hypot(x + dx * t, y + dy * t)
            nearest = min(nearest, distance)
            val offset = offsets[i - 1] + t * (offsets[i] - offsets[i - 1])
            val score = distance + if (previous == null) 0.0 else min(25.0, abs(offset - previous) * .06)
            if (score < best) {
                best = score
                along = offset
            }
            x = bx
            y = by
        }
        return Projection(along, nearest)
    }
}

data class Projection(val along: Double, val error: Double)

internal class OffRoute {
    private var since: Long? = null
    fun update(distance: Double, now: Long): Boolean {
        if (distance <= 40) since = null
        else if (since == null) since = now
        return since?.let { now - it >= 5000 } == true
    }
}

internal class Announcements {
    private var last = -1
    private var level = 0
    fun next(index: Int, metres: Double, instruction: String): String? {
        if (index < last) return null
        if (index != last) {
            last = index
            level = 0
        }
        val stage = when {
            metres <= 15 -> 3
            metres <= 100 -> 2
            metres <= 300 -> 1
            else -> 0
        }
        if (stage <= level) return null
        level = stage
        if (stage == 3) return instruction
        val distance = (metres / 10).roundToInt() * 10
        return "Sau $distance mét, " + instruction.replaceFirstChar { it.lowercase() }
    }
}

data class RouteProgress(
    val guidance: Guidance, val seconds: Int, val next: Maneuver? = null,
    val speech: String? = null, val arrived: Boolean = false, val offRoute: Boolean = false,
    val turn: Turn? = null, val remainingStops: List<Point> = emptyList(),
    val along: Double? = null
)

internal const val ARRIVED = "Bạn đã đến nơi"
internal const val REROUTING = "Đang tìm đường mới"

internal class Navigator(private val route: Route) {
    private val off = OffRoute()
    private val voice = Announcements()
    private var along: Double? = null
    private var index = 0
    private var arrived = false
    fun lostFix() { off.update(0.0, 0) }

    fun update(fix: Fix, time: LocalTime = LocalTime.now()): RouteProgress {
        val projected = route.project(fix.point, along)
        val away = off.update(projected.error, fix.arrivedAt)
        if (projected.error <= 40) along = projected.along
        val d = along ?: 0.0
        val steps = route.steps
        while (index < steps.lastIndex && d > route.at(steps[index]) + 3) index++
        val stops = steps.asSequence().drop(index).filter { it.stop }.map { route.points[it.index] }.toList()
        val clock = DateTimeFormatter.ofPattern("HH:mm")
        if (arrived || (stops.isEmpty() && fix.point.distance(route.points.last()) <= 30)) {
            val say = ARRIVED.takeUnless { arrived }
            arrived = true
            return RouteProgress(Guidance("arrive", "0", "m", ARRIVED, time.format(clock), "0 m"),
                0, speech = say, arrived = true)
        }
        val step = steps[index]
        val distance = (route.at(step) - d).coerceAtLeast(0.0)
        val before = steps.getOrNull(index - 1)
        val segment = route.at(step) - (before?.let(route::at) ?: 0.0)
        val duration = step.secondsLeft + ((before?.secondsLeft ?: route.seconds) - step.secondsLeft) *
            (distance / segment.coerceAtLeast(.01)).coerceIn(0.0, 1.0)
        val eta = time.plusSeconds(duration.roundToLong()).format(clock)
        val (amount, unit) = HanoiDrive.formatDistance(distance)
        val (left, units) = HanoiDrive.formatDistance(route.length - d)
        val next = steps.getOrNull(index + 1)?.takeIf { route.at(it) - route.at(step) <= 150 }
        val turn = route.points.getOrNull(step.index + 1)?.let { Turn(distance, route.points[step.index].bearing(it)) }
        val say = if (projected.error <= 40) voice.next(index, distance, step.instruction) else null
        return RouteProgress(Guidance(step.arrow, amount, unit, step.street, eta, "$left $units"),
            duration.roundToInt(), next, say, offRoute = away, turn = turn, remainingStops = stops,
            along = d.takeIf { projected.error <= 40 })
    }
}

internal fun durationText(seconds: Int): String {
    val minutes = (seconds + 59) / 60
    return if (minutes < 60) "$minutes phút" else "${minutes / 60} giờ ${minutes % 60} phút"
}
