package dev.jellystructure.server.routes

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.log.Logger
import dev.jellystructure.nowEpochSec
import dev.jellystructure.torrent.SeedingCheckResult
import dev.jellystructure.torrent.SeedingGuard
import dev.jellystructure.media.DuplicateEpisodes
import dev.jellystructure.media.FfmpegRunner
import dev.jellystructure.media.FfprobeRunner
import dev.jellystructure.media.FileProbe
import dev.jellystructure.media.MediaHistory
import dev.jellystructure.media.MkvHealthCache
import dev.jellystructure.media.MediaSegmentStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.MkvpropeditRunner
import dev.jellystructure.media.TriageDetection
import dev.jellystructure.media.posterArtworkExists
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.originalYear
import dev.jellystructure.model.TrackKind
import dev.jellystructure.resolver.LanguageResolver
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TriageTrack(
    val specifier: String,
    val streamIndex: Int,
    val kind: String,
    val codec: String,
    val title: String? = null,
)

@Serializable
data class CascadeMismatch(
    val resolvedLanguage: String,
    val expectedDefaultSpecifier: String,
    val actualDefaultLang: String? = null,
)

@Serializable
data class MultiDefaultIssue(val defaultSpecifiers: List<String>)

@Serializable
data class EpisodeTriageItem(
    val filename: String,
    val episodeCode: String,
    val title: String? = null,
    val untaggedTracks: List<TriageTrack>,
    val missingStill: Boolean,  // Phase 121: no image on disk at all (was missingOverview — TMDB plot text isn't an issue)
    val multiDefault: MultiDefaultIssue? = null,
    val coverAsVideo: String? = null,  // Phase 144: specifier of a cover-image track muxed as video (repairable), or null
    val segmentsLowConfidence: Boolean = false,  // Phase 150: this episode's own heuristic guess is below the trust threshold
    /** Bug fix (Ravilo auto-play-next loop): this entry is a redundant copy — another file already claims
     *  the same episode number. Not repairable from here: the FILES have to be fixed on disk. */
    val duplicateEpisode: Boolean = false,
)

@Serializable
data class TriageItem(
    val mediaId: String,
    val title: String,
    val year: Int?,
    val path: String,
    val kind: String = "movie",
    val posterPath: String? = null,
    val originalLanguage: String? = null,
    val untaggedTracks: List<TriageTrack>,
    val cascadeMismatch: CascadeMismatch? = null,
    val episodeIssues: List<EpisodeTriageItem> = emptyList(),
    val resolvedLanguage: String? = null,
    val languageMix: Boolean = false,
    val multiDefault: MultiDefaultIssue? = null,
    val missingArtwork: Boolean = false,   // R123: no poster.jpg on disk — needs artwork
    val missingFromSource: Boolean = false, // Phase 95: gone from Jellyfin — kept (scanner never deletes), needs review
    val coverAsVideo: String? = null,       // Phase 144: movie — specifier of a cover-image track muxed as video, or null
    val segmentsLowConfidence: Boolean = false,  // Phase 150: movie — its own heuristic guess is below the trust threshold
    val noSegments: Boolean = false,             // Phase 150: title-level — no marker anywhere yet (movie, or whole series)
    /** Phase 278 (FR-278-12) — a music entry: `needs_you` · `no_match` · `no_cover` (albums, [kind] `album`) or
     *  `no_picture` (artists, [kind] `artist`). The dock opens the album or artist page, not `/media/`. */
    val musicIssue: String? = null,
    /** Phase 280 (FR-280-7) — an audiobook entry ([kind] `audiobook`): `missing_part` · `two_in_one` · `no_cover`.
     *  The dock opens the Audiobook page. */
    val audiobookIssue: String? = null,
)

// Phase 117: one row per triage issue type, always present (even at 0), carrying its own display copy
// and BOTH counting bases — `instances` (what the dashboard headline sums; episode/track-level for
// untagged/missingStill) and `titles` (how many distinct items/series the Library will actually show
// for this type — a series with 200 untagged episode tracks is 200 instances but 1 title).
@Serializable
data class TriageTypeCount(
    val key: String,
    val label: String,
    val description: String,
    val instances: Int,
    val titles: Int,
    // Phase 285 (FR-285-9) — the same counts among films / series only; 0 for a type that is not per file.
    val movies: Int = 0,
    val series: Int = 0,
    @SerialName("movie_titles") val movieTitles: Int = 0,
    @SerialName("series_titles") val seriesTitles: Int = 0,
)

@Serializable
data class TriageCount(
    val types: List<TriageTypeCount>,
    val total: Int,
    // DEB-5709 (FR-4) — additive, admin only: a full scan found that Jellyfin stopped listing most of the library and flagged none of it.
    // Absent while no hold stands; never part of the cached count, which is keyed on the library, not on the scan's last read.
    val heldBack: dev.jellystructure.media.HeldBack? = null,
)

@Serializable
private data class HeldBackFlagged(val flagged: Int)

@Serializable
private data class AssignLanguageRequest(val language: String)

@Serializable
private data class AssignLanguageResponse(val ok: Boolean, val language: String)

