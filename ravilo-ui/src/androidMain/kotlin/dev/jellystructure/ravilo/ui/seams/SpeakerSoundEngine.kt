package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.CastSyncClock
import dev.jellystructure.shared.tv.SyncMessage
import dev.jellystructure.shared.tv.SyncState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** DEB-8494 (FR-7) — why a speaker was given up on mid-film. The word is what the log prints. */
internal enum class DropReason(val word: String) {
    STALL("stalled over 10 s"),
    LOST("the connection closed"),
    RECEIVER_STOPPED("the receiver stopped"),
    SPEAKER_TAKEN("another app took the speaker"),
    PINGS_STOPPED("no answer for 30 s"),
}

/** DEB-8494 (FR-2, FR-12) — why a start never got going. The film then plays on with the TV's own sound. */
internal enum class UnavailableReason(val word: String) {
    COULD_NOT_CONNECT("could not launch the receiver"),
    OLD_RECEIVER("the receiver did not answer ping within 3 s (an old receiver)"),
    NOT_PLAYING("not PLAYING within 8 s"),
}

internal sealed interface SoundEvent {
    /** The speaker's position has a lock: the picture releases at [positionMs] (the calibrated one). */
    data class Locked(val positionMs: Long, val relock: Boolean) : SoundEvent
    /** The speaker reports BUFFERING: the picture holds with it. */
    data object Stalled : SoundEvent
    data class Dropped(val reason: DropReason, val positionMs: Long) : SoundEvent
    /** DEB-8494 (FR-10) — the link closed inside the window of a move onto (or off) a group: the receiver is somewhere else now, and the host finds it. The engine holds its lock. */
    data object Moved : SoundEvent
    data class Unavailable(val reason: UnavailableReason) : SoundEvent
}

/** The one conversation with a speaker's receiver, as the engine needs it; [CastSoundLink] is the real one over `:ravilo-castv2`. */
internal interface SoundLink {
    /** Connect and launch (or join) our receiver; false when that cannot be done. */
    suspend fun open(): Boolean
    /** LOAD [url] with the sound-for-a-TV mark for [sessionId], autoplay on, from [startSec]. */
    fun load(url: String, startSec: Double, sessionId: String)
    fun sendSync(payload: () -> String)
    /** Every frame on the sync namespace, on the reader loop. */
    fun onSync(sink: ((String) -> Unit)?)
    /** Non-null once the link is gone: the closing reason, and whether the device itself said the app ended (`appGone`). */
    fun lost(): LinkLoss?
    fun volumeLevel(): Double?
    fun setVolume(level: Double)
    fun setMuted(muted: Boolean)
    /** Stop the app on the speaker and close. */
    fun stopApp()
    fun close()
}

internal class LinkLoss(val reason: String, val appGone: Boolean)

internal data class SoundTiming(
    val firstPingMs: Long = 0L,
    val pingUntilLockedMs: Long = 200L,
    val pingLockedMs: Long = 1_000L,
    val oldReceiverMs: Long = 3_000L,
    val notPlayingMs: Long = 8_000L,
    val lockGraceMs: Long = 4_000L,
    val stallDropMs: Long = 10_000L,
    val tickMs: Long = 100L,
    /** FR-5 — the lock is kept this long with no pong; after it FR-7 applies. */
    val pingsStoppedMs: Long = 30_000L,
    /** FR-10 — a group's room added or removed: a link that closes this soon after is the receiver moving, not a drop. */
    val moveWindowMs: Long = 30_000L,
    /** FR-10 — the new link has this long to launch-or-join the receiver and answer. */
    val followMs: Long = 15_000L,
)

/**
 * DEB-8494 (FR-5, FR-6, FR-7, FR-12, FR-13) — the TV's end of a film's sound on one speaker: the receiver on it, the ping/`pos`
 * conversation, the lock, and what a stall or a drop is. It does not touch the player: [positionUs] is what the picture follows
 * (null until there is a lock, which keeps the player in its normal buffering state), and [events] says what happened.
 *
 * Every call but [positionUs] is made from one thread (the host's); [positionUs] is read by ExoPlayer's playback thread. The sync
 * sink runs on the reader loop. State shared across them is `@Volatile` or guarded by [clock].
 */
