package dev.jellystructure.ravilo.ui.seams

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.DesktopApp
import dev.jellystructure.ravilo.ui.desktop.DesktopLog
import dev.jellystructure.ravilo.ui.desktop.DesktopEngine
import dev.jellystructure.ravilo.ui.desktop.DesktopEngines
import dev.jellystructure.ravilo.ui.desktop.MacNative
import dev.jellystructure.ravilo.ui.desktop.MacNowPlaying
import dev.jellystructure.shared.tv.AudioTrack
import dev.jellystructure.shared.tv.SubTrack
import dev.jellystructure.shared.tv.VttCue
import dev.jellystructure.shared.tv.activeCueText
import dev.jellystructure.shared.tv.parseVtt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.net.URI

/**
 * R329 (FR-R329-2) — the Mac's film player: AVPlayer through [MacPlayer], the picture copied into Compose
 * ([PlayerVideoSurface]), text subtitles drawn by Compose from the ticket's WebVTT (FR-R329-5), audio picks as
 * rendition switches in AVPlayer's audible group (FR-R329-4). On Linux the engine is mpv (R335): it renders the
 * subtitles itself and lists the container's tracks, so the cue overlay and the ticket's lists step aside there.
 * Without an engine (a Mac without its library, a Linux without libmpv) every load fails at once, so the player
 * shows R237's card rather than waiting forever.
 */
