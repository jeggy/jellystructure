package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.shared.tv.LiveTvChannel
import dev.jellystructure.shared.tv.LiveTvProgramInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-9892 (DEB-9828 FR-12, FR-13) — on a 960 × 540 dp TV, what the film player, the live player and the radio layout draw over
 * the picture is 48 dp or more from the sides and 27 dp or more from the top and bottom, and the lines that say which key to
 * press are 12 sp. The computer's layout keeps the numbers it had.
 */
@OptIn(ExperimentalTestApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
class PlayerTvSafeAreaTest {
    private fun screen(family: LayoutFamily, content: @Composable BoxScope.() -> Unit, check: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(size = Size(960f, 540f), density = Density(1f)) {
            setContent { CompositionLocalProvider(LocalLayoutFamily provides family) { Box(Modifier.fillMaxSize(), content = content) } }
            waitForIdle()
            check()
        }

    private fun SemanticsNodeInteraction.fontSize(): TextUnit {
        val results = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.first().layoutInput.style.fontSize
    }

    private val hour = 3_600_000L
    private fun programme(name: String, startsInHours: Long = 0) = System.currentTimeMillis().let { now ->
        LiveTvProgramInfo(name = name, startMs = now - hour / 2 + startsInHours * hour, endMs = now + hour / 2 + startsInHours * hour)
    }
    private fun channel(i: Int, radio: Boolean = false, now: String? = "Stand-in Programme", next: String? = "Stand-in Next") = LiveTvChannel(
        channelId = "c$i", name = "Safe Area Test $i", number = i, order = i, shown = true, logoUrl = null, category = "", hasGuide = now != null,
        currentProgram = now?.let { programme(it) }, nextProgram = next?.let { programme(it, startsInHours = 1) }, kind = if (radio) "radio" else "tv",
    )

    @Composable
    private fun EpisodeChrome() = PlayerChrome(
        colors = DaylightColors, itemTitle = "Stand-in Title", itemKicker = "S1 · E2",
        positionMs = 100_000L, durationMs = 3_600_000L, bufferedMs = 0L, scrubbing = false, scrubPos = 0L,
        isPlaying = true, focus = PlFocus.PLAY, hasNextEp = true, isSeries = true,
        epRailOpen = false, pickerOpen = false, nextUpVisible = false,
        onControlClick = {}, onControlHover = {}, onSeekStart = {}, onSeekDrag = {}, onSeekEnd = {},
    )

    @Composable
    private fun UpNext() = NextUpCard(
        colors = DaylightColors, mode = CreditsCardMode.NEXT_EPISODE, itemKicker = "S1 · E2", isSeries = true,
        nextEpLabel = "S1 · E3", nextEpTitle = "Stand-in Next Episode", nextEpStillUrls = emptyList(),
        countdown = 8, totalSecs = 10, nuFocus = NuFocus.PLAY,
    )

    @Test
    fun `the film player's control row, Episodes pill sit inside the TV's safe area`() = screen(LayoutFamily.TV, { EpisodeChrome() }) {
        val pill = onNodeWithTag(PLAYER_EPISODES_TAG).getUnclippedBoundsInRoot()
        assertEquals(513.dp, pill.bottom)
        assertTrue(pill.left >= 48.dp, "the Episodes pill starts at ${pill.left}")
        val skipBack = onNodeWithText("−10s").getUnclippedBoundsInRoot()
        assertTrue(skipBack.bottom < pill.top && skipBack.left >= 48.dp, "the control row is above the pill and inside the side: $skipBack")
        assertTrue(onNodeWithText("Next", substring = true).getUnclippedBoundsInRoot().right <= 912.dp, "the row's last button ends inside the side")
    }

    // DEB-10676 (seven-small-tv-papercuts FR-16) — the remote cannot reach the button, so the TV does not draw it.
    @Test
    fun `the film player draws no Back button on a TV`() {
        screen(LayoutFamily.TV, { EpisodeChrome() }) { onNodeWithTag(PLAYER_BACK_TAG).assertDoesNotExist() }
        screen(LayoutFamily.TV, { FilmChrome(PlFocus.PLAY) }) { onNodeWithTag(PLAYER_BACK_TAG).assertDoesNotExist() }
    }

    @Composable
    private fun FilmChrome(focus: PlFocus) = PlayerChrome(
        colors = DaylightColors, itemTitle = "Stand-in Title", itemKicker = null,
        positionMs = 100_000L, durationMs = 3_600_000L, bufferedMs = 0L, scrubbing = false, scrubPos = 0L,
        isPlaying = true, focus = focus, hasNextEp = false, isSeries = false,
        epRailOpen = false, pickerOpen = false, nextUpVisible = false,
        onControlClick = {}, onControlHover = {}, onSeekStart = {}, onSeekDrag = {}, onSeekEnd = {},
    )

    // DEB-10045 (FR-12) — play/pause is drawn 50 dp for its 44 with focus, a scale about its centre. The test's bounds for a scaled node
    // keep its 44 dp size and take the scaled top, so what is drawn ends 50 dp under that top.
    private val focusedDrawnSize = 50.dp

    @Test
    fun `a film's play pause ends on the 27 dp line with focus, and rests 30 dp up without`() {
        screen(LayoutFamily.TV, { FilmChrome(PlFocus.PLAY) }) {
            val play = onNodeWithTag(PLAYER_PLAY_TAG).getUnclippedBoundsInRoot()
            assertEquals(513.dp, play.top + focusedDrawnSize)
        }
        screen(LayoutFamily.TV, { FilmChrome(PlFocus.SKIP_BACK) }) {
            val play = onNodeWithTag(PLAYER_PLAY_TAG).getUnclippedBoundsInRoot()
            assertEquals(44.dp, play.bottom - play.top)
            assertEquals(510.dp, play.bottom)
        }
    }

    @Test
    fun `an episode's band with the pill keeps its edge and its focused play pause ends 9 dp above the pill`() = screen(LayoutFamily.TV, { EpisodeChrome() }) {
        val pill = onNodeWithTag(PLAYER_EPISODES_TAG).getUnclippedBoundsInRoot()
        assertEquals(513.dp, pill.bottom)
        assertEquals(pill.top - 9.dp, onNodeWithTag(PLAYER_PLAY_TAG).getUnclippedBoundsInRoot().top + focusedDrawnSize)
    }

    @Test
    fun `a computer's film keeps play pause where it was`() = screen(LayoutFamily.DESKTOP, { FilmChrome(PlFocus.SKIP_BACK) }) {
        assertEquals(524.dp, onNodeWithTag(PLAYER_PLAY_TAG).getUnclippedBoundsInRoot().bottom)
    }

    @Test
    fun `the film player on a computer keeps its edges`() = screen(LayoutFamily.DESKTOP, { EpisodeChrome() }) {
        assertEquals(524.dp, onNodeWithTag(PLAYER_EPISODES_TAG).getUnclippedBoundsInRoot().bottom)
        assertEquals(17.dp, onNodeWithTag(PLAYER_BACK_TAG).getUnclippedBoundsInRoot().top)
    }

    @Test
    fun `the Up Next card's corner is the safe area's on a TV and the screen's own on a computer`() {
        screen(LayoutFamily.TV, { Box(Modifier.align(Alignment.BottomEnd)) { UpNext() } }) {
            val card = onNodeWithTag(NEXT_UP_CARD_TAG).getUnclippedBoundsInRoot()
            assertEquals(912.dp, card.right)
            assertEquals(513.dp, card.bottom)
        }
        screen(LayoutFamily.DESKTOP, { Box(Modifier.align(Alignment.BottomEnd)) { UpNext() } }) {
            val card = onNodeWithTag(NEXT_UP_CARD_TAG).getUnclippedBoundsInRoot()
            assertEquals(932.dp, card.right)
            assertEquals(516.dp, card.bottom)
        }
    }

    @Test
    fun `the live player's badge, typed number, zap banner and channel banner sit inside the TV's safe area`() = screen(LayoutFamily.TV, {
        LiveBadge()
        ChannelNumberEntry("12")
        ZapBanner(channel(7))
        Box(Modifier.align(Alignment.BottomCenter)) { ChannelBar(channel(3)) }
    }) {
        val badge = onNodeWithTag(LIVE_BADGE_TAG).getUnclippedBoundsInRoot()
        assertEquals(48.dp, badge.left)
        assertEquals(27.dp, badge.top)
        assertEquals(27.dp, onNodeWithTag(LIVE_NUMBER_ENTRY_TAG).getUnclippedBoundsInRoot().top)
        assertEquals(12.sp, onNodeWithText("Enter channel number").fontSize())
        val zap = onNodeWithTag(LIVE_ZAP_BANNER_TAG).getUnclippedBoundsInRoot()
        assertEquals(912.dp, zap.right)
        assertEquals(27.dp, zap.top)
        val line = onNodeWithTag(LIVE_CHANNEL_BAR_PROGRESS_TAG).getUnclippedBoundsInRoot()
        assertEquals(48.dp, line.left)
        assertEquals(912.dp, line.right)
        assertEquals(513.dp, line.bottom)
        assertTrue(onNodeWithText("Safe Area Test 3").getUnclippedBoundsInRoot().left >= 48.dp)
    }

    @Test
    fun `the live player's overlays on a computer keep their edges`() = screen(LayoutFamily.DESKTOP, {
        LiveBadge()
        ChannelNumberEntry("12")
        ZapBanner(channel(7))
        Box(Modifier.align(Alignment.BottomCenter)) { ChannelBar(channel(3)) }
    }) {
        val badge = onNodeWithTag(LIVE_BADGE_TAG).getUnclippedBoundsInRoot()
        assertEquals(20.dp, badge.left)
        assertEquals(20.dp, badge.top)
        assertEquals(20.dp, onNodeWithTag(LIVE_NUMBER_ENTRY_TAG).getUnclippedBoundsInRoot().top)
        assertEquals(11.sp, onNodeWithText("Enter channel number").fontSize())
        assertEquals(940.dp, onNodeWithTag(LIVE_ZAP_BANNER_TAG).getUnclippedBoundsInRoot().right)
        val line = onNodeWithTag(LIVE_CHANNEL_BAR_PROGRESS_TAG).getUnclippedBoundsInRoot()
        assertEquals(28.dp, line.left)
        assertEquals(932.dp, line.right)
        assertEquals(522.dp, line.bottom)
    }

    @Test
    fun `the Now-Next panel's heading and rows sit inside the TV's safe area and its rows keep their width`() {
        var tvRowWidth = 0.dp
        screen(LayoutFamily.TV, { NowNextOverlay(channels = (1..5).map { channel(it) }, currentChannelId = "c3", onSelect = {}, onDismiss = {}) }) {
            waitUntil(timeoutMillis = 5_000) { onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(27.dp, onNodeWithText("TV Guide", useUnmergedTree = true).getUnclippedBoundsInRoot().top)
            val row = onNode(isFocused()).getUnclippedBoundsInRoot()
            assertEquals(912.dp, row.right)
            tvRowWidth = row.right - row.left
            assertEquals(12.sp, onAllNodes(hasText("Next: Stand-in Next"), useUnmergedTree = true).onFirst().fontSize())
        }
        screen(LayoutFamily.DESKTOP, { NowNextOverlay(channels = (1..5).map { channel(it) }, currentChannelId = "c3", onSelect = {}, onDismiss = {}) }) {
            waitUntil(timeoutMillis = 5_000) { onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(20.dp, onNodeWithText("TV Guide", useUnmergedTree = true).getUnclippedBoundsInRoot().top)
            val row = onNode(isFocused()).getUnclippedBoundsInRoot()
            assertEquals(940.dp, row.right)
            assertEquals(tvRowWidth, row.right - row.left)
            assertEquals(11.sp, onAllNodes(hasText("Next: Stand-in Next"), useUnmergedTree = true).onFirst().fontSize())
        }
    }

    @Test
    fun `the radio key hint is 12 sp and stays inside the safe area at the orbit's lowest step`() {
        // the orbit's lowest step on a 540 dp set, read from the same table the layout moves by
        val lowest = (0 until RadioBurnIn.POSITIONS).maxOf { RadioBurnIn.offsetPx(it, 960f, 540f).second }
        assertEquals(18, lowest)
        assertEquals(18f, RadioBurnIn.LOWEST_STEP * 540f)
        screen(LayoutFamily.TV, { RadioNowPlaying(channel(4, radio = true), stopped = false, orbit = true) }) {
            val hint = onNodeWithTag(RADIO_KEY_HINT_TAG)
            assertEquals(12.sp, hint.fontSize())
            assertEquals((540 - 27 - lowest).dp, hint.getUnclippedBoundsInRoot().bottom)
            // the block is still the centred one: as far from the top as from the bottom, to the pixel's rounding
            val block = onNodeWithTag(RADIO_BLOCK_TAG).getUnclippedBoundsInRoot()
            assertTrue((block.top - (540.dp - block.bottom)).value in -1f..1f, "the block is centred: $block")
            assertTrue(hint.getUnclippedBoundsInRoot().top - block.bottom >= 12.dp)
        }
    }

    @Test
    fun `a TV layout that runs no orbit rests the hint on the safe area's edge`() = screen(LayoutFamily.TV, { RadioNowPlaying(channel(4, radio = true), stopped = false) }) {
        assertEquals(513.dp, onNodeWithTag(RADIO_KEY_HINT_TAG).getUnclippedBoundsInRoot().bottom)
    }

    @Test
    fun `a stopped station with a two-line programme keeps 12 dp between the block and the hint`() {
        val long = "Stand-in programme with a name long enough to wrap onto a second line of the block"
        screen(LayoutFamily.TV, { RadioNowPlaying(channel(4, radio = true, now = long), stopped = true, orbit = true) }) {
            assertEquals(12.sp, onNodeWithText("Press play to tune in again").fontSize())
            val hint = onNodeWithTag(RADIO_KEY_HINT_TAG).getUnclippedBoundsInRoot()
            val block = onNodeWithTag(RADIO_BLOCK_TAG).getUnclippedBoundsInRoot()
            assertEquals(495.dp, hint.bottom)
            assertTrue(hint.top - block.bottom >= 12.dp, "the block ends at ${block.bottom}, the hint starts at ${hint.top}")
            // centred it would end 3 dp above the hint, so it has given way upward — and is still inside the safe area
            assertTrue(block.top < 540.dp - block.bottom && block.top >= 27.dp, "the block runs ${block.top} to ${block.bottom}")
        }
    }

    @Test
    fun `the radio layout on a computer keeps its design's hint`() {
        val long = "Stand-in programme with a name long enough to wrap onto a second line of the block"
        screen(LayoutFamily.DESKTOP, { RadioNowPlaying(channel(4, radio = true, now = long), stopped = true) }) {
            val hint = onNodeWithTag(RADIO_KEY_HINT_TAG)
            assertEquals(9.sp, hint.fontSize())
            assertEquals(519.dp, hint.getUnclippedBoundsInRoot().bottom)
            assertEquals(9.sp, onNodeWithText("Press play to tune in again").fontSize())
            val block = onNodeWithTag(RADIO_BLOCK_TAG).getUnclippedBoundsInRoot()
            assertTrue((block.top - (540.dp - block.bottom)).value in -1f..1f, "the block is centred: $block")
        }
    }
}
