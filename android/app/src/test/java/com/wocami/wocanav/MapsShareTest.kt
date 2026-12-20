package com.wocami.wocanav

import com.wocami.wocanav.nav.Point
import org.junit.Assert.*
import org.junit.Test
import java.net.URI

class MapsShareTest {
    private val base = "https://www.google.com/maps"
    private fun parse(text: String) = requireNotNull(MapsShare.parse(text) { error("Unexpected network request") })

    @Test fun pinBeatsViewportAndSharedAddressSurvivesShortLink() {
        val full = "$base/place/H%E1%BB%93+Ho%C3%A0n+Ki%E1%BA%BFm/@21.02,105.84,17z/data=!4m6!3m5!1s0x123!8m2!3d21.0288!4d105.8522!16s%2Fm%2F123"
        assertEquals("Hồ Hoàn Kiếm", parse(full).name)
        for (short in listOf("https://maps.app.goo.gl/AbC123?g_st=ac", "https://goo.gl/maps/AbC123")) {
            val d = MapsShare.parse("Hồ Gươm\nHoàn Kiếm, Hà Nội\n$short") {
                assertEquals(short, it.toString())
                URI(full)
            }!!
            assertEquals("Hồ Gươm", d.name)
            assertEquals("Hoàn Kiếm, Hà Nội", d.address)
            assertEquals(Point(21.0288, 105.8522), d.point)
            assertEquals("google.navigation:q=21.0288,105.8522&mode=l", d.navigationUri)
        }
    }

    @Test fun viewportQueriesAndGeo() {
        assertEquals(Point(-33.86, 151.21), parse("$base/@-33.86,151.21,14z").point)
        for (key in listOf("q", "daddr", "destination", "query"))
            assertEquals(Point(10.77, 106.69), parse("$base?api=1&$key=10.77%2C%20106.69&hl=vi").point)
        assertEquals(Point(21.0, -105.5), parse("geo:21,-105.5?z=17").point)
        assertEquals("Văn Miếu", parse("geo:0,0?q=21.02,105.83(V%C4%83n+Mi%E1%BA%BFu)").name)
        assertEquals("Hồ Tây", parse("geo:0,0?q=Hồ Tây").query)
        val geo = parse("geo:0,0?q=c%C3%A2y+x%C4%83ng")
        assertNull(geo.point)
        assertEquals("google.navigation:q=c%C3%A2y%20x%C4%83ng&mode=l", geo.navigationUri)
        assertNull(MapsShare.parse("$base?q=91,100"))
        assertNull(MapsShare.parse("geo:-45,-181"))
    }

    @Test fun sharedSubjectAddressAndEncodedPin() {
        val url = "$base/place/Ga+H%C3%A0+N%E1%BB%99i/@21,105,14z?data=%213d21.024%214d105.841"
        val d = MapsShare.parse(url, "Ga Hà Nội")!!
        assertEquals("Ga Hà Nội", d.name)
        assertEquals(Point(21.024, 105.841), d.point)
        assertEquals("120 Lê Duẩn", parse("Ga Hà Nội\n$base?q=120+L%C3%AA+Du%E1%BA%A9n").address)
        assertEquals("Ga Hà Nội", parse("Ga Hà Nội\n$base/dir/?api=1&destination=21.024,105.841").name)
    }

    @Test fun lastStopWinsOverRouteOverviewAndEarlierPins() {
        val route = parse("$base/dir/H%C3%A0+N%E1%BB%99i/H%E1%BA%A3i+D%C6%B0%C6%A1ng/20.85,106.68/H%E1%BA%A3i+Ph%C3%B2ng/@21.0,105.1,9z/data=!3d21.1!4d105.2")
        assertEquals("Hải Phòng", route.name)
        assertNull(route.point)
        assertEquals(listOf("Hải Dương", "20.85,106.68"), route.waypoints)
        assertEquals("google.navigation:q=H%E1%BA%A3i%20Ph%C3%B2ng&mode=l", route.navigationUri)
        val noOrigin = parse("$base/dir//Ga+H%C3%A0+N%E1%BB%99i/21.03,105.85/")
        assertEquals(listOf("Ga Hà Nội"), noOrigin.waypoints)
        assertEquals(Point(21.03, 105.85), noOrigin.point)
        val api = parse("$base/dir/?api=1&origin=A&waypoints=B%7CC&destination=D%26E")
        assertEquals(listOf("B", "C"), api.waypoints)
        assertEquals("D&E", api.name)
        assertEquals("google.navigation:q=D%26E&mode=l", api.navigationUri)
        assertEquals("Bến Thành", parse("$base?saddr=A&daddr=B%E1%BA%BFn+Th%C3%A0nh").name)
    }

    @Test fun namesAndFallbacksAreQueriesNotLinks() {
        val name = parse("$base/place/C%C3%A0+ph%C3%AA+A%2BB%2FC/")
        assertEquals("Cà phê A+B/C", name.query)
        assertEquals("google.navigation:q=C%C3%A0%20ph%C3%AA%20A%2BB%2FC&mode=l", name.navigationUri)
        val text = "Ga Hà Nội\n120 Lê Duẩn, Hà Nội"
        assertEquals("Ga Hà Nội, 120 Lê Duẩn, Hà Nội", parse(text).query)
        assertEquals(parse(text), MapsShare.parse("$text\nhttps://maps.app.goo.gl/xyz") { null })
        assertNull(MapsShare.parse("https://maps.app.goo.gl/xyz") { null })
        assertNull(MapsShare.parse("https://www.google.com.evil.test/maps?q=1,2"))
        assertNull(MapsShare.parse("  "))
    }

    @Test fun redirectFallbackLimitsAndHostChecks() {
        val start = URI("https://maps.app.goo.gl/abc")
        val methods = mutableListOf<String>()
        val result = MapsLinks.follow(start) { url, method, ms ->
            assertTrue(ms in 1..5000)
            methods += method
            when {
                method == "HEAD" && url == start -> null
                url == start -> "/def"
                else -> "$base?q=21,105"
            }
        }
        assertEquals(URI("$base?q=21,105"), result)
        assertEquals(listOf("HEAD", "GET", "HEAD"), methods)
        var hops = 0
        assertNull(MapsLinks.follow(start) { _, _, _ -> "/step${++hops}" })
        assertEquals(5, hops)
        for (unsafe in listOf("http://goo.gl/maps/a", "https://maps.app.goo.gl@evil.test/a",
            "https://127.0.0.1/maps", "https://goo.gl/other", "https://maps.app.goo.gl:9999/x", start.toString())) {
            var calls = 0
            assertNull(MapsLinks.follow(start) { _, _, _ -> calls++; unsafe })
            assertEquals(1, calls)
        }
    }
}
