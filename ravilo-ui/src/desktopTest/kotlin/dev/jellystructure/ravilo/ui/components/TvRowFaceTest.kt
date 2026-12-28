package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.screens.SIGN_OUT_RADIO_DOT
import dev.jellystructure.ravilo.ui.screens.SignOutChoiceRow
import dev.jellystructure.ravilo.ui.screens.TV_SWITCH_KNOB_OFF
import dev.jellystructure.ravilo.ui.screens.TV_SWITCH_KNOB_ON
import dev.jellystructure.ravilo.ui.screens.TV_SWITCH_OFF
import dev.jellystructure.ravilo.ui.screens.TV_SWITCH_ON
import dev.jellystructure.ravilo.ui.screens.ToggleRow
import dev.jellystructure.ravilo.ui.screens.taxoLogoPlate
import dev.jellystructure.ravilo.ui.theme.AuroraColors
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.MidnightColors
import dev.jellystructure.ravilo.ui.theme.NoirColors
import dev.jellystructure.ravilo.ui.theme.GraphiteColors
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-11330 (FR-4, FR-5, FR-8) — the TV's rows, switches, fields and the Studios plate. The radio and the switch's On and Off at rest and in focus, the caret's
 * colour, and the plate's colour by layout family.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class TvRowFaceTest {
    private val ink = AuroraColors.faceInk

    private fun ComposeUiTest.tv(content: @Composable () -> Unit) = setContent {
        CompositionLocalProvider(LocalLayoutFamily provides LayoutFamily.TV, LocalReducedMotion provides true) {
            Box(Modifier.fillMaxSize().padding(24.dp)) { content() }
        }
    }

    /** The pixels of [tag]'s picture that are not the face behind them: the darkest one (the mark on a white face), and the brightest. */
    private fun ComposeUiTest.extremes(tag: String): Pair<Color, Color> {
        val pm = onNodeWithTag(tag, useUnmergedTree = true).captureToImage().toPixelMap()
        var dark = Color.White; var bright = Color.Black
        for (y in 0 until pm.height) for (x in 0 until pm.width) {
            val c = pm[x, y]
            val l = c.red + c.green + c.blue
            if (l < dark.red + dark.green + dark.blue) dark = c
            if (l > bright.red + bright.green + bright.blue) bright = c
        }
        return dark to bright
    }

    /** The centre pixel of [tag]'s picture: a round mark's own colour, its corners being transparent. */
    private fun ComposeUiTest.centre(tag: String): Color = onNodeWithTag(tag, useUnmergedTree = true).captureToImage().toPixelMap().let { it[it.width / 2, it.height / 2] }

    private fun near(a: Color, b: Color) = abs(a.red - b.red) < 0.08f && abs(a.green - b.green) < 0.08f && abs(a.blue - b.blue) < 0.08f

    @Test fun `a chosen radio's dot is the accent at rest and faceInk in focus`() = runComposeUiTest {
        val fr = FocusRequester()
        tv { Box(Modifier.width(600.dp)) { SignOutChoiceRow("Only Ada", "sub", selected = true, focusRequester = fr, onUp = null, onDown = {}, onSelect = {}, onBack = {}) } }
        waitForIdle()
        assertTrue(near(centre(SIGN_OUT_RADIO_DOT), AuroraColors.accent), "at rest the dot is the accent, was ${centre(SIGN_OUT_RADIO_DOT)}")
        runOnIdle { fr.requestFocus() }
        waitForIdle()
        assertTrue(near(centre(SIGN_OUT_RADIO_DOT), ink), "focused the dot is faceInk, was ${centre(SIGN_OUT_RADIO_DOT)}")
    }

    @Test fun `the switch's On is a filled pill with the knob right, Off an outlined one, and in focus On is a faceInk pill with a face-coloured knob and Off stays faceInk`() = runComposeUiTest {
        val fr = FocusRequester()
        tv { Box(Modifier.width(600.dp)) { ToggleRow("Autoplay", checked = true, focusRequester = fr, onToggle = {}) } }
        waitForIdle()
        onNodeWithTag(TV_SWITCH_ON, useUnmergedTree = true).assertExists()
        val knob = onNodeWithTag(TV_SWITCH_KNOB_ON, useUnmergedTree = true).fetchSemanticsNode()
        val pill = onNodeWithTag(TV_SWITCH_ON, useUnmergedTree = true).fetchSemanticsNode()
        assertTrue(knob.positionInRoot.x + knob.size.width >= pill.positionInRoot.x + pill.size.width - 20f, "On has its knob on the right")
        runOnIdle { fr.requestFocus() }
        waitForIdle()
        assertTrue(near(extremes(TV_SWITCH_ON).first, ink), "focused On's pill is faceInk")
        assertTrue(!near(centre(TV_SWITCH_KNOB_ON), ink) && near(centre(TV_SWITCH_KNOB_ON), AuroraColors.text), "focused On's knob is the face colour so it reads on the pill, was ${centre(TV_SWITCH_KNOB_ON)}")
    }

    @Test fun `the switch's Off is an outlined pill with the knob left, and its knob is faceInk in focus`() = runComposeUiTest {
        val fr = FocusRequester()
        tv { Box(Modifier.width(600.dp)) { ToggleRow("Autoplay", checked = false, focusRequester = fr, onToggle = {}) } }
        waitForIdle()
        onNodeWithTag(TV_SWITCH_OFF, useUnmergedTree = true).assertExists()
        val knob = onNodeWithTag(TV_SWITCH_KNOB_OFF, useUnmergedTree = true).fetchSemanticsNode()
        val pill = onNodeWithTag(TV_SWITCH_OFF, useUnmergedTree = true).fetchSemanticsNode()
        assertTrue(knob.positionInRoot.x <= pill.positionInRoot.x + 30f, "Off has its knob on the left")
        assertTrue(!near(centre(TV_SWITCH_KNOB_OFF), ink), "at rest Off's knob is textSecondary")
        runOnIdle { fr.requestFocus() }
        waitForIdle()
        assertTrue(near(centre(TV_SWITCH_KNOB_OFF), ink), "focused Off's knob is faceInk")
    }

    @Test fun `the text caret is the dim accent on the TV and the accent elsewhere, in every theme`() {
        for (c in listOf(AuroraColors, MidnightColors, NoirColors, GraphiteColors)) {
            assertEquals(c.accentDim, fieldCaretColor(c, tv = true))
            assertEquals(c.accent, fieldCaretColor(c, tv = false))
        }
    }

    @Test fun `the Studios and Networks plate rests at 7e818c on the TV and e8eaf0 on the phone and the desktop`() {
        assertEquals(Color(0xFF7E818C), taxoLogoPlate(LayoutFamily.TV))
        assertEquals(Color(0xFFE8EAF0), taxoLogoPlate(LayoutFamily.PHONE))
        assertEquals(Color(0xFFE8EAF0), taxoLogoPlate(LayoutFamily.DESKTOP))
    }
}
