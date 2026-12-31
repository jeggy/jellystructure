package dev.jellystructure.server

import dev.jellystructure.bazarr.fixChangedPush
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.SessionService
import dev.jellystructure.io.FileIo
import dev.jellystructure.log.Logger
import dev.jellystructure.media.ActivityLog
import dev.jellystructure.auth.installAuthPlugin
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.tmdb.TmdbClient
import dev.jellystructure.tmdb.TmdbPacingStats
import dev.jellystructure.media.MediaHistory
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.Scanner
import dev.jellystructure.media.ScanTracker
import dev.jellystructure.server.routes.ownPeopleRoutes
import dev.jellystructure.server.routes.artworkSnapshotRoutes
import dev.jellystructure.server.routes.artworkMissingRoutes
import dev.jellystructure.server.routes.artworkStudioRoutes
import dev.jellystructure.server.routes.artworkStyleRoutes
import dev.jellystructure.server.routes.invitePageRoute
import dev.jellystructure.server.routes.samsungDirectPlayRoutes
import dev.jellystructure.server.routes.activityRoutes
import dev.jellystructure.server.routes.publishRoutes
import dev.jellystructure.server.routes.seedingRoutes
import dev.jellystructure.server.routes.fileFixRoutes
import dev.jellystructure.server.routes.processingRoutes
import dev.jellystructure.server.routes.jellyfinCollectionsRoutes
import dev.jellystructure.server.routes.looseFilmRoutes
import dev.jellystructure.server.routes.extrasArrangeRoutes
import dev.jellystructure.server.routes.playbackSessionRoutes
import dev.jellystructure.server.routes.supportRoutes
import dev.jellystructure.server.routes.samsungTvRoutes
import dev.jellystructure.server.routes.audiobooksRoutes
import dev.jellystructure.server.routes.audiobooksTvRoutes
import dev.jellystructure.server.routes.musicRoutes
import dev.jellystructure.server.routes.musicTvRoutes
import dev.jellystructure.media.visibleTo
import dev.jellystructure.server.routes.aiPageRoutes
import dev.jellystructure.server.routes.aiRoutes
import dev.jellystructure.server.routes.autofetchRoutes
import dev.jellystructure.server.routes.authRoutes
import dev.jellystructure.server.routes.bazarrRoutes
import dev.jellystructure.server.routes.configureConfigRoutes
import dev.jellystructure.server.routes.jellyfinRoutes
import dev.jellystructure.server.routes.jobsRoutes
import dev.jellystructure.server.routes.liveTvRoutes
import dev.jellystructure.tv.LiveTvService
import dev.jellystructure.server.routes.mediaRoutes
import dev.jellystructure.server.routes.setupRoutes
import dev.jellystructure.server.routes.containerConversionRoutes
import dev.jellystructure.server.routes.trackRoutes
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.LogoDownloader
import dev.jellystructure.server.routes.metadataRoutes
import dev.jellystructure.server.routes.segmentRoutes
import dev.jellystructure.server.routes.triageRoutes
import dev.jellystructure.server.routes.triageVersionKey
import dev.jellystructure.server.routes.dashboardRoutes
import dev.jellystructure.server.routes.DashboardService
import dev.jellystructure.server.routes.channelLogoAdminRoutes
import dev.jellystructure.server.routes.playbackActiveRoutes
import dev.jellystructure.server.routes.recentSearchRoutes
import dev.jellystructure.server.routes.tvRoutes
import dev.jellystructure.server.routes.tvSignInRoutes
import dev.jellystructure.server.routes.singleSignOnApiRoutes
import dev.jellystructure.server.routes.singleSignOnReturnRoute
import dev.jellystructure.arr.AcquisitionService
import dev.jellystructure.arr.ArrClient
import dev.jellystructure.arr.ArrPing
import dev.jellystructure.arr.ArrRescanService
import dev.jellystructure.server.routes.acquisitionRoutes
import dev.jellystructure.server.routes.remoteRoutes
import dev.jellystructure.server.routes.apiKeyManagementRoutes
import dev.jellystructure.server.routes.monitorRoutes
import dev.jellystructure.server.routes.monitorTokenManagementRoutes
import dev.jellystructure.server.routes.webhookRoutes
import dev.jellystructure.server.routes.subtitleCheckRoutes
import dev.jellystructure.server.routes.suggestionsRoutes
import dev.jellystructure.torrent.QBittorrentClient
import dev.jellystructure.torrent.SeedingGuard
import dev.jellystructure.torrent.SeedingSnapshot
import dev.jellystructure.tv.BrowseService
import dev.jellystructure.tv.DetailService
import dev.jellystructure.tv.HomeFeedService
import dev.jellystructure.tv.RaviloArtworkService
import dev.jellystructure.tv.PlaybackService
import dev.jellystructure.tv.ChannelLogoStore
import dev.jellystructure.tv.RaviloConfigService
import dev.jellystructure.tv.RaviloDeviceService
import dev.jellystructure.tv.TvEventBus
import dev.jellystructure.tv.tvTokenForClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.CacheControl
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.util.AttributeKey
import kotlinx.serialization.json.Json
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.autohead.AutoHeadResponse
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.path
import io.ktor.server.response.cacheControl
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.RoutingRoot
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toKString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlin.time.TimeSource
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import platform.posix.exit
import platform.posix.fgets
import platform.posix.pclose
import platform.posix.popen


/** Phase 273 — what the subtitle check's routes need, built in `Main.kt`. */
class SubtitleCheckWiring(
    val db: dev.jellystructure.db.JellystructureDb,
    val checks: dev.jellystructure.subtitles.SubtitleCheckService,
    val steering: dev.jellystructure.bazarr.BazarrSteering?,
    val hook: dev.jellystructure.bazarr.SubtitleHook?,
    val advisor: dev.jellystructure.advisor.BazarrAdvisorService?,
)

