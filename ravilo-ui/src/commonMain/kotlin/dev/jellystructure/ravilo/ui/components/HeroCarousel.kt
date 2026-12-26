package dev.jellystructure.ravilo.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import dev.jellystructure.ravilo.ui.i18n.str
import androidx.compose.foundation.clickable
import dev.jellystructure.ravilo.ui.LocalServerBaseUrl
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.seams.rememberAppOnScreen
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.accentGradient
import dev.jellystructure.shared.tv.Hero
import dev.jellystructure.shared.tv.MediaCard
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest

/** R338 (FR-R338-2) — the hero sits on artwork, so it keeps dark tokens in a light theme ([KeepDark]). */
@Composable
fun HeroCarousel(
    items: List<Hero>,
    focusRequester: FocusRequester,
    heightDp: Dp = 460.dp,
    autoAdvanceSeconds: Int = 7,
    onOpenDetail: (MediaCard) -> Unit = {},
    onUp: (() -> Unit)? = null,
    onDown: (() -> Unit)? = null,
    driftEnabled: () -> Boolean = { true },
    /** DEB-4283 — false while the hero is scrolled out of sight: the auto-advance holds (no slide change, no crossfade). */
    inView: () -> Boolean = { true },
    /** R337 — a computer's hero carries *Play* beside *More Info* (the TV's is button-less: OK opens the title). */
    onPlay: ((MediaCard) -> Unit)? = null,
    /** R365 (FR-R365-10) — the slide to start on (a hero id) and where the showing slide is reported. */
    initialHeroId: String? = null,
    onActiveChanged: (String) -> Unit = {},
) {
    // The layout is read here, outside KeepDark (which only swaps the colours).
    val desk = dev.jellystructure.ravilo.ui.theme.isDesktopLayout
    dev.jellystructure.ravilo.ui.theme.KeepDark {
        HeroCarouselContent(items, focusRequester, heightDp, autoAdvanceSeconds, onOpenDetail, onUp, onDown, driftEnabled, inView, desk, onPlay,
            initialHeroId, onActiveChanged)
    }
}

