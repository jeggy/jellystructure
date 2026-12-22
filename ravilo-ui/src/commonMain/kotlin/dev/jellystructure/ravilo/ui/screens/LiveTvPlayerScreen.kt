package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.input.pointer.pointerInput
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.seams.PlayerImmersiveEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.jellystructure.ravilo.ui.LocalServerBaseUrl
import dev.jellystructure.ravilo.ui.focus.MediaKey
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.components.RadioMarkInline
import dev.jellystructure.ravilo.ui.isTvPlatform
import dev.jellystructure.ravilo.ui.seams.systemPrefersReducedMotion
import androidx.compose.ui.input.key.onPreviewKeyEvent
import dev.jellystructure.ravilo.ui.focus.playerBackGesture
import dev.jellystructure.ravilo.ui.components.LoadErrorState
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.LiveFallbackAction
import dev.jellystructure.ravilo.ui.seams.LiveFallbackPolicy
import dev.jellystructure.ravilo.ui.seams.LiveLoad
import dev.jellystructure.ravilo.ui.seams.PlayerVideoSurface
import dev.jellystructure.ravilo.ui.seams.RaviloPlayer
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.shared.tv.LiveTvChannel
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

private val DIGIT_KEYS = mapOf(
    Key.Zero to '0', Key.One to '1', Key.Two to '2', Key.Three to '3', Key.Four to '4',
    Key.Five to '5', Key.Six to '6', Key.Seven to '7', Key.Eight to '8', Key.Nine to '9',
    Key.NumPad0 to '0', Key.NumPad1 to '1', Key.NumPad2 to '2', Key.NumPad3 to '3', Key.NumPad4 to '4',
    Key.NumPad5 to '5', Key.NumPad6 to '6', Key.NumPad7 to '7', Key.NumPad8 to '8', Key.NumPad9 to '9',
)
private const val CHROME_HIDE_MS = 5_000L
private const val NUMBER_ENTRY_COMMIT_MS = 2_500L
private const val ZAP_BANNER_MS = 3_000L
private const val LIVE_WATCH_MS = 500L
/** DEB-2658 (DEB-2628 FR-8) — the longest a station on screen goes without re-reading the lineup for its programme. */

/**
 * Phase R177 §D — full-screen live playback: a LIVE indicator + auto-hiding channel bar (logo ·
 * number · name · category · current program · times · live progress), zap (←/→) with a channel
 * banner, 0–9 number-entry tuning, and ↑ for a Now/Next mini-guide overlay. Reuses the shared
 * [RaviloPlayer]/[PlayerVideoSurface] byte-streaming engine — only the control plane
 * ([LiveTvPlayerStore]) is new (see its doc comment for why this isn't a branch of [PlayerScreen]).
 */
