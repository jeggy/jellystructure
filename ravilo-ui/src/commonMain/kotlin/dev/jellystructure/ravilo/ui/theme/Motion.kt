package dev.jellystructure.ravilo.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Centralized motion tokens (R89). The single source of truth for the app's motion language —
 * mirrors [RaviloColors] / [RaviloDimens]. Before this, every component hardcoded its own spring /
 * tween inline, so the feel drifted between surfaces and couldn't be tuned in one place.
 *
 * Direction (restrained, Netflix-style): **fast, draw-only, subtle**. Responsiveness and zero jank
 * over flashiness. The focus springs preserve the R42/R43-tuned snappy feel verbatim; transitions
 * are short; the image crossfade is a "settle," not a "pop."
 *
 * Focus animations are still expected to run draw-only (scale + shadow in a `graphicsLayer`, ring in
 * `drawWithCache`) at every call site so the lazy list's focused-bounds never chases the scale.
 */
object RaviloMotion {
    // ── Focus springs ──────────────────────────────────────────────────────────
    // Snappier surfaces (tiles, channel cards, cast circles): StiffnessMedium settles fast.
    // Softer UI (buttons, season pills, episode cards): StiffnessMediumLow reads gentler.
    const val FOCUS_DAMPING = 0.8f
    const val FOCUS_STIFFNESS = Spring.StiffnessMedium
    const val SOFT_DAMPING = 0.65f
    const val SOFT_STIFFNESS = Spring.StiffnessMediumLow

    /** Snappy focus spring for content tiles / channel cards / cast circles (R43). */
    fun <T> focusSpring(): SpringSpec<T> = spring(dampingRatio = FOCUS_DAMPING, stiffness = FOCUS_STIFFNESS)

    /** Softer focus spring for buttons / season pills / episode cards. */
    fun <T> softSpring(): SpringSpec<T> = spring(dampingRatio = SOFT_DAMPING, stiffness = SOFT_STIFFNESS)

    // ── Focus scale constants (draw-only graphicsLayer) ─────────────────────────
    const val TILE_FOCUS_SCALE = 1.10f
    const val BUTTON_FOCUS_SCALE = 1.06f
    const val CARD_FOCUS_SCALE = 1.06f   // episode cards
    const val PILL_FOCUS_SCALE = 1.06f   // season picker
    const val CAST_FOCUS_SCALE = 1.12f

    // ── Focus ring (DEB-2204, FR-1) ─────────────────────────────────────────────
    // The mockup's `.tile` border / `.btn` box-shadow transition: `.2s` on `--ease`. The ring's alpha and
    // colour tween over this in both directions; its width never moves.
    const val FOCUS_RING_MS = 200
    val EASE = CubicBezierEasing(0.22f, 0.61f, 0.36f, 1f)   // ravilo.css --ease: cubic-bezier(.22,.61,.36,1)

    // ── Image loading (R87) ─────────────────────────────────────────────────────
    // A short "settle," not the 600ms global "pop." Coil skips the crossfade for memory-cache hits,
    // so prefetched (R88) / revisited images appear instantly with no fade.
    const val IMAGE_CROSSFADE_MS = 220

    // ── Hero carousel (R58 / R91) ───────────────────────────────────────────────
    const val HERO_CROSSFADE_IN_MS = 600
    const val HERO_CROSSFADE_OUT_MS = 400
    const val HERO_DOT_TWEEN_MS = 300
    // R91 Ken Burns: gentle drift end-scale + travel time. Travel ≥ the auto-advance dwell so the
    // drift never visibly stalls before the slide changes.
    const val HERO_KEN_BURNS_SCALE = 1.05f
    const val HERO_KEN_BURNS_TRAVEL_MS = 9_000

    // ── Screen transitions (R92) ────────────────────────────────────────────────
    // Short directional slide + fade. Push slides in from the trailing edge; pop mirrors it.
    const val SCREEN_ENTER_MS = 220
    const val SCREEN_EXIT_MS = 160

    // ── Player chrome (R90) ─────────────────────────────────────────────────────
    const val CHROME_FADE_IN_MS = 300
    const val CHROME_FADE_OUT_MS = 200
    const val PAUSE_FLASH_IN_MS = 80
    const val PAUSE_FLASH_OUT_MS = 450
    const val PAUSE_FLASH_FROM_SCALE = 0.9f
    const val PAUSE_FLASH_TO_SCALE = 1.4f
    const val NEXT_UP_SLIDE_MS = 340

