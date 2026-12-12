package dev.jellystructure.seerr

import dev.jellystructure.OutboundHttp
import dev.jellystructure.arr.ArrPing
import dev.jellystructure.shared.tv.SeerrDiscoverEndpoint
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
private data class SeerrStatus(val version: String = "")

/**
 * R171 — one Seerr discover/search result (movie, tv, or person; person entries are filtered out by
 * the caller). Loosely typed since movie and tv results share this shape with different populated
 * fields (title vs name, releaseDate vs firstAirDate) and `ignoreUnknownKeys` tolerates the fields
 * unique to `PersonResult` (profilePath, knownFor, ...) that this DTO doesn't model.
 */
@Serializable
data class SeerrCatalogResult(
    val id: Int = 0,
    val mediaType: String = "",
    val title: String? = null,
    val name: String? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val overview: String? = null,
    val releaseDate: String? = null,
    val firstAirDate: String? = null,
    val voteAverage: Double? = null,
    val genreIds: List<Int> = emptyList(),
    val mediaInfo: SeerrMediaInfo? = null,
    /** Phase 274 — the vote floor (FR-274-3.5) needs the count, not only the average. */
    val voteCount: Int? = null,
    val originalLanguage: String? = null,
)

/**
 * `status`: 1=UNKNOWN 2=PENDING 3=PROCESSING 4=PARTIALLY_AVAILABLE 5=AVAILABLE **7**=DELETED.
 *
 * Corrected 2026-09-05 (Phase 186): this used to say `6=DELETED` — wrong. Probed live against
 * `GET /request?filter=deleted`: every row it returned had `media.status == 7`, not 6. No live example
 * of status 6 has been seen; nothing in this codebase branches on the literal value anyway (the
 * `else` arm of `statusFromMediaInfo` already covers it), but Phase 186's dead-request sweep does need
 * the correct number.
 *
 * [downloadStatus] — verified live (2026-07-05) against a real in-progress movie: Seerr's `Media`
 * entity proxies real byte-level progress straight from Radarr/Sonarr's own download-client queue
 * (`server/lib/downloadtracker.ts` `DownloadingItem`), even though it isn't in the public OpenAPI
 * docs. Empty while status=3/PROCESSING but nothing has actually been grabbed yet (still "in queue");
 * populated once a download is under way — this is what R171 called out as unavailable, but it exists.
 *
 * [id] — Seerr's own internal media row id (distinct from [tmdbId] and from a request's own `id`),
 * needed for `DELETE /media/{id}` (Phase 186 FR-186-6). [requests] — every request Seerr has ever
 * recorded against this title, verified live (2026-09-05) to be embedded on `GET /movie|tv/{tmdbId}`'s
 * own `mediaInfo` — no separate `GET /request?filter=...` page-through is needed to find "does a
 * declined/dead request exist for this specific tmdbId", which is exactly Phase 186's FR-186-2 rule 1.
 */
@Serializable
data class SeerrMediaInfo(
    val id: Int = 0,
    val status: Int = 0,
    val downloadStatus: List<SeerrDownloadItem> = emptyList(),
    val requests: List<SeerrRequestRef> = emptyList(),
)

/** Phase 186 — the bare shape of one request as embedded on `SeerrMediaInfo.requests`; see
 *  [SeerrRequestResult] for the full request-status docs (same `status` enum). */
@Serializable
data class SeerrRequestRef(val id: Int = 0, val status: Int = 0)

/** One item (a movie, or one episode of a series) actively tracked by the download client, as Seerr
 *  relays it. [size]/[sizeLeft] are bytes; `size - sizeLeft` over `size` is the real progress fraction. */
@Serializable
data class SeerrDownloadItem(
    val size: Long = 0,
    val sizeLeft: Long = 0,
    val status: String = "",
    val timeLeft: String? = null,
)

