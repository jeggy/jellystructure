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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.graphics.lerp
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.RemoteControl
import dev.jellystructure.ravilo.ui.RemoteTarget
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.PlayerFullscreen
import dev.jellystructure.ravilo.ui.focus.rememberFocusFace
import dev.jellystructure.ravilo.ui.theme.LocalRaviloTheme
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloColors
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import dev.jellystructure.shared.tv.ScrubPreviewFrame
import dev.jellystructure.shared.tv.SeekGlideTuning
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone

/**
 * DEB-10068 (DEB-9778 FR-2, FR-3, FR-4, FR-8) — the calm chrome, drawn over the same [PlayerScreenState] as [HandsetPlayerChrome]: what is playing
 * bottom left, the device's clock, the bar with `−left · Ends at HH:MM`, and the row. Stateless, like the shipped one: it reports
 * which control was clicked or hovered and the state holder does the work. Its own file, beside the phone's [HandsetPlayerChrome] and never inside it (R258: that
 * function sits at ART's register ceiling).
 *
 * DEB-10072 (FR-9, FR-10) — one chrome, three [surface]s: the TV (clock alone top right, ▶ and the row's pills), the phone held sideways (Back, the clock
 * and *Play on a TV* in the top strip; −10 · ▶ · +30, *Audio & Subs* and ⋯) and the desktop and web (Back and the clock; the volume, −10 · ▶ · +30 and the
 * pills). What is playing, the bar, its times and the paused card and page are the same on all three, so nothing there is written twice.
 *
 * On the TV every focus is one treatment — a white face, a dark label, the control grown by 5 % — and there is no ring and no second stroke, so nothing
 * stands under the face to be drawn twice. The phone and a mouse show no focus (R298): a touch is a touch, and the desktop's hovered control is a lifted
 * grey fill. Motion is [RaviloMotion]'s calm tokens and a cut under reduced motion.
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
    /** DEB-11794 (FR-6, DEB-12097) — a running glide's speed in × real time, negative backwards, 0 when none runs: the speed mark beside the tile's time. */
    glideSpeedX: Int = 0,
    /** DEB-11794 (FR-4, FR-6, DEB-12097) — the scrub is a sideways swipe on the video: the tile and the time stand in one fixed place, centred, instead of over the bar's knob. */
    swipeTile: Boolean = false,
    isPlaying: Boolean,
    focus: PlFocus,
    items: List<CalmRowItem>,
    /** DEB-10879 (FR-15) — the code of the episode *Previous* plays (`S02E10`), for its spoken name; null when the row has no Previous. */
    previousCode: String? = null,
    stallActive: Boolean,
    surface: CalmSurface = CalmSurface.TV,
    /** DEB-10071 (DEB-9778 FR-7) — a Next-up card holds the keys: the bar and the row under it show no focus. */
    focusHidden: Boolean = false,
    /** DEB-10070 (DEB-9778 FR-6) — paused: the synopsis and the hint; [page]: paused for a while, the logo travels to the top left and the clock grows. */
    paused: Boolean = false,
    page: Boolean = false,
    synopsis: String? = null,
    pageNext: CalmPageNext? = null,
    /** FR-9 — *Play on a TV*, in the phone's top strip, only when there is something to cast to (R360). */
    castSlot: (@Composable () -> Unit)? = null,
    /** FR-10 — the desktop's volume, 0–1, and whether it is muted. */
    volume: Float = 1f,
    muted: Boolean = false,
    onVolume: (Float) -> Unit = {},
    onMute: () -> Unit = {},
    /** FR-9 — ⋯ on the phone's row. */
    onMore: () -> Unit = {},
    onControlClick: (PlFocus) -> Unit,
    onControlHover: (PlFocus) -> Unit,
    /** DEB-11994 (FR-10, FR-24) — the control in [focus] is the mouse's (a hover): a lifted grey on the desktop. False: a key's, which draws the theme's colour face there as on the TV. */
    focusByPointer: Boolean = true,
    onSeekStart: (Long) -> Unit,
    onSeekDrag: (Long) -> Unit,
    onSeekEnd: () -> Unit,
    /** The band's measured height in px, so the subtitles rise above it (R251 FR-R251-4); the caller lifts them. */
    onTransportBandHeight: (Int) -> Unit = {},
    /** DEB-11124 (FR-21) — the TV's row has dropped picture in picture and full screen to keep clear of ▶; the key walk drops them with it. */
    onDropsIcons: (Boolean) -> Unit = {},
    /** DEB-11125 (FR-21) — the desktop's row has become the phone's sideways row (step 3); the key walk and ⋯ follow it. */
    onSideways: (Boolean) -> Unit = {},
    /** DEB-11125 (FR-21 step 4) — the row has gone to its narrowest: 16 dp margins, ⋯ alone on the right and holding *Audio & Subs*. */
    onTight: (Boolean) -> Unit = {},
) {
    // The one control drawn as focused: the TV's focus, the desktop's hovered control; none on the phone, nor while a Next-up card holds the keys.
    // DEB-11125 (FR-21 step 4) — the desktop's side margin is 16 dp instead of 40 when the row is at its narrowest; set by the row's own measuring below.
    var tight by remember { mutableStateOf(false) }
    val shown: PlFocus? = if (focusHidden || surface == CalmSurface.PHONE) null else focus
    val m = calmMetrics(surface)
    val topScrim = remember { calmTopShade() }
    // DEB-11753 (FR-24) — the shelf: deeper behind the row and the bar in the themes whose `focusRing` is a mid-tone, so a face in focus holds 3 : 1 over white video.
    val shelfTheme = LocalRaviloTheme.current
    val botScrim = remember(shelfTheme) { calmShelfBrush(shelfTheme) }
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
    val pageTopPx = with(density) { m.pageTop.toPx() }
    val clockDropPx = with(density) { (m.pageTop - m.padTop).toPx() }
    // The phone's content keeps inside the notch and the gesture bar; the shade and the wash are the whole window's.
    val insets = if (surface == CalmSurface.PHONE) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier
    val bottomInsetPx = if (surface == CalmSurface.PHONE) WindowInsets.safeDrawing.getBottom(density) else 0
    val clockPage = Modifier.graphicsLayer {
        transformOrigin = TransformOrigin(1f, 0f)
        val k = 1f + (RaviloMotion.CALM_PAGE_CLOCK_UP - 1f) * pageT
        scaleX = k; scaleY = k; translationY = clockDropPx * pageT
    }

    CompositionLocalProvider(LocalCalmFocusByPointer provides focusByPointer) {
    Box(Modifier.fillMaxSize().onGloballyPositioned { rootTopPx = it.positionInRoot().y }) {
        Box(Modifier.fillMaxWidth().height(CALM_TOP_SHADE_DP.dp).align(Alignment.TopCenter).background(topScrim))
        Box(Modifier.fillMaxWidth().height(CALM_SHELF_DP.dp).align(Alignment.BottomCenter).background(botScrim))
        // FR-6 — a dark wash behind the words, in with the page; the picture itself does not move, scale or blur.
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = pageT }.drawBehind { drawCalmWash() })

        Box(Modifier.fillMaxSize().then(insets)) {
            // DEB-11794 (FR-4, FR-6, DEB-12097) — a sideways swipe's tile and time: one fixed place, centred at the top of the screen (24–152 dp, the strip's empty middle
            // between Back and the clock), for the whole swipe. Nothing here steps aside, as the round ruled.
            if (swipeTile && scrubbing && surface == CalmSurface.PHONE && durationMs > 0) {
                Box(Modifier.align(Alignment.TopCenter).padding(top = SWIPE_TILE_TOP)) {
                    ScrubTileFixed(colors, scrubPreview?.invoke(scrubPos) ?: ScrubPreviewFrame.None, scrubPos.calmTimestamp())
                }
            }
            // FR-2 — alone at the top on the TV, over its own patch of shade; never focusable. It comes and goes with the chrome. FR-6 — on the page it grows where it stands.
            if (surface == CalmSurface.TV) CalmClock(
                Modifier.align(Alignment.TopEnd).padding(top = RaviloDimens.tvSafeV, end = RaviloDimens.screenPadH).calmArrival(RaviloMotion.CALM_LOGO_DELAY_MS).then(clockPage),
                glyphAlpha = (1f - 3f * pageT).coerceIn(0f, 1f), fontSize = m.clockText,
            ) else CalmTopStrip(
                m, shown, castSlot, onControlClick, onControlHover,
                clock = { CalmClock(Modifier.calmArrival(RaviloMotion.CALM_LOGO_DELAY_MS).then(clockPage), glyphAlpha = (1f - 3f * pageT).coerceIn(0f, 1f), fontSize = m.clockText) },
            )

            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { onTransportBandHeight(it.height + bottomInsetPx) }
                    .padding(horizontal = if (tight) CALM_DESKTOP_MARGIN_TIGHT_DP.dp else m.padH)   // DEB-11125 (FR-21 step 4)
                    .padding(bottom = m.padBottom),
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
                            maxWidth = m.identMaxWidth, maxHeight = m.identMaxHeight,
                            nameFontSize = 28.sp, nameLineHeight = 30.sp,
                            alignStart = true, fallbackText = itemTitle,
                        )
                    }
                    val grow = Modifier.graphicsLayer { translationY = logoHeightPx * (RaviloMotion.CALM_PAGE_LOGO_UP - 1f) * pageT }
                    if (episodeLine != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            episodeLine, color = Color.White, fontSize = m.lineText, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = grow,
                        )
                    }
                    if (showSynopsis && synopsis != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            synopsis, color = CalmSynopsisInk, fontSize = m.synopsisText, lineHeight = m.synopsisLine, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(m.identWidthFraction).onSizeChanged { synopsisHeightPx = it.height }.testTag(CALM_SYNOPSIS_TAG)
                                .then(grow).graphicsLayer { alpha = synAlpha },
                        )
                    }
                    // FR-6 — the next episode, fading in last, under the synopsis; it takes no room, so nothing the viewer might reach for has moved.
                    if (pageNext != null) {
                        Box(Modifier.overflowBelow().graphicsLayer { alpha = nextT.value; translationY = logoHeightPx * (RaviloMotion.CALM_PAGE_LOGO_UP - 1f) * pageT + (1f - nextT.value) * with(density) { RaviloMotion.CALM_RISE_DP.dp.toPx() } }) {
                            CalmPageNextRow(pageNext, m.identWidthFraction)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))

                // The bar first, with its times under it.
                Column(Modifier.calmArrival(0)) {
                    Box(Modifier.fillMaxWidth()) {
                        CalmSeekBar(
                            positionMs = positionMs, durationMs = durationMs, bufferedMs = bufferedMs,
                            scrubbing = scrubbing, scrubPos = scrubPos, focused = shown == PlFocus.SEEK_BAR,
                            onSeekStart = onSeekStart, onSeekDrag = onSeekDrag, onSeekEnd = onSeekEnd,
                        )
                        if (scrubbing && !swipeTile && scrubPreview != null && durationMs > 0) CalmScrubPreview(colors, scrubPreview(scrubPos), scrubPos, durationMs, glideSpeedX)
                    }
                    // DEB-10879 (FR-14) — the paused hint stands in the middle of the times line: both ends of the TV's row now hold buttons.
                    CalmTimes(
                        position = position, durationMs = durationMs, fontSize = m.timesText,
                        middle = if (surface == CalmSurface.TV && (paused || synAlpha > 0f)) ({ CalmHideHint(Modifier.graphicsLayer { alpha = synAlpha }) }) else null,
                    )
                }
                Spacer(Modifier.height(CALM_ROW_GAP))

                // The row, 40 ms after the bar.
                Box(Modifier.fillMaxWidth().height(m.play).calmArrival(RaviloMotion.CALM_ROW_DELAY_MS)) {
                    // DEB-11124 (FR-21) — the row is measured at its own width; what it decides is the one list it draws and the key walk reads.
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val fit = calmTvFitFor(surface, items, m, maxWidth)
                        // The row as it would be at the 40 dp margin, whichever margin is drawn now, so the decision never depends on its own answer.
                        val rowAtMargin = maxWidth - ((if (tight) CALM_DESKTOP_MARGIN_DP - CALM_DESKTOP_MARGIN_TIGHT_DP else 0f) * 2).dp
                        val desk = calmDesktopFitFor(surface, items, m, rowAtMargin)
                        SideEffect { onDropsIcons(fit.dropsIcons); onSideways(desk.sideways); onTight(desk.tight); if (tight != desk.tight) tight = desk.tight }
                        CalmRowContent(
                            m, surface, if (desk.tight) CalmSidewaysTightItems else if (desk.sideways) CalmSidewaysItems else if (fit.dropsIcons) calmWithoutIcons(items) else items, previousCode, shown, isPlaying, stallActive,
                            volume, muted, onVolume, onMute, onMore, onControlClick, onControlHover, fit.speakersRoom, fit.tracksWordless || desk.tracksWordless,
                            wordless = desk.wordless, volumeFolded = desk.volumeFolded,
                        )
                    }
                }
            }
        }
    }
    }   // CompositionLocalProvider
}

