package dev.jellystructure.media

import dev.jellystructure.auth.ItemLookup
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.LibraryMapping
import dev.jellystructure.db.createDatabase
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.tmdb.TmdbClient
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-7046 (FR-195-7, FR-195-8) — the retry set holds only failures a retry can fix. The real ingest and scanner
 * against a fake Jellyfin: an empty series folder and an id Jellyfin answers "no such item" for leave no row, and a
 * lookup that got no answer keeps its row and widens its backoff.
 */
class LibrarySweepRetrySetTest {
    private val dir = "/tmp/jellystructure-test-retry-set-${getpid()}"
    private val lib = "$dir/tv"

    /** What the fake answers for `GET /Items?Ids=…`, by the requested id. */
    private val answers = HashMap<String, Pair<HttpStatusCode, String>>()

    private val fake = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
        routing {
            get("/Items") {
                val (status, body) = answers[call.request.queryParameters["Ids"]] ?: (HttpStatusCode.OK to EMPTY_LIST)
                call.respondText(body, ContentType.Application.Json, status)
            }
        }
    }.start(wait = false)
    private val fakeUrl = "http://127.0.0.1:${runBlocking { fake.engine.resolvedConnectors().first().port }}"

    private lateinit var scope: CoroutineScope
    private lateinit var db: dev.jellystructure.db.JellystructureDb
    private lateinit var configStore: ConfigStore
    private lateinit var dirty: DirtyItemStore
    private lateinit var scanner: Scanner
    private lateinit var ingest: RealtimeIngestService

    private fun series(id: String, folder: String) =
        """{"Items":[{"Id":"$id","Name":"Show","Type":"Series","Path":"$lib/$folder"}],"TotalRecordCount":1}"""

    private fun useJellyfin(url: String) = runBlocking {
        configStore.update(
            configStore.current.copy(
                apiKeys = configStore.current.apiKeys.copy(jellyfinUrl = url, jellyfinToken = "tok"),
                libraries = listOf(LibraryMapping(jellyfinId = "lib", name = "tv", collectionType = "tvshows", localPath = lib)),
            ),
        )
    }

    @BeforeTest
    fun setUp() {
        SystemFileSystem.createDirectories(Path("$lib/Empty (2020)"))
        scope = CoroutineScope(Dispatchers.Default)
        db = createDatabase("$dir/test.db")
        configStore = ConfigStore("$dir/config.toml")
        val jellyfin = JellyfinClient()
        val store = MediaStore(db, JsTagStore("$dir/tags.json"), configStore)
        val tmdb = TmdbClient(configStore)
        scanner = Scanner(configStore, tmdb, jellyfin, JsTagStore("$dir/tags2.json"), store = store)
        dirty = DirtyItemStore(db)
        ingest = RealtimeIngestService(
            scanner, store, jellyfin, configStore, ArtworkDownloader(tmdb, Screengrabber()), scope,
            WsBroadcaster(), MediaHistory(db), null, null, dev.jellystructure.imdb.ImdbClient(dir), null, db,
            MediaSegmentStore(db), dirty,
        )
        useJellyfin(fakeUrl)
    }

    @AfterTest
    fun tearDown() {
        fake.stop(0, 0)
        scope.cancel()
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    private fun row(id: String) = db.dirtyItemQueries.all().executeAsList().firstOrNull { it.jellyfin_id == id }

    private fun backedOff(id: String) {
        repeat(3) { dirty.markDirty(id, "ingest failed twice", 1_000_000_000L + it) }
    }

    /** One ingest as [RealtimeIngestService.enqueue] runs it, minus the 60 s wait before a second attempt. */
    private fun ingestAndRecord(id: String): RealtimeIngestService.IngestOutcome = runBlocking {
        ingest.ingestOnce(id).also { ingest.recordOutcome(id, it) }
    }

    @Test
    fun `an empty series folder is skipped as empty and leaves no retry row`() {
        answers["s1"] = HttpStatusCode.OK to series("s1", "Empty (2020)")
        backedOff("s1") // a row an earlier version left behind

        assertEquals(RealtimeIngestService.IngestOutcome.EMPTY, ingestAndRecord("s1"))
        assertNull(row("s1"))
        assertEquals(0L, dirty.count())
    }

    @Test
    fun `the skip report classifies an empty series folder as no-episode-files`() {
        val item = (runBlocking { JellyfinClient().lookupItem(fakeUrl, "tok", "s1") } as? ItemLookup.Found)
        assertNull(item) // nothing answered for s1 yet
        answers["s1"] = HttpStatusCode.OK to series("s1", "Empty (2020)")
        val found = runBlocking { JellyfinClient().lookupItem(fakeUrl, "tok", "s1") }
        assertEquals("no-episode-files", scanner.classifySkip(assertIs<ItemLookup.Found>(found).item))
    }

    @Test
    fun `the same series is ingested once its folder holds a file`() {
        answers["s1"] = HttpStatusCode.OK to series("s1", "Empty (2020)")
        assertEquals(RealtimeIngestService.IngestOutcome.EMPTY, ingestAndRecord("s1"))

        platform.posix.system("touch '$lib/Empty (2020)/Show S01E01.mkv'")
        val outcome = ingestAndRecord("s1")
        assertNotEquals(RealtimeIngestService.IngestOutcome.EMPTY, outcome)
        val found = runBlocking { JellyfinClient().lookupItem(fakeUrl, "tok", "s1") }
        assertEquals("other", scanner.classifySkip(assertIs<ItemLookup.Found>(found).item))
    }

    @Test
    fun `a series folder that is not there stays a failure`() {
        answers["s2"] = HttpStatusCode.OK to series("s2", "No Such Folder (2020)")
        assertEquals(RealtimeIngestService.IngestOutcome.FAILED, ingestAndRecord("s2"))
        assertEquals(1L, row("s2")!!.attempt_count)
    }

    @Test
    fun `an id Jellyfin answers no such item for loses its row after one lookup`() {
        answers["gone"] = HttpStatusCode.OK to EMPTY_LIST
        backedOff("gone")
        assertEquals(3L, row("gone")!!.attempt_count)

        assertEquals(RealtimeIngestService.IngestOutcome.GONE, ingestAndRecord("gone"))
        assertNull(row("gone"))
    }

    @Test
    fun `an id whose lookup got a 5xx keeps its row and its attempt count rises`() {
        answers["flaky"] = HttpStatusCode.ServiceUnavailable to "{}"
        backedOff("flaky")

        assertEquals(RealtimeIngestService.IngestOutcome.FAILED, ingestAndRecord("flaky"))
        assertEquals(4L, row("flaky")!!.attempt_count)
    }

    @Test
    fun `an id whose lookup was refused keeps its row and its attempt count rises`() {
        useJellyfin("http://127.0.0.1:1") // nothing listens: connection refused
        backedOff("flaky")

        assertEquals(RealtimeIngestService.IngestOutcome.FAILED, ingestAndRecord("flaky"))
        assertEquals(4L, row("flaky")!!.attempt_count)
    }

    @Test
    fun `lookupItem tells found and gone and no answer apart`() = runBlocking {
        val jf = JellyfinClient()
        answers["s1"] = HttpStatusCode.OK to series("s1", "Empty (2020)")
        answers["bad"] = HttpStatusCode.Unauthorized to "{}"
        assertIs<ItemLookup.Found>(jf.lookupItem(fakeUrl, "tok", "s1"))
        assertEquals(ItemLookup.Gone, jf.lookupItem(fakeUrl, "tok", "nope"))
        assertEquals(ItemLookup.Unavailable, jf.lookupItem(fakeUrl, "tok", "bad"))
        assertEquals(ItemLookup.Unavailable, jf.lookupItem("http://127.0.0.1:1", "tok", "s1"))
        assertTrue(jf.getItem(fakeUrl, "tok", "nope") == null)
    }

    private companion object {
        const val EMPTY_LIST = """{"Items":[],"TotalRecordCount":0}"""
    }
}
