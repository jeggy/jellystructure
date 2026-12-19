package dev.jellystructure.ravilo.cast

import dev.jellystructure.shared.tv.CAST_SYNC_NAMESPACE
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
internal class ReceiverSync(private val context: dynamic, private val playerManager: dynamic) {
    var armed = false
        private set
    private var seq = 0
    private var lastState: SyncState? = null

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
        runCatching { playerManager.addEventListener(et.MEDIA_FINISHED) { ev: dynamic -> SyncState.ofCafFinished(ev.endedReason as String?)?.let { transition(it, force = true) } } }
        js("setInterval")({ if (armed && SyncState.ofCaf(playerManager.getPlayerState() as String?) == SyncState.PLAYING) report(SyncState.PLAYING) }, REPORT_MS)
    }

    fun arm() { armed = true; lastState = null }

    fun disarm() { armed = false; lastState = null }

    /** A state change is reported once; [force] is for the ones that repeat by nature (a seek, an end). */
    private fun transition(state: SyncState, force: Boolean = false) {
        if (!armed) return
        if (!force && state == lastState) return
        lastState = state
        report(state)
    }

    private fun report(state: SyncState) {
        val el = ReceiverQaClock.element()
        val pos = (if (el == null) null else (el.currentTime as? Double)) ?: (playerManager.getCurrentTimeSec() as? Double) ?: return
        send(null, SyncMessage.Pos(seq++, pos, now(), state))
    }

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
            SyncMessage.Stop -> { runCatching { playerManager.stop() }; js("setTimeout")({ runCatching { context.stop() } }, STOP_CLOSE_MS) }
            else -> Unit   // a pong or a pos is the receiver's to send, never to take
        }
    }

    private companion object {
        const val REPORT_MS = 200
        const val STOP_CLOSE_MS = 300
    }
}
