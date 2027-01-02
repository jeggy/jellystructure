package dev.jellystructure.ravilo.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.components.EpisodeTriptych
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.i18n.t
import dev.jellystructure.ravilo.ui.focus.FocusFace
import dev.jellystructure.ravilo.ui.focus.rememberFocusFace
import dev.jellystructure.ravilo.ui.theme.LocalRaviloTheme
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk

/**
 * DEB-10071 (DEB-9778 FR-7, FR-8) — Skip Intro and the Next-up card in the calm player: **the look only**. When each appears, the viewer's 4, 6 or
 * 8 s countdown, the four modes and their words, and the keys the card holds are the shipped player's — this file reads the same [PlayerScreenState]
 * and decides none of them. One place for both (the slot), the white face for the focused button and an outline for the other, no focus on the row
 * while the card holds the keys, the card's own picture or none, *Are you still watching?* as the big line, and a ring that runs down smoothly.
 */

/** The calm chrome's gap between the bar's band and the row (its `Spacer`). */
internal val CALM_ROW_GAP = 6.dp

/** FR-7 — the slot's right inset: the gutter and the chrome's own edge. */
private val CALM_SLOT_EDGE = 4.dp

/** FR-7 — one gap between the slot and the bar. */
private val CALM_SLOT_GAP = 21.dp

/**
 * FR-7 — how far above the screen's bottom the slot stands: the bar's line (the middle of its band, above the times and the row) and one gap over it.
 * A constant, not what the chrome measures: the slot stands here while the controls are up so that it does not cover the row (FR-23 lowers it to
 * [calmSlotFoot] while they are hidden).
 */
internal val CALM_SLOT_BOTTOM: Dp = RaviloDimens.tvSafeV + CALM_PLAY_SIZE + CALM_ROW_GAP + CALM_TIMES_HEIGHT + CALM_BAR_BAND / 2 + CALM_SLOT_GAP

/** DEB-10072 — the same line on every surface: the chrome's own foot (its bottom edge and the row's height), then the bar's line and one gap over it. The TV's is [CALM_SLOT_BOTTOM]. */
internal fun calmSlotBottom(surface: CalmSurface): Dp {
    val m = calmMetrics(surface)
    return m.padBottom + m.play + CALM_ROW_GAP + CALM_TIMES_HEIGHT + CALM_BAR_BAND / 2 + CALM_SLOT_GAP
}

/**
 * DEB-11209 (DEB-11168 FR-23) — whether a Next-up card up keeps the controls up. The shipped player holds them (the card is the whole screen's business). The calm
 * player's card shares the screen with the controls (FR-7) and the slot travels with them, so the controls hide on their own timer and the card goes back
 * down; a tap on a handset's picture also hides them. Used by the hide timer and by the handset gesture layer.
 */
internal fun nextUpHoldsControls(calm: Boolean, nextUpVisible: Boolean): Boolean = !calm && nextUpVisible

/**
 * DEB-11169 (DEB-11168 FR-23) — where the slot's foot stands: one gap above the bar while the controls are up ([calmSlotBottom]), on the chrome's own
 * foot while they are hidden — the line the row's bottom edge stands on, each surface's `padBottom`.
 */
internal fun calmSlotFoot(surface: CalmSurface, controlsUp: Boolean): Dp =
    if (controlsUp) calmSlotBottom(surface) else calmMetrics(surface).padBottom

/**
 * DEB-10072, DEB-11169 (FR-23) — the slot's place: bottom right; on the phone inside the notch and the gesture bar. Its foot follows the controls: up
 * over 300 ms when they come up and back over 200 ms when they leave, on the journey curve with no fade; a cut under reduced motion. Only the controls
 * move it — not the dim, a panel or the rail.
 */
@Composable
private fun BoxScope.calmSlotModifier(surface: CalmSurface, controlsUp: Boolean): Modifier {
    val reduced = LocalReducedMotion.current
    val foot by animateDpAsState(
        calmSlotFoot(surface, controlsUp),
        if (reduced) snap() else tween(if (controlsUp) RaviloMotion.CHROME_FADE_IN_MS else RaviloMotion.CHROME_FADE_OUT_MS, easing = RaviloMotion.EASE_JOURNEY),
        label = "calmSlotFoot",
    )
    return Modifier.align(Alignment.BottomEnd)
        .then(if (surface == CalmSurface.PHONE) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier)
        .padding(end = calmMetrics(surface).padH + CALM_SLOT_EDGE, bottom = foot)
}