/** FR-6, FR-9, FR-10 — what differs by [CalmSurface]: the edges, the sizes and the type. The TV's are the design's 1920 stage at half; the phone's and the desktop's are theirs. */
internal class CalmMetrics(
    val padH: Dp, val padTop: Dp, val padBottom: Dp, val play: Dp, val target: Dp, val stripHeight: Dp,
    val identMaxWidth: Dp, val identMaxHeight: Dp, val identWidthFraction: Float, val pageTop: Dp,
    val clockText: TextUnit, val lineText: TextUnit, val synopsisText: TextUnit, val synopsisLine: TextUnit, val timesText: TextUnit,
    val pillHeight: Dp, val pillText: TextUnit, val glyph: Dp,
)

internal fun calmMetrics(surface: CalmSurface): CalmMetrics = when (surface) {
    CalmSurface.TV -> CalmMetrics(
        padH = RaviloDimens.screenPadH, padTop = RaviloDimens.tvSafeV, padBottom = RaviloDimens.tvSafeV, play = 44.dp, target = 44.dp, stripHeight = 0.dp,
        identMaxWidth = 240.dp, identMaxHeight = 34.dp, identWidthFraction = 0.46f, pageTop = 56.dp,
        clockText = 14.sp, lineText = 13.sp, synopsisText = 12.sp, synopsisLine = 17.sp, timesText = 12.sp, pillHeight = 32.dp, pillText = 12.sp, glyph = 15.dp,
    )
    // FR-9 — targets 48 × 48 dp and text 13 sp at the least (the house floors); the shade of the strip is deep enough for the clock over white video.
    CalmSurface.PHONE -> CalmMetrics(
        padH = 44.dp, padTop = 10.dp, padBottom = 8.dp, play = 56.dp, target = 48.dp, stripHeight = 48.dp,
        identMaxWidth = 220.dp, identMaxHeight = 30.dp, identWidthFraction = 0.55f, pageTop = 64.dp,
        clockText = 14.sp, lineText = 15.sp, synopsisText = 13.sp, synopsisLine = 19.sp, timesText = 13.sp, pillHeight = 48.dp, pillText = 14.sp, glyph = 18.dp,
    )
    CalmSurface.DESKTOP -> CalmMetrics(
        padH = 40.dp, padTop = 16.dp, padBottom = 26.dp, play = 60.dp, target = 44.dp, stripHeight = 48.dp,
        identMaxWidth = 280.dp, identMaxHeight = 40.dp, identWidthFraction = 0.45f, pageTop = 96.dp,
        clockText = 17.sp, lineText = 15.sp, synopsisText = 15.sp, synopsisLine = 22.sp, timesText = 13.sp, pillHeight = 44.dp, pillText = 14.sp, glyph = 17.dp,
    )
}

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
/** FR-4 — on a touch screen and under a mouse there is no focus to show: the control a pointer is over is a lifted grey fill. */
internal val CalmLifted = Color.White.copy(alpha = 0.22f)
/**
 * DEB-11994 (FR-10, FR-24) — whether the focused control got its focus from the mouse. A pointer surface (the desktop, Ravilo Web) draws a mouse's control as [CalmLifted]
 * and a key's (Tab, the arrows) as the theme's colour face, as the TV does. Default true: a chrome that does not say keeps the lift.
 */
