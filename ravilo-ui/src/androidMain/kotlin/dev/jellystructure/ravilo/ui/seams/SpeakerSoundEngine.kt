package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.CastSyncClock
import dev.jellystructure.shared.tv.EndGapReader
import dev.jellystructure.shared.tv.EndReports
import dev.jellystructure.shared.tv.SyncMessage
import dev.jellystructure.shared.tv.SyncSelfCheck
import dev.jellystructure.shared.tv.SyncState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** DEB-8494 (FR-7) — why a speaker was given up on mid-film. The word is what the log prints. */
internal enum class DropReason(val word: String, val cause: String) {
    STALL("stalled over 10 s", "stall"),
    LOST("the connection closed", "link_lost"),
    RECEIVER_STOPPED("the receiver stopped", "receiver_stopped"),
    SPEAKER_TAKEN("another app took the speaker", "speaker_taken"),
    PINGS_STOPPED("no answer for 30 s", "pings_stopped"),
    /** FR-10 — the receiver moved onto a group (or off one) and the TV could not find it there. */
    FOLLOW_FAILED("the receiver could not be followed", "follow_failed"),
    /** DEB-11488 (FR-27) — the speaker said FINISHED while the film stood more than 30 s before the end of the sound. */
    ENDED_EARLY("the speaker finished before the end", "ended_early"),
    /** DEB-11488 (FR-27) — the speaker answers pings and reports no position for 12 s. */
    NO_POSITION("no position for 12 s while pings answer", "no_position"),
    /** DEB-11488 (FR-27) — PLAYING reports whose position stood still for 12 s. */
    POSITION_FROZEN("the position stood still for 12 s", "position_frozen"),
}

/** DEB-8494 (FR-2, FR-12) — why a start never got going. The film then plays on with the TV's own sound. */
internal enum class UnavailableReason(val word: String, val cause: SoundFailureCause) {
    COULD_NOT_CONNECT("could not launch the receiver", SoundFailureCause.LAUNCH_FAILED),
    OLD_RECEIVER("the receiver did not answer ping within 3 s (an old receiver)", SoundFailureCause.NO_PONG),
    NOT_PLAYING("not PLAYING within 8 s", SoundFailureCause.NOT_PLAYING),
    /** DEB-10906 (FR-20) — the speaker said PLAYING and the TV took no lock from its reports in the grace after it. */
    NO_LOCK("PLAYING, but no lock in the grace after it", SoundFailureCause.NO_LOCK),
}

/**
 * DEB-10906 (FR-21) — how far a start got: the last step reached (`launch`, `load`, `pong`, `playing`, `lock`) and the ms from the launch to each. A step that was not
 * reached is null. [atMs] is the ms from the launch to [step] itself.
 */
internal data class SoundSteps(val step: String, val atMs: Long, val loadMs: Long?, val pongMs: Long?, val playingMs: Long?, val lockMs: Long?)

internal sealed interface SoundEvent {
    /** The speaker's position has a lock: the picture releases at [positionMs] (the calibrated one). */
    data class Locked(val positionMs: Long, val relock: Boolean) : SoundEvent
    /** The speaker reports BUFFERING: the picture holds with it. */
    data object Stalled : SoundEvent
    data class Dropped(val reason: DropReason, val positionMs: Long, val detail: String = "") : SoundEvent
    /** DEB-8494 (FR-10) — the link closed inside the window of a move onto (or off) a group: the receiver is somewhere else now, and the host finds it. The engine holds its lock. */
    data object Moved : SoundEvent
    data class Unavailable(val reason: UnavailableReason) : SoundEvent
    /** FR-19 — the speaker said its stream played to the end: all of the film's sound has left its queue. */
    data object Finished : SoundEvent
    /** FR-8 (am. 2026-12-24, DEB-10446) — the speaker's level or mute moved with no key from this TV: what the TV shows of it follows. */
    data object VolumeChanged : SoundEvent
    /** DEB-11351 (FR-24) — the speaker was paused from outside the TV: the film pauses at [positionMs] (the speaker's place less the delay). The engine is paused already. */
    data class PausedElsewhere(val positionMs: Long) : SoundEvent
    /** DEB-11351 (FR-24) — the speaker was played from outside the TV: the film plays on from [positionMs]. The engine is running again, with no lock yet. */
    data class PlayedElsewhere(val positionMs: Long) : SoundEvent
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
    /** The level in the speaker's last status, 0.0–1.0; null when it has sent none. */
    fun volumeLevel(): Double?
    /** The mute flag in the speaker's last status; null when the link does not say. */
    fun volumeMuted(): Boolean? = null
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
    /** FR-2, FR-12 — the launch (connect, ask, LAUNCH, join) has this long from the start; a speaker still ending its last receiver can leave it hanging. */
    val openMs: Long = 8_000L,
    /** DEB-10906 (FR-22) — a launch that fails (no connection, or not launched) is tried once more after this long; both tries have [openMs]. */
    val openRetryMs: Long = 500L,
    val lockGraceMs: Long = 4_000L,
    val stallDropMs: Long = 10_000L,
    val tickMs: Long = 100L,
    /** FR-5 — the lock is kept this long with no pong; after it FR-7 applies. */
    val pingsStoppedMs: Long = 30_000L,
    /** FR-10 — a group's room added or removed: a link that closes this soon after is the receiver moving, not a drop. */
    val moveWindowMs: Long = 30_000L,
    /** FR-10 — the new link has this long to launch-or-join the receiver and answer. */
    val followMs: Long = 15_000L,
    /** FR-18 — a `SOUND: sync` line this long after each lock (what the lock itself was worth), then one every [syncEveryMs]. */
    val syncAfterLockMs: Long = 10_000L,
    val syncEveryMs: Long = 60_000L,
    /** FR-19 — at the film's end the sound is not stopped before the speaker's FINISHED, for this long at most. */
    val endWaitMs: Long = 1_000L,
    /** FR-8 (am. 2026-12-24) — a level or a mute this TV asked for stands in for the speaker's own this long at most, while the speaker's report of it is on its way. */
    val volumeEchoMs: Long = 2_000L,
    /** FR-6 (am. 2026-12-24, DEB-10590) — a speaker that still says PLAYING this long under the film's pause is paused again; less is a report on its way, or a LOAD's moment of play. */
    val pauseTakesMs: Long = 500L,
    /** FR-24 (DEB-11351) — a PAUSED report with no FINISHED after it this long is a pause made elsewhere, not the stream's end (DEB-9924: its PAUSED comes just before FINISHED). */
    val pausedElsewhereMs: Long = 500L,
    /** DEB-11488 (FR-27) — a FINISHED while the film stands more than this before the sound's end is a drop (DEB-9924's end rule holds inside it). */
    val endedEarlyMs: Long = 30_000L,
    /** DEB-11488 (FR-27) — no PLAYING position for this long while pongs answer is a stall; [stallDropMs] more is a drop. */
    val noPositionMs: Long = 2_000L,
    /** DEB-11488 (FR-27) — a pong this much after the last position says the link lives on: positions and pongs that stopped together are FR-5's. */
    val pongAfterPositionMs: Long = 500L,
    /** DEB-11488 (FR-27) — PLAYING reports whose position moves less than [frozenMoveMs] over [frozenMs] of the receiver's time are a stall. */
    val frozenMs: Long = 2_000L,
    val frozenMoveMs: Long = 500L,
)

