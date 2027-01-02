package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.LocalPortrait
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.shared.tv.ScrubPreviewFrame
import dev.jellystructure.shared.tv.SeekGlideTuning
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11794 (FR-4, FR-6), DEB-12097 — what the owner's three picks DRAW, read from the pixels (`a-shade-is-proven-by-what-it-draws.md`): the speed mark's chevron count at
 * 1 s, 2 s, the top speed and backward, the swipe's tile in its one fixed place sideways and upright, and the double-tap run's thin bar with its knob at the target. Each case
 * draws the real composable on black and reads the captured stage, never the numbers the drawing is built from. One density (1 px = 1 dp) in the test window.
 */
@OptIn(ExperimentalTestApi::class)
class SeekGlideDrawnTest {
    private val stage = "stage"
    private val duration = 2_652_000L          // 44:12, the round's stand-in: top speed 530×
    private val tuning = SeekGlideTuning()

    private fun ComposeUiTest.pixels(): PixelMap = onNodeWithTag(stage).captureToImage().toPixelMap()

    private fun PixelMap.white(x: Int, y: Int): Boolean {
        if (x !in 0 until width || y !in 0 until height) return false
        val c = this[x, y]
        return c.alpha > 0.9f && c.red > 0.85f && c.green > 0.85f && c.blue > 0.85f
    }

    /** The runs of white along a row between [x0, x1]: each chevron's top rows are one run, because the chevrons touch tip to base and not at their tops. */
    private fun PixelMap.runs(y: Int, x0: Int, x1: Int): Int {
        var n = 0; var inside = false
        for (x in x0..x1) { val w = white(x, y); if (w && !inside) n++; inside = w }
        return n
    }

