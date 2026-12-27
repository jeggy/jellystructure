package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.shared.tv.Season
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * DEB-9839 (DEB-10103) — the tabs page's pure rules: which tabs are drawn (FR-5), the minutes left on the primary button (FR-4) and which
 * season's row the *Coming* card ends (FR-7). The page's keys are walked in `SeriesDetailFocusTest` and `MovieDetailFocusTest`.
 */
class TitlePageTabsRulesTest {
    @Test fun `a series always draws Episodes, in the order of the round`() {
        assertEquals(listOf(TitleTab.EPISODES), titleTabs(series = true, hasRelated = false, hasCast = false, hasDetails = false))
        assertEquals(
            listOf(TitleTab.EPISODES, TitleTab.DETAILS, TitleTab.CAST, TitleTab.RELATED),   // FR-23
            titleTabs(series = true, hasRelated = true, hasCast = true, hasDetails = true),
        )
    }

    @Test fun `a film's tabs are Details, Cast and Crew, More Like This, so it opens on Details (FR-23)`() {
        val tabs = titleTabs(series = false, hasRelated = true, hasCast = true, hasDetails = true)
        assertEquals(listOf(TitleTab.DETAILS, TitleTab.CAST, TitleTab.RELATED), tabs)
        assertEquals(TitleTab.DETAILS, tabs.first())
    }

    @Test fun `the phone keeps FR-5's old order until its own row`() {
        assertEquals(
            listOf(TitleTab.EPISODES, TitleTab.RELATED, TitleTab.CAST, TitleTab.DETAILS),
            titleTabs(series = true, hasRelated = true, hasCast = true, hasDetails = true, phone = true),
        )
    }

    @Test fun `a film draws only the tabs that have something, and no tab at all when none does`() {
        assertEquals(emptyList(), titleTabs(series = false, hasRelated = false, hasCast = false, hasDetails = false))
        assertEquals(listOf(TitleTab.RELATED), titleTabs(series = false, hasRelated = true, hasCast = false, hasDetails = false))
        assertEquals(listOf(TitleTab.DETAILS, TitleTab.CAST), titleTabs(series = false, hasRelated = false, hasCast = true, hasDetails = true))
    }

    @Test fun `only a TV folds the hero and opens More above its row, never Ravilo Web or the desktop (FR-13)`() {
        assertEquals(true, titlePageIsTenFoot(LayoutFamily.TV, isWeb = false))
        assertEquals(false, titlePageIsTenFoot(LayoutFamily.TV, isWeb = true))
        assertEquals(false, titlePageIsTenFoot(LayoutFamily.DESKTOP, isWeb = false))
        assertEquals(false, titlePageIsTenFoot(LayoutFamily.PHONE, isWeb = false))
    }

    @Test fun `the minutes left are the runtime times what is left, rounded up`() {
        assertEquals(32, minutesLeft(60, 0.47f))      // 31.8
        assertEquals(71, minutesLeft(112, 2_472_000f / 6_720_000f))   // 70.8: a film resuming at 0:41:12 of 1 h 52
        assertEquals(60, minutesLeft(60, 0f))
        assertEquals(1, minutesLeft(60, 0.99f))
    }

    @Test fun `no runtime on the wire or nothing left gives no minutes`() {
        assertNull(minutesLeft(0, 0.5f))
        assertNull(minutesLeft(60, 1f))
        assertNull(minutesLeft(-3, 0.1f))
    }

    private fun seasons(vararg indexes: Int) = indexes.map { Season(index = it, name = "Season $it", episodes = emptyList()) }

    @Test fun `the Coming card ends its own season's row when the season is in the library`() {
        assertEquals(1, comingCardSeasonIndex(seasons(1, 2, 3), nextSeason = 2))
    }

    @Test fun `the Coming card ends the last season's row when its season is not in the library yet`() {
        assertEquals(1, comingCardSeasonIndex(seasons(1, 2), nextSeason = 3))
        assertEquals(1, comingCardSeasonIndex(seasons(0, 1), nextSeason = 2))   // Specials are not the last season
    }

    @Test fun `a series with no counted season has no row for the Coming card`() {
        assertNull(comingCardSeasonIndex(seasons(0), nextSeason = 1))
        assertNull(comingCardSeasonIndex(emptyList(), nextSeason = 1))
    }
}
