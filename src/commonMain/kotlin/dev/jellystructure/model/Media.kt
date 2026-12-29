package dev.jellystructure.model

import kotlinx.serialization.Serializable

@Serializable
enum class MediaKind {
    MOVIE, TV_SHOW, MUSIC_VIDEO,
    /** DEB-9243 (FR-1): a Jellyfin `Video` of a home-videos library. Backend-only; every app receives it as a film (FR-3). */
    HOME_VIDEO,
}

/** DEB-9243 (FR-3): every surface that lists "films" lists a home video too — it reaches the apps as a film. */
fun MediaKind.isFilmOnTheWire(): Boolean = this == MediaKind.MOVIE || this == MediaKind.HOME_VIDEO

/** DEB-8946 (FR-285-9): reads a `kind` URL parameter — the enum names the Library writes, and the Dashboard's `movie` / `series`. */
fun mediaKindFromParam(s: String): MediaKind? = when (s.lowercase()) {
    "movie" -> MediaKind.MOVIE
    "series", "tv_show" -> MediaKind.TV_SHOW
    "music_video" -> MediaKind.MUSIC_VIDEO
    "home_video" -> MediaKind.HOME_VIDEO
    else -> null
}

/** DEB-6462 (FR-1): which of the two things an age set in jellystructure is — decided by the server when it is saved. */
@Serializable
enum class AgeSetKind {
    /** Set while the title had no TMDB rating: it yields once TMDB has a mapped one. */
    UNTIL_TMDB,
    /** Set while the title had a TMDB rating: it is used whatever TMDB says. */
    REPLACES_TMDB,
}

/** DEB-6462 (FR-1): an age 0–18 the operator stored on a movie or series — who, when (epoch seconds), and its [kind]. */
@Serializable
data class AgeSetHere(
    val age: Int,
    val kind: AgeSetKind,
    val setBy: String? = null,
    val setAt: Long = 0,
)

/** Phase 130: one official trailer reference per title (YouTube/Vimeo) — a reference only, no
 *  hosting/download. `thumb` is Vimeo-only (resolved once at ingest via oEmbed); YouTube thumbnails
 *  are derived client-side from `key`. */
@Serializable
data class MediaTrailer(
    val site: String,   // "youtube" | "vimeo"
    val key: String,
    val name: String = "",
    val thumb: String? = null,
)

/**
 * DEB-11501 (a-title-shows-its-extras FR-2) — one extra Jellyfin resolved for a title: a featurette, a deleted scene, a local trailer file.
 * [jellyfinId] is the extra's own item id; every playback route takes it and resolves it to its title. [kind] is the wire string
 * (`trailer`, `featurette`, `behind_the_scenes`, `deleted_scene`, `interview`, `scene`, `short`, `clip`, `extra`). [path] is the file on this
 * server's disk, mapped through the library mapping. [season] is a series' season number, null for an extra of the whole series.
 */
@Serializable
data class MediaExtra(
    val jellyfinId: String,
    val name: String,
    val kind: String,
    val runtimeMs: Long? = null,
    val path: String = "",
    val season: Int? = null,
    /** Whether Jellyfin has a Primary image for it, so the wire says `image_url` only when the image route has something to serve. */
    val hasImage: Boolean = false,
)

/** Phase 131: one stored IMDb rating (0-10 aggregate + raw vote count), refreshed by the scheduled
 *  sync pipeline step / manual Re-sync — never fetched at detail/feed-read time. */
@Serializable
data class ImdbRating(
    val aggregateRating: Double,
    val voteCount: Long,
    val syncedAt: Long,
)

/** Phase 150: a mid/post-credits scene TMDB flags via the `duringcreditsstinger`/`aftercreditsstinger`
 *  keywords (ingested as ordinary tags per Phase 51 — see `MediaStore`/`Scanner`'s TMDB re-pull merge).
 *  [kind] is `"during"` or `"after"`; [atMs] is null until an admin (or a future detector) pins the
 *  exact moment — its mere presence is enough for the player to never auto-skip past it. */
@Serializable
data class Stinger(
    val atMs: Long? = null,
    val kind: String,
)

/** Phase 150 (FR-SEG1-1): where this title's intro and credits segments actually start, so Ravilo can
 *  offer Skip Intro / Skip Credits instead of a fixed "N seconds before the file ends" guess. Embedded
 *  on both [Episode] and [MediaItem] (a movie has no episodes but still has its own credits/intro) —
 *  nullable fields, JSON-blob only, exactly like Phase 149's `chapterStartMs`/`hasChapters`: no schema
 *  migration needed, a plain default-valued field addition.
 *  [source] — `"chapter"` (title pattern match) | `"heuristic"` (ffmpeg black/silence/position) |
 *  `"fingerprint"` (cross-episode audio match) | `"manual"` (admin-entered/edited). [confidence] is
 *  `0..1` for the two automatic-and-uncertain sources (`heuristic`/`fingerprint`) and null for
 *  `chapter`/`manual` (an exact marker or an admin's own eyes need no confidence score) — resolution
 *  precedence is manual > chapter > numeric confidence, never a null-vs-number comparison (dev-review
 *  addendum §4). [manuallyConfirmed] is set the moment an admin edits any field via the segment
 *  scrubber; a scan must never silently overwrite a manual correction — only an explicit Re-scan clears it.
 */
