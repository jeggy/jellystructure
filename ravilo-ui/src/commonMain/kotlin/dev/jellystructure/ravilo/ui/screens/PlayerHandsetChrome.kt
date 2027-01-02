package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.draw.shadow
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag as semanticsTestTag
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.DpSize
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.shared.tv.ScrubPreviewFrame
import dev.jellystructure.shared.tv.SeekGlide
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.LocalPortrait
import dev.jellystructure.ravilo.ui.components.EpisodeTriptych
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.PlayerFullscreen
import dev.jellystructure.ravilo.ui.theme.RaviloColors
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// ─── R244 — the player on a phone ────────────────────────────────────────────
//
// Direction 2 · "Thumb rail" (owner decision 2026-09-16): transport centred on the picture, three
// secondary controls (Subtitles · Next/Episodes · Lock) on a right-edge column in landscape that
// folds into a row above the seek bar in portrait. Every target ≥ 46 dp, every readable label ≥ 13 sp,
// skip amounts as labels BENEATH the arrow — never a numeral inside a 46 dp circle.
//
// Its own file and its own @Composables from the first commit, per the release-only VerifyError
// precedent (R237): PlayerScreen's body is already ~3.5k lines and the minified verifier rejects a
// Compose-generated method that grows past it. Nothing in here reads or writes PlayerScreen's state
// directly — it is a stateless presentational layer plus a gesture layer that reports what happened.

internal const val HANDSET_CHROME_HIDE_MS = 3_000L      // FR-R244-3 — not the TV's 3 600
private const val LOCK_HINT_MS = 1_200L                 // FR-R244-8
private const val FIT_TOAST_MS = 900L                   // FR-R244-6
private const val SWIPE_PILL_LINGER_MS = 600L

internal val HANDSET_TARGET: Dp = 46.dp

/** DEB-5838 (FR-5) — the 3.0 s auto-hide runs for everyone but a viewer whose screen reader is on (a tap on the picture still hides it). */
/** The handset player's top shade: 62 % black at the top edge, clear [HANDSET_TOP_SHADE_DP] below. Drawn alone over white by ShadePixelsTest (DEB-11932, FR-3). */
internal fun handsetTopShade(): Brush = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.62f), Color.Transparent))

/** The handset player's bottom shade: clear at its top, 72 % black at the foot, [HANDSET_BOTTOM_SHADE_DP] tall. */
internal fun handsetBottomShade(): Brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)))

internal const val HANDSET_TOP_SHADE_DP = 140
internal const val HANDSET_BOTTOM_SHADE_DP = 220

internal fun handsetChromeMayHide(screenReaderOn: Boolean): Boolean = !screenReaderOn

private const val SEEK_BACK_MS = 10_000L      // the same step as the Back 10 s button
private const val SEEK_FORWARD_MS = 30_000L   // the same step as the Forward 30 s button

/** DEB-5838 (FR-5) — where a screen reader's increase (+1) or decrease (-1) puts the film: 30 s on, or 10 s back, within the film. */
internal fun handsetSeekStep(positionMs: Long, durationMs: Long, direction: Int): Long =
    (positionMs + if (direction > 0) SEEK_FORWARD_MS else -SEEK_BACK_MS).coerceIn(0L, durationMs.coerceAtLeast(0L))
private val CARD = Color(0xFF0E1119)

internal enum class HandsetRailItem { SUBTITLES, NEXT, EPISODES, LOCK, GUIDE }

/** The rail for a title: Subtitles first, then Next (or Episodes when there is no next but a season), then Lock. */
internal fun handsetRailFor(hasNextEp: Boolean, hasSeason: Boolean): List<HandsetRailItem> = buildList {
    add(HandsetRailItem.SUBTITLES)
    if (hasNextEp) add(HandsetRailItem.NEXT) else if (hasSeason) add(HandsetRailItem.EPISODES)
    add(HandsetRailItem.LOCK)
}

internal fun hmsLabel(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600; val m = (total % 3600) / 60; val s = total % 60
    return if (h > 0) "$h:${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}" else "$m:${s.toString().padStart(2, '0')}"
}

// ─── The chrome ────────────────────────────────────────────────────────────────