/** FR-23 — reports the slot's measured height while it holds Skip Intro or the card (the captions clear it when it is low), and 0 when it holds neither. */
@Composable
private fun CalmSlotMeasured(onHeight: ((Int) -> Unit)?, content: @Composable () -> Unit) {
    val report by rememberUpdatedState(onHeight)
    Box(Modifier.onSizeChanged { report?.invoke(it.height) }) { content() }
    DisposableEffect(Unit) { onDispose { report?.invoke(0) } }
}

internal const val CALM_SKIP_INTRO_TAG = "calm-skip-intro"
internal const val CALM_NEXT_UP_PICTURE_TAG = "calm-next-up-picture"
internal const val CALM_NEXT_UP_RING_TAG = "calm-next-up-ring"
internal const val CALM_NEXT_UP_PRIMARY_TAG = "calm-next-up-primary"
internal const val CALM_NEXT_UP_STAY_TAG = "calm-next-up-stay"

// ─── What the slot decides, with no composition ───────────────────────────────

/**
 * FR-7 — the card's picture is the picture of **the episode the card names**, or none: the entry whose id is the next episode's, never
 * `episodes[currentEpIndex + 1]` (empty on a season's last episode, the wrong episode in a shuffle). Only the two modes that name an episode have
 * one; the two film modes (*a scene after the credits*, *nothing follows*) name none, and a next episode outside the player's list has no picture.
 * An empty list is "no picture", and the card draws no box for it.
 */
internal fun calmCardStills(mode: CreditsCardMode, episodes: List<PlayerEpisodeEntry>?, nextEpisodeId: String?): List<String?> {
    if (mode != CreditsCardMode.NEXT_EPISODE && mode != CreditsCardMode.STILL_WATCHING) return emptyList()
    if (episodes == null || nextEpisodeId == null) return emptyList()
    val stills = episodes.firstOrNull { it.id == nextEpisodeId }?.stillUrls.orEmpty()
    return if (stills.any { it != null }) stills else emptyList()
}

/**
 * FR-7, FR-8 — the ring runs down smoothly: during the second in which the number reads [countdown], the sweep goes from its share of [totalSecs]
 * to the next second's, so it reaches nothing as the number does. The number itself still changes once a second.
 */
internal fun calmRingFrom(countdown: Int, totalSecs: Int): Float =
    if (totalSecs <= 0) 0f else countdown.coerceIn(0, totalSecs).toFloat() / totalSecs

internal fun calmRingTo(countdown: Int, totalSecs: Int): Float = calmRingFrom((countdown - 1).coerceAtLeast(0), totalSecs)

/**
 * FR-7 — what the card says, by mode: the small line, an optional second small line, the big line and the line under it. The words are the shipped
 * player's: the episode's code (`S38E02`, R346's one spelling) beside the small line and its whole title as the big line, so a two-digit season
 * and a long title cost the title nothing. The round's `S3 · E2 · Toka` fits only a short title.
 */
internal data class CalmCardWords(val kicker: String?, val badge: String?, val big: String, val under: String?)

internal fun calmCardWords(
    mode: CreditsCardMode, isSeries: Boolean, shuffled: Boolean, nextCode: String?, nextTitle: String?,
    str: (String) -> String,
): CalmCardWords = when (mode) {
    CreditsCardMode.NEXT_EPISODE -> CalmCardWords(
        listOfNotNull(str(if (shuffled) "player.up_next_shuffled" else "player.up_next"), nextCode?.takeIf { it.isNotBlank() }).joinToString(" · "),
        null, nextTitle?.takeIf { it.isNotBlank() } ?: str("detail.episode"), null,
    )
    // FR-7 — *Are you still watching?* is the card's big line, with what would play under it: the question is what the viewer has to answer.
    CreditsCardMode.STILL_WATCHING -> CalmCardWords(null, null, str("player.still_watching"), calmCardNextLine(nextCode, nextTitle) ?: str("detail.episode"))
    CreditsCardMode.STINGER -> CalmCardWords(str("player.credits_kicker"), "★ ${str("player.stinger_badge")}", str("player.stinger_title"), null)
    CreditsCardMode.SKIP_CREDITS -> CalmCardWords(str("player.credits_kicker"), null, str(if (isSeries) "player.end_of_episode" else "player.end_of_movie"), null)
}

