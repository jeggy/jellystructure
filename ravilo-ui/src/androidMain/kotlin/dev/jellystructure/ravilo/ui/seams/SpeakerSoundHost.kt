package dev.jellystructure.ravilo.ui.seams

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import dev.jellystructure.ravilo.castv2.CastDevice
import dev.jellystructure.ravilo.ui.raviloBaseUrl
import dev.jellystructure.ravilo.ui.screens.SOUND_DELAY_MAX_MS
import dev.jellystructure.ravilo.ui.screens.SOUND_DELAY_MIN_MS
import dev.jellystructure.shared.tv.SessionRoom
import dev.jellystructure.shared.tv.SoundReport
import dev.jellystructure.shared.tv.newCastQueueId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * DEB-8494 (FR-5) — what `:ravilo-player`'s remote clock reads. `:ravilo-ui` and that module cannot see each other (GPL containment), so
 * the app wires the three functions across: `RaviloRenderers.create(ctx, prefer, RemoteClockPort(SpeakerClock.active, SpeakerClock.positionUs, SpeakerClock.finished))`.
 */
object SpeakerClock {
    @Volatile internal var engine: SpeakerSoundEngine? = null
    /** The sound is on a speaker: read when ExoPlayer enables its renderers (a change takes a stop and a prepare, which is a start). */
    @Volatile internal var wanted = false
    /** The window's offset into its first period, µs (Media3's own timeline; the speaker's clock is the film's), kept from the application thread for the playback thread. */
    @Volatile internal var windowOffsetUs = 0L

    val active: () -> Boolean = { wanted }
    val positionUs: () -> Long? = { engine?.positionUs()?.let { it + windowOffsetUs } }
    val finished: () -> Boolean = { engine?.isFinished == true }

    /**
     * DEB-10543 (FR-6, FR-7, am. 2026-12-24) — the lock the picture waits for was asked for: a start of the sound, or the viewer's play or
     * seek. The host sets it when it asks and the lock clears it, so a hold that finds it unset is one the speaker made by itself.
     */
    @Volatile internal var lockAsked = false

    /**
     * DEB-10543 — what the picture waits for when the speaker's clock holds it (the clock's renderer is not ready: no position, and the
     * sound has not finished), for the player's stall counter: such a wait is never the path's. Null when the clock does not hold the picture.
     */
    internal fun hold(): QoeCounter.SpeakerHold? {
        if (!wanted) return null
        val e = engine?.takeIf { it.isActive } ?: return QoeCounter.SpeakerHold.LOCK   // a start of the sound is on its way (FR-6)
        if (e.isFinished || e.positionUs() != null) return null
        return if (lockAsked) QoeCounter.SpeakerHold.LOCK else QoeCounter.SpeakerHold.STALL
    }
}

/** FR-9, FR-10 — what the Audio delay is kept under: the leader's own id on one speaker, and the *set of rooms* once the sound is on a group (the same rooms in any order are one set). */
internal fun delayKeyFor(leaderId: String, roomIds: List<String>): String =
    if (roomIds.size > 1) "set:" + roomIds.sorted().joinToString("+") else leaderId

/** FR-10 — how long the TV looks for the group's record on the leader after the receiver moved, and how often it looks. */
internal const val GROUP_FIND_MS = 12_000L
private const val GROUP_FIND_POLL_MS = 300L

/**
 * FR-10 — where the receiver runs after the group changed: with [group] the group's record on [leader]'s host (it appears a moment after the move), else — the group
 * gone, one room left — the speaker's own record. Null when it is not there within [waitMs].
 */
internal suspend fun findReceiverEndpoint(leader: CastDevice, group: Boolean, waitMs: Long = GROUP_FIND_MS): CastDevice? {
    var waited = 0L
    while (true) {
        val d = if (group) AndroidCastDiscovery.groupOn(leader.host) else AndroidCastDiscovery.device(leader.id)
        if (d != null) return d
        if (waited >= waitMs) return null
        delay(GROUP_FIND_POLL_MS); waited += GROUP_FIND_POLL_MS
    }
}

/** What the host needs of the player it sits in. Everything but [mainHandler] is called on the application thread. */
internal interface SoundPlayerPort {
    val exo: ExoPlayer?
    val mainHandler: Handler
    /** Stop and prepare again at [positionMs] with the current media, so the renderers are enabled afresh (FR-6: a start). */
    fun restartAt(positionMs: Long)
    /** The first of the film's audio rows' Jellyfin stream index for audio row [row], or null. */
    fun jellyfinAudioIndex(row: Int): Int?
    /** FR-18 — the video frames the decoder has dropped so far. Called from any thread. */
    fun droppedVideoFrames(): Long = 0L
    /** FR-18 — the display's refresh period, ms; 0 when it is not known. Called from any thread. */
    fun vsyncMs(): Double = 0.0
}

/**
 * FR-18 — where in a refresh period ExoPlayer aims a frame's release: it snaps the frame to a refresh of the display and hands it to the
 * codec this share of a period before it (Media3's `VideoFrameReleaseHelper.VSYNC_OFFSET_PERCENTAGE`). So a frame is on screen at its
 * release time plus this much of a period.
 */
internal const val RELEASE_TO_SHOWN_VSYNCS = 0.8

/** FR-18 — how often the display's refresh period is read again: the TV may change its mode for the film a moment after the start. */
private const val VSYNC_READ_MS = 1_000.0

/**
 * DEB-8494 (FR-6, FR-7, FR-8) — a film's sound on a Cast speaker, from the player's side: the picked speaker for the sitting, the engine
 * for the film now playing, and what the player does when the speaker stalls or drops. The picker that chooses a speaker is slice 4's
 * ([choose] is its door; a debug broadcast opens it until then).
 */