@Composable
private fun HeroCarouselContent(
    items: List<Hero>,
    focusRequester: FocusRequester,
    heightDp: Dp = 460.dp,
    autoAdvanceSeconds: Int = 7,
    onOpenDetail: (MediaCard) -> Unit = {},
    onUp: (() -> Unit)? = null,
    onDown: (() -> Unit)? = null,
    /** R101: Ken Burns drifts only while this is true (false ⇒ frozen). HomeScreen passes
     *  `!isScrollInProgress` so the hero stops its per-frame scaled redraw during a scroll gesture. */
    driftEnabled: () -> Boolean = { true },
    inView: () -> Boolean = { true },
    desk: Boolean = false,
    onPlay: ((MediaCard) -> Unit)? = null,
    /** R365 (FR-R365-10) — the slide to start on (a hero's id, kept by the page's store across the detail page and
     *  back); a hero that is gone (a refresh re-ordered or dropped it) starts at slide 1. */
    initialHeroId: String? = null,
    /** R365 (FR-R365-10) — told the id of the slide now showing, so the store can keep it. */
    onActiveChanged: (String) -> Unit = {},
) {
    val colors = RaviloTheme.colors
    val sora = Sora
    // DEB-5838 (FR-7) — under reduced motion the hero is still: no auto-advance, no drift, a cut between slides.
    val reducedMotion = LocalReducedMotion.current

    // R257 (FR-R257-4) — shared with the detail heroes; see HeroScrims.
    val heroScrims = rememberHeroScrims()
    val tintGradient = heroScrims.tint
    val floorGradient = heroScrims.homeFloor

    var activeIndex by remember { mutableIntStateOf(heroStartIndex(items.map { it.item.id }, initialHeroId)) }
    var resetTick   by remember { mutableIntStateOf(0) }
    // DEB-10684 (FR-R374-5..7) — whether the remote is on the hero, and where the advance count stands. Read only by
    // HeroDots / HeroKeyHint, so a focus move recomposes those and not the slide.
    val heroFocused = remember { mutableStateOf(false) }
    val countdown = remember { HeroCountdown() }
    // R374 — the hero draws no focus ring (reverses R350 FR-R350-8's hero ring, owner 2026-10-04). It is still the
    // focus target on arrival (R53); Left/Right page it, Up/Down/OK as before.

    // DEB-10667 (FR-7, am. 2026-12-25) — a select within 1,500 ms of an auto-advance opens the slide shown before it.
    val graceScope = rememberCoroutineScope()
    val grace = remember { HeroAdvanceGrace(graceScope) }
    // The select every route shares (OK/Enter/tap, a computer's Play and More info): the slide the viewer was reading, and
    // the hero goes back to it in the same step, so Back from the title shows it (FR-R365-10).
    val select: (((MediaCard) -> Unit)?) -> Unit = { open ->
        val read = grace.take()
        if (read != null && read in items.indices) { activeIndex = read; resetTick++ }
        open?.invoke(items[(read?.takeIf { it in items.indices } ?: activeIndex).coerceIn(0, items.lastIndex)].item)
    }

    // DEB-5838 (FR-7) — a pointer over the hero holds the slide (a click on Play or More info acts on the slide seen).
    // Only the interval lambda reads it, so a hover never recomposes the hero.
    val hoverSource = remember { MutableInteractionSource() }
    val hovered = remember { mutableStateOf(false) }
    LaunchedEffect(hoverSource) { hoverSource.interactions.collect { hovered.value = heroHoverAfter(hovered.value, it) } }

    if (items.isEmpty()) return
    // The heroes list can change size under us (R33 live config push). Never index past its end —
    // coerce on read (guards the frame before the effect runs) and snap a now-stale cursor back to
    // the start so the dots / auto-advance stay consistent.
    LaunchedEffect(items.size) { if (activeIndex > items.lastIndex) { activeIndex = 0; resetTick++ } }
    val active = items[activeIndex.coerceIn(0, items.lastIndex)]

    // R91: Ken Burns drift — each slide starts at 1.0 and drifts to 1.05 over ~9s.
    // Animatable.value is a snapshot State read inside graphicsLayer (draw-only, no recompose per frame).
    // R101: frozen while the home list is actively scrolling — collectLatest cancels the in-flight
    // drift the moment driftEnabled() flips false (kbScale holds its value), and resumes it over the
    // remaining distance when scrolling settles. Removes the full-width hero's per-frame scaled redraw
    // from competing with the scroll's frame budget.
    val kbScale = remember { Animatable(1.0f) }
    LaunchedEffect(activeIndex, reducedMotion) {
        items.getOrNull(activeIndex)?.let { onActiveChanged(it.item.id) }   // R365 (FR-R365-10)
        kbScale.snapTo(1.0f)  // instant reset; the 600ms crossfade covers the snap
        if (reducedMotion) return@LaunchedEffect   // DEB-5838 (FR-7) — scale stays 1.0
        snapshotFlow { driftEnabled() }
            .collectLatest { enabled ->
                if (!enabled) return@collectLatest
                val span = RaviloMotion.HERO_KEN_BURNS_SCALE - 1.0f
                val remaining = RaviloMotion.HERO_KEN_BURNS_SCALE - kbScale.value
                if (remaining <= 0f) return@collectLatest
                val ms = (RaviloMotion.HERO_KEN_BURNS_TRAVEL_MS * (remaining / span)).toInt()
                // R383 (FR-R383-3) — stepped, not `animateTo`: a tween asks for a frame on every vsync for the whole 9 s, and
                // the hero never settles (it restarts every slide), so a window showing Home drew 120 frames/s on a 120 Hz Mac
                // (38 % of a core, DEB-1523). A 5 % drift over 9 s moves about 7 px a second: 15 steps a second is not visible.
                val from = kbScale.value
                val mark = kotlin.time.TimeSource.Monotonic.markNow()
                while (true) {
                    val f = (mark.elapsedNow().inWholeMilliseconds.toFloat() / ms).coerceIn(0f, 1f)
                    kbScale.snapTo(from + (RaviloMotion.HERO_KEN_BURNS_SCALE - from) * f)
                    if (f >= 1f) break
                    kotlinx.coroutines.delay(HERO_DRIFT_STEP_MS)
                }
            }
    }

    // R88: warm the next 2 slides' backdrop + logo before auto-advance fires.
    // DEB-6761 (DEB-4390, FR-4, am. 2) — and only while the app is on screen: a backgrounded Ravilo makes no requests (FR-R293-2).
    val onScreen = rememberAppOnScreen()
    val onScreenState = androidx.compose.runtime.rememberUpdatedState(onScreen)
    if (items.size > 1 && onScreen) {
        val prefetchCtx  = LocalPlatformContext.current
        val prefetchBase = LocalServerBaseUrl.current
        LaunchedEffect(activeIndex, prefetchBase) {
            val loader = SingletonImageLoader.get(prefetchCtx)
            for (offset in 1..2) {
                val next = items[(activeIndex + offset) % items.size]
                listOfNotNull(next.backdropUrl, next.logoUrl).forEach { url ->
                    val r = if (url.startsWith("/") && prefetchBase.isNotBlank()) "$prefetchBase$url" else url
                    loader.enqueue(ImageRequest.Builder(prefetchCtx).data(r).build())
                }
            }
        }
    }

    // Auto-advance; resets when the user manually changes slide. 0 seconds = off.
    val advances = heroAutoAdvances(autoAdvanceSeconds, items.size, reducedMotion)
    if (advances) {
        LaunchedEffect(resetTick, autoAdvanceSeconds) {
            // DEB-10684 (FR-R374-5) — the countdown bar shows this very count: it starts when the wait starts, holds when the wait is dropped.
            var started: kotlinx.coroutines.Job? = null
            val onCounting: (Boolean) -> Unit = { counting ->
                started?.cancel()
                countdown.counting = counting
                countdown.startNanos = HERO_COUNT_PENDING
                if (counting) started = launch { countdown.startNanos = withFrameNanos { it } }
            }
            // DEB-4283 (FR-R383-3) — the interval runs only while the hero can be seen: a slide change off screen is a
            // crossfade, a backdrop decode and ~35 frames drawn for nobody (Stue TV, Home rows 3-5).
            // DEB-6761 (FR-4, am. 2) — off screen the hero holds still: a TV put into standby on Home comes back on the slide it left.
            awaitHeroAdvance(autoAdvanceSeconds * 1_000L, onCounting) { heroMayAdvance(inView(), onScreenState.value, hovered.value) }
            grace.arm(activeIndex)
            activeIndex = (activeIndex + 1) % items.size
            resetTick++
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp)
            // R114: clip the hero to its bounds so the Ken Burns scale on the backdrop can't bleed
            // past the box — otherwise the scaled image overflows below the scrim gradients
            // (which only fill the box) and shows a thin un-darkened line at the very bottom edge.
            .clipToBounds()
            .hoverable(hoverSource)
            // R53: the whole hero is one focusable surface — select opens detail, Left/Right page the
            // carousel (cyclic, since a full-bleed hero has no horizontal neighbour).
            // Bug fix: onDown used to be omitted, relying on native focus search to drop into the
            // channel rail / first content row — but the hero's focus box spans the full width while
            // the row below is left-anchored, so the "nearest" candidate was often the 2nd tile, not
            // the 1st (confirmed live on soveværelse TV). The caller now bridges explicitly, like onUp.
            .dpadFocusable(
                focusRequester = focusRequester,
                onFocused = { heroFocused.value = true },
                onBlurred = { heroFocused.value = false },
                onLeft  = { grace.clear(); activeIndex = (activeIndex - 1 + items.size) % items.size; resetTick++ },
                onRight = { grace.clear(); activeIndex = (activeIndex + 1) % items.size; resetTick++ },
                onUp    = onUp,
                onDown  = onDown,
                onSelect = { select(onOpenDetail) },
            )
            // R121: touch-swipe paging for the phone/web targets — drag left → next, right → previous
            // (same cyclic step as the D-pad). Inert on TV (no pointer drag); horizontal-only so it
            // doesn't fight the home list's vertical scroll.
            .pointerInput(items.size) {
                if (items.size <= 1) return@pointerInput
                val threshold = 56.dp.toPx()
                var dragTotal = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dragTotal = 0f },
                    onDragEnd = {
                        when {
                            dragTotal <= -threshold -> { grace.clear(); activeIndex = (activeIndex + 1) % items.size; resetTick++ }
                            dragTotal >=  threshold -> { grace.clear(); activeIndex = (activeIndex - 1 + items.size) % items.size; resetTick++ }
                        }
                    },
                ) { change, dragAmount -> dragTotal += dragAmount; change.consume() }
            },
    ) {
        // Backdrop image, crossfades between slides. R87: a neutral surface paints under the backdrop
        // while it loads so the hero never flashes blank (Hero carries no brand color of its own).
        AnimatedContent(
            targetState = active.backdropUrl,
            transitionSpec = { heroSlideTransition(reducedMotion) },
            label = "heroBg",
        ) { url ->
            RemoteImage(
                url = url,
                contentDescription = null,
                // R91: Ken Burns scale applied draw-only so it never recomposes the carousel on
                // animation frames.
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = kbScale.value
                        scaleY = kbScale.value
                    },
                alignment = RaviloDimens.heroBackdropAlignment,
                placeholderColor = colors.surface,
            )
        }

        // Horizontal tint — pulls the left third dark so text stays readable
        Box(modifier = Modifier.fillMaxSize().background(tintGradient))
        // Vertical floor — fades bottom to bg colour for seamless row entry
        Box(modifier = Modifier.fillMaxSize().background(floorGradient))

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(
                    start  = raviloHPad,
                    bottom = if (desk) 30.dp else RaviloDimens.heroBodyBot,
                    end    = 40.dp,
                ),
        ) {
            // Operator badge — "New Season", "4K", "Top 10", etc.
            val badge = active.badge
            if (!badge.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .background(colors.accentGradient, RoundedCornerShape(5.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = badge.uppercase(),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = sora,
                        letterSpacing = 0.8.sp,
                    )
                }
                Spacer(Modifier.height(10.dp))
            }
            // Kicker — tagline from Hero or genre fallback
            val kicker = active.taglineKicker ?: active.item.genre
            if (!kicker.isNullOrEmpty()) {
                Text(
                    text = kicker.uppercase(),
                    color = colors.accentSecondary,
                    fontSize = if (desk) 11.5.sp else 14.sp,
                    fontWeight = if (desk) FontWeight.Bold else FontWeight.SemiBold,
                    fontFamily = sora,
                    letterSpacing = if (desk) 1.6.sp else 1.5.sp,
                )
                Spacer(Modifier.height(if (desk) 10.dp else 8.dp))
            }

            // R130: clearlogo when it loads, else the title as readable text — a missing or 404 logo
            // (the server always sends a logo proxy URL) no longer leaves a blank space.
            TitleLogoOrText(
                logoUrl = active.logoUrl, logoInk = active.logoInk,
                title = active.item.title,
                logoModifier = if (desk) Modifier.height(74.dp).width(280.dp) else Modifier.height(80.dp).width(300.dp),
            )

            // Meta: year · rating
            // Bug fix: remember()ed like the equivalent computation in SeriesDetailScreen/
            // MovieDetailScreen — this recomputed on every recomposition (every activeIndex change
            // from D-pad paging or the auto-advance timer) despite being trivial, stable input.
            val meta = remember(active.item.year, active.item.rating) {
                listOfNotNull(active.item.year?.toString(), active.item.rating).joinToString(" · ")
            }
            if (desk) {
                // `.meta` — the year in plain type, the rating as a tag.
                if (active.item.year != null || !active.item.rating.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        active.item.year?.let { Text(it.toString(), color = colors.textSecondary, fontSize = 13.sp, fontFamily = sora) }
                        active.item.rating?.takeIf { it.isNotBlank() }?.let {
                            Text(it, color = colors.text, fontSize = 12.sp, fontFamily = sora,
                                modifier = Modifier.background(colors.fg.copy(alpha = 0.10f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp))
                        }
                    }
                }
            } else if (meta.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = meta,
                    color = colors.textDim,
                    fontSize = 15.sp,
                    fontFamily = sora,
                )
            }

            // Synopsis — overview from the hero item (server-provided)
            val synopsis = active.synopsis
            if (!synopsis.isNullOrBlank()) {
                Spacer(Modifier.height(if (desk) 12.dp else 10.dp))
                Text(
                    text = synopsis,
                    color = colors.textSecondary,
                    fontSize = if (desk) 13.5.sp else 14.sp,
                    lineHeight = 20.sp,
                    fontFamily = sora,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(if (desk) 480.dp else 560.dp),
                )
            }

            // R337 — a computer's hero has its buttons (`.btns`): a pointer wants something to press.
            if (desk) {
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (onPlay != null) DeskButton(str("action.play"), DeskIcon.PLAY, primary = true) { select(onPlay) }
                    DeskButton(str("action.more_info"), primary = onPlay == null) { select(onOpenDetail) }
                }
            }

            // R53: no action buttons — the whole hero opens detail; Left/Right pages the carousel.
        }

        // R53: page dots moved to the bottom-right (design `.hero-dots`); active = accent pill.
        if (items.size > 1) {
            HeroDots(
                count = items.size, activeIndex = activeIndex, desk = desk, reducedMotion = reducedMotion,
                focused = heroFocused, advances = advances, intervalMs = autoAdvanceSeconds * 1_000L, countdown = countdown,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = if (desk) 28.dp else 48.dp, bottom = if (desk) 34.dp else RaviloDimens.heroBodyBot),
                onDot = { grace.clear(); activeIndex = it; resetTick++ },
            )
        } else if (!desk) {
            // DEB-10684 (FR-R374-7) — one slide, no dots: the remote's OK, in the dots' place.
            HeroKeyHint(
                focused = heroFocused, reducedMotion = reducedMotion,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 48.dp, bottom = RaviloDimens.heroBodyBot),
            )
        }
    }
}