/** FR-7 — the next episode's line on the card: its code and its title, joined the way the paused page joins them. */
internal fun calmCardNextLine(label: String?, title: String?): String? =
    listOfNotNull(label?.takeIf { it.isNotBlank() }, title?.takeIf { it.isNotBlank() }).joinToString(" · ").ifEmpty { null }

// ─── Skip Intro ───────────────────────────────────────────────────────────────

/**
 * FR-7, FR-8 — Skip Intro in the slot: fades in rising [RaviloMotion.CALM_RISE_DP] over 240 ms and out over 200 ms; a cut under reduced motion.
 * [visible] is the shipped player's own `skipIntroPillVisible`.
 */
@Composable
internal fun BoxScope.CalmSkipIntroSlot(
    visible: Boolean, countdown: Int, totalSecs: Int, focused: Boolean, showRing: Boolean,
    surface: CalmSurface = CalmSurface.TV, onTap: (() -> Unit)? = null, controlsUp: Boolean = true, onHeight: ((Int) -> Unit)? = null,
    focusByPointer: Boolean = true,
) {
    val reduced = LocalReducedMotion.current
    val risePx = with(LocalDensity.current) { RaviloMotion.CALM_RISE_DP.dp.roundToPx() }
    AnimatedVisibility(
        visible = visible,
        enter = if (reduced) EnterTransition.None else fadeIn(tween(RaviloMotion.CALM_SKIP_IN_MS, easing = RaviloMotion.EASE)) +
            slideInVertically(tween(RaviloMotion.CALM_SKIP_IN_MS, easing = RaviloMotion.EASE)) { risePx },
        exit = if (reduced) ExitTransition.None else fadeOut(tween(RaviloMotion.CALM_SKIP_OUT_MS, easing = RaviloMotion.EASE)),
        modifier = calmSlotModifier(surface, controlsUp),
    ) {
        CalmSlotMeasured(onHeight) { CalmSkipIntro(countdown, totalSecs, focused, showRing, surface, onTap, focusByPointer) }
    }
}

/**
 * FR-7 — the pill on its own tight shade (so a white face stands out over a white sky), the white face in focus and a quiet face at rest. Its ring
 * shows only where the viewer's setting skips by itself ([showRing]); where it asks there is none, and a skip glyph stands there instead.
 */
