package dev.jellystructure.ravilo.ui.screens

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** DEB-11727 (FR-3, FR-4) — which remote Ravilo opens once the phone has joined (or was already holding) a cast. */
data class CastJoinOpen(
    /** The server's row for the cast; null when the phone holds the link and the remote finds the row from it (one-remote FR-1). */
    val sessionId: String?,
)

/**
 * DEB-11727 — the phone's side of Play services' Intent to Join: the Android sender writes the remote it wants shown with [offer] once the join is
 * decided, and the signed-in app takes it once with [take] and pushes the one remote. Nothing is held for a signed-out app: [take] is only read by
 * the signed-in screens, and the activity never offers while signed out (FR-2).
 */
object CastJoinInbox {
    private val _open = MutableStateFlow<CastJoinOpen?>(null)
    val open: StateFlow<CastJoinOpen?> = _open.asStateFlow()

    fun offer(open: CastJoinOpen) { _open.value = open }

    /** The held request, once: the next call answers null. */
    fun take(): CastJoinOpen? = _open.value.also { _open.value = null }
}
