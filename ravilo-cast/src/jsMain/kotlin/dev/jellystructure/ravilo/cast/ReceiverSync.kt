package dev.jellystructure.ravilo.cast

import dev.jellystructure.shared.tv.CAST_SYNC_NAMESPACE
import dev.jellystructure.shared.tv.CastSoundRecovery
import dev.jellystructure.shared.tv.SoundForTvMark
import dev.jellystructure.shared.tv.SyncMessage
import dev.jellystructure.shared.tv.SyncState

/**
 * DEB-8494 (FR-4) — the sync namespace on the receiver: the sound of a film playing on a TV, answered to that TV. Glue only;
 * the shapes, their parsing and the state mapping are `:shared`'s ([SyncMessage], [SyncState]).
 *
 * Inert unless armed: [arm] is called by the LOAD that carries the sound-for-a-TV mark, [disarm] by every other LOAD, and
 * while disarmed the channel answers nothing and reports nothing, so every other sender behaves exactly as before.
 *
 * Clock: `performance.now()` (ms) on every message. `pos` is the media element's own `currentTime` (the clock that is heard);
 * CAF's is the fallback when the element is not reachable.
 */
internal class ReceiverSync(private val context: dynamic, private val playerManager: dynamic, private val log: (String) -> Unit = {}) {
    var armed = false
        private set
    private var seq = 0
    private var lastState: SyncState? = null

    // DEB-11488 (FR-26) — a sound that failed: reported as a stall, then loaded again at the place heard.
    private var mark: SoundForTvMark.Mark? = null
    private var lastHeardSec = 0.0
    private var generation = 0
    private var failing = false          // a failure has been reported and the sound is not playing again yet
    private var askPending = false       // the next ask is on a timer: an error that arrives now is the same failure's second event
    private var reloading = false        // the LOAD in flight is this class's own, not a new one from the TV
    private var attempt = 0
    private var failedAt = 0.0
    private var failStartMs = 0.0
    private var stopping = false         // the TV said stop: no more asking

    private fun now(): Double = js("performance.now()") as Double

    fun install() {
        context.addCustomMessageListener(CAST_SYNC_NAMESPACE) { ev: dynamic -> onMessage(JSON.stringify(ev.data) as String?, ev.senderId as? String) }
        val cast: dynamic = js("window.cast")
        val et = cast.framework.events.EventType
        // Each registered on its own, like every event this framework build may not have: a missing one costs that report only.
        runCatching { playerManager.addEventListener(et.PLAYING) { _: dynamic -> transition(SyncState.PLAYING) } }
        runCatching { playerManager.addEventListener(et.PAUSE) { _: dynamic -> transition(SyncState.PAUSED) } }
        runCatching { playerManager.addEventListener(et.BUFFERING) { _: dynamic -> transition(SyncState.BUFFERING) } }
        runCatching { playerManager.addEventListener(et.SEEKED) { _: dynamic -> transition(SyncState.SEEKED, force = true) } }
        runCatching { playerManager.addEventListener(et.MEDIA_FINISHED) { ev: dynamic -> onFinished(ev.endedReason as String?, ev) } }
        // A fatal error with no MEDIA_FINISHED behind it (a reload that failed on its manifest) comes only here.
        runCatching { playerManager.addEventListener(et.ERROR) { ev: dynamic -> if (armed) failed(describe(ev)) } }
        js("setInterval")({ if (armed && SyncState.ofCaf(playerManager.getPlayerState() as String?) == SyncState.PLAYING) { if (failing) transition(SyncState.PLAYING) else report(SyncState.PLAYING) } }, REPORT_MS)
    }

    /** [mark] is the LOAD's own: what [failed] loads again. A LOAD this class issued itself keeps the failure it is recovering from. */
    fun arm(mark: SoundForTvMark.Mark) {
        armed = true; lastState = null; this.mark = mark
        if (reloading) { reloading = false; return }
        generation++; failing = false; askPending = false; stopping = false; attempt = 0; lastHeardSec = 0.0
    }

    fun disarm() { armed = false; lastState = null; mark = null; generation++; failing = false; askPending = false; reloading = false; stopping = false }

    /** A state change is reported once; [force] is for the ones that repeat by nature (a seek, an end). */
    private fun transition(state: SyncState, force: Boolean = false) {
        if (!armed) return
        if (state == SyncState.PLAYING && failing) played()
        else if (failing && state != SyncState.BUFFERING) return   // a failed sound reports a stall until it plays again
        if (!force && state == lastState) return
        lastState = state
        report(state)
    }

