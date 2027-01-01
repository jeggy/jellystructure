package dev.jellystructure.media

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.createDatabase
import dev.jellystructure.io.FileIo
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import dev.jellystructure.torrent.QBittorrentClient
import dev.jellystructure.torrent.SeedingCheckResult
import dev.jellystructure.torrent.SeedingGuard
import dev.jellystructure.torrent.SeedingSnapshot
import io.ktor.http.ContentType
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11781 (acceptance 4, 7 and the route's 409) — a series of five flagged files, three of them shiftable, one seeded
 * and one AVI: the banner's states and *Shift all (3)* with its by-reason line, three jobs queued in episode order on the
 * media lane, and nothing queued by a second press. Real stored readings, a real queue; the jobs themselves are not run.
 */
class AvShiftPageTest {
    private val dir = "/tmp/jellystructure-test-avshift-page-${getpid()}"
    private val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
        routing {
            get("/health") { call.respondText("""{"ok":true,"gpu":"stand-in","vram_total_gb":8.0,"model":"test-model","busy":false}""", ContentType.Application.Json) }
            post("/stat") { call.respondText("""{"exists":true,"size":1}""", ContentType.Application.Json) }
        }
    }.start(wait = false)
    private val port = runBlocking { server.engine.resolvedConnectors().first().port }

    private lateinit var db: JellystructureDb
    private lateinit var service: AvSyncService
    private lateinit var queue: MediaJobQueue
    private lateinit var scope: CoroutineScope
    private lateinit var page: AvShiftPage
    private lateinit var series: MediaItem
    private val names = listOf("S01E01.mkv", "S01E02.mkv", "S01E03.mkv", "S01E04.mkv", "S01E05.avi")
    private fun path(n: String) = "$dir/Series/Season 01/$n"

    @BeforeTest
    fun setUp() {
        SystemFileSystem.createDirectories(Path("$dir/Series/Season 01"))
        db = createDatabase("$dir/test.db")
        val configStore = ConfigStore("$dir/config.toml")
        runBlocking { configStore.update(configStore.current.copy(avsync = dev.jellystructure.config.AvSyncConfig(enabled = true, url = "http://127.0.0.1:$port", timeoutS = 30))) }
        val store = MediaStore(db, JsTagStore("$dir/tags.json"), configStore)
        val integrity = FileIntegrityService(db, SeedingSnapshot(configStore, QBittorrentClient()))
        service = AvSyncService(db, integrity, configStore, store, null)
        scope = CoroutineScope(Dispatchers.Default)
        queue = MediaJobQueue(db, store, WsBroadcaster(), JellyfinClient(), configStore, MediaHistory(db),
            SeedingGuard(SeedingSnapshot(configStore, QBittorrentClient())), null, scope, fileIntegrity = integrity, avSync = service)
        runBlocking { service.ready() }   // asks /health once: the model is test-model and the sidecar is ready
        val audio = Track(1, "0:a:0", TrackKind.AUDIO, "eac3", "eng", null, true, false)
        val windows = """[{"start_s":1080.0,"offset_frames":3,"conf":3.0,"frames":800,"faces":[]},{"start_s":2700.0,"offset_frames":3,"conf":3.0,"frames":800,"faces":[]},{"start_s":4320.0,"offset_frames":3,"conf":3.0,"frames":800,"faces":[]}]"""
        val episodes = names.mapIndexed { i, n ->
            FileIo.writeText(Path(path(n)), "episode ${i + 1} — only its size and mtime are read here")
            val stamp = FileIntegrityService.stampOf(path(n))!!
            db.fileAvSyncQueries.put(path(n), stamp.size, stamp.mtime, 1L, "test-model", "0:a:0", null, windows, "[]", """[{"audio":"0:a:0","id":1}]""", AvSyncVerdict.PASSES_MAX.toLong())
            Episode(n, path(n), 1, i + 1, listOf(audio), 0)
        }
        series = MediaItem(id = "series", title = "Series", year = 2020, kind = MediaKind.TV_SHOW, path = "$dir/Series", tmdbId = null,
            originalLanguage = "en", posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, tracks = emptyList(), episodes = episodes)
        page = AvShiftPage(service, queue, seeding = { p -> if (p.endsWith("S01E04.mkv")) SeedingCheckResult.Blocked("Some.Torrent", hardLink = true) else SeedingCheckResult.Allowed })
    }

    @AfterTest
    fun tearDown() {
        scope.cancel()
        server.stop(0, 0)
        platform.posix.system("rm -rf '$dir'")
    }

    @Test
    fun `the banner says which files can be shifted and the header counts what Shift all leaves out`() = runBlocking {
        val status = page.status(series)
        val byName = status.files.associateBy { it.path.substringAfterLast('/') }
        assertEquals(AvShiftState.AVAILABLE, byName["S01E01.mkv"]!!.shift!!.state)
        assertEquals("Shift audio 160 ms later", byName["S01E01.mkv"]!!.shift!!.label)
        assertEquals(AvShiftState.SEEDED, byName["S01E04.mkv"]!!.shift!!.state)
        assertEquals(AvShiftState.UNSUPPORTED, byName["S01E05.avi"]!!.shift!!.state)
        assertEquals("Shift all (3)", status.shiftAll!!.label)
        assertEquals(3, status.shiftAll!!.count)
        assertEquals("1 seeded · 1 MKV and MP4 only", status.shiftAll!!.skipped)
    }

    @Test
    fun `acceptance 7 — Shift all queues the three in episode order and says why it left two out — and a second press queues nothing`() = runBlocking {
        val answer = page.request(series, AvShiftRequest(all = true))
        assertEquals(names.take(3).map { path(it) }, answer.queued.map { it.path })
        assertEquals(setOf(path("S01E04.mkv"), path("S01E05.avi")), answer.refused.map { it.path }.toSet())
        assertTrue(answer.refused.first { it.path.endsWith("E04.mkv") }.sentence.startsWith("Seeded — a torrent shares this file"))
        // Three rows on the media lane, each carrying the reading it was computed from.
        val queued = queue.queued().filter { it.type == MediaJobQueue.AV_SHIFT_JOB }
        assertEquals(3, queued.size)
        assertTrue(queued.all { it.lane == "media" && it.mediaId == "series" })
        assertEquals("Waiting for its turn", queue.activeAvShift(path("S01E01.mkv"))!!.step)

        // The page now shows them queued, and a second Shift all, a second click and a stale page cannot add a job.
        val status = page.status(series)
        assertEquals(AvShiftState.QUEUED, status.files.first { it.path.endsWith("E01.mkv") }.shift!!.state)
        assertNull(status.shiftAll)
        val again = page.request(series, AvShiftRequest(all = true))
        assertTrue(again.queued.isEmpty(), "the route answers this with a 409")
        val stale = page.request(series, AvShiftRequest(paths = listOf(path("S01E02.mkv"))))
        assertTrue(stale.queued.isEmpty())
        assertTrue(stale.refused.single().sentence.startsWith("Already on its way"), stale.refused.toString())
        assertEquals(3, queue.queued().count { it.type == MediaJobQueue.AV_SHIFT_JOB })
    }

    @Test
    fun `one file by its path queues one job — and a path that is not a finding is refused with a sentence`() = runBlocking {
        val one = page.request(series, AvShiftRequest(paths = listOf(path("S01E02.mkv"))))
        assertEquals(1, one.queued.size)
        val none = page.request(series, AvShiftRequest(paths = listOf(path("S01E04.mkv"), "$dir/Series/not-a-file.mkv")))
        assertTrue(none.queued.isEmpty())
        assertEquals(2, none.refused.size)
        assertNotNull(none.refused.firstOrNull { it.sentence == AvShiftText.NOTHING_TO_SHIFT })
        Unit
    }

    @Test
    fun `a measured copy that refused keeps its button locked until the file changes`() = runBlocking {
        val p = path("S01E01.mkv")
        val stamp = FileIntegrityService.stampOf(p)!!
        val job = AvShiftJob(p, stamp.size, stamp.mtime, 160, listOf(AvShiftTrack("0:a:0", 1)), listOf("0:a:0"), "0:a:0")
        val id = queue.enqueueAvShift("series", "Shift", job).snapshot.id
        db.mediaJobQueries.markFinished("failed", 1_800_000_000L, AvShiftText.refusedOffset(80), 0L, id)
        val locked = page.status(series).files.first { it.path == p }.shift!!
        assertEquals(AvShiftState.REFUSED, locked.state)
        assertTrue(locked.sentence!!.startsWith("Tried on 2027-01-15: the shifted copy still measured 80 ms early"), locked.sentence)
        // Touching the file gives the stored reading a new stamp, so the refusal (made for the old one) no longer applies.
        FileIo.writeText(Path(p), "touched — a different size")
        val s2 = FileIntegrityService.stampOf(p)!!
        db.fileAvSyncQueries.put(p, s2.size, s2.mtime, 1L, "test-model", "0:a:0", null,
            """[{"start_s":1080.0,"offset_frames":3,"conf":3.0,"frames":800,"faces":[]},{"start_s":2700.0,"offset_frames":3,"conf":3.0,"frames":800,"faces":[]},{"start_s":4320.0,"offset_frames":3,"conf":3.0,"frames":800,"faces":[]}]""",
            "[]", """[{"audio":"0:a:0","id":1}]""", AvSyncVerdict.PASSES_MAX.toLong())
        assertEquals(AvShiftState.AVAILABLE, page.status(series).files.first { it.path == p }.shift!!.state)
    }
}