fun startServer(
    configStore: ConfigStore,
    sessionService: SessionService,
    deviceService: RaviloDeviceService,
    raviloConfigService: RaviloConfigService,
    channelLogoStore: ChannelLogoStore,
    homeFeedService: HomeFeedService,
    browseService: BrowseService,
    detailService: DetailService,
    playbackService: PlaybackService,
    jellyfinClient: JellyfinClient,
    mediaStore: MediaStore,
    scanner: Scanner,
    artworkDownloader: ArtworkDownloader,
    tmdbClient: TmdbClient,
    scanTracker: ScanTracker,
    mediaHistory: MediaHistory,
    activityLog: ActivityLog,
    broadcaster: WsBroadcaster,
    frontendDir: String,
    raviloWebDir: String? = null,
    port: Int,
    scanDispatcher: CoroutineDispatcher,
    effectiveScanThreads: Int,
    jsTagStore: JsTagStore,
    seedingGuard: SeedingGuard,
    seedingSnapshot: SeedingSnapshot,
    logoDownloader: LogoDownloader,
    qbClient: QBittorrentClient? = null,
    arrClient: ArrClient? = null,
    arrRescan: ArrRescanService? = null,
    sonarrEnrich: dev.jellystructure.arr.SonarrEnrichService? = null,
    acquisitionService: AcquisitionService? = null,
    seerrClient: dev.jellystructure.seerr.SeerrClient? = null,
    suggestionService: dev.jellystructure.suggestions.SuggestionService? = null,
    publishQueue: dev.jellystructure.publish.PublishQueue? = null,   // Phase 307
    looseFilms: dev.jellystructure.media.LooseFilmsService? = null,   // Phase 316
    bazarrClient: dev.jellystructure.bazarr.BazarrClient? = null,
    lidarrClient: dev.jellystructure.arr.LidarrClient? = null,   // Phase 284
    tvEventBus: TvEventBus,
    imageProxyService: RaviloArtworkService? = null,
    artworkSnapshots: dev.jellystructure.media.ArtworkSnapshots? = null,   // DEB-10841 (studio FR-2.7)
    artworkVault: dev.jellystructure.media.ArtworkVault? = null,   // DEB-10842 (studio FR-14) — recipes and *Previous*
    artworkStyles: dev.jellystructure.media.ArtworkStyleStore? = null,   // DEB-10843 (studio FR-11.5)
    mediaJobQueue: dev.jellystructure.media.MediaJobQueue,
    sessionBridge: dev.jellystructure.tv.JellyfinSessionBridge,
    apiKeyStore: dev.jellystructure.auth.ApiKeyStore,
    monitorTokenStore: dev.jellystructure.auth.MonitorTokenStore,   // DEB-8533
    monitorHub: dev.jellystructure.monitor.MonitorHub,   // DEB-8533 (FR-7–FR-14)
    monitorImages: dev.jellystructure.monitor.MonitorImages? = null,   // DEB-9226 (FR-33)
    realtimeIngest: dev.jellystructure.media.RealtimeIngestService,
    dirtyItemStore: dev.jellystructure.media.DirtyItemStore,
    fdWatchdog: dev.jellystructure.ops.FdWatchdog,
    imdbClient: dev.jellystructure.imdb.ImdbClient,
    upcomingService: dev.jellystructure.tv.UpcomingService? = null,
    requestLanguageService: dev.jellystructure.arr.RequestLanguageService? = null,
    requestIntentStore: dev.jellystructure.seerr.RequestIntentStore? = null,
    requestLifecycleService: dev.jellystructure.seerr.RequestLifecycleService? = null,
    liveTvService: LiveTvService,
    fingerprintService: dev.jellystructure.media.FingerprintService,
    mediaSegmentStore: dev.jellystructure.media.MediaSegmentStore,
    playbackQoeStore: dev.jellystructure.tv.PlaybackQoeStore,
    // Phase 258 (FR-258-2) — the events-socket connect trigger; null only in tests that build no reconciler.
    devicePolicyReconciler: dev.jellystructure.tv.DevicePolicyReconciler? = null,
    // DEB-2675 (FR-6, FR-9) — the users removed in the last seven days, for Users & devices; null only in tests that build none.
    goneUserRemoval: dev.jellystructure.tv.GoneUserRemoval? = null,
    // DEB-5842 (FR-10) — the viewer's last ten searches; null only in tests that build none (the three routes are then absent).
    recentSearchStore: dev.jellystructure.tv.RecentSearchStore? = null,
    // DEB-8694 (DEB-8652 FR-3) — the person page's profile; null only in tests that build none (the route is then absent).
    personProfileService: dev.jellystructure.tv.PersonProfileService? = null,
    // DEB-2518 (FR-7) — the Dashboard's filter-tag rows; null only in tests that build none.
    filterTagCheck: dev.jellystructure.media.FilterTagCheck? = null,
    // DEB-2518 (FR-12) — the Dashboard's *single-sign-on account with no tag filter* row; null only in tests that build none.
    unfilteredSsoAccounts: dev.jellystructure.tv.UnfilteredSsoAccounts? = null,
    // R303 (FR-R303-2) — the remote play push's title/kicker/series/logo; null = kind + title only.
    playPushResolver: dev.jellystructure.tv.PlayPushResolver? = null,
    // Phase 218 — the cast service (hand-off, ceiling, reachability, status) and the receiver bundle dir.
    castService: dev.jellystructure.tv.CastService? = null,
    castDir: String? = null,
    // DEB-9214 (a-samsung-tv-takes-its-app-from-the-server FR-2) — the image's Samsung screen build, served at /screen/**; null = those paths answer 404.
    screenBuild: ScreenBuild? = null,
    // Phase 236 (FR-236-2) — the receiver-shows-a-code pairing flow.
    screenPairingService: dev.jellystructure.tv.ScreenPairingService? = null,
    // DEB-2233 (FR-2/FR-3) — a TV signs in from another device's approval.
    tvSignInService: dev.jellystructure.tv.TvSignInService? = null,
    // DEB-2233 (FR-8 to FR-11, FR-13) — single sign-on: the providers, start, claim, and the identity provider's return.
    singleSignOnService: dev.jellystructure.tv.SingleSignOnService? = null,
    // Phase 273 — the subtitle check, its Bazarr side and their routes; null in contexts that build none.
    subtitleCheckWiring: SubtitleCheckWiring? = null,
    // Phase 275 — the music library (its store, its scan) and the routes that read it.
    musicPipeline: dev.jellystructure.media.MusicPipeline? = null,
    // R368 — the playback sessions' per-viewer lists and fan-out; null in contexts that build none.
    sessionPublisher: dev.jellystructure.tv.SessionPublisher? = null,
    // 320 — the support lane; null in contexts that build none. Its routes answer 404/409 while unavailable (FR-320-1).
    supportService: dev.jellystructure.support.SupportService? = null,
    samsungRequests: dev.jellystructure.samsung.SamsungTvRequests? = null,
    samsungRelease: dev.jellystructure.samsung.SamsungTvRelease? = null,
    // DEB-1664 (FR-9) — when each processing feature last ran.
    processingRuns: dev.jellystructure.media.ProcessingRuns? = null,
    // DEB-2197 (DEB-1664, FR-12) — what Activity shows and the pushes that keep it current.
    processingActivity: dev.jellystructure.server.routes.ProcessingActivityService? = null,
    // DEB-2476 (DEB-2474, FR-12) — Auto-fetch's engine and routes; null in contexts that build none.
    autofetch: dev.jellystructure.autofetch.AutofetchRuntime? = null,
    // DEB-4074 (DEB-4032, FR-3) — Jellyfin's collections; a scan these routes start re-reads them.
    jellyfinCollections: dev.jellystructure.media.JellyfinCollections? = null,
): suspend () -> Unit {
    // Fire-and-forget work (scans, NFO/artwork pushes, image fetches) runs as appScope.launch{}.
    // On Kotlin/Native an exception escaping a launched coroutine reaches the global handler and
    // ABORTS the whole process (SIGABRT/134). A SupervisorJob keeps siblings alive, but only a
    // CoroutineExceptionHandler stops the abort: log it and keep the server running.
    val appScope = CoroutineScope(SupervisorJob() + CoroutineExceptionHandler { _, e ->
        Logger.errorNow("Uncaught background coroutine exception (server kept alive): ${e.message}")
        Logger.errorNow(e.stackTraceToString(), inActivity = false)
    })
    // Ktor 3.x: the port-based embeddedServer overloads have no `configure` param — the configure
    // variant takes an environment + explicit connectors instead.
    val engine = embeddedServer(
        CIO,
        configure = {
            connectors.add(io.ktor.server.engine.EngineConnectorBuilder().apply { this.port = port })
            // Phase 118 (FR C.6), lowered by Phase 129 (FR-OPS1 §B.2) — the only inbound FD knob CIO
            // Native exposes. Trims idle keep-alive connections so they don't sit on the FD budget
            // twice as fast as before; a reverse proxy is the real concurrency cap for any internet-
            // facing deployment.
            connectionIdleTimeoutSeconds = 10
        },
    ) {
        // FR-235-5 — every GET route also answers HEAD with the same headers and no body (the plugin
        // runs the GET handler and strips the body at response time; it changes nothing about GET,
        // POST or any other method). Installed backend-wide rather than scoped to just /tv/**/cast/**
        // — scoping would mean restructuring those three route blocks under a route(...) parent for no
        // behavioural gain, since "an API route now also answers HEAD, body-free" has no downside.
        install(AutoHeadResponse)
        // FR-6 (DEB-5847): one INFO line for an /api request whose handler took over 1 s.
        val slowStart = AttributeKey<TimeSource.Monotonic.ValueTimeMark>("slowRequestStart")
        monitor.subscribe(RoutingRoot.RoutingCallStarted) { call ->
            call.attributes.put(slowStart, TimeSource.Monotonic.markNow())
        }
        monitor.subscribe(RoutingRoot.RoutingCallFinished) { call ->
            val mark = call.attributes.getOrNull(slowStart) ?: return@subscribe
            val line = slowRequestLine(
                call.request.local.method.value, routeTemplate(call.route.toString()),
                call.response.status()?.value ?: 0, mark.elapsedNow().inWholeMilliseconds,
            )
            if (line != null) appScope.launch { Logger.info(line, "slow-request") }
        }
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        install(WebSockets) {
            pingPeriodMillis = 30_000L
            timeoutMillis = 15_000L
        }
        // Phase 118 (FR A.1) — CIO already isolates a handler exception from crashing the process; this
        // makes it observable and consistent instead of a bare connection drop.
        install(StatusPages) {
            // Security fix (2026-08-02 review, findings H2/M4) — these two are expected, "the request
            // isn't allowed" outcomes from PlaybackService, not bugs; give them their own status codes
            // instead of falling through to the generic 500 below (which is what the try/catch blocks
            // this replaced would have produced too, just duplicated at every call site).
            exception<dev.jellystructure.tv.JellyfinReauthRequiredException> { call, cause ->
                call.respond(HttpStatusCode.Conflict, mapOf("error" to (cause.message ?: "Re-authentication required")))
            }
            exception<dev.jellystructure.tv.PlaybackForbiddenException> { call, cause ->
                call.respond(HttpStatusCode.Forbidden, mapOf("error" to (cause.message ?: "Forbidden")))
            }
            // Phase 218 (FR-218-8) — a cast past `max_sessions`: phase 182's own shape, 503 + Retry-After,
            // which the receiver renders as its busy state and the phone's remote mirrors.
            exception<dev.jellystructure.tv.CastCeilingException> { call, cause ->
                call.response.headers.append(HttpHeaders.RetryAfter, cause.retryAfterSeconds.toString())
                call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to (cause.message ?: "all cast sessions in use")))
            }
            // Phase 182 (FR-182-8) — a request-path caller that hit OutboundHttp/ProcessGate's bounded
            // interactive-acquire timeout and had no withTimeoutOrNull of its own to degrade through
            // (most do — HomeFeedService/DetailService/BrowseService's existing hydration timeouts).
            // 503 + Retry-After, not the generic 500 below: this is "the server is busy, try again
            // shortly," not an application bug.
            exception<dev.jellystructure.OutboundHttp.GateTimeoutException> { call, cause ->
                call.response.headers.append(HttpHeaders.RetryAfter, "2")
                call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to (cause.message ?: "server busy")))
            }
            exception<dev.jellystructure.ops.ProcessGate.GateTimeoutException> { call, cause ->
                call.response.headers.append(HttpHeaders.RetryAfter, "2")
                call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to (cause.message ?: "server busy")))
            }
            exception<Throwable> { call, cause ->
                // Phase 219 (FR-219-5) — a TV hanging up its event socket (ECONNRESET during the upgrade
                // or close handshake, thrown OUTSIDE the handler's own frame loop) is lifecycle, not a
                // server error: one INFO line with the device, no Activity entry, no 500. 43 a day
                // were landing in the Activity log as errors before this.
                if (call.request.path().startsWith("/api/tv/events")) {
                    // Phase 256 (dev review item 2) — the same `token ?: Authorization` the route's top
                    // reads: R293 moved Android's token into the header, and this line would otherwise
                    // read `device=unknown` for every TV. Same one-line shape as the handler's close.
                    val token = call.request.queryParameters["token"]?.takeIf { it.isNotBlank() }
                        ?: call.request.headers["Authorization"]?.removePrefix("Bearer ")?.takeIf { it.isNotBlank() }
                    val device = token?.let { deviceService.validateDeviceToken(it) }
                    Logger.info("TV events: device ${device?.deviceId ?: "unknown"} closed user=${device?.jellyfinUserId ?: "unknown"} open=0s cause=${dev.jellystructure.tv.EventsCloseCause.classify(null, cause, false)}", "tv")
                    runCatching { call.respond(HttpStatusCode.OK) }
                    return@exception
                }
                // DEB-1498 — the class as well as the message. A Kotlin/Native `NullPointerException` (what a
                // concurrently-grown shared `HashMap` throws, phase 294) carries a null message, so this line
                // read `Unhandled route exception on /api/tv/facets/summary: null` and named neither what threw
                // nor what kind of throw it was. `simpleName` is always there.
                // DEB-7047 (FR-1) — a client that hung up mid-response is lifecycle, not an error: [logRouteException] writes
                // one INFO line outside the Activity ring, and there is nobody left to send a 500 to.
                if (logRouteException(dev.jellystructure.tv.redactedPath(call.request.path()), cause)) return@exception
                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "internal server error"))
            }
            status(HttpStatusCode.NotFound) { call, status ->
                call.respond(status, mapOf("error" to "not found"))
            }
            status(HttpStatusCode.MethodNotAllowed) { call, status ->
                call.respond(status, mapOf("error" to "method not allowed"))
            }
        }
        // Phase 247 (FR-247-3, FR-247-4) — CORS is installed at the routing root (below), not here: Ktor refuses a
        // route-scoped install beside an application-level one, and the token-only routes need their own. The
        // policy and its history (finding M1) live in CorsPolicy.kt.
        val corsOrigins = corsAllowedOrigins()

        // DEB-8533 (FR-5) — the monitor token's limiter: 60 HTTP requests a minute per token, keyed by the token's id.
        val monitorLimiter = dev.jellystructure.auth.LoginRateLimiter(maxAttempts = 60)
        installAuthPlugin(sessionService, validateDeviceToken = { token, appVersion, platform -> deviceService.validateDeviceToken(token, appVersion, platform) }, validateApiKey = { apiKeyStore.validate(it) },
            validateSeatToken = { token -> supportService?.checkSeatToken(token) ?: dev.jellystructure.auth.SeatTokenCheck.Invalid },
            validateMonitorToken = { monitorTokenStore.validate(it) }, monitorLimiter = monitorLimiter, monitorImageLimiter = dev.jellystructure.auth.LoginRateLimiter(maxAttempts = 120), monitorSocketsFull = { monitorHub.socketsFull(it) },
            corsOriginFor = { path, origin -> admittedCorsOrigin(path, origin, corsOrigins) })

        // Security fix (2026-08-02 review, finding H4) — shared between /api/auth/login and
        // /api/tv/login; see LoginRateLimiter's doc comment.
        //
        // Phase 197 (FR-197-5) — the cap is overridable ONLY so the e2e stack can raise it; the
        // default is unchanged at LoginRateLimiter's own 5-per-60s and no deployment sets this. The
        // whole Playwright suite shares one backend, so its ~5 logins per run already sit on the
        // limit; a single flaky test retrying re-runs a `beforeAll` and pushes it over, which then
        // fails an unrelated later spec at its login step and reads as that spec being broken. That
        // is exactly how it presented: shell-layout's screenshot assertions never ran (0 ms) because
        // `login()` timed out waiting for the dashboard. The specs already log in once per file to
        // stay under the cap (see shell-layout.spec.ts's header); retries defeat that by design.
        val loginRateLimiter = dev.jellystructure.auth.LoginRateLimiter(
            maxAttempts = dev.jellystructure.env("LOGIN_RATE_LIMIT_MAX", "5").toIntOrNull() ?: 5,
        )

        // Security fix (2026-08-02 review, finding M8) — no security response headers were sent at
        // all. HSTS is safe to send unconditionally: browsers only ever act on it when it arrives over
        // an actually-secure connection (RFC 6797), and this server is designed to sit behind a
        // TLS-terminating reverse proxy anyway (see D1 in the deployment guide) — it's a no-op until
        // then, not a footgun. The CSP here is deliberately permissive enough for a Kotlin/WASM SPA
        // (needs 'wasm-unsafe-eval'/'unsafe-eval' to instantiate its own compiled module, and this
        // codebase's admin UI leans on inline styles).
        //
        // Security fix (FR-167-3/4, 2026-08-17) — this CSP was never checked in a real browser and was
        // wrong in two ways, both confirmed live: (1) wf.css used to @import Space Grotesk/Sora/
        // JetBrains Mono from fonts.googleapis.com/fonts.gstatic.com, which style-src/font-src 'self'
        // silently blocked — the admin UI's entire type system was falling back to system fonts with no
        // visible error. Fixed by self-hosting the fonts (design/app/fonts/, wf.css) instead of
        // allowlisting the external host — one fewer third-party dependency for an internet-facing
        // service, and style-src/font-src stay 'self'. (2) No frame-src meant it inherited default-src
        // 'self', which blocks Ravilo's YouTube/Vimeo trailer <iframe> (TrailerEmbed.kt, R163) — added
        // below, scoped to exactly the two origins trailerEmbedUrl() ever constructs.
        intercept(ApplicationCallPipeline.Plugins) {
            call.response.headers.append("X-Content-Type-Options", "nosniff")
            call.response.headers.append("Referrer-Policy", "strict-origin-when-cross-origin")
            call.response.headers.append("Strict-Transport-Security", "max-age=31536000; includeSubDomains")
            // Phase 218 amendment (2026-09-18) — the Chromecast receiver is the one page here that MUST
            // load third-party script: Google's CAF framework (and the player libraries it pulls in)
            // comes from www.gstatic.com and cannot be self-hosted. Under the site-wide `script-src
            // 'self'` the framework was blocked, the receiver never started, and a TV that had accepted
            // the launch showed nothing while the phone sat on "Connecting…" — found on the first real
            // cast. The receiver is also embedded by some cast shells, so it carries no frame ban; it is
            // non-interactive (FR-R245-15), so there is nothing to clickjack.
            if (call.request.path().startsWith("/cast")) {
                call.response.headers.append("Content-Security-Policy", CAST_RECEIVER_CSP)
                proceed()
                return@intercept
            }
            call.response.headers.append("X-Frame-Options", "DENY")
            call.response.headers.append(
                "Content-Security-Policy",
                "default-src 'self'; " +
                    "script-src 'self' 'wasm-unsafe-eval' 'unsafe-eval'; " +
                    "style-src 'self' 'unsafe-inline'; " +
                    "img-src 'self' data: blob: https:; " +
                    "font-src 'self' data:; " +
                    "connect-src 'self' ws: wss: https:; " +
                    "media-src 'self' blob: https:; " +
                    // FR-235-6 — explicit rather than relying on the default-src 'self' fallback both
                    // already have, so a later tightening of default-src can't silently break the
                    // service worker or the PWA manifest (R263) on either serving path.
                    "manifest-src 'self'; " +
                    "worker-src 'self'; " +
                    "frame-src https://www.youtube-nocookie.com https://player.vimeo.com; " +
                    "object-src 'none'; " +
                    "frame-ancestors 'none'; " +
                    "base-uri 'self'",
            )
            proceed()
        }

        installGzipCompression()

        // Phase 129 (FR-OPS1 §B.2) — global load shed, earliest pipeline phase so a shed response
        // costs the least possible work (no routing, no auth, no handler — none of which would open
        // further FDs). Replaces the old image/TV-events-only shed. `Connection: close` (not just the
        // 503) is the point: it makes the inbound FD live ~one request cycle instead of being held
        // open by keep-alive while under pressure. `/api/health` stays reachable so monitoring can see
        // why everything else is 503ing. While `draining` (the FR-OPS1 §D controlled-restart path),
        // sheds unconditionally — even the shed threshold itself doesn't matter anymore, the process
        // is on its way out.
        intercept(ApplicationCallPipeline.Setup) {
            if (call.request.path() != "/api/health" && (fdWatchdog.draining || fdWatchdog.isOverShedThreshold)) {
                call.response.headers.append(HttpHeaders.Connection, "close")
                call.response.headers.append(HttpHeaders.RetryAfter, "5")
                call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "server under FD pressure, retry shortly"))
                finish()
            }
        }

        // Security fix (2026-08-02 review, finding M6) — no request body size limit existed anywhere;
        // unauthenticated handlers (`/api/auth/login`, `/api/tv/login`, `/api/setup`) call
        // `call.receive<T>()` on an unbounded body, so a multi-GB POST to any of them exhausts memory
        // pre-auth. Same early Setup phase as the FD-shed check above, so an oversized request is
        // rejected before routing/auth/handler do any work. This is a Content-Length pre-check (cheap,
        // catches the realistic "huge declared body" case); it can't catch a request that lies about
        // Content-Length via chunked transfer — Ktor Native's CIO engine exposes no lower-level
        // streaming cap to enforce that case here.
        intercept(ApplicationCallPipeline.Setup) {
            val path = call.request.path()
            val limit = if (path == "/api/auth/login" || path == "/api/tv/login" || path == "/api/setup") {
                16 * 1024L   // credentials/URLs — never legitimately more than a few hundred bytes
            } else {
                64 * 1024 * 1024L   // generous global ceiling (largest legitimate body is artwork upload)
            }
            val declaredLength = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
            if (declaredLength != null && declaredLength > limit) {
                call.respond(HttpStatusCode.PayloadTooLarge, mapOf("error" to "request body too large"))
                finish()
            }
        }

        routing {
            installCorsPolicies(corsOrigins)   // Phase 247 (FR-247-4) — the root policy, and the widget policy over the token-only routes
            route("/api") {
                get("/health") {
                    // Phase 118 (FR C.4) — FD count on the lightweight probe too, so a monitoring
                    // scraper hitting this endpoint every few seconds doesn't need the /full checks.
                    // Phase 129 (FR-OPS1 §A.2) — the last-computed census (only recomputed at/above the
                    // 700 warn threshold, so this stays cheap on a healthy server) rides along too.
                    val census = fdWatchdog.lastCensus
                    // Phase 182 (FR-182-9) — gate saturation, so "Ravilo requests are queuing behind
                    // background work" is an observable fact, not something only inferrable from a TV
                    // that does nothing. Cheap (plain atomic reads, no lock) — safe on every /health hit.
                    val outboundHttp = dev.jellystructure.OutboundHttp.stats()
                    val processGate = dev.jellystructure.ops.ProcessGate.stats()
                    // Phase 183 (FR-183-6) — the Activity page's "Outbound pacing" card; same cheap-probe
                    // reasoning as the gate stats above (plain spin-locked reads, safe on every hit).
                    val tmdbPacing = tmdbClient.pacingStats()
                    // Phase 203 (FR-203-6) — sweptAt() was computed since Phase 201 and surfaced
                    // nowhere; a slow or failing sweep was only diagnosable by reading container logs,
                    // which is how the 88s block was found in the first place. `null` means no sweep has
                    // completed yet for this process (cold cache) — distinct from a real past timestamp.
                    val mkvHealthSweptAt = dev.jellystructure.media.MkvHealthCache.sweptAt()
                    // Phase 213 (FR-213-7) — the state that mattered during the 2026-09-15 incident:
                    // jellystructure's own gates (outboundHttp/processGate above) all read idle while ten
                    // Jellyfin-side subtitle extractions saturated the disk, because that cost lands in
                    // Jellyfin's process where no gate here can see it. This can't measure that cost either
                    // — it only makes the count of outstanding requests jellystructure itself issued legible.
                    val jobQueues = mediaJobQueue.healthSnapshot()
                    // Phase 219 (FR-219-4) — the playback writer's queue and each refresher's last
                    // successful cycle per user, so a stale household is visible without reading logs.
                    val writerJson = playbackService.writerStats()?.toJson() ?: "null"
                    // Phase 313 (FR-313-8) — our own encoder: cards, sessions, jobs, fallbacks in the last hour.
                    val encoderJson = runCatching { playbackService.encoder.healthJson() }.getOrDefault("null")
                    fun ages(m: Map<String, Long>) = m.entries.joinToString(",", "{", "}") { "\"${it.key}\":${it.value}" }
                    val refreshersJson = """{"playstate_age_ms":${ages(dev.jellystructure.tv.PlaystateCache.refresherAges())},"continue_age_ms":${ages(homeFeedService.continueRefreshAges())}}"""
                    // Phase 243 (FR-243-2) — the connected Jellyfin's version, last as observed by the
                    // public probe. Latched, never fetched here: this endpoint is hit every 30s by the
                    // container HEALTHCHECK and must make no outbound call. `null` means nothing has
                    // successfully probed Jellyfin yet in this process.
                    // Phase 238 (FR-238-3) — COUNTS only here. This endpoint is unauthenticated
                    // (AuthPlugin exempts it for the container's own HEALTHCHECK), so a per-device list
                    // of ids and failure reasons would be world-readable — which on this household's
                    // internet-facing server means the internet. The per-device block lives on
                    // /api/health/full, which is authenticated. Cheap: two spin-locked map reads.
                    val (bridgesConnected, bridgesFailing) = sessionBridge.healthCounts()
                    val jfVersion = dev.jellystructure.auth.JellyfinServerVersion.current()
                        ?.let { "\"${it.replace("\\", "\\\\").replace("\"", "\\\"")}\"" } ?: "null"
                    call.respondText(
                        """{"status":"ok","version":"${dev.jellystructure.ServerVersion.current.replace("\\", "\\\\").replace("\"", "\\\"")}","jellyfin_version":$jfVersion,"features":${dev.jellystructure.tv.serverFeaturesJson()},"fd_count":${fdWatchdog.currentCount},"fd_high_water_mark":${fdWatchdog.highWaterMark},"fd_census":${census?.toJson() ?: "null"},""" +
                            """"outbound_http_gate":${outboundHttp.toJson()},"process_gate":${processGate.toJson()},""" +
                            """"tmdb_pacing":${Json.encodeToString(TmdbPacingStats.serializer(), tmdbPacing)},""" +
                            """"mkv_health_swept_at":${mkvHealthSweptAt ?: "null"},"job_queues":${jobQueues.toJson()},""" +
                            """"playback_writer":$writerJson,"encoder":$encoderJson,"refreshers":$refreshersJson,""" +
                            """"session_bridges":{"connected":$bridgesConnected,"failing":$bridgesFailing},""" +
                            """"tv_image":${imageProxyService?.stats()?.toJson() ?: "null"},""" +
                            // Phase 276 (FR-276-2) — the two fixed-rate hosts, beside TMDB's learned one.
                            """"musicbrainz_pacing":${musicPipeline?.matcher?.mb?.limiter?.stats()?.let { Json.encodeToString(dev.jellystructure.model.PacingStats.serializer(), it) } ?: "null"},""" +
                            """"acoustid_pacing":${musicPipeline?.matcher?.acoustId?.limiter?.stats()?.let { Json.encodeToString(dev.jellystructure.model.PacingStats.serializer(), it) } ?: "null"},""" +
                            // Phase 275 (FR-275-6) — null when no music library is mapped. Counts only.
                            """"music":${musicPipeline?.takeIf { dev.jellystructure.music.MusicScanner.musicLibraries(configStore.current).isNotEmpty() }?.store?.health()?.let { Json.encodeToString(dev.jellystructure.model.MusicHealth.serializer(), it) } ?: "null"},""" +
                            // Phase 280 (FR-280-7) — null when no books library is mapped. Counts only.
                            """"audiobooks":${musicPipeline?.audiobooks?.takeIf { dev.jellystructure.audiobooks.AudiobooksScanner.audiobookLibraries(configStore.current).isNotEmpty() }?.let { b -> HEALTH_JSON.encodeToString(dev.jellystructure.model.AudiobooksHealthDto.serializer(), dev.jellystructure.server.routes.audiobooksHealth(b.store, b)) } ?: "null"},""" +
                            // DEB-5709 (FR-5) — counts only; the in-memory list, no outbound call.
                            """"catalog":${catalogHealthJson(mediaStore)},""" +
                            """"memory":${dev.jellystructure.ops.MemoryStats.snapshot().toJson()}}""",
                        ContentType.Application.Json,
                    )
                }

                playbackActiveRoutes()   // Phase 178 §FR-178-1, DEB-1824

                get("/health/full") {
                    val checks = mutableListOf<HealthCheck>()
                    val cfg = configStore.current
                    // Phase 118 (FR C.4) — the FD budget itself. The 1024 ceiling is glibc's fd_set
                    // compile-time constant (FD_SETSIZE) — Ktor Native's selector crashes the whole
                    // process the moment any fd number reaches it (KTOR-8703, unfixed upstream).
                    val fdCount = fdWatchdog.currentCount
                    checks.add(HealthCheck(
                        "File descriptors",
                        fdCount < 700,
                        "$fdCount open (high water ${fdWatchdog.highWaterMark}) — warns at 700, alerts at 900, sheds load above 950, hard ceiling 1024",
                    ))
                    // Jellyfin connectivity
                    val jfOk = if (cfg.apiKeys.jellyfinUrl.isNotBlank() && cfg.apiKeys.jellyfinToken.isNotBlank()) {
                        runCatching { jellyfinClient.testConnection(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken) }.getOrDefault(false)
                    } else false
                    checks.add(HealthCheck("Jellyfin", jfOk, if (cfg.apiKeys.jellyfinUrl.isBlank()) "URL not configured" else if (jfOk) "Connected to ${cfg.apiKeys.jellyfinUrl}" else "Connection failed"))
                    // Phase 243 (FR-243-3) — below the floor is a visible finding, not a crash. The
                    // check above just refreshed the latched version (testConnection reads the public
                    // probe's body), so this is a pure comparison. An unknown version is NOT a failure:
                    // "we haven't asked yet" must never render as "your server is too old".
                    val jfVersionSeen = dev.jellystructure.auth.JellyfinServerVersion.current()
                    checks.add(HealthCheck(
                        "Jellyfin version",
                        !dev.jellystructure.auth.JellyfinServerVersion.isBelowFloor(jfVersionSeen),
                        when {
                            jfVersionSeen == null -> "not reported yet — jellystructure targets ${dev.jellystructure.auth.JellyfinServerVersion.FLOOR_MAJOR}.0 and later"
                            dev.jellystructure.auth.JellyfinServerVersion.isBelowFloor(jfVersionSeen) ->
                                dev.jellystructure.auth.JellyfinServerVersion.belowFloorDetail(jfVersionSeen)
                            else -> "Jellyfin $jfVersionSeen (supported: ${dev.jellystructure.auth.JellyfinServerVersion.FLOOR_MAJOR}.0 and later)"
                        },
                    ))
                    // Check managed Jellyfin libraries for settings that conflict with Jellystructure
                    // taking over metadata management (e.g. NFO Metadata Saver overwrites our NFO files).
                    // Phase 242 FR-242-6 — one resolver, both consumers. This used to build its own
                    // managed set (`filter { !it.skip }`, no `jellyfinId` condition) and re-implement the
                    // NFO test inline, so the health endpoint and the advisor could disagree about which
                    // libraries this product manages and about what counts as a conflict. Both now come
                    // from JellyfinAdvisorService. Adopting the advisor's stricter gate is an intentional
                    // behaviour change: a mapping with a blank `jellyfinId` names no Jellyfin library.
                    if (jfOk) {
                        val managedIds = dev.jellystructure.advisor.JellyfinAdvisorService.managedJellyfinIds(cfg)
                        val jfLibs = runCatching { jellyfinClient.getLibraries(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken) }.getOrDefault(emptyList())
                        for (lib in jfLibs.filter { it.id in managedIds }) {
                            for (f in dev.jellystructure.advisor.JellyfinAdvisorService.metadataOwnershipFindings(lib, keptOut = cfg.libraries.any { it.jellyfinId == lib.id && dev.jellystructure.media.LibraryMatching.keptOut(it) } || dev.jellystructure.advisor.JellyfinAdvisorService.isHomeVideosLibrary(lib))) {
                                checks.add(HealthCheck(
                                    name = "Jellyfin library: ${lib.name}",
                                    ok = false,
                                    detail = "${f.summary} — ${f.costHere} Fix: ${f.navigationPath} → ${f.fieldLabel}",
                                ))
                            }
                        }
                    }
                    // Phase 244 FR-244-8 — the advisor is the human surface, the health endpoint the
                    // machine-readable one, and they read the same probe so they cannot disagree. Same
                    // reasoning as 242's FR-242-6 directly above.
                    if (jfOk) {
                        for (f in dev.jellystructure.advisor.JellyfinAdvisorService.exposureCheck(jellyfinClient, cfg)) {
                            if (f.severity == dev.jellystructure.advisor.JellyfinAdvisorService.INFO) continue
                            checks.add(HealthCheck(
                                name = "Jellyfin exposure",
                                ok = false,
                                detail = "${f.summary} — ${f.costHere} Fix: ${f.navigationPath} → ${f.fieldLabel}",
                            ))
                        }
                    }
                    // TMDB key
                    // Security fix (2026-08-02 review, finding L11) — this used to shell out via curl
                    // with the key on the command line (visible in /proc/*/cmdline to any local user for
                    // the life of the call, and quote-stripped rather than escaped). The shared
                    // OutboundHttp client needs neither.
                    val tmdbKey = cfg.apiKeys.tmdbV3Key
                    val tmdbOk = if (tmdbKey.isNotBlank()) {
                        val result = runCatching {
                            dev.jellystructure.OutboundHttp.withPermit {
                                dev.jellystructure.OutboundHttp.client.get("https://api.themoviedb.org/3/configuration") {
                                    parameter("api_key", tmdbKey)
                                }.bodyAsText()
                            }
                        }.getOrNull()
                        result != null && !result.contains("\"status_code\":7") && !result.contains("\"status_code\":3")
                    } else false
                    checks.add(HealthCheck("TMDB API key", tmdbOk, if (tmdbKey.isBlank()) "Key not configured" else if (tmdbOk) "Valid" else "Invalid or unreachable"))
                    // Disk space
                    val dfOut = runShell("df -BM . 2>/dev/null | tail -1")
                    val freeMb = dfOut?.trim()?.split(Regex("\\s+"))?.getOrNull(3)?.trimEnd('M')?.toLongOrNull()
                    val diskOk = freeMb != null && freeMb > 1024
                    checks.add(HealthCheck("Disk space", diskOk, if (freeMb != null) "$freeMb MB free" else "Unknown"))
                    // mkvpropedit
                    val mkv = runShell("which mkvpropedit 2>/dev/null")?.trim()
                    checks.add(HealthCheck("mkvpropedit", !mkv.isNullOrBlank(), if (!mkv.isNullOrBlank()) mkv else "not found in PATH"))
                    // Phase 318 (FR-318-2) — beside the mkvpropedit check deliberately: mkvpropedit on
                    // PATH is necessary and not sufficient. Under the C locale it is installed, found,
                    // runs, and still refuses every matroska file whose path leaves ASCII — which the
                    // check above cannot tell you and this one can. Same sentence as the startup WARN,
                    // from CharacterEncoding.verdict, so the two surfaces cannot disagree.
                    val enc = dev.jellystructure.ops.CharacterEncoding.check()
                    checks.add(HealthCheck(dev.jellystructure.ops.CharacterEncoding.CHECK_NAME, enc.ok, enc.detail))
                    // ffprobe
                    val ffp = runShell("which ffprobe 2>/dev/null")?.trim()
                    checks.add(HealthCheck("ffprobe", !ffp.isNullOrBlank(), if (!ffp.isNullOrBlank()) ffp else "not found in PATH"))
                    // Radarr / Sonarr (Phase 54) — probed only when enabled; an unreachable *arr is a
                    // non-fatal warning (it never fail-closes anything, unlike the qBittorrent guard).
                    cfg.radarr?.takeIf { it.enabled }?.let { r ->
                        val p = if (arrClient != null && r.url.isNotBlank()) arrClient.ping(r.url, r.apiKey) else ArrPing(false, "URL not configured")
                        checks.add(HealthCheck("Radarr", p.ok, if (p.ok) "Connected" + (p.version?.let { " · v$it" } ?: "") else p.detail))
                    }
                    cfg.sonarr?.takeIf { it.enabled }?.let { s ->
                        val p = if (arrClient != null && s.url.isNotBlank()) arrClient.ping(s.url, s.apiKey) else ArrPing(false, "URL not configured")
                        checks.add(HealthCheck("Sonarr", p.ok, if (p.ok) "Connected" + (p.version?.let { " · v$it" } ?: "") else p.detail))
                    }
                    cfg.bazarr?.takeIf { it.enabled }?.let { b ->
                        val p = if (bazarrClient != null && b.url.isNotBlank()) bazarrClient.ping(b.url, b.apiKey) else ArrPing(false, "URL not configured")
                        checks.add(HealthCheck("Bazarr", p.ok, if (p.ok) "Connected" + (p.version?.let { " · v$it" } ?: "") else p.detail))
                    }
                    // Phase 181 (FR-181-4.2) — replaces the deleted JellyfinLibraryListener's connection
                    // check (that socket never delivered a usable event on this Jellyfin version — a
                    // false "connected" concealed a 23-day silence). The real signal is whether ANY
                    // realtime-ingest path has actually completed successfully recently, and whether the
                    // persistent dirty-set is backing up.
                    if (cfg.ingest.realtime) {
                        val last = realtimeIngest.lastSuccessfulIngestAt
                        val ageSec = last?.let { dev.jellystructure.nowEpochSec() - it }
                        val outstanding = dirtyItemStore.count()
                        // 6h — generous enough to never false-alarm a quiet household, tight enough to
                        // catch a silence like the 23-day one this phase was written to surface.
                        val healthy = last != null && (ageSec ?: Long.MAX_VALUE) < 6 * 3600
                        val detail = buildString {
                            append(if (last != null) "Last successful ingest ${ageSec}s ago" else "No successful ingest yet")
                            if (outstanding > 0) append(" · $outstanding item(s) awaiting retry")
                        }
                        checks.add(HealthCheck("Realtime ingest", healthy, detail))
                    }
                    // Phase 238 (FR-238-3) — the per-device bridge block, on the AUTHENTICATED
                    // endpoint. This is the signal that makes a dead bridge observable without reading
                    // container logs: before it, a permanently broken bridge produced one warn line and
                    // then silence for the life of the process.
                    call.respond(HealthFullResponse(checks, sessionBridge.healthSnapshot(), tvEventBus.unstableDevices()))
                }

                authRoutes(sessionService, jellyfinClient, configStore, loginRateLimiter)
                configureConfigRoutes(configStore, effectiveScanThreads, qbClient, arrClient, seerrClient, bazarrClient, tmdbClient, requestLanguageService, castService = castService, lidarrClient = lidarrClient, tvEventBus = tvEventBus, realtimeIngest = realtimeIngest,
                    // FR-314-20 (DEB-1009) — the versions library's one validate, on the press that configures it.
                    validateJellyfinLibraries = {
                        val cfg = configStore.current
                        cfg.apiKeys.jellyfinUrl.isNotBlank() &&
                            jellyfinClient.requestLibraryRefresh(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken)   // DEB-5540 (FR-3)
                    },
                    ssoProviders = { singleSignOnService?.providers().orEmpty() })   // DEB-6523 (FR-1)
                setupRoutes(configStore, jellyfinClient)
                jellyfinRoutes(configStore, jellyfinClient, mediaStore)
                // DEB-10842 (studio FR-5.1) — the one write the upload route, the studio's save and a restore share.
                val artworkWrites = dev.jellystructure.media.ArtworkAdminWrites(mediaStore, artworkDownloader, jellyfinClient, configStore, artworkVault)
                val titleRefreshRef = kotlin.concurrent.AtomicReference<dev.jellystructure.media.TitleRefresh?>(null)
                mediaRoutes(mediaStore, scanner, artworkDownloader, tmdbClient, appScope, scanTracker, broadcaster, jellyfinClient, configStore, mediaHistory, scanDispatcher, seedingGuard, seedingSnapshot, raviloConfigService, logoDownloader, arrRescan, sonarrEnrich, mediaJobQueue, imdbClient, fingerprintService, mediaSegmentStore, realtimeIngest, dirtyItemStore, imageProxyService = imageProxyService, musicPipeline = musicPipeline, processingRuns = processingRuns, jsTagStore = jsTagStore, jellyfinCollections = jellyfinCollections, onAgeRatingChanged = tvEventBus::notifyHomeChangedForAll, artworkWrites = artworkWrites, titleRefreshOut = titleRefreshRef)
                artworkSnapshots?.let { artworkSnapshotRoutes(mediaStore, it) }   // DEB-10841 (studio FR-2.7, FR-13.2)
                artworkSnapshots?.let { artworkStudioRoutes(mediaStore, artworkDownloader, artworkWrites, it, mediaHistory) }   // DEB-10842 (studio FR-5, FR-14)
                artworkStyles?.let { artworkStyleRoutes(it) }   // DEB-10843 (studio FR-11.5)
                artworkMissingRoutes(mediaStore, dev.jellystructure.media.ArtworkMissing(artworkDownloader))   // DEB-10843 (studio FR-12.5)
                jellyfinCollections?.let { jellyfinCollectionsRoutes(it, mediaStore, configStore, jellyfinClient) }   // DEB-4075 (DEB-4032, FR-5..FR-7)
                processingRoutes(configStore, processingRuns, mediaJobQueue, scanTracker, mediaStore, processingActivity) { itemId, featureId ->
                    mediaStore.resolve(itemId)?.let { item -> titleRefreshRef.value?.run(item, featureId, null, configStore.current) }
                }   // DEB-1664 (FR-9)
                activityRoutes(activityLog)
                aiRoutes(configStore, jellyfinClient, deviceService)   // Phase 270; DEB-2826 (FR-1.7)
                aiPageRoutes({ configStore.current }, { suggestionService?.available() == true })   // DEB-1253 (FR-2)
                autofetchRoutes(configStore, autofetch)   // DEB-2476 (FR-12)
                // Phase 285 — the Dashboard as one overview: one endpoint the page renders.
                val dashboardService = DashboardService(mediaStore, jellyfinClient, configStore, mediaHistory, mediaSegmentStore, musicPipeline, castService, playbackService,
                    suggestionService, subtitleCheckWiring, lidarrClient, publish = publishQueue, filterTags = filterTagCheck, unfilteredSso = unfilteredSsoAccounts, autofetch = autofetch) { realtimeIngest?.lastWebhookReceivedAt?.let { it * 1000 } }
                // DEB-2498 (FR-285-15/16/18) — the overview is built here in the background and held; the GET only reads it, and a landed build is pushed on /ws.
                // The change key also holds the config's hash: a saved setting (Bazarr on, a webhook, Lidarr…) changes rows without touching the library.
                dashboardService.start(appScope, { triageVersionKey(mediaStore, musicPipeline) + ":" + configStore.current.hashCode() }) { broadcaster.broadcast(dev.jellystructure.jobs.JobEvent.DashboardUpdated(it.dto.computedAt)) }
                dashboardRoutes(dashboardService, mediaHistory)
                triageRoutes(mediaStore, jellyfinClient, configStore, mediaHistory, seedingGuard, mediaSegmentStore, musicPipeline, awaitFirstBuild = { dashboardService.awaitFirstBuild() }, audioEditions = mediaJobQueue.audioEditions)   // DEB-7043 (FR-285-22) — the count is the Dashboard build's, held
                // DEB-6732 (FR-2) — a fix press moved: open pages are told at once (DEB-6817: never behind the overview rebuild); the held overview is rebuilt after, and its `DashboardUpdated` moves the Dashboard row.
                subtitleCheckWiring?.steering?.onFixChanged = fixChangedPush(appScope, { group -> broadcaster.broadcast(dev.jellystructure.jobs.JobEvent.SubtitleFixChanged(group)) }, { dashboardService.settleAfterAction() })
                publishQueue?.let { publishRoutes(it) }   // Phase 307 — the publish queue on the Dashboard
                seedingRoutes(mediaStore, mediaHistory, seedingSnapshot, configStore, appScope)   // Phase 315 — FR-315-4
                dev.jellystructure.filefix.FileFixService.current?.let { fileFixRoutes(it, appScope) }   // Phase 314
                looseFilms?.let { looseFilmRoutes(it, appScope) }   // Phase 316 — FR-316-3/-4
                dev.jellystructure.media.ExtrasArrangeService.current?.let { extrasArrangeRoutes(it, appScope) }   // DEB-11529 — Arrange extras
                segmentRoutes(mediaStore, mediaSegmentStore, configStore, fingerprintService, appScope, jellyfinClient, mediaJobQueue, mediaHistory)
                metadataRoutes(mediaStore, jsTagStore, logoDownloader, seedingSnapshot, configStore, musicPipeline?.let { dev.jellystructure.music.MusicJsTagService(it.store, jsTagStore, it.audiobooks?.store) }, imageProxyService,
                    lidarrTags = musicPipeline?.let { mp -> dev.jellystructure.music.MusicLidarrTags(mp.store, configStore, jsTagStore, read = { url, key -> lidarrClient?.trackFilePaths(url, key) }) },
                    liveTv = liveTvService)   // DEB-11491 (FR-4, FR-5)
                ownPeopleRoutes(mediaStore)   // DEB-11111 (DEB-11072 FR-11)
                trackRoutes(mediaStore, configStore, jellyfinClient, mediaHistory, seedingGuard, arrRescan, appScope, broadcaster, mediaJobQueue)
                containerConversionRoutes(mediaStore, mediaJobQueue, mediaHistory)   // DEB-2051 — FR-4, FR-6
                jobsRoutes(mediaJobQueue)
                remoteRoutes(deviceService, tvEventBus, mediaStore, apiKeyStore, screenPairingService, playPushResolver)
                apiKeyManagementRoutes(apiKeyStore)
                monitorTokenManagementRoutes(monitorTokenStore, monitorHub)   // DEB-8533
                monitorRoutes(monitorHub, monitorImages)   // DEB-8533 (FR-12–FR-14), DEB-9226 (FR-33)
                webhookRoutes(configStore, jellyfinClient, realtimeIngest, appScope, dirtyItemStore)
                subtitleCheckWiring?.let { w -> subtitleCheckRoutes(configStore, w.db, mediaStore, w.checks, w.steering, w.hook, w.advisor, settleDashboard = { dashboardService.settleAfterAction() }) }
                musicPipeline?.let { musicRoutes(configStore, it, appScope, mediaJobQueue, jellyfinClient, publishQueue, { mediaStore.allItems() }, jsTagStore, imageProxyService) }   // Phases 276–278 (+ 307)
                // Phases 280/281 — audiobooks: the Audiobooks kind, the Audiobook and Author pages.
                musicPipeline?.let { mp ->
                    audiobooksRoutes(configStore, mp, jellyfinClient, jsTagStore) { uid -> deviceService.allDevices().firstOrNull { it.jellyfinUserId == uid }?.jellyfinUsername }
                }
                acquisitionService?.let { acquisitionRoutes(it, requestLifecycleService) }
                bazarrClient?.let { bc ->
                    val bazarrService = dev.jellystructure.bazarr.BazarrService(configStore, bc)
                    bazarrRoutes(mediaStore, bazarrService, bc)
                }
                // R171 — the TV Request tab's Seerr-backed discover/search/request service; null (tab
                // reports unavailable) until a SeerrClient is wired, exactly like the other optional *arr services above.
                val seerrDiscoverService = seerrClient?.let { dev.jellystructure.seerr.SeerrDiscoverService(configStore, it, raviloConfigService, mediaStore, requestLanguageService, requestIntentStore, acquisitionService) }
                // Phase 274 — the household's suggestions reuse this service's request(), and its feeds read theirs.
                suggestionService?.let { s ->
                    s.discover = seerrDiscoverService
                    seerrDiscoverService?.suggestions = s
                    suggestionsRoutes(s)
                }
                if (samsungRequests != null && samsungRelease != null) samsungTvRoutes(samsungRequests, samsungRelease, deviceService) {
                    val keys = configStore.current.apiKeys   // DEB-8275 (FR-13) — read per request; null when Jellyfin is unset or unreachable
                    if (keys.jellyfinUrl.isBlank() || keys.jellyfinToken.isBlank()) null
                    else jellyfinClient.getUsersOrNull(keys.jellyfinUrl, keys.jellyfinToken)?.associate { it.id.lowercase().replace("-", "") to it.name }
                }
                supportService?.let { supportRoutes(it, configStore) }   // Phase 320 — /api/tv/support/** and /api/support/**
                samsungDirectPlayRoutes(configStore)   // DEB-5916 (DEB-5503, FR-46)
                sessionPublisher?.let { playbackSessionRoutes(it, it.sessions, it.control, it.setHouseholdControl, it.starter) }   // R368 + 304 + R369
                channelLogoAdminRoutes(channelLogoStore, dev.jellystructure.tv.ChannelLogoUsage(raviloConfigService, liveTvService, configStore, jellyfinClient))   // DEB-1788
                tvRoutes(deviceService, raviloConfigService, homeFeedService, browseService, detailService, playbackService, sessionService, jellyfinClient, configStore, channelLogoStore, imageProxyService, logoDownloader, castService, tvEventBus, upcomingService, seerrDiscoverService, mediaStore, loginRateLimiter, playbackQoeStore, screenPairingService, devicePolicyReconciler, goneUserRemoval, downloadService = dev.jellystructure.tv.DownloadService(mediaStore, jellyfinClient, configStore, detailService, playbackService), personProfileService = personProfileService)   // DEB-4061, DEB-8694
                recentSearchStore?.let { recentSearchRoutes(it) }   // DEB-5842 (FR-10)
                tvSignInService?.let { tvSignInRoutes(it) }   // DEB-2233 — its own rate-limit buckets, none of loginRateLimiter's
                singleSignOnService?.let { singleSignOnApiRoutes(it) }   // DEB-2233 — likewise: start 10/min, claim 40/min (a success refunds)
                // Phase 279 — the phone's music (new paths, new DTOs; an app without music never asks).
                musicPipeline?.let { mp ->
                    // Phase 281 (FR-281-10) — the phone's audiobooks: our position first, then a mirror to Jellyfin
                    // on the part being played (its own session) and the parts left behind marked played.
                    val audiobooksTv = mp.audiobooks?.let { ab ->
                        dev.jellystructure.audiobooks.AudiobooksTvService(ab.store,
                            // R368 (FR-R368-12) — the book and the heartbeat's own session go with the mirror, so the
                            // playback session is found by the book whatever part the row is on.
                            mirror = { device, partId, bookId, positionMs, paused, volume, muted, sessionId ->
                                playbackService.reportProgress(device, partId, positionMs, paused, volume, muted, sessionId, bookId)
                            },
                            markPlayed = { device, partIds ->
                                val cfg = configStore.current
                                val base = cfg.apiKeys.jellyfinUrl.trimEnd('/')
                                val token = jellyfinClient.tvTokenForClient(base, device)
                                if (token != null) partIds.forEach { jellyfinClient.markPlayed(base, token, device.jellyfinUserId, it) }
                            },
                        )
                    }
                    musicTvRoutes(
                        dev.jellystructure.music.MusicTvService(
                            mp.store, { mp.media.lyricsFile(it) }, jellyfinClient, configStore,
                            videos = { device -> mediaStore.allItems().filter { it.kind == dev.jellystructure.model.MediaKind.MUSIC_VIDEO && it.visibleTo(device) } },
                            stations = { device -> liveTvService.homeChannels(device, radio = true, kind = "radio") },   // DEB-2655 (FR-9)
                        ),
                        playbackService, jellyfinClient, configStore, mp.store, mp.media, imageProxyService, audiobooksTv,
                    )
                    audiobooksTv?.let { svc ->
                        audiobooksTvRoutes(svc, jellyfinClient, configStore, mp.audiobooks.store, mp.audiobooksMedia, imageProxyService)
                    }
                }
                liveTvRoutes(liveTvService)
            }

            webSocket("/ws") {
                // Security fix (2026-08-02 review, finding H1) — "/ws" doesn't start with "/api/", so
                // AuthPlugin's intercept never even sees it and it was reachable with zero auth. Every
                // Logger.info/warn/error call in the backend fans out to it via ActivityLog ->
                // WsBroadcaster (log/Logger.kt), including full absolute media paths, ffmpeg command
                // lines, and complete scanned MediaItems (JobEvent.ItemScanned) — a live library/path
                // leak to anyone on the internet, confirmed live: an anonymous handshake with no
                // credentials returned 101 Switching Protocols. This socket is only ever opened by the
                // admin WASM frontend (Dashboard/Activity/Library/Shell/BulkReorderWizard, all
                // same-origin), so the browser attaches the js_session cookie automatically on the
                // handshake — validate it exactly like every other admin route.
                val token = call.request.cookies["js_session"]
                val session = token?.let { sessionService.validate(it) }
                if (session == null) {
                    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Not authenticated"))
                    return@webSocket
                }
                broadcaster.register(this)
                try {
                    for (frame in incoming) {
                        if (frame is Frame.Close) break
                        // DEB-11744 (DEB-11476, FR-12.2) — a feature's page subscribes to its own detail here; nothing else is read from a client.
                        if (frame is Frame.Text) broadcaster.handleClientText(this, frame.readText()) { id -> processingActivity?.detail(id) }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    // Client vanished (ECONNRESET / broken pipe). Iterating `incoming` rethrows the
                    // socket's close cause; left uncaught it escapes the handler and, on Kotlin/Native,
                    // terminates the whole process. Swallow it — the finally still unregisters.
                    Logger.warn("WS /ws client connection dropped: ${e.message}", "ws")
                } finally {
                    broadcaster.unregister(this)
                }
            }

            // R33 — per-user live config push. Device token comes via query param (browsers can't set
            // a handshake header); this path is exempt from the bearer-gate AuthPlugin and validates here.
            // Phase 247 (FR-247-3, FR-247-4) — a Tizen widget's handshake carries `Origin: file://`; /api/tv's widget
            // policy (installCorsPolicies) covers this route.
            route("/api/tv/events") {
                webSocket {
                    // Phase 118 (FR C.5), superseded by Phase 129's global Setup-phase shed intercept above
                    // — a shed 503 is sent before the WS upgrade ever reaches this handler, so there's
                    // nothing left to check here; already-connected TVs keep their socket either way.
                    val token = call.request.queryParameters["token"]?.takeIf { it.isNotBlank() }
                        ?: call.request.headers["Authorization"]?.removePrefix("Bearer ")?.takeIf { it.isNotBlank() }
                    val signedIn = token?.let { deviceService.validateDeviceToken(it) }
                    if (signedIn == null) {
                        close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Invalid or missing device token"))
                        return@webSocket
                    }
                    // DEB-5719 (FR-1, FR-2) — the name this socket carries is the TV's name from here on, and the device
                    // the bus holds (which `PlaybackTargets.start` names a session by) carries it too.
                    val device = deviceService.recordName(signedIn, dev.jellystructure.tv.castNameOf(call.request.queryParameters["cast_name"]))
                    // Phase 134 (FR-OPS2 §D) — defensive hard cap; a reconnect of an already-registered
                    // device always succeeds, only a genuinely new device can be refused.
                    // R368 (dev review item 2) — what this socket opted into: session events go only to a socket that
                    // asked (`features=sessions`); an installed app reads any unknown event as a config change.
                    val features = dev.jellystructure.tv.parseEventFeatures(call.request.queryParameters["features"]) +
                        dev.jellystructure.tv.parsePlays(call.request.queryParameters["plays"]) +   // R370 (review item 6)
                        dev.jellystructure.tv.parseCastName(call.request.queryParameters["cast_name"])   // R380 (owner decision 2)
                    if (!tvEventBus.tryRegister(device.jellyfinUserId, device.deviceId, this, features)) {
                        close(CloseReason(CloseReason.Codes.TRY_AGAIN_LATER, "TV event session limit reached"))
                        return@webSocket
                    }
                    val openedAtMs = dev.jellystructure.nowEpochSec() * 1000L
                    // Phase 256 (FR-256-2) — the client's own account of its previous sockets (R293 FR-R293-6),
                    // bounded and whitelisted on arrival, logged once here and never on the close line.
                    dev.jellystructure.tv.sanitizeEventsPrev(call.request.headers[dev.jellystructure.shared.tv.EVENTS_PREV_HEADER])
                        ?.let { Logger.info("TV events: device ${device.deviceId} previous sockets: $it", "tv") }
                    // Phase 256 (FR-256-3) — one WARN per device per hour while it reconnects more than 12×/h.
                    tvEventBus.flapWarningDue(device.deviceId)?.let { st ->
                        Logger.warn("TV events: device ${device.deviceId} reconnected ${st.connectsLastHour} times in the last hour (Ravilo ${device.appVersion ?: "?"}, ${device.platform ?: device.kind}); median connection ${(st.medianLifetimeMs ?: 0L) / 1000} s", "tv")
                    }
                    // Phase 236 (FR-236-6) — one of the two moments a device's "on this network" address is
                    // refreshed (see RaviloDeviceService.recordAddress's doc for why not every request).
                    val eventsAddress = call.request.headers["X-Forwarded-For"]?.substringBefore(',')?.trim()?.takeIf { it.isNotBlank() }
                        ?: call.request.local.remoteHost
                    deviceService.recordAddress(device.deviceId, device.jellyfinUserId, eventsAddress)
                    // R368 (FR-R368-5) — an opted-in socket gets the whole list on connect.
                    if (sessionPublisher != null && dev.jellystructure.shared.tv.EVENTS_FEATURE_SESSIONS in features) {
                        runCatching {
                            val fresh = deviceService.listSessions(device.deviceId).firstOrNull { it.jellyfinUserId == device.jellyfinUserId } ?: device
                            send(Frame.Text(sessionPublisher.listFrameFor(fresh)))
                        }.onFailure { Logger.warn("TV events: session list on connect failed: ${it.message}", "tv") }
                    }
                    // Phase 258 (FR-258-2, dev review items 1 and 5) — a device that just woke up gets today's
                    // policy before its first Home fetch: one `/Users` call when this user's last pass is older
                    // than 60 s, and the rewrite evicts the token cache the `device` above was just served from.
                    // Bounded, so a slow Jellyfin can never hold the socket open unregistered; a timeout is a
                    // failed pass and changes nothing (FR-258-3).
                    if (devicePolicyReconciler != null) {
                        runCatching { kotlinx.coroutines.withTimeoutOrNull(3_000L) { devicePolicyReconciler.reconcileOnConnect(device.jellyfinUserId) } }
                            .onFailure { Logger.warn("Policy refresh (connect) failed: ${it.message}", "auth") }
                    }
                    // Phase 110 — while this TV is connected, bridge one outbound session to Jellyfin for
                    // it (dashboard messages, remote control). Best-effort: never let a bridge problem take
                    // down the TV's own event socket.
                    // Phase 299 (FR-299-1) — `remote=` is what this device obeys; absent = phase 110's registration.
                    runCatching { sessionBridge.connect(device, dev.jellystructure.tv.parseRemoteDeclaration(call.request.queryParameters["remote"])) }
                    // Phase 236 (FR-236-3, open question 1) — a Ravilo client subscribes to another device's
                    // status on this same authenticated, already-reconnecting socket rather than opening a
                    // second one; scoped to this device's own user, exactly like every other event on it.
                    val subscriber = dev.jellystructure.auth.RemoteCaller(device.jellyfinUserId, deviceId = device.deviceId, viaApiKey = false)
                    var closeError: Throwable? = null
                    try {
                        for (frame in incoming) {
                            if (frame is Frame.Close) break
                            if (frame is Frame.Text) {
                                val text = frame.readText()
                                dev.jellystructure.server.routes.handleSubscribeMessage(text, subscriber, deviceService, tvEventBus, this)
                                // R369 (dev review item 7) — attach_session / detach_session.
                                sessionPublisher?.let { p -> runCatching { p.onSocketMessage(text, device) } }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        // Device dropped the connection (ECONNRESET). See note on /ws above — must not
                        // escape the handler or it crashes the Kotlin/Native process. Phase 256: classified
                        // on the one close line below, never echoed raw.
                        closeError = e
                    } finally {
                        // Phase 256 (FR-256-1) — every close says why, with the device: the client's close
                        // frame for a clean end, the throwable's class otherwise, `replaced` when a newer
                        // socket of the same device already holds the slot.
                        val openMs = dev.jellystructure.nowEpochSec() * 1000L - openedAtMs
                        val closeReason = if (closeError == null) runCatching { kotlinx.coroutines.withTimeoutOrNull(1_000L) { closeReason.await() } }.getOrNull() else null
                        // DEB-3137 — the leave is recorded with whether it was abrupt, so every watchdog read can ask (a replaced socket records none).
                        val replaced = tvEventBus.unregister(device.jellyfinUserId, device.deviceId, this, openMs,
                            endedAbruptly = dev.jellystructure.tv.EventsCloseCause.isAbrupt(closeReason, closeError, replaced = false))
                        val cause = dev.jellystructure.tv.EventsCloseCause.classify(closeReason, closeError, replaced)
                        Logger.info("TV events: device ${device.deviceId} closed user=${device.jellyfinUserId} open=${openMs / 1000}s cause=$cause", "tv")
                        tvEventBus.unsubscribeAllDeviceStatus(this)
                        // R369 (review item 7) — a closed socket detaches every session it held (a replaced one owns nothing).
                        if (!replaced) sessionPublisher?.let { p -> runCatching { p.onSocketClosed(device.deviceId) } }
                        // Phase 256 (FR-256-4) — not a new Jellyfin session on the next reconnect: the bridge is
                        // kept for the grace period. A replaced socket owns nothing — the newer one does.
                        if (!replaced) runCatching { sessionBridge.disconnectAfterGrace(device.deviceId) }
                        // Phase 110 (FR B.2) — a TV disconnecting clears its Now Playing rather than waiting out the 90s
                        // heartbeat timeout.
                        // R372 (FR-R372-11, amended 2026-10-30, DEB-3036) — but not at once: a bare close frame does not say
                        // whose it is (a browser tab's 1001 and the 1001 every socket gets when Caddy reloads look the
                        // same), and one reload force-stopped a film a TV was still playing. A socket that ended abruptly
                        // counts as gone only after SOCKET_GONE_MS (TvEventBus.isPresent holds the device that long on
                        // every tick), so this close arranges ONE more read at that mark: a place that really went is read
                        // then, and a new socket inside it ends the matter. A clean close carrying R293's `background` is
                        // not evidence that playback ended, so it is not recorded as abrupt and the grace stands.
                        // DEB-3137 (amended 2026-10-31) — the abrupt end is no longer carried by this one read: the bus
                        // remembers it, and the periodic tick asks it too (a report in the last 30 s holds this read).
                        tvEventBus.runLater(dev.jellystructure.tv.SOCKET_GONE_MS + 100L) {
                            runCatching {
                                playbackService.stopWatchdogTick({ deviceId -> tvEventBus.abruptEndedAt(deviceId) }) { deviceId -> tvEventBus.isPresent(deviceId) }
                            }
                            // Phase 147 — an open live-TV stream takes the same wait.
                            runCatching { liveTvService.stopWatchdogTick { deviceId -> tvEventBus.isPresent(deviceId) } }
                        }
                    }
                }
            }

            // DEB-2233 (FR-10) — where the identity provider returns the viewer's browser. The path is the plugin's, the origin ours.
            singleSignOnService?.let { singleSignOnReturnRoute(it) }

            // DEB-5850 (FR-3) — the invite link's landing page, ahead of the admin console's catch-all below.
            invitePageRoute(configStore)

            // Phase 218 (FR-218-1) — the Chromecast receiver, served under /cast/** exactly like the
            // Ravilo web app below. The X-Ravilo-Cast header is what FR-218-5's reachability check looks
            // for, so a captive portal or a stranger's 200 at the same address does not pass as ours.
            if (castDir != null) {
                get("/cast/{...}") {
                    val path = call.request.path().removePrefix("/cast")
                    call.response.headers.append("X-Ravilo-Cast", "receiver")
                    call.serveFrontendFile(castDir, path)
                }
            }

            // DEB-9214 (FR-2) — the Samsung screen build, a public static route like /cast/** above; registered before the admin catch-all.
            screenBuildRoutes(screenBuild)

            // Ravilo web app — serve under /tv/** (separate bundle, different entry HTML)
            if (raviloWebDir != null) {
                // FR-235-8 — same static <script src="runtime-config.js"> tag web-static-server serves
                // dynamically; the backend never reads DEFAULT_SERVER_URL (that env var only means
                // something for a standalone ravilo-web deployment — this /tv/ path already *is* the
                // server) and has no RAVILO_VERSION equivalent for this bundle, so it's always empty.
                // Registered before the catch-all below so it never falls into the SPA-fallback logic.
                get("/tv/runtime-config.js") {
                    call.response.cacheControl(CacheControl.NoCache(null))
                    call.respondText("", ContentType.Application.JavaScript)
                }
                get("/tv/{...}") {
                    val path = call.request.path().removePrefix("/tv")
                    call.serveFrontendFile(raviloWebDir, path)
                }
            }

            // Admin SPA: serve Wasm frontend for all non-API, non-TV paths
            get("{...}") {
                call.serveFrontendFile(frontendDir, call.request.path())
            }
        }
    }
    try {
        engine.start(wait = false)
    } catch (e: Exception) {
        val msg = e.message ?: ""
        if ("address already in use" in msg.lowercase() || "eaddrinuse" in msg.lowercase()) {
            Logger.errorNow("Port $port is already in use — is another jellystructure instance running? Kill it with:  fuser -k ${port}/tcp")
            kotlinx.coroutines.runBlocking { Logger.logFile?.close() }   // DEB-7042 — the line above is in the file before the process leaves
            exit(1)
        }
        throw e
    }
    return {
        broadcaster.closeAll()
        // DEB-8533 (FR-14) — a monitor client is told the server is restarting (1012) and comes back to a fresh snapshot.
        monitorHub.closeAll(dev.jellystructure.monitor.MONITOR_CLOSE_RESTART, "server_restarting")
        engine.stop(1_000L, 5_000L)
        appScope.cancel()
        Logger.info("Server stopped")
    }
}