actual class RaviloPlayer actual constructor() {
    private val engine: DesktopEngine = DesktopEngines.film()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    // 309 (FR-309-9) — the Mac bounds AVPlayer's climb; mpv (Linux) is stepped by the store's restreams.
    private val macPeak = dev.jellystructure.ravilo.ui.desktop.MacLadderPeak(engine)
    private var noEngineFailure = false
    private var streamUrl = ""
    private var textTracks: List<SubTrack> = emptyList()
    private var audioMeta: List<AudioTrack> = emptyList()
    private var subJob: Job? = null
    private var watchJob: Job? = null
    private var restoredAfterRecreate = 0
    /** DEB-3214 (FR-6) — the clock a replacement's held frame keeps (the Mac, and Linux's software renderer: [holdsLastFrameAcrossSource]). */
    private val held = dev.jellystructure.ravilo.ui.desktop.MacHeldFrame()
    /** DEB-3215 (FR-5) — which of mpv's cache pauses were a stall of a playing picture, and when the player last started or moved on its own. */
    private val stallWatch = dev.jellystructure.ravilo.ui.desktop.MpvStallWatch()
    private var movedAtMs = 0L
    /** DEB-11791 (DEB-11787 FR-7) — this item's viewer seeks and the time from each seek call to the engine's first frame at the new position. */
    private val seekMeter = dev.jellystructure.shared.tv.SeekMeter()
    private var qoeItemKey: String? = null
    /** When the last [load] happened — see [playbackFailed]. */
    private var loadedAtMs = 0L
    /** FR-R329-1 — when the picture started, so the spike's "over five minutes" is read off the player, not a clock. */
    private var firstFrameAtMs = 0L

    // Read by the surface every frame.
    internal var cues: List<VttCue> by mutableStateOf(emptyList())
        private set
    internal var captionScale: Float by mutableStateOf(1f)
        private set

    // FR-R329-10 — the Now Playing card while a film plays.
    private var npTitle = ""
    private var npKicker: String? = null
    private var npArtwork: String? = null
    private val nowPlaying = MacNowPlaying.Target { command, seconds ->
        when (command) {
            MacNowPlaying.Command.PLAY -> play()
            MacNowPlaying.Command.PAUSE -> pause()
            MacNowPlaying.Command.TOGGLE -> if (isPlaying) pause() else play()
            MacNowPlaying.Command.SEEK_TO -> seekTo((seconds * 1000).toLong())
            MacNowPlaying.Command.SKIP_FORWARD -> seekTo(positionMs + (seconds * 1000).toLong())
            MacNowPlaying.Command.SKIP_BACK -> seekTo(positionMs - (seconds * 1000).toLong())
            else -> Unit
        }
    }

    actual fun load(streamUrl: String, startPositionMs: Long, subtitles: List<SubTrack>, audio: List<AudioTrack>, title: String, subtitle: String?, artworkUrl: String?, live: LiveLoad?) {
        this.streamUrl = streamUrl
        // DEB-2627 (FR-3) — a channel starts from no film ladder state; on Linux a ladder channel's rung is Ravilo's to choose.
        liveLoaded = live != null
        reloadRungBps = 0L
        if (live != null) PlayerLadderHints.beginLive()
        rungStepper = if (live != null && DesktopEngines.isMpv && live.ladderBps.isNotEmpty()) dev.jellystructure.ravilo.ui.desktop.LiveRungStepper(live.ladderBps, live.linkEstimateBps) else null
        // FR-R329-5 — the text tracks Compose draws; a burn-in candidate (`encode`) is the common player's R282 restream.
        textTracks = subtitles.filter { it.url != null && it.deliveryMethod != "encode" && it.deliveryMethod != "hls" }
        audioMeta = audio
        subJob?.cancel()
        cues = emptyList()
        loadedAtMs = System.currentTimeMillis()
        movedAtMs = loadedAtMs
        synchronized(seekMeter) { seekMeter.cancel() }   // a new stream's first frame is its start, not a seek's picture
        stallWatch.reset()
        firstFrameAtMs = 0L
        dev.jellystructure.ravilo.ui.desktop.DesktopPlayerProbe.attach(this)
        if (!engine.available) { noEngineFailure = true; return }
        noEngineFailure = false
        // DEB-3214 (FR-6) — a source swapped in behind a playing picture keeps that picture (the surface holds its last frame), and until the
        // new item's first frame the position and the length are the play's own. A live channel and mpv's own window (DEB-3215) hold nothing.
        val now = System.currentTimeMillis()
        engine.state.let { before ->
            held.begin(live == null && holdsLastFrameAcrossSource() && before.firstFrame && !before.ended && !before.failed, startPositionMs, before.durationMs.coerceAtLeast(0L), now)
        }
        println("${DesktopLog.stamp()} [player] load ${streamUrl.substringBefore('?')} start=${startPositionMs}ms text subtitles=${textTracks.size} audio=${audio.size}")
        if (live != null && DesktopEngines.isMpv) engine.setHlsBitrate(rungStepper?.startBitrate)   // null = mpv's `max`; a film leaves the option alone
        engine.load(streamUrl, startMs = startPositionMs)
        // DEB-2627 (FR-3) — AVPlayer's own ABR over a channel: no peak bound.
        if (live != null && !DesktopEngines.isMpv) engine.setPeakBitrate(0.0)
        if (live == null) {
            // 309 (FR-309-9) — a ladder on the Mac: AVPlayer's peak starts on the server's start rung and climbs one at a time.
            if (!DesktopEngines.isMpv) macPeak.start(streamUrl, scope)
            PlayerLadderHints.restreamStepping = DesktopEngines.isMpv
            PlayerLadderHints.bufferedAheadMs = -1L
        }
        // R335 (FR-R335-5) — mpv draws the ticket's sidecar files itself; the embedded ones it already has.
        if (engine.rendersSubtitles) textTracks.forEach { t -> t.url?.let { engine.addSubtitle(absolute(it), t.label, t.language) } }
        npTitle = title; npKicker = subtitle; npArtwork = artworkUrl
        MacNowPlaying.claim(nowPlaying, MacNowPlaying.Mode.FILM)
        MacNowPlaying.artwork(nowPlaying, artworkUrl)
        startWatch()
    }

    /** DEB-2627 (FR-3) — Linux's live ladder: the rung playing, stepped down by a reload on the live edge when the line cannot hold it. */
    private var rungStepper: dev.jellystructure.ravilo.ui.desktop.LiveRungStepper? = null
    private var liveLoaded = false
    /** DEB-3740 — the rung a step reloaded on, until its first frame is logged. */
    private var reloadRungBps = 0L

    private fun stepLiveRung(s: dev.jellystructure.ravilo.ui.desktop.MacPlayerState) {
        val stepper = rungStepper ?: return
        // Only a stall of a playing picture counts: not the start, not a pause, not a seek, not the reload's own wait.
        val buffering = s.firstFrame && s.wantsPlay && !s.failed && !s.seeking && s.buffering
        val rung = stepper.onSample(System.currentTimeMillis(), buffering, engine.demuxedBytes()) ?: return
        val measured = stepper.lastThroughputBps?.let { " (line measured at ${it / 1000}k)" } ?: " (no measurement: the next rung below)"
        println("${DesktopLog.stamp()} [player] DEB-2627 stall on a live ladder → reload on the live edge at ${rung / 1000}k$measured")
        engine.setHlsBitrate(rung)
        engine.load(streamUrl, startMs = 0L)
        loadedAtMs = System.currentTimeMillis()
        firstFrameAtMs = 0L
        reloadRungBps = rung
        stepper.reloaded()
    }

    /** Once a second while loaded: the Now Playing card and the display assertion follow the player (FR-R329-8/10). */
    private fun startWatch() {
        if (watchJob?.isActive == true) return
        watchJob = scope.launch {
            var awake = false
            var ticks = 0
            while (isActive && engine.loaded) {
                val s = engine.state
                if (s.firstFrame && firstFrameAtMs == 0L) {
                    firstFrameAtMs = System.currentTimeMillis()
                    if (reloadRungBps > 0) println("${DesktopLog.stamp()} [player] DEB-3740 reload on ${reloadRungBps / 1000}k: first frame after ${firstFrameAtMs - loadedAtMs} ms")
                    reloadRungBps = 0L
                }
                // Until the first frame (and whenever it fails or waits), AVFoundation's own account, once a second.
                if (!s.firstFrame || s.failed || (s.buffering && ticks % 5 == 0)) println("${DesktopLog.stamp()} [player] ${engine.debug()}")
                ticks++
                val playing = s.wantsPlay && !s.ended && !s.failed
                if (playing != awake) { awake = playing; MacNative.lib?.ravilo_display_keep_awake(if (playing) 1 else 0) }
                MacNowPlaying.update(nowPlaying, npTitle, npKicker, null, s.durationMs, s.positionMs, 1.0, playing && s.timeControl == 2, video = true)
                // 309 (FR-309-9) — mpv's buffer ahead, for the store's stepping; the Mac's peak, every other second.
                if (liveLoaded) stepLiveRung(s)
                else if (DesktopEngines.isMpv) {
                    PlayerLadderHints.bufferedAheadMs = (s.bufferedMs - s.positionMs).coerceAtLeast(0L)
                    // DEB-3215 (FR-5) — a stall of the playing picture is told to the store, which caps one rung down at once.
                    val stalled = stallWatch.onTick(s.stalls, s.firstFrame, System.currentTimeMillis() - movedAtMs < dev.jellystructure.ravilo.ui.desktop.MpvStallWatch.SETTLE_MS)
                    if (stalled > 0) {
                        PlayerLadderHints.stallCount += stalled
                        println("${DesktopLog.stamp()} [player] DEB-3215 stall → the store caps one rung down (${s.bufferedMs - s.positionMs} ms buffered)")
                    }
                }
                else {
                    macPeak.onStall(s)   // DEB-3214 (FR-5) — a stall caps one rung down at once
                    if (ticks % 2 == 0) macPeak.tick(s)
                }
                delay(1_000)
            }
            if (awake) MacNative.lib?.ravilo_display_keep_awake(0)
        }
    }

    actual fun play() = engine.play()
    actual fun pause() = engine.pause()
    actual fun seekTo(positionMs: Long) {
        held.seek(positionMs); movedAtMs = System.currentTimeMillis()
        if (engine.loaded) synchronized(seekMeter) { seekMeter.called(System.nanoTime() / 1_000_000, positionMs) }
        engine.seekTo(positionMs)
    }
    /** R354 (FR-R354-6) — the engine's own output level (AVPlayer / mpv). */
    actual fun setVolume(level: Float) = engine.setVolume(level.coerceIn(0f, 1f))

    /** 308 (FR-308-3) — AVPlayer starts on the first variant the server listed (its first guess); mpv gets one stream. */
    actual fun seedBandwidthEstimate(bps: Long?) {}

    /** FR-R329-4 — [index] is a position in [audioTracks], which are the ticket's; the library finds the rendition. */
    actual fun selectAudioTrack(index: Int): Boolean { engine.selectAudio(index); return true }   // R376 — selects in place

    /** FR-R329-5 — [index] is a position in [subtitleTracks]; -1 = off. The cues are fetched and parsed here. */
    actual fun selectSubtitleTrack(index: Int) {
        subJob?.cancel()
        if (engine.rendersSubtitles) { engine.selectSubtitle(index); cues = emptyList(); return }
        val url = textTracks.getOrNull(index)?.url?.let(::absolute)
        if (url == null) { cues = emptyList(); return }
        subJob = scope.launch {
            val parsed = withContext(Dispatchers.IO) {
                runCatching {
                    DesktopApp.okHttp.newCall(Request.Builder().url(url).build()).execute().use { r ->
                        if (r.isSuccessful) parseVtt(r.body.string()) else null
                    }
                }.getOrNull()
            }
            if (isActive) cues = parsed ?: emptyList()
        }
    }

    /** A subtitle URL the server gave as a path is on the stream's own server. */
    private fun absolute(url: String): String {
        if (!url.startsWith("/")) return url
        val origin = runCatching { URI(streamUrl).let { "${it.scheme}://${it.rawAuthority}" } }.getOrNull() ?: return url
        return origin + url
    }

    actual fun release() {
        releaseEngine()
        MacNowPlaying.release(nowPlaying)
        noEngineFailure = false
    }

    actual fun releaseEngine() {
        subJob?.cancel()
        watchJob?.cancel(); watchJob = null
        MacNative.lib?.ravilo_display_keep_awake(0)
        dev.jellystructure.ravilo.ui.desktop.DesktopPlayerProbe.detach(this)
        engine.release()
    }

    /**
     * FR-R329-1 — the spike's numbers in one line, as the player itself has them: what AVPlayer is actually showing
     * (the presentation size is how a 4K run is told from a 1080p one — every Mac play so far has been served below
     * 4K), how much it dropped and stalled since the picture started, the bitrate it measured, the audible options a
     * rendition switch chooses between, and the app's own CPU and heap. Read by the test driver's `player` command.
     */
    internal fun spikeLine(): String {
        if (!engine.available) return "engine=none"
        val s = engine.state
        val shown = if (firstFrameAtMs == 0L) "-" else "${(System.currentTimeMillis() - firstFrameAtMs) / 1000}s"
        return buildString {
            append("engine=").append(engine.decoderName)
            append(" size=").append(s.width).append('x').append(s.height)
            append(" t=").append(s.positionMs / 1000).append('s')
            append(" shown=").append(shown)
            append(" playing=").append(s.timeControl == 2)
            append(" buffering=").append(s.buffering)
            append(" dropped=").append(s.droppedFrames)
            append(" stalls=").append(s.stalls)
            append(" bitrate=").append(s.observedBitrate)
            append(" cpu=").append(dev.jellystructure.ravilo.ui.desktop.DesktopPlayerProbe.processCpuPercent())
            append(" heap=").append(dev.jellystructure.ravilo.ui.desktop.DesktopPlayerProbe.heapMb()).append("MB")
            engine.audioOptions()?.let { append(" audio=[").append(it.trim().replace("\n", " · ")).append(']') }
        }
    }

    actual fun recordRestoredAfterRecreate() { restoredAfterRecreate++ }
    actual fun setSessionActive(active: Boolean) { if (!active) MacNowPlaying.release(nowPlaying) }
    actual fun setSubtitleScale(scale: Float) { captionScale = scale; engine.setSubtitleScale(scale) }

    actual val positionMs: Long get() = held.positionMs(engine.state, System.currentTimeMillis())
    actual val durationMs: Long get() = held.durationMs(engine.state, System.currentTimeMillis())
    actual val bufferedMs: Long get() = engine.state.bufferedMs
    actual val isPlaying: Boolean get() = engine.state.let { it.wantsPlay && !it.ended && !it.failed }
    actual val isEnded: Boolean get() = engine.state.ended
    /**
     * R306's latch arms only on a clear read after the stream is ready (it polls every 500 ms), because a flag left
     * from the stream before must never count. A failure this player knows at once (no library, a URL AVFoundation
     * refuses) is therefore shown from a second after the load, as an engine's asynchronous error would be.
     */
    actual val playbackFailed: Boolean
        get() = (noEngineFailure || engine.state.failed) && System.currentTimeMillis() - loadedAtMs >= FAILURE_VISIBLE_AFTER_MS
    actual val hasRenderedFirstFrame: Boolean get() = engine.state.firstFrame
    actual val isBuffering: Boolean get() = engine.state.let { it.buffering && !it.failed }
    actual val isSeeking: Boolean get() = engine.state.seeking
    actual val seekCount: Long get() = 0L
    actual val soundBlockedByBrowser: Boolean get() = false   // R376 — no autoplay rule on the desktop

    /** The ticket's audio, once AVPlayer is ready (R181 resolves against tracks that exist) — or mpv's own list (R335). */
    actual val audioTracks: List<PlayerAudioTrack>
        get() = if (!engine.state.ready) emptyList() else engine.audioTracks()?.mapIndexed { i, t ->
            PlayerAudioTrack(
                index = i,
                label = t.title?.takeIf { it.isNotBlank() } ?: languageName(t.language) ?: t.language?.uppercase() ?: "Track ${i + 1}",
                language = t.language,
                channels = t.channels,
                isDefault = t.isDefault,
            )
        } ?: audioMeta.mapIndexed { i, a ->
            PlayerAudioTrack(
                index = i,
                label = a.label?.takeIf { it.isNotBlank() } ?: languageName(a.language) ?: a.language?.uppercase() ?: "Track ${i + 1}",
                language = a.language,
                channels = a.channels,
                isDefault = a.isDefault,
            )
        }

    actual val subtitleTracks: List<PlayerSubtitleTrack>
        get() = if (!engine.state.ready) emptyList() else engine.subtitleTracks()?.mapIndexed { i, t ->
            PlayerSubtitleTrack(
                index = i,
                label = t.title?.takeIf { it.isNotBlank() } ?: languageName(t.language) ?: t.language?.uppercase() ?: "Sub ${i + 1}",
                language = t.language,
                forced = t.forced,
                isDefault = t.isDefault,
                deliveryMethod = if (t.external) "external" else "embedded",
            )
        } ?: textTracks.mapIndexed { i, s ->
            PlayerSubtitleTrack(
                index = i,
                label = s.label?.takeIf { it.isNotBlank() } ?: languageName(s.language) ?: s.language?.uppercase() ?: "Sub ${i + 1}",
                language = s.language,
                forced = s.forced,
                isDefault = s.isDefault,
                deliveryMethod = "external",
            )
        }

    actual fun qoeSnapshot(): PlayerQoeSnapshot = engine.state.let { s ->
        // DEB-7931 (FR-5.1) — a live channel reports its rung; a film's QoE paths read these fields too, so a film leaves them null.
        val rung = if (liveLoaded) liveRung(DesktopEngines.isMpv, rungStepper?.current, s) else null
        PlayerQoeSnapshot(
            droppedFrames = s.droppedFrames.toInt(),
            rebufferCount = s.stalls.toInt(),
            bandwidthEstimateBps = s.observedBitrate.takeIf { it > 0 },
            videoDecoder = if (engine.available) engine.decoderName else null,
            restoredAfterRecreate = restoredAfterRecreate,
            variantBandwidthBps = rung?.first,
            variantHeight = rung?.second,
            seeks = synchronized(seekMeter) { seekMeter.seeks },
            seekToPictureMsSum = synchronized(seekMeter) { seekMeter.sumMs },
            seekToPictureMsMax = synchronized(seekMeter) { seekMeter.maxMs },
        )
    }

    /** R381 — not yet fed through [QoeCounter] on the desktop (mpv's and AVPlayer's stall counters are per player
     *  instance and may include a load's own start): the report stays `per_item = false`, so the backend never reads
     *  its rebuffer counts (FR-R381-4). */
    actual fun beginQoeItem(itemKey: String) {
        if (itemKey != qoeItemKey) { qoeItemKey = itemKey; synchronized(seekMeter) { seekMeter.reset() } }   // DEB-11791 — the seek measure is per item even where the stall counters are not fed
    }

    /** R335 path (b): the engine wants a native window of its own; the surface gives it one and draws no frames. */
    internal val usesWindow: Boolean get() = engine.usesWindow
    internal fun attachWindow(id: Long) = engine.attachWindow(id)

    /** The newest decoded frame for the surface (FR-R329-1 path (b)); [surfaceW]/[surfaceH] in pixels, for a renderer that scales (R335). */
    internal fun takeFrame(surfaceW: Int = 0, surfaceH: Int = 0): org.jetbrains.skia.Image? {
        if (surfaceW > 0 && surfaceH > 0) engine.surfaceHint(surfaceW, surfaceH)
        val frame = engine.takeFrame()   // the engine's ring owns it (DEB-10156): drawn as it is, never copied into a bitmap of ours
        if (frame != null) seekPictureDrawn()
        return frame
    }

    /**
     * DEB-11791 (DEB-11787 FR-7) — a new frame reached the surface: when a seek waits, it is that seek's picture once the engine is no longer
     * seeking and its position is at the new one (a frame drawn just after the call can still be the old position's). Read only while a seek waits.
     * Path (b), mpv in a window of its own, draws no frame of ours and so measures nothing.
     */
    private fun seekPictureDrawn() {
        val now = System.nanoTime() / 1_000_000
        synchronized(seekMeter) {
            if (!seekMeter.pending) return
            val s = engine.state
            val target = seekMeter.pendingTargetMs
            if (s.seeking || (target >= 0 && kotlin.math.abs(s.positionMs - target) > SEEK_LANDED_WITHIN_MS && !s.ended)) return
            seekMeter.pictureMoved(now)
        }
    }
}

