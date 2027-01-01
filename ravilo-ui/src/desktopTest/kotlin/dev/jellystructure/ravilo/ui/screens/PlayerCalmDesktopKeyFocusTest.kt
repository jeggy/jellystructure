package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.ui.theme.LocalRaviloColors
import dev.jellystructure.ravilo.ui.theme.LocalRaviloTheme
import dev.jellystructure.ravilo.ui.theme.ThemeId
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * DEB-11994 (FR-10 and FR-24 of a-calmer-video-player-behind-an-experimental-setting.md) — on the desktop and Ravilo Web a control a *key* focused (Tab, the arrows) is the
 * theme's `focusRing` face with a `#0a0c13` label, as on the TV; only a control the *mouse* is over is the lifted grey. The pixels are read, not the colours they are built from.
 */
@OptIn(ExperimentalTestApi::class)
class PlayerCalmDesktopKeyFocusTest {
    private fun dist(a: Color, b: Color) = abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue)

    private fun androidx.compose.ui.test.ComposeUiTest.desktop(theme: ThemeId, focus: PlFocus, byPointer: Boolean) = setContent {
        CompositionLocalProvider(LocalRaviloColors provides theme.colors(), LocalRaviloTheme provides theme) {
            PlayerCalmChrome(
                colors = theme.colors(), itemTitle = "t", episodeLine = null, logoUrl = null, logoInk = null, seriesName = null,
                positionMs = 600_000L, durationMs = 3_600_000L, bufferedMs = 0L, scrubbing = false, scrubPos = 0L, scrubPreview = null,
                isPlaying = false, focus = focus, items = calmRowItems(CalmSurface.DESKTOP, true, true, hasPip = false, hasFullscreen = false),
                stallActive = false, surface = CalmSurface.DESKTOP, focusByPointer = byPointer,
                onMore = {}, onVolume = {}, onMute = {},
                onControlClick = {}, onControlHover = {}, onSeekStart = {}, onSeekDrag = {}, onSeekEnd = {},
            )
        }
    }

    @Test fun `a key on the desktop's +30 draws the theme's face and a 0a0c13 label, in aurora and graphite`() = runComposeUiTest {
        for (theme in listOf(ThemeId.AURORA, ThemeId.GRAPHITE)) {
            desktop(theme, PlFocus.SKIP_FWD, byPointer = false)
            mainClock.advanceTimeBy(600)
            val px = onNodeWithTag(PLAYER_SKIP_FWD_TAG).captureToImage().toPixelMap()
            val face = px[(px.width * 0.08f).toInt(), px.height / 2]
            assertTrue(dist(face, theme.colors().focusRing) < 0.03f, "$theme: +30's face is ${theme.colors().focusRing}, was $face")
            var dark = 0
            for (x in 0 until px.width) for (y in 0 until px.height) if (dist(px[x, y], Color(0xFF0A0C13)) < 0.05f) dark++
            assertTrue(dark > 10, "$theme: +30's glyph and label are #0a0c13 ($dark dark pixels)")
        }
    }

    @Test fun `a key on Audio and Subs, Next and Episodes draws the theme's face`() = runComposeUiTest {
        val theme = ThemeId.AURORA
        for ((focus, tag) in listOf(PlFocus.TRACKS to calmPillTag(PlFocus.TRACKS), PlFocus.NEXT_EP to calmPillTag(PlFocus.NEXT_EP), PlFocus.EPISODES to PLAYER_EPISODES_TAG)) {
            desktop(theme, focus, byPointer = false)
            mainClock.advanceTimeBy(600)
            val px = onNodeWithTag(tag).captureToImage().toPixelMap()
            val edge = px[(px.height * 0.1f).toInt(), px.height / 2]
            assertTrue(dist(edge, theme.colors().focusRing) < 0.03f, "$focus: the face is ${theme.colors().focusRing}, was $edge")
        }
    }

    @Test fun `a key on the desktop's play button draws the face over the gradient`() = runComposeUiTest {
        val theme = ThemeId.AURORA
        desktop(theme, PlFocus.PLAY, byPointer = false)
        mainClock.advanceTimeBy(600)
        val px = onNodeWithTag(PLAYER_PLAY_TAG).captureToImage().toPixelMap()
        val face = px[(px.width * 0.12f).toInt(), px.height / 2]
        assertTrue(dist(face, theme.colors().focusRing) < 0.03f, "the ▶ face is ${theme.colors().focusRing}, was $face")
    }

    @Test fun `the mouse over a pill is the lifted grey, not the theme's face`() = runComposeUiTest {
        val theme = ThemeId.AURORA
        desktop(theme, PlFocus.TRACKS, byPointer = true)
        mainClock.advanceTimeBy(600)
        val px = onNodeWithTag(calmPillTag(PlFocus.TRACKS)).captureToImage().toPixelMap()
        val edge = px[(px.height * 0.1f).toInt(), px.height / 2]
        assertTrue(dist(edge, theme.colors().focusRing) > 0.3f, "a hovered pill is not the focus face ($edge)")
    }

    @Test fun `the mouse over the play button keeps the accent gradient`() = runComposeUiTest {
        val theme = ThemeId.AURORA
        desktop(theme, PlFocus.PLAY, byPointer = true)
        mainClock.advanceTimeBy(600)
        val px = onNodeWithTag(PLAYER_PLAY_TAG).captureToImage().toPixelMap()
        val face = px[(px.width * 0.12f).toInt(), px.height / 2]
        assertTrue(dist(face, theme.colors().focusRing) > 0.1f, "a hovered ▶ is the gradient, not the focus face ($face)")
    }

    // DEB-12011 — Skip Intro lives in the slot, outside the chrome, so it takes the same flag by argument.
    private fun androidx.compose.ui.test.ComposeUiTest.skipPill(theme: ThemeId, byPointer: Boolean) = setContent {
        CompositionLocalProvider(LocalRaviloColors provides theme.colors(), LocalRaviloTheme provides theme) {
            CalmSkipIntro(countdown = 5, totalSecs = 5, focused = true, showRing = false, surface = CalmSurface.DESKTOP, focusByPointer = byPointer)
        }
    }

    @Test fun `a key on the desktop's Skip Intro draws the theme's face and a 0a0c13 label, in aurora and graphite`() = runComposeUiTest {
        for (theme in listOf(ThemeId.AURORA, ThemeId.GRAPHITE)) {
            skipPill(theme, byPointer = false)
            mainClock.advanceTimeBy(600)
            val px = onNodeWithTag(CALM_SKIP_INTRO_TAG).captureToImage().toPixelMap()
            val face = px[2, px.height / 2]
            assertTrue(dist(face, theme.colors().focusRing) < 0.03f, "$theme: Skip Intro's face is ${theme.colors().focusRing}, was $face")
            var dark = 0
            for (x in 0 until px.width) for (y in 0 until px.height) if (dist(px[x, y], Color(0xFF0A0C13)) < 0.05f) dark++
            assertTrue(dark > 10, "$theme: Skip Intro's glyph and label are #0a0c13 ($dark dark pixels)")
        }
    }

    @Test fun `the mouse's focus on the desktop's Skip Intro is the lifted grey, not the theme's face`() = runComposeUiTest {
        val theme = ThemeId.GRAPHITE
        skipPill(theme, byPointer = true)
        mainClock.advanceTimeBy(600)
        val px = onNodeWithTag(CALM_SKIP_INTRO_TAG).captureToImage().toPixelMap()
        assertTrue(dist(px[2, px.height / 2], theme.colors().focusRing) > 0.3f, "a pointer's Skip Intro is not the focus face")
    }
}