/** DEB-10684 (FR-R374-5) — the advance count as the hero's countdown bar reads it. */
internal class HeroCountdown {
    /** False while the interval is dropped (the hero off screen, the app hidden): the bar holds. */
    var counting by mutableStateOf(false)
    /** The frame time the interval began at, [HERO_COUNT_PENDING] until the frame after it. */
    var startNanos by mutableLongStateOf(HERO_COUNT_PENDING)
    /** 0 → 1 over the interval, written about 20 times a second while the bar is drawn. */
    var fraction by mutableFloatStateOf(0f)
}

internal const val HERO_COUNT_PENDING = Long.MIN_VALUE
private const val HERO_COUNT_STEP_MS = 50L

/** DEB-10684 (FR-R374-9) — what a test reads the countdown bar's fill from; a lambda, so a step never invalidates the semantics. */
internal val HeroCountdownFraction = SemanticsPropertyKey<() -> Float>("HeroCountdownFraction")
private var SemanticsPropertyReceiver.heroCountdownFraction by HeroCountdownFraction

/**
 * R53 — the page dots, bottom-right. DEB-10684 (FR-R374-5, 6) — on a TV, while the remote is on the hero the current pill is
 * a countdown to the next slide ([advances]), or, with nothing to count down to, the dots wake. Neither draws a border,
 * ring or outline (FR-R374-1), and no dot changes size or place.
 */
