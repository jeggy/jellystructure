package dev.jellystructure.ravilo.ui.music

import dev.jellystructure.ravilo.ui.seams.CastLinkState
import dev.jellystructure.ravilo.ui.seams.CastRemoteStatus
import dev.jellystructure.shared.tv.castShownKicker

/**
 * R356 (FR-R356-1/4) — what Ravilo's media card (the notification, the lock screen, the media keys) shows while the
 * phone is the remote for a cast. One per song or film: [key] changes with every song, so the platform reloads the
 * card's artwork for each one and never shows an image loaded for an earlier song on a later one.
 */
data class CastCard(
    /** The song's or film's id — the card's media item. */
    val key: String,
    val title: String,
    /** The credited artists (a song) or the kicker (a film). */
    val subtitle: String?,
    val album: String?,
    /** The cover as the app has it (a song: its album's cover, the Playing page's own); made absolute by the platform. */
    val artUrl: String?,
    val positionMs: Long,
    val durationMs: Long,
    val playing: Boolean,
    val buffering: Boolean,
    val music: Boolean,
    val hasNext: Boolean,
    /** The device's volume, 0.0–1.0; null when it does not say. */
    val volume: Double?,
    /** DEB-2660 (DEB-2628 FR-11) — a station: live, unseekable, with no next and no previous. */
    val live: Boolean = false,
    /**
     * DEB-8851 (FR-R356-16, -17) — what a card built from a session offers: a control the place does not list in
     * `SessionDetail.ops` is absent, and a place with no volume (`SessionDetail.volume` null) has no volume row. A Cast card keeps all of them.
     */
    val hasVolume: Boolean = true,
    val canPlayPause: Boolean = true,
    val canSeek: Boolean = true,
    val canPrevious: Boolean = true,
    val canStop: Boolean = true,
)

/**
 * R356 — the card for a live cast, or null when there is none (not connected, nothing loaded, played out, failed).
 *
 * A song is built from [music] — the very state the Playing page draws ([MusicPlayback.state] while [MusicCast.linked]),
 * so the card's cover and the page's are the same image: the current song's album cover (`MusicTrackItem.imageUrl`).
 * The lock-screen card used to be the Cast SDK's own, which loaded the receiver's image by itself, per notification,
 * and could put an earlier song's cover beside a later song's title. A film is built from the receiver's report.
 */
fun castCard(link: CastLinkState, st: CastRemoteStatus?, volume: Double?, music: MusicPlayerState?): CastCard? {
    if (link != CastLinkState.CONNECTED || st == null || !st.loaded || st.ended || st.failed) return null
    if (st.music) {
        val m = music ?: return null
        val t = m.current ?: return null
        return CastCard(
            key = t.id, title = t.title, subtitle = t.artists.joinToString(", ") { it.name }.ifBlank { null }, album = t.album,
            artUrl = t.imageUrl, positionMs = st.positionMs, durationMs = st.durationMs.takeIf { it > 0 } ?: (t.durationMs ?: 0L),
            playing = st.playing, buffering = st.buffering, music = true, hasNext = m.hasNext, volume = volume,
        )
    }
    val title = st.title ?: return null
    if (st.radio) return CastCard(
        key = st.itemId ?: title, title = title, subtitle = st.kicker, album = null, artUrl = st.artUrl,
        positionMs = 0L, durationMs = 0L, playing = st.playing, buffering = st.buffering,
        music = true, hasNext = false, volume = volume, live = true,
    )
    return CastCard(
        // DEB-8622 (FR-6) — an episode's second line names its series: *Series · S01E08*, from the receiver's status.
        key = st.itemId ?: title, title = title, subtitle = castShownKicker(st.seriesName, st.kicker), album = null, artUrl = st.artUrl,
        positionMs = st.positionMs, durationMs = st.durationMs, playing = st.playing, buffering = st.buffering,
        music = false, hasNext = st.hasNext, volume = volume,
    )
}

/**
 * R356 (FR-R356-12) — the cast's MediaRouter2 routing controller among the app's [controllerIds] (in MediaRouter2's
 * order), as Media3's `RemoteCastPlayer` reads it: the first is always the system's (local playback), and exactly one
 * other is the Cast session's. None, or more than one, and it cannot be told: null.
 */
fun castRouteControllerId(controllerIds: List<String>): String? = controllerIds.takeIf { it.size == 2 }?.get(1)