@Composable
fun LiveTvPlayerScreen(
    channelId: String,
    store: LiveTvPlayerStore,
    onBack: () -> Unit,
) {
    val colors = RaviloTheme.colors
    val state by store.state.collectAsState()
    val channelNow by store.channelNow.collectAsState()
    val lineup by store.lineup.collectAsState()
    val player = remember { RaviloPlayer() }
    // R194 — same relative-URL resolution PlayerScreen uses for the OS media session's artwork.
    val serverBaseUrl = LocalServerBaseUrl.current
    fun resolveImageUrl(url: String?): String? =
        url?.let { if (it.startsWith("/") && serverBaseUrl.isNotBlank()) "$serverBaseUrl$it" else it }
    val scope = rememberCoroutineScope()
    val rootFR = remember { FocusRequester() }

    var chromeVisible by remember { mutableStateOf(true) }
    var chromeRevision by remember { mutableStateOf(0) }
    // R244 (FR-R244-15) — the Live TV player had no phone handling of any kind; it gets the handset
    // chrome with no seek bar, the channel name + Now/Next in place of the title, Guide and Lock on the
    // rail, and a vertical swipe on the right EDGE to change channel (the volume swipe is not offered
    // here — open question 4, so the edge is channel and nothing else).
    val handset = LocalHandset.current && !dev.jellystructure.ravilo.ui.isDesktopPlatform   // R337 dev review 9
    var locked by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    if (handset) PlayerImmersiveEffect(followSensor = true)
    var zapBanner by remember { mutableStateOf<LiveTvChannel?>(null) }
    var numberEntry by remember { mutableStateOf("") }
    var guideOpen by remember { mutableStateOf(false) }

    // DEB-2658 (DEB-2628 FR-8) — a station opens the audio layout, a channel the picture; the kind of the channel being tuned
    // decides, known before its ticket arrives, so a zap between the two never flashes the wrong surface.
    val tuning = (state as? LiveTvPlayerState.Ready)?.channel ?: store.tuningChannel
    val radio = livePlayerLayout(tuning) == LivePlayerLayout.RADIO
    // ⏯ stops a station and ⏯ again re-tunes it at the live edge: there is no timeshift (FR-8). A stopped station shows no LIVE.
    var radioStopped by remember { mutableStateOf(false) }
    // FR-8 — on a TV the audio layout dims to 40 % after 5 minutes with no key press, and any key brings it back.
    val idleClock = remember { TimeSource.Monotonic.markNow() }
    val idle = remember { RadioIdleDim(0L) }
    var idleRevision by remember { mutableStateOf(0) }
    var dimmed by remember { mutableStateOf(false) }
    val reducedMotion = remember { systemPrefersReducedMotion() }
    val serverBase = LocalServerBaseUrl.current

    fun wake() { chromeVisible = true; chromeRevision++ }

    // DEB-2627 (FR-5) — the heartbeat reports the rung the player is on (nulls where the player cannot tell).
    LaunchedEffect(store, player) {
        store.rungProvider = { player.qoeSnapshot().let { it.variantBandwidthBps to it.variantHeight } }
    }
    LaunchedEffect(channelId) { store.tune(channelId) }
    // R292 (FR-R292-9) — Live TV follows the same rule: the engine is released off screen (pressing HOME
    // stops the audio), and coming back re-tunes the channel it was on — the channel is its resume record.
    dev.jellystructure.ravilo.ui.seams.PlayerLifecycleEffect(
        player,
        wasPlaying = { !paused },
        onBackground = { store.stop() },
        onForeground = { paused = false; store.tune(store.tuningChannelId ?: channelId) },
    )

    LaunchedEffect(state) {
        val s = state
        if (s is LiveTvPlayerState.Ready) {
            // R192 — feed the channel/current-program into the OS media session (TV-only; see RaviloPlayer.load doc).
            player.beginQoeItem("live:" + s.channel.channelId)   // R381 (FR-R381-1) — one channel's counts, not the session's
            // DEB-2627 (FR-3) — a channel is loaded as a live ticket: HLS whatever its URL ends in, and from no film ladder state.
            val live = LiveLoad.of(s.ticket)
            val isRadio = livePlayerLayout(s.channel) == LivePlayerLayout.RADIO
            radioStopped = false
            fun loadSource() {
                player.load(
                    // DEB-2658 (DEB-2628 FR-4) — a station's relay path is resolved against this server; every other ticket's URL is as it came.
                    radioPlayUrl(s.ticket, serverBase), startPositionMs = 0L, subtitles = emptyList(), audio = emptyList(),
                    title = s.channel.name, subtitle = s.channel.currentProgram?.name, artworkUrl = resolveImageUrl(s.channel.logoUrl),
                    live = live,
                )
                player.play()
            }
            loadSource()
            wake()
            // DEB-2627 (FR-4) — the source's first frame within 15 s, a fatal error before it or after one retry of the source:
            // one re-tune through Jellyfin (the store decides; a zap or any new tune starts from the source again).
            var sawFrame = false
            var waitingSince = TimeSource.Monotonic.markNow()
            while (true) {
                delay(LIVE_WATCH_MS)
                // A station draws no frame: its first signal is audio past buffering (liveSignalStarted).
                if (!sawFrame && liveSignalStarted(isRadio, player.hasRenderedFirstFrame, player.isBuffering, player.positionMs)) { sawFrame = true; store.onFirstFrame() }
                if (player.playbackFailed) {
                    when (store.onPlayerFatal()) {
                        LiveFallbackAction.RETRY_SOURCE -> { loadSource(); sawFrame = false; waitingSince = TimeSource.Monotonic.markNow() }
                        else -> return@LaunchedEffect   // fell back (the state changes) or shows the error
                    }
                } else if (!sawFrame && store.timesFirstFrame && waitingSince.elapsedNow().inWholeMilliseconds >= LiveFallbackPolicy.NO_FIRST_FRAME_MS) {
                    if (store.onNoFirstFrame() != LiveFallbackAction.IGNORE) return@LaunchedEffect
                }
            }
        }
    }

    // Auto-hide the chrome after a quiet period — never while the number-entry OSD or the
    // Now/Next overlay is open.
    LaunchedEffect(chromeRevision, chromeVisible, numberEntry, guideOpen) {
        if (!chromeVisible || numberEntry.isNotEmpty() || guideOpen) return@LaunchedEffect
        delay(if (handset) HANDSET_CHROME_HIDE_MS else CHROME_HIDE_MS)
        if (handset && (locked || paused)) return@LaunchedEffect
        chromeVisible = false
    }
    // Number-entry auto-commits a short pause after the last digit (no explicit Enter needed).
    LaunchedEffect(numberEntry) {
        if (numberEntry.isEmpty()) return@LaunchedEffect
        delay(NUMBER_ENTRY_COMMIT_MS)
        val n = numberEntry.toIntOrNull()
        if (n != null && !store.tuneByNumber(n)) wake() // unknown number — just drop back to normal chrome
        numberEntry = ""
    }
    // The zap banner clears itself a moment after the last zap.
    LaunchedEffect(zapBanner) {
        if (zapBanner == null) return@LaunchedEffect
        delay(ZAP_BANNER_MS)
        zapBanner = null
    }

    // DEB-2658 (DEB-2628 FR-8), DEB-3561 — a station left on turns over to its next programme, every time one ends: the lineup is
    // re-read when the one on screen ends (at most every minute), without touching the tune.
    val channelNowRead by rememberUpdatedState(channelNow)
    LaunchedEffect(radio, state is LiveTvPlayerState.Ready) {
        if (!radio || state !is LiveTvPlayerState.Ready) return@LaunchedEffect
        RadioTurnover.run(
            endMs = { channelNowRead?.currentProgram?.endMs },
            nowMs = { kotlin.time.Clock.System.now().toEpochMilliseconds() },
            refresh = { store.refreshChannels() },
        )
    }
    // The dim timer: any key press restarts it (the key handler below), and this sets the dim when it runs out.
    LaunchedEffect(radio, idleRevision) {
        if (!radio || !isTvPlatform) { dimmed = false; return@LaunchedEffect }
        val nowMs = idleClock.elapsedNow().inWholeMilliseconds
        delay(idle.untilDimMs(nowMs))
        dimmed = idle.isDimmed(idleClock.elapsedNow().inWholeMilliseconds)
    }

    LaunchedEffect(Unit) { runCatching { rootFR.requestFocus() } }
    DisposableEffect(Unit) {
        onDispose {
            store.stop()
            player.release()
        }
    }

    fun zap(direction: Int) {
        wake()
        val cur = (state as? LiveTvPlayerState.Ready)?.channel?.channelId ?: store.tuningChannelId
        if (cur != null) zapBanner = zapTarget(store.channelList, cur, direction)
        store.zap(direction)
    }

    // DEB-2658 (DEB-2628 FR-8) — a station has no pause: stopping closes the tune, and play tunes the station again at the live edge.
    fun stopStation() { radioStopped = true; player.pause(); store.stop() }
    fun retuneStation() { radioStopped = false; store.tune(store.tuningChannelId ?: channelId) }

    // R260 (FR-R260-1) — hoisted (see PlayerScreen.kt); Live TV's equivalent decision (guide → number
    // entry → leave — no chrome-hide stage) needs the same two entrances.
    val liveTvBack: () -> Unit = {
        when {
            guideOpen -> guideOpen = false
            numberEntry.isNotEmpty() -> numberEntry = ""
            else -> onBack()
        }
    }

    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black)
            .playerBackGesture(onBack = liveTvBack)
            // DEB-2658 (DEB-2628 FR-8) — every key press, handled or not, restarts the dim timer and undoes the dim.
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown) { idle.onKey(idleClock.elapsedNow().inWholeMilliseconds); dimmed = false; idleRevision++ }
                false
            }
            .dpadFocusable(
                focusRequester = rootFR,
                onLeft = { if (!guideOpen) zap(-1) },
                onRight = { if (!guideOpen) zap(1) },
                onUp = { if (!guideOpen) { guideOpen = true; chromeVisible = true } },
                onSelect = { if (!guideOpen) { if (chromeVisible) chromeVisible = false else wake() } },
                onBack = liveTvBack,
                // DEB-2658 (DEB-2628 FR-8) — ⏯ on a station stops it and, again, re-tunes it at the live edge.
                onMediaKey = if (radio) { key ->
                    val playing = !radioStopped
                    when (key) {
                        MediaKey.PLAY_PAUSE -> if (playing) stopStation() else retuneStation()
                        MediaKey.PAUSE, MediaKey.STOP -> if (playing) stopStation()
                        MediaKey.PLAY -> if (!playing) retuneStation()
                        else -> Unit
                    }
                } else null,
                // R244 — a phone tap toggles the chrome (there is no D-pad Select to do it).
                onTap = if (handset) ({ if (!guideOpen && !locked) { if (chromeVisible) chromeVisible = false else wake() } }) else null,
            )
            .onKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown || guideOpen) return@onKeyEvent false
                val digit = DIGIT_KEYS[ev.key] ?: return@onKeyEvent false
                wake()
                numberEntry = (numberEntry + digit).takeLast(4)
                true
            },
    ) {
        // DEB-2658 (DEB-2628 FR-8) — a station plays through the same player seam, but there is no picture: the surface stays (the
        // browser's <video> and the desktop's engine hang off it) at one dp, and the audio layout is drawn over the whole screen.
        PlayerVideoSurface(player, if (radio) Modifier.size(1.dp) else Modifier.fillMaxSize())
        // DEB-5835 (FR-3) — a station that will not tune draws the error in the radio layout's place.
        if (radio && state !is LiveTvPlayerState.Error) (channelNow?.takeIf { it.channelId == tuning?.channelId } ?: tuning)?.let { st ->
            RadioNowPlaying(st, stopped = radioStopped, orbit = isTvPlatform, dimmed = dimmed, reducedMotion = reducedMotion)
        }

        // R244 (FR-R244-15) — the right-edge channel swipe: up = next channel, down = previous.
        if (handset && !locked && !guideOpen) {
            Box(
                Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(44.dp)
                    .pointerInput(Unit) {
                        var acc = 0f
                        var fired = false
                        detectDragGestures(
                            onDragStart = { acc = 0f; fired = false },
                            onDrag = { change, delta ->
                                change.consume()
                                acc += delta.y
                                if (!fired && abs(acc) > 90f) { fired = true; zap(if (acc < 0f) 1 else -1) }
                            },
                        )
                    },
            )
        }

        if (state is LiveTvPlayerState.Loading) {
            Box(Modifier.fillMaxSize().then(if (radio) Modifier.padding(bottom = 96.dp) else Modifier), contentAlignment = if (radio) Alignment.BottomCenter else Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = colors.accent)
                    Spacer(Modifier.height(12.dp))
                    Text(str("livetv.tuning"), color = colors.text, fontSize = 14.sp)
                }
            }
        }
        if (state is LiveTvPlayerState.Error) {
            // DEB-5835 (FR-3) — the cause, and the way on; radio draws the same surface in its layout's place.
            LoadErrorState(
                (state as LiveTvPlayerState.Error).kind,
                onRetry = { store.tune(store.tuningChannelId ?: channelId) },
                onBack = liveTvBack,
                genericTitleKey = "livetv.tune_failed", genericBodyKey = "livetv.tune_failed_body",
            )
        }

        val ready = state as? LiveTvPlayerState.Ready
        // R244 (FR-R244-15) — the handset chrome; the TV's ChannelBar + LIVE badge below stay as they are.
        AnimatedVisibility(visible = handset && chromeVisible && ready != null && !locked && !radio, enter = fadeIn(), exit = fadeOut()) {
            val ch = ready?.channel
            if (ch != null) HandsetPlayerChrome(
                colors = colors,
                itemTitle = ch.name,
                itemKicker = "${str("livetv.live_badge")} · ${ch.number}",
                positionMs = 0L, durationMs = 0L, bufferedMs = 0L, scrubbing = false, scrubPos = 0L,
                isPlaying = !paused,
                railItems = listOf(HandsetRailItem.GUIDE, HandsetRailItem.LOCK),
                stallActive = false, seekMomentActive = false,
                showRotate = false, landscapeForced = false,
                showSeek = false, showSkips = false,
                liveLine = listOfNotNull(ch.currentProgram?.name, ch.nextProgram?.name?.let { "${str("livetv.next")}: $it" }).joinToString("  ·  "),
                onBack = onBack,
                onRotate = {},
                onSkipBack = {},
                onPlayPause = { if (paused) player.play() else player.pause(); paused = !paused; wake() },
                onSkipFwd = {},
                onRail = { item ->
                    when (item) {
                        HandsetRailItem.GUIDE -> { guideOpen = true; chromeVisible = true }
                        HandsetRailItem.LOCK -> { locked = true; chromeVisible = false }
                        else -> {}
                    }
                },
                onSeekStart = {}, onSeekDrag = {}, onSeekEnd = {},
            )
        }
        AnimatedVisibility(
            visible = chromeVisible && ready != null && !handset && !radio,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            if (ready != null) ChannelBar(ready.channel)
        }
        AnimatedVisibility(visible = chromeVisible && !handset && !radio, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopStart)) {
            LiveBadge()
        }
        if (numberEntry.isNotEmpty()) ChannelNumberEntry(numberEntry)
        zapBanner?.let { ch -> ZapBanner(ch) }
        if (guideOpen) {
            NowNextOverlay(
                channels = lineup,
                currentChannelId = store.tuningChannelId ?: channelId,
                onSelect = { ch -> guideOpen = false; scope.launch { store.tune(ch.channelId) } },
                onDismiss = { guideOpen = false },
            )
        }
        // R244 (FR-R244-8) — same lock treatment as the title player.
        if (handset && locked) HandsetLockOverlay(onUnlock = { locked = false; wake() })
    }
}

