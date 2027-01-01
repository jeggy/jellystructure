package dev.jellystructure

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.SessionService
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.arr.AcquisitionService
import dev.jellystructure.arr.AcquisitionStore
import dev.jellystructure.arr.ArrClient
import dev.jellystructure.arr.ArrRescanService
import dev.jellystructure.arr.SonarrEnrichService
import dev.jellystructure.torrent.QBittorrentClient
import dev.jellystructure.torrent.SeedingGuard
import dev.jellystructure.torrent.SeedingSnapshot
import dev.jellystructure.db.createDatabase
import dev.jellystructure.db.walCheckpoint
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.log.Logger
import dev.jellystructure.log.RunContext
import dev.jellystructure.media.ActivityLog
import dev.jellystructure.media.LogoDownloader
import dev.jellystructure.media.MediaHistory
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.Scanner
import dev.jellystructure.media.ScanTracker
import dev.jellystructure.media.pipelineStepConcurrency
import dev.jellystructure.media.runPipelineStepPool
import dev.jellystructure.config.PipelineStep
import dev.jellystructure.config.processingOrDerived
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.jobs.JobEvent
import dev.jellystructure.nfo.NfoWriter
import dev.jellystructure.server.routes.fireWebhook
import dev.jellystructure.server.routes.launchScanRun
import dev.jellystructure.server.routes.runScan
import dev.jellystructure.server.startServer
import dev.jellystructure.tv.BrowseService
import dev.jellystructure.tv.DetailService
import dev.jellystructure.tv.HomeFeedService
import dev.jellystructure.tv.PlaybackService
import dev.jellystructure.tv.RaviloConfigService
import dev.jellystructure.tv.RaviloDeviceService
import dev.jellystructure.tmdb.TmdbClient
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toKString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.newFixedThreadPoolContext
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runBlocking
import platform.posix.SIGINT
import platform.posix.SIGPIPE
import platform.posix.SIGTERM
import platform.posix.SIG_IGN
import platform.posix.getenv
import platform.posix.signal
import platform.posix.time
import kotlin.concurrent.AtomicInt

private val shutdownRequested = AtomicInt(0)

@OptIn(ExperimentalForeignApi::class)
@Suppress("UNUSED_PARAMETER")
private fun onSignal(sig: Int) {
    shutdownRequested.value = 1
}

// Bug fix — see TvRoutes.kt's screenStatusJson doc: a ScreenStatus re-broadcast to WS subscribers must
// carry every field, including ones at their Kotlin default, or a JS/TS subscriber reads a missing key as
// `undefined` instead of `0`/`false`. This is the device-reaped path's own re-broadcast; TvRoutes.kt's
// live-status path has its own identically-configured instance (file-local, matching this project's
// existing per-file `Json {...}` convention rather than one shared cross-file instance).
private val screenStatusJson = kotlinx.serialization.json.Json { encodeDefaults = true }

