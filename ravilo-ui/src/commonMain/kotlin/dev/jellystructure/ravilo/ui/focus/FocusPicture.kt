package dev.jellystructure.ravilo.ui.focus

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloMotion

/** FR-7 — the picture's one edge: 3 dp, in the theme's `focusRing`, flush inside the picture's own edge. */
val PICTURE_EDGE_WIDTH: Dp = 3.dp

/**
 * DEB-11329 (FR-7, one-focus-look-on-the-tv-white-face-no-ring.md) — what a picture does in focus on the TV. A poster, landscape or square tile, an episode
 * card, a cast face, the Apps tile, the Coming Soon card and the profile avatar have no face to turn white, so the owner picked an edge in the theme's own
 * colour (2026-12-28). In focus the picture
 *
 * - grows [grow] (1.10, [GROW_PICTURE]; 1.05 for the top bar's avatar) over [RaviloMotion.CALM_FOCUS_MS] on [RaviloMotion.EASE], with no spring;
 * - draws **one 3 dp line in [edge]**, flush inside its own edge on [shape]'s corners: no gap, no glow and nothing outside the picture.
 *
 * **The stroke is permanent** and only its alpha moves (the focus-ring spec's FR-1), so focus adds and removes no modifier. It is drawn inside the grown layer
 * and its width is divided by the scale, so it is 3 dp on the screen, not 3.3. Everything is read in the draw phase only: the caller recomposes once when
 * `focused` changes and for nothing else. Under [LocalReducedMotion] the fraction is its end value in the first frame. [focused] comes from
 * [rememberFocusVisual], so a phone and a mouse on the web draw nothing.
 *
 * @param originX where the growth is anchored across the width, 0..1: 0 on the left edge, 1 on the right. Whatever rests on the page's gutter (the first and
 *   last column of a grid or a row) grows away from it.
 * @param clip true clips the picture to [shape] while it grows (a tile, a card); false leaves it (the Coming Soon card's deck, which grows as one footprint).
 * @param deep DEB-11706 — the deeper shade ([edge]'s `ringDeep`) the line takes when [probe]'s reading says the picture's own edge is light ([PictureEdge.pick]).
 *   Read in the draw phase, so a reading lands without recomposing. No [probe] (the top bar's avatar, a control) is [edge] always.
 * @param glow a shadow under the picture, in [glowColor]: **a computer's tile only**, which keeps today's look (the spec leaves the desktop as it is). 0 on the TV.
 */
@Composable
fun rememberFocusPicture(
    focused: Boolean,
    shape: Shape,
    edge: Color,
    grow: Float = GROW_PICTURE,
    originX: Float = 0.5f,
    clip: Boolean = true,
    glow: Dp = 0.dp,
    glowColor: Color = Color.Transparent,
    deep: Color = edge,
    probe: PictureEdgeProbe? = null,
): FocusPicture {
    val reduced = LocalReducedMotion.current
    val target = if (focused) 1f else 0f
    val anim = remember { Animatable(target) }
    LaunchedEffect(target, reduced) {
        if (reduced) anim.snapTo(target) else anim.animateTo(target, tween(RaviloMotion.CALM_FOCUS_MS, easing = RaviloMotion.EASE))
    }
    val fraction: () -> Float = if (reduced) ({ target }) else ({ anim.value })
    val current = rememberUpdatedState(fraction)
    val scaleOf: () -> Float = { 1f + (grow - 1f) * current.value() }
    val growLayer = Modifier.graphicsLayer {
        val s = scaleOf()
        scaleX = s; scaleY = s
        transformOrigin = TransformOrigin(originX, 0.5f)
        shadowElevation = glow.toPx() * current.value()
        this.shape = shape
        this.clip = clip
        ambientShadowColor = glowColor
        spotShadowColor = glowColor
    }
    val edgeDraw = Modifier.drawWithContent {
        drawContent()
        val f = current.value()
        if (f > 0f && edge.alpha > 0f) {
            val line = if (probe == null) edge else PictureEdge.pick(edge, deep, probe.band)
            drawEdge(shape, line.copy(alpha = line.alpha * f), PICTURE_EDGE_WIDTH.toPx() / scaleOf())
        }
    }
    return FocusPicture(growLayer, edgeDraw)
}

/**
 * What [rememberFocusPicture] hands back. Put [modifier] outermost on the picture, ahead of its size's content and background, so the layer is the whole
 * picture and the edge is drawn over everything inside it. A picture whose footprint grows as one while only its front face wears the edge (the Coming Soon
 * card's deck) puts [grow] on the footprint and [edge] on the face.
 */
@Stable
class FocusPicture internal constructor(val grow: Modifier, val edge: Modifier) {
    val modifier: Modifier get() = Modifier.then(grow).then(edge)
}

/** A line [width] px wide, flush inside [shape]'s outline: its outer side is the picture's edge. */
private fun DrawScope.drawEdge(shape: Shape, color: Color, width: Float) {
    val d = width / 2f
    when (val o = shape.createOutline(size, layoutDirection, this)) {
        is Outline.Rectangle -> drawRect(color, o.rect.topLeft + Offset(d, d), Size(o.rect.width - 2 * d, o.rect.height - 2 * d), style = Stroke(width))
        is Outline.Rounded -> {
            val r = o.roundRect
            drawRoundRect(
                color,
                topLeft = Offset(r.left + d, r.top + d),
                size = Size(r.width - 2 * d, r.height - 2 * d),
                cornerRadius = CornerRadius((r.topLeftCornerRadius.x - d).coerceAtLeast(0f), (r.topLeftCornerRadius.y - d).coerceAtLeast(0f)),
                style = Stroke(width),
            )
        }
        // A path has no inset: stroke it twice as wide and keep the half inside.
        is Outline.Generic -> clipPath(o.path) { drawPath(o.path, color, style = Stroke(width * 2f)) }
    }
}

/**
 * FR-1 — the growth anchor of a stop at [index] of [count] across a row or a grid's columns: 0 (the left edge) for the first, 1 for the last, 0.5 between.
 * Whatever rests on the page's gutter grows away from it, so the first and last column never grow past it.
 */
fun gutterOriginX(index: Int, count: Int): Float = when {
    count <= 1 -> 0.5f
    index == 0 -> 0f
    index == count - 1 -> 1f
    else -> 0.5f
}
