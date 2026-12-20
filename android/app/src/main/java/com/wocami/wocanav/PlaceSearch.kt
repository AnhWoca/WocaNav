package com.wocami.wocanav

import com.wocami.wocanav.nav.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

internal object PlaceSearch {
    private val photon = RequestGate()
    private val nominatim = RequestGate()
    private val cache = object : LinkedHashMap<String, List<Destination>>(32, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Destination>>?) = size > 40
    }

    suspend fun find(query: String, here: Point): List<Destination> = withContext(Dispatchers.IO) {
        MapsShare.coordinates(query)?.let { return@withContext listOf(Destination(query, point = it)) }
        val key = String.format(Locale.ROOT, "%.3f,%.3f|%s", here.lat, here.lng, query)
        synchronized(cache) { cache[key] }?.let { return@withContext it }
        val fuel = query.lowercase() in listOf("cây xăng", "trạm xăng")
        val search = if (fuel) "xăng" else query
        // Limit fuel searches to a local box: a country-wide name ranking can hide nearby stations.
        val bbox = if (fuel) listOf(maxOf(102.0, here.lng - .055), maxOf(8.0, here.lat - .054),
            minOf(110.0, here.lng + .055), minOf(24.0, here.lat + .054)).joinToString(",") else "102,8,110,24"
        val url = "https://photon.komoot.io/api/?q=${encodeParam(search)}&bbox=$bbox" +
            "&lat=${here.lat}&lon=${here.lng}" + if (fuel) "&limit=50&osm_tag=amenity:fuel" else "&limit=8"
        val results = runCatching { features(photon.get(url)) }.getOrDefault(emptyList())
        ensureActive()
        val matches = if (fuel) {
            results.ifEmpty { fallback("[fuel]", bbox) }.sortedBy { here.distance(it.point!!) }.take(8)
        } else results.ifEmpty { fallback(query) }
        if (matches.isNotEmpty()) synchronized(cache) { cache[key] = matches }
        matches
    }

    internal fun features(body: String): List<Destination> {
        val rows = JSONObject(body).getJSONArray("features")
        return (0 until rows.length()).mapNotNull { i ->
            val item = rows.getJSONObject(i)
            val p = item.getJSONObject("properties")
            if (!p.optString("countrycode", "VN").equals("VN", true)) return@mapNotNull null
            val coords = item.getJSONObject("geometry").getJSONArray("coordinates")
            val point = Point(coords.getDouble(1), coords.getDouble(0))
            if (point.lat !in 8.0..24.0 || point.lng !in 102.0..110.0) return@mapNotNull null
            val street = listOf(p.optString("housenumber"), p.optString("street")).joinToString(" ").trim()
            val parts = listOf(p.optString("name"), street, p.optString("district"), p.optString("city"),
                p.optString("state")).filter(String::isNotBlank).distinct()
            if (parts.isEmpty()) null else Destination(parts.first(), parts.drop(1).joinToString(", "), point)
        }
    }

    private suspend fun fallback(query: String, bbox: String = "102,8,110,24"): List<Destination> {
        val rows = JSONArray(nominatim.get("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=8" +
            "&countrycodes=vn&viewbox=$bbox&bounded=1&accept-language=vi&q=" + encodeParam(query)))
        return List(rows.length()) { i ->
            val item = rows.getJSONObject(i)
            val title = item.getString("display_name")
            Destination(title.substringBefore(','), title.substringAfter(", ", ""),
                Point(item.getDouble("lat"), item.getDouble("lon")))
        }
    }

}

internal data class TripPreview(val place: Destination, val routes: List<Route>, val selected: Int = 0) {
    val route get() = routes[selected]
}

internal suspend fun previewRoute(place: Destination, here: Point?, provider: RouteProvider, vehicle: Vehicle): TripPreview {
    suspend fun locate(name: String, bias: Point): Point =
        MapsShare.coordinates(name) ?: PlaceSearch.find(name, bias).firstOrNull()?.point
        ?: throw NoSuchElementException(name)
    val end = requireNotNull(place.point)
    val start = place.origin?.let { locate(it, here ?: end) } ?: requireNotNull(here)
    val points = mutableListOf(start)
    for (stop in place.waypoints) points += locate(stop, points.last())
    points += end
    return TripPreview(place, provider.route(points, vehicle))
}