@Serializable
data class SeerrCatalogPage(
    val page: Int = 1,
    val totalPages: Int = 1,
    val totalResults: Int = 0,
    val results: List<SeerrCatalogResult> = emptyList(),
)

/**
 * `status`: 1=PENDING APPROVAL 2=APPROVED 3=DECLINED **5=COMPLETED**.
 *
 * Corrected 2026-09-05 (Phase 186): the doc only ever listed 1–3. Live data (`GET /request?filter=all`,
 * 219 real requests) showed status=5 on 140 of them — every one already `media.status == AVAILABLE`,
 * i.e. Seerr's own "this got fulfilled" terminal state. No live example of 4 (presumably FAILED) was
 * seen. This is a distinct enum from [SeerrMediaInfo.status] despite sharing some numbers — a request
 * being DECLINED (3) is not the same fact as a media row being PROCESSING (also 3).
 */
@Serializable
data class SeerrRequestResult(
    val id: Int = 0,
    val status: Int = 0,
    val type: String = "",
    val media: SeerrMediaInfo = SeerrMediaInfo(),
)

/** Phase 156 — just enough of Seerr's `User` to resolve a Jellyfin user's Seerr account id. */
@Serializable
data class SeerrUser(val id: Int = 0, val permissions: Int = 0)

/** FR-274-10a — `GET /service/radarr`: one row per Radarr Seerr knows, with the profile and folder it uses by default. */
@Serializable
data class SeerrRadarrServer(
    val id: Int = 0, val name: String = "", @SerialName("is4k") val is4k: Boolean = false, @SerialName("isDefault") val isDefault: Boolean = false,
    @SerialName("activeProfileId") val activeProfileId: Int? = null, @SerialName("activeDirectory") val activeDirectory: String? = null,
)

/** FR-274-10a — `GET /service/radarr/{id}`: that server's quality profiles and root folders, as Radarr names them. */
@Serializable
data class SeerrRadarrServerDetail(val server: SeerrRadarrServer = SeerrRadarrServer(), val profiles: List<SeerrProfile> = emptyList(), @SerialName("rootFolders") val rootFolders: List<SeerrRootFolder> = emptyList())

@Serializable
data class SeerrProfile(val id: Int = 0, val name: String = "")

@Serializable
data class SeerrRootFolder(val id: Int = 0, val path: String = "", @SerialName("freeSpace") val freeSpace: Long? = null)

@Serializable
data class SeerrGenre(val name: String = "", val id: Int? = null)  // Phase 271 — TMDB's genre id

@Serializable
data class SeerrCastMember(val id: Int = 0, val name: String = "", val character: String = "", val profilePath: String? = null)

@Serializable
data class SeerrCredits(val cast: List<SeerrCastMember> = emptyList())

/** `GET /person/{id}/combined_credits` — one movie/tv credit for that person. No `mediaInfo`/library-match
 *  field (verified live 2026-08-02 against `stream.example.net`); callers cross-reference `id` (TMDB id)
 *  against the local library themselves, same as [SeerrDiscoverService.acquisitionFor] does for Discover. */
@Serializable
data class SeerrPersonCredit(
    val id: Int = 0,
    val mediaType: String = "",
    val title: String? = null,
    val name: String? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val overview: String? = null,
    val releaseDate: String? = null,
    val firstAirDate: String? = null,
    val voteAverage: Double? = null,
    val genreIds: List<Int> = emptyList(),
)

@Serializable
data class SeerrPersonCombinedCredits(
    val cast: List<SeerrPersonCredit> = emptyList(),
    val crew: List<SeerrPersonCredit> = emptyList(),
)

/** `GET /movie/{id}` — full detail, one call gives genres/runtime/cast/mediaInfo together. */
@Serializable
data class SeerrMovieDetails(
    val id: Int = 0,
    val title: String = "",
    val overview: String? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val releaseDate: String? = null,
    val voteAverage: Double? = null,
    val runtime: Int? = null,
    val genres: List<SeerrGenre> = emptyList(),
    val credits: SeerrCredits = SeerrCredits(),
    val mediaInfo: SeerrMediaInfo? = null,
    // Phase 274 (dev review 3) — the franchise, the keywords the clusters read, the certifications R320 gates on.
    val voteCount: Int? = null,
    val keywords: List<SeerrKeyword> = emptyList(),
    val collection: SeerrCollectionRef? = null,
    val releases: SeerrReleases = SeerrReleases(),
)