internal class SpeakerSoundEngine(
    private val scope: CoroutineScope,
    private var link: SoundLink,
    val speakerName: String,
    private val tvNowMs: () -> Double,
    private val delayMs: () -> Int,
    private val log: (String) -> Unit,
    private val events: (SoundEvent) -> Unit,
    private val timing: SoundTiming = SoundTiming(),
) {
    private enum class Phase { OFF, STARTING, RUNNING, PAUSED, DROPPED }

    private val clock = CastSyncClock()
    private val rtts = ArrayDeque<Double>()
    private var seq = 0
    private var job: Job? = null

    @Volatile private var phase = Phase.OFF
    /** The film position the picture holds at in [Phase.PAUSED] and [Phase.DROPPED], ms: the calibrated one, as [positionUs] answers it. */
    @Volatile private var frozenMs = 0L
    @Volatile private var finished = false
    @Volatile private var stalledSince = -1.0
    @Volatile private var startedAt = 0.0
    @Volatile private var playingSeen = false
    @Volatile private var loadAt = -1.0
    @Volatile private var pongSeen = false
    @Volatile private var everLocked = false
    @Volatile private var lastPosMs = 0L
    @Volatile private var lastPongAt = 0.0
    /** FR-10 — until this TV time a closed link is a move onto a group (or off one), not a drop; negative = no move expected. */
    @Volatile private var moveUntil = -1.0

    /** True once the speaker played its sound to the end: the player's own clock plays out the last frames (FR-5). */
    val isFinished: Boolean get() = finished

    val isActive: Boolean get() = phase != Phase.OFF

    /**
     * Where the speaker's sound is in the film, µs, the calibrated delay taken off (FR-5): null until locked (and while stalled or
     * re-locking), the held position while paused or dropped so that the player stays ready behind a question.
     */
    fun positionUs(): Long? = when (phase) {
        Phase.PAUSED, Phase.DROPPED -> frozenMs * 1000L
        Phase.OFF -> null
        else -> synchronized(clock) { clock.positionMsAt(tvNowMs()) }?.let { ((it - delayMs()) * 1000.0).toLong() }
    }

    /** The calibrated position, ms; null as [positionUs]. */
    fun positionMs(): Long? = positionUs()?.let { it / 1000L }

    fun delayUsed(): Int = delayMs()

    /** FR-6 — launch the receiver, LOAD [url] from [startMs] and lock after PLAYING. [playing] false loads the film paused (nothing starts the sound). */
    fun start(url: String, startMs: Long, sessionId: String, playing: Boolean = true) {
        stopJob()
        synchronized(clock) { clock.reset() }; rtts.clear(); seq = 0
        finished = false; stalledSince = -1.0; playingSeen = false; pongSeen = false; everLocked = false; loadAt = -1.0
        lastPosMs = startMs
        lastPongAt = tvNowMs()
        startedAt = tvNowMs()
        lastPing = Double.NEGATIVE_INFINITY
        frozenMs = startMs
        phase = if (playing) Phase.STARTING else Phase.PAUSED
        link.onSync { onFrame(it) }
        log("SOUND: launch on $speakerName, ${startMs} ms into the film, delay ${delayMs()} ms")
        job = scope.launch {
            if (!link.open()) return@launch unavailable(UnavailableReason.COULD_NOT_CONNECT)
            link.load(url, startMs / 1000.0, sessionId)
            loadAt = tvNowMs()
            log("SOUND: LOAD sent to $speakerName: $url")
            if (!playing) { link.sendSync { SyncMessage.Pause.encode() } }
            watch()
        }
    }

    /** Play after a pause: the speaker plays on and the lock is taken again from its fresh reports (FR-6). */
    fun play() {
        if (phase != Phase.PAUSED) return
        synchronized(clock) { clock.relock() }; stalledSince = -1.0
        phase = Phase.RUNNING
        log("SOUND: play, re-locking from ${frozenMs} ms")
        link.sendSync { SyncMessage.Play.encode() }
    }

    fun pause() {
        if (phase != Phase.RUNNING && phase != Phase.STARTING) return
        frozenMs = positionMs() ?: (lastPosMs - delayMs())
        phase = Phase.PAUSED
        synchronized(clock) { clock.relock() }
        log("SOUND: pause at ${frozenMs} ms")
        link.sendSync { SyncMessage.Pause.encode() }
    }

    /** A seek of the film to [ms]: the picture holds in its buffering state until the speaker has seeked and the lock is taken again. */
    fun seek(ms: Long) {
        if (phase == Phase.OFF || phase == Phase.DROPPED) return
        synchronized(clock) { clock.relock() }; stalledSince = -1.0
        frozenMs = ms; lastPosMs = ms
        finished = false
        if (phase == Phase.PAUSED) {
            log("SOUND: seek to $ms ms (paused)")
        } else {
            phase = Phase.RUNNING
            log("SOUND: seek to $ms ms, re-locking")
        }
        link.sendSync { SyncMessage.Seek(ms / 1000.0).encode() }
    }

    /**
     * FR-10 — a room is being added to (or removed from) the group the sound plays on: the receiver moves onto the group alive, and the link that closes
     * with it is followed by [follow], not given up on. The lock is kept meanwhile (FR-5's 30 s).
     */
    fun expectMove() {
        if (phase == Phase.OFF || phase == Phase.DROPPED) return
        moveUntil = tvNowMs() + timing.moveWindowMs
        log("SOUND: a move onto a group is expected on $speakerName for ${timing.moveWindowMs / 1000} s")
    }

    /**
     * FR-10 — the receiver now runs where [newLink] points (the group's record on the leader, or the speaker once the group is gone): launch or join it
     * there, keep this engine's clock (its lock stays for FR-5's hold, and the next reports re-lock it with no pause) and go on with the conversation.
     * It joins, never LOADs: the receiver moved alive and is playing.
     */
    fun follow(newLink: SoundLink) {
        if (phase == Phase.OFF || phase == Phase.DROPPED) { newLink.close(); return }
        stopJob()
        val old = link
        old.onSync(null)
        old.close()
        link = newLink
        newLink.onSync { onFrame(it) }
        moveUntil = -1.0
        lastPongAt = tvNowMs()
        lastPing = Double.NEGATIVE_INFINITY
        stalledSince = -1.0
        log("SOUND: following the receiver on $speakerName's group; the lock is held at ${positionMs() ?: lastPosMs} ms")
        job = scope.launch {
            val joined = kotlinx.coroutines.withTimeoutOrNull(timing.followMs) { newLink.open() } == true
            if (!joined) return@launch drop(DropReason.LOST, "could not follow the receiver onto the group")
            log("SOUND: joined the receiver on the group")
            watch()
        }
    }

    /** FR-10 — the host found no place the receiver went to: the loss is a drop after all (FR-7). */
    fun followFailed(why: String) {
        if (phase == Phase.OFF || phase == Phase.DROPPED) return
        moveUntil = -1.0
        drop(DropReason.LOST, why)
    }

    /** A restart on the same link (a track change, the next episode, a try again): this engine is done, the receiver is not told to stop. */
    fun detach() {
        stopJob()
        phase = Phase.OFF
        link.onSync(null)
    }

    /** End, close or off screen: `stop`, then the receiver closes (FR-6). Nothing lingers on the speaker. */
    fun stop(why: String) {
        if (phase == Phase.OFF) return
        log("SOUND: stop $speakerName ($why)")
        stopJob()
        phase = Phase.OFF
        link.sendSync { SyncMessage.Stop.encode() }
        link.onSync(null)
        link.stopApp()
    }

    // ── the speaker's volume (FR-8) ──

    private var level: Double? = null
    private var muted = false

    /** One 5 % step per press; a held key repeats the call. Returns the level the speaker was asked for, 0.0–1.0. */
    fun stepVolume(up: Boolean): Double {
        val now = (level ?: link.volumeLevel() ?: 0.5)
        val next = ((now * 20.0).roundToInt() + if (up) 1 else -1).coerceIn(0, 20) / 20.0
        level = next
        if (muted) { muted = false; link.setMuted(false) }
        link.setVolume(next)
        log("SOUND: volume ${(next * 100).roundToInt()}% on $speakerName")
        return next
    }

    fun toggleMute(): Boolean {
        muted = !muted
        link.setMuted(muted)
        log("SOUND: ${if (muted) "mute" else "unmute"} on $speakerName")
        return muted
    }

    /** The level the speaker is at, 0–100, for the player's one readout. */
    fun volumePercent(): Int = ((level ?: link.volumeLevel() ?: 0.0) * 100).roundToInt()
    fun isMuted(): Boolean = muted

    // ── the conversation ──

    private fun onFrame(text: String) {
        val m = SyncMessage.parse(text) ?: return
        val now = tvNowMs()
        when (m) {
            is SyncMessage.Pong -> {
                synchronized(clock) { clock.onPong(m, now) }
                rtts.addLast(now - m.t1 - (m.t3 - m.t2)); while (rtts.size > 40) rtts.removeFirst()
                pongSeen = true
                lastPongAt = now
            }
            is SyncMessage.Pos -> onPos(m)
            else -> {}
        }
    }

    private fun onPos(m: SyncMessage.Pos) {
        lastPosMs = (m.pos * 1000.0).toLong()
        when (m.state) {
            SyncState.PLAYING -> {
                if (!playingSeen) { playingSeen = true; log("SOUND: PLAYING on $speakerName at $lastPosMs ms, ${(tvNowMs() - startedAt).toLong()} ms after launch") }
                if (stalledSince >= 0) { stalledSince = -1.0; log("SOUND: $speakerName resumed after a stall") }
            }
            SyncState.BUFFERING -> if (phase == Phase.RUNNING || phase == Phase.STARTING) {
                if (stalledSince < 0) { stalledSince = tvNowMs(); log("SOUND: stall on $speakerName at $lastPosMs ms"); events(SoundEvent.Stalled) }
            }
            SyncState.FINISHED -> { finished = true; log("SOUND: $speakerName finished at $lastPosMs ms") }
            else -> {}
        }
        if (phase != Phase.RUNNING && phase != Phase.STARTING) return
        val took = synchronized(clock) { clock.onPos(m) }
        if (took) {
            val relock = everLocked
            everLocked = true
            phase = Phase.RUNNING
            val p = positionMs() ?: lastPosMs
            val (p50, p95) = rttPercentiles()
            log("SOUND: ${if (relock) "re-lock" else "lock"} on $speakerName at $p ms: offset ${"%.1f".format(clock.offsetMs ?: 0.0)} ms, rate ${"%.6f".format(clock.rate)}, RTT p50 ${"%.1f".format(p50)} / p95 ${"%.1f".format(p95)} ms, delay ${delayMs()} ms")
            events(SoundEvent.Locked(p, relock))
        }
    }

    private fun rttPercentiles(): Pair<Double, Double> {
        val s = rtts.sorted()
        if (s.isEmpty()) return 0.0 to 0.0
        return s[(s.size - 1) / 2] to s[((s.size - 1) * 0.95).toInt()]
    }

    /** The conversation's own loop: [tick] every [SoundTiming.tickMs] until the engine has nothing more to watch. */
    private suspend fun watch() {
        while (scope.isActive && tick()) delay(timing.tickMs)
    }

    private var lastPing = Double.NEGATIVE_INFINITY

    /**
     * One look: a ping when one is due (every 200 ms until locked, then 1 s), and what can have gone wrong — no pong, no PLAYING, a long
     * stall, a lost link, pings that stopped. False once the engine has ended (unavailable, dropped, stopped). A test drives this by hand.
     */
    internal fun tick(): Boolean {
        if (phase == Phase.OFF || phase == Phase.DROPPED) return false
        val now = tvNowMs()
        val locked = synchronized(clock) { clock.isLocked(now) }
        if (now - lastPing >= (if (locked) timing.pingLockedMs else timing.pingUntilLockedMs)) {
            lastPing = now
            link.sendSync { SyncMessage.Ping(seq++, tvNowMs()).encode() }
        }
        link.lost()?.let { loss ->
            if (moveUntil >= 0 && now <= moveUntil) {
                // FR-10 — the receiver moved onto the group: this link is done and the host finds the new one. Nothing is told to the speaker.
                moveUntil = -1.0
                log("SOUND: the link to $speakerName closed (${loss.reason}) inside a move; looking for the group")
                stopJob(self = true)
                events(SoundEvent.Moved)
                return false
            }
            val why = if (loss.appGone) (if (loss.reason.contains("replaced", true)) DropReason.SPEAKER_TAKEN else DropReason.RECEIVER_STOPPED) else DropReason.LOST
            drop(why, loss.reason); return false
        }
        if (!everLocked && phase != Phase.PAUSED) {
            if (!pongSeen && loadAt >= 0 && now - loadAt > timing.oldReceiverMs) { unavailable(UnavailableReason.OLD_RECEIVER); return false }
            if (!playingSeen && now - startedAt > timing.notPlayingMs) { unavailable(UnavailableReason.NOT_PLAYING); return false }
            if (playingSeen && now - startedAt > timing.notPlayingMs + timing.lockGraceMs) { unavailable(UnavailableReason.NOT_PLAYING); return false }
        } else if (phase == Phase.RUNNING) {
            if (stalledSince >= 0 && now - stalledSince > timing.stallDropMs) { drop(DropReason.STALL, "BUFFERING for ${((now - stalledSince) / 1000).toInt()} s"); return false }
            if (now - lastPongAt > timing.pingsStoppedMs) { drop(DropReason.PINGS_STOPPED, ""); return false }
        }
        return true
    }

    private fun unavailable(r: UnavailableReason) {
        log("SOUND: $speakerName is not available: ${r.word}")
        stopJob(self = true)
        phase = Phase.OFF
        link.onSync(null)
        link.stopApp()
        events(SoundEvent.Unavailable(r))
    }

    private fun drop(r: DropReason, detail: String) {
        val at = positionMs() ?: (lastPosMs - delayMs())
        frozenMs = at
        phase = Phase.DROPPED
        log("SOUND: drop on $speakerName at $at ms: ${r.word}${if (detail.isNotBlank()) " ($detail)" else ""}")
        link.onSync(null)
        link.stopApp()
        events(SoundEvent.Dropped(r, at))
    }

    private fun stopJob(self: Boolean = false) { if (!self) job?.cancel(); job = null }
}
