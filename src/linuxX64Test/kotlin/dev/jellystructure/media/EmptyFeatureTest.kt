package dev.jellystructure.media

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.ProcessingFeatures
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.createDatabase
import dev.jellystructure.jobs.MediaJobParams
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.torrent.QBittorrentClient
import dev.jellystructure.torrent.SeedingGuard
import dev.jellystructure.torrent.SeedingSnapshot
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

/**
 * DEB-2197 (DEB-1664, FR-8.3) — *Empty* is by feature, through job types. The file-checks lane holds Intro & credits' detection and File health's checks
 * together, so emptying File health must leave Intro & credits' waiting jobs in place (acceptance 6). The queue's workers are never started here, so a
 * queued row stays queued.
 */
class EmptyFeatureTest {
    private val dir = "/tmp/jellystructure-test-empty-feature-${getpid()}"
    private lateinit var db: JellystructureDb
    private lateinit var queue: MediaJobQueue
    private lateinit var scope: CoroutineScope

    @BeforeTest
    fun setUp() {
        SystemFileSystem.createDirectories(Path(dir))
        db = createDatabase("$dir/test.db")
        val configStore = ConfigStore("$dir/config.toml")
        scope = CoroutineScope(Dispatchers.Default)
        queue = MediaJobQueue(
            db, MediaStore(db, JsTagStore("$dir/tags.json"), configStore), WsBroadcaster(), JellyfinClient(), configStore, MediaHistory(db),
            SeedingGuard(SeedingSnapshot(configStore, QBittorrentClient())), null, scope,
        )
    }

    @AfterTest
    fun tearDown() {
        scope.cancel()
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    private fun film(name: String) = MediaItem(
        id = name, title = "Film", year = 2020, kind = MediaKind.MOVIE, path = "$dir/$name.mp4", tmdbId = null,
        originalLanguage = "en", posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, runtime = 90, tracks = emptyList(),
    )

    private fun stateOf(id: String) = db.mediaJobQueries.findById(id).executeAsOne()
    private fun idsOf(type: String) = db.mediaJobQueries.listByTypeQueued(type, 100).executeAsList().map { it.id }

    @Test
    fun `emptying File health leaves Intro and credits' waiting jobs in place`() = runBlocking {
        (1..3).forEach { queue.enqueueFileCheck(FileCheckSchedule.VERIFY_JOB, FileUnit(film("v$it"), "$dir/v$it.mp4", null), FileCheckSchedule.PRIORITY_NEW, defer = false) }
        queue.enqueueFileCheck(FileCheckSchedule.LENGTHS_JOB, FileUnit(film("l"), "$dir/l.mp4", null), FileCheckSchedule.PRIORITY_NEW, defer = false)
        val intro = queue.enqueueSegments("segments_movie", "i1", "Film", MediaJobParams(), 1, "seg:movie:i1").snapshot
        val season = queue.enqueueSegments("segments_season", "i2", "Series S1", MediaJobParams(), 8, "seg:season:i2").snapshot
        val subs = queue.enqueueSubtitles("s1", "Film", MediaJobParams()).snapshot
        val checks = idsOf("verify_file") + idsOf("check_track_lengths")
        assertEquals(mapOf("verify_file" to 3, "check_track_lengths" to 1, "segments_movie" to 1, "segments_season" to 1, "prewarm_subtitles" to 1), queue.queuedCounts())

        val result = queue.emptyFeature("File health", ProcessingViews.JOB_TYPES.getValue(ProcessingFeatures.HEALTH), "segments", "tester")

        assertEquals(4, result.removed, "three verify jobs and one track-length job")
        assertEquals(mapOf("segments_movie" to 1, "segments_season" to 1, "prewarm_subtitles" to 1), queue.queuedCounts(), "Intro & credits' and Subtitles' jobs are still waiting")
        assertEquals("queued", stateOf(intro.id).state)
        assertEquals("queued", stateOf(season.id).state)
        assertEquals("queued", stateOf(subs.id).state)
        checks.forEach { assertEquals("cancelled", stateOf(it).state); assertEquals("emptied", stateOf(it).error) }
    }

    @Test
    fun `emptying Intro and credits takes its waveforms too and leaves File health alone`() = runBlocking {
        queue.enqueueFileCheck(FileCheckSchedule.VERIFY_JOB, FileUnit(film("v"), "$dir/v.mp4", null), FileCheckSchedule.PRIORITY_NEW, defer = false)
        val verify = idsOf("verify_file").single()
        queue.enqueueSegments("segments_movie", "i1", "Film", MediaJobParams(), 1, "seg:movie:i1")
        queue.enqueueSegments("waveform_unit", "i2", "Film", MediaJobParams(), 1, "wave:i2")
        val result = queue.emptyFeature("Intro & credits", ProcessingViews.JOB_TYPES.getValue(ProcessingFeatures.SEGMENTS), "segments", "tester")
        assertEquals(2, result.removed)
        assertEquals(mapOf("verify_file" to 1), queue.queuedCounts())
        assertEquals("queued", stateOf(verify).state)
    }

    @Test
    fun `what runs is left alone and and one History entry records the empty`() = runBlocking {
        queue.enqueueFileCheck(FileCheckSchedule.VERIFY_JOB, FileUnit(film("a"), "$dir/a.mp4", null), FileCheckSchedule.PRIORITY_NEW, defer = false)
        queue.enqueueFileCheck(FileCheckSchedule.VERIFY_JOB, FileUnit(film("b"), "$dir/b.mp4", null), FileCheckSchedule.PRIORITY_NEW, defer = false)
        val running = idsOf("verify_file").first()
        db.mediaJobQueries.markRunning(1_000L, running)

        val result = queue.emptyFeature("File health", ProcessingViews.JOB_TYPES.getValue(ProcessingFeatures.HEALTH), "segments", "tester")

        assertEquals(1, result.removed)
        assertEquals(listOf(running), result.keptRunning.map { it.id })
        assertEquals("running", stateOf(running).state)
        val record = queue.emptiedRecords().single()
        assertEquals("Emptied File health · 1 waiting removed", record.label)
        assertEquals("tester", record.enqueuedBy)
        assertEquals(1, record.fileCount)
    }

    @Test
    fun `emptying a feature with nothing waiting writes no record`() = runBlocking {
        val result = queue.emptyFeature("Subtitles", ProcessingViews.JOB_TYPES.getValue(ProcessingFeatures.SUBTITLES), "subtitles", "tester")
        assertEquals(0, result.removed)
        assertEquals(emptyList(), queue.emptiedRecords())
    }
}
