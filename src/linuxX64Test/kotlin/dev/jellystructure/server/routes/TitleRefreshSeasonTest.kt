package dev.jellystructure.server.routes

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.SessionData
import dev.jellystructure.auth.SessionKey
import dev.jellystructure.config.AvSyncConfig
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.FileCheckSteps
import dev.jellystructure.db.createDatabase
import dev.jellystructure.io.FileIo
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.AvSyncService
import dev.jellystructure.media.DirtyItemStore
import dev.jellystructure.media.FileIntegrityService
import dev.jellystructure.media.FingerprintService
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.LogoDownloader
import dev.jellystructure.media.MediaHistory
import dev.jellystructure.media.MediaJobQueue
import dev.jellystructure.media.MediaSegmentStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.RealtimeIngestService
import dev.jellystructure.media.RefreshMenuDto
import dev.jellystructure.media.RefreshResultDto
import dev.jellystructure.media.ScanTracker
import dev.jellystructure.media.Scanner
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.media.StepRunStore
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.tmdb.TmdbClient
import dev.jellystructure.torrent.QBittorrentClient
import dev.jellystructure.torrent.SeedingGuard
import dev.jellystructure.torrent.SeedingSnapshot
import dev.jellystructure.tv.RaviloConfigService
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-6347 (DEB-1664, FR-10.1–10.3, FR-10.5) — a season of File health queues that season's files and never a part the menu
 * skipped, each part's line counts its own jobs, and *Season metadata only* is Metadata & artwork's TMDB part for that season.
 * The real `mediaRoutes` and `trackRoutes`; the A/V rows are stored by hand, as in `AvSyncRefreshBlockRouteTest`.
 */
class TitleRefreshSeasonTest {
    private val dir = "/tmp/jellystructure-test-title-refresh-season-${getpid()}"
    private val http = Json { ignoreUnknownKeys = true }
    private lateinit var scope: CoroutineScope
    private lateinit var testDb: dev.jellystructure.db.JellystructureDb

