package dev.jellystructure.server.routes

import dev.jellystructure.server.respondCachedBytes
import dev.jellystructure.arr.ArrRescanService
import dev.jellystructure.nextRunDelayMs
import dev.jellystructure.nowEpochSec
import dev.jellystructure.runTagged
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.SessionKey
import dev.jellystructure.auth.JellyfinItem
import dev.jellystructure.io.FileIo
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.PipelineStep
import dev.jellystructure.jobs.JobEvent
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.log.Logger
import dev.jellystructure.log.WorkerId
import dev.jellystructure.media.ArtworkAdminWrites
import dev.jellystructure.media.ArtworkAsset
import dev.jellystructure.media.ArtworkTargets
import dev.jellystructure.media.ArtworkWrite
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.assetFilePath
import dev.jellystructure.media.refuseRootFolderImage
import dev.jellystructure.media.clearTmdbMatch
import dev.jellystructure.media.EpisodeEditSnap
import dev.jellystructure.media.FfmpegRunner
import dev.jellystructure.media.FfprobeRunner
import dev.jellystructure.media.FileProbe
import dev.jellystructure.media.HandEdits
import dev.jellystructure.media.ProbeDiagnosis
import dev.jellystructure.media.LogoDownloader
import dev.jellystructure.media.MediaHistory
import dev.jellystructure.media.OwnCredits
import dev.jellystructure.media.checkCredits
import dev.jellystructure.media.isOwnPersonId
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.MkvpropeditRunner
import dev.jellystructure.media.PipelineDeps
import dev.jellystructure.media.ProcessingViews
import dev.jellystructure.media.ScanCounts
import dev.jellystructure.media.ScanDialogs
import dev.jellystructure.media.ScanRunRequest
import dev.jellystructure.media.ScanRunStarted
import dev.jellystructure.media.ProcessingSchedule
import dev.jellystructure.config.ProcessingFeatures
import dev.jellystructure.config.processingOrDerived
import dev.jellystructure.media.PipelineStepOps
import dev.jellystructure.media.RunTarget
import dev.jellystructure.media.effectivePipeline
import dev.jellystructure.media.runPipeline
import dev.jellystructure.media.Scanner
import dev.jellystructure.media.RESUME_NO_RECORD
import dev.jellystructure.media.ScanTracker
import dev.jellystructure.media.StartedRun
import dev.jellystructure.model.ActivityRefusal
import dev.jellystructure.model.ActivityRunStarted
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.MediaTrailer
import dev.jellystructure.model.TagScope
import dev.jellystructure.model.NfoFileNode
import dev.jellystructure.model.NfoFileTree
import dev.jellystructure.model.Person
import dev.jellystructure.model.RecordedDate
import dev.jellystructure.model.RecordedSource
import dev.jellystructure.model.TrackKind
import dev.jellystructure.resolver.LanguageResolver
import dev.jellystructure.resolver.primaryAudioLanguage
import dev.jellystructure.nfo.NfoWriter
import dev.jellystructure.tmdb.TmdbClient
import dev.jellystructure.tmdb.TmdbImage
import dev.jellystructure.tv.RaviloConfigService
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.request.receive
import io.ktor.server.request.receiveMultipart
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.utils.io.readRemaining
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.AtomicInt
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import dev.jellystructure.torrent.SeedingCheckResult
import dev.jellystructure.torrent.SeedingGuard
import dev.jellystructure.torrent.SeedingSnapshot
import dev.jellystructure.shared.tv.Condition
import dev.jellystructure.shared.tv.ConditionGroup
import dev.jellystructure.shared.tv.MatchMode
import dev.jellystructure.shared.tv.anyCondition
import dev.jellystructure.shared.tv.migrateFlatQuery
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.coroutines.isActive

@Serializable
private data class JellyfinLocksResponse(val lockData: Boolean, val lockedFields: List<String>)

@Serializable
private data class PersonSearchResult(
    val tmdbId: Int,
    val name: String,
    val profilePath: String? = null,
    val knownForDepartment: String = "",
)

// --- Phase 47: artwork candidate gallery DTOs ---
@Serializable
private data class ArtworkCandidate(
    val filePath: String,
    val lang: String?,       // null = no-language / textless (surfaced as "xx" in the UI)
    val voteAverage: Double,
    val width: Int,
    val height: Int,
    val onDisk: Boolean,     // R124: the artwork is actually on disk AND (best-effort) this candidate
                             // matches the scanned file_path. Never true when the asset isn't on disk.
)

@Serializable
private data class ArtworkCandidatesResponse(
    val asset: String,
    val onDiskExists: Boolean,
    val resolvedLanguage: String?,
    val candidates: List<ArtworkCandidate>,
)

@Serializable
private data class SaveCandidateRequest(val asset: String = "", val source: String)

// Wire shape for GET /api/media/{id}/episodes/stills — mirrors the frontend's EpisodeStillStatus.
// Phase 149: episodeNumber disambiguates entries sharing a filename (a multi-episode file) — the
// frontend used to key these by filename alone, collapsing a group's N statuses down to one.
@Serializable
private data class EpisodeStillStatusDto(val filename: String, val stillExists: Boolean, val stillPath: String, val source: String? = null, val episodeNumber: Int? = null, val manual: Boolean = false)

/**
 * Phase 149: resolves the target episode for a still-related route. Several episodes can share
 * [epFilename] (a multi-episode file) — [epNum], when present, disambiguates which one via an EXACT
 * match (never silently falls back to "first match" once the caller has told us which episode it
 * means, since that could misdirect an edit to the wrong episode). Omitted [epNum] (an older client, or
 * the overwhelmingly common non-ambiguous case) falls back to plain filename matching, unchanged from
 * pre-149 behavior.
 */
private fun resolveStillEpisode(item: MediaItem, epFilename: String, epNum: Int?): Episode? =
    if (epNum != null) item.episodes.firstOrNull { it.filename == epFilename && it.episodeNumber == epNum }
    else item.episodes.firstOrNull { it.filename == epFilename }

// Wire shape for the batch fire-and-forget endpoints ("…started", item count).
@Serializable
private data class BatchStartedResponse(val status: String, val total: Int)

// Wire shape for GET /api/media/{id}/seasons — mirrors the frontend's SeasonStatus.
@Serializable
private data class SeasonStatusDto(val season: Int, val posterExists: Boolean, val posterManual: Boolean = false)

private fun mapCandidates(images: List<TmdbImage>, onDiskSource: String?): List<ArtworkCandidate> =
    images.map { img ->
        ArtworkCandidate(
            filePath = img.filePath,
            lang = img.languageCode,
            voteAverage = img.voteAverage,
            width = img.width,
            height = img.height,
            onDisk = onDiskSource != null && img.filePath == onDiskSource,
        )
    }

// Shared lenient parser — reused across handlers so a Json format isn't rebuilt per request
// (kotlinx.serialization advises against per-call `Json { }` creation).
private val lenientJson = Json { ignoreUnknownKeys = true }