fun Route.triageRoutes(store: MediaStore, jellyfinClient: JellyfinClient, configStore: ConfigStore, mediaHistory: MediaHistory, seedingGuard: SeedingGuard, segmentStore: MediaSegmentStore, music: dev.jellystructure.media.MusicPipeline? = null, awaitFirstBuild: suspend () -> Unit = {}, audioEditions: dev.jellystructure.media.AudioEditionStore? = null) {
    route("/triage") {
        // Phase 285 — the count the Dashboard's last build held (kind-split). DEB-7043 (FR-285-22): a request never computes it; only before
        // the first build after a boot is there nothing to answer with, and then it waits for that build ([awaitFirstBuild]) rather than starting one.
        get("/count") {
            val held = heldTriageCount() ?: run { awaitFirstBuild(); heldTriageCount() }
            if (held == null) call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "the first count has not been built yet"))
            else call.respond(held.copy(heldBack = dev.jellystructure.media.LibraryHold.current))
        }

        // DEB-5709 (FR-4) — the admin's answer to a held-back scan: read Jellyfin again right now and flag what it does not list, with no
        // floor. A read that fails answers 503 and flags nothing, so the hold stays.
        post("/held-back/flag") {
            val cfg = configStore.current.apiKeys
            val listed = if (cfg.jellyfinUrl.isBlank() || cfg.jellyfinToken.isBlank()) null else jellyfinClient.getItems(cfg.jellyfinUrl, cfg.jellyfinToken)
            if (listed == null) {
                Logger.error(dev.jellystructure.media.JELLYFIN_READ_FAILED_SENTENCE, "scan")
                return@post call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to dev.jellystructure.media.JELLYFIN_READ_FAILED_SENTENCE))
            }
            val fileCheck = dev.jellystructure.media.fileCheckWithWarnings(configStore.current.libraries)   // DEB-11060 (FR-2): the same two reasons
            val flagged = store.flagMissingFromSource(listed.mapNotNull { it.id }.toSet(), nowEpochSec(), fileGone = fileCheck::of)
            dev.jellystructure.media.LibraryHold.set(null)
            Logger.info("Flagged ${flagged.size} titles missing by hand.", "scan")
            call.respond(HeldBackFlagged(flagged.size))
        }

        get {
            // Phase 150: same segmentsEnabled gate as /triage/count — kept in lockstep so the dock never
            // shows "no segments"/"low-confidence segments" entries the breakdown badge reports as 0.
            val segmentsEnabled = configStore.current.scan.pipeline.any { it.step == "detect_segments" && it.enabled }
            val items = store.allItems().filter { it.kind != MediaKind.HOME_VIDEO }   // DEB-9243 (FR-7)
                .mapNotNull { it.toTriageItem(segmentsEnabled, segmentStore) }
            call.respond(items + musicTriageItems(music, configStore) + audiobookTriageItems(music, configStore))
        }

        get("/{mediaId}/suggest") {
            val mediaId = call.parameters["mediaId"]
                ?: return@get call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(mediaId)
                ?: return@get call.respond(HttpStatusCode.NotFound)
            call.respond(mapOf("language" to item.originalLanguage))
        }

        post("/{mediaId}/episodes/{epFilename}/tracks/{specifier}/language") {
            val mediaId = call.parameters["mediaId"]
                ?: return@post call.respond(HttpStatusCode.BadRequest)
            val epFilename = call.parameters["epFilename"]
                ?: return@post call.respond(HttpStatusCode.BadRequest)
            val specifier = call.parameters["specifier"]
                ?: return@post call.respond(HttpStatusCode.BadRequest)

            val item = store.resolve(mediaId)
                ?: return@post call.respond(HttpStatusCode.NotFound)
            val ep = item.episodes.firstOrNull { it.filename == epFilename }
                ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "episode not found"))
            val track = ep.tracks.firstOrNull { it.specifier == specifier }
                ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "track not found"))

            val req = call.receive<AssignLanguageRequest>()
            val lang = req.language.trim()
            // Security fix (2026-08-02 review, finding L2) — only checked for blank; this value reaches
            // an UNQUOTED `--set language=$lang` in TrackCommandBuilder (MkvpropeditRunner/FfmpegRunner),
            // so shell metacharacters here execute. TrackRoutes/MediaRoutes' own language-write routes
            // already validate the format before it reaches that sink — apply the same check here.
            if (lang.isBlank() || !lang.matches(Regex("[a-zA-Z]{2,8}(-[a-zA-Z0-9]{2,8})*"))) {
                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid language code"))
                return@post
            }

            val ext = ep.path.substringAfterLast('.').lowercase()

            // FR-1 (DEB-2051) — an AVI cannot keep the tag: refuse before any remux or work file.
            if (call.refuseLanguageEditIfContainerCannot(ep.path, mediaHistory, mediaId, "ep=$epFilename specifier=$specifier language=$lang")) return@post

            when (val guard = seedingGuard.check(ep.path, configStore.current)) {
                is SeedingCheckResult.Blocked -> { call.respond(HttpStatusCode.Conflict, mapOf("error" to guard.message)); return@post }
                is SeedingCheckResult.Unreachable -> { call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "qBittorrent unreachable: ${guard.reason}")); return@post }
                else -> Unit
            }

            var failureDetail: String? = null
            val ok = if (ext == "mkv") MkvpropeditRunner.setLanguage(ep.path, track.streamIndex, lang)
                     else FfmpegRunner.setLanguage(ep.path, track.specifier, lang).also { failureDetail = it.detail }.ok

            if (!ok) {
                val tool = if (ext == "mkv") "mkvpropedit" else "ffmpeg"
                call.respondToolFailed(tool, failureDetail)
                return@post
            }

            val probeStamp = FileProbe.stampBefore(ep.path)   // DEB-8897 (FR-1)
            val newTracks = FfprobeRunner.probe(ep.path)
            val updatedEp = ep.copy(tracks = newTracks, probeStamp = probeStamp)
            val updatedEpisodes = item.episodes.map { if (it.filename == epFilename) updatedEp else it }
            val totalIssues = updatedEpisodes.sumOf { e ->
                e.tracks.count { (it.kind == TrackKind.AUDIO || it.kind == TrackKind.SUBTITLE) && it.language == null }
            }
            // Keep item.tracks in sync with the first episode's tracks so repull language resolution is correct
            val updatedItemTracks = if (updatedEpisodes.firstOrNull()?.filename == epFilename) newTracks else item.tracks
            val updatedItem = item.copy(episodes = updatedEpisodes, issueCount = totalIssues, tracks = updatedItemTracks)
            store.updateOne(updatedItem)
            audioEditions?.languageChanged(mediaId, epFilename, ep.tracks, newTracks, track.streamIndex)   // DEB-10765 (FR-3)
            mediaHistory.record(mediaId, "ep_assign_language", "ep=$epFilename specifier=$specifier lang=$lang")

            val cfg = configStore.current
            if (!item.jellyfinId.isNullOrBlank() && cfg.apiKeys.jellyfinUrl.isNotBlank() && cfg.apiKeys.jellyfinToken.isNotBlank()) {
                jellyfinClient.refreshItem(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, item.jellyfinId)
            }

            call.respond(AssignLanguageResponse(ok = true, language = lang))
        }

        post("/{mediaId}/tracks/{specifier}/language") {
            val mediaId = call.parameters["mediaId"]
                ?: return@post call.respond(HttpStatusCode.BadRequest)
            val specifier = call.parameters["specifier"]
                ?: return@post call.respond(HttpStatusCode.BadRequest)

            val item = store.resolve(mediaId)
                ?: return@post call.respond(HttpStatusCode.NotFound)

            val track = item.tracks.firstOrNull { it.specifier == specifier }
                ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "track not found"))

            val req = call.receive<AssignLanguageRequest>()
            val lang = req.language.trim()
            // Security fix (2026-08-02 review, finding L2) — only checked for blank; this value reaches
            // an UNQUOTED `--set language=$lang` in TrackCommandBuilder (MkvpropeditRunner/FfmpegRunner),
            // so shell metacharacters here execute. TrackRoutes/MediaRoutes' own language-write routes
            // already validate the format before it reaches that sink — apply the same check here.
            if (lang.isBlank() || !lang.matches(Regex("[a-zA-Z]{2,8}(-[a-zA-Z0-9]{2,8})*"))) {
                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid language code"))
                return@post
            }

            val ext = item.path.substringAfterLast('.').lowercase()

            // FR-1 (DEB-2051) — an AVI cannot keep the tag: refuse before any remux or work file.
            if (call.refuseLanguageEditIfContainerCannot(item.path, mediaHistory, mediaId, "specifier=$specifier language=$lang")) return@post

            when (val guard = seedingGuard.check(item.path, configStore.current)) {
                is SeedingCheckResult.Blocked -> { call.respond(HttpStatusCode.Conflict, mapOf("error" to guard.message)); return@post }
                is SeedingCheckResult.Unreachable -> { call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "qBittorrent unreachable: ${guard.reason}")); return@post }
                else -> Unit
            }

            var failureDetail: String? = null
            val ok = if (ext == "mkv") {
                MkvpropeditRunner.setLanguage(item.path, track.streamIndex, lang)
            } else {
                FfmpegRunner.setLanguage(item.path, track.specifier, lang).also { failureDetail = it.detail }.ok
            }

            if (!ok) {
                val tool = if (ext == "mkv") "mkvpropedit" else "ffmpeg"
                call.respondToolFailed(tool, failureDetail)
                return@post
            }

            val probeStamp = FileProbe.stampBefore(item.path)   // DEB-8897 (FR-1)
            val newTracks = FfprobeRunner.probe(item.path)
            val newIssueCount = newTracks.count {
                (it.kind == TrackKind.AUDIO || it.kind == TrackKind.SUBTITLE) && it.language == null
            }
            val updated = item.copy(tracks = newTracks, issueCount = newIssueCount, probeStamp = probeStamp)
            store.updateOne(updated)
            audioEditions?.languageChanged(mediaId, "", item.tracks, newTracks, track.streamIndex)   // DEB-10765 (FR-3)
            mediaHistory.record(mediaId, "assign_language", "specifier=$specifier lang=$lang")

            val cfg = configStore.current
            if (!item.jellyfinId.isNullOrBlank() && cfg.apiKeys.jellyfinUrl.isNotBlank()) {
                jellyfinClient.refreshItem(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, item.jellyfinId)
            }

            call.respond(AssignLanguageResponse(ok = true, language = lang))
        }
    }
}

