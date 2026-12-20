package com.wocami.wocanav.data

import android.os.SystemClock
import com.wocami.wocanav.nav.Camera
import com.wocami.wocanav.nav.Point
import com.wocami.wocanav.nav.SpeedLimits
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.zip.GZIPInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private const val NAVBRIDGE = "https://raw.githubusercontent.com/DangLamTung/navbridge/main/assets/offline_map/vietnam_cameras.json"
private const val OVERPASS = "https://overpass-api.de/api/interpreter"

internal data class Validators(val etag: String? = null, val modified: String? = null)
internal data class Download(val bytes: ByteArray, val validators: Validators)

private fun download(url: String, query: String? = null, cached: Validators = Validators()): Download? {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 12000
        connection.readTimeout = 60000
        connection.setRequestProperty("User-Agent", com.wocami.wocanav.nav.userAgent)
        cached.etag?.let { connection.setRequestProperty("If-None-Match", it) }
        cached.modified?.let { connection.setRequestProperty("If-Modified-Since", it) }
        if (query == null) connection.setRequestProperty("Accept-Encoding", "gzip")
        if (query != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            connection.outputStream.use { it.write(("data=" + URLEncoder.encode(query, "UTF-8")).toByteArray()) }
        }
        if (connection.responseCode == 304 && cached != Validators()) return null
        check(connection.responseCode == 200 && connection.getHeaderField("Content-Range") == null) {
            "HTTP ${connection.responseCode}"
        }
        val bytes = connection.inputStream.use { it.readBytes() }
        val length = connection.contentLengthLong
        check(length < 0 || length == bytes.size.toLong())
        val body = if (connection.contentEncoding.equals("gzip", true))
            GZIPInputStream(bytes.inputStream()).use { it.readBytes() } else bytes
        return Download(body, Validators(connection.getHeaderField("ETag"), connection.getHeaderField("Last-Modified")))
    } finally {
        connection.disconnect()
    }
}

// NavBridge sources vary. Keep all cameras even when there is no vehicle-specific speed.
private fun cameraLimit(row: JSONObject): Int? {
    fun speed(vararg keys: String) = keys.firstNotNullOfOrNull { SpeedLimits.numeric(row.optString(it)) }
    return SpeedLimits.motorcycleLimit(row.optString("maxspeed:motorcycle"), row.optString("maxspeed:conditional"))
        ?: speed("motorcycle_limit", "speed_limit_motorcycle", "motorcycle_speed_limit", "limit_motorcycle",
            "motorbike_limit", "motorcycleLimit", "motorbikeLimit")
        ?: listOf("limit", "speed_limit", "maxspeed").firstNotNullOfOrNull { key ->
            row.optJSONObject(key)?.let { SpeedLimits.numeric(it.optString("motorcycle"))
                ?: SpeedLimits.numeric(it.optString("motorbike")) }
        }
        ?: speed("maxspeed", "speed_limit", "limit", "speedLimit", "speed")
}

object Overpass {
    private val lock = Mutex()
    private var nextRequest = 0L
    private var cooldown = 10000L

    private suspend fun <T> request(fetch: () -> T): T = lock.withLock {
        delay((nextRequest - SystemClock.elapsedRealtime()).coerceAtLeast(0))
        nextRequest = SystemClock.elapsedRealtime() + 10000
        val result = try {
            fetch()
        } catch (e: Exception) {
            cooldown = (cooldown * 2).coerceAtMost(120000L)
            nextRequest = SystemClock.elapsedRealtime() + cooldown
            throw e
        }
        cooldown = 10000L
        currentCoroutineContext().ensureActive()
        result
    }

    suspend fun tile(tile: Tile, db: NavDatabase) {
        val generation = db.generation
        val query = """[out:json][timeout:45];(
            node[highway=traffic_signals](${tile.bbox});
            node[railway~"^(level_crossing|crossing)$"](${tile.bbox});
            nw[traffic_calming~"^(bump|hump|table|cushion|rumble_strip)$"](${tile.bbox});
            way[highway][maxspeed](${tile.bbox});
            way[highway]["maxspeed:motorcycle"](${tile.bbox});
            way[highway]["maxspeed:conditional"](${tile.bbox});
            way[highway~"^(motorway|trunk|primary|secondary|tertiary|residential|unclassified|living_street|service)(_link)?$"](${tile.bbox});
            );out geom;"""
        val elements = request {
            val result = JSONObject(checkNotNull(download(OVERPASS, query)).bytes.decodeToString())
            check(!result.has("remark")) { result.optString("remark") }
            result.getJSONArray("elements")
        }
        db.save(tile, elements, generation)
    }

    internal suspend fun cameras(cached: Validators): Download? = request {
        val query = """[out:json][timeout:45];area["ISO3166-1"="VN"][admin_level=2]->.vn;
            node[highway=speed_camera](area.vn);out body;out count;"""
        download("$OVERPASS?data=" + URLEncoder.encode(query, "UTF-8"), cached = cached)
    }

    internal fun parseCameras(result: JSONObject): List<Camera> {
        require(!result.has("remark"))
        val elements = result.getJSONArray("elements")
        val count = elements.length() - 1
        require(count > 0)
        val footer = elements.getJSONObject(count)
        require(footer.getString("type") == "count" && footer.getJSONObject("tags").getInt("nodes") == count)
        return buildList {
            for (i in 0 until count) {
                val node = elements.getJSONObject(i)
                val tags = node.getJSONObject("tags")
                require(node.getString("type") == "node" && tags.getString("highway") == "speed_camera")
                val direction = tags.optString("direction").toDoubleOrNull()?.takeIf { it in 0.0..360.0 }
                val limit = cameraLimit(tags)
                add(Camera(Point(node.getDouble("lat"), node.getDouble("lon")), direction, "speed_camera",
                    "speed", "osm", tags.optString("name", "Camera tốc độ"), limit))
            }
        }
    }
}

object NavBridge {
    internal fun cameras(cached: Validators) = download(NAVBRIDGE, cached = cached)

    fun parse(json: String) = parse(JSONObject(json).getJSONArray("cameras"))

    internal fun parse(rows: JSONArray): List<Camera> {
        return buildList {
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val lat = row.optDouble("lat")
                val lng = row.optDouble("lng")
                if (lat !in -90.0..90.0 || lng !in -180.0..180.0) continue
                val source = row.optString("source").trim().lowercase().ifBlank { "khác" }
                add(Camera(Point(lat, lng), row.optDouble("heading").takeIf { it in 0.0..360.0 },
                    row.optString("type"), row.optString("focus"), source, row.optString("name"), cameraLimit(row)))
            }
        }
    }
}

internal fun validateCameras(rows: List<Camera>) {
    require(rows.isNotEmpty())
    require(rows.all { it.point.lat in 8.0..23.5 && it.point.lng in 102.0..110.0 &&
        it.source != "manual" && it.source != "user" })
}

internal fun parseCameraDownload(origin: String, bytes: ByteArray, excluded: Set<String>): List<Camera> {
    val tokener = JSONTokener(bytes.decodeToString(throwOnInvalidSequence = true))
    val document = tokener.nextValue() as JSONObject
    require(tokener.nextClean() == '\u0000')
    val rows = when (origin) {
        "overpass" -> Overpass.parseCameras(document)
        "navbridge" -> {
            val entries = document.getJSONArray("cameras")
            NavBridge.parse(entries).also { require(it.size == entries.length()) }
        }
        else -> error("Unknown camera origin")
    }
    validateCameras(rows)
    return if (origin == "navbridge") rows.filterNot { it.source in excluded } else rows
}