    // ── The calm player (DEB-9778, FR-8) ────────────────────────────────────────
    // Two curves, no spring, no overshoot, nothing loops: arrivals and leavings ease out ([EASE]); journeys across the screen ease both
    // ways. Durations are starting values, tuned on a set in the experimental build — each one named here and nowhere else.
    val EASE_JOURNEY = CubicBezierEasing(0.45f, 0f, 0.2f, 1f)
    /** The chrome's arrival: the bar first, the row [CALM_ROW_DELAY_MS] later, the logo [CALM_LOGO_DELAY_MS] later; each rises [CALM_RISE_DP]. */
    const val CALM_ROW_DELAY_MS = 40
    const val CALM_LOGO_DELAY_MS = 80
    const val CALM_RISE_DP = 12
    /** ▶ / ❚❚ — the old glyph fades as the new one grows from [CALM_GLYPH_FROM_SCALE]. */
    const val CALM_PLAY_SWAP_MS = 120
    const val CALM_GLYPH_FROM_SCALE = 0.8f
    /** Focus moves — the old face fades to rest as the new one fills and grows. */
    const val CALM_FOCUS_MS = 150
    const val CALM_FOCUS_SCALE = 1.05f
    const val CALM_PLAY_FOCUS_SCALE = 1.07f
    /** The bar takes focus — it thickens and the knob grows; the preview fades in over [CALM_PREVIEW_FADE_MS]. */
    const val CALM_BAR_FOCUS_MS = 150
    const val CALM_PREVIEW_FADE_MS = 120
    /** FR-8 — a panel opens fading in rising [CALM_RISE_DP] from its button, and closes by fading out. */
    const val CALM_PANEL_IN_MS = 200
    const val CALM_PANEL_OUT_MS = 160
    /** FR-8 — Left or Right between lists: one list goes quiet as the other lights, and the heading line follows. */
    const val CALM_LIST_MS = 150
    /** FR-8 — a track is chosen: the old tick fades and the new one grows from [CALM_TICK_FROM_SCALE]; then the hold (FR-5 rule 4) and the close. */
    const val CALM_TICK_MS = 160
    const val CALM_TICK_FROM_SCALE = 0.6f
    /** FR-6, FR-8 — paused: the dim deepens and the title rises over [CALM_PAUSE_MS], the synopsis and the hint fade in [CALM_SYNOPSIS_DELAY_MS] later; playing takes [CALM_UNPAUSE_MS] to settle back. */
    const val CALM_PAUSE_MS = 240
    const val CALM_SYNOPSIS_DELAY_MS = 80
    const val CALM_SYNOPSIS_OUT_MS = 100
    const val CALM_UNPAUSE_MS = 360
    /** FR-6 — [CALM_PAGE_AFTER_MS] of paused with no key, and the page arrives: the logo travels and grows, the clock grows, the wash comes in over [CALM_PAGE_MS]. Starting values, tuned on a set. */
    const val CALM_PAGE_AFTER_MS = 5_000L
    const val CALM_PAGE_MS = 700
    /** FR-8 — play from the page: the same journey back, in half the time. */
    const val CALM_PAGE_BACK_MS = 360
    /** FR-8 — the page's next episode fades in rising [CALM_RISE_DP], [CALM_PAGE_NEXT_DELAY_MS] in, over [CALM_PAGE_NEXT_MS]. */
    const val CALM_PAGE_NEXT_MS = 320
    const val CALM_PAGE_NEXT_DELAY_MS = 420
    /** FR-6 — what the page does to the picture's dim: it lifts so the picture can be read (the design's `.10`), and 0.34 with a panel open. */
    const val CALM_PAGE_DIM = 0.10f
    const val CALM_PAGE_PANEL_DIM = 0.34f
    const val CALM_PAGE_LOGO_UP = 1.5f
    const val CALM_PAGE_CLOCK_UP = 2.6f

    /** FR-7, FR-8 — Skip Intro arrives fading in rising [CALM_RISE_DP] / leaves fading out; the Next-up card arrives rising [CALM_NEXT_UP_RISE_DP] and then never moves / leaves fading out. */
    const val CALM_SKIP_IN_MS = 240
    const val CALM_SKIP_OUT_MS = 200
    const val CALM_NEXT_UP_IN_MS = 340
    const val CALM_NEXT_UP_OUT_MS = 200
    const val CALM_NEXT_UP_RISE_DP = 24
    /** FR-7, FR-8 — the countdown ring runs down linearly, one second of sweep for each second the number holds. */
    const val CALM_RING_MS_PER_SECOND = 1000

    // ── Server-message toast (R152) ─────────────────────────────────────────────
    const val TOAST_TRANSITION_MS = 340

    // ── Focus detail J — the row opens (R240) ───────────────────────────────────
    // FR-R240-7: the mockup's tile grows 210dp→300dp; Compose's own POSTER_W (155dp, Tile.kt) is a
    // different base scale, so the RATIO is what's reused, applied to whatever width the tile is
    // actually laid out at (post tileScale) rather than the mockup's literal dp numbers.
    const val ROW_OPEN_WIDTH_SCALE = 300f / 210f
    const val ROW_OPEN_TWEEN_MS = 220   // mirrors ravilo.css .jopen / jp-open .22s

    // ── J's own backdrop (R242) ─────────────────────────────────────────────────
    // Deliberately slower than ROW_OPEN_TWEEN_MS (FR-R242-3) — the panel snaps into its slot, the
    // room around it catches up a beat later. Mirrors ravilo.css .jbg's .5s/.jbg-img's .6s.
    const val ROW_OPEN_BG_FADE_IN_MS = 550
    const val ROW_OPEN_BG_FADE_OUT_MS = 500
}

/**
 * DEB-2204 (FR-4) — whether this spec's motion is off: the focus ring (FR-1) and the player's scale and glow
 * (FR-2) jump to their end values. Provided once at the app root from [dev.jellystructure.ravilo.ui.seams.systemPrefersReducedMotion],
 * read once per root composition. Animations this spec did not add are unchanged.
 */
val LocalReducedMotion = staticCompositionLocalOf { false }
