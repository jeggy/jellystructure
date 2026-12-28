package dev.jellystructure.ravilo.ui.desktop

import com.sun.jna.Memory
import com.sun.jna.Pointer
import com.sun.jna.StringArray
import com.sun.jna.ptr.PointerByReference
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write
import kotlin.math.roundToInt

/**
 * R335 (FR-R335-2/3) — Ravilo's engine on Linux: one `libmpv` instance per player (a film's, or an audio-only one
 * for music and books), driven through [Mpv]. The picture takes path (a): mpv's software renderer writes each new
 * frame, at the size of the surface, into a three-buffer ring Skia wraps without copying (R329's discipline).
 * Decoding is `hwdec=auto-copy-safe` — on the GPU where there is one, the frame copied back for the renderer.
 *
 * Calls come from Compose's thread, from the player store's polls (`Dispatchers.Default`: the failure watch, the position
 * and the stall reads) and from the event loop, which runs on its own daemon thread and only writes the few flags [state]
 * reads. mpv's own property reads are thread-safe, but destroying the handle under one is not (DEB-11349: `queue_dtor:
 * Assertion '!queue->lock_requests' failed` when the viewer left the player, a poll still queued on the core's dispatch):
 * every call that uses the handle holds [lock] for reading, and [create]/[release] hold it for writing.
 */
internal class MpvPlayer(private val audioOnly: Boolean, private val lib: MpvLib? = Mpv.lib) : DesktopEngine {
    @Volatile private var handle: Pointer? = null
    @Volatile private var render: Pointer? = null
    private val lock = ReentrantReadWriteLock()
    private val stateLock = Any()
    /** Path (b), FR-R335-4: the X11 window mpv draws into itself (`vo=gpu-next`); 0 = path (a), the ring. */
    private var windowId = 0L
    private var events: Thread? = null
    private val running = AtomicBoolean(false)

    // ── what the event loop learned ──
    @Volatile private var item = 0            // 0 loading · 1 ready · 2 failed (R329's meaning)
    @Volatile private var lastError: String? = null
    @Volatile private var lastErrorCode = 0
    @Volatile private var firstFrame = false
    @Volatile private var lastWarning: String? = null
    /** DEB-5764 (FR-R335-12) — libmpv is there but a player could not be made: the item is failed, with [lastError] the cause. */
    @Volatile private var startFailed = false

    private var readAtNs = 0L
    private var cached = MacPlayerState.EMPTY
    private var stalls = 0L
    private var wasStalled = false

    private var hintW = 0
    private var hintH = 0
    private var subScale = 1f

    override val available: Boolean get() = lib != null
    override val loaded: Boolean get() = (handle != null || startFailed) && item != 3
    override val decoderName: String get() = "mpv"
    override val rendersSubtitles: Boolean get() = true