private fun MediaItem.toTriageItem(segmentsEnabled: Boolean = false, segmentStore: MediaSegmentStore): TriageItem? {
    if (kind == MediaKind.TV_SHOW) {
        val dupEpisodeIndices = DuplicateEpisodes.extraIndices(episodes)
        val epIssues = episodes.mapIndexedNotNull { epIdx, ep ->
            val untagged = ep.tracks
                .filter { (it.kind == TrackKind.AUDIO || it.kind == TrackKind.SUBTITLE) && it.language == null }
                .map { t -> TriageTrack(specifier = t.specifier, streamIndex = t.streamIndex, kind = t.kind.name.lowercase(), codec = t.codec, title = t.title) }
            val missingStill = !ep.hasStill
            val multiDefault = ep.detectMultiDefaultAudio()
            val coverAsVideo = TriageDetection.coverVideoSpecifier(ep.tracks)  // Phase 144
            val segmentsLowConfidence = segmentsEnabled &&  // Phase 150/163
                TriageDetection.isLowConfidenceSegments(segmentStore.segmentsForEpisode(id, ep.filename, ep.episodeNumber ?: 0))
            val duplicateEpisode = epIdx in dupEpisodeIndices
            if (untagged.isEmpty() && !missingStill && multiDefault == null && coverAsVideo == null &&
                !segmentsLowConfidence && !duplicateEpisode) return@mapIndexedNotNull null
            val code = if (ep.seasonNumber != null && ep.episodeNumber != null) {
                "S${ep.seasonNumber.toString().padStart(2, '0')}E${ep.episodeNumber.toString().padStart(2, '0')}"
            } else ep.filename.substringBeforeLast('.')
            EpisodeTriageItem(
                filename = ep.filename,
                episodeCode = code,
                title = ep.title,
                untaggedTracks = untagged,
                missingStill = missingStill,
                multiDefault = multiDefault,
                coverAsVideo = coverAsVideo,
                segmentsLowConfidence = segmentsLowConfidence,
                duplicateEpisode = duplicateEpisode,
            )
        }
        val missingArtwork = !posterArtworkExists(this)
        val noSegments = segmentsEnabled && TriageDetection.hasNoSegments(this, segmentStore)  // Phase 150/163
        if (epIssues.isEmpty() && !missingArtwork && !missingFromSource && !noSegments) return null
        return TriageItem(
            mediaId = id,
            title = title,
            year = year,
            path = path,
            kind = "tv",
            posterPath = posterPath,
            originalLanguage = originalLanguage,
            untaggedTracks = emptyList(),
            episodeIssues = epIssues,
            resolvedLanguage = resolvedLanguage,
            languageMix = languageMix,
            missingArtwork = missingArtwork,
            missingFromSource = missingFromSource,
            noSegments = noSegments,
        )
    }
    val untagged = tracks
        .filter { (it.kind == TrackKind.AUDIO || it.kind == TrackKind.SUBTITLE) && it.language == null }
        .map { t ->
            TriageTrack(
                specifier = t.specifier,
                streamIndex = t.streamIndex,
                kind = t.kind.name.lowercase(),
                codec = t.codec,
                title = t.title,
            )
        }
    val mismatch = detectCascadeMismatch()
    val multiDefault = detectMultiDefaultAudio()
    val missingArtwork = !posterArtworkExists(this)
    val coverAsVideo = TriageDetection.coverVideoSpecifier(tracks)  // Phase 144
    val segmentsLowConfidence = segmentsEnabled && TriageDetection.isLowConfidenceSegments(segmentStore.segmentsForItem(id))  // Phase 150/163
    val noSegments = segmentsEnabled && TriageDetection.hasNoSegments(this, segmentStore)  // Phase 150/163
    if (untagged.isEmpty() && mismatch == null && multiDefault == null && !missingArtwork && !missingFromSource &&
        coverAsVideo == null && !segmentsLowConfidence && !noSegments) return null
    return TriageItem(
        mediaId = id,
        title = title,
        year = year,
        path = path,
        kind = "movie",
        posterPath = posterPath,
        originalLanguage = originalLanguage,
        untaggedTracks = untagged,
        cascadeMismatch = mismatch,
        multiDefault = multiDefault,
        missingArtwork = missingArtwork,
        missingFromSource = missingFromSource,
        coverAsVideo = coverAsVideo,
        segmentsLowConfidence = segmentsLowConfidence,
        noSegments = noSegments,
    )
}