@Composable
internal fun HandsetPlayerChrome(
    colors: RaviloColors,
    itemTitle: String,
    itemKicker: String?,
    // R303 (FR-R303-1/2) — the identity slot between the title and the cast glyph.
    logoUrl: String? = null,
    logoInk: String? = null,
    seriesName: String? = null,
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
    scrubbing: Boolean,
    scrubPos: Long,
    isPlaying: Boolean,
    railItems: List<HandsetRailItem>,
    stallActive: Boolean,
    seekMomentActive: Boolean,
    /** FR-R244-7 — only while the SYSTEM has rotation locked; a permanent rotate button is out of scope. */
    showRotate: Boolean,
    landscapeForced: Boolean,
    /** FR-R244-15 — the Live TV player: no seek bar, a Now/Next line in its place, no skip buttons. */
    showSeek: Boolean = true,
    showSkips: Boolean = true,
    liveLine: String? = null,
    /** DEB-3506 (R251 FR-R251-4) — the bottom band's height from the screen's foot (band + gesture-bar inset), so captions can rise above it. */
    onBottomBandHeight: (Int) -> Unit = {},
    onBack: () -> Unit,
    onRotate: () -> Unit,
    /** Set when a season exists: tapping the kicker + title opens the season sheet (FR-R244-11). */
    onTitleTap: (() -> Unit)? = null,
    /** R245 (FR-R245-1/4) — the cast button; casting from inside the player hands the position over. */
    castSlot: (@Composable () -> Unit)? = null,
    /** R376 (FR-R376-8) — picture-in-picture, where the platform has it (a browser); null = absent. */
    onPictureInPicture: (() -> Unit)? = null,
    /** R376 (FR-R376-4b) — toggles the browser tab's full screen; drawn only where [PlayerFullscreen.available], and flipped by [PlayerFullscreen.active]. */
    onFullscreen: () -> Unit = {},
    onSkipBack: () -> Unit,
    onPlayPause: () -> Unit,
    onSkipFwd: () -> Unit,
    onRail: (HandsetRailItem) -> Unit,
    onSeekStart: (Long) -> Unit,
    onSeekDrag: (Long) -> Unit,
    onSeekEnd: () -> Unit,
    /** DEB-8862 (DEB-8849 FR-4) — the picture of [scrubPos] above the thumb while dragging; null when the ticket has no preview descriptor. */
    scrubPreview: ((Long) -> ScrubPreviewFrame<ImageBitmap>)? = null,
    /** DEB-11794 (FR-4, FR-6, DEB-12097) — the scrub is a sideways swipe on the video: the tile and the time stand in one fixed place, centred (upright: in the black above the picture), and the bar has no bubble of its own. */
    swipeTile: Boolean = false,
) {
    val portrait = LocalPortrait.current
    val density = LocalDensity.current
    val bottomInsetPx = WindowInsets.safeDrawing.getBottom(density)
    val topInset = with(density) { WindowInsets.safeDrawing.getTop(density).toDp() }
    val topScrim = remember { handsetTopShade() }
    val botScrim = remember { handsetBottomShade() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(HANDSET_TOP_SHADE_DP.dp).align(Alignment.TopCenter).background(topScrim))
        Box(Modifier.fillMaxWidth().height(HANDSET_BOTTOM_SHADE_DP.dp).align(Alignment.BottomCenter).background(botScrim))

        // DEB-12097 (FR-6) — a swipe's tile and time: upright, centred between the top bar and the picture (the 16:9 picture is centred on the screen), sideways 24 dp from the top; fixed for the whole swipe.
        if (swipeTile && scrubbing && durationMs > 0) {
            val barBottom = topInset + SWIPE_TOP_BAR_DP.dp
            val top = if (portrait) (((barBottom + (maxHeight - maxWidth * 9f / 16f) / 2f) / 2f) - SWIPE_COLUMN_H / 2).coerceAtLeast(barBottom) else SWIPE_TILE_TOP
            Box(Modifier.align(Alignment.TopCenter).offset(y = top)) {
                ScrubTileFixed(colors, scrubPreview?.invoke(scrubPos) ?: ScrubPreviewFrame.None, hmsLabel(scrubPos))
            }
        }

        // FR-R244-13 — everything below is inset from the notch / punch-hole / gesture bar.
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            // ── Top bar: back · kicker + title · rotate-when-locked ──
            Row(
                modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HandsetIconButton(size = HANDSET_TARGET, onClick = onBack, label = str("player.back"), showLabel = false) { tint ->
                    Canvas(Modifier.size(20.dp)) {
                        val p = Path().apply {
                            moveTo(size.width * 0.62f, size.height * 0.12f)
                            lineTo(size.width * 0.28f, size.height * 0.5f)
                            lineTo(size.width * 0.62f, size.height * 0.88f)
                        }
                        drawPath(p, tint, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round))
                    }
                }
                Column(
                    Modifier.weight(1f).padding(horizontal = 6.dp)
                        .then(if (onTitleTap != null) Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTitleTap) else Modifier),
                ) {
                    itemKicker?.let {
                        Text(it.uppercase(), color = colors.accentSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(itemTitle, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                // R303 (FR-R303-1) — immediately left of the cast glyph; the title column's weight(1f) is what
                // yields to it. FR-R303-6's AirPlay chip does not exist in this build (no iOS target), so
                // nothing hides it here yet.
                PlayerIdentSlot(
                    logoUrl = logoUrl, logoInk = logoInk, seriesName = seriesName,
                    maxWidth = PHONE_IDENT_MAX_WIDTH, maxHeight = PHONE_IDENT_MAX_HEIGHT,
                    nameFontSize = 14.sp, nameLineHeight = 16.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                castSlot?.invoke()
                if (onPictureInPicture != null) {
                    HandsetIconButton(size = HANDSET_TARGET, onClick = onPictureInPicture, label = str("player.pip"), showLabel = false) { tint ->
                        Canvas(Modifier.size(20.dp)) {
                            drawRoundRect(tint, Offset(0f, size.height * 0.14f), Size(size.width, size.height * 0.72f), CornerRadius(3.dp.toPx()), style = Stroke(2.dp.toPx()))
                            drawRoundRect(tint, Offset(size.width * 0.5f, size.height * 0.48f), Size(size.width * 0.38f, size.height * 0.28f), CornerRadius(1.5.dp.toPx()))
                        }
                    }
                }
                if (PlayerFullscreen.available) {
                    val fullscreenActive = PlayerFullscreen.active
                    HandsetIconButton(size = HANDSET_TARGET, onClick = onFullscreen, label = str(if (fullscreenActive) "desk.exit_fullscreen" else "desk.fullscreen"), showLabel = false) { tint ->
                        Canvas(Modifier.size(20.dp)) {
                            // Four corner brackets: outward to enter full screen, inward to leave it.
                            val a = size.width * 0.08f; val b = size.width * 0.38f; val c = size.width * 0.62f; val d = size.width * 0.92f
                            val w = 2.dp.toPx()
                            fun corner(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float) {
                                val p = Path().apply { moveTo(x0, y0); lineTo(x1, y1); lineTo(x2, y2) }
                                drawPath(p, tint, style = Stroke(width = w, cap = StrokeCap.Round))
                            }
                            if (fullscreenActive) {
                                corner(b, a, b, b, a, b); corner(c, a, c, b, d, b); corner(b, d, b, c, a, c); corner(c, d, c, c, d, c)
                            } else {
                                corner(a, b, a, a, b, a); corner(c, a, d, a, d, b); corner(a, c, a, d, b, d); corner(c, d, d, d, d, c)
                            }
                        }
                    }
                }
                if (showRotate) {
                    HandsetIconButton(size = HANDSET_TARGET, onClick = onRotate, label = str("pl.rotate"), showLabel = false) { tint ->
                        Canvas(Modifier.size(20.dp)) {
                            val r = if (landscapeForced) Size(size.width * 0.6f, size.height * 0.9f) else Size(size.width * 0.9f, size.height * 0.6f)
                            drawRoundRect(tint, Offset((size.width - r.width) / 2, (size.height - r.height) / 2), r, CornerRadius(3.dp.toPx()), style = Stroke(2.dp.toPx()))
                        }
                    }
                }
            }

            // ── Centred transport ──
            Row(
                modifier = Modifier.align(Alignment.Center).handsetStepAside(scrubbing, HANDSET_TRANSPORT_TAG),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (portrait) 26.dp else 40.dp),
            ) {
                if (showSkips) HandsetSkipButton(label = "10 s", description = str("player.skip_back_10"), back = true, onClick = onSkipBack)
                HandsetPlayButton(isPlaying = isPlaying, name = str(if (isPlaying) "player.pause" else "action.play"), buffering = stallActive, colors = colors, onClick = onPlayPause)
                if (showSkips) HandsetSkipButton(label = "30 s", description = str("player.skip_forward_30"), back = false, onClick = onSkipFwd)
            }

            // ── Landscape rail: a right-edge column, vertically centred ──
            if (!portrait) {
                Column(
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 6.dp).handsetStepAside(scrubbing, HANDSET_RAIL_TAG),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    railItems.forEach { HandsetRailButton(it, onClick = { onRail(it) }) }
                }
            }

            // ── Bottom: (portrait rail row) · seek bar + times, or the live line ──
            Column(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .onSizeChanged { onBottomBandHeight(it.height + bottomInsetPx) }   // DEB-3506 (R251 FR-R251-4)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                if (portrait) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp).handsetStepAside(scrubbing, HANDSET_RAIL_TAG),
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                    ) {
                        railItems.forEach { HandsetRailButton(it, onClick = { onRail(it) }) }
                    }
                }
                if (showSeek) {
                    HandsetSeekBar(
                        colors = colors, positionMs = positionMs, durationMs = durationMs, bufferedMs = bufferedMs,
                        scrubbing = scrubbing, scrubPos = scrubPos, isSeeking = seekMomentActive,
                        onSeekStart = onSeekStart, onSeekDrag = onSeekDrag, onSeekEnd = onSeekEnd,
                        scrubPreview = scrubPreview, swipeTile = swipeTile,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(hmsLabel(if (scrubbing) scrubPos else positionMs), color = Color.White.copy(0.9f), fontSize = 13.sp, fontFamily = Sora)
                        Text(hmsLabel(durationMs), color = Color.White.copy(0.6f), fontSize = 13.sp, fontFamily = Sora)
                    }
                } else if (liveLine != null) {
                    Text(liveLine, color = Color.White.copy(0.85f), fontSize = 13.sp, fontFamily = Sora, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ─── Buttons ──────────────────────────────────────────────────────────────────

@Composable
private fun HandsetIconButton(
    size: Dp,
    onClick: () -> Unit,
    label: String? = null,
    showLabel: Boolean = true,
    /** DEB-5838 (FR-5) — what a screen reader says when it differs from the visible [label] ("10 s" → "Back 10 seconds"). */
    description: String? = null,
    glyph: @Composable (tint: Color) -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.32f))
                .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)
                // DEB-5838 (FR-5) — a label hidden by showLabel = false still names the node.
                .semantics { (description ?: label)?.let { contentDescription = it } },
            contentAlignment = Alignment.Center,
        ) { glyph(Color.White) }
        if (label != null && showLabel) {
            Spacer(Modifier.height(3.dp))
            Text(label, color = Color.White.copy(0.85f), fontSize = 13.sp, fontFamily = Sora, maxLines = 1)
        }
    }
}