    private fun create(): Pointer? {
        val l = lib ?: return null
        Mpv.useCNumericLocale()   // FR-R335-12: libmpv refuses a session's own locale
        val h = l.mpv_create() ?: run { lastError = "mpv_create failed (LC_NUMERIC ${Mpv.numericLocale() ?: "?"})"; return null }
        fun opt(name: String, value: String) { l.mpv_set_option_string(h, name, value) }
        opt("terminal", "no")
        opt("input-default-bindings", "no")
        opt("input-vo-keyboard", "no")
        opt("osc", "no")
        opt("ytdl", "no")
        opt("keep-open", "yes")
        opt("idle", "yes")
        opt("audio-client-name", "Ravilo")
        opt("audio-fallback-to-null", "yes")   // DEB-11308: no sound device is a silent film, not an audio output torn down half-open
        System.getProperty("ravilo.mpv.ao")?.let { opt("ao", it) }
        opt("cache", "yes")
        opt("demuxer-max-bytes", "600MiB")
        opt("demuxer-max-back-bytes", "100MiB")
        opt("sid", "no")
        // DEB-3215 (DEB-3093 FR-3, FR-4, FR-5) — a film waits 20 s for a byte, reconnects a dropped or failed request and resumes after a stall at 4 s buffered.
        if (!audioOnly) MpvTrouble.filmOptions().forEach { (name, value) -> opt(name, value) }
        if (audioOnly) {
            opt("vid", "no")
            opt("audio-display", "no")
            opt("gapless-audio", "weak")
        } else if (windowId != 0L) {
            opt("vo", System.getProperty("ravilo.mpv.vo") ?: "gpu-next")
            opt("wid", "$windowId")
            opt("hwdec", System.getProperty("ravilo.hwdec") ?: "auto-safe")
            opt("force-window", "yes")
            opt("stop-screensaver", "no")
            opt("cursor-autohide", "no")
            opt("input-cursor", "no")
            opt("sub-auto", "no")
            opt("sub-pos", "92")
        } else {
            opt("vo", "libmpv")
            opt("hwdec", System.getProperty("ravilo.hwdec") ?: "auto-copy-safe")
            opt("sw-fast", "yes")   // the software renderer's fast paths: what the ring gets is the picture, not a colour-managed one
            opt("sub-auto", "no")
            opt("sub-pos", "92")
        }
        val rc = l.mpv_initialize(h)
        if (rc < 0) { lastError = "mpv_initialize: " + l.mpv_error_string(rc); l.mpv_terminate_destroy(h); return null }
        l.mpv_request_log_messages(h, "warn")
        if (!audioOnly && windowId == 0L) {
            val api = Mpv.cString("sw")
            val params = Mpv.params(Mpv.RENDER_PARAM_API_TYPE to api)
            val out = PointerByReference()
            val r = l.mpv_render_context_create(out, h, params)
            if (r < 0) { lastError = "render context: " + l.mpv_error_string(r); l.mpv_terminate_destroy(h); return null }
            render = out.value
        }
        running.set(true)
        events = Thread({ eventLoop(l, h) }, "mpv-events").apply { isDaemon = true; start() }
        return h
    }

    private fun eventLoop(l: MpvLib, h: Pointer) {
        while (running.get()) {
            val ev = Mpv.Event(l.mpv_wait_event(h, 0.25))
            when (ev.id) {
                Mpv.EVENT_SHUTDOWN -> return
                Mpv.EVENT_START_FILE -> { item = 0; firstFrame = false; lastError = null; lastErrorCode = 0 }
                Mpv.EVENT_FILE_LOADED -> { item = 1; if (audioOnly) firstFrame = true }
                Mpv.EVENT_PLAYBACK_RESTART -> if (windowId != 0L) firstFrame = true   // path (b): mpv drew it itself
                Mpv.EVENT_END_FILE -> when (ev.endFileReason) {
                    Mpv.END_FILE_ERROR -> { lastError = l.mpv_error_string(ev.endFileError); lastErrorCode = ev.endFileError; item = 2 }
                    Mpv.END_FILE_EOF -> Unit   // keep-open: `eof-reached` says it
                    else -> Unit
                }
                Mpv.EVENT_LOG_MESSAGE -> ev.logText.takeIf { it.isNotBlank() }?.let { lastWarning = it }
            }
        }
    }

    override fun load(url: String, mime: String, startMs: Long) {
        val l = lib ?: return
        ensureHandle() ?: return failToStart()
        lock.read {
            val h = handle ?: return failToStart()
            startFailed = false
            item = 0; firstFrame = false; lastError = null; lastErrorCode = 0; stalls = 0; wasStalled = false
            l.mpv_set_property_string(h, "start", if (startMs > 0) "%.3f".format(java.util.Locale.ROOT, startMs / 1000.0) else "none")
            l.mpv_set_property_string(h, "pause", "no")
            l.mpv_command(h, StringArray(arrayOf("loadfile", url, "replace")))
            readAtNs = 0L
        }
    }

    /** The handle, made on first use; the write lock keeps a [release] and a create from overlapping. */
    private fun ensureHandle(): Pointer? = handle ?: lock.write { handle ?: create()?.also { handle = it } }

    /** DEB-5764 (FR-R335-12) — no player could be made: the log says why, once per try, and the item is failed so the caller's sheet shows. */
    private fun failToStart() {
        startFailed = true; item = 2; firstFrame = false; lastErrorCode = 0
        readAtNs = 0L; cached = MacPlayerState.EMPTY
        DesktopLog.note("mpv: could not start the player (${lastError ?: "unknown"}) — the ${if (audioOnly) "song" else "film"} cannot play")
    }