@Composable
private fun HeroDots(
    count: Int,
    activeIndex: Int,
    desk: Boolean,
    reducedMotion: Boolean,
    focused: State<Boolean>,
    advances: Boolean,
    intervalMs: Long,
    countdown: HeroCountdown,
    modifier: Modifier,
    onDot: (Int) -> Unit,
) {
    val colors = RaviloTheme.colors
    val dotInactiveColor = remember(colors.textSecondary) { colors.textSecondary.copy(alpha = 0.35f) }
    val trackColor = remember(colors.textSecondary) { colors.textSecondary.copy(alpha = 0.6f) }
    val tvFocus = !desk && focused.value
    val counting = tvFocus && advances
    val awake = tvFocus && !advances
    // FR-R374-6 — a 300 ms transform, a cut under reduced motion.
    val wake by animateFloatAsState(if (awake) 1f else 0f, if (reducedMotion) snap() else tween(300), label = "heroDotsWake")

    if (counting) {
        LaunchedEffect(countdown, intervalMs) {
            try {
                snapshotFlow { countdown.counting to countdown.startNanos }.collectLatest { (running, start) ->
                    if (!running) return@collectLatest   // the count is dropped: the bar holds
                    if (start == HERO_COUNT_PENDING) { countdown.fraction = 0f; return@collectLatest }
                    while (true) {
                        val f = ((withFrameNanos { it } - start) / 1_000_000f / intervalMs).coerceIn(0f, 1f)
                        countdown.fraction = f
                        if (f >= 1f) break
                        delay(HERO_COUNT_STEP_MS)
                    }
                }
            } finally { countdown.fraction = 0f }
        }
    }

    Row(
        modifier = modifier
            // FR-R374-6 — 1.25x from the right edge, so no dot crosses the gutter.
            .graphicsLayer { scaleX = 1f + 0.25f * wake; scaleY = scaleX; transformOrigin = TransformOrigin(1f, 0.5f) }
            .then(if (awake) Modifier.semantics { testTag = "hero-dots-awake" } else Modifier),
        horizontalArrangement = Arrangement.spacedBy(if (desk) 6.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val inactive = if (wake > 0f) lerp(dotInactiveColor, colors.textSecondary, wake) else dotInactiveColor
        repeat(count) { i ->
            val dotWidth: Dp by animateDpAsState(
                targetValue = if (i == activeIndex) (if (desk) 20.dp else 28.dp) else (if (desk) 6.dp else 8.dp),
                animationSpec = tween(RaviloMotion.HERO_DOT_TWEEN_MS),
                label = "dot$i",
            )
            val bar = counting && i == activeIndex
            Box(
                modifier = Modifier
                    .size(dotWidth, if (desk) 6.dp else 8.dp)
                    .clip(CircleShape)
                    .background(if (i != activeIndex) inactive else if (bar) trackColor else colors.accent)
                    // R337 — a pointer picks a slide by its dot.
                    .then(if (desk) Modifier.clickable { onDot(i) } else Modifier),
            ) {
                // FR-R374-5 — the accent bar grows from the left edge by scale, over the pill's own width.
                if (bar) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { scaleX = countdown.fraction; transformOrigin = TransformOrigin(0f, 0.5f) }
                            .background(colors.accent)
                            .semantics { testTag = "hero-countdown"; heroCountdownFraction = { countdown.fraction } },
                    )
                }
            }
        }
    }
}

