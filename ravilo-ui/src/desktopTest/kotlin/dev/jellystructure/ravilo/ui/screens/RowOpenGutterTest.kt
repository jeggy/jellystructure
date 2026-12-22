package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.LocalTileScale
import dev.jellystructure.ravilo.ui.components.FocusDetailPanel
import dev.jellystructure.ravilo.ui.components.StaticContentRow
import dev.jellystructure.ravilo.ui.components.Tile
import dev.jellystructure.ravilo.ui.components.TileVariant
import dev.jellystructure.ravilo.ui.components.focusDetailOpenTileWidthFor
import dev.jellystructure.ravilo.ui.components.focusDetailPanelWidthFor
import dev.jellystructure.ravilo.ui.focus.FocusDetailController
import dev.jellystructure.ravilo.ui.focus.FocusDetailUi
import dev.jellystructure.ravilo.ui.focus.arrowKeysMoveFocus
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.shared.tv.FocusDetailFacts
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import kotlinx.coroutines.delay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-9979 (seven-small-tv-papercuts FR-11; R250 FR-R250-4, FR-R250-5) — on a row that opens the detail panel beside
 * the focused tile, every step rests the open tile on the start gutter, 48 dp from the screen's edge, with its panel's
 * end on the end gutter. `RowEndGutterTest` is the same rule on a row with no panel.
 *
 * The lab TV rested a tile at 65 px (32.5 dp) on about one Right step in five. Two things did it, and the walk below
 * meets both, because which one a step meets is only a matter of how long the dwell is against the 220 ms tween:
 *  - a dwell that fires while the row is still moving (170 ms, the default; 0 and 100) measured the scroll once, from a
 *    layout the row then gave up — the tile rested 125 px left of the gutter at 170 ms, off the screen at 0;
 *  - a dwell that fires just after (230–270 ms) rested the row a pixel right of the content start on some steps, and
 *    the closing panel's item, taken out 280 ms later, moved the tile left by the item gap less that pixel — the 65.
 *
 * The real row, tile, panel and controller, at the lab TV's size: 1920×1080 at density 2 and both tile scales. The TV
 * mode itself cannot run on a desktop (`isTvPlatform` is false here), so [OpenRow] holds the panel's two slots the way
 * `ContentRowItem` in HomeScreen.kt does: the open one, and the closing one a hop moves the old panel to for 280 ms.
 */
@OptIn(ExperimentalTestApi::class)
class RowOpenGutterTest {
    private val cards = (0 until 23).map {
        MediaCard(id = "c$it", kind = MediaKind.MOVIE, title = "Tile $it", year = 2001, genre = null, rating = null,
            posterUrl = null, backdropUrl = null, focusDetail = FocusDetailFacts(year = 2001))
    }
    private val first = FocusRequester()

