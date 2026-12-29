package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * DEB-11471 (DEB-11324 FR-1) — *whatever rests on the page's gutter grows away from it*. The first theme pill of a row rests on the gutter, so in focus its
 * white face is grown 1.05 to the right only: nothing is drawn left of its resting edge. It used to grow from its centre, and the gutter clipped the 6 px
 * of growth on the left (Stue TV, Settings > Appearance).
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class ThemePillGutterTest {
    private val page = Color(0xFF202020)

    private fun pillLeft(originX: Float): Pair<Color, Color> {
        var outside = Color.Unspecified
        var inside = Color.Unspecified
        runComposeUiTest {
            val fr = FocusRequester()
            setContent {
                CompositionLocalProvider(LocalLayoutFamily provides LayoutFamily.TV, LocalReducedMotion provides true) {
                    Box(Modifier.fillMaxSize().background(page).padding(start = 40.dp, top = 20.dp)) {
                        ThemePill("aurora", active = false, focusRequester = fr, onLeft = {}, onRight = {}, onUp = null, onDown = {}, onSelect = {}, originX = originX)
                    }
                }
            }
            waitForIdle()
            runOnIdle { fr.requestFocus() }
            waitForIdle()
            val pm = onRoot().captureToImage().toPixelMap()
            val d = density.density
            // The pill is a ~40 dp row from y = 20 dp: read its vertical middle, 2 dp left of the gutter and 2 dp inside it.
            val y = ((20f + 20f) * d).toInt()
            outside = pm[((40f - 2f) * d).toInt(), y]
            inside = pm[((40f + 2f) * d).toInt(), y]
        }
        return outside to inside
    }

    @Test fun `the first pill at the gutter grows away from it, so nothing is drawn left of its edge`() {
        val (outside, inside) = pillLeft(originX = 0f)
        assertTrue(outside.red < 0.3f, "left of the gutter is the page, was $outside")
        assertTrue(inside.blue > 0.8f, "just inside the gutter is the face (focusRing, FR-13), was $inside")
    }

    @Test fun `a pill that grows from its centre reaches past the gutter, the defect this restores`() {
        val (outside, _) = pillLeft(originX = 0.5f)
        assertTrue(outside.blue > 0.8f, "a centred growth draws the face left of the resting edge, was $outside")
    }
}