@Serializable
data class SegmentMarkers(
    val introStartMs: Long? = null,
    val introEndMs: Long? = null,
    val creditsStartMs: Long? = null,
    val stinger: Stinger? = null,
    val source: String? = null,
    val confidence: Double? = null,
    val manuallyConfirmed: Boolean = false,
)

@Serializable
enum class TrackKind { VIDEO, AUDIO, SUBTITLE, DATA }

@Serializable
data class Track(
    val streamIndex: Int,
    val specifier: String,
    val kind: TrackKind,
    val codec: String,
    val language: String?,
    val title: String?,
    val default: Boolean,
    val forced: Boolean,
    /** R187 (Quality facet) — only set for kind == VIDEO. [videoRange] is a simple "SDR"/"HDR" flag
     *  (from ffprobe's color_transfer: smpte2084/arib-std-b67 = HDR) — not a full HDR10/HDR10+/DV
     *  profile breakdown; R183's separate playback-negotiation code already owns that finer distinction
     *  for streaming decisions. This is display/filtering only. */
    val width: Int? = null,
    val height: Int? = null,
    val videoRange: String? = null,
    /** Phase 185 (FR-185-3): only set for kind == VIDEO, in bits/sec. From `FfprobeRunner`'s three-rung
     *  ladder (`streams[].bit_rate` → the video stream's `BPS`/`BPS-eng` tag → `format.bit_rate` as a
     *  floor) — never from Jellyfin, which carries no per-stream bitrate field at all. `null` after all
     *  three rungs means no video bitrate could be determined (should not happen on a real video file per
     *  the ladder's own live measurement — a scanner bug if it starts occurring, not a normal state). */
    val videoBitrate: Int? = null,
    /** Phase 185: which rung of the ladder supplied [videoBitrate] — `"stream"` (exact) / `"tag"`
     *  (exact, container-tagged) / `"format"` (a floor that includes audio/subtitle overhead) — so the
     *  admin can tell a measured bitrate from a container-level estimate. Null iff [videoBitrate] is. */
    val videoBitrateSource: String? = null,
    /** Phase 222 (FR-222-3): the file's own length in milliseconds, from ffprobe's `format.duration` in
     *  the same probe that fills the track list (`-show_format` has been on since phase 185). Set on the
     *  VIDEO track only, so every path that stores probed tracks stores the duration with them and no
     *  call site had to change; read through [fileDurationMs]. Null until the file is next examined.
     *  Never TMDB's runtime — that is a whole-minute broadcast figure, shorter than the file for most
     *  credits, and the segment editor's timeline was wrong for exactly as long as it used it. */
    val durationMs: Long? = null,
    /** Phase 255 (FR-255-1): this stream's OWN length hint in milliseconds — the matroska `DURATION` tag,
     *  else ffprobe's `streams[].duration` — for AUDIO and VIDEO tracks only. **A hint, never a verdict**:
     *  a muxer writes the tag for the file it meant to write (a stopped download keeps whole-file tags), and
     *  one measured file's tags were an hour short of its packets. Only a tail probe's packet times decide
     *  anything (see `TrackCoverage`); a surface shows this as a length only when the probe agreed. */
    val streamDurationMs: Long? = null,
    /** Phase 200 (FR-200-2): true for a subtitle track discovered as a sidecar file beside the video
     *  rather than probed out of the container itself. Additive/defaulted — no migration. A surface
     *  that wants to distinguish "in the file" from "beside the file" can; one that doesn't, doesn't
     *  have to. Never crosses into Ravilo (R239 FR-R239-5) — the viewer asks "is there Danish", not
     *  "is it muxed in". [streamIndex]/[specifier] for an external track are synthetic (continuing past
     *  the container's real stream indices, `specifier` prefixed `ext:`) and must never be sent to
     *  mkvpropedit/ffmpeg — there is no container stream to edit. */
    val external: Boolean = false,
    /** Phase 200 (FR-200-2): the sidecar file's own path, only set when [external] is true. */
    val externalPath: String? = null,
    /** Phase 200 (FR-200-3): parsed from the sidecar filename's `.hi`/`.cc`/`sdh` marker (R195's
     *  deferred SDH-detection prerequisite, supplied here for free). Always false for an embedded
     *  track — ffprobe has no SDH signal of its own. */
    val sdh: Boolean = false,
    /** Phase 144 amendment (DEB-10571, FR-144-A1): only set for kind == VIDEO — whether ffprobe marks the stream an attached
     *  picture (`disposition.attached_pic`). An MKV's image attachment (cover art kept where it belongs) reads in ffprobe as
     *  a video stream with this flag, and is not a track any player selects. Null on every other kind, and on a video track
     *  stored before the field existed: *not read*, never *not attached*. */
    val attachedPic: Boolean? = null,
    /** DEB-10765 (DEB-10754 FR-2): only set for kind == AUDIO — ffprobe's `streams[].channels`, the third part of an audio
     *  edition's fingerprint (language, codec, channels). Null until the file is next examined: *not read*, never *no channels*. */
    val channels: Int? = null,
)

