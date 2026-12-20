package com.wocami.wocanav.data

import android.content.Context
import android.database.sqlite.SQLiteException
import com.wocami.wocanav.DisplaySettings
import com.wocami.wocanav.DisplayStore
import com.wocami.wocanav.nav.Camera
import com.wocami.wocanav.nav.Point
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk = [34], manifest = Config.NONE)
class CameraUpdatesTest {
    private val context = RuntimeEnvironment.getApplication()
    private val db = NavDatabase(context).apply { setWriteAheadLoggingEnabled(true) }
    private val here = Point(21.0, 105.0)
    private val old = Camera(here, null, "speed_camera", "speed", "police", "old")
    private val version = Validators("\"v1\"", "Sun, 20 Dec 2026 01:00:00 GMT")
    private val navOnly = DisplaySettings(origins = setOf("navbridge"))
    private val nav = """{"cameras":[{"lat":21,"lng":105,"source":"police"},
        {"lat":21,"lng":105,"source":"Waze"},{"lat":21,"lng":105,"source":" VietMap "}]}"""
    private val osm = """{"elements":[{"type":"node","lat":21,"lon":105,"tags":{"highway":"speed_camera"}},
        {"type":"count","tags":{"nodes":"1"}}]}"""

    @After fun close() = db.close()

    private fun nearby(s: DisplaySettings = DisplaySettings()) =
        db.cameras(here, s.origins, 600, s.excludedNavSources)

    @Test fun upgradeFromV2DeletesOnlyUserCamerasAndKeepsRoadCache() {
        context.openOrCreateDatabase("navigation.db", Context.MODE_PRIVATE, null).use { legacy ->
            legacy.execSQL("""CREATE TABLE cameras(lat REAL, lng REAL, heading REAL, type TEXT, focus TEXT,
                source TEXT, name TEXT, speed INTEGER, origin TEXT)""")
            legacy.execSQL("CREATE TABLE tiles(tile TEXT PRIMARY KEY, fetched INTEGER NOT NULL)")
            legacy.execSQL("INSERT INTO tiles VALUES('1,2',?)", arrayOf(System.currentTimeMillis()))
            for ((origin, source) in listOf("manual" to "manual", "manual" to "other",
                "navbridge" to "user", "overpass" to "osm", "navbridge" to "police")) {
                legacy.execSQL("INSERT INTO cameras VALUES(21,105,NULL,'speed_camera','speed',?,'',NULL,?)",
                    arrayOf(source, origin))
            }
            legacy.version = 2
        }
        assertEquals(2, db.count())
        assertEquals(4, db.readableDatabase.version)
        assertEquals(setOf("osm", "police"), nearby().map { it.source }.toSet())
        assertFalse(db.stale(Tile(1, 2)))
        assertTrue(db.cameraStatus().failed.isEmpty())
    }

    @Test fun failedSwapRollsBackDeletionAndCacheHeadersThenNextSwapSucceeds() {
        db.replaceCameras("navbridge", listOf(old), "a", version)
        db.replaceCameras("overpass", listOf(old.copy(source = "osm")), "b", Validators())
        db.writableDatabase.execSQL("""CREATE TRIGGER reject_camera BEFORE INSERT ON cameras
            WHEN NEW.name = 'broken' BEGIN SELECT RAISE(ABORT, 'test failure'); END""")
        val next = old.copy(name = "next", heading = 90.0)
        assertThrows(SQLiteException::class.java) {
            db.replaceCameras("navbridge", listOf(next, old.copy(name = "broken")), "a", Validators("new"))
        }
        assertEquals(listOf(old), nearby(navOnly))
        assertEquals(version, db.validators("navbridge", "a"))
        db.replaceCameras("navbridge", listOf(next), "a", Validators("new"))
        assertEquals(listOf(next), nearby(navOnly))
        assertEquals(2, db.count())
        assertEquals(Validators("new"), db.validators("navbridge", "a"))
    }

    @Test fun filtersPersistAndTakeEffectBeforeAnotherDownload() = runBlocking {
        val store = DisplayStore(context)
        assertEquals(setOf("navbridge", "overpass"), store.read().origins)
        assertEquals(setOf("vietmap", "waze"), store.read().excludedNavSources)
        store.prefs.edit().putStringSet("origins", setOf("manual", "overpass")).commit()
        assertEquals(setOf("overpass"), store.read().origins)
        val optIn = navOnly.copy(excludedNavSources = setOf("police"))
        store.save(optIn)
        assertEquals(optIn, store.read())
        val calls = mutableListOf<String>()
        assertTrue(refreshCameras(db, store.read()) { origin, _ ->
            calls += origin
            Download(nav.toByteArray(), version)
        })
        assertEquals(listOf("navbridge"), calls)
        assertEquals(setOf("vietmap", "waze"), nearby(optIn).map { it.source }.toSet())
        assertTrue(nearby().isEmpty())
        assertTrue(nearby(optIn.copy(origins = setOf("overpass"))).isEmpty())
        assertTrue(refreshCameras(db, navOnly) { _, cached ->
            assertEquals(Validators(), cached)
            Download(nav.toByteArray(), version)
        })
        assertEquals(listOf("police"), nearby().map { it.source })
        assertEquals(1, db.count())
    }

    @Test fun invalidAndPartialFilesKeepLastGoodDataAnd304ClearsError() = runBlocking {
        assertTrue(refreshCameras(db, navOnly) { _, _ -> Download(nav.toByteArray(), version) })
        val before = db.cameraStatus()
        assertTrue(before.updated > 0)
        for (invalid in listOf("""{"cameras":[]}""", nav.dropLast(1), nav + "bad",
            nav.replaceFirst("21", "24"), nav.replaceFirst("105", "101"),
            nav.replaceFirst("21", "null"), nav.replaceFirst("police", "user"),
            nav.replaceFirst("police", "waze"))) {
            assertFalse(refreshCameras(db, navOnly) { _, _ -> Download(invalid.toByteArray(), Validators("bad")) })
            assertEquals(before.copy(failed = setOf("navbridge")), db.cameraStatus())
            assertEquals("police", nearby().single().source)
        }
        assertTrue(refreshCameras(db, navOnly) { _, cached ->
            assertEquals(version, cached)
            null
        })
        assertTrue(db.cameraStatus().failed.isEmpty())
        assertEquals(1, db.count())
    }

    @Test fun osmRequiresCompleteVietnamCameraResultAndOtherSourcesRemainAvailable() = runBlocking {
        assertTrue(refreshCameras(db, DisplaySettings()) { origin, _ ->
            Download((if (origin == "overpass") osm else nav).toByteArray(), version)
        })
        val osmOnly = DisplaySettings(origins = setOf("overpass"))
        for (invalid in listOf(osm.replace("\"1\"", "\"2\""), osm.replace("speed_camera", "stop"),
            osm.replaceFirst("{", """{"remark":"timeout","""), osm.replace("105", "120"),
            osm.substringBefore(",\n") + "]}")) {
            assertFalse(refreshCameras(db, osmOnly) { _, _ -> Download(invalid.toByteArray(), Validators()) })
            assertEquals("osm", nearby(osmOnly).single().source)
        }
        assertFalse(refreshCameras(db, DisplaySettings()) { origin, _ ->
            if (origin == "overpass") throw java.io.IOException("timeout")
            Download(nav.replace("police", "new").toByteArray(), Validators())
        })
        assertEquals(setOf("overpass"), db.cameraStatus().failed)
        assertEquals(setOf("osm", "new"), nearby().map { it.source }.toSet())
    }
}
