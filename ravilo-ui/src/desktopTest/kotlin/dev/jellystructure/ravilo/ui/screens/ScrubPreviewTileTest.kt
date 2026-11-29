package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.seams.ScrubPreviewFrame
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.shared.tv.ScrubPreviewTile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-5849 (FR-6) — the picture above the bar: nothing without a descriptor, the spinner while the sheet is on its way, the
 * picture once it lands, kept inside the bar at both ends, and a tile shorter than 16:9 letterboxed rather than stretched.
 */
@OptIn(ExperimentalTestApi::class)
class ScrubPreviewTileTest {
    private val bar = 800.dp

    /** A sheet of one white 100 x 100 tile — a 1:1 picture, narrower than the tile's 16:9. */
    private fun whiteSheet(): ImageBitmap =
        org.jetbrains.skia.Bitmap().apply { allocN32Pixels(100, 100); erase(0xFFFFFFFF.toInt()) }.asComposeImageBitmap()

    private val square = ScrubPreviewTile(sheet = 0, x = 0, y = 0, width = 100, height = 100)

    @Composable private fun Bar(frame: ScrubPreviewFrame<ImageBitmap>, fraction: Float) {
        // The tile is drawn above the bar, outside its box, so the root is taller than the bar: the bar sits low in it.
        Box(Modifier.size(bar, 400.dp)) {
            Box(Modifier.offset(y = 300.dp).width(bar).height(20.dp)) {
                ScrubPreviewTileOverlay(RaviloTheme.colors, frame, fraction, "1:02:03")
            }
        }
    }

    @Test fun `no descriptor means no tile node at all`() = runComposeUiTest {
        setContent { RaviloTheme { Bar(ScrubPreviewFrame.None, 0.5f) } }
        waitForIdle()
        assertEquals(0, onAllNodesWithTagCount(SCRUB_TILE_TAG))
    }

    @Test fun `a sheet still on its way shows the spinner and the time and no picture`() = runComposeUiTest {
        setContent { RaviloTheme { Bar(ScrubPreviewFrame.Loading, 0.5f) } }
        waitForIdle()
        onNodeWithTag(SCRUB_TILE_TAG).assertExists()
        onNodeWithTag(SCRUB_TILE_SPINNER_TAG).assertExists()
        assertEquals(0, onAllNodesWithTagCount(SCRUB_TILE_PICTURE_TAG))
        onNodeWithText("1:02:03").assertExists()
    }

    @Test fun `once the sheet lands the picture replaces the spinner`() = runComposeUiTest {
        var frame by mutableStateOf<ScrubPreviewFrame<ImageBitmap>>(ScrubPreviewFrame.Loading)
        setContent { RaviloTheme { Bar(frame, 0.5f) } }
        waitForIdle()
        onNodeWithTag(SCRUB_TILE_SPINNER_TAG).assertExists()
        frame = ScrubPreviewFrame.Ready(whiteSheet(), square)
        waitForIdle()
        onNodeWithTag(SCRUB_TILE_PICTURE_TAG).assertExists()
        assertEquals(0, onAllNodesWithTagCount(SCRUB_TILE_SPINNER_TAG))
    }

    @Test fun `the tile never leaves the bar at either end`() = runComposeUiTest {
        var fraction by mutableStateOf(0f)
        setContent { RaviloTheme { Bar(ScrubPreviewFrame.Loading, fraction) } }
        waitForIdle()
        val density = 1f   // the test window's density: dp == px
        for ((f, wantLeft) in listOf(0f to 0f, 1f to bar.value - 296f, 0.5f to bar.value / 2 - 148f)) {
            fraction = f
            waitForIdle()
            val b = onNodeWithTag(SCRUB_TILE_TAG).fetchSemanticsNode().boundsInRoot
            assertEquals(wantLeft * density, b.left, 1.5f, "fraction $f: left edge")
            assertEquals(296f, b.width, 1.5f)
            assertEquals(166f, b.height, 1.5f)
            assertTrue(b.left >= -0.5f && b.right <= bar.value + 0.5f, "fraction $f stays inside the bar: $b")
        }
    }

    @Test fun `a tile shorter than 16 by 9 is letterboxed and not stretched`() = runComposeUiTest {
        setContent { RaviloTheme { Bar(ScrubPreviewFrame.Ready(whiteSheet(), square), 0.5f) } }
        waitForIdle()
        val b = onNodeWithTag(SCRUB_TILE_PICTURE_TAG).fetchSemanticsNode().boundsInRoot
        val px = onRoot().captureToImage().toPixelMap()
        val y = (b.top + b.height / 2).toInt()
        // The picture box is 162 high and the tile 1:1, so it is drawn 162 wide in the middle; either side is the tile's own background.
        assertTrue(px[(b.left + b.width / 2).toInt(), y].red > 0.9f, "the picture is in the middle")
        assertTrue(px[(b.left + 10).toInt(), y].red < 0.1f, "left of it is letterbox, not stretched picture")
        assertTrue(px[(b.right - 10).toInt(), y].red < 0.1f, "right of it is letterbox too")
    }

    @Test fun `a seek row with no descriptor draws no tile while scrubbing`() = runComposeUiTest {
        setContent {
            RaviloTheme {
                Box(Modifier.offset(y = 300.dp).width(bar)) {
                    SeekRow(RaviloTheme.colors, positionMs = 60_000, durationMs = 3_600_000, bufferedMs = 120_000, scrubbing = true, scrubPos = 600_000, barFocused = true)
                }
            }
        }
        waitForIdle()
        assertEquals(0, onAllNodesWithTagCount(SCRUB_TILE_TAG))
    }

    @Test fun `a seek row with a descriptor draws the tile only while scrubbing`() = runComposeUiTest {
        var scrubbing by mutableStateOf(false)
        setContent {
            RaviloTheme {
                Box(Modifier.offset(y = 300.dp).width(bar)) {
                    SeekRow(RaviloTheme.colors, positionMs = 60_000, durationMs = 3_600_000, bufferedMs = 120_000, scrubbing = scrubbing, scrubPos = 600_000, barFocused = true,
                        scrubPreview = { ScrubPreviewFrame.Loading })
                }
            }
        }
        waitForIdle()
        assertEquals(0, onAllNodesWithTagCount(SCRUB_TILE_TAG))
        scrubbing = true
        waitForIdle()
        onNodeWithTag(SCRUB_TILE_TAG).assertExists()
    }

    private fun androidx.compose.ui.test.ComposeUiTest.onAllNodesWithTagCount(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun androidx.compose.ui.test.ComposeUiTest.onNodeWithText(text: String) = onNode(androidx.compose.ui.test.hasText(text))
    private fun androidx.compose.ui.test.ComposeUiTest.onAllNodesWithTag(tag: String) = onAllNodes(androidx.compose.ui.test.hasTestTag(tag))
}