fun Route.mediaRoutes(
    store: MediaStore,
    scanner: Scanner,
    artwork: ArtworkDownloader,
    tmdbClient: TmdbClient,
    appScope: CoroutineScope,
    scanTracker: ScanTracker,
    broadcaster: WsBroadcaster,
    jellyfinClient: JellyfinClient,
    configStore: ConfigStore,
    mediaHistory: MediaHistory,
    scanDispatcher: CoroutineDispatcher,
    seedingGuard: SeedingGuard,
    seedingSnapshot: SeedingSnapshot,
    raviloConfigService: RaviloConfigService,
    logoDownloader: LogoDownloader,
    arrRescan: ArrRescanService? = null,
    sonarrEnrich: dev.jellystructure.arr.SonarrEnrichService? = null,
    mediaJobQueue: dev.jellystructure.media.MediaJobQueue,
    imdbClient: dev.jellystructure.imdb.ImdbClient,
    fingerprintService: dev.jellystructure.media.FingerprintService,
    mediaSegmentStore: dev.jellystructure.media.MediaSegmentStore,
    realtimeIngest: dev.jellystructure.media.RealtimeIngestService,
    dirtyItemStore: dev.jellystructure.media.DirtyItemStore,
    // Phase 220 (FR-220-1) — the TV image cache, so a route-triggered pipeline pre-sizes too.
    imageProxyService: dev.jellystructure.tv.RaviloArtworkService? = null,
    // Phase 275 — so *Scan now* / *Run pipeline* run the music steps too.
    musicPipeline: dev.jellystructure.media.MusicPipeline? = null,
    // DEB-1664 (FR-9) — when each feature last ran, so a run started here records it and a Music or Audiobooks interval is measured from it.
    processingRuns: dev.jellystructure.media.ProcessingRuns? = null,
    // DEB-3701 (FR-3) — so an edit that adds a jellystructure tag out of its scope is refused, and the Library can list
    // the items outside a tag's scope (FR-4).
    jsTagStore: dev.jellystructure.media.JsTagStore? = null,
    // DEB-4074 (DEB-4032, FR-3) — re-read after a scan these routes start.
    jellyfinCollections: dev.jellystructure.media.JellyfinCollections? = null,
    // DEB-6462 (FR-3) — told after an age is set or cleared, so every connected device re-pulls Home.
    onAgeRatingChanged: () -> Unit = {},
    // DEB-10842 (studio FR-5.1, FR-14) — the one write every admin artwork change goes through, and what it keeps for *Previous* and *Edit*.
    artworkWrites: ArtworkAdminWrites? = null,
    // DEB-11744 (DEB-11476, FR-6.2) — where the one TitleRefresh these routes run is handed to the processing routes, so Retry on a feature's page runs a part through the same per-title lock.
    titleRefreshOut: kotlin.concurrent.AtomicReference<dev.jellystructure.media.TitleRefresh?>? = null,
) {
    val artworkWriter = artworkWrites ?: ArtworkAdminWrites(store, artwork, jellyfinClient, configStore, null)
    // Phase 175 — shared collaborator bundle for every runPipeline() call these routes make.
    val pipelineDeps = PipelineDeps(
        store = store, scanner = scanner, broadcaster = broadcaster, configStore = configStore,
        jellyfinClient = jellyfinClient, scanDispatcher = scanDispatcher, artworkDownloader = artwork,
        arrRescan = arrRescan, sonarrEnrich = sonarrEnrich, imdbClient = imdbClient,
        mediaSegmentStore = mediaSegmentStore, mediaJobQueue = mediaJobQueue,
        realtimeIngest = realtimeIngest, mediaHistory = mediaHistory, dirtyItemStore = dirtyItemStore,
        artworkPresize = imageProxyService?.let { svc -> { item -> svc.presize(item); Unit } },
        music = musicPipeline,
        processingRuns = processingRuns,
        jellyfinCollections = jellyfinCollections,
    )
    // DEB-2198 (DEB-1664, FR-10) — a title's Refresh ▾ and the per-title buttons that used to carry their own code.
    val titleRefresh = dev.jellystructure.media.TitleRefresh(pipelineDeps)
    titleRefreshOut?.value = titleRefresh
    route("/media") {
        get {
            val kindStr = call.request.queryParameters["kind"]
            val kind = kindStr?.let { runCatching { MediaKind.valueOf(it) }.getOrNull() }
            val filter = call.request.queryParameters["filter"]
            val search = call.request.queryParameters["search"]?.takeIf { it.length >= 2 }
            val sort = call.request.queryParameters["sort"]
            val pageNum = call.request.queryParameters["page"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
            val pageSize = call.request.queryParameters["pageSize"]?.toIntOrNull()
                ?.coerceIn(1, 100) ?: 20
            val studios = call.request.queryParameters["studios"]
                ?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() } ?: emptyList()
            val networks = call.request.queryParameters["networks"]
                ?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() } ?: emptyList()
            val genres = call.request.queryParameters["genres"]
                ?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() } ?: emptyList()
            val audioLangs = call.request.queryParameters["audioLang"]
                ?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() } ?: emptyList()
            val trackTitle = call.request.queryParameters["trackTitle"]?.takeIf { it.isNotBlank() }
            val audioCodec = call.request.queryParameters["audioCodec"]?.takeIf { it.isNotBlank() }
            val untaggedAudio = call.request.queryParameters["untaggedAudio"] == "true"
            val tags = call.request.queryParameters["tags"]
                ?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() } ?: emptyList()
            // R32 hero-item facet: filter by membership in a viewer's hero carousel.
            val heroMode = call.request.queryParameters["heroItem"]?.takeIf { it == "featured" || it == "not_featured" }
            val viewer = call.request.queryParameters["viewer"]?.takeIf { it.isNotBlank() }
            // Phase 140: query= (JSON tree) is the primary carrier; the legacy R74 conditions=/match=
            // pair is still accepted and migrated, for old deep-linked API callers.
            val queryJson = call.request.queryParameters["query"]
            val conditionsJson = call.request.queryParameters["conditions"]
            val match = call.request.queryParameters["match"]?.let { runCatching { MatchMode.valueOf(it) }.getOrNull() } ?: MatchMode.ALL
            val query: ConditionGroup? = when {
                !queryJson.isNullOrBlank() -> runCatching { lenientJson.decodeFromString(ConditionGroup.serializer(), queryJson) }.getOrNull()
                !conditionsJson.isNullOrBlank() -> {
                    val conditions = runCatching { lenientJson.decodeFromString(ListSerializer(Condition.serializer()), conditionsJson) }.getOrElse { emptyList() }
                    if (conditions.isEmpty()) null else migrateFlatQuery(match, conditions)
                }
                else -> null
            }
            val heroIds = if ((heroMode != null || query?.anyCondition { it.facet == "hero_item" } == true) && viewer != null)
                raviloConfigService.getConfig(viewer).heroes.map { it.itemId }.toSet() else emptySet()
            // Phase 98 — tracker filter: "any" = seeded anywhere, else a named tracker from the registry.
            val trackerFilter = call.request.queryParameters["tracker"]?.takeIf { it.isNotBlank() }
            val trackerIds = if (trackerFilter != null) {
                seedingSnapshot.seededItemIds(trackerFilter, store.allItems(), configStore.current)
            } else null
            // DEB-3701 (FR-4): `filter=outside_scope&tags=<tag>` — the items that carry the tag although its scope does not
            // cover their kind. Carried as an id restriction, the way the tracker filter is.
            val outsideScope = filter == "outside_scope"
            val outsideIds = if (outsideScope) tags.flatMap { t ->
                jsTagStore?.get(t)?.let { itemsOutsideScope(store, t, it.scopes) }.orEmpty().map { it.id }
            }.toSet() else null
            val seededIds = if (trackerIds != null && outsideIds != null) trackerIds.intersect(outsideIds) else trackerIds ?: outsideIds
            val result = store.list(kind, if (outsideScope) null else filter, search, sort, pageNum, pageSize, studios, networks, genres, audioLangs, trackTitle, audioCodec, untaggedAudio, tags, heroIds, heroMode, query, seededIds, excludeMissing = viewer != null)
            // Phase 89: strip heavy fields not needed for grid cards (cast/crew/tracks/titlesByLang/episodes)
            // to reduce response size from ~61KB/item mean to ~1KB/item.
            val stripped = result.copy(items = result.items.map { it.copy(
                episodes = emptyList(), cast = emptyList(), crew = emptyList(),
                tracks = emptyList(), titlesByLang = emptyMap(),
            )})
            call.respond(stripped)
        }

        // POST /api/media/batch-count — evaluate N condition stacks in one library scan.
        // Used by RaviloConfig channel count badges: N channels → 1 call instead of N.
        post("/batch-count") {
            // Phase 140 — query (the blocks tree) is the primary carrier; match/conditions (R74) still
            // accepted and migrated per-request, for old callers.
            @Serializable data class BatchCountReq(
                val index: Int,
                val match: String = "ALL",
                val conditions: List<Condition> = emptyList(),
                val query: ConditionGroup? = null,
            )
            @Serializable data class BatchCountRes(val index: Int, val total: Int)
            val requests = call.receive<List<BatchCountReq>>()
            val trees = requests.map { req ->
                req.query ?: migrateFlatQuery(runCatching { MatchMode.valueOf(req.match) }.getOrElse { MatchMode.ALL }, req.conditions)
            }
            val counts = store.countBatch(trees)
            call.respond(requests.mapIndexed { i, req -> BatchCountRes(req.index, counts[i]) })
        }

        get("/meta-facets") {
            @Serializable data class FacetItem(val value: String, val count: Int, val color: String? = null, val label: String? = null)
            @Serializable data class MetaFacetsResponse(
                val studios: List<FacetItem>,
                val networks: List<FacetItem>,
                val genres: List<FacetItem>,
                val tags: List<FacetItem>,
                val ageRatings: List<FacetItem>,
                val castCrew: List<FacetItem> = emptyList(),
                val franchises: List<FacetItem> = emptyList(),
                val metadataLanguages: List<FacetItem> = emptyList(),
                val jellyfinCollections: List<FacetItem> = emptyList(),   // DEB-7144 (FR-5)
                val themes: List<FacetItem> = emptyList(),   // DEB-9688 (FR-4)
            )
            val f = store.metaFacets()
            call.respond(MetaFacetsResponse(
                studios  = f.studios.map  { FacetItem(it.value, it.count) },
                networks = f.networks.map { FacetItem(it.value, it.count) },
                genres   = f.genres.map   { FacetItem(it.value, it.count) },
                tags     = f.tags.map     { FacetItem(it.value, it.count, it.color) },
                ageRatings = f.ageRatings.map { FacetItem(it.value, it.count) },
                castCrew = f.castCrew.map { FacetItem(it.value, it.count, label = it.label) },
                franchises = f.franchises.map { FacetItem(it.value, it.count, label = it.label) },
                metadataLanguages = f.metadataLanguages.map { FacetItem(it.value, it.count) },
                jellyfinCollections = f.jellyfinCollections.map { FacetItem(it.value, it.count, label = it.label) },
                themes = f.themes.map { FacetItem(it.value, it.count) },
            ))
        }

        get("/track-facets") {
            @Serializable data class FacetItem(val value: String, val count: Int)
            @Serializable data class FacetsResponse(
                val audioLanguages: List<FacetItem>,
                val audioCodecs: List<FacetItem>,
                val trackTitles: List<FacetItem>,
                val subtitleLanguages: List<FacetItem> = emptyList(),   // DEB-8861 (FR-4)
            )
            val f = store.trackFacets()
            call.respond(FacetsResponse(
                audioLanguages = f.audioLanguages.map { FacetItem(it.value, it.count) },
                audioCodecs = f.audioCodecs.map { FacetItem(it.value, it.count) },
                trackTitles = f.trackTitles.map { FacetItem(it.value, it.count) },
                subtitleLanguages = f.subtitleLanguages.map { FacetItem(it.value, it.count) },
            ))
        }

        // R127: facet value counts narrowed to a condition set (e.g. a channel's filter) — meta + track in
        // one pass. Used by the Workbench in a channel content-row scope; the global GET facets above stay
        // for the library-wide workbench.
        post("/facets") {
            // Phase 140 — query (the blocks tree) is the primary carrier; match/conditions (R74) still
            // accepted and migrated, for old callers.
            @Serializable data class FacetReq(val match: String = "ALL", val conditions: List<Condition> = emptyList(), val query: ConditionGroup? = null)
            @Serializable data class FItem(val value: String, val count: Int, val color: String? = null, val label: String? = null)
            @Serializable data class NarrowedFacetsResponse(
                val studios: List<FItem>, val networks: List<FItem>, val genres: List<FItem>, val tags: List<FItem>,
                val ageRatings: List<FItem>,
                val audioLanguages: List<FItem>, val audioCodecs: List<FItem>, val trackTitles: List<FItem>,
                val castCrew: List<FItem> = emptyList(),
                val franchises: List<FItem> = emptyList(),
                val metadataLanguages: List<FItem> = emptyList(),
                val jellyfinCollections: List<FItem> = emptyList(),   // DEB-7144 (FR-5)
                val subtitleLanguages: List<FItem> = emptyList(),   // DEB-8861 (FR-4)
                val themes: List<FItem> = emptyList(),   // DEB-9688 (FR-4)
            )
            val req = call.receive<FacetReq>()
            val tree = req.query ?: migrateFlatQuery(runCatching { MatchMode.valueOf(req.match) }.getOrElse { MatchMode.ALL }, req.conditions)
            val (meta, track) = store.facetsNarrowed(tree)
            call.respond(NarrowedFacetsResponse(
                studios  = meta.studios.map  { FItem(it.value, it.count, it.color) },
                networks = meta.networks.map { FItem(it.value, it.count, it.color) },
                genres   = meta.genres.map   { FItem(it.value, it.count, it.color) },
                tags     = meta.tags.map     { FItem(it.value, it.count, it.color) },
                ageRatings = meta.ageRatings.map { FItem(it.value, it.count, it.color) },
                audioLanguages = track.audioLanguages.map { FItem(it.value, it.count) },
                audioCodecs    = track.audioCodecs.map    { FItem(it.value, it.count) },
                trackTitles    = track.trackTitles.map    { FItem(it.value, it.count) },
                castCrew = meta.castCrew.map { FItem(it.value, it.count, label = it.label) },
                franchises = meta.franchises.map { FItem(it.value, it.count, label = it.label) },
                metadataLanguages = meta.metadataLanguages.map { FItem(it.value, it.count) },
                jellyfinCollections = meta.jellyfinCollections.map { FItem(it.value, it.count, label = it.label) },
                subtitleLanguages = track.subtitleLanguages.map { FItem(it.value, it.count) },
                themes = meta.themes.map { FItem(it.value, it.count) },
            ))
        }

        // DEB-9684 (FR-8) — the rows a row split by theme, director or actor would serve, for the row editor's Matches
        // panel: the same SplitRows the feed builds them from, over the same matches GET /api/media lists for `query`.
        // `rowQuery` is the row's own tree, which names a theme split's themes. `floor` is the floor of the pool the row
        // is in; absent = a row outside a pool.
        post("/split-rows") {
            @Serializable data class SplitReq(val split: String, val query: ConditionGroup? = null, val rowQuery: ConditionGroup? = null,
                                              val kind: String? = null, val viewer: String? = null, val floor: Int? = null)
            @Serializable data class SplitRes(val key: String, val name: String, val ids: List<String>, val total: Int)
            val req = call.receive<SplitReq>()
            val kind = req.kind?.let { runCatching { MediaKind.valueOf(it) }.getOrNull() }
            val viewer = req.viewer?.takeIf { it.isNotBlank() }
            val heroIds = if (req.query?.anyCondition { it.facet == "hero_item" } == true && viewer != null)
                raviloConfigService.getConfig(viewer).heroes.map { it.itemId }.toSet() else emptySet()
            val matched = store.list(kind, page = 1, pageSize = Int.MAX_VALUE, heroIds = heroIds, query = req.query, excludeMissing = viewer != null).items
            val themes = dev.jellystructure.shared.tv.RowSplit.themes(req.rowQuery ?: ConditionGroup())
            call.respond(dev.jellystructure.tv.SplitRows.of(req.split, matched, themes, req.floor?.coerceAtLeast(1)).map { g ->
                SplitRes(g.key, g.name, g.items.map { it.jellyfinId ?: it.id }, g.total)
            })
        }

        delete("/all") {
            if (scanTracker.status().running) {
                return@delete call.respond(HttpStatusCode.Conflict, mapOf("error" to "A scan is currently running — stop it before clearing data."))
            }
            store.update(emptyList())
            scanTracker.reset()
            Logger.info("All scanned data cleared by user request", "system")
            call.respond(HttpStatusCode.NoContent)
        }

        ageRatingBulkRoute(store, mediaHistory, configStore, onAgeRatingChanged)  // DEB-6462 (FR-9) — POST /api/media/age-rating-bulk

        route("/{id}") {
            get {
                val id = call.parameters["id"]
                    ?: return@get call.respond(HttpStatusCode.BadRequest)
                val item = store.resolve(id)
                    ?: return@get call.respond(HttpStatusCode.NotFound)
                // DEB-2916 (FR-2): newest_first, newest_first_source · DEB-6462 (FR-6): age_rating
                call.respondJsonElement(withAgeRating(mediaItemWithEpisodeOrder(store, item), item, configStore.current))
            }

            ageRatingItemRoutes(store, mediaHistory, configStore, onAgeRatingChanged)  // DEB-6462 (FR-1, FR-5) — PUT/DELETE /api/media/{id}/age-rating

            episodeOrderRoutes(store, mediaHistory)  // DEB-2916 (FR-2) — PUT /api/media/{id}/episode-order
            seasonNameRoutes(store, mediaHistory)  // DEB-5321 (FR-4) — PUT /api/media/{id}/season-names/{season}

            // DELETE /api/media/{id} — permanently remove an item that's no longer in Jellyfin (the
            // Phase 95 "missing_from_source" triage's "review & remove if intended" action). Refuses
            // (409) if the item is still present in Jellyfin — a deliberate safety valve, not a
            // general-purpose delete route.
            delete {
                val id = call.parameters["id"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                val item = store.resolve(id) ?: return@delete call.respond(HttpStatusCode.NotFound)
                when (store.deleteItem(id)) {
                    true -> {
                        artworkWriter.vault?.purge(item.id)   // DEB-10842 (FR-14.4) — its recipes and history go with the rest of its records
                        Logger.info("Removed '${item.title}' (${item.id}) — no longer in Jellyfin", "system")
                        call.respond(HttpStatusCode.NoContent)
                    }
                    false -> call.respond(HttpStatusCode.Conflict, mapOf("error" to "Still present in Jellyfin — can't remove."))
                    null -> call.respond(HttpStatusCode.NotFound)
                }
            }

            get("/history") {
                val id = call.parameters["id"]
                    ?: return@get call.respond(HttpStatusCode.BadRequest)
                call.respond(mediaHistory.forItem(id))
            }

            // POST /api/media/{id}/history/{entryId}/revert — restore state captured in before_snapshot
            post("/history/{entryId}/revert") {
                val id = call.parameters["id"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                val entryId = call.parameters["entryId"]?.toLongOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest)
                val item = store.resolve(id) ?: return@post call.respond(HttpStatusCode.NotFound)
                val entry = mediaHistory.findById(entryId)
                    ?: return@post call.respond(HttpStatusCode.NotFound)
                if (!entry.revertable || entry.beforeSnapshot.isBlank()) {
                    call.respond(HttpStatusCode.BadRequest, mapOf("error" to "entry not revertable"))
                    return@post
                }
                val json = lenientJson
                val reverted: MediaItem = when (entry.action) {
                    "set_tmdb_id" -> {
                        @Serializable data class TmdbSnap(val tmdbId: Int? = null)
                        val snap = runCatching { json.decodeFromString<TmdbSnap>(entry.beforeSnapshot) }.getOrNull()
                            ?: return@post call.respond(HttpStatusCode.UnprocessableEntity, mapOf("error" to "corrupt snapshot"))
                        item.copy(tmdbId = snap.tmdbId)
                    }
                    "metadata_edit" -> {
                        @Serializable data class MetaSnap(val title: String, val overview: String? = null, val year: Int? = null, val originalTitle: String? = null, val director: String? = null, val studio: String? = null, val network: String? = null, val tags: List<String> = emptyList(), val genres: List<String> = emptyList(), val homeVideo: Boolean = false, val recorded: String? = null, val recordedSource: String? = null)
                        val snap = runCatching { json.decodeFromString<MetaSnap>(entry.beforeSnapshot) }.getOrNull()
                            ?: return@post call.respond(HttpStatusCode.UnprocessableEntity, mapOf("error" to "corrupt snapshot"))
                        item.copy(title = snap.title, overview = snap.overview, year = snap.year, originalTitle = snap.originalTitle, director = snap.director, studio = snap.studio, network = snap.network, tags = snap.tags, genres = snap.genres.ifEmpty { item.genres })
                            .let { if (snap.homeVideo && item.kind == MediaKind.HOME_VIDEO) it.copy(recorded = snap.recorded, recordedSource = snap.recordedSource) else it }   // DEB-11095
                    }
                    // DEB-8901 (FR-4.2): the episode's title and overview back from the snapshot, the episode found by filename.
                    "episode_meta_edit" -> {
                        val snap = runCatching { json.decodeFromString(EpisodeEditSnap.serializer(), entry.beforeSnapshot) }.getOrNull()
                            ?: return@post call.respond(HttpStatusCode.UnprocessableEntity, mapOf("error" to "corrupt snapshot"))
                        if (item.episodes.none { it.filename == snap.filename }) return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "episode not found"))
                        item.copy(episodes = item.episodes.map { if (it.filename == snap.filename) it.copy(title = snap.title, overview = snap.overview) else it })
                    }
                    "language_override" -> {
                        @Serializable data class LangSnap(val language: String? = null)
                        val snap = runCatching { json.decodeFromString<LangSnap>(entry.beforeSnapshot) }.getOrNull()
                            ?: return@post call.respond(HttpStatusCode.UnprocessableEntity, mapOf("error" to "corrupt snapshot"))
                        item.copy(resolvedLanguage = snap.language?.ifBlank { null })
                    }
                    // Phase 184 (FR-184-8) — unlike tmdb_match_clear's revert (which restores a named
                    // field set), this snapshot is the FULL pre-change item, episodes included: a
                    // metadataLanguage change re-pulls title/overview/artwork/genres/cast/… (and, for a
                    // series, every episode's own title/overview/still) through the ordinary rescan
                    // path, so undoing it needs the whole prior state back, not just the field that
                    // triggered it. This is also what "restores all three" (the language, the NFO, the
                    // artwork) means in practice — the snapshot already reflects last write's outcome.
                    "metadata_language_set" -> {
                        runCatching { json.decodeFromString(MediaItem.serializer(), entry.beforeSnapshot) }.getOrNull()
                            ?: return@post call.respond(HttpStatusCode.UnprocessableEntity, mapOf("error" to "corrupt snapshot"))
                    }
                    // Phase 174 (FR-174-5): restore ONLY the fields `clearTmdbMatch` owns, out of a
                    // whole-item snapshot — a wholesale item restore would also resurrect unrelated
                    // fields edited since the clear. The deleted poster/backdrop FILES aren't restored;
                    // posterPath/backdropPath are TMDB file_paths, so the next fetch_artwork
                    // re-downloads them from the paths restored here.
                    "tmdb_match_clear" -> {
                        val snap = runCatching { json.decodeFromString(MediaItem.serializer(), entry.beforeSnapshot) }.getOrNull()
                            ?: return@post call.respond(HttpStatusCode.UnprocessableEntity, mapOf("error" to "corrupt snapshot"))
                        item.copy(
                            tmdbId = snap.tmdbId,
                            posterPath = snap.posterPath,
                            backdropPath = snap.backdropPath,
                            overview = snap.overview,
                            genres = snap.genres,
                            tmdbGenres = snap.tmdbGenres,
                            tmdbGenreIds = snap.tmdbGenreIds,  // Phase 271
                            studio = snap.studio,
                            studioTmdbId = snap.studioTmdbId,
                            studioLogoPath = snap.studioLogoPath,
                            secondaryStudios = snap.secondaryStudios,
                            originalTitle = snap.originalTitle,
                            originalLanguage = snap.originalLanguage,
                            cast = snap.cast,
                            crew = snap.crew,
                            imdbId = snap.imdbId,
                            runtime = snap.runtime,
                            certifications = snap.certifications,
                            trailer = snap.trailer,
                            imdbRating = snap.imdbRating,
                            lockedArtwork = snap.lockedArtwork,
                            tmdbMatchLocked = false,
                        )
                    }
                    else -> return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "unknown action type"))
                }
                // respectTmdbMatchLock = false: reverting a `tmdb_match_clear` is an explicit operator
                // decision to take the match back, so the guard must not re-strip what it just restored.
                // respectMetadataLanguageLock = false: same reasoning for a `metadata_language_set`
                // revert — the guard would otherwise re-force the currently-stored (about-to-be-undone)
                // language straight back over whatever the snapshot restored.
                // respectJsTags = false only for a `metadata_edit` revert (Phase 199, FR-199-3) — that's
                // the one action whose snapshot can restore a tag set with a JS tag removed; every other
                // revert action never touches tags, so the guard staying on there is a no-op, not a risk.
                store.updateOne(
                    reverted,
                    respectTmdbMatchLock = false,
                    respectMetadataLanguageLock = false,
                    respectJsTags = entry.action != "metadata_edit",
                    respectHandEdits = false,   // DEB-8901 (FR-6.2): every revert is an explicit restore
                )
                mediaHistory.record(id, "revert", "reverted entry $entryId (${entry.action})")
                call.respond(reverted)
            }

            route("/nfo") {
                get {
                    val id = call.parameters["id"]
                        ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id)
                        ?: return@get call.respond(HttpStatusCode.NotFound)
                    val raw = NfoWriter.readRaw(item)
                        ?: return@get call.respond(HttpStatusCode.NotFound)
                    call.respondText(raw, ContentType.Text.Xml)
                }

                // GET /api/media/{id}/nfo/files — the tree of NFO files this item could have, each with a
                // server-built read URL. Reuses the loaded item + episode list (one stat per file).
                get("/files") {
                    val id = call.parameters["id"]
                        ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id)
                        ?: return@get call.respond(HttpStatusCode.NotFound)
                    val nodes = if (item.kind == MediaKind.TV_SHOW) {
                        buildList {
                            add(NfoFileNode("tvshow.nfo", "/api/media/$id/nfo", NfoWriter.exists(item), NfoWriter.nfoPath(item)))
                            item.episodes
                                .sortedWith(compareBy({ it.seasonNumber ?: Int.MAX_VALUE }, { it.episodeNumber ?: Int.MAX_VALUE }))
                                .forEach { ep ->
                                    add(NfoFileNode(
                                        label = episodeNfoLabel(ep),
                                        readUrl = "/api/media/$id/episodes/${ep.filename.encodeURLPathPart()}/nfo",
                                        exists = NfoWriter.episodeNfoExists(ep),
                                        path = NfoWriter.episodeNfoPath(ep),
                                        season = ep.seasonNumber,
                                        episode = ep.episodeNumber,
                                    ))
                                }
                        }
                    } else {
                        listOf(NfoFileNode("movie.nfo", "/api/media/$id/nfo", NfoWriter.exists(item), NfoWriter.nfoPath(item)))
                    }
                    call.respond(NfoFileTree(item.kind, nodes))
                }

                post {
                    val id = call.parameters["id"]
                        ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id)
                        ?: return@post call.respond(HttpStatusCode.NotFound)
                    NfoWriter.writeTracked(item, configStore.current.metadata.ageRatingCascade)
                        .onSuccess { result ->
                            mediaHistory.record(id, "nfo_write", result.path)
                            store.updateOne(item.copy(nfoWrittenAt = result.writtenAt, nfoHash = result.hash))
                            // For TV shows, also write episodedetails.nfo for each episode (Phase 76: pass main cast)
                            if (item.kind == MediaKind.TV_SHOW) {
                                var epWritten = 0
                                for ((group, result) in NfoWriter.writeEpisodeNfos(item.episodes, item.cast)) {
                                    result.onSuccess { epWritten += group.size }
                                        .onFailure { Logger.warn("Episode NFO write failed for ${group.first().filename}: ${it.message}") }
                                }
                                if (epWritten > 0) Logger.info("Wrote $epWritten episode NFO(s) for '$id'")
                            }
                            // Phase 153 — plan.md documents this route as "Write NFO … trigger Jellyfin
                            // refresh"; the trigger was missing, so a manual write never actually got
                            // Jellyfin to re-read it until some other action (e.g. Sync) happened to.
                            // Phase 193 (FR-193-1) — the refresh itself was already correct; only the
                            // bookkeeping was missing. A refresh that fires and succeeds must be recorded
                            // exactly like pushToJellyfin already does, or DriftEvaluator's
                            // jfSyncedAt < nfoWrittenAt predicate reports "Jellyfin hasn't re-read it yet"
                            // forever about a refresh that happened seconds earlier on this same request.
                            // DEB-2198 (DEB-1664, FR-10.2) — *Save → disk* writes the files and stops there (its menu has always said "no Jellyfin
                            // refresh"): telling Jellyfin is Metadata & artwork's own step, which runs after the NFO files on its own. Only a caller that
                            // asks (`?refresh=true`) gets the one title refresh; Save → Jellyfin ends in /jellyfin-refresh instead (DEB-5540, FR-2).
                            val cfg = configStore.current
                            if (call.request.queryParameters["refresh"] == "true" && !item.jellyfinId.isNullOrBlank() && cfg.apiKeys.jellyfinUrl.isNotBlank()) {
                                val refreshOk = jellyfinClient.refreshTitle(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, item.jellyfinId, item.kind == MediaKind.TV_SHOW, replaceAll = item.kind != MediaKind.HOME_VIDEO)
                                if (refreshOk) {
                                    store.updateOne((store.get(id) ?: item).copy(jfSyncedAt = nowEpochSec()))
                                } else {
                                    Logger.warn("NFO write: Jellyfin refresh failed for '$id' (jellyfinId=${item.jellyfinId})")
                                    mediaHistory.record(id, "jellyfin_refresh_failed", "triggered by NFO write")
                                }
                            }
                            call.respond(mapOf("path" to result.path))
                        }
                        .onFailure { e ->
                            Logger.error("NFO write failed for $id: ${e.message}")
                            call.respond(HttpStatusCode.InternalServerError, mapOf("error" to (e.message ?: "write failed")))
                        }
                }

                get("/writable") {
                    val id = call.parameters["id"]
                        ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id)
                        ?: return@get call.respond(HttpStatusCode.NotFound)
                    val dir = when (item.kind) {
                        MediaKind.MOVIE, MediaKind.MUSIC_VIDEO, MediaKind.HOME_VIDEO -> item.path.substringBeforeLast('/')
                        MediaKind.TV_SHOW -> item.path
                    }
                    val testFile = "$dir/.jellystructure-write-test.tmp"
                    @Serializable data class WritableResult(val writable: Boolean, val path: String, val error: String? = null)
                    val error = runCatching {
                        // Phase 129 (FR-OPS1 §C) — use{} so a mid-write throw still closes the sink.
                        SystemFileSystem.sink(Path(testFile)).buffered().use { }
                        runCatching { SystemFileSystem.delete(Path(testFile)) }
                        null as String?
                    }.getOrElse { it.message ?: "write failed" }
                    call.respond(WritableResult(writable = error == null, path = dir, error = error))
                }
            }

            route("/artwork") {
                get {
                    val id = call.parameters["id"]
                        ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id)
                        ?: return@get call.respond(HttpStatusCode.NotFound)
                    call.respond(artwork.check(item))
                }

                post {
                    val id = call.parameters["id"]
                        ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id)
                        ?: return@post call.respond(HttpStatusCode.NotFound)
                    val status = artwork.fetch(item)   // R125: fetch() now also downloads missing episode stills
                    // Bug fix: fetch() may just have created episode stills (TMDB or a screengrab fallback —
                    // either is a real, valid still); Episode.hasStill is a persisted snapshot, so it must be
                    // re-stamped + saved now, or triage/Library/Dashboard keep reporting these episodes
                    // "missing" indefinitely (stampHasStill no-ops for movies).
                    store.updateOne(artwork.stampHasStill(item))
                    if (status.posterExists || status.fanartExists) {
                        mediaHistory.record(id, "artwork_fetch", "poster=${status.posterExists} fanart=${status.fanartExists}")
                        val cfg = configStore.current
                        // DEB-5540 (FR-2) — `refresh=false` from Save → Jellyfin; its last step refreshes once.
                        if (call.request.queryParameters["refresh"] != "false" && !item.jellyfinId.isNullOrBlank() && cfg.apiKeys.jellyfinUrl.isNotBlank()) {
                            jellyfinClient.refreshItem(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, item.jellyfinId)
                        }
                    }
                    call.respond(status)
                }

                // POST /api/media/{id}/artwork/upload — upload poster.jpg or fanart.jpg from client
                post("/upload") {
                    val id = call.parameters["id"]
                        ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id)
                        ?: return@post call.respond(HttpStatusCode.NotFound)

                    val multipart = call.receiveMultipart()
                    var type = ""
                    var fileBytes: ByteArray? = null

                    multipart.forEachPart { part ->
                        when (part) {
                            is PartData.FormItem -> if (part.name == "type") type = part.value
                            is PartData.FileItem -> if (part.name == "file") {
                                fileBytes = part.provider().readRemaining().readByteArray()
                            }
                            else -> {}
                        }
                        part.release()
                    }

                    val target = ArtworkTargets.parse(type)?.takeIf { ArtworkTargets.asset(it) != null }
                    if (target == null) {
                        call.respond(HttpStatusCode.BadRequest, mapOf("error" to "type must be poster, backdrop, or clearlogo"))
                        return@post
                    }
                    val bytes = fileBytes
                    if (bytes == null || bytes.isEmpty()) {
                        call.respond(HttpStatusCode.BadRequest, mapOf("error" to "no file data received"))
                        return@post
                    }

                    // DEB-10842 (studio FR-5.1) — the write the studio's save and a restore share: the file, its `.manual` marker, `lockedArtwork`,
                    // the Phase 316 root refusal, what it replaces kept for *Previous*, and the Jellyfin refresh.
                    when (val result = artworkWriter.write(item, target, bytes, label = type)) {
                        is ArtworkWrite.Refused -> call.respond(HttpStatusCode.fromValue(result.status), mapOf("error" to result.message))
                        is ArtworkWrite.Written -> call.respond(artwork.check(result.item))
                    }
                }

                // POST /api/media/{id}/artwork/{asset}/clear — Phase 174 (FR-174-4): remove an on-disk
                // asset entirely (file + its .manual/.src sidecars). No removal path existed before this
                // — reported live: a wrong TMDB match downloaded a backdrop with no way to get rid of it.
                post("/{asset}/clear") {
                    val id = call.parameters["id"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val assetName = call.parameters["asset"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    // Validate like /upload does, rather than letting an unknown name fall through
                    // clearAsset's null assetPath and report success for a no-op.
                    if (!ArtworkAsset.isLockable(assetName)) {
                        call.respond(HttpStatusCode.BadRequest, mapOf("error" to "asset must be poster, backdrop, or clearlogo"))
                        return@post
                    }
                    val item = store.resolve(id) ?: return@post call.respond(HttpStatusCode.NotFound)
                    // DEB-10842 (home-video spec A-2) — a home video's picture is removed only when it carries a `.manual` marker; the old file goes to *Previous*.
                    when (val result = artworkWriter.clear(item, assetName)) {
                        is ArtworkWrite.Refused -> call.respond(HttpStatusCode.fromValue(result.status), mapOf("error" to result.message))
                        is ArtworkWrite.Written -> {
                            mediaHistory.record(id, "artwork_clear", "asset=$assetName${if (result.changed) "" else " (nothing on disk)"}")
                            call.respond(artwork.check(result.item))
                        }
                    }
                }

                // GET /api/media/{id}/artwork/candidates?asset=poster|backdrop|clearlogo
                // — full TMDB candidate list (every language incl. textless) for the gallery.
                get("/candidates") {
                    val id = call.parameters["id"]
                        ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val asset = call.request.queryParameters["asset"] ?: "poster"
                    val item = store.resolve(id)
                        ?: return@get call.respond(HttpStatusCode.NotFound)
                    if (refuseKeptOut(call, item, configStore.current)) return@get   // DEB-9457 (FR-3)
                    val status = artwork.check(item)
                    val onDiskExists = when (asset) {
                        "poster" -> status.posterExists
                        "backdrop" -> status.fanartExists
                        "clearlogo" -> status.logoExists
                        else -> false
                    }
                    val images = item.tmdbId?.let { tid ->
                        val lang = dev.jellystructure.tmdb.imageLanguageFor(item.metadataLanguage, item.resolvedLanguage)
                        if (item.kind == MediaKind.MOVIE) tmdbClient.getMovieImages(tid, lang) else tmdbClient.getTvImages(tid, lang)
                    }
                    val list = when (asset) {
                        "poster" -> images?.posters
                        "backdrop" -> images?.backdrops
                        "clearlogo" -> images?.logos
                        else -> null
                    } ?: emptyList()
                    val onDiskSource = when (asset) {
                        "poster" -> item.posterPath
                        "backdrop" -> item.backdropPath
                        "clearlogo" -> artwork.readAssetSrc(item, "clearlogo")
                        else -> null
                    }
                    // R124: only badge a candidate "ON DISK" when the asset is genuinely on disk — otherwise
                    // a scanned-but-never-downloaded poster shows "ON DISK" while the rail says "missing".
                    call.respond(ArtworkCandidatesResponse(asset, onDiskExists, item.resolvedLanguage, mapCandidates(list, onDiskSource.takeIf { onDiskExists })))
                }

                // POST /api/media/{id}/artwork/candidates/save  { asset, source }
                // — source is a TMDB file_path ("/abc.jpg") or a full http(s) URL.
                post("/candidates/save") {
                    val id = call.parameters["id"]
                        ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id)
                        ?: return@post call.respond(HttpStatusCode.NotFound)
                    val req = call.receive<SaveCandidateRequest>()
                    if (req.source.isBlank() || artwork.assetPath(item, req.asset) == null) {
                        return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid asset or source"))
                    }
                    // DEB-10842 (FR-14.3) — a TMDB candidate or a pasted URL replaces the file too, so the old one goes to *Previous*.
                    val ok = artworkWriter.replacing(item, req.asset) { artwork.saveAsset(item, req.asset, req.source) }
                    if (!ok) return@post call.respond(HttpStatusCode.BadGateway, mapOf("error" to "download failed"))
                    // Persist which TMDB image is now on disk. The gallery marks a candidate "on disk"
                    // by comparing its TMDB file_path against item.posterPath/backdropPath, so without
                    // this the old image stays flagged and the new one can never take over. Only TMDB
                    // paths ("/x.jpg") map to those fields; a custom http(s) URL is written to disk but
                    // isn't a TMDB path, so leave the field untouched (it's rendered via the TMDB CDN).
                    //
                    // Phase 176: this sidecar is also what lets fetch()/isArtworkIncomplete() detect a
                    // poster/backdrop left over from a superseded match — previously only clearlogo wrote
                    // it here, so an explicit poster/backdrop pick had no provenance to compare against
                    // either. A non-TMDB source still gets a sentinel, so a later automatic re-match
                    // doesn't mistake this operator pick's `.src`-less state for "safe to leave alone"
                    // forever — though `saveAsset`'s `.manual` marker (below) already protects the file
                    // itself regardless.
                    artwork.writeAssetSrc(item, req.asset, if (req.source.startsWith("/")) req.source else "upload")
                    var updated = if (req.source.startsWith("/")) when (req.asset) {
                        "poster" -> item.copy(posterPath = req.source)
                        "backdrop" -> item.copy(backdropPath = req.source)
                        else -> item
                    } else item
                    // Phase 133/151: an explicit pick locks the asset so it survives the next TMDB
                    // sync/re-pull — the metadata via lockedArtwork, the file via the `.manual` marker
                    // written by saveAsset above.
                    if (ArtworkAsset.isLockable(req.asset)) {
                        updated = updated.copy(lockedArtwork = (updated.lockedArtwork + req.asset).distinct())
                    }
                    // respectArtworkLock = false — see the upload route: an explicit re-pick must win.
                    if (updated !== item) store.updateOne(updated, respectArtworkLock = false)
                    mediaHistory.record(id, "artwork_save", "asset=${req.asset}")
                    val cfg = configStore.current
                    if (!updated.jellyfinId.isNullOrBlank() && cfg.apiKeys.jellyfinUrl.isNotBlank()) {
                        jellyfinClient.refreshItem(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, updated.jellyfinId)
                    }
                    call.respond(artwork.check(updated))
                }
            }
        }

        // Season-poster sub-routes (Phase 47) — series only
        route("/{id}/seasons") {
            // GET /api/media/{id}/seasons — distinct seasons + poster-on-disk status
            get {
                val id = call.parameters["id"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                val item = store.resolve(id) ?: return@get call.respond(HttpStatusCode.NotFound)
                val seasons = item.episodes.mapNotNull { it.seasonNumber }.distinct().sorted()
                call.respond(seasons.map { SeasonStatusDto(it, artwork.checkSeasonPoster(item, it), artwork.isSeasonPosterManual(item, it)) })
            }

            // GET /api/media/{id}/seasons/{season}/poster/candidates
            get("/{season}/poster/candidates") {
                val id = call.parameters["id"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                val season = call.parameters["season"]?.toIntOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest)
                val item = store.resolve(id) ?: return@get call.respond(HttpStatusCode.NotFound)
                if (refuseKeptOut(call, item, configStore.current)) return@get   // DEB-9457 (FR-3)
                val images = item.tmdbId?.let { tmdbClient.getSeasonImages(it, season) }
                call.respond(ArtworkCandidatesResponse("poster", artwork.checkSeasonPoster(item, season), item.resolvedLanguage, mapCandidates(images?.posters ?: emptyList(), null)))
            }

            // POST /api/media/{id}/seasons/{season}/poster/save  { source }
            post("/{season}/poster/save") {
                val id = call.parameters["id"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                val season = call.parameters["season"]?.toIntOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest)
                val item = store.resolve(id) ?: return@post call.respond(HttpStatusCode.NotFound)
                val req = call.receive<SaveCandidateRequest>()
                if (req.source.isBlank()) return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "source required"))
                val ok = artworkWriter.replacing(item, "season:$season") { artwork.saveSeasonPoster(item, season, req.source) }
                if (!ok) return@post call.respond(HttpStatusCode.BadGateway, mapOf("error" to "download failed"))
                mediaHistory.record(id, "season_poster_save", "season=$season")
                val cfg = configStore.current
                if (!item.jellyfinId.isNullOrBlank() && cfg.apiKeys.jellyfinUrl.isNotBlank()) {
                    jellyfinClient.refreshItem(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, item.jellyfinId)
                }
                call.respond(mapOf("ok" to true))
            }
        }

        // Episode sub-routes — all scoped under /media/{id}/episodes
        route("/{id}/episodes") {
            // GET /api/media/{id}/episodes/stills — check still status for all episodes
            get("/stills") {
                val id = call.parameters["id"]
                    ?: return@get call.respond(HttpStatusCode.BadRequest)
                val item = store.resolve(id)
                    ?: return@get call.respond(HttpStatusCode.NotFound)
                val statuses = item.episodes.map { ep ->
                    val status = artwork.checkEpisodeStill(ep)
                    EpisodeStillStatusDto(ep.filename, status.stillExists, status.stillPath, status.source, ep.episodeNumber, status.manual)
                }
                call.respond(statuses)
            }

            // POST /api/media/{id}/episodes/stills — fetch all missing episode stills from TMDB
            post("/stills") {
                val id = call.parameters["id"]
                    ?: return@post call.respond(HttpStatusCode.BadRequest)
                val item = store.resolve(id)
                    ?: return@post call.respond(HttpStatusCode.NotFound)
                var fetched = 0
                for (ep in item.episodes) {
                    if (ep.stillPath != null) {
                        val result = artwork.fetchEpisodeStill(ep)
                        if (result.stillExists) fetched++
                    }
                }
                // Bug fix: fetchEpisodeStill() may just have created stills on disk (TMDB or a screengrab
                // fallback — either is a real, valid still); Episode.hasStill is a persisted snapshot, so
                // it must be re-stamped + saved now, or triage/Library/Dashboard keep reporting these
                // episodes "missing" indefinitely.
                if (fetched > 0) store.updateOne(artwork.stampHasStill(store.get(id) ?: item))
                mediaHistory.record(id, "episode_stills_fetch", "fetched=$fetched")
                call.respond(mapOf("fetched" to fetched))
            }

            // POST /api/media/{id}/episodes/nfo — write episodedetails.nfo for all episodes
            post("/nfo") {
                val id = call.parameters["id"]
                    ?: return@post call.respond(HttpStatusCode.BadRequest)
                val item = store.resolve(id)
                    ?: return@post call.respond(HttpStatusCode.NotFound)
                var written = 0
                var failed = 0
                for ((group, result) in NfoWriter.writeEpisodeNfos(item.episodes, item.cast)) {
                    result.onSuccess { written += group.size }
                        .onFailure { failed += group.size }
                }
                mediaHistory.record(id, "episode_nfo_write", "written=$written failed=$failed")
                call.respond(mapOf("written" to written, "failed" to failed))
            }

            // POST /api/media/{id}/episodes/{epFilename}/still/upload — upload episode still
            post("/{epFilename}/still/upload") {
                val id = call.parameters["id"]
                    ?: return@post call.respond(HttpStatusCode.BadRequest)
                val epFilename = call.parameters["epFilename"]
                    ?: return@post call.respond(HttpStatusCode.BadRequest)
                val item = store.resolve(id)
                    ?: return@post call.respond(HttpStatusCode.NotFound)
                val epNum = call.request.queryParameters["ep"]?.toIntOrNull()
                val ep = resolveStillEpisode(item, epFilename, epNum)
                    ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "episode not found"))

                val multipart = call.receiveMultipart()
                var fileBytes: ByteArray? = null
                multipart.forEachPart { part ->
                    if (part is PartData.FileItem && part.name == "file") {
                        fileBytes = part.provider().readRemaining().readByteArray()
                    }
                    part.release()
                }
                val bytes = fileBytes
                if (bytes == null || bytes.isEmpty()) {
                    call.respond(HttpStatusCode.BadRequest, mapOf("error" to "no file data received"))
                    return@post
                }

                val stillStatus = artwork.checkEpisodeStill(ep)
                val destPath = stillStatus.stillPath
                val tmpPath = "$destPath.tmp"
                // Phase 129 (FR-OPS1 §C) — use{} so a mid-write throw still closes the sink.
                SystemFileSystem.sink(Path(tmpPath)).buffered().use { sink ->
                    sink.write(bytes, 0, bytes.size)
                    sink.flush()
                }
                @OptIn(ExperimentalForeignApi::class)
                platform.posix.rename(tmpPath, destPath)
                Logger.info("Episode still uploaded: $destPath (${bytes.size} bytes)")

                val cfg = configStore.current
                if (!item.jellyfinId.isNullOrBlank() && cfg.apiKeys.jellyfinUrl.isNotBlank()) {
                    jellyfinClient.refreshItem(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, item.jellyfinId)
                }
                call.respond(mapOf("path" to destPath))
            }

            // Episode track routes — {epFilename} identifies the episode by filename
            route("/{epFilename}") {
                // GET /api/media/{id}/episodes/{epFilename}/nfo — exact on-disk episodedetails.nfo bytes.
                // The episode is server-resolved by filename; an unknown/`..` name matches none ⇒ 404.
                get("/nfo") {
                    val id = call.parameters["id"]
                        ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val epFilename = call.parameters["epFilename"]
                        ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id)
                        ?: return@get call.respond(HttpStatusCode.NotFound)
                    val ep = item.episodes.firstOrNull { it.filename == epFilename }
                        ?: return@get call.respond(HttpStatusCode.NotFound)
                    val raw = NfoWriter.readRawEpisode(ep)
                        ?: return@get call.respond(HttpStatusCode.NotFound)
                    call.respondText(raw, ContentType.Text.Xml)
                }

                // GET /api/media/{id}/episodes/{epFilename}/still/candidates — TMDB still
                // candidates for one episode (Phase 47). Episodes resolve their own language.
                get("/still/candidates") {
                    val id = call.parameters["id"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val epFilename = call.parameters["epFilename"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id) ?: return@get call.respond(HttpStatusCode.NotFound)
                    if (refuseKeptOut(call, item, configStore.current)) return@get   // DEB-9457 (FR-3)
                    val epNum = call.request.queryParameters["ep"]?.toIntOrNull()
                    val ep = resolveStillEpisode(item, epFilename, epNum)
                        ?: return@get call.respond(HttpStatusCode.NotFound)
                    val tid = item.tmdbId
                    val s = ep.seasonNumber
                    val e = ep.episodeNumber
                    val images = if (tid != null && s != null && e != null)
                        tmdbClient.getEpisodeImages(tid, s, e) else null
                    val onDisk = artwork.checkEpisodeStill(ep).stillExists
                    // R124: only badge a still candidate "ON DISK" when the still is genuinely on disk —
                    // matching ep.stillPath (TMDB metadata) alone falsely badged never-downloaded stills.
                    call.respond(ArtworkCandidatesResponse("still", onDisk, ep.resolvedLanguage, mapCandidates(images?.stills ?: emptyList(), ep.stillPath.takeIf { onDisk })))
                }

                // R131: serve the current on-disk still (the screen-grab / TMDB still) for the picker preview.
                get("/still/file") {
                    val id = call.parameters["id"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val epFilename = call.parameters["epFilename"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id) ?: return@get call.respond(HttpStatusCode.NotFound)
                    val epNum = call.request.queryParameters["ep"]?.toIntOrNull()
                    val ep = resolveStillEpisode(item, epFilename, epNum) ?: return@get call.respond(HttpStatusCode.NotFound)
                    val st = artwork.checkEpisodeStill(ep)
                    if (!st.stillExists) return@get call.respond(HttpStatusCode.NotFound)
                    val bytes = runCatching { FileIo.readBytes(Path(st.stillPath)) }.getOrNull()
                        ?: return@get call.respond(HttpStatusCode.NotFound)
                    // Short max-age (not the usual 86400s) — this preview can be regenerated in place by
                    // the admin; the content-hash ETag alone already busts a stale cache correctly, but a
                    // short max-age also avoids a picker showing a *just*-regenerated still as "same" for
                    // a full day on a client that skips revalidation.
                    call.respondCachedBytes(bytes, ContentType.Image.JPEG, maxAgeSeconds = 60)
                }

                // R131: generate / regenerate a screen-grab still from the episode's video frame (lowest priority).
                post("/still/screengrab") {
                    val id = call.parameters["id"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val epFilename = call.parameters["epFilename"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id) ?: return@post call.respond(HttpStatusCode.NotFound)
                    val epNum = call.request.queryParameters["ep"]?.toIntOrNull()
                    val ep = resolveStillEpisode(item, epFilename, epNum) ?: return@post call.respond(HttpStatusCode.NotFound)
                    val st = artwork.screengrabEpisodeStill(ep)
                    if (!st.stillExists) return@post call.respond(HttpStatusCode.BadGateway, mapOf("error" to "frame extraction failed"))
                    // Bug fix: a screengrab is a real, valid still — Episode.hasStill is a persisted
                    // snapshot, so it must be re-stamped + saved now, or triage/Library/Dashboard keep
                    // reporting this episode "missing" indefinitely.
                    store.updateOne(artwork.stampHasStill(item))
                    mediaHistory.record(id, "still_screengrab", "ep=$epFilename")
                    val cfg = configStore.current
                    if (!item.jellyfinId.isNullOrBlank() && cfg.apiKeys.jellyfinUrl.isNotBlank()) {
                        jellyfinClient.refreshItem(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, item.jellyfinId)
                    }
                    call.respond(EpisodeStillStatusDto(ep.filename, st.stillExists, st.stillPath, st.source, ep.episodeNumber, st.manual))
                }

                // POST /api/media/{id}/episodes/{epFilename}/still/save  { source }
                post("/still/save") {
                    val id = call.parameters["id"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val epFilename = call.parameters["epFilename"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id) ?: return@post call.respond(HttpStatusCode.NotFound)
                    val epNum = call.request.queryParameters["ep"]?.toIntOrNull()
                    val ep = resolveStillEpisode(item, epFilename, epNum)
                        ?: return@post call.respond(HttpStatusCode.NotFound)
                    val req = call.receive<SaveCandidateRequest>()
                    if (req.source.isBlank()) return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "source required"))
                    val ok = artwork.saveEpisodeStill(ep, req.source)
                    if (!ok) return@post call.respond(HttpStatusCode.BadGateway, mapOf("error" to "download failed"))
                    // Bug fix: Episode.hasStill is a persisted snapshot, so it must be re-stamped + saved
                    // now, or triage/Library/Dashboard keep reporting this episode "missing" indefinitely.
                    store.updateOne(artwork.stampHasStill(item))
                    mediaHistory.record(id, "episode_still_save", "ep=$epFilename")
                    val cfg = configStore.current
                    if (!item.jellyfinId.isNullOrBlank() && cfg.apiKeys.jellyfinUrl.isNotBlank()) {
                        jellyfinClient.refreshItem(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, item.jellyfinId)
                    }
                    call.respond(mapOf("ok" to true))
                }

                // GET /api/media/{id}/episodes/{epFilename}/tracks/plan?specifier=...
                get("/tracks/plan") {
                    val id = call.parameters["id"]
                        ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val epFilename = call.parameters["epFilename"]
                        ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id)
                        ?: return@get call.respond(HttpStatusCode.NotFound)
                    val ep = item.episodes.firstOrNull { it.filename == epFilename }
                        ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "episode not found"))

                    val specifier = call.request.queryParameters["specifier"]
                        ?: return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "specifier required"))
                    val targetTrack = ep.tracks.firstOrNull { it.specifier == specifier }
                        ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "track not found"))

                    val ext = ep.path.substringAfterLast('.').lowercase()
                    val sameType = ep.tracks.filter { it.kind == targetTrack.kind }
                    val kindStr = targetTrack.kind.name.lowercase()
                    val beforeSnaps = sameType.map { t -> TrackSnap(t.specifier, t.language, t.codec, t.title, t.default, kindStr) }
                    val afterSnaps = sameType.map { t -> TrackSnap(t.specifier, t.language, t.codec, t.title, t.streamIndex == targetTrack.streamIndex, kindStr) }

                    if (ext == "mkv") {
                        val escaped = ep.path.replace("'", "'\\''")
                        val parts = sameType.joinToString(" \\\n  ") { t ->
                            val flag = if (t.streamIndex == targetTrack.streamIndex) 1 else 0
                            "--edit track:@${t.streamIndex + 1} --set flag-default=$flag"
                        }
                        call.respond(TrackPlan("mkvpropedit '$escaped' \\\n  $parts", "mkvpropedit", 40, specifier, beforeSnaps, afterSnaps))
                    } else {
                        call.respond(TrackPlan(FfmpegRunner.planSetDefault(ep.path, targetTrack.streamIndex, sameType.map { it.streamIndex }, targetTrack.kind), "ffmpeg", 5000, specifier, beforeSnaps, afterSnaps))
                    }
                }

                // Phase 128 — GET .../episodes/{epFilename}/tracks/diagnose: see TrackRoutes.kt's movie
                // twin for the full rationale (corrupt/unreadable/no-audio classification + *arr-managed).
                get("/tracks/diagnose") {
                    val id = call.parameters["id"]
                        ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val epFilename = call.parameters["epFilename"]
                        ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id)
                        ?: return@get call.respond(HttpStatusCode.NotFound)
                    val ep = item.episodes.firstOrNull { it.filename == epFilename }
                        ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "episode not found"))
                    val diagnosis = FfprobeRunner.diagnose(ep.path).copy(managed = arrRescan?.isManaged(item) ?: false)
                    call.respond(diagnosis)
                }

                // Phase 128 — POST .../episodes/{epFilename}/tracks/reprobe: see TrackRoutes.kt's movie
                // twin. Episode-level resolvedLanguage is honest (null) when the fresh probe still shows
                // no audio, independent of the series' own resolved language.
                post("/tracks/reprobe") {
                    val id = call.parameters["id"]
                        ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val epFilename = call.parameters["epFilename"]
                        ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id)
                        ?: return@post call.respond(HttpStatusCode.NotFound)
                    val ep = item.episodes.firstOrNull { it.filename == epFilename }
                        ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "episode not found"))
                    // DEB-8897 (FR-7) — the pass's function, as the film's route: no `resolvedLanguage` written from the first audio track.
                    val reread = mediaJobQueue.trackReprobe?.reprobeOne(ep.path)
                        ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "file not found"))
                    if (!reread.recorded) mediaHistory.record(id, "tracks_reprobe", "ep=${ep.filename} streams=${reread.tracks.size} hasAudio=${reread.tracks.any { it.kind == TrackKind.AUDIO }}")
                    call.respond(reread.tracks)
                }

                // DEB-8897 (FR-6) — GET .../episodes/{epFilename}/tracks/probe: the film's line, for this episode's file.
                get("/tracks/probe") {
                    val id = call.parameters["id"]
                        ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val epFilename = call.parameters["epFilename"]
                        ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id)
                        ?: return@get call.respond(HttpStatusCode.NotFound)
                    val ep = item.episodes.firstOrNull { it.filename == epFilename }
                        ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "episode not found"))
                    call.respond(dev.jellystructure.media.ProbeLine.of(ep.probeStamp, dev.jellystructure.media.FileIntegrityService.stampOf(ep.path)))
                }

                // Phase 128 — POST .../episodes/{epFilename}/reacquire: see TrackRoutes.kt's movie twin.
                // *arr manages at the SERIES level, so this nudges the whole series' Sonarr entry.
                post("/reacquire") {
                    val id = call.parameters["id"]
                        ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id)
                        ?: return@post call.respond(HttpStatusCode.NotFound)
                    val (managed, ok, detail) = arrRescan?.reacquire(item) ?: Triple(false, false, "No *arr configured")
                    call.respond(ReacquireResponse(managed, ok, detail))
                }

                // POST /api/media/{id}/episodes/{epFilename}/tracks/default
                post("/tracks/default") {
                    val id = call.parameters["id"]
                        ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val epFilename = call.parameters["epFilename"]
                        ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id)
                        ?: return@post call.respond(HttpStatusCode.NotFound)
                    val epIdx = item.episodes.indexOfFirst { it.filename == epFilename }
                    if (epIdx < 0) return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "episode not found"))
                    val ep = item.episodes[epIdx]

                    @Serializable data class Req(val specifier: String)
                    val req = call.receive<Req>()
                    val targetTrack = ep.tracks.firstOrNull { it.specifier == req.specifier }
                        ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "track not found"))
                    val ext = ep.path.substringAfterLast('.').lowercase()
                    val sameType = ep.tracks.filter { it.kind == targetTrack.kind }

                    when (val guard = seedingGuard.check(ep.path, configStore.current)) {
                        is SeedingCheckResult.Blocked -> { call.respond(HttpStatusCode.Conflict, mapOf("error" to guard.message)); return@post }
                        is SeedingCheckResult.Unreachable -> { call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "qBittorrent unreachable: ${guard.reason}")); return@post }
                        else -> Unit
                    }

                    val ok = if (ext == "mkv") MkvpropeditRunner.setDefault(ep.path, targetTrack.streamIndex, sameType.map { it.streamIndex })
                             else FfmpegRunner.setDefault(ep.path, targetTrack.streamIndex, sameType.map { it.streamIndex }, targetTrack.kind)

                    if (!ok) { call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "tool failed")); return@post }

                    val probeStamp = FileProbe.stampBefore(ep.path)   // DEB-8897 (FR-1)
                    val newTracks = FfprobeRunner.probe(ep.path)
                    val newIssue = newTracks.count { (it.kind == TrackKind.AUDIO || it.kind == TrackKind.SUBTITLE) && it.language == null }
                    val updatedEpisodes = item.episodes.toMutableList()
                    updatedEpisodes[epIdx] = ep.copy(tracks = newTracks, issueCount = newIssue, probeStamp = probeStamp)
                    store.updateOne(item.copy(episodes = updatedEpisodes))
                    mediaHistory.record(id, "set_default", "ep=${ep.filename} specifier=${req.specifier}")
                    arrRescan?.nudge(item)  // Phase 54 — refresh Sonarr MediaInfo after an episode track edit
                    call.respond(mapOf("ok" to true))
                }

                // POST /api/media/{id}/episodes/{epFilename}/tracks/language
                post("/tracks/language") {
                    val id = call.parameters["id"]
                        ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val epFilename = call.parameters["epFilename"]
                        ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id)
                        ?: return@post call.respond(HttpStatusCode.NotFound)
                    val epIdx = item.episodes.indexOfFirst { it.filename == epFilename }
                    if (epIdx < 0) return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "episode not found"))
                    val ep = item.episodes[epIdx]

                    @Serializable data class LangReq(val specifier: String, val language: String)
                    val req = call.receive<LangReq>()
                    if (!req.language.matches(Regex("[a-zA-Z]{2,8}(-[a-zA-Z0-9]{2,8})*"))) {
                        call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid language code"))
                        return@post
                    }
                    if (LanguageResolver.toIso6392(req.language) == null) {
                        call.respond(HttpStatusCode.BadRequest, mapOf("error" to "no ISO-639-2 mapping for '${req.language}'"))
                        return@post
                    }
                    val targetTrack = ep.tracks.firstOrNull { it.specifier == req.specifier }
                        ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "track not found"))
                    val ext = ep.path.substringAfterLast('.').lowercase()

                    // FR-1 (DEB-2051) — an AVI cannot keep the tag: refuse before any remux or work file.
                    if (call.refuseLanguageEditIfContainerCannot(ep.path, mediaHistory, id, "ep=${ep.filename} specifier=${req.specifier} language=${req.language}")) return@post

                    when (val guard = seedingGuard.check(ep.path, configStore.current)) {
                        is SeedingCheckResult.Blocked -> { call.respond(HttpStatusCode.Conflict, mapOf("error" to guard.message)); return@post }
                        is SeedingCheckResult.Unreachable -> { call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "qBittorrent unreachable: ${guard.reason}")); return@post }
                        else -> Unit
                    }

                    var failureDetail: String? = null
                    val ok = if (ext == "mkv") MkvpropeditRunner.setLanguage(ep.path, targetTrack.streamIndex, req.language)
                             else FfmpegRunner.setLanguage(ep.path, targetTrack.specifier, req.language).also { failureDetail = it.detail }.ok

                    if (!ok) { call.respondToolFailed(if (ext == "mkv") "mkvpropedit" else "ffmpeg", failureDetail); return@post }

                    val probeStamp = FileProbe.stampBefore(ep.path)   // DEB-8897 (FR-1)
                    val newTracks = FfprobeRunner.probe(ep.path)
                    val newIssue = newTracks.count { (it.kind == TrackKind.AUDIO || it.kind == TrackKind.SUBTITLE) && it.language == null }
                    val updatedEpisodes = item.episodes.toMutableList()
                    // Re-derive episode resolvedLanguage if the changed track is audio (same as reorder path).
                    val epResolved = if (targetTrack.kind == TrackKind.AUDIO)
                        primaryAudioLanguage(configStore.current, ep.path, newTracks)
                    else ep.resolvedLanguage
                    updatedEpisodes[epIdx] = ep.copy(tracks = newTracks, issueCount = newIssue, resolvedLanguage = epResolved, probeStamp = probeStamp)
                    // Re-derive series-level resolvedLanguage from episodes' majority primary audio language.
                    val seriesResolved = if (targetTrack.kind == TrackKind.AUDIO) {
                        val votes = mutableMapOf<String, Int>()
                        for (e in updatedEpisodes) {
                            e.tracks.firstOrNull { it.kind == TrackKind.AUDIO }?.language
                                ?.let { LanguageResolver.normalize(it) }
                                ?.let { votes[it] = (votes[it] ?: 0) + 1 }
                        }
                        votes.maxByOrNull { it.value }?.key ?: item.resolvedLanguage
                    } else item.resolvedLanguage
                    // Keep item.tracks in sync with the first episode's tracks so repull language resolution is correct
                    val updatedItemTracks = if (epIdx == 0) newTracks else item.tracks
                    store.updateOne(item.copy(episodes = updatedEpisodes, tracks = updatedItemTracks, resolvedLanguage = seriesResolved))
                    mediaJobQueue.audioEditions?.languageChanged(id, ep.filename, ep.tracks, newTracks, targetTrack.streamIndex)   // DEB-10765 (FR-3)

                    // Verify the tag actually persisted (B/T-agnostic); report disk truth, not the request.
                    val probed = newTracks.firstOrNull { it.specifier == req.specifier }?.language
                    val persisted = probed != null && LanguageResolver.normalize(probed) == LanguageResolver.normalize(req.language)
                    if (!persisted) {
                        mediaHistory.record(id, "set_language", "ep=${ep.filename} specifier=${req.specifier} FAILED to persist (on disk: ${probed ?: "none"})")
                        call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "the language tag did not persist (file shows '${probed ?: "none"}') — the container may not support per-stream language"))
                        return@post
                    }
                    mediaHistory.record(id, "set_language", "ep=${ep.filename} specifier=${req.specifier} language=$probed")
                    arrRescan?.nudge(item)  // Phase 54 — refresh Sonarr MediaInfo after an episode track edit
                    call.respond(LangWriteResponse(ok = true, language = probed))
                }

                // POST /api/media/{id}/episodes/{epFilename}/tracks/forced — forced flag (MKV only)
                post("/tracks/forced") {
                    val id = call.parameters["id"]
                        ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val epFilename = call.parameters["epFilename"]
                        ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id)
                        ?: return@post call.respond(HttpStatusCode.NotFound)
                    val epIdx = item.episodes.indexOfFirst { it.filename == epFilename }
                    if (epIdx < 0) return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "episode not found"))
                    val ep = item.episodes[epIdx]

                    @Serializable data class ForcedReq(val specifier: String, val forced: Boolean)
                    val req = call.receive<ForcedReq>()
                    val targetTrack = ep.tracks.firstOrNull { it.specifier == req.specifier }
                        ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "track not found"))
                    if (targetTrack.kind != TrackKind.SUBTITLE)
                        return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "forced flag only applies to subtitle tracks"))
                    val ext = ep.path.substringAfterLast('.').lowercase()
                    if (ext != "mkv")
                        return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "forced flag editing requires MKV container"))

                    when (val guard = seedingGuard.check(ep.path, configStore.current)) {
                        is SeedingCheckResult.Blocked -> { call.respond(HttpStatusCode.Conflict, mapOf("error" to guard.message)); return@post }
                        is SeedingCheckResult.Unreachable -> { call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "qBittorrent unreachable: ${guard.reason}")); return@post }
                        else -> Unit
                    }

                    val sameType = ep.tracks.filter { it.kind == TrackKind.SUBTITLE }
                    val forcedIdx = if (req.forced) targetTrack.streamIndex else -1
                    val ok = MkvpropeditRunner.setForced(ep.path, forcedIdx, sameType.map { it.streamIndex })
                    if (!ok) { call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "mkvpropedit failed")); return@post }

                    val probeStamp = FileProbe.stampBefore(ep.path)   // DEB-8897 (FR-1)
                    val newTracks = FfprobeRunner.probe(ep.path)
                    val newIssue = newTracks.count { (it.kind == TrackKind.AUDIO || it.kind == TrackKind.SUBTITLE) && it.language == null }
                    val updatedEpisodes = item.episodes.toMutableList()
                    updatedEpisodes[epIdx] = ep.copy(tracks = newTracks, issueCount = newIssue, probeStamp = probeStamp)
                    store.updateOne(item.copy(episodes = updatedEpisodes))
                    mediaHistory.record(id, "set_forced", "ep=${ep.filename} specifier=${req.specifier} forced=${req.forced}")
                    arrRescan?.nudge(item)  // Phase 54 — refresh Sonarr MediaInfo after an episode track edit
                    call.respond(mapOf("ok" to true))
                }

                // POST /api/media/{id}/episodes/{epFilename}/tracks/reorder — Phase 109: enqueues an
                // ffmpeg remux job and returns immediately (202 + job id) instead of blocking the request
                // for the whole remux — see MediaJobQueue.
                post("/tracks/reorder") {
                    val id = call.parameters["id"]
                        ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val epFilename = call.parameters["epFilename"]
                        ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id)
                        ?: return@post call.respond(HttpStatusCode.NotFound)
                    val ep = item.episodes.firstOrNull { it.filename == epFilename }
                        ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "episode not found"))

                    @Serializable data class ReorderReq(val kind: String, val order: List<String>)
                    val req = call.receive<ReorderReq>()
                    when (req.kind.lowercase()) {
                        "audio" -> TrackKind.AUDIO
                        "subtitle" -> TrackKind.SUBTITLE
                        else -> return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "kind must be audio or subtitle"))
                    }
                    val orderedTracks = req.order.mapNotNull { spec -> ep.tracks.firstOrNull { it.specifier == spec } }
                    if (orderedTracks.size != req.order.size)
                        return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "one or more specifiers not found"))

                    // Fail-fast guard at enqueue time (Phase 109 FR A.3) — the job re-checks at start too,
                    // since the seeding state can change while it waits in the queue.
                    if (call.refuseRemuxIfSeeded(seedingGuard, ep.path, configStore.current)) return@post  // 315 FR-315-6

                    val epCode = if (ep.seasonNumber != null && ep.episodeNumber != null)
                        "S${ep.seasonNumber.toString().padStart(2, '0')}E${ep.episodeNumber.toString().padStart(2, '0')}"
                    else ep.filename
                    val job = mediaJobQueue.enqueue(
                        "reorder", id, "${item.title} — $epCode",
                        dev.jellystructure.jobs.MediaJobParams(kind = req.kind.lowercase(), order = req.order, episodeFilename = epFilename),
                    )
                    call.respond(HttpStatusCode.Accepted, mapOf("jobId" to job.id))
                }

                // DELETE /api/media/{id}/episodes/{epFilename}/tracks/{specifier} — Phase 144: drop one
                // track from an episode file via the ffmpeg remux "remove" job (the movie twin lives in
                // TrackRoutes.kt). Used by "Fix cover track" to drop a cover-image-muxed-as-video stream.
                delete("/tracks/{specifier}") {
                    val id = call.parameters["id"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                    val epFilename = call.parameters["epFilename"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                    val specifier = call.parameters["specifier"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id) ?: return@delete call.respond(HttpStatusCode.NotFound)
                    val ep = item.episodes.firstOrNull { it.filename == epFilename }
                        ?: return@delete call.respond(HttpStatusCode.NotFound, mapOf("error" to "episode not found"))
                    ep.tracks.firstOrNull { it.specifier == specifier }
                        ?: return@delete call.respond(HttpStatusCode.NotFound, mapOf("error" to "track not found"))

                    if (call.refuseRemuxIfSeeded(seedingGuard, ep.path, configStore.current)) return@delete  // 315 FR-315-6

                    val epCode = if (ep.seasonNumber != null && ep.episodeNumber != null)
                        "S${ep.seasonNumber.toString().padStart(2, '0')}E${ep.episodeNumber.toString().padStart(2, '0')}"
                    else ep.filename
                    val job = mediaJobQueue.enqueue(
                        "remove", id, "${item.title} — $epCode",
                        dev.jellystructure.jobs.MediaJobParams(specifier = specifier, episodeFilename = epFilename),
                    )
                    call.respond(HttpStatusCode.Accepted, mapOf("jobId" to job.id))
                }

                // PATCH /api/media/{id}/episodes/{epFilename}/metadata — edit episode title/overview
                patch("/metadata") {
                    val id = call.parameters["id"]
                        ?: return@patch call.respond(HttpStatusCode.BadRequest)
                    val epFilename = call.parameters["epFilename"]
                        ?: return@patch call.respond(HttpStatusCode.BadRequest)
                    val item = store.resolve(id)
                        ?: return@patch call.respond(HttpStatusCode.NotFound)
                    val epIdx = item.episodes.indexOfFirst { it.filename == epFilename }
                    if (epIdx < 0) return@patch call.respond(HttpStatusCode.NotFound, mapOf("error" to "episode not found"))
                    val ep = item.episodes[epIdx]

                    @Serializable data class EpMetaReq(val title: String? = null, val overview: String? = null)
                    val req = call.receive<EpMetaReq>()
                    val updatedEp = ep.copy(
                        title = if (req.title != null) req.title.ifBlank { null } else ep.title,
                        overview = if (req.overview != null) req.overview.ifBlank { null } else ep.overview,
                    )
                    val updatedEpisodes = item.episodes.toMutableList()
                    updatedEpisodes[epIdx] = updatedEp
                    val updatedItem = item.copy(episodes = updatedEpisodes)
                    store.updateOne(updatedItem, respectHandEdits = false)   // DEB-8901 (FR-6.2)
                    // DEB-8901 (FR-4.1): the row keeps the episode as it was and names what changed, so History can revert it.
                    val epSnap = EpisodeEditSnap(ep.filename, ep.title, ep.overview, HandEdits.changedKeys(ep, updatedEp))
                    mediaHistory.record(id, "episode_meta_edit", "ep=${ep.filename}", revertable = true, beforeSnapshot = Json.encodeToString(epSnap))
                    store.noteHandEdit(id)
                    appScope.launch { pushToJellyfin(updatedItem, artwork, configStore, jellyfinClient, appScope, store, arrRescan) }
                    call.respond(updatedEp)
                }
            }
        }

        // PATCH /api/media/{id}/language — override the resolved language for a series
        patch("/{id}/language") {
            val id = call.parameters["id"]
                ?: return@patch call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id)
                ?: return@patch call.respond(HttpStatusCode.NotFound)

            @Serializable data class LangOverrideReq(val language: String)
            val req = call.receive<LangOverrideReq>()
            val lang = req.language.trim()
            if (lang.isBlank() || !lang.matches(Regex("[a-zA-Z]{2,8}(-[a-zA-Z0-9]{2,8})*"))) {
                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid language code"))
                return@patch
            }
            val snapshot = """{"language":"${item.resolvedLanguage?.replace("\"", "\\\"") ?: ""}"}"""
            val updated = item.copy(resolvedLanguage = lang)
            store.updateOne(updated)
            mediaHistory.record(id, "language_override", lang, revertable = true, beforeSnapshot = snapshot)
            call.respond(updated)
        }

        // PATCH /api/media/{id}/metadata — edit title, overview, year, tags, director, studio, network
        patch("/{id}/metadata") {
            val id = call.parameters["id"]
                ?: return@patch call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id)
                ?: return@patch call.respond(HttpStatusCode.NotFound)

            @Serializable data class MetadataEditReq(
                val title: String? = null,
                val overview: String? = null,
                val year: Int? = null,
                val originalTitle: String? = null,
                val tags: List<String>? = null,
                val genres: List<String>? = null,
                val director: String? = null,
                val studio: String? = null,
                val network: String? = null,
                /** DEB-11095 (DEB-11072 FR-2) — a home video's recorded date, `YYYY`, `YYYY-MM` or `YYYY-MM-DD`. Absent leaves it; blank clears the owner's value. */
                val recorded: String? = null,
            )
            val req = call.receive<MetadataEditReq>()
            val homeVideo = item.kind == MediaKind.HOME_VIDEO
            if (req.recorded != null && !homeVideo) {
                return@patch call.respond(HttpStatusCode.BadRequest, mapOf("error" to "recorded is for a home video only"))
            }
            // A home video's year is its recorded year, so the route never takes `year` for one: Recorded sets both, in the one edit. Saving a
            // value is the owner's; clearing removes the owner's value only, and the next scan resolves the date again (FR-1).
            var recorded = item.recorded
            var recordedSource = item.recordedSource
            var newYear = if (homeVideo) item.year else req.year
            if (homeVideo && req.recorded != null) {
                if (req.recorded.isBlank()) {
                    if (item.recordedSource == RecordedSource.OWNER.key) { recorded = null; recordedSource = null; newYear = null }
                } else {
                    val value = RecordedDate.parse(req.recorded)
                        ?: return@patch call.respond(HttpStatusCode.BadRequest, mapOf("error" to "recorded must be YYYY, YYYY-MM or YYYY-MM-DD"))
                    recorded = value; recordedSource = RecordedSource.OWNER.key; newYear = value.take(4).toInt()
                }
            }
            // DEB-3701 FR-3: the whole tag list arrives, so only a jellystructure tag that is NEW in it is checked against
            // its scope. A tag the item already had, or a removal, is never refused.
            if (req.tags != null && jsTagStore != null) {
                TagScope.firstRefusal(item.tags, req.tags, TagScope.groupOf(item.kind)) { jsTagStore.get(it)?.scopes }
                    ?.let { return@patch call.respond(HttpStatusCode.Conflict, mapOf("error" to it)) }
            }
            val newTitle = req.title?.takeIf { it.isNotBlank() } ?: item.title
            // If the user changed the title, record it in titlesByLang under the resolved language
            // so the manual title remains searchable. Never remove other languages' entries.
            val updatedTitlesByLang = if (!req.title.isNullOrBlank() && item.resolvedLanguage != null) {
                item.titlesByLang + mapOf(item.resolvedLanguage to newTitle)
            } else item.titlesByLang
            val updated = item.copy(
                title = newTitle,
                overview = req.overview ?: item.overview,
                // Bug fix: this is the ONE caller of this route (MediaDetail.kt's `saveMetaNow`), and it
                // always sends the form's actual current year — including an explicit `null` when the
                // operator clears the Year field. `req.year ?: item.year` could never distinguish
                // "cleared on purpose" from "not sent", so the field could never be cleared at all.
                // `year` (unlike `director`/`studio`/`network`) has no kind-conditional "not applicable"
                // case that needs the old preserve-if-null behavior.
                year = newYear,
                recorded = recorded,
                recordedSource = recordedSource,
                originalTitle = if (req.originalTitle != null) req.originalTitle.ifBlank { null } else item.originalTitle,
                tags = req.tags ?: item.tags,
                genres = req.genres ?: item.genres,
                director = if (req.director != null) req.director.ifBlank { null } else item.director,
                studio = if (req.studio != null) req.studio.ifBlank { null } else item.studio,
                network = if (req.network != null) req.network.ifBlank { null } else item.network,
                titlesByLang = updatedTitlesByLang,
            )
            // DEB-8901 (FR-2.1): `changed` has no default so it is always written, an empty list included — a row without the key is an old row.
            @Serializable data class MetaSnap(val title: String, val overview: String?, val year: Int?, val originalTitle: String?, val director: String?, val studio: String?, val network: String?, val tags: List<String>, val genres: List<String> = emptyList(), val changed: List<String>, val homeVideo: Boolean = false, val recorded: String? = null, val recordedSource: String? = null)
            val snap = MetaSnap(item.title, item.overview, item.year, item.originalTitle, item.director, item.studio, item.network, item.tags, item.genres, HandEdits.changedKeys(item, updated), homeVideo, item.recorded, item.recordedSource)
            // Phase 199 (FR-199-3): this is the one route that can deliberately REMOVE a JS tag — the
            // guard would otherwise re-add it right back on the same write.
            // DEB-8901 (FR-6.2): the edit writes its own values, so the hand-edit guard stands down for it.
            store.updateOne(updated, respectJsTags = false, respectHandEdits = false)
            mediaHistory.record(id, "metadata_edit", "title=${updated.title}", revertable = true, beforeSnapshot = Json.encodeToString(snap))
            store.noteHandEdit(id)
            // Phase 74: write-through persists to the DB ONLY. The NFO write + Jellyfin refresh happen
            // on the explicit "Save → NFO" / "Save & sync to Jellyfin" action, not on every field edit.
            call.respond(updated)
        }

        // PATCH /api/media/{id}/tmdb-id — set or clear the TMDB id; does not trigger a resync
        patch("/{id}/tmdb-id") {
            val id = call.parameters["id"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id) ?: return@patch call.respond(HttpStatusCode.NotFound)
            @Serializable data class TmdbIdReq(val tmdbId: Int? = null)
            val req = call.receive<TmdbIdReq>()
            if (req.tmdbId != null && refuseKeptOut(call, item, configStore.current)) return@patch   // DEB-9433 (FR-3): Find / fix match on a library kept out of matching
            val tmdbSnap = """{"tmdbId":${item.tmdbId ?: "null"}}"""
            // Phase 174 (FR-174-3): setting a real id IS the explicit re-match that lifts a cleared
            // match's lock — and the guard has to stand down for this one write, or it would strip the
            // id straight back out. Setting the id to null is NOT an unlock: clearing an id says
            // nothing about whether a correct match exists.
            val updated = item.copy(tmdbId = req.tmdbId, tmdbMatchLocked = item.tmdbMatchLocked && req.tmdbId == null)
            store.updateOne(updated, respectTmdbMatchLock = req.tmdbId == null, respectHandEdits = false)   // DEB-8901 (FR-5): a new match starts over
            mediaHistory.record(id, "set_tmdb_id", "tmdbId=${req.tmdbId}", revertable = true, beforeSnapshot = tmdbSnap)
            call.respond(updated)
        }

        // POST /api/media/{id}/tmdb-match/clear — Phase 174 (FR-174-1): fully undo a TMDB match (wrong
        // or simply unwanted). PATCH /tmdb-id above only ever touches the id itself — every OTHER field
        // a match populated (posterPath/backdropPath and the downloaded files themselves, overview,
        // genres, cast/crew, studio, originalTitle/originalLanguage, imdbId, runtime, certifications,
        // trailer, imdbRating) had no removal path at all, so clearing just the id left a wrong match's
        // residue permanently stuck with nothing on screen to fix it. Reported live: a music video
        // ("Tina Varde - Lowtide") got matched to an unrelated 1923 film of the same one-word title,
        // with no way to fully undo it and no way to stop `pull_tmdb` from re-attempting (and
        // re-producing) the same wrong match on the next scheduled scan.
        //
        // The field set lives in `clearTmdbMatch` (TmdbMatchLock.kt), not here, so this route and the
        // store-write guard that keeps a full scan from re-applying the match can't drift apart. Fields
        // it deliberately leaves alone — `title`, `year`, `tags`, `titlesByLang` — are documented there.
        post("/{id}/tmdb-match/clear") {
            val id = call.parameters["id"] ?: return@post call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id) ?: return@post call.respond(HttpStatusCode.NotFound)
            artwork.clearAsset(item, ArtworkAsset.POSTER)
            artwork.clearAsset(item, ArtworkAsset.BACKDROP)
            // Snapshot minus `episodes` — they're the bulk of a series' JSON and hold no TMDB-owned
            // item field, and the revert below restores named fields only, never the whole item.
            val snap = Json.encodeToString(MediaItem.serializer(), item.copy(episodes = emptyList()))
            // Release the poster/backdrop locks along with the files (see the artwork clear route's
            // comment — a lock on a deleted image pins its path null forever).
            val updated = clearTmdbMatch(item).copy(
                lockedArtwork = item.lockedArtwork.filterNot { it == ArtworkAsset.POSTER || it == ArtworkAsset.BACKDROP },
            )
            store.updateOne(updated, respectArtworkLock = false, respectHandEdits = false)   // DEB-8901 (FR-5)
            mediaHistory.record(id, "tmdb_match_clear", "cleared TMDB match (was tmdbId=${item.tmdbId ?: "none"})", revertable = true, beforeSnapshot = snap)
            val cfg = configStore.current
            if (!item.jellyfinId.isNullOrBlank() && cfg.apiKeys.jellyfinUrl.isNotBlank()) {
                jellyfinClient.refreshItem(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, item.jellyfinId)
            }
            call.respond(updated)
        }

        // GET /api/media/{id}/jellyfin-locks — live lock/field status from Jellyfin
        get("/{id}/jellyfin-locks") {
            val id = call.parameters["id"] ?: return@get call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id) ?: return@get call.respond(HttpStatusCode.NotFound)
            val jid = item.jellyfinId
            if (jid.isNullOrBlank()) {
                call.respond(JellyfinLocksResponse(lockData = false, lockedFields = emptyList()))
                return@get
            }
            val cfg = configStore.current
            if (cfg.apiKeys.jellyfinUrl.isBlank() || cfg.apiKeys.jellyfinToken.isBlank()) {
                call.respond(JellyfinLocksResponse(lockData = false, lockedFields = emptyList()))
                return@get
            }
            // Phase 251 (FR-251-1) — the DETAIL shape, not the list shape. 12.1 does not send
            // LockData/LockedFields on `/Items?Ids=…&Fields=…` at all, so this route used to answer
            // "nothing is locked" for every title on the server — and then write that over the truth.
            val session = runCatching { call.attributes[SessionKey] }.getOrNull()
            val jItem = session?.jellyfinUserId?.takeIf { it.isNotBlank() }?.let { uid ->
                jellyfinClient.getItemLocks(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, jid, uid)
            }
            if (jItem?.lockData == null && jItem?.lockedFields == null) {
                // FR-251-2 — unknown is not false. Report what is stored rather than inventing a
                // negative answer and persisting it, which is precisely the bug this phase fixes.
                call.respond(JellyfinLocksResponse(lockData = item.jellyfinLockData, lockedFields = item.jellyfinLockedFields))
                return@get
            }
            val lockData = jItem.lockData ?: false
            val lockedFields = jItem.lockedFields ?: emptyList()
            val updated = item.copy(jellyfinLockData = lockData, jellyfinLockedFields = lockedFields)
            // The one caller allowed to overwrite stored lock state: it has just read the shape that
            // carries it.
            store.updateOne(updated, respectJellyfinLocks = false)
            call.respond(JellyfinLocksResponse(lockData = lockData, lockedFields = lockedFields))
        }

        // GET /api/media/{id}/tmdb-search?q=&year= — search TMDB for alternative matches
        get("/{id}/tmdb-search") {
            val id = call.parameters["id"]
                ?: return@get call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id)
                ?: return@get call.respond(HttpStatusCode.NotFound)
            if (refuseKeptOut(call, item, configStore.current)) return@get   // DEB-9433 (FR-3)
            val q = call.request.queryParameters["q"]?.takeIf { it.isNotBlank() }
                ?: item.title
            val year = call.request.queryParameters["year"]?.toIntOrNull()
            @Serializable data class TmdbMatch(val id: Int, val title: String, val year: String, val posterPath: String? = null, val overview: String = "")
            if (item.kind == MediaKind.MOVIE) {
                val results = scanner.searchMovieTmdb(q, year).map { r ->
                    TmdbMatch(r.id, r.title, r.releaseDate.take(4), r.posterPath, r.overview)
                }
                call.respond(results)
            } else {
                val results = scanner.searchTvTmdb(q, year).map { r ->
                    TmdbMatch(r.id, r.name, r.firstAirDate.take(4))
                }
                call.respond(results)
            }
        }

        // GET /api/media/{id}/tmdb-languages — every language TMDB holds something for this title,
        // each with enough to judge it (title? overview? how many posters?) — Phase 184's picker
        // (FR-184-4) reads this directly; the resolver-trace visualization (buildResolverTrace) reads
        // just the codes off it, same as before this phase enriched the response.
        get("/{id}/tmdb-languages") {
            val id = call.parameters["id"]
                ?: return@get call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id)
                ?: return@get call.respond(HttpStatusCode.NotFound)
            val tmdbId = item.tmdbId
            // DEB-9457 (FR-3): the page calls this on every open, so a row waiting for its scan answers like a title with no TMDB id, not 409.
            if (tmdbId == null || dev.jellystructure.media.LibraryMatching.awaitsReplacement(item, configStore.current)) {
                call.respond(emptyList<dev.jellystructure.tmdb.TmdbLanguageCoverage>())
                return@get
            }
            val coverage = scanner.translationCoverage(tmdbId, item.kind == MediaKind.MOVIE, dev.jellystructure.tmdb.imageLanguageFor(item.metadataLanguage, item.resolvedLanguage))
            call.respond(coverage)
        }

        // PATCH /api/media/{id}/metadata-language — Phase 184: an operator's manual choice of which
        // language to fetch TMDB metadata in. `language: null` means "Back to automatic" — the same
        // route handles both directions, matching PATCH /{id}/tmdb-id's null-clears convention.
        //
        // FR-184-2: no new fetch/fallback logic — this is the ORDINARY rescanMetadata path, with
        // metadataLanguage set first so Scanner's own overrideLang logic picks it up. FR-184-6: for a
        // series this naturally re-pulls every episode too, since rescanMetadata's TV_SHOW branch
        // already does that for any language change.
        patch("/{id}/metadata-language") {
            val id = call.parameters["id"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id) ?: return@patch call.respond(HttpStatusCode.NotFound)
            @Serializable data class MetaLangReq(val language: String? = null)
            val req = runCatching { call.receive<MetaLangReq>() }.getOrElse {
                return@patch call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid request"))
            }
            if (refuseKeptOut(call, item, configStore.current)) return@patch   // DEB-9433 (FR-3)
            val chosen = req.language?.trim()?.lowercase()?.ifBlank { null }
            if (item.tmdbId == null) {
                return@patch call.respond(HttpStatusCode.BadRequest, mapOf("error" to "item has no TMDB match"))
            }

            // FR-184-8 — the full pre-change item (episodes included), so the revert below can restore
            // everything the rescan is about to touch, not just this one field. See the revert handler's
            // own comment for why a named-field restore (tmdb_match_clear's shape) isn't enough here.
            val snap = Json.encodeToString(MediaItem.serializer(), item)
            val now = dev.jellystructure.nowEpochSec()
            val withChoice = item.copy(
                metadataLanguage = chosen,
                metadataLanguageSetAt = if (chosen != null) now else null,
            )
            store.updateOne(withChoice, respectMetadataLanguageLock = false)
            mediaHistory.record(
                id, "metadata_language_set",
                if (chosen != null) "language=$chosen (was ${item.metadataLanguage ?: "automatic"})"
                else "back to automatic (was ${item.metadataLanguage})",
                revertable = true, beforeSnapshot = snap,
            )

            val rescanned = scanner.rescanMetadata(withChoice)
            if (rescanned == null) {
                Logger.warn("metadata-language: re-pull failed for $id (no TMDB match or API error)", "scan")
                call.respond(withChoice)
                return@patch
            }
            val fetched = sonarrEnrich?.enrichOne(rescanned) ?: rescanned
            store.updateOne(fetched, respectMetadataLanguageLock = false)
            // DEB-8901 (FR-1.3): what follows reads the title as stored, with the operator's hand-edited fields kept.
            val enriched = store.get(id) ?: fetched

            NfoWriter.writeTracked(enriched, configStore.current.metadata.ageRatingCascade)
                .onSuccess { result ->
                    mediaHistory.record(id, "nfo_write", result.path)
                    store.updateOne(enriched.copy(nfoWrittenAt = result.writtenAt, nfoHash = result.hash), respectMetadataLanguageLock = false)
                }
                .onFailure { Logger.warn("metadata-language: NFO write failed for $id: ${it.message}", "scan") }

            val artStatus = artwork.fetch(enriched)
            store.updateOne(artwork.stampHasStill(enriched), respectMetadataLanguageLock = false)
            if (artStatus.posterExists || artStatus.fanartExists) {
                mediaHistory.record(id, "artwork_fetch", "poster=${artStatus.posterExists} fanart=${artStatus.fanartExists}")
            }

            val cfg = configStore.current
            if (!enriched.jellyfinId.isNullOrBlank() && cfg.apiKeys.jellyfinUrl.isNotBlank()) {
                // Phase 193 (FR-193-1) — same bookkeeping gap as the plain NFO-write route.
                val refreshOk = jellyfinClient.refreshTitle(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, enriched.jellyfinId, enriched.kind == MediaKind.TV_SHOW, replaceAll = enriched.kind != MediaKind.HOME_VIDEO)
                if (refreshOk) {
                    store.updateOne((store.get(id) ?: enriched).copy(jfSyncedAt = nowEpochSec()), respectMetadataLanguageLock = false)
                } else {
                    Logger.warn("metadata-language: Jellyfin refresh failed for $id (jellyfinId=${enriched.jellyfinId})", "scan")
                    mediaHistory.record(id, "jellyfin_refresh_failed", "triggered by metadata-language change")
                }
            }
            call.respond(enriched)
        }

        // GET /api/media/{id}/seeding — full SeedingReport for the seeding surface (Phase 97)
        get("/{id}/seeding") {
            val id = call.parameters["id"] ?: return@get call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id) ?: return@get call.respond(HttpStatusCode.NotFound)
            val report = seedingSnapshot.reportForItem(item, configStore.current)
            call.respond(report)
        }

        // POST /api/media/{id}/seeding/refresh — force-refresh the shared snapshot
        post("/{id}/seeding/refresh") {
            call.parameters["id"] ?: return@post call.respond(HttpStatusCode.BadRequest)
            seedingSnapshot.get(forceRefresh = true)
            call.respond(mapOf("ok" to true))
        }


        // GET /api/media/{id}/drift — Phase 115: three-state sync evaluation (NFO stale / Jellyfin
        // behind / external drift), replacing the old blunt DB-vs-Jellyfin field compare.
        get("/{id}/drift") {
            val id = call.parameters["id"] ?: return@get call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id) ?: return@get call.respond(HttpStatusCode.NotFound)
            val result = dev.jellystructure.nfo.DriftEvaluator.evaluate(item, jellyfinClient, configStore.current, scanRunning = scanTracker.running)
            call.respond(result)
            if (result.state == dev.jellystructure.nfo.DriftState.EXTERNAL_DRIFT.name.lowercase()) {
                val cfg = configStore.current
                if (cfg.behavior.notifyOnDrift)
                    fireWebhook(cfg, """{"event":"drift_detected","mediaId":"$id","fields":${result.fields.size}}""")
            }
        }

        // POST /api/media/{id}/repull-jellyfin — re-fetch item from Jellyfin + full rescan
        post("/{id}/repull-jellyfin") {
            val id = call.parameters["id"] ?: return@post call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id) ?: return@post call.respond(HttpStatusCode.NotFound)
            if (item.jellyfinId.isNullOrBlank()) {
                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "item has no Jellyfin ID"))
                return@post
            }
            if (scanTracker.running) {
                call.respond(HttpStatusCode.Conflict, mapOf("error" to "scan already running"))
                return@post
            }
            val updated = scanner.rescanFromJellyfin(item)?.let { artwork.stampHasStill(it) }
            if (updated == null) {
                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "re-pull failed — item not found in Jellyfin or config missing"))
                return@post
            }
            val fetched = sonarrEnrich?.enrichOne(updated) ?: updated
            store.updateOne(fetched)
            val enriched = store.get(id) ?: fetched   // DEB-8901 (FR-1.3): the title as stored, hand-edited fields kept
            broadcaster.broadcast(JobEvent.ItemScanned("repull-jellyfin-$id", enriched))
            mediaHistory.record(id, "repull_jellyfin", "jellyfinId=${item.jellyfinId}")
            pushToJellyfin(enriched, artwork, configStore, jellyfinClient, appScope, store, arrRescan)
            call.respond(enriched)
        }

        // POST /api/media/{id}/sync — Find new & changed for this one title (DEB-2198, FR-10.2): its files re-read, nothing written to the NFO and
        // nothing told to Jellyfin (those are Metadata & artwork's parts). `scope:"series"` is the metadata alone — the TMDB part's step function.
        post("/{id}/sync") {
            val id = call.parameters["id"] ?: return@post call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id) ?: return@post call.respond(HttpStatusCode.NotFound)
            if (refuseKeptOut(call, item, configStore.current)) return@post   // DEB-9433 (FR-3)
            if (scanTracker.running) {
                call.respond(HttpStatusCode.Conflict, mapOf("error" to "scan already running"))
                return@post
            }
            @Serializable data class SyncReq(val scope: String = "episodes")
            val req = runCatching { call.receive<SyncReq>() }.getOrDefault(SyncReq())
            // A series' "series" scope and every music video re-fetch TMDB without reading a file: that is the TMDB part, not discovery.
            val metadataOnly = item.kind == MediaKind.MUSIC_VIDEO || (item.kind == MediaKind.TV_SHOW && req.scope == "series")
            if (metadataOnly) {
                val part = titleRefresh.runPart(item, "pull_tmdb", configStore.current)
                if (part == null || store.get(id)?.tmdbId == null) return@post call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "sync failed — file not found or no TMDB match"))
            } else when (val r = titleRefresh.run(item, dev.jellystructure.config.ProcessingFeatures.FIND, null, configStore.current)) {
                is dev.jellystructure.media.TitleRefresh.Outcome.Done -> {}
                is dev.jellystructure.media.TitleRefresh.Outcome.Failed -> return@post call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "sync failed — file not found or no TMDB match"))
                is dev.jellystructure.media.TitleRefresh.Outcome.Refused -> return@post call.respond(HttpStatusCode.Conflict, mapOf("error" to r.reason))
            }
            call.respond(store.get(id) ?: item)
        }

        // GET /api/media/{id}/refresh — DEB-2198 (FR-10.1): the title's Refresh ▾ menu, every reason built here. `?season=n` asks it for one season of a series.
        get("/{id}/refresh") {
            val id = call.parameters["id"] ?: return@get call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id) ?: return@get call.respond(HttpStatusCode.NotFound)
            call.respond(titleRefresh.menu(item, call.request.queryParameters["season"]?.toIntOrNull(), configStore.current))
        }

        // POST /api/media/{id}/refresh/{feature} — DEB-2198 (FR-10.1–3): that feature's parts for this one title, through the engine's step functions.
        // A feature that cannot run for the title answers 409 with the sentence the disabled menu item shows (FR-11).
        post("/{id}/refresh/{feature}") {
            val id = call.parameters["id"] ?: return@post call.respond(HttpStatusCode.BadRequest)
            val feature = call.parameters["feature"] ?: return@post call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id) ?: return@post call.respond(HttpStatusCode.NotFound)
            val req = runCatching { call.receive<dev.jellystructure.media.RefreshRequest>() }.getOrDefault(dev.jellystructure.media.RefreshRequest())
            if ((feature == dev.jellystructure.config.ProcessingFeatures.FIND || feature == dev.jellystructure.config.ProcessingFeatures.METADATA) && refuseKeptOut(call, item, configStore.current)) return@post   // DEB-9433 (FR-3)
            if (feature == dev.jellystructure.config.ProcessingFeatures.FIND && scanTracker.running) {
                return@post call.respond(HttpStatusCode.Conflict, mapOf("error" to "A scan is running. Wait for it, or cancel it on Now."))
            }
            when (val r = titleRefresh.run(item, feature, req.season, configStore.current)) {
                is dev.jellystructure.media.TitleRefresh.Outcome.Done -> call.respond(if (r.result.queued) HttpStatusCode.Accepted else HttpStatusCode.OK, r.result)
                is dev.jellystructure.media.TitleRefresh.Outcome.Refused -> call.respond(HttpStatusCode.Conflict, mapOf("error" to r.reason))
                is dev.jellystructure.media.TitleRefresh.Outcome.Failed -> call.respond(HttpStatusCode.InternalServerError, mapOf("error" to r.reason))
            }
        }

        // POST /api/media/{id}/trailer/refetch — Phase 130, DEB-2198 (FR-10.2): the TMDB part's own step function (its metadata pull re-selects the
        // trailer; no usable video ⇒ the trailer becomes null), so what the automatic run does for a title is what this button does.
        post("/{id}/trailer/refetch") {
            val id = call.parameters["id"] ?: return@post call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id) ?: return@post call.respond(HttpStatusCode.NotFound)
            if (refuseKeptOut(call, item, configStore.current)) return@post   // DEB-9433 (FR-3)
            if (item.tmdbId == null) {
                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "item has no TMDB id"))
                return@post
            }
            titleRefresh.runPart(item, "pull_tmdb", configStore.current)
            mediaHistory.record(id, "trailer_refetch", (store.get(id)?.trailer)?.let { "site=${it.site} key=${it.key}" } ?: "no usable video")
            call.respond(store.get(id) ?: item)
        }

        // DELETE /api/media/{id}/trailer — Phase 130: Clear — an explicit operator action, not
        // preserved/reintroduced by the next automatic sync (which would just refetch and overwrite it).
        delete("/{id}/trailer") {
            val id = call.parameters["id"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id) ?: return@delete call.respond(HttpStatusCode.NotFound)
            val updated = item.copy(trailer = null)
            store.updateOne(updated)
            mediaHistory.record(id, "trailer_clear", "")
            call.respond(updated)
        }

        // POST /api/media/{id}/imdb-rating/sync — Phase 131, DEB-2198 (FR-10.2): the IMDb part's step function. A failed/absent lookup leaves the previous
        // stored rating intact, and the run is recorded for the Checks card like the automatic run's.
        post("/{id}/imdb-rating/sync") {
            val id = call.parameters["id"] ?: return@post call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id) ?: return@post call.respond(HttpStatusCode.NotFound)
            if (item.imdbId.isNullOrBlank()) {
                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "item has no IMDb id"))
                return@post
            }
            val part = titleRefresh.runPart(item, "sync_imdb_ratings", configStore.current)
            val updated = store.get(id) ?: item
            mediaHistory.record(id, "imdb_rating_sync", updated.imdbRating?.takeIf { part?.outcome == dev.jellystructure.media.StepRunStore.CHANGED }?.let { "rating=${it.aggregateRating} votes=${it.voteCount}" } ?: "no rating returned")
            call.respond(updated)
        }

        // POST /api/media/{id}/seasons/{seasonNumber}/sync — per-season resync
        post("/{id}/seasons/{seasonNumber}/sync") {
            val id = call.parameters["id"] ?: return@post call.respond(HttpStatusCode.BadRequest)
            val seasonNumber = call.parameters["seasonNumber"]?.toIntOrNull()
                ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid season number"))
            val item = store.resolve(id) ?: return@post call.respond(HttpStatusCode.NotFound)
            if (item.kind != MediaKind.TV_SHOW) {
                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "only available for TV shows"))
                return@post
            }
            if (refuseKeptOut(call, item, configStore.current)) return@post   // DEB-9433 (FR-3)
            if (scanTracker.running) {
                call.respond(HttpStatusCode.Conflict, mapOf("error" to "scan already running"))
                return@post
            }
            @Serializable data class SeasonSyncReq(val scope: String = "episodes")
            val req = runCatching { call.receive<SeasonSyncReq>() }.getOrDefault(SeasonSyncReq())
            // DEB-2198 (FR-10.2) — Find new & changed for one season (its files), or that season's metadata alone; nothing written to the NFO or told to Jellyfin.
            // DEB-6347 — the metadata alone is Metadata & artwork's TMDB part for the season, so its Checks row moves.
            val synced = if (req.scope == "season") titleRefresh.seasonMetadata(item, seasonNumber, configStore.current)
            else titleRefresh.findSeason(item, seasonNumber)
            call.respond(mapOf("synced" to synced))
        }

        // POST /api/media/{id}/repull — re-fetch TMDB metadata without re-probing the file. DEB-2198 (FR-10.2): Metadata & artwork for this title
        // (its TMDB, artwork and NFO parts, then telling Jellyfin if the NFO changed); with those switched off, the TMDB part alone, as it always was.
        route("/{id}/repull") {
            post {
                val id = call.parameters["id"]
                    ?: return@post call.respond(HttpStatusCode.BadRequest)
                val item = store.resolve(id)
                    ?: return@post call.respond(HttpStatusCode.NotFound)
                if (refuseKeptOut(call, item, configStore.current)) return@post   // DEB-9433 (FR-3): Pull from TMDB
                if (!titleRefresh.repull(item, configStore.current)) {
                    Logger.warn("Re-pull TMDB failed for $id (no TMDB match or API error)")
                    call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "TMDB fetch failed — no match found"))
                    return@post
                }
                val enriched = store.get(id) ?: item
                Logger.info("Re-pulled TMDB for '$id': title='${enriched.title}' tmdbId=${enriched.tmdbId} episodes=${enriched.episodes.size}")
                call.respond(enriched)
            }
        }

        // Phase 75 — Cast & crew endpoints

        // PATCH /api/media/{id}/cast — replace the cast list (write-through)
        patch("/{id}/cast") {
            val id = call.parameters["id"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id) ?: return@patch call.respond(HttpStatusCode.NotFound)
            val cast = runCatching { call.receive<List<Person>>() }.getOrElse {
                return@patch call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid cast payload"))
            }
            // DEB-11111 (DEB-11072 FR-10) — an own person (a negative id) is credited on a home video only, and only one the store knows.
            val checked = when (val r = store.ownPeople.checkCredits(item, cast)) {
                is OwnCredits.Refused -> return@patch call.respond(HttpStatusCode.BadRequest, mapOf("error" to r.reason))
                is OwnCredits.Ok -> r.credits
            }
            val updated = item.copy(cast = checked)
            store.updateOne(updated)
            broadcaster.broadcast(JobEvent.ItemScanned("cast-edit-$id", updated))
            call.respond(updated)
        }

        // PATCH /api/media/{id}/crew — replace the crew list (write-through)
        patch("/{id}/crew") {
            val id = call.parameters["id"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id) ?: return@patch call.respond(HttpStatusCode.NotFound)
            val crew = runCatching { call.receive<List<Person>>() }.getOrElse {
                return@patch call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid crew payload"))
            }
            if (crew.any { isOwnPersonId(it.tmdbId) }) return@patch call.respond(HttpStatusCode.BadRequest, mapOf("error" to "own people are credited as cast, not crew"))   // DEB-11111 (FR-10)
            val updated = item.copy(crew = crew)
            store.updateOne(updated)
            broadcaster.broadcast(JobEvent.ItemScanned("crew-edit-$id", updated))
            call.respond(updated)
        }

        // POST /api/media/{id}/cast/fetch — re-fetch cast+crew from TMDB, store, return updated item
        post("/{id}/cast/fetch") {
            val id = call.parameters["id"] ?: return@post call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id) ?: return@post call.respond(HttpStatusCode.NotFound)
            if (refuseKeptOut(call, item, configStore.current)) return@post   // DEB-9433 (FR-3)
            val tmdbId = item.tmdbId
            if (tmdbId == null) {
                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "item has no TMDB id"))
                return@post
            }
            val (cast, crew) = scanner.fetchCredits(tmdbId, item.kind == MediaKind.MOVIE, seasons = item.episodes.mapNotNull { it.seasonNumber }.distinct())
            val updated = item.copy(cast = cast, crew = crew)
            store.updateOne(updated)
            broadcaster.broadcast(JobEvent.ItemScanned("cast-fetch-$id", updated))
            call.respond(updated)
        }

        // Phase 76: PATCH /api/media/{id}/episodes/{filename}/cast — update episode guest stars
        patch("/{id}/episodes/{filename}/cast") {
            val id = call.parameters["id"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
            val filename = call.parameters["filename"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id) ?: return@patch call.respond(HttpStatusCode.NotFound)
            val guests = runCatching { call.receive<List<Person>>() }.getOrElse {
                return@patch call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid cast payload"))
            }
            if (guests.any { isOwnPersonId(it.tmdbId) }) return@patch call.respond(HttpStatusCode.BadRequest, mapOf("error" to "own people can be credited on home videos only"))   // DEB-11111 (FR-10)
            val updated = item.copy(episodes = item.episodes.map { ep ->
                if (ep.filename == filename) ep.copy(guestStars = guests) else ep
            })
            store.updateOne(updated)
            broadcaster.broadcast(JobEvent.ItemScanned("ep-cast-edit-$id", updated))
            call.respond(updated)
        }

        // Phase 76: PATCH /api/media/{id}/episodes/{filename}/crew — update episode crew
        patch("/{id}/episodes/{filename}/crew") {
            val id = call.parameters["id"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
            val filename = call.parameters["filename"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id) ?: return@patch call.respond(HttpStatusCode.NotFound)
            val crew = runCatching { call.receive<List<Person>>() }.getOrElse {
                return@patch call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid crew payload"))
            }
            if (crew.any { isOwnPersonId(it.tmdbId) }) return@patch call.respond(HttpStatusCode.BadRequest, mapOf("error" to "own people are credited as cast, not crew"))   // DEB-11111 (FR-10)
            val updated = item.copy(episodes = item.episodes.map { ep ->
                if (ep.filename == filename) ep.copy(crew = crew) else ep
            })
            store.updateOne(updated)
            broadcaster.broadcast(JobEvent.ItemScanned("ep-crew-edit-$id", updated))
            call.respond(updated)
        }

        // Phase 76: POST /api/media/{id}/episodes/{filename}/cast/fetch — fetch episode guest stars + crew from TMDB
        post("/{id}/episodes/{filename}/cast/fetch") {
            val id = call.parameters["id"] ?: return@post call.respond(HttpStatusCode.BadRequest)
            val filename = call.parameters["filename"] ?: return@post call.respond(HttpStatusCode.BadRequest)
            val item = store.resolve(id) ?: return@post call.respond(HttpStatusCode.NotFound)
            if (refuseKeptOut(call, item, configStore.current)) return@post   // DEB-9457 (FR-3)
            val ep = item.episodes.firstOrNull { it.filename == filename }
                ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "episode not found"))
            val tmdbId = item.tmdbId
            val season = ep.seasonNumber
            val epNum = ep.episodeNumber
            if (tmdbId == null || season == null || epNum == null) {
                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing TMDB id or season/episode number"))
                return@post
            }
            val (guests, crew) = scanner.fetchEpisodeCredits(tmdbId, season, epNum)
            val updated = item.copy(episodes = item.episodes.map { e ->
                if (e.filename == filename) e.copy(guestStars = guests, crew = crew) else e
            })
            store.updateOne(updated)
            broadcaster.broadcast(JobEvent.ItemScanned("ep-cast-fetch-$id", updated))
            call.respond(updated)
        }

        // Phase 150's segment-marker routes lived here (PATCH/POST .../segments[/rescan]) — removed
        // Phase 163: intro/credits/etc. moved out of the SegmentMarkers blob into the media_segment
        // table, and these routes directly manipulated that blob. Replaced by
        // dev.jellystructure.server.routes.SegmentRoutes.
    }

    // GET /api/people/{tmdbId}/image — serve cached person photo (download on-demand)
    route("/people") {
        get("/{tmdbId}/image") {
            val tmdbId = call.parameters["tmdbId"]?.toIntOrNull()
                ?: return@get call.respond(HttpStatusCode.BadRequest)
            // DEB-11111 (DEB-11072 FR-11) — an own person (a negative id) is read from the server's own file and never goes to TMDB.
            if (isOwnPersonId(tmdbId)) return@get respondOwnPersonAdminImage(call, store, tmdbId)
            // Serve from cache if present
            val cached = logoDownloader.servePersonImage(tmdbId)
            if (cached != null) {
                call.respondCachedBytes(cached, ContentType.Image.JPEG)
                return@get
            }
            // Phase 78: O(1) cached lookup (was a full-library deserialize per request → CPU storm
            // under concurrent cold loads). Download is semaphore-bounded inside LogoDownloader.
            val profilePath = store.personProfilePath(tmdbId)
            if (profilePath != null) {
                logoDownloader.fetchPersonImage(tmdbId, profilePath)
                val bytes = logoDownloader.servePersonImage(tmdbId)
                if (bytes != null) {
                    call.respondCachedBytes(bytes, ContentType.Image.JPEG)
                    return@get
                }
            }
            call.respond(HttpStatusCode.NotFound)
        }

        // GET /api/people/search?q= — search TMDB for people
        get("/search") {
            val q = call.request.queryParameters["q"]?.takeIf { it.isNotBlank() }
                ?: return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "q required"))
            val results = tmdbClient.searchPeople(q).map { p ->
                PersonSearchResult(p.id, p.name, p.profilePath, p.knownForDepartment)
            }
            call.respond(results)
        }
    }

    // DEB-1664 (FR-5, FR-6, FR-9.1) — the Scan dialog's start: Find new & changed over the chosen library, then every part the dialog left ticked,
    // over what is due or, with `recheckAll`, over every title. A running scan that is only waiting for a TV to stop is preempted by it (FR-178-2); the old `POST /scan` it replaced is removed (FR-9.2).
    post("/processing/scan") {
        val body = runCatching { call.receiveText() }.getOrDefault("")
        val req = if (body.isBlank()) ScanRunRequest()
        else runCatching { lenientJson.decodeFromString(ScanRunRequest.serializer(), body) }.getOrNull()
            ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "unreadable body"))
        val cfg = configStore.current
        val libraryId = req.library?.takeIf { it.isNotBlank() }
        val scope = libraryId?.let { scanScopeOf(cfg, it) ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "no such library")) }
        if (scanTracker.running && !scanTracker.deferred) {
            call.respond(HttpStatusCode.Conflict, mapOf("error" to "scan already running"))
            return@post
        }
        // The unticks are read against the model the dialog was drawn from, so "skipped" means what could have run and was unticked.
        val inp = processingInputs(configStore, processingRuns, mediaJobQueue, scanTracker)
        val model = ScanDialogs.model(cfg, ProcessingViews.build(cfg, inp), scope, ScanCounts(), scanAiInputs(cfg, inp))
        val selection = ScanDialogs.selection(model, req.skip)
        if (scanTracker.running) scanTracker.cancelRun(appScope)
        val jobId = scanTracker.startNew()
        launchScanRun(
            jobId, "manual", scanTracker, appScope, configStore, pipelineDeps, libraryId = scope?.libraryId, full = req.recheckAll,
            skipSteps = selection.skipSteps, queueDirectPlay = selection.queueDirectPlay, skipNames = selection.skippedNames,
            askAi = req.ai.filter { it in AI_PARTS }.toSet(),   // DEB-2826 (FR-4.5) — an id that names no AI-capable part is ignored
            aiText = ScanDialogs.aiText(model, req.ai),
        )
        call.respond(HttpStatusCode.Accepted, ScanRunStarted("started", jobId, scope?.libraryId ?: "all", selection.skippedNames, selection.skippedText, selection.skippedNote, ScanDialogs.aiText(model, req.ai)))
    }

    // DEB-2197 (DEB-1664, FR-8.2) — *Run now* on one feature, from Activity ▸ Schedule or Queued work: that feature, now, over what is due.
    // A feature that cannot run (off in Settings, no library mapped) answers 409 with the server's reason, the same sentence the disabled button shows (FR-11).
    //  - Make files play directly has no engine step: it queues the next planned repair, as the one-minute tick would.
    //  - Recommendations & suggestions, Music and Audiobooks are whole-library: a run of that feature alone, no discovery (the scheduler's feature run, FR-3.3).
    //  - Find new & changed runs as its schedule would, so a title it finds gets every enabled feature (FR-3.1).
    //  - Every other feature is a normal run with the other features' parts left out: discovery, then that feature over the titles that are due.
    post("/processing/{feature}/run") {
        val id = call.parameters["feature"] ?: return@post call.respond(HttpStatusCode.BadRequest)
        val feature = ProcessingFeatures.feature(id) ?: return@post call.respond(HttpStatusCode.NotFound, ActivityRefusal("no such feature", "There is no such feature."))
        val cfg = configStore.current
        val view = ProcessingViews.build(cfg, processingInputs(configStore, processingRuns, mediaJobQueue, scanTracker)).features.first { it.id == id }
        if (!view.canRun) {
            val reason = if (!view.enabled) "Off in Settings — nothing would run. Switch it on there and it runs by itself." else view.reason ?: "It cannot run now."
            return@post call.respond(HttpStatusCode.Conflict, ActivityRefusal("cannot run", reason))
        }
        if (id == ProcessingFeatures.DIRECT_PLAY) {
            queueDirectPlayNow(mediaJobQueue, scanTracker)
            return@post call.respond(HttpStatusCode.Accepted, ActivityRunStarted("started", "Queued the next repair for ${feature.name}. It waits for a TV to stop playing."))
        }
        if (scanTracker.running && !scanTracker.deferred) {
            return@post call.respond(HttpStatusCode.Conflict, ActivityRefusal("scan already running", "A scan is running. Wait for it, or cancel it on Now."))
        }
        if (scanTracker.running) scanTracker.cancelRun(appScope)
        val wholeLibrary = id in setOf(ProcessingFeatures.SUGGESTIONS, ProcessingFeatures.MUSIC, ProcessingFeatures.AUDIOBOOKS)
        val skipSteps = if (wholeLibrary || id == ProcessingFeatures.FIND) emptySet()
        else ProcessingFeatures.ALL.filter { it.id != id }.flatMap { it.partIds }.toSet()
        val jobId = scanTracker.startNew()
        launchScanRun(
            jobId, "manual", scanTracker, appScope, configStore, pipelineDeps, skipSteps = skipSteps,
            onlyFeatures = if (wholeLibrary) setOf(id) else null, skipNames = emptyList(),   // what a *Run now* leaves out is not a person's untick, so History names none
        )
        call.respond(HttpStatusCode.Accepted, ActivityRunStarted("started", "Started ${feature.name}.", jobId))
    }

    // Phase 178 §FR-178-4 — "Run anyway" for a run currently sitting in PipelineEngine.awaitPlaybackClear
    // because a TV is playing. [jobId] comes from the JobEvent.Deferred payload the dashboard already
    // received over the WS — this is a one-run override (never written to config), matching Phase 154's
    // pre-run-dialog pattern.
    post("/pipeline/{jobId}/run-anyway") {
        val jobId = call.parameters["jobId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
        dev.jellystructure.media.PipelineDeferOverride.runAnyway(jobId)
        call.respond(mapOf("status" to "ok"))
    }

    // DEB-2470 (FR-15) — continues the stopped run AS IT WAS STARTED (library, parts, Re-check switch), over the titles it had not looked at.
    // No record of how it started (cancelled before this shipped, or a restart since) is a 409 with the server's sentence, never a guessed full run.
    post("/scan/resume") {
        val currentStatus = scanTracker.status().status
        val refusal = scanTracker.resumeRefusal()
        val started = scanTracker.startedRun
        if (refusal != null || started == null) {
            val error = if (currentStatus != "CANCELLED") "no cancelled scan to resume (status=$currentStatus)" else "no record of how the scan was started"
            call.respond(HttpStatusCode.Conflict, mapOf("error" to error, "reason" to (refusal ?: RESUME_NO_RECORD)))
            return@post
        }
        val skipIds = scanTracker.processedIdsSnapshot
        val jobId = scanTracker.startResume()
        launchScanRun(jobId, "manual", scanTracker, appScope, configStore, pipelineDeps, resume = started, resumeSkipIds = skipIds)
        Logger.info("Scan resumed jobId=$jobId, skipping ${skipIds.size} already-processed items")
        call.respond(HttpStatusCode.Accepted, mapOf("status" to "resumed"))
    }

    scanStopRoutes(
        isRunning = { scanTracker.running },
        cancelRun = { scanTracker.cancelRun(appScope) },
        stopCurrentStep = { scanTracker.stopCurrentStep() },
        subtitlesStillRunning = { mediaJobQueue.running().count { it.lane == "subtitles" } },
    )

    get("/scan/status") {
        // 93e: compute the next scheduled run FRESH from the current config so the indicator updates
        // the instant the admin saves a new schedule (no waiting for the scheduler loop to recompute).
        val sched = configStore.current.processingOrDerived().find.schedule
        val next = if (sched.isNotBlank()) nextRunDelayMs(sched, nowEpochSec(), dev.jellystructure.cron.ScheduleZone.resolve(configStore.current.general.timezone))?.let { nowEpochSec() + it / 1000L } else null
        call.respond(scanTracker.status().copy(nextScheduledRun = next))
    }

    get("/stats") {
        call.respond(
            mapOf(
                "movies" to store.movieCount(),
                "tvShows" to store.tvShowCount(),
                "tvEpisodes" to store.tvEpisodeCount(),
                "issues" to store.totalIssueCount(),
                "nfoCoverage" to store.nfoCoveragePercent(),
            )
        )
    }

    get("/activity/recent") {
        call.respond(mediaHistory.recent())
    }

    post("/jellyfin/refresh") {
        val cfg = configStore.current
        if (cfg.apiKeys.jellyfinUrl.isBlank() || cfg.apiKeys.jellyfinToken.isBlank()) {
            call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "Jellyfin not configured"))
            return@post
        }
        // DEB-5540 (FR-3) — through the one coalesced trigger: 60 s after the last request, never while a scan runs.
        jellyfinClient.requestLibraryRefresh(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken)
        call.respond(HttpStatusCode.Accepted, mapOf("status" to "refresh triggered"))
    }

    post("/media/batch/artwork") {
        val items = store.allItems()
        appScope.launch {
            for (item in items) {
                val status = artwork.check(item)
                if (!status.posterExists || !status.fanartExists) {
                    artwork.fetch(item)
                    // Bug fix: fetch() may just have created episode stills (TMDB or a screengrab
                    // fallback — either is a real, valid still); Episode.hasStill is a persisted
                    // snapshot, so it must be re-stamped + saved now, or triage/Library/Dashboard
                    // keep reporting these episodes "missing" indefinitely (no-ops for movies).
                    store.updateOne(artwork.stampHasStill(store.get(item.id) ?: item))
                }
            }
        }
        call.respond(HttpStatusCode.Accepted, BatchStartedResponse("artwork fetch started", items.size))
    }

    // POST /api/media/batch/artwork-repair — Phase 192 (FR-192-2): a one-time maintenance sweep that
    // removes any on-disk artwork file that isn't actually a recognized image (a CDN error page or
    // similar saved before download validation existed). Not part of the regular scan pipeline — an
    // explicit operator-triggered action, since it only ever needs to run once per library.
    post("/media/batch/artwork-repair") {
        val items = store.allItems()
        appScope.launch {
            var removedTotal = 0
            for (item in items) {
                val removed = artwork.repairCorruptArtwork(item)
                if (removed.isNotEmpty()) {
                    removedTotal += removed.size
                    mediaHistory.record(item.id, "artwork_corrupt_removed", removed.joinToString(", ") { it.substringAfterLast('/') })
                }
            }
            Logger.info("artwork-repair sweep complete: $removedTotal corrupt file(s) removed across ${items.size} items", "artwork")
        }
        call.respond(HttpStatusCode.Accepted, BatchStartedResponse("artwork repair sweep started", items.size))
    }

    // POST /api/media/batch/jellyfin-push — write NFOs for all items and refresh each in Jellyfin
    post("/media/batch/jellyfin-push") {
        val cfg = configStore.current
        if (cfg.apiKeys.jellyfinUrl.isBlank() || cfg.apiKeys.jellyfinToken.isBlank()) {
            call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "Jellyfin not configured"))
            return@post
        }
        val items = store.allItems()
        call.respond(HttpStatusCode.Accepted, BatchStartedResponse("push started", items.size))
        appScope.launch { pushNfosAndRefresh(items, configStore, jellyfinClient, store, "batch-push") }
    }
}

