package dev.jellystructure.shared.tv

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ─── R245 — what the phone and the Chromecast receiver say to each other ─────────────────────────
//
// Shared on purpose: the receiver is a Kotlin/JS client of this same module, so the two sides cannot
// drift. Everything Jellyfin-shaped stays server-side — the receiver enrols with a hand-off code
// (Phase 218 FR-218-9), holds a Ravilo device token like a TV, and every Jellyfin call is made by
// jellystructure on its behalf. Nothing here names a product, a codec or a status code (FR-R245-16).

/** The custom namespace both sides register on the Cast session. */
const val CAST_NAMESPACE = "urn:x-cast:dev.jellystructure.ravilo"
/**
 * 289 — the receiver's own notes on what its player did (a load, an error's code, why an item ended), one short line
 * of text each. A speaker has no screen and no DevTools; this is the only place its errors can be read. A channel of
 * its own, so that no sender's state is built from it: a sender that does not listen never sees it.
 */
const val CAST_LOG_NAMESPACE = "urn:x-cast:dev.jellystructure.ravilo.log"

/** One episode the receiver may advance to by itself (FR-R245-14) — ids and the markers it needs. */
@Serializable
data class CastEpisode(
    val id: String,
    val title: String,
    val kicker: String? = null,
    @SerialName("still_url") val stillUrl: String? = null,
    @SerialName("intro_start_ms") val introStartMs: Long? = null,
    @SerialName("intro_end_ms") val introEndMs: Long? = null,
    @SerialName("credits_start_ms") val creditsStartMs: Long? = null,
    // DEB-8622 (FR-5) — the parts of this entry's card, additive. A sender leaves [seriesName] to the load's; [posterUrl] is set only
    // where it changes along the list (a season's episodes share one), and [castEpisodePoster] reads it back. An older receiver ignores them.
    @SerialName("series_name") val seriesName: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val year: Int? = null,
    @SerialName("air_date") val airDate: String? = null,
    @SerialName("poster_url") val posterUrl: String? = null,
)

/**
 * 286 (FR-286-4) / R324 — one song in the queue the receiver owns. Ids and titles only, ~150–250 B a song. R359: 286
 * assumed ~30 songs (≈ 4 KB) and sent the whole queue in one LOAD; a long queue is sent as a window plus parts
 * ([castLoadPlan]). [coverUrl] is server-relative, as the app receives it; the receiver makes it absolute against its
 * own server URL.
 */
@Serializable
data class CastTrackItem(
    val id: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    @SerialName("album_artist") val albumArtist: String? = null,
    val year: Int? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
    @SerialName("duration_ms") val durationMs: Long? = null,
    @SerialName("has_lyrics") val hasLyrics: Boolean = false,
)

/**
 * DEB-2660 (DEB-2628 FR-11) — a radio station in a LOAD: what the receiver needs to tune it itself and to say what plays.
 * [programme] is the programme now at the moment of the load (null with no guide); the speaker's display does not turn it over.
 */
@Serializable
data class CastRadioItem(
    @SerialName("channel_id") val channelId: String,
    val name: String,
    @SerialName("logo_url") val logoUrl: String? = null,
    val programme: String? = null,
)

/**
 * The LOAD request's `customData`. [code] is the single-use hand-off code; [receiverId] is the
 * receiver's own persisted device id when its storage survived since the last cast (so the same
 * `ravilo_device` row is reused), else null. [positionMs] is set only when the phone hands a live
 * position over (casting from inside the local player); null lets the server resolve the resume
 * position exactly as it does for a TV.
 */
