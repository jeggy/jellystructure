package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.TvCollection
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * DEB-11815 (DEB-11800; a-title-in-a-collection-shows-the-collection-on-a-tab FR-4, FR-5) — the Collection tab's pure rules: where the tab stands, its word,
 * how its collections lay out in rows, and where the TV's window rests. The tab on the screen is walked in `TitleCollectionTabTest`.
 */
class TitleCollectionTest {
    private fun card(id: String) = MediaCard(id = id, kind = MediaKind.MOVIE, title = "Film $id", year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null)
    private fun collection(id: String, vararg ids: String) = TvCollection(id, "Collection $id", ids.map { card(it) })

    @Test fun `the tab stands directly before More Like This on a series and on a film`() {
        assertEquals(
            listOf(TitleTab.EPISODES, TitleTab.DETAILS, TitleTab.EXTRAS, TitleTab.CAST, TitleTab.COLLECTION, TitleTab.RELATED),
            titleTabs(series = true, hasRelated = true, hasCast = true, hasDetails = true, hasExtras = true, hasCollection = true),
        )
        assertEquals(
            listOf(TitleTab.DETAILS, TitleTab.EXTRAS, TitleTab.CAST, TitleTab.COLLECTION, TitleTab.RELATED),
            titleTabs(series = false, hasRelated = true, hasCast = true, hasDetails = true, hasExtras = true, hasCollection = true),
        )
    }

    @Test fun `the tab is last when there is no More Like This, and is not drawn without a collection`() {
        assertEquals(listOf(TitleTab.DETAILS, TitleTab.CAST, TitleTab.COLLECTION), titleTabs(series = false, hasRelated = false, hasCast = true, hasDetails = true, hasCollection = true))
        assertEquals(listOf(TitleTab.DETAILS, TitleTab.CAST, TitleTab.RELATED), titleTabs(series = false, hasRelated = true, hasCast = true, hasDetails = true))
        assertEquals(listOf(TitleTab.COLLECTION), titleTabs(series = false, hasRelated = false, hasCast = false, hasDetails = false, hasCollection = true))
    }

    @Test fun `the tab says Collection for one collection and Collections for two or more`() {
        assertEquals("detail.collection", collectionTabKey(1))
        assertEquals("detail.collections", collectionTabKey(2))
        assertEquals("detail.collections", collectionTabKey(5))
    }

    @Test fun `every collection starts a new row and the tiles are numbered flat across them`() {
        val spans = collectionRowSpans(listOf(collection("a", "1", "2", "3", "4", "5", "6", "7"), collection("b", "8", "9")), columns = 6)
        assertEquals(listOf(ExtraRowSpan(0, 0, 6), ExtraRowSpan(0, 6, 1), ExtraRowSpan(1, 7, 2)), spans)
    }

    @Test fun `Down from the last tile of a collection enters the next collection's first row, and never skips a row`() {
        val spans = collectionRowSpans(listOf(collection("a", "1", "2", "3"), collection("b", "4", "5", "6")), columns = 3)
        assertEquals(GridStep.To(3), extraStep(spans, 0, GridKey.DOWN))
        assertEquals(GridStep.To(5), extraStep(spans, 2, GridKey.DOWN))
        assertEquals(GridStep.To(2), extraStep(spans, 5, GridKey.UP))
        assertEquals(GridStep.LeaveUp, extraStep(spans, 1, GridKey.UP))
        assertEquals(GridStep.Stay, extraStep(spans, 4, GridKey.DOWN))
    }

    @Test fun `a tile's key is the collection's and the title's, so a title in two collections has two`() {
        val both = listOf(collection("a", "1", "2"), collection("b", "2", "3"))
        assertEquals(setOf("a/1", "a/2", "b/2", "b/3"), collectionRequesters(both).keys)
    }

    @Test fun `a collection with no member is dropped`() {
        assertEquals(listOf("a"), shownCollections(listOf(collection("a", "1"), TvCollection("b", "Empty"))).map { it.id })
    }

    @Test fun `entering a collection brings its heading to the top of the window, a later row scrolls only as far as it needs`() {
        // the second collection's heading is 900 px down; its first row is under it
        assertEquals(900f, collectionWindowTarget(true, sectionTop = 900f, rowTop = 960f, rowHeight = 300f, scroll = 0f, windowHeight = 700f, clearPx = 24f))
        // a later row: at offset 800 in the window it ends at 1100, so the window moves 424 px to leave its foot 24 px above the window's
        assertEquals(624f, collectionWindowTarget(false, sectionTop = 0f, rowTop = 1000f, rowHeight = 300f, scroll = 200f, windowHeight = 700f, clearPx = 24f))
        // a row already wholly inside the window does not move it
        assertEquals(200f, collectionWindowTarget(false, sectionTop = 0f, rowTop = 300f, rowHeight = 300f, scroll = 200f, windowHeight = 700f, clearPx = 24f))
    }
}
