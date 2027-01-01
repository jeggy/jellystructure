package dev.jellystructure.ravilo.ui.components

import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.focus.GROW_CONTROL
import dev.jellystructure.ravilo.ui.focus.SECONDARY_REST_ALPHA
import dev.jellystructure.ravilo.ui.focus.rememberFocusFace
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.height
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.focus.focusRingShown
import androidx.compose.ui.semantics.semantics
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora

/**
 * [DESTRUCTIVE] and [NEUTRAL] (DEB-11327, FR-2) are drawn by the TV layout only: Sign out and the confirm in its dialog rest on red with a white label,
 * and the dialog's *Cancel* on `surfaceVariant`. The phone and the desktop keep drawing those two as they always have (they do not call these).
 */
enum class ButtonStyle { PRIMARY, GHOST, DESTRUCTIVE, NEUTRAL }

/** FR-13 (DEB-11467) — the destructive button at rest is red at 24 % (`#e0393a`) with a `#ffa29c` label, and fills [DestructiveFace] in focus: never a theme colour. */
val DestructiveRest = Color(0xFFE0393A).copy(alpha = 0.24f)
val DestructiveRestInk = Color(0xFFFFA29C)
val DestructiveFace = Color(0xFFFF6B6B)

@Composable
fun RaviloButton(
    label: String,
    focusRequester: FocusRequester? = null,
    style: ButtonStyle = ButtonStyle.PRIMARY,
    modifier: Modifier = Modifier,
    // DEB-4273 — drawn 8 dp before the label, in the label's ink; none by default, so every existing button is unchanged.
    leading: (@Composable (tint: Color) -> Unit)? = null,
    // DEB-9839 (FR-4) — a thin progress line inside the button, under the label (0..1); none by default.
    progress: Float? = null,
    onFocused: () -> Unit = {},
    onLeft: (() -> Unit)? = null,
    onRight: (() -> Unit)? = null,
    onUp: (() -> Unit)? = null,
    onDown: (() -> Unit)? = null,
    onSelect: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    // DEB-11327 (FR-1, FR-10) — a TV button that stands on a picture (the title page's hero row over the backdrop) casts the face's 12 dp shadow in focus.
    standsOnPicture: Boolean = false,
    // DEB-11327 (FR-1) — where the focused face grows from, across its width (0 = the left edge): the hero row's first button grows away from the gutter.
    growOriginX: Float = 0.5f,
) {
    // DEB-11327 (FR-1, FR-2) — the TV layout draws the one focus look: a white face, a dark label, nothing outside it.
    if (LocalLayoutFamily.current == LayoutFamily.TV) {
        FaceButton(label, focusRequester, style, modifier, leading, progress, onFocused, onLeft, onRight, onUp, onDown, onSelect, onBack, standsOnPicture, growOriginX)
        return
    }
    val colors = RaviloTheme.colors
    val sora = Sora
    val density = LocalDensity.current
    var focused by rememberFocusVisual()
    val focusSpec = remember { RaviloMotion.softSpring<Float>() }
    val dpSpec    = remember { RaviloMotion.softSpring<Dp>() }
    val scale           by animateFloatAsState(if (focused) RaviloMotion.BUTTON_FOCUS_SCALE else 1f, focusSpec, label = "buttonScale")
    val glowElevation   by animateDpAsState(if (focused) 16.dp else 0.dp, dpSpec, label = "buttonShadow")
    // Lift: 4dp upward on focus (converted to px for graphicsLayer)
    val liftPx by animateFloatAsState(
        targetValue = if (focused) with(density) { -3.dp.toPx() } else 0f,
        animationSpec = focusSpec,
        label = "buttonLift",
    )
    // DEB-5838 (FR-2) — the primary label's ink follows its fill: onAccentDim on the resting fill, onAccent on the lit one, stepping
    // at the midpoint of the fill's 200 ms ease (same start, same curve as the ring's fraction, so the two agree). A step, never a
    // cross-fade (about 1.1 : 1 for several frames) and never a switch on `focused` (dark ink on the dark fill at t = 0). Only a theme
    // whose two inks differ runs it; the read is a derivedStateOf, so the button recomposes once at the midpoint, not per frame.
    val stepsInk = style == ButtonStyle.PRIMARY && colors.onAccentDim != colors.onAccent
    val fillFraction = remember { Animatable(if (focused) 1f else 0f) }
    val reducedMotion = LocalReducedMotion.current
    LaunchedEffect(focused, stepsInk, reducedMotion) {
        if (!stepsInk) return@LaunchedEffect
        val to = if (focused) 1f else 0f
        if (reducedMotion) fillFraction.snapTo(to) else fillFraction.animateTo(to, tween(RaviloMotion.FOCUS_RING_MS, easing = RaviloMotion.EASE))
    }
    val primaryInk by remember(colors) { derivedStateOf { if (!stepsInk || fillFraction.value >= 0.5f) colors.onAccent else colors.onAccentDim } }
    val buttonShape = remember { RoundedCornerShape(10.dp) }
    val ghostBorderColor = remember(colors.textSecondary) { colors.textSecondary.copy(alpha = 0.4f) }
    // R337 — a computer's button is the mockup's `.bt` / `.bt.pri`: 38 dp, ink on the page's colour for the primary
    // one and a faint plate for the rest; it does not grow or lift — a ring marks it for the keyboard.
    if (dev.jellystructure.ravilo.ui.theme.isDesktopLayout) {
        val primary = style == ButtonStyle.PRIMARY
        Box(
            modifier.dpadFocusable(
                focusRequester = focusRequester,
                onFocused = { focused = true; onFocused() },
                onBlurred = { focused = false },
                onLeft = onLeft, onRight = onRight, onUp = onUp, onDown = onDown, onSelect = onSelect, onBack = onBack,
            ),
            contentAlignment = Alignment.Center,
            propagateMinConstraints = true,   // a caller's minimum width is the pill's (R295's rule)
        ) {
            Box(
                Modifier.height(38.dp).clip(buttonShape).background(if (primary) colors.text else colors.fg.copy(alpha = 0.10f))
                    .focusRing(focused, buttonShape, colors.focusRing, 2.dp).padding(horizontal = 18.dp)
                    // R350 (FR-R350-17) — what is drawn, for the walk tests.
                    .semantics { focusRingShown = focused },
                contentAlignment = Alignment.Center,
            ) {
                val ink = if (primary) colors.background else colors.text
                ButtonLabel(label, ink, 13.5.sp, sora, leading, progress)
            }
        }
        return
    }

    // Focusable outer keeps a constant layout size; the scale, lift and glow run draw-only on the inner
    // layer so the actions row never chases the focus animation → no viewport jump (R42/R43, now on the
    // detail/hero buttons too).
    Box(
        modifier = modifier.dpadFocusable(
            focusRequester = focusRequester,
            onFocused = { focused = true; onFocused() },
            onBlurred = { focused = false },
            onLeft = onLeft, onRight = onRight, onUp = onUp, onDown = onDown, onSelect = onSelect, onBack = onBack,
        ),
        contentAlignment = Alignment.Center,
        // R295 (FR-R295-4) — a caller's min width (the detail page's Play/Resume is widthIn(min = 200.dp))
        // reaches the VISIBLE pill. It used to stop at this invisible outer box, so a short label ("Play",
        // "Resume · S2E19") drew a narrow pill centred in a 200 dp slot: indented from the page's left
        // edge, with a gap before the next button, on the TV and the phone alike.
        propagateMinConstraints = true,
    ) {
    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale; scaleY = scale
                translationY = liftPx
                shadowElevation = glowElevation.toPx()
                shape = buttonShape
                // R350 (FR-R350-8) — not clipped, so the focus ring can sit outside the pill; the fills below carry
                // the shape themselves.
                clip = false
                ambientShadowColor = colors.focusGlow
                spotShadowColor = colors.focusGlow
            }
            // R350 (FR-R350-8) — the design's `.btn.focused` ring, drawn OUTSIDE the button (a 2 dp ring, 3 dp off
            // it). The primary button's lit fill alone did not read as focus: there was no unfocused primary on screen
            // to compare it with, so the series page's Play looked the same before and after the first key.
            // DEB-2204 (FR-1) — the same ring (2 dp, 3 dp clear of the button), now a permanent stroke whose alpha eases
            // over 200 ms: it was added and removed by an `if`, and a modifier that comes and goes breaks focus (R338).
            .focusRing(focused, buttonShape, colors.focusRing, 2.dp, outset = 5.dp, over = false)
            // The primary fill swaps primaryRest (accentDim; Daylight's accent) → accent, and a ghost's 1 dp border gets a 2 dp accent one drawn over it,
            // on the same easing.
            .then(
                if (style == ButtonStyle.PRIMARY) Modifier.focusRing(focused, buttonShape, Color.Transparent, fillFocused = colors.accent, fillResting = colors.primaryRest)
                else Modifier.focusRing(focused, buttonShape, colors.accent, 2.dp, resting = ghostBorderColor, restingWidth = 1.dp)
            )
            .heightIn(min = 44.dp)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        ButtonLabel(
            label,
            when {
                style == ButtonStyle.PRIMARY -> if (stepsInk) primaryInk else colors.onAccent
                focused -> colors.text
                else -> colors.textSecondary
            },
            15.sp, sora, leading, progress,
        )
    }
    }
}

