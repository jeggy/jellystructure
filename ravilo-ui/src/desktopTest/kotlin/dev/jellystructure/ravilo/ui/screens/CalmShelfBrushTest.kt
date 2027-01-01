package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.theme.ThemeId
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * DEB-11934 (DEB-11932; restores FR-24 of a-calmer-video-player-behind-an-experimental-setting.md) — the bottom shade is a shelf: clear at its top, its per-theme
 * value from 117 dp above the foot, 82 % at the foot. The brush once drew a flat 82 % slab with a hard top edge because its stops ran backwards.
 */
@OptIn(ExperimentalTestApi::class)
class CalmShelfBrushTest {
    private val tag = "calm-shelf-brush"

    @Test fun `the brush is clear at its top, follows the stops at 117 dp and is 82 percent at the foot, in every theme`() = runComposeUiTest {
        for (theme in ThemeId.entries) {
            setContent { androidx.compose.foundation.layout.Box(Modifier.testTag(tag).fillMaxWidth().height(CALM_SHELF_DP.dp).background(Color.White).background(calmShelfBrush(theme))) }
            val px = onNodeWithTag(tag).captureToImage().toPixelMap()
            val scale = px.height / CALM_SHELF_DP
            fun alphaAtHeight(h: Float): Float {
                val y = (px.height - 1 - h * scale).toInt().coerceIn(0, px.height - 1)
                return 1f - px[px.width / 2, y].red
            }
            assertTrue(alphaAtHeight(CALM_SHELF_DP - 2f) < 0.02f, "$theme: 2 dp from the top the shade is clear, was ${alphaAtHeight(CALM_SHELF_DP - 2f)}")
            for (h in listOf(240f, 180f, CALM_SHELF_TOP_DP, 77f, 25f)) {
                assertTrue(abs(alphaAtHeight(h) - calmShelfAlphaAt(theme, h)) < 0.02f, "$theme: at $h dp the shade is ${calmShelfAlphaAt(theme, h)}, was ${alphaAtHeight(h)}")
            }
            assertTrue(abs(alphaAtHeight(1f) - 0.82f) < 0.02f, "$theme: at the foot the shade is 0.82, was ${alphaAtHeight(1f)}")
        }
    }

    @Test fun `the stops run from the top of the box to its foot, ascending`() {
        for (theme in ThemeId.entries) {
            val fractions = calmShelfStops(theme).map { (h, _) -> (CALM_SHELF_DP - h) / CALM_SHELF_DP }
            assertTrue(fractions.zipWithNext().all { (a, b) -> a < b }, "$theme: stop positions ascend, were $fractions")
        }
    }
}
