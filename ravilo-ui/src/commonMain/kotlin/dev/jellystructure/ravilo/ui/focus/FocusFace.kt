package dev.jellystructure.ravilo.ui.focus

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloMotion

/**
 * DEB-11327 (FR-1, FR-2, one-focus-look-on-the-tv-white-face-no-ring.md) — the TV's one focus look. In focus a control's face fills with the theme's
 * `focusRing` (FR-13, DEB-11467; it was white until 2026-12-29), its label turns dark (`faceInk`) and the whole control grows; **nothing is drawn outside the face**. The player's private `CalmFace` is the
 * reference, and this is the shared version of it.
 *
 * - **Motion:** [RaviloMotion.CALM_FOCUS_MS] on [RaviloMotion.EASE], in both directions, face and growth together. No spring.
 *   Under [LocalReducedMotion] each value is its end value in the first frame.
 * - **Draw phase only:** the 0..1 fraction is read inside `graphicsLayer {}` and `drawBehind {}`, so a fade never recomposes. The caller recomposes once
 *   when `focused` changes and for nothing else. The label's ink does not ease (FR-13): it changes in one step at the 75 ms midpoint, through
 *   [FocusFace.inkedBy], because a fade makes the fill and the label pass through the same lightness and the label vanishes for a frame.
 * - **Gated by the caller's `focused`**, which comes from [rememberFocusVisual]: a phone and a mouse on the web draw no face.
 *
 * @param rest the face at rest ([Color.Transparent] for none).
 * @param face the face in focus.
 * @param grow the focused scale: [GROW_CONTROL] for a control, [GROW_PICTURE] for a picture, 1f for none.
 * @param originX where the growth is anchored across the width, 0..1: 0.5 centred, 0 on the left edge. Whatever rests on the page's gutter grows away from it.
 * @param shadow the 12 dp shadow of a face that stands on a picture (the title page's hero buttons); 0 = none. It fades in with the face.
 */
@Composable
fun rememberFocusFace(
    focused: Boolean,
    shape: Shape,
    rest: Color,
    face: Color,
    grow: Float = GROW_CONTROL,
    originX: Float = 0.5f,
    shadow: Dp = 0.dp,
): FocusFace {
    val reduced = LocalReducedMotion.current
    val target = if (focused) 1f else 0f
    val anim = remember { Animatable(target) }
    // FR-13 — the label's clock: linear over the same 150 ms, so its midpoint is 75 ms whatever the fill's easing does.
    val clock = remember { Animatable(target) }
    LaunchedEffect(target, reduced) {
        if (reduced) { anim.snapTo(target); clock.snapTo(target) } else {
            launch { clock.animateTo(target, tween(RaviloMotion.CALM_FOCUS_MS, easing = LinearEasing)) }
            anim.animateTo(target, tween(RaviloMotion.CALM_FOCUS_MS, easing = RaviloMotion.EASE))
        }
    }
    // Under reduced motion the fraction is the target itself, so the first frame is already the end value.
    val fraction: () -> Float = if (reduced) ({ target }) else ({ anim.value })
    val inkStep: () -> Float = if (reduced) ({ target }) else ({ if (clock.value >= INK_MIDPOINT) 1f else 0f })
    val current = rememberUpdatedState(fraction)
    val inkCurrent = rememberUpdatedState(inkStep)
    val modifier = Modifier
        .graphicsLayer {
            val f = fraction()
            val s = 1f + (grow - 1f) * f
            scaleX = s; scaleY = s
            transformOrigin = TransformOrigin(originX, 0.5f)
            shadowElevation = shadow.toPx() * f
            this.shape = shape
            clip = false
            ambientShadowColor = Color.Black
            spotShadowColor = Color.Black
        }
        .drawBehind {
            val f = fraction()
            val fill = lerp(rest, face, f)
            if (fill.alpha > 0f) drawOutline(shape.createOutline(size, layoutDirection, this), fill)
        }
    return FocusFace(modifier, current, inkCurrent)
}

/**
 * What [rememberFocusFace] hands back: the [modifier] to put outermost on the control (ahead of its size and padding, so the layer is the whole control),
 * and [inkedBy], which eases the label's colour with the face.
 */
@Stable
class FocusFace internal constructor(val modifier: Modifier, private val current: State<() -> Float>, private val inkCurrent: State<() -> Float>) {
    /** The face's 0 (rest) .. 1 (focus) fraction. Read it in a draw or layer block only, never in composition. */
    val fraction: () -> Float get() = current.value

    /**
     * FR-13 — the label's 0 (rest ink) or 1 ([faceInk]): never a value between. It flips at the 75 ms midpoint of the 150 ms, in both directions, and is
     * its target in the first frame under [LocalReducedMotion]. Read it in a draw or layer block only, never in composition.
     */
    val ink: () -> Float get() = inkCurrent.value

    /**
     * Recolours everything the content draws (the label, a glyph before it, a progress line under it) to one ink that is [restInk] until the 75 ms midpoint and
     * [faceInk] from it (FR-13: one step, no fade), in the draw phase: the content is drawn once, in any colour, and the ink is laid over its pixels (`SrcIn`, so its own alpha stays). A text
     * colour or a glyph's tint read in composition would recompose the button at the fade's midpoint.
     */
    fun inkedBy(restInk: Color, faceInk: Color): Modifier = Modifier
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(lerp(restInk, faceInk, ink()), blendMode = BlendMode.SrcIn)
        }
}

/** FR-13 — the label's colour changes when the linear 150 ms clock reaches this: 75 ms. */
const val INK_MIDPOINT = 0.5f

/** FR-1 — growth by kind: 1.05 for a control, 1.10 for anything in a row of pictures, none for a row, a cell or a field that fills a column. */
const val GROW_CONTROL = 1.05f
const val GROW_PICTURE = 1.10f

/**
 * FR-2 — a secondary button at rest is the theme's `text` at this alpha, no edge. One named number, because the design side may change it
 * (FR-12: 12, 14 or 16 %), and then it changes here and nowhere else.
 */
const val SECONDARY_REST_ALPHA = 0.14f
