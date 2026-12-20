package com.wocami.wocanav.nav

import kotlin.math.*

enum class HazardKind(val key: String, val label: String, val phrase: String, val pulses: Int) {
    LIGHT("light", "Đèn giao thông", "Phía trước có đèn giao thông", 1),
    RAIL("rail", "Đường sắt", "Chú ý, phía trước có đường sắt giao cắt", 2),
    BUMP("bump", "Gờ giảm tốc", "Gờ giảm tốc phía trước", 1);

    fun radius(speed: Int) = when (this) {
        LIGHT -> if (speed >= 40) 200 else 150
        RAIL -> 300
        BUMP -> if (speed >= 25) 100 else 0
    }
}

data class Hazard(val kind: HazardKind, val point: Point, val bearing: Double? = null,
                  val direction: Double? = null) {
    fun sameApproach(other: Hazard) = kind == other.kind && point.distance(other.point) <= 25.0

    fun matches(course: Double): Boolean {
        if (direction != null && angleDifference(course, direction) > 25) return false
        if (kind != HazardKind.LIGHT || bearing == null) return true
        // A two-way street has an axis, not a prescribed travel direction.
        val angle = angleDifference(course, bearing)
        return min(angle, 180 - angle) <= 25
    }
}

data class HazardWarning(val hazard: Hazard, val metres: Int)

// Search only the local part of the route, using the navigator's progress at loops.
// Include the immediately preceding section so a passed point cannot snap to a bend ahead.
private fun Route.distanceAhead(h: Hazard, along: Double): Double? {
    val start = offsets.binarySearch((along - 30).coerceAtLeast(0.0))
    var i = if (start >= 0) start else (-start - 2).coerceAtLeast(0)
    var closest = if (h.kind == HazardKind.LIGHT) 12.0 else 15.0
    var result: Double? = null
    while (i < points.lastIndex && offsets[i] <= along + 315) {
        val a = points[i]
        val b = points[i + 1]
        val dx = a.east(b)
        val dy = a.north(b)
        val x = a.east(h.point)
        val y = a.north(h.point)
        val length2 = dx * dx + dy * dy
        if (length2 > 0) {
            val t = ((x * dx + y * dy) / length2).coerceIn(0.0, 1.0)
            val error = hypot(x - t * dx, y - t * dy)
            if (error <= closest && h.matches(a.bearing(b))) {
                closest = error
                result = offsets[i] + t * (offsets[i + 1] - offsets[i]) - along
            }
        }
        i++
    }
    return result
}

internal fun hazardsAhead(fix: Fix, hazards: List<Hazard>, route: Route? = null,
                          along: Double = route?.project(fix.point)?.along ?: 0.0): List<HazardWarning> {
    val candidates = hazards.mapNotNull { h ->
        val radius = h.kind.radius(fix.speed)
        if (radius == 0) return@mapNotNull null
        val distance = if (route != null) route.distanceAhead(h, along) ?: return@mapNotNull null
        else {
            val heading = fix.bearing ?: return@mapNotNull null
            if (!h.matches(heading) || angleDifference(heading, fix.point.bearing(h.point)) > 25)
                return@mapNotNull null
            fix.point.distance(h.point)
        }
        if (distance <= 0 || distance > radius + 1e-6) null
        else HazardWarning(h, distance.roundToInt().coerceAtLeast(1))
    }.sortedBy { it.metres }
    return buildList {
        for (candidate in candidates) if (none { it.hazard.sameApproach(candidate.hazard) }) add(candidate)
    }
}

internal class HazardQueue {
    private val announced = mutableMapOf<Hazard, Long>()
    private val pending = mutableListOf<Hazard>()
    private var active: Hazard? = null
    private var until = 0L

    // Revalidate queued approaches on every fix. Drop passed, disabled or rerouted hazards.
    fun update(ahead: List<HazardWarning>, now: Long, drive: DriveState, priority: Boolean,
               speaking: Boolean = false): HazardWarning? {
        fun current(h: Hazard) = ahead.firstOrNull { it.hazard.sameApproach(h) }
        announced.entries.removeAll { (h, time) -> now - time >= 60_000 && current(h) == null }
        pending.removeAll { current(it) == null }
        for ((h) in ahead) {
            if (announced.keys.none(h::sameApproach) && pending.none(h::sameApproach)) pending.add(h)
        }
        if (priority || drive.over || drive.motorway || (drive.guidance?.metres ?: Int.MAX_VALUE) < 100) {
            active = null
            return null
        }
        if (speaking || (now < until && active?.let(::current) != null)) return null
        val next = pending.mapNotNull(::current).minByOrNull { it.metres } ?: return null
        pending.removeAll(next.hazard::sameApproach)
        announced[next.hazard] = now
        active = next.hazard
        until = now + 4_000
        return next
    }

    fun visible(ahead: List<HazardWarning>, now: Long): HazardWarning? =
        if (now >= until) null else ahead.firstOrNull { active?.sameApproach(it.hazard) == true }
}