@Serializable
data class CastLoadData(
    @SerialName("server_url") val serverUrl: String,
    val code: String,
    @SerialName("item_id") val itemId: String,
    val title: String,
    val kicker: String? = null,
    @SerialName("art_url") val artUrl: String? = null,
    @SerialName("position_ms") val positionMs: Long? = null,
    @SerialName("device_name") val deviceName: String? = null,
    @SerialName("receiver_id") val receiverId: String? = null,
    val episodes: List<CastEpisode> = emptyList(),
    @SerialName("current_index") val currentIndex: Int = -1,
    val lang: String = "en",
    @SerialName("sub_size") val subSize: String = "M",
    // 286 (FR-286-4) — a music LOAD: the queue, in play order; [currentIndex] is the song to start. Empty = a film
    // or an episode as before. A receiver older than this field ignores all three.
    val tracks: List<CastTrackItem> = emptyList(),
    /** DEB-2660 (DEB-2628 FR-11) — a radio station instead of a film or songs; [tracks] is empty when it is set. A receiver
     *  older than this field ignores it. Only ever sent to a speaker or a speaker group, never to a TV over R380's road. */
    val radio: CastRadioItem? = null,
    /** `off` · `all` · `one` */
    val repeat: String = "off",
    val shuffle: Boolean = false,
    /** R343 (FR-R343-8) — [episodes] is a series shuffle in play order (not a season in order): every start
     *  goes up as `shuffle`, and the next-up card says *UP NEXT · SHUFFLED*. Not [shuffle], which is music's
     *  and reorders [tracks]. A receiver older than this field plays the list as it comes, which is the same
     *  order. */
    @SerialName("episodes_shuffled") val episodesShuffled: Boolean = false,
    /** R343 (FR-R343-8) — the first start of this load is a *Start over* (FR-R343-4); the receiver's own
     *  next loads drop it. */
    @SerialName("start_over") val startOver: Boolean = false,
    // R359 (FR-R359-3) — a music queue too long for one message: [tracks] is a window of it, the run that starts at
    // [queueStart] of a queue of [queueTotal] songs ([currentIndex] counts within the window). The rest follows as
    // `queue_part` commands carrying the same [queueId]. [queueTotal] null = [tracks] is the whole queue (as before).
    // [queueId] names this queue for its parts; the receiver's own next loads keep it. A receiver older than R359
    // ignores all three and plays the window.
    @SerialName("queue_id") val queueId: String? = null,
    @SerialName("queue_total") val queueTotal: Int? = null,
    @SerialName("queue_start") val queueStart: Int = 0,
    /** R370 (review item 1) — the server's `starting` session this LOAD fulfils; the hand-off already joined the receiver
     *  to it, so this is for the log. An older receiver ignores it. */
    @SerialName("session_id") val sessionId: String? = null,
    /** R266 (dev review item 1) — the casting viewer's Jellyfin user id. Read only by the Android TV app when Cast
     *  Connect launched it: it plays under this viewer ONLY if it already holds a token for them (236's road), and
     *  never redeems [code]. The web receiver ignores it (it enrols by [code], as before). */
    @SerialName("user_id") val userId: String? = null,
    /** R380 (FR-R380-3, owner 2026-10-09) — the SENDER's own device name (the phone or computer that cast, e.g. *Pixel 9
     *  Pro*), shown on the TV's Now playing as *Playing from {device}*. Not [deviceName], which names the receiver's
     *  device row. Optional and additive: an older sender leaves it out and the line is not shown; an older receiver
     *  ignores it. */
    @SerialName("sender_name") val senderName: String? = null,
    /** DEB-4768 (DEB-2205 FR-5, 2026-11-16 amendment) — a QA LOAD arms the receiver's clock hold ([CastCommand] `qa_hold`) for
     *  this cast; the receiver's own next loads carry it forward. No Ravilo sender sets it, a LOAD without it disarms, and a
     *  transfer or a resumed session starts disarmed ([castTransferState], [castResumedLoad]). An older receiver ignores it. */
    @SerialName("qa_hold") val qaHold: Boolean = false,
    // DEB-8622 (FR-5) — the parts of a film's or an episode's card, additive: the series, the numbers, the film's year, the air or
    // release date (ISO) and the portrait poster. A sender fills what it knows; an older receiver ignores them and a newer one with an
    // older sender keeps today's title and kicker ([castCardOf]).
    @SerialName("series_name") val seriesName: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val year: Int? = null,
    @SerialName("air_date") val airDate: String? = null,
    @SerialName("poster_url") val posterUrl: String? = null,
)

/**
 * R371 (found on the Pixel 9 Pro, 10:38:33) — Cast moves a session to another endpoint when a speaker group shrinks
 * ("Endpoint switch"; stream transfer): the receiver playing it is asked for its state, and a new instance resumes from
 * it with a LOAD. What a Ravilo receiver hands on: what plays now — the queue, the song, the place — and no hand-off code
 * (the destination is signed in already on that device). Without it the resumed LOAD had no songs, failed, and the
 * receiver went idle and closed on both speakers.
 */
