package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.ui.theme.AuroraColors
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * DEB-11469 (restores DEB-11330 FR-4, one-focus-look-on-the-tv-white-face-no-ring.md) — the TV's server-address frame
 * is a white face as soon as it has focus, before OK opens the keyboard.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class ServerSetupAddressFaceTest {
    @Test fun `the address frame is the focusRing face while it has focus and the field is not yet being edited`() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalLayoutFamily provides LayoutFamily.TV, LocalReducedMotion provides true) {
                ServerSetupScreen(onUrlSaved = {})   // no address: focus arrives on the address frame
            }
        }
        waitForIdle()
        val pm = onNodeWithTag(ServerSetupTags.ADDRESS).captureToImage().toPixelMap()
        // A pixel near the frame's top-right corner holds no label or text: the face colour alone.
        val c = pm[pm.width - 24, 12]
        val white = AuroraColors.focusRing
        assertTrue(
            abs(c.red - white.red) < 0.08f && abs(c.green - white.green) < 0.08f && abs(c.blue - white.blue) < 0.08f,
            "focused, before OK, the address face is the theme's focusRing colour, was $c",
        )
    }
}
