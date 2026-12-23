package dev.jellystructure.ravilo.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Constraints
import dev.jellystructure.ravilo.ui.components.EpisodeTriptych
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.PlayerFullscreen
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloColors
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import dev.jellystructure.shared.tv.ScrubPreviewFrame
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone

/**
 * DEB-10068 (DEB-9778 FR-2, FR-3, FR-4, FR-8) — the calm TV chrome, drawn over the same [PlayerScreenState] as [PlayerChrome]: what is playing
 * bottom left, the device's clock alone top right, the bar with `−left · Ends at HH:MM`, and the row. Stateless, like the shipped one: it reports
 * which control was clicked or hovered and the state holder does the work. Its own file, beside [PlayerChrome] and never inside it (R258: that
 * function sits at ART's register ceiling).
 *
 * Every focus here is one treatment — a white face, a dark label, the control grown by 5 % — and there is no ring and no second stroke, so nothing
 * stands under the face to be drawn twice. Motion is [RaviloMotion]'s calm tokens and a cut under reduced motion.
 */
@Composable
internal fun PlayerCalmChrome(
    colors: RaviloColors,
    itemTitle: String,
    episodeLine: String?,
    logoUrl: String?,
    logoInk: String?,
    seriesName: String?,
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
    scrubbing: Boolean,
    scrubPos: Long,
    scrubPreview: ((Long) -> ScrubPreviewFrame<ImageBitmap>)?,
    isPlaying: Boolean,
    focus: PlFocus,
    row: List<PlFocus>,
    stallActive: Boolean,
    /** DEB-10071 (DEB-9778 FR-7) — a Next-up card holds the keys: the bar and the row under it show no focus. */
    focusHidden: Boolean = false,
    /** DEB-10070 (DEB-9778 FR-6) — paused: the synopsis and the hint; [page]: paused for a while, the logo travels to the top left and the clock grows. */
    paused: Boolean = false,
    page: Boolean = false,
    synopsis: String? = null,
    pageNext: CalmPageNext? = null,
    onControlClick: (PlFocus) -> Unit,
    onControlHover: (PlFocus) -> Unit,
    onSeekStart: (Long) -> Unit,
    onSeekDrag: (Long) -> Unit,
    onSeekEnd: () -> Unit,
    /** The band's measured height in px, so the subtitles rise above it (R251 FR-R251-4); the caller lifts them. */
    onTransportBandHeight: (Int) -> Unit = {},
) {
    val focus = if (focusHidden) NO_CALM_FOCUS else focus
    val topScrim = remember { Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent)) }
    val botScrim = remember { Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))) }
    val position = if (scrubbing) scrubPos else positionMs
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current

    // FR-6, FR-8 — paused: the title rises and the synopsis and the hint fade in 80 ms later; playing settles back in 360 ms. The page: the logo travels
    // and grows, the clock grows, the wash comes in (700 ms), and play takes the same journey back in 360 ms. Cuts under reduced motion.
    val pauseT by animateFloatAsState(if (paused) 1f else 0f, calmSpec(reduced, if (paused) RaviloMotion.CALM_PAUSE_MS else RaviloMotion.CALM_UNPAUSE_MS, travel = false), label = "calmPaused")
    val synAlpha by animateFloatAsState(
        if (paused) 1f else 0f,
        if (reduced) snap() else tween(if (paused) RaviloMotion.CALM_PAUSE_MS else RaviloMotion.CALM_SYNOPSIS_OUT_MS, delayMillis = if (paused) RaviloMotion.CALM_SYNOPSIS_DELAY_MS else 0, easing = RaviloMotion.EASE),
        label = "calmSynopsis",
    )
    val pageT by animateFloatAsState(if (page) 1f else 0f, calmSpec(reduced, if (page) RaviloMotion.CALM_PAGE_MS else RaviloMotion.CALM_PAGE_BACK_MS, travel = true), label = "calmPage")
    val nextT = remember { Animatable(0f) }
    LaunchedEffect(page, reduced) {
        if (reduced) nextT.snapTo(if (page) 1f else 0f)
        else if (page) { delay(RaviloMotion.CALM_PAGE_NEXT_DELAY_MS.toLong()); nextT.animateTo(1f, tween(RaviloMotion.CALM_PAGE_NEXT_MS, easing = RaviloMotion.EASE)) }
        else nextT.animateTo(0f, tween(RaviloMotion.CALM_SYNOPSIS_OUT_MS, easing = RaviloMotion.EASE))
    }

    // The ident block's measured rest: where it stands in the chrome (for the page's journey) and the heights the page's growth moves things by.
    var rootTopPx by remember { mutableFloatStateOf(0f) }
    var identTopPx by remember { mutableFloatStateOf(0f) }
    var logoHeightPx by remember { mutableIntStateOf(0) }
    var synopsisHeightPx by remember { mutableIntStateOf(0) }
    val showSynopsis = synopsis != null && (paused || pauseT > 0f)
    val pageTopPx = with(density) { CALM_PAGE_TOP.toPx() }
    val clockDropPx = with(density) { (CALM_PAGE_TOP - RaviloDimens.tvSafeV).toPx() }

    Box(Modifier.fillMaxSize().onGloballyPositioned { rootTopPx = it.positionInRoot().y }) {
        Box(Modifier.fillMaxWidth().height(110.dp).align(Alignment.TopCenter).background(topScrim))
        Box(Modifier.fillMaxWidth().height(300.dp).align(Alignment.BottomCenter).background(botScrim))
        // FR-6 — a dark wash behind the words, in with the page; the picture itself does not move, scale or blur.
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = pageT }.drawBehind { drawCalmWash() })

        // FR-2 — alone at the top, over its own patch of shade; never focusable. It comes and goes with the chrome. FR-6 — on the page it grows where it stands.
        CalmClock(
            Modifier.align(Alignment.TopEnd).padding(top = RaviloDimens.tvSafeV, end = RaviloDimens.screenPadH).calmArrival(RaviloMotion.CALM_LOGO_DELAY_MS)
                .graphicsLayer {
                    transformOrigin = TransformOrigin(1f, 0f)
                    val k = 1f + (RaviloMotion.CALM_PAGE_CLOCK_UP - 1f) * pageT
                    scaleX = k; scaleY = k; translationY = clockDropPx * pageT
                },
            glyphAlpha = (1f - 3f * pageT).coerceIn(0f, 1f),
        )

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { onTransportBandHeight(it.height) }
                .padding(horizontal = RaviloDimens.screenPadH)
                .padding(bottom = RaviloDimens.tvSafeV),
        ) {
            // FR-2 — what is playing, by R303's rule, then its line. Arrives last of the three (80 ms after the bar).
            // FR-6 — paused, the synopsis stands under them and they rise to make room; on the page the block travels to the top left and the logo grows by half.
            Column(
                Modifier
                    .onGloballyPositioned { identTopPx = it.positionInRoot().y - rootTopPx }
                    .calmArrival(RaviloMotion.CALM_LOGO_DELAY_MS)
                    .graphicsLayer {
                        val drop = if (showSynopsis) (1f - pauseT) * synopsisHeightPx else 0f
                        translationY = drop - pageT * (identTopPx - pageTopPx).coerceAtLeast(0f)
                    },
            ) {
                Box(
                    Modifier.onSizeChanged { logoHeightPx = it.height }.graphicsLayer {
                        transformOrigin = TransformOrigin(0f, 0f)
                        val k = 1f + (RaviloMotion.CALM_PAGE_LOGO_UP - 1f) * pageT
                        scaleX = k; scaleY = k
                    },
                ) {
                    PlayerIdentSlot(
                        logoUrl = logoUrl, logoInk = logoInk, seriesName = seriesName,
                        maxWidth = CALM_IDENT_MAX_WIDTH, maxHeight = CALM_IDENT_MAX_HEIGHT,
                        nameFontSize = 28.sp, nameLineHeight = 30.sp,
                        alignStart = true, fallbackText = itemTitle,
                    )
                }
                val grow = Modifier.graphicsLayer { translationY = logoHeightPx * (RaviloMotion.CALM_PAGE_LOGO_UP - 1f) * pageT }
                if (episodeLine != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        episodeLine, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = grow,
                    )
                }
                if (showSynopsis && synopsis != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        synopsis, color = CalmSynopsisInk, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(CALM_IDENT_WIDTH_FRACTION).onSizeChanged { synopsisHeightPx = it.height }.testTag(CALM_SYNOPSIS_TAG)
                            .then(grow).graphicsLayer { alpha = synAlpha },
                    )
                }
                // FR-6 — the next episode, fading in last, under the synopsis; it takes no room, so nothing the viewer might reach for has moved.
                if (pageNext != null) {
                    Box(Modifier.overflowBelow().graphicsLayer { alpha = nextT.value; translationY = logoHeightPx * (RaviloMotion.CALM_PAGE_LOGO_UP - 1f) * pageT + (1f - nextT.value) * with(density) { RaviloMotion.CALM_RISE_DP.dp.toPx() } }) {
                        CalmPageNextRow(pageNext)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))

            // The bar first, with its times under it.
            Column(Modifier.calmArrival(0)) {
                Box(Modifier.fillMaxWidth()) {
                    CalmSeekBar(
                        positionMs = positionMs, durationMs = durationMs, bufferedMs = bufferedMs,
                        scrubbing = scrubbing, scrubPos = scrubPos, focused = focus == PlFocus.SEEK_BAR,
                        onSeekStart = onSeekStart, onSeekDrag = onSeekDrag, onSeekEnd = onSeekEnd,
                    )
                    if (scrubbing && scrubPreview != null && durationMs > 0) CalmScrubPreview(colors, scrubPreview(scrubPos), scrubPos, durationMs)
                }
                CalmTimes(position = position, durationMs = durationMs)
            }
            Spacer(Modifier.height(6.dp))

            // The row, 40 ms after the bar.
            Box(Modifier.fillMaxWidth().height(CALM_PLAY_SIZE).calmArrival(RaviloMotion.CALM_ROW_DELAY_MS)) {
                // FR-6 — the row's left end says what Back does, only while paused; not a control, and it takes no focus.
                if (paused || synAlpha > 0f) CalmHideHint(Modifier.align(Alignment.CenterStart).graphicsLayer { alpha = synAlpha })
                CalmPlayButton(
                    isPlaying = isPlaying, buffering = stallActive, focused = focus == PlFocus.PLAY,
                    onClick = { onControlClick(PlFocus.PLAY) }, onHover = { onControlHover(PlFocus.PLAY) },
                    modifier = Modifier.align(Alignment.Center),
                )
                Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (f in row) if (f != PlFocus.PLAY) CalmPill(f, focus == f, onControlClick, onControlHover)
                }
            }
        }
    }
}

