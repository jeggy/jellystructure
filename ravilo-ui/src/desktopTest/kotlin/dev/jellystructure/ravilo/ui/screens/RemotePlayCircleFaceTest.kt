package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.focus.LocalFocusVisible
import dev.jellystructure.ravilo.ui.theme.AuroraColors
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/** DEB-11424 (DEB-11324 FR-8) — the remote's play circle rests on `primaryRest` on the TV layout and turns white with a `faceInk` glyph in focus. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class RemotePlayCircleFaceTest {
    private fun near(a: Color, b: Color) = abs(a.red - b.red) < 0.06f && abs(a.green - b.green) < 0.06f && abs(a.blue - b.blue) < 0.06f

    private fun ComposeUiTest.draw(family: LayoutFamily, fr: FocusRequester) = setContent {
        CompositionLocalProvider(LocalLayoutFamily provides family, LocalReducedMotion provides true, LocalFocusVisible provides true) {
            Box(Modifier.fillMaxSize().padding(24.dp)) {
                Box(Modifier.focusRequester(fr)) { RemotePlayCircle(80.dp, 30, playing = false, buffering = false, enabled = true) {} }
            }
        }
    }

    private fun ComposeUiTest.pixels() = onNodeWithTag("remote-play-pause", useUnmergedTree = true).captureToImage().toPixelMap()

    /** Near the circle's left edge on the middle line: inside the fill, clear of the glyph. */
    private fun ComposeUiTest.fill(): Color = pixels().let { it[it.width / 10, it.height / 2] }

    private fun ComposeUiTest.darkest(): Color {
        val pm = pixels()
        var best = Color.White
        for (y in 0 until pm.height) for (x in 0 until pm.width) { val c = pm[x, y]; if (c.alpha > 0.5f && c.red + c.green + c.blue < best.red + best.green + best.blue) best = c }
        return best
    }

    @Test fun `on the TV the circle rests on primaryRest`() = runComposeUiTest {
        draw(LayoutFamily.TV, FocusRequester()); waitForIdle()
        assertTrue(near(fill(), AuroraColors.primaryRest), "rest fill ${fill()} vs ${AuroraColors.primaryRest}")
    }

    @Test fun `on the TV in focus the circle is white with a faceInk glyph`() = runComposeUiTest {
        val fr = FocusRequester()
        draw(LayoutFamily.TV, fr); waitForIdle()
        runOnIdle { fr.requestFocus() }; waitForIdle()
        assertTrue(near(fill(), AuroraColors.focusRing), "focused fill ${fill()}")
        assertTrue(near(darkest(), AuroraColors.faceInk), "focused glyph ${darkest()}")
    }

    @Test fun `on the phone the circle is text with a background glyph`() = runComposeUiTest {
        draw(LayoutFamily.PHONE, FocusRequester()); waitForIdle()
        assertTrue(near(fill(), AuroraColors.text), "phone fill ${fill()}")
        assertTrue(near(darkest(), AuroraColors.background), "phone glyph ${darkest()}")
    }
}
