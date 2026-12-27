package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * DEB-10940 (the calm player's FR-10) — the desktop's and the phone's ▶ / ❚❚ is a round button: the accent gradient stops at the circle, so the corners of
 * its box show what is behind it, not the gradient (it was a square tile, the gradient drawn outside CalmFace's circle clip).
 */
@OptIn(ExperimentalTestApi::class)
class PlayerCalmPlayButtonShapeTest {
    private fun dist(a: Color, b: Color) = abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue)

    @Test fun `the gradient of the play button stops at its circle on the desktop and the phone`() = runComposeUiTest {
        for (surface in listOf(CalmSurface.DESKTOP, CalmSurface.PHONE)) {
            var accent = Color.Unspecified
            var accentS = Color.Unspecified
            setContent {
                accent = RaviloTheme.colors.accent; accentS = RaviloTheme.colors.accentSecondary
                PlayerCalmChrome(
                    colors = DaylightColors, itemTitle = "t", episodeLine = null, logoUrl = null, logoInk = null, seriesName = null,
                    positionMs = 600_000L, durationMs = 3_600_000L, bufferedMs = 0L, scrubbing = false, scrubPos = 0L, scrubPreview = null,
                    isPlaying = true, focus = PlFocus.SEEK_BAR, items = calmRowItems(surface, false, false, hasPip = false, hasFullscreen = false),
                    stallActive = false, surface = surface,
                    onMore = {}, onVolume = {}, onMute = {},
                    onControlClick = {}, onControlHover = {}, onSeekStart = {}, onSeekDrag = {}, onSeekEnd = {},
                )
            }
            val px = onNodeWithTag(PLAYER_PLAY_TAG).captureToImage().toPixelMap()
            val corner = px[1, 1]
            val onRim = px[px.width / 2, (px.height * 0.12f).toInt()]   // inside the circle, above the glyph: the gradient's first third
            assertTrue(dist(onRim, lerp(accent, accentS, 0.31f)) < 0.2f, "$surface: the gradient is drawn inside the circle ($onRim)")
            assertTrue(dist(corner, accent) > 0.3f, "$surface: the corner of the ▶'s box ($corner) must not carry the gradient's start ($accent)")
        }
    }
}