private fun MediaItem.detectMultiDefaultAudio(): MultiDefaultIssue? {
    val defaults = tracks.filter { it.kind == TrackKind.AUDIO && it.default }
    if (defaults.size < 2) return null
    return MultiDefaultIssue(defaultSpecifiers = defaults.map { it.specifier })
}

private fun Episode.detectMultiDefaultAudio(): MultiDefaultIssue? {
    val defaults = tracks.filter { it.kind == TrackKind.AUDIO && it.default }
    if (defaults.size < 2) return null
    return MultiDefaultIssue(defaultSpecifiers = defaults.map { it.specifier })
}

private fun MediaItem.detectCascadeMismatch(): CascadeMismatch? {
    if (languageMix || resolvedLanguage.isNullOrBlank()) return null
    val audioTracks = tracks.filter { it.kind == TrackKind.AUDIO }
    val expectedTrack = audioTracks.firstOrNull { LanguageResolver.sameLanguage(it.language, resolvedLanguage) } ?: return null
    val currentDefault = audioTracks.firstOrNull { it.default }
    if (currentDefault != null && currentDefault.specifier == expectedTrack.specifier) return null
    return CascadeMismatch(
        resolvedLanguage = resolvedLanguage,
        expectedDefaultSpecifier = expectedTrack.specifier,
        actualDefaultLang = currentDefault?.language,
    )
}

/**
 * What the triage count (and, since DEB-2498 FR-285-16, the Dashboard's background build) reads: the library, every health check's
 * revision — MKV, file damage, track coverage, A/V sync, timeline holes — and the music and audiobook stores. A change in any of them is a reason to count again.
 */
internal fun triageVersionKey(store: MediaStore, music: dev.jellystructure.media.MusicPipeline?): String =
    "${store.libraryVersion}:${dev.jellystructure.media.FileDamage.revision}:${dev.jellystructure.media.TrackCoverageFlags.revision}:${dev.jellystructure.media.AvSyncFlags.revision}:${dev.jellystructure.media.TimelineHolesFlags.revision}:${music?.store?.version}:${music?.audiobooks?.store?.version}:${dev.jellystructure.media.MkvHealthCache.sweptAt()}"   // Phase 255 — a coverage finding changes the count too

/** Phase 278 (FR-278-11/12) — the music library's attention entries; absent entirely when no music library is mapped. */
/**
 * What one title contributes to every triage type — read once per library version (DEB-7043, FR-285-21). Each field is the
 * [TriageDetection] answer for this title, so a count over films, over series or over everything is a sum of these and does no
 * I/O: the poster `stat()` and the per-episode segment queries happen here, once, not once per kind and once per type.
 * Holds the title's name and kind rather than the item, so a held snapshot does not keep the library's items alive.
 */
internal class ItemTriage(
    val title: String, val kind: MediaKind, val jellyfinId: String?, val languageMix: Boolean, val missingFromSource: Boolean,
    val untagged: Int, val mismatch: Boolean, val multiDefault: Boolean, val missingArtwork: Boolean, val missingStill: Int,
    val zeroAudio: Int, val coverAsVideo: Int, val dupEpisode: Int, val unresolvedId: Int, val lowConf: Int, val noSegments: Boolean,
    val mkv: Int, val damage: Int, val holes: Int, val early: Int, val wrong: Int, val offset: Int, val drift: Int,
) {
    /** The Library's `filter=<key>` predicate for this title — what a Dashboard sentence names titles by (Phase 117's rule). A key with no title list names none. */
    fun hits(key: String): Boolean = when (key) {
        "untagged" -> untagged > 0
        "cascade_mismatch" -> mismatch
        "multi_default" -> multiDefault
        "language_mix" -> languageMix
        "missing_artwork" -> missingArtwork
        "missing_from_source" -> missingFromSource
        "missing_still" -> missingStill > 0
        "duplicate_episode" -> dupEpisode > 0
        "unresolved_jellyfin_id" -> unresolvedId > 0
        "zero_audio" -> zeroAudio > 0
        "cover_as_video" -> coverAsVideo > 0
        "segments_lowconf" -> lowConf > 0
        "mkv_track_layout" -> mkv > 0
        "file_damage" -> damage > 0
        "timeline_holes" -> holes > 0
        "track_ends_early" -> early > 0
        "duration_header_wrong" -> wrong > 0
        "av_offset" -> offset > 0
        "av_drift" -> drift > 0
        else -> false
    }
}

/** Which titles a Dashboard row's names come from: the pools its count is made over. */
internal enum class NamePool(val has: (MediaKind) -> Boolean) {
    ALL({ true }),
    FILMS({ it == MediaKind.MOVIE || it == MediaKind.MUSIC_VIDEO }),
    SERIES({ it == MediaKind.TV_SHOW }),
}

