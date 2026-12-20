package com.wocami.wocanav

import com.wocami.wocanav.nav.Point
import org.junit.Assert.*
import org.junit.Test

class PlaceBookTest {
    @Test fun keepsTenNewestDestinationsAndIndependentShortcuts() {
        val home = Destination("Nhà", "Hàng Bông, Hà Nội", Point(21.029, 105.846))
        val work = Destination("Công ty", "Đà Nẵng", waypoints = listOf("Huế"))
        var book = PlaceBook(home = home, work = work).visit(home, 1).visit(work, 2)
        for (i in 3L..12L) book = book.visit(Destination("Trạm $i"), i)
        book = book.visit(Destination("Trạm 7"), 20)
        val saved = PlaceBook.decode(book.encode())
        assertEquals(book, saved)
        assertEquals(home, saved.home)
        assertEquals(work, saved.work)
        assertEquals(10, saved.recent.size)
        assertEquals("Trạm 7", saved.recent.first().destination.name)
        assertEquals(20L, saved.recent.first().time)
        assertEquals("Trạm 3", saved.recent.last().destination.name)
        assertEquals(PlaceBook(), PlaceBook.decode("bad JSON"))
    }

    @Test fun repeatedPinUpdatesMetadataAndPreservesCoordinates() {
        val point = Point(-30.123456, 140.0)
        val place = Destination("Ga", "12 Trần Phú", point)
        val book = PlaceBook().visit(Destination("Ga cũ", point = point), 1).visit(place, 2)
        assertEquals(RecentPlace(place, 2), PlaceBook.decode(book.encode()).recent.single())
    }
}
