package dev.jellystructure.ravilo.screen

import dev.jellystructure.ravilo.i18n.t
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.TvCollection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-11816 (DEB-11800, a-title-in-a-collection-shows-the-collection-on-a-tab FR-4, FR-5, FR-6, FR-7) — the Samsung Collection tab's rules, under Node. */
class ScreenCollectionsTest {
    private fun card(n: Int, progress: Float? = null, watched: Boolean = false) =
        MediaCard(id = "f$n", title = "Film $n", year = 2000 + n, genre = null, rating = null, posterUrl = null, backdropUrl = null, progressPct = progress, watched = watched)

    private fun collection(name: String, count: Int, from: Int = 1) = TvCollection("c-$name", name, (from until from + count).map { card(it) })

    private val say = { key: String, vars: Map<String, String> -> t(key, "en", vars) }

    // FR-4 — Episodes · Details · Extras · Cast & Crew · Collection · More Like This; a film has no Episodes.
    @Test fun collectionStandsJustBeforeMoreLikeThis() {
        assertEquals(listOf(DetailTab.EPISODES, DetailTab.DETAILS, DetailTab.CAST, DetailTab.COLLECTION, DetailTab.RELATED), detailTabs(true, true, true, true, hasCollection = true))
        assertEquals(listOf(DetailTab.DETAILS, DetailTab.CAST, DetailTab.COLLECTION, DetailTab.RELATED), detailTabs(false, true, true, true, hasCollection = true))
        assertEquals(listOf(DetailTab.DETAILS, DetailTab.EXTRAS, DetailTab.CAST, DetailTab.COLLECTION, DetailTab.RELATED), detailTabs(false, true, true, true, hasExtras = true, hasCollection = true))
    }

    @Test fun collectionIsLastWithNoMoreLikeThisAndAbsentWithNoCollection() {
        assertEquals(listOf(DetailTab.DETAILS, DetailTab.CAST, DetailTab.COLLECTION), detailTabs(false, false, true, true, hasCollection = true))
        assertEquals(listOf(DetailTab.DETAILS, DetailTab.CAST, DetailTab.RELATED), detailTabs(false, true, true, true))
        assertEquals(listOf(DetailTab.COLLECTION), detailTabs(false, false, false, false, hasCollection = true))
    }

    @Test fun leftAndRightWalkTheTabRowThroughCollection() {
        val tabs = detailTabs(true, true, true, true, hasCollection = true)
        assertEquals(DetailTab.EPISODES, tabs.first())
        assertEquals(DetailTab.COLLECTION, neighbourTab(tabs, DetailTab.CAST, 1))
        assertEquals(DetailTab.RELATED, neighbourTab(tabs, DetailTab.COLLECTION, 1))
        assertEquals(DetailTab.CAST, neighbourTab(tabs, DetailTab.COLLECTION, -1))
    }

    // FR-4 — Collection for one, Collections for two or more; the shipped table carries both words.
    @Test fun theWordIsCollectionForOneAndCollectionsForMore() {
        assertEquals("detail.collection", collectionTabKey(1))
        assertEquals("detail.collections", collectionTabKey(2))
        assertEquals("Collection", t(collectionTabKey(1), "en"))
        assertEquals("Collections", t(collectionTabKey(2), "en"))
        assertEquals("collection", DetailTab.COLLECTION.id)
    }

    // FR-5 — six across, each collection starting a new row so its heading has a row of its own.
    @Test fun aCollectionLaysOutSixAcrossAndTheNextStartsANewRow() {
        val spans = collectionRowSpans(listOf(collection("A", 8), collection("B", 2, from = 20)))
        assertEquals(listOf(ExtraRowSpan(0, 0, 6), ExtraRowSpan(0, 6, 2), ExtraRowSpan(1, 8, 2)), spans)
        assertEquals(emptyList(), collectionRowSpans(emptyList()))
    }

    // Acceptance 4 — focus walks by index: nothing wraps, Down never skips a row, Up from the first row returns to the tab.
    @Test fun focusWalksByIndexAcrossRowsAndCollections() {
        val spans = collectionRowSpans(listOf(collection("A", 8), collection("B", 2, from = 20)))
        assertEquals(GridStep.Stay, collectionStep(spans, 0, GridKey.LEFT))
        assertEquals(GridStep.To(1), collectionStep(spans, 0, GridKey.RIGHT))
        assertEquals(GridStep.Stay, collectionStep(spans, 5, GridKey.RIGHT))
        assertEquals(GridStep.LeaveUp, collectionStep(spans, 3, GridKey.UP))
        assertEquals(GridStep.To(7), collectionStep(spans, 3, GridKey.DOWN))      // the short second row: its last tile
        assertEquals(GridStep.To(9), collectionStep(spans, 7, GridKey.DOWN))      // into the second collection's first row, the same column
        assertEquals(GridStep.To(6), collectionStep(spans, 8, GridKey.UP))        // back out of the second collection, onto the row above it
        assertEquals(GridStep.Stay, collectionStep(spans, 9, GridKey.DOWN))
        assertEquals(GridStep.Stay, collectionStep(spans, 9, GridKey.RIGHT))
    }

    @Test fun theTilesAreTheMembersInTheOrderTheWireSent() {
        val all = listOf(collection("A", 2), collection("B", 2, from = 10))
        assertEquals(listOf("f1", "f2", "f10", "f11"), collectionTiles(all).map { it.id })
    }

    // Acceptance 5 — the opened title, and no other tile, is the one that carries THIS TITLE.
    @Test fun onlyTheOpenedTitleIsThisTitle() {
        assertTrue(isThisTitle(card(2), "f2"))
        assertFalse(isThisTitle(card(1), "f2"))
    }

    // FR-7 — "Harbour Lights: Undertow, This title, 40 percent watched".
    @Test fun theOpenedTitleSpeaksItsNameThisTitleAndItsProgress() {
        assertEquals("Film 2, This title", collectionThisTitleSpoken(card(2), say))
        assertEquals("Film 2, This title, 40 percent watched", collectionThisTitleSpoken(card(2, progress = 0.4f), say))
        assertEquals("Film 2, This title", collectionThisTitleSpoken(card(2, progress = 0.4f, watched = true), say))
        assertNull(collectionPercentWatched(card(2)))
        assertEquals(1, collectionPercentWatched(card(2, progress = 0.001f)))
        assertEquals(99, collectionPercentWatched(card(2, progress = 0.999f)))
    }
}
