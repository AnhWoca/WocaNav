package com.wocami.wocanav.nav

import org.json.JSONObject

data class DriveState(
    val guidance: Guidance? = null, val speed: Int? = null, val limit: Limit? = null,
    val camera: Warning? = null, val vibrate: Int = 0,
    val threshold: Int = 3, val motorway: Boolean = false,
    val hazard: HazardWarning? = null, val bandHazard: HazardWarning? = null
) {
    val over get() = limit != null && speed != null && speed > limit.value + threshold
}

/** Shared immutable presentation for the Compose mirror and the Vela wire message. */
data class BandPayload(
    val drive: DriveState, val theme: MapStyle = MapStyle.LIGHT,
    val showMap: Boolean = true, val puck: String = "arrow",
    val showSpeed: Boolean = true, val showLimit: Boolean = true, val showCamera: Boolean = true,
    val size: Int = 0, val info: Int = 0, val light: Int = 0, val hand: Int = 0,
    val north: Boolean = false, val zoom: Int = 1, val quality: Int = 2,
    val routeColor: Int = 0xff2f80ed.toInt(), val turnColor: Int = -1
) {
    val visibleSpeed get() = drive.speed.takeIf { showSpeed }
    val visibleLimit get() = drive.limit.takeIf { showLimit }
    val visibleCamera get() = drive.camera.takeIf { showCamera }
    // Band 0.5.9+ draws road hazards in their own tag ("hz"), so the guidance stays untouched.
    val visibleGuidance: Guidance? get() = drive.guidance
    val idle get() = drive.guidance == null && drive.speed == null

    companion object {
        fun build(state: DriveState, theme: MapStyle = MapStyle.LIGHT) = BandPayload(state, theme).json()
    }

    fun json(): String = with(drive) {
        if (idle) return if (vibrate == 0) """{"t":"idle"}""" else
            JSONObject().put("t", "idle").put("vibrate", vibrate).toString()
        JSONObject().apply {
            put("puck", puck)
            put("showMap", showMap)
            put("northUp", north)
            put("zoom", zoom)
            put("quality", quality)
            put("size", this@BandPayload.size)
            put("info", info)
            put("light", light)
            put("hand", hand)
            put("routeColor", "#%06X".format(routeColor and 0xffffff))
            put("turnColor", "#%06X".format(turnColor and 0xffffff))
            put("t", if (visibleGuidance == null) "drive" else "nav")
            put("theme", theme.wire)
            visibleGuidance?.let {
                put("arrow", it.arrow)
                put("dist", it.dist)
                put("unit", it.unit)
                put("street", it.street)
                put("eta", it.eta)
                put("remain", it.remain)
            }
            put("speed", visibleSpeed ?: JSONObject.NULL)
            put("limit", visibleLimit?.value ?: JSONObject.NULL)
            put("est", visibleLimit?.estimated ?: false)
            put("over", over)
            if (motorway) put("alert", MOTORWAY_ALERT)
            else bandHazard?.let { put("alert", it.hazard.kind.label) }
            bandHazard?.let { put("hz", JSONObject().put("k", it.hazard.kind.key).put("d", it.metres)) }
            put("cam", visibleCamera?.let {
                JSONObject().put("d", it.metres).put("limit", it.camera.limit ?: JSONObject.NULL)
            } ?: JSONObject.NULL)
            if (guidance != null || vibrate > 0) put("vibrate", vibrate)
        }.toString()
    }
}

data class Patterns(val turns: List<Int> = listOf(1, 2, 3), val camera: Int = 2, val over: Int = 3)

/** Event edges, independent of GPS/notification update frequency and transport availability. */
class Alerts {
    private var previous: Guidance? = null
    private var close = false
    private var milestone = -1
    private var speeding = false
    private val passed = mutableMapOf<Camera, Int>()

    fun update(state: DriveState, warnAt: Int, position: Point? = null, patterns: Patterns? = null): Int {
        // Re-arm only after leaving the area, not when GPS briefly loses the heading.
        if (position != null) passed.keys.removeAll { position.distance(it.point) > maxOf(650, warnAt + 50) }
        var pulse = 0
        val g = state.guidance
        val old = previous
        if (g != null) {
            if (old == null || old.arrow != g.arrow || old.street != g.street ||
                ((old.metres ?: Int.MAX_VALUE) < 100 && (g.metres ?: 0) > 200)) {
                milestone = -1
                if (patterns == null) pulse = 1
                close = false
            }
            if (patterns != null) {
                // A skipped GPS interval should play only the nearest milestone.
                val stage = listOf(200, 100, 50).indexOfLast { (g.metres ?: Int.MAX_VALUE) <= it }
                if (stage > milestone) {
                    milestone = stage
                    pulse = patterns.turns[stage]
                }
            } else if (!close && (g.metres ?: Int.MAX_VALUE) < if ((state.speed ?: 0) > 60) 200 else 100) {
                pulse = 2
                close = true
            }
        }
        previous = g
        state.camera?.let {
            val level = when {
                it.metres <= 150 -> 2
                it.metres <= warnAt -> 1
                else -> 0
            }
            if (level > (passed[it.camera] ?: 0)) {
                passed[it.camera] = level
                pulse = maxOf(patterns?.camera ?: level, pulse)
            }
        }
        if (state.over && !speeding) pulse = maxOf(patterns?.over ?: 0, pulse)
        speeding = state.over
        return pulse
    }
}
