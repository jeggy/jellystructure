@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package dev.jellystructure.shared.tv

import kotlinx.serialization.Serializable

/**
 * Phase 56 — the one acquisition status vocabulary, shared by backend + admin + Ravilo.
 *
 * `requested`  = told Radarr/Sonarr to add+search; not yet handed to a download client (no %).
 * `queued`     = grabbed, sitting in the download client's queue, not moving yet (no %).
 * `downloading`= actively downloading (%); may also carry the `stalled`/`metadata` flags.
 * `importing`  = downloaded; *arr is renaming/moving into the library (~100, not playable yet).
 * `available`  = present in the Jellyfin library (resolved by Jellystructure).
 * `failed`     = no release found, or the *arr dropped/errored the item. Terminal until retry.
 * `stalled` is never terminal — it's a flag on `downloading`.
 */
enum class AcquisitionStatus {
    NOT_REQUESTED, REQUESTED, QUEUED, DOWNLOADING, IMPORTING, AVAILABLE, FAILED;

    val terminal: Boolean get() = this == AVAILABLE || this == FAILED || this == NOT_REQUESTED
}

@Serializable
data class AcquisitionFlags(
    val stalled: Boolean = false,    // in queue, 0 B/s, no peers — still "downloading"
    val metadata: Boolean = false,   // resolving magnet/metadata
)

/** Per-episode detail for a series acquisition (populated from the Sonarr queue). */
@Serializable
data class AcquisitionEpisodeRec(
    val season: Int,
    val episode: Int,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.ALWAYS) val status: AcquisitionStatus = AcquisitionStatus.NOT_REQUESTED,  // R318 (FR-R318-1) — a default, so an unknown value from a newer server falls back instead of failing the payload
    val progress: Int = 0,
)

/**
 * One acquisition record. For a movie it is one file → one record. For a **series** it is the parent
 * aggregate over N monitored episodes: `status` is the least-advanced *active* episode (a missing
 * episode never fails a series that has ≥1 available), `progress` is episodes_done/total-weighted,
 * and `firstAvailable` flips once the first monitored episode lands so the TV can start watching.
 */
@Serializable
data class AcquisitionRecord(
    val itemKey: String,                              // JS item id, else "tmdb:<id>"
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.ALWAYS) val mediaKind: MediaKind = MediaKind.MOVIE,       // shared {MOVIE, SERIES}. R318: defaulted
    val status: AcquisitionStatus = AcquisitionStatus.NOT_REQUESTED,
    val tmdbId: Int? = null,
    val title: String = "",
    val progress: Int = 0,                            // 0..100, meaningful for DOWNLOADING / roll-up
    val queuePosition: Int? = null,
    val flags: AcquisitionFlags = AcquisitionFlags(),
    val episodesTotal: Int = 0,                       // series only
    val episodesDone: Int = 0,                        // series only
    val firstAvailable: Boolean = false,             // series only
    val itemId: String? = null,                       // library id once AVAILABLE
    val reason: String? = null,                       // FAILED detail — English text for the admin and installed apps; Ravilo draws [reasonCode] instead
    val retryable: Boolean = false,
    val eta: String? = null,
    val downloadRate: String? = null,
    val requestedBy: String? = null,
    val episodes: List<AcquisitionEpisodeRec> = emptyList(),
    // Phase 139 — the request-language intent id chosen for this title, if any. The client looks up
    // its flag/label in the DiscoverResponse's `languages` catalog rather than duplicating them here.
    val language: String? = null,
    // Phase 139 — true when [language] resolved to a `strict` intent and the title isn't AVAILABLE yet:
    // the UI shows "waiting for a <label> release" + a Change-language action instead of a generic stall.
    val languageStrictWaiting: Boolean = false,
    // DEB-5835 (FR-8) — why a Request was refused, as a code the client words in the viewer's language:
    // `not_allowed`, `not_set_up`, `language_not_set_up`, `request_failed`. Null on every other record,
    // and from an older server; an unknown value draws no line.
    val reasonCode: String? = null,
)
