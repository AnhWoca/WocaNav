package com.wocami.wocanav.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.wocami.wocanav.nav.*
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "hazards", primaryKeys = ["tile", "osm", "kind"],
    indices = [Index(value = ["lat", "lng"])])
internal data class HazardRow(val tile: String, val osm: String, val kind: HazardKind,
                              val lat: Double, val lng: Double, val bearing: Double?, val direction: Double?) {
    fun hazard() = Hazard(kind, Point(lat, lng), bearing, direction)
}

@Dao
internal interface HazardDao {
    @Query("SELECT * FROM hazards WHERE lat BETWEEN :south AND :north AND lng BETWEEN :west AND :east")
    fun nearby(south: Double, north: Double, west: Double, east: Double): List<HazardRow>
}

@Database(entities = [HazardRow::class], version = 4, exportSchema = false)
internal abstract class NavigationStore : RoomDatabase() {
    abstract fun hazards(): HazardDao
}

internal val migrateHazards = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE hazards(tile TEXT NOT NULL, osm TEXT NOT NULL, kind TEXT NOT NULL,
            lat REAL NOT NULL, lng REAL NOT NULL, bearing REAL, direction REAL, PRIMARY KEY(tile,osm,kind))""")
        db.execSQL("CREATE INDEX index_hazards_lat_lng ON hazards(lat,lng)")
        // Retain road timestamps, including fresh offline tiles that lack hazard coverage.
        db.execSQL("ALTER TABLE tiles ADD COLUMN hazards INTEGER NOT NULL DEFAULT 0")
    }
}

private fun JSONObject.point() = Point(getDouble("lat"), getDouble("lon"))

private fun midpoint(geometry: JSONArray): Pair<Point, Double>? {
    val points = List(geometry.length()) { geometry.getJSONObject(it).point() }
    val segments = points.zipWithNext()
    var remaining = segments.sumOf { (a, b) -> a.distance(b) } / 2
    for ((a, b) in segments) {
        val length = a.distance(b)
        if (length > 0 && remaining <= length) {
            val f = remaining / length
            return Point(a.lat + f * (b.lat - a.lat), a.lng + f * (b.lng - a.lng)) to a.bearing(b)
        }
        remaining -= length
    }
    return null
}

private val calming = setOf("bump", "hump", "table", "cushion", "rumble_strip")

internal fun parseHazards(tile: Tile, elements: JSONArray): List<HazardRow> {
    val nodes = mutableMapOf<Long, JSONObject>()
    val ways = mutableListOf<JSONObject>()
    val rows = mutableListOf<HazardRow>()
    for (i in 0 until elements.length()) {
        val item = elements.getJSONObject(i)
        val tags = item.optJSONObject("tags") ?: continue
        when (item.optString("type")) {
            "node" -> nodes[item.getLong("id")] = item
            "way" -> {
                if (tags.has("highway")) ways += item
                if (tags.optString("traffic_calming") !in calming) continue
                val (point, bearing) = midpoint(item.getJSONArray("geometry")) ?: continue
                rows += HazardRow(tile.key, "w" + item.getLong("id"), HazardKind.BUMP,
                    point.lat, point.lng, bearing, null)
            }
        }
    }

    // Join actual OSM node references, never infer a road from proximity at an intersection.
    val axes = mutableMapOf<Long, MutableList<Double>>()
    for (way in ways) {
        val ids = way.optJSONArray("nodes") ?: continue
        val geometry = way.optJSONArray("geometry") ?: continue
        for (i in 0 until ids.length()) {
            val id = ids.getLong(i)
            if (id !in nodes) continue
            val a = geometry.getJSONObject(maxOf(0, i - 1)).point()
            val b = geometry.getJSONObject(minOf(i + 1, ids.length() - 1)).point()
            if (a != b) axes.getOrPut(id) { mutableListOf() }.add(a.bearing(b))
        }
    }
    for ((id, node) in nodes) {
        val tags = node.getJSONObject("tags")
        val point = node.point()
        val bearings = axes[id].orEmpty()
        // A signal shared by crossing streets must not be assigned a random approach.
        val bearing = bearings.firstOrNull()?.takeIf { axis ->
            bearings.all { angleDifference(it, axis) <= 25 || angleDifference(it, axis) >= 155 }
        }
        val raw = tags.optString("traffic_signals:direction").ifBlank { tags.optString("direction") }
        val direction = when (raw) {
            "forward" -> bearing
            "backward" -> bearing?.let { (it + 180) % 360 }
            else -> raw.toDoubleOrNull()?.takeIf { it in 0.0..360.0 }
        }
        fun add(kind: HazardKind) {
            rows += HazardRow(tile.key, "n$id", kind, point.lat, point.lng, bearing, direction)
        }
        if (tags.optString("highway") == "traffic_signals") add(HazardKind.LIGHT)
        if (tags.optString("railway") in listOf("level_crossing", "crossing")) add(HazardKind.RAIL)
        if (tags.optString("traffic_calming") in calming) add(HazardKind.BUMP)
    }
    return rows
}
