package dev.jellystructure.ravilo.ui.sessions

import dev.jellystructure.ravilo.ui.music.CastCard
import dev.jellystructure.ravilo.ui.remote.SessionSender
import dev.jellystructure.shared.tv.SessionCommandRequest
import dev.jellystructure.shared.tv.SessionDetail
import dev.jellystructure.shared.tv.SessionView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.time.Clock

/**
 * DEB-8851 (FR-R356-16) — the session this app started through the server (or moved from itself to another place), as the
 * phone's media card mirrors it. [seen] is set once the server's list has shown it as a live row elsewhere: a row that is
 * not listed yet (the answer came before the push) or still says *here* (a move in flight) is waited for, never dropped.
 */
data class MirrorState(val id: String, val seen: Boolean = false)

/**
 * FR-R356-16 — what becomes of the mirrored session given the server's list: the same state, with [MirrorState.seen] set
 * once it is live elsewhere; null when it is over — ended or failed, gone from the list after it was seen, moved to this
 * phone, or not this viewer's own (someone else's session is never mirrored).
 */
fun advanceMirror(m: MirrorState?, rows: List<SessionView>): MirrorState? {
    if (m == null) return null
    val row = rows.firstOrNull { it.id == m.id } ?: return if (m.seen) null else m
    if (row.state == "ended" || row.state == "failed" || !row.mine) return null
    if (row.here) return if (m.seen) null else m
    return if (m.seen) m else m.copy(seen = true)
}

/**
 * FR-R356-16 — the card of a mirrored session [v], built from what the remote reads (the row and its [SessionDetail]):
 * title and kicker as the remote draws them, the item's picture, length, playing or paused, the volume when the place says
 * one. Null while there is nothing to draw (no title, ended, failed). One media item per play: [CastCard.key] changes with
 * the item, FR-R356-4.
 *
 * FR-R356-17 — a control the place does not list in its ops is absent. A row the viewer may not control, or one whose detail
 * has not arrived, offers none of them yet; the card still shows what plays.
 */
fun sessionMirrorCard(v: SessionView, d: SessionDetail?, serverNowMs: Long, receivedAtMs: Long, nowMs: Long): CastCard? {
    if (v.state == "ended" || v.state == "failed") return null
    val title = v.title ?: return null
    val st = SessionSender.status(v, d, serverNowMs, receivedAtMs, nowMs)
    val ops: Set<String> = if (v.controllable) d?.ops.orEmpty().toSet() else emptySet()
    val music = v.kind == "music" || v.kind == "audiobook"
    return CastCard(
        key = "${v.id}:$title", title = title,
        // DEB-9333 (FR-R356-16a) — the place rides on the second line System UI draws (the artist): after the kicker, or alone
        // for a film. The album field is not drawn, and an empty artist line is printed as the text "null".
        subtitle = listOfNotNull(st.kicker?.takeIf { it.isNotBlank() }, v.target.name.takeIf { it.isNotBlank() }).joinToString(" · ").ifBlank { null },
        album = null,
        artUrl = v.artwork, positionMs = st.positionMs, durationMs = st.durationMs, playing = st.playing, buffering = st.buffering,
        music = music, hasNext = "next" in ops && v.kind != "film",
        volume = d?.volume?.let { (it / 100.0).coerceIn(0.0, 1.0) },
        hasVolume = d?.volume != null && "set_volume" in ops,
        canPlayPause = "play" in ops || "pause" in ops,
        canSeek = "seek" in ops && st.durationMs > 0,
        canPrevious = "previous" in ops,
        canStop = "stop" in ops,
    )
}

/** What a press on the card means for the place. */
enum class MirrorPress { Play, Pause, Next, Previous, Stop }

/**
 * FR-R356-17 — the command the remote's own button sends for [press] (`SessionRemote.command`), or null when the place
 * does not offer the op: the control is absent from the card, and a press that still arrives (a headset, a car) goes nowhere.
 */