/** FR-R244-1 — the amount is a label under the arrow ("10 s" / "30 s"), never a numeral inside the glyph. */
@Composable
private fun HandsetSkipButton(label: String, description: String, back: Boolean, onClick: () -> Unit) {
    HandsetIconButton(size = 50.dp, onClick = onClick, label = label, description = description) { tint -> SkipGlyph(back, tint) }
}

/**
 * The −10 s / +30 s arrow: a three-quarter arc opening at the top, arrowhead at the open end.
 * R257 (FR-R257-6) — back turns COUNTER-clockwise with its head at the upper left pointing left;
 * forward turns clockwise with its head at the upper right pointing right. These were swapped (the
 * back glyph was every platform's "forward"). R301 — one drawing, shared with the cast remote, which
 * had kept its own copy of the swapped version.
 */
@Composable
internal fun SkipGlyph(back: Boolean, tint: Color, size: Dp = 22.dp) {
    Canvas(Modifier.size(size)) {
        val stroke = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
        val r = this.size.minDimension * 0.36f
        val c = Offset(this.size.width / 2, this.size.height / 2)
        val arc = skipArc(back)
        drawArc(tint, arc.startAngle, arc.sweepAngle, false, Offset(c.x - r, c.y - r), Size(r * 2, r * 2), style = stroke)
        val d = arc.tipSide.toFloat()
        val tipX = c.x + d * r * 0.5f
        val tipY = c.y - r
        val head = Path().apply {
            moveTo(tipX - d * 5.dp.toPx(), tipY - 3.dp.toPx())
            lineTo(tipX, tipY)
            lineTo(tipX - d * 5.dp.toPx(), tipY + 4.dp.toPx())
        }
        drawPath(head, tint, style = stroke)
    }
}

@Composable
private fun HandsetPlayButton(isPlaying: Boolean, name: String, buffering: Boolean, colors: RaviloColors, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.92f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = name },   // DEB-5838 (FR-5)
        contentAlignment = Alignment.Center,
    ) {
        if (buffering) {
            // R218 moment C at phone scale: the spinner stands in for the play button; no text.
            CircularProgressIndicator(color = colors.accent, strokeWidth = 3.dp, modifier = Modifier.size(30.dp))
        } else {
            Canvas(Modifier.size(28.dp)) {
                val ink = Color(0xFF0A0C13)
                if (isPlaying) {
                    val bw = size.width * 0.26f; val gap = size.width * 0.16f
                    drawRoundRect(ink, Offset(size.width / 2 - gap / 2 - bw, 0f), Size(bw, size.height), CornerRadius(2.dp.toPx()))
                    drawRoundRect(ink, Offset(size.width / 2 + gap / 2, 0f), Size(bw, size.height), CornerRadius(2.dp.toPx()))
                } else {
                    val p = Path().apply {
                        moveTo(size.width * 0.2f, 0f); lineTo(size.width * 1.02f, size.height / 2); lineTo(size.width * 0.2f, size.height); close()
                    }
                    drawPath(p, ink)
                }
            }
        }
    }
}

@Composable
private fun HandsetRailButton(item: HandsetRailItem, onClick: () -> Unit) {
    val label = when (item) {
        HandsetRailItem.SUBTITLES -> str("pl.subtitles")
        HandsetRailItem.NEXT -> str("pl.next")
        HandsetRailItem.EPISODES -> str("pl.episodes")
        HandsetRailItem.LOCK -> str("pl.lock")
        HandsetRailItem.GUIDE -> str("pl.guide")
    }
    HandsetIconButton(size = HANDSET_TARGET, onClick = onClick, label = label) { tint ->
        Canvas(Modifier.size(20.dp)) {
            val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            when (item) {
                HandsetRailItem.SUBTITLES -> {
                    drawRoundRect(tint, Offset(0f, size.height * 0.18f), Size(size.width, size.height * 0.64f), CornerRadius(3.dp.toPx()), style = stroke)
                    drawLine(tint, Offset(size.width * 0.2f, size.height * 0.5f), Offset(size.width * 0.55f, size.height * 0.5f), stroke.width, StrokeCap.Round)
                    drawLine(tint, Offset(size.width * 0.2f, size.height * 0.66f), Offset(size.width * 0.8f, size.height * 0.66f), stroke.width, StrokeCap.Round)
                }
                HandsetRailItem.NEXT -> {
                    val p = Path().apply { moveTo(size.width * 0.1f, size.height * 0.1f); lineTo(size.width * 0.7f, size.height * 0.5f); lineTo(size.width * 0.1f, size.height * 0.9f); close() }
                    drawPath(p, tint)
                    drawLine(tint, Offset(size.width * 0.86f, size.height * 0.1f), Offset(size.width * 0.86f, size.height * 0.9f), 2.6.dp.toPx(), StrokeCap.Round)
                }
                HandsetRailItem.EPISODES -> {
                    for (i in 0..2) {
                        val y = size.height * (0.2f + i * 0.3f)
                        drawLine(tint, Offset(0f, y), Offset(size.width * 0.28f, y), 3.dp.toPx(), StrokeCap.Round)
                        drawLine(tint, Offset(size.width * 0.42f, y), Offset(size.width, y), stroke.width, StrokeCap.Round)
                    }
                }
                HandsetRailItem.LOCK -> {
                    drawRoundRect(tint, Offset(size.width * 0.12f, size.height * 0.45f), Size(size.width * 0.76f, size.height * 0.5f), CornerRadius(3.dp.toPx()), style = stroke)
                    drawArc(tint, 180f, 180f, false, Offset(size.width * 0.28f, size.height * 0.08f), Size(size.width * 0.44f, size.height * 0.6f), style = stroke)
                }
                HandsetRailItem.GUIDE -> {
                    for (i in 0..1) for (j in 0..1) {
                        drawRoundRect(tint, Offset(size.width * (0.05f + i * 0.5f), size.height * (0.05f + j * 0.5f)), Size(size.width * 0.4f, size.height * 0.4f), CornerRadius(2.dp.toPx()), style = stroke)
                    }
                }
            }
        }
    }
}