@Composable
internal fun CalmSkipIntro(countdown: Int, totalSecs: Int, focused: Boolean, showRing: Boolean, surface: CalmSurface = CalmSurface.TV, onTap: (() -> Unit)? = null, focusByPointer: Boolean = true) {
    val shape = RoundedCornerShape(8.dp)
    val touch = surface != CalmSurface.TV   // a touch screen has no focus to show, and a mouse's click is its press (R298)
    val reduced = LocalReducedMotion.current
    // DEB-12011 — a pointer surface's key takes the theme's face, as the TV does; only the mouse's focus is the lifted grey ([focusByPointer], the chrome's DEB-11994 rule).
    val lift = touch && focusByPointer
    val onFace = focused && !lift
    // FR-24 — one surface: the slot's dark ground with the quiet 16 % lift over it, which the face in the theme's `focusRing` replaces in focus (or the lifted grey under a pointer).
    val rest by animateColorAsState(if (focused && lift) CalmTouchLifted else CalmSkipOnGround, calmSpec(reduced, RaviloMotion.CALM_FOCUS_MS), label = "calmSkipRest")
    val face = rememberFocusFace(onFace, shape, rest, RaviloTheme.colors.focusRing, RaviloMotion.CALM_FOCUS_SCALE)
    val theme = LocalRaviloTheme.current
    Row(
        Modifier
            .testTag(CALM_SKIP_INTRO_TAG)
            .calmTightShade(8.dp, calmSkipShadeStrength(theme), face)
            .then(face.modifier)
            .clip(shape)
            .then(if (onTap != null && touch) Modifier.pointerInput(onTap) { detectTapGestures(onTap = { onTap() }) } else Modifier)
            .heightIn(min = if (surface == CalmSurface.PHONE) 48.dp else 36.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val ink = rememberCalmInk(onFace)
        if (showRing) {
            Box(Modifier.testTag(SKIP_INTRO_RING_TAG).size(18.dp), contentAlignment = Alignment.Center) {
                CalmCountdownRing(countdown, totalSecs, 18.dp, 1.8.dp, ink)
                Canvas(Modifier.size(7.dp)) { drawPlayGlyph(ink) }
            }
        } else {
            Canvas(Modifier.size(12.dp)) { drawCalmForwardGlyph(ink) }
        }
        Text(str("player.skip_intro"), color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = SpaceGrotesk, maxLines = 1)
    }
}

// ─── The Next-up card ─────────────────────────────────────────────────────────

/**
 * FR-7, FR-8 — the card in the slot: fades in rising [RaviloMotion.CALM_NEXT_UP_RISE_DP] over 340 ms and then travels with the controls (FR-23: low
 * while they are hidden, one gap above the bar while they show); leaves by fading out over 200 ms. A cut under reduced motion. Like the shipped slot it keeps the face it was shown with while it
 * leaves, because the player's own inputs have moved on by then (DEB-10046).
 */
@Composable
internal fun BoxScope.CalmNextUpSlot(
    visible: Boolean, face: NextUpFace, nuFocus: NuFocus, shuffled: Boolean,
    surface: CalmSurface = CalmSurface.TV, onPrimaryTap: (() -> Unit)? = null, onStayTap: (() -> Unit)? = null,
    controlsUp: Boolean = true, onHeight: ((Int) -> Unit)? = null, focusByPointer: Boolean = true,
) {
    val reduced = LocalReducedMotion.current
    val risePx = with(LocalDensity.current) { RaviloMotion.CALM_NEXT_UP_RISE_DP.dp.roundToPx() }
    // Not state: the slot recomposes when [visible] changes, and a face written while shown is what a recomposition on leaving reads.
    val held = remember { arrayOfNulls<NextUpFace>(1) }
    if (visible || held[0] == null) held[0] = face
    val shown = held[0] ?: face
    AnimatedVisibility(
        visible = visible,
        enter = if (reduced) EnterTransition.None else fadeIn(tween(RaviloMotion.CALM_NEXT_UP_IN_MS, easing = RaviloMotion.EASE)) +
            slideInVertically(tween(RaviloMotion.CALM_NEXT_UP_IN_MS, easing = RaviloMotion.EASE)) { risePx },
        exit = if (reduced) ExitTransition.None else fadeOut(tween(RaviloMotion.CALM_NEXT_UP_OUT_MS, easing = RaviloMotion.EASE)),
        modifier = calmSlotModifier(surface, controlsUp),
    ) {
        CalmSlotMeasured(onHeight) { CalmNextUpCard(shown, nuFocus, shuffled, surface, onPrimaryTap, onStayTap, focusByPointer) }
    }
}

@Composable
internal fun CalmNextUpCard(
    face: NextUpFace, nuFocus: NuFocus, shuffled: Boolean,
    surface: CalmSurface = CalmSurface.TV, onPrimaryTap: (() -> Unit)? = null, onStayTap: (() -> Unit)? = null, focusByPointer: Boolean = true,
) {
    val lang = LocalLang.current
    val words = calmCardWords(face.mode, face.isSeries, shuffled, face.nextEpLabel, face.nextEpTitle) { t(it, lang) }
    val hasPicture = face.nextEpStillUrls.any { it != null }
    val ringed = face.mode == CreditsCardMode.NEXT_EPISODE
    val primary = when (face.mode) {
        CreditsCardMode.NEXT_EPISODE -> str("player.play_in", mapOf("secs" to face.countdown.toString()))
        CreditsCardMode.STINGER -> str("player.skip_to_scene")
        CreditsCardMode.SKIP_CREDITS -> str("player.skip_credits")
        CreditsCardMode.STILL_WATCHING -> str("player.continue_watching")
    }
    val secondary = str(if (face.mode == CreditsCardMode.STILL_WATCHING) "player.back" else "player.watch_credits")
    val playsNext = face.mode == CreditsCardMode.NEXT_EPISODE || face.mode == CreditsCardMode.STILL_WATCHING
    Column(
        Modifier
            .testTag(NEXT_UP_CARD_TAG)
            .calmTightShade(10.dp, wide = true)
            .widthIn(min = 240.dp, max = 304.dp)
            .width(IntrinsicSize.Max)
            .clip(RoundedCornerShape(10.dp))
            .background(CalmCardGround)
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(10.dp))
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // FR-7 — the picture of the episode the card names, or none: no empty box (the two film modes, a season's last episode).
            if (hasPicture) {
                Box(
                    Modifier.testTag(CALM_NEXT_UP_PICTURE_TAG).width(100.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A1D28)),
                    contentAlignment = Alignment.BottomEnd,
                ) {
                    EpisodeTriptych(stillUrls = face.nextEpStillUrls, modifier = Modifier.matchParentSize())
                    if (ringed) CalmRingDisc(face.countdown, face.totalSecs, Modifier.padding(5.dp))
                }
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                words.kicker?.let {
                    Text(it, color = CalmCardSoft, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp, maxLines = 1)
                }
                words.badge?.let { Text(it, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(top = 2.dp)) }
                Text(
                    words.big, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
                )
                words.under?.let { Text(it, color = CalmCardSoft, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp)) }
            }
            // With no picture to stand on, the ring stands at the text's end instead of an empty box.
            if (ringed && !hasPicture) CalmRingDisc(face.countdown, face.totalSecs, Modifier.padding(start = 8.dp))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CalmSlotButton(primary, if (playsNext) CalmGlyph.PLAY else CalmGlyph.FORWARD, focused = nuFocus == NuFocus.PLAY, tag = CALM_NEXT_UP_PRIMARY_TAG, surface = surface, onTap = onPrimaryTap, focusByPointer = focusByPointer)
            CalmSlotButton(secondary, CalmGlyph.NONE, focused = nuFocus == NuFocus.STAY, tag = CALM_NEXT_UP_STAY_TAG, surface = surface, onTap = onStayTap, focusByPointer = focusByPointer)
        }
    }
}

