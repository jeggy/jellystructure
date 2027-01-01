package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.isTvPlatform
import dev.jellystructure.ravilo.ui.theme.LocalCompact
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.orderedStops

/**
 * R257 (FR-R257-4) — ONE definition of how a hero picture is darkened for the text on it, always in the
 * page's own colour, never black. Home's hero has had [tint] + [homeFloor] since R24; the two detail
 * heroes only ever had a floor, so on bright artwork (Frigear's sunlit shop front, stue TV 2026-09-17)
 * the app bar, the facts and the synopsis sat on the picture. Same artwork, same text column, two
 * treatments — this file is so the three cannot drift again.
 */
class HeroScrims(val tint: Brush, val detailTint: Brush, val homeFloor: Brush, val detailFloor: Brush, val head: Brush)

@Composable
fun rememberHeroScrims(): HeroScrims {
    val bg = RaviloTheme.colors.background
    return remember(bg) {
        HeroScrims(
            // Left-to-right: the text column is the left 60 %; the right of the picture stays clear.
            tint = Brush.horizontalGradient(0f to bg.copy(alpha = 0.82f), 0.55f to bg.copy(alpha = 0.35f), 1f to Color.Transparent),
            // The detail hero carries far more text than Home's (facts, flags, a synopsis out to ~55 % of
            // the width) — measured on the stue TV, Home's tint left Frigear's synopsis on a lit shop front.
            // Holds longer before it lets go; the right 40 % of the picture is still untouched.
            detailTint = Brush.horizontalGradient(0f to bg.copy(alpha = 0.88f), 0.35f to bg.copy(alpha = 0.74f), 0.62f to bg.copy(alpha = 0.30f), 1f to Color.Transparent),
            homeFloor = Brush.verticalGradient(0f to Color.Transparent, 0.55f to bg.copy(alpha = 0.6f), 1f to bg),
            detailFloor = Brush.verticalGradient(0f to Color.Transparent, 0.45f to bg.copy(alpha = 0.55f), 1f to bg),
            // Under the (transparent-at-rest) app bar, so the nav reads over a bright sky.
            head = Brush.verticalGradient(0f to bg.copy(alpha = 0.80f), 1f to Color.Transparent),
        )
    }
}

/** DEB-5901 (FR-R338-2) — the least page colour a compact light-theme hero floor holds from the top of its text block down. */
const val LIGHT_COMPACT_FLOOR_MIN = 0.80f

/** Where the detail hero's text block starts, in root pixels, and where its floor does: the floor's own stops need the ratio. */
class HeroTextBlock {
    var textTop by mutableStateOf<Float?>(null)
    var floorTop by mutableStateOf<Float?>(null)

    /** The block's top as a fraction of the floor's [height], or null until both are laid out. */
    fun fraction(height: Float): Float? {
        val t = textTop ?: return null
        val f = floorTop ?: return null
        return if (height > 0f) ((t - f) / height).coerceIn(0f, 1f) else null
    }
}

/** Put on the column that holds the title, facts and synopsis — the top of it is where the floor must already be 80 % page. */
fun Modifier.heroTextBlock(block: HeroTextBlock): Modifier = onGloballyPositioned { block.textTop = it.positionInRoot().y }

/**
 * The detail floor's stops. [lightCompactTextTop] is the text block's top as a fraction of the hero, given only on a compact
 * light layout: there the floor is raised to [LIGHT_COMPACT_FLOOR_MIN] page colour at that fraction and holds it down to 1.0
 * (R338 FR-R338-2, DEB-5901). Otherwise the stops are R257's own.
 */
fun detailFloorStops(bg: Color, lightCompactTextTop: Float?): List<Pair<Float, Color>> {
    val base = listOf(0f to Color.Transparent, 0.45f to bg.copy(alpha = 0.55f), 1f to bg)
    val top = lightCompactTextTop?.coerceIn(0f, 0.99f) ?: return base
    val baseAlpha = if (top <= 0.45f) 0.55f * top / 0.45f else 0.55f + 0.45f * (top - 0.45f) / 0.55f
    val raised = bg.copy(alpha = maxOf(baseAlpha, LIGHT_COMPACT_FLOOR_MIN))
    return base.filter { it.first < top && it.second.alpha <= raised.alpha } + (top to raised) + (1f to bg)
}

/** The detail hero's layers, in order, over a `matchParentSize` backdrop. Compact (a phone in portrait)
 *  keeps the floor only: its text column is full-width and a side tint would cover the whole picture.
 *  [textBlock] (DEB-5901) lets a compact light floor start its 80 % where the text starts. */
@Composable
fun BoxScope.DetailHeroScrims(textBlock: HeroTextBlock? = null) {
    val s = rememberHeroScrims()
    val compact = LocalCompact.current
    if (!compact) {
        Box(Modifier.matchParentSize().background(s.detailTint))
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(RaviloDimens.appBarHeight + 40.dp).background(s.head))
    }
    val colors = RaviloTheme.colors
    if (compact && colors.isLight && textBlock != null) {
        Box(
            Modifier.matchParentSize()
                .onGloballyPositioned { textBlock.floorTop = it.positionInRoot().y }
                .drawBehind {
                    val stops = detailFloorStops(colors.background, textBlock.fraction(size.height))
                    drawRect(Brush.verticalGradient(colorStops = orderedStops(stops)))
                },
        )
    } else {
        Box(Modifier.matchParentSize().background(s.detailFloor))
    }
}

/**
 * DEB-9899 — a title page's picture and the scrims over it, kept as one layer on a TV. They are four full-screen draws
 * blended over each other, and every frame of the page's slide redrew all four; as one layer they are drawn once and the
 * slide moves the result (Stue TV: GPU 20 → 14 ms a frame at p90). The picture is the same: of a 1080p screenshot some twenty
 * pixels on the scrims' edges come out one level apart in one channel. TV only — it is where the hero is the size of the
 * screen and where this was measured.
 */
@Composable
fun BoxScope.HeroPictureLayer(content: @Composable BoxScope.() -> Unit) {
    if (isTvPlatform) {
        Box(Modifier.matchParentSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }, content = content)
    } else {
        content()
    }
}
