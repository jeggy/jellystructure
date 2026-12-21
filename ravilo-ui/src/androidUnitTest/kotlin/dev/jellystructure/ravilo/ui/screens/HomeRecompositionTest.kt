package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DEB-9822 (it-feels-fast.md, DEB-5839) — Home on a TV, counted: what a D-pad move makes Compose run again. Before the
 * change a move ran every row and every tile on screen (18 tiles where two change); these hold it to what the move changes.
 * The counts are the bodies of the named composables that actually executed (a skipped call does not count), read from the
 * runtime's own composition tracer, so nothing in the production code is there for this test. Stand-in titles only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television")
@OptIn(ExperimentalTestApi::class, InternalComposeTracingApi::class)
class HomeRecompositionTest {
    @get:Rule val rule = createComposeRule()

    /** Counts each composable body the runtime runs while [counting]; the key is the function's simple name. */
    private class Bodies : CompositionTracer {
        val runs = HashMap<String, Int>()
        var counting = false
        override fun isTraceInProgress(): Boolean = counting
        override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
            val name = info.substringBefore(" (").substringAfter("dev.jellystructure.ravilo.ui.", "")
            if (name.isEmpty() || '<' in name) return   // not ours, or a lambda inside one of ours
            runs[name.substringAfterLast('.')] = (runs[name.substringAfterLast('.')] ?: 0) + 1
        }
        override fun traceEventEnd() {}
        operator fun get(name: String): Int = runs[name] ?: 0
    }

    private val bodies = Bodies()

    @After fun stopCounting() { Composer.setTracer(null) }

    private fun card(r: Int, i: Int) = MediaCard(id = "r${r}i$i", kind = MediaKind.MOVIE, title = "Row$r Tile$i", year = 2001,
        genre = null, rating = null, posterUrl = null, backdropUrl = null, focusDetail = FocusDetailFacts(year = 2001))

    private val rows = (1..6).map { r -> Row(id = "row$r", title = "Shelf $r", items = (1..8).map { card(r, it) }) }

    private val hero = Hero(item = MediaCard(id = "hero", kind = MediaKind.MOVIE, title = "Stand-in Hero", year = 2020,
        genre = null, rating = null, posterUrl = null, backdropUrl = null), taglineKicker = null, backdropUrl = "", logoUrl = null, badge = null)

    /** What the page's owner reads that is not Home's: a music, session or cast emission bumps it. */
    private var elsewhere by mutableStateOf(0)
    private var opened: MediaCard? = null

    /** [focusDetail] is the feed's resolved direction; the dwell is 0 so a move settles in the frame it lands. */
    private fun render(focusDetail: String) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val feed = HomeFeed(heroes = listOf(hero), channels = emptyList(), rows = rows, autoAdvanceSeconds = 0,
            focusDetail = focusDetail, focusDetailDelayMs = 0)
        val api = fakeTvApiClient { path ->
            when (path) {
                "/api/tv/home" -> RaviloWireJson.encodeToString(HomeFeed.serializer(), feed)
                else -> null
            }
        }
        val store = HomeStore(api)
        Composer.setTracer(bodies)
        rule.setContent {
            // As the app's root does: its callbacks close over what it read this time round.
            val seen = elsewhere
            HomeScreen(store = store, apiClient = api, displayName = "Olivar",
                onItemSelect = { opened = it.copy(year = seen) }, onSeeAll = { opened = null.takeIf { seen < 0 } })
        }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Row1 Tile1"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(5_000) { rule.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun focused(text: String) =
        rule.onNode(isFocused() and (hasText(text) or hasAnyDescendant(hasText(text))), useUnmergedTree = true)

    /** The hero → row 2, its third tile: rows 1–3 are on screen, and the page has settled. */
    private fun settleOnRow2() {
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        focused("Row2 Tile3").assertExists()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    /** The tiles composed right now, by title. */
    private fun composedTiles(): Set<String> =
        rule.onAllNodes(hasText("Tile", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
            .flatMap { n -> n.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text } }.toSet()

    /** Runs [act], lets the page settle, and leaves in [bodies] what ran because of it. */
    private fun counted(act: () -> Unit) {
        bodies.runs.clear()
        bodies.counting = true
        act()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        bodies.counting = false
    }

    private fun assertRan(expected: Int, name: String) =
        assertEquals("$name bodies run, of ${bodies.runs.toSortedMap()}", expected, bodies[name])

    @Test fun `a move along a row runs the two tiles it changes, and no row, page or bar`() {
        render("line")
        settleOnRow2()
        counted { press(Key.DirectionRight) }
        focused("Row2 Tile4").assertExists()
        assertRan(2, "Tile")   // the one focus left and the one it reached
        assertRan(0, "StaticContentRow")
        assertRan(0, "ContentRowItem")
        assertRan(0, "HomeLoaded")
        assertRan(0, "AppBar")
        assertRan(1, "FocusDetailLine")   // what the move is for: the strip names the new title
    }

    @Test fun `a move down runs the row that comes on screen, and none of the rows already there`() {
        render("line")
        settleOnRow2()
        val before = composedTiles()
        counted { press(Key.DirectionDown) }
        focused("Row3 Tile3").assertExists()
        val arrived = composedTiles() - before
        val rowsArrived = arrived.map { it.substringBefore(' ') }.toSet().size
        assertRan(rowsArrived, "ContentRowItem")
        assertRan(rowsArrived, "StaticContentRow")
        assertRan(arrived.size + 2, "Tile")
        assertRan(0, "HomeLoaded")
        assertRan(0, "AppBar")
    }

    @Test fun `new callbacks from the page's owner run no row and no tile`() {
        render("line")
        settleOnRow2()
        counted { elsewhere++ }
        assertRan(1, "HomeScreen")   // the owner did hand new ones in
        assertRan(0, "HomeLoaded")
        assertRan(0, "ContentRowItem")
        assertRan(0, "Tile")
        // …and the one identity still reaches the owner's latest.
        press(Key.Enter)
        assertEquals(1, opened?.year)
    }

    @Test fun `with the row-open panel a move runs the row whose panel moves, and no other`() {
        render("rowOpen")
        settleOnRow2()
        counted { press(Key.DirectionRight) }
        focused("Row2 Tile4").assertExists()
        // Row 2, twice: its panel moves to the new tile, and the slot the old one closed in goes. Rows 1 and 3 do not run.
        assertRan(2, "ContentRowItem")
        assertRan(0, "HomeLoaded")
    }
}