internal val LocalCalmFocusByPointer = compositionLocalOf { true }

internal const val CALM_CLOCK_TAG = "player-clock"
internal const val PLAYER_PREVIOUS_TAG = "player-previous"
/** DEB-11124 — every other pill on the row, so a test finds it in any language. */
internal fun calmPillTag(which: PlFocus) = "player-calm-pill-${which.name}"
internal const val PLAYER_SKIP_BACK_TAG = "player-skip-back"
internal const val PLAYER_SKIP_FWD_TAG = "player-skip-fwd"
internal const val CALM_MORE_TAG = "player-calm-more"
internal const val CALM_VOLUME_TAG = "player-calm-volume"
internal const val CALM_MUTE_TAG = "player-calm-mute"
internal const val CALM_VOLUME_SLIDER_TAG = "player-calm-volume-slider"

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

/** The new player's top shade: 60 % black at the top edge, clear [CALM_TOP_SHADE_DP] below it. Drawn alone over white by ShadePixelsTest (DEB-11932, FR-3). */
internal fun calmTopShade(): Brush = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent))

internal const val CALM_TOP_SHADE_DP = 110

/** FR-6 — the page's wash: dark behind the words at the top left and the clock at the top right, clear over the middle of the picture. */
internal fun DrawScope.drawCalmWash() {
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
private fun CalmPageNextRow(next: CalmPageNext, widthFraction: Float) {
    Row(
        Modifier.padding(top = 12.dp).fillMaxWidth(widthFraction).testTag(CALM_PAGE_NEXT_TAG)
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
private fun CalmClock(modifier: Modifier, glyphAlpha: Float = 1f, fontSize: TextUnit = 14.sp) {
    val text = clockText(rememberNowMs(), TimeZone.currentSystemDefault())
    val desc = str("player.clock", mapOf("clock" to text))
    Row(
        modifier.testTag(CALM_CLOCK_TAG).semantics(mergeDescendants = true) { contentDescription = desc },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(14.dp).graphicsLayer { alpha = glyphAlpha }) { drawClockGlyph(Color.White.copy(alpha = 0.8f)) }
        Spacer(Modifier.width(6.dp))
        Text(text, color = Color.White, fontSize = fontSize, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
    }
}

/** FR-2 — the position under the bar's left end; `−left · Ends at HH:MM` under its right end. DEB-10879 (FR-14) — [middle], the TV's paused hint, stands on the screen's middle between them. */
@Composable
private fun CalmTimes(position: Long, durationMs: Long, fontSize: TextUnit, middle: (@Composable () -> Unit)? = null) {
    val left = (durationMs - position).coerceAtLeast(0L)
    Box(Modifier.fillMaxWidth().heightIn(min = CALM_TIMES_HEIGHT)) {
        if (middle != null) Box(Modifier.align(Alignment.Center)) { middle() }
        Row(Modifier.fillMaxWidth().heightIn(min = CALM_TIMES_HEIGHT), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(position.coerceAtLeast(0L).calmTimestamp(), color = Color.White, fontSize = fontSize, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
            if (durationMs > 0) {
                val ends = endsAtText(rememberNowMs(), left, TimeZone.currentSystemDefault())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(timeLeftText(left), color = Color.White.copy(alpha = 0.7f), fontSize = fontSize, fontFamily = FontFamily.Monospace)
                    Text("  ·  ", color = Color.White.copy(alpha = 0.7f), fontSize = fontSize)
                    Text(str("player.ends_at", mapOf("time" to ends)), color = Color.White, fontSize = fontSize, fontWeight = FontWeight.SemiBold)
                }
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

/** FR-4, FR-24 — the bar's focus is its own: it thickens and the knob grows, with no halo, and the played part and the knob take the theme's `focusRing` over a dark groove. FR-3 — the pointer drags and taps as the shipped bar does. */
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
    // DEB-11753 (FR-24) — in focus the played part and the knob are the theme's `focusRing` and the unplayed track a dark groove; 0..1, read in the draw.
    val focusT by animateFloatAsState(if (focused) 1f else 0f, calmSpec(reduced, RaviloMotion.CALM_BAR_FOCUS_MS), label = "calmBarFocus")
    val ring = colors.focusRing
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
        val groove = focusT
        drawRoundRect(lerp(Color.White.copy(alpha = 0.24f), CalmGroove, groove), Offset(0f, top), Size(size.width, h), corner)
        if (buffered > 0f) drawRoundRect(lerp(Color.White.copy(alpha = 0.30f), CalmGrooveBuffered, groove), Offset(0f, top), Size(size.width * buffered, h), corner)
        if (played > 0f) {
            val rest = Brush.linearGradient(listOf(accent, accentS), start = Offset.Zero, end = Offset(size.width, 0f))
            val at = Offset(0f, top)
            val sz = Size(size.width * played, h)
            drawRoundRect(rest, at, sz, corner, alpha = 1f - focusT)
            if (focusT > 0f) drawRoundRect(ring, at, sz, corner, alpha = focusT)
        }
        // While a scrub runs the knob is where the film will land; a faint mark stays at the real position (R365 FR-R365-8).
        if (scrubbing) drawRect(Color.White.copy(alpha = 0.55f), Offset(size.width * played - 1.dp.toPx(), center.y - 7.dp.toPx()), Size(2.dp.toPx(), 14.dp.toPx()))
        drawCircle(lerp(Color.White, ring, focusT), knobR.toPx(), Offset(size.width * head, center.y))
    }
}

/** FR-8 — the scrub picture fades in over [RaviloMotion.CALM_PREVIEW_FADE_MS]; a cut under reduced motion. */
@Composable
private fun CalmScrubPreview(colors: RaviloColors, frame: ScrubPreviewFrame<ImageBitmap>, scrubPos: Long, durationMs: Long, glideSpeedX: Int = 0) {
    val reduced = LocalReducedMotion.current
    val a = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reduced) { if (reduced) a.snapTo(1f) else a.animateTo(1f, tween(RaviloMotion.CALM_PREVIEW_FADE_MS, easing = RaviloMotion.EASE)) }
    Box(Modifier.graphicsLayer { alpha = a.value }) {
        ScrubPreviewTileOverlay(
            colors, frame, (scrubPos.toFloat() / durationMs).coerceIn(0f, 1f), scrubPos.calmTimestamp(),
            tileSize = DpSize(160.dp, 90.dp), radius = 8.dp, gap = 6.dp,
            chevrons = SeekGlideTuning().chevrons(glideSpeedX, durationMs), markDir = if (glideSpeedX < 0) -1 else 1,   // DEB-11794 (FR-6) — ▶▶ / ▶▶▶ / ▶▶▶▶ beside the time while a glide runs
        )
    }
}

// ─── The top strip (phone, desktop) ───────────────────────────────────────────

/** FR-9, FR-10, DEB-11096 (FR-20; FR-R337-9) — Back on the left (on the Mac after the window buttons, as today), the clock and then *Play on a TV* on the right, where on Linux the clock stands left of the window's close button. [clock] is the one the page grows. */
@Composable
private fun BoxScope.CalmTopStrip(
    m: CalmMetrics, shown: PlFocus?, castSlot: (@Composable () -> Unit)?, onClick: (PlFocus) -> Unit, onHover: (PlFocus) -> Unit, clock: @Composable () -> Unit,
) {
    Row(
        Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = m.padH).padding(start = MAC_LIGHTS_PAD, end = calmStripEndClearance(dev.jellystructure.ravilo.ui.seams.windowControlsWidth(false))).padding(top = m.padTop).height(m.stripHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val reduced = LocalReducedMotion.current
        val desc = str("player.back")
        CalmFace(
            shown == PlFocus.BACK, Color.Transparent, 1f, CircleShape, Modifier.size(m.target).calmArrival(0).testTag(PLAYER_BACK_TAG).semantics { contentDescription = desc },
            { onClick(PlFocus.BACK) }, { onHover(PlFocus.BACK) }, pointer = true,
        ) { ink -> Canvas(Modifier.size(20.dp)) { drawBackGlyph(ink) } }
        Spacer(Modifier.weight(1f))
        clock()
        if (castSlot != null) { Spacer(Modifier.width(12.dp)); Box(Modifier.calmArrival(0)) { castSlot() } }
    }
}

// ─── The row ──────────────────────────────────────────────────────────────────

/**
 * FR-4, FR-24 — the one focus treatment on the TV: the face fills with the theme's `focusRing`, the label turns [CalmFaceInk] in one step at the 75 ms midpoint and the
 * control grows ([grow]); the face that loses it fades back to rest. No glow, no lift, no ring. With a [pointer] (the phone's touch, the desktop's mouse)
 * there is no focus to show (R298): the hovered control is a lifted grey fill and its label keeps its ink.
 */
@Composable
private fun CalmFace(
    focused: Boolean, rest: Color, grow: Float, shape: Shape, modifier: Modifier,
    onClick: () -> Unit, onHover: () -> Unit, pointer: Boolean = false, brush: Brush? = null, content: @Composable (ink: Color) -> Unit,
) {
    val reduced = LocalReducedMotion.current
    // DEB-11994 — a pointer surface's mouse draws the lift; its keys (Tab, the arrows) draw the same face the TV does.
    val lift = pointer && LocalCalmFocusByPointer.current
    val onFace = focused && !lift
    val face = rememberFocusFace(onFace, shape, rest, RaviloTheme.colors.focusRing, grow)
    // The pointer's lift is drawn over the brush, as it always was: the play button's gradient sits between the rest fill and the lift.
    val lifted by animateColorAsState(if (focused && lift) CalmLifted else Color.Transparent, calmSpec(reduced, RaviloMotion.CALM_FOCUS_MS), label = "calmLift")
    val ink = rememberCalmInk(onFace)
    Box(
        modifier
            .then(face.modifier)
            .clip(shape)
            // DEB-11994 — the play button's gradient gives way to the face as the face comes in, so the theme's colour is not painted over.
            .then(if (brush != null) Modifier.drawBehind { drawRect(brush, alpha = 1f - face.fraction()) } else Modifier)
            .background(lifted)
            .pointerInput(onClick) { detectTapGestures(onTap = { onClick() }) }
            .hoverToCall(onHover),
        contentAlignment = Alignment.Center,
    ) { content(ink) }
}

/**
 * FR-2, FR-9, FR-10, DEB-10879 (FR-14) — what stands on the row, by surface. The TV's ▶ is centred on the screen, *Previous · Episodes* held against the left
 * gutter and *Audio & Subs · Next · …* against the right; the phone and the desktop centre −10 · ▶ · +30.
 */
@Composable
private fun BoxScope.CalmRowContent(
    m: CalmMetrics, surface: CalmSurface, items: List<CalmRowItem>, previousCode: String?, shown: PlFocus?, isPlaying: Boolean, stallActive: Boolean,
    volume: Float, muted: Boolean, onVolume: (Float) -> Unit, onMute: () -> Unit, onMore: () -> Unit,
    onClick: (PlFocus) -> Unit, onHover: (PlFocus) -> Unit, speakersRoom: String? = null, tracksWordless: Boolean = false,
    wordless: Set<CalmRowItem> = emptySet(), volumeFolded: Boolean = false,
) {
    val pointer = surface != CalmSurface.TV
    if (CalmRowItem.VOLUME in items) CalmVolume(m, volume, muted, onVolume, onMute, Modifier.align(Alignment.CenterStart), folded = volumeFolded)
    Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (pointer) 12.dp else 0.dp)) {
        if (CalmRowItem.SKIP_BACK in items) CalmSkipButton(m, back = true, focused = shown == PlFocus.SKIP_BACK, onClick = { onClick(PlFocus.SKIP_BACK) }, onHover = { onHover(PlFocus.SKIP_BACK) })
        CalmPlayButton(
            isPlaying = isPlaying, buffering = stallActive, focused = shown == PlFocus.PLAY, size = m.play, pointer = pointer,
            onClick = { onClick(PlFocus.PLAY) }, onHover = { onHover(PlFocus.PLAY) }, modifier = Modifier,
        )
        if (CalmRowItem.SKIP_FWD in items) CalmSkipButton(m, back = false, focused = shown == PlFocus.SKIP_FWD, onClick = { onClick(PlFocus.SKIP_FWD) }, onHover = { onHover(PlFocus.SKIP_FWD) })
    }
    val gap = if (surface == CalmSurface.TV) 8.dp else 10.dp
    // The TV's items before ▶ stand at the left gutter; everything else is the right group, as it always was.
    val playAt = items.indexOf(CalmRowItem.PLAY)
    val left = if (surface == CalmSurface.TV && playAt > 0) items.subList(0, playAt) else emptyList()
    val right = if (left.isEmpty()) items else items.subList(playAt + 1, items.size)
    if (left.isNotEmpty()) {
        Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
            for (item in left) item.focus?.let { f -> CalmPill(m, f, shown == f, pointer, iconOnly = false, onClick, onHover, previousCode, speakersRoom) }
        }
    }
    Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
        for (item in right) {
            val f = item.focus
            when {
                item == CalmRowItem.MORE -> CalmMoreButton(m, onMore)
                f == null || item == CalmRowItem.PLAY || item == CalmRowItem.SKIP_BACK || item == CalmRowItem.SKIP_FWD -> Unit
                else -> CalmPill(m, f, shown == f, pointer, iconOnly = surface == CalmSurface.DESKTOP && (f == PlFocus.PIP || f == PlFocus.FULLSCREEN), onClick, onHover, previousCode, speakersRoom, wordless = (f == PlFocus.TRACKS && tracksWordless) || item in wordless)
            }
        }
    }
}