    private fun report(state: SyncState, at: Double? = null) {
        val el = ReceiverQaClock.element()
        val pos = at ?: (if (el == null) null else (el.currentTime as? Double)) ?: (playerManager.getCurrentTimeSec() as? Double) ?: return
        if (at == null && state != SyncState.BUFFERING) lastHeardSec = pos
        send(null, SyncMessage.Pos(seq++, pos, now(), state))
    }

    private fun onFinished(endedReason: String?, ev: dynamic) {
        if (!armed) return
        when (val state = CastSoundRecovery.stateOfFinished(endedReason)) {
            null -> Unit
            SyncState.BUFFERING -> failed("MEDIA_FINISHED $endedReason ${describe(ev)}")
            else -> transition(state, force = true)
        }
    }

    /**
     * DEB-11488 (FR-26) — the sound failed for good (Shaka's, CAF's `ERROR`, or `MEDIA_FINISHED(ERROR)`; the first two usually both).
     * The TV is told a stall at the place last heard, never an end, and the sound is loaded again there: after 1 s, then 2 s, then every
     * 5 s while the channel stays armed. The TV's own FR-7 bounds it (10 s, then it drops and sends `stop`).
     */
    private fun failed(error: String) {
        if (!armed || askPending || stopping) return
        if (!failing) { failing = true; failedAt = lastHeardSec; failStartMs = now(); attempt = 0 }
        attempt++
        val wait = CastSoundRecovery.askAgainDelayMs(attempt)
        val at = failedAt
        log("SOUND: the sound failed at ${(at * 1000).toLong()} ms ($error); asking again in ${wait / 1000} s (attempt $attempt)")
        lastState = SyncState.BUFFERING
        report(SyncState.BUFFERING, at)
        askPending = true
        val gen = generation
        js("setTimeout")({ if (gen == generation && armed) askAgain(at) }, wait.toInt())
    }

    private fun askAgain(at: Double) {
        askPending = false
        val m = mark ?: return
        reloading = true
        val req: dynamic = js("new cast.framework.messages.LoadRequestData()")
        req.media = js("new cast.framework.messages.MediaInformation()")
        req.media.contentId = m.url
        req.media.contentUrl = m.url
        req.media.contentType = m.contentType
        req.media.streamType = js("cast.framework.messages.StreamType.BUFFERED")
        req.media.customData = JSON.parse<dynamic>(SoundForTvMark.customData(m.sessionId, m.url, m.contentType))
        req.currentTime = at
        req.autoplay = true
        runCatching { playerManager.load(req) }
            .onFailure { reloading = false; failed("load: ${it.message}") }
    }

    private fun played() {
        failing = false; askPending = false
        log("SOUND: the sound plays again at ${(lastHeardSec * 1000).toLong()} ms after ${(now() - failStartMs).toLong()} ms")
        attempt = 0
    }

    private fun describe(ev: dynamic): String =
        runCatching { "${ev.detailedErrorCode ?: ev.reason ?: ev.endedReason ?: "error"}" }.getOrDefault("error")

    /** [to] null is a broadcast: CAF takes `undefined` for that, and refuses a JS `null` (DEB-9165), as `Receiver.send` does. */
    private fun send(to: String?, m: SyncMessage) {
        val target: dynamic = if (to == null) undefined else to
        runCatching { context.sendCustomMessage(CAST_SYNC_NAMESPACE, target, JSON.parse<dynamic>(m.encode())) }
            .onFailure { console.warn("Ravilo receiver: sync send failed: ${it.message}") }
    }

    private fun onMessage(text: String?, sender: String?) {
        val t2 = now()
        if (!armed) return
        when (val m = SyncMessage.parse(text ?: return) ?: return) {
            is SyncMessage.Ping -> send(sender, SyncMessage.Pong(m.seq, m.t1, t2, now()))
            SyncMessage.Play -> runCatching { playerManager.play() }
            SyncMessage.Pause -> runCatching { playerManager.pause() }
            is SyncMessage.Seek -> runCatching { playerManager.seek(m.pos) }
            // The TV is done: the player stops and the receiver closes a moment later, once the stop has been reported.
            SyncMessage.Stop -> { stopping = true; generation++; askPending = false; runCatching { playerManager.stop() }; js("setTimeout")({ runCatching { context.stop() } }, STOP_CLOSE_MS) }
            else -> Unit   // a pong or a pos is the receiver's to send, never to take
        }
    }

    private companion object {
        const val REPORT_MS = 200
        const val STOP_CLOSE_MS = 300
    }
}
