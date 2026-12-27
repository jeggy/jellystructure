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
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.RecordedDate
import dev.jellystructure.model.RecordedSource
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11095 (DEB-11072 FR-1, FR-2; DEB-9243 A-5) — a home video's recorded date: the resolution order (FR-1), the date read from the file's tags,
 * the owner's value through `PATCH /api/media/{id}/metadata` and its survival of every write a scan ends in.
 */
class RecordedDateTest {
    private val dir = "/tmp/jellystructure-test-recorded-date-${getpid()}"
    private val http = Json { ignoreUnknownKeys = true }
    private lateinit var scope: CoroutineScope
    private lateinit var store: MediaStore
    private lateinit var history: MediaHistory

    @AfterTest fun tearDown() {
        if (::scope.isInitialized) scope.cancel()
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    // ---- FR-1: the order, as a pure function

    private val today = "2026-12-27"
    private fun file(vararg tags: Pair<String, String>) = RecordedDate.fileDay(mapOf(*tags), today)

    @Test fun `the owner's value wins over a file date and a Jellyfin year`() {
        val r = RecordedDate.resolve("2018-03", fileDay = "2019-07-14", jellyfinYear = 2019)!!
        assertEquals("2018-03", r.value); assertEquals(RecordedSource.OWNER, r.source); assertEquals(2018, r.year)
    }

    @Test fun `a matching file date and Jellyfin year give day precision`() {
        val r = RecordedDate.resolve(null, "2019-07-14", 2019)!!
        assertEquals("2019-07-14", r.value); assertEquals(RecordedSource.FILE, r.source)
    }

    @Test fun `a mismatched pair gives Jellyfin's year`() {
        val r = RecordedDate.resolve(null, "2024-05-01", 2003)!!   // a digitised tape carries the year it was digitised
        assertEquals("2003", r.value); assertEquals(RecordedSource.JELLYFIN, r.source)
    }

    @Test fun `a file date with no Jellyfin year gives day precision`() {
        val r = RecordedDate.resolve(null, "2019-07-14", null)!!
        assertEquals("2019-07-14", r.value); assertEquals(RecordedSource.FILE, r.source)
    }

    @Test fun `a Jellyfin year alone gives year precision and nothing gives Undated`() {
        assertEquals("2011", RecordedDate.resolve(null, null, 2011)!!.value)
        assertNull(RecordedDate.resolve(null, null, null))
    }

    @Test fun `the file's date is the first tag that parses as its UTC calendar day`() {
        assertEquals("2019-07-14", file("creation_time" to "2019-07-14T10:22:31.000000Z"))
        assertEquals("2019-07-14", file("date" to "2019-07-14", "com.apple.quicktime.creationdate" to "2019-07-14T08:00:00+0200"))
        assertEquals("2019-07-14", file("creation_time" to "nonsense", "date" to "2019-07-14"), "a tag that does not parse is passed over")
        assertEquals("2019-07-15", file("creation_time" to "2019-07-14T23:30:00-0100"), "23:30 at UTC-1 is the next day in UTC")
        assertEquals("2019-07-13", file("com.apple.quicktime.creationdate" to "2019-07-14T01:30:00+02:00"), "01:30 at UTC+2 is the day before in UTC")
        assertEquals("2019-07-14", file("CREATION_TIME" to "2019-07-14T10:22:31Z"), "a tag name is read in any case")
    }

    @Test fun `a placeholder or impossible file date is ignored`() {
        assertNull(file("creation_time" to "1970-01-01T00:00:00.000000Z"))
        assertNull(file("creation_time" to "1904-01-01T00:00:00Z"))
        assertNull(file("creation_time" to "1899-12-31T00:00:00Z"))
        assertNull(file("creation_time" to "2027-01-01T00:00:00Z"), "after the scan's own date")
        assertEquals(today, file("creation_time" to "${today}T01:00:00Z"), "the scan's own date is not in the future")
        assertNull(file("creation_time" to "2019-02-30T00:00:00Z"), "not a day")
        assertNull(file())
        // An ignored placeholder falls through to Jellyfin's year, and to Undated when there is none.
        assertEquals("2008", RecordedDate.resolve(null, file("creation_time" to "1970-01-01T00:00:00Z"), 2008)!!.value)
        assertNull(RecordedDate.resolve(null, file("creation_time" to "1970-01-01T00:00:00Z"), null))
    }

    @Test fun `the owner's typed value is YYYY and YYYY-MM or YYYY-MM-DD and nothing else`() {
        for (ok in listOf("2019", "2019-07", "2019-07-14", " 2019-07 ", "2024-02-29")) assertEquals(ok.trim(), RecordedDate.parse(ok), ok)
        for (bad in listOf("", "19", "2019-7", "2019-13", "2019-00", "2019-07-32", "2019-02-29", "1899", "July 2019", "2019/07/14", "2019-07-14T10:00:00Z"))
            assertNull(RecordedDate.parse(bad), bad)
    }

    // ---- FR-2: the route, and what a scan keeps

    private fun home(source: String? = RecordedSource.FILE.key, recorded: String? = "2019-07-14") = MediaItem(
        id = "hv", title = "A day out", year = recorded?.take(4)?.toInt(), kind = MediaKind.HOME_VIDEO, path = "$dir/hv.mp4", tmdbId = null,
        originalLanguage = null, posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, tracks = emptyList(),
        recorded = recorded, recordedSource = source,
    )

    private fun film() = MediaItem(
        id = "film", title = "A film", year = 2020, kind = MediaKind.MOVIE, path = "$dir/film", tmdbId = 100,
        originalLanguage = "en", posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, tracks = emptyList(),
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
        runBlocking { store.addOrUpdate(home()); store.addOrUpdate(film()) }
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
        assertEquals(HttpStatusCode.OK, patch("/api/media/hv/metadata", body).status)
    }

    private suspend fun io.ktor.server.testing.ApplicationTestBuilder.edit(body: String) =
        patch("/api/media/hv/metadata", body)

    /** What a scan brings for the same file: its own resolution of the file and Jellyfin, written through the three writes a refresh ends in. */
    private suspend fun scanThrough(write: String, fresh: MediaItem): MediaItem {
        when (write) {
            "addOrUpdate" -> store.addOrUpdate(fresh)
            "update" -> store.update(listOf(fresh))
            else -> store.updateOne(fresh)
        }
        return store.get("hv")!!
    }

    private val writes = listOf("addOrUpdate", "update", "updateOne")
    private val scanned get() = home(RecordedSource.FILE.key, "2019-07-14")

    @Test
    fun `saving a Recorded value is the owner's and sets the year with it and a scan keeps both`() = app {
        assertEquals(HttpStatusCode.OK, edit("""{"title":"A day out","recorded":"2018-03"}""").status)
        val saved = store.get("hv")!!
        assertEquals("2018-03", saved.recorded); assertEquals(RecordedSource.OWNER.key, saved.recordedSource); assertEquals(2018, saved.year, "the year is the recorded year")
        val row = history.forItem("hv").single { it.action == "metadata_edit" }
        assertTrue(""""recorded"""" in row.beforeSnapshot && """"year"""" in row.beforeSnapshot.substringAfter("changed"), row.beforeSnapshot)
        for (write in writes) {
            val after = scanThrough(write, scanned)
            assertEquals("2018-03", after.recorded, write); assertEquals(RecordedSource.OWNER.key, after.recordedSource, write); assertEquals(2018, after.year, write)
        }
    }

    @Test
    fun `without an owner's value a scan resolves the date again every time`() = app {
        val after = scanThrough("addOrUpdate", home(RecordedSource.JELLYFIN.key, "2019").copy(year = 2019))
        assertEquals("2019", after.recorded); assertEquals(RecordedSource.JELLYFIN.key, after.recordedSource)
        val again = scanThrough("update", scanned)
        assertEquals("2019-07-14", again.recorded); assertEquals(RecordedSource.FILE.key, again.recordedSource); assertEquals(2019, again.year)
    }

    @Test
    fun `clearing Recorded removes the owner's value and the next scan resolves again`() = app {
        assertEquals(HttpStatusCode.OK, edit("""{"recorded":"2018-03"}""").status)
        assertEquals(HttpStatusCode.OK, edit("""{"recorded":""}""").status)
        val cleared = store.get("hv")!!
        assertNull(cleared.recorded); assertNull(cleared.recordedSource); assertNull(cleared.year)
        for (write in writes) {
            val after = scanThrough(write, scanned)
            assertEquals("2019-07-14", after.recorded, write); assertEquals(RecordedSource.FILE.key, after.recordedSource, write); assertEquals(2019, after.year, write)
        }
    }

    @Test
    fun `saving other fields leaves the date and clearing a date the owner did not set changes nothing`() = app {
        assertEquals(HttpStatusCode.OK, edit("""{"title":"Renamed"}""").status)
        assertEquals("2019-07-14", store.get("hv")!!.recorded)
        assertEquals(RecordedSource.FILE.key, store.get("hv")!!.recordedSource)
        assertEquals(HttpStatusCode.OK, edit("""{"recorded":""}""").status)
        assertEquals("2019-07-14", store.get("hv")!!.recorded, "the file's date is not the owner's to clear")
        assertEquals(2019, store.get("hv")!!.year)
        assertEquals(HttpStatusCode.OK, edit("""{"title":"Renamed","year":1999}""").status)
        assertEquals(2019, store.get("hv")!!.year, "a home video's year is its recorded year, whatever year is sent")
    }

    @Test
    fun `the route refuses a value that is not one of the three forms nor a film's Recorded`() = app {
        for (bad in listOf("2019-13", "July 2019", "2019-02-30", "19", "1850")) {
            assertEquals(HttpStatusCode.BadRequest, edit("""{"recorded":"$bad"}""").status, bad)
        }
        assertEquals("2019-07-14", store.get("hv")!!.recorded, "a refused edit changes nothing")
        assertEquals(HttpStatusCode.BadRequest, patch("/api/media/film/metadata", """{"recorded":"2019"}""").status)
        assertEquals(HttpStatusCode.BadRequest, patch("/api/media/film/metadata", """{"recorded":""}""").status)
        assertEquals(HttpStatusCode.OK, patch("/api/media/film/metadata", """{"title":"A film","year":2001}""").status)
        assertEquals(2001, store.get("film")!!.year, "a film keeps its Year field")
    }

    @Test
    fun `the Undated filter lists the home videos with no recorded date and no other kind`() = app {
        runBlocking { store.addOrUpdate(home(null, null).copy(id = "hv2", path = "$dir/hv2.mp4")) }
        val page = store.list(kind = MediaKind.HOME_VIDEO, filter = "no_recorded")
        assertEquals(listOf("hv2"), page.items.map { it.id })
        assertEquals(1, page.total)
    }

    @Test
    fun `a revert of the edit puts the date back as it was`() = app {
        assertEquals(HttpStatusCode.OK, edit("""{"recorded":"2018-03"}""").status)
        val row = history.forItem("hv").single { it.action == "metadata_edit" }
        assertEquals(HttpStatusCode.OK, post("/api/media/hv/history/${row.id}/revert").status)
        val back = store.get("hv")!!
        assertEquals("2019-07-14", back.recorded); assertEquals(RecordedSource.FILE.key, back.recordedSource); assertEquals(2019, back.year)
    }
}
