package com.wocami.wocanav

import android.content.Context
import com.wocami.wocanav.nav.Vehicle
import com.wocami.wocanav.nav.DEFAULT_ROUTE_URL
import com.wocami.wocanav.nav.RouteProvider
import com.wocami.wocanav.nav.Valhalla
import com.wocami.wocanav.nav.VoiceOption

internal class RideSettings(context: Context) {
    private val prefs = context.getSharedPreferences("nav", 0)
    var endpoint: String
        get() = prefs.getString("routeUrl", null) ?: DEFAULT_ROUTE_URL
        set(value) = prefs.edit().putString("routeUrl", value).apply()
    fun provider(): RouteProvider = Valhalla(endpoint)

    var keepScreenOn: Boolean
        get() = prefs.getBoolean("keepScreenOn", false)
        set(value) = prefs.edit().putBoolean("keepScreenOn", value).apply()

    var vehicle: Vehicle
        get() = Vehicle.entries.find { it.name == prefs.getString("vehicle", null) } ?: Vehicle.MOTORCYCLE
        set(value) = prefs.edit().putString("vehicle", value.name).apply()
    var threshold: Int
        get() = prefs.getInt("threshold", 3).takeIf { it in thresholds } ?: 3
        set(value) = prefs.edit().putInt("threshold", value).apply()

    fun enabled(option: VoiceOption) = prefs.getBoolean("voice_${option.name}", option.default)
    fun toggle(option: VoiceOption, value: Boolean) =
        prefs.edit().putBoolean("voice_${option.name}", value).apply()
    fun voiceOptions() = VoiceOption.entries.filterTo(mutableSetOf(), ::enabled)

    companion object {
        val thresholds = listOf(0, 3, 5)
    }
}
