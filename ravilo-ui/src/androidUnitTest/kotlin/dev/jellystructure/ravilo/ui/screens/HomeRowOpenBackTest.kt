package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import dev.jellystructure.shared.tv.FocusDetailFacts
import dev.jellystructure.shared.tv.Hero
import dev.jellystructure.shared.tv.HomeFeed
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.Row
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DEB-9980 (DEB-5839 FR-2, FR-R250-4, FR-R250-5) — Home on a TV with the row-open panel: Back from a title page finds the
 * row where it was. The lab TV's screen, 1920 × 1080 px at 2 px to the dp, so the gutter is 96 px. The first row has 23
 * tiles; with the panel open on the last one the tile rests on the start gutter and the panel ends on the end gutter, a
 * place the row can only be at while the panel is in it. Stand-in titles only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi")
@OptIn(ExperimentalTestApi::class)
class HomeRowOpenBackTest {
    @get:Rule val rule = createComposeRule()

    private fun card(r: Int, i: Int) = MediaCard(id = "r${r}i$i", kind = MediaKind.MOVIE, title = "Row$r Tile$i", year = 2001,
        genre = null, rating = null, posterUrl = null, backdropUrl = null, focusDetail = FocusDetailFacts(year = 2001))

    private val rows = listOf(Row(id = "row1", title = "Shelf 1", items = (1..23).map { card(1, it) })) +
        (2..4).map { r -> Row(id = "row$r", title = "Shelf $r", items = (1..8).map { card(r, it) }) }

    private val hero = Hero(item = MediaCard(id = "hero", kind = MediaKind.MOVIE, title = "Stand-in Hero", year = 2020,
        genre = null, rating = null, posterUrl = null, backdropUrl = null), taglineKicker = null, backdropUrl = "", logoUrl = null, badge = null)

    /** False while the title page is up: Home leaves the composition, as it does under the app's own page host. */
    private var homeShown by mutableStateOf(true)
    private lateinit var store: HomeStore

    /** The dwell is 0, so a tile's panel opens in the frame the highlight lands on it. */
    private fun render() {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val feed = HomeFeed(heroes = listOf(hero), channels = emptyList(), rows = rows, autoAdvanceSeconds = 0,
            focusDetail = "rowOpen", focusDetailDelayMs = 0)
        val api = fakeTvApiClient { path ->
            when (path) {
                "/api/tv/home" -> RaviloWireJson.encodeToString(HomeFeed.serializer(), feed)
                else -> null
            }
        }
        store = HomeStore(api)
        rule.setContent {
            if (homeShown) HomeScreen(store = store, apiClient = api, displayName = "Olivar", onItemSelect = { homeShown = false }, onSeeAll = {})
        }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Row1 Tile1"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(5_000) { rule.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun settle(ms: Long = 1_000) {
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(ms)
        rule.waitForIdle()
    }

    /** The hero → the first row, [tile] tiles along, at rest with its panel open. [thenLeft] goes one tile further and steps back. */
    private fun restOn(tile: Int, thenLeft: Boolean = false) {
        press(Key.DirectionDown)
        repeat(tile - 1) { press(Key.DirectionRight) }
        if (thenLeft) {
            press(Key.DirectionRight)
            settle()
            press(Key.DirectionLeft)
        }
        settle()
        rule.onNode(isFocused() and hasAnyDescendant(hasText("Row1 Tile$tile")), useUnmergedTree = true).assertExists()
        assertEquals("the tile's caption and the panel's title", 2, lefts("Row1 Tile$tile").size)
    }

    /**
     * The left edge of every text that reads [title], left to right: the tile's caption, then its panel's title when the panel is there.
     * Tree order is not used: the tile in focus is drawn above its row (DEB-12105 zIndex), and the semantics tree follows the drawing order.
     */
    private fun lefts(title: String): List<Float> =
        rule.onAllNodes(hasText(title), useUnmergedTree = true).fetchSemanticsNodes().map { it.positionInRoot.x }.sorted()

    /** OK, then Back: every frame of the return in which the tile is composed, as [lefts]. */
    private fun openThenBack(title: String): List<List<Float>> {
        press(Key.Enter)
        settle()
        assertEquals("OK opened the title page", false, homeShown)
        rule.mainClock.autoAdvance = false
        homeShown = true
        val frames = (0 until 40).map {
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(16)
            lefts(title)
        }.filter { it.isNotEmpty() }
        rule.mainClock.autoAdvance = true
        settle()
        return frames + listOf(lefts(title))
    }

    @Test fun `Back to the last tile of a row finds the row where it was, from the first frame`() {
        render()
        restOn(23)
        val before = lefts("Row1 Tile23")
        val frames = openThenBack("Row1 Tile23")
        assertTrue("Home came back", frames.size > 20)
        // The caption sits inside the focus scale, so it moves a pixel as the highlight lands; the panel does not.
        frames.forEachIndexed { i, now ->
            assertEquals("frame $i of the return: the tile's caption and the panel's title, of $frames", 2, now.size)
            assertEquals("frame $i: the tile, of $frames", before[0], now[0], 1f)
            assertEquals("frame $i: the panel, of $frames", before[1], now[1], 0.01f)
        }
        rule.onNode(isFocused() and hasAnyDescendant(hasText("Row1 Tile23")), useUnmergedTree = true).assertExists()
    }

    @Test fun `Back to a tile in the middle of a row finds it where it was too`() {
        render()
        // Reached by a step Left, which rests the tile on the start gutter; where a step Right rests it is DEB-9979's.
        restOn(9, thenLeft = true)
        val before = lefts("Row1 Tile9")
        assertEquals("the panel begins a grown tile and a gap after the start gutter", 96f + 443f + 32f + 40f, before[1], 1f)
        val frames = openThenBack("Row1 Tile9")
        assertTrue("Home came back", frames.size > 20)
        frames.forEachIndexed { i, now ->
            assertEquals("frame $i of the return: the tile's caption and the panel's title, of $frames", 2, now.size)
            assertEquals("frame $i: the tile, of $frames", before[0], now[0], 1f)
            assertEquals("frame $i: the panel, of $frames", before[1], now[1], 0.01f)
        }
        rule.onNode(isFocused() and hasAnyDescendant(hasText("Row1 Tile9")), useUnmergedTree = true).assertExists()
    }

    @Test fun `the last tile stated again while its panel closes opens again in the same place`() {
        render()
        restOn(23)
        val before = lefts("Row1 Tile23")
        // Focus leaves the row's tiles and is back on this one 100 ms later, inside the panel's close.
        rule.mainClock.autoAdvance = false
        rule.runOnIdle { store.focusDetail.clear() }
        settle(100)
        rule.runOnIdle { store.focusDetail.onFocus("row1", "r1i23", card(1, 23), "rowOpen", 0) }
        settle(1_000)
        rule.mainClock.autoAdvance = true
        settle()
        val after = lefts("Row1 Tile23")
        assertEquals("the panel is open again, of $after", 2, after.size)
        assertEquals("the tile", before[0], after[0], 1f)
        assertEquals("the panel", before[1], after[1], 1f)
    }
}
