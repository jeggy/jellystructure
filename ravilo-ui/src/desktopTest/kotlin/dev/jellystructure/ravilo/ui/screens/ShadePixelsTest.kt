package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.components.detailFloorStops
import dev.jellystructure.ravilo.ui.components.rememberHeroScrims
import dev.jellystructure.ravilo.ui.theme.LocalRaviloColors
import dev.jellystructure.ravilo.ui.theme.LocalRaviloTheme
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.ravilo.ui.theme.ThemeId
import dev.jellystructure.ravilo.ui.theme.orderedStops
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-11932 (FR-3 of a-shade-is-proven-by-what-it-draws.md) — every full-width shade Ravilo draws over a picture, drawn alone over plain white at the TV's
 * 960 × 540 dp and read back from the pixels. A gradient whose stops reach Skia in the wrong order is not an error anywhere, it is a different picture (DEB-11934:
 * a soft shelf drawn as a flat 82 % slab with a hard edge, shipped in v1.89), and no table test can see it.
 *
 * No hard edge: along a column and a row through the shade, no two pixels 1 dp apart differ by more than [MAX_STEP] of 255 on the grey level. The steepest ramp
 * any spec asks for today, aurora's shelf from 210 to 180 dp, is about 1.5 levels per dp; DEB-11934's bug was a step of about 209 in one row. A shade whose spec
 * draws an edge on purpose names the row in `edgeRows` and the check skips it; none does today.
 */
@OptIn(ExperimentalTestApi::class)
class ShadePixelsTest {
    private val tag = "shade"
    private val w = 960
    private val h = 540

    /** [shade] in a [w] × [h] dp box over [backdrop], the way the player lays it out. */
    private fun androidx.compose.ui.test.ComposeUiTest.draw(backdrop: Color = Color.White, shade: @Composable BoxScope.() -> Unit): PixelMap {
        setContent { Box(Modifier.testTag(tag).size(w.dp, h.dp).background(backdrop), content = shade) }
        return onNodeWithTag(tag).captureToImage().toPixelMap()
    }

    private fun grey(c: Color) = (c.red + c.green + c.blue) / 3f * 255f

    /** The largest grey-level step between two pixels one dp apart along the lines through [xs] (columns) and [ys] (rows), skipping the rows in [edgeRows]. */
    private fun steepestStep(px: PixelMap, edgeRows: Set<Int> = emptySet()): Float {
        val scale = px.width / w
        var worst = 0f
        for (fx in listOf(0.1f, 0.5f, 0.9f)) {
            val x = (px.width * fx).toInt()
            for (y in 0 until px.height - scale step scale) {
                if (y / scale in edgeRows) continue
                worst = maxOf(worst, abs(grey(px[x, y]) - grey(px[x, y + scale])))
            }
        }
        for (fy in listOf(0.1f, 0.5f, 0.9f)) {
            val y = (px.height * fy).toInt()
            for (x in 0 until px.width - scale step scale) worst = maxOf(worst, abs(grey(px[x, y]) - grey(px[x + scale, y])))
        }
        return worst
    }

    private fun assertSoft(name: String, px: PixelMap, edgeRows: Set<Int> = emptySet()) {
        val step = steepestStep(px, edgeRows)
        assertTrue(step <= MAX_STEP, "$name: two pixels 1 dp apart differ by $step of 255, more than $MAX_STEP — a hard edge")
    }

    private fun alphaOverWhite(px: PixelMap, fromTopDp: Int): Float = 1f - px[px.width / 2, (fromTopDp * (px.width / w)).coerceIn(0, px.height - 1)].red

    // ── the new player (PlayerCalmChrome.kt) ──