    override fun setHlsBitrate(bps: Long?) {
        ensureHandle() ?: return
        lock.read { handle?.let { lib?.mpv_set_property_string(it, "hls-bitrate", bps?.toString() ?: "max") } }
    }

    override fun demuxedBytes(): Long? {
        val l = lib ?: return null
        val json = lock.read { handle?.let { Mpv.getString(l, it, "demuxer-cache-state") } } ?: return null
        return runCatching { Json.parseToJsonElement(json).jsonObject["total-bytes"]?.jsonPrimitive?.longOrNull }.getOrNull()
    }

    override fun play() { lock.read { handle?.let { lib?.mpv_set_property_string(it, "pause", "no") } }; readAtNs = 0L }
    override fun pause() { lock.read { handle?.let { lib?.mpv_set_property_string(it, "pause", "yes") } }; readAtNs = 0L }

    override fun seekTo(ms: Long) {
        lock.read {
            val h = handle ?: return
            lib?.mpv_command(h, StringArray(arrayOf("seek", "%.3f".format(java.util.Locale.ROOT, ms.coerceAtLeast(0L) / 1000.0), "absolute")))
        }
        readAtNs = 0L
    }

    override fun setRate(rate: Float) { lock.read { handle?.let { lib?.mpv_set_property_string(it, "speed", "%.3f".format(java.util.Locale.ROOT, rate.coerceIn(0.25f, 4f))) } } }
    override fun setVolume(volume: Float) { lock.read { handle?.let { lib?.mpv_set_property_string(it, "volume", "${(volume.coerceIn(0f, 1f) * 100).roundToInt()}") } } }

    override fun selectAudio(index: Int) {
        lock.read {
            val h = handle ?: return
            val id = audioTracks()?.getOrNull(index)?.id ?: (index + 1)
            lib?.mpv_set_property_string(h, "aid", "$id")
        }
    }

    override fun selectSubtitle(index: Int) {
        lock.read {
            val h = handle ?: return
            val id = if (index < 0) null else subtitleTracks()?.getOrNull(index)?.id
            lib?.mpv_set_property_string(h, "sid", id?.toString() ?: "no")
        }
    }

    override fun addSubtitle(url: String, title: String?, language: String?) {
        lock.read {
            val h = handle ?: return
            lib?.mpv_command(h, StringArray(arrayOf("sub-add", url, "auto", title ?: "", language ?: "")))
        }
    }

    override fun setSubtitleScale(scale: Float) {
        subScale = scale
        lock.read { handle?.let { lib?.mpv_set_property_string(it, "sub-scale", "%.2f".format(java.util.Locale.ROOT, scale)) } }
    }

    override fun surfaceHint(width: Int, height: Int) { hintW = width; hintH = height }

    override val usesWindow: Boolean get() = !audioOnly && System.getProperty("ravilo.video") == "gpu"

    /** Path (b): the surface's X11 window, known once AWT has created it; the engine is (re)created on it. */
    override fun attachWindow(id: Long) {
        if (audioOnly || id == windowId) return
        val had = handle != null
        if (had) release()
        windowId = id
    }

    /** The bench reads a property or two straight from mpv (MpvBench). */
    internal fun handleForBench(): Pointer = handle ?: Pointer.NULL   // the bench is single-threaded

    // ── the tracks (FR-R335-5/6): mpv's `track-list`, read as JSON ──

    private fun trackList(): List<Typed> {
        val l = lib ?: return emptyList()
        val json = lock.read { handle?.let { Mpv.getString(l, it, "track-list") } } ?: return emptyList()
        return parseTrackList(json)
    }

    override fun audioTracks(): List<EngineTrack>? = trackList().filter { it.type == "audio" }.map { it.track }
    override fun subtitleTracks(): List<EngineTrack>? = trackList().filter { it.type == "sub" }.map { it.track }

    // ── the state (FR-R335-2), one snapshot per ~frame ──

    override val state: MacPlayerState
        get() {
            val l = lib ?: return MacPlayerState.EMPTY
            // Read-locked, so a release waits for this read; one reader at a time, for the cache and the stall count it keeps.
            return lock.read { synchronized(stateLock) { readState(l) } }
        }