/** DEB-12097 (FR-6) — the upright top bar's foot under the status bar, and the height of the tile with its time: what the fixed swipe column centres between the bar and the picture. */
private const val SWIPE_TOP_BAR_DP = 58
private val SWIPE_COLUMN_H = 124.dp
internal const val HANDSET_TRANSPORT_TAG = "handset-transport"
internal const val HANDSET_RAIL_TAG = "handset-rail"
internal const val HANDSET_BUBBLE_TAG = "handset-bubble"
private val HANDSET_BUBBLE_W = 72.dp
private val HANDSET_TILE_W = 160.dp
private val HANDSET_TILE_H = 90.dp

/** DEB-8862 — what the test reads: the alpha the stepping-aside controls are being drawn at (compose alpha is not in the semantics tree). */
internal val HandsetStepAsideAlpha = SemanticsPropertyKey<Float>("HandsetStepAsideAlpha")

/**
 * DEB-8862 (DEB-8849 FR-4) — while a finger is down on the bar, whatever sits under the tile (the rail, the centre transport) fades out with the
 * chrome's own 0.2 s and comes back on release; with reduced motion it goes and comes back at once. Every drag, with or without a tile.
 */
@Composable
internal fun Modifier.handsetStepAside(scrubbing: Boolean, tag: String): Modifier {
    val alpha by animateFloatAsState(if (scrubbing) 0f else 1f, if (LocalReducedMotion.current) snap() else tween(200), label = tag)
    return this.graphicsLayer { this.alpha = alpha }.testTag(tag).semantics { this[HandsetStepAsideAlpha] = alpha }
}

/**
 * DEB-8862 (DEB-8849 FR-4), DEB-8865 (FR-6) — while a finger is down on a bar: the picture of the moment above the thumb, the time bubble under it.
 * Called inside the bar's own box, so the tile is placed against its width. A ticket (or a cast session) with no descriptor, or a failed fetch,
 * is the bubble alone — never an empty frame. The player's bar and the cast remote's draw this one thing.
 */
@Composable
internal fun HandsetScrubTile(
    colors: RaviloColors, scrubPreview: ((Long) -> ScrubPreviewFrame<ImageBitmap>)?, scrubPos: Long, durationMs: Long, scrubFrac: Float, widthDp: androidx.compose.ui.unit.Dp,
) {
    val frame = if (durationMs > 0) scrubPreview?.invoke(scrubPos) else null
    val hasTile = frame != null && frame !is ScrubPreviewFrame.None
    // The bubble stays centred under the tile at a clamped end, where the thumb runs out from under it.
    val halfW = if (hasTile) HANDSET_TILE_W / 2 else HANDSET_BUBBLE_W / 2
    val centre = (widthDp * scrubFrac).coerceIn(halfW, (widthDp - halfW).coerceAtLeast(halfW))
    if (hasTile) {
        ScrubPreviewTileOverlay(
            colors, frame, scrubFrac, hmsLabel(scrubPos),
            tileSize = DpSize(HANDSET_TILE_W, HANDSET_TILE_H), radius = 10.dp, gap = 36.dp, showTime = false,
        )
    }
    Box(
        Modifier.offset(x = centre - HANDSET_BUBBLE_W / 2, y = (-30).dp).width(HANDSET_BUBBLE_W)
            .background(Color(0xF00A0C13), RoundedCornerShape(9.dp))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(9.dp))
            .padding(vertical = 5.dp).testTag(HANDSET_BUBBLE_TAG),
        contentAlignment = Alignment.Center,
    ) { Text(hmsLabel(scrubPos), color = Color(0xFFF3F4FB), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace) }
}

// ─── Seek bar (FR-R244-9) ─────────────────────────────────────────────────────

@Composable
private fun HandsetSeekBar(
    colors: RaviloColors,
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
    scrubbing: Boolean,
    scrubPos: Long,
    isSeeking: Boolean,
    onSeekStart: (Long) -> Unit,
    onSeekDrag: (Long) -> Unit,
    onSeekEnd: () -> Unit,
    scrubPreview: ((Long) -> ScrubPreviewFrame<ImageBitmap>)?,
    swipeTile: Boolean = false,
) {
    val played = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val buffered = if (durationMs > 0) (bufferedMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val scrubFrac = if (durationMs > 0 && scrubbing) (scrubPos.toFloat() / durationMs).coerceIn(0f, 1f) else played
    // The ghost mark: where the drag began, kept for the drag's whole life.
    var ghostFrac by remember { mutableFloatStateOf(-1f) }
    LaunchedEffect(scrubbing) { if (scrubbing && ghostFrac < 0f) ghostFrac = played; if (!scrubbing) ghostFrac = -1f }
    val accent = colors.accent; val accentS = colors.accentSecondary

    fun posAt(x: Float, widthPx: Int): Long {
        if (durationMs <= 0 || widthPx <= 0) return 0L
        return ((x / widthPx) * durationMs).toLong().coerceIn(0L, durationMs)
    }

    // DEB-5838 (FR-5) — a slider to a screen reader: "{position} of {duration}", increase/decrease as the Back/Forward buttons, set-progress.
    val seekName = str("player.seek_position")
    val seekState = str("player.seek_state", mapOf("position" to hmsLabel(positionMs), "duration" to hmsLabel(durationMs)))

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widthDp = maxWidth
        if (scrubbing && !swipeTile) HandsetScrubTile(colors, scrubPreview, scrubPos, durationMs, scrubFrac, widthDp)   // DEB-12097 — a swipe's tile and time are in their fixed place, not over the knob
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(HANDSET_TARGET)
                .semantics {
                    contentDescription = seekName
                    stateDescription = seekState
                    progressBarRangeInfo = ProgressBarRangeInfo(positionMs.toFloat().coerceIn(0f, durationMs.toFloat().coerceAtLeast(1f)), 0f..durationMs.toFloat().coerceAtLeast(1f), steps = 1)
                    // The reader asks for a value above or below the current one; the direction is what we take, the step is ours.
                    setProgress { v ->
                        val to = handsetSeekStep(positionMs, durationMs, if (v >= positionMs) 1 else -1)
                        onSeekStart(to); onSeekEnd(); true
                    }
                }
                .pointerInput(durationMs) {
                    detectTapGestures(onTap = { offset -> onSeekStart(posAt(offset.x, size.width)); onSeekEnd() })
                }
                .pointerInput(durationMs) {
                    detectDragGestures(
                        onDragStart = { offset -> ghostFrac = played; onSeekStart(posAt(offset.x, size.width)) },
                        onDrag = { change, _ -> change.consume(); onSeekDrag(posAt(change.position.x, size.width)) },
                        onDragEnd = { onSeekEnd() },
                        onDragCancel = { onSeekEnd() },
                    )
                },
        ) {
            val barH = (if (scrubbing) 6.dp else 4.dp).toPx()
            val y = center.y; val w = size.width
            val corner = CornerRadius(barH / 2)
            drawRoundRect(Color.White.copy(alpha = 0.22f), Offset(0f, y - barH / 2), Size(w, barH), corner)
            if (buffered > 0f) drawRoundRect(Color.White.copy(alpha = 0.30f), Offset(0f, y - barH / 2), Size(w * buffered, barH), corner)
            if (scrubFrac > 0f) {
                val grad = Brush.linearGradient(listOf(accent, accentS), start = Offset.Zero, end = Offset(w, 0f))
                drawRoundRect(grad, Offset(0f, y - barH / 2), Size(w * scrubFrac, barH), corner)
            }
            if (scrubbing && ghostFrac >= 0f) {
                drawRect(Color.White.copy(alpha = 0.7f), Offset(w * ghostFrac - 1.dp.toPx(), y - 9.dp.toPx()), Size(2.dp.toPx(), 18.dp.toPx()))
            }
            val thumbR = (if (scrubbing) 13.dp else 7.dp).toPx()   // 26 px thumb while dragging
            drawCircle(Color.White, thumbR, Offset(w * scrubFrac, y))
            if (isSeeking) drawCircle(Color.White.copy(alpha = 0.35f), thumbR + 6.dp.toPx(), Offset(w * scrubFrac, y))
        }
    }
}