/** Phase 222 (FR-222-3) — the one place a unit's measured length is read from: the video track's
 *  [Track.durationMs]. Null when the file has not been examined since the field existed. */
fun List<Track>.fileDurationMs(): Long? = firstOrNull { it.kind == TrackKind.VIDEO && (it.durationMs ?: 0L) > 0L }?.durationMs

@Serializable
data class Person(
    val tmdbId: Int,
    val name: String,
    val profilePath: String? = null,
    val character: String? = null,
    val role: String? = null,
    val job: String? = null,
    val department: String? = null,
    val order: Int = 0,
    val type: String = "Actor",
    /** Total episode count from TMDB aggregate_credits (Phase 76). */
    val episodeCount: Int = 0,
    /**
     * Phase 80: per-season episode counts for main cast, from TMDB season `aggregate_credits`.
     * Key = season number (as string), value = number of episodes this person appears in that season.
     * A season absent from the map = the actor is NOT in that season (TMDB returned no credit).
     * This is the accurate, TMDB-available granularity (recurring cast is season-level).
     */
    val seasonEpisodeCounts: Map<String, Int> = emptyMap(),
    /**
     * Phase 76/80: explicit per-episode presence OVERRIDES for main cast (operator-curated).
     * Key = season number (as string), value = list of episode numbers this person appears in.
     * TMDB cannot resolve recurring cast per episode, so this is populated only by manual toggles.
     * Empty = no override → fall back to season membership (`seasonEpisodeCounts`).
     * NOTE (Phase 80): empty no longer means "present in all episodes".
     */
    val episodePresence: Map<String, List<Int>> = emptyMap(),
)

@Serializable
data class Episode(
    val filename: String,
    val path: String,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val tracks: List<Track>,
    val issueCount: Int,
    val resolvedLanguage: String? = null,
    val title: String? = null,
    val overview: String? = null,
    val stillPath: String? = null,
    /** Phase 121: whether a still image (TMDB download or screen-grab, either lands at the same disk
     *  path) exists on disk for this episode — the actual "does Ravilo have a picture to show" signal,
     *  distinct from [stillPath] which is just TMDB's metadata URL. Refreshed by [dev.jellystructure.media.ArtworkDownloader.stampHasStill]
     *  wherever a scan/rescan/sync (re)builds the episode list, so triage/Library filtering stay O(1). */
    val hasStill: Boolean = false,
    val tmdbEpisodeId: Int? = null,
    /** Phase 76: episode-specific guest stars (from TMDB episode credits). */
    val guestStars: List<Person> = emptyList(),
    /** Phase 76: episode-specific crew (director, writer, etc.). */
    val crew: List<Person> = emptyList(),
    /** R82: Jellyfin item id for this episode (the playable id). Null until re-scanned after R82. */
    val jellyfinId: String? = null,
    /** R82: Episode runtime in minutes from TMDB. Null until re-scanned after R82. */
    val runtime: Int? = null,
    /** R148: episode first-air date (ISO yyyy-MM-dd) from TMDB. Null until re-scanned after R148. */
    val airDate: String? = null,
    /** Phase 108: JS "first-seen" timestamp (epoch seconds) — stamped once when this episode is first
     *  scanned, preserved on every later re-scan. The sort key for a series' Newly Added placement is
     *  max(episode.createdAt) across its episodes — a new episode re-floats the series. */
    val createdAt: Long? = null,
    /** Phase 108: Jellyfin's own DateCreated for this episode, when the episode-list fetch provides it. Display only. */
    val jellyfinCreatedAt: Long? = null,
    /** Phase 149: multi-episode files (e.g. `S01E01E02E03.mkv`) model as N Episodes sharing one `path`/
     *  `filename` — a "file group". [partIndex] is this episode's 0-based position within the group
     *  (ordered by episode number); [partCount] is the group size (1 for a normal single-episode file).
     *  Both default to the single-episode case so no migration/backfill is needed. */
    val partIndex: Int = 0,
    val partCount: Int = 1,
    /** Phase 149: this episode's start/end offset (ms) within the shared file, when the container has
     *  chapter markers whose count matches the contained-episode count. Null when the file has no usable
     *  chapters — the group still plays as one continuous unit, never an error. */
    val chapterStartMs: Long? = null,
    val chapterEndMs: Long? = null,
    /** Phase 149: whether [chapterStartMs]/[chapterEndMs] are populated for every episode in this file's
     *  group (all-or-nothing per file — either the chapter count matched and every episode got an offset,
     *  or none did). */
    val hasChapters: Boolean = false,
    /** Phase 150: this episode's own intro/credits segments (see [SegmentMarkers]). */
    val segments: SegmentMarkers = SegmentMarkers(),
    /** Phase 153 (FR-SCAN2-5): Jellyfin has an item for this file but no `IndexNumber` for it — its
     *  own scan-time resolve failed and Jellyfin never retries one, so the episode silently drops out
     *  of Jellyfin's NextUp/Resume (and therefore Ravilo's Continue Watching) forever. Set from the
     *  matched `JellyfinEpisodeItem` on every scan, so it clears itself once a repair lands. Only ever
     *  true when jellystructure DID parse a real episode number from the filename — an episode we can't
     *  number either is not repairable and is never flagged. */
    val jellyfinIndexMissing: Boolean = false,
    /** Phase 268 (FR-268-1) — this episode's file's size in bytes, from `stat` (never by reading it), taken
     *  whenever the file is recorded. Episodes that share a file (Phase 149) carry the same value. Null
     *  until the file is next recorded or the boot backfill reaches it. */
    val fileSizeBytes: Long? = null,
    /** DEB-8897 (FR-1) — the file this episode's [tracks] were read from; see [ProbeStamp]. Null until the next probe or the first pass (FR-3). */
    val probeStamp: ProbeStamp? = null,
)