@Serializable
data class SeerrKeyword(val id: Int = 0, val name: String = "")

@Serializable
data class SeerrCollectionRef(val id: Int = 0, val name: String = "")

@Serializable
data class SeerrReleases(val results: List<SeerrReleaseCountry> = emptyList())

@Serializable
data class SeerrReleaseCountry(
    @kotlinx.serialization.SerialName("iso_3166_1") val country: String = "",
    @kotlinx.serialization.SerialName("release_dates") val releaseDates: List<SeerrReleaseDate> = emptyList(),
)

@Serializable
data class SeerrReleaseDate(val certification: String? = null)

/** `GET /collection/{id}` — a franchise's films, for *the first film you don't have* (FR-274-4). */
@Serializable
data class SeerrCollection(val id: Int = 0, val name: String = "", val parts: List<SeerrCatalogResult> = emptyList())

/** `GET /blacklist` (Seerr's UI calls it the blocklist) — one entry. Only the fields 274 reads. */
@Serializable
data class SeerrBlacklistEntry(
    val tmdbId: Int = 0,
    val mediaType: String = "",
    val title: String? = null,
    val createdAt: String? = null,
    val user: SeerrBlacklistUser? = null,
)

@Serializable
data class SeerrBlacklistUser(val displayName: String? = null)

@Serializable
data class SeerrBlacklistPageInfo(val pages: Int = 0, val pageSize: Int = 0, val results: Int = 0, val page: Int = 1)

@Serializable
data class SeerrBlacklistPage(val pageInfo: SeerrBlacklistPageInfo = SeerrBlacklistPageInfo(), val results: List<SeerrBlacklistEntry> = emptyList())

/** `GET /tv/{id}` — TV's equivalent of [SeerrMovieDetails] (name/firstAirDate/episodeRunTime instead
 *  of title/releaseDate/runtime). */
@Serializable
data class SeerrTvDetails(
    val id: Int = 0,
    val name: String = "",
    val overview: String? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val firstAirDate: String? = null,
    val voteAverage: Double? = null,
    val episodeRunTime: List<Int> = emptyList(),
    val genres: List<SeerrGenre> = emptyList(),
    val credits: SeerrCredits = SeerrCredits(),
    val mediaInfo: SeerrMediaInfo? = null,
)

/**
 * Phase 136 — a tiny client for Jellyseerr/Overseerr (their API is identical for our purposes).
 * Mirrors [dev.jellystructure.arr.ArrClient]'s shape: same `X-Api-Key` header convention, same shared
 * [OutboundHttp] permit gate (Phase 90/129/134 — never a second unbounded Curl client), same
 * "temporary creds for the test flow, stored creds for the real call sites" pattern.
 *
 * R171 — discover/search/request methods against the documented Seerr API (verified against
 * `seerr-api.yml`, github.com/seerr-team/seerr — Jellyseerr's current upstream): plain GET calls, one
 * per configured [SeerrDiscoverEndpoint], `X-Api-Key` auth, JSON responses decoded straight into
 * [SeerrCatalogPage]/[SeerrRequestResult].
 */
class SeerrClient {
    private suspend fun httpGet(url: String, apiKey: String, block: io.ktor.client.request.HttpRequestBuilder.() -> Unit = {}): io.ktor.client.statement.HttpResponse =
        OutboundHttp.withPermit { http.get(url) { header("X-Api-Key", apiKey); block() } }
    private suspend fun httpPost(url: String, apiKey: String, block: io.ktor.client.request.HttpRequestBuilder.() -> Unit = {}): io.ktor.client.statement.HttpResponse =
        OutboundHttp.withPermit { http.post(url) { header("X-Api-Key", apiKey); block() } }