/** What [pushNfosAndRefresh] did, for the log line and the tests. */
internal data class NfoPushCounts(val nfoOk: Int, val nfoFail: Int, val refreshOk: Int, val refreshFail: Int)

/**
 * Write the NFO for each of [items] and refresh each in Jellyfin, then one library scan. The body of
 * `POST /media/batch/jellyfin-push`, taken out so DEB-2518 (FR-7)'s *Save to Jellyfin* can push exactly the titles
 * a filter tag disagrees on and no others. [label] prefixes the log lines.
 */
internal suspend fun pushNfosAndRefresh(
    items: List<MediaItem>, configStore: ConfigStore, jellyfinClient: JellyfinClient, store: MediaStore, label: String,
): NfoPushCounts {
    var nfoOk = 0
    var nfoFail = 0
    var refreshOk = 0
    var refreshFail = 0
    var unknownToJellyfin = 0
    val freshCfg = configStore.current
    for (item in items) {
        var current = item
        NfoWriter.writeTracked(item, freshCfg.metadata.ageRatingCascade)
            .onSuccess { result ->
                nfoOk++
                current = item.copy(nfoWrittenAt = result.writtenAt, nfoHash = result.hash)
                store.updateOne(current)
                if (item.kind == MediaKind.TV_SHOW) {
                    for ((group, result) in NfoWriter.writeEpisodeNfos(item.episodes, item.cast)) {
                        result.onFailure { Logger.warn("$label: episode NFO failed for ${group.first().filename}: ${it.message}") }
                    }
                }
            }
            .onFailure { nfoFail++; Logger.warn("$label: NFO write failed for '${item.id}': ${it.message}") }
        if (!item.jellyfinId.isNullOrBlank()) {
            // DEB-5540 (FR-1) — each title's own refresh, a series recursively; no library scan behind it.
            val ok = jellyfinClient.refreshTitle(freshCfg.apiKeys.jellyfinUrl, freshCfg.apiKeys.jellyfinToken, item.jellyfinId, item.kind == MediaKind.TV_SHOW, replaceAll = item.kind != MediaKind.HOME_VIDEO)
            if (ok) { refreshOk++; store.updateOne(current.copy(jfSyncedAt = nowEpochSec())) }
            else { refreshFail++; Logger.warn("$label: Jellyfin refresh failed for '${item.id}'") }
        } else unknownToJellyfin++
    }
    // DEB-5540 (FR-3) — a title Jellyfin has no id for is found by a library refresh, once for the whole batch.
    if (unknownToJellyfin > 0) jellyfinClient.requestLibraryRefresh(freshCfg.apiKeys.jellyfinUrl, freshCfg.apiKeys.jellyfinToken)
    Logger.info("$label complete: nfoOk=$nfoOk nfoFail=$nfoFail refreshOk=$refreshOk refreshFail=$refreshFail" +
        (if (unknownToJellyfin > 0) " (+ library refresh requested for $unknownToJellyfin title(s) Jellyfin has no id for)" else ""))
    return NfoPushCounts(nfoOk, nfoFail, refreshOk, refreshFail)
}

