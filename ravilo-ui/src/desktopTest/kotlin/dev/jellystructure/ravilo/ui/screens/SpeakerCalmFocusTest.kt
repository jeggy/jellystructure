package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.ui.seams.SoundVolume
import dev.jellystructure.ravilo.ui.seams.VolumeReadout
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-11096 (DEB-11088 FR-20) — on the TV, the speaker volume readout stands under the new player's clock, right-aligned to it, inside the gutter; and the Speakers
 * panels' focused row is FR-24's colour face with the face's dark ink, not R350's ring.
 */
@OptIn(ExperimentalTestApi::class)
class SpeakerCalmFocusTest {
    // The tag sits inside the readout's own 14 × 11 dp padding, so its bounds are that much inside the plate.
    private val padX = 14f
    private val padY = 11f
    private val readout = VolumeReadout("Stue", SoundVolume(40, false), 1)

    @Test fun `under the new player's clock the readout stands below it and ends where the clock ends`() = runComposeUiTest {
        setContent { Box(Modifier_fill()) { SpeakerVolumeReadout(readout, underClock = true) } }
        val b = onNodeWithTag("speaker-volume-readout").getBoundsInRoot()
        assertTrue(b.top.value - padY >= (RaviloDimens.tvSafeV + CALM_READOUT_BELOW_CLOCK).value - 0.6f, "top ${b.top}")
        assertEquals(RaviloDimens.screenPadH.value, (onRoot().getBoundsInRoot().right - b.right).value - padX, 0.6f, "the right edge is the clock's: the screen's side margin")
    }

    @Test fun `on the paused page the readout stands below the grown clock, not over it`() = runComposeUiTest {
        setContent {
            Box(Modifier_fill()) {
                PlayerCalmChrome(
                    colors = DaylightColors, itemTitle = "t", episodeLine = "S01E01 · t", logoUrl = null, logoInk = null, seriesName = null,
                    positionMs = 600_000L, durationMs = 3_600_000L, bufferedMs = 0L, scrubbing = false, scrubPos = 0L, scrubPreview = null,
                    isPlaying = false, focus = PlFocus.PLAY, items = calmRowItems(CalmSurface.TV, isEpisode = true, hasNextEp = true), stallActive = false,
                    paused = true, page = true, synopsis = "x", pageNext = null,
                    onControlClick = {}, onControlHover = {}, onSeekStart = {}, onSeekDrag = {}, onSeekEnd = {},
                )
                SpeakerVolumeReadout(readout, underClock = true, onPage = true)
            }
        }
        mainClock.advanceTimeBy(3_000)
        val clock = onNodeWithTag(CALM_CLOCK_TAG).getBoundsInRoot()
        val plate = onNodeWithTag("speaker-volume-readout").getBoundsInRoot()
        assertTrue(plate.top.value - padY >= clock.bottom.value, "the plate's top ${plate.top.value - padY} is over the clock, which ends at ${clock.bottom}")
    }

    @Test fun `the shipped player's readout keeps its place, top right`() = runComposeUiTest {
        setContent { Box(Modifier_fill()) { SpeakerVolumeReadout(readout) } }
        val b = onNodeWithTag("speaker-volume-readout").getBoundsInRoot()
        assertEquals(32f, b.top.value - padY, 0.6f)
        assertEquals(32f, (onRoot().getBoundsInRoot().right - b.right).value - padX, 0.6f)
    }

    // DEB-11481 (restores FR-8) — the round's 520 px plate on a 1920 px stage is 260 dp on the 960 dp TV, about a quarter of the width, not the half it was.
    @Test fun `the readout is the round's size`() = runComposeUiTest {
        setContent { Box(Modifier_fill()) { SpeakerVolumeReadout(readout, underClock = true) } }
        val b = onNodeWithTag("speaker-volume-readout").getBoundsInRoot()
        assertEquals(260f, (b.right - b.left).value + 2 * padX, 0.6f, "the plate is 260 dp wide")
        assertTrue(260f / 960f <= 0.28f)
        assertTrue((b.bottom - b.top).value + 2 * padY <= 40f, "the plate is ${(b.bottom - b.top).value + 2 * padY} dp tall")
    }

    @Test fun `a long room name and Muted fit the same plate`() = runComposeUiTest {
        setContent { Box(Modifier_fill()) { SpeakerVolumeReadout(VolumeReadout("Living room upstairs", SoundVolume(40, true), 1), underClock = true) } }
        val b = onNodeWithTag("speaker-volume-readout").getBoundsInRoot()
        assertEquals(260f, (b.right - b.left).value + 2 * padX, 0.6f, "the plate is still 260 dp wide")
        assertTrue((b.bottom - b.top).value + 2 * padY <= 40f, "one line: the name ellipsises, the word does not wrap")
    }

    @Test fun `a focused Speakers row in the new player is the theme's face with dark ink, and an unfocused one keeps the theme's`() {
        val on = calmRowColors(DaylightColors, focused = true, calm = true)
        assertEquals(CalmFaceInk, on.text)
        assertEquals(DaylightColors.text, calmRowColors(DaylightColors, focused = false, calm = true).text)
        assertEquals(DaylightColors.text, calmRowColors(DaylightColors, focused = true, calm = false).text, "the shipped player's rows are as they were")
    }

    private fun Modifier_fill() = androidx.compose.ui.Modifier.fillMaxSize()
}