    private val http = OutboundHttp.client

    private fun base(url: String) = url.trimEnd('/') + "/api/v1"

    /** Reachability (`GET /status`, no auth) + key validity (`GET /auth/me`, `X-Api-Key`) in one probe. */
    suspend fun ping(url: String, apiKey: String): ArrPing = runCatching {
        val status: SeerrStatus = OutboundHttp.withPermit { http.get(base(url) + "/status") }.body()
        val me = httpGet(base(url) + "/auth/me", apiKey)
        if (me.status != HttpStatusCode.OK) return@runCatching ArrPing(false, "Reachable, but the API key was rejected")
        ArrPing(true, "Connected", status.version.ifBlank { null })
    }.getOrElse { e -> ArrPing(false, e.message ?: "Unknown error") }

    /** Path for one configured discover feed; `param` is the genre/studio/network id or ISO-639-1 code. */
    private fun discoverPath(endpoint: SeerrDiscoverEndpoint, param: String?): String = when (endpoint) {
        SeerrDiscoverEndpoint.MOVIES_POPULAR -> "/discover/movies"
        SeerrDiscoverEndpoint.MOVIES_GENRE -> "/discover/movies/genre/${param.orEmpty()}"
        // Bug fix: Seerr's language-discover route matches the ISO-639-1 code case-sensitively — an
        // uppercase code (e.g. "DA", easy to type by habit) silently returns zero results instead of
        // erroring, so the feed just looks empty. Verified live: /language/da -> 6443 results,
        // /language/DA -> 0. Lowercasing here guards every caller, not just the admin add-row UI.
        SeerrDiscoverEndpoint.MOVIES_LANGUAGE -> "/discover/movies/language/${param.orEmpty().lowercase()}"
        SeerrDiscoverEndpoint.MOVIES_STUDIO -> "/discover/movies/studio/${param.orEmpty()}"
        SeerrDiscoverEndpoint.MOVIES_UPCOMING -> "/discover/movies/upcoming"
        SeerrDiscoverEndpoint.TV_POPULAR -> "/discover/tv"
        SeerrDiscoverEndpoint.TV_GENRE -> "/discover/tv/genre/${param.orEmpty()}"
        SeerrDiscoverEndpoint.TV_LANGUAGE -> "/discover/tv/language/${param.orEmpty().lowercase()}"
        SeerrDiscoverEndpoint.TV_NETWORK -> "/discover/tv/network/${param.orEmpty()}"
        SeerrDiscoverEndpoint.TV_UPCOMING -> "/discover/tv/upcoming"
        SeerrDiscoverEndpoint.TRENDING -> "/discover/trending"
    }

    suspend fun discover(url: String, apiKey: String, endpoint: SeerrDiscoverEndpoint, param: String?, page: Int = 1): SeerrCatalogPage =
        runCatching {
            httpGet(base(url) + discoverPath(endpoint, param), apiKey) { parameter("page", page) }.body<SeerrCatalogPage>()
        }.getOrElse { SeerrCatalogPage() }

    suspend fun search(url: String, apiKey: String, query: String, page: Int = 1): SeerrCatalogPage? = runCatching {
        httpGet(base(url) + "/search", apiKey) {
            // Seerr's validator rejects a raw reserved character, `+` included, so the space goes out as %20 (R171 FR-3, DEB-8378).
            url { encodedParameters.append("query", query.encodeURLParameter()) }
            parameter("page", page)
        }.takeIf { it.status == HttpStatusCode.OK }?.body<SeerrCatalogPage>()
    }.getOrNull()   // null = Seerr refused or did not answer, which is not the same as an empty search (DEB-8378)

