package com.wocami.wocanav.nav

import kotlin.math.roundToInt

/** Fixed debug trace along Lý Thường Kiệt, Lê Duẩn, Hàng Lọng, Yết Kiêu, Trần Hưng Đạo and Quán Sứ. */
object HanoiDrive {
    val points = listOf(
        Point(21.022173, 105.854453), Point(21.025942, 105.841523),
        Point(21.021993, 105.841436), Point(21.021558, 105.843097),
        Point(21.023517, 105.843735), Point(21.023300, 105.844583),
        Point(21.024907, 105.845126), Point(21.023226, 105.850820)
    )
    private val turns = listOf("left" to "Lê Duẩn", "left" to "Hàng Lọng", "left" to "Yết Kiêu",
        "right" to "Trần Hưng Đạo", "left" to "Quán Sứ", "right" to "Lý Thường Kiệt", "arrive" to "Bà Triệu")
    private val lengths = points.zipWithNext(Point::distance)
    val length = lengths.sum()
    val camera = Camera(Point(21.023847, 105.848680), points[0].bearing(points[1]),
        "speed_camera", "speed", "demo", "Camera mô phỏng", 50)

    /** Opt-in debug fixtures only. At 40 km/h a 35 sign distinguishes margins +3 and +5. */
    internal fun testRoad(seconds: Double): Way {
        val road = Way(emptyList(), "primary", "80", urban = true)
        return when {
            seconds < 6 -> road.copy(motorcycle = "50")
            seconds < 16 -> road.copy(motorcycle = "35")
            seconds < 22 -> road.copy(highway = "motorway")
            else -> road
        }
    }

    fun sample(seconds: Double, eta: String, latencyMs: Long? = null): Pair<Fix, Guidance> {
        val travelled = (seconds * 40 / 3.6).coerceIn(0.0, length)
        var along = travelled
        var i = 0
        while (i < lengths.lastIndex && along >= lengths[i]) along -= lengths[i++]
        val a = points[i]
        val b = points[i + 1]
        val t = along / lengths[i]
        val p = Point(a.lat + (b.lat - a.lat) * t, a.lng + (b.lng - a.lng) * t)
        val speed = if (travelled < length) 40 else 0
        val turn = points.getOrNull(i + 2)?.let { Turn(lengths[i] - along, b.bearing(it)) }
        return Fix(p, a.bearing(b), speed, turn = turn) to
            (lengths[i] - along).let { d ->
                val (dist, unit) = formatDistance((d - leadMetres(speed, latencyMs)).coerceAtLeast(0.0))
                Guidance(turns[i].first, dist, unit, turns[i].second, eta,
                    formatDistance(length - travelled).let { "${it.first} ${it.second}" })
            }
    }

    /** 1350 → ("1,4", "km"); 120 → ("120", "m"), rounded to 10 m under 1 km. */
    fun formatDistance(metres: Double): Pair<String, String> =
        if (metres >= 1000) String.format(java.util.Locale.ROOT, "%.1f", metres / 1000).replace('.', ',') to "km"
        else ((metres / 10).roundToInt() * 10).toString() to "m"
}
