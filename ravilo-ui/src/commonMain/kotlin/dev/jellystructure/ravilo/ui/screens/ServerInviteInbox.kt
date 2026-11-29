package dev.jellystructure.ravilo.ui.screens

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** `https://host[:port]` and nothing else: no user info, path, query or fragment. The host is letters, digits, dots and hyphens, or a bracketed IPv6 literal. */
private val inviteOrigin = Regex("""https://(?:[A-Za-z0-9][A-Za-z0-9.-]*|\[[0-9A-Fa-f:.]+\])(?::[0-9]{1,5})?""", RegexOption.IGNORE_CASE)

/** DEB-5850 (FR-5) — [raw] if it is an `https` origin, else null. Applied to what a link's `s` carried, before anything is kept. */
internal fun inviteOriginOf(raw: String?): String? = raw?.takeIf { inviteOrigin.matches(it) }

/**
 * DEB-5850 (FR-5, FR-6) — the server address an invite link (`dev.jellystructure.ravilo:/join?s=…`, or the App Link on the phone's web host)
 * carried before the app could act on it. A platform writes it with [offer]; the setup screen takes it once, with [takeFor].
 *
 * A link only ever fills the setup field. This holds no address the app is using and saves nothing.
 */
object ServerInviteInbox {
    private val _origin = MutableStateFlow<String?>(null)
    val origin: StateFlow<String?> = _origin.asStateFlow()

    /** Keeps [raw] only when it is an `https` origin (see [inviteOriginOf]); anything else is dropped and any value already held stays. */
    fun offer(raw: String?) {
        inviteOriginOf(raw)?.let { _origin.value = it }
    }

    /**
     * The held origin, once: the next call answers null. With a saved address ([savedAddress] not empty) the invite is spent and dropped, whatever it
     * named — changing server stays *Wrong server?* (FR-6).
     */
    fun takeFor(savedAddress: String): String? {
        val held = _origin.value
        _origin.value = null
        return held.takeIf { savedAddress.isEmpty() }
    }
}
