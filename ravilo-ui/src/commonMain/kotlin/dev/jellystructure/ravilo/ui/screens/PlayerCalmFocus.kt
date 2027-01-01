package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.ravilo.ui.theme.ThemeId
import dev.jellystructure.ravilo.ui.theme.orderedStops
import kotlinx.coroutines.delay

/**
 * DEB-11753 (DEB-11467, FR-24 of a-calmer-video-player-behind-an-experimental-setting.md) — what the new player's colour focus needs beyond the shared face:
 * the label's one-step ink, and the numbers Rannvá measured (DEB-11752, `design/incoming/2026-12-31-player-colour-focus-shade/REPORT.md`) that keep a face in
 * the theme's `focusRing` at 3 : 1 or better against the page beside it over plain white video.
 */

/**
 * FR-24 — the label's colour in focus: [CalmFaceInk] from the 75 ms midpoint of the 150 ms, [restInk] before it, in both directions. One step, no fade (a fade makes
 * the fill and the label pass through the same lightness and the label vanishes for a frame). Under reduced motion it is its target in the first frame.
 */
@Composable
internal fun rememberCalmInk(onFace: Boolean, restInk: Color = Color.White): Color {
    val reduced = LocalReducedMotion.current
    var stepped by remember { mutableStateOf(onFace) }
    LaunchedEffect(onFace, reduced) {
        if (!reduced && stepped != onFace) delay(RaviloMotion.CALM_FOCUS_MS / 2L)
        stepped = onFace
    }
    return if (if (reduced) onFace else stepped) CalmFaceInk else restInk
}

/** FR-24 — the height of the bottom shade, from the foot up. The row's controls and the bar stand inside it. */
internal const val CALM_SHELF_DP = 300f

/** FR-24 — the top of the bar's band, where the shelf has reached its value (REPORT.md: 117 dp). */
internal const val CALM_SHELF_TOP_DP = 117f

/** FR-24 — the focused ▶'s top edge (grown 5 %) and the focused knob's top edge, the two places the page is read at, in dp above the foot. */
internal const val CALM_ROW_TOP_DP = 72.1f
internal const val CALM_KNOB_TOP_DP = 113f

/**
 * FR-24 — the bottom shade as `(dp above the foot, black alpha)` stops, 300 dp down to the foot, per theme (REPORT.md, *The shade as gradient stops*). Clear at
 * 300 dp as today, easing to its value at 117 dp and holding it to the foot; never lighter than the shipped linear ramp to 82 %. Aurora and graphite are deeper
 * because their `focusRing` is a mid-tone (2.03 and 1.93 : 1 against today's shade); midnight and noir's are light, so theirs is only a little deeper than today's
 * where the bar stands. The 86 % / 88 % shelf that would also hold the face against its resting control is **not** here: it reads heavy, and it is the owner's call.
 */
internal fun calmShelfStops(theme: ThemeId): List<Pair<Float, Float>> {
    val alphas = when (theme) {
        ThemeId.AURORA, ThemeId.DAYLIGHT -> floatArrayOf(0f, 0.08f, 0.19f, 0.36f, 0.54f, 0.64f, 0.71f, 0.74f, 0.74f, 0.74f, 0.75f, 0.82f)
        ThemeId.MIDNIGHT -> floatArrayOf(0f, 0.08f, 0.16f, 0.27f, 0.41f, 0.48f, 0.54f, 0.56f, 0.56f, 0.61f, 0.75f, 0.82f)
        ThemeId.NOIR -> floatArrayOf(0f, 0.08f, 0.16f, 0.26f, 0.39f, 0.46f, 0.52f, 0.54f, 0.54f, 0.61f, 0.75f, 0.82f)
        ThemeId.GRAPHITE -> floatArrayOf(0f, 0.08f, 0.19f, 0.37f, 0.55f, 0.65f, 0.73f, 0.76f, 0.76f, 0.76f, 0.76f, 0.82f)
    }
    return CALM_SHELF_HEIGHTS.zip(alphas.toList())
}

private val CALM_SHELF_HEIGHTS = listOf(300f, 270f, 240f, 210f, 180f, 160f, 140f, 125f, 117f, 77f, 25f, 0f)

/** FR-24 — the shade's alpha [h] dp above the foot, linear between [calmShelfStops]. */
internal fun calmShelfAlphaAt(theme: ThemeId, h: Float): Float {
    val stops = calmShelfStops(theme)
    if (h >= stops.first().first) return stops.first().second
    if (h <= stops.last().first) return stops.last().second
    val i = stops.indexOfLast { it.first >= h }
    val (h0, a0) = stops[i]
    val (h1, a1) = stops[i + 1]
    return a0 + (a1 - a0) * ((h0 - h) / (h0 - h1))
}

/**
 * FR-24 — the bottom shade as a brush for a box [CALM_SHELF_DP] tall standing on the foot. [calmShelfStops] already runs 300 dp down to the foot, so its fractions
 * ascend as they are; reversing them (DEB-11753) made every stop land at 1.0 and drew a flat 82 % slab (DEB-11934).
 */
internal fun calmShelfBrush(theme: ThemeId): Brush =
    Brush.verticalGradient(colorStops = orderedStops(calmShelfStops(theme).map { (h, a) -> (CALM_SHELF_DP - h) / CALM_SHELF_DP to Color.Black.copy(alpha = a) }))

/**
 * FR-24 — Skip Intro's tight shade strength. Today's 0.64 holds in midnight and noir; aurora and graphite's mid-tone face needs 1.00 and 1.02 to stand 3 : 1 off
 * it over white video (REPORT.md §2). Every theme draws the shade inside the face's growth.
 */
internal fun calmSkipShadeStrength(theme: ThemeId): Float = when (theme) {
    ThemeId.AURORA, ThemeId.DAYLIGHT -> 1.00f
    ThemeId.GRAPHITE -> 1.02f
    ThemeId.MIDNIGHT, ThemeId.NOIR -> 0.64f
}

/** FR-24 — the bar's unplayed track while the bar has focus: a dark groove, so the `focusRing` part and knob do not sink into the white 24 % / 30 % track over a bright scene. */
internal val CalmGroove = Color(0xFF0A0C13).copy(alpha = 0.60f)
internal val CalmGrooveBuffered = Color.White.copy(alpha = 0.12f)

/** WCAG relative-luminance contrast of two opaque colours. */
internal fun calmContrast(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

/** FR-24 — plain white video under the shelf [h] dp above the foot: the page a face stands on there. */
internal fun calmPageOverWhite(theme: ThemeId, h: Float): Color = (1f - calmShelfAlphaAt(theme, h)).let { Color(it, it, it) }