/**
 * DEB-8897 (FR-1) — which file a probe read: its size, mtime and inode, taken with `stat` **before** the probe started (a write that
 * lands during the probe leaves a stamp that no longer matches, so the next pass reads the file again), and when the probe ran
 * (epoch seconds). The hourly pass compares it with the file's own stamp (FR-2).
 */
@Serializable
data class ProbeStamp(val size: Long, val mtime: Long, val inode: Long, val probedAt: Long) {
    /** True while [other] is the file this stamp read — size, mtime and inode all equal. [probedAt] is when, not which. */
    fun describes(other: ProbeStamp): Boolean = size == other.size && mtime == other.mtime && inode == other.inode
}

@Serializable
data class MediaItem(
    val id: String,
    val title: String,
    val originalTitle: String? = null,
    val year: Int?,
    val kind: MediaKind,
    val path: String,
    val jellyfinId: String? = null,
    /** Phase 225 (FR-225-3) — Jellyfin's `SortName`; null until the item's next scan (then the title is used). */
    val sortName: String? = null,
    val tmdbId: Int?,
    val originalLanguage: String?,
    val resolvedLanguage: String? = null,
    val posterPath: String?,
    val backdropPath: String? = null,
    val overview: String?,
    val genres: List<String> = emptyList(),
    val tmdbGenres: List<String> = emptyList(),  // Phase 94: TMDB's raw genre baseline (written only by scan/sync). User provenance is derived: added = genres − tmdbGenres, removed = tmdbGenres − genres.
    /** Phase 271 (FR-271-1) — the TMDB genre id of each entry in [genres], aligned by index; null for a
     *  genre the admin added by hand that names no TMDB genre. Never set by hand: MediaStore derives it
     *  on every write (`GenreCatalog.normalize`), so an edit to [genres] can't leave it out of step. */
    val genreIds: List<Int?> = emptyList(),
    /** Phase 271 — TMDB's ids for [tmdbGenres], aligned by index (both come from one details response). */
    val tmdbGenreIds: List<Int?> = emptyList(),
    val missingFromSource: Boolean = false,  // Phase 95: set when a scan no longer finds this item in Jellyfin. The scanner never deletes — it flags so the item surfaces in Triage for the admin to act on.
    val missingSince: Long? = null,          // Phase 95: epoch-seconds when first detected missing (for the triage subline).
    val missingReason: String? = null,       // DEB-11060 (FR-3): why [missingFromSource] is set — null = Jellyfin does not list it, "file" = Jellyfin lists it but its file is gone from disk.
    val tags: List<String> = emptyList(),
    val director: String? = null,
    val studio: String? = null,
    val studioTmdbId: Int? = null,
    val studioLogoPath: String? = null,
    // Every OTHER TMDB production company beyond the primary one (e.g. Netflix/Apple credited as
    // a secondary company, not lead studio) — Studio-facet filters match against this too, so a
    // streaming platform's originals are findable even when it's never index-0. Display/NFO/the
    // Metadata screen's Studios tab still use `studio` alone; this is filter-matching only.
    val secondaryStudios: List<String> = emptyList(),
    val network: String? = null,
    val networkTmdbId: Int? = null,
    val networkLogoPath: String? = null,
    // R325 (FR-R325-1/2) — the About section's two facts nothing held before: TMDB's release date (a film) or
    // first air date (a series) as `YYYY-MM-DD`, and the first production / origin country as ISO 3166-1
    // alpha-2. `creator` is a series' first `created_by` name. All three are TMDB-owned (cleared with the match).
    val releaseDate: String? = null,
    val country: String? = null,
    val creator: String? = null,
    val tracks: List<Track>,
    val episodes: List<Episode> = emptyList(),
    val issueCount: Int,
    val languageMix: Boolean = false,
    val scannedAt: Long,
    // Jellyfin's DateCreated (epoch seconds) = the real library "date added". Null until a scan
    // populates it; the "recently added" sort uses `addedAt ?: scannedAt`. (scannedAt is only the
    // scan timestamp, so it sorts by scan order, not add order.)
    val addedAt: Long? = null,
    val jellyfinLockData: Boolean = false,
    val jellyfinLockedFields: List<String> = emptyList(),
    val titlesByLang: Map<String, String> = emptyMap(),
    val cast: List<Person> = emptyList(),
    val crew: List<Person> = emptyList(),
    val imdbId: String? = null,
    val tvdbId: Int? = null,
    /** R82: Runtime in minutes (movies only; series episodes carry their own runtime). Null until re-scanned. */
    val runtime: Int? = null,
    /** R82: Season display names keyed by season number. Absent seasons fall back to "Season N". */
    val seasonNames: Map<Int, String> = emptyMap(),
    /**
     * DEB-5321 (FR-1): the admin's own season names, keyed by jellystructure's season number (`Episode.seasonNumber ?: 0`).
     * Apart from [seasonNames] (Jellyfin's, rebuilt by every full scan); no scan writes this one.
     */
    val seasonNameOverrides: Map<Int, String> = emptyMap(),
    // R149: Sonarr-sourced series status + next-airing (null = not yet enriched or Sonarr not configured).
    val sonarrStatus: String? = null,         // "continuing" | "ended"
    val sonarrNextAiringDate: String? = null, // yyyy-MM-dd (UTC-pinned date from Sonarr)
    /** DEB-1482 (FR-1): Sonarr's `airDateUtc` for the same episode, as sent (ISO-8601, UTC). Written and cleared with [sonarrNextAiringDate]. */
    val sonarrNextAiringUtc: String? = null,
    val sonarrNextAiringSeason: Int? = null,
    val sonarrNextAiringEpisode: Int? = null,
    val sonarrNextAiringTitle: String? = null,
    // Phase 106: raw per-country TMDB certifications (uppercase ISO-3166-1 → code), e.g. {"DK":"15","US":"PG-13"}.
    // The SHOWN rating is never stored — it's resolved on read from this map + the configured region
    // cascade (dev.jellystructure.resolver.CertificationResolver), so re-ordering the cascade changes
    // what's displayed everywhere with no re-scan.
    val certifications: Map<String, String> = emptyMap(),
    // Phase 108: JS-owned timestamps — createdAt is stamped once (first insert) and never moves;
    // updatedAt bumps only when the stored content actually changed (MediaStore.stampTimestamps).
    // Distinct from `addedAt` (Jellyfin's DateCreated) and `scannedAt` (scan-order, not add-order).
    val createdAt: Long? = null,
    val updatedAt: Long? = null,
    /** Phase 108: Jellyfin's own DateLastSaved, when available. Display only. */
    val jellyfinUpdatedAt: Long? = null,
    // Phase 115: sync-chain state for the drift banner. nfoWrittenAt/nfoHash are stamped by
    // NfoWriter.write() on every successful write (button + pipeline); jfSyncedAt is stamped whenever a
    // Jellyfin refresh is triggered for this item. Together they let the drift check distinguish "we
    // haven't written the NFO yet" from "Jellyfin hasn't re-read it yet" from real external drift.
    val nfoWrittenAt: Long? = null,
    val nfoHash: String? = null,
    val jfSyncedAt: Long? = null,
    // Phase 133: which of "poster"/"backdrop" were manually picked/uploaded by an operator, as opposed
    // to the TMDB default — preserved across every automatic scan/sync/re-pull at the MediaStore.addOrUpdate
    // choke point (mirrors preserveJsTags/mergeUserGenres); only an explicit re-pick/upload changes it.
    val lockedArtwork: List<String> = emptyList(),
    // Phase 130: one official trailer from TMDB /videos, refreshed on every scan/sync/re-pull (no usable
    // video ⇒ null, clearing a stale one). Manual Clear/Re-fetch via the admin routes bypass ingest.
    val trailer: MediaTrailer? = null,
    // Phase 131: IMDb rating from imdbapi.dev, refreshed only by the scheduled sync step or manual
    // Re-sync — a failed/absent lookup leaves the previous value intact (never blanks a good rating).
    val imdbRating: ImdbRating? = null,
    // Phase 142: the owning Jellyfin library's ItemId (= config LibraryMapping.jellyfinId), captured at
    // scan time. Gates Ravilo visibility for restricted (non-EnableAllFolders) Jellyfin users — see
    // MediaStore.visibleTo. Null on pre-142 rows until the one-time path-prefix backfill runs.
    val libraryId: String? = null,
    /** Phase 150: this item's own intro/credits segments (movies only in practice — a TV_SHOW's
     *  episodes each carry their own via [Episode.segments]; see [SegmentMarkers]). */
    val segments: SegmentMarkers = SegmentMarkers(),
    /** Phase 174: set by the explicit "Clear TMDB match" admin action — an operator has decided this
     *  item genuinely has no correct TMDB match (or the auto-match was wrong), so `pull_tmdb`'s
     *  scope=missing/all working set must never re-attempt a search for it, the way a bulk pipeline
     *  run otherwise would the moment `tmdbId` goes back to null. Cleared only by an explicit re-match
     *  (Find/fix match…, or manually setting a tmdbId again) — same "operator decision beats
     *  automation" precedent as [lockedArtwork]/segment locks. */
    val tmdbMatchLocked: Boolean = false,
    /** Phase 184: an operator's manual choice of which language to fetch TMDB metadata in — ISO-639-1,
     *  e.g. "en". Null (the default, and the only state 99% of the library will ever be in) means
     *  "resolve automatically" from the audio-track cascade, exactly as before this phase. Consulted
     *  ABOVE the resolver, at the point [dev.jellystructure.media.Scanner.rescanMetadata] decides its
     *  `langPriority` — the resolver itself is not modified, and its trace keeps rendering exactly as it
     *  does today (see [resolvedLanguage], still auto-derived, never touched by this field). Preserved
     *  across every automatic scan/sync/re-pull the same way [lockedArtwork]/[tmdbMatchLocked] are (see
     *  `preserveMetadataLanguage` at the MediaStore write choke points); cleared only by the operator
     *  choosing "Back to automatic" or by a Phase 174 `Clear TMDB match`. */
    val metadataLanguage: String? = null,
    /** Phase 184: epoch seconds [metadataLanguage] was last set — null whenever the field itself is
     *  null. Powers the admin card's "chosen 3 days ago" band; carried forward by the same guard. */
    val metadataLanguageSetAt: Long? = null,
    /** DEB-6462 (FR-1): the age an operator set here, with its kind. Never written by a scan: carried through every
     *  store write by `preserveAgeSetHere`, changed only by the age-rating routes. [dev.jellystructure.resolver.CertificationResolver.resolveAge]
     *  decides, on every read, whether it applies. */
    val ageSetHere: AgeSetHere? = null,
    /** DEB-11095 (DEB-11072 FR-1) — a home video's recorded date: `YYYY`, `YYYY-MM` or `YYYY-MM-DD`; null = Undated. Home videos only.
     *  [year] is its year. [recordedSource] is [RecordedSource.key]: `owner` (kept by the `RECORDED` hand edit), `file` or `jellyfin`. */
    val recorded: String? = null,
    val recordedSource: String? = null,
    /** Phase 269 (FR-269-3) — TMDB's keywords (themes: *heist*, *time travel*), id and name. `null` =
     *  never fetched (the backfill trigger, dev review item 3); empty = TMDB has none. */
    val keywords: List<Keyword>? = null,
    /** DEB-11501 (FR-2) — the extras Jellyfin resolved for this title (a film, music video, home video or series, a series with each season's).
     *  `null` = never read, or the last read failed and nothing was ever stored; empty = Jellyfin has none. Every scan of the title replaces
     *  the list; a failed read leaves the stored one (`MediaStore.preserveExtras`). An older binary ignores the field and keeps the row. */
    val extras: List<MediaExtra>? = null,
    /** Phase 269 (FR-269-3) — TMDB's own recommendations for this title, pages 1–3 in TMDB's order, as
     *  TMDB ids of the same kind. `null` = never fetched. */
    val tmdbRecommendations: List<Int>? = null,
    /** Phase 269 — a film's franchise (TMDB `belongs_to_collection`). */
    val collectionId: Int? = null,
    val collectionName: String? = null,
    /** Phase 269 — TMDB's own vote count and average, for the quality prior where IMDb has no rating. */
    val tmdbVoteCount: Int? = null,
    val tmdbVoteAverage: Double? = null,
    /** Phase 268 (FR-268-1) — a film's or music video's file size in bytes; null for a series (its size is
     *  its episodes', see [sizeBytes]) and until the file is recorded. Named apart from [sizeBytes], the
     *  title's derived size, so the two cannot be confused. */
    val fileSizeBytes: Long? = null,
    /** DEB-2916 (FR-1) — the admin's choice for a TV series: list and play it newest first. Null (the default) is
     *  *automatic*: newest first exactly when an Auto-fetch numbered by air date feeds the series. Carried over by a
     *  rescan at the store's write choke points, as [lockedArtwork] is. Stored in the `media` JSON: no migration. */
    val newestFirst: Boolean? = null,
    /** DEB-8897 (FR-1) — the file a film's or music video's [tracks] were read from; a series' episodes carry their own ([Episode.probeStamp]). */
    val probeStamp: ProbeStamp? = null,
)

