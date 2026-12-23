package dev.jellystructure.ravilo.screen

import dev.jellystructure.shared.tv.Season
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-10104 (DEB-9839, FR-14; FR-5, FR-6, FR-7, FR-11) — the Samsung title page's tab rules, under Node. */
class ScreenDetailTabsTest {
    private fun season(index: Int) = Season(index = index, name = "", episodes = emptyList())

    @Test fun aSeriesAlwaysHasEpisodesFirst() {
        assertEquals(listOf(DetailTab.EPISODES), detailTabs(series = true, hasRelated = false, hasCast = false, hasDetails = false))
        assertEquals(DetailTab.entries, detailTabs(true, true, true, true))
    }

    @Test fun aFilmDrawsOnlyTheTabsThatHaveSomething() {
        assertEquals(emptyList(), detailTabs(series = false, hasRelated = false, hasCast = false, hasDetails = false))
        assertEquals(listOf(DetailTab.RELATED), detailTabs(false, true, false, false))
        assertEquals(listOf(DetailTab.CAST, DetailTab.DETAILS), detailTabs(false, false, true, true))
    }

    @Test fun leftAndRightStopAtTheEnds() {
        val tabs = detailTabs(true, true, true, true)
        assertNull(neighbourTab(tabs, DetailTab.EPISODES, -1))
        assertEquals(DetailTab.RELATED, neighbourTab(tabs, DetailTab.EPISODES, 1))
        assertEquals(DetailTab.DETAILS, neighbourTab(tabs, DetailTab.CAST, 1))
        assertNull(neighbourTab(tabs, DetailTab.DETAILS, 1))
    }

    @Test fun minutesLeftRoundsUpAndNeverReadsNegative() {
        assertEquals(32, minutesLeft(45, 0.29f))   // 45 × 0.71 = 31.95
        assertEquals(1, minutesLeft(60, 0.999f))
        assertEquals(60, minutesLeft(90, (1800000.0 / 5400000.0).toFloat()))   // a third in: 60 left exactly, never 61 from float noise
        assertNull(minutesLeft(0, 0.5f))
        assertNull(minutesLeft(45, 1f))
    }

    @Test fun theComingCardEndsItsOwnSeasonElseTheLastOne() {
        val seasons = listOf(season(0), season(1), season(2))
        assertEquals(2, comingSeasonIndex(seasons, 2))
        assertEquals(2, comingSeasonIndex(seasons, 3))
        assertNull(comingSeasonIndex(emptyList(), 1))
    }

    @Test fun aNewestFirstSeriesRowRunsNewestToOldest() {
        assertEquals(listOf(1, 2, 3), episodeRowOrder(listOf(1, 2, 3), newestFirst = false))
        assertEquals(listOf(3, 2, 1), episodeRowOrder(listOf(1, 2, 3), newestFirst = true))
        assertEquals(emptyList(), episodeRowOrder(emptyList<Int>(), newestFirst = true))
    }

    @Test fun theHeroFoldsOnlyBelowTheButtons() {
        assertFalse(foldsFor("actions"))
        assertFalse(foldsFor("bar"))
        assertFalse(foldsFor(null))
        assertTrue(foldsFor("tabs"))
        assertTrue(foldsFor("episodes"))
        assertTrue(foldsFor("season-control"))
    }

    // DEB-10286 (FR-11) — the More panel is the hero's own, so its rows keep the hero open; the season list's rows fold it.
    @Test fun theMorePanelKeepsTheHeroOpenButTheSeasonListFoldsIt() {
        assertFalse(foldsFor("popup", morePanel = true))
        assertTrue(foldsFor("popup", morePanel = false))
        assertTrue(foldsFor("tabs", morePanel = true))
    }
}
