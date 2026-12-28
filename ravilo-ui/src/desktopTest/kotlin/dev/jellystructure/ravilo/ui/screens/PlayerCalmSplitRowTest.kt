package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-10879 (DEB-9778 FR-14, FR-15, FR-16) — the TV's row splits around a centred ▶: Previous · Episodes at the left gutter, Audio & Subs · Next (· Speakers) at the
 * right, the paused hint in the middle of the times line; and the rail the new player opens takes the TV's card focus. The frames themselves are QA's.
 */
@OptIn(ExperimentalTestApi::class)
class PlayerCalmSplitRowTest {
    private fun chrome(episode: Boolean, next: Boolean, previous: Boolean, speakers: Boolean = false, paused: Boolean = false): @androidx.compose.runtime.Composable () -> Unit = {
        Box(Modifier.fillMaxSize()) {
            PlayerCalmChrome(
                colors = DaylightColors, itemTitle = "t", episodeLine = "S03E01 · t", logoUrl = null, logoInk = null, seriesName = null,
                positionMs = 600_000L, durationMs = 3_600_000L, bufferedMs = 0L, scrubbing = false, scrubPos = 0L, scrubPreview = null,
                isPlaying = !paused, focus = PlFocus.PLAY,
                items = calmRowItems(CalmSurface.TV, episode, next, hasSpeakers = speakers, hasPrevious = previous), previousCode = if (previous) "S02E10" else null,
                stallActive = false, surface = CalmSurface.TV, paused = paused,
                onControlClick = {}, onControlHover = {}, onSeekStart = {}, onSeekDrag = {}, onSeekEnd = {},
            )
        }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.rootMiddle(): Float = onRoot().getUnclippedBoundsInRoot().let { (it.left + it.width / 2).value }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.centreX(): Dp = getUnclippedBoundsInRoot().let { it.left + it.width / 2 }

    @Test fun `an episode draws Previous and Episodes left of play and Audio and Subs and Next right of it, with play centred`() = runComposeUiTest {
        setContent { chrome(episode = true, next = true, previous = true)() }
        onNodeWithTag(PLAYER_PREVIOUS_TAG).assertIsDisplayed()
        val prev = onNodeWithTag(PLAYER_PREVIOUS_TAG).getUnclippedBoundsInRoot()
        val eps = onNodeWithTag(PLAYER_EPISODES_TAG).getUnclippedBoundsInRoot()
        val play = onNodeWithTag(PLAYER_PLAY_TAG).getUnclippedBoundsInRoot()
        val tracks = onNodeWithText("Audio & Subs").getUnclippedBoundsInRoot()
        val next = onNodeWithText("Next").getUnclippedBoundsInRoot()
        assertTrue(prev.right <= eps.left, "Previous, then Episodes: $prev $eps")
        assertTrue(eps.right < play.left, "a gap between Episodes and play: $eps $play")
        assertTrue(play.right < tracks.left, "Audio & Subs stands right of play")
        assertTrue(tracks.right <= next.left, "Audio & Subs, then Next")
        assertEquals(rootMiddle(), (play.left + play.width / 2).value, 1f, "play is on the screen's middle")
    }

    @Test fun `play stays centred with Speakers too`() = runComposeUiTest {
        setContent { chrome(episode = true, next = true, previous = true, speakers = true)() }
        assertEquals(rootMiddle(), onNodeWithTag(PLAYER_PLAY_TAG).centreX().value, 1f)
    }

    @Test fun `the left group is held against the left gutter`() = runComposeUiTest {
        setContent { chrome(episode = true, next = true, previous = true)() }
        val prev = onNodeWithTag(PLAYER_PREVIOUS_TAG).getUnclippedBoundsInRoot()
        assertEquals(48f, prev.left.value, 3f, "Previous starts at the 48 dp gutter (the pill grows 5 % only under focus)")
    }

    @Test fun `the first episode has Episodes alone on the left, and Previous is not drawn`() = runComposeUiTest {
        setContent { chrome(episode = true, next = true, previous = false)() }
        onNodeWithTag(PLAYER_PREVIOUS_TAG).assertDoesNotExist()
        assertEquals(48f, onNodeWithTag(PLAYER_EPISODES_TAG).getUnclippedBoundsInRoot().left.value, 3f)
    }

    @Test fun `a film draws nothing left of play`() = runComposeUiTest {
        setContent { chrome(episode = false, next = false, previous = false)() }
        onNodeWithTag(PLAYER_PREVIOUS_TAG).assertDoesNotExist()
        onNodeWithTag(PLAYER_EPISODES_TAG).assertDoesNotExist()
        val play = onNodeWithTag(PLAYER_PLAY_TAG).getUnclippedBoundsInRoot()
        val tracks = onNodeWithText("Audio & Subs").getUnclippedBoundsInRoot()
        assertTrue(tracks.left > play.right)
    }

    @Test fun `Previous is spoken with the episode's code`() = runComposeUiTest {
        setContent { chrome(episode = true, next = true, previous = true)() }
        onNodeWithTag(PLAYER_PREVIOUS_TAG).assertContentDescriptionEquals("Previous · S02E10")
    }

    @Test fun `paused, the hint stands in the middle of the times line, not on the row`() = runComposeUiTest {
        setContent { chrome(episode = true, next = true, previous = true, paused = true)() }
        val hint = onNodeWithTag(CALM_HINT_TAG).getUnclippedBoundsInRoot()
        val play = onNodeWithTag(PLAYER_PLAY_TAG).getUnclippedBoundsInRoot()
        assertEquals(rootMiddle(), (hint.left + hint.width / 2).value, 2f, "the hint is on the screen's middle")
        assertTrue(hint.bottom <= play.top, "the times line is above the row: $hint $play")
    }

    // ─── FR-16: the rail ─────────────────────────────────────────────────────

    private fun entry(id: String) = PlayerEpisodeEntry(
        id = id, numberLabel = "1", title = "title-$id", kicker = "S02E01", durationLabel = "52m", progressPct = 0f, watched = false, stillUrls = listOf("/still/$id.jpg"), overview = null,
    )
    private val episodes = listOf(entry("a"), entry("b"), entry("c"))

    @Test fun `with calm the first card stays inside the gutter when it holds focus`() = runComposeUiTest {
        setContent { Box(Modifier.fillMaxSize()) { EpisodeRail(DaylightColors, episodes, currentEpIndex = 1, focusedEpIdx = 0, calm = true) } }
        waitForIdle()
        mainClock.advanceTimeBy(600)
        val first = onNodeWithText("1. title-a").getUnclippedBoundsInRoot()
        assertTrue(first.left.value >= 48f - 0.5f, "the first card's title plate starts at or after the gutter: ${first.left}")
    }

    @Test fun `with calm the focused card's title is a plate and the shipped rail is unchanged`() = runComposeUiTest {
        setContent { Box(Modifier.fillMaxSize()) { EpisodeRail(DaylightColors, episodes, currentEpIndex = 1, focusedEpIdx = 0, calm = true) } }
        onNodeWithText("1. title-a").assertIsDisplayed()
        onAllNodesWithText("52m", substring = true, useUnmergedTree = true).assertCountEquals(3)
    }

    @Test fun `without calm the rail still draws as before`() = runComposeUiTest {
        setContent { Box(Modifier.fillMaxSize()) { EpisodeRail(DaylightColors, episodes, currentEpIndex = 1, focusedEpIdx = 0) } }
        onNodeWithText("switch", substring = true).assertDoesNotExist()   // DEB-11091 (FR-17) — no key hint in either chrome
        onNodeWithText("1. title-a").assertIsDisplayed()
    }
}