    @Composable
    private fun OpenRow(dwellMs: Int, declareTileWidth: Boolean = true) {
        val scope = rememberCoroutineScope()
        val controller = remember { FocusDetailController(scope) }
        val fdState = controller.current.collectAsState()
        val panelWidth = focusDetailPanelWidthFor(TileVariant.POSTER)
        var panelKey by remember { mutableStateOf<String?>(null) }
        var panelVisible by remember { mutableStateOf(false) }
        var panelUi by remember { mutableStateOf<FocusDetailUi?>(null) }
        var closingKey by remember { mutableStateOf<String?>(null) }
        var closingUi by remember { mutableStateOf<FocusDetailUi?>(null) }
        val fd by fdState
        val rowHasOpen = fd?.rowId == "row" && fd?.mode == "rowOpen"
        LaunchedEffect(rowHasOpen, fd?.itemKey) {
            val targetKey = if (rowHasOpen) fd?.itemKey else null
            if (targetKey == panelKey) return@LaunchedEffect
            if (targetKey != null && panelKey != null) {
                closingKey = panelKey; closingUi = panelUi; panelKey = targetKey; panelUi = fd; panelVisible = true
            } else if (targetKey != null) {
                panelKey = targetKey; panelUi = fd; panelVisible = true
            } else {
                panelVisible = false
                delay(RaviloMotion.ROW_OPEN_TWEEN_MS.toLong() + 60L)
                if (!rowHasOpen) panelKey = null
            }
        }
        LaunchedEffect(closingKey) {
            val key = closingKey ?: return@LaunchedEffect
            delay(RaviloMotion.ROW_OPEN_TWEEN_MS.toLong() + 60L)
            if (closingKey == key) { closingKey = null; closingUi = null }
        }
        StaticContentRow(
            title = "Row", items = cards, itemKey = { it.id }, bringRowHeaderIntoView = false,
            openPanelWidth = panelWidth, openAfterKey = panelKey,
            openTileWidth = if (declareTileWidth) focusDetailOpenTileWidthFor(TileVariant.POSTER) else 0.dp,
            openPanel = if (panelKey != null) ({ maxWidth -> panelUi?.let { FocusDetailPanel(ui = it, visible = panelVisible, width = minOf(panelWidth, maxWidth)) } }) else null,
            closingAfterKey = closingKey,
            closingPanel = if (closingKey != null) ({ closingUi?.let { FocusDetailPanel(ui = it, visible = false, width = panelWidth) } }) else null,
        ) { i, card, _ ->
            val open by remember(card.id) { derivedStateOf { fdState.value.let { it != null && it.mode == "rowOpen" && it.itemKey == card.id } } }
            Tile(title = card.title, posterUrl = null, variant = TileVariant.POSTER, open = open,
                focusRequester = if (i == 0) first else null,
                onFocused = { controller.onFocus("row", card.id, card, "rowOpen", dwellMs) },
                modifier = Modifier.testTag(card.id))
        }
    }

    private val startGutter = 96f                 // 48 dp at density 2
    private val endGutter = 1920f - 96f

    /** Where the tile really is — `boundsInRoot` is clipped to the row. */
    private fun SkikoComposeUiTest.left(tag: String): Float =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().layoutInfo.coordinates.positionInRoot().x
    private fun SkikoComposeUiTest.width(tag: String): Int =
        onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().layoutInfo.width
    private fun SkikoComposeUiTest.leftOrNull(tag: String): Float? =
        onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.layoutInfo?.coordinates?.positionInRoot()?.x

    /** [keys] one at a time on [dwellMs], each given [restMs] of 16 ms frames; after each, where the focused tile rests. */
    private fun walk(dwellMs: Int, tileScale: Float, keys: List<Key>, restMs: Long = dwellMs + 448L, declareTileWidth: Boolean = true, check: SkikoComposeUiTest.(step: Int, at: Int) -> Unit) {
        runSkikoComposeUiTest(size = Size(1920f, 1080f), density = Density(2f)) {
            mainClock.autoAdvance = false
            setContent {
                CompositionLocalProvider(LocalLayoutFamily provides LayoutFamily.TV, LocalTileScale provides tileScale) {
                    Box(Modifier.fillMaxSize().arrowKeysMoveFocus(true)) { OpenRow(dwellMs, declareTileWidth) }
                }
            }
            fun rest(ms: Long) { var t = 0L; while (t < ms) { waitForIdle(); mainClock.advanceTimeBy(16); t += 16 }; waitForIdle() }
            rest(200)
            runOnIdle { first.requestFocus() }
            rest(restMs)
            var at = 0
            check(0, at)
            keys.forEachIndexed { i, key ->
                onRoot().performKeyInput { keyDown(key); keyUp(key) }
                rest(restMs)
                at += if (key == Key.DirectionRight) 1 else -1
                check(i + 1, at)
            }
        }
    }

    /** The open tile is on the start gutter, grown, and its panel ends on the end gutter: the next tile starts one item gap past it. */
    private fun SkikoComposeUiTest.assertInPlace(what: String, at: Int, baseWidthPx: Int) {
        assertEquals(startGutter, left("c$at"), "$what: the open tile rests 48 dp from the screen's left edge")
        assertTrue(width("c$at") > baseWidthPx, "$what: the tile is open")
        val next = leftOrNull("c${at + 1}") ?: return
        val panelEnd = next - 32f
        assertTrue(panelEnd <= endGutter + 1f && panelEnd >= endGutter - 2f, "$what: the panel ends on the end gutter (it ends at $panelEnd px, the gutter is at $endGutter)")
    }

