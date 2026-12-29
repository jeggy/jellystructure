package dev.jellystructure.ravilo.ui.focus

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-11327 (FR-1) — the shared face: it fills white and grows over [RaviloMotion.CALM_FOCUS_MS] on [RaviloMotion.EASE], in both directions, reaches its end
 * value in the first frame under reduced motion, and draws nothing where focus is not drawn (the caller's `focused` is false).
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class FocusFaceTest {
    private val tag = "stage"

    /** The red channel at the stage's centre (the face: black at rest, white in focus) and 30 dp right of it (only a face grown to 2x reaches there). */
    private fun androidx.compose.ui.test.ComposeUiTest.centre(): Float = sample(0f)
    private fun androidx.compose.ui.test.ComposeUiTest.grown(): Float = sample(30f)
    private fun androidx.compose.ui.test.ComposeUiTest.sample(dx: Float): Float =
        onNodeWithTag(tag).captureToImage().toPixelMap().let { pm ->
            val density = pm.width / 100f
            pm[(50f * density + dx * density).toInt(), pm.height / 2].red
        }

    private fun androidx.compose.ui.test.ComposeUiTest.stage(reduced: Boolean, focused: () -> Boolean, shadow: Boolean = false) = setContent {
        CompositionLocalProvider(LocalReducedMotion provides reduced) {
            Box(Modifier.testTag(tag).size(100.dp).background(Color(0xFF202020)), contentAlignment = Alignment.Center) {
                val face = rememberFocusFace(focused(), RectangleShape, Color.Black, Color.White, grow = 2f, shadow = if (shadow) 12.dp else 0.dp)
                Box(face.modifier.size(40.dp))
            }
        }
    }

    @Test fun `the face fills and grows over 150 ms, and fades back the same way`() = runComposeUiTest {
        var focused by mutableStateOf(false)
        mainClock.autoAdvance = false
        stage(reduced = false, focused = { focused })
        mainClock.advanceTimeByFrame()
        assertEquals(0f, centre(), 0.01f)
        assertEquals(0.125f, grown(), 0.01f)                 // the stage's own grey: nothing grown yet

        focused = true
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeBy(40)
        val early = centre()
        assertTrue(early > 0.02f && early < 0.98f, "an early frame is between the ends, was $early")
        mainClock.advanceTimeBy(RaviloMotion.CALM_FOCUS_MS.toLong())
        assertEquals(1f, centre(), 0.01f)
        assertEquals(1f, grown(), 0.01f)                     // grown to 2x: 80 dp wide, so 30 dp from the centre is on the face

        focused = false
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeBy(40)
        val back = centre()
        assertTrue(back > 0.02f && back < 0.98f, "the way back is eased too, was $back")
        mainClock.advanceTimeBy(RaviloMotion.CALM_FOCUS_MS.toLong())
        assertEquals(0f, centre(), 0.01f)
        assertEquals(0.125f, grown(), 0.01f)
    }

    @Test fun `it is not at its end 100 ms in, and is there at 150 ms`() = runComposeUiTest {
        var focused by mutableStateOf(false)
        mainClock.autoAdvance = false
        stage(reduced = false, focused = { focused })
        mainClock.advanceTimeByFrame()
        focused = true
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeBy(100)
        assertTrue(grown() < 0.98f, "at 100 ms the growth has not reached the 30 dp mark")
        mainClock.advanceTimeBy(60)
        assertEquals(1f, grown(), 0.01f)
    }

    @Test fun `reduced motion jumps to the end value in the first frame, in both directions`() = runComposeUiTest {
        var focused by mutableStateOf(false)
        mainClock.autoAdvance = false
        stage(reduced = true, focused = { focused })
        mainClock.advanceTimeByFrame()
        focused = true
        mainClock.advanceTimeByFrame()
        assertEquals(1f, centre(), 0.01f)
        assertEquals(1f, grown(), 0.01f)
        focused = false
        mainClock.advanceTimeByFrame()
        assertEquals(0f, centre(), 0.01f)
        assertEquals(0.125f, grown(), 0.01f)
    }

    @Test fun `where focus is not drawn the face stays at rest`() = runComposeUiTest {
        // rememberFocusVisual is false there, so the caller hands the face `focused = false` whatever the real focus is.
        mainClock.autoAdvance = false
        stage(reduced = false, focused = { false })
        mainClock.advanceTimeBy(500)
        assertEquals(0f, centre(), 0.01f)
        assertEquals(0.125f, grown(), 0.01f)
    }

    @Test fun `the ink eases with the face and nothing recomposes while it does`() = runComposeUiTest {
        var focused by mutableStateOf(false)
        var face: FocusFace? = null
        var compositions = 0
        mainClock.autoAdvance = false
        setContent {
            val f = rememberFocusFace(focused, RectangleShape, Color.Black, Color.White)
            face = f
            compositions++
            Box(f.modifier.size(40.dp))
        }
        mainClock.advanceTimeByFrame()
        assertEquals(0f, face!!.fraction(), 0.001f)
        focused = true
        mainClock.advanceTimeByFrame()
        val applied = compositions
        mainClock.advanceTimeBy(60)
        val mid = face!!.fraction()
        assertTrue(mid > 0.05f && mid < 0.99f, "60 ms in the ink is between its ends, was $mid")
        mainClock.advanceTimeBy(RaviloMotion.CALM_FOCUS_MS.toLong())
        assertEquals(1f, face!!.fraction(), 0.001f)
        assertEquals(applied, compositions, "the fade recomposed nothing")
        focused = false
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeBy(RaviloMotion.CALM_FOCUS_MS.toLong() + 20)
        assertEquals(0f, face!!.fraction(), 0.001f)
    }

    /** FR-13 — the label's ink is one step at the 75 ms midpoint of the 150 ms, in both directions: only 0 or 1, nothing between, flipping once, near 75 ms. */
    @Test fun `the ink steps once at the 75 ms midpoint and never passes through a value between`() = runComposeUiTest {
        var focused by mutableStateOf(false)
        var face: FocusFace? = null
        mainClock.autoAdvance = false
        setContent {
            val f = rememberFocusFace(focused, RectangleShape, Color.Black, Color.White)
            face = f
            Box(f.modifier.size(40.dp))
        }
        mainClock.advanceTimeByFrame()
        assertEquals(0f, face!!.ink(), 0f)

        /**
         * Samples [ink] every 4 ms for 200 ms after [flipTo] is set; returns (time since the fill began to move, value) pairs. The animation starts a frame or
         * two after the change (the effect launches first), so the clock is the fill's own first movement and not the moment `focused` changed.
         */
        fun run(flipTo: Boolean): List<Pair<Long, Float>> {
            focused = flipTo
            val start = mainClock.currentTime
            val end = if (flipTo) 1f else 0f
            var began = -1L
            val seen = mutableListOf<Pair<Long, Float>>()
            while (mainClock.currentTime - start < 300) {
                val moving = kotlin.math.abs(face!!.fraction() - (1f - end)) > 0.002f
                if (began < 0 && moving) began = mainClock.currentTime
                if (began >= 0) seen += (mainClock.currentTime - began) to face!!.ink()
                mainClock.advanceTimeBy(4)
            }
            return seen.filter { it.first <= 200 }
        }
        for (toFocus in listOf(true, false)) {
            val seen = run(toFocus)
            val from = if (toFocus) 0f else 1f
            assertTrue(seen.all { it.second == 0f || it.second == 1f }, "the ink is only ever 0 or 1: ${seen.map { it.second }.toSet()}")
            val flips = seen.zipWithNext().filter { (a, b) -> a.second != b.second }
            assertEquals(1, flips.size, "one step, no flicker (focus=$toFocus)")
            assertEquals(from, seen.first().second, 0f)
            val at = flips.single().second.first
            assertTrue(at in 60..92, "the step is at the midpoint, 75 ms give or take a frame, was $at ms (focus=$toFocus)")
        }
    }

    @Test fun `under reduced motion the ink jumps with the face in the first frame`() = runComposeUiTest {
        var focused by mutableStateOf(false)
        var face: FocusFace? = null
        mainClock.autoAdvance = false
        setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                val f = rememberFocusFace(focused, RectangleShape, Color.Black, Color.White)
                face = f
                Box(f.modifier.size(40.dp))
            }
        }
        mainClock.advanceTimeByFrame()
        assertEquals(0f, face!!.ink(), 0f)
        focused = true
        mainClock.advanceTimeByFrame()
        assertEquals(1f, face!!.ink(), 0f)
        focused = false
        mainClock.advanceTimeByFrame()
        assertEquals(0f, face!!.ink(), 0f)
    }
}