internal class SpeakerSoundHost(
    private val port: SoundPlayerPort,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val nowMs: () -> Double = { SystemClock.elapsedRealtimeNanos() / 1_000_000.0 },
    private val log: (String) -> Unit = ::sessionLog,
    private val appId: () -> String? = { AndroidTvCastRelay.receiverAppId },
    private val link: (CastDevice, String) -> SoundLink = { d, app -> CastSoundLink(d, app, CoroutineScope(SupervisorJob() + Dispatchers.IO)) },
    private val timing: SoundTiming = SoundTiming(),
    /** FR-9 — the Audio delay kept per speaker on this TV. */
    private val delays: SpeakerDelays = SpeakerDelays.prefs,
    /** The speaker the picker named, from the TV's own discovery. */
    private val lookup: (String) -> CastDevice? = { AndroidCastDiscovery.device(it) },
    /** FR-10 — where the receiver went when the group changed: the group's record on the leader, or the speaker itself once the group is gone. */
    private val endpointOf: suspend (leader: CastDevice, group: Boolean) -> CastDevice? = { leader, group -> findReceiverEndpoint(leader, group) },
    /** FR-16, FR-18 — the TV's own output latency, logged at each start. */
    private val latency: TvAudioLatency = SilentTrackLatency,
    /** FR-18 — the clock ExoPlayer stamps a frame's release with. */
    private val playerNowNs: () -> Long = System::nanoTime,
    /** FR-8 (am. 2026-12-22) — reads the remote's volume keys from the TV's own stream while the sound is on a speaker; null where there is no such road. */
    private val keys: TvVolumeKeyBridge? = null,
    /** FR-16 — the TV's own model, the key of the P table. */
    private val tvModel: () -> String? = { android.os.Build.MODEL },
    /** FR-16 — the two tables; a test brings its own. */
    private val speakerR: Map<String, Int> = SpeakerSoundDelay.speakerR,
    private val tvP: Map<String, Int> = SpeakerSoundDelay.tvP,
    /** DEB-10906 (FR-20) — the name a Cast id had when the TV last saw it, for the line about a speaker that is not in the list. */
    private val nameOf: (String) -> String? = { AndroidCastDiscovery.knownName(it) },
    /** DEB-10906 (FR-21) — the app's own version string, in every report. */
    private val build: () -> String = { dev.jellystructure.shared.raviloVersion() },
) : TvSpeakerSound.Controls, TvSpeakerSound.Chooser {
    /** This sitting's speaker, or null on *This TV*. It stays across the next episode and ends with the player. */
    @Volatile var device: CastDevice? = null
        private set(v) {
            field = v
            // The Speakers button, the picker's row and the session's `sound` all follow this (FR-1, FR-11).
            TvSpeakerSound.setPlace(v?.let { SoundPlace(it.id, it.name) })
            if (v == null) { TvSpeakerSound.setVolumeShown(null); TvSpeakerSound.setDelayShown(0); TvSpeakerSound.hideReadout() }
        }
    @Volatile var delayMs: Int = 0
        private set(v) { field = v; TvSpeakerSound.setDelayShown(v) }
    /** FR-16 — the automatic delay (`R − P − 20 ms`, 0 for a speaker or group with no known R), with FR-17's [correctionMs] in it. The viewer's [delayMs] is added on top. */
    @Volatile private var autoDelayMs: Int = 0
    /** FR-16's value alone (what `SOUND: delay auto` prints), the `auto_ms` of FR-17's vote. */
    @Volatile private var autoBaseMs: Int = 0
    /** FR-17 — what viewers' settled fine-tunes have taught for this TV and this speaker model, as the server served it with the sound at the last start. */
    @Volatile private var correctionMs: Int = 0
    /** FR-17 — when the viewer's Audio delay has settled, and the loop that looks. */
    private val settle = SoundDelaySettle()
    private var settleJob: Job? = null
    private var soundLink: SoundLink? = null
    private var engine: SpeakerSoundEngine? = null
    /** For a test to drive the engine's own tick. */
    internal val currentEngine: SpeakerSoundEngine? get() = engine
    /**
     * DEB-10445 (FR-8, am. 2026-12-24) — the engine [loaded] detached, kept for the remote's sound keys until the re-start's own engine is made:
     * the speaker and its connection are the same ones, and a key in that gap moved nothing and drew no readout.
     */
    private var keysEngine: SpeakerSoundEngine? = null
    /** The engine a sound key acts through: the film's, or through a re-start's gap the one before it, while its connection stands. */
    private val volumeEngine: SpeakerSoundEngine? get() = engine ?: keysEngine?.takeIf { soundLink?.let { l -> l.lost() == null } == true }
    private var starting: Job? = null
    private var roomsJob: Job? = null
    /** FR-10 — the group's rooms by Cast id as the server last said, and in the order they joined; empty on one speaker. */
    private var roomIds: List<String> = emptyList()
    private var retrying = false
    /** DEB-10906 (FR-21) — the engine whose first lock was reported, so a re-lock is not a second report. */
    private var lockReportedFor: SpeakerSoundEngine? = null
    /** The audio row last picked in this film's player, whichever place the sound was on; null = none yet, and the sound's source asks for the screen's own. */
    private var audioRow: Int? = null
    /** Jellyfin's number of the audio track in the stream [engine] plays, as the server answered it. */
    private var soundIndex: Int? = null

    /** The sound is on a speaker (or being put there): the TV's own audio is off, and the remote's sound keys are the speaker's. */
    val onSpeaker: Boolean get() = device != null && SpeakerClock.wanted

    private val volumePlayerState = SpeakerVolume()

    /** The player screen can offer the choice (Android TV, a player on screen): the picker's row and the panel's delay act through this host. */
    fun attach() {
        SoundSpeakerFeed.ensure()
        TvSpeakerSound.chooser = this
        roomsJob?.cancel()
        roomsJob = scope.launch { TvSpeakerSound.rooms.collect { roomsChanged(it) } }
    }

    fun detach() {
        if (TvSpeakerSound.chooser === this) TvSpeakerSound.chooser = null
        roomsJob?.cancel(); roomsJob = null
    }

    /** The picker's choice: a speaker from the TV's own discovery, or null for *This TV*. A speaker that is not there now is a choice that cannot be made. */
    override fun chooseSpeaker(castDeviceId: String?) {
        port.mainHandler.post {
            if (castDeviceId == null) return@post choose(null)
            // DEB-10906 (FR-20, FR-22) — a speaker seen in the last 30 s is found from its last record; one that is not there says so, and the sound stays where it is.
            val d = lookup(castDeviceId) ?: return@post notListed(castDeviceId)
            choose(d, delays.get(d.id))
        }
    }

    /** DEB-10906 (FR-20) — a pick of a speaker the TV has not seen in the last 30 s: a line (never nothing), a `SOUND:` line and a report; the sound is not moved. */
    private fun notListed(castDeviceId: String) {
        val name = nameOf(castDeviceId)
        log("SOUND: the picker chose ${name ?: castDeviceId}, which the TV has not seen in the last ${RecentDevices.WINDOW_MS / 1000} s; the sound stays where it is")
        TvSpeakerSound.showNotice(SpeakerNotice(name.orEmpty(), SoundFailureCause.NOT_LISTED))
        report("to_tv", SoundFailureCause.NOT_LISTED.word, name, null, "pick", null, null)
    }

    /**
     * DEB-10906 (FR-21) — tells the server, on the host's own thread and never in the film's way, what happened to a start: [kind] `unavailable`, `dropped`, `to_tv` or `locked`.
     * [steps] says how far the start got (null before the launch: [step] names where it stopped). A report that cannot be sent is one line here and nothing else.
     */
    private fun report(kind: String, cause: String, speaker: String?, model: String?, step: String, steps: SoundSteps?, detail: String?) {
        val send = TvSpeakerSound.reporter ?: return
        val r = SoundReport(
            kind = kind, cause = cause, speaker = speaker, speakerModel = model?.takeIf { it.isNotBlank() },
            step = steps?.step ?: step, launchToStepMs = steps?.atMs, loadMs = steps?.loadMs, pongMs = steps?.pongMs, playingMs = steps?.playingMs, lockMs = steps?.lockMs,
            build = build(), tvModel = tvModel()?.takeIf { it.isNotBlank() }, detail = detail?.take(200)?.takeIf { it.isNotBlank() },
        )
        scope.launch { runCatching { send(r) }.onFailure { log("SOUND: the report of $kind ($cause) did not reach the server: ${it::class.simpleName}") } }
    }

    /** FR-9 — the Audio delay row: kept for the speaker the sound is on and applied to the picture's clock at once. */
    override fun setDelay(ms: Int) {
        val d = device ?: return
        val v = ms.coerceIn(SOUND_DELAY_MIN_MS, SOUND_DELAY_MAX_MS)
        delays.set(delayKeyFor(d.id, roomIds), v)   // FR-10 — kept per set of rooms once the sound is on a group
        delayMs = v
        log("SOUND: audio delay $v ms for ${d.name}${if (roomIds.size > 1) " + ${roomIds.size - 1} more" else ""}")
    }

    /** FR-10 — the panel sent a room op: the receiver is about to move, and the engine follows it. */
    override fun roomOpSent() { port.mainHandler.post { engine?.expectMove() } }

    /**
     * FR-10 — the group's rooms changed on the server (any remote added or removed one, or the gateway read them again).
     * The first room leaving ends where the sound was: the sound is **re-started** on the room that remains (FR-6). Any other change is the receiver moving
     * onto a bigger or smaller group, which the engine follows by itself when its link closes. The delay shown is the one kept for this set of rooms.
     */
    internal fun roomsChanged(list: List<SessionRoom>) {
        port.mainHandler.post {
            val named = list.map { it.castDeviceId }
            val ids = if (named.size > 1) named else emptyList()
            if (ids == roomIds && named.size != 1) return@post
            val d = device ?: run { roomIds = ids; return@post }
            if (named.size == 1 && named[0] == d.id && roomIds.isEmpty()) return@post
            val before = roomIds
            if (named.isNotEmpty() && d.id !in named) {
                // The speaker the sound was on is no longer in the group (the leader left): its receiver goes with it.
                val next = lookup(named.first())
                log("SOUND: ${d.name} left the group; re-starting the sound on ${next?.name ?: named.first()}")
                if (next == null) return@post failToTv("the room that remains is not seen by this TV", port.exo?.currentPosition ?: 0L, SoundFailureCause.ROOM_NOT_SEEN)
                choose(next, delays.get(delayKeyFor(next.id, ids)))
                roomIds = ids   // (a choice of a new speaker starts a sitting with no group; the room that remains may still be one)
                return@post
            }
            roomIds = ids
            delayMs = delays.get(delayKeyFor(d.id, ids))
            if (ids.isEmpty() != before.isEmpty()) setAutoDelay(d)   // a group is its own R entry (leg D): 0 until it has one
            if (ids.isEmpty() && before.isEmpty()) return@post
            engine?.expectMove()
        }
    }

    private fun publishVolume() { volumeEngine?.let { TvSpeakerSound.setVolumeShown(SoundVolume(it.volumePercent(), it.isMuted())) } }

    /** FR-8 — what the TV shows of the speaker's volume is the speaker's own, as the engine reads it now: the panel's *Volume* row and the media session's level. */
    private fun volumeFollows() {
        val e = volumeEngine ?: return
        volumePlayerState.set(e.volumePercent(), e.isMuted())
        publishVolume()
        sessionPlayer?.volumeChanged()
    }

    // ── the choice (slice 4's panel, a debug broadcast until then) ──

    /** The sound goes to [speaker] from the film's place now; null puts it back on the TV. */
    fun choose(speaker: CastDevice?, delayMs: Int = this.delayMs) {
        this.delayMs = delayMs
        val e = port.exo
        if (speaker == null) return playOnTvAt(e?.currentPosition ?: 0L, why = "chosen")
        if (device != null && device?.id != speaker.id) {
            // Another speaker: the first one's receiver is told to stop and its link is not reused for the next (a link belongs to one device).
            engine?.stop("another speaker was chosen"); engine = null; keysEngine = null
            soundLink?.close(); soundLink = null
            roomIds = emptyList()
        }
        device = speaker
        retrying = false
        TvSpeakerSound.showDrop(null)
        startSound(e?.currentPosition ?: 0L, playing = e?.playWhenReady ?: true)
    }

    /** FR-6 — a start of the sound on the sitting's speaker at [positionMs]: the picture holds on its first frame until the lock. */
    fun startSound(positionMs: Long, playing: Boolean) {
        val d = device ?: return
        val app = appId() ?: return failToTv("no receiver app id", positionMs, SoundFailureCause.NO_APP_ID)
        val src = TvSpeakerSound.source ?: return failToTv("no sound source", positionMs, SoundFailureCause.NO_SOURCE)
        starting?.cancel()
        // DEB-10542 — read here, on the application thread: the row's number comes from ExoPlayer's tracks, which throw on any other thread, and
        // read inside the request below that was every start with a picked row answered "no sound stream" with no request made.
        val index = audioRow?.let(port::jellyfinAudioIndex)
        // FR-17 — the request names the two models (one speaker, never a group's), so the answer can carry what viewers have taught for the pair.
        TvSpeakerSound.soundModels = if (roomIds.size > 1) null else SoundModels(tvModel().orEmpty(), d.model.orEmpty()).takeIf { it.tvModel.isNotBlank() && it.speakerModel.isNotBlank() }
        starting = scope.launch {
            val me = coroutineContext[Job]
            val asked = runCatching { src(index) }
            port.mainHandler.post {
                // A start that was replaced or called off while it asked answers nobody: the newer one, or the TV, has the sound.
                if (device !== d || starting !== me) return@post
                starting = null
                val stream = asked.getOrElse { return@post failToTv("the sound stream's request failed (${it::class.simpleName}: ${it.message?.take(200)})", positionMs, SoundFailureCause.STREAM_REQUEST_FAILED) }
                    ?: return@post failToTv("the server has no sound stream for this track", positionMs, SoundFailureCause.NO_STREAM)
                correctionMs = SpeakerSoundDelay.correctionFrom(stream.delayCorrectionMs)
                soundIndex = stream.audioStreamIndex
                begin(d, app, stream.url, positionMs, playing, stream.durationMs)
            }
        }
    }

    private fun begin(d: CastDevice, app: String, path: String, positionMs: Long, playing: Boolean, durationMs: Long? = null) {
        val l = soundLink ?: link(d, app).also { soundLink = it }
        endWaitOver()
        SpeakerClock.lockAsked = true   // a start: the wait for its lock is the start's own (DEB-10543)
        engine?.detach()
        keysEngine = null
        setAutoDelay(d)
        val e = SpeakerSoundEngine(scope, l, d.name, nowMs, { autoDelayMs + delayMs }, log, ::onEvent, timing, port::droppedVideoFrames, { vsync }, d.model, durationMs)
        engine = e
        SpeakerClock.engine = e
        vsync = port.vsyncMs(); vsyncReadAt = nowMs()
        logTvLatency()
        val wasOnSpeaker = SpeakerClock.wanted
        SpeakerClock.wanted = true
        port.exo?.let { x -> x.trackSelectionParameters = x.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build() }
        // Already on a speaker the renderers hold the clock: a new engine with no lock yet is the buffering state by itself.
        if (!wasOnSpeaker) { port.restartAt(positionMs); sessionFollows(); keys?.engage() }
        val url = if (path.startsWith("http")) path else raviloBaseUrl().trimEnd('/') + path
        // DEB-10445 (FR-6, am. 2026-12-24) — in the film's play state as it is now: a play or a pause made since this start was asked for (the
        // debounce, the sound stream's request) found no engine to tell, and is not lost.
        e.start(url, positionMs, newCastQueueId(), port.exo?.playWhenReady ?: playing)
        TvSpeakerSound.controls = this
        watchSettle()
    }

    // ── what viewers teach (FR-17) ──

    /** FR-17 — looks every few seconds at whether the viewer's Audio delay has settled on this speaker, and hands the vote to the session report. */
    private fun watchSettle() {
        if (settleJob?.isActive == true) return
        settleJob = scope.launch {
            while (isActive) {
                delay(SoundDelaySettle.TICK_MS)
                port.mainHandler.post { settleTick() }
            }
        }
    }

    internal fun settleTick() {
        val d = device
        val speakerModel = d?.model
        // One speaker, with a model: a group's delay is its own, and a speaker the record does not name teaches nobody.
        val reading = if (d == null || speakerModel == null || !SpeakerClock.wanted || roomIds.size > 1) null
        else SoundDelaySettle.Reading(tvModel().orEmpty(), speakerModel, autoBaseMs, correctionMs + delayMs, playing = port.exo?.isPlaying == true)
        val vote = settle.tick(nowMs().toLong(), reading)
        if (vote != TvSpeakerSound.delayVote.value) {
            log(if (vote == null) "SOUND: delay vote withdrawn (the delay, the speaker or the sitting changed)"
                else "SOUND: delay settled after ${SoundDelaySettle.SETTLE_MS / 60_000} min — fine-tune ${vote.fineTuneMs} ms from auto ${vote.autoMs} ms, reported as a vote for ${vote.tvModel} on ${vote.speakerModel}")
            TvSpeakerSound.setDelayVote(vote)
        }
    }

    // ── the self-check (FR-16, FR-18) ──

    @Volatile private var vsync = 0.0
    @Volatile private var vsyncReadAt = Double.NEGATIVE_INFINITY
    private val latencyBusy = java.util.concurrent.atomic.AtomicBoolean(false)

    /** FR-16, FR-18 — the automatic delay for [d] (or the group it leads) at this start, and its `SOUND: delay auto` line. */
    private fun setAutoDelay(d: CastDevice) {
        val a = SpeakerSoundDelay.auto(d.model, tvModel(), delayMs, group = roomIds.size > 1, speakers = speakerR, tvs = tvP, correctionMs = correctionMs)
        autoBaseMs = a.ms
        autoDelayMs = a.ms + a.correctionMs
        log(a.line())
    }

    /** FR-18 — `SOUND: tv audio latency <n> ms` at each start, measured off the application thread (it plays a moment of silence). */
    private fun logTvLatency() {
        if (!latencyBusy.compareAndSet(false, true)) return
        scope.launch {
            try { log("SOUND: tv audio latency ${latency.measureMs()?.let { "$it ms" } ?: "unknown"}") } finally { latencyBusy.set(false) }
        }
    }

    /**
     * FR-18 — ExoPlayer is about to release the frame of [presentationTimeUs] (the period's time) at [releaseTimeNs] (`System.nanoTime()`'s
     * clock). Called on the playback thread, for every frame; the engine measures it against the speaker's clock.
     */
    fun frameReleased(presentationTimeUs: Long, releaseTimeNs: Long) {
        val e = SpeakerClock.engine?.takeIf { it.isActive } ?: return
        val now = nowMs()
        if (now - vsyncReadAt > VSYNC_READ_MS) { vsyncReadAt = now; vsync = port.vsyncMs() }
        val shown = now + (releaseTimeNs - playerNowNs()) / 1e6 + RELEASE_TO_SHOWN_VSYNCS * vsync
        e.frameReleased((presentationTimeUs - SpeakerClock.windowOffsetUs) / 1000.0, shown)
    }

    /** Debug builds (FR-18) — a silent speaker loss with no hands: the speaker's sync messages are ignored for [seconds]. */
    fun debugLinkDrop(seconds: Int) {
        val e = engine ?: return log("SOUND: debug link drop: the sound is not on a speaker")
        e.debugIgnoreSync(seconds)
    }

    // ── the player's transport (FR-6: both, always) ──

    fun play() { engine?.let { it.play(); askedForLock(it) } }
    fun pause() { engine?.pause() }
    fun seek(ms: Long) { engine?.let { it.seek(ms); askedForLock(it) } }

    /** DEB-10543 — the viewer's play or seek left the picture waiting for [e]'s lock: that wait is the action's, not a stall of the speaker's. */
    private fun askedForLock(e: SpeakerSoundEngine) { if (e.isActive && e.positionUs() == null) SpeakerClock.lockAsked = true }

    /**
     * A track picked in Audio & Subs, or by the screen itself a moment after a load: **another** track than the speaker plays is that track's
     * stream on the speaker, a re-start (FR-3, FR-6). The track it plays already is nothing to do (DEB-10542: the screen's own pick after every
     * load was a second start of the sound a second into the film).
     */
    fun audioPicked(row: Int) {
        val was = audioRow
        audioRow = row
        if (device == null || row == was) return
        scheduleStart { if (playsRow(row)) null else port.exo?.let { it.currentPosition to it.playWhenReady } }
    }

    /** The speaker plays [row]'s track now, with no other start on its way. */
    private fun playsRow(row: Int): Boolean = engine != null && starting == null && soundIndex != null && port.jellyfinAudioIndex(row) == soundIndex

    /** A new film loaded into the same player (the next episode, a restream): a start, with the sound on the same speaker (FR-6). */
    fun loaded(startPositionMs: Long, playing: Boolean) {
        audioRow = null   // a row is a row of the film it was picked in
        if (device == null) return
        // The outgoing film's clock must not time the incoming film's frames: no engine, no position, the buffering state, until the new lock.
        endWaitOver()
        engine?.let { e -> if (e.isActive) keysEngine = e; e.detach() }
        engine = null
        SpeakerClock.engine = null
        scheduleStart { startPositionMs to playing }
    }

    /** The track the player resolves right after a load would otherwise start the sound twice in a second: starts within [START_DEBOUNCE_MS] are one. */
    private var pendingStart: Runnable? = null
    private fun scheduleStart(place: () -> Pair<Long, Boolean>?) {
        pendingStart?.let(port.mainHandler::removeCallbacks)
        val r = Runnable { pendingStart = null; place()?.let { (pos, playing) -> startSound(pos, playing) } }
        pendingStart = r
        port.mainHandler.postDelayed(r, START_DEBOUNCE_MS)
    }

    /** FR-19 — the engine whose FINISHED the film's end is waiting for, and the wait's own end. */
    private var ending: SpeakerSoundEngine? = null
    private var endWait: Runnable? = null

    /**
     * The film played to its end: the receiver stops, once the speaker has said that its own stream ended, or [SoundTiming.endWaitMs]
     * later without that (FR-19): a speaker plays what is in its queue after the last of the sound was handed to it, and a stop before
     * its FINISHED cuts that. The speaker stays the sitting's, for a next episode.
     */
    fun filmEnded() {
        val e = engine ?: return
        if (e.isFinished || !e.isActive) return stopEngine("the film ended")
        if (ending === e) return
        endWaitOver()
        log("SOUND: the film ended before ${e.speakerName} said so; waiting up to ${timing.endWaitMs} ms for it")
        val r = Runnable { if (ending === e) { endWaitOver(); if (engine === e) stopEngine("the film ended, and no FINISHED within ${timing.endWaitMs} ms") } }
        ending = e; endWait = r
        port.mainHandler.postDelayed(r, timing.endWaitMs)
    }

    /** The speaker's FINISHED: the stop a film's end was holding back goes out now. */
    private fun speakerFinished() {
        val e = ending ?: return
        endWaitOver()
        if (engine === e) stopEngine("the film ended")
    }

    private fun endWaitOver() {
        endWait?.let(port.mainHandler::removeCallbacks)
        endWait = null; ending = null
    }

    /** Leaving the player, or the app off screen: nothing lingers on the speaker (FR-6), and the sitting ends. */
    fun close(why: String) {
        pendingStart?.let(port.mainHandler::removeCallbacks); pendingStart = null
        starting?.cancel(); starting = null
        stopEngine(why)
        soundLink?.close()
        soundLink = null
        device = null
        roomIds = emptyList()
        retrying = false
        settleJob?.cancel(); settleJob = null
        settle.tick(nowMs().toLong(), null)
        TvSpeakerSound.setDelayVote(null)
        TvSpeakerSound.soundModels = null
        correctionMs = 0
        SpeakerClock.wanted = false
        SpeakerClock.engine = null
        SpeakerClock.lockAsked = false
        keys?.release()
        TvSpeakerSound.showDrop(null)
        TvSpeakerSound.controls = null
    }

    private fun stopEngine(why: String) {
        endWaitOver()
        engine?.stop(why)
        engine = null
        keysEngine = null
    }

    // ── what the speaker does (FR-7) ──

    private fun onEvent(ev: SoundEvent) {
        if (ev is SoundEvent.Locked) SpeakerClock.lockAsked = false   // what was asked for is here; a hold from now on is the speaker's own (DEB-10543)
        port.mainHandler.post {
            when (ev) {
                SoundEvent.Moved -> moved()
                is SoundEvent.Locked -> {
                    publishVolume()   // the picture follows with no help; the panel's *Volume* reads the speaker's level from here
                    lockedReport(ev)
                }
                SoundEvent.Stalled -> {}   // the clock's own: the picture holds with no help
                SoundEvent.Finished -> speakerFinished()
                SoundEvent.VolumeChanged -> if (onSpeaker) volumeFollows()   // DEB-10446 (FR-8): changed elsewhere; no readout, that is a key's
                is SoundEvent.Dropped -> dropped(ev)
                is SoundEvent.PausedElsewhere -> pausedElsewhere(ev)
                is SoundEvent.PlayedElsewhere -> playedElsewhere(ev)
                is SoundEvent.Unavailable -> {
                    val at = port.exo?.currentPosition ?: 0L
                    val steps = engine?.steps()
                    // DEB-10906 (FR-21) — a start that gave up is told to the server whatever the TV then does about it (the line, or *Try again*'s question).
                    if (retrying) { reportUnavailable(ev.reason, steps); askDrop(at) } else failToTv(ev.reason.word, at, ev.reason.cause, steps)
                }
            }
        }
    }

    /**
     * FR-10 — the receiver moved onto a group (or off one): find it where it runs now and join it there. The engine holds its lock meanwhile and re-locks from
     * the reports that follow, with no pause; the sound on the speaker that was already playing does not stop. No record in time is a drop (FR-7).
     */
    private fun moved() {
        val d = device ?: return
        val e = engine ?: return
        val app = appId() ?: return e.followFailed("no receiver app id")
        val group = roomIds.size > 1
        scope.launch {
            val endpoint = endpointOf(d, group)
            port.mainHandler.post {
                if (engine !== e) return@post
                if (endpoint == null) return@post e.followFailed(if (group) "no group record on ${d.name}" else "${d.name} is not seen again")
                log("SOUND: the receiver is on ${endpoint.name} (${endpoint.host}:${endpoint.port}); following")
                val l = link(endpoint, app)
                soundLink = l
                e.follow(l)
            }
        }
    }

    /**
     * DEB-11351 (FR-24) — the speaker was paused from outside the TV (Android's Cast controls, Google Home, a touch): the film pauses where it stopped, as the
     * remote's pause would. The engine is paused already; the screen, the session and Jellyfin follow the player's own state.
     */
    private fun pausedElsewhere(ev: SoundEvent.PausedElsewhere) {
        if (!SpeakerClock.wanted) return
        val x = port.exo ?: return
        x.pause()
        if (abs(x.currentPosition - ev.positionMs) > PAUSE_SEEK_MIN_MS) x.seekTo(ev.positionMs)
    }

    /** DEB-11351 (FR-24) — the speaker was played from outside the TV: the film plays on, and the picture waits for the lock a play asks for. */
    private fun playedElsewhere(ev: SoundEvent.PlayedElsewhere) {
        if (!SpeakerClock.wanted) return
        val x = port.exo ?: return
        SpeakerClock.lockAsked = true
        x.play()
    }

    /** A drop: the film pauses where the speaker reached, and the TV asks. Nothing plays until the viewer chooses. */
    private fun dropped(ev: SoundEvent.Dropped) {
        report("dropped", ev.reason.cause, device?.name, device?.model, "running", engine?.steps(), ev.detail.ifBlank { ev.reason.word })
        val x = port.exo
        x?.pause()
        x?.seekTo(ev.positionMs)
        askDrop(ev.positionMs)
    }

    /** The clock stays on the held place (the player is ready behind the question) and the engine has closed the speaker already. */
    private fun askDrop(positionMs: Long) {
        port.exo?.pause()
        val d = device ?: return
        retrying = false
        TvSpeakerSound.showDrop(SpeakerDrop(d.name))
    }

    /** DEB-10906 (FR-21) — an [UnavailableReason] under *Try again*, which asks the question instead of falling back. */
    private fun reportUnavailable(r: UnavailableReason, steps: SoundSteps?) =
        report("unavailable", r.cause.word, device?.name, device?.model, "launch", steps, r.word)

    /** DEB-10906 (FR-21) — the first lock of an engine ends its start: one report of the steps it took, the numbers FR-22's measuring reads. */
    private fun lockedReport(ev: SoundEvent.Locked) {
        val e = engine ?: return
        if (ev.relock || lockReportedFor === e) return
        lockReportedFor = e
        report("locked", "locked", device?.name, device?.model, "lock", e.steps(), null)
    }

    /** *Play on the TV* (focused): plays on from the held place with the TV's own sound. */
    override fun playOnTv() {
        val at = port.exo?.currentPosition ?: 0L
        TvSpeakerSound.showDrop(null)
        playOnTvAt(at, why = "play on the TV", resume = true)
    }

    /** *Try {speaker} again*: a re-start (FR-6); if that fails too, the same question comes back. */
    override fun tryAgain() {
        val at = port.exo?.currentPosition ?: 0L
        TvSpeakerSound.showDrop(null)
        retrying = true
        startSound(at, playing = true)
        port.exo?.playWhenReady = true
    }

    /** Back: the question closes and the film stays paused with its sound on *This TV*. */
    override fun dismissDrop() {
        val at = port.exo?.currentPosition ?: 0L
        TvSpeakerSound.showDrop(null)
        playOnTvAt(at, why = "back on the drop question", resume = false)
    }

    private fun failToTv(why: String, positionMs: Long, cause: SoundFailureCause, steps: SoundSteps? = null) {
        log("SOUND: ${device?.name ?: "the speaker"} is not used: $why; the sound is on the TV")
        // FR-2, FR-20 — the film plays on with the TV's own sound, and the line says what happened, in its cause's words, for 5 s.
        device?.name?.let { TvSpeakerSound.showNotice(SpeakerNotice(it, cause)) }
        val kind = if (steps != null) "unavailable" else "to_tv"
        val step = when (cause) {
            SoundFailureCause.STREAM_REQUEST_FAILED, SoundFailureCause.NO_STREAM -> "request"
            else -> "pick"
        }
        report(kind, cause.word, device?.name, device?.model, step, steps, why)
        playOnTvAt(positionMs, why = why, resume = port.exo?.playWhenReady ?: true)
    }

    /** The TV's own sound again, from [positionMs]; [resume] says whether the film plays on or stays paused. */
    private fun playOnTvAt(positionMs: Long, why: String, resume: Boolean = port.exo?.playWhenReady ?: true) {
        val had = SpeakerClock.wanted
        pendingStart?.let(port.mainHandler::removeCallbacks); pendingStart = null
        starting?.cancel(); starting = null
        stopEngine(why)
        soundLink?.close()
        soundLink = null
        device = null
        roomIds = emptyList()
        retrying = false
        SpeakerClock.wanted = false
        SpeakerClock.engine = null
        SpeakerClock.lockAsked = false
        keys?.release()
        TvSpeakerSound.controls = null
        if (!had) return
        port.exo?.let { x ->
            x.trackSelectionParameters = x.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false).build()
            x.playWhenReady = resume
        }
        port.restartAt(positionMs)
        sessionFollows()
        log("SOUND: the sound is on the TV again at $positionMs ms ($why)")
    }

    // ── FR-8: the remote's sound keys ──

    override fun holdsSound(): Boolean = onSpeaker

    override fun volumeKey(key: TvVolumeKey): Boolean {
        val e = volumeEngine ?: return false
        if (!onSpeaker) return false
        when (key) {
            TvVolumeKey.UP -> e.stepVolume(true)
            TvVolumeKey.DOWN -> e.stepVolume(false)
            TvVolumeKey.MUTE -> e.toggleMute()
        }
        volumeFollows()
        TvSpeakerSound.noteVolumeKey()   // DEB-10281 (FR-8): the in-app readout of the speaker's level, whichever road the key came by
        return true
    }

    /** The volume the OS media session shows and sets for a remote playback (FR-8's first road), the speaker's. */
    fun sessionVolume(): SpeakerVolume = volumePlayerState

    private companion object {
        const val START_DEBOUNCE_MS = 300L
        /** FR-24 — a film paused from outside is moved to the speaker's place only when the picture stands further than this from it. */
        const val PAUSE_SEEK_MIN_MS = 250L
    }

    /** The wrapper the live media session holds, or null with none. */
    @Volatile private var sessionPlayer: SpeakerVolumePlayer? = null

    /**
     * The player a new media session is built on: always the wrapper, born with the player's own volume (the TV's). media3 hands the OS a
     * volume provider only when the session's player *reports* a change of device info — never for a session built already remote — so
     * the session is built local and [sessionBuilt] flips it, whichever sitting it is built in (DEB-9805, FR-8).
     */
    fun wrapForSession(p: Player): Player = SpeakerVolumePlayer(p, this).also { sessionPlayer = it }

    /** Called with the session just built on [wrapForSession]'s player: tell it where the sound is, now that it listens. */
    fun sessionBuilt() { port.mainHandler.post { sessionPlayer?.sync() } }

    /** The sound moved to a speaker or back: the live session's volume follows (FR-8). */
    private fun sessionFollows() { port.mainHandler.post { sessionPlayer?.sync() } }

    /** DEB-10089: what the OS media session is told and asked, in the log, so a TV whose keys never reach it can be told from one whose keys do. */
    internal fun sessionNote(text: String) { log("SOUND: media session — $text") }

    internal fun sessionStep(up: Boolean) { sessionNote("the OS routed a volume ${if (up) "up" else "down"} key to the speaker"); volumeKey(if (up) TvVolumeKey.UP else TvVolumeKey.DOWN) }
    internal fun sessionMute(muted: Boolean) { sessionNote("the OS routed ${if (muted) "mute" else "unmute"} to the speaker"); if (volumeEngine?.isMuted() != muted) volumeKey(TvVolumeKey.MUTE) }
    internal fun sessionSet(percent: Int) {
        sessionNote("the OS set the speaker's volume to $percent %")
        val e = volumeEngine ?: return
        while (e.volumePercent() < percent - 2) e.stepVolume(true)
        while (e.volumePercent() > percent + 2) e.stepVolume(false)
        volumeFollows()
        TvSpeakerSound.noteVolumeKey()
    }
}

