package com.wocami.wocanav

import android.content.Context
import com.wocami.wocanav.nav.*

internal val puckKeys = listOf("arrow", "dot", "bike", "car")
internal val routeColors = listOf(0xff2f80ed, 0xff16b981, 0xff8751eb, 0xfff79024, 0xffef4444)
internal val turnColors = listOf(0xffffffff, 0xffffdc42, 0xff152032)
internal val cameraOrigins = setOf("overpass", "navbridge")
internal val personalSources = setOf("vietmap", "waze")

internal data class DisplaySettings(
    val map: Boolean = true, val theme: MapTheme = MapTheme.LIGHT,
    val north: Boolean = false, val zoom: Int = 1, val quality: Int = 2,
    val color: Int = 0, val turn: Int = 0, val position: Int = 0,
    val size: Int = 0, val info: Int = 0, val light: Int = 0, val hand: Int = 0,
    val speed: Boolean = true, val limit: Boolean = true, val camera: Boolean = true,
    val origins: Set<String> = cameraOrigins,
    val excludedNavSources: Set<String> = personalSources,
    val threshold: Int = 3, val warning: Int = 500,
    val patterns: Patterns = Patterns(),
    val hazards: Set<HazardKind> = HazardKind.entries.toSet(),
    val hazardSilent: Boolean = false
) {
    fun payload(drive: DriveState, style: MapStyle) = BandPayload(
        drive, style, map, puckKeys[position], speed, limit, camera,
        size, info, light, hand, north, zoom, quality, routeColors[color].toInt(), turnColors[turn].toInt()
    )

    fun cameraFor(camera: MapCamera) = camera.copy(
        zoom = camera.zoom + (zoom - 1) * 0.75,
        bearing = if (north) 0.0 else camera.bearing
    )
}

/** One preference transaction per edit. The service also observes edits while GPS is stationary. */
internal class DisplayStore(context: Context) {
    val prefs = context.getSharedPreferences("nav", 0)
    fun read() = with(prefs) {
        fun index(key: String, last: Int, default: Int = 0) = getInt(key, default).coerceIn(0, last)
        DisplaySettings(
            map = getBoolean("showMap", true),
            theme = MapTheme.entries.find { it.name == getString("mapTheme", null) } ?: MapTheme.LIGHT,
            north = getBoolean("north", false), zoom = index("zoom", 2, 1), quality = index("quality", 2, 2),
            color = index("color", 4), turn = index("turn", 2), position = index("position", 3),
            size = index("size", 2), info = index("info", 2), light = index("light", 3), hand = index("hand", 1),
            speed = getBoolean("showSpeed", true), limit = getBoolean("showLimit", true),
            camera = getBoolean("camera", true),
            origins = getStringSet("origins", null)?.intersect(cameraOrigins) ?: cameraOrigins,
            excludedNavSources = getStringSet("excludedNavSources", null)?.toSet() ?: personalSources,
            threshold = getInt("threshold", 3).takeIf { it in RideSettings.thresholds } ?: 3,
            warning = getInt("warnAt", 500),
            hazards = HazardKind.entries.filterTo(mutableSetOf()) { getBoolean("hazard_${it.key}", true) },
            hazardSilent = getBoolean("hazardSilent", false),
            patterns = Patterns(List(3) { index("turnPulse$it", 3, it + 1) },
                index("cameraPulse", 3, 2), index("overPulse", 3, 3))
        )
    }

    fun save(s: DisplaySettings) {
        prefs.edit().apply {
            putBoolean("showMap", s.map)
            putString("mapTheme", s.theme.name)
            putBoolean("north", s.north)
            putInt("zoom", s.zoom)
            putInt("quality", s.quality)
            putInt("color", s.color)
            putInt("turn", s.turn)
            putInt("position", s.position)
            putInt("size", s.size)
            putInt("info", s.info)
            putInt("light", s.light)
            putInt("hand", s.hand)
            putBoolean("showSpeed", s.speed)
            putBoolean("showLimit", s.limit)
            putBoolean("camera", s.camera)
            putStringSet("origins", s.origins)
            putStringSet("excludedNavSources", s.excludedNavSources)
            putInt("threshold", s.threshold)
            putInt("warnAt", s.warning)
            HazardKind.entries.forEach { putBoolean("hazard_${it.key}", it in s.hazards) }
            putBoolean("hazardSilent", s.hazardSilent)
            s.patterns.turns.forEachIndexed { i, count -> putInt("turnPulse$i", count) }
            putInt("cameraPulse", s.patterns.camera)
            putInt("overPulse", s.patterns.over)
        }.apply()
    }
}