/** Phase 269 (dev review item 3) — a matched film or series whose recommendation signals were never
 *  fetched: `pull_tmdb`'s "missing" scope treats it as missing for one pass. Music videos have none. */
fun MediaItem.needsRecommendationSignals(): Boolean =
    tmdbId != null && keywords == null && kind != MediaKind.MUSIC_VIDEO && kind != MediaKind.HOME_VIDEO

/** Phase 269 — one TMDB keyword. */
@Serializable
data class Keyword(val id: Int, val name: String)

/**
 * Phase 268 (FR-268-2) — a title's size on disk, the ONE rule every surface uses (the admin pages, the
 * Library sort, a content row's order, Ravilo's browse sort):
 * - a film or music video: its file;
 * - a series: the sum over its episodes' DISTINCT file paths — a 3-in-1 file (Phase 149) once, a duplicate
 *   copy of an episode in a second file counted (it takes up disk);
 * - `null` while any of its files has no size yet, never a partial sum shown as the whole.
 */
fun MediaItem.sizeBytes(): Long? = when (kind) {
    MediaKind.TV_SHOW -> episodes.sumOfDistinctFiles()
    MediaKind.MOVIE, MediaKind.MUSIC_VIDEO, MediaKind.HOME_VIDEO -> fileSizeBytes
}