    private fun rightWalkRestsOnTheGutter(dwellMs: Int, tileScale: Float, steps: Int, declareTileWidth: Boolean = true) {
        var base = 0
        walk(dwellMs, tileScale, List(steps) { Key.DirectionRight }, declareTileWidth = declareTileWidth) { step, at ->
            if (step == 0) base = width("c1")
            assertInPlace("dwell $dwellMs ms, tile scale $tileScale, Right step $step", at, base)
        }
    }

    /** The lab TV's own case: the default dwell and the lab's tile scale. */
    @Test fun everyRightStepRestsTheOpenTileOnTheStartGutter_atTheDefaultDwell() = rightWalkRestsOnTheGutter(170, 0.82f, 8)

    /** The panel hops just after the row has stopped moving, and the closing panel's item is taken out behind a tile at rest. */
    @Test fun everyRightStepRestsTheOpenTileOnTheStartGutter_whenTheDwellFiresJustAfterTheTween() = rightWalkRestsOnTheGutter(250, 0.82f, 8)

    /** The lab's 65 px to the pixel, as the build under test had it (`c99461e23`): the row worked the grown width out
     *  from the tile's own width. A caller that states no tile width still gets that form (DEB-9980 gave Home its own number). */
    @Test fun everyRightStepRestsTheOpenTileOnTheStartGutter_whenTheCallerStatesNoTileWidth() = rightWalkRestsOnTheGutter(250, 0.82f, 8, declareTileWidth = false)

    /** Any dwell is allowed (phase 202): at once, mid-tween, just after it, and after the closed panel has left the row. */
    @Test fun everyRightStepRestsTheOpenTileOnTheStartGutter_atEveryDwell() {
        for (dwell in listOf(0, 100, 270, 300)) rightWalkRestsOnTheGutter(dwell, 0.82f, 5)
    }

    /** The unscaled tile (ui scale 100 % on a set that reports no scale). */
    @Test fun everyRightStepRestsTheOpenTileOnTheStartGutter_atFullTileScale() {
        for (dwell in listOf(170, 250)) rightWalkRestsOnTheGutter(dwell, 1f, 5)
    }

    /** Left was never wrong — the tile that closes is behind the one that opens — and stays right. */
    @Test fun everyLeftStepRestsTheOpenTileOnTheStartGutter() {
        var base = 0
        walk(170, 0.82f, List(4) { Key.DirectionRight } + List(4) { Key.DirectionLeft }) { step, at ->
            if (step == 0) base = width("c1")
            assertInPlace("dwell 170 ms, step $step onto tile $at", at, base)
        }
    }

    /** A second press inside the dwell and the tween: the walk is not waited for, and the tile it stops on is in place. */
    @Test fun aQuickWalkRestsItsLastTileOnTheStartGutter() {
        for (dwell in listOf(0, 170)) runSkikoComposeUiTest(size = Size(1920f, 1080f), density = Density(2f)) {
            mainClock.autoAdvance = false
            setContent {
                CompositionLocalProvider(LocalLayoutFamily provides LayoutFamily.TV, LocalTileScale provides 0.82f) {
                    Box(Modifier.fillMaxSize().arrowKeysMoveFocus(true)) { OpenRow(dwell) }
                }
            }
            fun rest(ms: Long) { var t = 0L; while (t < ms) { waitForIdle(); mainClock.advanceTimeBy(16); t += 16 }; waitForIdle() }
            rest(200)
            runOnIdle { first.requestFocus() }
            rest(900)
            val base = width("c1")
            for ((i, gapMs) in listOf(300L, 250L, 120L, 300L, 200L, 250L, 300L).withIndex()) {
                onRoot().performKeyInput { keyDown(Key.DirectionRight); keyUp(Key.DirectionRight) }
                rest(if (i == 6) 1200 else gapMs)
            }
            assertInPlace("dwell $dwell ms, seven quick Right steps", 7, base)
        }
    }
}