/** The health checks' path sets and the segments gate, read once for one computation. `null` = unknown (a cold cache): that type is left out, never sent as 0. */
private class TriageSets(configStore: ConfigStore) {
    // Phase 150: only meaningful once detect_segments is actually enabled — otherwise EVERY title has "no segments".
    val segmentsEnabled = configStore.current.scan.pipeline.any { it.step == "detect_segments" && it.enabled }
    // Phase 203 — brokenPathsOrNull() never triggers a sweep and never blocks.
    val mkv: Set<String>? = MkvHealthCache.brokenPathsOrNull()?.keys
    val damaged: Set<String>? = dev.jellystructure.media.FileDamage.damagedPathsOrNull()
    val holes: Set<String>? = dev.jellystructure.media.TimelineHolesFlags.holePathsOrNull()
    private val coverage = dev.jellystructure.media.TrackCoverageFlags.flaggedOrNull()
    val early: Set<String>? = coverage?.filterValues { dev.jellystructure.media.TrackCoverageFlags.endsEarly(it) }?.keys
    val wrong: Set<String>? = coverage?.filterValues { dev.jellystructure.media.TrackCoverageFlags.headerWrong(it) }?.keys
    private val avSync = dev.jellystructure.media.AvSyncFlags.flaggedOrNull()
    val offset: Set<String>? = avSync?.filterValues { it.state == dev.jellystructure.media.AvSyncState.OFFSET }?.keys
    val drift: Set<String>? = avSync?.filterValues { it.state == dev.jellystructure.media.AvSyncState.DRIFT }?.keys
}

private fun itemTriage(it: MediaItem, sets: TriageSets, segmentStore: MediaSegmentStore) = ItemTriage(
    title = it.title, kind = it.kind, jellyfinId = it.jellyfinId, languageMix = it.languageMix, missingFromSource = it.missingFromSource,
    untagged = TriageDetection.untaggedCount(it), mismatch = TriageDetection.hasCascadeMismatch(it), multiDefault = TriageDetection.hasMultiDefault(it),
    missingArtwork = !posterArtworkExists(it), missingStill = TriageDetection.missingStillCount(it),
    zeroAudio = TriageDetection.zeroAudioCount(it), coverAsVideo = TriageDetection.coverAsVideoCount(it),
    dupEpisode = TriageDetection.duplicateEpisodeCount(it), unresolvedId = TriageDetection.unresolvedJellyfinIdCount(it),
    lowConf = if (sets.segmentsEnabled) TriageDetection.lowConfidenceSegmentsCount(it, segmentStore) else 0,
    noSegments = sets.segmentsEnabled && TriageDetection.hasNoSegments(it, segmentStore),
    mkv = sets.mkv?.let { s -> TriageDetection.mkvLayoutBrokenCount(it, s) } ?: 0,
    damage = sets.damaged?.let { s -> TriageDetection.fileDamageCount(it, s) } ?: 0,
    holes = sets.holes?.let { s -> TriageDetection.timelineHolesCount(it, s) } ?: 0,
    early = sets.early?.let { s -> TriageDetection.trackCoverageCount(it, s) } ?: 0,
    wrong = sets.wrong?.let { s -> TriageDetection.trackCoverageCount(it, s) } ?: 0,
    offset = sets.offset?.let { s -> TriageDetection.avSyncCount(it, s) } ?: 0,
    drift = sets.drift?.let { s -> TriageDetection.avSyncCount(it, s) } ?: 0,
)

/**
 * One computation's result, held against the version key it was made from (DEB-7043, FR-285-21): the count the page and the Dashboard
 * share, and the per-title answers the Dashboard's row sentences take their three names from. [namesFor] is memoised for the life of the snapshot.
 */
internal class TriageSnapshot(val count: TriageCount, private val items: List<ItemTriage>) {
    private val named = kotlin.concurrent.AtomicReference<Map<String, List<String>>>(emptyMap())

    /** Up to three titles of [pool] that the type [key] flags — in library order, as the old per-row scan gave them. */
    fun namesFor(key: String, pool: NamePool): List<String> {
        val memo = "${pool.name}:$key"
        named.value[memo]?.let { return it }
        val names = items.asSequence().filter { pool.has(it.kind) && it.hits(key) }.map { it.title }.filter { it.isNotBlank() }.take(3).toList()
        while (true) {   // copy-on-write: only the build worker asks, but a second asker must never see a half-written map
            val cur = named.value
            if (named.compareAndSet(cur, cur + (memo to names))) return names
        }
    }
}

private var triageCountCache: Pair<String, TriageSnapshot>? = null

/** How many times a version key has made the library be walked — for tests and the build's log line. */
internal val triagePasses = kotlin.concurrent.AtomicInt(0)

/** For tests: forget the held snapshot, as a fresh boot has none. */
internal fun resetTriageCountForTests() { triageCountCache = null }

/** DEB-7043 (FR-285-22) — what the most recent build held. Never computes; `null` before the first build has counted. */
internal fun heldTriageCount(): TriageCount? = triageCountCache?.second?.count

/**
 * Phase 117/146/285 — the per-type counts, computed once per library version and shared by `/triage/count` and the
 * Dashboard (FR-285-1). FR-285-9: every file-level type is also counted per kind, so the Films and Series chips count
 * honestly — `movies`/`series` are that type's instances among films / series, `movieTitles`/`seriesTitles` the titles.
 *
 * DEB-7043 (FR-285-21/22): the library is walked once per version key, for all three counts and the row names, and only the
 * Dashboard's build calls this — a request reads [heldTriageCount].
 */
internal suspend fun triageSnapshotFor(store: MediaStore, configStore: ConfigStore, segmentStore: MediaSegmentStore, music: dev.jellystructure.media.MusicPipeline?): TriageSnapshot {
    // Phase 254 — a deep check's finding changes the count without touching the library version.
    // Phase 317 — and the A/V sync revision, which bumps on every measured file: the library's zero moves
    // with the sweep, so a verdict can change without any file changing.
    val ver = triageVersionKey(store, music)
    triageCountCache?.let { (v, c) -> if (v == ver) return c }
    triagePasses.incrementAndGet()
    val sets = TriageSets(configStore)
    val items = store.allItems().filter { it.kind != MediaKind.HOME_VIDEO }.map { itemTriage(it, sets, segmentStore) }
    val types = mediaTriageTypes(items, sets)
    val movies = mediaTriageTypes(items.filter { it.kind == MediaKind.MOVIE }, sets).associateBy { it.key }
    val series = mediaTriageTypes(items.filter { it.kind == MediaKind.TV_SHOW }, sets).associateBy { it.key }
    val split = types.map { t -> t.copy(movies = movies[t.key]?.instances ?: 0, series = series[t.key]?.instances ?: 0, movieTitles = movies[t.key]?.titles ?: 0, seriesTitles = series[t.key]?.titles ?: 0) }
    val result = (split + musicTriageCounts(music, configStore) + audiobookTriageCounts(music, configStore)).let { all3 -> TriageCount(types = all3, total = all3.sumOf { it.instances }) }
    return TriageSnapshot(result, items).also { triageCountCache = Pair(ver, it) }
}