/** Write NFO files, sync artwork, and do a full recursive Jellyfin refresh. */
/**
 * Writes NFO + artwork and asks Jellyfin to re-read the item. Returns whether the targeted per-item
 * refresh succeeded (or was not applicable: no jellyfinId / no Jellyfin config) so callers can report
 * an honest result instead of implying a refresh that didn't run (Phase 50).
 */
// Phase 114 — internal (not private): RealtimeIngestService also calls this after a targeted ingest,
// same as every route handler in this file that finishes a re-scan.
internal suspend fun pushToJellyfin(
    item: MediaItem,
    artwork: ArtworkDownloader,
    configStore: ConfigStore,
    jellyfinClient: JellyfinClient,
    appScope: CoroutineScope,
    store: MediaStore,
    arrRescan: ArrRescanService? = null,
): Boolean {
    var current = item
    NfoWriter.writeTracked(item, configStore.current.metadata.ageRatingCascade)
        .onSuccess { result ->
            Logger.info("pushToJellyfin: wrote NFO ${result.path}")
            current = item.copy(nfoWrittenAt = result.writtenAt, nfoHash = result.hash)
            store.updateOne(current)
            if (item.kind == MediaKind.TV_SHOW) {
                var epWritten = 0
                for ((group, result) in NfoWriter.writeEpisodeNfos(item.episodes, item.cast)) {
                    result.onSuccess { epWritten += group.size }
                        .onFailure { Logger.warn("pushToJellyfin: episode NFO failed for ${group.first().filename}: ${it.message}") }
                }
                if (epWritten > 0) Logger.info("pushToJellyfin: wrote $epWritten episode NFOs for '${item.id}'")
            }
        }
        .onFailure { Logger.warn("pushToJellyfin: NFO write failed for '${item.id}': ${it.message}") }

    // Bug fix: fetch() may create episode stills on disk (TMDB or a screengrab fallback — either is a
    // real, valid still); Episode.hasStill is a persisted snapshot, so it must be re-stamped + saved
    // after fetch completes, or triage/Library/Dashboard keep reporting these episodes "missing"
    // indefinitely (stampHasStill no-ops for movies).
    appScope.launch {
        artwork.fetch(item)
        val fresh = store.get(item.id) ?: item
        store.updateOne(artwork.stampHasStill(fresh))
    }

    val cfg = configStore.current
    if (cfg.apiKeys.jellyfinUrl.isBlank() || cfg.apiKeys.jellyfinToken.isBlank()) return true

    var refreshOk = true
    if (!item.jellyfinId.isNullOrBlank()) {
        // DEB-5540 (FR-1) — the title's own refresh, once; a series recursively so tvshow.nfo and every episode NFO
        // are re-read. No /Library/Refresh: on this Jellyfin it cancels a running scan.
        refreshOk = jellyfinClient.refreshTitle(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, item.jellyfinId, item.kind == MediaKind.TV_SHOW, replaceAll = item.kind != MediaKind.HOME_VIDEO)
        if (refreshOk) store.updateOne(current.copy(jfSyncedAt = nowEpochSec()))
        else Logger.warn("pushToJellyfin: Jellyfin refresh failed for '${item.id}' (jellyfinId=${item.jellyfinId})")
    } else {
        // DEB-5540 (FR-3) — Jellyfin does not know this title yet: the one coalesced library refresh finds it.
        Logger.info("pushToJellyfin: no jellyfinId for '${item.id}' — requested the coalesced library refresh")
        jellyfinClient.requestLibraryRefresh(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken)
    }
    // Phase 54 — nudge Radarr/Sonarr to rescan this title (best-effort, non-blocking; independent of
    // the Jellyfin refresh above). No-op unless the matching *arr is enabled with rescan_after_write.
    arrRescan?.nudge(item)
    return refreshOk
}