// ─── Lock (FR-R244-8) ─────────────────────────────────────────────────────────

@Composable
internal fun HandsetLockOverlay(onUnlock: () -> Unit) {
    var hintUntil by remember { mutableLongStateOf(0L) }
    var hintRev by remember { mutableIntStateOf(0) }
    var hintVisible by remember { mutableStateOf(false) }
    LaunchedEffect(hintRev) {
        if (hintRev == 0) return@LaunchedEffect
        hintVisible = true
        delay(LOCK_HINT_MS)
        hintVisible = false
    }
    Box(
        Modifier
            .fillMaxSize()
            // Every gesture is inert while locked: this layer takes them all. A tap shows the hint, a
            // long-press unlocks. The system back is NOT intercepted here (it reaches the root).
            .pointerInput(Unit) {
                detectTapGestures(onTap = { hintRev++ }, onLongPress = { onUnlock() })
            }
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedVisibility(visible = hintVisible, enter = fadeIn(tween(120)), exit = fadeOut(tween(200))) {
                Text(
                    str("pl.locked_hint"),
                    color = Color.White, fontSize = 13.sp, fontFamily = Sora, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 10.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
            Box(
                Modifier.size(HANDSET_TARGET).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)).border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(20.dp)) {
                    val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                    drawRoundRect(Color.White, Offset(size.width * 0.12f, size.height * 0.45f), Size(size.width * 0.76f, size.height * 0.5f), CornerRadius(3.dp.toPx()), style = stroke)
                    drawArc(Color.White, 180f, 180f, false, Offset(size.width * 0.28f, size.height * 0.08f), Size(size.width * 0.44f, size.height * 0.6f), style = stroke)
                }
            }
        }
    }
}

// ─── Gestures (FR-R244-4/5/6) ─────────────────────────────────────────────────

internal enum class SwipeSide { LEFT, RIGHT }

/**
 * The handset's gesture surface, drawn UNDER the chrome so the controls take their own taps first:
 * single tap toggles the chrome; double-tap in the outer thirds moves the seek target (accumulating while the
 * ripple is up, which is until the landing 0.8 s after the last, never raising the chrome); a drag whose first
 * movement past the touch slop is sideways scrubs (DEB-11794, FR-4: 3 minutes for the width, landing on lift),
 * one whose first movement is vertical is brightness on the left half and volume on the right (each only when the
 * platform offers a setter) for its whole length; a pinch toggles fit / fill. Everything here is reported
 * upward — the layer owns only its own transient visuals.
 */