    @Test fun `the new player's top shade has no hard edge`() = runComposeUiTest {
        assertSoft("calm top shade", draw { Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(CALM_TOP_SHADE_DP.dp).background(calmTopShade())) })
    }

    @Test fun `the new player's shelf, in every theme, has no hard edge and holds FR-24's values at 300 dp, 117 dp and the foot`() = runComposeUiTest {
        for (theme in ThemeId.entries) {
            val px = draw { Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(CALM_SHELF_DP.dp).background(calmShelfBrush(theme))) }
            assertSoft("calm shelf, $theme", px)
            fun above(foot: Float) = alphaOverWhite(px, (h - foot).toInt())
            assertTrue(abs(above(CALM_SHELF_DP - 2f) - 0f) <= 0.02f, "$theme: the shelf is clear at its top (300 dp above the foot), was ${above(CALM_SHELF_DP - 2f)}")
            assertTrue(abs(above(CALM_SHELF_TOP_DP) - calmShelfAlphaAt(theme, CALM_SHELF_TOP_DP)) <= 0.02f, "$theme: at 117 dp the shelf is ${calmShelfAlphaAt(theme, CALM_SHELF_TOP_DP)}, was ${above(CALM_SHELF_TOP_DP)}")
            assertTrue(abs(above(1f) - 0.82f) <= 0.02f, "$theme: at the foot the shelf is 0.82, was ${above(1f)}")
        }
    }

    @Test fun `the new player's pause wash has no hard edge`() = runComposeUiTest {
        assertSoft("calm pause wash", draw { Box(Modifier.fillMaxSize().drawBehind { drawCalmWash() }) })
    }

    // ── the handset player (PlayerHandsetChrome.kt) ──

    @Test fun `the handset player's top and bottom shades have no hard edge`() = runComposeUiTest {
        assertSoft("handset top shade", draw { Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(HANDSET_TOP_SHADE_DP.dp).background(handsetTopShade())) })
        assertSoft("handset bottom shade", draw { Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(HANDSET_BOTTOM_SHADE_DP.dp).background(handsetBottomShade())) })
    }

    // ── the old player (PlayerScreen.kt) ──

    @Test fun `the old player's dim is flat at every strength it draws`() = runComposeUiTest {
        for (alpha in listOf(0.34f, 0.38f, 0.50f, 0.55f, RaviloMotion.CALM_PAGE_DIM, RaviloMotion.CALM_PAGE_PANEL_DIM)) {
            val px = draw { PlayerDim(alpha) }
            assertSoft("player dim $alpha", px)
            assertTrue(abs(alphaOverWhite(px, h / 2) - alpha) <= 0.02f, "the dim at $alpha drew ${alphaOverWhite(px, h / 2)}")
        }
    }

    @Test fun `the old player's episode rail shade has no hard edge and holds its stops`() = runComposeUiTest {
        val railDp = 260
        val px = draw { Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(railDp.dp).background(episodeRailShade())) }
        assertSoft("episode rail shade", px)
        assertTrue(alphaOverWhite(px, h - railDp + 2) < 0.05f, "the rail's shade is clear at its top, was ${alphaOverWhite(px, h - railDp + 2)}")
        assertTrue(abs(alphaOverWhite(px, h - railDp + (0.28f * railDp).toInt()) - 0.72f) <= 0.02f, "72 % at 28 % of the rail, was ${alphaOverWhite(px, h - railDp + (0.28f * railDp).toInt())}")
        assertTrue(abs(alphaOverWhite(px, h - 1) - 0.97f) <= 0.02f, "97 % at the foot, was ${alphaOverWhite(px, h - 1)}")
    }

    // ── the hero and detail scrims (HeroScrims.kt), light and dark ──

    /** Over white and over black: a light theme's page colour is nearly white, so over white it would read as nothing. */
    @Test fun `the hero and detail scrims have no hard edge, in a dark and a light theme`() = runComposeUiTest {
        for (theme in listOf(ThemeId.AURORA, ThemeId.NOIR, ThemeId.DAYLIGHT)) {
            for (backdrop in listOf(Color.White, Color.Black)) {
                fun scrims(name: String, heightDp: Int? = null, pick: (dev.jellystructure.ravilo.ui.components.HeroScrims) -> Brush) {
                    val px = draw(backdrop) {
                        CompositionLocalProvider(LocalRaviloColors provides theme.colors(), LocalRaviloTheme provides theme) {
                            val s = rememberHeroScrims()
                            Box(Modifier.let { if (heightDp == null) it.fillMaxSize() else it.fillMaxWidth().height(heightDp.dp) }.background(pick(s)))
                        }
                    }
                    assertSoft("$name, $theme over $backdrop", px)
                }
                scrims("home tint") { it.tint }
                scrims("detail tint") { it.detailTint }
                scrims("home floor") { it.homeFloor }
                scrims("detail floor") { it.detailFloor }
                scrims("head", heightDp = RaviloDimens.appBarHeight.value.toInt() + 40) { it.head }
                // The compact light floor raised at the text block's top (DEB-5901): a ramp to 80 % page colour by that fraction, then held.
                for (top in listOf(0.4f, 0.6f)) {
                    val px = draw(backdrop) {
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(colorStops = orderedStops(detailFloorStops(theme.colors().background, top)))))
                    }
                    assertSoft("compact detail floor at $top, $theme over $backdrop", px)
                }
            }
        }
    }

    @Test fun `the table of ordered stops is the list sorted and clamped`() {
        val a = Color.Red
        val b = Color.Blue
        assertEquals(listOf(0f to a, 0.5f to b, 1f to a), orderedStops(listOf(1f to a, 0.5f to b, 0f to a)).toList())
        assertEquals(listOf(0f to a, 1f to b), orderedStops(listOf(1.4f to b, -0.2f to a)).toList())
        assertEquals(listOf(0.5f to a, 0.5f to b), orderedStops(listOf(0.5f to a, 0.5f to b)).toList(), "equal positions keep their order")
    }

    private companion object {
        const val MAX_STEP = 8f
    }
}
