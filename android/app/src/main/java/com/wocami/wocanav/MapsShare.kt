package com.wocami.wocanav

import com.wocami.wocanav.nav.Point
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

internal data class Destination(
    val name: String,
    val address: String = "",
    val point: Point? = null,
    val waypoints: List<String> = emptyList(),
    val query: String = listOf(name, address).filter { it.isNotBlank() }.joinToString(", "),
    val origin: String? = null
) {
    val coordinates get() = point?.let { "${it.lat},${it.lng}" }
    val navigationUri get() = "google.navigation:q=" +
        (coordinates ?: URLEncoder.encode(query, "UTF-8").replace("+", "%20")) + "&mode=l"
}

/** Parse after separating URL components so encoded '&', '/' and '+' stay in their place names. */
internal object MapsShare {
    private val link = Regex("""https?://[^\s<>"]+|\bgeo:[^\r\n<>"]+""", RegexOption.IGNORE_CASE)
    private const val NUMBER = """-?\d{1,3}(?:\.\d+)?"""
    private val pair = Regex("""($NUMBER),\s*($NUMBER)(?:\s*\((.*)\))?""")
    private val pin = Regex("""!3d($NUMBER)!4d($NUMBER)(?![\d.])""")
    private val viewport = Regex("""@($NUMBER),($NUMBER)(?![\d.])""")

    private fun MatchResult.point(): Point? {
        val lat = groupValues[1].toDouble()
        val lng = groupValues[2].toDouble()
        return if (lat in -90.0..90.0 && lng in -180.0..180.0) Point(lat, lng) else null
    }

    fun coordinates(text: String) = pair.matchEntire(text.trim())?.point()

    private fun decode(s: String) = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s).trim()

    fun parse(text: String, subject: String? = null, resolve: (URI) -> URI? = MapsLinks::expand): Destination? {
        val input = text.trim().take(32768)
        val match = link.find(input)
        val lines = link.replace(input, "").lineSequence().map { it.trim() }
            .filter { it.isNotBlank() && it != "Google Maps" }.toList()
        val title = lines.firstOrNull() ?: subject?.trim()?.take(512)?.takeIf {
            it.isNotBlank() && !it.equals("Google Maps", true) && !link.containsMatchIn(it)
        }
        val address = lines.drop(1).joinToString(", ")
        val raw = match?.value?.trimEnd('.', ',', '>', '…')
        val geo = raw?.takeIf { it.startsWith("geo:", true) }
        val url = if (raw == null || geo != null) null else runCatching {
            val uri = URI(raw)
            when {
                MapsLinks.full(uri) -> uri
                MapsLinks.short(uri) -> resolve(uri)?.takeIf(MapsLinks::full)
                else -> null
            }
        }.getOrNull()
        val params = (geo?.substringAfter('?', "") ?: url?.rawQuery).orEmpty()
            .split('&').associate { decode(it.substringBefore('=')) to decode(it.substringAfter('=', "")) }
        val parts = url?.rawPath.orEmpty().split('/').map(::decode)
        val dir = parts.indexOf("dir")
        // Preserve the empty origin in /dir//via/end. Never navigate to the route's camera centre.
        val stops = if (dir < 0) emptyList() else parts.drop(dir + 2)
            .takeWhile { !it.startsWith('@') && !it.startsWith("data=") }.filter(String::isNotBlank)
        val via = stops.dropLast(1) + params["waypoints"].orEmpty().split('|').map(String::trim).filter(String::isNotBlank)
        val place = parts.indexOf("place").takeIf { it >= 0 }?.let { parts.getOrNull(it + 1) }
            ?.takeIf { it.isNotBlank() && !it.startsWith('@') }
        val end = listOf(params["destination"], params["daddr"], stops.lastOrNull(), params["q"], params["query"])
            .firstOrNull { !it.isNullOrBlank() }
        val geoPoint = geo?.let { decode(it.substringAfter(':').substringBefore('?').substringBefore(';')) }
        val value = end ?: geoPoint ?: place ?: title.takeIf { raw == null }
        val coords = value?.let(pair::matchEntire)
        val route = dir >= 0 || "destination" in params || "daddr" in params
        val path = parts.joinToString("/") + params["data"].orEmpty()
        val point = when {
            coords != null -> coords.point() ?: return null
            route || geo != null -> null
            else -> pin.findAll(path).mapNotNull { it.point() }.lastOrNull()
                ?: viewport.find(path)?.point()?.takeIf { end == null }
        }
        val label = coords?.groupValues?.get(3)?.trim()?.ifEmpty { null }
        val target = value?.takeIf { coords == null && it.isNotBlank() }
        val name = label ?: target?.takeIf { route } ?: title ?: target
            ?: point?.let { "${it.lat},${it.lng}" } ?: return null
        val detail = when {
            route && target != null -> ""
            address.isNotBlank() -> address
            end != null && target != name -> target.orEmpty()
            else -> ""
        }
        val query = if (end != null && target != null) target else
            listOf(name, detail).filter(String::isNotBlank).joinToString(", ")
        val origin = (params["origin"] ?: params["saddr"] ?: if (dir >= 0) parts.getOrNull(dir + 1) else null)
            ?.takeUnless { it.isBlank() || it.lowercase() in setOf("my location", "your location", "vị trí của bạn", "vị trí của tôi") }
        return Destination(name, detail, point, via, query, origin)
    }
}

/** Follow only Maps redirects. A SEND intent can come from any app. */
internal object MapsLinks {
    private fun URI.safe() = scheme.equals("https", true) && rawUserInfo == null && port in listOf(-1, 443)
    private fun URI.mapsPath() = rawPath == "/maps" || rawPath.startsWith("/maps/")
    fun short(uri: URI) = uri.safe() && (uri.host.equals("maps.app.goo.gl", true) ||
        (uri.host.equals("goo.gl", true) && uri.mapsPath()))
    fun full(uri: URI) = uri.safe() && (uri.host.equals("maps.google.com", true) ||
        (uri.host?.lowercase() in setOf("google.com", "www.google.com") && uri.mapsPath()))

    fun expand(start: URI): URI? = follow(start, ::redirect)

    internal fun follow(start: URI, fetch: (URI, String, Int) -> String?): URI? {
        val deadline = System.nanoTime() + 5_000_000_000L
        var current = start
        val seen = mutableSetOf<URI>()
        repeat(5) {
            if (!short(current) || !seen.add(current)) return null
            val location = listOf("HEAD", "GET").firstNotNullOfOrNull { method ->
                val remaining = ((deadline - System.nanoTime()) / 1_000_000).toInt()
                if (remaining <= 0) return null
                runCatching { fetch(current, method, remaining) }.getOrNull()?.takeIf(String::isNotBlank)
            } ?: return null
            current = runCatching { current.resolve(location) }.getOrNull() ?: return null
            if (full(current)) return current
        }
        return null
    }

    private fun redirect(uri: URI, method: String, timeout: Int): String? {
        val connection = uri.toURL().openConnection() as HttpURLConnection
        return try {
            connection.instanceFollowRedirects = false
            connection.requestMethod = method
            connection.connectTimeout = timeout
            connection.readTimeout = timeout
            if (connection.responseCode in 300..399) connection.getHeaderField("Location") else null
        } finally {
            connection.disconnect()
        }
    }
}