/** DEB-11124 (FR-21) — a text's laid-out width in dp, in the viewer's language and the pill's own type. */
@Composable
private fun rememberCalmTextWidth(m: CalmMetrics): (String) -> Float {
    val measurer = rememberTextMeasurer(16)
    val density = LocalDensity.current
    val style = LocalTextStyle.current.merge(TextStyle(fontSize = m.pillText, fontWeight = FontWeight.SemiBold, fontFamily = SpaceGrotesk))
    return { text -> with(density) { measurer.measure(text, style, maxLines = 1, softWrap = false).size.width.toDp().value } }
}

/** DEB-11124 (FR-21) — *Audio & Subs*, drawn with its word, would bring it within 16 dp of +30 on the phone's sideways row (*Audio & Subs* · ⋯, 10 dp apart). Also the desktop's step 3. */
private fun calmSidewaysTracksWordless(m: CalmMetrics, rowWidth: Dp, tracksText: Float): Boolean {
    val word = 32f + m.glyph.value + 8f + tracksText
    return word + 10f + m.pillHeight.value > rowWidth.value / 2f - calmCentreHalf(m.play.value, m.target.value) - CALM_PLAY_CLEARANCE_DP
}

/** DEB-11124 (FR-21) — the TV's right group measured: each control's padding, glyph and laid-out text in the viewer's language, against the row's own width. The desktop has [calmDesktopFitFor]. */
@Composable
private fun calmTvFitFor(surface: CalmSurface, items: List<CalmRowItem>, m: CalmMetrics, rowWidth: Dp): CalmTvFit {
    if (surface == CalmSurface.DESKTOP) return CalmTvFit(0, false, null)
    val textWidth = rememberCalmTextWidth(m)
    val place = TvSpeakers.filmPlace
    val tracks = str("player.audio_subs")
    val next = str("player.next")
    val speakers = str("tv.speakers")
    val pip = str("player.pip")
    val fullscreen = str(if (PlayerFullscreen.active) "desk.exit_fullscreen" else "desk.fullscreen")
    if (surface == CalmSurface.PHONE) return CalmTvFit(0, false, null, tracksWordless = calmSidewaysTracksWordless(m, rowWidth, textWidth(tracks)))
    fun pillWidth(item: CalmRowItem, room: String?): Float {
        val text = when (item) {
            CalmRowItem.TRACKS -> tracks
            CalmRowItem.NEXT -> next
            CalmRowItem.SPEAKERS -> room ?: place?.let { speakersButtonLabel(speakers, it) } ?: speakers
            CalmRowItem.PIP -> pip
            else -> fullscreen
        }
        // CalmPill's own: 12 dp either side, the glyph, and 5 dp after it where the pill is glyphed.
        return 24f + m.glyph.value + (if (item in GLYPHED_ITEMS) 5f else 0f) + textWidth(text)
    }
    val gap = 8f
    return calmTvFit(calmTvRight(items), place?.name, rowWidth.value / 2f - m.play.value / 2f - CALM_PLAY_CLEARANCE_DP, gap, RaviloMotion.CALM_FOCUS_SCALE, ::pillWidth)
}