/** DEB-10684 (FR-R374-7) — a one-slide hero with the remote on it: a keycap `OK` and *More Info*, in the dots' place. */
@Composable
private fun HeroKeyHint(focused: State<Boolean>, reducedMotion: Boolean, modifier: Modifier) {
    val colors = RaviloTheme.colors
    // The box is the dots' row (8 dp tall); the hint is taller and sits centred on it.
    Box(modifier.height(8.dp)) {
        AnimatedVisibility(
            visible = focused.value,
            enter = if (reducedMotion) EnterTransition.None else fadeIn(tween(250)),
            exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(250)),
            modifier = Modifier.align(Alignment.CenterEnd).wrapContentHeight(Alignment.CenterVertically, unbounded = true),
        ) {
            // FR-R374-8 — decorative: the hero's own announcement is unchanged.
            Row(Modifier.clearAndSetSemantics { testTag = "hero-key-hint" }, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "OK", color = colors.text, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = Sora,
                    modifier = Modifier.border(2.dp, colors.text, RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
                Spacer(Modifier.width(7.dp))
                Text(str("action.more_info"), color = colors.text, fontSize = 13.sp, fontFamily = Sora)
            }
        }
    }
}

/** R365 (FR-R365-10) — the slide the hero starts on: the saved hero's index, else (gone, or none saved) the first. */
fun heroStartIndex(heroIds: List<String>, savedId: String?): Int =
    savedId?.let { heroIds.indexOf(it) }?.takeIf { it >= 0 } ?: 0

