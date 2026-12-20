package com.wocami.wocanav.nav

import kotlin.math.roundToInt

internal enum class VoiceOption(val label: String, val default: Boolean) {
    AHEAD("Camera phía trước", true),
    CLOSE("Camera ở ngay phía trước (150 m)", false),
    OVER("Vượt tốc độ", true),
    ESTIMATES("Cảnh báo cả giới hạn ước tính", false),
    CHANGE("Thay đổi giới hạn tốc độ", false),
    MOTORWAY("Cấm xe máy đi cao tốc", true),
    BLUETOOTH("Chỉ đọc khi có tai nghe/loa Bluetooth", false)
}

internal object Phrases {
    fun ahead(warning: Warning): String {
        val metres = (warning.metres / 50.0).roundToInt() * 50
        return "Phía trước $metres mét có camera phạt nguội" +
            (warning.camera.limit?.let { ", giới hạn $it" } ?: "")
    }
    const val CLOSE = "Camera ở ngay phía trước"
    fun over(limit: Int) = "Bạn đang vượt tốc độ, giới hạn $limit"
    fun change(limit: Int) = "Giới hạn $limit"
}

internal data class VoiceState(
    val cameras: Map<Camera, Int> = emptyMap(),
    val overSince: Long? = null,
    val lastOver: Long? = null,
    val stable: Int? = null,
    val candidate: Int? = null,
    val candidateSince: Long = 0,
    val motorway: Boolean = false
) {
    /** Consume GPS observations only. Timers use the monotonic arrival time of each fix. */
    fun next(drive: DriveState, fix: Fix?, options: Set<VoiceOption>, warnAt: Int = 500): Pair<VoiceState, List<String>> {
        if (fix == null) return copy(overSince = null, candidate = null) to emptyList()
        val now = fix.arrivedAt
        val phrases = mutableListOf<String>()
        if (drive.motorway && !motorway && VoiceOption.MOTORWAY in options) phrases += MOTORWAY_ALERT

        val seen = cameras.filterKeys { fix.point.distance(it.point) <= maxOf(650, warnAt + 50) }.toMutableMap()
        drive.camera?.let { (camera, distance) ->
            val level = when {
                distance <= 150 -> 2
                distance <= warnAt -> 1
                else -> 0
            }
            val previous = seen[camera] ?: 0
            if (level > previous) {
                seen[camera] = level
                if (level == 2 && VoiceOption.CLOSE in options) phrases += Phrases.CLOSE
                else if (level == 1 && VoiceOption.AHEAD in options)
                    phrases += Phrases.ahead(drive.camera)
            }
        }

        val limit = drive.limit
        val eligible = drive.over && VoiceOption.OVER in options && limit != null &&
            (!limit.estimated || VoiceOption.ESTIMATES in options)
        val since = if (eligible) overSince ?: now else null
        val warn = since != null && now - since >= 3000 && (lastOver == null || now - lastOver >= 30000)
        if (warn) phrases += Phrases.over(requireNotNull(limit).value)

        val value = limit?.takeUnless { it.estimated }?.value
        val start = if (candidate == value) candidateSince else now
        // The initial match establishes a baseline. Ignore brief changes or gaps in matching.
        var confirmed = stable ?: value
        if (value != null && value != confirmed && now - start >= 5000) {
            confirmed = value
            if (VoiceOption.CHANGE in options) phrases += Phrases.change(value)
        }
        return VoiceState(seen, since, if (warn) now else lastOver, confirmed, value, start,
            drive.motorway || (motorway && limit == null)) to phrases
    }
}
