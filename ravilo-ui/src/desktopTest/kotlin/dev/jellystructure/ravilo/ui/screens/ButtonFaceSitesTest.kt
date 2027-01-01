package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.components.AppsPill
import dev.jellystructure.ravilo.ui.components.TrailerOverlay
import dev.jellystructure.ravilo.ui.focus.LocalFocusVisible
import dev.jellystructure.ravilo.ui.theme.AuroraColors
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalRaviloColors
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloColors
import dev.jellystructure.shared.tv.TvTrailer
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * DEB-12067 (DEB-12066, FR-15 of one-focus-look-on-the-tv-white-face-no-ring.md) — the buttons drawn outside `RaviloButton` take the theme's `text` face in
 * focus on the TV layout, read from the pixels in aurora: the person page's *More* and *Close*, the trailer's *Close* and the bar's Apps pill. The update toast
 * and the install card mount only on the web, so the source scan in `FocusLookSourceScanTest` pins theirs.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class ButtonFaceSitesTest {
    private val colors: RaviloColors = AuroraColors

    private fun near(a: Color, b: Color) = abs(a.red - b.red) < 0.05f && abs(a.green - b.green) < 0.05f && abs(a.blue - b.blue) < 0.05f

    private fun ComposeUiTest.tv(content: @Composable () -> Unit) = setContent {
        CompositionLocalProvider(
            LocalRaviloColors provides colors, LocalLayoutFamily provides LayoutFamily.TV, LocalReducedMotion provides true, LocalFocusVisible provides true,
            LocalUriHandler provides object : UriHandler { override fun openUri(uri: String) {} },
        ) { Box(Modifier.fillMaxSize().padding(24.dp)) { content() } }
    }

    /** How many pixels of the whole picture are within tolerance of [c]. */
    private fun ComposeUiTest.count(c: Color): Int {
        val pm = onRoot().captureToImage().toPixelMap()
        var n = 0
        for (y in 0 until pm.height) for (x in 0 until pm.width) if (near(pm[x, y], c)) n++
        return n
    }

    private fun ComposeUiTest.assertFace(what: String, min: Int) {
        val text = count(colors.text); val ring = count(colors.focusRing)
        assertTrue(text > min, "$what: the face is the theme's text (found $text pixels, wanted more than $min)")
        assertTrue(ring < text / 10, "$what: and not focusRing (found $ring pixels of it)")
    }

    @Test fun `the person page's More is the text face in focus`() = runComposeUiTest {
        val fr = FocusRequester()
        tv { PersonMoreButton(fr, 2f, {}, {}, {}) }
        waitForIdle()
        runOnIdle { fr.requestFocus() }; waitForIdle()
        onNodeWithTag(PERSON_MORE_TAG).assertExists()
        assertFace("More", 300)
    }

    @Test fun `the person panel's Close is the text face in focus`() = runComposeUiTest {
        tv { PersonProfilePanel("Someone", null, null, onClose = {}) }
        waitForIdle(); runOnIdle { }; waitForIdle()
        onNodeWithTag(PERSON_PANEL_CLOSE_TAG).assertExists()
        assertFace("Close", 300)
    }

    @Test fun `the trailer's Close is the text face in focus`() = runComposeUiTest {
        tv { TrailerOverlay(TvTrailer("youtube", "abc"), "A title", onClose = {}) }
        waitForIdle()
        assertFace("Trailer Close", 300)
    }

    @Test fun `the bar's Apps pill is the text face in focus`() = runComposeUiTest {
        val fr = FocusRequester()
        tv { AppsPill(fr, {}, {}, {}, {}) }
        waitForIdle()
        runOnIdle { fr.requestFocus() }; waitForIdle()
        assertFace("Apps pill", 300)
    }
}