@Composable
internal fun HandsetGestureLayer(
    enabled: Boolean,
    brightness: Float?,
    setBrightness: ((Float) -> Unit)?,
    volume: Float?,
    setVolume: ((Float) -> Unit)?,
    fill: Boolean,
    onSingleTap: () -> Unit,
    /** Called with the increment (−10 000 / +30 000) on every double-tap; the ripple shows the running total until the landing. */
    onDoubleTapSeek: (Long) -> Unit,
    onFillChange: (Boolean) -> Unit,
    /** DEB-11794 (FR-4) — false while a sideways swipe must not scrub (Live TV, picture in picture); a locked screen is [enabled] false. */
    scrubEnabled: Boolean = true,
    /** A sideways swipe began; then the finger's distance from where it began, as a fraction of the video's width (negative to the left); then it ended ([cancelled]: a second finger came down). */
    onScrubStart: () -> Unit = {},
    onScrubTo: (Float) -> Unit = {},
    onScrubEnd: (cancelled: Boolean) -> Unit = {},
    /** DEB-11794 (FR-4, FR-6, DEB-12097) — while a run of double-taps is pending, where the film is and where it will land, as fractions of its length; null draws no bar. */
    runBar: DoubleTapRunBar? = null,
) {
    val portrait = LocalPortrait.current
    // Double-tap ripple + accumulator
    var rippleSide by remember { mutableStateOf<SwipeSide?>(null) }
    var rippleTotalMs by remember { mutableLongStateOf(0L) }
    var rippleRev by remember { mutableIntStateOf(0) }
    LaunchedEffect(rippleRev) {
        if (rippleRev == 0) return@LaunchedEffect
        delay(SeekGlide.LAND_MS)   // DEB-11794 (FR-4) — the run lands this long after its last tap
        rippleSide = null; rippleTotalMs = 0L
    }
    // Swipe pill
    var swipeSide by remember { mutableStateOf<SwipeSide?>(null) }
    var swipeLevel by remember { mutableFloatStateOf(0f) }
    var swipeRev by remember { mutableIntStateOf(0) }
    var swipeActive by remember { mutableStateOf(false) }
    LaunchedEffect(swipeRev, swipeActive) {
        if (swipeActive || swipeRev == 0) return@LaunchedEffect
        delay(SWIPE_PILL_LINGER_MS)
        swipeSide = null
    }
    // Fit / fill toast
    var toastRev by remember { mutableIntStateOf(0) }
    var toastVisible by remember { mutableStateOf(false) }
    var toastFill by remember { mutableStateOf(fill) }
    LaunchedEffect(toastRev) {
        if (toastRev == 0) return@LaunchedEffect
        toastVisible = true
        delay(FIT_TOAST_MS)
        toastVisible = false
    }
    val currentFill by rememberUpdatedState(fill)
    val currentBrightness by rememberUpdatedState(brightness)
    val currentVolume by rememberUpdatedState(volume)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentScrubEnabled by rememberUpdatedState(scrubEnabled)
    val currentScrubStart by rememberUpdatedState(onScrubStart)
    val currentScrubTo by rememberUpdatedState(onScrubTo)
    val currentScrubEnd by rememberUpdatedState(onScrubEnd)

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { if (currentEnabled) onSingleTap() },
                    onDoubleTap = { offset ->
                        if (!currentEnabled) return@detectTapGestures
                        val third = size.width / 3f
                        val side = when {
                            offset.x < third -> SwipeSide.LEFT
                            offset.x > third * 2 -> SwipeSide.RIGHT
                            else -> return@detectTapGestures      // the centre third is never a seek
                        }
                        val inc = if (side == SwipeSide.LEFT) -10_000L else 30_000L
                        rippleTotalMs = if (rippleSide == side) rippleTotalMs + inc else inc
                        rippleSide = side
                        rippleRev++
                        onDoubleTapSeek(inc)
                    },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!currentEnabled) return@awaitEachGesture
                    var mode = 0                         // 0 undecided · 1 brightness / volume · 2 pinch · 3 scrub · 4 a drag that does nothing
                    var originX = 0f                     // where the scrub's movement was decided: the target starts at the playing position there, with no jump by the slop
                    val side = if (down.position.x < size.width / 2f) SwipeSide.LEFT else SwipeSide.RIGHT
                    val setter = if (side == SwipeSide.LEFT) setBrightness else setVolume
                    var startLevel = 0f
                    var zoomAcc = 1f
                    val slop = viewConfiguration.touchSlop
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size >= 2) {
                            if (mode == 3) currentScrubEnd(true)
                            mode = 2
                            zoomAcc *= event.calculateZoom()
                            event.changes.forEach { it.consume() }
                            if (zoomAcc > 1.25f && !currentFill) { onFillChange(true); toastFill = true; toastRev++; zoomAcc = 1f }
                            else if (zoomAcc < 0.8f && currentFill) { onFillChange(false); toastFill = false; toastRev++; zoomAcc = 1f }
                            continue
                        }
                        if (mode == 2) continue
                        val ch = pressed.first()
                        val dy = ch.position.y - down.position.y
                        val dx = ch.position.x - down.position.x
                        if (mode == 0 && maxOf(abs(dx), abs(dy)) > slop) {
                            // DEB-11794 (FR-4) — the first movement past the slop decides the drag for its whole length: sideways scrubs, vertical is brightness or volume.
                            if (abs(dx) > abs(dy)) {
                                if (currentScrubEnabled) { mode = 3; originX = ch.position.x; currentScrubStart() } else mode = 4
                            } else if (setter != null) {
                                mode = 1
                                startLevel = (if (side == SwipeSide.LEFT) currentBrightness else currentVolume) ?: 0.5f
                                swipeSide = side; swipeActive = true
                            } else mode = 4
                        }
                        if (mode == 3) {
                            ch.consume()
                            currentScrubTo((ch.position.x - originX) / size.width.coerceAtLeast(1))
                        }
                        if (mode == 1) {
                            ch.consume()
                            val level = (startLevel - dy / size.height * 1.4f).coerceIn(0f, 1f)
                            swipeLevel = level
                            setter?.invoke(level)
                        }
                    }
                    if (mode == 1) { swipeActive = false; swipeRev++ }
                    if (mode == 3) currentScrubEnd(false)   // lifted: it lands once (or nothing, within 1 s of where it began)
                }
            },
    ) {
        // Double-tap ripple, carrying the accumulated amount (FR-R244-4)
        val side = rippleSide
        if (side != null) {
            Box(
                Modifier
                    .align(if (side == SwipeSide.LEFT) Alignment.CenterStart else Alignment.CenterEnd)
                    .fillMaxHeight()
                    .fillMaxWidth(0.33f)
                    .background(Color.White.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center,
            ) {
                val secs = abs(rippleTotalMs) / 1000
                Text(
                    (if (rippleTotalMs < 0) "−" else "+") + "$secs s",
                    color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(22.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
        // DEB-12097 (FR-6) — the run's thin bar: where the double-taps will land, at the picture's foot. It appears and goes as a cut, with the landing.
        if (runBar != null) DoubleTapRunBarView(runBar, portrait)
        // Brightness / volume pill at the edge it belongs to (FR-R244-5)
        val sw = swipeSide
        if (sw != null) {
            Box(
                Modifier
                    .align(if (sw == SwipeSide.LEFT) Alignment.CenterStart else Alignment.CenterEnd)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = if (portrait) 18.dp else 70.dp)
                    .width(30.dp).height(150.dp)
                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(15.dp))
                    .padding(4.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Box(Modifier.fillMaxWidth().fillMaxHeight(swipeLevel.coerceIn(0.02f, 1f)).background(Color.White, RoundedCornerShape(11.dp)))
                Canvas(Modifier.align(Alignment.TopCenter).padding(top = 6.dp).size(12.dp)) {
                    if (sw == SwipeSide.LEFT) drawCircle(Color.White.copy(0.9f), size.minDimension / 3, center, style = Stroke(1.6.dp.toPx()))
                    else {
                        val p = Path().apply { moveTo(0f, size.height * 0.35f); lineTo(size.width * 0.3f, size.height * 0.35f); lineTo(size.width * 0.65f, 0f); lineTo(size.width * 0.65f, size.height); lineTo(size.width * 0.3f, size.height * 0.65f); lineTo(0f, size.height * 0.65f); close() }
                        drawPath(p, Color.White.copy(0.9f))
                    }
                }
            }
        }
        // Fit / fill toast (FR-R244-6): one word, ~900 ms
        AnimatedVisibility(visible = toastVisible, enter = fadeIn(tween(120)), exit = fadeOut(tween(220)), modifier = Modifier.align(Alignment.Center)) {
            Text(
                str(if (toastFill) "pl.fill" else "pl.fit"),
                color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora,
                modifier = Modifier.background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

/** DEB-11794 (FR-6, DEB-12097) — the double-tap run's pending seek as fractions of the film: [now] where it is playing, [target] where the run will land. */
internal data class DoubleTapRunBar(val now: Float, val target: Float)

internal const val RUN_BAR_TAG = "run-bar"
internal val RUN_BAR_THICKNESS = 3.dp
internal val RUN_BAR_KNOB = 10.dp

/**
 * DEB-12097 (FR-6) — a 3 dp bar at the picture's foot: played to now in the skin's accent, the pending stretch in white 60 %, and a 10 dp white knob at the target with
 * a 1.5 dp `#0a0c13` 70 % edge. Upright it lies along the picture's foot, 16 dp in from each side and 8 dp up (the 16:9 picture is centred on the screen); sideways it is 44 dp
 * in and 28 dp up, clear of the gesture bar. No times, no buttons: decorative, so hidden from a screen reader.
 */
@Composable
private fun BoxScope.DoubleTapRunBarView(bar: DoubleTapRunBar, portrait: Boolean) {
    val colors = dev.jellystructure.ravilo.ui.theme.RaviloTheme.colors
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val foot = if (portrait) (maxHeight - maxWidth * 9f / 16f) / 2f else 0.dp   // the gap between the picture's foot and the screen's foot
        val inset = if (portrait) 16.dp else 44.dp
        val up = (if (portrait) 8.dp else 28.dp) + foot
        Canvas(
            Modifier.align(Alignment.BottomCenter).padding(start = inset, end = inset, bottom = up - (RUN_BAR_KNOB - RUN_BAR_THICKNESS) / 2).fillMaxWidth().height(RUN_BAR_KNOB)
                .clearAndSetSemantics { semanticsTestTag = RUN_BAR_TAG },
        ) {
            val h = RUN_BAR_THICKNESS.toPx()
            val top = (size.height - h) / 2f
            val radius = CornerRadius(h / 2f)
            val w = size.width
            val now = bar.now.coerceIn(0f, 1f); val target = bar.target.coerceIn(0f, 1f)
            drawRoundRect(Color.White.copy(alpha = 0.24f), Offset(0f, top), Size(w, h), radius)
            val lo = minOf(now, target); val hi = maxOf(now, target)
            if (hi > lo) drawRect(Color.White.copy(alpha = 0.6f), Offset(w * lo, top), Size(w * (hi - lo), h))
            if (now > 0f) drawRoundRect(Brush.linearGradient(listOf(colors.accent, colors.accentSecondary), start = Offset.Zero, end = Offset(w, 0f)), Offset(0f, top), Size(w * minOf(now, target), h), radius)
            val r = RUN_BAR_KNOB.toPx() / 2f
            val c = Offset(w * target, size.height / 2f)
            drawCircle(Color(0xFF0A0C13).copy(alpha = 0.7f), r + 1.5.dp.toPx(), c)
            drawCircle(Color.White, r, c)
        }
    }
}

// ─── Bottom sheet (FR-R244-10/11/12) ──────────────────────────────────────────

/**
 * FR-R244-10a (amendment 2026-09-28) — the drag rules of [HandsetSheet], pure so they are tested as written:
 * down follows the finger, up gives a rubber band, and a release leaves past a third of the height or on a
 * downward fling. A sheet that must be answered ([dismissible] false) rubber-bands both ways.
 */
internal object SheetDrag {
    const val LEAVE_FRACTION = 0.3f
    const val FLING_DP_PER_SEC = 1_000f
    const val MAX_OVER_DP = 24f
    /** How much of a finger's movement past a bound the sheet shows. */
    const val RESISTANCE = 0.35f

    /** Where the sheet shows for a finger [finger] px from the resting place: one to one down (when it may leave),
     *  and a [RESISTANCE] share of the way past a bound, at most [maxOverPx]. */
    fun shown(finger: Float, maxOverPx: Float, dismissible: Boolean): Float = when {
        finger < 0f -> maxOf(-maxOverPx, finger * RESISTANCE)
        !dismissible && finger > 0f -> minOf(maxOverPx, finger * RESISTANCE)
        else -> finger
    }

    /** Where the sheet sits after the finger moves [delta] px from where it shows now ([current]); coming back
     *  toward the resting place retraces the same curve. */
    fun next(current: Float, delta: Float, maxOverPx: Float, dismissible: Boolean): Float {
        val finger = if (current < 0f || (!dismissible && current > 0f)) current / RESISTANCE else current
        return shown(finger + delta, maxOverPx, dismissible)
    }

    /** Whether a release at [offset] px down, moving at [velocity] px/s (down is positive), takes the sheet away. */
    fun leaves(offset: Float, height: Float, velocity: Float, flingPx: Float, dismissible: Boolean): Boolean = when {
        !dismissible || offset <= 0f -> false
        velocity <= -flingPx -> false
        velocity >= flingPx -> true
        else -> height > 0f && offset >= height * LEAVE_FRACTION
    }
}

/** The handset's one sheet container: scrim (tap-away dismisses), rounded top, inset from the home
 *  indicator, at most ~72 % of the screen. Content decides the rest.
 *
 *  FR-R244-10a — it also follows the thumb: dragged down from anywhere that is not itself scrolling (a list inside
 *  scrolls first, and at its top the same drag moves the sheet), it leaves past a third or on a flick and springs
 *  back otherwise; up gives a little. The scrim fades with it. A leave is the same [onDismiss] a tap beside the
 *  sheet makes; when that keeps the sheet up (a picker going back a level) it springs back. [dismissible] false is
 *  a sheet that must be answered: tap-away and drag both leave it where it is. */
@Composable
internal fun HandsetSheet(visible: Boolean, onDismiss: () -> Unit, dismissible: Boolean = true,
                          /** R368 (dev review item 13) — on a computer, a popover under the toolbar instead of a dialog. */
                          popover: Boolean = false,
                          /** DEB-11096 (FR-20; FR-8) — the new player's episode rail under reduced motion: the sheet and its scrim come and go as a cut. */
                          cut: Boolean = false, content: @Composable () -> Unit) {
    // R337 — a computer's window shows the same content as a dialog in its middle: a sheet rising from the foot of a
    // 1200 dp window, across the sidebar, is a phone's gesture. (The phone layout in a narrow window keeps the sheet.)
    if (dev.jellystructure.ravilo.ui.theme.isDesktopLayout) {
        if (popover) DeskPopover(visible, onDismiss, content) else DeskDialog(visible, onDismiss, dismissible, content)
        return
    }
    val density = LocalDensity.current
    val flingPx = with(density) { SheetDrag.FLING_DP_PER_SEC.dp.toPx() }
    val overPx = with(density) { SheetDrag.MAX_OVER_DP.dp.toPx() }
    val scope = rememberCoroutineScope()
    val dragY = remember { mutableFloatStateOf(0f) }
    val sheetH = remember { mutableIntStateOf(0) }
    val settleJob = remember { mutableStateOf<Job?>(null) }
    val stillVisible = rememberUpdatedState(visible)
    val dismiss = rememberUpdatedState(onDismiss)
    val canLeave = rememberUpdatedState(dismissible)
    // A sheet shown again starts where it rests, whatever the last one was dragged to.
    LaunchedEffect(visible) { if (visible) { settleJob.value?.cancel(); dragY.floatValue = 0f } }

    fun dragBy(delta: Float) {
        settleJob.value?.cancel()
        dragY.floatValue = SheetDrag.next(dragY.floatValue, delta, overPx, canLeave.value)
    }
    fun settle(velocity: Float) {
        val from = dragY.floatValue
        val height = sheetH.intValue.toFloat()
        val leave = SheetDrag.leaves(from, height, velocity, flingPx, canLeave.value)
        settleJob.value?.cancel()
        settleJob.value = scope.launch {
            if (leave) {
                // The rest of the way at the finger's speed (never slower than a flick), then the tap-away's dismissal.
                val speed = maxOf(velocity, 2f * flingPx)
                val ms = ((height - from) / speed * 1000f).toInt().coerceIn(80, 220)
                animate(from, height, animationSpec = tween(ms, easing = LinearEasing)) { v, _ -> dragY.floatValue = v }
                dismiss.value()
                // A dismissal that keeps the sheet (a picker back to its first level) brings it back up.
                withFrameNanos { }; withFrameNanos { }
                if (!stillVisible.value) return@launch
                animate(dragY.floatValue, 0f, animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { v, _ -> dragY.floatValue = v }
            } else {
                animate(from, 0f, initialVelocity = velocity, animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium)) { v, _ -> dragY.floatValue = v }
            }
        }
    }
    // A list inside the sheet scrolls first; at its top, the rest of a downward drag moves the sheet, and a sheet
    // that has been pulled down comes back up before the list scrolls again.
    val nested = remember(overPx, flingPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y >= 0f || dragY.floatValue <= 0f) return Offset.Zero
                val take = maxOf(available.y, -dragY.floatValue)
                dragBy(take)
                return Offset(0f, take)
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                dragBy(available.y)
                return Offset(0f, available.y)
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dragY.floatValue == 0f) return Velocity.Zero
                settle(available.y)
                return available
            }
        }
    }
    val dragState = rememberDraggableState { delta -> dragBy(delta) }

    AnimatedVisibility(visible = visible, enter = if (cut) EnterTransition.None else fadeIn(tween(160)), exit = if (cut) ExitTransition.None else fadeOut(tween(160))) {
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    val h = sheetH.intValue
                    alpha = if (h > 0) 1f - (dragY.floatValue / h).coerceIn(0f, 1f) else 1f
                }
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = { if (dismissible) onDismiss() }),
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val maxH = maxHeight * 0.72f
        AnimatedVisibility(
            visible = visible,
            enter = if (cut) EnterTransition.None else slideInVertically { it } + fadeIn(tween(180)),
            exit = if (cut) ExitTransition.None else slideOutVertically { it } + fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxH)
                    .onSizeChanged { sheetH.intValue = it.height }
                    .nestedScroll(nested)
                    // Measured outside the moving sheet: inside it, each step would be read against a sheet that had
                    // already moved, and the sheet would travel half as far as the thumb.
                    .draggable(dragState, Orientation.Vertical, onDragStopped = { v -> settle(v) })
                    // Moved by placement, not by a draw-time translation: a list inside the sheet reads the finger
                    // against where the sheet is placed, and a translated layer would hand it zero after two steps.
                    .offset { IntOffset(0, dragY.floatValue.roundToInt()) }
                    .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                    // R338 — a light theme's sheet is its own surface; a dark theme's (and the film player's, which is always
                    // dark, KeepDark) keeps CARD, so nothing changes where the theme is dark.
                    .background((if (RaviloTheme.colors.isLight) RaviloTheme.colors.surface else CARD).copy(alpha = 0.97f))
                    // a sheet takes its own taps so they never reach the scrim or the video
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(top = 8.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).width(36.dp).height(4.dp).background(RaviloTheme.colors.fg.copy(0.25f), RoundedCornerShape(2.dp)))
                Spacer(Modifier.height(8.dp))
                content()
            }
        }
    }
}