fun castTransferState(current: CastLoadData, positionMs: Long): CastLoadData =
    current.copy(code = "", positionMs = positionMs.coerceAtLeast(0L), startOver = false, qaHold = false)

/** R371 — the LOAD a resumed session runs: the handed-on state, at the place Cast says the media had reached. */
fun castResumedLoad(state: CastLoadData?, currentTimeSec: Double?): CastLoadData? {
    val s = state ?: return null
    val at = currentTimeSec?.takeIf { it > 0.0 }?.let { (it * 1000.0).toLong() } ?: return s.copy(qaHold = false)
    return s.copy(positionMs = at, qaHold = false)
}

/**
 * DEB-4768 (DEB-2205 FR-5, 2026-11-16 amendment) — the reading a QA hold answers with, to the one sender that asked
 * (`qa_hold`, `qa_release`, `qa_probe`, and every second while held). Never broadcast; a Ravilo sender never asks, so never
 * receives it. [currentTimeMs] is the video element's clock and [bufferedAheadMs] the watch's own reading.
 */
@Serializable
data class CastQaClock(
    val type: String = "qa_clock",
    val held: Boolean,
    val paused: Boolean,
    val seeking: Boolean,
    @SerialName("player_state") val playerState: String,
    @SerialName("current_time_ms") val currentTimeMs: Long,
    @SerialName("buffered_ahead_ms") val bufferedAheadMs: Long,
    @SerialName("playback_rate") val playbackRate: Double,
    val at: Long,
)

/** A track the receiver reports back so the phone's picker can render it (R180/R195 shape). */
@Serializable
data class CastTrack(
    val index: Int,
    val label: String? = null,
    val language: String? = null,
    val forced: Boolean = false,
    @SerialName("is_default") val isDefault: Boolean = false,
    /** The Cast media track id the phone selects it by (null for "Off"). */
    @SerialName("track_id") val trackId: Long? = null,
    /** DEB-10754 (FR-4) — the audio track's edition (see [AudioEdition]); null on subtitles and unlabelled tracks. */
    val edition: AudioEdition? = null,
)

