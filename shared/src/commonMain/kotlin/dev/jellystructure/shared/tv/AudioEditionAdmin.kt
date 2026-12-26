package dev.jellystructure.shared.tv

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * DEB-10766 (DEB-10754 FR-5, FR-6) — the admin's view of a file's audio editions: what the owner labelled, what was labelled before the
 * file changed, and what the server suggests from the track title. Admin only; Ravilo is never served [suggestion] or [stale].
 */
@Serializable
data class AudioEditionTrackDto(
    @SerialName("stream_index") val streamIndex: Int,
    /** The live edition (matches the file's track). Null when none. */
    val edition: AudioEdition? = null,
    /** FR-3 — the edition that sat on this track before the file changed; never served to a client, offered back as a pre-fill. */
    val stale: AudioEdition? = null,
    /** FR-8 — read from the track's title; only on a track with no live edition, never stored until confirmed. */
    val suggestion: AudioEdition? = null,
    /** In an ambiguous cluster (the rows that read *Dansk · 1/2* in Ravilo today) and no live edition. */
    @SerialName("needs_version") val needsVersion: Boolean = false,
)

/** One file's tracks, by stream index; the answer of `GET /tracks/editions` and of every `PUT /tracks/edition`. */
@Serializable
data class AudioEditionsDto(val tracks: List<AudioEditionTrackDto> = emptyList())

/** FR-5 — `PUT /api/media/{id}/tracks/edition`. All three of [kind], [year], [text] null clears the track's edition. [episode] is the episode file's name for a series. */
@Serializable
data class AudioEditionPutRequest(
    @SerialName("stream_index") val streamIndex: Int,
    val kind: String? = null,
    val year: Int? = null,
    val text: String? = null,
    val episode: String? = null,
)

/** One track line of the *Audio versions* list (FR-6): the track as scanned plus the same fields as the editor's cell. */
@Serializable
data class AudioEditionListTrackDto(
    @SerialName("stream_index") val streamIndex: Int,
    val language: String? = null,
    val codec: String = "",
    val channels: Int? = null,
    /** The file's raw track title — admin only, never sent to Ravilo. */
    val title: String? = null,
    val edition: AudioEdition? = null,
    val stale: AudioEdition? = null,
    val suggestion: AudioEdition? = null,
    @SerialName("needs_version") val needsVersion: Boolean = false,
)

/** One film file or one episode file of the *Audio versions* list. [episode] is the episode file's name ("" for a film). */
@Serializable
data class AudioEditionFileDto(
    @SerialName("media_id") val mediaId: String,
    val episode: String = "",
    val title: String,
    /** `S01E02` for an episode, null for a film. */
    val code: String? = null,
    /** Some track of the file carries a stale edition. */
    val stale: Boolean = false,
    /** Every track that needs a version has a suggestion (a quick win). */
    @SerialName("fully_suggested") val fullySuggested: Boolean = false,
    /** The tracks of the file's ambiguous clusters only. */
    val tracks: List<AudioEditionListTrackDto> = emptyList(),
)

/** `GET /api/media/health/audio-editions` — [count] is the files that need labels; [files] is empty for `?summary=1` (the Library's chip). */
@Serializable
data class AudioEditionListDto(val count: Int = 0, val files: List<AudioEditionFileDto> = emptyList())