private val CALM_IDENT_MAX_WIDTH = 240.dp
private val CALM_IDENT_MAX_HEIGHT = 34.dp
/** FR-6 — where the logo and the clock stand on the page: the design's `--page-top` (112 px on the 1920 stage). */
private val CALM_PAGE_TOP = 56.dp
/** The calm TV has no Back button, so [PlFocus.BACK] is a value no control of the bar or the row answers to: nothing lit. */
private val NO_CALM_FOCUS = PlFocus.BACK
private const val CALM_IDENT_WIDTH_FRACTION = 0.46f
private val CalmSynopsisInk = Color(0xFFD5D9E6)
internal const val CALM_SYNOPSIS_TAG = "player-synopsis"
internal const val CALM_HINT_TAG = "player-hide-hint"
internal const val CALM_PAGE_NEXT_TAG = "player-page-next"
internal val CALM_PLAY_SIZE = 44.dp
/** FR-7 — the heights the slot stands on: the times under the bar and the bar's own band. [CALM_SLOT_BOTTOM] is measured from them, so the slot stays put whether the chrome is up or not. */
internal val CALM_TIMES_HEIGHT = 16.dp
internal val CALM_BAR_BAND = 24.dp
internal val CalmFaceWhite = Color(0xFFFFFFFF)
internal val CalmFaceInk = Color(0xFF0A0C13)
private val CalmRestPlay = Color.White.copy(alpha = 0.14f)
private val CalmRestPill = Color.White.copy(alpha = 0.10f)