/** Phase 268 (FR-268-4) — one season's size, by the same distinct-file rule. */
fun MediaItem.seasonSizeBytes(season: Int?): Long? = episodes.filter { it.seasonNumber == season }.sumOfDistinctFiles()

private fun List<Episode>.sumOfDistinctFiles(): Long? {
    if (isEmpty()) return null
    var total = 0L
    for ((_, eps) in groupBy { it.path }) total += eps.firstNotNullOfOrNull { it.fileSizeBytes } ?: return null
    return total
}

/**
 * DEB-2837 (FR-1) — a title's rating and the votes behind it, the ONE rule the recommendation engine
 * (FR-269-5), the `rating` condition and the `rating` row order share: IMDb's `aggregateRating` with its
 * `voteCount` when the title has an IMDb rating; otherwise TMDB's vote average with its count when that
 * count is above zero; otherwise `null`. The source is chosen first — a thinly voted IMDb rating does not
 * fall through to TMDB; [meetsMinVotes] then checks the votes of the source that gave the rating.
 */
fun MediaItem.rating(): Pair<Double, Long>? =
    imdbRating?.let { it.aggregateRating to it.voteCount }
        ?: tmdbVoteAverage?.takeIf { (tmdbVoteCount ?: 0) > 0 }?.let { it to (tmdbVoteCount ?: 0).toLong() }

