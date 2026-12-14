package dev.jellystructure.ravilo.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

// R295 (FR-R295-1) — Back from a search result lands on that result; a fresh visit does not.
class SearchReturnTargetTest {
    @Test fun theSameVisitComingBackGetsTheOpenedResultOnce() {
        val t = SearchReturnTarget()
        t.remember(visit = 3, itemId = "abc")
        assertEquals("abc", t.take(visit = 3))
        assertNull(t.take(visit = 3), "read once — a second composition must not steal focus again")
    }

    @Test fun aNewVisitIgnoresAndForgetsTheOldResult() {
        val t = SearchReturnTarget()
        t.remember(visit = 3, itemId = "abc")
        assertNull(t.take(visit = 4))
        assertNull(t.take(visit = 3), "forgotten on the fresh visit, so going Back later cannot resurrect it")
    }

    @Test fun nothingOpenedMeansNothingToReturnTo() {
        assertNull(SearchReturnTarget().take(visit = 1))
    }

    @Test fun theLatestOpenedResultWins() {
        val t = SearchReturnTarget()
        t.remember(visit = 5, itemId = "first")
        t.remember(visit = 5, itemId = "second")
        assertEquals("second", t.take(visit = 5))
    }

    // R361 (FR-R361-6) — a result that is no longer in the list lands on its neighbour.
    @Test fun aResultStillThereIsFoundWhereverItMoved() {
        val t = SearchReturnTarget()
        t.remember(visit = 2, itemId = "c", index = 2)
        assertEquals(0, t.takeIndex(visit = 2, ids = listOf("c", "a", "b")))
    }

    @Test fun aGoneResultLandsOnTheOneNowAtItsIndexElseTheLast() {
        val t = SearchReturnTarget()
        t.remember(visit = 2, itemId = "c", index = 2)
        assertEquals(2, t.takeIndex(visit = 2, ids = listOf("a", "b", "d", "e")))
        t.remember(visit = 2, itemId = "e", index = 4)
        assertEquals(2, t.takeIndex(visit = 2, ids = listOf("a", "b", "d")))
        t.remember(visit = 2, itemId = "e", index = 4)
        assertNull(t.takeIndex(visit = 2, ids = emptyList()))
        t.remember(visit = 2, itemId = "e", index = 4)
        assertNull(t.takeIndex(visit = 3, ids = listOf("a")), "another visit: nothing")
    }

    // DEB-5842 (FR-4) — Back from a person's page lands on the face, and only the People group reads it.
    @Test fun aFaceIsFoundWhereverItMovedAndTheTitlesDoNotTakeIt() {
        val t = SearchReturnTarget()
        t.rememberPerson(visit = 2, personId = "p3", index = 2)
        assertNull(t.takeIndex(visit = 2, ids = listOf("p3", "x")), "the title grid does not read a face")
        assertEquals(0, t.takePersonIndex(visit = 2, ids = listOf("p3", "p1", "p2")), "the face is still there, wherever it moved")
        assertNull(t.takePersonIndex(visit = 2, ids = listOf("p3")), "read once")
    }

    @Test fun aGoneFaceLandsOnTheOneNowAtItsIndexElseTheLast() {
        val t = SearchReturnTarget()
        t.rememberPerson(visit = 2, personId = "p9", index = 1)
        assertEquals(1, t.takePersonIndex(visit = 2, ids = listOf("a", "b", "c")))
        t.rememberPerson(visit = 2, personId = "p9", index = 5)
        assertEquals(2, t.takePersonIndex(visit = 2, ids = listOf("a", "b", "c")))
        t.rememberPerson(visit = 2, personId = "p9", index = 1)
        assertNull(t.takePersonIndex(visit = 2, ids = emptyList()))
    }

    @Test fun aTitleIsNotTakenByThePeopleGroupAndAnotherVisitForgetsAFace() {
        val t = SearchReturnTarget()
        t.remember(visit = 4, itemId = "t1", index = 0)
        assertNull(t.takePersonIndex(visit = 4, ids = listOf("t1")), "the People group does not read a title")
        assertEquals(0, t.takeIndex(visit = 4, ids = listOf("t1")))
        t.rememberPerson(visit = 4, personId = "p1", index = 0)
        assertNull(t.takePersonIndex(visit = 5, ids = listOf("p1")), "another visit: nothing")
        assertNull(t.takePersonIndex(visit = 4, ids = listOf("p1")), "and it is forgotten")
    }