// Phase 238 (FR-238-3) — `/health/full` used to respond `mapOf("checks" to checks)` with HealthCheck
// declared locally inside the handler. It now carries a second, differently-typed field, so both the
// check and the envelope are real top-level types. `session_bridges` is defaulted, so the admin
// frontend's own HealthReport keeps deserializing unchanged.
@Serializable
data class HealthCheck(val name: String, val ok: Boolean, val detail: String)

@Serializable
data class HealthFullResponse(
    val checks: List<HealthCheck>,
    @SerialName("session_bridges") val sessionBridges: List<dev.jellystructure.tv.BridgeHealth> = emptyList(),
    // Phase 256 (FR-256-3) — devices reconnecting more than 12×/h right now; empty when none.
    @SerialName("unstable_devices") val unstableDevices: List<dev.jellystructure.tv.FlapStats> = emptyList(),
)

// Phase 118 (FR C.3) — shared ProcessGate; callers are all inside the /health/full suspend handler.
@OptIn(ExperimentalForeignApi::class)
private suspend fun runShell(command: String): String? = dev.jellystructure.ops.ProcessGate.withPermit {
    memScoped {
        val pipe = popen(command, "r")
        if (pipe == null) {
            null
        } else {
            val result = StringBuilder()
            val buffer = allocArray<ByteVar>(4096)
            try {
                while (fgets(buffer, 4096, pipe) != null) result.append(buffer.toKString())
            } finally {
                pclose(pipe)
            }
            result.toString().takeIf { it.isNotBlank() }
        }
    }
}