/**
 * R368 (FR-R368-7, canvas §B8, dev review item 13) — the desktop's *Play on…* popover: under the toolbar's glyph at the
 * window's top right, 380 dp wide, no dimming; a click anywhere else closes it.
 */
@Composable
private fun DeskPopover(visible: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    if (visible) Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss))
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
        val maxH = maxHeight * 0.8f
        AnimatedVisibility(visible = visible, enter = fadeIn(tween(120)) + androidx.compose.animation.scaleIn(tween(120), initialScale = 0.97f), exit = fadeOut(tween(100))) {
            val shape = RoundedCornerShape(12.dp)
            Column(
                Modifier.padding(top = 52.dp, end = 14.dp).width(380.dp).heightIn(max = maxH)
                    .shadow(24.dp, shape).clip(shape)
                    .background(if (RaviloTheme.colors.isLight) RaviloTheme.colors.surface else CARD)
                    .border(1.dp, RaviloTheme.colors.fg.copy(alpha = 0.10f), shape)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
                    .verticalScroll(rememberScrollState())
                    .padding(top = 6.dp, bottom = 6.dp),
            ) { content() }
        }
    }
}

/** R337 — [HandsetSheet]'s content in a computer's window: a card in the middle, 440 dp wide, over a scrim; a click beside it dismisses. */
@Composable
private fun DeskDialog(visible: Boolean, onDismiss: () -> Unit, dismissible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible = visible, enter = fadeIn(tween(140)), exit = fadeOut(tween(120))) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.40f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = { if (dismissible) onDismiss() }),
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val maxH = maxHeight * 0.78f
        AnimatedVisibility(visible = visible, enter = fadeIn(tween(140)) + androidx.compose.animation.scaleIn(tween(140), initialScale = 0.97f), exit = fadeOut(tween(120))) {
            val shape = RoundedCornerShape(14.dp)
            Column(
                Modifier.padding(24.dp).width(440.dp).heightIn(max = maxH)
                    .shadow(30.dp, shape).clip(shape)
                    .background(if (RaviloTheme.colors.isLight) RaviloTheme.colors.surface else CARD)
                    .border(1.dp, RaviloTheme.colors.fg.copy(alpha = 0.10f), shape)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
                    .padding(top = 14.dp),
            ) { content() }
        }
    }
}

