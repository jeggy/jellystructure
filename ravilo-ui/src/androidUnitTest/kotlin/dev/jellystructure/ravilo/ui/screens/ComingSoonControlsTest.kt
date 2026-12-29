package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import dev.jellystructure.ravilo.ui.theme.RaviloColors
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.RaviloThemeState
import dev.jellystructure.shared.tv.Skin
import dev.jellystructure.shared.tv.BrowseFacets
import dev.jellystructure.shared.tv.RaviloWireJson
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
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * DEB-9909 — Coming Soon on the TV: the filter chips and the date strip are whole or not drawn wherever the remote
 * leaves the page (FR-1), a walk along the dates and back ends on the first date, whole on the page's edge (FR-2), and
 * the focused date is the white face (FR-3, amended by DEB-11328: it drew a ring on an unchanged fill).
 *
 * The TV's window (960 × 540 dp at density 2) with real text metrics, so the block and the rows have the heights the
 * set draws. Four weeks of stand-in days, six stand-in titles each: more dates than the strip shows at once.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)   // real text metrics and real pixels
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
@OptIn(ExperimentalTestApi::class)
class ComingSoonControlsTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val days = 28
    private val upcoming = UpcomingFeed(enabled = true, items = (1..days).flatMap { day ->
        (1..6).map { i -> UpcomingItem(id = "u$day-$i", title = "Soon $day-$i", date = "2026-10-${day.toString().padStart(2, '0')}") }
    })
    private lateinit var colors: RaviloColors

    private fun render() {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val api = fakeTvApiClient { path ->
            when (path) {
                "/api/tv/upcoming" -> RaviloWireJson.encodeToString(UpcomingFeed.serializer(), upcoming)
                else -> null
            }
        }
        val coming = UpcomingStore(api)
        val themeState = RaviloThemeState(Skin.AURORA)
        rule.setContent {
            RaviloTheme(themeState) {
                colors = RaviloTheme.colors
                DiscoverScreen(
                    segment = DiscoverSegment.COMING_SOON,
                    segments = listOf(DiscoverSegment.COMING_SOON, DiscoverSegment.NETWORKS),
                    onSegment = {}, focusSegmentOnEntry = false, onFocusSegmentConsumed = {},
                    displayName = "Olivar", onNavSelect = {}, onProfile = {}, onSearch = {},
                    upcomingStore = coming, onUpcomingItemSelect = {}, requestStore = null, onEntrySelect = { _, _ -> },
                    onSearchSeerr = {}, taxonomyStore = TaxonomyStore { BrowseFacets() }, onTileSelect = { _, _, _ -> },
                )
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Soon 1-1"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(600)   // the list's scroll and the ring's fade
    }

    /** Where a node would be drawn with nothing clipping it, in px. */
    private fun SemanticsNode.unclipped(): Rect = Rect(positionInRoot, androidx.compose.ui.geometry.Size(size.width.toFloat(), size.height.toFloat()))

    private fun SemanticsNode.texts(): List<String> = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

    private fun focusedNode(): SemanticsNode = rule.onNode(isFocused()).fetchSemanticsNode()

    /**
     * A date of the strip is the one merged node that reads weekday, day, month and count. Placed ones only: the block
     * stays composed for a while after it has left the list, at the place of its last frame there, and is not drawn.
     */
    private fun dateNodes(): List<SemanticsNode> = rule.onAllNodes(hasText("OCT")).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }

    private fun chipNodes(): List<SemanticsNode> = rule.onAllNodes(hasText("All")).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }

    /** The first card of a day's row, by its title. */
    private fun dayCard(day: Int): Rect? =
        rule.onAllNodes(hasText("Soon $day-1"), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull { it.layoutInfo.isPlaced }?.unclipped()

    private val screenW: Float get() = rule.onRoot().fetchSemanticsNode().size.width.toFloat()
    private val screenH: Float get() = rule.onRoot().fetchSemanticsNode().size.height.toFloat()
    private val density: Float get() = rule.density.density

    /**
     * FR-1 at one stop: every chip and date in the tree lies wholly below the list's top, or wholly above it (or is
     * not in the tree at all) — and all of them the same way, so the strip is never there without its chips.
     * Returns true when the block is drawn.
     */
    private fun assertBlockWholeOrGone(listTop: Float, at: String): Boolean {
        val nodes = chipNodes() + dateNodes()
        val cut = nodes.filter { n -> n.unclipped().let { it.top < listTop - 0.5f && it.bottom > listTop + 0.5f } }
        cut.firstOrNull()?.let { fail("$at: ${cut.size} of the chips and dates are cut by the list's top edge ($listTop), e.g. ${it.texts()} at ${it.unclipped()}") }
        val whole = nodes.filter { it.unclipped().top >= listTop - 0.5f }
        assertTrue(whole.isEmpty() || whole.size == nodes.size, "$at: ${whole.size} of ${nodes.size} chips and dates are drawn, the rest are above the list")
        return whole.isNotEmpty()
    }

    private fun assertFocusedOnScreen(listTop: Float, at: String) {
        val f = focusedNode().unclipped()
        assertTrue(f.top >= listTop - 0.5f && f.bottom <= screenH + 0.5f, "$at: the focused item $f is not wholly between the list's top ($listTop) and the screen's bottom ($screenH)")
    }

    private fun verticalWalk(expectGoneOnDay1: Boolean, upIsADate: Boolean? = null) {
        render()
        press(Key.DirectionDown)   // the tab
        press(Key.DirectionDown)   // the filter chips
        val listTop = chipNodes().single().unclipped().top
        assertTrue(assertBlockWholeOrGone(listTop, "on the chips"), "the block is drawn with the chips focused")
        press(Key.DirectionDown)   // the date strip
        assertTrue(focusedNode().texts().contains("OCT"), "Down from the chips is a date")
        assertTrue(assertBlockWholeOrGone(listTop, "on a date"), "the block is drawn with a date focused")
        for (day in 1..4) {
            press(Key.DirectionDown)
            val card = dayCard(day)
            assertTrue(card != null && abs(card.left - focusedNode().unclipped().left) < 1f && card.top > focusedNode().unclipped().top, "Down reaches day $day's first card: its title is at $card, the highlight at ${focusedNode().unclipped()}")
            val drawn = assertBlockWholeOrGone(listTop, "on day $day")
            if (day == 1) assertEquals(!expectGoneOnDay1, drawn, "day 1: the block is ${if (drawn) "drawn" else "gone"}")
            else assertTrue(!drawn, "day $day: the block is still drawn")
            assertFocusedOnScreen(listTop, "on day $day")
        }
        for (day in 3 downTo 1) {
            press(Key.DirectionUp)
            assertBlockWholeOrGone(listTop, "back up on day $day")
            assertFocusedOnScreen(listTop, "back up on day $day")
        }
        // Up from the first day is the block: a date in the TV's 960 dp, the chips in a window wide enough that the
        // strip's centre is further from the card than the chips are (the focus search's own rule, not this spec's).
        press(Key.DirectionUp)
        val into = focusedNode().texts()
        assertTrue(into.contains("OCT") || into == listOf("All"), "Up from day 1 is a date or the chips, was $into")
        if (upIsADate != null) assertEquals(upIsADate, into.contains("OCT"), "Up from day 1 lands on ${if (upIsADate) "a date" else "the chips"}, was $into")
        assertTrue(assertBlockWholeOrGone(listTop, "back up in the block"), "the block is drawn when it takes the highlight from below")
        assertFocusedOnScreen(listTop, "back up in the block")
        if (into.contains("OCT")) press(Key.DirectionUp)
        assertEquals(listOf("All"), focusedNode().texts(), "Up again is the chips")
        assertTrue(assertBlockWholeOrGone(listTop, "back up on the chips"), "the block is drawn with the chips focused")
    }

    @Test fun `the chips and the dates are whole or not drawn at every stop of a walk down and back up`() = verticalWalk(expectGoneOnDay1 = true, upIsADate = true)

    // A list tall enough for the block and the first day together keeps both: the block goes when the second day needs the room.
    @Config(qualifiers = "w1920dp-h1080dp-mdpi")
    @Test fun `a window that fits the block and the first day keeps the block whole there`() = verticalWalk(expectGoneOnDay1 = false)

    @Config(qualifiers = "w1280dp-h720dp-mdpi")
    @Test fun `the chips and the dates are whole or not drawn in a 1280 x 720 dp window`() = verticalWalk(expectGoneOnDay1 = true)

    @Test fun `a walk along the dates and back ends on the first date, whole on the page's edge`() {
        render()
        press(Key.DirectionDown); press(Key.DirectionDown); press(Key.DirectionDown)
        val gutter = 48f * density
        val first = focusedNode()
        assertEquals("1", first.texts()[1], "the strip is entered on its first date")
        assertEquals(gutter, first.unclipped().left, 0.5f, "the first date starts on the page's edge")
        var day = 1
        repeat(days - 1) {
            press(Key.DirectionRight)
            day++
            val f = focusedNode()
            assertEquals(day.toString(), f.texts()[1], "Right moves one date along")
            val r = f.unclipped()
            assertTrue(r.left >= gutter - 0.5f && r.right <= screenW - gutter + 0.5f, "date $day rests inside both page edges ($gutter … ${screenW - gutter}), is at $r")
        }
        assertTrue(dateNodes().none { it.texts()[1] == "1" } || dateNodes().first { it.texts()[1] == "1" }.unclipped().right <= 0.5f, "the walk went far enough to take the first date off the strip")
        repeat(days - 1) {
            press(Key.DirectionLeft)
            day--
            val f = focusedNode()
            assertEquals(day.toString(), f.texts()[1], "Left moves one date back")
            val r = f.unclipped()
            assertTrue(r.left >= gutter - 0.5f && r.right <= screenW - gutter + 0.5f, "date $day rests inside both page edges on the way back, is at $r")
        }
        assertEquals(gutter, focusedNode().unclipped().left, 0.5f, "the first date is back on the page's edge")
        press(Key.DirectionLeft)
        assertEquals("1", focusedNode().texts()[1], "Left on the first date stays")
    }

    /** The frame, read back with `PixelCopy` (the looper turned by hand — see `TvNowPlayingScreenTest.capture`). */
    private fun capture(): ImageBitmap {
        val bitmap = android.graphics.Bitmap.createBitmap(1920, 1080, android.graphics.Bitmap.Config.ARGB_8888)
        var result = Int.MIN_VALUE
        android.view.PixelCopy.request(rule.activity.window, bitmap, { result = it }, android.os.Handler(android.os.Looper.getMainLooper()))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(android.view.PixelCopy.SUCCESS, result, "PixelCopy did not read the frame back")
        return bitmap.asImageBitmap()
    }

    private fun near(a: Color, b: Color) = abs(a.red - b.red) < 0.02f && abs(a.green - b.green) < 0.02f && abs(a.blue - b.blue) < 0.02f

    // DEB-11328 (FR-3, supersedes DEB-9909 FR-3's ring) — the focused date is FR-1's face, filled with the theme's `focusRing` since FR-13 (DEB-11504; it was
    // `text`, white): there is no ring at its edge, and the date beside it keeps its `surfaceVariant`.
    @Test fun `the focused date is a focusRing face with no ring and the dates beside it keep their fill`() {
        render()
        press(Key.DirectionDown); press(Key.DirectionDown); press(Key.DirectionDown)
        press(Key.DirectionRight)   // date 2: a date on each side
        val focused = focusedNode()
        assertEquals("2", focused.texts()[1])
        val beside = dateNodes().first { it.texts()[1] == "3" }
        val pixels = capture().toPixelMap()
        // The fill is read in the cell's 8 dp top padding, clear of the text; the edge one pixel in from the left, at mid height.
        fun edge(n: SemanticsNode) = n.unclipped().let { pixels[it.left.toInt() + 1, it.center.y.toInt()] }
        fun fill(n: SemanticsNode) = n.unclipped().let { pixels[it.center.x.toInt(), it.top.toInt() + (5 * density).toInt()] }
        assertTrue(near(fill(focused), colors.focusRing), "the focused date's face is the theme's focusRing (${colors.focusRing}), is ${fill(focused)}")
        assertTrue(near(edge(focused), colors.focusRing), "no ring at the focused date's edge: it is the face (${colors.focusRing}), is ${edge(focused)}")
        assertTrue(near(fill(beside), colors.surfaceVariant), "the date beside it keeps its fill (${colors.surfaceVariant}), is ${fill(beside)}")
    }
}