/**
 * Phase 175 (follow-up, 2026-08-25) — the ONE place any scan/pipeline run is launched, no matter which
 * trigger asked for it: a manual click on any admin page (Dashboard/Library "Scan library", Settings
 * "Run pipeline now"), a resume, the scheduler, or `SCAN_ON_START`. Every trigger resolves its step list
 * the exact same way — [effectivePipeline], minus a one-run [skipSteps] override — and launches through
 * the same [runTagged] + [runPipeline] call. There is no separate "plain scan" vs "pipeline run" vs
 * "startup scan" code path left — only different arguments to this one function, including
 * `SCAN_ON_START`, which previously ran its own bespoke reduced step list (`[scan_files, pull_tmdb]`,
 * no artwork) instead of whatever the operator actually has configured.
 *
 * Returns the resolved step list — callers that report a step count in their HTTP response (e.g.
 * `POST /pipeline/run`) read it off the return value instead of recomputing it themselves.
 */
/**
 * DEB-1664 (FR-6.2) — *Make files play directly* has no engine step, only the one-minute tick: next planned repair, one at a time, inside the
 * 24 h read cap. A run that has it ticked does that now; the queue still holds the row while a TV plays (FR-262-1), so nothing waits on it.
 */
private suspend fun queueDirectPlayNow(queue: dev.jellystructure.media.MediaJobQueue, scanTracker: ScanTracker) {
    runCatching {
        dev.jellystructure.filefix.FileFixService.current?.nextToQueue(queue.fileFixJobActive())?.let { row ->
            queue.enqueueFileFix(row.media_id, "Make file play directly · ${row.label}", row.path, row.kind)
            scanTracker.noteQueued(ProcessingFeatures.DIRECT_PLAY, "file", "files", 1)
        }
    }.onFailure { Logger.warn("scan: could not queue the next repair: ${it.message}", "jobs") }
}

