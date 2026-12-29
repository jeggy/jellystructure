package dev.jellystructure.server.routes

import dev.jellystructure.media.GenreCatalog
import dev.jellystructure.server.parseImageWidth
import dev.jellystructure.server.respondCachedBytes
import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.TrackerEntry
import dev.jellystructure.media.JsTag
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.LogoDownloader
import dev.jellystructure.media.MediaStore
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.TagScope
import dev.jellystructure.tv.TaxonomyKey
import dev.jellystructure.resolver.CertificationCatalog
import dev.jellystructure.model.NoRatingRow
import dev.jellystructure.model.SetHereRow
import dev.jellystructure.resolver.CertificationResolver
import dev.jellystructure.torrent.SeedingSnapshot
import dev.jellystructure.torrent.TrackerResolver
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable

@Serializable
data class MetadataEntry(
    val name: String,
    val count: Int,
    val tmdbId: Int? = null,
    val logoPath: String? = null,
    val hasLogo: Boolean = false,
    /** Phase 271 (FR-271-8) — genres only: every label the catalog holds for this genre (grouped by text,
     *  with the languages that use it and how many titles carry that exact name today). */
    val labels: List<GenreLabelEntry> = emptyList(),
    /** Phase 271 — genres only: a genre an admin typed by hand, naming no TMDB genre. */
    val handAdded: Boolean = false,
)

/** Phase 271 (FR-271-8) — one label of a genre: its text, the languages it is that genre's name in (sorted,
 *  English first), and how many titles store exactly this name. */
@Serializable
data class GenreLabelEntry(val label: String, val languages: List<String>, val titles: Int = 0)

@Serializable
data class LogoFetchResult(val ok: Boolean, val cached: Boolean, val detail: String? = null)

@Serializable
data class BatchLogoResult(val fetched: Int, val skipped: Int, val failed: Int)

@Serializable
data class TagsResponse(
    val jsTags: List<JsTagWithCount>,
    val otherTags: List<MetadataEntry>,
)

@Serializable
data class JsTagWithCount(
    val name: String,
    val color: String,
    val description: String,
    val count: Int,
    /** DEB-3701 FR-1/FR-2 — empty = *All*. */
    val scopes: List<String> = emptyList(),
    /** DEB-3701 FR-4 — items that carry the tag outside its scope (they keep it), and how many of each kind. */
    val outsideScope: Int = 0,
    val outsideByKind: Map<String, Int> = emptyMap(),
    /** DEB-3704 FR-8 — tagged songs and albums that are no longer in the library and that no carry took over. */
    val goneMusic: Int = 0,
    /** DEB-11491 (FR-4) — live channels and stations that carry the tag; the card's count line says so, and *View in library* is not offered for them. */
    val liveChannels: Int = 0,
)

@Serializable
data class CreateTagRequest(val name: String, val color: String = "#6b7280", val description: String = "", val scopes: List<String> = emptyList())

@Serializable
data class UpdateTagRequest(val color: String? = null, val description: String? = null, val scopes: List<String>? = null)

/** DEB-3701 FR-4 — how many items carry a tag outside a scope, by kind (`GET /api/tags/{name}/outside-scope`). */
@Serializable
data class OutsideScopeResponse(val outside: Int, val byKind: Map<String, Int> = emptyMap())

@Serializable
data class RemoveOutsideScopeResponse(val removed: Int)

/** DEB-11055 (DEB-7162 FR-7) — what Lidarr did not import, of the albums and songs carrying `lidarr` (`GET /api/tags/lidarr/not-imported`); [readable] false = Lidarr could not be read, and the counts are zero. */
@Serializable
data class NotImportedResponse(val readable: Boolean, val albums: Int = 0, val songs: Int = 0)