internal suspend fun triageCountFor(store: MediaStore, configStore: ConfigStore, segmentStore: MediaSegmentStore, music: dev.jellystructure.media.MusicPipeline?): TriageCount =
    triageSnapshotFor(store, configStore, segmentStore, music).count

/** The media (film/series) types over [rows] — in memory only; called three times per computation: everything, films only, series only. */
private fun mediaTriageTypes(rows: List<ItemTriage>, sets: TriageSets): List<TriageTypeCount> {
    val untaggedInstances = rows.sumOf { it.untagged }
    val untaggedTitles = rows.count { it.untagged > 0 }
    val mismatchTitles = rows.count { it.mismatch }
    val multiDefaultTitles = rows.count { it.multiDefault }
    val languageMixTitles = rows.count { it.languageMix }
    val missingArtworkTitles = rows.count { it.missingArtwork }
    val missingFromSourceTitles = rows.count { it.missingFromSource }   // Phase 95
    val missingStillInstances = rows.sumOf { it.missingStill }
    val missingStillTitles = rows.count { it.missingStill > 0 }
    val dupGroups = rows.filter { !it.jellyfinId.isNullOrBlank() }.groupBy { it.jellyfinId }.filterValues { it.size > 1 }
    val zeroAudioInstances = rows.sumOf { it.zeroAudio }
    val zeroAudioTitles = rows.count { it.zeroAudio > 0 }
    val coverAsVideoInstances = rows.sumOf { it.coverAsVideo }  // Phase 144
    val coverAsVideoTitles = rows.count { it.coverAsVideo > 0 }
    val dupEpisodeInstances = rows.sumOf { it.dupEpisode }
    val dupEpisodeTitles = rows.count { it.dupEpisode > 0 }
    val unresolvedIdInstances = rows.sumOf { it.unresolvedId }
    val unresolvedIdTitles = rows.count { it.unresolvedId > 0 }
    val segmentsLowConfInstances = rows.sumOf { it.lowConf }
    val segmentsLowConfTitles = rows.count { it.lowConf > 0 }
    val noSegmentsTitles = rows.count { it.noSegments }
    // Phase 201 amendment (2026-09-13): Tracks-after-Cluster — unplayable in Ravilo, fine in Jellyfin.
    // Phase 203 — `null` (cold cache) means the count is omitted from `types` entirely rather than reported as 0 (FR-203-1/FR-203-2).
    val mkvLayoutInstances = sets.mkv?.let { rows.sumOf { it.mkv } }
    val mkvLayoutTitles = sets.mkv?.let { rows.count { it.mkv > 0 } }

    val types = listOfNotNull(
        TriageTypeCount("untagged", "Untagged audio/subtitle tracks",
            "Tracks with no language tag — Ravilo and the workbench can't filter by language until these are assigned.",
            untaggedInstances, untaggedTitles),
        TriageTypeCount("cascade_mismatch", "Wrong default audio track",
            "The default audio track doesn't match the title's resolved metadata language.",
            mismatchTitles, mismatchTitles),
        TriageTypeCount("multi_default", "Multiple default audio tracks",
            "More than one audio track is flagged default — a file should have exactly one.",
            multiDefaultTitles, multiDefaultTitles),
        TriageTypeCount("language_mix", "Mixed-language series",
            "Episodes disagree on audio language — the majority language is used for metadata.",
            languageMixTitles, languageMixTitles),
        TriageTypeCount("missing_artwork", "Missing poster artwork",
            "No poster.jpg on disk for this title.",
            missingArtworkTitles, missingArtworkTitles),
        TriageTypeCount("missing_from_source", "No longer in Jellyfin",
            "The scanner no longer finds this title in Jellyfin — kept for review, never auto-deleted.",
            missingFromSourceTitles, missingFromSourceTitles),
        TriageTypeCount("missing_still", "Missing episode image",
            "Episode has no still image — no TMDB still and no screen-grab — so Ravilo shows a blank episode card.",
            missingStillInstances, missingStillTitles),
        TriageTypeCount("duplicate", "Duplicate library entries",
            "The same Jellyfin item appears more than once — both open the same detail page; re-scan or remove the extra entry.",
            dupGroups.values.sumOf { it.size }, dupGroups.size),
        TriageTypeCount("duplicate_episode", "Duplicate episode files",
            "Two files claim the same episode number — Ravilo can only play one of them, and auto-play-next stalls on the copy. Delete the extra file, or fix its episode number, then re-scan.",
            dupEpisodeInstances, dupEpisodeTitles),
        TriageTypeCount("unresolved_jellyfin_id", "Episode never matched in Jellyfin",
            "jellystructure could read a season/episode from the filename, but Jellyfin never numbered this file (no IndexNumber) — it silently drops out of playstate, next-episode targeting, and Jellyfin's own Continue Watching/Next Up. Fix the episode's identification in Jellyfin (rename to match its naming rules, or manually identify it), then re-scan.",
            unresolvedIdInstances, unresolvedIdTitles),
        TriageTypeCount("zero_audio", "No audio tracks",
            "Zero audio tracks detected — usually a corrupt/truncated file. Open Tracks & order for the diagnosis and repair options.",
            zeroAudioInstances, zeroAudioTitles),
        TriageTypeCount("cover_as_video", "Cover art muxed as a video track",
            "A still image (cover.png etc.) is muxed as a second video stream — players may open the file but never start the video. Repairable: drop the cover stream.",
            coverAsVideoInstances, coverAsVideoTitles),
        TriageTypeCount("segments_lowconf", "Low-confidence segments",
            "Intro/credits found by heuristic below 0.60 — worth an eyeball.",
            segmentsLowConfInstances, segmentsLowConfTitles),
        TriageTypeCount("no_segments", "No intro/credits detected",
            "Skip Intro/Credits falls back to the fixed end-of-file heuristic — no chapter, heuristic, or manual marker exists yet.",
            noSegmentsTitles, noSegmentsTitles),
        // Phase 203 — omitted entirely (not sent as a 0) while mkvLayoutInstances/Titles are
        // null, i.e. no sweep has completed yet for this process.
        if (mkvLayoutInstances != null && mkvLayoutTitles != null) TriageTypeCount(
            "mkv_track_layout", "Unplayable in Ravilo (MKV structure)",
            "Either a flag edit moved the file's Tracks element after its first Cluster, or a prior repair left an element with a corrupted declared size. Jellyfin seeks/resyncs past both and plays the file fine, which is why nothing else here looks wrong — Ravilo reads linearly and buffers forever. Repair rewrites the header in place, no re-encode.",
            mkvLayoutInstances, mkvLayoutTitles,
        ) else null,
        // Phase 254 (FR-254-7) — omitted while unknown, like the type above.
        sets.damaged?.let {
            TriageTypeCount(
                "file_damage", "Damaged video files",
                "A deep check (reading the whole file) found parts of these files that cannot be read — data was overwritten mid-file. Jellyfin resyncs past it; a viewer sees a stall, a skip or a smear part-way through. Open the title: jellystructure can replace the file from the clean copy qBittorrent is still seeding.",
                rows.sumOf { it.damage }, rows.count { it.damage > 0 },
            )
        },
        // DEB-3637 (DEB-3633 FR-5) — omitted until a sweep has stored a timeline, as `file_damage` is: an unchecked
        // file is never counted as whole, and a count of 0 before any check would say it was.
        sets.holes?.let {
            TriageTypeCount(
                dev.jellystructure.media.TimelineHolesFlags.TYPE_TIMELINE_HOLES, dev.jellystructure.media.TimelineHolesFlags.LABEL,
                dev.jellystructure.media.TimelineHolesFlags.DESCRIPTION,
                rows.sumOf { it.holes }, rows.count { it.holes > 0 },
            )
        },
        // Phase 255 (FR-255-7) — two types, because they mean different things; omitted while unknown.
        sets.early?.let {
            TriageTypeCount(
                dev.jellystructure.media.TrackCoverageFlags.TYPE_TRACK_ENDS_EARLY, "Audio or video stops before the file ends",
                "A track in these files ends early. Viewers who get that track hear silence (or see black) from that point on, and which track they get depends on the player. Open the title for the exact time and the suggested fix.",
                rows.sumOf { it.early }, rows.count { it.early > 0 },
            )
        },
        sets.wrong?.let {
            TriageTypeCount(
                dev.jellystructure.media.TrackCoverageFlags.TYPE_DURATION_HEADER_WRONG, "File claims to be longer than it is",
                "Everything in these files ends before the length the file reports. Players show the wrong length, and a player that marks watched at 90 % never gets there, so the episode never leaves Continue Watching.",
                rows.sumOf { it.wrong }, rows.count { it.wrong > 0 },
            )
        },
        // Phase 317 (FR-317-9) — two types, because the fixes are different things: one lossless remux
        // against a different copy of the file. Omitted entirely while the check is off or unknown, and
        // `unknown` files are in neither (FR-317-7: never counted as clean, never counted as a finding).
        sets.offset?.let {
            TriageTypeCount(
                dev.jellystructure.media.AvSyncFlags.TYPE_AV_OFFSET, "Sound and picture out of step",
                "In these files the speech is heard before the lips move (or after) by the same amount all the way through. One lossless remux fixes it — open the title for the measured amount and the exact command.",
                rows.sumOf { it.offset }, rows.count { it.offset > 0 },
            )
        },
        sets.drift?.let {
            TriageTypeCount(
                dev.jellystructure.media.AvSyncFlags.TYPE_AV_DRIFT, "Sound slowly drifts from the picture",
                "These files start in step and end out of step, so a single shift cannot fix them — a different copy can. Open the title for how far it drifts and where.",
                rows.sumOf { it.drift }, rows.count { it.drift > 0 },
            )
        },
    )
    return types
}