/** Receiver → phone. One message type, optional fields; the receiver sends it on every state change. */
@Serializable
data class CastReceiverMessage(
    val type: String,                                  // status | busy | noserver | nextup | ended | tracks | failed (R299) | queue_part (R359)
    @SerialName("item_id") val itemId: String? = null,
    val title: String? = null,
    val kicker: String? = null,
    @SerialName("art_url") val artUrl: String? = null,
    @SerialName("has_next") val hasNext: Boolean = false,
    @SerialName("retry_after") val retryAfter: Int? = null,
    @SerialName("since_ms") val sinceMs: Long? = null,
    @SerialName("nextup_secs") val nextupSecs: Int? = null,
    @SerialName("next_title") val nextTitle: String? = null,
    /** DEB-5843 (FR-7) — additive: `true` on the `status` sent while the receiver asks *Are you still watching?*. An old phone ignores it. */
    @SerialName("still_watching") val stillWatching: Boolean? = null,
    @SerialName("audio_tracks") val audioTracks: List<CastTrack> = emptyList(),
    @SerialName("subtitle_tracks") val subtitleTracks: List<CastTrack> = emptyList(),
    @SerialName("selected_audio") val selectedAudio: Int = 0,
    @SerialName("selected_sub") val selectedSub: Int = -1,
    @SerialName("sub_size") val subSize: String = "M",
    @SerialName("receiver_id") val receiverId: String? = null,
    /** FR-R245-19 — the stream the receiver is playing is a server-side conversion of the file, not the
     *  file itself (`StreamTicket.directPlay == false`). Null from a receiver older than this field. */
    @SerialName("transcoding") val transcoding: Boolean? = null,
    // 286 (dev review 10) — the music snapshot R324 mirrors: the receiver's queue and where it is in it. Null from a
    // receiver that predates music, and on a film.
    val queue: List<CastTrackItem>? = null,
    @SerialName("queue_index") val queueIndex: Int? = null,
    val repeat: String? = null,
    val shuffle: Boolean? = null,
    /** FR-286-6 — lyrics on this display; null on a speaker (nothing to show them on). */
    @SerialName("lyrics_on") val lyricsOn: Boolean? = null,
    /** FR-286-3 — the receiver runs on an audio-only device. */
    val headless: Boolean? = null,
    /**
     * R356 (FR-R356-8) — the queue's revision: the receiver raises it whenever the queue's songs or their order change.
     * A `status` carries [queue] only when this changed since the receiver last sent it in full, after a sender
     * connects, and in answer to `status` / `get_queue`; otherwise [queue] is null and the sender keeps its copy.
     * Null from a receiver older than R356 (which sends the queue every time).
     */
    @SerialName("queue_rev") val queueRev: Int? = null,
    /** R356 — how many songs the queue holds, said also when [queue] is left out. */
    @SerialName("queue_size") val queueSize: Int? = null,
    /**
     * R359 (FR-R359-5) — on a `status`: the queue did not fit in it and follows in this many `queue_part` messages (a
     * sender that knows them does not ask `get_queue` for the revision). On a `queue_part`: unset.
     */
    @SerialName("queue_parts") val queueParts: Int? = null,
    /** R359 — on a `queue_part`: where [queue] (a run of the queue of [queueSize] songs, revision [queueRev]) starts. */
    @SerialName("queue_offset") val queueOffset: Int? = null,
    /**
     * DEB-2456 (FR-R330-7a) — music only: the song's place in ms when this status was built. The Mac's cast bar takes the
     * place from this when it is newer than CAF's own `MEDIA_STATUS` (which goes quiet after the receiver's own load of
     * the next song). Null on a film and from a receiver older than this field; an older sender ignores it.
     */
    @SerialName("position_ms") val positionMs: Long? = null,
    /** DEB-2456 (FR-R330-7a) — music only: true while the song plays, false while paused or buffering. Null as [positionMs]. */
    val playing: Boolean? = null,
    /**
     * DEB-2660 (DEB-2628 FR-11) — true while the receiver plays a radio station: [title] is the programme (the station's name with
     * none), [kicker] the station, [artUrl] its logo, [playing] the play state, and there is no queue. Null from a receiver older than this field.
     */
    val radio: Boolean? = null,
    /** DEB-8622 (FR-5, FR-6) — an episode's series, so the phone's own card reads *Series · S01E08*. Null on a film and from a receiver older than this field. */
    @SerialName("series_name") val seriesName: String? = null,
)

/** Phone → receiver. DEB-4768 adds `qa_hold` · `qa_release` · `qa_probe` (a QA LOAD arms them; see [castChannelStep]). 286/R324 add `prev` · `play_at` · `queue_move` · `queue_remove` · `queue_add` · `queue_play_next`
 *  · `repeat` · `shuffle` · `lyrics`, R359 `queue_part` — the same shape, extended (additive). */
@Serializable
data class CastCommand(
    val type: String,                                  // subtitle | audio | subsize | next | nextup_cancel | nextup_play | status | get_queue (R356)
    val index: Int? = null,
    val size: String? = null,
    /** `queue_move`'s destination. */
    val to: Int? = null,
    /** `queue_add` / `queue_play_next`. */
    val track: CastTrackItem? = null,
    /** `lyrics` (on/off) and `shuffle`. */
    val on: Boolean? = null,
    /** `repeat`: `off` · `all` · `one`. */
    val mode: String? = null,
    /** R359 (FR-R359-3) — `queue_part`: the LOAD's [CastLoadData.queueId] this part belongs to. */
    @SerialName("queue_id") val queueId: String? = null,
    /** R359 — `queue_part`: where [tracks] starts in the whole queue. */
    val offset: Int? = null,
    /** R359 — `queue_part`: a run of the queue, in the sender's order. */
    val tracks: List<CastTrackItem>? = null,
    /** R369 (dev review item 4c) — `next` · `prev` · `play_at`: the song the sender believes plays now. A receiver
     *  that has already moved on drops it (two `next`s on two paths skip once). Absent ⇒ today's behaviour; an older
     *  receiver ignores it. */
    @SerialName("expect_index") val expectIndex: Int? = null,
    @SerialName("expect_item") val expectItem: String? = null,
)