private enum class CalmGlyph { NONE, PLAY, FORWARD }

/**
 * A button of the card: the white face in focus, an outline at rest — never a ring on the face (FR-4). On the phone (and under a mouse) there is no
 * focus to show (R298): the button the card would press is a lifted grey fill, white ink, and a tap or a click presses it (phone-07).
 */
@Composable
private fun CalmSlotButton(label: String, glyph: CalmGlyph, focused: Boolean, tag: String, surface: CalmSurface = CalmSurface.TV, onTap: (() -> Unit)? = null, focusByPointer: Boolean = true) {
    val reduced = LocalReducedMotion.current
    val shape = RoundedCornerShape(8.dp)
    val touch = surface != CalmSurface.TV
    // DEB-12111 (FR-24) — the desktop's key is the theme's face, its mouse's focus the lift; the phone has no key focus to show, so it always lifts.
    val lift = touch && (focusByPointer || surface == CalmSurface.PHONE)
    val onFace = focused && !lift
    val rest by animateColorAsState(if (focused && lift) CalmTouchLifted else Color(0x800A0C13), calmSpec(reduced, RaviloMotion.CALM_FOCUS_MS), label = "calmSlotRest")
    val face = rememberFocusFace(onFace, shape, rest, RaviloTheme.colors.focusRing, RaviloMotion.CALM_FOCUS_SCALE)
    val ink = rememberCalmInk(onFace)
    val outline by animateColorAsState(if (focused) Color.Transparent else Color.White.copy(alpha = 0.34f), calmSpec(reduced, RaviloMotion.CALM_FOCUS_MS), label = "calmSlotOutline")
    Row(
        Modifier
            .testTag(tag)
            .then(face.modifier)
            .clip(shape)
            .border(1.dp, outline, shape)
            .then(if (onTap != null && touch) Modifier.pointerInput(onTap) { detectTapGestures(onTap = { onTap() }) } else Modifier)
            .heightIn(min = if (surface == CalmSurface.PHONE) 48.dp else 33.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (glyph != CalmGlyph.NONE) Canvas(Modifier.size(9.dp)) { if (glyph == CalmGlyph.PLAY) drawPlayGlyph(ink) else drawCalmForwardGlyph(ink) }
        Text(label, color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = SpaceGrotesk, maxLines = 1)
    }
}

// ─── The ring ─────────────────────────────────────────────────────────────────

/** FR-7 — the ring on the picture's corner, on a dark disc so it reads over any still. Decoration beside a label: hidden from a screen reader. */
@Composable
private fun CalmRingDisc(countdown: Int, totalSecs: Int, modifier: Modifier) {
    Box(
        modifier.testTag(CALM_NEXT_UP_RING_TAG).size(22.dp).clip(CircleShape).background(Color(0xC70A0C13)).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) { CalmCountdownRing(countdown, totalSecs, 16.dp, 2.dp, Color.White) }
}

/**
 * FR-7, FR-8 — a ring that runs down **linearly**, [RaviloMotion.CALM_RING_MS_PER_SECOND] for each second the number holds, instead of jumping once
 * a second. Under reduced motion it steps once a second, as the shipped ring does.
 */
@Composable
internal fun CalmCountdownRing(countdown: Int, totalSecs: Int, size: Dp, stroke: Dp, ink: Color, modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    val sweep = remember { Animatable(calmRingFrom(countdown, totalSecs)) }
    LaunchedEffect(countdown, totalSecs, reduced) {
        sweep.snapTo(calmRingFrom(countdown, totalSecs))
        if (!reduced) sweep.animateTo(calmRingTo(countdown, totalSecs), tween(RaviloMotion.CALM_RING_MS_PER_SECOND, easing = LinearEasing))
    }
    Canvas(modifier.size(size).clearAndSetSemantics { }) {
        val w = stroke.toPx()
        val inset = w / 2
        val arcSize = Size(this.size.width - w, this.size.height - w)
        drawArc(ink.copy(alpha = 0.3f), 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(w))
        if (sweep.value > 0f) drawArc(ink, -90f, 360f * sweep.value, false, Offset(inset, inset), arcSize, style = Stroke(w, cap = StrokeCap.Round))
    }
}

// ─── Faces and shades ─────────────────────────────────────────────────────────

private val CalmSlotGround = Color(0xC70A0C13)
private val CalmCardGround = Color(0xF20E1119)
private val CalmSkipRest = Color.White.copy(alpha = 0.16f)
/** Skip Intro at rest: the quiet 16 % lift laid on the slot's ground, as one colour, so the face in focus replaces both. */
private val CalmSkipOnGround = CalmSkipRest.compositeOver(CalmSlotGround)
private val CalmTouchLifted = Color.White.copy(alpha = 0.26f)
private val CalmCardSoft = Color(0xFFB4B9CE)

/**
 * FR-4, FR-7, FR-24 — a shade in the control's own shape, tight to it: a wide soft ground read as a smudge on a bright sky, and one that fades at once left a
 * face in focus under 3 : 1 against white video. Built of a few rounded rectangles of falling alpha, so it needs no blur. [wide] is the card's.
 * [strength] is the alpha the rings share between them (today's 0.64; FR-24 raises it for the mid-tone `focusRing` of aurora and graphite). With a [face] the shade is
 * drawn at the face's growing scale, so the pixel beside the face's side keeps all its rings instead of sitting under the grown face (REPORT.md §2).
 */
private fun Modifier.calmTightShade(radius: Dp, strength: Float = 0.64f, face: FocusFace? = null, wide: Boolean = false): Modifier = drawBehind {
    val reach = (if (wide) 22.dp else 12.dp).toPx()
    val steps = 6
    val k = if (face == null) 1f else 1f + (RaviloMotion.CALM_FOCUS_SCALE - 1f) * face.fraction()
    withTransform({ scale(k, k, Offset(size.width / 2f, size.height / 2f)) }) {
        for (i in steps downTo 1) {
            val grow = reach * i / steps
            val a = strength * (1f - (i - 1f) / steps) / 3f
            drawRoundRect(
                Color.Black.copy(alpha = a), Offset(-grow, -grow), Size(size.width + 2 * grow, size.height + 2 * grow),
                CornerRadius(radius.toPx() + grow),
            )
        }
    }
}

/** ▶▶ — Skip to scene, Skip credits, and Skip Intro where it asks. */
private fun DrawScope.drawCalmForwardGlyph(c: Color) {
    for (dx in listOf(0f, size.width * 0.46f)) {
        drawPath(Path().apply { moveTo(dx, size.height * 0.12f); lineTo(dx + size.width * 0.54f, size.height / 2); lineTo(dx, size.height * 0.88f); close() }, c)
    }
}