@OptIn(ExperimentalForeignApi::class, ExperimentalCoroutinesApi::class, kotlinx.coroutines.DelicateCoroutinesApi::class)
fun main(): Unit = runBlocking {
    val configFile = env("CONFIG_FILE", "./data/config.toml")
    val dbFile = env("DB_FILE", "./data/jellystructure.db")
    val frontendDir = env("FRONTEND_DIR", "/app/frontend")
    val raviloWebDir = env("RAVILO_WEB_DIR", "").takeIf { it.isNotBlank() }
    // Phase 218 (FR-218-1) — the Chromecast receiver bundle, served at /cast/ the same way ravilo-web is
    // served at /tv/. Absent directory ⇒ the route simply does not answer (pairs with FR-218-3's "off
    // means absent"). Docker sets CAST_DIR=/app/cast; a dev checkout serves the repo's cast-receiver/.
    val castDir = env("CAST_DIR", "cast-receiver").takeIf { it.isNotBlank() && kotlinx.io.files.SystemFileSystem.exists(kotlinx.io.files.Path(it)) }
    // DEB-9214 (a-samsung-tv-takes-its-app-from-the-server FR-2) — the Samsung screen build, served at /screen/**. Docker sets SCREEN_DIR=/app/screen;
    // a dev checkout reads what `:ravilo-screen:syncScreenServerBuild` wrote. No manifest there ⇒ /screen/** answers 404.
    val screenBuild = env("SCREEN_DIR", "ravilo-screen/build/screen-server").takeIf { it.isNotBlank() }
        ?.let { dev.jellystructure.server.ScreenBuild.load(it, ServerVersion.current) }
    val port = env("SERVER_PORT", "9505").toIntOrNull() ?: 9505
    val tmdbBaseUrl = env("TMDB_BASE_URL", "https://api.themoviedb.org/3")

    // Phase 118 (FR B.1) — first thing: an unhandled exception anywhere in this process (not just once
    // the server is up) writes a crash marker + attempts a synchronous webhook, since the selector's
    // failure mode cancels main() outright and there's no later "safe" point to install this from.
    // (Named crashMarkerDir, not dataDir — a `dataDir` derived from DB_FILE already exists below.)
    val crashMarkerDir = configFile.substringBeforeLast('/', missingDelimiterValue = ".")
    dev.jellystructure.ops.installCrashHook(crashMarkerDir)
    // DEB-7042 (FR-1, FR-4) — the backend's own log file, beside the database unless LOG_DIR moves it. From here on every line goes through
    // the logger; the first line in the file names the version, so a deploy reads as a stop line followed by a start line.
    Logger.logFile = dev.jellystructure.log.LogFile(env("LOG_DIR", dbFile.substringBeforeLast('/', missingDelimiterValue = ".") + "/logs"))
    Logger.infoNow("jellystructure ${ServerVersion.current} starting")
    // Phase 228 (FR-228-4) — an operator-settable floor for the collector's auto-tuned target heap.
    // Measured on this process: the runtime's target sat at ~200 MB while the live heap was 300-600 MB,
    // so a collection ran every ~0.7 s with 60-165 ms pauses. Unset = the runtime's own default (5 MiB
    // floor); the deployed value, if any, lives in docker-compose.yml next to its measurement.
    dev.jellystructure.ops.MemoryStats.applyGcFloorFromEnv(env("JELLYSTRUCTURE_GC_MIN_HEAP_MB", ""))

    val configStore = ConfigStore(configFile)
    configStore.load()
    dev.jellystructure.ops.setCrashWebhookUrl(configStore.current.behavior.notificationsWebhook)
    dev.jellystructure.ops.reportCrashRecoveryIfAny(crashMarkerDir, configStore)
    dev.jellystructure.ops.reportFdRestartRecoveryIfAny(crashMarkerDir, configStore)

    val db = createDatabase(dbFile)
    // DEB-2476 — Auto-fetch's tables; the scan reads its page-only mark and its episodes' own words.
    val autofetchStore = dev.jellystructure.autofetch.AutofetchStore(db)
    val sessionService = SessionService(db)
    val jellyfinClient = JellyfinClient()
    val tmdbClient = TmdbClient(configStore, tmdbBaseUrl)
    val dataDir = dbFile.substringBeforeLast('/')
    val imdbClient = dev.jellystructure.imdb.ImdbClient(dataDir)  // Phase 131/158
    val jsTagStore = dev.jellystructure.media.JsTagStore("$dataDir/js-tags.json")
    jsTagStore.load()
    // Phase 271 — genre labels into memory BEFORE the store loads, so every write from here on derives
    // its genre ids against what is already known.
    dev.jellystructure.media.GenreCatalog.attach(db)
    val ownPeople = dev.jellystructure.media.OwnPeopleStore("$dataDir/own-people.json", "$dataDir/artwork/own-people")   // DEB-11111 (DEB-11072 FR-10)
    ownPeople.load()
    val mediaStore = MediaStore(db, jsTagStore, configStore, ownPeople = ownPeople)
    mediaStore.load()
    // Phase 163 (Intro & credits editor) — one row per (item, episode, kind), replacing the old flat
    // SegmentMarkers blob field. Backfilled from mediaStore's already-loaded items just below.
    val mediaSegmentStore = dev.jellystructure.media.MediaSegmentStore(db)
    dev.jellystructure.media.backfillMediaSegments(mediaStore, mediaSegmentStore)
    // Catch exceptions escaping fire-and-forget coroutines so one failure can't abort the whole
    // Kotlin/Native process (unhandled → SIGABRT/134); log and keep running. See Server.appScope.
    val rootScope = CoroutineScope(SupervisorJob() + CoroutineExceptionHandler { _, e ->
        Logger.errorNow("Uncaught background coroutine exception (server kept alive): ${e.message}")
        Logger.errorNow(e.stackTraceToString(), inActivity = false)
    })
    val broadcaster = WsBroadcaster()
    val activityLogFile = env("ACTIVITY_LOG_FILE", dbFile.substringBeforeLast('/') + "/activity-log.json")
    val activityLog = ActivityLog(activityLogFile, broadcaster, rootScope)
    activityLog.load()
    Logger.activityLog = activityLog
    dev.jellystructure.ops.WebhookStatus.init(dataDir)   // Phase 221 (FR-221-5) — small persisted record, never config.toml
    val scanner = Scanner(configStore, tmdbClient, jellyfinClient, jsTagStore, store = mediaStore, autofetch = dev.jellystructure.autofetch.StoreScanHooks(autofetchStore))
    val artworkDownloader = ArtworkDownloader(tmdbClient, dev.jellystructure.media.Screengrabber())
    // Phase 150 (FR-SEG1-4) — on-disk Chromaprint fingerprint cache, keyed like RaviloArtworkService's
    // own per-episode still cache; never embedded in the MediaItem JSON blob (Phase 78 blob-bloat).
    val fingerprintService = dev.jellystructure.media.FingerprintService(dataDir)
    val scanTracker = ScanTracker(db)
    scanTracker.load()

    // Bug fix: Episode.hasStill is a persisted snapshot (Phase 121), but several code paths (the scan
    // gap-fill fetch, the fetch_artwork pipeline step, pushToJellyfin's background fetch, and the manual
    // fetch/screengrab/save endpoints) fetched or generated a still on disk without ever re-stamping it
    // afterward — so an episode whose still genuinely exists (TMDB-sourced or a locally-generated
    // screengrab, both valid; TMDB just wins when both are available) stayed flagged "missing" in
    // triage/Library/Dashboard forever. Those call sites are now fixed to restamp after every fetch; this
    // one-time, idempotent pass corrects whatever's already wrong in the current library so the numbers
    // are right immediately, not just for episodes touched by a future scan.
    rootScope.launch {
        var corrected = 0
        for (item in mediaStore.allItems()) {
            if (item.kind != dev.jellystructure.model.MediaKind.TV_SHOW) continue
            val restamped = artworkDownloader.stampHasStill(item)
            if (restamped.episodes.map { it.hasStill } != item.episodes.map { it.hasStill }) {
                mediaStore.updateOne(restamped)
                corrected++
            }
        }
        if (corrected > 0) Logger.info("Startup: corrected stale hasStill flags for $corrected series", "artwork")
    }

    // Phase 134 (FR-OPS2 §F): 32→100 — a worker/thread count doesn't cost FDs by itself (workers queue
    // behind ProcessGate/OutboundHttp, both raised alongside this), so a powerful host can genuinely
    // run 100 concurrent scan workers instead of the extra 68 just queuing uselessly behind a 32-ceiling.
    //
    // Bug fix: this used to be `Dispatchers.Default.limitedParallelism(n)` — a *view* over the same
    // shared thread pool every other Default-dispatched coroutine in the process uses (including
    // whatever the Ktor CIO engine or route handlers hop onto Dispatchers.Default for). A live
    // incident showed Ravilo TV/phone clients timing out on plain reads (`/api/tv/series/{id}`) while
    // a heavy `pull_tmdb` pipeline run was in flight — even after fixing that run's own N+1/retry-storm
    // bug, a legitimate full pipeline over hundreds of episodes is still substantial sustained work,
    // and sharing Default's pool means it can still queue up ahead of interactive request handling.
    // A dedicated fixed thread pool guarantees scan/pipeline work can never contend with request
    // threads for a CPU slot, however heavy either side gets. @DelicateCoroutinesApi: this pool is
    // intentionally never closed — it's meant to live for the whole process, same as Dispatchers.Default.
    val effectiveScanThreads = configStore.current.behavior.scanThreads.coerceIn(1, 100)
    val scanDispatcher = newFixedThreadPoolContext(effectiveScanThreads, "scan-pool")
    scanTracker.targetWorkers.value = configStore.current.behavior.scanWorkers.coerceIn(1, 100)

    // Phase 203 (FR-203-3) — background-warm the MKV structure health cache so it's normally already
    // answered by the time anyone opens the Dashboard, instead of the old lazy on-access refresh that
    // could block /triage/count for ~88s on a cold cache (Phase 201's first-Cluster descent made the
    // sweep ~10x more expensive than when that lazy refresh was written). Reuses scanDispatcher/
    // scanWorkers — this is I/O-bound file-header reading, the same class of background work the scan
    // pool already isolates from request-serving capacity.
    dev.jellystructure.media.MkvHealthCache.start(
        scope = rootScope,
        dispatcher = scanDispatcher,
        concurrency = configStore.current.behavior.scanWorkers.coerceIn(1, 100),
    ) { mediaStore.allItems() }

    // Bug fix: writing to a socket whose peer already disconnected raises SIGPIPE, whose default
    // action is to terminate the process outright — a raw POSIX signal, not a Kotlin exception, so it
    // completely bypasses every `catch (e: Throwable)` around the WS read/write loops (see
    // reference-ktor-native-ws-crash.md). A client disconnecting mid-broadcast (e.g. a second device
    // added via TV login connecting/disconnecting in quick succession) could kill the entire server
    // instantly. Ignoring SIGPIPE makes the write instead fail normally with EPIPE, which the existing
    // runCatching/try-catch around sends already handles.
    signal(SIGPIPE, SIG_IGN)

    Logger.info("Starting jellystructure on port $port")
    Logger.info("Serving frontend from $frontendDir")
    // Phase 318 (FR-318-2) — one line at startup when the effective charset is not UTF-8, on the
    // integrity channel because that is what it is about: in the C locale every MKVToolNix child this
    // process spawns mishandles a non-ASCII path, and nothing downstream can tell a truncated
    // identification document from a short one. Green says nothing; this phase exists because the
    // red case said nothing either, for months.
    dev.jellystructure.ops.CharacterEncoding.check().warning?.let { Logger.warn(it, "integrity") }

    val raviloDeviceService = RaviloDeviceService(db)
    val tvEventBus = dev.jellystructure.tv.TvEventBus(rootScope)
    // Phase 139 — constructed before RaviloConfigService: it needs arrClient to resolve the request-
    // language catalog's default intent (RaviloConfigService.resolveBehaviour's requestLanguage field).
    val arrClient = ArrClient()
    val requestLanguageService = dev.jellystructure.arr.RequestLanguageService(configStore, arrClient)
    val requestIntentStore = dev.jellystructure.seerr.RequestIntentStore(db)
    // Phase 218 (FR-218-3) — cast capability rides every RaviloConfig read, resolved from config.toml.
    val castService = dev.jellystructure.tv.CastService(db, configStore, raviloDeviceService)
    // Phase 236 (FR-236-2) — the receiver-shows-a-code pairing flow (screen/code, remote/pair, screen/claim).
    val screenPairingService = dev.jellystructure.tv.ScreenPairingService(db, raviloDeviceService)
    // R360 (dev review item 3) — a screen paired or revoked pushes the config, so `screens.paired` (the cast glyph's
    // TV half) reaches that viewer's apps at once.
    raviloDeviceService.onScreensChanged = { userId -> tvEventBus.notifyConfigChanged(userId) }
    // DEB-2233 (FR-2/FR-3) — a TV signs in from another device's approval (signin/code, preview, approve, poll).
    val tvSignInService = dev.jellystructure.tv.TvSignInService(db, raviloDeviceService, jellyfinClient, configStore, tvEventBus)
    // DEB-2233 (FR-8 to FR-11) — single sign-on, jellystructure fronting the identity provider's return.
    val singleSignOnService = dev.jellystructure.tv.SingleSignOnService(db, raviloDeviceService, jellyfinClient, configStore, sessionService, tvEventBus)
    val raviloConfigService = RaviloConfigService(
        db, tvEventBus, requestLanguageService,
        castCapability = { castService.capability() },
        // 236 item 9 — screens are always served (the routes exist on every installation), so `enabled`
        // is true and the phone can add a household's FIRST TV from the sheet; `paired` is this viewer's.
        screensCapability = { userId ->
            dev.jellystructure.shared.tv.ScreensCapability(
                enabled = true,
                paired = raviloDeviceService.listByUser(userId).any { it.kind == "screen" },
            )
        },
        supportAvailable = { configStore.supportAvailable },   // 320 (FR-320-1)
        passwordManagedFor = { userId -> raviloDeviceService.passwordManagement.isManagedElsewhere(userId) },   // DEB-1854 (FR-5)
        passwordPage = { configStore.passwordChangeUrl },
        signInSsoOnly = { configStore.signInSsoOnly },   // DEB-6523 (FR-4)
    )
    raviloConfigService.migrateAllLegacyBehaviourFields()  // R162: one-time, idempotent
    raviloConfigService.migrateThemeDefaults()             // R338 (FR-R338-6): one-time, idempotent — follow OFF on an existing server
    val homeFeedService = HomeFeedService(mediaStore, raviloConfigService, jellyfinClient, configStore, tvEventBus, artworkDownloader)
    // Phase 205 (FR-205-2) — background-refresh Continue Watching and the whole-catalog playstate map
    // for recently-seen devices, instead of building either on a viewer's own request. Both used to
    // fetch live on a cache miss on the interactive path; PlaystateCache also replaces DetailService's
    // and BrowseService's own live, uncached/unbounded fetches (see those files' Phase 205 notes).
    homeFeedService.start(rootScope, raviloDeviceService)
    dev.jellystructure.tv.PlaystateCache.start(rootScope, raviloDeviceService, mediaStore, jellyfinClient, configStore, tvEventBus)
    // Phase 216 (FR-216-5) — BrowseService answers `logoUrl` from LogoDownloader.hasLogo, the one
    // "was a logo really captured" predicate the admin Metadata page already uses.
    val logoDownloader = LogoDownloader(dataDir, tmdbClient)
    // DEB-4074 (DEB-4032, FR-3) — Jellyfin's collections, in memory: read at start-up, every five minutes, after a scan and after our own writes.
    val jellyfinCollections = dev.jellystructure.media.JellyfinCollections(jellyfinClient, configStore, mediaStore).also { it.start(rootScope) }
    val browseService = BrowseService(mediaStore, jellyfinClient, configStore, raviloConfigService, artworkDownloader, logoDownloader, jellyfinCollections)
    // Phase 232 (FR-232-2) — judge any logo that has no ink sidecar yet; background class, once per logo ever.
    rootScope.launch(dev.jellystructure.ops.GateClass.BACKGROUND) { runCatching { logoDownloader.computeMissingInk() } }
    // Phase 185 (FR-185-4) — needed by DetailService below, for playbackNote resolution.
    val playbackStartSampleStore = dev.jellystructure.tv.PlaybackStartSampleStore(db)
    val detailService = DetailService(mediaStore, jellyfinClient, configStore, artworkDownloader, mediaSegmentStore, raviloDeviceService, playbackStartSampleStore,
        appLanguage = raviloConfigService::appLanguage)  // Phase 271; DEB-9863
    // Phase 232 (FR-232-5) — title clearlogo ink: in memory, judged in the background, warmed once at boot.
    val clearlogoInk = dev.jellystructure.media.ClearlogoInk(rootScope, dataDir, crashMarkerDir)
    detailService.clearlogoInk = clearlogoInk
    homeFeedService.clearlogoInk = clearlogoInk
    // Phase 269 — each viewer's Recommended list: built in the background, read by the Home row.
    val recommendationService = dev.jellystructure.tv.RecommendationService(db, mediaStore, jellyfinClient, configStore, raviloDeviceService)
    homeFeedService.recommendations = recommendationService
    homeFeedService.continueHidden = dev.jellystructure.tv.ContinueHiddenStore(db)   // DEB-5840 (FR-1) — read once per user, written through
    dev.jellystructure.tv.RecommendationService.current = recommendationService
    // Phase 270 — the AI jobs, on top of 269. Off by default; with AI off not one request leaves the server.
    val aiJobs = dev.jellystructure.ai.AiJobs(db, configStore, library = { mediaStore.liveItems() })
    aiJobs.rerankSink = dev.jellystructure.ai.AiJobs.RerankSink { u, s, picks -> recommendationService.applyAiOrder(u, s, picks) }
    recommendationService.themes = { aiJobs.themes() }
    dev.jellystructure.tv.ThemeIndex.aiSource = { aiJobs.themes() }   // DEB-9688 (FR-4)
    recommendationService.afterBuild = { inputs, reason, by -> aiJobs.afterBuild(inputs, reason, by) }
    dev.jellystructure.ai.AiJobs.current = aiJobs
    dev.jellystructure.ai.AiJobs.viewerCount = { recommendationService.rerankViewerCount() }
    aiJobs.start(rootScope)
    recommendationService.start(rootScope)
    rootScope.launch(dev.jellystructure.ops.GateClass.BACKGROUND) { runCatching { clearlogoInk.warm(mediaStore.allItems()) } }
    val playbackQoeStore = dev.jellystructure.tv.PlaybackQoeStore(db)
    // Phase 310 (owner decision 2) — queued stops survive a restart: kept in SQLite until Jellyfin has them.
    val playbackOutbox = dev.jellystructure.tv.SqlPlaybackOutbox(db, { id, uid -> raviloDeviceService.listSessions(id).firstOrNull { it.jellyfinUserId == uid } })
    val audioEditionStore = dev.jellystructure.media.AudioEditionStore(db)   // DEB-10765 (DEB-10754 FR-2)
    val playbackService = PlaybackService(mediaStore, jellyfinClient, configStore, playbackQoeStore, playbackStartSampleStore, raviloDeviceService, castService, writerScope = rootScope,
        playbackOutbox = playbackOutbox, streamRecords = dev.jellystructure.tv.StreamRecordStore(db), streamPlans = dev.jellystructure.tv.StreamPlanStore(db),
        soundDelayVotes = dev.jellystructure.tv.SoundDelayVotes(db), audioEditions = audioEditionStore)   // 309 (FR-309-1); DEB-9814 (FR-17); DEB-10765 (FR-4)
    // Phase 310 (FR-310-7) / 312 (FR-312-5) — the one-off repair's candidates, prepared from the logs next to the database.
    playbackService.repairCandidatesFile = "${dbFile.substringBeforeLast('/')}/playback-repair-candidates.json"
    // R248 (FR-R248-2) — once a queued stop has landed in Jellyfin, fold it into the Home feed and tell
    // the user's devices (`home_changed`); the stop route itself no longer invalidates (see TvRoutes).
    // Phase 275 — the music library: its own tables, never a MediaKind.
    val musicStore = dev.jellystructure.music.MusicStore(db)
    // Phase 279 — a song's stop is not a film's: it never touches Continue Watching, so it rebuilds no Home feed
    // (every song in a queue is one session, and one stop).
    playbackService.onStopLanded = { device, stoppedId -> if (musicStore.track(stoppedId) == null) homeFeedService.invalidatePlaystate(device, stoppedId) }
    playbackService.anchorDateFor = homeFeedService::anchorDate  // R375 (FR-R375-6)
    playbackService.encoder.ensureFfmpeg(rootScope)   // Phase 313 (FR-313-11) — fetch jellyfin-ffmpeg when the encoder is on
    // R343 (FR-R343-4) — Start over's clear ends with the invalidation `PUT /tv/played` runs; R347 — the stop
    // judges "finished" by the credits marker the player's next-up card fires at.
    playbackService.onSeriesCleared = { device, seriesId -> homeFeedService.invalidatePlaystate(device, seriesId) }
    playbackService.segmentsFor = detailService::segmentsFor
    // Phase 236 (FR-236-8) — a reaped device's status is cleared and the "gone" snapshot fanned out to
    // whoever is watching it (a phone's remote, an API subscriber).
    playbackService.onDeviceReaped = { deviceId ->
        dev.jellystructure.tv.screenStatusTracker.clear(deviceId)?.let { finalStatus ->
            tvEventBus.notifyDeviceStatus(deviceId, screenStatusJson.encodeToString(dev.jellystructure.shared.tv.ScreenStatus.serializer(), finalStatus))
        }
    }
    val mediaHistory = MediaHistory(db)
    val musicBrainz = dev.jellystructure.music.MusicBrainzClient(configStore)   // one client, one 1 req/s limiter, shared by the matcher and the artwork step (DEB-7916)
    val musicPipeline = dev.jellystructure.media.MusicPipeline(
        scanner = dev.jellystructure.music.MusicScanner(configStore, jellyfinClient, musicStore, history = mediaHistory),
        store = musicStore,
        // Phase 276 — MusicBrainz at one request a second, AcoustID only with a key.
        matcher = dev.jellystructure.music.MusicMatchService(
            musicStore,
            musicBrainz,
            dev.jellystructure.music.AcoustIdClient({ configStore.current.apiKeys.acoustidClientKey }),
            configStore,
            fingerprint = { path -> dev.jellystructure.media.FfmpegRunner.acoustIdFingerprint(path) },
            history = mediaHistory,
        ),
        // Phase 277 — covers, artist pictures, biographies, lyrics, album.nfo / artist.nfo.
        media = dev.jellystructure.music.MusicMediaService(
            musicStore, artworkDownloader, configStore, jellyfinClient,
            dev.jellystructure.music.FanartTvClient { configStore.current.apiKeys.fanartTvKey },
            mediaHistory,
            dev.jellystructure.media.KnownFailures(db),
            dev.jellystructure.music.DiscogsClient { configStore.current.apiKeys.discogsToken },
            musicBrainz,
            dataDir,
        ),
        // Phase 280 — audiobooks: the folder is the book.
        audiobooks = dev.jellystructure.audiobooks.AudiobooksScanner(configStore, jellyfinClient, dev.jellystructure.audiobooks.AudiobooksStore(db), tags = musicStore, history = mediaHistory),
        versions = dev.jellystructure.music.MusicVersionService(musicStore, mediaHistory),
    )
    // DEB-7166 (FR-1 to FR-4) — a song's and an album's jellystructure tag reaches Jellyfin: after every writer's change (the store tells
    // it), after each scan_music for what the scan made new, and in an hourly comparison with Jellyfin's own tags.
    val musicTagSync = dev.jellystructure.music.MusicTagSync(
        musicStore, musicPipeline.media, configStore, jellyfinClient, definedTags = { jsTagStore.all().map { it.name } }, scope = rootScope,
    )
    musicTagSync.attach()
    musicPipeline.scanner.onScanned = { made -> musicTagSync.afterScan(made) }
    musicPipeline.scanner.onHealed = { ids -> ids.forEach { musicPipeline.media.rewriteClearedNfo(it) } }
    rootScope.launch {
        delay(120_000L)
        while (true) {
            runCatching { musicTagSync.pass() }.onFailure { if (it is kotlinx.coroutines.CancellationException && !isActive) throw it; Logger.warn("music tags: the hourly comparison failed — ${it.message}", "music") }
            delay(600_000L)   // looks every ten minutes, runs at most hourly (and after a scan, which moves the hour on)
        }
    }
    // Phase 307 — nothing goes to a public database until someone presses Publish. The queue survives a restart; an
    // item a restart left `publishing` goes back to `waiting` (FR-307-1), and only an admin's press wakes the worker.
    val publishQueue = dev.jellystructure.publish.PublishQueue(db, onOutcome = { item, error ->
        if (item.target == dev.jellystructure.publish.PublishQueue.LRCLIB) musicPipeline.media.recordLrclibOutcome(item.subject, item.label, error)
    })
    runCatching { publishQueue.recover() }.onFailure { Logger.warn("publish queue: recovery failed — ${it.message}", "publish") }
    publishQueue.scope = rootScope
    // Phase 305 (dev review 6) — `compare_songs`: whole-song fingerprints cached under the data directory.
    musicPipeline.compare = dev.jellystructure.music.MusicCompareSongsStep(
        musicStore, dev.jellystructure.music.MusicFingerprintCache(dataDir, { path -> dev.jellystructure.media.FfmpegRunner.musicFingerprint(path) }),
    )
    val imageProxyService = dev.jellystructure.tv.RaviloArtworkService(dataDir, configStore, mediaStore, artworkDownloader, mediaHistory, rootScope)
    // DEB-10841 (studio FR-2.7) — the studio's snapshots, under the data directory and never the media folder; an hour's life, swept every ten minutes.
    val artworkSnapshots = dev.jellystructure.media.ArtworkSnapshots("$dataDir/artwork-snapshots", dev.jellystructure.media.FfmpegSnapshotTools())
    rootScope.launch { while (true) { delay(600_000L); runCatching { artworkSnapshots.sweep() } } }
    // DEB-10842 (studio FR-14) — recipes and the five previous files per target, under the data directory and never the media folder.
    val artworkVault = dev.jellystructure.media.ArtworkVault(dataDir)
    val channelLogoStore = dev.jellystructure.tv.ChannelLogoStore(dataDir)
    val qbClient = QBittorrentClient()
    val seedingSnapshot = SeedingSnapshot(configStore, qbClient)
    val seedingGuard = SeedingGuard(seedingSnapshot)
    // Phase 178 §FR-178-3 — qBittorrent alternative-speed-limits throttle while a TV plays.
    val playbackThrottleStore = dev.jellystructure.torrent.PlaybackThrottleStore("$dataDir/qbt_throttle.json")
    playbackThrottleStore.load()
    val playbackThrottleService = dev.jellystructure.torrent.PlaybackThrottleService(configStore, qbClient, playbackThrottleStore)
    rootScope.launch { playbackThrottleService.recoverOnStartup() }
    val seerrClient = dev.jellystructure.seerr.SeerrClient()
    // Phase 274 — films the household hasn't got, from Seerr; built by `build_suggestions`, grouped by 270's AI runner.
    val suggestionService = dev.jellystructure.suggestions.SuggestionService(db, configStore, seerrClient, mediaStore, jellyfinClient)
    suggestionService.recommendations = recommendationService
    suggestionService.ai = aiJobs
    aiJobs.clustersSink = suggestionService.clustersSink
    dev.jellystructure.suggestions.SuggestionService.current = suggestionService
    suggestionService.start(rootScope)
    val bazarrClient = dev.jellystructure.bazarr.BazarrClient()
    val arrRescan = ArrRescanService(configStore, arrClient, rootScope)
    val sonarrEnrich = SonarrEnrichService(mediaStore, arrClient, configStore)
    val upcomingService = dev.jellystructure.tv.UpcomingService(configStore, arrClient, mediaStore, tmdbClient, artworkDownloader,
        appLanguage = raviloConfigService::appLanguage)  // Phase 271; DEB-9863
    // Phase 109: single-worker persistent queue for heavy media edits (ffmpeg remuxes) — see the class
    // doc for why enqueue-then-drain replaces running ffmpeg inline on the request thread.
    // Phase 254 — deep checks + replace-from-source repairs. One instance: the queue runs the jobs,
    // Triage/Library/the detail routes read it through FileDamage.
    val fileIntegrity = dev.jellystructure.media.FileIntegrityService(db, seedingSnapshot)
    // Phase 314 (FR-314-13) — the images and NFO Radarr deletes when a `moviefile` row changes under it, written back
    // by the write path itself instead of by the next hourly pass (DEB-869).
    val filmAssets = dev.jellystructure.media.FilmAssets(mediaStore, artworkDownloader) { configStore.current }
    // Phase 316 — films with no folder of their own: the Dashboard warning and the owner's Apply.
    val looseFilms = dev.jellystructure.media.LooseFilmsService(configStore, mediaStore, jellyfinClient, arrClient, qbClient, seedingSnapshot, mediaHistory, db, filmAssets)
    // DEB-11529 (a-title-shows-its-extras FR-11–FR-13) — Arrange extras; the Library run's finder, the Dashboard row and the routes find it by `current`.
    dev.jellystructure.media.ExtrasArrangeService(configStore, mediaStore, looseFilms, jellyfinClient, arrClient, mediaHistory, db)
    dev.jellystructure.media.FileDamage.service = fileIntegrity
    dev.jellystructure.media.TimelineHolesFlags.service = fileIntegrity.timeline   // DEB-3637
    // Phase 255 — a track that stops before the file does: the tail probe, its table, and the two Triage types.
    val trackCoverage = dev.jellystructure.media.TrackCoverageService(db, fileIntegrity)
    // Phase 261 (FR-261-9) — the last run of each pipeline step per title, behind the title page's Checks card.
    val stepRuns = dev.jellystructure.media.StepRunStore(db)
    // DEB-1664 (FR-9) — when each processing feature last ran.
    val processingRuns = dev.jellystructure.media.ProcessingRuns(db)
    // DEB-2476 (DEB-2474) — Auto-fetch: the engine, the lane per site, and the schedule tick (off unless `[autofetch] enabled`).
    val autofetchWorld = dev.jellystructure.autofetch.ProductionWorld(
        configStore, db, tmdbClient, arrClient, jellyfinClient, mediaStore, mediaHistory, activityLog,
        waitForViewers = { dev.jellystructure.media.MediaJobQueue.waitsForPlayback(true, configStore.current.scan.deferWhilePlaying, dev.jellystructure.tv.isPlaybackActive()) },
        playbackActive = { dev.jellystructure.tv.isPlaybackActive() },
        scanner = scanner, dataDir = dataDir, scanRunning = { scanTracker.running },
    )
    val autofetchTools = dev.jellystructure.autofetch.ProductionMediaTools()
    val autofetchLanes = dev.jellystructure.autofetch.SiteLanes(autofetchStore, dev.jellystructure.autofetch.KtorTransport, sessions = autofetchStore)
    val autofetchEngine = dev.jellystructure.autofetch.AutofetchEngine(autofetchStore, autofetchLanes, autofetchTools, autofetchWorld)
    @OptIn(kotlin.uuid.ExperimentalUuidApi::class)
    val autofetchService = dev.jellystructure.autofetch.AutofetchService(autofetchStore, autofetchEngine, autofetchLanes, autofetchTools, autofetchWorld) { kotlin.uuid.Uuid.random().toString() }
    val autofetchRuntime = dev.jellystructure.autofetch.AutofetchRuntime(autofetchStore, autofetchEngine, autofetchService, autofetchLanes, autofetchWorld, rootScope)
    // DEB-2478 (DEB-2474, FR-5) — the investigation: one conversation with the model per fetcher, on the synchronous Messages API.
    @OptIn(kotlin.uuid.ExperimentalUuidApi::class)
    run {
        val ai = dev.jellystructure.autofetch.AiJobsInvestigationAi(configStore, { aiJobs })
        // DEB-8874 (FR-17.1) — the sandbox's two sockets live in one shared directory; blank means no sandbox, and the investigation is as it was.
        val sandboxDir = configStore.current.autofetch.sandboxDir.trim().trimEnd('/')
        var sandbox: dev.jellystructure.autofetch.Sandbox? = null
        var sandboxProxy: dev.jellystructure.autofetch.SandboxProxy? = null
        if (sandboxDir.isNotEmpty()) {
            val proxy = dev.jellystructure.autofetch.SandboxProxy(dev.jellystructure.autofetch.PosixSandboxResolver, dev.jellystructure.autofetch.KtorSandboxUpstream)
            val up = runCatching { kotlinx.coroutines.runBlocking { dev.jellystructure.autofetch.SandboxProxyServer(proxy, "$sandboxDir/proxy.sock", rootScope).start() } }
            if (up.isSuccess) {
                sandbox = dev.jellystructure.autofetch.UnixSandbox("$sandboxDir/exec.sock"); sandboxProxy = proxy
                autofetchTools.sandbox = sandbox; autofetchTools.sandboxProxy = proxy; autofetchTools.lanes = autofetchLanes
            } else dev.jellystructure.log.Logger.warn("auto-fetch: the sandbox proxy could not start in $sandboxDir: ${up.exceptionOrNull()?.message}", "autofetch")
        }
        // DEB-9621 (FR-17.14) — a `max_turns` below 40 that was saved before this build is raised to 40, once, at its first start with the sandbox on.
        if (sandbox != null) runCatching {
            kotlinx.coroutines.runBlocking {
                dev.jellystructure.autofetch.StepLimit.raiseOnce(autofetchStore, autofetchWorld.nowSec(), { configStore.current.ai.autofetch.maxTurns },
                    { turns -> val c = configStore.current; configStore.update(c.copy(ai = c.ai.copy(autofetch = c.ai.autofetch.copy(maxTurns = turns)))) },
                    { line -> autofetchWorld.activity("info", line) })
            }
        }.onFailure { dev.jellystructure.log.Logger.warn("auto-fetch: the step limit could not be raised: ${it.message}", "autofetch") }
        val investigator = dev.jellystructure.autofetch.Investigator(
            ai, autofetchLanes, autofetchTools, autofetchWorld, dev.jellystructure.autofetch.RecipeProof(autofetchTools, autofetchWorld),
            sandbox = sandbox, sandboxProxy = sandboxProxy, memory = autofetchStore,
            libraries = {
                autofetchWorld.libraries().filter { !it.skip && it.collectionType.equals("tvshows", true) && it.localPath.isNotBlank() }
                    .map { dev.jellystructure.autofetch.LibraryChoice(it.localPath.trimEnd('/'), it.name) }
            },
            existing = { autofetchEngine.existingCodes(it) },
            today = { dev.jellystructure.util.epochTicksToIso(autofetchWorld.nowSec() * 10_000_000L).take(10) },
        )
        autofetchRuntime.proposer = dev.jellystructure.autofetch.Proposer(ai, autofetchStore, autofetchWorld, autofetchService)
        autofetchRuntime.investigations = dev.jellystructure.autofetch.Investigations(ai, investigator, autofetchService, autofetchStore, autofetchWorld, rootScope, engine = autofetchEngine) { kotlin.uuid.Uuid.random().toString() }
        autofetchEngine.repairHook = autofetchRuntime.investigations   // DEB-8877 (FR-17.8) — a failed run asks for its repair
    }
    autofetchRuntime.startTick()
    dev.jellystructure.media.TrackCoverageFlags.service = trackCoverage
    // Phase 273 — does each sidecar subtitle belong to its video; its references; the one rule for what viewers see.
    val subtitleReferences = dev.jellystructure.subtitles.SubtitleReferences(db, jellyfinClient, configStore)
    val subtitleChecks = dev.jellystructure.subtitles.SubtitleCheckService(db, mediaStore, configStore, subtitleReferences, mediaHistory)
    dev.jellystructure.subtitles.SubtitleVerdicts.reportOnly = { configStore.current.subtitleCheck.reportOnly }
    // Phase 317 — sound that runs ahead of (or behind) the picture, measured by the sidecar on GPU 1.
    val avSync = dev.jellystructure.media.AvSyncService(db, fileIntegrity, configStore, mediaStore, mediaHistory)
    dev.jellystructure.media.AvSyncFlags.service = avSync
    subtitleChecks.init()
    // DEB-2205 (FR-6) — every embedded text subtitle as WebVTT, extracted by us (not Jellyfin's index-keyed cache).
    val embeddedSubtitleCache = dev.jellystructure.tv.EmbeddedSubtitleCache("$dataDir/subtitles/embedded", rootScope)
    playbackService.embeddedSubtitles = embeddedSubtitleCache
    playbackService.scrubPreviews = dev.jellystructure.tv.ScrubPreviewService(dataDir, configStore)   // DEB-5849 (FR-3)
    val mediaJobQueue = dev.jellystructure.media.MediaJobQueue(db, mediaStore, broadcaster, jellyfinClient, configStore, mediaHistory, seedingGuard, arrRescan, rootScope, mediaSegmentStore, fingerprintService, artworkService = imageProxyService, fileIntegrity = fileIntegrity, trackCoverage = trackCoverage, stepRuns = stepRuns, subtitleChecks = subtitleChecks, avSync = avSync, embeddedSubtitles = embeddedSubtitleCache, audioEditions = audioEditionStore)
    // DEB-3642 — the playback plan reads the file checks (ghost tracks, a broken header), and a rescued start queues its own check.
    playbackService.fileChecks = dev.jellystructure.media.StoredFileChecks(fileIntegrity, mediaJobQueue, { mediaStore.allItems() }, rootScope, trackCoverage)
    // Phase 278 (FR-278-7) — music's Convert…, a job on the media lane.
    // Phase 284 — the one tag writer: albums, converted songs and books all go through it (and Lidarr, read-only, beside it).
    val lidarrClient = dev.jellystructure.arr.LidarrClient()
    val tagWriter = dev.jellystructure.music.MusicTagWriter(musicStore, configStore, seedingGuard, jellyfinClient, mediaHistory, lidarrClient, dev.jellystructure.media.KnownFailures(db))
    musicPipeline.tags = tagWriter
    // DEB-7162 (FR-6) — what Lidarr imported gets the tag `lidarr`: two minutes after start, then every half hour. A pass that
    // cannot read Lidarr changes nothing; it never removes a tag, and sends nothing to Jellyfin or to Lidarr.
    val lidarrTags = dev.jellystructure.music.MusicLidarrTags(
        musicStore, configStore, jsTagStore,
        read = { url, key -> lidarrClient.trackFilePaths(url, key) },
        scan = { musicPipeline.scanner.scan() },
        busy = { scanTracker.running },
    )
    rootScope.launch(dev.jellystructure.ops.GateClass.BACKGROUND) {
        delay(2 * 60_000L)
        while (true) {
            runCatching { lidarrTags.run() }
                .onSuccess { Logger.info(it.sentence(), "music") }
                .onFailure { Logger.warn("Lidarr tag pass failed: ${it.message}", "music") }
            delay(30 * 60_000L)
        }
    }
    mediaJobQueue.tagWriter = { albumId, onFile, cancelled ->
        val o = tagWriter.writeAlbum(albumId, onFile = onFile, cancelled = cancelled)
        when {
            o == null -> "That album isn't in the library any more"
            o.failed.isNotEmpty() && o.written == 0 -> o.failed.joinToString(" · ")
            else -> null
        }
    }
    musicPipeline.convert = dev.jellystructure.music.MusicConvert(musicStore, configStore, seedingGuard, jellyfinClient, mediaHistory).also { c ->
        c.tagWriter = tagWriter
        mediaJobQueue.audioConverter = { owner, paths, onFile, cancelled -> c.run(owner, paths, onFile, cancelled) }
    }
    // Phase 314 (FR-314-15) — the versions library's viewers: it stays off every home screen, and an account
    // that cannot see it is named for the owner. Rate-limited to once an hour inside the class.
    val versionsLibraryVisibility = dev.jellystructure.filefix.VersionsLibraryVisibility(jellyfinClient, ::nowEpochSec)
    // Phase 314 — a file every device can play directly: the dry run, Apply, one job at a time on the media lane.
    val fileFix = dev.jellystructure.filefix.FileFixService(
        db = db, store = mediaStore, config = { configStore.current }, history = mediaHistory,
        seeding = { path -> seedingGuard.check(path, configStore.current, inPlace = true, countRefusal = false) },
        radarrParse = { title ->
            val r = configStore.current.radarr?.takeIf { it.enabled && it.url.isNotBlank() }
            if (r == null) dev.jellystructure.arr.ArrParseResult(null, 0) else arrClient.parseRelease(r.url, r.apiKey, title)
        },
        afterWrite = { item, nudgeArr ->
            val cfg = configStore.current
            if (!item.jellyfinId.isNullOrBlank() && cfg.apiKeys.jellyfinUrl.isNotBlank())
                jellyfinClient.refreshItem(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, item.jellyfinId, full = true)
            if (nudgeArr) arrRescan.nudge(item)   // FR-314-12 — never for a kind C version (DEB-868)
        },
        // Phase 314 (FR-314-12) — read-only: what Radarr has the film's file as, around a kind C write and its Remove.
        radarrLink = object : dev.jellystructure.filefix.RadarrLink {
            private fun radarr() = configStore.current.radarr?.takeIf { it.enabled && it.url.isNotBlank() }
            override suspend fun read(item: dev.jellystructure.model.MediaItem): dev.jellystructure.filefix.RadarrMovieLink? {
                val r = radarr() ?: return null
                val movieId = arrClient.findMovieId(r.url, r.apiKey, item.tmdbId ?: return null) ?: return null
                return dev.jellystructure.filefix.RadarrMovieLink(movieId, arrClient.movieFileIdOf(r.url, r.apiKey, movieId) ?: return null)
            }
            override suspend fun files(movieId: Int): List<dev.jellystructure.arr.RadarrFileRow> =
                radarr()?.let { arrClient.movieFilesOf(it.url, it.apiKey, movieId) } ?: emptyList()
        },
        // Phase 314 (FR-314-13) — the version write and its Remove put the film's images and NFO back themselves.
        reassertAssets = { item -> filmAssets.reassert(item.id) },
        playbackActive = {
            dev.jellystructure.media.MediaJobQueue.waitsForPlayback(true, configStore.current.scan.deferWhilePlaying, dev.jellystructure.tv.isPlaybackActive())
        },
        now = ::nowEpochSec,
        today = { dev.jellystructure.filefix.isoDateUtc(nowEpochSec()) },
        // Phase 314c — a Dolby Vision 7 original renamed after its folder, by 316's mover (in place).
        renameOriginal = { path -> looseFilms.renameToFolder(path) },
        // Phase 314 (FR-314-15, DEB-875) — the version lives in the versions library, and Jellyfin groups it with the
        // film by an explicit merge. Asserted, never remembered: the item is looked up by path first (so a version
        // written months ago is still mergeable), and only a path Jellyfin does not know yet is reported and waited
        // for. No library scan is triggered anywhere on this path, so the kind needs no admin session per version —
        // and FR-314-21's retry keeps that true for the write whose report Jellyfin drops.
        groupVersion = { item, versionPath, patient ->
            val cfg = configStore.current
            val base = cfg.apiKeys.jellyfinUrl.trimEnd('/')
            val token = cfg.apiKeys.jellyfinToken
            val filmId = item.jellyfinId
            val root = cfg.fileFix.versionsRoot()
            val jfPath = dev.jellystructure.filefix.jellyfinViewOf(versionPath, cfg.libraries)
            val libraryId = root?.let { r ->
                dev.jellystructure.filefix.versionsLibraryIdOf(
                    jellyfinClient.getLibraries(base, token),
                    dev.jellystructure.filefix.jellyfinViewOf(r, cfg.libraries),
                )
            }
            suspend fun findVersionItem(): String? =
                libraryId?.let { jellyfinClient.itemsOfLibrary(base, token, it).firstOrNull { i -> i.path == jfPath }?.id }
                    ?: jellyfinClient.findRecentItemByPath(base, token, jfPath)?.id
            when {
                base.isBlank() || filmId.isNullOrBlank() ->
                    dev.jellystructure.filefix.VersionGrouping(false, "Jellyfin is not configured for this film")
                libraryId == null ->
                    dev.jellystructure.filefix.VersionGrouping(false, "no Jellyfin library holds $jfPath — add the versions root as a library in Jellyfin")
                else -> {
                    var versionId = findVersionItem()
                    if (versionId == null) {
                        // Measured on 12.1 (DEB-875, DEB-1009): reporting the one created path resolves it into an
                        // item in under a minute **once that library holds any item at all** — `LibraryMonitor` walks
                        // up the reported path for a `BaseItem` it already knows, so a library Jellyfin has never
                        // scanned drops the report with a 204 and no log line. Two minutes of patience after a write;
                        // FR-314-21's retry asks impatiently, because it comes back in a quarter of an hour.
                        jellyfinClient.notifyMediaUpdated(base, token, listOf(jfPath to "Created"))
                        if (patient) repeat(8) {
                            if (versionId == null) {
                                kotlinx.coroutines.delay(15_000)
                                versionId = findVersionItem()
                            }
                        }
                    }
                    val id = versionId
                    when {
                        id == null -> dev.jellystructure.filefix.VersionGrouping(false, "Jellyfin has not resolved $jfPath into an item yet")
                        // Idempotent: the film is always the first id, so it stays the title the library shows, and a
                        // pair that is already merged is merged again to the same state.
                        jellyfinClient.mergeVersions(base, token, listOf(filmId, id)) ->
                            dev.jellystructure.filefix.VersionGrouping(true, "grouped with the film as a version")
                        else -> dev.jellystructure.filefix.VersionGrouping(false, "Jellyfin refused the merge")
                    }
                }
            }
        },
        // FR-314-21 (DEB-1009) — the retry's one read: which files Jellyfin already shows as these films' sources.
        // One request for every film, so a tick that finds everything grouped — the normal case — costs exactly one.
        groupedSourcePaths = { films ->
            val cfg = configStore.current
            val base = cfg.apiKeys.jellyfinUrl.trimEnd('/')
            if (base.isBlank()) emptyMap()
            else jellyfinClient.sourcePathsOfItems(base, cfg.apiKeys.jellyfinToken, films.mapNotNull { it.jellyfinId })
        },
        // FR-314-15 — a deleted version is reported as deleted and Jellyfin drops the alternate itself.
        ungroupVersion = { versionPath ->
            val cfg = configStore.current
            if (cfg.apiKeys.jellyfinUrl.isNotBlank()) {
                jellyfinClient.notifyMediaUpdated(cfg.apiKeys.jellyfinUrl.trimEnd('/'), cfg.apiKeys.jellyfinToken,
                    listOf(dev.jellystructure.filefix.jellyfinViewOf(versionPath, cfg.libraries) to "Deleted"))
            }
            Unit
        },
        // FR-314-15 — the refusal's input: a versions root inside one of these would have Radarr adopt the version.
        arrRootFolders = {
            val cfg = configStore.current
            listOfNotNull(cfg.radarr, cfg.sonarr).filter { it.enabled && it.url.isNotBlank() }
                .flatMap { runCatching { arrClient.rootFolders(it.url, it.apiKey) }.getOrDefault(emptyList()) }
        },
        // FR-314-15 — the versions library stays off every viewer's home screen, and an account that cannot see it at
        // all is reported rather than granted. Display preferences only: `EnabledFolders` is the owner's. At most
        // once an hour, because it is asserted after every grouping and a grouping happens on every pass.
        assertViewerVisibility = { versionsLibraryVisibility.assertNow(configStore.current) },
        // FR-314-19 (DEB-986) — acceptance 10: what that pass last found, on the kind C card. Read, never re-run —
        // the card polls and the pass talks to Jellyfin; and a report only, offering nothing that widens a permission.
        restrictedViewers = { versionsLibraryVisibility.restricted },
    )
    dev.jellystructure.filefix.FileFixService.current = fileFix
    mediaJobQueue.fileFixer = { path, kind, cancelled, progress -> fileFix.runJob(path, kind, cancelled, progress) }
    // DEB-11781 (DEB-11779) — Shift audio: the one-click `av_shift` job on the media lane, and the page's states and request.
    val avShift = dev.jellystructure.media.AvShiftService(
        ports = dev.jellystructure.media.AvSyncShiftPorts(avSync), resolve = { mediaStore.resolve(it) }, history = mediaHistory,
        seeding = { path -> seedingGuard.check(path, configStore.current, inPlace = true, countRefusal = false) },
        afterWrite = { item, nudgeArr ->
            val cfg = configStore.current
            if (!item.jellyfinId.isNullOrBlank() && cfg.apiKeys.jellyfinUrl.isNotBlank())
                jellyfinClient.refreshItem(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, item.jellyfinId, full = true)
            if (nudgeArr) arrRescan.nudge(item)
        },
        queueChecks = { item, path -> mediaJobQueue.queueChecksAfterWrite(item, path) },
        queueMeasure = { item, path -> mediaJobQueue.queueAvSyncAfterUndo(item, path) },
    )
    mediaJobQueue.avShifter = { mediaId, job, stop, step -> avShift.run(mediaId, job, stop, step) }
    dev.jellystructure.media.AvShiftFlags.page = dev.jellystructure.media.AvShiftPage(
        avSync, mediaJobQueue, seeding = { path -> seedingGuard.check(path, configStore.current, inPlace = true, countRefusal = false) },
    )
    // DEB-2051 — the AVI→MKV conversion a failed language edit leads to; films only, started only by a press.
    mediaJobQueue.containerConverter = dev.jellystructure.media.ContainerConverter(dev.jellystructure.media.ContainerConvertPorts(configStore, seedingGuard, looseFilms))
    runCatching { db.fileFixQueries.resetRunning() }   // a restart mid-job: the row goes back to pending, the work file is swept
    rootScope.launch(dev.jellystructure.ops.GateClass.BACKGROUND) {
        while (true) {
            kotlinx.coroutines.delay(60_000)
            runCatching {
                // FR-262-1 — the queue's own rule (the row asks to wait; the household switch is read live), not playback alone.
                if (!dev.jellystructure.media.MediaJobQueue.waitsForPlayback(true, configStore.current.scan.deferWhilePlaying, dev.jellystructure.tv.isPlaybackActive())) fileFix.nextToQueue(mediaJobQueue.fileFixJobActive())?.let { row ->
                    mediaJobQueue.enqueueFileFix(row.media_id, "Make file play directly · ${row.label}", row.path, row.kind)
                }
            }.onFailure { Logger.warn("file fix: queue tick failed: ${it.message} (314)", "jobs") }
        }
    }
    // FR-314-21 (DEB-1009) — the pass FR-314-15's "the next pass tries again" always meant. Until this, the merge
    // assertion was reachable only from `planOne`, i.e. from the *Find files*, *Rename* and *Remove* presses, so a
    // version whose grouping window passed stayed on disk and ungrouped until somebody was in the admin — which on
    // prod cost half an hour and a full dry run. It triggers no scan: one read when kind C has written anything,
    // nothing at all when it has not.
    rootScope.launch(dev.jellystructure.ops.GateClass.BACKGROUND) {
        while (true) {
            kotlinx.coroutines.delay(dev.jellystructure.filefix.FileFixService.GROUPING_RETRY_EVERY_MS)
            runCatching { fileFix.assertVersionGrouping() }
                .onFailure { Logger.warn("file fix: grouping retry failed: ${it.message} (314, FR-314-21)", "jobs") }
        }
    }
    // R346 (FR-R346-7, DEB-6831) — a file Jellyfin lists a minute after it was placed has no id in the store until the next
    // scan; this fills it in within minutes. The id and nothing else; the store is reread every tick and nothing is queued.
    val episodeIdMatcher = dev.jellystructure.media.EpisodeIdMatcher(
        series = {
            val cfg = configStore.current
            if (cfg.apiKeys.jellyfinUrl.isBlank() || cfg.apiKeys.jellyfinToken.isBlank()) emptyList()
            else mediaStore.allItems().filter { it.kind == dev.jellystructure.model.MediaKind.TV_SHOW && !it.jellyfinId.isNullOrBlank() &&
                !dev.jellystructure.media.LibraryMatching.keptOut(it, cfg) }
        },
        reread = { id -> mediaStore.get(id) },
        jellyfinEpisodes = { jfId ->
            val k = configStore.current.apiKeys
            jellyfinClient.getSeriesEpisodesMeta(k.jellyfinUrl.trimEnd('/'), k.jellyfinToken, jfId)
        },
        jellyfinView = { path -> dev.jellystructure.filefix.jellyfinViewOf(path, configStore.current.libraries) },
        onDisk = { path -> kotlinx.io.files.SystemFileSystem.exists(kotlinx.io.files.Path(path)) },
        save = { mediaStore.updateOne(it) },
        tellJellyfin = { jfPath ->
            val k = configStore.current.apiKeys
            jellyfinClient.notifyMediaUpdated(k.jellyfinUrl.trimEnd('/'), k.jellyfinToken, listOf(jfPath to "Created"))
        },
        history = { id -> mediaHistory.forItem(id).filter { it.action == dev.jellystructure.media.EpisodeIdMatcher.HISTORY_ACTION }.map { it.detail } },
        record = { id, text -> mediaHistory.record(id, dev.jellystructure.media.EpisodeIdMatcher.HISTORY_ACTION, text) },
        warn = { id, text -> activityLog.log("warn", "jellyfin", text, mediaId = id) },
        nowSec = { platform.posix.time(null) },
    )
    rootScope.launch(dev.jellystructure.ops.GateClass.BACKGROUND) {
        while (true) {
            kotlinx.coroutines.delay(dev.jellystructure.media.EpisodeIdMatcher.EVERY_MS)
            runCatching { episodeIdMatcher.tick() }
                .onFailure { Logger.warn("episode id match: tick failed: ${it.message} (R346, FR-R346-7)", "jobs") }
        }
    }
    // Phase 281 — the book editor: suggestions from four providers, the cover, Save (tags only with the switch on).
    musicPipeline.audiobooksMedia = musicPipeline.audiobooks?.let { b ->
        dev.jellystructure.audiobooks.AudiobooksMediaService(b.store, dev.jellystructure.audiobooks.AudiobookProviders(configStore, musicPipeline.matcher.mb),
            artworkDownloader, configStore, jellyfinClient, seedingGuard, mediaHistory) { lib -> b.scan(lib) }.also { it.tags = tagWriter }
    }
    mediaJobQueue.start()
    // Phase 273 (§B/§C/§E) — the Bazarr side: steering, the post-processing hook and its history poll, the advisor.
    val bazarrSteering = dev.jellystructure.bazarr.BazarrSteering(db, mediaStore, configStore, bazarrClient,
        dev.jellystructure.bazarr.BazarrService(configStore, bazarrClient), jellyfinClient, mediaHistory, rootScope)
    bazarrSteering.checks = subtitleChecks
    bazarrSteering.enqueueCheck = { item, path -> mediaJobQueue.enqueueSubtitleCheck(item, path) }
    subtitleChecks.steering = bazarrSteering
    bazarrSteering.start()
    val subtitleHook = dev.jellystructure.bazarr.SubtitleHook(mediaStore, configStore, bazarrClient, bazarrSteering, subtitleChecks, jellyfinClient, rootScope)
    subtitleHook.start()
    val bazarrAdvisor = dev.jellystructure.advisor.BazarrAdvisorService(configStore, bazarrClient, db, mediaStore)
    // Phase 254/255's 15-minute sweep loop is gone (Phase 261, FR-261-4): the two file checks are pipeline
    // steps (`verify_files`, `check_track_lengths`) that queue one row per due file on their own cadence.
    // Phase 220 (FR-220-4) — once, in the background, until the marker exists: every served variant for
    // the existing library, so the first viewer to scroll a season never pays for it on the request path.
    rootScope.launch(dev.jellystructure.ops.GateClass.BACKGROUND) { runCatching { mediaJobQueue.enqueuePresizeBackfill() } }
    // Phase 222 (FR-222-6/7) — once at boot, in the background: prune segment rows filed under episodes
    // that no longer exist, then queue the stored waveform envelope for every unit that lacks one.
    rootScope.launch(dev.jellystructure.ops.GateClass.BACKGROUND) {
        runCatching { dev.jellystructure.media.pruneOrphanSegments(mediaStore, mediaSegmentStore, mediaHistory) }
            .onFailure { Logger.warn("Phase 222 orphan sweep failed: ${it.message}", "media") }
        runCatching { mediaJobQueue.enqueueWaveformBackfill() }
            .onFailure { Logger.warn("Phase 222 waveform backfill could not be queued: ${it.message}", "media") }
    }
    // Phase 271 (FR-271-2/6) — TMDB's genre lists, weekly per language in use; then every stored genre
    // name mapped to its id in one batched write. The first pass at startup does the one-time backfill.
    val genreListRefresher = dev.jellystructure.media.GenreListRefresher(tmdbClient, mediaStore, configStore, db)
    rootScope.launch(dev.jellystructure.ops.GateClass.BACKGROUND) {
        while (true) {
            runCatching { genreListRefresher.refreshDue(platform.posix.time(null)) }
                .onFailure { Logger.warn("Genre list refresh failed: ${it.message}", "tmdb") }
            kotlinx.coroutines.delay(dev.jellystructure.media.GenreListRefresher.CHECK_INTERVAL_MS)
        }
    }

    // Phase 298 (FR-298-3) — the library mappings follow Jellyfin (renames included) once at startup, without
    // anyone pressing Save; Settings → Libraries runs the same reconcile whenever it opens. No timer (owner).
    rootScope.launch(dev.jellystructure.ops.GateClass.BACKGROUND) {
        runCatching { dev.jellystructure.config.LibraryReconciler.reconcileNow(jellyfinClient, configStore, mediaStore) }
            .onFailure { Logger.warn("Library reconcile failed: ${it.message}", "config") }
    }

    // Phase 243 (FR-243-2) — keep the connected Jellyfin's version fresh on its own.
    //
    // Found by deploying it: `testConnection` (the only thing that latches the version) is called
    // from exactly two places — `/api/health/full` and the setup route — both of which are
    // admin-triggered. So `/api/health`'s `jellyfin_version` read **null indefinitely** until
    // somebody happened to open the health panel, which defeats the requirement's whole purpose:
    // the version is meant to be the fact that IS there when a server changes underneath us, not one
    // that appears if a person goes looking.
    //
    // One unauthenticated GET per half hour against a route that needs no credential, on the
    // BACKGROUND gate so it can never compete with playback negotiation for a reserved permit. The
    // first probe runs at startup, which is also when a version change is most likely to be news.
    rootScope.launch(dev.jellystructure.ops.GateClass.BACKGROUND) {
        while (true) {
            val cfg = configStore.current
            if (cfg.apiKeys.jellyfinUrl.isNotBlank() && cfg.apiKeys.jellyfinToken.isNotBlank()) {
                runCatching { jellyfinClient.testConnection(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken) }
            }
            kotlinx.coroutines.delay(30 * 60 * 1000L)
        }
    }

    // Phase 110 — one outbound Jellyfin WS per connected Ravilo TV (dashboard messages, remote control).
    // R303 (FR-R303-2) — the play push names what is playing: the same logo URL + ink the detail payloads carry.
    val playPushResolver = dev.jellystructure.tv.PlayPushResolver(mediaStore, artworkDownloader, clearlogoInk, segments = detailService::segmentsFor)
    val sessionBridge = dev.jellystructure.tv.JellyfinSessionBridge(configStore, tvEventBus, rootScope, mediaStore, playPushResolver)
    // Phase 300 — a receiver's borrowed Jellyfin token follows a live sign-in: a rejected one heals from the same
    // user's devices (FR-300-4), and every token change re-checks the old token and restarts the bridge (FR-300-5/-6).
    dev.jellystructure.tv.installBorrowedTokenStore(raviloDeviceService)
    raviloDeviceService.tokenListener = { device, oldToken ->
        rootScope.launch {
            dev.jellystructure.tv.forgetTokenValidity(oldToken)
            sessionBridge.refresh(device)
        }
    }
    // Phase 111 — jellystructure-issued API keys for external tools (Home Assistant etc.), fenced to /api/remote/**.
    val apiKeyStore = dev.jellystructure.auth.ApiKeyStore(db)
    val monitorTokenStore = dev.jellystructure.auth.MonitorTokenStore(db) { nowEpochSec() }   // DEB-8533
    // Phase 114 — realtime ingest: *arr webhooks + Jellyfin's own LibraryChanged reach Ravilo in
    // seconds instead of waiting for the next scheduled scan.
    if (configStore.current.ingest.webhookSecret.isBlank()) {
        rootScope.launch { configStore.update(configStore.current.copy(ingest = configStore.current.ingest.copy(webhookSecret = dev.jellystructure.auth.generateSecureToken()))) }
    }
    // Phase 181 (FR-181-5) — persistent "needs work" set; must exist before RealtimeIngestService, which
    // writes to it.
    val dirtyItemStore = dev.jellystructure.media.DirtyItemStore(db)
    val realtimeIngest = dev.jellystructure.media.RealtimeIngestService(scanner, mediaStore, jellyfinClient, configStore, artworkDownloader, rootScope, broadcaster, mediaHistory, arrRescan, sonarrEnrich, imdbClient, mediaJobQueue, db, mediaSegmentStore, dirtyItemStore)
    autofetchWorld.ingestSeries = { realtimeIngest.enqueue(it) }   // DEB-10231 (FR-R346-8)
    // Phase 181 — the old JellyfinLibraryListener WS fallback is gone (proven live, three separate ways,
    // to never deliver a usable event on this Jellyfin version — spec §2.3); PipelineEngine's
    // sweepJellyfinLibrary() now runs from inside every RunTarget.Library pipeline run instead.
    // Phase 118 (FR C.4) — FD telemetry: the durable defense against the unfixable Ktor Native
    // FD_SETSIZE selector crash is keeping total FDs under the 1024 ceiling; this makes pressure
    // observable (warn/alert thresholds) before the process dies.
    val fdWatchdog = dev.jellystructure.ops.FdWatchdog(configStore, crashMarkerDir, rootScope)
    fdWatchdog.start()
    val acquisitionStore = AcquisitionStore(db)
    val acquisitionService = AcquisitionService(configStore, arrClient, tmdbClient, acquisitionStore, mediaStore, tvEventBus, rootScope)
    acquisitionService.startReconciler()
    // Phase 186 — a request must be able to end: the reconciliation sweep that retires a request once
    // Seerr/*arr ground truth says it's dead (declined, media deleted, *arr entity gone by hand, or a
    // stale FAILED past the retention window), plus the `POST /acquisition/request/remove` route's
    // admin-triggerable full cascade — the 2026-09-04 manual three-system cleanup, now one call.
    val requestLifecycleService = dev.jellystructure.seerr.RequestLifecycleService(configStore, requestIntentStore, acquisitionStore, acquisitionService, seerrClient, arrClient, mediaStore, rootScope)
    requestLifecycleService.startSweeper()
    // Phase 147 — Live TV surfaced from Jellyfin; jsTagStore-style JSON store (no SQLDelight migration)
    // for the per-channel lineup overrides + guide-cadence settings.
    val liveTvStore = dev.jellystructure.tv.LiveTvStore("$dataDir/livetv.json")
    liveTvStore.load()
    val liveTvService = dev.jellystructure.tv.LiveTvService(dataDir, liveTvStore, jellyfinClient, configStore, tvEventBus, tagDefs = jsTagStore, scope = rootScope)
    liveTvService.carryOver()  // DEB-4387 (FR-5.1.2) — epg_cadence_minutes becomes epg_schedule, once
    // Bug fix: channel names/logos/current-program only ever lived in an in-memory cache populated by
    // sync(), which was only called from admin routes — after every restart, Live TV showed placeholder
    // "Channel N" text (previously the raw Jellyfin id) until an admin happened to open Live TV settings.
    // Cheap (one Jellyfin GET, see sync()'s own doc comment) and safe to call unconditionally — it no-ops
    // if Jellyfin isn't configured/reachable yet.
    rootScope.launch { runCatching { liveTvService.sync() } }
    // DEB-11491 (FR-6) — a channel's tags are compared with Jellyfin's hourly (and after every channel sync, which is in the service).
    rootScope.launch {
        delay(150_000L)
        while (true) {
            runCatching { liveTvService.tagSync.pass() }.onFailure { if (it is kotlinx.coroutines.CancellationException && !isActive) throw it; Logger.warn("live tv tags: the hourly comparison failed — ${it.message}", "livetv") }
            delay(600_000L)   // looks every ten minutes, runs at most hourly
        }
    }
    // Phase 258 (FR-258-2) — the five policy fields on ravilo_device follow Jellyfin: one pass at start
    // (the drifted rows are corrected within a minute of a deploy — dev review item 6: not "before any
    // request", a start hook cannot promise that), then every five minutes; the events-socket connect
    // trigger lives in Server.kt. Skipped silently while Jellyfin is not configured yet: a fresh install
    // must not log a failed pass every five minutes.
    // DEB-2518 (FR-7) — the filter tags the accounts name, compared hourly and after a full scan with Jellyfin's own list.
    val filterTagCheck = dev.jellystructure.media.FilterTagCheck(
        items = { mediaStore.allItems() },
        jellyfinIdsWith = { tag ->
            val keys = configStore.current.apiKeys
            if (keys.jellyfinUrl.isBlank() || keys.jellyfinToken.isBlank()) null else jellyfinClient.getItemIdsByTag(keys.jellyfinUrl, keys.jellyfinToken, tag)
        },
        push = { titles -> dev.jellystructure.server.routes.pushNfosAndRefresh(titles, configStore, jellyfinClient, mediaStore, "filter-tag-save") },
        scope = rootScope,
        clock = { platform.posix.time(null) * 1000L },
        musicDiff = { tag -> musicTagSync.diff(tag) },   // DEB-7166 (FR-7)
        musicRepair = { tag, diff -> musicTagSync.repair(tag, diff) },
    )
    scanTracker.onComplete = { filterTagCheck.afterScan() }
    // DEB-2518 (FR-12) — single-sign-on accounts with no tag filter, from the same /Users read; dismissals persist beside the other small JSON stores.
    val unfilteredSsoAccounts = dev.jellystructure.tv.UnfilteredSsoAccounts("$dataDir/sso-unfiltered.json")
    unfilteredSsoAccounts.load()
    // DEB-2675 (DEB-2672) — a user Jellyfin no longer lists, on two complete reads in a row, is signed out and their data removed.
    val goneUserRemoval = dev.jellystructure.tv.GoneUserRemoval(
        db, raviloDeviceService, sessionService,
        dropCaches = { id -> dev.jellystructure.tv.PlaystateCache.forget(id); homeFeedService.forgetUser(id) },
        clock = { platform.posix.time(null) * 1000L },
        pushSignInRemoved = { userId, deviceId -> tvEventBus.notifySignInRemoved(userId, deviceId) },   // DEB-5777 (FR-143-2)
    )
    val devicePolicyReconciler = dev.jellystructure.tv.DevicePolicyReconciler(
        deviceService = raviloDeviceService,
        fetchUsers = {
            val keys = configStore.current.apiKeys
            if (keys.jellyfinUrl.isBlank() || keys.jellyfinToken.isBlank()) emptyList()
            else jellyfinClient.getUsersOrNull(keys.jellyfinUrl, keys.jellyfinToken)
        },
        onPolicyChanged = { userId -> tvEventBus.notifyHomeChanged(userId) },
        onConfigChanged = { userId -> tvEventBus.notifyConfigChanged(userId) },   // DEB-1854
        onUsersRead = { users -> filterTagCheck.noteUsers(users); unfilteredSsoAccounts.noteUsers(users) },   // DEB-2518 (FR-7, FR-12)
        candidates = { goneUserRemoval.candidateIds() },
        onUserGone = { id -> goneUserRemoval.remove(id) },
        nameFromData = { id -> goneUserRemoval.nameFromData(id) },
    )
    // DEB-2675 (FR-3, FR-8) — the loops that read Jellyfin per user skip a marked user, and a 404 asks for a check.
    dev.jellystructure.tv.PlaystateCache.presence = devicePolicyReconciler
    homeFeedService.presence = devicePolicyReconciler
    recommendationService.presence = devicePolicyReconciler
    rootScope.launch {
        runCatching { devicePolicyReconciler.reconcileAll("start") }
            .onFailure { Logger.warn("Policy refresh (start) failed: ${it.message}", "auth") }
        while (shutdownRequested.value == 0) {
            delay(dev.jellystructure.tv.DevicePolicyReconciler.INTERVAL_MS)
            runCatching { devicePolicyReconciler.reconcileAll("interval") }
                .onFailure { Logger.warn("Policy refresh (interval) failed: ${it.message}", "auth") }
        }
    }
    // R368 + 304a — every playback is a session; restored after a restart, published to the apps and the admin.
    // 320 — the support lane. Available only while `[support] enabled` AND an AI key is set (FR-320-1); a change to either
    // is pushed as the `config_changed` Ravilo already re-fetches on, so an entry appears and disappears without a restart.
    val supportService = dev.jellystructure.support.SupportService(
        db, { configStore.current },
        languageOf = { userId -> raviloConfigService.getConfig(userId).uiLanguage },
        nameOf = { userId -> raviloDeviceService.allDevices().firstOrNull { it.jellyfinUserId == userId }?.jellyfinUsername },
    )
    dev.jellystructure.support.wireSupport(supportService, configStore, tvEventBus) { event -> rootScope.launch { broadcaster.broadcast(event) } }
    // DEB-1508 (FR-9) — Hervør is on only with `hervor_enabled` and a live seat token. If the file says false, or says true with no
    // token, anything she still holds or owes (a hand edit while the server was down) goes back to admins now, quietly.
    if (!supportService.hervorEffective) supportService.handBackFromHervor(null)
    // 321 — `AI Agent`: the support job on the AI rail. The rail queues and bills; the agent builds a ticket's request and
    // applies the answer under FR-321-5's rules, through the service's own `agent*` writes.
    supportService.askAgent = { ticket -> aiJobs.enqueueSupport(ticket, "a viewer's message") }
    supportService.agentComposing = { ticket -> aiJobs.supportComposing(ticket) }
    supportService.ticketDeleted = { ticket -> aiJobs.supportTicketDeleted(ticket) }
    aiJobs.supportLane = dev.jellystructure.support.SupportAgent(supportService, { configStore.current }, library = dev.jellystructure.support.SupportAgent.Library(
        deviceOf = { userId -> raviloDeviceService.listByUser(userId).maxByOrNull { it.lastSeen } },
        row = { device -> recommendationService.servedFor(device, mediaStore.liveItems(device), queueRebuild = false) },   // DEB-1667 — read, never a queued rebuild
        live = { mediaStore.liveItems() },
    ))
    // FR-320-17 — tickets resolved with no activity for `retention_days`. Daily, and it runs while the lane is unavailable:
    // an absent key must not turn a retention policy into keeping personal data forever.
    rootScope.launch {
        delay(5 * 60_000L)
        while (shutdownRequested.value == 0) {
            runCatching { supportService.retentionPass() }
                .onSuccess { if (it > 0) Logger.info("Support: retention removed $it resolved ticket(s)", "support") }
                .onFailure { Logger.warn("Support retention pass failed: ${it.message}", "support") }
            delay(24 * 3_600_000L)
        }
    }
    val sessionPublisher = dev.jellystructure.tv.wirePlaybackSessions(db, rootScope, mediaStore, musicPipeline, raviloDeviceService, tvEventBus, playbackService, castService, broadcaster, configStore, playPushResolver)
    // DEB-2627 (FR-5) — a live viewer is a row on the admin's list and a reason for background work to wait.
    sessionPublisher.liveRowsOf = { liveTvService.adminRows() }
    liveTvService.onLiveChanged = { sessionPublisher.adminChanged() }
    dev.jellystructure.tv.LiveViewing.anyActive = { liveTvService.anyLiveActive() }
    dev.jellystructure.tv.LiveViewing.names = { liveTvService.liveDeviceNames() }
    val samsungRequests = dev.jellystructure.samsung.SamsungTvRequests(db)
    // DEB-5909 (DEB-5905, FR-9) — a request saved, withdrawn, decided or moved by a release check reaches an open admin page and the menu count.
    samsungRequests.pushAdmin = { event -> rootScope.launch { broadcaster.broadcast(event) } }
    val samsungRelease = dev.jellystructure.samsung.SamsungTvRelease(samsungRequests)
    rootScope.launch {
        while (true) {
            samsungRelease.refresh()
            delay(3_600_000L)
        }
    }
    // DEB-2197 (DEB-1664, FR-12.2) — Activity's per-feature summary: built on the server, pushed when it changes, at most once a second per feature.
    val processingActivity = dev.jellystructure.server.routes.ProcessingActivityService(configStore, processingRuns, mediaJobQueue, scanTracker, activityLog, broadcaster, store = mediaStore) { bazarrSteering.activeRuns() }
    dev.jellystructure.media.ActivityPublisher.over(broadcaster, { processingActivity.view() }, { kotlinx.datetime.Clock.System.now().toEpochMilliseconds() }).start(rootScope)
    // DEB-11744 (DEB-11476, FR-12.2) — a feature page's detail, built only for the features a socket has open and sent to those sockets alone.
    dev.jellystructure.media.FeatureDetailPublisher.over(broadcaster, { processingActivity.detail(it) }, { kotlinx.datetime.Clock.System.now().toEpochMilliseconds() }).start(rootScope)
    // DEB-8533 (FR-7–FR-14) — the monitor API's state; it looks only while a monitor socket is open or a monitor GET came lately.
    // DEB-9226 (FR-32, FR-33) — the pictures of the plays the monitor shows, from the same artwork service and covers the apps use.
    val monitorImages = dev.jellystructure.monitor.MonitorImages(
        imageProxyService,
        musicPipeline.media.let { musicPipeline.store to it },
        musicPipeline.audiobooks?.let { it.store to musicPipeline.audiobooksMedia },
        liveTvService, channelLogoStore, jellyfinClient, configStore,
    )
    val monitorHub = dev.jellystructure.monitor.wireMonitor(rootScope, configStore, sessionPublisher, raviloDeviceService, tvEventBus, scanTracker, broadcaster, monitorImages)
    val shutdown = startServer(
        configStore, sessionService, raviloDeviceService, raviloConfigService, channelLogoStore, homeFeedService, browseService, detailService, playbackService, jellyfinClient, mediaStore, scanner,
        artworkDownloader, tmdbClient, scanTracker, mediaHistory, activityLog, broadcaster,
        frontendDir, raviloWebDir = raviloWebDir, port = port, scanDispatcher = scanDispatcher, effectiveScanThreads = effectiveScanThreads, jsTagStore = jsTagStore, seedingGuard = seedingGuard, seedingSnapshot = seedingSnapshot, logoDownloader = logoDownloader, qbClient = qbClient, arrClient = arrClient, arrRescan = arrRescan, sonarrEnrich = sonarrEnrich, acquisitionService = acquisitionService, seerrClient = seerrClient, suggestionService = suggestionService, publishQueue = publishQueue, looseFilms = looseFilms, bazarrClient = bazarrClient, tvEventBus = tvEventBus, imageProxyService = imageProxyService, artworkSnapshots = artworkSnapshots, artworkVault = artworkVault, artworkStyles = dev.jellystructure.media.ArtworkStyleStore(db), mediaJobQueue = mediaJobQueue, sessionBridge = sessionBridge, apiKeyStore = apiKeyStore, monitorTokenStore = monitorTokenStore, monitorHub = monitorHub, monitorImages = monitorImages, realtimeIngest = realtimeIngest, dirtyItemStore = dirtyItemStore, fdWatchdog = fdWatchdog, imdbClient = imdbClient, upcomingService = upcomingService, requestLanguageService = requestLanguageService, requestIntentStore = requestIntentStore, requestLifecycleService = requestLifecycleService, liveTvService = liveTvService, fingerprintService = fingerprintService, mediaSegmentStore = mediaSegmentStore,
        playbackQoeStore = playbackQoeStore,
        castService = castService, castDir = castDir, screenBuild = screenBuild,
        lidarrClient = lidarrClient,
        screenPairingService = screenPairingService,
        tvSignInService = tvSignInService,
        singleSignOnService = singleSignOnService,
        devicePolicyReconciler = devicePolicyReconciler,
        goneUserRemoval = goneUserRemoval,
        recentSearchStore = dev.jellystructure.tv.RecentSearchStore(db),   // DEB-5842 (FR-10)
        personProfileService = dev.jellystructure.tv.PersonProfileService(tmdbClient, dev.jellystructure.tv.PersonProfileStore(db)),   // DEB-8694
        filterTagCheck = filterTagCheck,
        unfilteredSsoAccounts = unfilteredSsoAccounts,
        playPushResolver = playPushResolver,
        subtitleCheckWiring = dev.jellystructure.server.SubtitleCheckWiring(db, subtitleChecks, bazarrSteering, subtitleHook, bazarrAdvisor),
        musicPipeline = musicPipeline,
        sessionPublisher = sessionPublisher,
        supportService = supportService,
        samsungRequests = samsungRequests,
        samsungRelease = samsungRelease,
        processingRuns = processingRuns,
        processingActivity = processingActivity,
        autofetch = autofetchRuntime,
        jellyfinCollections = jellyfinCollections,
    )

    // DEB-7142 (FR-4) — after startServer, never before it. Ktor's native engine installs its own SIGTERM/SIGINT handler when
    // it starts, and the later `signal` call wins: with ours installed first, a deploy's SIGTERM ran Ktor's handler, which
    // never set shutdownRequested, so the loop below never ended, no stop line was written, and `docker stop` SIGKILLed the
    // process after its 10 s grace. scripts/check-graceful-stop.sh fences it.
    signal(SIGTERM, staticCFunction(::onSignal))
    signal(SIGINT, staticCFunction(::onSignal))

    // R149: populate Sonarr next-airing data for all TV shows on startup (background, non-blocking).
    // After enriching, nudge all connected Ravilo clients to silently re-pull their home feed.
    rootScope.launch { sonarrEnrich.enrichAll(); tvEventBus.notifyGlobalConfigChanged() }

    // Phase 175 — shared collaborator bundle for every dev.jellystructure.media.runPipeline() call this
    // process makes (scheduler + SCAN_ON_START below; route handlers build their own in MediaRoutes.kt).
    val pipelineDeps = dev.jellystructure.media.PipelineDeps(
        store = mediaStore, scanner = scanner, broadcaster = broadcaster, configStore = configStore,
        jellyfinClient = jellyfinClient, scanDispatcher = scanDispatcher, artworkDownloader = artworkDownloader,
        arrRescan = arrRescan, sonarrEnrich = sonarrEnrich, imdbClient = imdbClient,
        mediaSegmentStore = mediaSegmentStore, mediaJobQueue = mediaJobQueue,
        realtimeIngest = realtimeIngest, mediaHistory = mediaHistory, dirtyItemStore = dirtyItemStore,
        artworkPresize = { imageProxyService.presize(it) },   // Phase 220 (FR-220-1)
        music = musicPipeline,                                // Phase 275
        processingRuns = processingRuns,                      // DEB-1664
        jellyfinCollections = jellyfinCollections,            // DEB-4074
    )

    // Phase 268 (FR-268-3), DEB-8897 (FR-2) — every file's size from `stat` (about a second for the whole library): at boot, which fills
    // titles the freshness cooldown would not re-scan for months, then hourly, which picks up a file changed outside a scan. A file whose
    // size, mtime or inode is not the one its tracks were read at is probed again in the same pass; one batched write when anything
    // changed, nothing when nothing did. A changed audio-language list runs the title's Metadata & artwork as a background job (FR-4).
    val trackReprobe = dev.jellystructure.media.TrackReprobe(
        mediaStore, mediaHistory, { configStore.current },
        follower = dev.jellystructure.media.MetadataFollower(
            dev.jellystructure.media.TitleRefresh(pipelineDeps), mediaStore, mediaHistory, { configStore.current },
            rootScope, dev.jellystructure.ops.GateClass.BACKGROUND,
        ),
    )
    mediaJobQueue.trackReprobe = trackReprobe
    rootScope.launch(dev.jellystructure.ops.GateClass.BACKGROUND) {
        while (true) {
            runCatching { trackReprobe.pass() }
                .onSuccess { r -> if (r.titles > 0) Logger.info("File sizes: ${r.titles} title(s) updated", "media") }
                .onFailure { Logger.warn("File size refresh failed: ${it.message}", "media") }
            kotlinx.coroutines.delay(3_600_000L)
        }
    }

    // Scheduled scan / pipeline (Phase 91 / 93b). Fires at the LOCAL WALL-CLOCK time the admin set
    // (the cron the Settings schedule UI emits), not "interval since boot". Re-reads config every poll
    // chunk so edits apply within a minute, and publishes the next-run time for the admin indicator.
    rootScope.launch {
        var lastLaunched: Long? = null
        while (shutdownRequested.value == 0) {
            // DEB-4387 (FR-5) — the once-only carry-over of Music, Audiobooks, Recommendations and Suggestions from their old interval
            // words, written as soon as the recommendation service is up to say when it last built. Until then every reader derives
            // the same schedule on the fly, so nothing waits for this write.
            if (dev.jellystructure.config.ProcessingCarryOver.schedulesPending(configStore.current) && dev.jellystructure.tv.RecommendationService.current != null) {
                val carried = dev.jellystructure.config.ProcessingCarryOver.carrySchedules(configStore.current) { id ->
                    when (id) {
                        dev.jellystructure.config.RecommendationsStep.STEP -> dev.jellystructure.tv.RecommendationService.current?.lastBuiltAt()
                        dev.jellystructure.config.SuggestionsStep.STEP -> dev.jellystructure.suggestions.SuggestionService.current?.lastBuiltAt()
                        else -> processingRuns.all()[id]
                    }
                }
                if (configStore.update(carried)) Logger.info("Config: Music, Audiobooks, Recommendations and Suggestions schedules carried over from their intervals", "config")
            }
            val cfg = configStore.current
            // DEB-1664 (FR-3.2) — Find new & changed's own interval; the legacy `scan_interval_hours` was carried over into it at load.
            val schedule = cfg.processingOrDerived().find.schedule
            val nowSec = nowEpochSec()

            // ms until the next due run (null = nothing scheduled / schedule not understood). DEB-4387 (FR-2.3) — a look is due
            // when the first fire after its last run has passed, so a fire missed while the backend was down runs once on return.
            // [lastLaunched] stands in for a run that ended without recording (cancelled, failed): it waits for the next fire.
            val zone = dev.jellystructure.cron.ScheduleZone.resolve(cfg.general.timezone)
            val dueInMs: Long? = when {
                schedule.isNotBlank() -> (dev.jellystructure.cron.parseSchedule(schedule) as? dev.jellystructure.cron.ScheduleParse.Ok)?.schedule
                    ?.let { s ->
                        val lastRan = listOfNotNull(processingRuns.all()[dev.jellystructure.config.ProcessingFeatures.FIND], lastLaunched).maxOrNull()
                        dev.jellystructure.cron.ScheduleEvaluator.nextDue(s, zone, lastRan, nowSec)?.let { (it - nowSec) * 1_000L }
                    }
                    ?: run { Logger.warn("Find new & changed's schedule '$schedule' not understood — scheduler idle until it's fixed"); null }
                else -> null
            }
            scanTracker.nextScheduledRunSec.value = if (dueInMs != null && dueInMs > 0L) nowSec + dueInMs / 1_000L else 0L

            // Far off (or nothing scheduled) → sleep a poll chunk so config edits are picked up, then recompute.
            if (dueInMs == null || dueInMs > 60_000L) {
                // FR-3.3 — the whole-library features are re-checked on their own interval, independent of Find new & changed:
                // not while a look is running, and not within a quarter of an hour of the look that would carry them anyway.
                if (!scanTracker.running && (dueInMs == null || dueInMs > FEATURE_RIDES_LOOK_MS)) {
                    val due = dev.jellystructure.media.ProcessingSchedule.dueFeatures(
                        cfg, nowSec, { processingRuns.all()[it] },
                        { step -> when (step) {
                            dev.jellystructure.config.RecommendationsStep.STEP -> dev.jellystructure.tv.RecommendationService.current?.lastBuiltAt()
                            else -> dev.jellystructure.suggestions.SuggestionService.current?.lastBuiltAt()
                        } },
                    )
                    if (due.isNotEmpty()) {
                        Logger.info("Features due on their own interval: ${due.sorted().joinToString(", ")}", "scan")
                        val jobId = scanTracker.startNew()
                        launchScanRun(jobId, "scheduled", scanTracker, rootScope, configStore, pipelineDeps, onlyFeatures = due)
                    }
                }
                delay(60_000L); continue
            }

            delay(dueInMs.coerceAtLeast(0L))
            if (shutdownRequested.value != 0) break
            if (scanTracker.running) { delay(60_000L); continue }   // still due once it ends, unless that run recorded itself

            // Phase 175 (follow-up) — launchScanRun() is the ONE place every trigger (this scheduler,
            // every manual button, resume, SCAN_ON_START) launches a run; no bespoke step list or
            // descriptor logic lives here anymore.
            val jobId = scanTracker.startNew()
            lastLaunched = nowEpochSec()
            launchScanRun(jobId, "scheduled", scanTracker, rootScope, configStore, pipelineDeps)
        }
    }

    // Ops hook (Phase 95): a full library scan on startup when SCAN_ON_START=1 — e.g. to rebuild the
    // catalog after an incident. The scanner is non-destructive (adds/updates, flags gone items for triage).
    // Phase 175 (follow-up): runs the operator's actual configured pipeline via launchScanRun(), like
    // every other trigger — previously this ran its own bespoke reduced step list (scan_files+pull_tmdb
    // only, deliberately skipping fetch_artwork/write_nfo/etc. for speed), a special case that's gone now.
    if (getenv("SCAN_ON_START")?.toKString() == "1") {
        val jobId = scanTracker.startNew()
        launchScanRun(jobId, "startup", scanTracker, rootScope, configStore, pipelineDeps, full = true)
    }

    // Phase 110 (FR B.2) — stop watchdog: catches a playback whose client stopped heartbeating without
    // a clean disconnect (app kill, network drop, HDMI-off) — the /api/tv/events disconnect handler
    // covers the clean-close case immediately; this covers everything else within ~30s of the 90s window.
    rootScope.launch {
        while (shutdownRequested.value == 0) {
            delay(30_000L)
            runCatching { playbackService.stopWatchdogTick({ deviceId -> tvEventBus.abruptEndedAt(deviceId) }) { deviceId -> tvEventBus.isPresent(deviceId) } }
                .onFailure { Logger.warn("Stop watchdog tick failed: ${it.message}", "tv") }
            // Phase 147 — same watchdog shape for an open live-TV stream (its own tracking, see LiveTvService).
            runCatching { liveTvService.stopWatchdogTick { deviceId -> tvEventBus.isPresent(deviceId) } }
                .onFailure { Logger.warn("Live TV stop watchdog tick failed: ${it.message}", "livetv") }
            // Phase 178 §FR-178-3 — same 30s cadence is plenty for "did playback just start/stop".
            runCatching { playbackThrottleService.tick() }
                .onFailure { Logger.warn("Playback throttle tick failed: ${it.message}", "qbittorrent") }
        }
    }

    // Phase 299 (FR-299-6) — end the Jellyfin sessions of Ravilo devices no socket holds (a REST-only session never
    // ends on Jellyfin's side). Off the 30 s watchdog loop: it reads /Sessions, and a slow Jellyfin must not hold that.
    val sessionReaper = dev.jellystructure.tv.JellyfinSessionReaper(configStore, { raviloDeviceService.allDevices() }, sessionBridge)
    rootScope.launch {
        while (shutdownRequested.value == 0) {
            delay(dev.jellystructure.tv.SESSION_SWEEP_EVERY_MS)
            runCatching { sessionReaper.sweep() }
                .onFailure { Logger.warn("Jellyfin session sweep failed: ${it.message}", "tv") }
        }
    }

    // WAL checkpoint every 6 hours — prevents the WAL file growing unbounded between restarts.
    rootScope.launch {
        delay(6 * 3_600_000L)
        while (shutdownRequested.value == 0) {
            runCatching { db.walCheckpoint() }
                .onSuccess { Logger.info("WAL checkpoint: TRUNCATE complete") }
                .onFailure { Logger.info("WAL checkpoint failed (non-fatal): ${it.message}") }
            delay(6 * 3_600_000L)
        }
    }

    // Phase 164 (FR-164-8) — daily media_job retention sweep (14 days of terminal-state rows kept).
    // deleteOld existed since Phase 109 but was never called from anywhere; the segments lane adds one
    // row per season per full pipeline run, so this now needed wiring for real.
    rootScope.launch {
        while (shutdownRequested.value == 0) {
            runCatching { mediaJobQueue.pruneOld() }
                .onFailure { Logger.warn("media_job retention sweep failed (non-fatal): ${it.message}") }
            delay(24 * 3_600_000L)
        }
    }

    // Phase 177 §FR-177-5 — daily playback_qoe retention sweep (90 days kept; diagnostic, not a ledger).
    rootScope.launch {
        while (shutdownRequested.value == 0) {
            runCatching { playbackQoeStore.pruneOld() }
                .onFailure { Logger.warn("playback_qoe retention sweep failed (non-fatal): ${it.message}") }
            delay(24 * 3_600_000L)
        }
    }

    while (shutdownRequested.value == 0) {
        delay(1_000L)
    }
    Logger.info("Shutdown signal received — stopping gracefully")
    shutdown()
    // DEB-7042 (FR-4) — the last line in the file, then everything handed to the writer is flushed before the process exits.
    Logger.infoNow("jellystructure ${ServerVersion.current} stopped", inActivity = false)
    Logger.logFile?.close()
}

