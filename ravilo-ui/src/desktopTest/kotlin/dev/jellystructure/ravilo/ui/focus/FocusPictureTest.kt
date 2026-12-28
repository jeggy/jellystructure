package dev.jellystructure.ravilo.ui.focus

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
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
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-11329 (FR-7) — a picture in focus: grown 1.10 over [RaviloMotion.CALM_FOCUS_MS], with one 3 dp line in the edge colour flush inside the grown picture
 * and nothing outside it. The stage is 100 dp, the picture 40 dp at its centre, the page `#202020`, the picture `#404040`, the edge pure red.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class FocusPictureTest {
    private val tag = "stage"
    private val page = Color(0xFF202020)
    private val picture = Color(0xFF404040)
    private val edge = Color(0xFFFF0000)

    private fun androidx.compose.ui.test.ComposeUiTest.stage(
        reduced: Boolean, focused: () -> Boolean, grow: Float = GROW_PICTURE, originX: Float = 0.5f, glow: Boolean = false,
    ) = setContent {
        CompositionLocalProvider(LocalReducedMotion provides reduced) {
            Box(Modifier.testTag(tag).size(100.dp).background(page), contentAlignment = Alignment.Center) {
                val p = rememberFocusPicture(
                    focused(), RectangleShape, edge, grow, originX,
                    glow = if (glow) 24.dp else 0.dp, glowColor = Color.Green,
                )
                Box(Modifier.size(40.dp).then(p.modifier).background(picture))
            }
        }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.pixels(): PixelMap = onNodeWithTag(tag).captureToImage().toPixelMap()

    /** The pixel [dx] dp right of the stage's centre, on its middle row. */
    private fun PixelMap.at(dx: Float): Color = this[(width / 2f + dx * (width / 100f)).toInt(), height / 2]

    private fun near(a: Color, b: Color, tol: Float = 0.03f) = abs(a.red - b.red) < tol && abs(a.green - b.green) < tol && abs(a.blue - b.blue) < tol

    @Test fun `at rest the picture is its own size with no line`() = runComposeUiTest {
        stage(reduced = true, focused = { false })
        mainClock.advanceTimeByFrame()
        val pm = pixels()
        assertTrue(near(pm.at(19f), picture), "the picture's own edge is its fill, was ${pm.at(19f)}")
        assertTrue(near(pm.at(0f), picture))
        assertTrue(near(pm.at(21f), page), "nothing past the picture, was ${pm.at(21f)}")
    }

    @Test fun `in focus it grows 1_10 and one 3 dp line sits flush inside the grown edge`() = runComposeUiTest {
        stage(reduced = true, focused = { true })
        mainClock.advanceTimeByFrame()
        val pm = pixels()
        // 40 dp x 1.10 = 44 dp: the grown edge is 22 dp from the centre, the line is 3 dp wide, so it covers 19..22.
        assertTrue(near(pm.at(21.5f), edge), "the line's outer side, was ${pm.at(21.5f)}")
        assertTrue(near(pm.at(19.5f), edge), "the line's inner side, was ${pm.at(19.5f)}")
        assertTrue(near(pm.at(18.5f), picture), "inside the line is the picture, was ${pm.at(18.5f)}")
        assertTrue(near(pm.at(0f), picture))
        // No gap, no glow, nothing outside the picture.
        for (dx in listOf(22.5f, 23.5f, 25f, 30f, 40f)) assertTrue(near(pm.at(dx), page), "$dx dp from the centre is the page, was ${pm.at(dx)}")
        for (dx in listOf(-22.5f, -23.5f, -25f, -30f)) assertTrue(near(pm.at(dx), page), "$dx dp from the centre is the page, was ${pm.at(dx)}")
    }

    @Test fun `no glow is drawn under the picture on the TV`() = runComposeUiTest {
        stage(reduced = true, focused = { true }, glow = false)
        mainClock.advanceTimeByFrame()
        val pm = pixels()
        for (dx in listOf(23f, 26f, 30f)) assertTrue(near(pm.at(dx), page), "$dx dp from the centre has no shadow, was ${pm.at(dx)}")
    }

    @Test fun `a picture at the gutter grows away from it`() = runComposeUiTest {
        stage(reduced = true, focused = { true }, originX = 0f)
        mainClock.advanceTimeByFrame()
        val pm = pixels()
        // The picture's left edge is 20 dp left of the centre and stays there; its right edge moves out by 4 dp, to 24.
        assertTrue(near(pm.at(-19.5f), edge), "the line is on the unmoved left edge, was ${pm.at(-19.5f)}")
        assertTrue(near(pm.at(-20.5f), page), "nothing grew past the left edge, was ${pm.at(-20.5f)}")
        assertTrue(near(pm.at(23.5f), edge), "the right edge grew 4 dp, was ${pm.at(23.5f)}")
        assertTrue(near(pm.at(25f), page))
    }

    @Test fun `the line and the growth ease over 150 ms, and reduced motion is at its end in the first frame`() = runComposeUiTest {
        var focused by mutableStateOf(false)
        mainClock.autoAdvance = false
        stage(reduced = false, focused = { focused })
        mainClock.advanceTimeByFrame()
        focused = true
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeBy(30)
        assertTrue(!near(pixels().at(21.5f), edge), "30 ms in the line is not at full yet")
        mainClock.advanceTimeBy(RaviloMotion.CALM_FOCUS_MS.toLong())
        assertTrue(near(pixels().at(21.5f), edge), "after 150 ms it is")
        focused = false
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeBy(RaviloMotion.CALM_FOCUS_MS.toLong() + 20)
        assertTrue(near(pixels().at(21.5f), page), "and gone again, in both directions")
    }

    @Test fun `the first frame under reduced motion is the end value both ways`() = runComposeUiTest {
        var focused by mutableStateOf(false)
        mainClock.autoAdvance = false
        stage(reduced = true, focused = { focused })
        mainClock.advanceTimeByFrame()
        focused = true
        mainClock.advanceTimeByFrame()
        assertTrue(near(pixels().at(21.5f), edge), "the line is whole in the first frame")
        focused = false
        mainClock.advanceTimeByFrame()
        assertTrue(near(pixels().at(21.5f), page), "and gone in the first frame")
    }

    @Test fun `a rounded picture keeps its line on its own corner radius`() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                Box(Modifier.testTag(tag).size(100.dp).background(page), contentAlignment = Alignment.Center) {
                    val p = rememberFocusPicture(true, RoundedCornerShape(10.dp), edge, 1f)
                    Box(Modifier.size(40.dp).then(p.modifier).background(picture))
                }
            }
        }
        mainClock.advanceTimeByFrame()
        val pm = pixels(); val d = pm.width / 100f
        // The corner pixel of the 40 dp box is outside a 10 dp radius: the page, not the line.
        assertTrue(near(pm[(30.2f * d).toInt(), (30.2f * d).toInt()], page), "the corner is cut, was ${pm[(30.2f * d).toInt(), (30.2f * d).toInt()]}")
        assertTrue(near(pm.at(19.5f), edge), "the straight side carries the line")
    }

    @Test fun `gutterOriginX anchors the first stop left and the last right`() {
        assertEquals(0f, gutterOriginX(0, 6)); assertEquals(1f, gutterOriginX(5, 6))
        assertEquals(0.5f, gutterOriginX(2, 6)); assertEquals(0.5f, gutterOriginX(0, 1))
    }
}