internal const val LIVE_BADGE_TAG = "live-badge"
internal const val LIVE_NUMBER_ENTRY_TAG = "live-number-entry"
internal const val LIVE_ZAP_BANNER_TAG = "live-zap-banner"
internal const val LIVE_CHANNEL_BAR_PROGRESS_TAG = "live-channel-bar-progress"

// DEB-9892 (DEB-9828 FR-12, FR-13) — the three overlays below and the channel bar keep inside the TV's safe area: 48 dp
// from the sides (RaviloDimens.screenPadH) and 27 dp from the top and bottom (RaviloDimens.tvSafeV). A phone and a
// computer keep the edges they had.

@Composable
internal fun LiveBadge() {
    val tv = LocalLayoutFamily.current == LayoutFamily.TV
    Text(
        str("livetv.live_badge"),
        color = Color.White,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        modifier = Modifier
            .then(if (tv) Modifier.padding(start = RaviloDimens.screenPadH, top = RaviloDimens.tvSafeV) else Modifier.padding(20.dp))
            .testTag(LIVE_BADGE_TAG)
            .background(Color(0xFFE0263B), RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** The digits typed so far, top centre, with what they are for under them. */
@Composable
internal fun BoxScope.ChannelNumberEntry(typed: String) {
    val colors = RaviloTheme.colors
    val tv = LocalLayoutFamily.current == LayoutFamily.TV
    Box(
        modifier = Modifier.align(Alignment.TopCenter).padding(top = if (tv) RaviloDimens.tvSafeV else 20.dp).testTag(LIVE_NUMBER_ENTRY_TAG)
            .background(colors.surface, RoundedCornerShape(10.dp)).padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(typed, color = colors.text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(str("livetv.enter_channel"), color = colors.textSecondary, fontSize = if (tv) 12.sp else 11.sp)
        }
    }
}

/** The channel a zap landed on, top right, for [ZAP_BANNER_MS]. */
@Composable
internal fun BoxScope.ZapBanner(ch: LiveTvChannel) {
    val colors = RaviloTheme.colors
    val tv = LocalLayoutFamily.current == LayoutFamily.TV
    Box(
        modifier = Modifier.align(Alignment.TopEnd)
            .then(if (tv) Modifier.padding(end = RaviloDimens.screenPadH, top = RaviloDimens.tvSafeV) else Modifier.padding(20.dp))
            .testTag(LIVE_ZAP_BANNER_TAG)
            .background(colors.surface, RoundedCornerShape(10.dp)).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(ch, size = 36.dp)
            Spacer(Modifier.width(10.dp))
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${ch.number} · ${ch.name}", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    if (ch.isRadio) { Spacer(Modifier.width(8.dp)); RadioMarkInline(colors.textSecondary, 18.dp) }   // DEB-2658 (FR-8) — the banner names a station with its mark
                }
                (ch.currentProgram?.name ?: if (ch.isRadio) str("radio.live_radio") else null)?.let { Text(it, color = colors.textSecondary, fontSize = 12.sp) }
            }
        }
    }
}