/**
 * DEB-11125 (FR-21) — the desktop's row measured: each pill's padding (16 dp a side), glyph, 8 dp and laid-out text in the viewer's language, against the room either side of −10 · ▶ · +30.
 * A pointer's pill does not grow, so there is no focused size to add. The volume is its 44 dp speaker and, unfolded, 4 dp and a 124 dp slider.
 */
@Composable
private fun calmDesktopFitFor(surface: CalmSurface, items: List<CalmRowItem>, m: CalmMetrics, rowWidth: Dp): CalmDesktopFit {
    if (surface != CalmSurface.DESKTOP) return CalmDesktopFit(0, emptySet(), volumeFolded = false, sideways = false)
    val textWidth = rememberCalmTextWidth(m)
    val tracks = str("player.audio_subs")
    val episodes = str("detail.episodes")
    val next = str("player.next")
    fun pillWidth(item: CalmRowItem, wordless: Boolean): Float = when {
        item == CalmRowItem.PIP || item == CalmRowItem.FULLSCREEN -> m.target.value   // the icon-only controls, as drawn today
        wordless -> m.pillHeight.value
        else -> 32f + m.glyph.value + 8f + textWidth(when (item) { CalmRowItem.TRACKS -> tracks; CalmRowItem.EPISODES -> episodes; else -> next })
    }
    val right = items.dropWhile { it != CalmRowItem.TRACKS }
    val budget = rowWidth.value / 2f - calmCentreHalf(m.play.value, m.target.value) - CALM_PLAY_CLEARANCE_DP
    val sidewaysWordless = calmSidewaysTracksWordless(m, rowWidth, textWidth(tracks))
    val sidewaysGroup = (if (sidewaysWordless) m.pillHeight.value else 32f + m.glyph.value + 8f + textWidth(tracks)) + 10f + m.pillHeight.value
    return calmDesktopFit(right, budget, 10f, m.target.value + 4f + 124f, m.target.value, ::pillWidth, sidewaysWordless, sidewaysFits = sidewaysGroup <= budget)
}