/** The speaker's level as the media session reports it: 0–20 steps of 5 %, and mute. */
internal class SpeakerVolume {
    @Volatile var percent = 0
        private set
    @Volatile var muted = false
        private set
    fun set(percent: Int, muted: Boolean) { this.percent = percent; this.muted = muted }
}

/**
 * DEB-8494 (FR-8) — the player the OS media session wraps on a TV. While the sound is on a speaker it is a **remote** playback with a volume
 * of its own, so Android hands the remote's volume keys to the media session (a TV's window manager never gives them to the app) and they
 * reach the speaker over CASTV2 (`SET_VOLUME`), never the TV's output. On *This TV* it is the player's own, the TV's volume.
 *
 * The session only learns of a change of device info from the player's `onDeviceInfoChanged`, so [sync] raises it (DEB-9805).
 */
internal class SpeakerVolumePlayer(player: Player, private val host: SpeakerSoundHost) : ForwardingPlayer(player) {
    private val volume get() = host.sessionVolume()
    private val listeners = java.util.concurrent.CopyOnWriteArraySet<Player.Listener>()
    /** What the session has been told: false until [sync] says otherwise, so a session is always built local. */
    @Volatile private var remote = false

    /** On the application thread: make the player's device info the host's, and tell the session when it changed. */
    fun sync() {
        val want = host.onSpeaker
        if (want == remote) return
        remote = want
        val info = deviceInfo
        host.sessionNote(if (want) "now a remote playback (volume 0–100, ${listeners.size} listener(s) told)" else "now a local playback, the TV's own volume (${listeners.size} listener(s) told)")
        listeners.forEach { it.onDeviceInfoChanged(info) }
        volumeChanged()
    }