@Composable
private fun ChannelLogo(channel: LiveTvChannel, size: androidx.compose.ui.unit.Dp) {
    val colors = RaviloTheme.colors
    val logo = channel.logoUrl
    if (!logo.isNullOrBlank()) {
        // Bug fix: a fixed SQUARE slot forced every logo's aspect ratio to 1:1 — fine for a
        // roughly-square brand mark, but a wide horizontal wordmark (e.g. a 3.2:1 lockup) got
        // shrunk down to an illegibly thin sliver to fit. Height stays fixed (matches the
        // surrounding row's other `size` usages); width now follows the image's own aspect
        // ratio, capped so an extreme logo can't blow out the row.
        Box(
            modifier = Modifier.height(size).widthIn(max = size * 3)
                .background(colors.surfaceVariant, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(model = logo, contentDescription = null, modifier = Modifier.fillMaxHeight(), contentScale = ContentScale.Fit)
        }
    } else {
        Box(
            modifier = Modifier.size(size).background(colors.surfaceVariant, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(channel.name.take(3).uppercase(), color = colors.text, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun ChannelBar(channel: LiveTvChannel) {
    val colors = RaviloTheme.colors
    val tv = LocalLayoutFamily.current == LayoutFamily.TV
    val program = channel.currentProgram
    val next = channel.nextProgram
    val progress = if (program != null && program.endMs > program.startMs)
        ((kotlin.time.Clock.System.now().toEpochMilliseconds() - program.startMs).toFloat() / (program.endMs - program.startMs).toFloat()).coerceIn(0f, 1f)
    else 0f
    Column(
        modifier = Modifier.fillMaxWidth()
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
            .then(if (tv) Modifier.padding(start = RaviloDimens.screenPadH, end = RaviloDimens.screenPadH, top = 18.dp, bottom = RaviloDimens.tvSafeV)
                  else Modifier.padding(horizontal = 28.dp, vertical = 18.dp)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(channel, size = 52.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${channel.number}", color = colors.textSecondary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(8.dp))
                    Text(channel.name, color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    if (channel.category.isNotBlank()) {
                        Spacer(Modifier.width(8.dp))
                        Text(channel.category, color = colors.textDim, fontSize = 12.sp)
                    }
                }
                Text(program?.name ?: str("livetv.no_programs"), color = colors.textSecondary, fontSize = 14.sp)
                if (next != null) Text("${str("livetv.next")}: ${next.name}", color = colors.textDim, fontSize = 12.sp)
            }
        }
        if (program != null) {
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(4.dp).testTag(LIVE_CHANNEL_BAR_PROGRESS_TAG).background(colors.progressBg, RoundedCornerShape(2.dp))) {
                Box(Modifier.fillMaxWidth(progress).height(4.dp).background(colors.progressFill, RoundedCornerShape(2.dp)))
            }
        }
    }
}

@Composable
internal fun NowNextOverlay(
    channels: List<LiveTvChannel>,
    currentChannelId: String,
    onSelect: (LiveTvChannel) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = RaviloTheme.colors
    val handset = LocalHandset.current && !dev.jellystructure.ravilo.ui.isDesktopPlatform   // R337 dev review 9
    // DEB-9892 (DEB-9828 FR-12) — on a TV the panel's background still reaches the edges; its heading and rows keep inside the safe
    // area, and the panel is 28 dp wider so the rows keep their width.
    val tv = !handset && LocalLayoutFamily.current == LayoutFamily.TV
    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f))
            // R244 — a phone taps away; the TV's Back path is unchanged.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
            .dpadFocusable(onBack = onDismiss),
    ) {
        Column(
            modifier = Modifier.align(Alignment.CenterEnd).then(if (handset) Modifier.fillMaxWidth() else Modifier.width(if (tv) 448.dp else 420.dp)).fillMaxSize()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
                .background(colors.surface)
                .then(if (tv) Modifier.padding(start = 20.dp, end = RaviloDimens.screenPadH, top = RaviloDimens.tvSafeV, bottom = RaviloDimens.tvSafeV) else Modifier.padding(20.dp)),
        ) {
            Text(str("livetv.guide"), color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            // DEB-9893 (R177) — the panel takes focus on open, on the row of the channel being watched; without
            // this the focus stays on the player root, which ignores every key while the panel is up.
            val listState = rememberLazyListState()
            val currentFR = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                val i = channels.indexOfFirst { it.channelId == currentChannelId }.coerceAtLeast(0)
                listState.scrollToItem(i)
                // the row is an item of a lazy list: a request before it is attached moves nothing (DEB-9826), so try a few frames
                repeat(10) { n -> withFrameNanos { }; if (runCatching { currentFR.requestFocus() }.isSuccess) return@LaunchedEffect }
            }
            // DEB-9966 (R177, FR-R177-3) — a row moves the highlight itself. A key the row leaves alone reaches the player root,
            // and the root takes Up (it is the key that opens this panel), so the platform's own focus move never ran for it:
            // Down worked and Up did not. A computer's arrow keys have no focus move of their own at all.
            val focusManager = LocalFocusManager.current
            LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                itemsIndexed(channels, key = { _, ch -> ch.channelId }) { i, ch ->
                    val fr = if (ch.channelId == currentChannelId) currentFR else remember { FocusRequester() }
                    var focused by rememberFocusVisual()
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .background(if (focused) colors.accentDim else Color.Transparent, RoundedCornerShape(8.dp))
                            .dpadFocusable(
                                focusRequester = fr,
                                onFocused = { focused = true },
                                onBlurred = { focused = false },
                                // the first row's Up and the last row's Down stay: nothing outside the list is theirs to reach
                                onUp = { if (i > 0) focusManager.moveFocus(FocusDirection.Up) },
                                onDown = { if (i < channels.lastIndex) focusManager.moveFocus(FocusDirection.Down) },
                                onSelect = { onSelect(ch) },
                            )
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ChannelLogo(ch, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${ch.number} · ${ch.name}", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                if (ch.isRadio) { Spacer(Modifier.width(8.dp)); RadioMarkInline(if (focused) colors.text else colors.textSecondary, 14.dp) }   // DEB-2658 (FR-8) — Now/Next lists a station with its mark
                            }
                            Text(ch.currentProgram?.name ?: if (ch.isRadio) str("radio.live_radio") else str("livetv.no_programs"), color = colors.textSecondary, fontSize = 12.sp)
                            ch.nextProgram?.let { Text("${str("livetv.next")}: ${it.name}", color = colors.textDim, fontSize = if (tv) 12.sp else 11.sp) }
                        }
                    }
                }
            }
        }
    }
}
