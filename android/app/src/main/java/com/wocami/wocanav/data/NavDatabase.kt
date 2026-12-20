package com.wocami.wocanav.data

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.wocami.wocanav.cameraOrigins
import com.wocami.wocanav.nav.*
import org.json.JSONArray
import kotlin.math.*

data class Tile(val y: Int, val x: Int) {
    val key get() = "$y,$x"
    val bbox get() = "${y / 50.0},${x / 50.0},${(y + 1) / 50.0},${(x + 1) / 50.0}"

    companion object {
        // Enumerate the 40 m corridor in travel order, including adjacent tiles
        // near boundaries. Short sections also cover sparse, long route segments.
        fun corridor(route: Route): Set<Tile> = buildSet {
            val dy = 40.0 / 111195
            for (i in 1..route.points.lastIndex) {
                val a = route.points[i - 1]
                val b = route.points[i]
                val sections = ceil(a.distance(b) / 80).toInt().coerceAtLeast(1)
                val dx = dy / cos(Math.toRadians(a.lat)).coerceAtLeast(.001)
                var last = a
                for (step in 1..sections) {
                    val t = step.toDouble() / sections
                    val p = Point(a.lat + t * (b.lat - a.lat), a.lng + t * (b.lng - a.lng))
                    val south = floor((min(last.lat, p.lat) - dy) * 50).toInt()
                    val north = floor((max(last.lat, p.lat) + dy) * 50).toInt()
                    val west = floor((min(last.lng, p.lng) - dx) * 50).toInt()
                    val east = floor((max(last.lng, p.lng) + dx) * 50).toInt()
                    for (y in south..north) for (x in west..east) add(Tile(y, x))
                    last = p
                }
            }
        }

        fun ahead(fix: Fix): List<Tile> {
            val tile = Tile(floor(fix.point.lat * 50).toInt(), floor(fix.point.lng * 50).toInt())
            val angle = fix.bearing ?: return listOf(tile)
            val octant = (angle / 45).roundToInt()
            return listOf(tile) + listOf(0, -1, 1).map {
                val dir = (octant + it) * PI / 4
                Tile(tile.y + cos(dir).roundToInt(), tile.x + sin(dir).roundToInt())
            }
        }
    }
}

private inline fun SupportSQLiteDatabase.transaction(block: SupportSQLiteDatabase.() -> Unit) {
    beginTransactionNonExclusive()
    try {
        block()
        setTransactionSuccessful()
    } finally {
        endTransaction()
    }
}

