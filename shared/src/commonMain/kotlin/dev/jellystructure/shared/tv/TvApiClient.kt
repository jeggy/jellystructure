package dev.jellystructure.shared.tv

import io.ktor.client.*
import io.ktor.client.plugins.*
import io.ktor.client.plugins.websocket.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.websocket.*
import kotlinx.coroutines.launch
import dev.jellystructure.shared.RaviloHeaders
import dev.jellystructure.shared.raviloVersion
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

// R146: ids per /api/tv/playstate request. 100 × ~33 chars ≈ 3.3 KB — well under the Ktor CIO
// 8192-char request-line limit, so even a 261-episode series never 400s the play-state lookup.
private const val PLAYSTATE_ID_BATCH = 100

/**
 * Ktor-based client for the jellystructure `/api/tv/` control plane.
 *
 * The caller supplies a pre-configured [HttpClient] (engine choice is platform-specific;
 * no ContentNegotiation plugin is required — this client handles serialization internally
 * via the [json] instance). [deviceToken] is called per request and may return null before
 * the device has been paired.
 *
 * R210 — [wsClient] is a separate [HttpClient] used only by [connectEvents]'s WebSocket upgrade;
 * every other method still goes through [client]. Defaults to [client] (a single-engine setup,
 * e.g. wasmJs/Tizen's `ktor-client-js`, which supports both plain REST and WebSockets fine) —
 * Android is the only platform that passes a different one, routing REST calls off CIO to work
 * around a live client-side CIO connect bug ([[bug-ravilo-tv-cio-connect-timeout]]) while keeping
 * CIO for the WebSocket (the Android engine has no WS support at all).
 */
/** R293 (FR-R293-6) — the header the previous sockets' ends travel in; phase 256 reads it. */
const val EVENTS_PREV_HEADER = "X-Ravilo-Events-Prev"

/**
 * R372 (FR-R372-11, amendment 2026-10-12) — one request as plain data, for the one caller that cannot use Ktor: a
 * browser tab that is going away has to issue its stop inside the unload event itself, through
 * `fetch(…, { keepalive: true })`, because a request left in flight is aborted with the page. The headers are the ones
 * [TvApiClient] sends on every other call, the device token among them — nothing rides the query string.
 */
class PlainPost(val url: String, val headers: Map<String, String>, val body: String)

/**
 * R372 (FR-R372-11) — the headers `TvApiClient.auth()` would have set, as plain data: JSON, R252's two identity
 * headers, and the device token as a `Bearer` in `Authorization` (absent before the device is paired, exactly as
 * [TvApiClient.auth] leaves it out). The token is never a query parameter here, so there is nothing a proxy or an
 * access log could keep.
 */
internal fun plainPostHeaders(version: String, platform: String, token: String?): Map<String, String> = buildMap {
    put(HttpHeaders.ContentType, ContentType.Application.Json.toString())
    put(RaviloHeaders.VERSION, version)
    put(RaviloHeaders.PLATFORM, platform)
    token?.takeIf { it.isNotBlank() }?.let { put(HttpHeaders.Authorization, "Bearer $it") }
}

/**
 * R252 (FR-R252-2) — the headers that say who is asking, as plain data: the build, the platform, and (DEB-9863, FR-68) the language the
 * app is drawn in when it has one of its own. A null or blank [language] sends no language header, which is every app that draws the
 * viewer's server-side `uiLanguage`.
 */
internal fun identityHeaders(version: String, platform: String, language: String?): Map<String, String> = buildMap {
    put(RaviloHeaders.VERSION, version)
    put(RaviloHeaders.PLATFORM, platform)
    language?.trim()?.takeIf { it.isNotEmpty() }?.let { put(RaviloHeaders.LANGUAGE, it) }
}