private val GLYPHED_ITEMS = setOf(CalmRowItem.PREVIOUS, CalmRowItem.TRACKS, CalmRowItem.EPISODES, CalmRowItem.NEXT, CalmRowItem.SPEAKERS)

/** FR-2 — ▶ / ❚❚, centred; the old glyph fades as the new one grows from 80 % (FR-8: the centre flash is gone). A stall shows the spinner of the shipped button. */
@Composable
private fun CalmPlayButton(isPlaying: Boolean, buffering: Boolean, focused: Boolean, size: Dp, pointer: Boolean, onClick: () -> Unit, onHover: () -> Unit, modifier: Modifier) {
    val reduced = LocalReducedMotion.current
    val pause by animateFloatAsState(if (isPlaying) 1f else 0f, calmSpec(reduced, RaviloMotion.CALM_PLAY_SWAP_MS), label = "calmPause")
    val desc = str(if (isPlaying) "player.pause" else "action.play")
    val accent = RaviloTheme.colors.accent
    val accentS = RaviloTheme.colors.accentSecondary
    // FR-9, FR-10 — on the phone and the desktop the play button is the accent's gradient (phone-01, desktop-01), drawn inside CalmFace's circle clip so it is round; the TV's is a quiet disc that takes the white face.
    val rest = if (pointer) Color.Transparent else CalmRestPlay
    CalmFace(
        focused, rest, RaviloMotion.CALM_FOCUS_SCALE, CircleShape,
        modifier.size(size).testTag(PLAYER_PLAY_TAG).semantics { contentDescription = desc },
        onClick, onHover, pointer = pointer, brush = if (pointer) Brush.linearGradient(listOf(accent, accentS)) else null,
    ) { ink ->
        val glyphInk = ink   // White at rest and under the mouse; the face's dark ink once a key has the face (DEB-11994)
        if (buffering) {
            val rotation by androidx.compose.animation.core.rememberInfiniteTransition(label = "calmBuf")
                .animateFloat(0f, 360f, androidx.compose.animation.core.infiniteRepeatable(tween(900, easing = androidx.compose.animation.core.LinearEasing)), label = "calmBufRot")
            Canvas(Modifier.size(size * 0.45f)) { drawArc(glyphInk, rotation, 270f, false, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round)) }
        } else {
            Canvas(Modifier.size(size * 0.44f).graphicsLayer { alpha = pause; val k = RaviloMotion.CALM_GLYPH_FROM_SCALE + (1f - RaviloMotion.CALM_GLYPH_FROM_SCALE) * pause; scaleX = k; scaleY = k }) { drawPauseGlyph(glyphInk) }
            Canvas(Modifier.size(size * 0.44f).graphicsLayer { alpha = 1f - pause; val k = RaviloMotion.CALM_GLYPH_FROM_SCALE + (1f - RaviloMotion.CALM_GLYPH_FROM_SCALE) * (1f - pause); scaleX = k; scaleY = k }) { drawPlayGlyph(glyphInk) }
        }
    }
}

