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
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.theme.AuroraColors
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalRaviloColors
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * DEB-11329 (FR-7) — a poster tile on the TV layout, focused versus at rest: it grows 1.10, draws one 3 dp line in `focusRing` flush inside its own bounds,
 * and draws nothing outside the grown bounds (no glow, no ring). The stage is the tile's 155 x 232 dp poster with a 40 dp margin on the page's colour.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class TilePictureFocusTest {
    private val tag = "stage"
    private val margin = 40
    private val colors = AuroraColors

    private fun androidx.compose.ui.test.ComposeUiTest.stage(fr: FocusRequester, family: LayoutFamily = LayoutFamily.TV, growOriginX: Float = 0.5f) = setContent {
        CompositionLocalProvider(LocalRaviloColors provides colors, LocalLayoutFamily provides family, LocalReducedMotion provides true) {
            Box(Modifier.testTag(tag).background(colors.background).padding(margin.dp)) {
                Tile(title = "T", posterUrl = null, focusRequester = fr, growOriginX = growOriginX)
            }
        }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.pixels(): PixelMap = onNodeWithTag(tag).captureToImage().toPixelMap()

    /** The pixel at [x] dp across and [y] dp down from the stage's top-left. */
    private fun PixelMap.at(x: Float, y: Float): Color { val d = width / (155f + 2 * margin); return this[(x * d).toInt(), (y * d).toInt()] }

    private fun near(a: Color, b: Color, tol: Float = 0.03f) = abs(a.red - b.red) < tol && abs(a.green - b.green) < tol && abs(a.blue - b.blue) < tol

    private fun androidx.compose.ui.test.ComposeUiTest.focusIt(fr: FocusRequester) {
        runOnIdle { fr.requestFocus() }
        mainClock.advanceTimeBy(RaviloMotion.CALM_FOCUS_MS + 50L)
        waitForIdle()
    }

    @Test fun `at rest the tile draws no line and nothing outside its bounds`() = runComposeUiTest {
        stage(FocusRequester())
        val pm = pixels(); val midY = margin + 116f
        assertTrue(!near(pm.at(margin + 1.5f, midY), colors.focusRing), "no line on the poster's edge")
        assertTrue(near(pm.at(margin - 4f, midY), colors.background), "nothing outside it at rest")
    }

    @Test fun `in focus it is 1_10 grown with one 3 dp focusRing line inside the grown bounds and nothing outside`() = runComposeUiTest {
        val fr = FocusRequester()
        stage(fr)
        focusIt(fr)
        val pm = pixels(); val midY = margin + 116f
        // 155 dp x 1.10 grows 7.75 dp each side from the centre: the grown edge is at 32.25 dp, the line covers 32.25 .. 35.25.
        assertTrue(near(pm.at(margin - 6f, midY), colors.focusRing), "the line sits on the grown edge, was ${pm.at(margin - 6f, midY)}")
        assertTrue(near(pm.at(margin - 5.5f, midY), colors.focusRing), "…3 dp wide, was ${pm.at(margin - 5.5f, midY)}")
        assertTrue(!near(pm.at(margin - 4f, midY), colors.focusRing), "…and no wider")
        // Outside the grown bounds: the page. The old glow reached 24 dp past the edge, the old ring sat on it.
        for (dx in listOf(8.5f, 10f, 14f, 20f, 30f)) assertTrue(near(pm.at(margin - dx, midY), colors.background), "$dx dp left of the poster is the page, was ${pm.at(margin - dx, midY)}")
        for (dx in listOf(8.5f, 10f, 14f, 20f)) assertTrue(near(pm.at(margin + 155f + dx, midY), colors.background), "$dx dp right of the poster is the page")
        // 232 dp x 1.10 grows 11.6 dp up and down: a point above that is the page.
        for (dy in listOf(12.5f, 16f, 24f)) assertTrue(near(pm.at(margin + 77f, margin - dy), colors.background), "$dy dp above the poster is the page")
    }

    @Test fun `the first column grows away from the gutter`() = runComposeUiTest {
        val fr = FocusRequester()
        stage(fr, growOriginX = 0f)
        focusIt(fr)
        val pm = pixels(); val midY = margin + 116f
        assertTrue(near(pm.at(margin - 1f, midY), colors.background), "nothing past the left edge, was ${pm.at(margin - 1f, midY)}")
        assertTrue(near(pm.at(margin + 1.5f, midY), colors.focusRing), "the line is on the unmoved left edge")
        assertTrue(near(pm.at(margin + 155f + 14f, midY), colors.focusRing), "the right edge grew 15.5 dp")
    }
}
