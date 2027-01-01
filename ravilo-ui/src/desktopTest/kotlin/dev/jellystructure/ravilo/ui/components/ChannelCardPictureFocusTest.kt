package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.theme.AuroraColors
import dev.jellystructure.ravilo.ui.theme.GraphiteColors
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalRaviloColors
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.MidnightColors
import dev.jellystructure.ravilo.ui.theme.NoirColors
import dev.jellystructure.ravilo.ui.theme.RaviloColors
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-11932 (FR-14, one-focus-look-on-the-tv-white-face-no-ring.md) — Home's channel card on the TV layout is a picture in focus, not a face: it keeps its brand
 * fill, grows 1.10, draws one 3 dp line flush inside its own edge and nothing outside the grown bounds. The line's shade is read off the fill, once per card.
 * The stage is the card's 224 x 94 dp with a 40 dp margin on the page's colour; the card has no name or logo so its fill is bare.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class ChannelCardPictureFocusTest {
    private val tag = "stage"
    private val margin = 40
    private val dark = "#1a1a40"
    private val darkFill = Color(0xFF1A1A40)
    private val themes: Map<String, RaviloColors> = mapOf("aurora" to AuroraColors, "midnight" to MidnightColors, "noir" to NoirColors, "graphite" to GraphiteColors)

    private fun androidx.compose.ui.test.ComposeUiTest.stage(fr: FocusRequester, brand: String?, colors: RaviloColors = AuroraColors, growOriginX: Float = 0.5f) = setContent {
        CompositionLocalProvider(LocalRaviloColors provides colors, LocalLayoutFamily provides LayoutFamily.TV, LocalReducedMotion provides true) {
            Box(Modifier.testTag(tag).background(colors.background).padding(margin.dp)) {
                ChannelCard(name = "", logoUrl = null, brandColor = brand, focusRequester = fr, growOriginX = growOriginX)
            }
        }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.pixels(): PixelMap = onNodeWithTag(tag).captureToImage().toPixelMap()

    /** The pixel at [x] dp across and [y] dp down from the stage's top-left. */
    private fun PixelMap.at(x: Float, y: Float): Color { val d = width / (224f + 2 * margin); return this[(x * d).toInt(), (y * d).toInt()] }

    private fun near(a: Color, b: Color, tol: Float = 0.03f) = abs(a.red - b.red) < tol && abs(a.green - b.green) < tol && abs(a.blue - b.blue) < tol

    private fun androidx.compose.ui.test.ComposeUiTest.focusIt(fr: FocusRequester) {
        runOnIdle { fr.requestFocus() }
        mainClock.advanceTimeBy(RaviloMotion.CALM_FOCUS_MS + 50L)
        waitForIdle()
    }

    @Test fun `focused with a dark brand fill the centre is the resting fill, the line is focusRing and the card is 1_10 grown with nothing outside`() = runComposeUiTest {
        val fr = FocusRequester()
        stage(fr, dark)
        val rest = pixels()
        assertTrue(near(rest.at(margin + 112f, margin + 47f), darkFill), "at rest the centre is the brand fill, was ${rest.at(margin + 112f, margin + 47f)}")
        assertTrue(near(rest.at(margin - 4f, margin + 47f), AuroraColors.background), "nothing outside it at rest")
        focusIt(fr)
        val pm = pixels(); val midY = margin + 47f
        assertTrue(near(pm.at(margin + 112f, midY), darkFill), "focused the centre is still the brand fill, was ${pm.at(margin + 112f, midY)}")
        // 224 dp x 1.10 grows 11.2 dp each side from the centre: the grown edge is at 28.8 dp, the line covers 28.8 .. 31.8.
        assertTrue(near(pm.at(margin - 11f, midY), AuroraColors.focusRing), "the line sits on the grown edge, was ${pm.at(margin - 11f, midY)}")
        assertTrue(near(pm.at(margin - 10f, midY), AuroraColors.focusRing), "…3 dp wide, was ${pm.at(margin - 10f, midY)}")
        assertTrue(near(pm.at(margin - 7f, midY), darkFill), "…and no wider: the fill is inside it, was ${pm.at(margin - 7f, midY)}")
        for (dx in listOf(12.5f, 16f, 24f, 34f)) assertTrue(near(pm.at(margin - dx, midY), AuroraColors.background), "$dx dp left of the card is the page, was ${pm.at(margin - dx, midY)}")
        for (dx in listOf(12.5f, 16f, 24f)) assertTrue(near(pm.at(margin + 224f + dx, midY), AuroraColors.background), "$dx dp right of the card is the page")
        // 94 dp x 1.10 grows 4.7 dp up and down.
        for (dy in listOf(5.5f, 10f, 24f)) assertTrue(near(pm.at(margin + 112f, margin - dy), AuroraColors.background), "$dy dp above the card is the page")
    }

    @Test fun `the first card grows away from the gutter`() = runComposeUiTest {
        val fr = FocusRequester()
        stage(fr, dark, growOriginX = 0f)
        focusIt(fr)
        val pm = pixels(); val midY = margin + 47f
        assertTrue(near(pm.at(margin - 1f, midY), AuroraColors.background), "nothing past the left edge, was ${pm.at(margin - 1f, midY)}")
        assertTrue(near(pm.at(margin + 1.5f, midY), AuroraColors.focusRing), "the line is on the unmoved left edge")
        assertTrue(near(pm.at(margin + 224f + 20f, midY), AuroraColors.focusRing), "the right edge grew 22.4 dp")
    }

    @Test fun `a white fill takes ringDeep in midnight and noir, and a near-black one takes focusRing, in every theme`() {
        for ((name, c) in themes) {
            assertEquals(c.focusRing, channelCardEdge("#0b0b0f", c), "$name near-black")
        }
        for (name in listOf("midnight", "noir")) {
            val c = themes.getValue(name)
            assertEquals(c.ringDeep, channelCardEdge("#FFFFFF", c), "$name white")
            assertEquals(c.ringDeep, channelCardEdge("linear-gradient(135deg,#ffffff,#f2f2f2)", c), "$name light gradient")
        }
    }

    @Test fun `a card with no brand colour reads the accent wash over card`() {
        val c = MidnightColors
        val expected = dev.jellystructure.shared.tv.ChannelButtonSpec.SOLID_WASH_ALPHA.let { a ->
            c.accent.copy(alpha = a).let { w -> w.compositeOver(c.card) }
        }
        assertTrue(abs(channelCardBand(null, c) - expected.luminance()) < 0.001f)
    }

    @Test fun `the line is decided once per card and a focus move does not decide it again`() = runComposeUiTest {
        val fr = FocusRequester()
        val before = channelCardEdgePicks
        stage(fr, dark)
        waitForIdle()
        assertEquals(before + 1, channelCardEdgePicks, "decided when the card composes")
        focusIt(fr)
        runOnIdle { fr.freeFocus() }
        mainClock.advanceTimeBy(RaviloMotion.CALM_FOCUS_MS + 50L)
        focusIt(fr)
        assertEquals(before + 1, channelCardEdgePicks, "a focus move and back decides nothing")
    }
}
