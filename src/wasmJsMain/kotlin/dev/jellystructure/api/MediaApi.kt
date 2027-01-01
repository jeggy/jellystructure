package dev.jellystructure.api

import dev.jellystructure.encodeURIComponent
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.MediaPage
import dev.jellystructure.model.NfoFileTree
import dev.jellystructure.model.Person
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import dev.jellystructure.shared.tv.Condition
import dev.jellystructure.shared.tv.ConditionGroup
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json as KJson
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Bug fix: shadows `kotlin.runCatching` for every unqualified call in this file. Every MediaApi
 * function wraps its suspend HTTP call in `runCatching { ... }.getOrNull()` (or `.getOrDefault(...)`/
 * `.getOrElse { }`) — the stdlib version catches `CancellationException` like any other `Throwable`
 * and wraps it into a *failed* `Result` instead of letting it unwind the coroutine, which defeats
 * cooperative cancellation (e.g. Library's search input cancels the in-flight request job on every
 * keystroke and relaunches a new one — with the stdlib runCatching, the "cancelled" call just quietly
 * finishes its own null-handling path instead of actually stopping). Same signature/behavior
 * otherwise, so every existing `.getOrNull()`/`.getOrDefault(...)`/`.getOrElse { }`/`return@runCatching`
 * call site keeps working completely unchanged.
 */
private inline fun <T> runCatching(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    Result.failure(e)
}

// Phase 184 — mirrors dev.jellystructure.tmdb.TmdbLanguageCoverage.
@Serializable
data class TmdbLanguageCoverage(
    val code: String,
    val englishName: String? = null,
    val nativeName: String? = null,
    val hasTitle: Boolean = false,
    val hasOverview: Boolean = false,
    val posterCount: Int = 0,
)

@Serializable
data class StatsResponse(
    val movies: Int,
    val tvShows: Int = 0,
    val tvEpisodes: Int = 0,
    val issues: Int,
    val nfoCoverage: Int = 0,
)

@Serializable
data class ArtworkStatus(
    val posterExists: Boolean,
    val fanartExists: Boolean,
    val logoExists: Boolean = false,
)

// --- Phase 47: artwork candidate gallery ---
@Serializable
data class ArtworkCandidate(
    val filePath: String,
    val lang: String? = null,   // null = no-language / textless (UI bucket "xx")
    val voteAverage: Double = 0.0,
    val width: Int = 0,
    val height: Int = 0,
    val onDisk: Boolean = false,
)

@Serializable
data class ArtworkCandidatesResponse(
    val asset: String = "",
    val onDiskExists: Boolean = false,
    val resolvedLanguage: String? = null,
    val candidates: List<ArtworkCandidate> = emptyList(),
)

@Serializable
data class SeasonStatus(val season: Int, val posterExists: Boolean = false)

@Serializable
data class EpisodeStillStatus(val filename: String, val stillExists: Boolean = false, val stillPath: String = "", val source: String? = null, val episodeNumber: Int? = null)

@Serializable
data class NfoWriteResult(val path: String)

@Serializable
data class NfoWritableResult(val writable: Boolean, val path: String, val error: String? = null)

// Phase 117: one row per triage issue type (always present, even at 0 — the Dashboard breakdown
// renders every type). `instances` is episode/track-level for untagged/missingStill, title-level
// for the rest; `titles` is always how many Library rows the type will show.
// DEB-2197 — the Jobs & workers view, and with it this file's copies of MediaJobSnapshot, LaneSummary, JobsSummary, JobGroup and JobGroupRows, are gone (FR-14.5);
// Activity reads the shared `dev.jellystructure.model.Activity*` types instead.

/** Phase 261 (FR-261-10/11) — mirrors dev.jellystructure.media.TitleChecksDto; every date and state is the server's. */
@Serializable
data class TitleChecks(val steps: List<StepCheck> = emptyList())

@Serializable
data class StepCheck(
    val step: String, val label: String, val enabled: Boolean = true,
    @SerialName("last_at") val lastAt: Long? = null, val last: String = "not yet",
    val outcome: String? = null, val detail: String? = null,
    @SerialName("next_due_at") val nextDueAt: Long? = null, @SerialName("next_due") val nextDue: String = "",
    // DEB-6347 (FR-10.4) — the row's value alone (*6 Dec*, *2027*, *due now*): [nextDue] keeps its whole phrase.
    @SerialName("next_due_value") val nextDueValue: String? = null,
    val action: String? = null,
    // FR-317-41 — the ↻ is drawn disabled, with this sentence, when the server says re-measuring cannot help.
    @SerialName("refresh_blocked") val refreshBlocked: Boolean = false,
    @SerialName("refresh_blocked_why") val refreshBlockedWhy: String? = null,
    val files: List<FileCheckRow> = emptyList(),
    // DEB-2198 (FR-10.4) — the feature a row is, and for File health's three sub-rows the feature row they sit under.
    val feature: String? = null, val parent: String? = null,
)

/** DEB-2198 (FR-10.1) — mirrors dev.jellystructure.media.RefreshMenuDto: the title's Refresh ▾ menu, every word the server's. */
@Serializable
data class RefreshMenu(val items: List<RefreshItem> = emptyList(), val seasons: List<RefreshSeason> = emptyList(), val note: String = "")

@Serializable
data class RefreshItem(val feature: String, val name: String, val hint: String? = null, val live: Boolean = true, val reason: String? = null, val skips: Int = 0)

@Serializable
data class RefreshSeason(val season: Int, val name: String)

@Serializable
data class RefreshPart(val part: String, val name: String, val outcome: String, val detail: String? = null)

@Serializable
data class RefreshResult(val feature: String, val name: String, val ran: List<RefreshPart> = emptyList(), val skipped: List<RefreshPart> = emptyList(), val sentence: String = "", val queued: Boolean = false)

@Serializable
data class FileCheckRow(
    val path: String, val name: String, val season: Int? = null, @SerialName("episode_tag") val episodeTag: String? = null,
    val state: String, @SerialName("checked_at") val checkedAt: Long? = null, val checked: String = "not yet",
    @SerialName("next_due_at") val nextDueAt: Long? = null, @SerialName("next_due") val nextDue: String = "",
    val detail: String? = null,
    /** DEB-11782 (FR-7) — the A/V sync step's quiet *Audio shifted N ms later by jellystructure* line and its Undo. */
    val undo: MediaApi.AvUndo? = null,
)

@Serializable
data class TriageTypeCount(val key: String, val label: String, val description: String, val instances: Int, val titles: Int,
    val movies: Int = 0, val series: Int = 0)   // Phase 285 (FR-285-9) — kind-split instances

@Serializable
data class TriageCount(val types: List<TriageTypeCount> = emptyList(), val total: Int = 0, val heldBack: HeldBack? = null)

/** DEB-5709 (FR-4) — a full scan found that Jellyfin stopped listing [gone] of [held] titles and flagged none of them; [at] is epoch seconds. */
@Serializable
data class HeldBack(val at: Long, val gone: Int, val held: Int)

@Serializable
data class TriageTrack(val specifier: String, val streamIndex: Int, val kind: String, val codec: String, val title: String? = null)

@Serializable
data class CascadeMismatch(val resolvedLanguage: String, val expectedDefaultSpecifier: String, val actualDefaultLang: String? = null)

@Serializable
data class MultiDefaultIssue(val defaultSpecifiers: List<String>)

@Serializable
data class EpisodeTriageItem(
    val filename: String, val episodeCode: String, val title: String? = null,
    val untaggedTracks: List<TriageTrack>, val missingStill: Boolean, val multiDefault: MultiDefaultIssue? = null,
    val coverAsVideo: String? = null,   // Phase 144: specifier of a cover-image track muxed as video, or null
    val segmentsLowConfidence: Boolean = false,  // Phase 150: this episode's own heuristic guess is below the trust threshold
    // Bug fix (Ravilo auto-play-next loop): another file already claims this episode number — fix the
    // files on disk (delete the copy, or renumber it), then re-scan.
    val duplicateEpisode: Boolean = false,
)

@Serializable
data class TriageItem(
    val mediaId: String, val title: String, val year: Int? = null, val path: String,
    val kind: String = "movie", val posterPath: String? = null, val originalLanguage: String? = null,
    val untaggedTracks: List<TriageTrack>, val cascadeMismatch: CascadeMismatch? = null,
    val episodeIssues: List<EpisodeTriageItem> = emptyList(), val resolvedLanguage: String? = null,
    val languageMix: Boolean = false, val multiDefault: MultiDefaultIssue? = null,
    val missingArtwork: Boolean = false,
    val missingFromSource: Boolean = false,   // Phase 95: gone from Jellyfin — kept (scanner never deletes)
    val coverAsVideo: String? = null,          // Phase 144: movie — specifier of a cover-image track muxed as video
    val segmentsLowConfidence: Boolean = false,  // Phase 150: movie — its own heuristic guess is below the trust threshold
    val noSegments: Boolean = false,             // Phase 150: title-level — no marker anywhere yet
    val musicIssue: String? = null,              // Phase 278: needs_you · no_match · no_cover (album) · no_picture (artist)
    val audiobookIssue: String? = null,          // Phase 280: missing_part · two_in_one · no_cover (kind `audiobook`)
)

@Serializable
data class HistoryEntry(
    val id: String,
    val mediaId: String,
    val timestamp: Long,
    val action: String,
    val detail: String,
    val revertable: Boolean = false,
    val beforeSnapshot: String = "",
)

// R190: [label] is set only for facets whose stored value isn't its own display text — cast_crew's
// value is a tmdbId string, label is the person's name.
@Serializable
data class TrackFacetItem(val value: String, val count: Int, val color: String? = null, val label: String? = null)

@Serializable
data class TrackFacets(
    val audioLanguages: List<TrackFacetItem> = emptyList(),
    val audioCodecs: List<TrackFacetItem> = emptyList(),
    val trackTitles: List<TrackFacetItem> = emptyList(),
    val subtitleLanguages: List<TrackFacetItem> = emptyList(),   // DEB-8861 (FR-4)
)