/** FR-1 — the title has a rating and the source that gave it has at least [minVotes] votes. */
fun MediaItem.meetsMinVotes(minVotes: Int): Boolean = rating()?.let { (_, votes) -> votes >= minVotes } == true

/**
 * DEB-2837 (FR-6.3) — a franchise's display name: TMDB's `collectionName` with a trailing ` Collection` removed
 * (case-insensitive, a whole word, together with any space or dash in front of it). `null` when nothing is left
 * or there is no name at all: such a franchise gets no row and no label.
 */
fun franchiseDisplayName(collectionName: String?): String? {
    val name = collectionName?.trim() ?: return null
    val word = "collection"
    val cut = name.length - word.length
    val stripped = if (name.endsWith(word, ignoreCase = true) && (cut == 0 || !name[cut - 1].isLetterOrDigit())) {
        name.substring(0, cut).trimEnd { it == ' ' || it == '-' || it == '\u2013' || it == '\u2014' }
    } else name
    return stripped.takeIf { it.isNotBlank() }
}

/** FR-5 — the TMDB collection id a title belongs to, as the string a `franchise` condition carries. TMDB gives a
 *  collection to films only, so a series (or a music video) has none. */
fun MediaItem.franchiseId(): String? = if (kind == MediaKind.MOVIE) collectionId?.toString() else null

