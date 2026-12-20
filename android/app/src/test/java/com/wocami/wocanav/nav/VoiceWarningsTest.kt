package com.wocami.wocanav.nav

import org.junit.Assert.*
import org.junit.Test

class VoiceWarningsTest {
    private val defaults = VoiceOption.entries.filter { it.default }.toSet()
    private val camera = HanoiDrive.camera
    private val fix = Fix(camera.point, camera.heading, 54)
    private var state = VoiceState()

    private fun tick(time: Long, speed: Int = 54, limit: Limit? = Limit(50),
                     threshold: Int = 3, options: Set<VoiceOption> = defaults,
                     metres: Int? = null, motorway: Boolean = false): List<String> {
        val drive = DriveState(speed = speed, limit = limit, camera = metres?.let { Warning(camera, it) },
            threshold = threshold, motorway = motorway)
        val (next, phrases) = state.next(drive, fix.copy(arrivedAt = time, speed = speed), options)
        state = next
        return phrases
    }

    @Test fun phrasesAndCameraEdges() {
        assertEquals("Phía trước 500 mét có camera phạt nguội, giới hạn 50", Phrases.ahead(Warning(camera, 477)))
        assertEquals("Phía trước 450 mét có camera phạt nguội", Phrases.ahead(Warning(camera.copy(limit = null), 474)))
        assertEquals("Bạn đang vượt tốc độ, giới hạn 40", Phrases.over(40))
        assertEquals("Giới hạn 60", Phrases.change(60))
        assertEquals(setOf(VoiceOption.AHEAD, VoiceOption.OVER, VoiceOption.MOTORWAY), defaults)
        assertTrue(VoiceState().next(DriveState(camera = Warning(camera, 150)), fix, defaults).second.isEmpty())
        val opts = defaults + VoiceOption.CLOSE
        assertTrue(tick(0, metres = 501).isEmpty())
        assertEquals(1, tick(1, metres = 500).size)
        assertTrue(tick(2, metres = 480).isEmpty())
        assertTrue(tick(3).isEmpty())
        assertEquals(listOf("Camera ở ngay phía trước"), tick(4, options = opts, metres = 150))
        assertTrue(tick(5, options = opts, metres = 145).isEmpty())
    }

    @Test fun simulatedCameraActuallySpeaksOnceWithDefaults() {
        val phrases = (0..320).flatMap { seconds ->
            val (position, text) = HanoiDrive.sample(seconds.toDouble(), "")
            val drive = DriveState(text, position.speed, Limit(50, true), nearestCamera(position, listOf(camera)))
            val (next, result) = state.next(drive, position.copy(arrivedAt = seconds * 1000L), defaults)
            state = next
            result
        }
        assertEquals(listOf("Phía trước 500 mét có camera phạt nguội, giới hạn 50"), phrases)
    }

    @Test fun warningRequiresContinuousExcessAndThrottles() {
        for (threshold in listOf(0, 3, 5)) {
            state = VoiceState()
            fun at(ms: Long, extra: Int = 1) = tick(ms, 50 + threshold + extra, threshold = threshold)
            assertTrue(at(0).isEmpty())
            assertTrue(at(2999, 0).isEmpty())
            assertTrue(at(3000).isEmpty())
            assertTrue(at(5999).isEmpty())
            assertEquals(listOf(Phrases.over(50)), at(6000))
            assertTrue(at(35999).isEmpty())
            assertEquals(listOf(Phrases.over(50)), at(36000))
            assertTrue(at(37000, 0).isEmpty())
            assertTrue(at(38000).isEmpty())
            assertTrue(at(42000).isEmpty())
        }
    }

    @Test fun estimatesRequireOptInAndMissingFixResetsTimer() {
        val estimated = Limit(50, true)
        assertTrue(tick(0, limit = estimated).isEmpty())
        assertTrue(tick(5000, limit = estimated).isEmpty())
        val options = defaults + VoiceOption.ESTIMATES
        assertTrue(tick(6000, limit = estimated, options = options).isEmpty())
        state = state.next(DriveState(), null, options).first
        assertTrue(tick(9000, limit = estimated, options = options).isEmpty())
        assertEquals(listOf(Phrases.over(50)), tick(12000, limit = estimated, options = options))
        assertTrue(tick(45000, options = emptySet()).isEmpty())
    }

    @Test fun stableLimitChangeOnlyAndMotorwayOncePerEntry() {
        fun observe(ms: Long, n: Int, est: Boolean = false) =
            tick(ms, 30, Limit(n, est), options = defaults + VoiceOption.CHANGE)
        assertTrue(observe(0, 50).isEmpty())
        assertTrue(observe(5000, 50).isEmpty())
        assertTrue(observe(6000, 60).isEmpty())
        assertTrue(observe(10999, 60).isEmpty())
        assertTrue(observe(11000, 60, true).isEmpty())
        assertTrue(observe(19000, 60).isEmpty())
        assertEquals(listOf(Phrases.change(60)), observe(24000, 60))
        assertTrue(observe(34000, 60).isEmpty())
        fun banned(ms: Long) = tick(ms, limit = null, motorway = true)
        assertEquals(listOf(MOTORWAY_ALERT), banned(35000))
        assertTrue(banned(36000).isEmpty())
        tick(37000, limit = null)
        assertTrue(banned(38000).isEmpty())
        observe(39000, 50)
        assertEquals(listOf(MOTORWAY_ALERT), banned(40000))
    }
}