/** DEB-3701 FR-4 — the items that carry [tag] although its [scopes] do not cover their kind. */
internal suspend fun itemsOutsideScope(store: MediaStore, tag: String, scopes: List<String>): List<dev.jellystructure.model.MediaItem> =
    if (scopes.isEmpty()) emptyList()
    else store.allItems().filter { tag in it.tags && !TagScope.applies(scopes, TagScope.groupOf(it.kind)) }

internal fun outsideByKind(items: List<dev.jellystructure.model.MediaItem>): Map<String, Int> =
    items.groupingBy { TagScope.groupOf(it.kind) }.eachCount()

// Phase 155 — one cascade-resolved certification code, its (best-effort) source-region label, how many
// items resolve to it, and its normalized age (null = unmapped; the client defaults its stepper to 18).
@Serializable
data class AgeRatingRow(val code: String, val system: String?, val itemCount: Int, val age: Int? = null)

@Serializable
data class AgeRatingsResponse(
    val mapped: List<AgeRatingRow>,
    val unmapped: List<AgeRatingRow>,
    val cascadeConfigured: Boolean,
    // DEB-6462 (FR-8) — additive: the two lists under the ladder. Empty on an install with an empty cascade, as `mapped` is.
    val noRating: List<NoRatingRow> = emptyList(),
    val setHere: List<SetHereRow> = emptyList(),
    val titleCount: Int = 0,
)

@Serializable
data class SetAgeRatingRequest(val code: String, val age: Int)

@Serializable
data class TrackerWithStats(val name: String, val private: Boolean, val hosts: List<String>, val torrentCount: Int)

@Serializable
data class CreateTrackerRequest(val name: String, val private: Boolean = false, val hosts: List<String> = emptyList())

@Serializable
data class UpdateTrackerRequest(val name: String? = null, val private: Boolean? = null, val hosts: List<String>? = null)

/** Phase 155 — groups the library by cascade-resolved certification code, splits into mapped/unmapped
 *  against [dev.jellystructure.config.MetadataConfig.ageRatingMap], and attaches a best-effort
 *  source-region label per code (the first region seen producing it — informational only, since the
 *  same code can theoretically arrive from more than one cascade region across different items). An
 *  empty cascade means every item resolves to no certification at all — reported via
 *  [AgeRatingsResponse.cascadeConfigured] so the tab can show an explicit empty state instead of a
 *  silently blank table (see the spec's FR-AGE1-2 dependency note). */
private suspend fun computeAgeRatings(store: MediaStore, cfg: AppConfig?): AgeRatingsResponse {
    val cascade = cfg?.metadata?.ageRatingCascade ?: emptyList()
    val map = cfg?.metadata?.ageRatingMap ?: emptyMap()
    // DEB-6462 (FR-8) — titles holding an age set here are listed even with an empty cascade: it is theirs, not the cascade's.
    val setHere = if (cfg != null) setHereRows(store.allItems(), cfg) else emptyList()
    if (cascade.isEmpty()) return AgeRatingsResponse(emptyList(), emptyList(), cascadeConfigured = false, setHere = setHere)

    class Agg { var count = 0; val regions = mutableSetOf<String>() }
    val byCode = mutableMapOf<String, Agg>()
    for (item in store.allItems()) {
        val resolved = CertificationResolver.resolve(cascade, item.certifications) ?: continue
        val agg = byCode.getOrPut(resolved.code) { Agg() }
        agg.count++
        agg.regions += resolved.region
    }
    fun systemLabel(regions: Set<String>): String? =
        regions.firstOrNull()?.let { CertificationCatalog.BY_CODE[it]?.system ?: it }

    val (mappedCodes, unmappedCodes) = byCode.keys.partition { it in map }
    val mapped = mappedCodes.map { code ->
        val agg = byCode.getValue(code)
        AgeRatingRow(code = code, system = systemLabel(agg.regions), itemCount = agg.count, age = map[code])
    }.sortedWith(compareBy({ it.age ?: 0 }, { it.code.lowercase() }))
    val unmapped = unmappedCodes.map { code ->
        val agg = byCode.getValue(code)
        AgeRatingRow(code = code, system = systemLabel(agg.regions), itemCount = agg.count, age = null)
    }.sortedByDescending { it.itemCount }
    return AgeRatingsResponse(mapped, unmapped, cascadeConfigured = true, noRating = noRatingRows(store.allItems(), cfg!!), setHere = setHere, titleCount = ageRatableCount(store.allItems()))
}