@OptIn(ExperimentalForeignApi::class)
fun env(name: String, default: String): String =
    getenv(name)?.toKString() ?: default

@OptIn(ExperimentalForeignApi::class)
fun nowEpochSec(): Long = time(null)

/** DEB-1664 (FR-3.3) — a whole-library feature due on its own interval waits for Find new & changed's next look when that is this close. */
private const val FEATURE_RIDES_LOOK_MS = 15 * 60_000L

/** ms until the next occurrence of the schedule in the schedule zone, or null if it isn't understood or never fires.
 *  DEB-4387: both forms (cron or `every:`), evaluated by the one `ScheduleEvaluator` in [zone] (`[general] timezone`, else
 *  the server's `TZ`, else UTC). Used by `/scan/status` for the Dashboard's next-run indicator. */
fun nextRunDelayMs(schedule: String, nowEpochSec: Long, zone: kotlinx.datetime.TimeZone): Long? {
    val parsed = (dev.jellystructure.cron.parseSchedule(schedule) as? dev.jellystructure.cron.ScheduleParse.Ok)?.schedule ?: return null
    val next = dev.jellystructure.cron.ScheduleEvaluator.nextFire(parsed, zone, nowEpochSec) ?: return null
    return (next - nowEpochSec) * 1_000L
}

