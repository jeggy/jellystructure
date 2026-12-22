package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import kotlin.test.Test

/**
 * DEB-10046 (R182 FR-RV-SKIP1-2) — when the countdown runs out the card slides away over [RaviloMotion.NEXT_UP_SLIDE_MS], and the
 * player has already moved on to the next episode, so the player's own inputs name the episode after it. The card keeps drawing
 * what it announced for as long as it leaves, and takes the live episode again when it next rises.
 */
@OptIn(ExperimentalTestApi::class)
class NextUpCardHoldsItsEpisodeTest {
    private fun face(label: String, title: String, countdown: Int) = NextUpFace(
        mode = CreditsCardMode.NEXT_EPISODE, itemKicker = "S1 · E3", isSeries = true,
        nextEpLabel = label, nextEpTitle = title, nextEpStillUrls = emptyList(), countdown = countdown, totalSecs = 6,
    )

    @Test
    fun `the card leaves showing the episode it announced, not the one after it`() = runSkikoComposeUiTest(size = Size(960f, 540f), density = Density(1f)) {
        var visible by mutableStateOf(true)
        var live by mutableStateOf(face("S1 · E4", "Announced Episode", countdown = 1))
        mainClock.autoAdvance = false
        setContent {
            NextUpCardSlot(visible = visible, face = live, modifier = Modifier, colors = DaylightColors, nuFocus = NuFocus.PLAY, handsetFull = false)
        }
        mainClock.advanceTimeBy(RaviloMotion.NEXT_UP_SLIDE_MS + 100L)
        onNodeWithText("Announced Episode").assertExists()

        // advanceNext(): the card is told to leave, and the player's inputs move on to the next episode with a fresh count.
        visible = false
        live = face("S1 · E5", "Episode After Next", countdown = 6)
        mainClock.advanceTimeBy(RaviloMotion.NEXT_UP_SLIDE_MS / 2L)
        onNodeWithText("Announced Episode").assertExists()
        onNodeWithText("Episode After Next").assertDoesNotExist()
        onNodeWithText("Episode After Next", substring = true, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `the card rises with the live episode the next time`() = runSkikoComposeUiTest(size = Size(960f, 540f), density = Density(1f)) {
        var visible by mutableStateOf(false)
        var live by mutableStateOf(face("S1 · E4", "Announced Episode", countdown = 1))
        setContent {
            NextUpCardSlot(visible = visible, face = live, modifier = Modifier, colors = DaylightColors, nuFocus = NuFocus.PLAY, handsetFull = false)
        }
        waitForIdle()
        live = face("S1 · E5", "Episode After Next", countdown = 6)
        visible = true
        waitForIdle()
        onNodeWithText("Episode After Next").assertExists()
    }
}
