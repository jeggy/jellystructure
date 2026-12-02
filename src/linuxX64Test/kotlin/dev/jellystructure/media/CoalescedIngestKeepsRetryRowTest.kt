package dev.jellystructure.media

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.tmdb.TmdbClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import kotlin.test.assertTrue

/**
 * Phase 195 (FR-195-4) — a coalesced duplicate ingest did no work, so it must leave the retry row alone.
 * Clearing it reset a backing-off id to attempt 1 on every scan.
 */
class CoalescedIngestKeepsRetryRowTest {
    private val dir = "/tmp/jellystructure-test-coalesced-ingest-${getpid()}"
    private lateinit var scope: CoroutineScope
    private lateinit var db: dev.jellystructure.db.JellystructureDb
    private lateinit var dirty: DirtyItemStore
    private lateinit var ingest: RealtimeIngestService

    @BeforeTest
    fun setUp() {
        platform.posix.system("mkdir -p '$dir'")
        scope = CoroutineScope(Dispatchers.Default)
        db = createDatabase("$dir/test.db")
        val configStore = ConfigStore("$dir/config.toml")
        val jellyfin = JellyfinClient()
        val store = MediaStore(db, JsTagStore("$dir/tags.json"), configStore)
        val tmdb = TmdbClient(configStore)
        val scanner = Scanner(configStore, tmdb, jellyfin, JsTagStore("$dir/tags2.json"), store = store)
        dirty = DirtyItemStore(db)
        ingest = RealtimeIngestService(
            scanner, store, jellyfin, configStore, ArtworkDownloader(tmdb, Screengrabber()), scope,
            WsBroadcaster(), MediaHistory(db), null, null, dev.jellystructure.imdb.ImdbClient(dir), null, db,
            MediaSegmentStore(db), dirty,
        )
    }

    @AfterTest
    fun tearDown() {
        scope.cancel()
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    private fun row(id: String) = db.dirtyItemQueries.all().executeAsList().firstOrNull { it.jellyfin_id == id }

    private fun backedOff(id: String) {
        repeat(5) { dirty.markDirty(id, "ingest failed twice", 1_000_000_000L + it) }
    }

    @Test
    fun `a coalesced outcome leaves a row at attempt 5 untouched`() {
        backedOff("a")
        val before = row("a")!!
        assertEquals(5L, before.attempt_count)
        runBlocking { ingest.recordOutcome("a", RealtimeIngestService.IngestOutcome.COALESCED) }
        assertEquals(before, row("a"))
    }

    @Test
    fun `an OK outcome deletes the row`() {
        backedOff("a")
        runBlocking { ingest.recordOutcome("a", RealtimeIngestService.IngestOutcome.OK) }
        assertNull(row("a"))
    }

    @Test
    fun `a twice-failed outcome moves the row to attempt 6 with a later next_attempt_at`() {
        backedOff("a")
        val before = row("a")!!
        runBlocking { ingest.recordOutcome("a", RealtimeIngestService.IngestOutcome.FAILED) }
        val after = row("a")!!
        assertEquals(6L, after.attempt_count)
        assertTrue(after.next_attempt_at > before.next_attempt_at)
    }
}