/** FR-9, FR-10 — −10 and +30: the arrow with its amount under it (R244), a target of [CalmMetrics.target] and no more. */
@Composable
private fun CalmSkipButton(m: CalmMetrics, back: Boolean, focused: Boolean, onClick: () -> Unit, onHover: () -> Unit) {
    val desc = str(if (back) "player.skip_back_10" else "player.skip_forward_30")
    CalmFace(
        focused, Color.Transparent, RaviloMotion.CALM_FOCUS_SCALE, RoundedCornerShape(12.dp), Modifier.size(m.target + 6.dp).testTag(if (back) PLAYER_SKIP_BACK_TAG else PLAYER_SKIP_FWD_TAG).semantics { contentDescription = desc },
        onClick, onHover, pointer = true,
    ) { ink ->
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            SkipGlyph(back, ink, size = 20.dp)
            Text(if (back) "−10" else "+30", color = ink, fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** FR-2 — a control with a word and its glyph ([wordless]: the glyph alone in a square target, the phone's *Audio & Subs* when the word would reach +30, DEB-11124): Audio & Subs, Episodes, Next, Speakers; picture in picture and full screen, where the host has them. */
@Composable
private fun CalmPill(m: CalmMetrics, which: PlFocus, focused: Boolean, pointer: Boolean, iconOnly: Boolean, onClick: (PlFocus) -> Unit, onHover: (PlFocus) -> Unit, previousCode: String? = null, speakersRoom: String? = null, wordless: Boolean = false) {
    val label = when (which) {
        PlFocus.PREVIOUS_EP -> str("player.previous")
        PlFocus.TRACKS -> str("player.audio_subs")
        PlFocus.EPISODES -> str("detail.episodes")
        PlFocus.NEXT_EP -> str("player.next")
        PlFocus.SPEAKERS -> TvSpeakers.filmPlace?.let { speakersButtonLabel(str("tv.speakers"), it) } ?: str("tv.speakers")
        PlFocus.PIP -> str("player.pip")
        else -> str(if (PlayerFullscreen.active) "desk.exit_fullscreen" else "desk.fullscreen")
    }
    CalmFace(
        focused, if (iconOnly) Color.Transparent else CalmRestPill, RaviloMotion.CALM_FOCUS_SCALE, RoundedCornerShape(if (iconOnly) 10.dp else 8.dp),
        (if (iconOnly) Modifier.size(m.target) else if (wordless) Modifier.size(m.pillHeight) else Modifier.height(m.pillHeight))
            .then(if (which == PlFocus.EPISODES) Modifier.testTag(PLAYER_EPISODES_TAG) else if (which == PlFocus.PREVIOUS_EP) Modifier.testTag(PLAYER_PREVIOUS_TAG) else Modifier.testTag(calmPillTag(which)))
            .semantics { contentDescription = if (which == PlFocus.PREVIOUS_EP && previousCode != null) "$label · $previousCode" else label },
        { onClick(which) }, { onHover(which) }, pointer = pointer,
    ) { ink ->
        Row(Modifier.padding(horizontal = if (iconOnly || wordless) 0.dp else if (pointer) 16.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(if (iconOnly || wordless) 20.dp else m.glyph)) {
                when (which) {
                    PlFocus.PREVIOUS_EP -> drawPreviousGlyph(ink)
                    PlFocus.TRACKS -> drawCaptionsGlyph(ink)
                    PlFocus.EPISODES -> drawEpisodesGlyph(ink)
                    PlFocus.NEXT_EP -> drawNextGlyph(ink)
                    PlFocus.SPEAKERS -> drawSpeakerGlyph(ink)
                    PlFocus.PIP -> drawPipGlyph(ink)
                    PlFocus.FULLSCREEN -> drawFullscreenGlyph(ink)
                    else -> Unit
                }
            }
            if (!iconOnly && !wordless) {
                if (which in GLYPHED) Spacer(Modifier.width(if (pointer) 8.dp else 5.dp))
                // DEB-11124 (FR-21 steps 2–3) — Speakers may draw the room alone; its spoken name above stays *Speakers · {room}*.
                Text(if (which == PlFocus.SPEAKERS && speakersRoom != null) speakersRoom else label, color = ink, fontSize = m.pillText, fontWeight = FontWeight.SemiBold, fontFamily = SpaceGrotesk, maxLines = 1)
            }
        }
    }
}

private val GLYPHED = setOf(PlFocus.PREVIOUS_EP, PlFocus.TRACKS, PlFocus.EPISODES, PlFocus.NEXT_EP, PlFocus.SPEAKERS)

/** FR-9 — ⋯, a round 48 dp button after *Audio & Subs*: it holds what is not worth a place on the row (Episodes, Next, Lock, Picture in picture). */
@Composable
private fun CalmMoreButton(m: CalmMetrics, onClick: () -> Unit) {
    val desc = str("player.more")
    CalmFace(
        false, CalmRestPill, 1f, CircleShape, Modifier.size(m.pillHeight).testTag(CALM_MORE_TAG).semantics { contentDescription = desc },
        onClick, {}, pointer = true,
    ) { ink -> Canvas(Modifier.size(20.dp)) { drawMoreGlyph(ink) } }
}

/** FR-10 — the desktop's volume: the speaker (a click mutes), then a 124 × 22 slider that a click or a drag sets ([folded]: the speaker alone, FR-21 step 2). */
@Composable
private fun CalmVolume(m: CalmMetrics, volume: Float, muted: Boolean, onVolume: (Float) -> Unit, onMute: () -> Unit, modifier: Modifier, folded: Boolean = false) {
    val level = if (muted) 0f else volume.coerceIn(0f, 1f)
    val desc = str("cast.volume")
    Row(modifier.testTag(CALM_VOLUME_TAG), verticalAlignment = Alignment.CenterVertically) {
        CalmFace(
            false, Color.Transparent, 1f, CircleShape, Modifier.size(m.target).testTag(CALM_MUTE_TAG).semantics { contentDescription = desc }, onMute, {}, pointer = true,
        ) { ink -> Canvas(Modifier.size(18.dp)) { drawSpeakerGlyph(ink); if (muted) drawLine(ink, Offset(size.width * 0.1f, size.height * 0.9f), Offset(size.width * 0.9f, size.height * 0.1f), 1.6.dp.toPx(), StrokeCap.Round) } }
        // DEB-11125 (FR-21 step 2) — folded, the speaker button stands alone: a click still mutes, and no slider is drawn.
        if (folded) return@Row
        Spacer(Modifier.width(4.dp))
        fun at(x: Float, w: Int): Float = if (w <= 0) 0f else (x / w).coerceIn(0f, 1f)
        Canvas(
            Modifier.size(width = 124.dp, height = 22.dp).testTag(CALM_VOLUME_SLIDER_TAG)
                .semantics { contentDescription = desc }
                .pointerInput(Unit) { detectTapGestures(onTap = { o -> onVolume(at(o.x, size.width)) }) }
                .pointerInput(Unit) { detectDragGestures(onDragStart = { o -> onVolume(at(o.x, size.width)) }, onDrag = { change, _ -> change.consume(); onVolume(at(change.position.x, size.width)) }) },
        ) {
            val h = 4.dp.toPx()
            val top = center.y - h / 2
            drawRoundRect(Color.White.copy(alpha = 0.24f), Offset(0f, top), Size(size.width, h), CornerRadius(h / 2))
            if (level > 0f) drawRoundRect(Color.White, Offset(0f, top), Size(size.width * level, h), CornerRadius(h / 2))
            drawCircle(Color.White, 5.dp.toPx(), Offset(size.width * level, center.y))
        }
    }
}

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

internal fun DrawScope.drawCaptionsGlyph(c: Color) {
    val w = 1.3.dp.toPx()
    drawRoundRect(c, Offset(w / 2, size.height * 0.2f), Size(size.width - w, size.height * 0.6f), CornerRadius(2.5.dp.toPx()), style = Stroke(w))
    val r = size.height * 0.11f
    for (cx in listOf(size.width * 0.34f, size.width * 0.66f)) drawArc(c, 40f, 280f, false, Offset(cx - r, center.y - r), Size(2 * r, 2 * r), style = Stroke(w))
}

internal fun DrawScope.drawEpisodesGlyph(c: Color) {
    val w = 1.3.dp.toPx()
    val k = size.width * 0.66f
    drawRoundRect(c, Offset(size.width - k - w / 2, w / 2), Size(k, k), CornerRadius(2.dp.toPx()), style = Stroke(w))
    drawRoundRect(c, Offset(w / 2, size.height - k - w / 2), Size(k, k), CornerRadius(2.dp.toPx()), style = Stroke(w))
}

internal fun DrawScope.drawNextGlyph(c: Color) {
    drawPath(Path().apply { moveTo(size.width * 0.1f, size.height * 0.18f); lineTo(size.width * 0.72f, size.height / 2); lineTo(size.width * 0.1f, size.height * 0.82f); close() }, c)
    drawRect(c, Offset(size.width * 0.8f, size.height * 0.18f), Size(size.width * 0.12f, size.height * 0.64f))
}

/** DEB-10879 (FR-15) — ⏮, [drawNextGlyph] mirrored: a bar and a triangle pointing left, in the row's style. */
internal fun DrawScope.drawPreviousGlyph(c: Color) {
    drawPath(Path().apply { moveTo(size.width * 0.9f, size.height * 0.18f); lineTo(size.width * 0.28f, size.height / 2); lineTo(size.width * 0.9f, size.height * 0.82f); close() }, c)
    drawRect(c, Offset(size.width * 0.08f, size.height * 0.18f), Size(size.width * 0.12f, size.height * 0.64f))
}

private fun DrawScope.drawSpeakerGlyph(c: Color) {
    val w = 1.3.dp.toPx()
    drawPath(Path().apply {
        moveTo(size.width * 0.08f, size.height * 0.38f); lineTo(size.width * 0.32f, size.height * 0.38f); lineTo(size.width * 0.58f, size.height * 0.16f)
        lineTo(size.width * 0.58f, size.height * 0.84f); lineTo(size.width * 0.32f, size.height * 0.62f); lineTo(size.width * 0.08f, size.height * 0.62f); close()
    }, c)
    drawArc(c, -50f, 100f, false, Offset(size.width * 0.5f, size.height * 0.28f), Size(size.width * 0.44f, size.height * 0.44f), style = Stroke(w, cap = StrokeCap.Round))
}

private fun DrawScope.drawBackGlyph(c: Color) {
    val w = 2.dp.toPx()
    drawPath(Path().apply { moveTo(size.width * 0.66f, size.height * 0.1f); lineTo(size.width * 0.28f, size.height / 2); lineTo(size.width * 0.66f, size.height * 0.9f) }, c, style = Stroke(w, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
}

private fun DrawScope.drawMoreGlyph(c: Color) {
    val r = 1.9.dp.toPx()
    for (f in listOf(0.14f, 0.5f, 0.86f)) drawCircle(c, r, Offset(size.width * f, size.height / 2))
}

internal fun DrawScope.drawPipGlyph(c: Color) {
    val w = 1.5.dp.toPx()
    drawRoundRect(c, Offset(w / 2, size.height * 0.16f), Size(size.width - w, size.height * 0.68f), CornerRadius(3.dp.toPx()), style = Stroke(w))
    drawRoundRect(c, Offset(size.width * 0.5f, size.height * 0.46f), Size(size.width * 0.34f, size.height * 0.26f), CornerRadius(1.5.dp.toPx()))
}

/** FR-10 — four corner brackets, outward to enter full screen; DEB-11096 (FR-20) [inward] to leave it, as the shipped handset button draws it. */
internal fun DrawScope.drawFullscreenGlyph(c: Color, inward: Boolean = false) {
    val w = 1.8.dp.toPx()
    val k = size.width * 0.34f
    val e = w / 2
    val round = androidx.compose.ui.graphics.StrokeJoin.Round
    if (inward) {
        val a = size.width * 0.08f; val b = size.width * 0.38f; val d = size.width * 0.92f; val m = size.width * 0.62f
        fun corner(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float) =
            drawPath(Path().apply { moveTo(x0, y0); lineTo(x1, y1); lineTo(x2, y2) }, c, style = Stroke(w, cap = StrokeCap.Round, join = round))
        corner(b, a, b, b, a, b); corner(m, a, m, b, d, b); corner(b, d, b, m, a, m); corner(m, d, m, m, d, m)
        return
    }
    for ((x, y, dx, dy) in listOf(listOf(e, e, 1f, 1f), listOf(size.width - e, e, -1f, 1f), listOf(e, size.height - e, 1f, -1f), listOf(size.width - e, size.height - e, -1f, -1f))) {
        drawPath(Path().apply { moveTo(x, y + dy * k); lineTo(x, y); lineTo(x + dx * k, y) }, c, style = Stroke(w, cap = StrokeCap.Round, join = round))
    }
}

// ─── The desktop's volume (FR-10) ─────────────────────────────────────────────

/**
 * DEB-10072 (FR-10) — what the desktop's slider shows and moves: the film player's own level, the one a dashboard's volume command moves too
 * ([RemoteControl.videoVolume]), so the two never disagree. A change is the viewer's and un-mutes.
 */
internal class CalmVolumeState {
    var level by mutableFloatStateOf(RemoteControl.videoVolume.level)
        private set
    var muted by mutableStateOf(RemoteControl.videoVolume.muted)
        private set

    fun read() { level = RemoteControl.videoVolume.level; muted = RemoteControl.videoVolume.muted }
    fun set(l: Float) { RemoteControl.videoLevelSet(l.coerceIn(0f, 1f)); read() }
    fun toggleMute() { RemoteControl.videoMuteSet(!muted); read() }
}

@Composable
internal fun rememberCalmVolume(): CalmVolumeState {
    val state = remember { CalmVolumeState() }
    LaunchedEffect(Unit) { RemoteControl.volumeChanged.collect { if (it == RemoteTarget.VIDEO) state.read() } }
    return state
}

/** DEB-12097 (FR-6) — the sideways phone's swipe tile stands this far from the top of the screen (24–152 dp). */
internal val SWIPE_TILE_TOP = 24.dp