    // DEB-5842 (FR-4) — "No results" only when titles, genres and people are all empty.
    @Test fun noResultsLineOnlyWhenNothingAtAllWasFound() {
        assertEquals(true, searchEmptyLineShown(loaded = true, queryEmpty = false, titles = 0, genres = 0, people = 0))
        assertEquals(false, searchEmptyLineShown(loaded = true, queryEmpty = false, titles = 0, genres = 0, people = 2), "a person and no title")
        assertEquals(false, searchEmptyLineShown(loaded = true, queryEmpty = false, titles = 0, genres = 1, people = 0), "a genre and no title")
        assertEquals(false, searchEmptyLineShown(loaded = true, queryEmpty = false, titles = 3, genres = 0, people = 0))
        assertEquals(false, searchEmptyLineShown(loaded = false, queryEmpty = false, titles = 0, genres = 0, people = 0), "not while it is loading")
        assertEquals(false, searchEmptyLineShown(loaded = true, queryEmpty = true, titles = 0, genres = 0, people = 0), "the empty field shows suggestions")
    }

    @Test fun theRoleLineKeyIsOnlyForAKnownKind() {
        assertEquals("search.person_actor", searchPersonRoleKey("acting"))
        assertEquals("search.person_director", searchPersonRoleKey("directing"))
        assertNull(searchPersonRoleKey("producing"), "an app that does not know a value shows no role line")
        assertNull(searchPersonRoleKey(null))
    }

    // DEB-5842 (FR-5) — the D-pad order is the page order: field, genres, people, titles; a group that is not drawn is skipped.
    @Test fun downGoesToTheFirstGroupDrawnAndUpComesBackTheSameWay() {
        val z = SearchZone.entries
        fun below(f: SearchZone, g: Boolean, p: Boolean, t: Boolean, r: Boolean = false) = searchZoneBelow(f, r, g, p, t)
        fun above(f: SearchZone, g: Boolean, p: Boolean, t: Boolean, r: Boolean = false) = searchZoneAbove(f, r, g, p, t)
        // everything drawn
        assertEquals(SearchZone.GENRES, below(SearchZone.FIELD, true, true, true))
        assertEquals(SearchZone.PEOPLE, below(SearchZone.GENRES, true, true, true))
        assertEquals(SearchZone.TITLES, below(SearchZone.PEOPLE, true, true, true))
        assertNull(below(SearchZone.TITLES, true, true, true), "nothing below the titles")
        assertEquals(SearchZone.PEOPLE, above(SearchZone.TITLES, true, true, true))
        assertEquals(SearchZone.GENRES, above(SearchZone.PEOPLE, true, true, true))
        assertEquals(SearchZone.FIELD, above(SearchZone.GENRES, true, true, true))
        assertNull(above(SearchZone.FIELD, true, true, true), "nothing above the field")
        // people only
        assertEquals(SearchZone.PEOPLE, below(SearchZone.FIELD, false, true, true))
        assertEquals(SearchZone.FIELD, above(SearchZone.PEOPLE, false, true, true))
        // people and no title: Down from the field reaches the people, and from them nothing is below
        assertEquals(SearchZone.PEOPLE, below(SearchZone.FIELD, false, true, false))
        assertNull(below(SearchZone.PEOPLE, false, true, false))
        // genres only, titles only, and nothing at all
        assertEquals(SearchZone.TITLES, below(SearchZone.GENRES, true, false, true))
        assertEquals(SearchZone.GENRES, above(SearchZone.TITLES, true, false, true))
        assertEquals(SearchZone.TITLES, below(SearchZone.FIELD, false, false, true))
        assertNull(below(SearchZone.FIELD, false, false, false), "an empty page: Down does nothing")
        // DEB-5842 (FR-7) — the empty field: recent searches, then the suggestions
        assertEquals(SearchZone.RECENT, below(SearchZone.FIELD, false, false, true, r = true))
        assertEquals(SearchZone.TITLES, below(SearchZone.RECENT, false, false, true, r = true))
        assertEquals(SearchZone.RECENT, above(SearchZone.TITLES, false, false, true, r = true))
        assertEquals(SearchZone.FIELD, above(SearchZone.RECENT, false, false, true, r = true))
        assertEquals(SearchZone.TITLES, below(SearchZone.FIELD, false, false, true), "no recent searches: as before")
        assertEquals(6, z.size)   // DEB-8493 — the Request zone joined the five
    }
}