internal fun musicTriageCounts(music: dev.jellystructure.media.MusicPipeline?, configStore: ConfigStore): List<TriageTypeCount> {
    if (music == null || dev.jellystructure.music.MusicScanner.musicLibraries(configStore.current).isEmpty()) return emptyList()
    // Phase 293 (FR-293-1) — one predicate per key, shared with the Library's `filter=<key>` list.
    val raw = music.store.snapshot()
    val p = dev.jellystructure.music.MusicTriage.Music(raw, dev.jellystructure.music.MusicFlags.roots(configStore.current), flagSnap = raw.identity.snapshot)
    val needs = p.count("music_needs_match")
    val noCover = p.count("music_no_cover")
    val noPicture = p.count("music_no_picture")
    val reencodes = p.count("music_reencodes")
    // Phase 283 (FR-283-3) — what the folders and the songs disagree on.
    val shared = p.count("music_shared_album")
    val folder = p.count("music_folder_disagrees")
    // Phase 284 (FR-284-12) — matched songs whose files carry no MusicBrainz ids (Jellyfin reads them from the tags).
    val noIdSongs = p.count("music_files_no_ids")
    val noIdAlbums = p.songAlbums("music_files_no_ids")
    // Phase 292 (FR-292-15) — songs with no singing that still have lyrics beside them.
    val instLyrics = p.count(dev.jellystructure.music.MusicTriage.INSTRUMENTAL_LYRICS)
    return listOf(
        TriageTypeCount(dev.jellystructure.music.MusicTriage.INSTRUMENTAL_LYRICS, "Lyrics on an instrumental",
            "These songs have no singing — Instrumental (from MusicBrainz, the title or your tick) or a piece never sung — but have lyrics beside them. *Remove the lyrics* deletes only the files jellystructure wrote and stops the lyrics step for them.",
            instLyrics, p.songAlbums(dev.jellystructure.music.MusicTriage.INSTRUMENTAL_LYRICS)),
        TriageTypeCount("music_files_no_ids", "Songs whose files don’t say what they are",
            "Matched, but the files carry no MusicBrainz ids — every other player still sees the folder’s guess. *Write tags* on the album (or Library → Music → Write tags…) puts the match into the files.",
            noIdSongs, noIdAlbums),
        TriageTypeCount("music_shared_album", "Albums in several folders",
            "Two or more folders say they are the same album — often a band's singles whose files all name one compilation. Open one: if they are one album, put the songs in one folder; if each folder is its own release, give it its own match with Find match….",
            shared, shared),
        TriageTypeCount("music_folder_disagrees", "Albums whose folder and songs disagree",
            "The folder's name and the songs' Album or Album artist tags name different things, so a search by the tags can find the wrong album, or none. Open the album: Find match… can search by the folder's name.",
            folder, folder),
        TriageTypeCount("music_needs_match", "Albums need a match",
            "MusicBrainz found several candidates and none clearly won, or found nothing. Open the album: Find match… searches, or identifies it by sound.",
            needs, needs),
        TriageTypeCount("music_no_cover", "Albums without a cover",
            if (configStore.current.apiKeys.discogsToken.isNotBlank()) "Matched, but no cover on disk. No cover on the Cover Art Archive or Discogs. Upload one on the album's Artwork tab."
            else "Matched, but no cover on disk — nobody has uploaded one to the Cover Art Archive yet. Upload one on the album's Artwork tab. A Discogs token in Settings → Music providers can fill some of these.",
            noCover, noCover),
        TriageTypeCount("music_no_picture", "Artists without a picture",
            "Neither fanart.tv nor Wikimedia Commons had one. Choose or upload one on the artist's Artwork tab.",
            noPicture, noPicture),
        TriageTypeCount("music_reencodes", "Songs a phone plays only by re-encoding",
            "WMA files: Jellyfin re-encodes them on every play on a phone, never gapless. Convert… makes AAC copies and keeps the originals.",
            reencodes, reencodes),
    )
}