/** DEB-2826 (FR-4.5) — the parts that have an AI step a manual run can ask for. */
internal val AI_PARTS = setOf(dev.jellystructure.config.RecommendationsStep.STEP, dev.jellystructure.config.SuggestionsStep.STEP)

/** DEB-2470 (FR-15) — what [launchScanRun] decided before it launched anything: the steps, the record of how the run started, and its first log line. */
internal class ScanRunPlan(val pipeline: List<PipelineStep>, val record: StartedRun, val startMsg: String, val full: Boolean, val libraryId: String?, val featuresOnly: Boolean, val queueDirectPlay: Boolean)

/**
 * DEB-2470 (FR-15.2) — pure: the plan for one run. With [resume] the run is the stopped one again: its library, its *Re-check everything*, its
 * no-discovery rule and its steps, less any part turned off in Settings since — never a step it did not have, and no interval judged again.
 */
internal fun planScanRun(
    jobId: String,
    triggerKind: String,
    cfgNow: AppConfig,
    due: () -> Set<String>,
    libraryId: String? = null,
    full: Boolean = false,
    skipSteps: Set<String> = emptySet(),
    resumeSkipIds: Set<String> = emptySet(),
    onlyFeatures: Set<String>? = null,
    skipNames: List<String>? = null,
    resume: StartedRun? = null,
    queueDirectPlay: Boolean = false,
    // DEB-2830 (DEB-2823, FR-4.4) — *AI: none* or *AI: re-rank 4 viewers*, which the run's history line names after what was skipped; null for a run nobody asked anything of.
    aiText: String? = null,
): ScanRunPlan {
    // FR-9.2 — the old `skipSteps` ids map to parts; an id that is not a part (a retired step, telling Jellyfin, junk) is ignored.
    val skipParts = ProcessingFeatures.skippableParts(skipSteps)
    val ignoredSkips = ProcessingFeatures.ignoredSkips(skipSteps)
    val features = effectivePipeline(cfgNow)
    val runLibrary = if (resume != null) resume.libraryId else libraryId
    val runFull = resume?.full ?: full
    val featuresOnly = resume?.featuresOnly ?: (onlyFeatures != null)
    val pipeline = when {
        resume != null -> features.filter { it.step in resume.steps }
        onlyFeatures != null -> ProcessingSchedule.stepsOf(features, onlyFeatures)
        // FR-3.3 — Music and Audiobooks run when their own interval says; a run someone started takes everything it was given.
        else -> ProcessingSchedule.stepsForRun(features, triggerKind == "manual", due())
    }.filter { it.step !in skipParts }
    val runsPipeline = pipeline.any { it.step != "scan_files" }
    val kindWord = if (featuresOnly) "feature run" else if (runsPipeline) "pipeline" else "scan"
    val skippedNames = resume?.skippedNames ?: skipNames ?: skipParts.sorted().map { ProcessingFeatures.partName(it) ?: it }
    val suffix = buildString {
        if (runFull) append(" (full)")
        if (resume != null || resumeSkipIds.isNotEmpty()) append(" (resumed)")
        if (skippedNames.isNotEmpty()) append(" · skipped: ${skippedNames.joinToString(", ")}")
        if (ignoredSkips.isNotEmpty()) append(" · ignored: ${ignoredSkips.sorted().joinToString(", ")}")
        if (aiText != null) append(" · $aiText")
    }
    val startMsg = "▶ ${triggerKind.replaceFirstChar { it.uppercase() }} $kindWord started$suffix"
    return ScanRunPlan(pipeline, StartedRun(jobId, runLibrary, pipeline.map { it.step }, skippedNames, runFull, featuresOnly), startMsg, runFull, runLibrary, featuresOnly, queueDirectPlay && resume == null)   // FR-15.3 — a repair queued when the run began is not queued twice
}