/**
 * DEB-4283 — returns once [inView] has held true for [intervalMs] without a break. A hero that leaves view mid-interval
 * drops the wait; coming back starts the interval again, so a viewer scrolling up always gets a full slide to read.
 * DEB-10684 — [onCounting] is told when the wait starts (true) and when it is dropped (false), for the countdown bar.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun awaitHeroAdvance(intervalMs: Long, onCounting: (Boolean) -> Unit = {}, inView: () -> Boolean) {
    snapshotFlow(inView)
        .transformLatest { visible -> onCounting(visible); if (visible) { delay(intervalMs); emit(Unit) } }   // a false cancels the wait in flight
        .first()
}

/** DEB-10667 (FR-7, am. 2026-12-25) — a select this soon after an auto-advance opens the slide shown before it. */
internal const val HERO_SELECT_GRACE_MS = 1_500L

/**
 * DEB-10667 — the slide the hero advanced away from, held for [HERO_SELECT_GRACE_MS] on [scope]'s clock. [take] hands it to
 * a select once and forgets it; [clear] is a change by hand (Left, Right, a swipe, a dot), which has no grace.
 */
internal class HeroAdvanceGrace(private val scope: kotlinx.coroutines.CoroutineScope) {
    private var from: Int? = null
    private var expiry: kotlinx.coroutines.Job? = null