// FR-235-1 (dev review item 1) — only a file whose *name* carries a real content hash may be cached
// forever: today that's ravilo-web's two `<hash>.wasm` files (ravilo.js and composeResources/** have
// stable names and must revalidate). Shared by the admin frontend, /cast/** and /tv/** — whichever of
// them turns out to hash a filename gets the same treatment; none of them are worse off if none do.
private val HASHED_FRONTEND_ASSET_NAME = Regex("[0-9a-f]{16,}")

/** Phase 280 — the health block's audiobook counts are all defaults when nothing is wrong; they are still said (a 0 is an answer). */
private val HEALTH_JSON = Json { encodeDefaults = true }

/** DEB-5709 (FR-5) — what a viewer would see (`titles`, the live items) and what is held back (`missing_from_source`).
 *  Counts only, read from the store's in-memory list: /api/health is unauthenticated and makes no outbound call. */
internal suspend fun catalogHealthJson(store: MediaStore): String {
    val all = store.allItems()
    val missing = all.count { it.missingFromSource }
    return """{"titles":${all.size - missing},"missing_from_source":$missing}"""
}

private suspend fun io.ktor.server.application.ApplicationCall.serveFrontendFile(
    dir: String,
    requestPath: String,
) {
    val rel = requestPath.trimStart('/').ifEmpty { "index.html" }

    if (".." in rel) {
        respond(HttpStatusCode.BadRequest)
        return
    }

    val target = Path("$dir/$rel")
    if (SystemFileSystem.exists(target)) {
        serveStaticBytes(FileIo.readBytes(target), rel)
        return
    }

    // FR-235-3 — the SPA fallback applies only to routes: an asset-shaped path (its last segment
    // contains a '.') that doesn't exist is a real 404, never index.html.
    if ('.' in rel.substringAfterLast('/')) {
        respond(HttpStatusCode.NotFound)
        return
    }
    val index = Path("$dir/index.html")
    if (SystemFileSystem.exists(index)) {
        val bytes = FileIo.readBytes(index)
        response.cacheControl(CacheControl.NoCache(null))
        respondBytes(bytes, ContentType.Text.Html)
    } else {
        respond(HttpStatusCode.NotFound)
    }
}