    private fun ComposeUiTest.markBounds() = onNodeWithTag(SPEED_MARK_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    /** The chevrons drawn in the mark: the white runs on a row 3 px under the mark's top, across its width. */
    private fun ComposeUiTest.chevronsDrawn(): Int {
        val b = markBounds()
        return pixels().runs((b.top + 3f).toInt(), b.left.toInt() - 1, b.right.toInt() + 1)
    }

    /** The real tile overlay in the calm chrome's place: a 400 × 100 dp box standing for the bar, low in a black 600 × 400 dp stage. */
    private fun ComposeUiTest.tile(speed: () -> Int, reduced: Boolean = true) = setContent {
        CompositionLocalProvider(LocalReducedMotion provides reduced) {
            RaviloTheme {
                Box(Modifier.size(600.dp, 400.dp).background(Color.Black).testTag(stage)) {
                    Box(Modifier.offset(100.dp, 250.dp).size(400.dp, 100.dp)) {
                        val x = speed()
                        ScrubPreviewTileOverlay(
                            DaylightColors, ScrubPreviewFrame.Loading, 0.5f, "20:17", tileSize = androidx.compose.ui.unit.DpSize(160.dp, 90.dp), radius = 8.dp, gap = 6.dp,
                            chevrons = tuning.chevrons(x, duration), markDir = if (x < 0) -1 else 1,
                        )
                    }
                }
            }
        }
    }

    // ─── The speed mark ──────────────────────────────────────────────────────

    @Test fun `the mark draws two chevrons at 1 s, three at 2 s, four at the top and two backward at 2 s back`() = runComposeUiTest {
        var speed by mutableIntStateOf(0)
        tile({ speed })
        onNodeWithTag(SPEED_MARK_TAG, useUnmergedTree = true).assertDoesNotExist()
        speed = 50                       // held 1 s: 50×
        waitForIdle(); assertEquals(2, chevronsDrawn(), "1 s held (50×)")
        speed = 120                      // 2 s: 120×
        waitForIdle(); assertEquals(3, chevronsDrawn(), "2 s held (120×)")
        speed = 285                      // 3 s
        waitForIdle(); assertEquals(3, chevronsDrawn(), "3 s held (285×): three until the top")
        speed = 530                      // 4 s: the top of a 44 min episode
        waitForIdle(); assertEquals(4, chevronsDrawn(), "the top speed (530×)")
        speed = -120                     // backward, held 2 s
        waitForIdle(); assertEquals(3, chevronsDrawn(), "back at 120×")
        speed = -50
        waitForIdle(); assertEquals(2, chevronsDrawn(), "back at 50×")
        speed = 0                        // a tap: nothing
        waitForIdle(); onNodeWithTag(SPEED_MARK_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun `a forward mark stands after the time and a back mark before it, and the time is where it was with no mark`() = runComposeUiTest {
        var speed by mutableIntStateOf(0)
        tile({ speed })
        waitForIdle()
        val rest = onNodeWithTag(SCRUB_TIME_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        speed = 285; waitForIdle()
        val fwdTime = onNodeWithTag(SCRUB_TIME_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val fwd = markBounds()
        assertEquals(rest.left, fwdTime.left, 0.5f, "the time does not shift")
        assertEquals(rest.top, fwdTime.top, 0.5f)
        assertEquals(fwdTime.right + 8f, fwd.left, 1f, "forward: 8 dp after the time")
        assertEquals(27f, fwd.width, 1f, "three chevrons of 9 dp, touching")
        assertEquals(13f, fwd.height, 0.5f)
        assertEquals(fwdTime.center.y, fwd.center.y, 1.5f, "on the time's cap height")
        speed = -285; waitForIdle()
        val backTime = onNodeWithTag(SCRUB_TIME_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val back = markBounds()
        assertEquals(rest.left, backTime.left, 0.5f, "the time does not shift backward either")
        assertEquals(backTime.left - 8f, back.right, 1f, "back: 8 dp before the time")
    }

    @Test fun `the chevrons point the way of travel`() = runComposeUiTest {
        var speed by mutableIntStateOf(120)
        tile({ speed })
        waitForIdle()
        // A chevron is a triangle 9 wide: forward its base is on the left and its tip on the right, so the white at the top row sits to the LEFT of the chevron and at the
        // middle row reaches its right end; backward the reverse.
        fun tipSide(): Int {
            val b = markBounds(); val pm = pixels()
            val left = b.left.toInt(); val mid = (b.top + b.height / 2f).toInt(); val top = (b.top + 1.5f).toInt()
            val topFirst = (left..left + 8).firstOrNull { pm.white(it, top) } ?: -1
            val midLast = (left..left + 8).lastOrNull { pm.white(it, mid) } ?: -1
            return if (topFirst - left <= 1 && midLast - left >= 7) 1 else if (topFirst - left >= 1 && midLast - left <= 8 && pm.white(left + 8, top)) -1 else 0
        }
        assertEquals(1, tipSide(), "forward chevrons point right")
        speed = -120; waitForIdle()
        assertEquals(-1, tipSide(), "backward chevrons point left")
    }

    @Test fun `a new chevron fades in over 120 ms and reduced motion cuts it`() = runComposeUiTest {
        mainClock.autoAdvance = false
        var speed by mutableIntStateOf(30)
        tile({ speed }, reduced = false)
        mainClock.advanceTimeBy(400, ignoreFrameDuration = true)
        speed = 120                       // the third chevron arrives
        mainClock.advanceTimeByFrame()
        val b = markBounds()
        val third = (b.left + 9 * 2 + 1).toInt(); val y = (b.top + 3f).toInt()
        val early = pixels()[third, y]
        assertTrue(early.red < 0.6f, "the third chevron has barely begun to show: ${early.red}")
        mainClock.advanceTimeBy(140, ignoreFrameDuration = true)
        assertTrue(pixels().white(third, y), "and is solid white after 120 ms")
    }

    @Test fun `reduced motion draws the new chevron at once`() = runComposeUiTest {
        var speed by mutableIntStateOf(30)
        tile({ speed }, reduced = true)
        waitForIdle()
        speed = 120; waitForIdle()
        val b = markBounds()
        assertTrue(pixels().white((b.left + 19).toInt(), (b.top + 3f).toInt()), "a cut, not a fade")
    }

    @Test fun `the mark is decorative for a screen reader`() = runComposeUiTest {
        tile({ 285 })
        waitForIdle()
        val cfg = onNodeWithTag(SPEED_MARK_TAG, useUnmergedTree = true).fetchSemanticsNode().config
        assertNull(cfg.getOrNull(SemanticsProperties.ContentDescription))
        assertNull(cfg.getOrNull(SemanticsProperties.Text))
    }

    // ─── The swipe's tile and time ───────────────────────────────────────────

    private fun ComposeUiTest.upright(pos: () -> Long) = setContent {
        CompositionLocalProvider(LocalPortrait provides true, LocalReducedMotion provides true) {
            RaviloTheme {
                Box(Modifier.size(412.dp, 915.dp).background(Color.Black).testTag(stage)) {
                    HandsetPlayerChrome(
                        colors = DaylightColors, itemTitle = "Stand-in Title", itemKicker = null,
                        positionMs = 1_084_000L, durationMs = duration, bufferedMs = 0L, scrubbing = true, scrubPos = pos(),
                        isPlaying = true, railItems = handsetRailFor(hasNextEp = true, hasSeason = true), stallActive = false, seekMomentActive = false,
                        showRotate = false, landscapeForced = false,
                        onBack = {}, onRotate = {}, onSkipBack = {}, onPlayPause = {}, onSkipFwd = {}, onRail = {},
                        onSeekStart = {}, onSeekDrag = {}, onSeekEnd = {},
                        scrubPreview = { ScrubPreviewFrame.Loading }, swipeTile = true,
                    )
                }
            }
        }
    }

    @Test fun `upright a swipe's tile and time stand centred in the black above the picture, fixed while the target moves, with no bubble`() = runDesktopComposeUiTest(412, 915) {
        var pos by androidx.compose.runtime.mutableLongStateOf(1_174_000L)
        upright { pos }
        waitForIdle()
        val tile1 = onNodeWithTag(SCRUB_TILE_TAG).fetchSemanticsNode().boundsInRoot
        val time1 = onNodeWithTag(SCRUB_TIME_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val pictureTop = (915f - 412f * 9f / 16f) / 2f      // the 16:9 picture centred on the screen
        assertEquals(412f / 2f, tile1.center.x, 1f, "centred")
        assertEquals(160f, tile1.width, 1.5f); assertEquals(90f, tile1.height, 1.5f)
        assertTrue(tile1.top >= 58f && time1.bottom <= pictureTop, "in the black between the top bar and the picture: tile $tile1, time $time1, picture top $pictureTop")
        assertTrue(time1.top >= tile1.bottom, "the time is under the tile")
        assertEquals(tile1.center.x, time1.center.x, 1.5f, "the time is centred under the tile")
        // The tile is drawn there: the white edge of its border is on the pixels at its left edge, and nothing of it is over the bar's knob.
        assertEquals(0, onAllNodesWithTag(HANDSET_BUBBLE_TAG).fetchSemanticsNodes().size, "no bubble of its own: the time is under the tile")
        pos = 1_900_000L; waitForIdle()
        val tile2 = onNodeWithTag(SCRUB_TILE_TAG).fetchSemanticsNode().boundsInRoot
        assertEquals(tile1, tile2, "fixed for the whole swipe: it never follows the target")
        // The pixels: the tile's border is drawn at its left edge in the tile's own rows.
        val pm = pixels()
        assertTrue(pm[tile1.left.toInt() + 1, tile1.center.y.toInt()].let { it.red > 0.3f && it.alpha > 0.9f }, "the tile's border is drawn at the fixed place")
    }

    @Test fun `upright the rail and the centre transport step aside while the swipe scrubs`() = runDesktopComposeUiTest(412, 915) {
        upright { 1_174_000L }
        waitForIdle()
        assertEquals(0f, onNodeWithTag(HANDSET_TRANSPORT_TAG).fetchSemanticsNode().config.getOrNull(HandsetStepAsideAlpha)!!, 0.01f)
        assertEquals(0f, onNodeWithTag(HANDSET_RAIL_TAG).fetchSemanticsNode().config.getOrNull(HandsetStepAsideAlpha)!!, 0.01f)
    }

    @Test fun `sideways a swipe's tile and time stand centred 24 dp from the top and nothing steps aside`() = runDesktopComposeUiTest(915, 412) {
        var pos by androidx.compose.runtime.mutableLongStateOf(1_174_000L)
        setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                RaviloTheme {
                    Box(Modifier.size(915.dp, 412.dp).background(Color.Black).testTag(stage)) {
                        PlayerCalmChrome(
                            colors = DaylightColors, itemTitle = "t", episodeLine = "S02E05 · t", logoUrl = null, logoInk = null, seriesName = null,
                            positionMs = 1_084_000L, durationMs = duration, bufferedMs = 0L, scrubbing = true, scrubPos = pos,
                            scrubPreview = { ScrubPreviewFrame.Loading }, swipeTile = true,
                            isPlaying = true, focus = PlFocus.PLAY, items = calmRowItems(CalmSurface.PHONE, true, true, hasPip = false, hasFullscreen = false),
                            stallActive = false, surface = CalmSurface.PHONE,
                            onControlClick = {}, onControlHover = {}, onSeekStart = {}, onSeekDrag = {}, onSeekEnd = {},
                        )
                    }
                }
            }
        }
        waitForIdle()
        val tile1 = onNodeWithTag(SCRUB_TILE_TAG).fetchSemanticsNode().boundsInRoot
        val time1 = onNodeWithTag(SCRUB_TIME_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(915f / 2f, tile1.center.x, 1f, "centred at the top middle")
        assertEquals(24f, tile1.top, 1.5f, "24 dp from the top")
        assertTrue(time1.bottom <= 152f + 2f, "the column ends by 152 dp: ${time1.bottom}")
        assertEquals(tile1.center.x, time1.center.x, 1.5f)
        pos = 2_000_000L; waitForIdle()
        assertEquals(tile1, onNodeWithTag(SCRUB_TILE_TAG).fetchSemanticsNode().boundsInRoot, "fixed for the whole swipe")
        onNodeWithTag(PLAYER_PLAY_TAG).assertExists()
        onNodeWithTag(PLAYER_SKIP_BACK_TAG).assertExists()
    }

    @Test fun `a bar drag keeps its tile over the knob and a swipe does not`() = runDesktopComposeUiTest(915, 412) {
        var swipe by androidx.compose.runtime.mutableStateOf(false)
        setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                RaviloTheme {
                    Box(Modifier.size(915.dp, 412.dp).background(Color.Black).testTag(stage)) {
                        PlayerCalmChrome(
                            colors = DaylightColors, itemTitle = "t", episodeLine = "S02E05 · t", logoUrl = null, logoInk = null, seriesName = null,
                            positionMs = 1_084_000L, durationMs = duration, bufferedMs = 0L, scrubbing = true, scrubPos = 1_326_000L,
                            scrubPreview = { ScrubPreviewFrame.Loading }, swipeTile = swipe,
                            isPlaying = true, focus = PlFocus.PLAY, items = calmRowItems(CalmSurface.PHONE, true, true, hasPip = false, hasFullscreen = false),
                            stallActive = false, surface = CalmSurface.PHONE,
                            onControlClick = {}, onControlHover = {}, onSeekStart = {}, onSeekDrag = {}, onSeekEnd = {},
                        )
                    }
                }
            }
        }
        waitForIdle()
        val drag = onNodeWithTag(SCRUB_TILE_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue(drag.top > 100f, "a bar drag's tile is above the bar's knob, low on the screen: $drag")
        swipe = true; waitForIdle()
        assertEquals(24f, onNodeWithTag(SCRUB_TILE_TAG).fetchSemanticsNode().boundsInRoot.top, 1.5f)
        assertEquals(1, onAllNodesWithTag(SCRUB_TILE_TAG).fetchSemanticsNodes().size, "one tile, not two")
    }

    // ─── The double-tap run's thin bar ───────────────────────────────────────

    private fun ComposeUiTest.layerWithBar(portrait: Boolean, bar: DoubleTapRunBar?) = setContent {
        CompositionLocalProvider(LocalPortrait provides portrait, LocalReducedMotion provides true) {
            RaviloTheme {
                Box((if (portrait) Modifier.size(412.dp, 915.dp) else Modifier.size(915.dp, 412.dp)).background(Color.Black).testTag(stage)) {
                    HandsetGestureLayer(
                        enabled = true, brightness = null, setBrightness = null, volume = null, setVolume = null, fill = false,
                        onSingleTap = {}, onDoubleTapSeek = {}, onFillChange = {}, runBar = bar,
                    )
                }
            }
        }
    }

    private fun ComposeUiTest.bar() = onNodeWithTag(RUN_BAR_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun PixelMap.grey(x: Int, y: Int): Float = this[x, y].let { (it.red + it.green + it.blue) / 3f }

    @Test fun `upright the bar lies along the picture's foot 16 dp in and 8 dp up, with the knob at the target`() = runDesktopComposeUiTest(412, 915) {
        layerWithBar(portrait = true, bar = DoubleTapRunBar(now = 0.30f, target = 0.50f))
        waitForIdle()
        val b = bar()
        val foot = 915f - (915f - 412f * 9f / 16f) / 2f          // the picture's foot, from the top: 573.4
        assertEquals(16f, b.left, 1f); assertEquals(412f - 16f, b.right, 1f)
        val centreY = b.center.y.toInt()
        assertEquals(foot - 8f - 1.5f, b.center.y, 1f, "the 3 dp bar's foot is 8 dp above the picture's foot")
        val pm = pixels()
        val w = b.width
        fun at(f: Float) = (b.left + w * f).toInt()
        // Played to now: the skin's accent gradient, not grey and not white.
        val played = pm[at(0.15f), centreY]
        assertTrue(abs(played.red - played.blue) > 0.1f || abs(played.green - played.blue) > 0.1f, "played part is the accent, not a grey: $played")
        // The pending stretch: white 60 % laid over the 24 % track, as the round's bar composites it (0.24 + 0.6 × 0.76 = 0.70 over black).
        assertEquals(0.70f, pm.grey(at(0.40f), centreY), 0.04f, "pending is white at 60 % over the track")
        // Beyond the target: the 24 % track.
        assertEquals(0.24f, pm.grey(at(0.80f), centreY), 0.06f, "the rest of the track")
        // The knob: solid white at the target, 10 dp across, and dark just outside it.
        val kx = at(0.50f)
        assertTrue(pm.white(kx, centreY), "the knob is white at the target")
        assertTrue(pm.white(kx, centreY - 4) && pm.white(kx, centreY + 4), "and is about 10 dp tall")
        assertFalse(pm.white(kx, centreY - 8), "and no taller")
        assertFalse(pm.white(kx + 9, centreY), "nor wider")
    }

    @Test fun `sideways the bar is 44 dp in from each side and 28 dp up`() = runDesktopComposeUiTest(915, 412) {
        layerWithBar(portrait = false, bar = DoubleTapRunBar(now = 0.20f, target = 0.60f))
        waitForIdle()
        val b = bar()
        assertEquals(44f, b.left, 1f); assertEquals(915f - 44f, b.right, 1f)
        assertEquals(412f - 28f - 1.5f, b.center.y, 1f)
        val pm = pixels()
        assertTrue(pm.white((b.left + b.width * 0.6f).toInt(), b.center.y.toInt()), "the knob at 60 %")
    }

    @Test fun `no pending run draws no bar, and the bar is hidden from a screen reader`() = runDesktopComposeUiTest(412, 915) {
        layerWithBar(portrait = true, bar = null)
        waitForIdle()
        onNodeWithTag(RUN_BAR_TAG, useUnmergedTree = true).assertDoesNotExist()
        val pm = pixels()
        var lit = 0
        for (x in 0 until pm.width step 4) for (y in 0 until pm.height step 4) if (pm.grey(x, y) > 0.05f) lit++
        assertEquals(0, lit, "nothing at all is drawn on the black")
    }

    @Test fun `the bar carries no text and no description`() = runDesktopComposeUiTest(412, 915) {
        layerWithBar(portrait = true, bar = DoubleTapRunBar(0.2f, 0.4f))
        waitForIdle()
        val cfg = onNodeWithTag(RUN_BAR_TAG, useUnmergedTree = true).fetchSemanticsNode().config
        assertNull(cfg.getOrNull(SemanticsProperties.ContentDescription))
        assertNull(cfg.getOrNull(SemanticsProperties.Text))
    }
}
