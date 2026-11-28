package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.shared.tv.Episode
import dev.jellystructure.shared.tv.Season
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-5835 (FR-9) — a series always has something under Play, or no Play. */
class SeriesPlayTargetTest {
    private fun ep(id: String, n: Int) = Episode(id = id, episodeNumber = n, title = "Invented $n", runtime = 20, overview = null, stillUrl = null)
    private fun season(i: Int, vararg eps: Episode) = Season(index = i, name = "Season $i", episodes = eps.toList())

    @Test fun resumeTargetWinsAndPlaysFromItsOwnSeason() {
        val seasons = listOf(season(1, ep("a", 1)), season(2, ep("b", 1)))
        assertEquals("b" to 1, seriesPlayTarget(seasons, 0, "b"))
    }

    @Test fun shownSeasonFirstEpisodeWithNoResume() {
        val seasons = listOf(season(1, ep("a", 1)), season(2, ep("b", 1), ep("c", 2)))
        assertEquals("b" to 1, seriesPlayTarget(seasons, 1, null))
    }

    @Test fun emptyShownSeasonFallsToFirstSeasonWithAnEpisode() {
        val seasons = listOf(season(1), season(2), season(3, ep("x", 1)), season(4, ep("y", 1)))
        assertEquals("x" to 2, seriesPlayTarget(seasons, 1, null))
    }

    @Test fun noEpisodeAnywhereDrawsNoPlay() {
        assertNull(seriesPlayTarget(listOf(season(1), season(2)), 0, null))
        assertNull(seriesPlayTarget(emptyList(), 0, null))
    }
}