private suspend fun io.ktor.server.application.ApplicationCall.serveStaticBytes(
    bytes: ByteArray,
    rel: String,
) {
    val etag = "\"${bytes.crc32Hex()}\""
    val ifNoneMatch = request.headers[HttpHeaders.IfNoneMatch]
    if (ifNoneMatch == etag) {
        respond(HttpStatusCode.NotModified)
        return
    }
    response.headers.append(HttpHeaders.ETag, etag)
    // FR-235-1 — immutable iff the filename itself carries a content hash; everything else
    // (index.html included) revalidates every time. Built by hand: Ktor's own CacheControl.MaxAge has
    // no `immutable` field (checked against its 3.6.0 class file), so response.cacheControl(MaxAge(...))
    // cannot produce it.
    response.headers.append(
        HttpHeaders.CacheControl,
        if (rel != "index.html" && HASHED_FRONTEND_ASSET_NAME.containsMatchIn(rel.substringAfterLast('/')))
            "public, max-age=31536000, immutable"
        else
            "no-cache",
    )
    respondBytes(bytes, contentTypeFor(rel))
}

private fun ByteArray.crc32Hex(): String {
    var crc = 0xFFFFFFFFL
    for (b in this) {
        var v = ((crc xor b.toLong().and(0xFF)) and 0xFF).toInt()
        repeat(8) { v = if (v and 1 != 0) (v ushr 1) xor 0xEDB88320.toInt() else v ushr 1 }
        crc = (crc ushr 8) xor v.toLong().and(0xFFFFFFFFL)
    }
    return (crc xor 0xFFFFFFFFL).toString(16).padStart(8, '0')
}