/** FR-R244-10 — the Subtitle size row inside the picker sheet: S · M · L, applied live; phone-local.
 *  [note] is the one line naming where the choice applies ("Applies on this phone only." here; R245's
 *  remote passes "Applies on {device}"), which is the only difference between the two destinations. */
@Composable
internal fun SubtitleSizeRow(colors: RaviloColors, current: Char, note: String, onPick: (Char) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        // DEB-11195 — the label keeps one line; when the three pills leave it too little width the pills wrap under it
        // (it was weight(1f) beside them and broke into four lines on a phone held sideways in the calm player's panel).
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(str("pl.sub_size"), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1, softWrap = false)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf('S' to "pl.size_s", 'M' to "pl.size_m", 'L' to "pl.size_l").forEach { (c, key) ->
                    val on = c == current
                    Text(
                        str(key), color = if (on) Color(0xFF0A0C13) else Color.White.copy(0.85f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora,
                        modifier = Modifier
                            .background(if (on) Color.White else Color.White.copy(alpha = 0.10f), RoundedCornerShape(20.dp))
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = { onPick(c) })
                            .heightIn(min = 36.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }
        Text(note, color = Color.White.copy(0.5f), fontSize = 13.sp, fontFamily = Sora, modifier = Modifier.padding(top = 6.dp))
    }
}

/** FR-R244-11 — the TV's horizontal episode rail as a vertical season list on a handset. */
@Composable
internal fun SeasonSheet(
    colors: RaviloColors,
    episodes: List<PlayerEpisodeEntry>,
    currentEpIndex: Int,
    onPick: (Int) -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) { listState.scrollToItem((currentEpIndex - 1).coerceAtLeast(0)) }
    val seasonLabel = playerRailSeasonLabel(episodes, str("detail.season"))   // R350 (FR-R350-6)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Text(str("pl.episodes") + (if (seasonLabel.isNotBlank()) " · $seasonLabel" else ""), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk)
        Spacer(Modifier.height(8.dp))
        LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(episodes, key = { _, e -> e.id }) { i, ep ->
                val current = i == currentEpIndex
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .background(if (current) Color.White.copy(alpha = 0.10f) else Color.Transparent, RoundedCornerShape(10.dp))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = { onPick(i) })
                        .padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.width(96.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(7.dp)).background(Color(0xFF1A1D28))
                            .border(if (current) 2.dp else 0.dp, if (current) colors.accent else Color.Transparent, RoundedCornerShape(7.dp)),
                    ) {
                        if (ep.stillUrls.any { it != null }) EpisodeTriptych(stillUrls = ep.stillUrls, modifier = Modifier.fillMaxSize())
                        if (ep.progressPct > 0f) {
                            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(0.25f))) {
                                Box(Modifier.fillMaxWidth(ep.progressPct.coerceIn(0f, 1f)).height(3.dp).background(colors.accent))
                            }
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            listOfNotNull(ep.numberLabel, ep.title).joinToString(" · "),
                            color = Color.White, fontSize = 14.sp, fontWeight = if (current) FontWeight.Bold else FontWeight.SemiBold, fontFamily = Sora,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            listOfNotNull(ep.durationLabel.takeIf { it.isNotBlank() }, if (current) str("player.now_playing").lowercase().replaceFirstChar { it.uppercase() } else null, if (ep.watched) str("action.watched") else null).joinToString(" · "),
                            color = Color.White.copy(0.55f), fontSize = 13.sp, fontFamily = Sora, maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