/** DEB-2837 (FR-6.2) — release order: year ascending (a title with no year last), then release date ascending where
 *  both titles have one, then name. */
val RELEASE_ORDER: Comparator<MediaItem> = Comparator { a, b ->
    val byYear = (a.year ?: Int.MAX_VALUE).compareTo(b.year ?: Int.MAX_VALUE)
    if (byYear != 0) return@Comparator byYear
    val da = a.releaseDate?.takeIf { it.isNotBlank() }
    val db = b.releaseDate?.takeIf { it.isNotBlank() }
    val byDate = if (da != null && db != null) da.compareTo(db) else 0
    if (byDate != 0) return@Comparator byDate
    (a.sortName?.takeIf { it.isNotBlank() } ?: a.title).lowercase().compareTo((b.sortName?.takeIf { it.isNotBlank() } ?: b.title).lowercase())
}

/** One franchise among a row's matches: the TMDB collection [id], its display name (FR-6.3) and its [films] in
 *  release order. */
class Franchise(val id: String, val name: String, val films: List<MediaItem>)

/** DEB-2837 (FR-6.2) — the franchises a split row serves, from the row's matches: films grouped by collection id,
 *  the ones with at least two films and a display name, the franchise with the most recently added film first
 *  (ties by name). The server builds the rows from this and the editor's Matches panel lists it. */
fun franchisesOf(matched: List<MediaItem>): List<Franchise> =
    matched.mapNotNull { item -> item.franchiseId()?.let { it to item } }
        .groupBy({ it.first }, { it.second })
        .mapNotNull { (id, films) ->
            if (films.size < 2) return@mapNotNull null
            val name = franchiseDisplayName(films.firstNotNullOfOrNull { it.collectionName }) ?: return@mapNotNull null
            Franchise(id, name, films.sortedWith(RELEASE_ORDER))
        }
        .sortedWith(compareByDescending<Franchise> { f -> f.films.maxOf { it.recencyKey() } }.thenBy { it.name })

/** DEB-9684 (FR-8) — the people a `director` split puts this title under: everyone in `crew` whose job is Director
 *  (a director added by hand in the admin has the type and no job). A person without a TMDB id has no row. */
fun MediaItem.splitDirectors(): List<Person> =
    crew.filter { it.tmdbId != 0 && (it.job?.equals("Director", ignoreCase = true) ?: (it.type == "Director")) }.distinctBy { it.tmdbId }

/** DEB-9684 (FR-8) — the people an `actor` split puts this title under: the first [billing] of `cast` by billing order. */
fun MediaItem.splitActors(billing: Int): List<Person> =
    cast.sortedBy { it.order }.take(billing).filter { it.tmdbId != 0 }.distinctBy { it.tmdbId }

/** FR-4 — the rating the `rating` row order sorts by: [rating] when it meets [minVotes] (callers pass the shared
 *  `DEFAULT_MIN_VOTES`, which lives in `:shared` because this module cannot see it), else `null`. */
fun MediaItem.ratingScore(minVotes: Int): Double? = rating()?.takeIf { (_, votes) -> votes >= minVotes }?.first

/** Phase 108: the sort key every "recently added" surface uses (Ravilo's Newly Added, Browse default,
 *  the admin Library default sort, related-by-genre). Movies sort by their own createdAt; a series
 *  sorts by its most-recently-added EPISODE (max(episode.createdAt)) so a new episode re-floats it —
 *  not by the series record's own createdAt. Falls back to scannedAt for pre-backfill legacy rows. */
fun MediaItem.recencyKey(): Long = when (kind) {
    MediaKind.MOVIE, MediaKind.MUSIC_VIDEO, MediaKind.HOME_VIDEO -> createdAt ?: scannedAt
    MediaKind.TV_SHOW -> episodes.mapNotNull { it.createdAt }.maxOrNull() ?: createdAt ?: scannedAt
}

@Serializable
data class MediaPage(
    val items: List<MediaItem>,
    val total: Int,
    val page: Int,
    val pageSize: Int,
)

/** One NFO file an item could have on disk (Phase 44 NFO raw viewer tree). */
@Serializable
data class NfoFileNode(
    val label: String,        // "movie.nfo" / "tvshow.nfo" / "S01E03 — Title"
    val readUrl: String,      // server-built read route; the client fetches this verbatim
    val exists: Boolean,
    val path: String,         // on-disk path, display only
    val season: Int? = null,
    val episode: Int? = null,
)

/** The full tree of NFO files for an item; series episodes are ordered by season/episode. */
@Serializable
data class NfoFileTree(
    val kind: MediaKind,
    val files: List<NfoFileNode>,
)
