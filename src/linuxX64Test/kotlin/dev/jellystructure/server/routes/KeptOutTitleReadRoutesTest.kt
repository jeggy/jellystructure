package dev.jellystructure.server.routes

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.SessionData
import dev.jellystructure.auth.SessionKey
import dev.jellystructure.config.ApiKeys
import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.LibraryMapping
import dev.jellystructure.db.createDatabase
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.DirtyItemStore
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.LogoDownloader
import dev.jellystructure.media.MediaHistory
import dev.jellystructure.media.MediaJobQueue
import dev.jellystructure.media.MediaSegmentStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.RealtimeIngestService
import dev.jellystructure.media.ScanTracker
import dev.jellystructure.media.Scanner
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.tmdb.TmdbClient
import dev.jellystructure.torrent.QBittorrentClient
import dev.jellystructure.torrent.SeedingGuard
import dev.jellystructure.torrent.SeedingSnapshot
import dev.jellystructure.tv.RaviloConfigService
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.concurrent.AtomicInt
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-9457 (DEB-9433 FR-3) — opening the title page of a film still stored as a `MOVIE` in a library kept out of matching asks TMDB for nothing.
 * The real `mediaRoutes`; the TMDB the backend talks to is a local server that counts every request, so "nothing" is measured. Stand-in names only.
 */
class KeptOutTitleReadRoutesTest {
    private val dir = "/tmp/jellystructure-test-kept-out-title-read-${getpid()}"
    private val tmdbHits = AtomicInt(0)
    private val tmdbServer = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
        routing {
            get("{path...}") {
                tmdbHits.incrementAndGet()
                call.respondText("""{"translations":[],"posters":[],"backdrops":[],"logos":[],"results":[]}""", ContentType.Application.Json)
            }
        }
    }.also { it.start(wait = false) }
    private lateinit var scope: CoroutineScope

    @AfterTest fun tearDown() {
        tmdbServer.stop(50, 200)
        if (::scope.isInitialized) scope.cancel()
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    private fun film(id: String, libraryId: String) = MediaItem(
        id = id, title = "Film $id", year = 2020, kind = MediaKind.MOVIE, path = "$dir/$id", tmdbId = 77, originalLanguage = "en",
        posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, tracks = emptyList(), libraryId = libraryId,
    )

    private fun app(block: suspend io.ktor.server.testing.ApplicationTestBuilder.() -> Unit) = testApplication {
        platform.posix.system("mkdir -p '$dir'")
        scope = CoroutineScope(Dispatchers.Default)
        val db = createDatabase("$dir/test.db")
        val tmdbUrl = "http://127.0.0.1:${tmdbServer.engine.resolvedConnectors().first().port}"
        val configStore = ConfigStore("$dir/config.toml")
        configStore.update(AppConfig(
            apiKeys = ApiKeys(tmdbV3Key = "test-key"),
            libraries = listOf(
                LibraryMapping("lib-kept", "Library K", "movies", dir, dir, noMatch = true),
                LibraryMapping("lib-open", "Library O", "movies", dir, dir),
            ),
        ))
        val jellyfin = JellyfinClient()
        val store = MediaStore(db, JsTagStore("$dir/tags.json"), configStore)
        val history = MediaHistory(db)
        val broadcaster = WsBroadcaster()
        val seeding = SeedingGuard(SeedingSnapshot(configStore, QBittorrentClient()))
        val tmdb = TmdbClient(configStore, tmdbUrl)
        val artwork = ArtworkDownloader(tmdb, Screengrabber())
        val segments = MediaSegmentStore(db)
        val queue = MediaJobQueue(db, store, broadcaster, jellyfin, configStore, history, seeding, null, scope)
        val scanner = Scanner(configStore, tmdb, jellyfin, JsTagStore("$dir/tags2.json"), store = store)
        val imdb = dev.jellystructure.imdb.ImdbClient(dir)
        val dirty = DirtyItemStore(db)
        val ingest = RealtimeIngestService(scanner, store, jellyfin, configStore, artwork, scope, broadcaster, history, null, null, imdb, queue, db, segments, dirty)
        runBlocking {
            store.addOrUpdate(film("kept", "lib-kept"))
            store.addOrUpdate(film("open", "lib-open"))
        }
        application {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; encodeDefaults = true }) }
            intercept(ApplicationCallPipeline.Plugins) { call.attributes.put(SessionKey, SessionData("t", "u-root", "root", "jf", Long.MAX_VALUE)) }
            routing {
                route("/api") {
                    mediaRoutes(
                        store, scanner, artwork, tmdb, scope, ScanTracker(db), broadcaster, jellyfin, configStore, history,
                        Dispatchers.Default, seeding, SeedingSnapshot(configStore, QBittorrentClient()), RaviloConfigService(db),
                        LogoDownloader(dir, tmdb), mediaJobQueue = queue, imdbClient = imdb, fingerprintService = dev.jellystructure.media.FingerprintService(dir),
                        mediaSegmentStore = segments, realtimeIngest = ingest, dirtyItemStore = dirty,
                    )
                }
            }
        }
        block()
    }

    @Test
    fun `a stored film in a kept out library answers tmdb-languages with an empty list and asks TMDB for nothing`() = app {
        val response = client.get("/api/media/kept/tmdb-languages")
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        assertEquals("[]", response.bodyAsText().trim())
        assertEquals(0, tmdbHits.value)
    }

    @Test
    fun `the artwork candidates and the cast fetch of that film are refused with library_not_matched and ask TMDB for nothing`() = app {
        val candidates = client.get("/api/media/kept/artwork/candidates?asset=poster")
        assertEquals(HttpStatusCode.Conflict, candidates.status, candidates.bodyAsText())
        assertTrue("library_not_matched" in candidates.bodyAsText(), candidates.bodyAsText())
        val cast = client.post("/api/media/kept/cast/fetch")
        assertEquals(HttpStatusCode.Conflict, cast.status, cast.bodyAsText())
        assertEquals(0, tmdbHits.value)
    }

    @Test
    fun `the same film in a library that is not kept out still reads TMDB`() = app {
        val response = client.get("/api/media/open/tmdb-languages")
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        assertTrue(tmdbHits.value > 0, "the control must reach the stand-in TMDB, or the zero above proves nothing")
    }
}