internal const val CALM_CLOCK_TAG = "player-clock"

// ─── Motion ───────────────────────────────────────────────────────────────────

internal fun <T> calmSpec(reduced: Boolean, ms: Int, travel: Boolean = false): FiniteAnimationSpec<T> =
    if (reduced) snap() else tween(ms, easing = if (travel) RaviloMotion.EASE_JOURNEY else RaviloMotion.EASE)   // FR-8 — a journey across the screen eases both ways

/** FR-8 — an arrival: fades in rising [RaviloMotion.CALM_RISE_DP] after [delayMs]; a cut under reduced motion. The chrome's own leaving is its host's 200 ms fade. */
@Composable
private fun Modifier.calmArrival(delayMs: Int): Modifier {
    val reduced = LocalReducedMotion.current
    val t = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reduced) {
        if (reduced) t.snapTo(1f)
        else { delay(delayMs.toLong()); t.animateTo(1f, tween(RaviloMotion.CHROME_FADE_IN_MS, easing = RaviloMotion.EASE)) }
    }
    val risePx = with(LocalDensity.current) { RaviloMotion.CALM_RISE_DP.dp.toPx() }
    return graphicsLayer { alpha = t.value; translationY = (1f - t.value) * risePx }
}

// ─── Paused: the hint, the wash and the next episode (FR-6) ───────────────────