@Serializable
data class MetaFacets(
    val studios: List<TrackFacetItem> = emptyList(),
    val networks: List<TrackFacetItem> = emptyList(),
    val genres: List<TrackFacetItem> = emptyList(),
    val tags: List<TrackFacetItem> = emptyList(),
    val ageRatings: List<TrackFacetItem> = emptyList(),
    val castCrew: List<TrackFacetItem> = emptyList(),
    val franchises: List<TrackFacetItem> = emptyList(),   // DEB-2837 (FR-5)
    val metadataLanguages: List<TrackFacetItem> = emptyList(),
    val jellyfinCollections: List<TrackFacetItem> = emptyList(),   // DEB-7144 (FR-5)
    val themes: List<TrackFacetItem> = emptyList(),   // DEB-9688 (FR-4)
)

// R127: meta + track facet counts narrowed to a condition set (POST /api/media/facets).
@Serializable
data class NarrowedFacets(
    val studios: List<TrackFacetItem> = emptyList(),
    val networks: List<TrackFacetItem> = emptyList(),
    val genres: List<TrackFacetItem> = emptyList(),
    val tags: List<TrackFacetItem> = emptyList(),
    val ageRatings: List<TrackFacetItem> = emptyList(),
    val audioLanguages: List<TrackFacetItem> = emptyList(),
    val audioCodecs: List<TrackFacetItem> = emptyList(),
    val trackTitles: List<TrackFacetItem> = emptyList(),
    val castCrew: List<TrackFacetItem> = emptyList(),
    val franchises: List<TrackFacetItem> = emptyList(),   // DEB-2837 (FR-5)
    val metadataLanguages: List<TrackFacetItem> = emptyList(),
    val jellyfinCollections: List<TrackFacetItem> = emptyList(),   // DEB-7144 (FR-5)
    val themes: List<TrackFacetItem> = emptyList(),   // DEB-9688 (FR-4)
    val subtitleLanguages: List<TrackFacetItem> = emptyList(),   // DEB-8861 (FR-4)
)

@Serializable
private data class FacetReq(val match: String = "ALL", val conditions: List<Condition> = emptyList(), val query: ConditionGroup? = null)

@Serializable
private data class SplitRowsReq(val split: String, val query: ConditionGroup? = null, val rowQuery: ConditionGroup? = null,
                                val kind: String? = null, val viewer: String? = null, val floor: Int? = null)

/** DEB-9684 (FR-8) — one row a split template would serve: its key, its name, the ids of its titles and what *See all* opens. */
@Serializable
data class SplitRowPreview(val key: String, val name: String, val ids: List<String> = emptyList(), val total: Int = 0)

@Serializable
data class BatchCountRequest(
    val index: Int,
    val match: String = "ALL",
    val conditions: List<Condition> = emptyList(),
    // Phase 140 — the blocks tree; takes priority over match/conditions when present.
    val query: ConditionGroup? = null,
)

@Serializable
data class BatchCountResult(val index: Int, val total: Int)

@Serializable
data class ScanStatus(
    val running: Boolean,
    val status: String = "IDLE",
    val jobId: String? = null,
    val startedAt: Long? = null,
    val processedCount: Int = 0,
    val activeWorkers: Int = 0,
    val configuredWorkers: Int = 1,
    val nextScheduledRun: Long? = null,   // 93e: epoch seconds of the next automation run
    // Phase 135 — lets a late-joining/polling client reconstruct where the run is without having seen
    // the WS event stream: the active step + the whole ordered plan, plus the three run descriptors.
    val activeStep: String? = null,
    val stepPlan: List<String> = emptyList(),
    // Bug fix (2026-09-05) — Phase 178's JobEvent.Deferred fires once, live; a page load/reconnect after
    // that moment (the common case) needs this to reconstruct the "Paused — TV is watching" state instead
    // of showing an indefinite 0-item/0-worker "running" scan with no explanation.
    val deferred: Boolean = false,
    val deferredDevices: List<String> = emptyList(),
    // DEB-2470 (FR-15.6) — whether *Continue scan* can run, and the server's sentence when a stopped scan cannot be continued.
    val canResume: Boolean = false,
    val resumeReason: String? = null,
    val trigger: String? = null,
    val scope: String? = null,
    val type: String? = null,
    // one entry per item currently in flight across every concurrent worker — see ScanTracker.beginItem
    val activeItems: List<ActiveScanItem> = emptyList(),
)

@Serializable
data class ActiveScanItem(val label: String, val startedAt: Long, val detail: String? = null)

private fun String.encodeURL() = encodeURIComponent(this)

object MediaApi {
    suspend fun list(
        kind: MediaKind? = null,
        filter: String? = null,
        search: String? = null,
        sort: String? = null,
        page: Int = 1,
        pageSize: Int = 20,
        studios: List<String> = emptyList(),
        networks: List<String> = emptyList(),
        genres: List<String> = emptyList(),
        audioLangs: List<String> = emptyList(),
        trackTitle: String? = null,
        audioCodec: String? = null,
        untaggedAudio: Boolean = false,
        tags: List<String> = emptyList(),
        heroItem: String? = null,
        viewer: String? = null,
        match: String = "ALL",
        conditions: List<Condition> = emptyList(),
        // Phase 140 — the blocks tree; takes priority over match/conditions when present.
        query: ConditionGroup? = null,
        tracker: String? = null,
    ): MediaPage? = runCatching {
        httpClient.get("/api/media") {
            if (kind != null) parameter("kind", kind.name)
            if (filter != null) parameter("filter", filter)
            if (!search.isNullOrBlank()) parameter("search", search)
            if (!sort.isNullOrBlank()) parameter("sort", sort)
            parameter("page", page)
            parameter("pageSize", pageSize)
            if (query != null) {
                parameter("query", KJson.encodeToString(ConditionGroup.serializer(), query))
            } else if (conditions.isNotEmpty()) {
                // R74: when a condition stack is provided, send it instead of per-facet params.
                parameter("conditions", KJson.encodeToString(ListSerializer(Condition.serializer()), conditions))
                parameter("match", match)
            } else {
                if (studios.isNotEmpty()) parameter("studios", studios.joinToString(","))
                if (networks.isNotEmpty()) parameter("networks", networks.joinToString(","))
                if (genres.isNotEmpty()) parameter("genres", genres.joinToString(","))
                if (audioLangs.isNotEmpty()) parameter("audioLang", audioLangs.joinToString(","))
                if (!trackTitle.isNullOrBlank()) parameter("trackTitle", trackTitle)
                if (!audioCodec.isNullOrBlank()) parameter("audioCodec", audioCodec)
                if (untaggedAudio) parameter("untaggedAudio", "true")
                if (tags.isNotEmpty()) parameter("tags", tags.joinToString(","))
                if (!heroItem.isNullOrBlank()) parameter("heroItem", heroItem)
            }
            if (!viewer.isNullOrBlank()) parameter("viewer", viewer)
            if (!tracker.isNullOrBlank()) parameter("tracker", tracker)
        }.body<MediaPage>()
    }.getOrNull()

    suspend fun batchCount(items: List<BatchCountRequest>): List<BatchCountResult>? = runCatching {
        httpClient.post("/api/media/batch-count") {
            contentType(ContentType.Application.Json)
            setBody(items)
        }.body<List<BatchCountResult>>()
    }.getOrNull()

    // R127: facet counts narrowed to a condition set (e.g. a channel's filter).
    suspend fun narrowedFacets(match: String, conditions: List<Condition>): NarrowedFacets? = runCatching {
        httpClient.post("/api/media/facets") {
            contentType(ContentType.Application.Json)
            setBody(FacetReq(match, conditions))
        }.body<NarrowedFacets>()
    }.getOrNull()

    /** Phase 140 — tree-native narrowed facets (the blocks editor's channel-scoped value-picker counts). */
    suspend fun narrowedFacets(query: ConditionGroup): NarrowedFacets? = runCatching {
        httpClient.post("/api/media/facets") {
            contentType(ContentType.Application.Json)
            setBody(FacetReq(query = query))
        }.body<NarrowedFacets>()
    }.getOrNull()

    /** DEB-9684 (FR-8) — the rows a row split by theme, director or actor would serve (the server's own answer): [query]
     *  is what the row matches, [rowQuery] the row's own tree, [floor] the floor of the pool it is in (null = no pool). */
    suspend fun splitRows(split: String, query: ConditionGroup, rowQuery: ConditionGroup, kind: MediaKind?, viewer: String?, floor: Int?): List<SplitRowPreview>? = runCatching {
        httpClient.post("/api/media/split-rows") {
            contentType(ContentType.Application.Json)
            setBody(SplitRowsReq(split, query, rowQuery, kind?.name, viewer, floor))
        }.body<List<SplitRowPreview>>()
    }.getOrNull()

    suspend fun trackFacets(): TrackFacets? = runCatching {
        httpClient.get("/api/media/track-facets").body<TrackFacets>()
    }.getOrNull()

    suspend fun metaFacets(): MetaFacets? = runCatching {
        httpClient.get("/api/media/meta-facets").body<MetaFacets>()
    }.getOrNull()

    suspend fun get(id: String): MediaItem? = runCatching {
        httpClient.get("/api/media/$id").body<MediaItem>()
    }.getOrNull()

    // DEB-2916 (FR-2, FR-17) — a series' episode order: the effective value and where it came from. The GET is
    // the item's own, which carries the two fields for a series; the PUT stores the admin's choice and answers
    // with the same two.
    suspend fun episodeOrder(id: String): dev.jellystructure.ui.EpisodeOrderState? = runCatching {
        httpClient.get("/api/media/$id").body<dev.jellystructure.ui.EpisodeOrderState>()
    }.getOrNull()

    suspend fun setEpisodeOrder(id: String, newestFirst: Boolean): dev.jellystructure.ui.EpisodeOrderState? = runCatching {
        val response = httpClient.put("/api/media/$id/episode-order") {
            setBody("""{"newest_first":$newestFirst}""")
            contentType(ContentType.Application.Json)
        }
        if (response.status == HttpStatusCode.OK) response.body<dev.jellystructure.ui.EpisodeOrderState>() else null
    }.getOrNull()

