package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect

/**
 * DEB-10070 (DEB-9778 FR-6) — what the calm player's paused card and page decide, with no composition: when the page may arrive, what the
 * synopsis says, and what the page names as the next episode. The timer itself is [PlayerScreenState.calmPageTimer].
 */

/**
 * FR-6 — the page may arrive only while the film is paused with the calm TV chrome up. **A Next-up card up** keeps it away, and so does a chrome that
 * Back hid ([hushed]): the page never arrives for that pause, until a key brings the chrome back and re-arms the wait.
 */
internal fun calmPageMayArrive(calmTv: Boolean, isPlaying: Boolean, chromeVisible: Boolean, nextUpVisible: Boolean, hushed: Boolean): Boolean =
    calmTv && !isPlaying && chromeVisible && !nextUpVisible && !hushed

/**
 * FR-6 — the synopsis under the title while paused: an episode's `overview` or the film's, on one line of whitespace so a stored line break does
 * not cost one of the two lines. None (null, blank) draws no line.
 */
internal fun calmSynopsisOf(isEpisode: Boolean, episodeOverview: String?, filmOverview: String?): String? =
    (if (isEpisode) episodeOverview else filmOverview)?.trim()?.replace(WHITESPACE, " ")?.takeIf { it.isNotEmpty() }

private val WHITESPACE = Regex("\\s+")

/** FR-6 — the page's next episode: [line] is `S3 · E2 · Title`; [stillUrls] is that episode's own picture, empty for none (then no picture box is drawn). */
internal data class CalmPageNext(val line: String, val stillUrls: List<String?>)

/**
 * FR-6, FR-7 — the next episode the page names, and **its own** picture: the entry whose id is the next episode's, never `episodes[current + 1]`
 * (empty on a season's last episode, the wrong episode in a shuffle). A next episode outside the player's list has no picture, and no box.
 * Null where nothing follows.
 */
internal fun calmPageNextOf(episodes: List<PlayerEpisodeEntry>?, nextId: String?, nextLabel: String?, nextTitle: String?): CalmPageNext? {
    if (episodes == null || nextId == null) return null
    val line = listOfNotNull(nextLabel?.takeIf { it.isNotBlank() }, nextTitle?.takeIf { it.isNotBlank() }).joinToString(" · ")
    if (line.isEmpty()) return null
    val stills = episodes.firstOrNull { it.id == nextId }?.stillUrls.orEmpty()
    return CalmPageNext(line, if (stills.any { it != null }) stills else emptyList())
}

/** FR-6 — the page's timer restarts on every key (the chrome's revision) and on every change of whether the page may arrive. */
@Composable
internal fun CalmPageEffect(chromeRevision: Long, eligible: Boolean, timer: suspend () -> Unit) {
    LaunchedEffect(chromeRevision, eligible) { timer() }
}
