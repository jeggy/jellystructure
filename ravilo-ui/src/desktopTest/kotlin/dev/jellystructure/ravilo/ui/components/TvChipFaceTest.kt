package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.screens.DiscoverSegment
import dev.jellystructure.ravilo.ui.screens.DiscoverSegmentBar
import dev.jellystructure.ravilo.ui.screens.DiscoverSegmentTags
import dev.jellystructure.ravilo.ui.theme.AuroraColors
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.shared.tv.Season
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-11328 (FR-3, FR-1) — the TV's chips, pills, tabs and the bar's Search take the white face. One test per kind that has a selected state: the ✓ or the bar is
 * there when selected, absent when not, and is `faceInk` in focus; plus the bar's Search draws nothing outside its circle.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class TvChipFaceTest {
    private val ink = AuroraColors.faceInk

    /** The darkest pixel of [tag]'s picture — the mark itself where the node is a glyph or a bar, on a face that is white in focus. */
    private fun ComposeUiTest.darkest(tag: String): Color {
        val pm = onNodeWithTag(tag, useUnmergedTree = true).captureToImage().toPixelMap()
        var best = Color.White
        for (y in 0 until pm.height) for (x in 0 until pm.width) {
            val c = pm[x, y]
            if (c.red + c.green + c.blue < best.red + best.green + best.blue) best = c
        }
        return best
    }

    private fun assertInk(actual: Color, message: String) {
        assertTrue(abs(actual.red - ink.red) < 0.08f && abs(actual.green - ink.green) < 0.08f && abs(actual.blue - ink.blue) < 0.08f, "$message: expected faceInk $ink, was $actual")
    }

    private fun ComposeUiTest.tv(content: @Composable () -> Unit) = setContent {
        CompositionLocalProvider(LocalLayoutFamily provides LayoutFamily.TV, LocalReducedMotion provides true) {
            Box(Modifier.fillMaxSize().padding(24.dp)) { content() }
        }
    }

    @Composable
    private fun FilterChip(selected: Boolean, focused: Boolean) {
        val colors = RaviloTheme.colors
        val look = rememberChipLook(focused, selected, RoundedCornerShape(10.dp), colors, if (selected) colors.accent else colors.surfaceVariant)
        Box(Modifier.then(look.surface).padding(horizontal = 16.dp, vertical = 8.dp)) {
            ChipLabel(look, "Drama", colors.textSecondary, androidx.compose.ui.text.font.FontWeight.Normal, 14.sp)
        }
    }

    @Test fun `a selected filter chip has a check before the word, and it is faceInk in focus`() = runComposeUiTest {
        val focused = mutableStateOf(false)
        tv { Row { FilterChip(selected = true, focused = focused.value) } }
        waitForIdle()
        onNodeWithTag(ChipFaceTags.CHECK, useUnmergedTree = true).assertExists()
        assertTrue(darkest(ChipFaceTags.CHECK) != ink, "at rest the check is the label's own ink, not faceInk")
        focused.value = true
        waitForIdle()
        assertInk(darkest(ChipFaceTags.CHECK), "focused filter chip's check")
    }

    @Test fun `a filter chip that is not selected has no check`() = runComposeUiTest {
        tv { FilterChip(selected = false, focused = false) }
        waitForIdle()
        assertEquals(0, onAllNodesWithTag(ChipFaceTags.CHECK, useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test fun `the open season pill has a 3 dp bar, a pill that is not open has none, and the bar is faceInk in focus`() = runComposeUiTest {
        val fr = FocusRequester()
        val seasons = listOf(Season(1, "Season 1", emptyList()), Season(2, "Season 2", emptyList()))
        tv { SeasonPicker(seasons, selectedIndex = 0, onSelect = {}, firstFocusRequester = fr) }
        waitForIdle()
        onNodeWithTag(SeasonPickerTags.bar(1), useUnmergedTree = true).assertExists()
        assertEquals(0, onAllNodesWithTag(SeasonPickerTags.bar(2), useUnmergedTree = true).fetchSemanticsNodes().size)
        assertTrue(darkest(SeasonPickerTags.bar(1)) != ink, "at rest the bar is the pill's own ink")
        runOnIdle { fr.requestFocus() }
        waitForIdle()
        assertInk(darkest(SeasonPickerTags.bar(1)), "focused season pill's bar")
    }

    @Test fun `the open Discover segment has a bar that is faceInk in focus`() = runComposeUiTest {
        val fr = FocusRequester()
        tv {
            DiscoverSegmentBar(
                segments = listOf(DiscoverSegment.COMING_SOON, DiscoverSegment.GENRES), active = DiscoverSegment.GENRES, onSelect = {},
                activeFocusRequester = fr,
            )
        }
        waitForIdle()
        onNodeWithTag(DiscoverSegmentTags.BAR, useUnmergedTree = true).assertExists()
        assertTrue(darkest(DiscoverSegmentTags.BAR) != ink, "at rest the bar is the accent")
        runOnIdle { fr.requestFocus() }
        waitForIdle()
        assertInk(darkest(DiscoverSegmentTags.BAR), "focused segment's bar")
    }

    @Test fun `the open top-bar tab has a bar that is faceInk in focus`() = runComposeUiTest {
        val fr = FocusRequester()
        tv { Box(Modifier.size(900.dp, 120.dp)) { AppBar(navItems = listOf("Home", "Movies", "Series"), activeNav = 1, navFR = fr) } }
        waitForIdle()
        onNodeWithTag(APP_BAR_TAB_BAR_TAG, useUnmergedTree = true).assertExists()
        assertTrue(darkest(APP_BAR_TAB_BAR_TAG) != ink, "at rest the bar is the accent")
        runOnIdle { fr.requestFocus() }
        waitForIdle()
        assertInk(darkest(APP_BAR_TAB_BAR_TAG), "focused tab's bar")
    }

    @Test fun `the bar's Search draws a focusRing disc in focus and nothing outside its circle`() = runComposeUiTest {
        val fr = FocusRequester()
        tv { Box(Modifier.size(900.dp, 120.dp)) { AppBar(navItems = listOf("Home"), activeNav = 0, onSearch = {}, searchFocusRequester = fr) } }
        waitForIdle()
        fun corner(): Color = onNodeWithTag(APP_BAR_SEARCH_TAG, useUnmergedTree = true).captureToImage().toPixelMap().let { it[0, 0] }
        fun centre(): Color = onNodeWithTag(APP_BAR_SEARCH_TAG, useUnmergedTree = true).captureToImage().toPixelMap().let { it[it.width / 2, 2] }
        val restCorner = corner()
        runOnIdle { fr.requestFocus() }
        waitForIdle()
        val now = corner()
        assertTrue(abs(now.red - restCorner.red) < 0.03f && abs(now.green - restCorner.green) < 0.03f && abs(now.blue - restCorner.blue) < 0.03f && abs(now.alpha - restCorner.alpha) < 0.03f,
            "the box's corner is outside the circle: focus draws nothing there (no ring, no outset): rest $restCorner, focused $now")
        val top = centre()
        val ring = AuroraColors.focusRing
        assertTrue(abs(top.red - ring.red) < 0.05f && abs(top.green - ring.green) < 0.05f && abs(top.blue - ring.blue) < 0.05f, "the disc is the theme's focusRing in focus, was $top")
    }

    @Test fun `a focused filter chip is a focusRing face grown 1_05 and draws nothing outside it`() = runComposeUiTest {
        val focused = mutableStateOf(true)
        tv {
            Box(Modifier.fillMaxSize().background(Color.Black).padding(24.dp)) {
                Box(Modifier.testTag("chip")) { FilterChip(selected = false, focused = focused.value) }
            }
        }
        waitForIdle()
        val node = onNodeWithTag("chip", useUnmergedTree = true).fetchSemanticsNode()
        val img = onRoot().captureToImage().toPixelMap()
        val y = (node.positionInRoot.y + node.size.height / 2).toInt()
        // The focusRing run along the chip's middle line (FR-13): the face, grown from its centre.
        val ring = AuroraColors.focusRing
        var first = -1; var last = -1
        for (x in 0 until img.width) {
            val c = img[x, y]
            // The word is dark on the face, so the run is the face's extent: first and last pixels of the face colour.
            if (abs(c.red - ring.red) < 0.05f && abs(c.green - ring.green) < 0.05f && abs(c.blue - ring.blue) < 0.05f) { if (first < 0) first = x; last = x }
        }
        val drawn = (last - first + 1).toFloat()
        assertEquals(1.05f, drawn / node.size.width, 0.03f, "the face is drawn 1.05 wide (layout ${node.size.width} px, drawn $drawn px)")
        // Nothing but the face and black: no ring or glow pixel anywhere in the row outside the face.
        for (x in 0 until img.width) if (x < first - 1 || x > last + 1) {
            val c = img[x, y]
            assertTrue(c.red < 0.02f && c.green < 0.02f && c.blue < 0.02f, "x=$x outside the face is the black page, was $c")
        }
    }
}