internal fun contentTypeFor(path: String): ContentType = when (path.substringAfterLast('.').lowercase()) {
    "html"        -> ContentType.Text.Html
    "css"         -> ContentType.Text.CSS
    "js", "mjs"   -> ContentType.Application.JavaScript
    "wasm"        -> ContentType.parse("application/wasm")
    "json", "map" -> ContentType.Application.Json
    // FR-235-4 — a manifest served as application/octet-stream is silently ignored by Chrome.
    "webmanifest" -> ContentType.parse("application/manifest+json")
    "txt"         -> ContentType.Text.Plain
    "png"         -> ContentType.Image.PNG
    "jpg", "jpeg" -> ContentType.Image.JPEG
    "svg"         -> ContentType.Image.SVG
    "ico"         -> ContentType.parse("image/x-icon")
    else          -> ContentType.Application.OctetStream
}

/** Phase 218 amendment — the receiver page's own policy: everything the site-wide one allows, plus
 *  Google's Cast origin for script/style/font, and blob workers for the player's demuxer. */
internal const val CAST_RECEIVER_CSP: String =
    "default-src 'self'; " +
        // www.gstatic.com = the CAF framework; ajax.googleapis.com = the Shaka player CAF fetches for HLS
        // (seen blocked in a headless run of the receiver page, 2026-09-18).
        // Host-sources without a scheme: CAF requests Shaka protocol-relative ("//ajax…"), and a bare host
        // matches the page's own scheme — https in production, http in a local run of the e2e stack.
        "script-src 'self' 'unsafe-eval' 'wasm-unsafe-eval' www.gstatic.com ajax.googleapis.com; " +
        "style-src 'self' 'unsafe-inline' www.gstatic.com fonts.googleapis.com; " +
        "img-src 'self' data: blob: https:; " +
        "font-src 'self' data: www.gstatic.com fonts.gstatic.com; " +
        "connect-src 'self' ws: wss: https:; " +
        "media-src 'self' blob: https:; " +
        "worker-src 'self' blob:; " +
        "object-src 'none'; " +
        "base-uri 'self'"
