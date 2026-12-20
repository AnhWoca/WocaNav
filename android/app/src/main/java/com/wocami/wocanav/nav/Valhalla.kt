package com.wocami.wocanav.nav

import com.wocami.wocanav.BuildConfig
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

internal const val DEFAULT_ROUTE_URL = "https://valhalla1.openstreetmap.de/route"
internal val userAgent = "WocaNav/${BuildConfig.VERSION_NAME} (personal use)"
internal fun encodeParam(value: String) = URLEncoder.encode(value, "UTF-8")

/** One gate per public service, shared by preview, active rides and retries. */
internal class RequestGate {
    private val lock = Mutex()
    private var last: Long? = null

    suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        lock.withLock {
            last?.let { delay(1001 - (System.nanoTime() - it) / 1_000_000) }
            ensureActive()
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 8000
                connection.readTimeout = 15000
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("User-Agent", userAgent)
                last = System.nanoTime()
                val code = connection.responseCode
                if (code != 200) {
                    val body = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty().take(300)
                    android.util.Log.w("WocaNav", "HTTP $code ${url.take(400)} → $body")
                    error(if ("\"error_code\":154" in body) "Quãng đường quá xa (giới hạn 200 km)" else "HTTP $code")
                }
                connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                connection.disconnect()
            }
        }
    }
}

internal class Valhalla(private val endpoint: String) : RouteProvider {
    override suspend fun route(locations: List<Point>, vehicle: Vehicle): List<Route> = withContext(Dispatchers.Default) {
        val key = endpoint + "?json=" + encodeParam(request(locations, vehicle).toString())
        cacheLock.withLock {
            last?.takeIf { it.key == key && System.nanoTime() - it.time < 600_000_000_000L }?.routes
                ?: parse(gate.get(key)).also { last = Cache(key, System.nanoTime(), it) }
        }
    }

    companion object {
        private val gate = RequestGate()
        private val cacheLock = Mutex()
        private class Cache(val key: String, val time: Long, val routes: List<Route>)
        private var last: Cache? = null

        fun request(locations: List<Point>, vehicle: Vehicle): JSONObject {
            require(locations.size >= 2)
            val costs = JSONObject().put("top_speed", vehicle.maximum).put("use_highways", 0).put("use_tolls", 0)
            return JSONObject().put("locations", JSONArray(locations.map {
                JSONObject().put("lat", it.lat).put("lon", it.lng).put("type", "break")
            })).put("costing", "motor_scooter").put("costing_options", JSONObject().put("motor_scooter", costs))
                .put("language", "vi-VN").put("units", "kilometers").put("alternates", 2)
                .put("directions_options", JSONObject().put("language", "vi-VN").put("units", "kilometers"))
        }

        fun parse(body: String): List<Route> {
            val root = JSONObject(body)
            return buildList {
                add(trip(root.getJSONObject("trip")))
                val others = root.optJSONArray("alternates") ?: return@buildList
                for (i in 0 until others.length()) add(trip(others.getJSONObject(i).getJSONObject("trip")))
            }
        }

        private fun trip(json: JSONObject): Route {
            val summary = json.getJSONObject("summary")
            val seconds = summary.getDouble("time")
            val legs = json.getJSONArray("legs")
            val points = mutableListOf<Point>()
            val steps = mutableListOf<Maneuver>()
            var elapsed = 0.0
            for (i in 0 until legs.length()) {
                val leg = legs.getJSONObject(i)
                val shape = decode(leg.getString("shape"))
                val overlap = if (points.lastOrNull() == shape.first()) 1 else 0
                val base = points.size - overlap
                points.addAll(shape.drop(overlap))
                val maneuvers = leg.getJSONArray("maneuvers")
                for (j in 0 until maneuvers.length()) {
                    val m = maneuvers.getJSONObject(j)
                    val type = m.getInt("type")
                    val index = m.getInt("begin_shape_index")
                    require(index in shape.indices)
                    // A leg starts on the road we are already following. Its first decision
                    // is at the beginning of the following maneuver.
                    if (type !in 1..3) {
                        val stop = type in 4..6 && i < legs.length() - 1
                        val arrow = if (stop) "straight" else arrow(type)
                        val text = if (stop) "Đến điểm dừng thứ ${i + 1}" else
                            m.optString("verbal_transition_alert_instruction").ifBlank { m.getString("instruction") }
                                .substringBefore(". Rồi ").substringBefore("/Đường ").trimEnd('.').take(120)
                        val street = m.optJSONArray("street_names")?.optString(0).orEmpty().ifBlank { text }
                        steps += Maneuver(base + index, arrow, street, text, (seconds - elapsed).coerceAtLeast(0.0), stop)
                    }
                    elapsed += m.optDouble("time", 0.0)
                }
            }
            return Route(points, steps, seconds, summary.getDouble("length") * 1000)
        }

        private fun arrow(type: Int) = when (type) {
            in 4..6 -> "arrive"
            9, 18, 20, 23, 37 -> "slight-right"
            10, 11 -> "right"
            12, 13 -> "u-turn"
            14, 15 -> "left"
            16, 19, 21, 24, 38 -> "slight-left"
            26, 27 -> "roundabout"
            else -> "straight"
        }

        private fun decode(s: String): List<Point> = buildList {
            var cursor = 0
            fun delta(): Int {
                var bits = 0
                var shift = 0
                do {
                    val n = s[cursor++].code - 63
                    require(n in 0..63 && shift <= 30)
                    bits = bits or ((n and 31) shl shift)
                    shift += 5
                } while (n >= 32)
                return (bits ushr 1) xor -(bits and 1)
            }
            var lat = 0
            var lon = 0
            while (cursor < s.length) {
                lat += delta()
                lon += delta()
                require(lat in -90000000..90000000 && lon in -180000000..180000000)
                add(Point(lat / 1e6, lon / 1e6))
            }
        }
    }
}
