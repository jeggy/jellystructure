package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.LocalPortrait
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.shared.tv.ScrubPreviewFrame
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-8862 (DEB-8849 FR-4) — the phone's seek bar while dragging: a 160 x 90 tile above the thumb, inside the bar at both ends, the
 * dark bubble under it (alone when there is no picture), and the rail and the transport out of the way until the finger lifts.
 */
@OptIn(ExperimentalTestApi::class)
class HandsetSeekPreviewTest {
    private val duration = 3_600_000L

    private fun androidx.compose.ui.test.ComposeUiTest.chrome(
        scrubbing: Boolean, scrubPos: Long = duration / 2, portrait: Boolean = true, reduced: Boolean = false,
        preview: ((Long) -> ScrubPreviewFrame<androidx.compose.ui.graphics.ImageBitmap>)? = { ScrubPreviewFrame.Loading },
    ) = setContent {
        CompositionLocalProvider(LocalPortrait provides portrait, LocalReducedMotion provides reduced) {
            RaviloTheme {
                Box(Modifier.size(900.dp, 500.dp)) {
                    HandsetPlayerChrome(
                        colors = DaylightColors, itemTitle = "Stand-in Title", itemKicker = null,
                        positionMs = 100_000L, durationMs = duration, bufferedMs = 0L, scrubbing = scrubbing, scrubPos = scrubPos,
                        isPlaying = true, railItems = handsetRailFor(hasNextEp = true, hasSeason = true), stallActive = false, seekMomentActive = false,
                        showRotate = false, landscapeForced = false,
                        onBack = {}, onRotate = {}, onSkipBack = {}, onPlayPause = {}, onSkipFwd = {}, onRail = {},
                        onSeekStart = {}, onSeekDrag = {}, onSeekEnd = {},
                        scrubPreview = preview,
                    )
                }
            }
        }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.count(tag: String) = onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().size

    @Test fun `a drag with a descriptor draws the 160 by 90 tile inside the bar at 0, 50 and 100 percent`() = runComposeUiTest {
        var pos by mutableStateOf(0L)
        setContent {
            CompositionLocalProvider(LocalPortrait provides true) {
                RaviloTheme {
                    Box(Modifier.size(900.dp, 500.dp)) {
                        HandsetPlayerChrome(
                            colors = DaylightColors, itemTitle = "Stand-in Title", itemKicker = null,
                            positionMs = 100_000L, durationMs = duration, bufferedMs = 0L, scrubbing = true, scrubPos = pos,
                            isPlaying = true, railItems = emptyList(), stallActive = false, seekMomentActive = false,
                            showRotate = false, landscapeForced = false,
                            onBack = {}, onRotate = {}, onSkipBack = {}, onPlayPause = {}, onSkipFwd = {}, onRail = {},
                            onSeekStart = {}, onSeekDrag = {}, onSeekEnd = {},
                            scrubPreview = { ScrubPreviewFrame.Loading },
                        )
                    }
                }
            }
        }
        val rootW = 900f
        for (p in listOf(0L, duration / 2, duration)) {
            pos = p
            waitForIdle()
            val tile = onNodeWithTag(SCRUB_TILE_TAG).fetchSemanticsNode().boundsInRoot
            val bubble = onNodeWithTag(HANDSET_BUBBLE_TAG).fetchSemanticsNode().boundsInRoot
            assertEquals(160f, tile.width, 1.5f, "$p: tile width"); assertEquals(90f, tile.height, 1.5f, "$p: tile height")
            // The bar is the chrome's 16 dp inset on each side.
            assertTrue(tile.left >= 16f - 0.5f && tile.right <= rootW - 16f + 0.5f, "$p: the tile stays inside the bar: $tile")
            assertTrue(tile.bottom <= bubble.top, "$p: the tile is above the bubble")
            assertEquals(tile.center.x, bubble.center.x, 1.5f, "$p: the bubble is centred under the tile")
        }
    }

    @Test fun `no descriptor draws the bubble with no tile node`() = runComposeUiTest {
        chrome(scrubbing = true, preview = null)
        assertEquals(0, count(SCRUB_TILE_TAG))
        assertEquals(1, count(HANDSET_BUBBLE_TAG))
    }

    @Test fun `a failed fetch draws the bubble alone, never an empty frame`() = runComposeUiTest {
        chrome(scrubbing = true, preview = { ScrubPreviewFrame.None })
        assertEquals(0, count(SCRUB_TILE_TAG))
        assertEquals(1, count(HANDSET_BUBBLE_TAG))
    }

    @Test fun `a double-tap chain is not a drag, so it draws no tile and no bubble`() = runComposeUiTest {
        chrome(scrubbing = false)
        assertEquals(0, count(SCRUB_TILE_TAG))
        assertEquals(0, count(HANDSET_BUBBLE_TAG))
    }

    private fun androidx.compose.ui.test.ComposeUiTest.alpha(tag: String): Float =
        onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(HandsetStepAsideAlpha)!!

    @Test fun `while dragging the rail and the transport are gone, in portrait and in landscape`() = runComposeUiTest {
        for (portrait in listOf(true, false)) {
            var scrubbing by mutableStateOf(false)
            setContent {
                CompositionLocalProvider(LocalPortrait provides portrait, LocalReducedMotion provides true) {
                    RaviloTheme {
                        Box(Modifier.size(900.dp, 500.dp)) {
                            HandsetPlayerChrome(
                                colors = DaylightColors, itemTitle = "Stand-in Title", itemKicker = null,
                                positionMs = 100_000L, durationMs = duration, bufferedMs = 0L, scrubbing = scrubbing, scrubPos = 5L,
                                isPlaying = true, railItems = handsetRailFor(hasNextEp = true, hasSeason = true), stallActive = false, seekMomentActive = false,
                                showRotate = false, landscapeForced = false,
                                onBack = {}, onRotate = {}, onSkipBack = {}, onPlayPause = {}, onSkipFwd = {}, onRail = {},
                                onSeekStart = {}, onSeekDrag = {}, onSeekEnd = {},
                            )
                        }
                    }
                }
            }
            waitForIdle()
            assertEquals(1f, alpha(HANDSET_TRANSPORT_TAG)); assertEquals(1f, alpha(HANDSET_RAIL_TAG))
            scrubbing = true
            waitForIdle()
            assertEquals(0f, alpha(HANDSET_TRANSPORT_TAG), "portrait=$portrait transport"); assertEquals(0f, alpha(HANDSET_RAIL_TAG), "portrait=$portrait rail")
            scrubbing = false
            waitForIdle()
            assertEquals(1f, alpha(HANDSET_TRANSPORT_TAG)); assertEquals(1f, alpha(HANDSET_RAIL_TAG))
        }
    }
}