    // DEB-5321 (FR-5, FR-6) — a series' season names: one entry per season, the name as the server resolves it and
    // where it came from. The GET is the item's own; the PUT stores the admin's name (empty clears) and answers with
    // the same list, or with the server's reason in `error`.
    suspend fun seasonNames(id: String): List<dev.jellystructure.ui.SeasonNameState>? = runCatching {
        val seasonNames = httpClient.get("/api/media/$id").body<kotlinx.serialization.json.JsonObject>()["season_names"]
            ?: return@runCatching null
        KJson { ignoreUnknownKeys = true }.decodeFromJsonElement(ListSerializer(dev.jellystructure.ui.SeasonNameState.serializer()), seasonNames)
    }.getOrNull()

    sealed interface SeasonNameSave {
        data class Saved(val names: List<dev.jellystructure.ui.SeasonNameState>) : SeasonNameSave
        data class Refused(val message: String) : SeasonNameSave
    }

    suspend fun setSeasonName(id: String, season: Int, name: String): SeasonNameSave = try {
        val response = httpClient.put("/api/media/$id/season-names/$season") {
            setBody(kotlinx.serialization.json.buildJsonObject { put("name", kotlinx.serialization.json.JsonPrimitive(name)) }.toString())
            contentType(ContentType.Application.Json)
        }
        if (response.status == HttpStatusCode.OK) {
            SeasonNameSave.Saved(KJson { ignoreUnknownKeys = true }.decodeFromString(ListSerializer(dev.jellystructure.ui.SeasonNameState.serializer()), response.bodyAsText()))
        } else {
            val reason = runCatching { KJson.parseToJsonElement(response.bodyAsText()).jsonObject["error"]?.jsonPrimitive?.content }.getOrNull()
            SeasonNameSave.Refused(reason ?: "The server refused the name (${response.status.value}).")
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        SeasonNameSave.Refused("Could not reach the server.")
    }

    // DEB-6462 (FR-5, FR-6, FR-9) — the age rating card. The GET is the item's own, which carries `age_rating`; the PUT stores an
    // age (the server decides its kind) and the DELETE clears it, both answering with the same object. Null is "the server did
    // not take it": the card says so and nothing on it changes.
    suspend fun ageRating(id: String): dev.jellystructure.model.AgeRatingAnswer? = runCatching {
        val answer = httpClient.get("/api/media/$id").body<kotlinx.serialization.json.JsonObject>()["age_rating"] ?: return@runCatching null
        KJson { ignoreUnknownKeys = true }.decodeFromJsonElement(dev.jellystructure.model.AgeRatingAnswer.serializer(), answer)
    }.getOrNull()

    suspend fun setAgeRating(id: String, age: Int): dev.jellystructure.model.AgeRatingAnswer? = runCatching {
        val response = httpClient.put("/api/media/$id/age-rating") {
            setBody("""{"age":$age}""")
            contentType(ContentType.Application.Json)
        }
        if (response.status == HttpStatusCode.OK) response.body<dev.jellystructure.model.AgeRatingAnswer>() else null
    }.getOrNull()

    suspend fun clearAgeRating(id: String): dev.jellystructure.model.AgeRatingAnswer? = runCatching {
        val response = httpClient.delete("/api/media/$id/age-rating")
        if (response.status == HttpStatusCode.OK) response.body<dev.jellystructure.model.AgeRatingAnswer>() else null
    }.getOrNull()

    suspend fun setAgeRatingBulk(ids: List<String>, age: Int): dev.jellystructure.model.AgeRatingBulkAnswer? = runCatching {
        val body = kotlinx.serialization.json.buildJsonObject {
            put("ids", kotlinx.serialization.json.JsonArray(ids.map { kotlinx.serialization.json.JsonPrimitive(it) }))
            put("age", kotlinx.serialization.json.JsonPrimitive(age))
        }.toString()
        val response = httpClient.post("/api/media/age-rating-bulk") { setBody(body); contentType(ContentType.Application.Json) }
        if (response.status == HttpStatusCode.OK) response.body<dev.jellystructure.model.AgeRatingBulkAnswer>() else null
    }.getOrNull()

    @Serializable
    data class JellyfinLocksResponse(val lockData: Boolean, val lockedFields: List<String>)

    suspend fun jellyfinLocks(id: String): JellyfinLocksResponse? = runCatching {
        httpClient.get("/api/media/$id/jellyfin-locks").body<JellyfinLocksResponse>()
    }.getOrNull()

    suspend fun setTmdbId(id: String, tmdbId: Int?): MediaItem? = runCatching {
        httpClient.patch("/api/media/$id/tmdb-id") {
            contentType(ContentType.Application.Json)
            setBody("""{"tmdbId":${tmdbId ?: "null"}}""")
        }.body<MediaItem>()
    }.getOrNull()

    /** Phase 174: fully undo a wrong/unwanted TMDB match — nulls every TMDB-owned field, deletes the
     *  downloaded poster/backdrop, and sets [MediaItem.tmdbMatchLocked] so a future scan can't re-apply
     *  the same match. Only an explicit re-match ([setTmdbId] with a non-null id) lifts the lock. */
    suspend fun clearTmdbMatch(id: String): MediaItem? = runCatching {
        val response = httpClient.post("/api/media/$id/tmdb-match/clear")
        if (response.status == HttpStatusCode.OK) response.body<MediaItem>() else null
    }.getOrNull()

    /** Re-fetches the item from Jellyfin and re-runs a full scan (ffprobe + TMDB). */
    suspend fun repullFromJellyfin(id: String): MediaItem? = runCatching {
        httpClient.post("/api/media/$id/repull-jellyfin").body<MediaItem>()
    }.getOrNull()

    // DEB-1664 (FR-9.1) — a scan is started by `ProcessingApi.startScan`; the Scan dialog is the only way in.

    suspend fun scanStatus(): ScanStatus? = runCatching {
        httpClient.get("/api/scan/status").body<ScanStatus>()
    }.getOrNull()

    /** DEB-2470 (FR-15.6) — [reason] is the server's sentence when it refused (a 409); null when it started or could not be reached. */
    data class ResumeResult(val ok: Boolean, val reason: String? = null)

    @Serializable
    private data class ResumeRefusal(val error: String = "", val reason: String = "")

    suspend fun resumeScan(): ResumeResult = runCatching {
        val response = httpClient.post("/api/scan/resume")
        if (response.status.value in 200..299) ResumeResult(true)
        else ResumeResult(false, runCatching { response.body<ResumeRefusal>().reason }.getOrNull()?.takeIf { it.isNotBlank() })
    }.getOrDefault(ResumeResult(false))

    // Phase 214 (FR-214-3) — "Stopped. jellystructure won't start any more subtitle extractions.
    // Jellyfin is still finishing N it already started" — subtitlesStillRunning is that N (0 = the
    // caller shows nothing). Structurally at most 1 since Phase 213's per-queue occupancy rule.
    data class StopResult(val ok: Boolean, val subtitlesStillRunning: Int = 0)

    @Serializable
    private data class StopApiBody(val subtitlesStillRunning: Int = 0)

    suspend fun cancelScan(): StopResult = runCatching {
        val response = httpClient.post("/api/scan/cancel")
        if (response.status.value in 200..299) StopResult(true, response.body<StopApiBody>().subtitlesStillRunning) else StopResult(false)
    }.getOrDefault(StopResult(false))

    /** Phase 214 (FR-214-2) — stop only the currently executing pipeline step; the run continues to the
     *  next one. */
    suspend fun stopStep(): StopResult = runCatching {
        val response = httpClient.post("/api/scan/stop-step")
        if (response.status.value in 200..299) StopResult(true, response.body<StopApiBody>().subtitlesStillRunning) else StopResult(false)
    }.getOrDefault(StopResult(false))

    /** Phase 178 §FR-178-4 — "Run anyway" override for a run currently deferred (waiting for a TV to
     *  stop playing before its heavy steps proceed). One-run only; nothing is written to config. */
    suspend fun runPipelineAnyway(jobId: String): Boolean = runCatching {
        val response = httpClient.post("/api/pipeline/$jobId/run-anyway")
        response.status.value in 200..299
    }.getOrDefault(false)

    suspend fun stats(): StatsResponse? = runCatching {
        httpClient.get("/api/stats").body<StatsResponse>()
    }.getOrNull()

    /** Phase 44 — the tree of NFO files for an item (movie.nfo / tvshow.nfo + per-episode). */
    suspend fun getNfoFiles(id: String): NfoFileTree? = runCatching {
        httpClient.get("/api/media/$id/nfo/files").body<NfoFileTree>()
    }.getOrNull()

    /** Fetch the exact on-disk bytes of one NFO file by its server-built read URL. 404 ⇒ null. */
    suspend fun getNfoRaw(readUrl: String): String? = runCatching {
        val response = httpClient.get(readUrl)
        if (response.status == HttpStatusCode.OK) response.body<String>() else null
    }.getOrNull()

    suspend fun checkNfoWritable(id: String): NfoWritableResult? = runCatching {
        httpClient.get("/api/media/$id/nfo/writable").body<NfoWritableResult>()
    }.getOrNull()

    /** Writes the NFO to disk and tells Jellyfin nothing — *Save → disk* (DEB-2198, FR-10.2). [refresh] true also refreshes the title in Jellyfin once. */
    suspend fun writeNfo(id: String, refresh: Boolean = false): Pair<NfoWriteResult?, String?> = runCatching {
        val response = httpClient.post("/api/media/$id/nfo" + if (refresh) "?refresh=true" else "?refresh=false")
        if (response.status == HttpStatusCode.OK) {
            Pair(response.body<NfoWriteResult>(), null)
        } else {
            @Serializable data class ErrBody(val error: String = "")
            val msg = runCatching { response.body<ErrBody>().error }.getOrElse { "" }
            Pair(null, msg.ifBlank { "HTTP ${response.status.value}" })
        }
    }.getOrElse { e -> Pair(null, e.message ?: "network error") }

    suspend fun getArtworkStatus(id: String): ArtworkStatus? = runCatching {
        httpClient.get("/api/media/$id/artwork").body<ArtworkStatus>()
    }.getOrNull()

    suspend fun fetchArtwork(id: String, refresh: Boolean = true): ArtworkStatus? = runCatching {
        val response = httpClient.post("/api/media/$id/artwork" + if (refresh) "" else "?refresh=false")
        if (response.status == HttpStatusCode.OK) response.body<ArtworkStatus>() else null
    }.getOrNull()

    private fun jsonStr(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    suspend fun getArtworkCandidates(id: String, asset: String): ArtworkCandidatesResponse? = runCatching {
        httpClient.get("/api/media/$id/artwork/candidates") { parameter("asset", asset) }.body<ArtworkCandidatesResponse>()
    }.getOrNull()

    suspend fun saveArtworkCandidate(id: String, asset: String, source: String): ArtworkStatus? = runCatching {
        val response = httpClient.post("/api/media/$id/artwork/candidates/save") {
            contentType(ContentType.Application.Json)
            setBody("""{"asset":${jsonStr(asset)},"source":${jsonStr(source)}}""")
        }
        if (response.status == HttpStatusCode.OK) response.body<ArtworkStatus>() else null
    }.getOrNull()

    /** Phase 174: remove an on-disk item-level asset entirely (file + its .manual/.src sidecars). */
    suspend fun clearArtworkAsset(id: String, asset: String): ArtworkStatus? = runCatching {
        val response = httpClient.post("/api/media/$id/artwork/$asset/clear")
        if (response.status == HttpStatusCode.OK) response.body<ArtworkStatus>() else null
    }.getOrNull()

    suspend fun getSeasons(id: String): List<SeasonStatus>? = runCatching {
        httpClient.get("/api/media/$id/seasons").body<List<SeasonStatus>>()
    }.getOrNull()

    suspend fun getSeasonPosterCandidates(id: String, season: Int): ArtworkCandidatesResponse? = runCatching {
        httpClient.get("/api/media/$id/seasons/$season/poster/candidates").body<ArtworkCandidatesResponse>()
    }.getOrNull()

    suspend fun saveSeasonPoster(id: String, season: Int, source: String): Boolean = runCatching {
        httpClient.post("/api/media/$id/seasons/$season/poster/save") {
            contentType(ContentType.Application.Json)
            setBody("""{"source":${jsonStr(source)}}""")
        }.status == HttpStatusCode.OK
    }.getOrDefault(false)

    // Phase 149: epNum disambiguates when several episodes share epFilename (a multi-episode file) —
    // omitted for the overwhelmingly common non-ambiguous case, unchanged from pre-149 behavior.
    suspend fun getEpisodeStillCandidates(id: String, epFilename: String, epNum: Int? = null): ArtworkCandidatesResponse? = runCatching {
        val epParam = if (epNum != null) "?ep=$epNum" else ""
        httpClient.get("/api/media/$id/episodes/${encodeURIComponent(epFilename)}/still/candidates$epParam").body<ArtworkCandidatesResponse>()
    }.getOrNull()

    suspend fun saveEpisodeStill(id: String, epFilename: String, source: String, epNum: Int? = null): Boolean = runCatching {
        val epParam = if (epNum != null) "?ep=$epNum" else ""
        httpClient.post("/api/media/$id/episodes/${encodeURIComponent(epFilename)}/still/save$epParam") {
            contentType(ContentType.Application.Json)
            setBody("""{"source":${jsonStr(source)}}""")
        }.status == HttpStatusCode.OK
    }.getOrDefault(false)

    // R131: generate / regenerate a screen-grab still from the episode's video frame.
    suspend fun screengrabStill(id: String, epFilename: String, epNum: Int? = null): EpisodeStillStatus? = runCatching {
        val epParam = if (epNum != null) "?ep=$epNum" else ""
        httpClient.post("/api/media/$id/episodes/${encodeURIComponent(epFilename)}/still/screengrab$epParam").body<EpisodeStillStatus>()
    }.getOrNull()

    suspend fun getEpisodeStillStatuses(id: String): List<EpisodeStillStatus>? = runCatching {
        httpClient.get("/api/media/$id/episodes/stills").body<List<EpisodeStillStatus>>()
    }.getOrNull()

    @Serializable
    data class TrackOpError(val error: String = "", val detail: String? = null)

    @Serializable
    private data class LangWriteBody(val ok: Boolean = false, val language: String? = null)

    /** Result of a track-language write: [error] non-null on failure; [language] is the re-probed
     *  (on-disk) code on success — the client adopts this instead of its optimistic 2-letter guess. */
    data class TrackLangResult(val error: String?, val language: String?, val refusal: dev.jellystructure.media.LanguageRefusal? = null, val detail: String? = null)

    /** DEB-2051 (FR-1) — a 422 naming the container as the reason: the AVI cannot keep the tag. Null for any other failure. */
    private suspend fun languageRefusalOf(response: io.ktor.client.statement.HttpResponse): dev.jellystructure.media.LanguageRefusal? =
        if (response.status.value != 422) null
        else runCatching { response.body<dev.jellystructure.media.LanguageRefusal>() }.getOrNull()
            ?.takeIf { it.reason == dev.jellystructure.media.ContainerLanguage.REASON }

    /** Returns null on success, error message string on failure (including seeding guard 409/503). */
    suspend fun setDefaultTrack(id: String, specifier: String): String? = runCatching {
        val response = httpClient.post("/api/media/$id/tracks/default") {
            setBody("""{"specifier":"$specifier"}""")
            contentType(ContentType.Application.Json)
        }
        if (response.status.value in 200..299) null
        else runCatching { response.body<TrackOpError>().error }.getOrDefault("HTTP ${response.status.value}")
    }.getOrDefault("request failed")

    /** Returns null on success, error message string on failure (including seeding guard 409/503). */
    suspend fun setTrackLanguage(id: String, specifier: String, language: String): TrackLangResult = runCatching {
        val response = httpClient.post("/api/media/$id/tracks/language") {
            setBody("""{"specifier":"${specifier.replace("\"", "")}","language":"${language.replace("\"", "")}"}""")
            contentType(ContentType.Application.Json)
        }
        if (response.status.value in 200..299) {
            TrackLangResult(null, runCatching { response.body<LangWriteBody>().language }.getOrNull())
        } else {
            val refusal = languageRefusalOf(response)
            if (refusal != null) TrackLangResult(refusal.error, null, refusal)
            else {
                val body = runCatching { response.body<TrackOpError>() }.getOrNull()
                TrackLangResult(body?.error ?: "HTTP ${response.status.value}", null, detail = body?.detail)   // DEB-11734 (FR-4)
            }
        }
    }.getOrDefault(TrackLangResult("request failed", null))

    /** DEB-2051 (FR-4) — what the conversion notice shows, computed by the server; [requested] is what the operator asked for. */
    suspend fun containerConversion(id: String, requested: List<dev.jellystructure.media.ConversionRequested>, fresh: Boolean = false): dev.jellystructure.media.ConversionPreview? = runCatching {
        val response = httpClient.get("/api/media/$id/container-conversion") {
            requested.forEach { parameter("track", it.specifier); parameter("language", it.language) }
            if (fresh) parameter("fresh", "true")
        }
        if (response.status.value in 200..299) response.body<dev.jellystructure.media.ConversionPreview>() else null
    }.getOrNull()

    /** DEB-2051 (FR-6) — the press of *Start migration*: a job id, or the FR-5 block that refused it, or an error. */
    suspend fun startContainerConversion(id: String, requested: List<dev.jellystructure.media.ConversionRequested>): dev.jellystructure.media.StartConversionResponse = runCatching {
        val rows = requested.joinToString(",") { """{"specifier":"${it.specifier.replace("\"", "")}","language":"${it.language.replace("\"", "")}"}""" }
        val response = httpClient.post("/api/media/$id/container-conversion") {
            setBody("""{"requested":[$rows]}""")
            contentType(ContentType.Application.Json)
        }
        runCatching { response.body<dev.jellystructure.media.StartConversionResponse>() }.getOrNull()
            ?: dev.jellystructure.media.StartConversionResponse(error = "HTTP ${response.status.value}")
    }.getOrDefault(dev.jellystructure.media.StartConversionResponse(error = "request failed"))

    suspend fun overrideLanguage(id: String, language: String): MediaItem? = runCatching {
        val response = httpClient.patch("/api/media/$id/language") {
            setBody("""{"language":"${language.replace("\"", "")}"}""")
            contentType(ContentType.Application.Json)
        }
        if (response.status == HttpStatusCode.OK) response.body<MediaItem>() else null
    }.getOrNull()

    suspend fun editMetadata(
        id: String,
        title: String? = null,
        overview: String? = null,
        year: Int? = null,
        originalTitle: String? = null,
        tags: List<String>? = null,
        genres: List<String>? = null,
        director: String? = null,
        studio: String? = null,
        network: String? = null,
        recorded: String? = null,   // DEB-11095: a home video's date; "" clears the owner's value
    ): MediaItem? = runCatching {
        val parts = buildList {
            if (title != null) add(""""title":"${title.replace("\"", "\\\"").replace("\n", "")}"""")
            if (overview != null) add(""""overview":"${overview.replace("\"", "\\\"")}"""")
            // Bug fix: unlike the other optional params here, `year` has no "not applicable to this
            // item kind" case — its null means "the operator cleared the field" and must always reach
            // the backend as an explicit `null`, not be silently omitted (which reads there as "leave
            // it unchanged" and made the Year field impossible to clear).
            add(""""year":${year ?: "null"}""")
            if (originalTitle != null) add(""""originalTitle":"${originalTitle.replace("\"", "\\\"")}"""")
            if (tags != null) add(""""tags":[${tags.joinToString(",") { "\"${it.replace("\"", "\\\"")}\"" }}]""")
            if (genres != null) add(""""genres":[${genres.joinToString(",") { "\"${it.replace("\"", "\\\"")}\"" }}]""")
            if (director != null) add(""""director":"${director.replace("\"", "\\\"")}"""")
            if (studio != null) add(""""studio":"${studio.replace("\"", "\\\"")}"""")
            if (network != null) add(""""network":"${network.replace("\"", "\\\"")}"""")
            if (recorded != null) add(""""recorded":"${recorded.replace("\"", "")}"""")
        }
        val response = httpClient.patch("/api/media/$id/metadata") {
            setBody("{${parts.joinToString(",")}}")
            contentType(ContentType.Application.Json)
        }
        // DEB-3701 FR-3: a 409 carries "<tag> is not used for <group>"; the page shows it instead of "Save failed".
        lastEditMetadataRefusal = if (response.status == HttpStatusCode.Conflict)
            runCatching { KJson.parseToJsonElement(response.bodyAsText()).jsonObject["error"]?.jsonPrimitive?.content }.getOrNull()
        else null
        if (response.status == HttpStatusCode.OK) response.body<MediaItem>() else null
    }.getOrNull()

    /** The reason of the last [editMetadata] the server refused with 409, or `null`. */
    var lastEditMetadataRefusal: String? = null
        private set

    // Phase 184 — sets (or, when [language] is null, clears back to automatic) the operator's chosen
    // TMDB metadata-fetch language. Triggers the ordinary re-pull path server-side; the returned item
    // already reflects the new title/overview/artwork/genres.
    suspend fun setMetadataLanguage(id: String, language: String?): MediaItem? = runCatching {
        httpClient.patch("/api/media/$id/metadata-language") {
            contentType(ContentType.Application.Json)
            setBody("""{"language":${language?.let { "\"$it\"" } ?: "null"}}""")
        }.body<MediaItem>()
    }.getOrNull()

    suspend fun getTmdbLanguages(id: String): Set<String> = runCatching {
        httpClient.get("/api/media/$id/tmdb-languages").body<List<TmdbLanguageCoverage>>().map { it.code }.toSet()
    }.getOrElse { emptySet() }

    // Phase 184 (FR-184-4) — the picker's own coverage read-out (title? overview? poster count?), not
    // just the bare codes [getTmdbLanguages] extracts for the resolver-trace visualization.
    suspend fun getTmdbLanguageCoverage(id: String): List<TmdbLanguageCoverage> = runCatching {
        httpClient.get("/api/media/$id/tmdb-languages").body<List<TmdbLanguageCoverage>>()
    }.getOrElse { emptyList() }

    suspend fun syncMedia(id: String, scope: String? = null): MediaItem? = runCatching {
        val body = if (scope != null) """{"scope":"$scope"}""" else "{}"
        val response = httpClient.post("/api/media/$id/sync") {
            setBody(body)
            contentType(ContentType.Application.Json)
        }
        if (response.status == HttpStatusCode.OK) response.body<MediaItem>() else null
    }.getOrNull()

    suspend fun syncSeason(id: String, seasonNumber: Int, scope: String = "episodes"): Int? = runCatching {
        @Serializable data class R(val synced: Int)
        val response = httpClient.post("/api/media/$id/seasons/$seasonNumber/sync") {
            setBody("""{"scope":"$scope"}""")
            contentType(ContentType.Application.Json)
        }
        if (response.status == HttpStatusCode.OK) response.body<R>().synced else null
    }.getOrNull()

    suspend fun repull(id: String): MediaItem? = runCatching {
        val response = httpClient.post("/api/media/$id/repull")
        if (response.status == HttpStatusCode.OK) response.body<MediaItem>() else null
    }.getOrNull()

    // Phase 130: trailer ingest — re-run TMDB /videos + selection, or clear a manually/auto-ingested one.
    suspend fun refetchTrailer(id: String): MediaItem? = runCatching {
        val response = httpClient.post("/api/media/$id/trailer/refetch")
        if (response.status == HttpStatusCode.OK) response.body<MediaItem>() else null
    }.getOrNull()

    suspend fun clearTrailer(id: String): MediaItem? = runCatching {
        val response = httpClient.delete("/api/media/$id/trailer")
        if (response.status == HttpStatusCode.OK) response.body<MediaItem>() else null
    }.getOrNull()

    // Permanently remove an item no longer in Jellyfin (the missing_from_source triage's "review &
    // remove if intended"). true = removed, false = server refused (still present in Jellyfin),
    // null = not found / request failed.
    suspend fun deleteItem(id: String): Boolean? = runCatching {
        when (httpClient.delete("/api/media/$id").status) {
            HttpStatusCode.NoContent -> true
            HttpStatusCode.Conflict -> false
            else -> null
        }
    }.getOrNull()

    // Phase 131/158: manual per-title IMDb rating re-sync (crawled from imdb.com).
    suspend fun syncImdbRating(id: String): MediaItem? = runCatching {
        val response = httpClient.post("/api/media/$id/imdb-rating/sync")
        if (response.status == HttpStatusCode.OK) response.body<MediaItem>() else null
    }.getOrNull()

    suspend fun getTriageCount(): TriageCount? = runCatching {
        httpClient.get("/api/triage/count").body<TriageCount>()
    }.getOrNull()

    /** DEB-5709 (FR-4) — flag the held-back titles by hand. Null when it worked; otherwise the server's sentence for why not. */
    suspend fun flagHeldBackMissing(): String? = runCatching {
        val response = httpClient.post("/api/triage/held-back/flag")
        if (response.status.isSuccess()) null
        else runCatching { KJson.parseToJsonElement(response.bodyAsText()).jsonObject["error"]?.jsonPrimitive?.content }.getOrNull()
            ?: "Could not flag them (${response.status.value})."
    }.getOrElse { "Could not reach the server." }

    /** DEB-2198 (FR-10.1) — the title's Refresh ▾ menu; [season] asks it for one season of a series. */
    suspend fun getRefreshMenu(id: String, season: Int? = null): RefreshMenu? = runCatching {
        httpClient.get("/api/media/$id/refresh" + if (season != null) "?season=$season" else "").body<RefreshMenu>()
    }.getOrNull()

    /** DEB-2198 (FR-10.1–3) — one feature for this title. The result, or the server's sentence for why it did not run (a 409 carries its reason). */
    suspend fun refreshTitle(id: String, feature: String, season: Int? = null): Pair<RefreshResult?, String?> = runCatching {
        val response = httpClient.post("/api/media/$id/refresh/$feature") {
            setBody(if (season != null) """{"season":$season}""" else "{}")
            contentType(ContentType.Application.Json)
        }
        if (response.status.isSuccess()) Pair(response.body<RefreshResult>(), null)
        else Pair(null, runCatching { KJson.parseToJsonElement(response.bodyAsText()).jsonObject["error"]?.jsonPrimitive?.content }.getOrNull() ?: "It did not run (${response.status.value}).")
    }.getOrElse { Pair(null, "Could not reach the server.") }

    /** Phase 261 (FR-261-10/11) — the title page's Checks card. */
    suspend fun getTitleChecks(id: String): TitleChecks? = runCatching {
        httpClient.get("/api/media/$id/checks").body<TitleChecks>()
    }.getOrNull()

    suspend fun getTriageItems(): List<TriageItem> = runCatching {
        httpClient.get("/api/triage").body<List<TriageItem>>()
    }.getOrDefault(emptyList())

    suspend fun getHistory(id: String): List<HistoryEntry> = runCatching {
        httpClient.get("/api/media/$id/history").body<List<HistoryEntry>>()
    }.getOrDefault(emptyList())

    suspend fun fetchEpisodeStills(id: String): Map<String, Int>? = runCatching {
        val response = httpClient.post("/api/media/$id/episodes/stills")
        if (response.status == HttpStatusCode.OK) response.body<Map<String, Int>>() else null
    }.getOrNull()

    suspend fun setEpisodeDefaultTrack(mediaId: String, epFilename: String, specifier: String): String? = runCatching {
        val encoded = encodeURIComponent(epFilename)
        val response = httpClient.post("/api/media/$mediaId/episodes/$encoded/tracks/default") {
            setBody("""{"specifier":"$specifier"}""")
            contentType(ContentType.Application.Json)
        }
        if (response.status.value in 200..299) null
        else runCatching { response.body<TrackOpError>().error }.getOrDefault("HTTP ${response.status.value}")
    }.getOrDefault("request failed")

    suspend fun setEpisodeTrackLanguage(mediaId: String, epFilename: String, specifier: String, language: String): TrackLangResult = runCatching {
        val encoded = encodeURIComponent(epFilename)
        val response = httpClient.post("/api/media/$mediaId/episodes/$encoded/tracks/language") {
            setBody("""{"specifier":"${specifier.replace("\"","")}","language":"${language.replace("\"","")}"}""")
            contentType(ContentType.Application.Json)
        }
        if (response.status.value in 200..299) {
            TrackLangResult(null, runCatching { response.body<LangWriteBody>().language }.getOrNull())
        } else {
            val refusal = languageRefusalOf(response)
            if (refusal != null) TrackLangResult(refusal.error, null, refusal)
            else {
                val body = runCatching { response.body<TrackOpError>() }.getOrNull()
                TrackLangResult(body?.error ?: "HTTP ${response.status.value}", null, detail = body?.detail)   // DEB-11734 (FR-4)
            }
        }
    }.getOrDefault(TrackLangResult("request failed", null))

    // Phase 128 — mirrors dev.jellystructure.media.ProbeDiagnosis/ProbeStatus (linuxX64-only, so a
    // hand-mirrored DTO here, matching this file's existing convention for backend response shapes).
    @Serializable
    enum class ProbeStatus { OK, NO_AUDIO, CORRUPT, UNREADABLE, PROBE_MISSING, UNKNOWN }

    @Serializable
    data class ProbeDiagnosis(
        val status: ProbeStatus,
        val detail: String,
        val streamCounts: Map<TrackKind, Int> = emptyMap(),
        val managed: Boolean = false,
    )

    @Serializable
    data class ReacquireResponse(val managed: Boolean, val ok: Boolean, val detail: String)

    suspend fun diagnoseTracks(id: String): ProbeDiagnosis? = runCatching {
        httpClient.get("/api/media/$id/tracks/diagnose").body<ProbeDiagnosis>()
    }.getOrNull()

    suspend fun diagnoseEpisodeTracks(mediaId: String, epFilename: String): ProbeDiagnosis? = runCatching {
        val encoded = encodeURIComponent(epFilename)
        httpClient.get("/api/media/$mediaId/episodes/$encoded/tracks/diagnose").body<ProbeDiagnosis>()
    }.getOrNull()

    /** DEB-8897 (FR-6) — mirrors `dev.jellystructure.media.ProbeLineDto`: the line under the file name, in the server's words, and whether the file changed since its tracks were read. */
    @Serializable
    data class ProbeLine(val line: String, val changed: Boolean)

    suspend fun probeLine(id: String): ProbeLine? = runCatching {
        httpClient.get("/api/media/$id/tracks/probe").body<ProbeLine>()
    }.getOrNull()

    suspend fun probeLineEpisode(mediaId: String, epFilename: String): ProbeLine? = runCatching {
        val encoded = encodeURIComponent(epFilename)
        httpClient.get("/api/media/$mediaId/episodes/$encoded/tracks/probe").body<ProbeLine>()
    }.getOrNull()

    suspend fun reprobeTracks(id: String): List<Track>? = runCatching {
        val response = httpClient.post("/api/media/$id/tracks/reprobe")
        if (response.status.value in 200..299) response.body<List<Track>>() else null
    }.getOrNull()

    suspend fun reprobeEpisodeTracks(mediaId: String, epFilename: String): List<Track>? = runCatching {
        val encoded = encodeURIComponent(epFilename)
        val response = httpClient.post("/api/media/$mediaId/episodes/$encoded/tracks/reprobe")
        if (response.status.value in 200..299) response.body<List<Track>>() else null
    }.getOrNull()

    suspend fun reacquire(id: String): ReacquireResponse? = runCatching {
        httpClient.post("/api/media/$id/reacquire").body<ReacquireResponse>()
    }.getOrNull()

    suspend fun reacquireEpisode(mediaId: String, epFilename: String): ReacquireResponse? = runCatching {
        val encoded = encodeURIComponent(epFilename)
        httpClient.post("/api/media/$mediaId/episodes/$encoded/reacquire").body<ReacquireResponse>()
    }.getOrNull()

    /** Phase 109: reordering is now a queued ffmpeg-remux job — returns the job id, or null on failure. */
    suspend fun reorderTracks(id: String, kind: String, order: List<String>): String? = runCatching {
        val orderJson = order.joinToString(",") { "\"${it.replace("\"", "")}\"" }
        val response = httpClient.post("/api/media/$id/tracks/reorder") {
            setBody("""{"kind":"$kind","order":[$orderJson]}""")
            contentType(ContentType.Application.Json)
        }
        if (response.status.value !in 200..299) return@runCatching null
        @Serializable data class JobIdResp(val jobId: String)
        response.body<JobIdResp>().jobId
    }.getOrNull()

    /** 315 FR-315-8 — what a queue request answered: the job id, or the server's own `error` text (409, 503...). */
    data class QueueResult(val jobId: String?, val error: String?)

    @Serializable private data class QueueErrorBody(val error: String? = null)
    @Serializable private data class QueueJobBody(val jobId: String)

    private suspend fun queueResult(response: io.ktor.client.statement.HttpResponse): QueueResult {
        if (response.status.value in 200..299) return QueueResult(response.body<QueueJobBody>().jobId, null)
        val text = runCatching { response.body<QueueErrorBody>().error }.getOrNull()
        return QueueResult(null, text?.takeIf { it.isNotBlank() } ?: "the server answered ${response.status.value}")
    }

    /** Phase 144: drop a track from a movie file via the queued ffmpeg-remux "remove" job. Used by "Fix cover track"
     *  to drop a cover-image-muxed-as-video stream. A refusal carries the server's reason (315 FR-315-8). */
    suspend fun removeTrack(id: String, specifier: String): QueueResult = runCatching {
        queueResult(httpClient.delete("/api/media/$id/tracks/${specifier.encodeURL()}"))
    }.getOrElse { QueueResult(null, "no answer from the server") }

    /** Phase 144: episode variant of [removeTrack] (a series' cover track lives on the episode file). */
    suspend fun removeEpisodeTrack(id: String, epFilename: String, specifier: String): QueueResult = runCatching {
        queueResult(httpClient.delete("/api/media/$id/episodes/${epFilename.encodeURL()}/tracks/${specifier.encodeURL()}"))
    }.getOrElse { QueueResult(null, "no answer from the server") }

    /** 315 FR-315-7 — files the cover repair rewrites that share their bytes with a name outside the library. */
    @Serializable
    data class CoverRepairCost(val sharedFiles: Int = 0, val sharedBytes: Long = 0L, val sharedGb: Double = 0.0)

    suspend fun coverRepairCost(id: String): CoverRepairCost? = runCatching {
        val response = httpClient.get("/api/media/$id/cover-repair-cost")
        if (response.status.value !in 200..299) null else response.body<CoverRepairCost>()
    }.getOrNull()

    @Serializable
    data class MkvLayoutStatus(
        val brokenPaths: List<String> = emptyList(),
        /** Phase 201, 2026-09-13 amendment — the same "unplayable in Ravilo" symptom via a corrupted
         *  element size rather than an evicted Tracks element (see MkvLayout.ELEMENT_SIZE_OVERFLOW).
         *  Kept separate from [brokenPaths] so the banner's copy stays honest about which is true. */
        val corruptSizePaths: List<String> = emptyList(),
    )

    /** Phase 201 amendment (2026-09-13, FR-201-11) — a live, uncached check of just this title's own
     *  MKV file(s) for either repairable defect (see MkvLayout.kt). */
    suspend fun mkvLayoutStatus(id: String): MkvLayoutStatus? = runCatching {
        httpClient.get("/api/media/$id/health/mkv-layout").body<MkvLayoutStatus>()
    }.getOrNull()

    @Serializable
    private data class MkvRepairReq(val mediaId: String, val paths: List<String>)

    /** Phase 201 amendment (2026-09-13, FR-201-12) — queue a repair of exactly the paths passed in (this
     *  title's own broken files, never the whole library). Returns the media-job id (progress/outcome
     *  show on Activity ▸ Jobs, per the same 2026-09-13 amendment that moved this off the request
     *  thread — see MkvLayoutAudit.repair's doc), or null if it couldn't even be queued. */
    suspend fun repairMkvLayout(mediaId: String, paths: List<String>): String? = runCatching {
        val response = httpClient.post("/api/media/health/mkv-layout/repair") {
            contentType(ContentType.Application.Json)
            setBody(MkvRepairReq(mediaId, paths))
        }
        if (response.status.value !in 200..299) return@runCatching null
        @Serializable data class JobIdResp(val jobId: String)
        response.body<JobIdResp>().jobId
    }.getOrNull()

    // ── Phase 254: a file damaged past its first Cluster ────────────────────────────────────────

    @Serializable
    data class FileIntegrityFile(
        val path: String,
        val state: String,                 // "damaged" | "unchecked" (clean files are only counted)
        val damageCount: Int = 0,
        val firstDamage: String? = null,
        val checkedAt: Long? = null,
        val sourcePath: String? = null,    // the clean copy the server found, if any
        val command: String? = null,       // the lossy remux, for a file with no clean copy; a replacement's is asked for per file (263)
        val emptyTracks: String? = null,   // DEB-3642 FR-1 — the sentence naming the tracks the file lists but holds no packets for
    )

    @Serializable
    data class FileIntegrityStatus(val total: Int = 0, val clean: Int = 0, val unchecked: Int = 0, val files: List<FileIntegrityFile> = emptyList())

    // Phase 263 (FR-263-6) — one file's replacement, worked out on request: which source track goes under
    // each library track's label, and the command — or why there is none.
    @Serializable
    data class TrackPair(
        val libraryIndex: Int, val sourceIndex: Int, val kind: String, val language: String,
        val by: String, val matched: Int = 0, val window: Int = 0, val identicalTo: List<Int> = emptyList(),
    )

    @Serializable
    data class FileRepairPlan(
        val path: String, val sourcePath: String? = null, val command: String? = null, val refusal: String? = null,
        val pairs: List<TrackPair> = emptyList(),
    )

    suspend fun fileRepairPlan(id: String, path: String): FileRepairPlan? = runCatching {
        val response = httpClient.get("/api/media/$id/health/integrity/plan?path=${path.encodeURL()}")
        if (response.status.value !in 200..299) return@runCatching null
        response.body<FileRepairPlan>()
    }.getOrNull()

    suspend fun fileIntegrityStatus(id: String): FileIntegrityStatus? = runCatching {
        httpClient.get("/api/media/$id/health/integrity").body<FileIntegrityStatus>()
    }.getOrNull()

    /** FR-254-6 — queue a deep check of this title's unchecked files. True if the request was accepted.
     *  Phase 261: per file; [check] = "verify" | "lengths" narrows it to one check, [force] re-runs checked files too. */
    suspend fun checkFileIntegrity(id: String, check: String? = null, force: Boolean = false): Boolean = runCatching {
        val q = listOfNotNull(check?.let { "check=$it" }, "force=true".takeIf { force }).joinToString("&")
        httpClient.post("/api/media/$id/health/integrity/check" + (if (q.isEmpty()) "" else "?$q")).status.value in 200..299
    }.getOrDefault(false)

    // ── Phase 255: a track that stops before the file does ─────────────────────────────────────

    @Serializable
    data class TrackCoverageFinding(
        val kind: String, val streamIndex: Int? = null, val trackKind: String? = null, val language: String? = null, val codec: String? = null,
        val endsMs: Long, val referenceMs: Long, val headerMs: Long? = null,
        val what: String, val experience: String, val who: String, val suggestion: String, val command: String? = null,
    )

    @Serializable
    data class TrackCoverageFile(
        val path: String,
        val state: String,                 // "findings" | "unchecked" (clean files are only counted)
        val contentEndMs: Long? = null,
        val headerMs: Long? = null,
        val checkedAt: Long? = null,
        val season: Int? = null,
        val findings: List<TrackCoverageFinding> = emptyList(),
    )

    @Serializable
    data class TrackCoverageStatus(val total: Int = 0, val clean: Int = 0, val unchecked: Int = 0, val files: List<TrackCoverageFile> = emptyList())

    suspend fun trackCoverageStatus(id: String): TrackCoverageStatus? = runCatching {
        httpClient.get("/api/media/$id/health/tracks").body<TrackCoverageStatus>()
    }.getOrNull()

    // ── DEB-3637 (DEB-3633 FR-6) — this title's picture-and-sound holes. Every word is the server's. ──

    @Serializable
    data class TimelineFile(
        val path: String,
        val state: String = "holes",
        val season: Int? = null,
        val episodeTag: String? = null,
        val checkedAt: Long? = null,
        val holeCount: Int = 0,
        val missingMs: Long = 0,
        val longestMs: Long = 0,
        val worstTrackMissingMs: Long? = null,
        val holeLines: List<String> = emptyList(),
        val what: String = "",
        val experience: String = "",
        val suggestion: String = "",
    )

    @Serializable
    data class TimelineSeason(val season: Int? = null, val line: String = "")

    @Serializable
    data class TimelineStatus(val total: Int = 0, val whole: Int = 0, val unchecked: Int = 0, val files: List<TimelineFile> = emptyList(), val seasons: List<TimelineSeason> = emptyList())

    suspend fun timelineStatus(id: String): TimelineStatus? = runCatching {
        httpClient.get("/api/media/$id/health/timeline").body<TimelineStatus>()
    }.getOrNull()

    // ── Phase 317 (FR-317-10) — this title's A/V sync. Every word is the server's; the page prints it. ──

    @Serializable
    data class AvSyncWindow(
        @SerialName("at_ms") val atMs: Long = 0,
        @SerialName("offset_ms") val offsetMs: Long? = null,
        val conf: Double = 0.0,
        val frames: Int = 0,
        val confident: Boolean = false,
    )

    @Serializable
    data class AvSyncFile(
        val path: String,
        val state: String,                 // "offset" | "drift" | "unknown" (in_sync files are only counted)
        @SerialName("offset_ms") val offsetMs: Long? = null,
        @SerialName("drift_from_ms") val driftFromMs: Long? = null,
        @SerialName("drift_to_ms") val driftToMs: Long? = null,
        @SerialName("drift_from_ms_at") val driftFromMsAt: Long? = null,
        @SerialName("drift_to_ms_at") val driftToMsAt: Long? = null,
        val reason: String? = null,
        @SerialName("reason_label") val reasonLabel: String? = null,
        @SerialName("checked_at") val checkedAt: Long? = null,
        val season: Int? = null,
        val audio: String? = null,
        @SerialName("audio_stream_index") val audioStreamIndex: Int? = null,
        @SerialName("audio_mark") val audioMark: String? = null,
        val what: String? = null,
        val experience: String? = null,
        val who: String? = null,
        val suggestion: String? = null,
        val command: String? = null,
        /** FR-317-24 — the server's own sentence for why there is no command; rendered as it arrives. */
        @SerialName("no_command_reason") val noCommandReason: String? = null,
        val shifted: List<String> = emptyList(),
        val left: List<String> = emptyList(),
        val windows: List<AvSyncWindow> = emptyList(),
        /** DEB-11781 (FR-1) — the server's own state, button label and sentence for shifting this file. */
        val shift: AvShift? = null,
        /** DEB-11782 (FR-7) — the quiet *Audio shifted N ms later by jellystructure* line and its Undo, when the file carries the tag. */
        val undo: AvUndo? = null,
    )

    /** DEB-11782 (FR-7) — `state` is the Undo button's (available · queued · running · seeded · unsupported); `note` is what Undo cannot give back. The words are the server's. */
    @Serializable
    data class AvUndo(val ms: Long = 0, val line: String = "", val state: String = "available", val label: String = "Undo", val sentence: String? = null, val step: String? = null, val note: String? = null)

    /** DEB-11781 (FR-1) — `state` is available · queued · running · seeded · off · unsupported · refused · none; the words are the server's. */
    @Serializable
    data class AvShift(val state: String = "none", val label: String? = null, val sentence: String? = null, val step: String? = null)

    /** DEB-11781 (FR-2) — the header's *Shift all (N)* and the line under it that counts what it leaves out. */
    @Serializable
    data class AvShiftAll(val count: Int = 0, val label: String = "", val skipped: String? = null)

    @Serializable
    data class AvShiftRequest(val paths: List<String> = emptyList(), val all: Boolean = false, val undo: Boolean = false)

    @Serializable
    data class AvShiftQueued(val path: String, @SerialName("job_id") val jobId: String = "")

    @Serializable
    data class AvShiftRefused(val path: String, val sentence: String = "")

    @Serializable
    data class AvShiftAnswer(val queued: List<AvShiftQueued> = emptyList(), val refused: List<AvShiftRefused> = emptyList())

    /** DEB-11781 (FR-2) — queues the shift of [paths] (or of the whole title). A 409 carries the sentences for why nothing was queued. */
    suspend fun avSyncShift(id: String, paths: List<String>, all: Boolean = false, undo: Boolean = false): AvShiftAnswer? = runCatching {
        httpClient.post("/api/media/$id/health/avsync/shift") {
            contentType(ContentType.Application.Json)
            setBody(AvShiftRequest(paths, all, undo))
        }.body<AvShiftAnswer>()
    }.getOrNull()

    @Serializable
    data class AvSyncStatus(
        val enabled: Boolean = false,
        val total: Int = 0,
        @SerialName("in_sync") val inSync: Int = 0,
        val unchecked: Int = 0,
        val unknown: Int = 0,
        @SerialName("zero_frames") val zeroFrames: Int = 0,
        val files: List<AvSyncFile> = emptyList(),
        @SerialName("shift_all") val shiftAll: AvShiftAll? = null,
    )

    suspend fun avSyncStatus(id: String): AvSyncStatus? = runCatching {
        httpClient.get("/api/media/$id/health/avsync").body<AvSyncStatus>()
    }.getOrNull()

    @Serializable
    data class AvSyncSettings(
        val enabled: Boolean = false,
        val reachable: Boolean = false,
        val status: String = "",
        val model: String = "",
        @SerialName("unseen_roots") val unseenRoots: List<String> = emptyList(),
    )

    /** FR-317-13 — the Settings card's one status line, decided by the server. */
    suspend fun avSyncSettings(): AvSyncSettings? = runCatching {
        httpClient.get("/api/config/avsync/status").body<AvSyncSettings>()
    }.getOrNull()

    @Serializable
    private data class IntegrityRepairReq(val mediaId: String, val paths: List<String>, val lossy: Boolean)

    /** FR-254-10/11 — queue the repair; the job id, or null if it couldn't be queued. */
    suspend fun repairFileDamage(mediaId: String, paths: List<String>, lossy: Boolean): String? = runCatching {
        val response = httpClient.post("/api/media/health/integrity/repair") {
            contentType(ContentType.Application.Json)
            setBody(IntegrityRepairReq(mediaId, paths, lossy))
        }
        if (response.status.value !in 200..299) return@runCatching null
        @Serializable data class JobIdResp(val jobId: String)
        response.body<JobIdResp>().jobId
    }.getOrNull()

    suspend fun getRecentActivity(): List<HistoryEntry> = runCatching {
        httpClient.get("/api/activity/recent").body<List<HistoryEntry>>()
    }.getOrDefault(emptyList())

    suspend fun jellyfinRefresh(id: String): Boolean = runCatching {
        val response = httpClient.post("/api/media/$id/jellyfin-refresh")
        response.status.value in 200..299
    }.getOrDefault(false)

    suspend fun setEpisodeMetadata(mediaId: String, filename: String, title: String?, overview: String?): Boolean = runCatching {
        val encoded = encodeURIComponent(filename)
        val parts = buildList {
            if (title != null) add(""""title":"${title.replace("\"", "\\\"").replace("\n", "")}"""")
            if (overview != null) add(""""overview":"${overview.replace("\"", "\\\"")}"""")
        }
        val response = httpClient.patch("/api/media/$mediaId/episodes/$encoded/metadata") {
            setBody("{${parts.joinToString(",")}}")
            contentType(ContentType.Application.Json)
        }
        response.status.value in 200..299
    }.getOrDefault(false)

    suspend fun jellyfinRefreshAll(): Boolean = runCatching {
        val response = httpClient.post("/api/jellyfin/refresh")
        response.status.value in 200..299
    }.getOrDefault(false)

    suspend fun batchFetchArtwork(): Boolean = runCatching {
        val response = httpClient.post("/api/media/batch/artwork")
        response.status.value in 200..299
    }.getOrDefault(false)

    /** Phase 192 (FR-192-2) — the one-time corrupt-artwork sweep. */
    suspend fun batchArtworkRepair(): Boolean = runCatching {
        val response = httpClient.post("/api/media/batch/artwork-repair")
        response.status.value in 200..299
    }.getOrDefault(false)

    /** Phase 315 (FR-315-4) — start the read-only check for torrents an earlier in-place edit may have changed. */
    suspend fun seedingDamageCheck(): Boolean = runCatching {
        val response = httpClient.post("/api/seeding/damage-check")
        response.status.value in 200..299
    }.getOrDefault(false)

    suspend fun batchJellyfinPush(): Boolean = runCatching {
        val response = httpClient.post("/api/media/batch/jellyfin-push")
        response.status.value in 200..299
    }.getOrDefault(false)

    suspend fun setEpisodeForcedFlag(mediaId: String, epFilename: String, specifier: String, forced: Boolean): Boolean = runCatching {
        val encoded = encodeURIComponent(epFilename)
        val response = httpClient.post("/api/media/$mediaId/episodes/$encoded/tracks/forced") {
            contentType(ContentType.Application.Json)
            setBody("""{"specifier":"${specifier.replace("\"", "")}","forced":$forced}""")
        }
        response.status.value in 200..299
    }.getOrDefault(false)

    /** Phase 109: per-episode reordering is now a queued ffmpeg-remux job — returns the job id, or null
     *  on failure. */
    suspend fun reorderEpisodeTracks(mediaId: String, epFilename: String, kind: String, order: List<String>): String? = runCatching {
        val encoded = encodeURIComponent(epFilename)
        val orderJson = order.joinToString(",") { "\"${it.replace("\"", "")}\"" }
        val response = httpClient.post("/api/media/$mediaId/episodes/$encoded/tracks/reorder") {
            setBody("""{"kind":"$kind","order":[$orderJson]}""")
            contentType(ContentType.Application.Json)
        }
        if (response.status.value !in 200..299) return@runCatching null
        @Serializable data class JobIdResp(val jobId: String)
        response.body<JobIdResp>().jobId
    }.getOrNull()

    suspend fun setForcedFlag(id: String, specifier: String, forced: Boolean): Boolean = runCatching {
        val response = httpClient.post("/api/media/$id/tracks/forced") {
            contentType(ContentType.Application.Json)
            setBody("""{"specifier":"$specifier","forced":$forced}""")
        }
        response.status.value in 200..299
    }.getOrDefault(false)

    /** @deprecated use getSeedingReport */
    suspend fun getSeedingStatus(id: String): SeedingStatus? = runCatching {
        // Legacy compatibility shim — returns unconfigured if new report is empty
        val report = httpClient.get("/api/media/$id/seeding").body<SeedingReport>()
        if (!report.guard.configured) SeedingStatus("unconfigured")
        else if (!report.reachable) SeedingStatus("unreachable")
        else if (report.torrents.any { it.state == "seeding" }) SeedingStatus("blocked", report.torrents.first { it.state == "seeding" }.name)
        else SeedingStatus("allowed")
    }.getOrNull()

    suspend fun getSeedingReport(id: String): SeedingReport? = runCatching {
        httpClient.get("/api/media/$id/seeding").body<SeedingReport>()
    }.getOrNull()

    suspend fun getTrackers(): List<TrackerEntry> = runCatching {
        httpClient.get("/api/metadata/trackers").body<List<TrackerEntry>>()
    }.getOrDefault(emptyList())

    suspend fun createTracker(name: String, private: Boolean, hosts: List<String>): Boolean = runCatching {
        httpClient.post("/api/metadata/trackers") {
            contentType(ContentType.Application.Json)
            val hostsJson = "[${hosts.joinToString(",") { jsonStr(it) }}]"
            setBody("""{"name":${jsonStr(name)},"private":$private,"hosts":$hostsJson}""")
        }.status.value in 200..299
    }.getOrDefault(false)

    suspend fun updateTracker(name: String, newName: String?, private: Boolean?, hosts: List<String>?): Boolean = runCatching {
        httpClient.put("/api/metadata/trackers/${name.encodeURL()}") {
            contentType(ContentType.Application.Json)
            val parts = buildList {
                if (newName != null) add(""""name":${jsonStr(newName)}""")
                if (private != null) add(""""private":$private""")
                if (hosts != null) add(""""hosts":[${hosts.joinToString(",") { jsonStr(it) }}]""")
            }
            setBody("{${parts.joinToString(",")}}")
        }.status.value in 200..299
    }.getOrDefault(false)

    suspend fun deleteTracker(name: String): Boolean = runCatching {
        httpClient.delete("/api/metadata/trackers/${name.encodeURL()}").status.value in 200..299
    }.getOrDefault(false)

    suspend fun getUnmappedTrackers(): List<DetectedTrackerGroup> = runCatching {
        httpClient.get("/api/metadata/trackers/unmapped").body<List<DetectedTrackerGroup>>()
    }.getOrDefault(emptyList())

    suspend fun revertHistoryEntry(id: String, entryId: String): MediaItem? = runCatching {
        httpClient.post("/api/media/$id/history/$entryId/revert").body<MediaItem>()
    }.getOrNull()

    suspend fun getDrift(id: String): DriftResult? = runCatching {
        httpClient.get("/api/media/$id/drift").body<DriftResult>()
    }.getOrNull()

    suspend fun tmdbSearch(id: String, query: String, year: Int? = null): List<TmdbMatchResult> = runCatching {
        httpClient.get("/api/media/$id/tmdb-search") {
            parameter("q", query)
            if (year != null) parameter("year", year)
        }.body<List<TmdbMatchResult>>()
    }.getOrDefault(emptyList())

    suspend fun patchCast(id: String, cast: List<Person>): MediaItem? = runCatching {
        httpClient.patch("/api/media/$id/cast") {
            contentType(ContentType.Application.Json)
            setBody(cast)
        }.body<MediaItem>()
    }.getOrNull()

    suspend fun patchCrew(id: String, crew: List<Person>): MediaItem? = runCatching {
        httpClient.patch("/api/media/$id/crew") {
            contentType(ContentType.Application.Json)
            setBody(crew)
        }.body<MediaItem>()
    }.getOrNull()

    suspend fun fetchCastFromTmdb(id: String): MediaItem? = runCatching {
        httpClient.post("/api/media/$id/cast/fetch").body<MediaItem>()
    }.getOrNull()

    suspend fun patchEpisodeCast(id: String, filename: String, guests: List<Person>): MediaItem? = runCatching {
        val encoded = encodeURIComponent(filename)
        httpClient.patch("/api/media/$id/episodes/$encoded/cast") {
            contentType(ContentType.Application.Json)
            setBody(guests)
        }.body<MediaItem>()
    }.getOrNull()

    suspend fun patchEpisodeCrew(id: String, filename: String, crew: List<Person>): MediaItem? = runCatching {
        val encoded = encodeURIComponent(filename)
        httpClient.patch("/api/media/$id/episodes/$encoded/crew") {
            contentType(ContentType.Application.Json)
            setBody(crew)
        }.body<MediaItem>()
    }.getOrNull()

    suspend fun fetchEpisodeCastFromTmdb(id: String, filename: String): MediaItem? = runCatching {
        val encoded = encodeURIComponent(filename)
        httpClient.post("/api/media/$id/episodes/$encoded/cast/fetch").body<MediaItem>()
    }.getOrNull()

    suspend fun searchPeople(query: String): List<PersonSearchResult> = runCatching {
        httpClient.get("/api/people/search") {
            parameter("q", query)
        }.body<List<PersonSearchResult>>()
    }.getOrDefault(emptyList())

    // Phase 96 — bulk track reorder
    suspend fun bulkReorderPlan(mediaId: String, kind: String, scope: String, order: List<String>, setDefault: Boolean): BulkPlanResponse? = runCatching {
        val orderJson = order.joinToString(",") { "\"${it.replace("\"", "\\\"")}\"" }
        httpClient.post("/api/media/$mediaId/tracks/bulk-reorder/plan") {
            contentType(ContentType.Application.Json)
            setBody("""{"kind":"$kind","scope":"$scope","order":[$orderJson],"setDefault":$setDefault}""")
        }.body<BulkPlanResponse>()
    }.getOrNull()

    suspend fun startBulkReorder(mediaId: String, kind: String, scope: String, order: List<String>, setDefault: Boolean, optIn: List<String>): String? = runCatching {
        val orderJson = order.joinToString(",") { "\"${it.replace("\"", "\\\"")}\"" }
        val optInJson = optIn.joinToString(",") { "\"${it.replace("\"", "\\\"")}\"" }
        val body = httpClient.post("/api/media/$mediaId/tracks/bulk-reorder") {
            contentType(ContentType.Application.Json)
            setBody("""{"kind":"$kind","scope":"$scope","order":[$orderJson],"setDefault":$setDefault,"optIn":[$optInJson]}""")
        }.body<Map<String, String>>()
        body["jobId"]
    }.getOrNull()
}

@Serializable
data class PersonSearchResult(
    val tmdbId: Int,
    val name: String,
    val profilePath: String? = null,
    val knownForDepartment: String = "",
)

@Serializable
data class SeedingStatus(val status: String, val torrentName: String? = null, val detail: String? = null)

@Serializable
data class TorrentCoversDto(val all: Boolean = false, val s: Int? = null, val e: Int? = null)

@Serializable
data class TorrentRef(
    val hash: String,
    val name: String,
    val announce: List<String>,
    val state: String,
    val ratio: Double,
    val seeders: Int,
    val leechers: Int,
    val uploaded: String,
    val added: String,
    val seedTime: String,
    val scope: String,
    val covers: TorrentCoversDto? = null,
    val xseed: String? = null,
    val xseedNote: String? = null,
    val error: String? = null,
)

@Serializable
data class GuardStatusDto(val configured: Boolean, val reachable: Boolean)

@Serializable
data class SeasonInfoDto(val n: Int, val episodes: Int)

@Serializable
data class SeedingReport(
    val guard: GuardStatusDto,
    val torrents: List<TorrentRef>,
    val takenAt: Long = 0L,
    val ttl: Long = 600L,
    val reachable: Boolean = false,
    val seasons: List<SeasonInfoDto> = emptyList(),
)

@Serializable
data class TrackerEntry(
    val name: String,
    @SerialName("private") val isPrivate: Boolean = false,
    val hosts: List<String> = emptyList(),
    val torrentCount: Int = 0,
)

@Serializable
data class DetectedTrackerGroup(val hosts: List<String>, val torrentCount: Int)

@Serializable
data class DriftField(val field: String, val inJellyfin: String, val inDb: String)

// Phase 115 — three-state sync evaluation: "nfo_stale" | "jellyfin_behind" | "external_drift" | "converged".
// Phase 193 (FR-193-4): nfoWrittenAt is set only for "jellyfin_behind", so the banner can show elapsed time.
@Serializable
data class DriftResult(val state: String, val message: String, val fields: List<DriftField> = emptyList(), val nfoWrittenAt: Long? = null)

@Serializable
data class TmdbMatchResult(
    val id: Int,
    val title: String,
    val year: String,
    val posterPath: String? = null,
    val overview: String = "",
)

// Phase 96 — bulk track reorder DTOs
@Serializable
data class BulkTrackSummary(
    val specifier: String,
    val language: String? = null,
    val title: String? = null,
    val isDefault: Boolean = false,
    val isStray: Boolean = false,
)

@Serializable
data class BulkPlanEpisode(
    val filename: String,
    val code: String,
    val title: String? = null,
    val status: String, // will_reorder | already_correct | partial | needs_review | nothing_to_do
    val currentOrder: List<BulkTrackSummary> = emptyList(),
    val proposedOrder: List<BulkTrackSummary> = emptyList(),
    val reason: String = "",
    val estSeconds: Double = 0.0,
    val remux: Boolean = false,
)

@Serializable
data class BulkPlanResponse(
    val episodes: List<BulkPlanEpisode> = emptyList(),
    val scopeCount: Int = 0,
    val willReorder: Int = 0,
    val alreadyCorrect: Int = 0,
    val partial: Int = 0,
    val needsReview: Int = 0,
    val nothingToDo: Int = 0,
    val totalEstSeconds: Double = 0.0,
    val remuxCount: Int = 0,
)
