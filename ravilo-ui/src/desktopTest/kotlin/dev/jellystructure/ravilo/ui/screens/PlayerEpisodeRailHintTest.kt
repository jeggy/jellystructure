package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import kotlin.test.Test

/** DEB-10838 (DEB-9778 FR-13) — the episode row's header is the season alone with the new player on; the shipped player keeps its hint. */
@OptIn(ExperimentalTestApi::class)
class PlayerEpisodeRailHintTest {
    private fun entry(id: String) = PlayerEpisodeEntry(
        id = id, numberLabel = "1", title = "t-$id", kicker = "S02E01", durationLabel = "42m", progressPct = 0f, watched = false, stillUrls = listOf("/still/$id.jpg"), overview = null,
    )

    private val episodes = listOf(entry("a"), entry("b"), entry("c"))

    @Test
    fun hintIsNotDrawnWhenShowHintIsFalse() = runComposeUiTest {
        setContent { EpisodeRail(DaylightColors, episodes, currentEpIndex = 0, focusedEpIdx = 0, showHint = false) }
        onNodeWithText("Season", substring = true).assertIsDisplayed()
        onNodeWithText("switch", substring = true).assertDoesNotExist()
    }

    @Test
    fun hintIsDrawnWhenShowHintIsTrue() = runComposeUiTest {
        setContent { EpisodeRail(DaylightColors, episodes, currentEpIndex = 0, focusedEpIdx = 0, showHint = true) }
        onNodeWithText("switch", substring = true).assertIsDisplayed()
    }
}
