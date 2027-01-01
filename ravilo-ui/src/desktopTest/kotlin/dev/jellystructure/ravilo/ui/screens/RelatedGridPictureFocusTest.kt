package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.background
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.focus.GROW_PICTURE
import dev.jellystructure.ravilo.ui.focus.PICTURE_EDGE_WIDTH
import dev.jellystructure.ravilo.ui.theme.AuroraColors
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalRaviloColors
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.shared.tv.MediaCard
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * DEB-11809 (DEB-11329 FR-7, restored) — a poster in *More Like This* on the TV is a picture: in focus the grid's cell paints no white face under it and the
 * picture draws the `focusRing` line, and the title sits far enough under the poster's resting foot that the grown poster never covers it.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class RelatedGridPictureFocusTest {
    private val colors = AuroraColors
    private val cards = (1..3).map {
        MediaCard(id = "m$it", title = "Related title $it", year = null, genre = null, rating = null, posterUrl = null, backdropUrl = null)
    }

    private fun near(a: Color, b: Color, tol: Float = 0.03f) = abs(a.red - b.red) < tol && abs(a.green - b.green) < tol && abs(a.blue - b.blue) < tol

    private fun androidx.compose.ui.test.ComposeUiTest.grid(family: LayoutFamily, requesters: Map<String, FocusRequester>) = setContent {
        CompositionLocalProvider(LocalRaviloColors provides colors, LocalLayoutFamily provides family, LocalReducedMotion provides true) {
            androidx.compose.foundation.layout.Box(Modifier.testTag("stage").background(colors.background)) {
                RelatedGrid(related = cards, requesters = requesters, onUp = {}, window = null, onFocused = {}, onSelect = {})
            }
        }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.focusMiddle(family: LayoutFamily) {
        val requesters = cards.associate { it.id to FocusRequester() }
        grid(family, requesters)
        runOnIdle { requesters.getValue("m2").requestFocus() }
        mainClock.advanceTimeBy(RaviloMotion.CALM_FOCUS_MS + 50L)
        waitForIdle()
    }

    private fun androidx.compose.ui.test.ComposeUiTest.cellPaddingInFocus(family: LayoutFamily): Color {
        focusMiddle(family)
        val cell = onNodeWithTag(TitleTabsTags.related("m2")).fetchSemanticsNode().boundsInRoot
        val stage = onNodeWithTag("stage").captureToImage().toPixelMap()
        val root = onNodeWithTag("stage").fetchSemanticsNode().boundsInRoot
        val d = stage.width / root.width
        // Beside the title, under the grown poster's foot: the cell's padding there is the face's colour or the page's.
        return stage[((cell.left + 1f) * d).toInt(), ((cell.bottom - 14f * density.density) * d).toInt()]
    }

    @Test fun `on the TV a focused related poster has no white face under it`() = runComposeUiTest {
        val c = cellPaddingInFocus(LayoutFamily.TV)
        assertTrue(!near(c, colors.text), "the cell paints no white face on the TV, was $c")
        assertTrue(near(c, colors.background), "the cell's padding stays the page's colour, was $c")
    }

    @Test fun `on the TV a focused related poster draws the focusRing line`() = runComposeUiTest {
        focusMiddle(LayoutFamily.TV)
        val cell = onNodeWithTag(TitleTabsTags.related("m2")).fetchSemanticsNode().boundsInRoot
        val stage = onNodeWithTag("stage").captureToImage().toPixelMap()
        val root = onNodeWithTag("stage").fetchSemanticsNode().boundsInRoot
        val d = stage.width / root.width
        val y = ((cell.top + cell.height * 0.4f) * d).toInt()
        val hit = (((cell.left - 20f) * d).toInt()..((cell.right + 20f) * d).toInt()).any { x -> near(stage[x, y], colors.focusRing, 0.05f) }
        assertTrue(hit, "the focused poster draws one line in the focusRing colour")
    }

    @Test fun `on a computer a focused related poster keeps the grid's white face`() = runComposeUiTest {
        val c = cellPaddingInFocus(LayoutFamily.DESKTOP)
        assertTrue(near(c, colors.text), "the desktop grid still draws its white face, was $c")
    }

    @Test fun `on the TV the title sits at least the growth plus the line under the poster's resting foot`() = runComposeUiTest {
        val requesters = cards.associate { it.id to FocusRequester() }
        grid(LayoutFamily.TV, requesters)
        waitForIdle()
        val cell = onNodeWithTag(TitleTabsTags.related("m2")).fetchSemanticsNode().boundsInRoot
        // The label is the lowest node carrying the title (a poster with no artwork prints it inside the picture too).
        val title = onAllNodesWithText("Related title 2", useUnmergedTree = true).fetchSemanticsNodes().maxOf { it.boundsInRoot.top }
        val d = density.density
        val pad = 5f * d
        val posterFoot = cell.top + pad + (cell.width - pad * 2) * 1.5f
        val gap = title - posterFoot
        val need = (cell.width - pad * 2) * 1.5f * (GROW_PICTURE - 1f) / 2f + PICTURE_EDGE_WIDTH.value * d
        assertTrue(gap + 0.5f >= need, "gap $gap px must be at least the growth plus the line, $need px")
    }

    /** DEB-12049 — the row's cards, focused one at a time: a first-column poster grows right and an edge-column one is not cut by its cell. */
    private fun androidx.compose.ui.test.ComposeUiTest.focusOf(count: Int, id: String): Triple<androidx.compose.ui.geometry.Rect, androidx.compose.ui.graphics.PixelMap, Float> {
        val many = (1..count).map { MediaCard(id = "r$it", title = "Related title $it", year = null, genre = null, rating = null, posterUrl = null, backdropUrl = null) }
        val requesters = many.associate { it.id to FocusRequester() }
        setContent {
            CompositionLocalProvider(LocalRaviloColors provides colors, LocalLayoutFamily provides LayoutFamily.TV, LocalReducedMotion provides true) {
                androidx.compose.foundation.layout.Box(Modifier.testTag("stage").background(colors.background)) {
                    RelatedGrid(related = many, requesters = requesters, onUp = {}, window = null, onFocused = {}, onSelect = {})
                }
            }
        }
        runOnIdle { requesters.getValue(id).requestFocus() }
        mainClock.advanceTimeBy(RaviloMotion.CALM_FOCUS_MS + 50L)
        waitForIdle()
        val cell = onNodeWithTag(TitleTabsTags.related(id)).fetchSemanticsNode().boundsInRoot
        val stage = onNodeWithTag("stage").captureToImage().toPixelMap()
        val root = onNodeWithTag("stage").fetchSemanticsNode().boundsInRoot
        return Triple(cell, stage, stage.width / root.width)
    }

    @Test fun `on the TV a first-column poster draws its line on the side that grows toward the middle`() = runComposeUiTest {
        val (cell, stage, d) = focusOf(12, "r1")
        val pad = 5f * density.density; val w = cell.width - pad * 2; val h = w * 1.5f
        val midY = cell.top + pad + h / 2f
        val grownRight = cell.left + pad + w * GROW_PICTURE
        assertTrue(near(stage[((grownRight - 1.5f * density.density) * d).toInt(), (midY * d).toInt()], colors.focusRing, 0.05f), "the line sits on the grown right edge, past the cell")
        val grownTop = cell.top + pad + h / 2f - h * GROW_PICTURE / 2f
        assertTrue(near(stage[((cell.left + pad + w / 2f) * d).toInt(), ((grownTop + 1.5f * density.density) * d).toInt()], colors.focusRing, 0.05f), "the line sits on the grown top edge, above the cell")
    }

    @Test fun `on the TV a last-column poster draws its line on the side that grows toward the middle`() = runComposeUiTest {
        val (cell, stage, d) = focusOf(12, "r6")
        val pad = 5f * density.density; val w = cell.width - pad * 2; val h = w * 1.5f
        val midY = cell.top + pad + h / 2f
        val grownLeft = cell.right - pad - w * GROW_PICTURE
        assertTrue(near(stage[((grownLeft + 1.5f * density.density) * d).toInt(), (midY * d).toInt()], colors.focusRing, 0.05f), "the line sits on the grown left edge, past the cell")
    }

    @Test fun `the gap is the poster's growth about its centre plus the line`() {
        assertTrue(posterTitleGap(193.5.dp) >= 193.5.dp * 0.05f + PICTURE_EDGE_WIDTH)
        assertTrue(posterTitleGap(0.dp) >= 8.dp, "never tighter than a row's 8 dp")
    }
}