    fun arm(previous: Int) {
        expiry?.cancel()
        from = previous
        expiry = scope.launch { delay(HERO_SELECT_GRACE_MS); from = null }
    }

    fun clear() { expiry?.cancel(); from = null }

    fun take(): Int? = from.also { clear() }
}

/** DEB-6761 (FR-4, am. 2) — the interval runs only while the hero is in view, the app is on screen and no pointer is over it. */
internal fun heroMayAdvance(inView: Boolean, onScreen: Boolean, hovered: Boolean): Boolean = inView && onScreen && !hovered

/** DEB-5838 (FR-7) — the slides advance by themselves only when asked to (> 0 s), when there is more than one, and not under reduced motion. */
internal fun heroAutoAdvances(autoAdvanceSeconds: Int, slideCount: Int, reducedMotion: Boolean): Boolean =
    autoAdvanceSeconds > 0 && slideCount > 1 && !reducedMotion

/** DEB-5838 (FR-7) — whether a pointer is over the hero after [event]. */
internal fun heroHoverAfter(hovered: Boolean, event: Interaction): Boolean = when (event) {
    is HoverInteraction.Enter -> true
    is HoverInteraction.Exit -> false
    else -> hovered
}

/** DEB-5838 (FR-7) — a crossfade between slides, or a cut under reduced motion. */
internal fun heroSlideTransition(reducedMotion: Boolean): ContentTransform =
    if (reducedMotion) EnterTransition.None togetherWith ExitTransition.None
    else fadeIn(tween(RaviloMotion.HERO_CROSSFADE_IN_MS)) togetherWith fadeOut(tween(RaviloMotion.HERO_CROSSFADE_OUT_MS))

/** R383 — the Ken Burns drift's step: about 15 a second (0.5 px a step). */
private const val HERO_DRIFT_STEP_MS = 66L