fun Route.metadataRoutes(store: MediaStore, tagStore: JsTagStore, logoDownloader: LogoDownloader, seedingSnapshot: SeedingSnapshot, configStore: ConfigStore? = null, musicTags: dev.jellystructure.music.MusicJsTagService? = null, images: dev.jellystructure.tv.RaviloArtworkService? = null, lidarrTags: dev.jellystructure.music.MusicLidarrTags? = null, liveTv: dev.jellystructure.tv.LiveTvService? = null) {
    route("/metadata") {
        // Phase 216 (FR-216-9) — grouped through TaxonomyKey, the same normaliser the viewer-side
        // BrowseService.facets() counts with, so this page and Ravilo's Discover wall state the same
        // number for the same value (acceptance test 7). Was an exact-match groupBy, which counted
        // `HBO Nordic` and `HBO  nordic` as two studios.
        get("/studios") {
            val sort = call.request.queryParameters["sort"] ?: "count"
            val all = store.allItems()
            val counter = TaxonomyKey.Counter()
            val firstByKey = HashMap<String, Pair<Int?, String?>>()
            for (it in all) {
                val s = it.studio?.takeIf { s -> s.isNotBlank() } ?: continue
                counter.add(s)
                firstByKey.getOrPut(TaxonomyKey.key(s)) { it.studioTmdbId to it.studioLogoPath }
            }
            val entries = counter.entries().map { e ->
                val first = firstByKey[TaxonomyKey.key(e.name)]
                MetadataEntry(
                    name = e.name, count = e.count,
                    tmdbId = first?.first, logoPath = first?.second,
                    hasLogo = logoDownloader.hasLogo("studios", e.name),
                )
            }
            val sorted = if (sort == "name") entries.sortedBy { it.name.lowercase() } else entries.sortedByDescending { it.count }
            call.respond(sorted)
        }

        get("/networks") {
            val sort = call.request.queryParameters["sort"] ?: "count"
            val all = store.allItems().filter { it.kind == MediaKind.TV_SHOW }
            val counter = TaxonomyKey.Counter()
            val firstByKey = HashMap<String, Pair<Int?, String?>>()
            for (it in all) {
                val n = it.network?.takeIf { n -> n.isNotBlank() } ?: continue
                counter.add(n)
                firstByKey.getOrPut(TaxonomyKey.key(n)) { it.networkTmdbId to it.networkLogoPath }
            }
            val entries = counter.entries().map { e ->
                val first = firstByKey[TaxonomyKey.key(e.name)]
                MetadataEntry(
                    name = e.name, count = e.count,
                    tmdbId = first?.first, logoPath = first?.second,
                    hasLogo = logoDownloader.hasLogo("networks", e.name),
                )
            }
            val sorted = if (sort == "name") entries.sortedBy { it.name.lowercase() } else entries.sortedByDescending { it.count }
            call.respond(sorted)
        }

        // --- Studio artwork ---
        route("/studios") {
            post("/artwork/batch") {
                val all = store.allItems()
                val studios = all.mapNotNull { it.studio?.takeIf { s -> s.isNotBlank() }?.let { s ->
                    Triple(s, it.studioTmdbId, it.studioLogoPath)
                }}.distinctBy { it.first }
                val result = logoDownloader.batchFetchStudios(studios)
                call.respond(BatchLogoResult(result.fetched, result.skipped, result.failed))
            }
            route("/{name}") {
                get("/artwork") {
                    val name = call.parameters["name"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                    // DEB-5847 (FR-3/4) — `?w=` is the wall's own size, resized once and held on disk; a logo is
                    // content-addressed, so a day-long cache is safe and a change shows on the next ETag check.
                    val width = parseImageWidth(call.request.queryParameters["w"])
                    val sized = if (width != null && images != null) logoDownloader.existingLogoPath("studios", name)?.let { path ->
                        images.serveLogoFile(path, "admin-logo-studios-${name.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(120)}-$width", width)
                    } else null
                    if (sized != null) return@get call.respondCachedBytes(sized.first, ContentType.parse(sized.second))
                    val bytes = logoDownloader.serveLogo("studios", name)
                        ?: return@get call.respond(HttpStatusCode.NotFound)
                    call.respondCachedBytes(bytes, ContentType.Image.PNG)
                }
                post("/artwork") {
                    val name = call.parameters["name"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val all = store.allItems()
                    val item = all.firstOrNull { it.studio == name }
                    val cached = logoDownloader.hasLogo("studios", name)
                    if (cached) { call.respond(LogoFetchResult(ok = true, cached = true)); return@post }
                    val ok = logoDownloader.fetchStudioLogo(name, item?.studioTmdbId, item?.studioLogoPath)
                    call.respond(LogoFetchResult(ok = ok, cached = false, detail = if (!ok) "no logo available" else null))
                }
            }
        }

        // --- Network artwork ---
        route("/networks") {
            post("/artwork/batch") {
                val all = store.allItems().filter { it.kind == MediaKind.TV_SHOW }
                val networks = all.mapNotNull { it.network?.takeIf { n -> n.isNotBlank() }?.let { n ->
                    Pair(n, it.networkLogoPath)
                }}.distinctBy { it.first }
                val result = logoDownloader.batchFetchNetworks(networks)
                call.respond(BatchLogoResult(result.fetched, result.skipped, result.failed))
            }
            route("/{name}") {
                get("/artwork") {
                    val name = call.parameters["name"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                    // DEB-5847 (FR-3/4) — `?w=` is the wall's own size, resized once and held on disk; a logo is
                    // content-addressed, so a day-long cache is safe and a change shows on the next ETag check.
                    val width = parseImageWidth(call.request.queryParameters["w"])
                    val sized = if (width != null && images != null) logoDownloader.existingLogoPath("networks", name)?.let { path ->
                        images.serveLogoFile(path, "admin-logo-networks-${name.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(120)}-$width", width)
                    } else null
                    if (sized != null) return@get call.respondCachedBytes(sized.first, ContentType.parse(sized.second))
                    val bytes = logoDownloader.serveLogo("networks", name)
                        ?: return@get call.respond(HttpStatusCode.NotFound)
                    call.respondCachedBytes(bytes, ContentType.Image.PNG)
                }
                post("/artwork") {
                    val name = call.parameters["name"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val all = store.allItems().filter { it.kind == MediaKind.TV_SHOW }
                    val item = all.firstOrNull { it.network == name }
                    val cached = logoDownloader.hasLogo("networks", name)
                    if (cached) { call.respond(LogoFetchResult(ok = true, cached = true)); return@post }
                    val logoPath = item?.networkLogoPath
                    if (logoPath.isNullOrBlank()) {
                        call.respond(LogoFetchResult(ok = false, cached = false, detail = "no logo available for this network"))
                        return@post
                    }
                    val ok = logoDownloader.fetchNetworkLogo(name, logoPath)
                    call.respond(LogoFetchResult(ok = ok, cached = false, detail = if (!ok) "download failed" else null))
                }
            }
        }

        get("/genres") {
            val sort = call.request.queryParameters["sort"] ?: "count"
            // Phase 271 (FR-271-8) — one entry per genre ID, whatever language each title's names came
            // in, named in English (the admin's language, FR-271-3), with every label the catalog holds
            // beneath it. A hand-added genre keeps Phase 216's TaxonomyKey grouping, listed after.
            val idCounts = LinkedHashMap<Int, Int>()
            val nameTitles = HashMap<Pair<Int, String>, Int>()     // (id, key(stored name)) → titles
            val nameSpelling = HashMap<Pair<Int, String>, String>() // (id, key(stored name)) → as stored
            val handAdded = TaxonomyKey.Counter()
            for (item in store.allItems()) {
                for (r in GenreCatalog.refs(item)) {
                    if (r.id == null) { handAdded.add(r.name); continue }
                    idCounts[r.id] = (idCounts[r.id] ?: 0) + 1
                    val k = r.id to TaxonomyKey.key(r.name)
                    nameTitles[k] = (nameTitles[k] ?: 0) + 1
                    nameSpelling.getOrPut(k) { TaxonomyKey.display(r.name) }
                }
            }
            val tmdbEntries = idCounts.map { (id, count) ->
                val byLabel = LinkedHashMap<String, MutableList<String>>()
                for ((lang, label) in GenreCatalog.labelsOf(id)) byLabel.getOrPut(label) { mutableListOf() }.add(lang)
                // A name a title stores that the catalog has no language for (a list not fetched yet)
                // still shows, so the page never hides a spelling that is really in the library.
                for (key in nameTitles.keys) if (key.first == id && byLabel.keys.none { TaxonomyKey.key(it) == key.second }) {
                    byLabel.getOrPut(nameSpelling.getValue(key)) { mutableListOf() }
                }
                val labels = byLabel.map { (label, langs) ->
                    GenreLabelEntry(
                        label = label,
                        languages = langs.sortedWith(compareBy({ it != GenreCatalog.ENGLISH }, { it })),
                        titles = nameTitles[id to TaxonomyKey.key(label)] ?: 0,
                    )
                }.sortedWith(compareBy({ GenreCatalog.ENGLISH !in it.languages }, { -it.titles }, { it.label.lowercase() }))
                MetadataEntry(
                    name = GenreCatalog.label(id, GenreCatalog.ENGLISH) ?: labels.firstOrNull()?.label ?: "#$id",
                    count = count,
                    tmdbId = id,
                    labels = labels,
                )
            }
            val handEntries = handAdded.entries().map { MetadataEntry(name = it.name, count = it.count, handAdded = true) }
            fun List<MetadataEntry>.sorted() = if (sort == "name") sortedBy { it.name.lowercase() } else sortedByDescending { it.count }
            call.respond(tmdbEntries.sorted() + handEntries.sorted())
        }

        get("/tags") {
            val sort = call.request.queryParameters["sort"] ?: "count"
            val jsTagNames = tagStore.nameSet()
            val tagCounts = mutableMapOf<String, Int>()
            for (item in store.allItems()) {
                for (tag in item.tags) {
                    if (tag.isNotBlank()) tagCounts[tag] = (tagCounts[tag] ?: 0) + 1
                }
            }
            val allItems = store.allItems()
            val goneByTag = musicTags?.gone()?.groupingBy { it.first }?.eachCount().orEmpty()
            val jsTags = tagStore.all().map { jsTag ->
                // FR-4: a narrowed scope removes nothing; the card says how many items still carry the tag outside it.
                val outside = if (jsTag.scopes.isEmpty()) emptyList() else allItems.filter { jsTag.name in it.tags && !TagScope.applies(jsTag.scopes, TagScope.groupOf(it.kind)) }
                val musicOutside = musicTags?.outsideByGroup(jsTag.name, jsTag.scopes).orEmpty()   // DEB-3710: albums and songs under Music, books under Audiobooks
                // DEB-11491 (FR-4): live channels and stations count too, and fall outside a scope that leaves Live TV out.
                val channels = liveTv?.tagCount(jsTag.name) ?: 0
                val channelsOutside = liveTv?.outsideScope(jsTag.name, jsTag.scopes) ?: 0
                JsTagWithCount(
                    // DEB-3704 FR-9: the count includes albums and songs.
                    name = jsTag.name, color = jsTag.color, description = jsTag.description, count = (tagCounts[jsTag.name] ?: 0) + (musicTags?.count(jsTag.name) ?: 0) + channels,
                    scopes = jsTag.scopes, outsideScope = outside.size + musicOutside.values.sum() + channelsOutside,
                    outsideByKind = outsideByKind(outside) + musicOutside + (if (channelsOutside > 0) mapOf(TagScope.LIVETV to channelsOutside) else emptyMap()),
                    liveChannels = channels,
                    goneMusic = goneByTag[jsTag.name] ?: 0,
                )
            }.let { list -> if (sort == "name") list.sortedBy { it.name.lowercase() } else list.sortedByDescending { it.count } }
            val otherTags = tagCounts.filter { it.key !in jsTagNames }
                .map { (name, count) -> MetadataEntry(name = name, count = count) }
                .let { list -> if (sort == "name") list.sortedBy { it.name.lowercase() } else list.sortedByDescending { it.count } }
            call.respond(TagsResponse(jsTags = jsTags, otherTags = otherTags))
        }

        // Phase 98 — tracker registry CRUD at /api/metadata/trackers
        route("/trackers") {
            get {
                val trackers = configStore?.current?.trackers ?: emptyList()
                val snap = runCatching { seedingSnapshot.get() }.getOrNull()
                call.respond(trackers.map { t ->
                    val count = snap?.torrents?.count { tor ->
                        TrackerResolver.hostOf(tor.tracker.takeIf { u -> u.isNotBlank() } ?: "") in t.hosts
                    } ?: 0
                    TrackerWithStats(t.name, t.isPrivate, t.hosts, count)
                }.sortedByDescending { it.torrentCount })
            }
            post {
                val cs = configStore ?: return@post call.respond(HttpStatusCode.ServiceUnavailable)
                val req = call.receive<CreateTrackerRequest>()
                if (req.name.isBlank()) return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "name required"))
                val config = cs.current
                if (config.trackers.any { it.name == req.name }) return@post call.respond(HttpStatusCode.Conflict, mapOf("error" to "tracker '${req.name}' already exists"))
                val updated = config.copy(trackers = config.trackers + TrackerEntry(req.name, req.private, req.hosts))
                cs.update(updated)
                call.respond(HttpStatusCode.Created, TrackerWithStats(req.name, req.private, req.hosts, 0))
            }
            get("/unmapped") {
                val snap = seedingSnapshot.get()
                val trackers = configStore?.current?.trackers ?: emptyList()
                val groups = TrackerResolver.detectUnmappedGroups(snap.torrents, trackers)
                call.respond(groups)
            }
            route("/{name}") {
                put {
                    val cs = configStore ?: return@put call.respond(HttpStatusCode.ServiceUnavailable)
                    val name = call.parameters["name"] ?: return@put call.respond(HttpStatusCode.BadRequest)
                    val req = call.receive<UpdateTrackerRequest>()
                    val config = cs.current
                    val idx = config.trackers.indexOfFirst { it.name == name }
                    if (idx < 0) return@put call.respond(HttpStatusCode.NotFound)
                    val existing = config.trackers[idx]
                    val updated = existing.copy(
                        name = req.name ?: existing.name,
                        isPrivate = req.private ?: existing.isPrivate,
                        hosts = req.hosts ?: existing.hosts,
                    )
                    val newList = config.trackers.toMutableList().also { it[idx] = updated }
                    cs.update(config.copy(trackers = newList))
                    call.respond(TrackerWithStats(updated.name, updated.isPrivate, updated.hosts, 0))
                }
                delete {
                    val cs = configStore ?: return@delete call.respond(HttpStatusCode.ServiceUnavailable)
                    val name = call.parameters["name"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                    val config = cs.current
                    if (config.trackers.none { it.name == name }) return@delete call.respond(HttpStatusCode.NotFound)
                    cs.update(config.copy(trackers = config.trackers.filter { it.name != name }))
                    call.respond(HttpStatusCode.NoContent)
                }
            }
        }

        // Phase 155 — cascade-resolved certification -> normalized age 0-18. Keyed on the code
        // CertificationResolver.resolve() already produces (this install's cascade, not per-region raw
        // strings) — see the spec's Backend review addendum for why.
        route("/age-ratings") {
            get {
                call.respond(computeAgeRatings(store, configStore?.current))
            }
            post {
                val cs = configStore ?: return@post call.respond(HttpStatusCode.ServiceUnavailable)
                val req = call.receive<SetAgeRatingRequest>()
                if (req.code.isBlank()) return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "code required"))
                val age = req.age.coerceIn(0, 18)
                val config = cs.current
                // Bug fix (live report, 2026-08-14) — cs.update()'s write-to-disk result is now checked;
                // a failed persist (the ktoml age_rating_map bug above was exactly this) used to respond
                // success anyway, so the write-through pulse looked fine but nothing was actually saved.
                val ok = cs.update(config.copy(metadata = config.metadata.copy(ageRatingMap = config.metadata.ageRatingMap + (req.code to age))))
                if (ok) call.respond(AgeRatingRow(code = req.code, system = null, itemCount = 0, age = age))
                else call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "Couldn't save — check the server log"))
            }
            // FR-AGE1-3 "Suggest mappings" — fills every still-unmapped code from
            // CertificationResolver.AGE_SEED; never overwrites an operator's existing explicit choice.
            post("/suggest") {
                val cs = configStore ?: return@post call.respond(HttpStatusCode.ServiceUnavailable)
                val config = cs.current
                val seeded = CertificationResolver.AGE_SEED.filterKeys { it !in config.metadata.ageRatingMap }
                val ok = cs.update(config.copy(metadata = config.metadata.copy(ageRatingMap = config.metadata.ageRatingMap + seeded)))
                if (ok) call.respond(computeAgeRatings(store, cs.current))
                else call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "Couldn't save — check the server log"))
            }
        }
    }

    route("/tags") {
        get {
            call.respond(tagStore.all())
        }
        post {
            val req = call.receive<CreateTagRequest>()
            val scopes = TagScope.normalize(req.scopes)
                ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "unknown scope"))
            val tag = JsTag(name = req.name.trim(), color = req.color, description = req.description, scopes = scopes)
            if (tag.name.isBlank()) return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "name is required"))
            val ok = tagStore.create(tag)
            if (!ok) return@post call.respond(HttpStatusCode.Conflict, mapOf("error" to "tag '${tag.name}' already exists"))
            call.respond(HttpStatusCode.Created, tag)
        }
        route("/{name}") {
            patch {
                val name = call.parameters["name"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
                val req = call.receive<UpdateTagRequest>()
                val scopes = req.scopes?.let { TagScope.normalize(it) ?: return@patch call.respond(HttpStatusCode.BadRequest, mapOf("error" to "unknown scope")) }
                val ok = tagStore.update(name, req.color, req.description, scopes)
                if (!ok) return@patch call.respond(HttpStatusCode.NotFound)
                // DEB-3701 FR-4: narrowing a scope never touches an item. Nothing is written to the store here.
                call.respond(tagStore.get(name)!!)
            }
            // DEB-3701 FR-4 — the modal's line before a save: how many items carry the tag outside `scopes`
            // (omitted = the stored scope; `scopes=` empty = All).
            get("/outside-scope") {
                val name = call.parameters["name"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                val tag = tagStore.get(name) ?: return@get call.respond(HttpStatusCode.NotFound)
                val scopes = call.request.queryParameters["scopes"]?.let { raw ->
                    TagScope.normalize(raw.split(",").filter { it.isNotBlank() })
                        ?: return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "unknown scope"))
                } ?: tag.scopes
                val outside = itemsOutsideScope(store, name, scopes)
                val musicOutside = musicTags?.outsideByGroup(name, scopes).orEmpty()
                val channelsOutside = liveTv?.outsideScope(name, scopes) ?: 0   // DEB-11491 (FR-5): channels are counted in the modal's number
                call.respond(OutsideScopeResponse(outside.size + musicOutside.values.sum() + channelsOutside, outsideByKind(outside) + musicOutside + (if (channelsOutside > 0) mapOf(TagScope.LIVETV to channelsOutside) else emptyMap())))
            }
            // DEB-3701 FR-4 — *Remove from the n outside its scope*: the owner removing the tag by hand, from exactly
            // the items outside the stored scope. The one explicit removal besides the delete route above and the
            // item's own edit; `respectJsTags = false` as those do.
            post("/remove-outside-scope") {
                val name = call.parameters["name"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                val tag = tagStore.get(name) ?: return@post call.respond(HttpStatusCode.NotFound)
                val outside = itemsOutsideScope(store, name, tag.scopes)
                for (item in outside) store.updateOne(item.copy(tags = item.tags - name), respectJsTags = false)
                // DEB-3704 FR-4/FR-5 writer 3: the same removal, for albums and songs (and books, DEB-3710 FR-12).
                val musicRemoved = musicTags?.removeOutside(name, tag.scopes) ?: 0
                // DEB-11491 (FR-5): and from channels, in the record and in Jellyfin.
                val channelsRemoved = liveTv?.removeOutside(name, tag.scopes) ?: 0
                call.respond(RemoveOutsideScopeResponse(outside.size + musicRemoved + channelsRemoved))
            }
            // DEB-11055 (DEB-7162 FR-7) — how many albums and songs carrying `lidarr` Lidarr did not import. The one tag only.
            get("/not-imported") {
                val name = call.parameters["name"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                if (name != dev.jellystructure.music.MusicLidarrTags.TAG) return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "only the tag '${dev.jellystructure.music.MusicLidarrTags.TAG}' has this"))
                val n = lidarrTags?.notImported() ?: return@get call.respond(NotImportedResponse(readable = false))
                call.respond(NotImportedResponse(true, n.albums.size, n.songs.size))
            }
            // DEB-11055 (DEB-7162 FR-7) — *Remove from the ‹n› Lidarr did not import*: the owner's removal by hand, recomputed
            // here from a fresh Lidarr read (never the count shown). Writer 7; it also takes the ledger keys out.
            post("/remove-not-imported") {
                val name = call.parameters["name"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                if (name != dev.jellystructure.music.MusicLidarrTags.TAG) return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "only the tag '${dev.jellystructure.music.MusicLidarrTags.TAG}' has this"))
                val (albums, songs) = lidarrTags?.removeNotImported() ?: return@post call.respond(NotImportedResponse(readable = false))
                call.respond(NotImportedResponse(true, albums, songs))
            }
            delete {
                val name = call.parameters["name"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                val ok = tagStore.delete(name)
                if (!ok) return@delete call.respond(HttpStatusCode.NotFound)
                // Phase 199 (FR-199-7): strip immediately rather than leave it — once a name is gone
                // from `js_tags`, `preserveJsTags` no longer recognizes it as JS-owned, so the *next*
                // scan/re-pull to touch each item would silently drop it anyway, at a time depending on
                // that item's freshness tier. Stripping here now instead makes the deletion's effect on
                // items honest and immediate rather than a ticking, tier-dependent side effect.
                for (item in store.allItems()) {
                    if (name in item.tags) {
                        store.updateOne(item.copy(tags = item.tags - name), respectJsTags = false)
                    }
                }
                // DEB-3704 FR-5 writer 2: the tag goes from albums and songs too, and from books (DEB-3710, FR-12).
                musicTags?.strip(name)
                // DEB-11491 (FR-5): and from channels, in the record and, at once, in Jellyfin (the name is no longer defined, so the send is told it).
                liveTv?.stripTag(name)
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }
}