    suspend fun movieDetails(url: String, apiKey: String, tmdbId: Int): SeerrMovieDetails? = runCatching {
        httpGet(base(url) + "/movie/$tmdbId", apiKey).body<SeerrMovieDetails>()
    }.getOrNull()

    // ── Phase 274: what the household hasn't got yet ──

    /** `GET /movie/{id}/recommendations` and `/similar` — 20 a page, the edges of the suggestion graph (FR-274-3).
     *  Null when Seerr did not answer, so a build can tell *no edges* from *couldn't ask*. */
    suspend fun movieRecommendations(url: String, apiKey: String, tmdbId: Int, page: Int = 1): SeerrCatalogPage? = runCatching {
        httpGet(base(url) + "/movie/$tmdbId/recommendations", apiKey) { parameter("page", page) }.takeIf { it.status == HttpStatusCode.OK }?.body<SeerrCatalogPage>()
    }.getOrNull()

    suspend fun movieSimilar(url: String, apiKey: String, tmdbId: Int, page: Int = 1): SeerrCatalogPage? = runCatching {
        httpGet(base(url) + "/movie/$tmdbId/similar", apiKey) { parameter("page", page) }.takeIf { it.status == HttpStatusCode.OK }?.body<SeerrCatalogPage>()
    }.getOrNull()

    suspend fun collection(url: String, apiKey: String, collectionId: Int): SeerrCollection? = runCatching {
        httpGet(base(url) + "/collection/$collectionId", apiKey).takeIf { it.status == HttpStatusCode.OK }?.body<SeerrCollection>()
    }.getOrNull()

    /** Every blocklisted title, paged to the end (FR-274-3.3). Null when Seerr did not answer. */
    suspend fun blacklist(url: String, apiKey: String): List<SeerrBlacklistEntry>? = runCatching {
        val out = mutableListOf<SeerrBlacklistEntry>()
        var skip = 0
        while (true) {
            val page = httpGet(base(url) + "/blacklist", apiKey) { parameter("take", 50); parameter("skip", skip) }
                .takeIf { it.status == HttpStatusCode.OK }?.body<SeerrBlacklistPage>() ?: return@runCatching null
            out += page.results
            skip += page.results.size
            if (page.results.isEmpty() || skip >= page.pageInfo.results || page.pageInfo.page >= page.pageInfo.pages) break
        }
        out
    }.getOrNull()

    /** `POST /blacklist {tmdbId, mediaType, title}` as the key's user (the admin, Q1). True when Seerr has it
     *  afterwards — including when it already had it. Body verified against 3.4.1's validator (2026-09-28). */
    suspend fun addToBlacklist(url: String, apiKey: String, tmdbId: Int, mediaType: String, title: String): Boolean = runCatching {
        val payload = buildJsonObject { put("tmdbId", tmdbId); put("mediaType", mediaType); put("title", title) }
        val resp = httpPost(base(url) + "/blacklist", apiKey) { contentType(ContentType.Application.Json); setBody(payload.toString()) }
        resp.status.value in 200..299 || resp.status == HttpStatusCode.Conflict || resp.status == HttpStatusCode.PreconditionFailed
    }.getOrElse { false }

    suspend fun removeFromBlacklist(url: String, apiKey: String, tmdbId: Int): Boolean = runCatching {
        val resp = OutboundHttp.withPermit { http.delete(base(url) + "/blacklist/$tmdbId") { header("X-Api-Key", apiKey) } }
        resp.status.value in 200..299 || resp.status == HttpStatusCode.NotFound
    }.getOrElse { false }

    suspend fun tvDetails(url: String, apiKey: String, tmdbId: Int): SeerrTvDetails? = runCatching {
        httpGet(base(url) + "/tv/$tmdbId", apiKey).body<SeerrTvDetails>()
    }.getOrNull()

