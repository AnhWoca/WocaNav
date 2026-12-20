package com.wocami.wocanav

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import com.wocami.wocanav.nav.DriveState
import com.wocami.wocanav.nav.Fix
import com.wocami.wocanav.nav.Route
import com.wocami.wocanav.nav.RouteProgress
import com.wocami.wocanav.protocol.BandApp
import com.wocami.wocanav.protocol.BandSession
import com.wocami.wocanav.protocol.RpkClient
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class ActiveTrip(
    val routes: List<Route>, val selected: Int, val name: String,
    val progress: RouteProgress? = null, val rerouting: Boolean = false, val retry: Boolean = false
) {
    val route get() = routes[selected]
}

data class BandBattery(val level: Int, val charging: Boolean, val at: Long)

data class NavStatus(
    val serviceActive: Boolean = false,
    val running: Boolean = false,
    val simulation: Boolean = false,
    val connection: BandSession.State = BandSession.State.Idle,
    val hint: String = "",
    val battery: BandBattery? = null,
    val apps: List<BandApp>? = null,
    val install: RpkClient.InstallProgress? = null,
    val fix: Fix? = null,
    val drive: DriveState = DriveState(),
    val trip: ActiveTrip? = null,
    val mapLatencyMs: Long? = null,
    val bandMap: android.graphics.Bitmap? = null,
    val preview: String = "",
    val sent: String = ""
)

object NavRuntime {
    internal val alerts = BandAlerts(::record)
    internal var phone: PhoneCalls? = null
    internal var selectRoute: ((Route) -> Unit)? = null
    val status = MutableStateFlow(NavStatus())
    val log = mutableStateListOf<String>()
    private val main = Handler(Looper.getMainLooper())
    private val time = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
    var command: ((RpkClient.() -> Unit) -> Unit)? = null
    internal var requestBattery: (() -> Boolean)? = null

    fun record(line: String) = append(line, Log.INFO)
    fun warn(line: String) = append(line, Log.WARN)

    private fun append(line: String, priority: Int) {
        Log.println(priority, "WocaNav", line)
        val entry = "${LocalTime.now().format(time)}  $line"
        main.post {
            log += entry
            if (log.size > 2000) log.subList(0, log.size - 2000).clear()
        }
    }
}
