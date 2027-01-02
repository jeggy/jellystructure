package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-12228 (DEB-9778 FR-16, FR-5) — a click on an episode card in the rail picks that card, in the new player and the old one. */
@OptIn(ExperimentalTestApi::class)
class PlayerEpisodeRailClickTest {
    private fun entry(id: String) = PlayerEpisodeEntry(
        id = id, numberLabel = id, title = "title-$id", kicker = "S02E01", durationLabel = "42m", progressPct = 0f, watched = false, stillUrls = listOf("/still/$id.jpg"), overview = null,
    )

    private val episodes = listOf(entry("1"), entry("2"), entry("3"))

    private fun clickPicks(calm: Boolean, title: String, expected: Int) = runComposeUiTest {
        val picked = mutableListOf<Int>()
        setContent { EpisodeRail(DaylightColors, episodes, currentEpIndex = 0, focusedEpIdx = 0, calm = calm, onPick = { picked += it }) }
        onNodeWithText(title, substring = true).performClick()
        assertEquals(listOf(expected), picked)
    }

    @Test fun clickOnAnotherCardPicksItInTheNewChrome() = clickPicks(calm = true, title = "title-2", expected = 1)
    @Test fun clickOnTheLastCardPicksItInTheNewChrome() = clickPicks(calm = true, title = "title-3", expected = 2)
    @Test fun clickOnThePlayingCardPicksItsOwnIndex() = clickPicks(calm = true, title = "title-1", expected = 0)
    @Test fun clickOnAnotherCardPicksItInTheOldChrome() = clickPicks(calm = false, title = "title-2", expected = 1)
}