    /** R190 §C — deduped cast+crew credits for [personId]'s Seerr overflow row. Verified live
     *  2026-08-02 (`GET /person/{id}/combined_credits` exists and returns real TMDB-shaped credits). */
    suspend fun personCombinedCredits(url: String, apiKey: String, personId: Int): SeerrPersonCombinedCredits? = runCatching {
        httpGet(base(url) + "/person/$personId/combined_credits", apiKey).body<SeerrPersonCombinedCredits>()
    }.getOrNull()

    /**
     * `mediaType` is `"movie"` or `"tv"` (a tv request always asks for every season). Returns null on
     * failure (declined by permission, or Seerr unreachable) — the caller surfaces that as FAILED.
     *
     * Phase 139 — [profileId] (+ optional [tagIds]) steers which Radarr/Sonarr quality profile the
     * request lands on, e.g. a Nordic-scored profile for a Danish-dub pick. Both are Seerr's own
     * documented `POST /request` fields (verified against `seerr-api.yml`); omitted (null/empty) they
     * simply aren't sent, reproducing today's plain-request behaviour exactly.
     *
     * Phase 156 — [seerrUserId], when non-null, sends `X-API-User: <id>` alongside the usual
     * `X-Api-Key`, which Seerr's own auth middleware (`server/middleware/auth.ts` `checkUser`) resolves
     * to `req.user = <that user>` **directly** — not the request-body `userId` override this used to
     * send. Traced live (2026-08-02): the body-`userId` override only reassigns `requestedBy` and the
     * REQUEST-permission/quota checks; the auto-approve decision (`MediaRequest.ts:374`,
     * `user.hasPermission([AUTO_APPROVE, AUTO_APPROVE_MOVIE, MANAGE_REQUESTS])`) still reads the
     * *original* API-key-authenticated `user`, so every request auto-approved regardless of who it was
     * attributed to. `X-API-User` swaps `req.user` itself before any of that runs, so both attribution
     * and auto-approval genuinely become that person's — no separate low-privilege service account
     * needed, and the same shared `[seerr]` API key keeps working for every other call in this file.
     */
    suspend fun createRequest(
        url: String,
        apiKey: String,
        mediaType: String,
        tmdbId: Int,
        profileId: Int? = null,
        tagIds: List<Int> = emptyList(),
        seerrUserId: Int? = null,
        // FR-274-10a — the confirm dialog's server, folder and 4K flag; Seerr's own documented `POST /request` fields.
        serverId: Int? = null,
        rootFolder: String? = null,
        is4k: Boolean = false,
    ): SeerrRequestResult? =
        runCatching {
            val payload = buildJsonObject {
                put("mediaType", mediaType)
                put("mediaId", tmdbId)
                if (mediaType == "tv") put("seasons", "all")
                profileId?.let { put("profileId", it) }
                serverId?.let { put("serverId", it) }
                rootFolder?.takeIf { it.isNotBlank() }?.let { put("rootFolder", it) }
                if (is4k) put("is4k", true)
                if (tagIds.isNotEmpty()) put("tags", buildJsonArray { tagIds.forEach { add(it) } })
            }
            val resp = httpPost(base(url) + "/request", apiKey) {
                contentType(ContentType.Application.Json); setBody(payload.toString())
                seerrUserId?.let { header("X-API-User", it.toString()) }
            }
            if (resp.status == HttpStatusCode.Created || resp.status == HttpStatusCode.OK) resp.body<SeerrRequestResult>() else null
        }.getOrNull()

    /**
     * Phase 156 — resolves [jellyfinUserId] to its Seerr account id, provisioning one via Jellyfin
     * import if it doesn't exist yet (never requires the viewer to log into Seerr's own web UI). Tries
     * the direct lookup first since import only returns *newly created* users — a second call for an
     * already-linked account would come back empty, not the existing user. Requires the configured API
     * key's account to hold `MANAGE_USERS` (for the import) and `MANAGE_USERS`/`MANAGE_REQUESTS` (for
     * [createRequest] to accept a `userId` on someone else's behalf). Returns null on any failure —
     * callers fall back to an unattributed request rather than blocking on this.
     */
    /** FR-274-10a — Seerr's Radarr servers, then one server's profiles and folders. Null when Seerr does not answer. */
    suspend fun radarrServers(url: String, apiKey: String): List<SeerrRadarrServer>? = runCatching {
        val r = httpGet(base(url) + "/service/radarr", apiKey)
        if (r.status == HttpStatusCode.OK) r.body<List<SeerrRadarrServer>>() else null
    }.getOrNull()