/**
 * DEB-11488 (FR-27) — a speaker that says PLAYING and does not move: the first PLAYING report since the position last moved by [moveMs],
 * and whether a later one comes [standMs] of the receiver's time after it with the position still inside that distance. Any report that
 * is not PLAYING starts it again.
 */
internal class StandingPosition(private val standMs: Double, private val moveSec: Double) {
    private var refPos = Double.NaN
    private var refRx = 0.0

    /** A PLAYING report at [pos] seconds, receiver time [rx] ms: true while the position has stood still for [standMs]. */
    fun onPlaying(pos: Double, rx: Double): Boolean {
        if (refPos.isNaN() || abs(pos - refPos) >= moveSec) { refPos = pos; refRx = rx; return false }
        return rx - refRx >= standMs
    }

    fun reset() { refPos = Double.NaN }
}

/**
 * DEB-8494 (FR-5, FR-6, FR-7, FR-12, FR-13) — the TV's end of a film's sound on one speaker: the receiver on it, the ping/`pos`
 * conversation, the lock, and what a stall or a drop is. It does not touch the player: [positionUs] is what the picture follows
 * (null until there is a lock, which keeps the player in its normal buffering state), and [events] says what happened.
 *
 * Every call but [positionUs] and [frameReleased] is made from one thread (the host's); those two come from ExoPlayer's playback
 * thread. The sync sink runs on the reader loop. State shared across them is `@Volatile` or guarded by [clock].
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
    /** FR-18 — the video frames the player has dropped so far; a count that starts again (a new decoder) is read as one. */
    private val droppedFrames: () -> Long = { 0L },
    /** FR-18 — the display's refresh period, ms, for the sync line; 0 when it is not known. */
    private val vsyncMs: () -> Double = { 0.0 },
    /** FR-19 — the speaker's model as its own record names it, for the end gap's line; null when the record has none. */
    private val speakerModel: String? = null,
    /** DEB-11488 (FR-27) — the sound's length ([dev.jellystructure.shared.tv.SoundStream.durationMs]); a FINISHED well before it is not the end. Null = not known, as before. */
    private val soundDurationMs: Long? = null,
) {
    private enum class Phase { OFF, STARTING, RUNNING, PAUSED, DROPPED }

    private val clock = CastSyncClock()
    /** FR-18 — guarded by [clock], like the clock. */
    private val check = SyncSelfCheck()
    /** FR-19 — guarded by [clock], like the clock. */
    private val endGap = EndGapReader()
    /** FR-19 — the last reports the speaker sent, for the line at its FINISHED; guarded by [clock] too. */
    private val endReports = EndReports()
    private val rtts = ArrayDeque<Double>()
    private var seq = 0
    private var job: Job? = null

    @Volatile private var phase = Phase.OFF
    /** The film position the picture holds at in [Phase.PAUSED] and [Phase.DROPPED], ms: the calibrated one, as [positionUs] answers it. */
    @Volatile private var frozenMs = 0L
    @Volatile private var finished = false
    @Volatile private var stalledSince = -1.0
    /**
     * FR-2 (am. 2026-12-24, DEB-10541) — when the speaker was last asked to play with no lock yet: the launch, or the play that ended a pause the
     * sound waited under. The 8 s to PLAYING and the lock's grace count from here, so a pause's own time is never the speaker's.
     */
    @Volatile private var playAskedAt = 0.0
    @Volatile private var playAskedBy = "launch"
    @Volatile private var playingSeen = false
    /**
     * FR-6 (am. 2026-12-24, DEB-10590) — when this TV last asked the speaker to pause, and the TV time of the first report in which the speaker
     * said PLAYING under the film's pause since it last said anything else (negative = it has not).
     */
    @Volatile private var pauseAskedAt = 0.0
    @Volatile private var playsUnderPauseSince = -1.0
    /**
     * FR-24 (DEB-11351) — the speaker has reported PLAYING since the TV last asked it to play (or since the sound started): a PAUSED report counts as a
     * pause made elsewhere only after this. [pausedSince] is the TV time of the first of the PAUSED reports in a row that a [tick] weighs (negative = none).
     * [speakerTookPause] is true when the film's pause is one the speaker has taken (or made): a PLAYING under it is a play made elsewhere.
     */
    @Volatile private var playingReported = false
    @Volatile private var pausedSince = -1.0
    @Volatile private var speakerTookPause = false
    /** A play and [holdAgain]'s pause come from two threads: the phase and the message that goes with it are one step. */
    private val transport = Any()
    @Volatile private var loadAt = -1.0
    /** DEB-10906 (FR-21) — the TV time of the launch, and of the first pong, first PLAYING and first lock of this start; negative = not yet. */
    @Volatile private var launchedAt = -1.0
    @Volatile private var firstPongAt = -1.0
    @Volatile private var firstPlayingAt = -1.0
    @Volatile private var firstLockAt = -1.0
    @Volatile private var pongSeen = false
    @Volatile private var everLocked = false
    @Volatile private var lastPosMs = 0L
    /** DEB-11488 (FR-27) — the place of the last report that was not a FINISHED (its position is 0), ms: where the speaker had got to. */
    @Volatile private var lastPlayedMs = 0L
    /** The TV time of the last PLAYING position, and whether one is expected (the speaker has played since the last pause, stall or end). */
    @Volatile private var lastPlayingPosAt = 0.0
    @Volatile private var expectPositions = false
    @Volatile private var stallCause = DropReason.STALL
    private val standing = StandingPosition(timing.frozenMs.toDouble(), timing.frozenMoveMs / 1000.0)
    @Volatile private var lastPongAt = 0.0
    /** FR-10 — until this TV time a closed link is a move onto a group (or off one), not a drop; negative = no move expected. */
    @Volatile private var moveUntil = -1.0
    /** FR-18 — the lock whose `SOUND: sync` line the next [tick] writes ("lock" or "re-lock"), and when the next timed line is due. */
    @Volatile private var lockLine: String? = null
    @Volatile private var nextSyncAt = Double.POSITIVE_INFINITY
    @Volatile private var afterLock = false
    @Volatile private var droppedSeen = 0L
    /** Debug builds (FR-18) — until this TV time every sync message from the speaker is ignored: a speaker that went silent. */
    @Volatile private var deafUntil = -1.0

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

    /** DEB-10906 (FR-21) — how far this start got, as it is now: for the report of a failure, and of the lock that ends the start. */
    fun steps(): SoundSteps {
        val t0 = launchedAt.takeIf { it >= 0 } ?: tvNowMs()
        fun at(x: Double): Long? = if (x < 0) null else (x - t0).toLong().coerceAtLeast(0L)
        val load = at(loadAt); val pong = at(firstPongAt); val playing = at(firstPlayingAt); val lock = at(firstLockAt)
        // The steps come in order on a start that goes well; one that went another way (a PLAYING before a pong) is named by the latest it reached.
        val last = listOf("lock" to lock, "playing" to playing, "pong" to pong, "load" to load).firstOrNull { it.second != null }
        return SoundSteps(last?.first ?: "launch", last?.second ?: ((tvNowMs() - t0).toLong().coerceAtLeast(0L)), load, pong, playing, lock)
    }

    /**
     * FR-18 — the player is about to release the frame of [filmMs], and the display shows it at [shownTvMs] (the TV's clock). It is
     * measured against the speaker's clock as that clock is now: the estimate the picture is being timed by.
     */
    fun frameReleased(filmMs: Double, shownTvMs: Double) {
        if (phase != Phase.RUNNING && phase != Phase.STARTING) return
        if (finished) return   // the speaker played to its end: the last frames are the player's own clock's
        val delay = delayMs()
        synchronized(clock) {
            val at = clock.positionMsAt(shownTvMs)
            if (at == null) check.unlockedFrame() else check.frame(clock.run, shownTvMs, at, (at - delay) - filmMs)
        }
    }

    /** Debug builds (FR-18) — a silent speaker loss with no hands: every sync message from the speaker is ignored for [seconds]. */
    fun debugIgnoreSync(seconds: Int) {
        if (phase == Phase.OFF || phase == Phase.DROPPED) return
        deafUntil = tvNowMs() + seconds * 1000.0
        log("SOUND: debug link drop: ignoring $speakerName's sync messages for $seconds s")
    }

    /** FR-6 — launch the receiver, LOAD [url] from [startMs] and lock after PLAYING. [playing] false loads the film paused (nothing starts the sound). */
    fun start(url: String, startMs: Long, sessionId: String, playing: Boolean = true) {
        stopJob()
        synchronized(clock) { clock.reset(); check.take(); endGap.reset(); endReports.reset() }; synchronized(rtts) { rtts.clear() }; seq = 0
        lockLine = null; nextSyncAt = Double.POSITIVE_INFINITY; afterLock = false; deafUntil = -1.0
        droppedSeen = droppedFrames()
        finished = false; stalledSince = -1.0; playingSeen = false; pongSeen = false; everLocked = false; loadAt = -1.0
        playingReported = false; pausedSince = -1.0; speakerTookPause = false
        launchedAt = tvNowMs(); firstPongAt = -1.0; firstPlayingAt = -1.0; firstLockAt = -1.0
        lastPosMs = startMs; lastPlayedMs = startMs
        lastPongAt = tvNowMs()
        lastPlayingPosAt = tvNowMs(); expectPositions = false; stallCause = DropReason.STALL; standing.reset()
        playAskedAt = tvNowMs(); playAskedBy = "launch"
        pauseAskedAt = tvNowMs(); playsUnderPauseSince = -1.0
        lastPing = Double.NEGATIVE_INFINITY
        frozenMs = startMs
        phase = if (playing) Phase.STARTING else Phase.PAUSED
        link.onSync { onFrame(it) }
        log("SOUND: launch on $speakerName, ${startMs} ms into the film, delay ${delayMs()} ms")
        job = scope.launch {
            // The watchdog in [tick] only runs once the link is open, so a launch that never answers is bounded here.
            // DEB-10906 (FR-22) — a launch that fails is tried once more: the speaker may still be ending the receiver of its last film, or the first connection was a refused one.
            var opened = false
            for (attempt in 1..2) {
                if (attempt > 1) { log("SOUND: launch on $speakerName (try 2) after ${timing.openRetryMs} ms"); delay(timing.openRetryMs) }
                opened = kotlinx.coroutines.withTimeoutOrNull(timing.openMs) { link.open() } == true
                if (opened) break
                log("SOUND: launch on $speakerName did not open (try $attempt, ${(tvNowMs() - launchedAt).toLong()} ms in)")
            }
            if (!opened) return@launch unavailable(UnavailableReason.COULD_NOT_CONNECT)
            link.load(url, startMs / 1000.0, sessionId)
            loadAt = tvNowMs()
            log("SOUND: LOAD sent to $speakerName: $url")
            // The phase as it is now, not as it was asked for: a play or a pause made while the link opened has already moved it (DEB-10445), and
            // a LOAD plays by itself.
            if (phase == Phase.PAUSED) { pauseAskedAt = tvNowMs(); link.sendSync { SyncMessage.Pause.encode() } }
            watch()
        }
    }

    /** Play after a pause: the speaker plays on and the lock is taken again from its fresh reports (FR-6). */
    fun play() {
        if (phase != Phase.PAUSED) return
        synchronized(clock) { clock.relock(); endGap.reset() }; stalledSince = -1.0
        // No lock yet (the sound started paused, or was paused before its first one): this play is what asks the speaker to play, and its 8 s
        // start here (DEB-10541). A PLAYING from before the pause, a LOAD's own moment of play, is not this play's.
        if (!everLocked) { playingSeen = false; playAskedAt = tvNowMs(); playAskedBy = "play" }
        log("SOUND: play, re-locking from ${frozenMs} ms")
        standing.reset(); lastPlayingPosAt = tvNowMs(); expectPositions = true
        playingReported = false; pausedSince = -1.0; speakerTookPause = false
        synchronized(transport) {
            phase = Phase.RUNNING
            link.sendSync { SyncMessage.Play.encode() }
        }
    }

    fun pause() {
        if (phase != Phase.RUNNING && phase != Phase.STARTING) return
        frozenMs = positionMs() ?: (lastPosMs - delayMs())
        phase = Phase.PAUSED
        synchronized(clock) { clock.relock(); endGap.reset() }
        pauseAskedAt = tvNowMs(); playsUnderPauseSince = -1.0
        pausedSince = -1.0; speakerTookPause = false
        expectPositions = false; standing.reset()
        log("SOUND: pause at ${frozenMs} ms")
        link.sendSync { SyncMessage.Pause.encode() }
    }

    /** A seek of the film to [ms]: the picture holds in its buffering state until the speaker has seeked and the lock is taken again. */
    fun seek(ms: Long) {
        if (phase == Phase.OFF || phase == Phase.DROPPED) return
        synchronized(clock) { clock.relock(); endGap.reset() }; stalledSince = -1.0
        frozenMs = ms; lastPosMs = ms; lastPlayedMs = ms
        standing.reset()
        finished = false
        if (phase == Phase.PAUSED) {
            log("SOUND: seek to $ms ms (paused)")
        } else {
            phase = Phase.RUNNING
            lastPlayingPosAt = tvNowMs(); expectPositions = true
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
        synchronized(volumeLock) { askedLevel = null; askedMuted = null; ownLevel = null; seenVolume = null }   // the group's volume is its own
        moveUntil = -1.0
        lastPongAt = tvNowMs()
        lastPlayingPosAt = tvNowMs(); standing.reset()   // the new link has its own 2 s to report a position
        lastPing = Double.NEGATIVE_INFINITY
        stalledSince = -1.0
        log("SOUND: following the receiver on $speakerName's group; the lock is held at ${positionMs() ?: lastPosMs} ms")
        job = scope.launch {
            val joined = kotlinx.coroutines.withTimeoutOrNull(timing.followMs) { newLink.open() } == true
            if (!joined) return@launch drop(DropReason.FOLLOW_FAILED, "could not follow the receiver onto the group")
            log("SOUND: joined the receiver on the group")
            watch()
        }
    }

    /** FR-10 — the host found no place the receiver went to: the loss is a drop after all (FR-7). */
    fun followFailed(why: String) {
        if (phase == Phase.OFF || phase == Phase.DROPPED) return
        moveUntil = -1.0
        drop(DropReason.FOLLOW_FAILED, why)
    }

    /** A restart on the same link (a track change, the next episode, a try again): this engine is done, the receiver is not told to stop. */
    fun detach() {
        endLine()
        stopJob()
        phase = Phase.OFF
        link.onSync(null)
    }

    /** End, close or off screen: `stop`, then the receiver closes (FR-6). Nothing lingers on the speaker. */
    fun stop(why: String) {
        if (phase == Phase.OFF) return
        log("SOUND: stop $speakerName ($why)")
        endLine()
        stopJob()
        phase = Phase.OFF
        link.sendSync { SyncMessage.Stop.encode() }
        link.onSync(null)
        link.stopApp()
    }

    // ── the speaker's volume (FR-8) ──

    private val volumeLock = Any()
    /** What this TV last asked the speaker for, standing in for the speaker's own until the speaker reports it ([SoundTiming.volumeEchoMs] at most). */
    private var askedLevel: Double? = null
    private var askedLevelAt = 0.0
    private var askedMuted: Boolean? = null
    private var askedMutedAt = 0.0
    /** The last level this TV asked for, for the key's log line alone. */
    private var ownLevel: Double? = null
    /** What [tick] last saw of the speaker's volume, to tell a change made elsewhere. */
    private var seenVolume: SeenVolume? = null

    private data class SeenVolume(val percent: Int, val muted: Boolean)

    /**
     * FR-8 (am. 2026-12-24, DEB-10446) — the level the speaker is at: its own last report. A level this TV asked for stands in until the
     * speaker has reported it, so a held key counts every step. Null when neither is known. Called under [volumeLock].
     */
    private fun levelNow(): Double? {
        val said = link.volumeLevel()
        val asked = askedLevel ?: return said
        if (said == null) return asked
        if (abs(said - asked) < SAME_LEVEL || tvNowMs() - askedLevelAt >= timing.volumeEchoMs) { askedLevel = null; return said }
        return asked
    }

    /** The speaker's own mute flag, as [levelNow] is its level; a link that does not say leaves it this TV's own. */
    private fun mutedNow(): Boolean {
        val said = link.volumeMuted()
        val asked = askedMuted ?: return said ?: false
        if (said == null) return asked
        if (said == asked || tvNowMs() - askedMutedAt >= timing.volumeEchoMs) { askedMuted = null; return said }
        return asked
    }

    private fun percent(level: Double?) = ((level ?: 0.0) * 100).roundToInt()

    private fun askMuted(muted: Boolean) { askedMuted = muted; askedMutedAt = tvNowMs(); link.setMuted(muted) }

    /** One 5 % step per press from the level the speaker is at; a held key repeats the call. Returns the level the speaker was asked for, 0.0–1.0. */
    fun stepVolume(up: Boolean): Double = synchronized(volumeLock) {
        val from = levelNow()
        val next = (((from ?: 0.5) * 20.0).roundToInt() + if (up) 1 else -1).coerceIn(0, 20) / 20.0
        val notOurs = from != null && ownLevel?.let { abs(it - from) < SAME_LEVEL } != true
        if (mutedNow()) askMuted(false)
        askedLevel = next; askedLevelAt = tvNowMs(); ownLevel = next
        link.setVolume(next)
        seenVolume = SeenVolume(percent(next), false)
        log("SOUND: volume ${percent(next)}% on $speakerName" + if (notOurs) " (the speaker was at ${percent(from)}%)" else "")
        next
    }

    fun toggleMute(): Boolean = synchronized(volumeLock) {
        val muted = !mutedNow()
        askMuted(muted)
        seenVolume = SeenVolume(percent(levelNow()), muted)
        log("SOUND: ${if (muted) "mute" else "unmute"} on $speakerName")
        muted
    }

    /** The level the speaker is at, 0–100, for the player's one readout. */
    fun volumePercent(): Int = synchronized(volumeLock) { percent(levelNow()) }
    fun isMuted(): Boolean = synchronized(volumeLock) { mutedNow() }

    /** FR-8 (am. 2026-12-24) — the level or the mute is not what [tick] last saw, and no key of this TV's moved it: the host is told. */
    private fun watchVolume() {
        val changed = synchronized(volumeLock) {
            val now = SeenVolume(percent(levelNow()), mutedNow())
            val before = seenVolume
            seenVolume = now
            if (before != null && before != now) log("SOUND: $speakerName is at ${now.percent}%${if (now.muted) ", muted" else ""} (changed elsewhere)")
            before != now
        }
        if (changed) events(SoundEvent.VolumeChanged)
    }

    private companion object {
        /** Two levels closer than this are one: a speaker reports the level it was asked for as a 32-bit float. */
        const val SAME_LEVEL = 0.005
    }

    // ── the conversation ──

    private fun onFrame(text: String) {
        val m = SyncMessage.parse(text) ?: return
        val now = tvNowMs()
        if (now < deafUntil) return
        when (m) {
            is SyncMessage.Pong -> {
                synchronized(clock) { clock.onPong(m, now) }
                synchronized(rtts) { rtts.addLast(now - m.t1 - (m.t3 - m.t2)); while (rtts.size > 40) rtts.removeFirst() }
                if (firstPongAt < 0) firstPongAt = now
                pongSeen = true
                lastPongAt = now
            }
            is SyncMessage.Pos -> onPos(m)
            else -> {}
        }
    }

    /** The picture holds from here (the lock is given up) and the host is told; [cause] is what the drop is called if the stall lasts [SoundTiming.stallDropMs]. */
    private fun stall(cause: DropReason) {
        stalledSince = tvNowMs(); stallCause = cause
        events(SoundEvent.Stalled)
    }

    /** FR-27 — how far before the sound's end the film stands, ms, when a FINISHED just now comes more than [SoundTiming.endedEarlyMs] before it; else null. */
    private fun endedEarlyBy(): Long? {
        val duration = soundDurationMs ?: return null
        if (phase != Phase.RUNNING && phase != Phase.STARTING) return null
        return (duration - lastPlayedMs).takeIf { it > timing.endedEarlyMs }
    }

    private fun onPos(m: SyncMessage.Pos) {
        lastPosMs = (m.pos * 1000.0).toLong()
        if (m.state != SyncState.FINISHED) lastPlayedMs = lastPosMs
        val last = synchronized(clock) { endReports.onPos(m) }
        // FR-27 — only PLAYING can stand still, and only a PLAYING one is a position the picture is timed by.
        val standsStill = if (m.state == SyncState.PLAYING) standing.onPlaying(m.pos, m.rx) else { standing.reset(); false }
        when (m.state) {
            SyncState.PLAYING -> {
                pausedSince = -1.0; playingReported = true
                lastPlayingPosAt = tvNowMs(); expectPositions = true
                if (firstPlayingAt < 0) firstPlayingAt = tvNowMs()
                if (!playingSeen) { playingSeen = true; log("SOUND: PLAYING on $speakerName at $lastPosMs ms, ${(tvNowMs() - playAskedAt).toLong()} ms after $playAskedBy") }
                if (standsStill) {
                    // FR-27 — a position that stands still is a stall: the picture holds with no lock, and 10 s of it is a drop.
                    if (phase == Phase.RUNNING && stalledSince < 0) { stall(DropReason.POSITION_FROZEN); log("SOUND: $speakerName's position stands at $lastPosMs ms; stall") }
                    if (phase == Phase.RUNNING) { synchronized(clock) { clock.relock(); endGap.reset() }; return }
                } else if (stalledSince >= 0) { stalledSince = -1.0; log("SOUND: $speakerName resumed after a stall") }
            }
            SyncState.BUFFERING -> if (phase == Phase.RUNNING || phase == Phase.STARTING) {
                pausedSince = -1.0; expectPositions = false
                if (stalledSince < 0) { stall(DropReason.STALL); log("SOUND: stall on $speakerName at $lastPosMs ms") }
            }
            SyncState.PAUSED -> { expectPositions = false; if ((phase == Phase.RUNNING || phase == Phase.STARTING) && playingReported && pausedSince < 0) pausedSince = tvNowMs() }
            SyncState.FINISHED -> {
                pausedSince = -1.0; expectPositions = false
                val early = endedEarlyBy()
                if (early == null) { finished = true; log("SOUND: $speakerName finished at ${(m.pos * 1000.0).toLong()} ms"); events(SoundEvent.Finished) }
                else {
                    // FR-27 — the speaker's end is not the film's: the picture never runs on by itself, muted. The film pauses where the speaker had got to, and the TV asks.
                    log("SOUND: $speakerName finished at $lastPlayedMs ms, $early ms before the end; drop (ended_early)")
                    last?.let { reports -> log("SOUND: end reports on $speakerName: " + reports.joinToString(", ") { "${it.state} ${ms(it.posMs)} ms at ${ms(it.atMs)} ms" }) }
                    drop(DropReason.ENDED_EARLY, "$early ms before the end", at = (lastPlayedMs - delayMs()).coerceAtLeast(0L))
                    return
                }
            }
            else -> {}
        }
        // FR-19 — what the speaker reported on its way to FINISHED, each against FINISHED's own time on the receiver's clock.
        last?.let { reports -> log("SOUND: end reports on $speakerName: " + reports.joinToString(", ") { "${it.state} ${ms(it.posMs)} ms at ${ms(it.atMs)} ms" }) }
        if (phase == Phase.PAUSED) holdAgain(m)
        if (phase != Phase.RUNNING && phase != Phase.STARTING) return
        var end: EndGapReader.End? = null
        val took = synchronized(clock) {
            val took = clock.onPos(m)
            // FR-18 — every report the clock placed on the TV's time is one the minute's hindsight line goes through.
            val off = clock.offsetMs
            if (m.state == SyncState.PLAYING && off != null) check.report(clock.run, m.rx - off, m.pos * 1000.0)
            end = endGap.onPos(m, clock.rate, clock.isLocked(tvNowMs()))
            took
        }
        end?.let(::endGapLine)
        if (took) {
            val relock = everLocked
            if (firstLockAt < 0) firstLockAt = tvNowMs()
            everLocked = true
            phase = Phase.RUNNING
            val p = positionMs() ?: lastPosMs
            val (p50, p95) = rttPercentiles()
            val word = if (relock) "re-lock" else "lock"
            log("SOUND: $word on $speakerName at $p ms: offset ${ms(clock.offsetMs ?: 0.0)} ms, rate ${rate(clock.rate)}, RTT p50 ${ms(p50)} / p95 ${ms(p95)} ms, delay ${delayMs()} ms")
            lockLine = word
            events(SoundEvent.Locked(p, relock))
        }
    }

    /**
     * FR-6 (am. 2026-12-24, DEB-10590) — the film is paused and the speaker says it plays: its LOAD played by itself, or something else started
     * it. A report can be on its way from before the pause reached the speaker, and a LOAD may play for a moment before its pause takes, so a
     * speaker is left [SoundTiming.pauseTakesMs] of it. One that plays on is paused again and put back at the film's place, and the play
     * finds it where the picture is.
     */
    private fun holdAgain(m: SyncMessage.Pos) {
        val now = tvNowMs()
        // When the speaker made the report, on the TV's clock; its arrival until the clocks are matched.
        val made = synchronized(clock) { clock.offsetMs }?.let { m.rx - it } ?: now
        if (m.state != SyncState.PLAYING) {
            playsUnderPauseSince = -1.0
            // FR-24 — a sound that had locked, and says PAUSED after the TV's pause: the speaker took it, so its next PLAYING is a play made elsewhere.
            if (m.state == SyncState.PAUSED && everLocked && made >= pauseAskedAt) speakerTookPause = true
            return
        }
        if (playsUnderPauseSince < 0) playsUnderPauseSince = made
        if (made - maxOf(playsUnderPauseSince, pauseAskedAt) < timing.pauseTakesMs) return
        synchronized(transport) {
            if (phase != Phase.PAUSED) return
            if (speakerTookPause) return playedElsewhere(now)
            val back = (frozenMs + delayMs()).coerceAtLeast(0L)
            pauseAskedAt = now   // and again this long after, if it plays on
            log("SOUND: $speakerName plays under the pause, at $lastPosMs ms; paused again and put back at $back ms")
            link.sendSync { SyncMessage.Pause.encode() }
            link.sendSync { SyncMessage.Seek(back / 1000.0).encode() }
        }
    }

    /**
     * FR-24 (DEB-11351) — the speaker says PAUSED, with no FINISHED behind it, and the TV never asked it to: Android's Cast controls, Google Home, a voice
     * command. The film pauses where the speaker stopped, as the remote's pause would: this engine is paused here and the host pauses the player.
     */
    private fun pausedElsewhere(now: Double) {
        val reported = lastPosMs
        val place: Long
        synchronized(transport) {
            if ((phase != Phase.RUNNING && phase != Phase.STARTING) || finished || pausedSince < 0 || now - pausedSince < timing.pausedElsewhereMs) return
            place = (reported - delayMs()).coerceAtLeast(0L)
            frozenMs = place
            phase = Phase.PAUSED
            pausedSince = -1.0; stalledSince = -1.0; playsUnderPauseSince = -1.0
            speakerTookPause = true; expectPositions = false
            pauseAskedAt = now
            synchronized(clock) { clock.relock(); endGap.reset() }
        }
        log("SOUND: $speakerName paused elsewhere at $reported ms; the film pauses at $place ms")
        events(SoundEvent.PausedElsewhere(place))
    }

    /** FR-24 (DEB-11351) — the speaker plays from outside the TV under a pause it took: the film plays on, and the lock is taken again from the reports. Under [transport]. */
    private fun playedElsewhere(now: Double) {
        val reported = lastPosMs
        val place = (reported - delayMs()).coerceAtLeast(0L)
        speakerTookPause = false; playsUnderPauseSince = -1.0; playingReported = true; stalledSince = -1.0
        standing.reset(); lastPlayingPosAt = now; expectPositions = true
        synchronized(clock) { clock.relock(); endGap.reset() }
        if (!everLocked) { playingSeen = false; playAskedAt = now; playAskedBy = "play elsewhere" }
        phase = Phase.RUNNING
        log("SOUND: $speakerName played elsewhere at $reported ms; the film plays from $place ms")
        events(SoundEvent.PlayedElsewhere(place))
    }

    /**
     * FR-19 — the stream played to its own end: the speaker's queue, as the time from the reports' line reaching the stream's end to
     * the end being told, which is the PAUSED report a speaker sends just before FINISHED. Nothing uses the number yet; leg F′ reads
     * it from the log.
     */
    private fun endGapLine(end: EndGapReader.End) {
        val on = "on $speakerName (${speakerModel ?: "unknown model"})"
        when (end) {
            is EndGapReader.End.Gap -> {
                // Which place `held` is, and what the reports themselves showed of it: a leg that reads ten of these sees both.
                val later = "FINISHED ${ms(end.finishedAfterMs)} ms later"
                val held = if (end.toStreamEnd) "held is the stream's end from the end's pause, $later" else "held is where the reports stood, the end's pause said ${ms(end.pausedAtMs)} ms, $later"
                val stood = end.reportsHeldMs?.let { "reports standing still: ${end.heldReports}, at ${ms(it)} ms" } ?: "reports standing still: 0"
                log("SOUND: end gap ${ms(end.gapMs)} ms $on: end told at ${ms(end.endToldMs)} ms, position at its end at ${ms(end.positionAtEndMs)} ms, held at ${ms(end.heldMs)} ms; $held; $stood")
            }
            is EndGapReader.End.None -> log("SOUND: no end gap $on: ${end.why}")
        }
    }

    // ── the self-check (FR-18) ──

    // A number in a log line reads the same on every TV: `1.000012`, never a Danish TV's `1,000012`.
    private fun ms(v: Double) = String.format(Locale.ROOT, "%.1f", v)
    private fun signedMs(v: Double) = String.format(Locale.ROOT, "%+.1f", v)
    private fun rate(v: Double) = String.format(Locale.ROOT, "%.6f", v)

    /**
     * FR-18 — one `SOUND: sync` line for the frames released since the last one: where the clock stands, how the frames sat against
     * it, and how the estimates they were timed by look now that the later reports are in. [what] says which line it is.
     */
    private fun syncLine(what: String) {
        val locking = what == "lock" || what == "re-lock"
        var offset = 0.0; var r = 1.0
        // A lock's own reports stay: they are what the frames after it were timed by.
        val s = synchronized(clock) { offset = clock.offsetMs ?: 0.0; r = clock.rate; check.take(if (locking) clock.run else SyncSelfCheck.NO_RUN) }
        nextSyncAt = tvNowMs() + if (locking) timing.syncAfterLockMs else timing.syncEveryMs
        afterLock = locking
        val total = droppedFrames()
        val dropped = if (total >= droppedSeen) total - droppedSeen else total
        droppedSeen = total
        val (p50, p95) = rttPercentiles()
        val error = if (s.frames == 0) "" else ", error p50 ${signedMs(s.errorP50)} / p95 ${ms(s.errorP95)} / max ${ms(s.errorMax)} ms"
        val hindsight = if (s.judged == 0) "n/a" else "p50 ${signedMs(s.hindsightP50)} / p95 ${ms(s.hindsightP95)} / max ${ms(s.hindsightMax)} ms"
        log(
            "SOUND: sync on $speakerName ($what): offset ${ms(offset)} ms, rate ${rate(r)}, RTT p50 ${ms(p50)} / p95 ${ms(p95)} ms; " +
                "frames ${s.frames}$error, dropped $dropped, unlocked ${s.unlocked}; hindsight $hindsight; vsync ${ms(vsyncMs())} ms, delay ${delayMs()} ms",
        )
    }

    /** The frames since the last line are not lost with the engine: a last line, when there is anything to say. */
    private fun endLine() {
        if (phase != Phase.RUNNING && phase != Phase.STARTING) return
        if (synchronized(clock) { check.isEmpty }) return
        syncLine("end")
    }

    private fun rttPercentiles(): Pair<Double, Double> {
        val s = synchronized(rtts) { rtts.sorted() }   // the reader loop adds to it; the tick reads it for the sync line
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
        // FR-18 — at every lock, a while after it, and then once a minute of locked playing.
        lockLine?.let { lockLine = null; syncLine(it) }
        if (phase == Phase.RUNNING && locked && now >= nextSyncAt) syncLine(if (afterLock) "lock + ${timing.syncAfterLockMs / 1000} s" else "minute")
        if (pausedSince >= 0) pausedElsewhere(now)   // FR-24 — a PAUSED that no FINISHED followed in time
        if (everLocked || link.volumeLevel() != null) watchVolume()   // FR-8 (am. 2026-12-24, DEB-10544) — followed from the speaker's first report: a sound under a pause never locks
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
            if (!playingSeen && now - playAskedAt > timing.notPlayingMs) { unavailable(UnavailableReason.NOT_PLAYING); return false }
            if (playingSeen && now - playAskedAt > timing.notPlayingMs + timing.lockGraceMs) { unavailable(UnavailableReason.NO_LOCK); return false }
        } else if (phase == Phase.RUNNING) {
            // FR-27 — pongs answer (one came well after the last position) and no position has: the speaker is not playing. With the pongs gone too it is FR-5's.
            if (expectPositions && stalledSince < 0 && !finished && now - lastPlayingPosAt >= timing.noPositionMs &&
                now - lastPongAt < timing.noPositionMs && lastPongAt - lastPlayingPosAt >= timing.pongAfterPositionMs
            ) {
                synchronized(clock) { clock.relock(); endGap.reset() }
                stall(DropReason.NO_POSITION)
                log("SOUND: no position from $speakerName for ${timing.noPositionMs / 1000} s (pongs answer); stall")
            }
            if (stalledSince >= 0 && now - stalledSince > timing.stallDropMs) {
                val what = if (stallCause == DropReason.STALL) "BUFFERING" else stallCause.cause
                drop(stallCause, "$what for ${((now - stalledSince) / 1000).toInt()} s"); return false
            }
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

    private fun drop(r: DropReason, detail: String, at: Long? = null) {
        if (phase == Phase.OFF || phase == Phase.DROPPED) return
        val at = at ?: positionMs() ?: (lastPosMs - delayMs())
        endLine()
        frozenMs = at
        phase = Phase.DROPPED
        log("SOUND: drop on $speakerName at $at ms: ${r.word}${if (detail.isNotBlank()) " ($detail)" else ""}")
        link.onSync(null)
        link.stopApp()
        events(SoundEvent.Dropped(r, at, detail))
    }

    private fun stopJob(self: Boolean = false) { if (!self) job?.cancel(); job = null }
}
