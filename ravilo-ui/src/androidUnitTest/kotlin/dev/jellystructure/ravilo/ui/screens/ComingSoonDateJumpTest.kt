package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.RaviloThemeState
import dev.jellystructure.shared.tv.BrowseFacets
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.Skin
import dev.jellystructure.shared.tv.UpcomingFeed
import dev.jellystructure.shared.tv.UpcomingItem
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-9977 — Coming Soon on the TV: OK on a date takes the highlight to that day's row with the list (FR-1), OK on
 * the Missing pill takes it to the overdue row (FR-2), and a card that was opened takes the highlight once, on the
 * way back from its page (FR-3).
 *
 * The TV's window (960 × 540 dp at density 2), as [ComingSoonControlsTest]. Four weeks of stand-in days with six
 * stand-in titles each, and three overdue ones.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)   // real text metrics, so the block and the rows have the heights the set draws
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
@OptIn(ExperimentalTestApi::class)
class ComingSoonDateJumpTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val days = 28
    private val upcoming = UpcomingFeed(
        enabled = true,
        items = (1..days).flatMap { day ->
            (1..6).map { i -> UpcomingItem(id = "u$day-$i", title = "Soon $day-$i", date = "2026-10-${day.toString().padStart(2, '0')}") }
        },
        missing = (1..3).map { i -> UpcomingItem(id = "m$i", title = "Late $i", date = "2026-09-2$i") },
    )
    private lateinit var store: UpcomingStore
    /** A card's page is open: the Discover page is not composed, as under the app's own page stack. */
    private val pageOpen = mutableStateOf(false)

    private fun render() {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val api = fakeTvApiClient { path ->
            when (path) {
                "/api/tv/upcoming" -> RaviloWireJson.encodeToString(UpcomingFeed.serializer(), upcoming)
                else -> null
            }
        }
        store = UpcomingStore(api)
        val themeState = RaviloThemeState(Skin.AURORA)
        rule.setContent {
            RaviloTheme(themeState) {
                if (!pageOpen.value) DiscoverScreen(
                    segment = DiscoverSegment.COMING_SOON,
                    segments = listOf(DiscoverSegment.COMING_SOON, DiscoverSegment.NETWORKS),
                    onSegment = {}, focusSegmentOnEntry = false, onFocusSegmentConsumed = {},
                    displayName = "Olivar", onNavSelect = {}, onProfile = {}, onSearch = {},
                    upcomingStore = store, onUpcomingItemSelect = { pageOpen.value = true }, requestStore = null, onEntrySelect = { _, _ -> },
                    onSearchSeerr = {}, taxonomyStore = TaxonomyStore { BrowseFacets() }, onTileSelect = { _, _, _ -> },
                )
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Soon 1-1"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        settle(600)   // the list's scroll and the ring's fade
    }

    private fun settle(ms: Long) {
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(ms)
        rule.waitForIdle()
    }

    /** Where a node would be drawn with nothing clipping it, in px. */
    private fun SemanticsNode.unclipped(): Rect = Rect(positionInRoot, Size(size.width.toFloat(), size.height.toFloat()))

    private fun SemanticsNode.texts(): List<String> = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

    private fun focusedNode(): SemanticsNode = rule.onNode(isFocused()).fetchSemanticsNode()

    private fun placed(text: String): Rect? =
        rule.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull { it.layoutInfo.isPlaced }?.unclipped()

    private val screenH: Float get() = rule.onRoot().fetchSemanticsNode().size.height.toFloat()

    /** Down to the tab, the chips and the date strip. Returns the list's top edge, which is the chips' top there. */
    private fun toTheDates(): Float {
        press(Key.DirectionDown); press(Key.DirectionDown)
        val listTop = focusedNode().also { assertEquals(listOf("All"), it.texts(), "the second Down is the chips") }.unclipped().top
        press(Key.DirectionDown)
        assertTrue(focusedNode().texts().contains("OCT"), "the third Down is a date")
        return listTop
    }

    private fun focusedDate(): Int = focusedNode().texts().also { assertTrue(it.contains("OCT"), "the highlight is on a date, was $it") }[1].toInt()

    /** The highlight is on the card over [title], and that card is whole between the list's top and the screen's bottom. */
    private fun assertHighlightOn(title: String, listTop: Float, at: String) {
        val f = focusedNode().unclipped()
        val t = placed(title)
        assertTrue(t != null && abs(t.left - f.left) < 1f && t.top >= f.bottom - 0.5f && t.top - f.bottom < 40f, "$at: the highlight is on $title's card — the title is at $t, the highlight at $f")
        assertTrue(f.top >= listTop - 0.5f && f.bottom <= screenH + 0.5f, "$at: the highlighted card $f is not wholly between the list's top ($listTop) and the screen's bottom ($screenH)")
    }

    /** FR-1: the day's heading is first under the tab strip and the highlight is on the day's first card. */
    private fun assertJumpedTo(day: Int, listTop: Float, at: String) {
        assertEquals(day to 0, store.listState.firstVisibleItemIndex to store.listState.firstVisibleItemScrollOffset, "$at: day $day's row is first in the list")
        assertHighlightOn("Soon $day-1", listTop, at)
    }

    @Test fun `OK on the fourth date puts the highlight on that day's first card, and the remote goes on from there`() {
        render()
        val listTop = toTheDates()
        repeat(3) { press(Key.DirectionRight) }
        assertEquals(4, focusedDate())
        press(Key.DirectionCenter)
        assertJumpedTo(4, listTop, "after OK on the 4th date")
        settle(3000)
        assertJumpedTo(4, listTop, "3 s after OK on the 4th date")
        press(Key.DirectionRight)
        assertHighlightOn("Soon 4-2", listTop, "Right from the first card")
        settle(3000)
        assertHighlightOn("Soon 4-2", listTop, "3 s after Right from the first card")
        press(Key.DirectionDown)
        assertHighlightOn("Soon 5-2", listTop, "Down from day 4")
    }

    @Test fun `OK on the eighth date puts the highlight on that day's first card, and Up is the day above`() {
        render()
        val listTop = toTheDates()
        repeat(7) { press(Key.DirectionRight) }
        assertEquals(8, focusedDate())
        press(Key.DirectionCenter)
        settle(3000)
        assertJumpedTo(8, listTop, "after OK on the 8th date")
        press(Key.DirectionUp)
        assertHighlightOn("Soon 7-1", listTop, "Up from day 8")
        press(Key.DirectionDown)
        assertHighlightOn("Soon 8-1", listTop, "Down again")
    }

    @Test fun `OK on the last date puts the highlight on the last day's first card, on screen`() {
        render()
        val listTop = toTheDates()
        repeat(days - 1) { press(Key.DirectionRight) }
        assertEquals(days, focusedDate())
        press(Key.DirectionCenter)
        settle(3000)
        assertHighlightOn("Soon $days-1", listTop, "after OK on the last date")
    }

    @Test fun `a key pressed while the list scrolls to a date wins`() {
        render()
        val listTop = toTheDates()
        repeat(7) { press(Key.DirectionRight) }
        rule.mainClock.autoAdvance = false
        rule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.mainClock.advanceTimeBy(48)
        assertTrue(store.listState.isScrollInProgress && store.listState.firstVisibleItemIndex < 8, "three frames after OK the list is on its way to the 8th day, is at item ${store.listState.firstVisibleItemIndex}")
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        rule.mainClock.autoAdvance = true
        settle(600)
        // Down from the date lands in a day that is on screen at that moment, and the list rests there.
        val f = focusedNode().unclipped()
        val day = (1..days).firstOrNull { d -> placed("Soon $d-1")?.let { abs(it.left - f.left) < 1f && it.top >= f.bottom - 0.5f && it.top - f.bottom < 40f } == true }
        assertTrue(day != null && day < 8, "Down during the scroll lands on the first card of a day before the 8th, the highlight is at $f over day $day")
        assertHighlightOn("Soon $day-1", listTop, "after Down during the scroll")
        val rest = store.listState.firstVisibleItemIndex to store.listState.firstVisibleItemScrollOffset
        settle(3000)
        assertEquals(rest, store.listState.firstVisibleItemIndex to store.listState.firstVisibleItemScrollOffset, "the list does not go on to the 8th day")
        assertHighlightOn("Soon $day-1", listTop, "3 s after Down during the scroll")
    }

    @Test fun `a second OK on a date returns to the card that was left in that day`() {
        render()
        val listTop = toTheDates()
        press(Key.DirectionCenter)
        assertJumpedTo(1, listTop, "after OK on the 1st date")
        press(Key.DirectionRight)
        assertHighlightOn("Soon 1-2", listTop, "Right from the first card")
        press(Key.DirectionUp)
        assertEquals(0 to 0, store.listState.firstVisibleItemIndex to store.listState.firstVisibleItemScrollOffset, "Up from day 1 shows the chips and the dates again")
        if (!focusedNode().texts().contains("OCT")) press(Key.DirectionDown)
        while (focusedDate() > 1) press(Key.DirectionLeft)
        press(Key.DirectionCenter)
        settle(3000)
        assertEquals(1 to 0, store.listState.firstVisibleItemIndex to store.listState.firstVisibleItemScrollOffset, "day 1's row is first in the list")
        assertHighlightOn("Soon 1-2", listTop, "after the second OK on the 1st date")
    }

    @Test fun `a click on a date takes the highlight to that day as OK does`() {
        render()
        val listTop = toTheDates()
        rule.onAllNodes(hasText("OCT")).fetchSemanticsNodes().first { it.texts()[1] == "4" }.let { date ->
            rule.onRoot().performTouchInput { click(date.unclipped().center) }
        }
        settle(3000)
        assertJumpedTo(4, listTop, "after a click on the 4th date")
    }

    @Test fun `OK on the Missing pill puts the highlight on the first overdue card`() {
        render()
        val listTop = toTheDates()
        // The remote reaches the pill by Up from a date under it: Right from the last chip stops there.
        var along = 0
        while (true) {
            press(Key.DirectionUp)
            if (focusedNode().texts() == listOf("Missing (3)")) break
            assertTrue(++along < days, "Up from a date far enough along the strip is the Missing pill, was ${focusedNode().texts()}")
            press(Key.DirectionDown)
            repeat(along) { press(Key.DirectionRight) }
        }
        press(Key.DirectionCenter)
        settle(3000)
        assertTrue(store.listState.firstVisibleItemIndex > 1, "the list has scrolled to its end, is at item ${store.listState.firstVisibleItemIndex}")
        assertHighlightOn("Late 1", listTop, "after OK on the Missing pill")
        press(Key.DirectionRight)
        assertHighlightOn("Late 2", listTop, "Right from the first overdue card")
    }

    @Test fun `a card that was opened takes the highlight once, and an OK on a date after that is not taken back to it`() {
        render()
        val listTop = toTheDates()
        repeat(3) { press(Key.DirectionDown) }
        assertHighlightOn("Soon 3-1", listTop, "three Downs from the dates")
        rule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.waitForIdle()
        assertTrue(pageOpen.value, "OK on a card opens its page")
        pageOpen.value = false
        settle(1000)
        assertHighlightOn("Soon 3-1", listTop, "back from the card's page")
        assertNull(store.lastSelectedItemKey, "the card's key is spent once it has the highlight")
        repeat(3) { press(Key.DirectionUp) }
        repeat(2) { press(Key.DirectionRight) }
        val day = focusedDate()
        assertTrue(day != 3, "the highlight is on another date than the opened card's, is on $day")
        press(Key.DirectionCenter)
        settle(3000)
        assertJumpedTo(day, listTop, "3 s after OK on date $day")
        settle(2000)
        assertJumpedTo(day, listTop, "5 s after OK on date $day")
    }
}
