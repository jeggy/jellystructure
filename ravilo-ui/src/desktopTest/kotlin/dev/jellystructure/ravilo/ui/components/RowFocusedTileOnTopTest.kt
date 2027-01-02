package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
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
 * DEB-12105 (FR-7 of one-focus-look-on-the-tv-white-face-no-ring) — a row's first tile grows away from the gutter, so all of its 1.10 lands to its right. A
 * landscape tile grows 25.6 dp against the row's 16 dp gap, so 9.6 dp of it is over the next tile, which is later in the row and must not paint over it.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class RowFocusedTileOnTopTest {
    private val colors = AuroraColors

    private fun near(a: Color, b: Color, tol: Float = 0.03f) = abs(a.red - b.red) < tol && abs(a.green - b.green) < tol && abs(a.blue - b.blue) < tol

    @Test fun `the first tile's right-hand line is drawn over the second tile`() = runComposeUiTest {
        val fr = FocusRequester()
        setContent {
            CompositionLocalProvider(LocalRaviloColors provides colors, LocalLayoutFamily provides LayoutFamily.TV, LocalReducedMotion provides true) {
                Box(Modifier.fillMaxSize().background(colors.background).testTag("stage")) {
                    StaticContentRow(title = null, items = listOf(0, 1, 2), itemKey = { it }) { i, _, _ ->
                        Box(Modifier.testTag("tile$i")) {
                            Tile(title = "T$i", posterUrl = null, variant = TileVariant.LANDSCAPE, focusRequester = if (i == 0) fr else null, growOriginX = if (i == 0) 0f else 0.5f)
                        }
                    }
                }
            }
        }
        runOnIdle { fr.requestFocus() }
        mainClock.advanceTimeBy(RaviloMotion.CALM_FOCUS_MS + 50L)
        waitForIdle()
        val stage = onNodeWithTag("stage").fetchSemanticsNode()
        val first = onNodeWithTag("tile0").fetchSemanticsNode()
        val second = onNodeWithTag("tile1").fetchSemanticsNode()
        val grownRight = first.positionInRoot.x + first.size.width * 1.10f
        assertTrue(grownRight > second.positionInRoot.x + 4f, "the grown tile reaches over the second: $grownRight vs ${second.positionInRoot.x}")
        val pm = onNodeWithTag("stage").captureToImage().toPixelMap()
        val midY = (first.positionInRoot.y + first.size.height / 2f - stage.positionInRoot.y).toInt()
        val x = (grownRight - 1.5f - stage.positionInRoot.x).toInt()
        assertTrue(near(pm[x, midY], colors.focusRing), "the right-hand line at x=$x is focusRing, was ${pm[x, midY]}")
    }
}