fun mirrorCommand(press: MirrorPress, ops: Set<String>): SessionCommandRequest? {
    val op = when (press) {
        MirrorPress.Play -> "play"; MirrorPress.Pause -> "pause"; MirrorPress.Next -> "next"
        MirrorPress.Previous -> "previous"; MirrorPress.Stop -> "stop"
    }
    return if (op in ops) SessionCommandRequest(op = op) else null
}

fun mirrorSeekCommand(positionMs: Long, ops: Set<String>): SessionCommandRequest? =
    if ("seek" in ops) SessionCommandRequest(op = "seek", positionMs = positionMs.coerceAtLeast(0L)) else null

/** The card plus when this play became the card's — the newest play this app started wins (FR-R356-16). */
data class MirroredCard(val card: CastCard, val since: Long)

/**
 * DEB-8851 (FR-R356-16..18) — the phone's media card also mirrors a play this app started on another place through the
 * server. [adopt] is called with the session id by [PlayOnStore.start] and [SessionRemote.move]; the newest wins. The
 * session stays attached ([SessionRemote.mirror]) so its detail keeps coming with the remote closed, and [card] follows the
 * server's row and detail. The Android card ([dev.jellystructure.ravilo.ui.music] `CastSessionRemote`) draws [card];
 * RaviloApp feeds [card]'s playing state to R354's `MediaSocketHold`.
 */
object PlayMirror {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<MirrorState?>(null)
    private var since = 0L

    private val _card = MutableStateFlow<MirroredCard?>(null)
    /** The card to draw; null = nothing mirrored (or nothing to show yet). */
    val card: StateFlow<MirroredCard?> = _card.asStateFlow()

    /** Where a press goes; replaced in tests. */
    internal var send: (String, SessionCommandRequest) -> Unit = { id, c -> SessionRemote.command(id, c) }

    init {
        scope.launch {
            combine(_state, PlaybackSessions.state, SessionRemote.mirrorDetail) { m, list, detail -> Triple(m, list, detail) }.collect { (m, list, detail) ->
                val next = advanceMirror(m, list.sessions)
                if (next != m) {
                    if (next == null) { _state.value = null; SessionRemote.mirror(null); _card.value = null }
                    else _state.value = next
                    return@collect
                }
                val row = m?.let { mm -> list.sessions.firstOrNull { it.id == mm.id } }
                val now = Clock.System.now().toEpochMilliseconds()
                _card.value = if (m == null || row == null) null
                else sessionMirrorCard(row, detail?.takeIf { it.session.id == row.id }, list.serverNowMs, list.receivedAtMs, now)?.let { MirroredCard(it, since) }
            }
        }
    }

    /** A session this app started on another place, or moved there from itself: the card mirrors it from now on (the newest wins). */
    fun adopt(id: String) {
        since = Clock.System.now().toEpochMilliseconds()
        _state.value = MirrorState(id)
        SessionRemote.mirror(id)
        dev.jellystructure.ravilo.ui.seams.sessionLog("mirror: adopt $id")
    }

    /** The session the card mirrors, if any. */
    val sessionId: String? get() = _state.value?.id

    private fun ops(): Set<String> {
        val id = sessionId ?: return emptySet()
        val d = SessionRemote.mirrorDetail.value?.takeIf { it.session.id == id } ?: return emptySet()
        return if (d.session.controllable) d.ops.toSet() else emptySet()
    }

    fun press(p: MirrorPress) {
        val id = sessionId ?: return
        mirrorCommand(p, ops())?.let { send(id, it) }
    }

    fun seekTo(positionMs: Long) {
        val id = sessionId ?: return
        mirrorSeekCommand(positionMs, ops())?.let { send(id, it) }
    }

    /** The card's volume keys: the place's `set_volume`, 0–100, when it lists the op. */
    fun setVolume(level: Double) {
        val id = sessionId ?: return
        if ("set_volume" !in ops()) return
        send(id, SessionCommandRequest(op = "set_volume", level = (level.coerceIn(0.0, 1.0) * 100).toInt()))
    }

    /** Tests: forget everything. */
    internal fun reset() { _state.value = null; _card.value = null; SessionRemote.mirror(null) }
}