/** 93g: run a scan/pipeline run inside a [RunContext] so every log line it emits is tagged with the run
 *  id (and therefore filterable in the Activity page), record it in the runs index for the run picker,
 *  and bracket it with start/finish log lines. Non-cancellation failures are logged and swallowed so the
 *  scheduler loop survives; cancellation propagates.
 *  Phase 135 (FR-135-4) — [scope]/[type] are the two new orthogonal run descriptors alongside
 *  [trigger] (manual/scheduled/startup — the pre-existing "ingest" trigger, [RealtimeIngestService],
 *  keeps using this same function without a live [scanTracker]); [scope] is library (plain
 *  file-discovery) or pipeline, [type] is normal/full (pipeline-only, null for library scope).
 *  [scanTracker] is null for a run that shouldn't touch the live scan-status bookkeeping (realtime
 *  ingest runs alongside a possibly-in-progress real scan on its own small dispatcher — writing to the
 *  same tracker would corrupt that scan's live activeStep/worker display). [stepPlan] seeds
 *  ScanTracker's live status for pollers — `runPipeline` (Phase 175, formerly `executePipeline`)
 *  immediately supersedes it with the real plan once `block` runs it; the default `["scan_files"]` is
 *  correct as-is for every plain-scan call site. */
suspend fun runTagged(
    jobId: String, trigger: String, scope: String, type: String?,
    startMsg: String, scanTracker: ScanTracker? = null,
    stepPlan: List<String> = listOf("scan_files"),
    // DEB-2197 (FR-8.4) — the parts the run skipped, by product name, so History can show them.
    skipped: List<String> = emptyList(),
    // DEB-6396 (FR-8.4) — what narrows the run, so History can name it: the one library a scoped scan covered, or a realtime ingest of one title.
    library: String? = null, singleTitle: Boolean = false,
    block: suspend () -> Unit,
) {
    scanTracker?.setDescriptors(trigger, scope, type)
    scanTracker?.setStepPlan(stepPlan)
    Logger.startRun(jobId, trigger, scope, type, skipped, library, singleTitle)
    withContext(RunContext(jobId)) {
        Logger.info(startMsg, "scan")
        var outcome = "finished"
        try {
            block()
            Logger.info("✓ Run finished", "scan")
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) { outcome = "cancelled"; Logger.warn("Run cancelled", "scan"); throw e }
            outcome = "failed"
            Logger.error("Run failed: ${e.message}", "scan")
        } finally {
            Logger.finishRun(jobId, outcome)
        }
    }
}

