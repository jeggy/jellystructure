package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import dev.jellystructure.ravilo.ui.focus.arrowKeysMoveFocus
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.shared.tv.BrowseCard
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-10024 (R187 FR-RV-BROWSE1-4a) — the chip that has focus rests wholly between the strip's gutters. It used to be that the chip's label was semi-bold
 * while it had focus, so the chip was a few px wider a frame after focus asked for its place: Left from Sort onto the last chip, which already rested on the
 * right gutter, left it that far inside the gutter (3.5 dp on `lab-tv`).
 *
 * DEB-11328 (FR-3) — amended: on the TV a focused chip is the white face grown **1.05**, drawn only, and its label keeps its weight. So the chip's layout width
 * is the same with and without focus (the strip never chases the growth), the chip grows away from the gutter it rests on (`originX` 0 for the first), and
 * the walk stays between the gutters by its layout bounds. `BrowseFocusTest` could not see it, because Robolectric measures both weights alike;
 * this runs on Skia with the app's own font, on the lab TV's 2 px per dp, in a window the bar has to scroll in.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class FacetStripFocusedChipGrowsTest {
    private val density = 2f
    private val gutterPx = 48f * density   // raviloHPad on the TV layout
    private val lastChip = "Cast or crew"

    private val cards = (1..6).map { i ->
        BrowseCard(
            card = MediaCard(id = "m$i", kind = MediaKind.MOVIE, title = "Stand-in $i", year = 2000 + i, genre = null,
                rating = null, posterUrl = null, backdropUrl = null),
            genres = listOf("Drama"), channels = listOf("ch1"), quality = "HD", people = listOf(i),
        )
    }

    private lateinit var store: SeededBrowseStore

    private fun bar(block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(size = Size(720f * density, 200f * density), density = Density(density)) {
        store = SeededBrowseStore(TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:1", { "token" }, platform = "tv"),
            seedQuery = null, seedMediaKind = "MOVIE", continueWatching = false)
        val chips = BrowseFacetKey.entries.associateWith { FocusRequester() }
        val sort = FocusRequester()
        val reset = FocusRequester()
        setContent {
            CompositionLocalProvider(LocalLayoutFamily provides LayoutFamily.TV, LocalHandset provides false) {
                Box(Modifier.fillMaxSize().arrowKeysMoveFocus(true)) {
                    FacetBar(store, cards, showTypeFacet = false, facetChipFRs = chips, sortChipFR = sort, resetChipFR = reset, onBarUp = {}, onBarDown = {})
                }
            }
        }
        waitForIdle()
        runOnIdle { chips.getValue(BrowseFacetKey.GENRE).requestFocus() }
        waitForIdle()
        block()
    }

    private fun SkikoComposeUiTest.press(key: Key) { onRoot().performKeyInput { pressKey(key) }; waitForIdle() }
    private fun SkikoComposeUiTest.onSort() = onAllNodes(isFocused() and hasTestTag(SEEDED_SORT_CHIP_TAG), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.sortLeft() = onNodeWithTag(SEEDED_SORT_CHIP_TAG, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.x
    private fun SkikoComposeUiTest.rightGutter() = sortLeft() - gutterPx
    /** A chip's left and right in the root, unclipped (`boundsInRoot` is cut at the strip's edge). */
    private fun SkikoComposeUiTest.focusedSpan(): ClosedFloatingPointRange<Float> =
        onNode(isFocused(), useUnmergedTree = true).fetchSemanticsNode().let { it.positionInRoot.x..(it.positionInRoot.x + it.size.width) }
    private fun SkikoComposeUiTest.chipWidth(label: String) = onNode(hasText(label)).fetchSemanticsNode().size.width
    private fun SkikoComposeUiTest.focusedIs(label: String) = onAllNodes(isFocused() and hasText(label)).fetchSemanticsNodes().isNotEmpty()

    private fun SkikoComposeUiTest.betweenTheGutters(after: String) {
        val chip = focusedSpan()
        assertTrue(chip.start >= gutterPx - 1f, "$after: the focused chip starts at or after the left gutter ($gutterPx), was ${chip.start}")
        assertTrue(chip.endInclusive <= rightGutter() + 1f, "$after: the focused chip ends raviloHPad before Sort (${rightGutter()}), was ${chip.endInclusive}")
    }

    private fun SkikoComposeUiTest.rightToSort() {
        var presses = 0
        while (!onSort()) {
            check(presses++ < 12) { "Right never reached Sort" }
            press(Key.DirectionRight)
            if (!onSort()) betweenTheGutters("Right, press $presses")
        }
    }

    @Test fun `Left from Sort rests the last chip raviloHPad before Sort, and focus does not change its layout width`() = bar {
        rightToSort()
        assertTrue(store.facetBarState.canScrollBackward, "the bar is wider than the strip, so the walk scrolled it")
        val narrow = chipWidth(lastChip)   // Sort has focus: the last chip at its resting width
        press(Key.DirectionLeft)
        assertTrue(focusedIs(lastChip), "Left from Sort is the last chip")
        assertEquals(narrow, chipWidth(lastChip), "DEB-11328: the label keeps its weight, so the chip is as wide with focus as without: the 1.05 growth is drawn, never laid out")
        // Its drawn face is grown 1.05 about its centre, so the layout edge rests at most half that growth inside the gutter and the drawn one is on the gutter.
        val halfGrowth = (focusedSpan().endInclusive - focusedSpan().start) * 0.025f
        val inset = rightGutter() - focusedSpan().endInclusive
        assertTrue(inset >= -1f && inset <= halfGrowth + 1f, "the last chip's right edge is raviloHPad before Sort, within its half-growth of $halfGrowth px (was $inset px inside)")
    }

    @Test fun `Right to Sort and Left back to the first chip keep every focused chip between the gutters`() = bar {
        rightToSort()
        var presses = 0
        do {
            check(presses++ < 12) { "Left never reached Genre" }
            press(Key.DirectionLeft)
            betweenTheGutters("Left, press $presses")
        } while (!focusedIs("Genre"))
        assertTrue(abs(focusedSpan().start - gutterPx) <= 1f, "Genre rests on the left gutter, was ${focusedSpan().start}")
    }
}
