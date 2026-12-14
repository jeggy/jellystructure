package dev.jellystructure.ravilo.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-8493 (FR-5) — the Downs from the field to the Request zone are one per library group the page draws, plus one. */
class SearchRequestZoneTest {
    private fun downsToRequest(genres: Boolean, people: Boolean, titles: Boolean): Int {
        var zone = SearchZone.FIELD; var n = 0
        while (zone != SearchZone.REQUEST) {
            zone = searchZoneBelow(zone, recent = false, genres = genres, people = people, titles = titles, request = true) ?: error("no Request zone below $zone")
            n++
        }
        return n
    }

    @Test fun `two Downs with titles only, three with genres or people, four with both, one with request results only`() {
        assertEquals(2, downsToRequest(genres = false, people = false, titles = true))
        assertEquals(3, downsToRequest(genres = true, people = false, titles = true))
        assertEquals(3, downsToRequest(genres = false, people = true, titles = true))
        assertEquals(4, downsToRequest(genres = true, people = true, titles = true))
        assertEquals(1, downsToRequest(genres = false, people = false, titles = false))
    }

    @Test fun `Up from the Request zone goes back through the same groups, and Request is the last`() {
        assertEquals(SearchZone.TITLES, searchZoneAbove(SearchZone.REQUEST, false, true, true, true, true))
        assertEquals(SearchZone.FIELD, searchZoneAbove(SearchZone.REQUEST, false, false, false, false, true))
        assertEquals(null, searchZoneBelow(SearchZone.REQUEST, false, true, true, true, true))
    }

    @Test fun `with no Request group the order is DEB-5842's`() {
        assertEquals(null, searchZoneBelow(SearchZone.TITLES, false, false, false, true))
    }
}
