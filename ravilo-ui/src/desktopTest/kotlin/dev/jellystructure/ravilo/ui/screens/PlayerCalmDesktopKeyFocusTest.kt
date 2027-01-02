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
import dev.jellystructure.shared.tv.VariantKind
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

    // DEB-12111 — the Audio & Subs sheet's rows and the Next-up card's buttons take the same flag, by argument.
    private fun version(i: Int) = PickerVersion(i, VariantKind.PLAIN, null, emptyList(), forced = false, isDefault = false, hadTitleText = false, ordinal = 0, clusterSize = 1)
    private val audio = listOf("da", "en").mapIndexed { i, l -> PickerLanguage(l, isOff = false, versions = listOf(version(i)), isUnnamed = false) }
    private val subs = listOf(PickerLanguage(null, isOff = true, versions = listOf(version(-1)), isUnnamed = false)) +
        listOf("da", "en").mapIndexed { i, l -> PickerLanguage(l, isOff = false, versions = listOf(version(i)), isUnnamed = false) }

    private fun androidx.compose.ui.test.ComposeUiTest.sheet(theme: ThemeId, surface: CalmSurface, byPointer: Boolean) = setContent {
        CompositionLocalProvider(LocalRaviloColors provides theme.colors(), LocalRaviloTheme provides theme) {
            CalmTrackPanel(
                colors = theme.colors(), lit = CALM_LIST_SUBTITLES, row = 2, level = 0, versionRow = 0,
                audioGroups = audio, subGroups = subs, pictureGroups = emptyList(), selectedAudio = 0, selectedSub = 0, selectedPicture = -1,
                picked = null, tail = emptyList(), soundRow = null, nightRow = null,
                onTapRow = { _, _ -> }, onTapVersion = {}, onTapBack = {}, onTapSound = {}, onTapNight = {},
                surface = surface, focusByPointer = byPointer,
            )
        }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.nextUp(theme: ThemeId, surface: CalmSurface, byPointer: Boolean) = setContent {
        CompositionLocalProvider(LocalRaviloColors provides theme.colors(), LocalRaviloTheme provides theme) {
            CalmNextUpCard(
                NextUpFace(CreditsCardMode.NEXT_EPISODE, "S01E01", true, "S3 · E2", "Toka", emptyList(), 4, 6), NuFocus.PLAY, shuffled = false,
                surface = surface, focusByPointer = byPointer,
            )
        }
    }

    private fun Color.dark() = dist(this, Color(0xFF0A0C13)) < 0.05f
    // The inner part only: a rounded button's clipped corners show the card's own near-#0a0c13 ground, which is not its label.
    private fun androidx.compose.ui.graphics.PixelMap.count(hit: (Color) -> Boolean): Int {
        var n = 0
        for (x in (width * 0.12f).toInt() until (width * 0.88f).toInt()) for (y in (height * 0.15f).toInt() until (height * 0.85f).toInt()) if (hit(this[x, y])) n++
        return n
    }
    private fun androidx.compose.ui.graphics.PixelMap.darkCount() = count { it.dark() }
    private fun androidx.compose.ui.graphics.PixelMap.whiteCount() = count { dist(it, Color.White) < 0.1f }

    @Test fun `a key on a row of the desktop's Audio and Subs sheet draws the theme's face and a 0a0c13 label, in aurora and graphite`() = runComposeUiTest {
        for (theme in listOf(ThemeId.AURORA, ThemeId.GRAPHITE)) {
            sheet(theme, CalmSurface.DESKTOP, byPointer = false)
            mainClock.advanceTimeBy(600)
            val px = onNodeWithTag(calmListTag(CALM_LIST_SUBTITLES, 2)).captureToImage().toPixelMap()
            assertTrue(dist(px[2, px.height / 2], theme.colors().focusRing) < 0.03f, "$theme: the row's face is ${theme.colors().focusRing}, was ${px[2, px.height / 2]}")
            assertTrue(px.darkCount() > 10, "$theme: the row's label is #0a0c13 (${px.darkCount()} dark pixels)")
        }
    }

    @Test fun `the mouse's focus on a row of the desktop's sheet is the lifted grey with a white label`() = runComposeUiTest {
        for (theme in listOf(ThemeId.AURORA, ThemeId.GRAPHITE)) {
            sheet(theme, CalmSurface.DESKTOP, byPointer = true)
            mainClock.advanceTimeBy(600)
            val px = onNodeWithTag(calmListTag(CALM_LIST_SUBTITLES, 2)).captureToImage().toPixelMap()
            assertTrue(dist(px[2, px.height / 2], theme.colors().focusRing) > 0.3f, "$theme: a pointer's row is not the focus face")
            assertTrue(px.darkCount() < 10, "$theme: its label is not #0a0c13")
            assertTrue(px.whiteCount() > 10, "$theme: its label is white")
        }
    }

    @Test fun `the phone's sheet draws the lift whatever the flag says`() = runComposeUiTest {
        for (byPointer in listOf(true, false)) {
            sheet(ThemeId.AURORA, CalmSurface.PHONE, byPointer)
            mainClock.advanceTimeBy(600)
            val px = onNodeWithTag(calmListTag(CALM_LIST_SUBTITLES, 2)).captureToImage().toPixelMap()
            assertTrue(dist(px[2, px.height / 2], ThemeId.AURORA.colors().focusRing) > 0.3f, "phone, flag $byPointer: no focus face")
            assertTrue(px.darkCount() < 10, "phone, flag $byPointer: the label is not #0a0c13")
        }
    }

    @Test fun `a key on the desktop's Next-up primary button draws the theme's face and a 0a0c13 label, in aurora and graphite`() = runComposeUiTest {
        for (theme in listOf(ThemeId.AURORA, ThemeId.GRAPHITE)) {
            nextUp(theme, CalmSurface.DESKTOP, byPointer = false)
            mainClock.advanceTimeBy(600)
            val px = onNodeWithTag(CALM_NEXT_UP_PRIMARY_TAG).captureToImage().toPixelMap()
            assertTrue(dist(px[px.width / 2, px.height / 2], theme.colors().focusRing) < 0.05f || dist(px[px.width / 10, px.height / 2], theme.colors().focusRing) < 0.03f, "$theme: the button's face is ${theme.colors().focusRing}")
            assertTrue(px.darkCount() > 10, "$theme: its label is #0a0c13 (${px.darkCount()} dark pixels)")
        }
    }

    @Test fun `the mouse's focus on the desktop's Next-up primary button is the lift, and the phone's is the lift either way`() = runComposeUiTest {
        for ((surface, byPointer) in listOf(CalmSurface.DESKTOP to true, CalmSurface.PHONE to true, CalmSurface.PHONE to false)) {
            nextUp(ThemeId.AURORA, surface, byPointer)
            mainClock.advanceTimeBy(600)
            val px = onNodeWithTag(CALM_NEXT_UP_PRIMARY_TAG).captureToImage().toPixelMap()
            assertTrue(dist(px[px.width / 10, px.height / 2], ThemeId.AURORA.colors().focusRing) > 0.3f, "$surface, flag $byPointer: no focus face")
            assertTrue(px.darkCount() < 10, "$surface, flag $byPointer: the label is not #0a0c13 (${px.darkCount()} dark of ${px.width}x${px.height}; mid ${px[px.width / 2, px.height / 2]}, corner ${px[0, 0]})")
        }
    }
}