    private fun readState(l: MpvLib): MacPlayerState {
        val h = handle ?: return if (startFailed) MacPlayerState.EMPTY.copy(item = 2) else MacPlayerState.EMPTY
        val now = System.nanoTime()
        if (now - readAtNs < STATE_TTL_NS) return cached
        readAtNs = now
        val pause = Mpv.getFlag(l, h, "pause") ?: true
        val forCache = Mpv.getFlag(l, h, "paused-for-cache") ?: false
        val coreIdle = Mpv.getFlag(l, h, "core-idle") ?: true
        val eof = Mpv.getFlag(l, h, "eof-reached") ?: false
        val seeking = Mpv.getFlag(l, h, "seeking") ?: false
        val pos = Mpv.getDouble(l, h, "time-pos") ?: 0.0
        val dur = Mpv.getDouble(l, h, "duration")
        val cacheEnd = Mpv.getDouble(l, h, "demuxer-cache-time")
        val w = Mpv.getLong(l, h, "video-params/w")?.toInt() ?: 0
        val hh = Mpv.getLong(l, h, "video-params/h")?.toInt() ?: 0
        val drops = Mpv.getLong(l, h, "frame-drop-count") ?: 0L
        val bitrate = Mpv.getLong(l, h, "video-bitrate") ?: 0L
        if (forCache && !wasStalled) stalls++
        wasStalled = forCache
        val timeControl = when {
            pause -> 0
            eof -> 0
            forCache || (coreIdle && item != 2) -> 1
            else -> 2
        }
        cached = MacPlayerState(
            positionMs = (pos * 1000).toLong().coerceAtLeast(0L),
            durationMs = dur?.let { (it * 1000).toLong() } ?: -1L,
            bufferedMs = cacheEnd?.let { (it * 1000).toLong() } ?: 0L,
            timeControl = timeControl,
            item = item,
            ended = eof && item != 2,
            firstFrame = firstFrame,
            width = w, height = hh,
            droppedFrames = drops, stalls = stalls, seeking = seeking,
            observedBitrate = bitrate, wantsPlay = !pause,
        )
        return cached
    }

    override fun error(): String? = lastError

    /** DEB-3400 (FR-5) — mpv could not open or read the stream (`MPV_ERROR_LOADING_FAILED`: a refused or dropped connection, a timeout); an unknown format, an output failure and the rest are not the network. */
    override fun networkFailure(): Boolean = item == 2 && lastErrorCode == Mpv.ERROR_LOADING_FAILED

    override fun debug(): String {
        val l = lib ?: return "mpv: ${Mpv.loadError}"
        return lock.read { debugLine(l) }
    }

    private fun debugLine(l: MpvLib): String {
        val h = handle ?: return "mpv: no player"
        val codec = Mpv.getString(l, h, "video-codec") ?: Mpv.getString(l, h, "audio-codec-name") ?: "?"
        val hw = Mpv.getString(l, h, "hwdec-current") ?: "no"
        val w = Mpv.getLong(l, h, "video-params/w") ?: 0
        val hh = Mpv.getLong(l, h, "video-params/h") ?: 0
        val cache = Mpv.getDouble(l, h, "demuxer-cache-duration")?.let { "%.1f".format(java.util.Locale.ROOT, it) } ?: "?"
        val s = state
        return "mpv: $codec ${w}x$hh hwdec=$hw item=${s.item} tc=${s.timeControl} pos=${s.positionMs}ms drops=${s.droppedFrames} cache=${cache}s" +
            (lastError?.let { " error=$it" } ?: "") + (lastWarning?.let { " · $it" } ?: "")
    }

    override fun audioOptions(): String? = audioTracks()?.joinToString("\n") { "${it.id}: ${it.title ?: ""} ${it.language ?: ""} ${it.channels ?: ""}ch".trim() }

    // ── the picture, path (a): FR-R335-3 ──

    private val frames = FrameRing()
    private val size = Memory(8)
    private val stride = Memory(8)
    private val format = Mpv.cString("bgr0")
    /** 0: render the frame that is ready and return — the wait for its display time is ours (the update flag), not mpv's. */
    private val noBlock = Memory(4).also { it.setInt(0, 0) }

