package com.wocami.wocanav

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class BandBatteryTest {
    @Test fun noticeAndSpeechFireOncePerTripEvenAcrossReconnects() = runBlocking {
        val notices = mutableListOf<String>()
        val speech = mutableListOf<String>()
        val status = MutableStateFlow(NavStatus(battery = BandBattery(15, false, 0)))
        fun watchTrip() = launch(start = CoroutineStart.UNDISPATCHED) {
            status.warnLowBatteryOnce(notices::add, speech::add)
        }
        suspend fun level(value: Int?) {
            status.value = NavStatus(running = true, battery = value?.let { BandBattery(it, false, 1) })
            yield()
        }

        val first = watchTrip()
        level(null)
        level(16)
        assertTrue(notices.isEmpty() && speech.isEmpty())
        level(15)
        assertTrue(first.isCompleted)
        level(null)
        level(15)
        assertEquals(listOf("Pin vòng còn 15%"), notices)
        assertEquals(listOf("Pin vòng tay còn mười lăm phần trăm"), speech)

        // A new trip can start with the last known reading already at 15%.
        assertTrue(watchTrip().isCompleted)
        assertEquals(2, notices.size)
        assertEquals(2, speech.size)
    }
}