private fun musicTriageItems(music: dev.jellystructure.media.MusicPipeline?, configStore: ConfigStore): List<TriageItem> {
    if (music == null || dev.jellystructure.music.MusicScanner.musicLibraries(configStore.current).isEmpty()) return emptyList()
    val s = music.store.snapshot()
    val out = mutableListOf<TriageItem>()
    val live = s.albums.values.filter { it.missingSince == null }
    // DEB-11714 — flags are read with credits read through MusicBrainz, as the Library tiles and the Album page read them.
    val flags = dev.jellystructure.music.MusicFlags.of(s.identity.snapshot.albums.values.filter { it.missingSince == null }, dev.jellystructure.music.MusicFlags.roots(configStore.current))
    for (a in live.sortedBy { (it.sortName ?: it.title).lowercase() }) {
        val kinds = flags[a.id].orEmpty().map { it.kind }
        val issue = when {
            // Phase 283 — a flag first: it says why the rest (a match, a cover) went the way it did.
            dev.jellystructure.music.MusicFlags.SHARED in kinds -> dev.jellystructure.music.MusicFlags.SHARED
            dev.jellystructure.music.MusicFlags.FOLDER in kinds -> dev.jellystructure.music.MusicFlags.FOLDER
            !a.notOnMusicBrainz && a.matchState == dev.jellystructure.model.MusicMatch.NEEDS_YOU -> "needs_you"
            !a.notOnMusicBrainz && a.matchState == dev.jellystructure.model.MusicMatch.UNMATCHED -> "no_match"
            a.matchState == dev.jellystructure.model.MusicMatch.MATCHED && a.coverState == dev.jellystructure.model.MusicArt.NONE -> "no_cover"
            else -> null
        } ?: continue
        out += TriageItem(mediaId = a.id, title = a.title, year = a.originalYear(), path = a.path.orEmpty(), kind = "album", untaggedTracks = emptyList(), musicIssue = issue)
    }
    for (r in s.artists.values.filter { it.missingSince == null && it.path != null && it.imageState == dev.jellystructure.model.MusicArt.NONE }.sortedBy { it.name.lowercase() })
        out += TriageItem(mediaId = r.id, title = r.name, year = null, path = r.path.orEmpty(), kind = "artist", untaggedTracks = emptyList(), musicIssue = "no_picture")
    return out
}


/** Phase 280 (FR-280-7) — the audiobook libraries' attention entries; absent entirely when none is mapped. */
internal fun audiobookTriageCounts(music: dev.jellystructure.media.MusicPipeline?, configStore: ConfigStore): List<TriageTypeCount> {
    val scanner = music?.audiobooks ?: return emptyList()
    if (dev.jellystructure.audiobooks.AudiobooksScanner.audiobookLibraries(configStore.current).isEmpty()) return emptyList()
    // Phase 293 (FR-293-1) — the same predicates the Library's `filter=<key>` list uses.
    val snap = scanner.store.snapshot()
    fun n(key: String) = dev.jellystructure.music.MusicTriage.bookCount(key, snap)
    return listOf(
        TriageTypeCount("audiobooks_missing_part", "Audiobooks with a missing part",
            "The folder's files skip a number. Open the book: if the part really is missing, get it; if it is just numbered wrong, say so and the flag goes.",
            n("audiobooks_missing_part"), n("audiobooks_missing_part")),
        TriageTypeCount("audiobooks_two_in_one", "Folder holds two books",
            "The files in one folder name two different books. Split them into two folders, or say it is one book.",
            n("audiobooks_two_in_one"), n("audiobooks_two_in_one")),
        TriageTypeCount("audiobooks_no_cover", "Audiobooks without a cover",
            "No cover.jpg in the folder and no picture inside the files. Choose or upload one on the book's Artwork tab.",
            n("audiobooks_no_cover"), n("audiobooks_no_cover")),
        TriageTypeCount("audiobooks_no_narrator", "Audiobooks with no narrator",
            "Nothing names who reads it. For information — a book plays the same without one.",
            n("audiobooks_no_narrator"), n("audiobooks_no_narrator")),
    )
}

private fun audiobookTriageItems(music: dev.jellystructure.media.MusicPipeline?, configStore: ConfigStore): List<TriageItem> {
    val scanner = music?.audiobooks ?: return emptyList()
    if (dev.jellystructure.audiobooks.AudiobooksScanner.audiobookLibraries(configStore.current).isEmpty()) return emptyList()
    return scanner.store.snapshot().books.values.filter { it.missingSince == null }.sortedBy { it.title.lowercase() }.mapNotNull { b ->
        val issue = when {
            b.gap.isNotEmpty() && !b.gapDismissed -> "missing_part"
            b.albumTags.size > 1 && !b.twoInOneDismissed -> "two_in_one"
            b.coverState == dev.jellystructure.model.MusicArt.NONE -> "no_cover"
            else -> null
        } ?: return@mapNotNull null
        TriageItem(mediaId = b.id, title = b.title, year = b.year, path = b.folderPath.orEmpty(), kind = "audiobook", untaggedTracks = emptyList(), audiobookIssue = issue)
    }
}