/**
 * DEB-11327 (FR-1, FR-2) — the TV layout's button. At rest the primary is `primaryRest` with `onAccentDim`, a ghost is `text` at [SECONDARY_REST_ALPHA]
 * with no edge, a neutral one `surfaceVariant`, a destructive one [DestructiveRest] with a [DestructiveRestInk] label. In focus every style is the face (the theme's
 * `text`, FR-15 — white, and dark in Daylight, where `faceInk` is the page white; [DestructiveFace] for a destructive one) with a [RaviloColors.faceInk] label, grown [GROW_CONTROL], with nothing outside it. The focusable outer box keeps a constant layout size; the growth runs
 * draw-only on the inner one, so the actions row never chases it (R42/R43).
 */
@Composable
private fun FaceButton(
    label: String, focusRequester: FocusRequester?, style: ButtonStyle, modifier: Modifier, leading: (@Composable (tint: Color) -> Unit)?, progress: Float?,
    onFocused: () -> Unit, onLeft: (() -> Unit)?, onRight: (() -> Unit)?, onUp: (() -> Unit)?, onDown: (() -> Unit)?, onSelect: (() -> Unit)?, onBack: (() -> Unit)?,
    standsOnPicture: Boolean, growOriginX: Float,
) {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    val shape = remember { RoundedCornerShape(10.dp) }
    val rest = when (style) {
        ButtonStyle.PRIMARY -> colors.primaryRest
        ButtonStyle.GHOST -> colors.text.copy(alpha = SECONDARY_REST_ALPHA)
        ButtonStyle.NEUTRAL -> colors.surfaceVariant
        ButtonStyle.DESTRUCTIVE -> DestructiveRest
    }
    val restInk = when (style) {
        ButtonStyle.PRIMARY -> colors.onAccentDim
        ButtonStyle.GHOST, ButtonStyle.NEUTRAL -> colors.text
        ButtonStyle.DESTRUCTIVE -> DestructiveRestInk
    }
    val faceColor = if (style == ButtonStyle.DESTRUCTIVE) DestructiveFace else colors.text
    val face = rememberFocusFace(focused, shape, rest, faceColor, GROW_CONTROL, growOriginX, if (standsOnPicture) 12.dp else 0.dp)
    Box(
        modifier = modifier.dpadFocusable(
            focusRequester = focusRequester,
            onFocused = { focused = true; onFocused() },
            onBlurred = { focused = false },
            onLeft = onLeft, onRight = onRight, onUp = onUp, onDown = onDown, onSelect = onSelect, onBack = onBack,
        ),
        contentAlignment = Alignment.Center,
        propagateMinConstraints = true,   // R295 (FR-R295-4) — a caller's minimum width is the visible pill's
    ) {
        Box(
            // R350 (FR-R350-17) — what is drawn, for the walk tests: the face is painted while focus is shown.
            Modifier.then(face.modifier).semantics { focusRingShown = focused }.heightIn(min = 44.dp).padding(horizontal = 18.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            // The label is drawn once, in `restInk`, and the face's ink is laid over it: it eases with the face and recomposes nothing.
            Box(face.inkedBy(restInk, colors.faceInk)) { ButtonLabel(label, restInk, 15.sp, Sora, leading, progress) }
        }
    }
}

/** The label, with [leading] (if any) 8 dp before it in the same ink. */
@Composable
private fun ButtonLabel(label: String, ink: Color, size: androidx.compose.ui.unit.TextUnit, family: androidx.compose.ui.text.font.FontFamily, leading: (@Composable (Color) -> Unit)?, progress: Float? = null) {
    if (progress != null) {
        // The line sits in the button's own padding under the label, so a button with one is as tall as one without: nothing above it moves.
        Box {
            ButtonLabel(label, ink, size, family, leading)
            Box(Modifier.matchParentSize()) {
                Box(Modifier.align(Alignment.BottomCenter).offset(y = 8.dp).fillMaxWidth().height(3.dp).background(ink.copy(alpha = 0.25f), RoundedCornerShape(2.dp))) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(3.dp).background(ink, RoundedCornerShape(2.dp)))
                }
            }
        }
        return
    }
    @Composable fun text() = Text(
        text = label,
        color = ink,
        fontSize = size,
        fontWeight = FontWeight.SemiBold,
        fontFamily = family,
        // Bug fix: an unbounded label inside a Row that runs short on remaining width (e.g. a
        // sibling with a very long, uncapped title) collapsed into a one-character-per-line,
        // near-unreadable sliver instead of overflowing gracefully — a button label must never
        // wrap; degrade to an ellipsis, never a vertical stack of letters.
        maxLines = 1,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        softWrap = false,
    )
    if (leading == null) { text(); return }
    androidx.compose.foundation.layout.Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
    ) {
        leading(ink)
        text()
    }
}
