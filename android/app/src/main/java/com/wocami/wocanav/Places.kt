package com.wocami.wocanav

import android.content.SharedPreferences
import androidx.compose.runtime.*
import com.wocami.wocanav.nav.Point
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

internal data class RecentPlace(val destination: Destination, val time: Long)

internal data class PlaceBook(
    val recent: List<RecentPlace> = emptyList(),
    val home: Destination? = null,
    val work: Destination? = null
) {
    fun visit(place: Destination, time: Long): PlaceBook {
        val entries = listOf(RecentPlace(place, time)) + recent
        return copy(recent = entries.distinctBy { it.destination.navigationUri }.take(10))
    }

    private fun Destination.json() = JSONObject().put("name", name).put("address", address)
        .put("lat", point?.lat).put("lng", point?.lng).put("query", query)
        .put("waypoints", JSONArray(waypoints)).put("origin", origin)

    fun encode() = JSONObject().put("home", home?.json()).put("work", work?.json())
        .put("recent", JSONArray(recent.map { it.destination.json().put("time", it.time) })).toString()

    companion object {
        private fun JSONObject.place(): Destination {
            val point = if (has("lat") && has("lng")) Point(getDouble("lat"), getDouble("lng")) else null
            val via = optJSONArray("waypoints")
            return Destination(getString("name"), optString("address"), point,
                via?.let { List(it.length(), it::getString) }.orEmpty(), getString("query"),
                optString("origin").takeIf { it.isNotBlank() })
        }

        fun decode(raw: String?): PlaceBook = runCatching {
            val json = JSONObject(raw ?: return PlaceBook())
            val items = json.getJSONArray("recent")
            PlaceBook(List(minOf(10, items.length())) { i ->
                val item = items.getJSONObject(i)
                RecentPlace(item.place(), item.getLong("time"))
            }, json.optJSONObject("home")?.place(), json.optJSONObject("work")?.place())
        }.getOrDefault(PlaceBook())
    }
}

internal class ShareRequest(val place: Destination? = null, val loading: Boolean = false, val debug: Boolean = false,
                           val routeTo: Boolean = false, val simulateRoute: Boolean = false)

internal class Places(private val prefs: SharedPreferences, private val scope: CoroutineScope) {
    var woca by mutableStateOf(prefs.getBoolean("woca", true))
        private set

    fun source(inApp: Boolean) {
        woca = inApp
        prefs.edit().putBoolean("woca", inApp).apply()
    }

    fun routeTo(point: Point, simulate: Boolean) {
        dismiss()
        request = ShareRequest(Destination("${point.lat},${point.lng}", point = point), routeTo = true, simulateRoute = simulate)
    }

    var book by mutableStateOf(read())
        private set
    var request by mutableStateOf<ShareRequest?>(null)
        private set
    private var parsing: Job? = null

    private fun read() = PlaceBook.decode(prefs.getString("book", null))
    fun refresh() { book = read() }

    private fun save(value: PlaceBook) {
        book = value
        prefs.edit().putString("book", value.encode()).apply()
    }

    fun pin(place: Destination, home: Boolean) =
        save(if (home) read().copy(home = place) else read().copy(work = place))

    fun rememberPlace(place: Destination, original: Destination? = null) {
        val current = read()
        val history = if (original == null) current else current.copy(
            recent = current.recent.filterNot { it.destination == original })
        save(history.visit(place, System.currentTimeMillis()))
    }

    fun dismiss() {
        parsing?.cancel()
        request = null
    }

    fun confirm(place: Destination) {
        dismiss()
        request = ShareRequest(place)
    }

    fun receive(text: String, subject: String? = null, debug: Boolean = false) {
        dismiss()
        request = ShareRequest(loading = true, debug = debug)
        parsing = scope.launch {
            // Bound the UI wait even if DNS or a socket read takes longer than its timeout.
            val lookup = scope.async(Dispatchers.IO) { MapsShare.parse(text, subject) }
            val place = try {
                withTimeoutOrNull(5000) { lookup.await() }
                    ?: withContext(Dispatchers.Default) { MapsShare.parse(text, subject) { null } }
            } finally {
                lookup.cancel()
            }
            if (debug) NavRuntime.record("shareText → $place")
            if (place != null) rememberPlace(place)
            request = if (debug && place == null) null else ShareRequest(place, debug = debug)
        }
    }
}