internal fun launchScanRun(
    jobId: String,
    triggerKind: String,   // "manual" | "scheduled" | "startup"
    scanTracker: ScanTracker,
    appScope: CoroutineScope,
    configStore: ConfigStore,
    pipelineDeps: PipelineDeps,
    libraryId: String? = null,
    full: Boolean = false,
    skipSteps: Set<String> = emptySet(),
    resumeSkipIds: Set<String> = emptySet(),
    // DEB-1664 (FR-3.3) — a run of these whole-library features alone (no discovery), started by the feature scheduler.
    onlyFeatures: Set<String>? = null,
    // DEB-1664 (FR-6.2) — the Scan dialog ticked *Make files play directly*: the run queues what that feature's one-minute tick would, now.
    queueDirectPlay: Boolean = false,
    // DEB-1664 (FR-6.4) — the skipped parts by product name, when the caller already read them against the dialog's model; else read from [skipSteps].
    skipNames: List<String>? = null,
    // DEB-2470 (FR-15) — the stopped run to run again; it overrides the library, Re-check switch, skips and parts, and never queues a repair twice.
    resume: StartedRun? = null,
    // DEB-2826 (DEB-2823, FR-4.5) — the parts whose AI step this run was asked for; empty = a manual run asks no AI.
    askAi: Set<String> = emptySet(),
    aiText: String? = null,
): List<PipelineStep> {
    val cfgNow = configStore.current
    val plan = planScanRun(
        jobId, triggerKind, cfgNow,
        due = { ProcessingSchedule.dueFeatures(cfgNow, nowEpochSec(), { pipelineDeps.processingRuns?.all()?.get(it) }, { null }) },
        libraryId, full, skipSteps, resumeSkipIds, onlyFeatures, skipNames, resume, queueDirectPlay, aiText,
    )
    val pipeline = plan.pipeline
    val runsPipeline = pipeline.any { it.step != "scan_files" }
    val startMsg = plan.startMsg
    scanTracker.recordStartedRun(plan.record)
    // Phase 178 §FR-178-2 originally restricted deferral to a "scheduled" trigger only; Phase 213
    // (FR-213-6) removed that restriction after the 2026-09-15 incident, where a manual full run at
    // 17:08:50 was never eligible to defer and ran prewarm_subtitles straight through 29 minutes of live
    // playback. "Defer while playing" is an operator preference about the household, not about which
    // button started the run — FR-178-4's "Run anyway" already exists as the explicit override, and is
    // the correct place for that intent since it's a decision made WHILE the TV is playing, not one
    // inferred from a button pressed minutes earlier.
    val deferEligible = configStore.current.scan.deferWhilePlaying
    // Phase 182 (FR-182-6/FR-182-5) — GateClass.BACKGROUND tags this coroutine and everything launched
    // under it (every runPipelineStepPool worker, every per-episode async{} inside Scanner) so
    // OutboundHttp/ProcessGate never let this run starve an interactive request; attachJob lets
    // ScanTracker.cancelRun actually cancel this Job instead of only flipping a cooperative flag.
    val job = appScope.launch(dev.jellystructure.ops.GateClass.BACKGROUND) {
        // DEB-2534 — a Stop before the pool started unwinds as a CancellationException; it still ends with its Finished.
        dev.jellystructure.media.finishOnOperatorCancel(scanTracker, jobId, { pipelineDeps.broadcaster.broadcast(it) }) { runTagged(
            jobId, triggerKind, if (runsPipeline) "pipeline" else "library",
            if (runsPipeline) (if (plan.full) "full" else "normal") else null,
            startMsg, scanTracker, skipped = plan.record.skippedNames,
            library = plan.libraryId?.let { id -> cfgNow.libraries.firstOrNull { it.jellyfinId == id }?.name?.ifBlank { null } ?: "one library" },
        ) {
            if (plan.queueDirectPlay) queueDirectPlayNow(pipelineDeps.mediaJobQueue, scanTracker)
            runPipeline(RunTarget.Library(plan.libraryId, resumeSkipIds), pipeline, jobId, scanTracker, pipelineDeps, fullRun = plan.full, deferEligible = deferEligible, byHand = triggerKind == "manual", askAi = askAi, discover = !plan.featuresOnly)
        } }
        // DEB-4074 (FR-3) — a scan can change which titles exist and their Jellyfin ids, so the collections are mapped again.
        pipelineDeps.jellyfinCollections?.let { c -> runCatching { c.refresh() }.onFailure { if (it is CancellationException && !currentCoroutineContext().isActive) throw it } }
    }
    scanTracker.attachJob(job)
    return pipeline
}

@OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class) // channel.isClosedForReceive — best-effort worker-pool guard
internal suspend fun runScan(
    jobId: String,
    skipIds: Set<String>,
    store: MediaStore,
    scanner: Scanner,
    scanTracker: ScanTracker,
    broadcaster: WsBroadcaster,
    configStore: ConfigStore,
    jellyfinClient: JellyfinClient,
    scanDispatcher: CoroutineDispatcher,
    libraryJellyfinId: String? = null,
    freshnessFilter: ((JellyfinItem) -> Boolean)? = null,
    // Phase 93: when set (manual "Scan library" / legacy scheduled scan), download any missing artwork
    // for each scanned item right after it's stored. Left null for the pipeline's scan_files step, which
    // has its own download_artwork step.
    artworkDownloader: ArtworkDownloader? = null,
    // Bug fix (2026-07-03): false when this call is executePipeline's scan_files sub-step — calling this
    // is NOT the end of the run, and marking scanTracker complete()/firing scan_complete here reset
    // activeWorkers to 0 and flipped running=false while pull_tmdb/fetch_artwork/etc. were still ahead,
    // which is exactly what surfaced as "Run pipeline now" racing to a false "already running" 409 and
    // the Activity page's worker count freezing at 0/N for the rest of the run. executePipeline signals
    // completion itself once every step has actually finished.
    signalCompletion: Boolean = true,
    // DEB-5709 (FR-2) — told when a full scan's read of Jellyfin failed, so the pipeline that called this ends the run as failed and does not
    // record Find. Nothing else about the run changes: the library stays exactly as it was.
    onReadFailed: (() -> Unit)? = null,
): List<MediaItem> {
    val allItems = mutableListOf<MediaItem>()
    val allItemsMutex = Mutex()
    val succeeded = AtomicInt(0)
    val nextWorkerId = AtomicInt(0)
    val processed = AtomicInt(0)

    Logger.info("Library scan started jobId=$jobId (skip=${skipIds.size}${if (libraryJellyfinId != null) " library=$libraryJellyfinId" else ""})", "scan")

    val jellyfinItems = if (libraryJellyfinId != null) scanner.fetchItemsForLibrary(libraryJellyfinId) else scanner.fetchItems()
    if (jellyfinItems == null) {
        // DEB-5709 (FR-2) — a full scan that could not read Jellyfin changes no flag, says so, and is a failed run, not a clean run of zero items.
        val readFailed = libraryJellyfinId == null
        if (readFailed) {
            Logger.error(dev.jellystructure.media.JELLYFIN_READ_FAILED_SENTENCE, "scan")
            onReadFailed?.invoke()
        }
        if (signalCompletion) {
            scanTracker.complete()
            broadcaster.broadcast(JobEvent.Started(jobId, 0))
            broadcaster.broadcast(JobEvent.Finished(jobId, 0, if (readFailed) 1 else 0))
        }
        return emptyList()
    }
    // Phase 116: precompute the EFFECTIVE worklist (skipIds + freshness filter applied) up front so the
    // Started total is exact — the scanner already knows the full item list before processing starts,
    // there's nothing to guess. Items dropped here are counted in `skipped.size` at the end, not here.
    val worklist = jellyfinItems.filter { jItem ->
        jItem.id !in skipIds && (freshnessFilter == null || freshnessFilter(jItem))
    }
    Logger.info("Jellyfin returned ${jellyfinItems.size} items (${skipIds.size} skipped for resume, ${worklist.size} in the effective worklist)", "scan")
    broadcaster.broadcast(JobEvent.Started(jobId, worklist.size))

    // coroutineScope suspends here until the producer, all workers, and the supervisor have ALL finished.
    // Post-scan cleanup runs only after this block returns.
    try {
        coroutineScope {
            val channel = Channel<JellyfinItem>(Channel.UNLIMITED)

            scanTracker.targetWorkers.value = configStore.current.behavior.scanWorkers.coerceIn(1, 100)

            // Producer: fills the channel from the precomputed worklist (total already broadcast above).
            launch {
                for (jItem in worklist) {
                    if (scanTracker.cancelRequested) break
                    channel.send(jItem)
                }
                channel.close()
            }

            // Worker factory
            fun launchWorker() {
                val wid = nextWorkerId.incrementAndGet()
                // Increment before launch so the supervisor sees the new worker immediately,
                // not after its coroutine has been scheduled and started.
                scanTracker.activeWorkers.incrementAndGet()
                launch(scanDispatcher + WorkerId(wid)) {
                    Logger.info("Worker starting", "scan")
                    try {
                        for (jItem in channel) {
                            if (scanTracker.cancelRequested) break
                            val activeToken = scanTracker.beginItem(jItem.name)
                            // Phase 182 (FR-182-4/FR-182-5) — same fix as runPipelineStepPool: bounded per-
                            // item deadline (a hung scanItem used to occupy this worker forever, matching
                            // the reported incident's shape exactly), and `catch (e: Exception)` alone is a
                            // real bug — CancellationException IS an Exception subtype in Kotlin, so a
                            // genuinely cancelled worker (ScanTracker.cancelRun) used to have its own
                            // cancellation silently swallowed here and keep looping instead of stopping.
                            val item = try {
                                kotlinx.coroutines.withTimeout(dev.jellystructure.media.pipelineStepItemDeadlineMs("scan_files")) {
                                    scanner.scanItem(jItem)?.let { artworkDownloader?.stampHasStill(it) ?: it }
                                }
                            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                                Logger.error("scanItem timed out for '${jItem.name}' — abandoning this item", "scan")
                                null
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e   // real outer cancellation (ScanTracker.cancelRun) — must propagate
                            } catch (e: Exception) {
                                Logger.error("scanItem failed for '${jItem.name}': ${e.message}", "scan")
                                null
                            } finally {
                                scanTracker.endItem(activeToken)
                            }
                            if (item != null) {
                                allItemsMutex.withLock { allItems += item }
                                store.addOrUpdate(item)
                                scanTracker.recordProcessed(jItem.id)
                                broadcaster.broadcast(JobEvent.ItemScanned(jobId, item))
                                succeeded.incrementAndGet()
                                // Phase 93: download any missing artwork for this item (poster/fanart, plus
                                // stills + season posters for series). Gated by fetch_images via the caller
                                // passing a non-null downloader; gap-fill only, bounded by the downloader's gate.
                                if (artworkDownloader != null && artworkDownloader.isArtworkIncomplete(item)) {
                                    val cur = store.get(item.id) ?: item
                                    runCatching { artworkDownloader.fetch(cur) }
                                        .onSuccess {
                                            // Bug fix: fetch() may just have created episode stills (TMDB or a
                                            // screengrab fallback — either is a real, valid still); Episode.hasStill
                                            // was stamped BEFORE this fetch ran (line 1984, correctly reflecting
                                            // "nothing on disk yet"), so it must be re-stamped + persisted now, or
                                            // triage/Library/Dashboard keep reporting these episodes "missing"
                                            // indefinitely (stampHasStill no-ops for movies).
                                            val restamped = artworkDownloader.stampHasStill(cur)
                                            store.updateOne(restamped)
                                            allItemsMutex.withLock {
                                                val idx = allItems.indexOfFirst { it.id == restamped.id }
                                                if (idx >= 0) allItems[idx] = restamped
                                            }
                                        }
                                        .onFailure { Logger.warn("scan artwork fetch failed for '${item.id}': ${it.message}", "artwork") }
                                }
                            }
                            // Phase 116: determinate progress — one tick per item attempted (success or
                            // failure), clamped so a mid-scan item never pushes past the precomputed total.
                            val done = processed.incrementAndGet().coerceAtMost(worklist.size)
                            broadcaster.broadcast(JobEvent.FileProgress(jobId, item?.title ?: jItem.name, done, worklist.size))
                            // Scale-down drain: exit if we are excess
                            if (scanTracker.activeWorkers.value > scanTracker.targetWorkers.value) {
                                Logger.info("Worker draining (scale-down)", "scan")
                                break
                            }
                        }
                    } finally {
                        scanTracker.activeWorkers.decrementAndGet()
                        Logger.info("Worker stopped", "scan")
                    }
                }
            }

            // Start initial workers
            repeat(scanTracker.targetWorkers.value) { launchWorker() }

            // Supervisor: polls for scale-up requests until all items are processed
            launch {
                while (!channel.isClosedForReceive || scanTracker.activeWorkers.value > 0) {
                    delay(500)
                    val newTarget = configStore.current.behavior.scanWorkers.coerceIn(1, 100)
                    if (newTarget != scanTracker.targetWorkers.value) {
                        Logger.info("Scan workers: ${scanTracker.targetWorkers.value} → $newTarget", "scan")
                        scanTracker.targetWorkers.value = newTarget
                    }
                    val active = scanTracker.activeWorkers.value
                    val target = scanTracker.targetWorkers.value
                    if (target > active && !channel.isClosedForReceive) {
                        repeat(target - active) { launchWorker() }
                    }
                }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Logger.error("Scan failed: ${e.message}", "scan")
        scanTracker.cancel()
        broadcaster.broadcast(JobEvent.Finished(jobId, succeeded.value, 1))
        return emptyList()
    }

    // Phase 95: the scanner is NON-DESTRUCTIVE — it only adds/updates, never deletes. (The old
    // deleteMissing(allItems) pruned everything a scan didn't re-process — and a freshness-filtered
    // scheduled scan only re-processes a stale subset, so it wiped the library down to that subset.)
    // Instead, on a FULL scan, flag any item whose Jellyfin source is gone as `missingFromSource` so it
    // surfaces in Triage + an Activity warning, rather than vanishing. Per-library scans skip this (they
    // can't distinguish a removal from an item that lives in another library).
    if (libraryJellyfinId == null) {
        val presentJfIds = jellyfinItems.mapNotNull { it.id }.toSet()
        // DEB-5709 (FR-3, FR-4) — behind the more-than-half floor; a held-back scan keeps the hold for the Library page to show.
        // DEB-11060 (FR-1, FR-2) — and the title's own file, read here in the backend process behind the library-root guard.
        val fileCheck = dev.jellystructure.media.fileCheckWithWarnings(configStore.current.libraries)
        val reconciled = store.reconcileWithSource(presentJfIds, nowEpochSec(), fileCheck::of)
        val newlyMissing = reconciled.newlyMissing
        dev.jellystructure.media.LibraryHold.set(reconciled.heldBack)
        reconciled.heldBack?.let { Logger.error(dev.jellystructure.media.heldBackSentence(it.gone, it.held), "scan") }
        for (m in newlyMissing) {
            if (fileCheck.of(m) == true && m.jellyfinId in presentJfIds)
                Logger.warn("Scan: '${m.title}' is still listed by Jellyfin but its file is gone from disk — kept and flagged for triage (the scanner never deletes)", "scan")
            else
                Logger.warn("Scan: '${m.title}' is no longer in Jellyfin — kept and flagged for triage (the scanner never deletes)", "scan")
        }
        if (newlyMissing.isNotEmpty()) {
            Logger.warn("Scan: ${newlyMissing.size} item(s) missing from Jellyfin or from disk — flagged for triage, none deleted", "scan")
        }
    }

    // Phase 53-D: report Jellyfin items that were returned but produced no stored item, with reasons,
    // so silent drops (file-not-found, unmatched library, …) are visible — not just a buried per-item warn.
    // Bug fix (2026-07-03): this used to filter over ALL of jellyfinItems with no regard for the
    // freshness filter, so every item that was simply not due for a recheck yet (excluded from
    // `worklist` above, by design, on every incremental scan) landed in `skipped` too. classifySkip()
    // finds nothing actually wrong with those (valid path, library match, file exists) so it falls
    // through to "other" — which isn't in the `expected` set below — so a completely normal
    // freshness-filtered scan logged "N item(s) unexpectedly skipped" for the ENTIRE rest of the
    // library every single run. Excluding not-due items here (we already know exactly why they weren't
    // touched) makes `skipped` mean what the log claims: something that should have been processed
    // this run but wasn't.
    val notDueThisRun = if (freshnessFilter != null)
        jellyfinItems.filter { it.id !in skipIds && !freshnessFilter(it) }.map { it.id }.toSet()
        else emptySet()
    if (notDueThisRun.isNotEmpty()) Logger.info("Scan: ${notDueThisRun.size} item(s) not due for a recheck yet — skipped by the freshness filter", "scan")
    val scannedJfIds = allItems.mapNotNull { it.jellyfinId }.toSet()
    val skipped = jellyfinItems.filter { it.id !in scannedJfIds && it.id !in skipIds && it.id !in notDueThisRun }
    if (skipped.isNotEmpty()) {
        val reasons = skipped.associateWith { scanner.classifySkip(it) }
        val byReason = reasons.values.groupingBy { it }.eachCount().entries
            .sortedByDescending { it.value }.joinToString(", ") { "${it.key}=${it.value}" }
        Logger.info("Scan summary: ${allItems.size} stored, ${skipped.size} skipped ($byReason)", "scan")
        // Expected skips (out-of-scope content) vs unexpected (something the operator likely wants fixed).
        // DEB-7046 (FR-195-7) — an empty series folder is expected, and counted on its own line below.
        val expected = setOf("no-matching-library", "unsupported-type", "no-path", "no-episode-files", "no-match-series")
        val unexpected = reasons.filterValues { it !in expected }
        if (unexpected.isNotEmpty()) {
            Logger.warn("Scan: ${unexpected.size} item(s) unexpectedly skipped:", "scan")
            unexpected.forEach { (j, r) -> Logger.warn("  • '${j.name}' [${j.path ?: "no path"}] — $r", "scan") }
        }
        val emptyFolders = reasons.count { it.value == "no-episode-files" }
        if (emptyFolders > 0) Logger.info("Scan: $emptyFolders series folder(s) hold no episode file yet — nothing to ingest until one appears", "scan")
        // Phase 175 (§9) — "no-matching-library" is expected/benign (a real, common config gap: a new
        // library folder Settings hasn't been told about yet), but was previously only ever counted, not
        // named — an admin had no way to see WHICH items it applied to short of grepping raw logs. Named
        // at INFO (not WARN — it's not an error) so it's discoverable from the Activity page's own log.
        val noLibraryMatch = reasons.filterValues { it == "no-matching-library" }
        if (noLibraryMatch.isNotEmpty()) {
            Logger.info("Scan: ${noLibraryMatch.size} item(s) skipped — no configured library matches their path:", "scan")
            noLibraryMatch.forEach { (j, _) -> Logger.info("  • '${j.name}' [${j.path ?: "no path"}]", "scan") }
        }
    }

    val cancelled = scanTracker.cancelRequested
    Logger.info("Library scan ${if (cancelled) "cancelled" else "complete"} — ${succeeded.value} items", "scan")
    if (signalCompletion) {
        if (!cancelled) {
            scanTracker.complete()
            broadcaster.broadcast(JobEvent.Finished(jobId, succeeded.value, 0))
            val cfg = configStore.current
            if (cfg.apiKeys.jellyfinUrl.isNotBlank() && cfg.apiKeys.jellyfinToken.isNotBlank()) {
                jellyfinClient.triggerLibraryRefresh(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken)
            }
            if (cfg.behavior.notifyOnScanDone)
                fireWebhook(cfg, """{"event":"scan_complete","jobId":"$jobId","items":${succeeded.value}}""")
            if (cfg.behavior.notifyOnNoMatch) {
                // Phase 168/171: a music video IS searched (Phase 171 reversed the "never" rule), but
                // a miss stays unflagged — routinely and legitimately has no TMDB entry.
                val unmatched = allItems.count { it.tmdbId == null && it.kind != dev.jellystructure.model.MediaKind.MUSIC_VIDEO && it.kind != dev.jellystructure.model.MediaKind.HOME_VIDEO }
                if (unmatched > 0)
                    fireWebhook(cfg, """{"event":"no_tmdb_match","jobId":"$jobId","unmatched":$unmatched}""")
            }
        } else {
            dev.jellystructure.media.broadcastCancelledFinished(scanTracker, jobId, succeeded.value) { broadcaster.broadcast(it) }
        }
    }
    return allItems
}

// Security fix (2026-08-02 review, finding H5) — this used to shell out via
// posixSystem("curl ... -d '$safePayload' '$url' &") with a broken single-quote escape
// (`replace("'", "\\'")` isn't a valid escape inside a POSIX single-quoted string — backslash isn't
// special there, so a `'` in the payload closes the quote early and anything after it is interpreted
// by the shell) and NO escaping at all on the admin-configured url. A media filename with an
// apostrophe (open-file paths reach this via FdWatchdog's census, crash text via CrashResilience) was
// a real path to command execution once notifications_webhook was configured. Using the existing
// OutboundHttp client removes the shell entirely — no escaping to get right because there's no shell
// to escape for.
internal suspend fun fireWebhook(cfg: dev.jellystructure.config.AppConfig, payload: String) {
    val url = cfg.behavior.notificationsWebhook
    if (url.isBlank()) return
    // Phase 221 (FR-221-1) — "fired" is logged only on success; a failure logs the target host and the
    // reason once (never the payload again) and is remembered per target for the Settings status line
    // and the advisor-style finding (WebhookStatus). Eight notifications a day used to be logged as
    // fired right after their own failure line.
    val started = kotlin.time.TimeSource.Monotonic.markNow()
    val result = runCatching {
        dev.jellystructure.OutboundHttp.withPermit {
            dev.jellystructure.OutboundHttp.client.post(url) {
                contentType(ContentType.Application.Json)
                setBody(payload)
            }
        }
    }
    val elapsed = started.elapsedNow().inWholeMilliseconds
    // Phase 310 — only the caller's own cancellation ends it; a foreign one is a failed delivery like any other.
    result.exceptionOrNull()?.let { if (it is kotlinx.coroutines.CancellationException && !kotlinx.coroutines.currentCoroutineContext().isActive) throw it }
    val response = result.getOrNull()
    val ok = response != null && response.status.value in 200..299
    val reason = when {
        response == null -> result.exceptionOrNull()?.message?.substringBefore("CurlRequestData")?.trim()?.trimEnd(':', ' ') ?: "connection failed"
        !ok -> "HTTP ${response.status.value}"
        else -> null
    }
    dev.jellystructure.ops.WebhookStatus.recordDelivery(url, ok, reason, elapsed)
    if (ok) Logger.info("Webhook fired: $payload", "notify")
    else Logger.warn("Webhook delivery to ${url.substringAfter("://").substringBefore('/')} failed after ${elapsed} ms: $reason", "notify")
}

/** Tree label for an episode NFO node: "S01E03 — Title", falling back to the filename. */
private fun episodeNfoLabel(ep: Episode): String {
    fun pad2(n: Int) = if (n in 0..9) "0$n" else "$n"
    val s = ep.seasonNumber
    val e = ep.episodeNumber
    val code = if (s != null && e != null) "S${pad2(s)}E${pad2(e)}" else null
    val title = ep.title?.takeIf { it.isNotBlank() } ?: ep.filename
    return if (code != null) "$code — $title" else title
}

/**
 * DEB-9433 (FR-3) — a title still stored as a film or series in a library kept out of matching is refused every TMDB look-up with
 * `409 library_not_matched` until the scan replaces it by its home video. True when it refused (the route returns).
 */
private suspend fun refuseKeptOut(call: io.ktor.server.application.ApplicationCall, item: MediaItem, config: dev.jellystructure.config.AppConfig): Boolean {
    if (!dev.jellystructure.media.LibraryMatching.awaitsReplacement(item, config)) return false
    call.respond(HttpStatusCode.Conflict, mapOf("error" to dev.jellystructure.media.LibraryMatching.REFUSAL, "message" to dev.jellystructure.media.LibraryMatching.REASON))
    return true
}