class NavDatabase internal constructor(context: Context) {
    // Room owns the file. Keep the original SQL for roads and camera staging so a
    // tile replacement can commit its geometry, hazards and timestamp together.
    private val store = Room.databaseBuilder(context, NavigationStore::class.java, "navigation.db")
        .addCallback(object : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) = createRoadTables(db)
        })
        .addMigrations(object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) = upgradeRoads(db)
        }, object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DELETE FROM cameras WHERE origin IN ('manual','user') OR source IN ('manual','user')")
                createCameraSync(db)
            }
        }, migrateHazards)
        .build()
    internal val readableDatabase get() = store.openHelper.readableDatabase
    internal val writableDatabase get() = store.openHelper.writableDatabase
    internal fun setWriteAheadLoggingEnabled(enabled: Boolean) = store.openHelper.setWriteAheadLoggingEnabled(enabled)
    internal fun close() = store.close()
    companion object {
        @Volatile private var instance: NavDatabase? = null
        fun get(context: Context): NavDatabase = instance ?: synchronized(this) {
            instance ?: NavDatabase(context.applicationContext).also {
                it.setWriteAheadLoggingEnabled(true)
                instance = it
            }
        }
    }

    private fun createRoadTables(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE tiles(tile TEXT PRIMARY KEY, fetched INTEGER NOT NULL, hazards INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("""CREATE TABLE ways(tile TEXT, south REAL, north REAL, west REAL, east REAL,
            highway TEXT, maxspeed TEXT, oneway INTEGER, urban INTEGER, geometry TEXT,
            motorcycle TEXT, conditional TEXT, dual INTEGER, lanes INTEGER)""")
        db.execSQL("CREATE INDEX way_bounds ON ways(south,north,west,east)")
        db.execSQL("CREATE INDEX way_tile ON ways(tile)")
        db.execSQL("""CREATE TABLE cameras(lat REAL, lng REAL, heading REAL, type TEXT, focus TEXT,
            source TEXT, name TEXT, speed INTEGER, origin TEXT)""")
        db.execSQL("CREATE INDEX camera_position ON cameras(lat,lng)")
        db.execSQL("""CREATE UNIQUE INDEX camera_key ON cameras(origin,source,lat,lng,ifnull(heading,-1),type)""")
        createCameraSync(db)
    }

    private fun createCameraSync(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE camera_sync(origin TEXT PRIMARY KEY, etag TEXT, modified TEXT,
            selection TEXT, updated INTEGER NOT NULL DEFAULT 0, failed INTEGER NOT NULL DEFAULT 0)""")
    }
    private fun upgradeRoads(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE ways ADD COLUMN motorcycle TEXT")
        db.execSQL("ALTER TABLE ways ADD COLUMN conditional TEXT")
        db.execSQL("ALTER TABLE ways ADD COLUMN dual INTEGER")
        db.execSQL("ALTER TABLE ways ADD COLUMN lanes INTEGER")
        db.execSQL("UPDATE tiles SET fetched=0")
    }

    fun stale(tile: Tile, includeHazards: Boolean = false): Boolean = readableDatabase.query(
        "SELECT fetched,hazards FROM tiles WHERE tile=?", arrayOf(tile.key)
    ).use { !it.moveToFirst() || it.getLong(0) < System.currentTimeMillis() - 30L * 86400000 ||
        (includeHazards && it.getInt(1) == 0) }

    @Volatile var generation = 0
        private set

    fun clearTiles() = writableDatabase.transaction {
        generation++
        delete("hazards", null, null)
        delete("ways", null, null)
        delete("tiles", null, null)
    }

    fun save(tile: Tile, elements: JSONArray, expected: Int) = writableDatabase.transaction {
        if (expected != generation) return@transaction
        delete("hazards", "tile=?", arrayOf(tile.key))
        for (row in parseHazards(tile, elements)) with(row) {
            execSQL("INSERT INTO hazards(tile,osm,kind,lat,lng,bearing,direction) VALUES(?,?,?,?,?,?,?)",
                arrayOf<Any?>(tile.key, osm, kind.name, lat, lng, bearing, direction))
        }
        delete("ways", "tile=?", arrayOf(tile.key))
        for (i in 0 until elements.length()) {
            val way = elements.getJSONObject(i)
            val tags = way.optJSONObject("tags") ?: continue
            if (!tags.has("highway")) continue
            val geometry = way.optJSONArray("geometry") ?: continue
            val points = points(geometry)
            if (points.size < 2) continue
            val zone = tags.optString("maxspeed:type").ifBlank { tags.optString("source:maxspeed") }
            val urban = when {
                zone.endsWith(":urban", true) || tags.optString("urban") == "yes" -> 1
                zone.endsWith(":rural", true) || tags.optString("urban") == "no" -> 0
                else -> null
            }
            val direction = tags.optString("oneway")
            execSQL("INSERT INTO ways VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)", arrayOf<Any?>(tile.key,
                points.minOf { it.lat }, points.maxOf { it.lat }, points.minOf { it.lng }, points.maxOf { it.lng },
                tags.getString("highway"), tags.optString("maxspeed"),
                when (direction) { "yes", "1", "true" -> 1; "-1" -> -1; else -> 0 }, urban, geometry.toString(),
                tags.optString("maxspeed:motorcycle"), tags.optString("maxspeed:conditional"),
                if (tags.optString("dual_carriageway") == "yes") 1 else 0, tags.optString("lanes").toIntOrNull()))
        }
        execSQL("INSERT OR REPLACE INTO tiles(tile,fetched,hazards) VALUES(?,?,1)", arrayOf<Any?>(tile.key, System.currentTimeMillis()))
    }

    private fun points(geometry: JSONArray) = List(geometry.length()) {
        val p = geometry.getJSONObject(it)
        Point(p.getDouble("lat"), p.getDouble("lon"))
    }

    private fun bounds(point: Point, radius: Double): Array<Double> {
        val dy = radius / 111195
        val dx = dy / cos(Math.toRadians(point.lat)).coerceAtLeast(0.001)
        return arrayOf(point.lat - dy, point.lat + dy, point.lng - dx, point.lng + dx)
    }

    fun hazards(point: Point): List<Hazard> {
        // Allow 40 m of GPS drift when the navigator snaps the rider to the route.
        val (south, north, west, east) = bounds(point, 360.0)
        return store.hazards().nearby(south, north, west, east).map(HazardRow::hazard)
    }

    fun road(fix: Fix): Way? {
        val ways = readableDatabase.query("""SELECT highway,maxspeed,oneway,urban,geometry,motorcycle,conditional,dual,lanes FROM ways
            WHERE north>=? AND south<=? AND east>=? AND west<=?""", bounds(fix.point, 26.0)).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val nodes = points(JSONArray(c.getString(4)))
                    add(Way(if (c.getInt(2) < 0) nodes.reversed() else nodes, c.getString(0), c.getString(1),
                        c.getInt(2) != 0, if (c.isNull(3)) null else c.getInt(3) == 1,
                        c.getString(5), c.getString(6), c.getInt(7) == 1, c.getInt(8)))
                }
            }
        }
        return SpeedLimits.match(fix, ways)
    }

    fun cameras(point: Point, origins: Set<String>, radius: Int, excludedNavSources: Set<String>): List<Camera> = readableDatabase.query(
        """SELECT lat,lng,heading,type,focus,source,name,speed,origin FROM cameras
           WHERE lat BETWEEN ? AND ? AND lng BETWEEN ? AND ?""", bounds(point, radius + 1.0)
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                val origin = c.getString(8)
                if (origin !in cameraOrigins || origin !in origins ||
                    (origin == "navbridge" && c.getString(5) in excludedNavSources)) continue
                add(Camera(Point(c.getDouble(0), c.getDouble(1)),
                    if (c.isNull(2)) null else c.getDouble(2), c.getString(3), c.getString(4),
                    c.getString(5), c.getString(6), if (c.isNull(7)) null else c.getInt(7)))
            }
        }
    }

    internal fun cameraStatus(): CameraStatus {
        val counts = mutableMapOf<String, Int>()
        val navSources = mutableMapOf<String, Int>()
        readableDatabase.query("SELECT origin,source,count(*) FROM cameras GROUP BY origin,source").use { c ->
            while (c.moveToNext()) {
                val origin = c.getString(0)
                counts[origin] = counts.getOrDefault(origin, 0) + c.getInt(2)
                if (origin == "navbridge") navSources[c.getString(1)] = c.getInt(2)
            }
        }
        var updated = 0L
        val failed = mutableSetOf<String>()
        readableDatabase.query("SELECT origin,updated,failed FROM camera_sync").use { c ->
            while (c.moveToNext()) {
                updated = maxOf(updated, c.getLong(1))
                if (c.getInt(2) != 0) failed.add(c.getString(0))
            }
        }
        return CameraStatus(counts, navSources, updated, failed)
    }

    fun count(): Int = readableDatabase.query("SELECT count(*) FROM cameras")
        .use { it.moveToFirst(); it.getInt(0) }

    internal fun validators(origin: String, selection: String): Validators = readableDatabase.query(
        """SELECT etag,modified FROM camera_sync WHERE origin=? AND selection=?
            AND EXISTS(SELECT 1 FROM cameras WHERE origin=?)""", arrayOf(origin, selection, origin)
    ).use { if (it.moveToFirst()) Validators(it.getString(0), it.getString(1)) else Validators() }

    internal fun cameraFailed(origin: String) = writableDatabase.transaction {
        execSQL("INSERT OR IGNORE INTO camera_sync(origin) VALUES(?)", arrayOf(origin))
        execSQL("UPDATE camera_sync SET failed=1 WHERE origin=?", arrayOf(origin))
    }

    internal fun cameraUnchanged(origin: String) {
        writableDatabase.execSQL("UPDATE camera_sync SET updated=?,failed=0 WHERE origin=?",
            arrayOf<Any>(System.currentTimeMillis(), origin))
    }

    internal fun replaceCameras(origin: String, rows: List<Camera>, selection: String, validators: Validators) {
        require(origin in cameraOrigins)
        validateCameras(rows)
        writableDatabase.transaction {
            // SQLite TEMP tables belong to a single connection. Pin it for the whole swap, including WAL mode.
            execSQL("CREATE TEMP TABLE camera_stage AS SELECT * FROM cameras LIMIT 0")
            stageCameras(origin, rows)
            delete("cameras", "origin=?", arrayOf(origin))
            execSQL("INSERT OR REPLACE INTO cameras SELECT * FROM camera_stage")
            execSQL("DROP TABLE camera_stage")
            execSQL("""INSERT OR REPLACE INTO camera_sync(origin,etag,modified,selection,updated)
                VALUES(?,?,?,?,?)""", arrayOf<Any?>(origin, validators.etag, validators.modified, selection, System.currentTimeMillis()))
        }
    }

    private fun SupportSQLiteDatabase.stageCameras(origin: String, rows: List<Camera>) {
        compileStatement("INSERT INTO camera_stage VALUES(?,?,?,?,?,?,?,?,?)").use { stmt ->
            for (camera in rows) with(camera) {
                stmt.bindDouble(1, point.lat)
                stmt.bindDouble(2, point.lng)
                if (heading == null) stmt.bindNull(3) else stmt.bindDouble(3, heading)
                stmt.bindString(4, type)
                stmt.bindString(5, focus)
                stmt.bindString(6, source)
                stmt.bindString(7, name)
                if (limit == null) stmt.bindNull(8) else stmt.bindLong(8, limit.toLong())
                stmt.bindString(9, origin)
                stmt.executeInsert()
            }
        }
    }
}