    fun volumeChanged() {
        if (remote) listeners.forEach { it.onDeviceVolumeChanged(deviceVolume, isDeviceMuted) }
    }

    override fun addListener(listener: Player.Listener) { listeners += listener; super.addListener(listener) }
    override fun removeListener(listener: Player.Listener) { listeners -= listener; super.removeListener(listener) }

    override fun getDeviceInfo(): DeviceInfo =
        if (remote) DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE).setMinVolume(0).setMaxVolume(100).build() else super.getDeviceInfo()
    override fun getDeviceVolume(): Int = if (remote) volume.percent else super.getDeviceVolume()
    override fun isDeviceMuted(): Boolean = if (remote) volume.muted else super.isDeviceMuted()

    override fun getAvailableCommands(): Player.Commands =
        if (remote) super.getAvailableCommands().buildUpon().addAll(*VOLUME_COMMANDS).build() else super.getAvailableCommands()
    override fun isCommandAvailable(command: Int): Boolean = (remote && command in VOLUME_COMMANDS) || super.isCommandAvailable(command)

    @Deprecated("Deprecated in Player") override fun setDeviceVolume(volume: Int) { if (remote) host.sessionSet(volume) else super.setDeviceVolume(volume) }
    override fun setDeviceVolume(volume: Int, flags: Int) { if (remote) host.sessionSet(volume) else super.setDeviceVolume(volume, flags) }
    @Deprecated("Deprecated in Player") override fun increaseDeviceVolume() { if (remote) host.sessionStep(true) else super.increaseDeviceVolume() }
    override fun increaseDeviceVolume(flags: Int) { if (remote) host.sessionStep(true) else super.increaseDeviceVolume(flags) }
    @Deprecated("Deprecated in Player") override fun decreaseDeviceVolume() { if (remote) host.sessionStep(false) else super.decreaseDeviceVolume() }
    override fun decreaseDeviceVolume(flags: Int) { if (remote) host.sessionStep(false) else super.decreaseDeviceVolume(flags) }
    @Deprecated("Deprecated in Player") override fun setDeviceMuted(muted: Boolean) { if (remote) host.sessionMute(muted) else super.setDeviceMuted(muted) }
    override fun setDeviceMuted(muted: Boolean, flags: Int) { if (remote) host.sessionMute(muted) else super.setDeviceMuted(muted, flags) }

    private companion object {
        val VOLUME_COMMANDS = intArrayOf(
            Player.COMMAND_GET_DEVICE_VOLUME,
            Player.COMMAND_SET_DEVICE_VOLUME, Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS,
            Player.COMMAND_ADJUST_DEVICE_VOLUME, Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS,
        )
    }
}
