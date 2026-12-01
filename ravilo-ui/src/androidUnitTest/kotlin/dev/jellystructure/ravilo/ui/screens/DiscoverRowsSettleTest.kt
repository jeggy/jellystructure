package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import dev.jellystructure.shared.tv.AcquisitionRecord
import dev.jellystructure.shared.tv.BrowseFacets
import dev.jellystructure.shared.tv.DiscoverEntry
import dev.jellystructure.shared.tv.DiscoverResponse
import dev.jellystructure.shared.tv.DiscoverRow
import dev.jellystructure.shared.tv.FacetItem
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.RequestEntry
import dev.jellystructure.shared.tv.UpcomingFeed
import dev.jellystructure.shared.tv.UpcomingItem
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * R367 — Discover's rows stop bouncing: after a focus move the page reaches one resting position and stays there.
 * Walks Down into a row with the clock paused after the last key (no `waitForIdle`: on the old rule the animation never
 * ended), advances 2 s, reads the heading's and the focused tile's bounds, advances 2 s more, and reads again.
 * Stand-in titles only. Each case prints the heights it measured (dev review item 3's estimates).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
@OptIn(ExperimentalTestApi::class)
class DiscoverRowsSettleTest {
    @get:Rule val rule = createComposeRule()

    private fun entry(r: Int, i: Int) = DiscoverEntry(
        entry = RequestEntry(tmdbId = r * 100 + i, title = "Wish $r-$i", year = 2000 + i, genre = "Drama"),
        acquisition = AcquisitionRecord(itemKey = "tmdb:${r * 100 + i}"),
    )

    private val discover = DiscoverResponse(available = true, canRequest = true,
        rows = (1..3).map { r -> DiscoverRow(feedId = "feed$r", feedName = "Wishlist $r", entries = (1..10).map { entry(r, it) }) })

    private val facets = BrowseFacets(
        networks = (1..30).map { FacetItem(name = "Net $it", count = 40 - it) },
        studios = (1..30).map { FacetItem(name = "Lot $it", count = 40 - it) },
        genres = (1..30).map { FacetItem(name = "Kind $it", count = 40 - it) },
    )

    private val upcoming = UpcomingFeed(enabled = true, items = (1..5).flatMap { day ->
        (1..6).map { i -> UpcomingItem(id = "u$day-$i", title = "Soon $day-$i", date = "2026-10-1$day") }
    })

    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    private fun render(segment: DiscoverSegment, pivot: Boolean = false) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val api = fakeTvApiClient { path ->
            when (path) {
                "/api/tv/discover" -> RaviloWireJson.encodeToString(DiscoverResponse.serializer(), discover)
                "/api/tv/discover/requests/mine" -> "[]"
                "/api/tv/upcoming" -> RaviloWireJson.encodeToString(UpcomingFeed.serializer(), upcoming)
                else -> null
            }
        }
        val request = DiscoverStore(api)
        val coming = UpcomingStore(api)
        rule.setContent {
          // DEB-6651 — Android TV's platform spec pins every target's top to a pivot line (0.3 of the list); Robolectric
          // does not pick it, so a case that wants the TV's default provides the same rule from outside the screen.
          androidx.compose.runtime.CompositionLocalProvider(
              androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides if (pivot) pivotSpec else androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current,
          ) {
            DiscoverScreen(
                segment = segment,
                segments = listOf(DiscoverSegment.COMING_SOON, DiscoverSegment.NETWORKS, DiscoverSegment.STUDIOS, DiscoverSegment.GENRES, DiscoverSegment.REQUEST),
                onSegment = {}, focusSegmentOnEntry = false, onFocusSegmentConsumed = {},
                displayName = "Olivar", onNavSelect = {}, onProfile = {}, onSearch = {},
                upcomingStore = coming, onUpcomingItemSelect = {}, requestStore = request, onEntrySelect = { _, _ -> },
                onSearchSeerr = {}, taxonomyStore = TaxonomyStore { facets }, onTileSelect = { _, _, _ -> },
            )
          }
        }
        val probe = when (segment) {
            DiscoverSegment.REQUEST -> "Wishlist 1"
            DiscoverSegment.COMING_SOON -> "Soon 1-1"
            DiscoverSegment.NETWORKS -> "Net 1"
            DiscoverSegment.STUDIOS -> "Lot 1"
            DiscoverSegment.GENRES -> "Kind 1"
        }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText(probe), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    private val pivotSpec = object : androidx.compose.foundation.gestures.BringIntoViewSpec {
        override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - 0.3f * containerSize
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    /** The last key with the clock paused; then two readings 2 s apart. */
    private fun lastKeyThenSettle(key: Key, heading: String?, read: () -> Pair<Rect?, Rect>): Pair<Rect?, Rect> {
        rule.mainClock.autoAdvance = false
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.mainClock.advanceTimeBy(2_000)
        val first = read()
        rule.mainClock.advanceTimeBy(2_000)
        val second = read()
        assertEquals(first.first, second.first, "the heading moved after settling ($heading)")
        assertEquals(first.second, second.second, "the focused tile moved after settling")
        return second
    }

    private fun focusedBounds(): Rect = rule.onNode(isFocused(), useUnmergedTree = true).getBoundsInRoot().let {
        Rect(it.left.value, it.top.value, it.right.value, it.bottom.value)
    }

    private fun boundsOf(text: String): Rect? = rule.onAllNodes(hasText(text), useUnmergedTree = true).let { nodes ->
        if (nodes.fetchSemanticsNodes().isEmpty()) null else nodes.onFirst().getBoundsInRoot().let { Rect(it.left.value, it.top.value, it.right.value, it.bottom.value) }
    }

    private val screenH: Float get() = rule.onRoot().getBoundsInRoot().bottom.value

    private fun stripBottom(): Float = boundsOf("Request")?.bottom ?: 0f

    private fun requestWalk(toRow: Int, upAfter: Boolean = false) {
        render(DiscoverSegment.REQUEST)
        press(Key.DirectionDown)                 // the app bar → the selected tab (Request)
        val stripBottom = stripBottom()
        repeat(toRow - 1) { press(Key.DirectionDown) }   // row 1 … row (toRow − 1)
        val target = if (upAfter) toRow - 1 else toRow
        val last = if (upAfter) { press(Key.DirectionDown); Key.DirectionUp } else Key.DirectionDown
        val (heading, tile) = lastKeyThenSettle(last, "Wishlist $target") { boundsOf("Wishlist $target") to focusedBounds() }
        println("R367 Request row $target: heading=$heading tile=$tile screen=$screenH strip=$stripBottom")
        assertTrue(heading != null && heading.top >= stripBottom - 1f, "the heading is in the list, not under the strip")
        assertTrue(tile.top < screenH, "the focused tile is on screen")
    }

    @Test fun `a Request row below the first settles with its captions on screen`() = requestWalk(2)

    @Test fun `the last Request row settles`() = requestWalk(3)

    @Test fun `Up into a Request row brings its heading in`() = requestWalk(3, upAfter = true)

    private fun wallWalk(seg: DiscoverSegment) {
        render(seg)
        press(Key.DirectionDown)             // the tab
        press(Key.DirectionDown)             // the wall's first line
        val (_, tile) = lastKeyThenSettle(Key.DirectionDown, "$seg line 2") { null to focusedBounds() }
        println("R367 $seg second line: tile=$tile screen=$screenH")
        assertTrue(tile.top < screenH)
    }

    @Test fun `the Networks wall settles on a line below the first`() = wallWalk(DiscoverSegment.NETWORKS)
    @Test fun `the Studios wall settles on a line below the first`() = wallWalk(DiscoverSegment.STUDIOS)
    @Test fun `the Genres wall settles on a line below the first`() = wallWalk(DiscoverSegment.GENRES)

    @Test fun `Coming Soon settles on its second day`() {
        render(DiscoverSegment.COMING_SOON)
        press(Key.DirectionDown)                 // the tab
        press(Key.DirectionDown)                 // the filter chips
        press(Key.DirectionDown)                 // day 1
        val (_, tile) = lastKeyThenSettle(Key.DirectionDown, "day 2") { null to focusedBounds() }
        println("R367 Coming Soon day 2: tile=$tile screen=$screenH")
        assertTrue(tile.top < screenH)
    }

    /**
     * DEB-6651 (FR-R367-1) — a focused Coming Soon card with the remote put down: the list reaches one resting position and
     * the page stops moving, whatever the window. Run under the pivot rule the TV's platform default applies, where the row's
     * heading request and the card's own request both pin their tops to the pivot and (before the fix) re-scrolled between
     * them for good; and under the platform default of a phone or desktop, which the row's request never fought.
     */
    private fun comingSoonStops(pivot: Boolean) {
        render(DiscoverSegment.COMING_SOON, pivot = pivot)
        press(Key.DirectionDown); press(Key.DirectionDown); press(Key.DirectionDown)   // the tab, the chips, day 1
        for (day in 2..4) {
            rule.mainClock.autoAdvance = false
            rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            val seen = mutableListOf<Rect>()
            repeat(300) { rule.mainClock.advanceTimeByFrame(); seen.add(focusedBounds()) }
            val lastMotion = seen.zipWithNext().indexOfLast { it.first != it.second }
            println("DEB6651 pivot=$pivot day $day: last moving frame=$lastMotion of ${seen.size}, rests at ${seen.last()} screen=$screenH")
            assertTrue(lastMotion < 60, "day $day: the list was still moving at frame $lastMotion of ${seen.size}")
            assertTrue(seen.last().bottom <= screenH, "day $day: the focused card rests on screen")
            rule.mainClock.autoAdvance = true
        }
        // Up again: the heading request has to settle too, and the heading has to be in view.
        rule.mainClock.autoAdvance = false
        rule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        val seen = mutableListOf<Rect>()
        repeat(300) { rule.mainClock.advanceTimeByFrame(); seen.add(focusedBounds()) }
        assertTrue(seen.zipWithNext().indexOfLast { it.first != it.second } < 60, "Up: the list was still moving")
        rule.mainClock.autoAdvance = true
    }

    @Test fun `Coming Soon stops moving after a focus move under the TV's pivot rule`() = comingSoonStops(pivot = true)

    @Test fun `Coming Soon stops moving under the platform default`() = comingSoonStops(pivot = false)

    // The windows a TV or a desktop gives: 853 x 480 dp (a low-density 480p panel), 960 x 540 (the 720p / 1080p / 4K TVs,
    // by their density) is the default above, 1280 x 720 and 1920 x 1080 dp (a desktop window, a TV at 1x). A 360 dp-tall window
    // leaves Discover's list ~140 dp, too short to show the first card at all, so it is no case.
    @Config(qualifiers = "w853dp-h480dp") @Test fun `Coming Soon stops under the pivot rule in a 853 x 480 dp window`() = comingSoonStops(true)
    @Config(qualifiers = "w1280dp-h720dp") @Test fun `Coming Soon stops under the pivot rule in a 1280 x 720 dp window`() = comingSoonStops(true)
    @Config(qualifiers = "w1920dp-h1080dp") @Test fun `Coming Soon stops under the pivot rule in a 1920 x 1080 dp window`() = comingSoonStops(true)
    @Config(qualifiers = "w1920dp-h1080dp") @Test fun `Coming Soon stops under the platform default in a 1920 x 1080 dp window`() = comingSoonStops(false)

    @Config(qualifiers = "w1000dp-h600dp")
    @Test fun `a Request row settles in a 600 dp-tall window`() = requestWalk(2)
}
