package com.wocami.wocanav.data

import android.content.Context
import com.wocami.wocanav.DisplaySettings
import com.wocami.wocanav.DisplayStore
import com.wocami.wocanav.nav.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

class OverpassHazardTest {
    // overpass-api.de/api/interpreter, 2026-12-20. Same three selectors as Overpass.tile,
    // [bbox:10.770,106.660,10.812,106.700], out geom, without the road network.
    @Test fun hcmcFixtureCountsBeforeMerging() {
        val text = javaClass.getResourceAsStream("/overpass-hcm.json")!!.bufferedReader().use { it.readText() }
        val document = JSONObject(text)
        assertFalse(document.has("remark"))
        val rows = parseHazards(Tile(539, 533), document.getJSONArray("elements"))
        assertEquals(mapOf(HazardKind.LIGHT to 384, HazardKind.RAIL to 25, HazardKind.BUMP to 11),
            rows.groupingBy { it.kind }.eachCount())
        assertTrue(rows.all { it.lat in 10.770..10.812 && it.lng in 106.660..106.700 })
    }

    @Test fun crossingAndAllCalmingWaysUseHalfTheLength() {
        val rows = JSONArray("""[{"type":"node","id":1,"lat":10,"lon":106,
            "tags":{"railway":"crossing","direction":"270"}}]""")
        listOf("bump", "hump", "table", "cushion", "rumble_strip", "island").forEachIndexed { index, type ->
            rows.put(JSONObject("""{"type":"way","id":$index,"tags":{"traffic_calming":"$type"},
                "geometry":[{"lat":10,"lon":106},{"lat":10.001,"lon":106},{"lat":10.01,"lon":106}]}"""))
        }
        val parsed = parseHazards(Tile(500, 5300), rows)
        assertEquals(270.0, parsed.single { it.kind == HazardKind.RAIL }.direction!!, .01)
        val bumps = parsed.filter { it.kind == HazardKind.BUMP }
        assertEquals(5, bumps.size)
        bumps.forEach {
            assertEquals(10.005, it.lat, .000001)
            assertEquals(0.0, it.bearing!!, .01)
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk = [34], manifest = Config.NONE)
class HazardCacheTest {
    private val context = RuntimeEnvironment.getApplication()
    private val tile = Tile(500, 5300)
    private val point = Point(10.001, 106.0)
    private val elements = JSONArray("""[
        {"type":"node","id":2,"lat":10.001,"lon":106,
            "tags":{"highway":"traffic_signals","traffic_signals:direction":"backward"}},
        {"type":"way","id":22,"nodes":[1,2,3],"tags":{"highway":"primary","maxspeed":"40"},
            "geometry":[{"lat":10,"lon":106},{"lat":10.001,"lon":106},{"lat":10.002,"lon":106}]},
        {"type":"way","id":88,"tags":{"traffic_calming":"table"},
            "geometry":[{"lat":10,"lon":106},{"lat":10.002,"lon":106}]}
    ]""")

    @Test fun upgradeFromV3RetainsRoadsAndCamerasAndRefreshesHazardsWithTile() = runBlocking(Dispatchers.IO) {
        context.openOrCreateDatabase("navigation.db", Context.MODE_PRIVATE, null).use {
            it.execSQL("CREATE TABLE tiles(tile TEXT PRIMARY KEY, fetched INTEGER NOT NULL)")
            it.execSQL("INSERT INTO tiles VALUES(?,?)", arrayOf<Any>(tile.key, System.currentTimeMillis()))
            it.execSQL("""CREATE TABLE ways(tile TEXT, south REAL, north REAL, west REAL, east REAL,
                highway TEXT, maxspeed TEXT, oneway INTEGER, urban INTEGER, geometry TEXT,
                motorcycle TEXT, conditional TEXT, dual INTEGER, lanes INTEGER)""")
            it.execSQL("""INSERT INTO ways(tile,highway) VALUES('old','primary')""")
            it.execSQL("CREATE TABLE cameras(lat REAL, lng REAL)")
            it.execSQL("INSERT INTO cameras VALUES(10,106)")
            it.version = 3
        }
        val db = NavDatabase(context)
        try {
            assertEquals(4, db.readableDatabase.version)
            assertEquals(1, db.count())
            assertTrue(db.readableDatabase.query("SELECT * FROM ways WHERE tile='old'").use { it.moveToFirst() })
            assertFalse(db.stale(tile))
            assertTrue(db.stale(tile, includeHazards = true))
            db.save(tile, elements, db.generation)
            assertFalse(db.stale(tile, includeHazards = true))
            assertEquals("40", db.road(Fix(point, 0.0, 30))!!.maxspeed)
            val rows = db.hazards(point)
            assertEquals(2, rows.size)
            val light = rows.single { it.kind == HazardKind.LIGHT }
            assertEquals(0.0, light.bearing!!, .01)
            assertEquals(180.0, light.direction!!, .01)
            db.writableDatabase.execSQL("UPDATE tiles SET fetched=0")
            assertTrue(db.stale(tile, includeHazards = true))
            assertEquals(2, db.hazards(point).size)
            db.save(tile, JSONArray(), db.generation)
            assertTrue(db.hazards(point).isEmpty())
            assertFalse(db.stale(tile, includeHazards = true))
            val old = db.generation
            db.save(tile, elements, old)
            db.clearTiles()
            db.save(tile, elements, old)
            assertTrue(db.hazards(point).isEmpty())
            assertTrue(db.stale(tile))
            assertEquals(1, db.count())
        } finally {
            db.close()
        }
    }

    @Test fun preferencesDefaultToAllSpokenAndRoundTrip() {
        val store = DisplayStore(context)
        assertEquals(HazardKind.entries.toSet(), store.read().hazards)
        assertFalse(store.read().hazardSilent)
        val options = DisplaySettings(hazards = setOf(HazardKind.RAIL), hazardSilent = true)
        store.save(options)
        assertEquals(options, store.read())
    }
}