/** FR-6 — *Back · Hide controls*: the key as a small plate, then what it does. Shows only while paused, on the TV only; not a control, no focus. */
@Composable
private fun CalmHideHint(modifier: Modifier) {
    Row(modifier.testTag(CALM_HINT_TAG), verticalAlignment = Alignment.CenterVertically) {
        Text(
            str("player.back"), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.14f)).border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(str("player.hide_controls"), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** FR-6 — the page's wash: dark behind the words at the top left and the clock at the top right, clear over the middle of the picture. */
private fun DrawScope.drawCalmWash() {
    val ink = Color(0xFF06080E)
    drawRect(Brush.radialGradient(0f to ink.copy(alpha = 0.80f), 0.5f to ink.copy(alpha = 0.66f), 1f to ink.copy(alpha = 0f), center = Offset(size.width, 0f), radius = size.width * 0.56f))
    drawRect(Brush.horizontalGradient(0f to ink.copy(alpha = 0.95f), 0.40f to ink.copy(alpha = 0.88f), 0.62f to ink.copy(alpha = 0.5f), 0.86f to ink.copy(alpha = 0f)))
}

/** Lays [this] out at its natural height but reports none, so it hangs below its parent's last child without moving anything under it. */
private fun Modifier.overflowBelow(): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    layout(p.width, 0) { p.place(0, 0) }
}

/** FR-6 — one line under the synopsis: the next episode's own picture (none, no box, where it has none), *Next episode* and its line. */
@Composable
private fun CalmPageNextRow(next: CalmPageNext) {
    Row(
        Modifier.padding(top = 12.dp).fillMaxWidth(CALM_IDENT_WIDTH_FRACTION).testTag(CALM_PAGE_NEXT_TAG)
            .drawBehind { drawLine(Color.White.copy(alpha = 0.18f), Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }
            .padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (next.stillUrls.isNotEmpty()) {
            EpisodeTriptych(stillUrls = next.stillUrls, modifier = Modifier.size(99.dp, 56.dp).clip(RoundedCornerShape(6.dp)))
            Spacer(Modifier.width(12.dp))
        }
        Column {
            Text(str("player.next_episode"), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            Text(next.line, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ─── The clock and the times ──────────────────────────────────────────────────

/** The wall clock, re-read every second: *Ends at* and the clock move on while the film is paused. */
@Composable
private fun rememberNowMs(): Long {
    var now by remember { mutableLongStateOf(kotlin.time.Clock.System.now().toEpochMilliseconds()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = kotlin.time.Clock.System.now().toEpochMilliseconds() } }
    return now
}

@Composable
private fun CalmClock(modifier: Modifier, glyphAlpha: Float = 1f) {
    val text = clockText(rememberNowMs(), TimeZone.currentSystemDefault())
    val desc = str("player.clock", mapOf("clock" to text))
    Row(
        modifier.testTag(CALM_CLOCK_TAG).semantics(mergeDescendants = true) { contentDescription = desc },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(14.dp).graphicsLayer { alpha = glyphAlpha }) { drawClockGlyph(Color.White.copy(alpha = 0.8f)) }
        Spacer(Modifier.width(6.dp))
        Text(text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
    }
}

/** FR-2 — the position under the bar's left end; `−left · Ends at HH:MM` under its right end. */
@Composable
private fun CalmTimes(position: Long, durationMs: Long) {
    val left = (durationMs - position).coerceAtLeast(0L)
    Row(Modifier.fillMaxWidth().heightIn(min = CALM_TIMES_HEIGHT), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(position.coerceAtLeast(0L).calmTimestamp(), color = Color.White, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
        if (durationMs > 0) {
            val ends = endsAtText(rememberNowMs(), left, TimeZone.currentSystemDefault())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(timeLeftText(left), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                Text("  ·  ", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                Text(str("player.ends_at", mapOf("time" to ends)), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun Long.calmTimestamp(): String {
    val secs = this / 1000
    val h = secs / 3600
    val m = (secs % 3600) / 60
    val s = (secs % 60).toString().padStart(2, '0')
    return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$s" else "$m:$s"
}

// ─── The bar ──────────────────────────────────────────────────────────────────

/** FR-4 — the bar's focus is its own: it thickens and the knob grows, with no halo. FR-3 — the pointer drags and taps as the shipped bar does. */
@Composable
private fun CalmSeekBar(
    positionMs: Long, durationMs: Long, bufferedMs: Long, scrubbing: Boolean, scrubPos: Long, focused: Boolean,
    onSeekStart: (Long) -> Unit, onSeekDrag: (Long) -> Unit, onSeekEnd: () -> Unit,
) {
    val reduced = LocalReducedMotion.current
    val colors = dev.jellystructure.ravilo.ui.theme.RaviloTheme.colors
    val played = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val buffered = if (durationMs > 0) (bufferedMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val head = if (durationMs > 0 && scrubbing) (scrubPos.toFloat() / durationMs).coerceIn(0f, 1f) else played
    val barH by animateDpAsState(if (focused) 7.dp else 4.dp, calmSpec(reduced, RaviloMotion.CALM_BAR_FOCUS_MS), label = "calmBarH")
    val knobR by animateDpAsState(if (focused) 8.dp else 4.5.dp, calmSpec(reduced, RaviloMotion.CALM_BAR_FOCUS_MS), label = "calmKnob")
    val accent = colors.accent
    val accentS = colors.accentSecondary
    val position = if (scrubbing) scrubPos else positionMs
    val desc = str("player.seek_state", mapOf("position" to position.calmTimestamp(), "duration" to durationMs.calmTimestamp()))

    fun posAt(x: Float, widthPx: Int): Long = if (durationMs <= 0 || widthPx <= 0) 0L else ((x / widthPx) * durationMs).toLong().coerceIn(0L, durationMs)

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(CALM_BAR_BAND)
            .semantics { contentDescription = desc }
            .pointerInput(durationMs) { detectTapGestures(onTap = { o -> onSeekStart(posAt(o.x, size.width)); onSeekEnd() }) }
            .pointerInput(durationMs) {
                detectDragGestures(
                    onDragStart = { o -> onSeekStart(posAt(o.x, size.width)) },
                    onDrag = { change, _ -> change.consume(); onSeekDrag(posAt(change.position.x, size.width)) },
                    onDragEnd = { onSeekEnd() },
                    onDragCancel = { onSeekEnd() },
                )
            },
    ) {
        val h = barH.toPx()
        val top = center.y - h / 2
        val corner = CornerRadius(h / 2)
        drawRoundRect(Color.White.copy(alpha = 0.24f), Offset(0f, top), Size(size.width, h), corner)
        if (buffered > 0f) drawRoundRect(Color.White.copy(alpha = 0.30f), Offset(0f, top), Size(size.width * buffered, h), corner)
        if (played > 0f) drawRoundRect(Brush.linearGradient(listOf(accent, accentS), start = Offset.Zero, end = Offset(size.width, 0f)), Offset(0f, top), Size(size.width * played, h), corner)
        // While a scrub runs the knob is where the film will land; a faint mark stays at the real position (R365 FR-R365-8).
        if (scrubbing) drawRect(Color.White.copy(alpha = 0.55f), Offset(size.width * played - 1.dp.toPx(), center.y - 7.dp.toPx()), Size(2.dp.toPx(), 14.dp.toPx()))
        drawCircle(Color.White, knobR.toPx(), Offset(size.width * head, center.y))
    }
}

/** FR-8 — the scrub picture fades in over [RaviloMotion.CALM_PREVIEW_FADE_MS]; a cut under reduced motion. */
@Composable
private fun CalmScrubPreview(colors: RaviloColors, frame: ScrubPreviewFrame<ImageBitmap>, scrubPos: Long, durationMs: Long) {
    val reduced = LocalReducedMotion.current
    val a = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reduced) { if (reduced) a.snapTo(1f) else a.animateTo(1f, tween(RaviloMotion.CALM_PREVIEW_FADE_MS, easing = RaviloMotion.EASE)) }
    Box(Modifier.graphicsLayer { alpha = a.value }) {
        ScrubPreviewTileOverlay(
            colors, frame, (scrubPos.toFloat() / durationMs).coerceIn(0f, 1f), scrubPos.calmTimestamp(),
            tileSize = DpSize(160.dp, 90.dp), radius = 8.dp, gap = 6.dp,
        )
    }
}

// ─── The row ──────────────────────────────────────────────────────────────────

/**
 * FR-4 — the one focus treatment: the face fills white, the label turns dark and the control grows ([grow]); the face that loses it fades back to
 * rest. The colour and the scale are the only things that change, so there is nothing to draw twice.
 */
@Composable
private fun CalmFace(
    focused: Boolean, rest: Color, grow: Float, shape: Shape, modifier: Modifier,
    onClick: () -> Unit, onHover: () -> Unit, content: @Composable (ink: Color) -> Unit,
) {
    val reduced = LocalReducedMotion.current
    val face by animateColorAsState(if (focused) CalmFaceWhite else rest, calmSpec(reduced, RaviloMotion.CALM_FOCUS_MS), label = "calmFace")
    val ink by animateColorAsState(if (focused) CalmFaceInk else Color.White, calmSpec(reduced, RaviloMotion.CALM_FOCUS_MS), label = "calmInk")
    val scale by animateFloatAsState(if (focused) grow else 1f, calmSpec(reduced, RaviloMotion.CALM_FOCUS_MS), label = "calmScale")
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(face)
            .pointerInput(onClick) { detectTapGestures(onTap = { onClick() }) }
            .hoverToCall(onHover),
        contentAlignment = Alignment.Center,
    ) { content(ink) }
}

/** FR-2 — ▶ / ❚❚, centred; the old glyph fades as the new one grows from 80 % (FR-8: the centre flash is gone). A stall shows the spinner of the shipped button. */
@Composable
private fun CalmPlayButton(isPlaying: Boolean, buffering: Boolean, focused: Boolean, onClick: () -> Unit, onHover: () -> Unit, modifier: Modifier) {
    val reduced = LocalReducedMotion.current
    val pause by animateFloatAsState(if (isPlaying) 1f else 0f, calmSpec(reduced, RaviloMotion.CALM_PLAY_SWAP_MS), label = "calmPause")
    val desc = str(if (isPlaying) "player.pause" else "action.play")
    CalmFace(
        focused, CalmRestPlay, RaviloMotion.CALM_PLAY_FOCUS_SCALE, CircleShape,
        modifier.size(CALM_PLAY_SIZE).testTag(PLAYER_PLAY_TAG).semantics { contentDescription = desc }, onClick, onHover,
    ) { ink ->
        if (buffering) {
            val rotation by androidx.compose.animation.core.rememberInfiniteTransition(label = "calmBuf")
                .animateFloat(0f, 360f, androidx.compose.animation.core.infiniteRepeatable(tween(900, easing = androidx.compose.animation.core.LinearEasing)), label = "calmBufRot")
            Canvas(Modifier.size(CALM_PLAY_SIZE * 0.45f)) { drawArc(ink, rotation, 270f, false, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round)) }
        } else {
            Canvas(Modifier.size(CALM_PLAY_SIZE * 0.44f).graphicsLayer { alpha = pause; val k = RaviloMotion.CALM_GLYPH_FROM_SCALE + (1f - RaviloMotion.CALM_GLYPH_FROM_SCALE) * pause; scaleX = k; scaleY = k }) { drawPauseGlyph(ink) }
            Canvas(Modifier.size(CALM_PLAY_SIZE * 0.44f).graphicsLayer { alpha = 1f - pause; val k = RaviloMotion.CALM_GLYPH_FROM_SCALE + (1f - RaviloMotion.CALM_GLYPH_FROM_SCALE) * (1f - pause); scaleX = k; scaleY = k }) { drawPlayGlyph(ink) }
        }
    }
}

/** FR-2 — a control with a word and its glyph: Audio & Subs, Episodes, Next, Speakers; picture in picture and full screen, where the host has them. */
@Composable
private fun CalmPill(which: PlFocus, focused: Boolean, onClick: (PlFocus) -> Unit, onHover: (PlFocus) -> Unit) {
    val label = when (which) {
        PlFocus.TRACKS -> str("player.audio_subs")
        PlFocus.EPISODES -> str("detail.episodes")
        PlFocus.NEXT_EP -> str("player.next")
        PlFocus.SPEAKERS -> TvSpeakers.filmPlace?.let { speakersButtonLabel(str("tv.speakers"), it) } ?: str("tv.speakers")
        PlFocus.PIP -> str("player.pip")
        else -> str(if (PlayerFullscreen.active) "desk.exit_fullscreen" else "desk.fullscreen")
    }
    CalmFace(
        focused, CalmRestPill, RaviloMotion.CALM_FOCUS_SCALE, RoundedCornerShape(8.dp),
        Modifier.height(32.dp).then(if (which == PlFocus.EPISODES) Modifier.testTag(PLAYER_EPISODES_TAG) else Modifier),
        { onClick(which) }, { onHover(which) },
    ) { ink ->
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(15.dp)) {
                when (which) {
                    PlFocus.TRACKS -> drawCaptionsGlyph(ink)
                    PlFocus.EPISODES -> drawEpisodesGlyph(ink)
                    PlFocus.NEXT_EP -> drawNextGlyph(ink)
                    PlFocus.SPEAKERS -> drawSpeakerGlyph(ink)
                    else -> Unit
                }
            }
            if (which in GLYPHED) Spacer(Modifier.width(5.dp))
            Text(label, color = ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFamily = SpaceGrotesk, maxLines = 1)
        }
    }
}

private val GLYPHED = setOf(PlFocus.TRACKS, PlFocus.EPISODES, PlFocus.NEXT_EP, PlFocus.SPEAKERS)

// ─── Glyphs: drawn, one stroke weight, tinted by the face's ink ───────────────

private fun DrawScope.drawPauseGlyph(c: Color) {
    val bw = size.width * 0.28f
    val gap = size.width * 0.16f
    drawRect(c, Offset(size.width / 2 - gap / 2 - bw, 0f), Size(bw, size.height))
    drawRect(c, Offset(size.width / 2 + gap / 2, 0f), Size(bw, size.height))
}

internal fun DrawScope.drawPlayGlyph(c: Color) {
    drawPath(Path().apply { moveTo(size.width * 0.15f, 0f); lineTo(size.width, size.height / 2); lineTo(size.width * 0.15f, size.height); close() }, c)
}

private fun DrawScope.drawClockGlyph(c: Color) {
    val w = 1.3.dp.toPx()
    drawCircle(c, size.minDimension / 2 - w / 2, style = Stroke(w))
    drawLine(c, center, Offset(center.x, size.height * 0.24f), w, StrokeCap.Round)
    drawLine(c, center, Offset(size.width * 0.72f, center.y), w, StrokeCap.Round)
}

private fun DrawScope.drawCaptionsGlyph(c: Color) {
    val w = 1.3.dp.toPx()
    drawRoundRect(c, Offset(w / 2, size.height * 0.2f), Size(size.width - w, size.height * 0.6f), CornerRadius(2.5.dp.toPx()), style = Stroke(w))
    val r = size.height * 0.11f
    for (cx in listOf(size.width * 0.34f, size.width * 0.66f)) drawArc(c, 40f, 280f, false, Offset(cx - r, center.y - r), Size(2 * r, 2 * r), style = Stroke(w))
}

private fun DrawScope.drawEpisodesGlyph(c: Color) {
    val w = 1.3.dp.toPx()
    val k = size.width * 0.66f
    drawRoundRect(c, Offset(size.width - k - w / 2, w / 2), Size(k, k), CornerRadius(2.dp.toPx()), style = Stroke(w))
    drawRoundRect(c, Offset(w / 2, size.height - k - w / 2), Size(k, k), CornerRadius(2.dp.toPx()), style = Stroke(w))
}

private fun DrawScope.drawNextGlyph(c: Color) {
    drawPath(Path().apply { moveTo(size.width * 0.1f, size.height * 0.18f); lineTo(size.width * 0.72f, size.height / 2); lineTo(size.width * 0.1f, size.height * 0.82f); close() }, c)
    drawRect(c, Offset(size.width * 0.8f, size.height * 0.18f), Size(size.width * 0.12f, size.height * 0.64f))
}

private fun DrawScope.drawSpeakerGlyph(c: Color) {
    val w = 1.3.dp.toPx()
    drawPath(Path().apply {
        moveTo(size.width * 0.08f, size.height * 0.38f); lineTo(size.width * 0.32f, size.height * 0.38f); lineTo(size.width * 0.58f, size.height * 0.16f)
        lineTo(size.width * 0.58f, size.height * 0.84f); lineTo(size.width * 0.32f, size.height * 0.62f); lineTo(size.width * 0.08f, size.height * 0.62f); close()
    }, c)
    drawArc(c, -50f, 100f, false, Offset(size.width * 0.5f, size.height * 0.28f), Size(size.width * 0.44f, size.height * 0.44f), style = Stroke(w, cap = StrokeCap.Round))
}
