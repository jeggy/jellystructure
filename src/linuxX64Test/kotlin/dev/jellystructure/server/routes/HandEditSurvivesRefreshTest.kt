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
import io.ktor.client.request.patch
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
 * DEB-8901 (FR-1 to FR-6, FR-7) — a field edited by hand survives every write that refreshes the title: the scan's merge, its wholesale replace and
 * `updateOne` (which every refresh path ends in). The real `mediaRoutes`: the edit PATCHes, the History revert and the re-match route write through it.
 */
class HandEditSurvivesRefreshTest {
    private val dir = "/tmp/jellystructure-test-hand-edit-refresh-${getpid()}"
    private val http = Json { ignoreUnknownKeys = true }
    private lateinit var scope: CoroutineScope
    private lateinit var store: MediaStore
    private lateinit var history: MediaHistory

    @AfterTest fun tearDown() {
        if (::scope.isInitialized) scope.cancel()
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    private fun film() = MediaItem(
        id = "film", title = "Original", year = 2020, kind = MediaKind.MOVIE, path = "$dir/film", tmdbId = 100,
        originalLanguage = "en", posterPath = null, overview = "Original words", issueCount = 0, scannedAt = 0L, tracks = emptyList(),
        studio = "Original studio", genres = listOf("Drama"),
    )

    private fun series() = MediaItem(
        id = "show", title = "Show", year = 2020, kind = MediaKind.TV_SHOW, path = "$dir/show", tmdbId = 200,
        originalLanguage = "en", posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, tracks = emptyList(),
        episodes = (1..2).map { Episode(filename = "e$it.mkv", path = "$dir/show/e$it.mkv", seasonNumber = 1, episodeNumber = it, tracks = emptyList(), issueCount = 0, title = "Orig $it", overview = "Orig words $it") },
    )

    /** What a refresh brings from the source: every TMDB-owned field different, the match the same. */
    private fun fetched(of: MediaItem) = of.copy(
        title = "TMDB title", overview = "TMDB words", studio = "TMDB studio", year = 2021, genres = listOf("Comedy"),
        episodes = of.episodes.map { it.copy(title = "TMDB ${it.episodeNumber}", overview = "TMDB words ${it.episodeNumber}") },
    )

    private fun app(block: suspend io.ktor.server.testing.ApplicationTestBuilder.() -> Unit) = testApplication {
        SystemFileSystem.createDirectories(Path(dir))
        scope = CoroutineScope(Dispatchers.Default)
        val db = createDatabase("$dir/test.db")
        val configStore = ConfigStore("$dir/config.toml")
        val jellyfin = JellyfinClient()
        store = MediaStore(db, JsTagStore("$dir/tags.json"), configStore)
        history = MediaHistory(db)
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
        runBlocking { store.addOrUpdate(film()); store.addOrUpdate(series()) }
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
                }
            }
        }
        block()
    }

    private suspend fun io.ktor.server.testing.ApplicationTestBuilder.patch(path: String, body: String) =
        client.patch(path) { contentType(ContentType.Application.Json); setBody(body) }

    private suspend fun io.ktor.server.testing.ApplicationTestBuilder.post(path: String, body: String = "{}") =
        client.post(path) { contentType(ContentType.Application.Json); setBody(body) }

    private suspend fun io.ktor.server.testing.ApplicationTestBuilder.editFilm(body: String = """{"title":"Mine","overview":"My words","year":2020}""") {
        assertEquals(HttpStatusCode.OK, patch("/api/media/film/metadata", body).status)
    }

    /** The three writes a refresh ends in: the scan's merge, its wholesale replace and `updateOne`. */
    private suspend fun refreshThrough(write: String, of: MediaItem): MediaItem {
        val fresh = fetched(of)
        when (write) {
            "addOrUpdate" -> store.addOrUpdate(fresh)
            "update" -> store.update(listOf(fresh))
            else -> store.updateOne(fresh)
        }
        return store.get(of.id)!!
    }

    private val writes = listOf("addOrUpdate", "update", "updateOne")

    @Test
    fun `a hand edited title and overview survive every write that refreshes the title while the rest takes the source's value`() = app {
        editFilm()
        val row = history.forItem("film").single { it.action == "metadata_edit" }
        assertTrue(row.revertable && """"changed":["title","overview"]""" in row.beforeSnapshot, row.beforeSnapshot)
        for (write in writes) {
            val after = refreshThrough(write, store.get("film")!!)
            assertEquals("Mine", after.title, write); assertEquals("My words", after.overview, write)
            assertEquals("TMDB studio", after.studio, write); assertEquals(listOf("Comedy"), after.genres, write)
        }
    }

    @Test
    fun `a field the source changed after an edit is not frozen and tags follow rule 6`() = app {
        editFilm("""{"title":"Mine","year":2020,"tags":["handtag"]}""")
        val row = history.forItem("film").single { it.action == "metadata_edit" }
        assertTrue(""""changed":["title"]""" in row.beforeSnapshot, "tags are not a kept field: ${row.beforeSnapshot}")
        val tagged = store.get("film")!!
        store.updateOne(fetched(tagged).copy(tags = listOf("tmdb")))
        val after = store.get("film")!!
        assertEquals("Mine", after.title); assertEquals("TMDB words", after.overview)
        assertEquals(listOf("tmdb"), after.tags)
    }

    @Test
    fun `the edit PATCH and the revert write their own values through the guard`() = app {
        editFilm()
        assertEquals(HttpStatusCode.OK, patch("/api/media/film/metadata", """{"title":"Mine again","overview":"My words","year":2020}""").status)
        assertEquals("Mine again", store.get("film")!!.title)
        val first = history.forItem("film").filter { it.action == "metadata_edit" }.minBy { it.id.toLong() }
        assertEquals(HttpStatusCode.OK, post("/api/media/film/history/${first.id}/revert").status)
        val reverted = store.get("film")!!
        assertEquals("Original", reverted.title, "the revert of the first edit restores every field as it was before it")
        assertEquals("Original words", reverted.overview)
        // Both edit rows are cancelled, so the next refresh takes the source's value.
        val after = refreshThrough("updateOne", reverted)
        assertEquals("TMDB title", after.title); assertEquals("TMDB words", after.overview)
    }

    @Test
    fun `an edit after a revert counts and the rows before the reverted one still count`() = app {
        editFilm("""{"studio":"Mine studio","year":2020}""")
        editFilm("""{"title":"Mine","year":2020,"studio":"Mine studio"}""")
        val second = history.forItem("film").filter { it.action == "metadata_edit" }.maxBy { it.id.toLong() }
        assertEquals(HttpStatusCode.OK, post("/api/media/film/history/${second.id}/revert").status)
        val after = refreshThrough("updateOne", store.get("film")!!)
        assertEquals("Mine studio", after.studio, "the first edit is before the reverted one")
        assertEquals("TMDB title", after.title)
    }

    @Test
    fun `a new match starts over - the tmdb id route cancels the earlier edits and a write that moves the match keeps nothing`() = app {
        editFilm()
        val moved = store.get("film")!!.copy(tmdbId = 300)
        store.updateOne(fetched(moved))
        assertEquals("TMDB title", store.get("film")!!.title, "a write that changes tmdbId keeps nothing")
        // Back on the first match, edit again, then re-match through the route: the edit is cancelled.
        store.updateOne(store.get("film")!!.copy(tmdbId = 100), respectHandEdits = false)
        editFilm("""{"title":"Mine 2","year":2021}""")
        assertEquals(HttpStatusCode.OK, patch("/api/media/film/tmdb-id", """{"tmdbId":400}""").status)
        val after = refreshThrough("updateOne", store.get("film")!!)
        assertEquals("TMDB title", after.title, "the edit was made for the other match")
    }

    @Test
    fun `an episode edit is revertable keeps only its field and its revert hands it back`() = app {
        assertEquals(HttpStatusCode.OK, patch("/api/media/show/episodes/e1.mkv/metadata", """{"overview":"My words"}""").status)
        val row = history.forItem("show").single { it.action == "episode_meta_edit" }
        assertTrue(row.revertable && row.beforeSnapshot.isNotBlank(), row.toString())
        val after = refreshThrough("updateOne", store.get("show")!!)
        assertEquals("My words", after.episodes[0].overview)
        assertEquals("TMDB 1", after.episodes[0].title, "only the overview was edited")
        assertEquals("TMDB words 2", after.episodes[1].overview)
        for (write in listOf("addOrUpdate", "update")) assertEquals("My words", refreshThrough(write, store.get("show")!!).episodes[0].overview, write)
        assertEquals(HttpStatusCode.OK, post("/api/media/show/history/${row.id}/revert").status)
        assertEquals("Orig words 1", store.get("show")!!.episodes[0].overview)
        assertEquals("TMDB words 1", refreshThrough("updateOne", store.get("show")!!).episodes[0].overview)
    }
}