class TvApiClient(
    client: HttpClient,
    val baseUrl: String,
    private val deviceToken: () -> String?,
    private val wsClient: HttpClient = client,
    private val json: Json = RaviloWireJson,   // R318 — unknown enum values fall back, never fail the payload
    // R252 (FR-R252-2) — which kind of client this is, stated on every request: tv · phone · web ·
    // tizen · cast. Each entry point passes its own; the version is never passed (see identify()).
    val platform: String = "unknown",
    // DEB-9863 (DEB-4654, FR-68) — the language this app is drawn in, read at each request, for an app whose language is its own and
    // not the viewer's server-side one. Null (every app but the Samsung one) sends nothing.
    private val appLanguage: () -> String? = { null },
) {
    /** R305 — every REST call goes through here, detached from its caller's job (see [DetachedHttp]). */
    private val client = DetachedHttp(client)
    private val rawClient = client

    /**
     * DEB-8770 (FR-R266-4a) — this same client, its requests carrying [token]'s answer instead of the active profile's. A play is
     * given one of these when it opens, so its start, progress, stop (with its retries), played mark and QoE post all go out under
     * the viewer it was opened for, whichever profile is active when each is sent.
     */
    fun withDeviceToken(token: () -> String?): TvApiClient = TvApiClient(rawClient, baseUrl, token, wsClient, json, platform, appLanguage)

    // ─── Login (no auth) ─────────────────────────────────────────────────────

    /** Phase 141/R175 — proxied username/password sign-in: jellystructure authenticates against
     *  Jellyfin server-side and mints a device token bound to the returned user. Throws
     *  [TvApiError.Http] on failure (401 = invalid credentials; 503 = Jellyfin not configured). */
    suspend fun login(username: String, password: String, deviceId: String, deviceName: String? = null): PairResult {
        val r = client.post("$baseUrl/api/tv/login") {
            identify()
            jsonBody(json.encodeToString(TvLoginRequest(username, password, deviceId, deviceName)))
        }
        r.assertSuccess()
        return json.decodeFromString<PairResult>(r.bodyAsText())
    }

    // ─── A TV signs in from another device (DEB-2233, FR-2) — both routes are open, no token ─────────────────────────

    /** `POST /api/tv/signin/code` — a code for this TV to show. [TvSignInCodeResponse.available] is false when the server cannot sign a TV
     *  in this way; throws [TvApiError.Http] (429 when minting too often) otherwise. */
    suspend fun signInCode(deviceId: String, deviceName: String?): TvSignInCodeResponse {
        val r = client.post("$baseUrl/api/tv/signin/code") {
            identify()
            jsonBody(json.encodeToString(TvSignInCodeRequest.serializer(), TvSignInCodeRequest(deviceId, deviceName, platform)))
        }
        r.assertSuccess()
        return json.decodeFromString<TvSignInCodeResponse>(r.bodyAsText())
    }

    /** `POST /api/tv/signin/poll` — 200 is the sign-in, 202 is still waiting (or being approved), 401 is a code that is no longer any good. */
    suspend fun signInPoll(code: String, secret: String): TvSignInPoll {
        val r = client.post("$baseUrl/api/tv/signin/poll") {
            identify()
            jsonBody(json.encodeToString(TvSignInPollRequest.serializer(), TvSignInPollRequest(code, secret)))
        }
        return when (r.status.value) {
            200 -> TvSignInPoll.Done(json.decodeFromString<PairResult>(r.bodyAsText()))
            202 -> json.decodeFromString<TvSignInPollWaiting>(r.bodyAsText())
                .let { TvSignInPoll.Waiting(it.state == "approving", it.approverName) }
            401 -> TvSignInPoll.Invalid
            else -> { r.assertSuccess(); throw TvApiError.Http(r.status.value, r.bodyAsText()) }
        }
    }

    /**
     * DEB-5851 (FR-2) — the `version` field of `GET /api/health` (public, no token), or null when the server cannot be
     * asked or says nothing. A failed read is null, never an error: the update notice keeps its last answer.
     */
    suspend fun serverVersion(): String? = runCatching {
        val r = client.get("$baseUrl/api/health") { identify() }
        r.assertSuccess()
        json.parseToJsonElement(r.bodyAsText()).jsonObject["version"]?.jsonPrimitive?.content?.trim()?.ifBlank { null }
    }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else null }

    /**
     * DEB-8494 (FR-12) — the `features` of `GET /api/health` (public, no token): what the server announces it can do. A server older than
     * the field, a failed read and a body that is not ours are all `emptySet()`, so a feature is on only when the server said so.
     */
    suspend fun serverFeatures(): Set<String> = runCatching {
        val r = client.get("$baseUrl/api/health") { identify() }
        r.assertSuccess()
        json.parseToJsonElement(r.bodyAsText()).jsonObject["features"]?.jsonArray?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }?.toSet().orEmpty()
    }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else emptySet() }

    /**
     * DEB-5850 (FR-7) — is there a server here: `GET /api/health` answers 200 with `"status":"ok"` in its JSON body, as the Samsung app's own setup checks
     * (`ScreenSetup.kt`). Anything else — no answer, a refusal, a page that is not ours — is false, and says nothing about why (R280).
     */
    suspend fun healthOk(): Boolean = runCatching {
        val r = client.get("$baseUrl/api/health") { identify() }
        r.status.value == 200 && json.parseToJsonElement(r.bodyAsText()).jsonObject["status"]?.jsonPrimitive?.content == "ok"
    }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else false }

    // ─── Single sign-on (DEB-2233, FR-8, FR-9, FR-11) — all three are open, no token ─────────────────────────────────

    /** `GET /api/tv/login/providers` — the names to show as *Sign in with ‹name›*. `[]` when there is none; a failed read is also `[]`,
     *  because the button is an offer and a sign-in screen that cannot ask for it looks exactly as it does today. */
    suspend fun ssoProviders(): List<String> = ssoSignIn().providers

    /** DEB-6523 (FR-2, FR-5) — the same read, with `passwordSignIn`. A failed read is `[]` and `true`: the setting is unknown, so the form is drawn as today. */
    suspend fun ssoSignIn(): SsoProviders = runCatching {
        val r = client.get("$baseUrl/api/tv/login/providers") { identify() }
        r.assertSuccess()
        json.decodeFromString<SsoProviders>(r.bodyAsText())
    }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else SsoProviders(emptyList(), passwordSignIn = true) }

    /** `POST /api/tv/login/sso/start`. 503 [TvApiError.Http] is the misconfiguration case (the button is hidden), 429 too many starts. */
    suspend fun ssoStart(provider: String, deviceId: String, deviceName: String?, returnTo: String): SsoStartResponse {
        val r = client.post("$baseUrl/api/tv/login/sso/start") {
            identify()
            jsonBody(json.encodeToString(SsoStartRequest.serializer(), SsoStartRequest(provider, deviceId, deviceName, platform, returnTo)))
        }
        r.assertSuccess()
        return json.decodeFromString<SsoStartResponse>(r.bodyAsText())
    }

    /** `POST /api/tv/login/sso/claim` — 200 is the sign-in; 401 (single use, wrong secret or hand-off, expired) throws [TvApiError.Http]. */
    suspend fun ssoClaim(attemptId: String, secret: String, handoff: String): PairResult {
        val r = client.post("$baseUrl/api/tv/login/sso/claim") {
            identify()
            jsonBody(json.encodeToString(SsoClaimRequest.serializer(), SsoClaimRequest(attemptId, secret, handoff)))
        }
        r.assertSuccess()
        return json.decodeFromString<PairResult>(r.bodyAsText())
    }

    // ─── Signing a TV in from this device (DEB-2233, FR-3, FR-6) — both routes take this device's own token ───────────

    /** `GET /api/tv/signin/preview?code=` — the TV's name. Throws [TvApiError.Http] (404 for an unknown or expired code). */
    suspend fun signInPreview(code: String): TvSignInPreview {
        val r = client.get("$baseUrl/api/tv/signin/preview") { auth(); parameter("code", code) }
        r.assertSuccess()
        return json.decodeFromString<TvSignInPreview>(r.bodyAsText())
    }

    /** `POST /api/tv/signin/approve` — signs the TV in as this device's own viewer. 204 returns; 404 (expired), 409 (used),
     *  503 (unavailable) and 429 throw [TvApiError.Http]. */
    suspend fun signInApprove(code: String) {
        val r = client.post("$baseUrl/api/tv/signin/approve") {
            auth()
            jsonBody(json.encodeToString(TvSignInApproveRequest.serializer(), TvSignInApproveRequest(code)))
        }
        r.assertSuccess()
    }

    /** `POST /api/tv/signin/cancel` (DEB-5776) — the viewer left the confirm screen: the TV's screen goes back to its plain code. 204 whatever the code is. */
    suspend fun signInCancel(code: String) {
        val r = client.post("$baseUrl/api/tv/signin/cancel") {
            auth()
            jsonBody(json.encodeToString(TvSignInApproveRequest.serializer(), TvSignInApproveRequest(code)))
        }
        r.assertSuccess()
    }

    // ─── Feed ────────────────────────────────────────────────────────────────

    suspend fun getHome(): HomeFeed {
        val r = client.get("$baseUrl/api/tv/home") { auth() }
        r.assertSuccess()
        return json.decodeFromString<HomeFeed>(r.bodyAsText())
    }

    suspend fun getChannel(id: String): HomeFeed {
        val r = client.get("$baseUrl/api/tv/channel/$id") { auth() }
        r.assertSuccess()
        return json.decodeFromString<HomeFeed>(r.bodyAsText())
    }

    /** R187 fix — just the channel id->name list, for the seeded-browse page's Channel facet when it's
     *  opened from an entry point (e.g. the Movies/Series tab) that never loaded a full [HomeFeed]. */
    suspend fun getChannels(): List<Channel> {
        val r = client.get("$baseUrl/api/tv/channels") { auth() }
        r.assertSuccess()
        return json.decodeFromString<List<Channel>>(r.bodyAsText())
    }

    // ─── Browse + search ─────────────────────────────────────────────────────

    // R118: pageSize null ⇒ server returns the full filtered set (no 40-item cap).
    // Phase 216 (FR-216-7) / R243 (FR-R243-5) — [studios] and [networks] are the two repeated query
    // parameters the server has accepted since R187 but this client never sent, so a studio or network
    // seed had no way through the shared client at all. Genres already passed.
    suspend fun browse(
        kind: String? = null,
        genre: String? = null,
        page: Int = 1,
        pageSize: Int? = null,
        studios: List<String> = emptyList(),
        networks: List<String> = emptyList(),
    ): SearchResults {
        val r = client.get("$baseUrl/api/tv/browse") {
            auth()
            if (kind != null) parameter("kind", kind)
            if (genre != null) parameter("genre", genre)
            studios.forEach { parameter("studio", it) }
            networks.forEach { parameter("network", it) }
            parameter("page", page)
            if (pageSize != null) parameter("pageSize", pageSize)
        }
        r.assertSuccess()
        return json.decodeFromString<SearchResults>(r.bodyAsText())
    }

    suspend fun search(query: String): SearchResults {
        val r = client.get("$baseUrl/api/tv/search") {
            auth()
            parameter("q", query)
        }
        r.assertSuccess()
        return json.decodeFromString<SearchResults>(r.bodyAsText())
    }

    // ─── Recent searches, kept on the account (DEB-5842, FR-10) ──────────────────────────────

    /** The viewer's last ten searches, newest first. Throws on a failure and on an answer that does not decode (an old server
     *  answers an absent `/api` route with `200 text/html`); the caller reads either as an empty list (FR-7). */
    suspend fun recentSearches(): RecentSearches {
        val r = client.get("$baseUrl/api/tv/search/recent") { auth() }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** Records [query] for the viewer and answers the updated list. The query goes in the body, never in a URL (FR-11). */
    suspend fun recordRecentSearch(query: String): RecentSearches {
        val r = client.post("$baseUrl/api/tv/search/recent") { auth(); jsonBody("""{"query":${query.jsonStr()}}""") }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** Empties the viewer's list on the server, so every device of the profile shows none next time. Throws on a failure. */
    suspend fun clearRecentSearches(): RecentSearches {
        val r = client.delete("$baseUrl/api/tv/search/recent") { auth() }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    suspend fun getFacets(kind: String? = null): BrowseFacets {
        val r = client.get("$baseUrl/api/tv/facets") {
            auth()
            if (kind != null) parameter("kind", kind)
        }
        r.assertSuccess()
        return json.decodeFromString<BrowseFacets>(r.bodyAsText())
    }

    /** R310 (FR-R310-3) — which Discover walls hold anything for this viewer. `null` when the server has
     *  no such route (an older backend answers 404) or the call fails: the caller then shows every wall. */
    suspend fun getFacetsSummary(): FacetsSummary? {
        val r = client.get("$baseUrl/api/tv/facets/summary") { auth() }
        if (!r.status.isSuccess()) return null
        return json.decodeFromString<FacetsSummary>(r.bodyAsText())
    }

    /** R187 — resolves a "→ See all" seed ([Row.seedQuery]/[Row.seedMediaKind]) to the FULL matching
     *  set as [BrowseCard]s; the caller computes every facet's counts/filtering/sort reactively from
     *  this one response — see [SeededBrowseResponse]'s doc comment for why no further round trip. */
    suspend fun browseSeeded(query: ConditionGroup?, mediaKind: String? = null): SeededBrowseResponse {
        val r = client.post("$baseUrl/api/tv/browse/seeded") {
            auth()
            jsonBody(json.encodeToString(SeededBrowseRequest(query, mediaKind)))
        }
        r.assertSuccess()
        return json.decodeFromString<SeededBrowseResponse>(r.bodyAsText())
    }

    /** R190 §C — the person-browse page's Seerr overflow row: requestable titles featuring this person
     *  not already in the library, capped at 12 server-side. Empty (never an error) with Seerr off. */
    suspend fun getPersonOverflow(personTmdbId: Int): List<DiscoverEntry> {
        val r = client.get("$baseUrl/api/tv/browse/person/$personTmdbId/seerr-overflow") { auth() }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** DEB-8694 (DEB-8652 FR-3) — who a person is: the profile route's answer, or null on `404` (an older server, or nothing known). */
    suspend fun personProfile(personTmdbId: Int): PersonProfile? {
        val r = client.get("$baseUrl/api/tv/browse/person/$personTmdbId/profile") { auth() }
        if (r.status == HttpStatusCode.NotFound) return null
        r.assertSuccess()
        return json.decodeFromString<PersonProfile>(r.bodyAsText())
    }

    /** R187 (§G-4) — Continue Watching's own "→ See all": not seed-representable (a live Jellyfin join,
     *  not a catalog filter), so its own endpoint, plain [MediaCard]s (no facet bar on that page).
     *  R219 (FR-R219-6) — [channelId], when set, mirrors the originating row's own configured scope
     *  (server-decided; the client just forwards the id it's already standing in — see
     *  HomeFeedService.continueWatchingAll's doc comment for the exact rule). */
    /** R318 (FR-R318-2b) — the Recommended row's *See all*: the viewer's still-eligible list (Phase 269),
     *  in its own order, as browse cards. [channelId] keeps it to that channel's titles, as the row is. */
    suspend fun recommendations(channelId: String? = null): SeededBrowseResponse {
        val url = if (channelId != null) "$baseUrl/api/tv/recommendations?channel=$channelId" else "$baseUrl/api/tv/recommendations"
        val r = client.get(url) { auth() }
        r.assertSuccess()
        return json.decodeFromString<SeededBrowseResponse>(r.bodyAsText())
    }

    suspend fun continueAll(channelId: String? = null): List<MediaCard> {
        val url = if (channelId != null) "$baseUrl/api/tv/continue/all?channel=$channelId" else "$baseUrl/api/tv/continue/all"
        val r = client.get(url) { auth() }
        r.assertSuccess()
        return json.decodeFromString<List<MediaCard>>(r.bodyAsText())
    }

    // ─── Detail ──────────────────────────────────────────────────────────────

    suspend fun getMovie(id: String): MovieDetail {
        val r = client.get("$baseUrl/api/tv/movie/$id") { auth() }
        r.assertSuccess()
        return json.decodeFromString<MovieDetail>(r.bodyAsText())
    }

    /**
     * DEB-4070 (DEB-3995 FR-4) — `GET /api/tv/download/options`: what this phone may download of one title. A viewer the operator
     * switched off gets `403` ([TvApiError.Http]); a title that is not there, `404`.
     */
    suspend fun getDownloadOptions(itemId: String, mediaSourceId: String? = null): DownloadOptions {
        val r = client.get("$baseUrl/api/tv/download/options") {
            auth()
            parameter("item_id", itemId)
            if (mediaSourceId != null) parameter("media_source_id", mediaSourceId)
        }
        r.assertSuccess()
        return json.decodeFromString<DownloadOptions>(r.bodyAsText())
    }

    /**
     * DEB-4070 (FR-4, FR-6) — `POST /api/tv/download/start`: a ticket for one title at one quality. Never a play. A paused or
     * expired download calls this again for a fresh URL; a smaller copy passes `from_segment`. `503` is the server's "waiting"
     * answer ([TvApiError.Http.retryAfterSeconds] carries its `Retry-After`).
     */
    suspend fun startDownload(request: DownloadStartRequest): DownloadTicket {
        val r = client.post("$baseUrl/api/tv/download/start") {
            auth()
            jsonBody(json.encodeToString(DownloadStartRequest.serializer(), request))
        }
        r.assertSuccess()
        return json.decodeFromString<DownloadTicket>(r.bodyAsText())
    }

    /**
     * DEB-4072 (DEB-3995 FR-13) — the body of the page route that lists a downloaded title, **verbatim**: a film's `GET /api/tv/movie/{id}`,
     * an episode's `GET /api/tv/series/{seriesId}`. The phone saves it beside the media and never merges or edits it. A title the server no
     * longer offers this viewer answers 404 or 403 ([TvApiError.Http]).
     */
    suspend fun getTitleJson(kind: String, itemId: String, seriesId: String?): String {
        val path = if (kind == "episode" && seriesId != null) "series/$seriesId" else "movie/$itemId"
        val r = client.get("$baseUrl/api/tv/$path") { auth() }
        r.assertSuccess()
        return r.bodyAsText()
    }

    suspend fun getSeries(id: String): SeriesDetail {
        val r = client.get("$baseUrl/api/tv/series/$id") { auth() }
        r.assertSuccess()
        return json.decodeFromString<SeriesDetail>(r.bodyAsText())
    }

    /**
     * R83: fetch per-user play-state for a batch of Jellyfin ids.
     * R146: chunk the ids so a long series (e.g. 261 episodes ≈ 8.6 KB of ids) never blows past the
     * Ktor CIO 8192-char request-line limit, which silently 400'd the whole request and left every
     * episode looking unwatched. Each chunk is a separate request; results are merged. A failed chunk is
     * skipped (its items render unwatched) rather than failing the whole lookup.
     */
    suspend fun getPlaystate(ids: List<String>): Map<String, CardPlayState> {
        if (ids.isEmpty()) return emptyMap()
        val out = mutableMapOf<String, CardPlayState>()
        for (chunk in ids.chunked(PLAYSTATE_ID_BATCH)) {
            val r = runCatching {
                client.get("$baseUrl/api/tv/playstate") { auth(); parameter("ids", chunk.joinToString(",")) }
            }.getOrNull() ?: continue
            if (!r.status.isSuccess()) continue
            runCatching { json.decodeFromString<Map<String, CardPlayState>>(r.bodyAsText()) }
                .getOrNull()?.let { out.putAll(it) }
        }
        return out
    }

    /**
     * DEB-4072 (DEB-3995 FR-15) — [getPlaystate] that **throws** on any failure instead of skipping the chunk. The offline outbox compares the
     * server's play state with the one the phone knew; a chunk that silently went missing would read as "never played" and could send a queued
     * write over a later play, or drop one wrongly. A title the server holds no user data for is simply absent from the map (never played).
     */
    suspend fun getPlaystateStrict(ids: List<String>): Map<String, CardPlayState> {
        val out = mutableMapOf<String, CardPlayState>()
        for (chunk in ids.chunked(PLAYSTATE_ID_BATCH)) {
            val r = client.get("$baseUrl/api/tv/playstate") { auth(); parameter("ids", chunk.joinToString(",")) }
            r.assertSuccess()
            out.putAll(json.decodeFromString<Map<String, CardPlayState>>(r.bodyAsText()))
        }
        return out
    }

    // ─── Playback ────────────────────────────────────────────────────────────

    /** [nightSound] — DEB-10059 (FR-4): the Android TV's Night sound switch; every other caller leaves it false and the body is today's. */
    suspend fun startPlayback(itemId: String, capabilities: ClientCapabilities, startPositionMs: Long? = null, audioLanguage: String? = null, audioVariant: String? = null, shuffle: Boolean = false, startOver: Boolean = false, nightSound: Boolean = false): StreamTicket {
        val r = client.post("$baseUrl/api/tv/playback/start") {
            auth()
            jsonBody(json.encodeToString(PlaybackStartRequest(itemId, capabilities, startPositionMs, audioLanguage, audioVariant, startOver = startOver, shuffle = shuffle, nightSound = nightSound)))
        }
        r.assertSuccess()
        return json.decodeFromString<StreamTicket>(r.bodyAsText())
    }

    /** R381 (FR-R381-7) — the next item's stream with none of a start's side effects (nothing reported to Jellyfin, no
     *  session, no encode). Null on any failure, including a server without the route: a preload is never worth an
     *  error. [nightSound] — DEB-10059 (FR-4), as on [startPlayback]. */
    suspend fun preparePlayback(itemId: String, capabilities: ClientCapabilities, nightSound: Boolean = false): PreparedStream? = runCatching {
        val r = client.post("$baseUrl/api/tv/playback/prepare") {
            auth()
            jsonBody(json.encodeToString(PreparePlaybackRequest(itemId, capabilities, nightSound = nightSound)))
        }
        if (!r.status.isSuccess()) return@runCatching null
        json.decodeFromString<PreparedStream>(r.bodyAsText())
    }.getOrNull()

    /** [volume] — R357 (FR-R357-3/-5): the player's own level and mute, or null when it cannot know them (then
     *  the body is exactly the pre-R357 one). */
    suspend fun reportProgress(itemId: String, positionMs: Long, isPaused: Boolean = false, volume: VolumeReport? = null,
                               /** DEB-3034 (FR-3, FR-7) — the music engines' wait and pause source; null for everything else. */
                               waiting: Boolean? = null, waitDetail: String? = null, pauseBy: String? = null) {
        client.post("$baseUrl/api/tv/playback/progress") {
            auth()
            jsonBody(json.encodeToString(progressRequest(itemId, positionMs, isPaused, volume, waiting, waitDetail, pauseBy)))
        }.assertSuccess()
    }

    /** startupMs — Phase 185 (FR-185-4) client-measured negotiation-to-first-frame for this session,
     *  null when the client never rendered a first frame or never measured (see PlaybackStopRequest's
     *  own doc). */
    suspend fun stopPlayback(itemId: String, positionMs: Long, startupMs: Long? = null) {
        client.post("$baseUrl/api/tv/playback/stop") {
            auth()
            jsonBody(json.encodeToString(PlaybackStopRequest(itemId, positionMs, startupMs)))
        }.assertSuccess()
    }

    /** R372 (FR-R372-11) — the very same stop as plain data, for a page that is going away and must post it through a
     *  transport that outlives it (see [PlainPost]). Same route, same body, same headers — [auth]'s, built here. */
    fun stopPlaybackPost(itemId: String, positionMs: Long, startupMs: Long? = null): PlainPost = PlainPost(
        url = "$baseUrl/api/tv/playback/stop",
        headers = plainPostHeaders(raviloVersion(), platform, deviceToken()),
        body = json.encodeToString(PlaybackStopRequest(itemId, positionMs, startupMs)),
    )

    /** R216/Phase 177 (FR-R216-4) — fire-and-forget playback-quality report. Never throws: a failed post
     *  must not affect playback (the phase's own invariant) — the caller doesn't need to runCatching this
     *  itself. */
    suspend fun postPlaybackQoe(report: PlaybackQoeReport) {
        runCatching {
            client.post("$baseUrl/api/tv/playback/qoe") {
                auth()
                jsonBody(json.encodeToString(report))
            }
        }
    }

    /** DEB-5929 (FR-6) — [postPlaybackQoe] that says whether anything answered: the HTTP status, or null for no answer. Never throws. */
    suspend fun postPlaybackQoeStatus(report: PlaybackQoeReport): Int? = runCatching {
        client.post("$baseUrl/api/tv/playback/qoe") {
            auth()
            jsonBody(json.encodeToString(report))
        }.status.value
    }.getOrNull()

    /** DEB-5929 (FR-6) — the same stop as [stopPlayback], reporting the HTTP status or null for no answer. Never throws. */
    suspend fun stopPlaybackStatus(itemId: String, positionMs: Long, startupMs: Long? = null): Int? = runCatching {
        client.post("$baseUrl/api/tv/playback/stop") {
            auth()
            jsonBody(json.encodeToString(PlaybackStopRequest(itemId, positionMs, startupMs)))
        }.status.value
    }.getOrNull()

    /**
     * 309 (FR-309-3) — the speed test: `GET /api/tv/probe` (4 MB over the segments' own route), timed here, the result
     * posted back. Returns the measured bits/s, or null when the server says this device was measured within 24 h
     * (204), on an older server (404) or on any failure. Never throws; never awaited by anything the viewer waits on.
     */
    suspend fun probe(): Long? = runCatching {
        val mark = kotlin.time.TimeSource.Monotonic.markNow()
        val r = client.get("$baseUrl/api/tv/probe") { auth() }
        if (r.status != HttpStatusCode.OK) return@runCatching null
        val bytes = r.bodyAsBytes().size.toLong()
        val ms = mark.elapsedNow().inWholeMilliseconds
        if (bytes < 1_000_000L || ms <= 0) return@runCatching null
        client.post("$baseUrl/api/tv/probe/result") {
            auth()
            jsonBody(json.encodeToString(ProbeResult(bytes, ms)))
        }
        bytes * 8_000L / ms
    }.getOrNull()

    /**
     * DEB-5849 (FR-4) — one preview sheet of a title: [ScrubPreviews.url] with its `{sheet}` replaced by [sheet], read as bytes with
     * this device's token. Null on any failure or any answer but 200 (a title without sheets, a sheet past the last, an older
     * server): the scrub then shows the time only. Never throws.
     */
    suspend fun previewSheet(url: String, sheet: Int): ByteArray? = runCatching {
        val r = client.get("$baseUrl${url.replace("{sheet}", sheet.toString())}") { auth() }
        if (r.status != HttpStatusCode.OK) return@runCatching null
        r.bodyAsBytes().takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** 309 (FR-309-6) — start the encode Play would start (the viewer has been on the detail page > 2 s). */
    suspend fun prewarmPlayback(req: PrewarmRequest): PrewarmResult? = runCatching {
        val r = client.post("$baseUrl/api/tv/playback/prewarm") {
            auth()
            jsonBody(json.encodeToString(req))
        }
        if (!r.status.isSuccess()) return@runCatching null
        json.decodeFromString<PrewarmResult>(r.bodyAsText())
    }.getOrNull()

    /** 309 — the viewer left the detail page without pressing Play: the early encode stops at once. */
    suspend fun cancelPrewarm(itemId: String, castDeviceId: String? = null) {
        runCatching {
            client.post("$baseUrl/api/tv/playback/prewarm/cancel") {
                auth()
                jsonBody(json.encodeToString(PrewarmCancel(itemId, castDeviceId)))
            }
        }
    }

    /** R56 — re-stream with a subtitle burned in via Jellyfin HLS transcode (encode/PGS path). [nightSound] — DEB-10059 (FR-4), as on [startPlayback]. */
    suspend fun restream(itemId: String, subtitleStreamIndex: Int, positionMs: Long, capabilities: ClientCapabilities? = null, audioStreamIndex: Int? = null, mediaSourceId: String? = null, notOurEncoder: Boolean = false, belowBandwidthBps: Long? = null, handoverAtMs: Long? = null, nightSound: Boolean = false): StreamTicket {
        val r = client.post("$baseUrl/api/tv/playback/restream") {
            auth()
            jsonBody(json.encodeToString(PlaybackRestreamRequest(itemId, subtitleStreamIndex, positionMs, capabilities, audioStreamIndex, mediaSourceId, notOurEncoder, belowBandwidthBps, handoverAtMs, nightSound)))
        }
        r.assertSuccess()
        return json.decodeFromString<StreamTicket>(r.bodyAsText())
    }

    /** DEB-4637 — the current master's rungs for a frozen Cast restream ceiling. */
    suspend fun hlsRungBandwidths(masterUrl: String): List<Long> =
        HlsWarm.variants(client.get(masterUrl).also { it.assertSuccess() }.bodyAsText(), masterUrl).map { it.bandwidth }

    /**
     * DEB-3103 (FR-6) — fetches the master, the rung the stream starts on and that rung's [segments] segments at [positionMs] (the one
     * holding the position and the next, plus the rung's init segment: DEB-3549 — not the film's first two, which would restart our
     * encoder's job at segment 0 under the held frame), each handed to
     * [keep] as it arrives (never held whole): when this returns, the encoder (or Jellyfin) has the start of the stream ready and, where
     * [keep] stores the bytes, so does the player (DEB-3171: its reads of them cost no link time). The default drops them. Stream URLs
     * carry their own credential (the player sends no header either). Throws on any failure, so the caller counts it as a failed attempt.
     *
     * DEB-3330 (FR-6, 2026-10-31) — a rung that cannot fetch its first segments (each request has the client's 10 s) is followed, in the
     * same call, by the next rung down and then the lowest ([HlsWarm.fallbackOrder]); it throws only when every one failed. Returns the
     * `BANDWIDTH` of the rung that was warmed (null for a playlist with no ladder), which the caller starts the player on: asking the
     * rung that just timed out would miss what was kept and fetch it again over the same slow link.
     */
    suspend fun warmHlsStart(
        masterUrl: String, startBps: Long?, positionMs: Long = 0, segments: Int = 2,
        keep: suspend (url: String, body: io.ktor.utils.io.ByteReadChannel) -> Unit = { _, body -> HlsWarm.drain(body) },
    ): Long? {
        val master = client.get(masterUrl).also { it.assertSuccess() }.bodyAsText()
        val variants = HlsWarm.variants(master, masterUrl)
        // A media playlist given directly (no ladder): its own first segments.
        if (variants.isEmpty()) { warmRung(master, masterUrl, positionMs, segments, keep); return null }
        var failure: Throwable? = null
        for (v in HlsWarm.fallbackOrder(variants, startBps)) {
            try {
                warmRung(null, v.url, positionMs, segments, keep)
                return v.bandwidth
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { failure = e }
        }
        throw failure ?: IllegalStateException("the stream's master lists no rung")
    }

    /** One rung's init segment and [segments] segments at [positionMs]: its playlist ([playlist], or fetched from [mediaUrl] when null) and then each, streamed to [keep]. */
    private suspend fun warmRung(playlist: String?, mediaUrl: String, positionMs: Long, segments: Int, keep: suspend (String, io.ktor.utils.io.ByteReadChannel) -> Unit) {
        val media = playlist ?: client.get(mediaUrl).also { it.assertSuccess() }.bodyAsText()
        val first = HlsWarm.segmentsAt(media, mediaUrl, positionMs, segments)
        if (first.segments.isEmpty()) throw IllegalStateException("the stream's playlist lists no segment")
        // Streamed (DEB-3169): a whole segment as one array is 9.5 MB at 2160p, more than a TV's heap has left behind a full buffer.
        for (url in first.urls) client.getStreaming(url) { r -> r.assertSuccess(); keep(url, r.bodyAsChannel()) }
    }

    suspend fun markPlayed(itemId: String, watched: Boolean) {
        client.post("$baseUrl/api/tv/mark") {
            auth()
            jsonBody(json.encodeToString(MarkRequest(itemId, watched)))
        }.assertSuccess()
    }

    /**
     * R142 — set played/unplayed for a movie / episode / series (server fans a series out to its episodes;
     * pass [episodeIds] to target a season). Returns the authoritative per-id play-state for the item + all
     * affected episodes, so the caller patches its overlay from the server result instead of guessing.
     */
    suspend fun setPlayed(itemId: String, played: Boolean, episodeIds: List<String> = emptyList()): Map<String, CardPlayState> {
        val r = client.put("$baseUrl/api/tv/played") {
            auth()
            jsonBody(json.encodeToString(PlayedRequest(itemId, played, episodeIds)))
        }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /**
     * DEB-5840 (FR-4) — take [itemId] (a movie or a series) out of the viewer's own Continue Watching row, or put it back. Answers the
     * item's playstate with `in_continue` / `continue_hidden` as the server now holds them. Call it only when the playstate said the
     * item is in the row or hidden from it: an old backend has no such route and answers 200 text/html (FR-5).
     */
    suspend fun setContinueHidden(itemId: String, hidden: Boolean): CardPlayState {
        val r = client.put("$baseUrl/api/tv/continue/hidden") {
            auth()
            jsonBody(json.encodeToString(ContinueHiddenRequest(itemId, hidden)))
        }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    // Bug fix — "My List" write-through (see FavoriteRequest's doc comment). Null on a 404 (item not
    // visible to this device) — the caller should treat that like any other failed write.
    suspend fun setFavorite(itemId: String, favorite: Boolean): CardPlayState? {
        val r = client.put("$baseUrl/api/tv/favorite") {
            auth()
            jsonBody(json.encodeToString(FavoriteRequest(itemId, favorite)))
        }
        if (r.status.value == 404) return null
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    // ─── Phase 279 — music (the phone's music mode) ──────────────────────────

    /** DEB-2659 (DEB-2628 FR-2, FR-9) — [radio] asks for the Radio row (the last one) as well; the backend sends stations only to a client that does. */
    suspend fun getMusicHome(radio: Boolean = false): MusicHome {
        val r = client.get("$baseUrl/api/tv/music/home") { auth(); if (radio) parameter("radio", 1) }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** [what] is `albums` · `artists` · `tracks`; [sort] `added` · `title` · `year` · `played`. */
    suspend fun browseMusic(what: String, sort: String? = null, page: Int = 0, genre: String? = null): MusicList {
        val r = client.get("$baseUrl/api/tv/music/$what") {
            auth()
            sort?.let { parameter("sort", it) }
            if (page > 0) parameter("page", page)
            genre?.let { parameter("genre", it) }
        }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    suspend fun getMusicGenres(): List<MusicGenreCount> {
        val r = client.get("$baseUrl/api/tv/music/genres") { auth() }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    suspend fun getMusicPlaylists(): List<MusicPlaylist> {
        val r = client.get("$baseUrl/api/tv/music/playlists") { auth() }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** A playlist's songs, in its own order (R321 FR-R321-10). */
    suspend fun getMusicPlaylist(id: String): MusicList {
        val r = client.get("$baseUrl/api/tv/music/playlist/$id") { auth() }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    // ─── DEB-2254 — playlists you make and change. A 401 / 403 / 400 / 404 / 502 throws TvApiError.Http. ───

    /** FR-3 — a new playlist holding [itemIds] (de-duplicated by the server); the answer has `mine = true`. */
    suspend fun createMusicPlaylist(name: String, itemIds: List<String> = emptyList()): MusicPlaylist {
        val r = client.post("$baseUrl/api/tv/music/playlists") {
            auth()
            jsonBody(json.encodeToString(MusicPlaylistCreate(name, itemIds)))
        }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** FR-4 / FR-5 — add songs to a playlist the viewer owns; `already` counts what it held. */
    suspend fun addToMusicPlaylist(id: String, itemIds: List<String>): MusicPlaylistAdded {
        val r = client.post("$baseUrl/api/tv/music/playlist/${id.encodeURLPathPart()}/items") {
            auth()
            jsonBody(json.encodeToString(MusicPlaylistAdd(itemIds)))
        }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** FR-9 — remove one entry ([MusicTrackItem.entryId]); the answer is the playlist as it now stands. */
    suspend fun removeFromMusicPlaylist(id: String, entryId: String): MusicList {
        val r = client.delete("$baseUrl/api/tv/music/playlist/${id.encodeURLPathPart()}/items/${entryId.encodeURLPathPart()}") { auth() }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** FR-10 — move an entry to index [to] of the list as shown; the answer is the playlist as it now stands. */
    suspend fun moveInMusicPlaylist(id: String, entryId: String, to: Int): MusicList {
        val r = client.post("$baseUrl/api/tv/music/playlist/${id.encodeURLPathPart()}/move") {
            auth()
            jsonBody(json.encodeToString(MusicPlaylistMove(entryId, to)))
        }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** FR-11 */
    suspend fun renameMusicPlaylist(id: String, name: String): MusicPlaylist {
        val r = client.put("$baseUrl/api/tv/music/playlist/${id.encodeURLPathPart()}") {
            auth()
            jsonBody(json.encodeToString(MusicPlaylistRename(name)))
        }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** FR-12 */
    suspend fun deleteMusicPlaylist(id: String) {
        client.delete("$baseUrl/api/tv/music/playlist/${id.encodeURLPathPart()}") { auth() }.assertSuccess()
    }

    suspend fun getMusicAlbum(id: String): MusicAlbumDetail {
        val r = client.get("$baseUrl/api/tv/music/album/$id") { auth() }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** [lang] — the viewer's app language, for the biography. */
    suspend fun getMusicArtist(id: String, lang: String? = null): MusicArtistDetail {
        val r = client.get("$baseUrl/api/tv/music/artist/$id") { auth(); lang?.let { parameter("lang", it) } }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    suspend fun searchMusic(query: String): MusicSearch {
        val r = client.get("$baseUrl/api/tv/music/search") { auth(); parameter("q", query) }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** R388 — [scope] `library` · `artists` · `albums` · `tracks` · `genre` · `search`; [genre] and [query] as the scope needs. DEB-3619 — `artist` takes [artist] and a [sort] of `newest` or `oldest`. */
    suspend fun musicSelection(scope: String, sort: String? = null, genre: String? = null, query: String? = null, shuffle: Boolean = false, artist: String? = null): MusicSelection {
        val r = client.get("$baseUrl/api/tv/music/selection") {
            auth()
            parameter("scope", scope)
            sort?.let { parameter("sort", it) }
            genre?.let { parameter("genre", it) }
            query?.let { parameter("q", it) }
            artist?.let { parameter("artist", it) }
            if (shuffle) parameter("shuffle", true)
        }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** One song; progress and stop are [reportProgress] / [stopPlayback] with the song's id. */
    suspend fun playMusic(trackId: String, capabilities: ClientCapabilities, startPositionMs: Long? = null): StreamTicket {
        val r = client.post("$baseUrl/api/tv/music/play") {
            auth()
            jsonBody(json.encodeToString(MusicPlayRequest(trackId, capabilities, startPositionMs)))
        }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** DEB-6646 — one song by id, as a list draws it. Null from a server without the route (an older one answers 404) or for a song not this viewer's to see. */
    suspend fun getMusicTrack(trackId: String): MusicTrackItem? {
        val r = client.get("$baseUrl/api/tv/music/track/$trackId") { auth() }
        if (r.status.value == 404) return null
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** R373 (FR-R373-4) — the other copies of a song this viewer may open (*Also on*). Null from a server without the
     *  route (an older one answers 404) or for a song not this viewer's to see. */
    suspend fun getMusicCopies(trackId: String): MusicTrackCopies? {
        val r = client.get("$baseUrl/api/tv/music/track/$trackId/copies") { auth() }
        if (r.status.value == 404) return null
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** Null when the song has no lyrics (the lyrics glyph is then absent, never greyed). */
    suspend fun getLyrics(trackId: String): TrackLyrics? {
        val r = client.get("$baseUrl/api/tv/music/track/$trackId/lyrics") { auth() }
        if (r.status.value == 404) return null
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** Null when this viewer has played no music. */
    suspend fun lastPlayedMusic(): MusicLastPlayed? {
        val r = client.get("$baseUrl/api/tv/music/last-played") { auth() }
        if (r.status.value == 204) return null
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    suspend fun setMusicFavorite(itemId: String, favorite: Boolean) {
        client.post("$baseUrl/api/tv/music/favorite") {
            auth()
            jsonBody(json.encodeToString(MusicFavoriteRequest(itemId, favorite)))
        }.assertSuccess()
    }

    // ─── Phase 281 (FR-281-10) / R323 — audiobooks ───────────────────────────

    /** The viewer's shelf; null when the server has no audiobooks for them (or predates them: a 404). */
    suspend fun getAudiobooks(sort: String? = null, author: String? = null, series: String? = null): AudiobookShelf? {
        val r = client.get("$baseUrl/api/tv/music/audiobooks") {
            auth()
            sort?.let { parameter("sort", it) }
            author?.let { parameter("author", it) }
            series?.let { parameter("series", it) }
        }
        if (r.status.value == 404) return null
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    suspend fun getAudiobook(id: String): AudiobookDetail {
        val r = client.get("$baseUrl/api/tv/music/audiobook/${id.encodeURLPathPart()}") { auth() }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    suspend fun getAudiobookAuthor(id: String): AudiobookAuthorDetail {
        val r = client.get("$baseUrl/api/tv/music/audiobook-author/${id.encodeURLPathPart()}") { auth() }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** One part of a book ([part] 0-based, our order), from [startPositionMs] inside it. Its stop is [stopPlayback]
     *  with the part's id; its heartbeat is [audiobookProgress], never [reportProgress]. */
    suspend fun playAudiobook(id: String, part: Int, capabilities: ClientCapabilities, startPositionMs: Long? = null): StreamTicket {
        val r = client.post("$baseUrl/api/tv/music/play") {
            auth()
            jsonBody(json.encodeToString(MusicPlayRequest(capabilities = capabilities, startPositionMs = startPositionMs, audiobookId = id, part = part)))
        }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** [volume] — R357: the music player's level and mute for Jellyfin's mirror of this heartbeat (null = none). */
    suspend fun audiobookProgress(id: String, part: Int, positionMs: Long, paused: Boolean, volume: VolumeReport? = null): AudiobookPosition? {
        val r = client.put("$baseUrl/api/tv/music/audiobook/${id.encodeURLPathPart()}/progress") {
            auth()
            jsonBody(json.encodeToString(AudiobookProgressRequest(part, positionMs, paused, volume?.percent?.coerceIn(0, 100), volume?.muted)))
        }
        if (r.status.value == 404) return null
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    suspend fun setAudiobookSpeed(id: String, speed: Double) {
        client.put("$baseUrl/api/tv/music/audiobook/${id.encodeURLPathPart()}/speed") {
            auth()
            jsonBody(json.encodeToString(AudiobookSpeedRequest(speed)))
        }.assertSuccess()
    }

    /** *Mark as finished* (true) / *Start over* (false). */
    suspend fun setAudiobookFinished(id: String, finished: Boolean): AudiobookPosition? {
        val r = client.put("$baseUrl/api/tv/music/audiobook/${id.encodeURLPathPart()}/finished") {
            auth()
            jsonBody(json.encodeToString(AudiobookFinishedRequest(finished)))
        }
        r.assertSuccess()
        val body = r.bodyAsText()
        return if (body.isBlank()) null else json.decodeFromString(body)
    }

    suspend fun addAudiobookBookmark(id: String, positionMs: Long, note: String?): AudiobookBookmarkItem {
        val r = client.post("$baseUrl/api/tv/music/audiobook/${id.encodeURLPathPart()}/bookmarks") {
            auth()
            jsonBody(json.encodeToString(AudiobookBookmarkRequest(positionMs, note)))
        }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    suspend fun deleteAudiobookBookmark(id: String, bookmarkId: Long) {
        client.delete("$baseUrl/api/tv/music/audiobook/${id.encodeURLPathPart()}/bookmarks/$bookmarkId") { auth() }.assertSuccess()
    }

    // ─── Config ──────────────────────────────────────────────────────────────

    // ─── Phase 218 / R245 — Chromecast hand-off ─────────────────────────────

    /** The phone mints a short-lived, single-use code under its own session (FR-218-9). 404 when the
     *  server has no cast capability — the client never reaches this without one. */
    suspend fun castHandoff(castDeviceId: String? = null, sessionId: String? = null): CastHandoffResponse {
        val r = client.post("$baseUrl/api/tv/cast/handoff") {
            auth()
            // R370 (review item 3) — the body only when there is something to say: no body is today's hand-off.
            if (castDeviceId != null || sessionId != null) jsonBody(json.encodeToString(CastHandoffRequest.serializer(), CastHandoffRequest(castDeviceId, sessionId)))
        }
        r.assertSuccess()
        return json.decodeFromString<CastHandoffResponse>(r.bodyAsText())
    }

    /** The receiver redeems the code for its own device token — pre-auth, so no [auth] here. */
    suspend fun castRedeem(code: String, deviceName: String?, receiverId: String?): PairResult {
        val r = client.post("$baseUrl/api/tv/cast/redeem") {
            identify()
            jsonBody(json.encodeToString(CastRedeemRequest(code, deviceName, receiverId)))
        }
        r.assertSuccess()
        return json.decodeFromString<PairResult>(r.bodyAsText())
    }

    // ─── Phase 236 — the receiver-shows-a-code pairing flow ─────────────────

    /** POST /api/tv/screen/code — open path, rate-limited. Mints a fresh code for an unpaired screen;
     *  the receiver keeps [ScreenCodeResponse.claimSecret] in memory only. */
    suspend fun screenCode(deviceId: String, deviceName: String?, platform: String?): ScreenCodeResponse {
        val r = client.post("$baseUrl/api/tv/screen/code") {
            identify()
            jsonBody(json.encodeToString(ScreenCodeRequest(deviceId, deviceName, platform)))
        }
        r.assertSuccess()
        return json.decodeFromString<ScreenCodeResponse>(r.bodyAsText())
    }

    /** POST /api/tv/screen/claim — open path, polled while unclaimed. `null` while still waiting (202)
     *  or once the code stops being valid (401 — unknown, expired, or already collected once); the
     *  receiver can't tell those two apart, matching every other single-use code in this codebase. */
    suspend fun screenClaim(code: String, claimSecret: String): PairResult? {
        val r = client.post("$baseUrl/api/tv/screen/claim") {
            identify()
            jsonBody(json.encodeToString(ScreenClaimRequest(code, claimSecret)))
        }
        if (!r.status.isSuccess() || r.status == HttpStatusCode.Accepted) return null
        return json.decodeFromString<PairResult>(r.bodyAsText())
    }

    /** POST /api/tv/playback/status (236 FR-236-5) — sent on every change and at least every 5s while
     *  loaded; fanned out to whoever is subscribed to this device (a phone's remote, an API caller). */
    suspend fun postScreenStatus(status: ScreenStatus) {
        val r = client.post("$baseUrl/api/tv/playback/status") {
            auth()
            jsonBody(json.encodeToString(ScreenStatus.serializer(), status))
        }
        r.assertSuccess()
    }

    /** R266 (dev review item 2) — the Android TV app took a Cast Connect launch: one observation on the status route
     *  236 already serves, so the admin's Chromecast card can say a TV opens Ravilo itself only once one really did. */
    suspend fun reportCastConnectLaunch() = postScreenStatus(ScreenStatus(castConnectLaunch = true))

    // ─── R265 — play on a TV from the phone, over the same /api/remote/** an API key uses ────

    /** The caller's own devices — every kind (screen/cast/tv/phone/web), `nearby` already resolved
     *  server-side (FR-236-6) so the client never guesses at network topology. */
    suspend fun remoteDevices(): List<RemoteDevice> {
        val r = client.get("$baseUrl/api/remote/devices") { auth() }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** Starts [jellyfinItemId] on [deviceId]. 202 = accepted (the device will report its own status);
     *  409 with a body = a shared screen already playing for a different user (FR-236-3) — the caller
     *  reads [TvApiError.Http.body] for that user's name via [ScreenStatus], same shape as any other
     *  status the device already reports. */
    suspend fun remotePlay(deviceId: String, jellyfinItemId: String, startPositionMs: Long = 0, shuffleQueue: List<String> = emptyList(), startOver: Boolean = false) {
        val r = client.post("$baseUrl/api/remote/play") {
            auth()
            jsonBody(json.encodeToString(RemotePlayRequest(deviceId, jellyfinItemId, startPositionMs, shuffleQueue, startOver)))
        }
        r.assertSuccess()
    }

    /** Every command past play itself: stop/pause/unpause/home need no extra field; seek/skip/next/
     *  previous/set_audio/set_subtitle/set_subtitle_size/cancel_next_up/skip_segment/set_volume/mute read
     *  whichever of [positionMs]/[deltaMs]/[index]/[size]/[volume] they need and ignore the rest. */
    suspend fun remoteCommand(
        deviceId: String, command: String,
        positionMs: Long? = null, deltaMs: Long? = null, index: Int? = null, size: String? = null, volume: Int? = null,
    ) {
        val r = client.post("$baseUrl/api/remote/command") {
            auth()
            jsonBody(json.encodeToString(RemoteCommandRequest(deviceId, command, positionMs, deltaMs, index, size, volume)))
        }
        r.assertSuccess()
    }

    /** Claims a code the TV is showing on its own screen (FR-236-2/dev review item 1) — device token
     *  only, never an API key (the server refuses that with 403; there's no Jellyfin user token on an
     *  API key to copy onto the receiver's row). Null on a bad/expired/already-used code — one error
     *  sentence, the caller can't and shouldn't distinguish which (FR-R265-5). */
    suspend fun remotePair(code: String): RemotePairResponse? {
        val r = client.post("$baseUrl/api/remote/pair") {
            auth()
            jsonBody(json.encodeToString(RemotePairRequest(code)))
        }
        if (r.status == HttpStatusCode.Unauthorized || r.status == HttpStatusCode.Forbidden) return null
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /**
     * Opens `/api/remote/events`, subscribes to [deviceId]'s `device_status` pushes, and calls [onStatus]
     * for each one until the socket closes — the same "caller owns reconnect" shape as [connectEvents].
     * A phone's own device token works here exactly like an API key does (`RemoteCaller` resolves either);
     * this is a second, independent socket from [connectEvents]'s `/api/tv/events` rather than sharing it,
     * so linking/unlinking a screen never disturbs the app's own Home-feed event stream.
     */
    suspend fun connectRemoteEvents(deviceId: String, onOpen: suspend () -> Unit = {}, onStatus: suspend (ScreenStatus) -> Unit) {
        val token = deviceToken() ?: return
        wsClient.webSocket(wsUrl("/api/remote/events", token), request = {
            identify()
            wsAuth(token)
            timeout {
                requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                socketTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
            }
        }) {
            send(Frame.Text("""{"type":"subscribe_device","device_id":${deviceId.jsonStr()}}"""))
            onOpen()
            for (frame in incoming) {
                if (frame !is Frame.Text) continue
                val text = frame.readText()
                val env = runCatching { json.decodeFromString<DeviceStatusEnvelope>(text) }.getOrNull() ?: continue
                if (env.type != "device_status" || env.deviceId != deviceId) continue
                onStatus(env.status)
            }
        }
    }

    suspend fun getConfig(): RaviloConfig {
        val r = client.get("$baseUrl/api/tv/config") { auth() }
        r.assertSuccess()
        return json.decodeFromString<RaviloConfig>(r.bodyAsText())
    }

    /**
     * Persist the on-device viewer-tweakable settings. Posts a [ViewerSettingsRequest] (a small
     * subset of [RaviloConfig]); any null field is left unchanged server-side. The full-config
     * admin write lives behind the cookie-authed `/tv/admin/config` route, not here.
     */
    suspend fun putViewerSettings(
        skin: Skin? = null,
        showContinueProgress: Boolean? = null,
        autoplayNext: Boolean? = null,
        tileShape: TileShape? = null,
        // R161/R162: a per-user viewer override, resolved server-side against the per-user admin
        // override then the global default (RaviloConfigService.resolveBehaviour) — never written
        // back to the Jellystructure profile itself.
        uiLanguage: String? = null,
        // R338 — theme ids ([RaviloThemes]); sent only by an app that saw `theme_follow` in its config, so an older
        // server never receives them.
        theme: String? = null,
        themeFollow: Boolean? = null,
        themeLight: String? = null,
        themeDark: String? = null,
        // DEB-8666 (FR-2, FR-5) — the still-watching count (0 = never, 3, 5, 10); null = unchanged.
        stillWatchingEpisodes: Int? = null,
    ) {
        client.put("$baseUrl/api/tv/settings") {
            auth()
            jsonBody(json.encodeToString(ViewerSettingsRequest(
                skin = skin, showContinueProgress = showContinueProgress, autoplayNext = autoplayNext, tileShape = tileShape,
                uiLanguage = uiLanguage, theme = theme, themeFollow = themeFollow, themeLight = themeLight, themeDark = themeDark,
                stillWatchingEpisodes = stillWatchingEpisodes,
            )))
        }.assertSuccess()
    }

    /**
     * R161 — "Unpair this TV" revokes every session this device holds, not just the active one:
     * the caller iterates `MultiTokenStore.getAll()` and calls this once per stored token (an
     * explicit [tokenOverride], since each session's token is a different Bearer identity — not
     * necessarily the one [deviceToken] currently resolves to), then clears the local store.
     * Distinct from per-session "Sign out" ([signOutSession]), which only ends one session.
     *
     * Bug fix (R191): this posted to `/api/tv/unpair`, but the server only ever registered
     * `/api/tv/pair/unpair` (`TvRoutes.kt`) — every call 404'd, silently, since the response was
     * never surfaced anywhere a user would notice (the local store was cleared regardless).
     */
    suspend fun unpair(tokenOverride: String) {
        client.post("$baseUrl/api/tv/pair/unpair") {
            identify()
            headers { append(HttpHeaders.Authorization, "Bearer $tokenOverride") }
        }.assertSuccess()
    }

    /**
     * R191 — signs out exactly ONE profile's session (`DELETE /api/tv/sessions/{userId}`), leaving
     * every other profile signed into this device untouched. Authenticated with the caller's own
     * (active) token via [auth] — the route resolves `deviceId` from that token, so this can only
     * ever remove a session on the device making the call, never an arbitrary one.
     */
    suspend fun signOutSession(userId: String) {
        client.delete("$baseUrl/api/tv/sessions/$userId") { auth() }.assertSuccess()
    }

    // ─── Phase 187/R234 — a viewer's own photo + password ────────────────────────

    /** R234 (FR-R234-3) — [dataBase64] is the raw image bytes, base64-encoded (data: URL prefix
     *  tolerated server-side); the server validates/re-encodes before anything reaches Jellyfin
     *  (187 FR-187-6) — this is what the client actually captured, not what gets forwarded. */
    suspend fun setAccountPhoto(dataBase64: String, contentType: String): AccountPhotoResult {
        val r = client.post("$baseUrl/api/tv/account/photo") {
            auth(); jsonBody("""{"data_base64":${dataBase64.jsonStr()},"content_type":${contentType.jsonStr()}}""")
        }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    suspend fun deleteAccountPhoto(): AccountPhotoResult {
        val r = client.delete("$baseUrl/api/tv/account/photo") { auth() }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /**
     * R234 (FR-R234-5/7) — the server relays Jellyfin's own verdict rather than the client guessing;
     * a wrong current password comes back as `200 OK` with [AccountPasswordResult.wrongCurrentPassword]
     * true, not an HTTP error, so it's decoded here rather than thrown. A `429` (187 FR-187-4's rate
     * limit) or any other non-2xx is a real failure and throws, same as everywhere else in this client
     * — the caller's generic "couldn't reach the server" path already exists for that shape of error.
     */
    suspend fun changeAccountPassword(currentPassword: String, newPassword: String): AccountPasswordResult {
        val r = client.post("$baseUrl/api/tv/account/password") {
            auth(); jsonBody("""{"current_password":${currentPassword.jsonStr()},"new_password":${newPassword.jsonStr()}}""")
        }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    // ─── Request / Seerr discover (R171, replaces the retired R48 chart Top 10) ──────────────

    suspend fun getDiscover(): DiscoverResponse {
        val r = client.get("$baseUrl/api/tv/discover") { auth() }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** [mediaType] is `"movie"` or `"tv"`. */
    suspend fun getDiscoverItem(mediaType: String, tmdbId: Int): DiscoverDetail {
        val r = client.get("$baseUrl/api/tv/discover/item/$mediaType/$tmdbId") { auth() }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** Search scoped to the Seerr catalogue only (never the local library — see [search]). */
    suspend fun searchSeerr(query: String): SeerrSearchResults {
        val r = client.get("$baseUrl/api/tv/search/seerr") { auth(); parameter("q", query) }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    // ─── Surprise me (DEB-3984, FR-12) ───────────────────────────────────────

    /** One title the viewer has not seen, not among [exclude] (every id already shown in this run). `null` is the server's
     *  `204`: nothing is left. Throws on any other failure, so a caller keeps the viewer where they are. */
    suspend fun surprise(exclude: Collection<String> = emptyList()): SurpriseAnswer? {
        val r = client.get("$baseUrl/api/tv/surprise") {
            auth()
            if (exclude.isNotEmpty()) parameter("exclude", exclude.joinToString(","))
        }
        if (r.status == HttpStatusCode.NoContent) return null
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    // ─── Upcoming calendar (R160) ────────────────────────────────────────────

    suspend fun getUpcoming(): UpcomingFeed {
        val r = client.get("$baseUrl/api/tv/upcoming") { auth() }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** R167 — the enriched not-held detail (genres/runtime/cast); throws on a lookup miss (404) so
     *  the caller can fall back to the plain feed item it already has. */
    suspend fun getUpcomingItem(id: String): UpcomingDetail {
        val r = client.get("$baseUrl/api/tv/upcoming/item/$id") { auth() }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** [mediaKind] is `"movie"` or `"tv"` — matches Seerr's own vocabulary, not [MediaKind]'s enum names.
     *  Phase 139 — [language] is the viewer's explicit pick from the Original/Nordic popup; null lets
     *  the server resolve it (per-viewer default → kids default → catalog default). */
    suspend fun requestDiscover(mediaKind: String, tmdbId: Int, title: String, language: String? = null): AcquisitionRecord {
        val r = client.post("$baseUrl/api/tv/discover/request") {
            auth(); jsonBody("""{"mediaKind":${mediaKind.jsonStr()},"tmdbId":$tmdbId,"title":${title.jsonStr()}${language?.let { ""","language":${it.jsonStr()}""" }.orEmpty()}}""")
        }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** Phase 139 §D.2 — the viewer's own not-yet-available requests (Request tab's "In progress" rail). */
    suspend fun getMyRequests(): List<DiscoverEntry> {
        val r = client.get("$baseUrl/api/tv/discover/requests/mine") { auth() }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** Phase 139 §E — switch a still-waiting request to a different language; re-profiles + re-searches
     *  server-side. Returns false (not throws) on failure — the caller shows a "couldn't change" toast
     *  rather than treating it like a network error. */
    suspend fun changeRequestLanguage(mediaType: String, tmdbId: Int, language: String): Boolean {
        val r = client.post("$baseUrl/api/tv/discover/request/$mediaType/$tmdbId/language") {
            auth(); jsonBody("""{"language":${language.jsonStr()}}""")
        }
        return r.status.value in 200..299
    }

    // ─── Live TV (Phase 147/R177) ────────────────────────────────────────────

    /** Shown+available channels for the Home "On now" row / EPG guide's channel list — embedded
     *  current/next program, no separate guide fetch (jellystructure Phase 147 addendum C).
     *  DEB-2658 (DEB-2628 FR-2) — always asks with `radio=1`: the backend sends a station only to a client that does, and
     *  every client with a radio player asks. [kind] (`radio` or `tv`) narrows the lineup; null is both, in lineup order. */
    suspend fun getLiveTvChannels(kind: String? = null): List<LiveTvChannel> {
        val r = client.get("$baseUrl/api/tv/livetv/channels") {
            auth(); parameter("radio", 1); if (kind != null) parameter("kind", kind)
        }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** Full-schedule guide grid, cached server-side at the admin-configured cadence. [hoursBack] pulls
     *  in recently-elapsed programs too (user request — the guide used to only ever look forward). */
    suspend fun getLiveTvGuide(days: Int = 7, hoursBack: Int = 0): List<LiveTvGuideProgram> {
        val r = client.get("$baseUrl/api/tv/livetv/guide") {
            auth(); parameter("days", days); parameter("hoursBack", hoursBack); parameter("radio", 1)   // DEB-2658 (DEB-2628 FR-2)
        }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** Tunes a channel — Jellyfin's explicit open handshake (Phase 147 addendum D); the returned
     *  ticket's [LiveTvStreamTicket.liveStreamId] must be passed to [stopLiveTv] on exit. DEB-2627 (FR-4) — [via] `"jellyfin"`
     *  asks for Jellyfin's own remux instead of the source (the client's one fallback); null is the source. */
    suspend fun tuneLiveTv(channelId: String, capabilities: ClientCapabilities, via: String? = null): LiveTvStreamTicket {
        val r = client.post("$baseUrl/api/tv/livetv/channels/$channelId/tune") {
            auth()
            jsonBody(json.encodeToString(LiveTvTuneRequest(channelId, capabilities, via)))
        }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** DEB-2627 FR-5 — [report] (the stream, the rung on screen, the delivery) rides along; null is the body-less heartbeat of old. */
    suspend fun liveTvHeartbeat(report: LiveTvHeartbeatRequest? = null) {
        runCatching {
            client.post("$baseUrl/api/tv/livetv/heartbeat") {
                auth()
                if (report != null) jsonBody(json.encodeToString(report))
            }
        }
    }

    suspend fun stopLiveTv(liveStreamId: String) {
        client.post("$baseUrl/api/tv/livetv/stop") {
            auth()
            jsonBody(json.encodeToString(LiveTvStopRequest(liveStreamId)))
        }.assertSuccess()
    }

    // ─── Live events (R33/R141) ──────────────────────────────────────────────

    /** R141: degrade-to-poll fallback. Returns the server's monotonic config-change rev so the client
     *  can detect a missed WS event and trigger a silent refresh without a full reconnect. */
    suspend fun getConfigRev(): Long? {
        val r = runCatching { client.get("$baseUrl/api/tv/config/rev") { auth() } }.getOrNull() ?: return null
        if (!r.status.isSuccess()) return null
        val body = runCatching { r.bodyAsText() }.getOrNull() ?: return null
        return runCatching { json.decodeFromString<Map<String, Long>>(body)["rev"] }.getOrNull()
    }

    /**
     * DEB-4692 (DEB-2205 FR-6) — one attempt at a ticket subtitle [url] ([SubTrack.url]): a path resolved against
     * [baseUrl] and sent with the device token, an absolute sidecar URL sent as it is (see [TicketSubtitles.bearer]).
     * Never throws but for cancellation; [TicketSubtitles.fetch] does the retrying.
     */
    suspend fun subtitleAttempt(url: String): SubtitleAttempt {
        val absolute = TicketSubtitles.absolute(url, baseUrl) ?: return SubtitleAttempt.Failed("no address for a subtitle path")
        val bearer = TicketSubtitles.bearer(absolute, baseUrl, deviceToken())
        return try {
            val r = client.get(absolute) {
                if (bearer != null) { identify(); headers { append(HttpHeaders.Authorization, "Bearer $bearer") } }
            }
            when {
                r.status == HttpStatusCode.Accepted -> SubtitleAttempt.NotReady(TicketSubtitles.retryAfterMs(r.headers[HttpHeaders.RetryAfter]))
                r.status.isSuccess() -> SubtitleAttempt.Body(r.bodyAsText())
                else -> SubtitleAttempt.Failed("HTTP ${r.status.value}")
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) {
            SubtitleAttempt.Failed(e.message ?: e::class.simpleName ?: "error")
        }
    }

    // ─── Live events (R33) ───────────────────────────────────────────────────

    /**
     * Opens the `/api/tv/events` WebSocket and streams [TvEvent]s until the socket closes (then
     * returns; the caller is responsible for reconnect/backoff). [onOpen] fires once the socket is
     * established — use it to trigger a full refresh so changes missed while disconnected are caught.
     * The device token is a Bearer header, except on a browser build, which cannot set a WS handshake
     * header and so passes it as a query param (R293 FR-R293-7). Returns how the socket ended.
     * Requires the `WebSockets` client plugin to be installed on [client].
     */
    suspend fun connectEvents(
        // R293 (FR-R293-6) — the previous sockets' ends, as the device saw them (EventsSocketLog's header
        // value); null on the first connect of a process. Phase 256 logs it beside the device id.
        previousSockets: String? = null,
        // R293 (FR-R293-1) — a suspending "close me" signal: when it returns, the socket is closed from
        // inside the session with a NORMAL close frame carrying the returned reason, so the server logs
        // `client close 1000 background` rather than an abrupt end. (Cancelling the call instead tears the
        // session's writer down before any close frame can leave — measured on the stue TV: 1006.)
        closeWhen: (suspend () -> String)? = null,
        onOpen: suspend () -> Unit = {},
        onEvent: suspend (TvEvent) -> Unit,
        onAcquisition: suspend (AcquisitionRecord) -> Unit = {},
        // R152 — a Jellyfin dashboard message relayed device-addressed via the Phase 110 session bridge.
        onServerMessage: suspend (ServerMessageEnvelope) -> Unit = {},
        // R155 — remote-control commands (Phase 111 / Home Assistant + the Jellyfin dashboard cast menu).
        onPlayItem: suspend (PlayItemEnvelope) -> Unit = {},
        onPlaystateCommand: suspend (PlaystateCommandEnvelope) -> Unit = {},
        onNavigate: suspend (NavigateEnvelope) -> Unit = {},
        // Phase 236 (FR-236-3) — the command set past stop/pause/unpause/home.
        onPlayerCommand: suspend (PlayerCommandEnvelope) -> Unit = {},
        // Pushed once a live Jellyfin playstate fetch completes for this user (see PlaystateChangedEnvelope) —
        // patch already-rendered tiles in place, the same way onAcquisition does for acquisition status.
        onPlaystateChanged: suspend (Map<String, CardPlayState>) -> Unit = {},
        // R248 (FR-R248-2) — the server folded a stop (or a played/mark write) into this user's Home feed;
        // re-pull Home / the open channel page. A signal only, like config_changed.
        onHomeChanged: suspend (Long) -> Unit = {},
        // R354 (FR-R354-1) — the `remote=` list (REMOTE_DECLARATION_APP / _RECEIVER); null = declare nothing.
        remote: String? = null,
        // R368 (dev review item 2) — the `features=` list ([eventsFeaturesQuery]); null = today's URL exactly, and no
        // session event ever arrives (an installed app would read one as a config change).
        features: String? = null,
        // R368 (FR-R368-5) — the whole list (on connect, and when a session starts or ends) and one changed session.
        // Handled explicitly, never through [onEvent].
        onSessionList: suspend (SessionListEnvelope) -> Unit = {},
        onSessionState: suspend (SessionStateEnvelope) -> Unit = {},
        // R369 (FR-R369-2) — a command for this device as a session's target (only with `session_control`).
        onSessionCommand: suspend (String) -> Unit = {},
        // R369/R370 — any other session directive (`session_detail`, `session_load`, `cast_relay_load`,
        // `targets_changed`), as raw text with its type; never through [onEvent].
        onSessionDirective: suspend (type: String, text: String) -> Unit = { _, _ -> },
        // R369 (dev review item 7) — frames this app sends on the socket (`attach_session` / `detach_session`).
        outgoing: kotlinx.coroutines.flow.Flow<String>? = null,
        // R370 (review item 6) — what this app plays (`video,music,book`); null = not said (today's URL).
        plays: String? = null,
        // R380 (owner decision 2) — a TV's name as Cast shows it (its Android device name), so the server lists the TV's
        // Ravilo app and its Cast device as ONE place. Null = not said (today's URL).
        castName: String? = null,
        // DEB-1501 (FR-7) — `{"type":"support_changed","ticket":n}`, only to a socket that asked for `support`. A signal:
        // the app reads again, nothing is patched from the event. Never through [onEvent] (that is "the config changed").
        onSupportChanged: suspend (Long) -> Unit = {},
        // DEB-1933 (FR-187-8 rule 4, FR-R234-7) — `{"type":"signed_out"}`: this device's Jellyfin sign-in ended (a password
        // change it could not be re-signed through). It belongs to the profile this socket was opened for. Never through
        // [onEvent]: an unknown type there would be read as "the config changed".
        onSignedOut: suspend () -> Unit = {},
        // DEB-5781 (DEB-5777, FR-143-1, FR-143-5) — `{"type":"sign_in_removed"}`: someone else removed this sign-in (an admin's revoke,
        // Sign out everywhere, another device's revoke, the gone-user sweep). Same profile as [onSignedOut], a different reason, so its
        // own callback. Never through [onEvent], for the same reason.
        onSignInRemoved: suspend () -> Unit = {},
    ): String {
        val token = deviceToken() ?: return "no-token"
        var ended = "eof"
        // Bug fix: the shared HttpClient's HttpTimeout plugin (requestTimeoutMillis/socketTimeoutMillis
        // = 10s, installed to bound ordinary REST calls) applies to this WebSocket session too, since
        // Ktor treats a WS as one continuous request — it silently force-closed this otherwise-idle
        // long-lived connection every ~10s, which the reconnect loop above (RaviloApp.kt) then papered
        // over as a healthy reconnect (held open well past its own 2s "was it real" threshold),
        // producing a live connect/disconnect/force-stop-playback cycle every ~10s indefinitely.
        // Exempt only this call from the client-wide REST bound; regular requests are unaffected.
        // R210 — wsClient (not client): on Android this is the CIO-backed client, kept solely for
        // this WebSocket upgrade after REST calls moved to a different engine.
        wsClient.webSocket(wsUrl("/api/tv/events", token, remote, features, plays, castName), request = {
            identify()
            wsAuth(token)
            previousSockets?.let { headers { append(EVENTS_PREV_HEADER, it) } }
            timeout {
                requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                socketTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
            }
        }) {
            // The sender subscribes BEFORE onOpen: what onOpen emits (re-attach, the Cast devices this app sees) goes to a
            // SharedFlow with no buffer for absent subscribers, and was dropped — so the server never heard a phone's
            // Cast devices after a reconnect, and could not relay through it (R370, found on the Pixel).
            val sender = launchEventsSender(outgoing) { send(Frame.Text(it)) }
            onOpen()
            val closer = closeWhen?.let { signal ->
                launch {
                    val reason = signal()
                    runCatching { close(CloseReason(CloseReason.Codes.NORMAL, reason)) }
                }
            }
            try {
            for (frame in incoming) {
                if (frame !is Frame.Text) continue
                val text = frame.readText()
                val ev = runCatching { json.decodeFromString<TvEvent>(text) }.getOrNull() ?: continue
                when (ev.type) {
                    "acquisition_changed" -> {
                        // Payload-bearing (Phase 56): patch a tile in place, no re-pull.
                        runCatching { json.decodeFromString<AcquisitionChangedEnvelope>(text).record }.getOrNull()?.let { onAcquisition(it) }
                    }
                    "server_message" -> {
                        runCatching { json.decodeFromString<ServerMessageEnvelope>(text) }.getOrNull()?.let { onServerMessage(it) }
                    }
                    "play_item" -> {
                        runCatching { json.decodeFromString<PlayItemEnvelope>(text) }.getOrNull()?.let { onPlayItem(it) }
                    }
                    "playstate_command" -> {
                        runCatching { json.decodeFromString<PlaystateCommandEnvelope>(text) }.getOrNull()?.let { onPlaystateCommand(it) }
                    }
                    "navigate" -> {
                        runCatching { json.decodeFromString<NavigateEnvelope>(text) }.getOrNull()?.let { onNavigate(it) }
                    }
                    "player_command" -> {
                        runCatching { json.decodeFromString<PlayerCommandEnvelope>(text) }.getOrNull()?.let { onPlayerCommand(it) }
                    }
                    "playstate_changed" -> {
                        runCatching { json.decodeFromString<PlaystateChangedEnvelope>(text).patch }.getOrNull()?.let { onPlaystateChanged(it) }
                    }
                    "home_changed" -> onHomeChanged(ev.rev)
                    "signed_out", "sign_in_removed" -> routeSignInEnded(ev.type, onSignedOut, onSignInRemoved)
                    "support_changed" -> onSupportChanged(runCatching { json.decodeFromString<SupportChangedEnvelope>(text).ticket }.getOrDefault(0L))
                    // R368 — never `else`: an unknown type would be read as "the config changed".
                    "session_list" -> runCatching { json.decodeFromString<SessionListEnvelope>(text) }.getOrNull()?.let { onSessionList(it) }
                    "session_state" -> runCatching { json.decodeFromString<SessionStateEnvelope>(text) }.getOrNull()?.let { onSessionState(it) }
                    "session_command" -> onSessionCommand(text)
                    in SESSION_DIRECTIVES -> onSessionDirective(ev.type, text)
                    else -> onEvent(ev)
                }
            }
            } finally {
                closer?.cancel()
                sender?.cancel()
            }
            // R293 (FR-R293-6, dev review item 5) — how it ended, now that the loop is over: the server's
            // close frame (code + reason) for a clean close, "eof" when the peer simply vanished. An
            // exception propagates to the caller, which records its class instead.
            ended = runCatching { closeReason.await() }.getOrNull()
                ?.let { "close:${it.code}:${it.message}" } ?: "eof"
        }
        return ended
    }

    // R293 (FR-R293-7) — one place composes a socket URL and one place authenticates it: the token is a
    // query parameter only on a browser build (WS_TOKEN_IN_QUERY), a Bearer header everywhere else.
    internal fun wsUrl(path: String, token: String, remote: String? = null, features: String? = null, plays: String? = null, castName: String? = null): String {
        var url = baseUrl.replaceFirst("http", "ws").trimEnd('/') + path +
            (if (WS_TOKEN_IN_QUERY) "?token=" + token.encodeURLParameter() else "")
        // R354 (FR-R354-1) — what this player obeys (299 FR-299-1); absent ⇒ today's URL exactly.
        if (remote != null) url += (if ('?' in url) "&" else "?") + "remote=" + remote.encodeURLParameter()
        // R368 (dev review item 2) — the opt-in for session events; absent ⇒ today's URL exactly.
        if (features != null) url += (if ('?' in url) "&" else "?") + "features=" + features.encodeURLParameter()
        if (plays != null) url += (if ('?' in url) "&" else "?") + "plays=" + plays.encodeURLParameter()
        if (!castName.isNullOrBlank()) url += (if ('?' in url) "&" else "?") + "cast_name=" + castName.encodeURLParameter()
        return url
    }

    // ─── R368 — playback sessions ─────────────────────────────────────────────

    /** R368 (FR-R368-5, dev review item 1) — every session this viewer may see, built for this device. */
    /** R369 (dev review item 5) — a session's remote: the row, the queue window, the modes, tracks, volume, ops. */
    suspend fun playbackSessionDetail(id: String): SessionDetail {
        val r = client.get("$baseUrl/api/tv/playback/sessions/${id.encodeURLPathPart()}") { auth() }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /**
     * FR-R369-1 — one command through the server. Null = sent (202); otherwise the refusal (`stale` with the session as
     * the server holds it, `unreachable`, `not_offered`). A 403/404 throws as any other failure.
     */
    suspend fun playbackSessionCommand(id: String, command: SessionCommandRequest): SessionCommandRefusal? {
        val r = client.post("$baseUrl/api/tv/playback/sessions/${id.encodeURLPathPart()}/command") {
            auth()
            jsonBody(json.encodeToString(SessionCommandRequest.serializer(), command))
        }
        if (r.status.value == 409) return runCatching { json.decodeFromString<SessionCommandRefusal>(r.bodyAsText()) }.getOrElse { SessionCommandRefusal("unreachable") }
        r.assertSuccess()
        return null
    }

    /** R371 (review item 5) — the rooms of a Cast group this app holds the link to, on change only. */
    suspend fun reportSessionMembers(report: SessionMembersReport) {
        client.post("$baseUrl/api/tv/playback/sessions/members") {
            auth()
            jsonBody(json.encodeToString(SessionMembersReport.serializer(), report))
        }.assertSuccess()
    }

    /** R369 (dev review item 5) — this player's queue, on change only. */
    suspend fun reportSessionQueue(report: SessionQueueReport) {
        client.post("$baseUrl/api/tv/playback/sessions/queue") {
            auth()
            jsonBody(json.encodeToString(SessionQueueReport.serializer(), report))
        }.assertSuccess()
    }

    /**
     * DEB-8494 (FR-3) — `POST /api/tv/sound`: the stereo AAC copy of [itemId]'s sound a speaker plays, [url] a path on this server. Null when
     * the server has no such route (404, an older server) or will not make it for this track (422: a sidecar track, a mismatch) — the TV's
     * own sound then (FR-2's fallback).
     * DEB-9814 (FR-17) — [tvModel] and [speakerModel], when both are known, ask for the correction viewers' fine-tunes have taught for that pair ([SoundStream.delayCorrectionMs]).
     */
    suspend fun soundStream(itemId: String, audioStreamIndex: Int?, tvModel: String? = null, speakerModel: String? = null): SoundStream? {
        val r = client.post("$baseUrl/api/tv/sound") {
            auth()
            jsonBody(json.encodeToString(SoundStreamRequest.serializer(), SoundStreamRequest(itemId, audioStreamIndex, tvModel, speakerModel)))
        }
        if (r.status.value == 404 || r.status.value == 422) return null
        r.assertSuccess()
        return json.decodeFromString(SoundStream.serializer(), r.bodyAsText())
    }

    /** DEB-10906 (FR-21) — `POST /api/tv/sound/report`: a failed start of a film's sound on a speaker, or its lock. An older server answers 404, which is ignored. */
    suspend fun reportSound(report: SoundReport) {
        val r = client.post("$baseUrl/api/tv/sound/report") {
            auth()
            jsonBody(json.encodeToString(SoundReport.serializer(), report))
        }
        if (r.status.value == 404) return
        r.assertSuccess()
    }

    /** R370 (FR-R370-1) — the places this viewer may start on; null from a server older than R370 (404). */
    suspend fun playbackTargets(): TargetList? {
        val r = client.get("$baseUrl/api/tv/playback/targets") { auth() }
        if (r.status.value == 404) return null
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /**
     * R370 (FR-R370-3) — start on a place. A refusal (`busy`, `unreachable`) comes back as a 409 [TvApiError.Http]
     * whose body is a [SessionCommandRefusal].
     */
    suspend fun startPlaybackSession(req: SessionStartRequest): SessionStartResponse {
        val r = client.post("$baseUrl/api/tv/playback/sessions") {
            auth()
            jsonBody(json.encodeToString(SessionStartRequest.serializer(), req))
        }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    /** R372 (FR-R372-2/-3) — *Move to…* / *Play here* (`target_id = here`); a refusal is a 409 [TvApiError.Http]. */
    suspend fun movePlaybackSession(id: String, req: SessionMoveRequest): SessionStartResponse {
        val r = client.post("$baseUrl/api/tv/playback/sessions/${id.encodeURLPathPart()}/move") {
            auth()
            jsonBody(json.encodeToString(SessionMoveRequest.serializer(), req))
        }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    suspend fun playbackSessions(): SessionList {
        val r = client.get("$baseUrl/api/tv/playback/sessions") { auth() }
        r.assertSuccess()
        return json.decodeFromString(r.bodyAsText())
    }

    // ─── DEB-1501 — the viewer's support lane (320, FR-320-18) ────────────────────────────────────────────────

    /** `GET /api/tv/support/unread` — the number of tickets with something unread. 404 while the lane is closed. */
    suspend fun supportUnread(): Int {
        val r = client.get("$baseUrl/api/tv/support/unread") { auth() }
        r.assertSuccess()
        return json.decodeFromString<SupportUnread>(r.bodyAsText()).tickets
    }

    /** `GET /api/tv/support/tickets` — this viewer's tickets, in the server's order. */
    suspend fun supportTickets(): List<SupportTicketRow> {
        val r = client.get("$baseUrl/api/tv/support/tickets") { auth() }
        r.assertSuccess()
        return json.decodeFromString<SupportTicketList>(r.bodyAsText()).tickets
    }

    /** `GET /api/tv/support/tickets/{n}` — 404 for another viewer's ticket exactly as for one that does not exist. */
    suspend fun supportThread(n: Long): SupportThread {
        val r = client.get("$baseUrl/api/tv/support/tickets/$n") { auth() }
        r.assertSuccess()
        return json.decodeFromString<SupportThread>(r.bodyAsText())
    }

    /** `POST …/{n}/read` — moves the viewer's marker forward, never back (FR-320-9). */
    suspend fun supportMarkRead(n: Long, upTo: Long) {
        val r = client.post("$baseUrl/api/tv/support/tickets/$n/read") {
            auth()
            jsonBody(json.encodeToString(SupportReadRequest.serializer(), SupportReadRequest(upTo)))
        }
        r.assertSuccess()
    }

    /** `POST /api/tv/support/tickets` — files a ticket; the 201's thread carries the receipt. */
    suspend fun supportFile(body: String): SupportSendResult =
        supportSend("$baseUrl/api/tv/support/tickets", body)

    /** `POST …/{n}/messages` — writes on a ticket; on a `RESOLVED` one the write reopens it (FR-320-6). */
    suspend fun supportPost(n: Long, body: String): SupportSendResult =
        supportSend("$baseUrl/api/tv/support/tickets/$n/messages", body)

    private suspend fun supportSend(url: String, body: String): SupportSendResult {
        val r = client.post(url) {
            auth()
            jsonBody(json.encodeToString(SupportPostRequest.serializer(), SupportPostRequest(body)))
        }
        if (!r.status.isSuccess()) return SupportSendResult.Refused(r.status.value)
        return SupportSendResult.Sent(json.decodeFromString<SupportThread>(r.bodyAsText()))
    }

    // ─── DEB-4843 — the viewer's Samsung TV install requests (DEB-4842 FR-2) ─────────────────────────────

    /** `GET /api/tv/samsung-requests` — this viewer's requests, newest first. */
    suspend fun samsungTvRequests(): List<SamsungTvRequest> {
        val r = client.get("$baseUrl/api/tv/samsung-requests") { auth() }
        r.assertSuccess()
        return json.decodeFromString<SamsungTvRequestList>(r.bodyAsText()).requests
    }

    /** `POST /api/tv/samsung-requests` — 201 for a new request, 200 for the active one that already exists. */
    suspend fun samsungTvRequest(body: SamsungTvRequestCreate): SamsungTvRequest {
        val r = client.post("$baseUrl/api/tv/samsung-requests") {
            auth()
            jsonBody(json.encodeToString(SamsungTvRequestCreate.serializer(), body))
        }
        r.assertSuccess()
        return json.decodeFromString<SamsungTvRequest>(r.bodyAsText())
    }

    /** `DELETE /api/tv/samsung-requests/{id}` — withdraws a Requested row; the server's row comes back. */
    suspend fun samsungTvWithdraw(id: Long): SamsungTvRequest {
        val r = client.delete("$baseUrl/api/tv/samsung-requests/$id") { auth() }
        r.assertSuccess()
        return json.decodeFromString<SamsungTvRequest>(r.bodyAsText())
    }

    private fun HttpRequestBuilder.wsAuth(token: String) {
        if (!WS_TOKEN_IN_QUERY) headers { append(HttpHeaders.Authorization, "Bearer $token") }
    }

    // ─── Helpers ─────────────────────────────────────────────────────────────

    private fun HttpRequestBuilder.auth() {
        identify()
        val token = deviceToken() ?: return
        headers { append(HttpHeaders.Authorization, "Bearer $token") }
    }

    // R252 (FR-R252-2) — every request says which build and which platform it comes from, so the backend
    // can store it and forward the truth to Jellyfin (224). Two headers, never a login-body field: a
    // device token outlives the build that minted it, so the only truthful moment is each request. The
    // version comes from raviloVersion() alone — no caller can pass a different one.
    private fun HttpRequestBuilder.identify() {
        headers { identityHeaders(raviloVersion(), platform, appLanguage()).forEach { (name, value) -> append(name, value) } }
    }

    private fun HttpRequestBuilder.jsonBody(body: String) {
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    private suspend fun HttpResponse.assertSuccess() {
        if (!status.isSuccess()) {
            throw TvApiError.Http(
                status.value,
                bodyAsText(),
                // R237 — only the delta-seconds form; the HTTP-date form is legal but nothing in this
                // server emits it, and a misparse would be worse than falling back to our own backoff.
                retryAfterSeconds = headers[HttpHeaders.RetryAfter]?.toIntOrNull(),
            )
        }
    }

    // Returns the JSON-quoted form of this string (surrounds with `"`, escapes `\` and `"`).
    private fun String.jsonStr(): String = buildString {
        append('"')
        for (ch in this@jsonStr) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                else -> append(ch)
            }
        }
        append('"')
    }
}

/** DEB-5781 — the two events that end a socket's own sign-in, each to its own callback and to nothing else. */
internal suspend fun routeSignInEnded(type: String, onSignedOut: suspend () -> Unit, onSignInRemoved: suspend () -> Unit) {
    when (type) {
        "signed_out" -> onSignedOut()
        "sign_in_removed" -> onSignInRemoved()
    }
}