    @AfterTest fun tearDown() {
        if (::scope.isInitialized) scope.cancel()
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    /** Two seasons: ten episodes in season 1, five in season 2, every file on disk. */
    private fun series(): MediaItem {
        SystemFileSystem.createDirectories(Path("$dir/Show (2020)"))
        val episodes = (1..2).flatMap { s -> (1..(if (s == 1) 10 else 5)).map { e ->
            val path = "$dir/Show (2020)/Show S${s}E$e.mkv"
            FileIo.writeText(Path(path), "not a real episode — only its size and mtime are read here")
            Episode(filename = path.substringAfterLast('/'), path = path, seasonNumber = s, episodeNumber = e, tracks = emptyList(), issueCount = 0, runtime = 40)
        } }
        return MediaItem(
            id = "show", title = "Show", year = 2020, kind = MediaKind.TV_SHOW, path = "$dir/Show (2020)",
            tmdbId = null, originalLanguage = "en", posterPath = null, overview = null, issueCount = 0, scannedAt = 0L,
            tracks = emptyList(), episodes = episodes,
        )
    }

    private fun app(block: suspend io.ktor.server.testing.ApplicationTestBuilder.(MediaItem, () -> Unit) -> Unit) = testApplication {
        SystemFileSystem.createDirectories(Path(dir))
        scope = CoroutineScope(Dispatchers.Default)
        val db = createDatabase("$dir/test.db")
        testDb = db
        val configStore = ConfigStore("$dir/config.toml")
        configStore.update(configStore.current.copy(avsync = AvSyncConfig(enabled = true)))
        val jellyfin = JellyfinClient()
        val store = MediaStore(db, JsTagStore("$dir/tags.json"), configStore)
        val history = MediaHistory(db)
        val broadcaster = WsBroadcaster()
        val seeding = SeedingGuard(SeedingSnapshot(configStore, QBittorrentClient()))
        val tmdb = TmdbClient(configStore)
        val artwork = ArtworkDownloader(tmdb, Screengrabber())
        val segments = MediaSegmentStore(db)
        val integrity = FileIntegrityService(db, SeedingSnapshot(configStore, QBittorrentClient()))
        dev.jellystructure.media.FileDamage.service = integrity
        val avSync = AvSyncService(db, integrity, configStore, store, null)
        val queue = MediaJobQueue(db, store, broadcaster, jellyfin, configStore, history, seeding, null, scope, stepRuns = StepRunStore(db), fileIntegrity = integrity, trackCoverage = dev.jellystructure.media.TrackCoverageService(db, integrity), avSync = avSync)
        val scanner = Scanner(configStore, tmdb, jellyfin, JsTagStore("$dir/tags2.json"), store = store)
        val imdb = dev.jellystructure.imdb.ImdbClient(dir)
        val dirty = DirtyItemStore(db)
        val ingest = RealtimeIngestService(scanner, store, jellyfin, configStore, artwork, scope, broadcaster, history, null, null, imdb, queue, db, segments, dirty)
        val item = series()
        runBlocking { store.addOrUpdate(item) }
        /** Every file of season 2 carries a current A/V reading (measured, nothing readable). */
        fun measureSeason2() {
            for (ep in item.episodes.filter { it.seasonNumber == 2 }) {
                val stamp = FileIntegrityService.stampOf(ep.path)!!
                db.fileAvSyncQueries.put(ep.path, stamp.size, stamp.mtime, 1L, "test-model", null, null, "[]", "[]", null, dev.jellystructure.media.AvSyncVerdict.PASSES_MAX.toLong())
            }
        }
        application {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; encodeDefaults = true }) }
            intercept(ApplicationCallPipeline.Plugins) { call.attributes.put(SessionKey, SessionData("t", "u-root", "root", "jf", Long.MAX_VALUE)) }
            routing {
                route("/api") {
                    mediaRoutes(
                        store, scanner, artwork, tmdb, scope, ScanTracker(db), broadcaster, jellyfin, configStore, history,
                        Dispatchers.Default, seeding, SeedingSnapshot(configStore, QBittorrentClient()), RaviloConfigService(db),
                        LogoDownloader(dir, tmdb), mediaJobQueue = queue, imdbClient = imdb, fingerprintService = FingerprintService(dir),
                        mediaSegmentStore = segments, realtimeIngest = ingest, dirtyItemStore = dirty,
                    )
                    trackRoutes(store, configStore, jellyfin, history, seeding, null, scope, broadcaster, queue)
                }
            }
        }
        block(item, ::measureSeason2)
    }

    @Test
    fun `one season of File health queues that season only and never the part the menu skipped and each line counts its own jobs`() = app { item, measureSeason2 ->
        measureSeason2()
        val menu = http.decodeFromString(RefreshMenuDto.serializer(), client.get("/api/media/show/refresh?season=2").bodyAsText())
        val health = menu.items.single { it.feature == "health" }
        assertTrue(health.live && health.skips == 1, health.toString())
        val response = client.post("/api/media/show/refresh/health") { contentType(ContentType.Application.Json); setBody("""{"season":2}""") }
        assertEquals(HttpStatusCode.Accepted, response.status, response.bodyAsText())
        val result = http.decodeFromString(RefreshResultDto.serializer(), response.bodyAsText())
        assertEquals(listOf(FileCheckSteps.VERIFY, FileCheckSteps.LENGTHS), result.ran.map { it.part }, result.toString())
        assertEquals(listOf(FileCheckSteps.AVSYNC), result.skipped.map { it.part })
        assertEquals(listOf("queued 5 jobs", "queued 5 jobs"), result.ran.map { it.detail }, result.toString())
        val keys = testDb.mediaJobQueries.listQueued().executeAsList().mapNotNull { it.dedupe_key }
        assertEquals(10, keys.size, keys.toString())
        assertTrue(keys.none { it.startsWith("avsync:") }, keys.toString())
        assertTrue(keys.all { "Show S2E" in it }, "season 1's files stay out: $keys")
    }

    @Test
    fun `Season metadata only writes the TMDB part's step run`() = app { item, _ ->
        val before = testDb.itemStepRunQueries.forItem("show").executeAsList().filter { it.step == "pull_tmdb" }
        assertEquals(emptyList(), before.map { it.step })
        val response = client.post("/api/media/show/seasons/2/sync") { contentType(ContentType.Application.Json); setBody("""{"scope":"season"}""") }
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        val rows = testDb.itemStepRunQueries.forItem("show").executeAsList().associateBy { it.step }
        assertTrue("pull_tmdb" in rows, rows.toString())
    }
}