    override fun takeFrame(): Image? {
        val l = lib ?: return null
        return lock.read { renderFrame(l) }
    }

    private fun renderFrame(l: MpvLib): Image? {
        val ctx = render ?: return null
        if (handle == null || audioOnly) return null
        if (l.mpv_render_context_update(ctx) and Mpv.RENDER_UPDATE_FRAME == 0L) return null
        val h = handle ?: return null
        val vw = Mpv.getLong(l, h, "video-params/dw")?.toInt() ?: Mpv.getLong(l, h, "video-params/w")?.toInt() ?: 0
        val vh = Mpv.getLong(l, h, "video-params/dh")?.toInt() ?: Mpv.getLong(l, h, "video-params/h")?.toInt() ?: 0
        if (vw <= 0 || vh <= 0) return null
        // At most the surface's size (a 1080p window never pays for 4K), never upscaled, the aspect kept.
        var w = vw; var hh = vh
        if (hintW > 0 && hintH > 0 && (vw > hintW || vh > hintH)) {
            val s = minOf(hintW.toDouble() / vw, hintH.toDouble() / vh)
            w = (vw * s).roundToInt().coerceAtLeast(2); hh = (vh * s).roundToInt().coerceAtLeast(2)
        }
        w = w and 1.inv(); hh = hh and 1.inv()
        if (frames.bytes != w.toLong() * hh * 4) frames.resize(w.toLong() * hh * 4)
        val buf = frames.slot() ?: return null
        size.setInt(0, w); size.setInt(4, hh)
        stride.setLong(0, w.toLong() * 4)
        val params = Mpv.params(
            Mpv.RENDER_PARAM_SW_SIZE to size,
            Mpv.RENDER_PARAM_SW_FORMAT to format,
            Mpv.RENDER_PARAM_SW_STRIDE to stride,
            Mpv.RENDER_PARAM_SW_POINTER to buf,
            Mpv.RENDER_PARAM_BLOCK_FOR_TARGET_TIME to noBlock,
        )
        if (l.mpv_render_context_render(ctx, params) < 0) return null
        firstFrame = true
        return frames.publish(ImageInfo(w, hh, ColorType.BGRA_8888, ColorAlphaType.OPAQUE))
    }

    override fun release() {
        startFailed = false
        val l = lib
        if (l == null) { frames.close(); return }
        // DEB-11349: the write lock waits for every read in flight (the store's polls run on a pool thread) and holds the next
        // ones off until the handle is gone, so nothing is queued on mpv's dispatch when it is destroyed.
        lock.write {
            frames.close()   // DEB-10156: the ring's memory goes now, not at the next GC
            val h = handle ?: return
            handle = null
            running.set(false)
            l.mpv_wakeup(h)
            events?.join(1_000); events = null
            val ctx = render; render = null
            ctx?.let { l.mpv_render_context_free(it) }
            l.mpv_terminate_destroy(h)
            item = 0; firstFrame = false
            readAtNs = 0L; cached = MacPlayerState.EMPTY
        }
    }

    /** One entry of `track-list` with its type, before the type is dropped. */
    internal class Typed(val type: String, val track: EngineTrack)

    companion object {
        private const val STATE_TTL_NS = 15_000_000L
        private val json = Json { ignoreUnknownKeys = true }

        /** mpv's `track-list` (a JSON array of objects) → typed tracks, in mpv's order. */
        fun parseTrackList(text: String): List<Typed> = runCatching {
            (json.parseToJsonElement(text) as? JsonArray)?.mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                fun str(k: String) = o[k]?.jsonPrimitive?.contentOrNull
                fun bool(k: String) = o[k]?.jsonPrimitive?.booleanOrNull ?: false
                val type = str("type") ?: return@mapNotNull null
                val id = o["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                Typed(
                    type,
                    EngineTrack(
                        id = id,
                        title = str("title")?.takeIf { it.isNotBlank() },
                        language = str("lang")?.takeIf { it.isNotBlank() },
                        channels = o["demux-channel-count"]?.jsonPrimitive?.intOrNull,
                        isDefault = bool("default"),
                        forced = bool("forced"),
                        external = bool("external"),
                        codec = str("codec"),
                    ),
                )
            }
        }.getOrNull() ?: emptyList()
    }
}