    suspend fun radarrServer(url: String, apiKey: String, id: Int): SeerrRadarrServerDetail? = runCatching {
        val r = httpGet(base(url) + "/service/radarr/$id", apiKey)
        if (r.status == HttpStatusCode.OK) r.body<SeerrRadarrServerDetail>() else null
    }.getOrNull()

    /** FR-274-10a — a Seerr user's permission bits (`GET /user/{id}`); null when Seerr does not answer. */
    suspend fun userPermissions(url: String, apiKey: String, seerrUserId: Int): Int? = runCatching {
        val r = httpGet(base(url) + "/user/$seerrUserId", apiKey)
        if (r.status == HttpStatusCode.OK) r.body<SeerrUser>().permissions else null
    }.getOrNull()

    suspend fun resolveUserId(url: String, apiKey: String, jellyfinUserId: String): Int? = runCatching {
        val existing = httpGet(base(url) + "/user/jellyfin/$jellyfinUserId", apiKey)
        if (existing.status == HttpStatusCode.OK) return@runCatching existing.body<SeerrUser>().id
        val payload = buildJsonObject { put("jellyfinUserIds", buildJsonArray { add(jellyfinUserId) }) }
        val imported = httpPost(base(url) + "/user/import-from-jellyfin", apiKey) {
            contentType(ContentType.Application.Json); setBody(payload.toString())
        }
        if (imported.status == HttpStatusCode.Created) imported.body<List<SeerrUser>>().firstOrNull()?.id else null
    }.getOrNull()

    /**
     * Phase 186 (FR-186-6) — the three writes the manual cleanup this phase replaces needed by hand.
     * All three verified live (2026-09-05) against nonexistent ids, since exercising them for real
     * would touch this house's actual requests: each returns Seerr's own `{"message":"Request not
     * found."}` shape (distinct from a route-not-found 404) rather than a routing miss, confirming the
     * method + path are real. `DELETE /media/{id}` is idempotent-ish — even a nonexistent id answered
     * `204` — so its success here means "the call went through", not "a row was necessarily removed".
     */
    /** 282 (FR-282-2) — Seerr 3.5.0 answers 409 for a request that is not pending; that is a [SeerrDecline.Refused],
     *  told apart from a [SeerrDecline.Failed] call. A thrown call or timeout is a failure. */
    suspend fun declineRequest(url: String, apiKey: String, requestId: Int): SeerrDecline = runCatching {
        val resp = httpPost(base(url) + "/request/$requestId/decline", apiKey)
        val body = if (resp.status.value == 409) runCatching { resp.bodyAsText() }.getOrNull() else null
        declineOutcome(resp.status.value, body)
    }.getOrElse { SeerrDecline.Failed(it.message ?: it::class.simpleName ?: "error") }

    suspend fun deleteRequest(url: String, apiKey: String, requestId: Int): Boolean = runCatching {
        val resp = OutboundHttp.withPermit { http.delete(base(url) + "/request/$requestId") { header("X-Api-Key", apiKey) } }
        resp.status == HttpStatusCode.OK || resp.status == HttpStatusCode.NoContent
    }.getOrElse { false }

    suspend fun deleteMedia(url: String, apiKey: String, mediaId: Int): Boolean = runCatching {
        val resp = OutboundHttp.withPermit { http.delete(base(url) + "/media/$mediaId") { header("X-Api-Key", apiKey) } }
        resp.status == HttpStatusCode.OK || resp.status == HttpStatusCode.NoContent
    }.getOrElse { false }
}
