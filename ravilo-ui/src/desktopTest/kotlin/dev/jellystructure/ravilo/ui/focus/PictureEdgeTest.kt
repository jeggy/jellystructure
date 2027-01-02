package dev.jellystructure.ravilo.ui.focus

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.components.PictureBand
import dev.jellystructure.ravilo.ui.theme.AuroraColors
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import dev.jellystructure.ravilo.ui.theme.GraphiteColors
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.MidnightColors
import dev.jellystructure.ravilo.ui.theme.NoirColors
import dev.jellystructure.ravilo.ui.theme.RaviloColors
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11706 (DEB-11324, FR-7, amended 2026-12-29) — a picture's line takes `ringDeep` on light artwork: the pure decision, the token's contrast, the band read
 * and the one-read-per-bitmap rule.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class PictureEdgeTest {
    private val themes: Map<String, RaviloColors> = mapOf("aurora" to AuroraColors, "midnight" to MidnightColors, "noir" to NoirColors, "graphite" to GraphiteColors)
    private val nearWhite = Color(0xFFEBE7DD)
    private val nearBlack = Color(0xFF0B0B0F)

    private class Flat(private val color: Color) : Painter() {
        override val intrinsicSize: Size = Size.Unspecified
        override fun DrawScope.onDraw() = drawRect(color)
    }

    @Test fun `a near-white band takes ringDeep in every theme`() {
        for ((name, c) in themes) assertEquals(c.ringDeep, PictureEdge.pick(c.focusRing, c.ringDeep, nearWhite.luminance()), name)
    }

    @Test fun `a near-black band keeps focusRing in every theme`() {
        for ((name, c) in themes) assertEquals(c.focusRing, PictureEdge.pick(c.focusRing, c.ringDeep, nearBlack.luminance()), name)
    }

    @Test fun `a mid-tone band takes whichever contrasts more, leaning to ringDeep`() {
        for ((name, c) in themes) for (l in listOf(0.2f, 0.3f, 0.45f)) {
            val ring = PictureEdge.contrast(c.focusRing.luminance(), l)
            val deep = PictureEdge.contrast(c.ringDeep.luminance(), l)
            val expected = if (ring >= PictureEdge.MIN_CONTRAST) c.focusRing else if (deep * PictureEdge.DEEP_BIAS > ring) c.ringDeep else c.focusRing
            assertEquals(expected, PictureEdge.pick(c.focusRing, c.ringDeep, l), "$name at $l")
        }
    }

    /** DEB-12101 — a beige and a pale misty poster read a few hundredths under the old swap point (0.355 in noir) on the TV and kept the amber. */
    @Test fun `a mid-light band takes ringDeep in noir and midnight`() {
        for (name in listOf("noir", "midnight")) for (l in listOf(0.30f, 0.34f, 0.37f)) {
            val c = themes.getValue(name)
            assertEquals(c.ringDeep, PictureEdge.pick(c.focusRing, c.ringDeep, l), "$name at $l")
        }
    }

    @Test fun `a band the ring reaches 3 to 1 on keeps focusRing`() {
        for ((name, c) in themes) for (l in listOf(0.0f, 0.02f, 0.05f)) {
            assertEquals(c.focusRing, PictureEdge.pick(c.focusRing, c.ringDeep, l), "$name at $l")
        }
    }

    @Test fun `no reading is focusRing`() {
        for ((name, c) in themes) assertEquals(c.focusRing, PictureEdge.pick(c.focusRing, c.ringDeep, null), name)
    }

    @Test fun `every theme's ringDeep is at least 3 to 1 on near-white`() {
        for ((name, c) in themes) {
            val ratio = PictureEdge.contrast(c.ringDeep.luminance(), nearWhite.luminance())
            assertTrue(ratio >= 3f, "$name ringDeep is $ratio : 1 on #ebe7dd")
        }
    }

    @Test fun `daylight keeps its ring because its ringDeep is its ring`() {
        assertEquals(DaylightColors.focusRing, DaylightColors.ringDeep)
    }

    @Test fun `the band reads the outer ring of pixels and not the middle`() {
        val side = 8
        val px = IntArray(side * side) { 0xFF000000.toInt() }
        for (y in 2 until side - 2) for (x in 2 until side - 2) px[y * side + x] = 0xFFFFFFFF.toInt()   // white middle, black band
        assertEquals(0f, PictureBand.luminance(px, side, band = 2)!!, 0.001f)
        for (i in px.indices) px[i] = 0xFFFFFFFF.toInt()
        assertEquals(1f, PictureBand.luminance(px, side, band = 2)!!, 0.001f)
    }

    @Test fun `a clear picture has no band to read`() {
        assertNull(PictureBand.luminance(IntArray(64) { 0x00FFFFFF }, 8, 2))
    }

    @Test fun `a drawn near-white picture reads light and a near-black one reads dark`() {
        assertTrue(PictureBand.luminance(Flat(nearWhite))!! > 0.7f)
        assertTrue(PictureBand.luminance(Flat(nearBlack))!! < 0.05f)
    }

    @Test fun `a picture of several bitmaps follows the mean of its panels`() {
        val probe = PictureEdgeProbe(enabled = true)
        probe.record(0, 1f); probe.record(1, 0f)
        assertEquals(0.5f, probe.band!!, 0.001f)
        probe.record(1, null)
        assertEquals(1f, probe.band!!, 0.001f)
    }

    @Test fun `a probe that is off reads nothing`() {
        val probe = PictureEdgeProbe(enabled = false)
        probe.onLoaded(Flat(nearWhite))
        assertNull(probe.band)
        assertEquals(0, probe.reads)
    }

    private val tag = "stage"
    private val page = Color(0xFF202020)
    private val ring = Color(0xFF8E82FF)
    private val deep = Color(0xFF6B5CFF)

    private fun near(a: Color, b: Color, tol: Float = 0.03f) = abs(a.red - b.red) < tol && abs(a.green - b.green) < tol && abs(a.blue - b.blue) < tol

    private fun androidx.compose.ui.test.ComposeUiTest.lineColor(probe: PictureEdgeProbe, focused: () -> Boolean): Color {
        setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                Box(Modifier.testTag(tag).size(100.dp).background(page), contentAlignment = Alignment.Center) {
                    val p = rememberFocusPicture(focused(), RectangleShape, ring, deep = deep, probe = probe)
                    Box(Modifier.size(40.dp).then(p.modifier).background(nearWhite))
                }
            }
        }
        mainClock.advanceTimeByFrame()
        val pm = onNodeWithTag(tag).captureToImage().toPixelMap()
        return pm[(pm.width / 2f + 21.5f * (pm.width / 100f)).toInt(), pm.height / 2]   // the line's outer side
    }

    @Test fun `with no reading yet the line is focusRing, and after a light read it is ringDeep`() = runComposeUiTest {
        val probe = PictureEdgeProbe(enabled = true)
        var focused by mutableStateOf(true)
        assertTrue(near(lineColor(probe) { focused }, ring), "before the bitmap has loaded")
        probe.onLoaded(Flat(nearWhite))
        mainClock.advanceTimeByFrame()
        val pm = onNodeWithTag(tag).captureToImage().toPixelMap()
        val c = pm[(pm.width / 2f + 21.5f * (pm.width / 100f)).toInt(), pm.height / 2]
        assertTrue(near(c, deep), "after a near-white read, was $c")
    }

    @Test fun `the probe runs once per bitmap and not per focus move`() = runComposeUiTest {
        val probe = PictureEdgeProbe(enabled = true)
        var focused by mutableStateOf(false)
        lineColor(probe) { focused }
        probe.onLoaded(Flat(nearWhite))
        repeat(5) { focused = !focused; mainClock.advanceTimeByFrame() }
        assertEquals(1, probe.reads)
    }

    @Test fun `a dark poster looks as it ships`() = runComposeUiTest {
        val probe = PictureEdgeProbe(enabled = true)
        var focused by mutableStateOf(true)
        lineColor(probe) { focused }
        probe.onLoaded(Flat(nearBlack))
        mainClock.advanceTimeByFrame()
        val pm = onNodeWithTag(tag).captureToImage().toPixelMap()
        assertTrue(near(pm[(pm.width / 2f + 21.5f * (pm.width / 100f)).toInt(), pm.height / 2], ring))
    }
}
