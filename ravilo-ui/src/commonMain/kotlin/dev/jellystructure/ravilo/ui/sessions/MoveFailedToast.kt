package dev.jellystructure.ravilo.ui.sessions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import dev.jellystructure.ravilo.ui.music.MusicToasts
import dev.jellystructure.ravilo.ui.seams.sessionLog
import dev.jellystructure.shared.tv.SessionView
import kotlin.time.Clock

/**
 * DEB-7939 (FR-R372-2) — *Couldn't move to {place}*, said out loud. A move whose new place never reports leaves the old one
 * playing; the server's line for it (`move_failed`) is on the session's own remote, which the remote of a song this phone
 * holds does not draw, so a move onto a speaker that never LOADed looked like a tap that did nothing. The toast is the one
 * place every remote shares.
 */
object MoveFailedToast {
    /** The session id → when this app last said a move on it failed, so a phone-side failure and the server's own 10 s line are one toast. */
    private val said = HashMap<String, Long>()

    /** Show the toast for [sessionId] unless it was shown in the last [QUIET_MS]; true when it was shown. */
    fun show(sessionId: String, place: String, lang: String, nowMs: Long = Clock.System.now().toEpochMilliseconds()): Boolean {
        val last = said[sessionId]
        if (last != null && nowMs - last < QUIET_MS) return false
        said[sessionId] = nowMs
        MusicToasts.show(dev.jellystructure.ravilo.ui.i18n.t("session.move_failed", lang, mapOf("place" to place)))
        return true
    }

    internal fun reset() = said.clear()

    /** Long enough to cover the server's 10 s watchdog after a failure the phone saw first. */
    const val QUIET_MS = 20_000L
}

/** Every session whose `move_failed` is newly set: `(id, place)`. [before] is null on the first list, which says nothing (a stale line is not news). */
fun newMoveFailures(before: Map<String, String?>?, sessions: List<SessionView>): List<Pair<String, String>> =
    if (before == null) emptyList()
    else sessions.mapNotNull { s -> s.moveFailed?.takeIf { before[s.id] == null && s.mine }?.let { s.id to it } }

/** Draws nothing: watches the session list and toasts a move that failed. Placed once, at the root. */
@Composable
fun MoveFailedToastEffect(lang: String) {
    val say by rememberUpdatedState(lang)
    LaunchedEffect(Unit) {
        var before: Map<String, String?>? = null
        PlaybackSessions.state.collect { st ->
            for ((id, place) in newMoveFailures(before, st.sessions)) {
                sessionLog("R372: move $id to $place failed (the server saw no report from it)")
                MoveFailedToast.show(id, place, say)
            }
            before = st.sessions.associate { it.id to it.moveFailed }
        }
    }
}
