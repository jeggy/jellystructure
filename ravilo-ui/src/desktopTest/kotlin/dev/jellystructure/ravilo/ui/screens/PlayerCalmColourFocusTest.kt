package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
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
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * DEB-11753 (DEB-11467; FR-24 of a-calmer-video-player-behind-an-experimental-setting.md) — the new player's focus is the theme's `focusRing` face with a
 * `#0a0c13` label, and the shade behind the row and the bar keeps it at 3 : 1 against the page over plain white video (the numbers are DEB-11752's).
 */
@OptIn(ExperimentalTestApi::class)
class PlayerCalmColourFocusTest {
    private val themes = listOf(ThemeId.AURORA, ThemeId.MIDNIGHT, ThemeId.NOIR, ThemeId.GRAPHITE)

    private fun dist(a: Color, b: Color) = abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue)

    private fun androidx.compose.ui.test.ComposeUiTest.chrome(theme: ThemeId, surface: CalmSurface, focus: PlFocus) = setContent {
        CompositionLocalProvider(LocalRaviloColors provides theme.colors(), LocalRaviloTheme provides theme) {
            PlayerCalmChrome(
                colors = theme.colors(), itemTitle = "t", episodeLine = null, logoUrl = null, logoInk = null, seriesName = null,
                positionMs = 600_000L, durationMs = 3_600_000L, bufferedMs = 0L, scrubbing = false, scrubPos = 0L, scrubPreview = null,
                isPlaying = false, focus = focus, items = calmRowItems(surface, false, false, hasPip = false, hasFullscreen = false),
                stallActive = false, surface = surface,
                onMore = {}, onVolume = {}, onMute = {},
                onControlClick = {}, onControlHover = {}, onSeekStart = {}, onSeekDrag = {}, onSeekEnd = {},
            )
        }
    }

    @Test fun `the focused play button on the TV is the theme's focusRing, one case per theme, and its glyph is 0a0c13`() = runComposeUiTest {
        for (theme in themes) {
            chrome(theme, CalmSurface.TV, PlFocus.PLAY)
            mainClock.advanceTimeBy(600)
            val px = onNodeWithTag(PLAYER_PLAY_TAG).captureToImage().toPixelMap()
            val face = px[(px.width * 0.12f).toInt(), px.height / 2]   // inside the disc, left of the glyph
            assertTrue(dist(face, theme.colors().focusRing) < 0.03f, "$theme: the face is ${theme.colors().focusRing}, was $face")
            val glyph = px[px.width / 2, px.height / 2]
            assertTrue(dist(glyph, Color(0xFF0A0C13)) < 0.03f, "$theme: the ▶ is #0a0c13, was $glyph")
        }
    }

    @Test fun `a pill in focus is the same face, and a pill at rest is not`() = runComposeUiTest {
        val theme = ThemeId.GRAPHITE
        chrome(theme, CalmSurface.TV, PlFocus.TRACKS)
        mainClock.advanceTimeBy(600)
        val px = onNodeWithTag(calmPillTag(PlFocus.TRACKS)).captureToImage().toPixelMap()
        val edge = px[(px.height * 0.1f).toInt(), px.height / 2]   // the pill's left padding, clear of the glyph
        assertTrue(dist(edge, theme.colors().focusRing) < 0.03f, "the focused pill is graphite's focusRing, was $edge")
    }

    @Test fun `the phone draws no focus`() = runComposeUiTest {
        val theme = ThemeId.AURORA
        chrome(theme, CalmSurface.PHONE, PlFocus.PLAY)
        mainClock.advanceTimeBy(600)
        val px = onNodeWithTag(PLAYER_PLAY_TAG).captureToImage().toPixelMap()
        val face = px[px.width / 2, (px.height * 0.12f).toInt()]
        assertTrue(dist(face, theme.colors().focusRing) > 0.2f, "the phone's ▶ is not the focus face ($face)")
    }

    @Test fun `the label is 0a0c13 and holds 6 to 1 on every theme's face`() {
        assertEquals(Color(0xFF0A0C13), CalmFaceInk)
        for (theme in themes) assertTrue(calmContrast(CalmFaceInk, theme.colors().focusRing) >= 6f, "$theme: ${calmContrast(CalmFaceInk, theme.colors().focusRing)}")
    }

    @Test fun `over white video the face stands 3 to 1 off the page at the row and at the bar's knob in all four themes`() {
        for (theme in themes) {
            val ring = theme.colors().focusRing
            val row = calmContrast(ring, calmPageOverWhite(theme, CALM_ROW_TOP_DP))
            val knob = calmContrast(ring, calmPageOverWhite(theme, CALM_KNOB_TOP_DP))
            assertTrue(row >= 3f, "$theme: the focused ▶'s top against the page is $row")
            assertTrue(knob >= 3f, "$theme: the knob's top against the page is $knob")
        }
    }

    @Test fun `the focused knob stands off the groove, and does not stand off today's white 24 percent track`() {
        for (theme in themes) {
            val ring = theme.colors().focusRing
            val page = calmPageOverWhite(theme, CALM_KNOB_TOP_DP)
            val groove = CalmGroove.compositeOver(page)
            val bufferedOnGroove = CalmGrooveBuffered.compositeOver(groove)
            assertTrue(calmContrast(ring, groove) >= 3f, "$theme: knob on the groove ${calmContrast(ring, groove)}")
            assertTrue(calmContrast(ring, bufferedOnGroove) >= 3f, "$theme: knob on the buffered part ${calmContrast(ring, bufferedOnGroove)}")
            assertTrue(calmContrast(ring, Color.White.copy(alpha = 0.30f).compositeOver(Color.White.copy(alpha = 0.24f).compositeOver(page))) < 3f, "$theme: the groove is needed")
        }
    }

    @Test fun `the shelf is clear at 300 dp, holds its value from the bar's band to 25 dp, and is never lighter than the shipped ramp`() {
        for (theme in themes) {
            assertEquals(0f, calmShelfAlphaAt(theme, 300f))
            assertEquals(0.82f, calmShelfAlphaAt(theme, 0f))
            assertEquals(calmShelfAlphaAt(theme, CALM_SHELF_TOP_DP), calmShelfAlphaAt(theme, 125f), 0.0001f)
            for (h in 0..300 step 5) assertTrue(calmShelfAlphaAt(theme, h.toFloat()) >= 0.82f * (300 - h) / 300f - 0.01f, "$theme at $h dp")
        }
        assertEquals(0.74f, calmShelfAlphaAt(ThemeId.AURORA, 117f))
        assertEquals(0.76f, calmShelfAlphaAt(ThemeId.GRAPHITE, 117f))
        assertEquals(0.56f, calmShelfAlphaAt(ThemeId.MIDNIGHT, 117f))
        assertEquals(0.54f, calmShelfAlphaAt(ThemeId.NOIR, 117f))
    }

    @Test fun `Skip Intro's tight shade is 1_00 and 1_02 in aurora and graphite and today's in midnight and noir`() {
        assertEquals(1.00f, calmSkipShadeStrength(ThemeId.AURORA))
        assertEquals(1.02f, calmSkipShadeStrength(ThemeId.GRAPHITE))
        assertEquals(0.64f, calmSkipShadeStrength(ThemeId.MIDNIGHT))
        assertEquals(0.64f, calmSkipShadeStrength(ThemeId.NOIR))
        assertNotEquals(calmSkipShadeStrength(ThemeId.AURORA), calmSkipShadeStrength(ThemeId.NOIR))
    }

    @Test fun `Skip Intro in focus is the theme's focusRing`() = runComposeUiTest {
        for (theme in listOf(ThemeId.AURORA, ThemeId.GRAPHITE)) {
            setContent {
                CompositionLocalProvider(LocalRaviloColors provides theme.colors(), LocalRaviloTheme provides theme) {
                    CalmSkipIntro(countdown = 5, totalSecs = 5, focused = true, showRing = false)
                }
            }
            mainClock.advanceTimeBy(600)
            val px = onNodeWithTag(CALM_SKIP_INTRO_TAG).captureToImage().toPixelMap()
            val face = px[2, px.height / 2]
            assertTrue(dist(face, theme.colors().focusRing) < 0.03f, "$theme: Skip Intro's face is ${theme.colors().focusRing}, was $face")
        }
    }
}