/**
 * FR-R329-1/5 — the picture, pulled once per display frame, and the text subtitle on top of it at R180's position
 * (bottom centre, above [subtitleBottomInset]) in R110's look: white with a soft dark outline, sized to the picture
 * and scaled by the Subtitle size row (S · M · L).
 */
@Composable
actual fun PlayerVideoSurface(
    player: RaviloPlayer,
    modifier: Modifier,
    onVideoOutputStuck: () -> Unit,
    onVideoOutputRecovering: (Boolean) -> Unit,
    fill: Boolean,
    subtitleBottomInset: Dp,
) {
    if (player.usesWindow) {
        // R335 (FR-R335-4) — a heavyweight AWT canvas is an X11 window; mpv draws into it (vo=gpu-next). The chrome
        // over it is Compose's, which needs `compose.interop.blending` (set by Main for `-Dravilo.video=gpu`).
        // The engine must let go of the window before AWT destroys it, or Xlib's BadWindow ends the process.
        androidx.compose.runtime.DisposableEffect(player) { onDispose { player.releaseEngine() } }
        Box(modifier.background(Color.Black)) {
            androidx.compose.ui.awt.SwingPanel(
                background = Color.Black,
                modifier = Modifier.fillMaxSize(),
                factory = {
                    java.awt.Canvas().apply {
                        background = java.awt.Color.BLACK
                        addHierarchyListener { e ->
                            if (e.changeFlags and java.awt.event.HierarchyEvent.DISPLAYABILITY_CHANGED.toLong() != 0L && isDisplayable) {
                                runCatching { com.sun.jna.Native.getComponentID(this) }.getOrNull()?.takeIf { it != 0L }?.let(player::attachWindow)
                            }
                        }
                    }
                },
            )
        }
        return
    }
    var frame by remember(player) { mutableStateOf<SkiaFramePainter?>(null) }
    var cueText by remember(player) { mutableStateOf<String?>(null) }
    var surfacePx by remember(player) { mutableStateOf(0 to 0) }
    LaunchedEffect(player) {
        while (isActive) {
            withFrameNanos { }
            player.takeFrame(surfacePx.first, surfacePx.second)?.let { frame = SkiaFramePainter(it) }
            val text = activeCueText(player.cues, player.positionMs)
            if (text != cueText) cueText = text
        }
    }
    BoxWithConstraints(modifier.background(Color.Black)) {
        with(LocalDensity.current) { surfacePx = maxWidth.roundToPx() to maxHeight.roundToPx() }
        frame?.let {
            Image(it, contentDescription = null, contentScale = if (fill) ContentScale.Crop else ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        val text = cueText ?: return@BoxWithConstraints
        // The screen sizes captions, never the film's shape: a 16:9 frame fitted inside the window (R300).
        val captionBase = captionBaseHeight(maxWidth.value, maxHeight.value).dp
        val fontSize = with(LocalDensity.current) { (captionBase * 0.0533f * 0.9f * player.captionScale).toSp() }
        val base = TextStyle(fontSize = fontSize, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        Box(Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(start = 48.dp, end = 48.dp, bottom = subtitleBottomInset)) {
            Text(text, style = base.copy(color = Color(0xCC000000), drawStyle = Stroke(width = 4f, join = StrokeJoin.Round)), modifier = Modifier.fillMaxWidth())
            Text(text, style = base.copy(color = Color.White), modifier = Modifier.fillMaxWidth())
        }
    }
}

/** A desktop window going to the Dock keeps its film, as the web's tab does: nothing to release. */
@Composable
actual fun PlayerLifecycleEffect(
    player: RaviloPlayer,
    wasPlaying: () -> Boolean,
    onBackground: (wasPlaying: Boolean) -> Unit,
    onForeground: (afterStandby: Boolean) -> Unit,
) {}

private const val FAILURE_VISIBLE_AFTER_MS = 1_000L
/** DEB-11791 — how near the seek's target the engine's position must be for a frame to be that seek's picture. */
private const val SEEK_LANDED_WITHIN_MS = 5_000L

/**
 * DEB-7931 (FR-5.1) — the rung a live channel is on, for the heartbeat: its bandwidth and its picture height, each null when
 * the engine cannot say. mpv plays the one rung Ravilo chose ([stepperRung], the stepper's `current`); AVPlayer picks its own
 * and says which in the access log ([MacPlayerState.variantBitrate]). The height is the picture's own on both
 * (`video-params/h`, `presentationSize`).
 */
internal fun liveRung(isMpv: Boolean, stepperRung: Long?, s: dev.jellystructure.ravilo.ui.desktop.MacPlayerState): Pair<Long?, Int?> =
    (if (isMpv) stepperRung else s.variantBitrate)?.takeIf { it > 0 } to s.height.takeIf { it > 0 }
