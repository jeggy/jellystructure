package dev.jellystructure.tv

import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.createDatabase
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.log.Logger
import dev.jellystructure.media.ActivityLog
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaHistory
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.tmdb.TmdbClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-7044 (FR-192-7, FR-192-8) — a resize that fails on a file that is not an image repairs that title once and
 * is not tried again; a real image ffmpeg cannot resize is remembered against its size and mtime; the failure is
 * one WARN line with no ffmpeg banner. Runs the real `ffmpeg` (the CI image has it).
 */
class ArtworkSelfRepairTest {
    private lateinit var root: String
    private lateinit var db: JellystructureDb
    private lateinit var scope: CoroutineScope
    private lateinit var history: MediaHistory
    private lateinit var activity: ActivityLog
    private lateinit var service: RaviloArtworkService
    private val poster get() = "$root/media/show/poster.jpg"
    private val still get() = "$root/media/show/ep1-thumb.jpg"

    @BeforeTest
    fun setUp() = runBlocking {
        root = "/tmp/jellystructure-test-selfrepair-${getpid()}"
        platform.posix.system("rm -rf '$root'")
        SystemFileSystem.createDirectories(Path("$root/media/show"))
        db = createDatabase("$root/db.sqlite")
        val config = ConfigStore("$root/config.toml")
        val store = MediaStore(db, JsTagStore("$root/tags.json"), config)
        scope = CoroutineScope(SupervisorJob())
        history = MediaHistory(db)
        activity = ActivityLog("$root/activity.json", WsBroadcaster(), scope)
        Logger.activityLog = activity
        service = RaviloArtworkService("$root/data", config, store, ArtworkDownloader(TmdbClient(config), Screengrabber()), history, scope)
        store.addOrUpdate(series())
    }

    @AfterTest
    fun tearDown() {
        Logger.activityLog = null
        scope.cancel()
        platform.posix.system("rm -rf '$root'")
    }

    private fun write(path: String, bytes: ByteArray) {
        SystemFileSystem.sink(Path(path)).buffered().use { it.write(bytes, 0, bytes.size) }
    }

    private fun exists(path: String) = SystemFileSystem.exists(Path(path))

    private fun series(): MediaItem {
        val ep = Episode(filename = "ep1.mkv", path = "$root/media/show/ep1.mkv", seasonNumber = 1, episodeNumber = 1, tracks = emptyList(), issueCount = 0)
        return MediaItem(
            id = "show", title = "Show", year = 2020, kind = MediaKind.TV_SHOW, path = "$root/media/show", tmdbId = null,
            originalLanguage = null, posterPath = null, overview = null, tracks = emptyList(), issueCount = 0,
            scannedAt = 0L, episodes = listOf(ep), jellyfinId = "jf-show",
        )
    }

    private val html = "<!DOCTYPE HTML><HTML><TITLE>ERROR: The request could not be satisfied</TITLE></HTML>".encodeToByteArray()
    /** A PNG signature and nothing a decoder can read: passes FR-192-1's check, fails ffmpeg. */
    private fun brokenPng(extra: Int = 0) = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A) + ByteArray(40 + extra) { 7 }

    private suspend fun resizeWarns() = activity.list(1, 200, null, "WARN").entries.filter { "resize failed" in it.message }

    @Test
    fun `a poster holding an HTML page is removed once with its sidecars and one History entry`() = runBlocking {
        write(poster, html)
        write("$poster.src", "tmdb".encodeToByteArray())
        write("$poster.manual", ByteArray(0))

        assertNull(service.serve("show", "poster"), "the request that found it is answered as a missing picture")
        service.lastRepairForTests?.join()

        assertFalse(exists(poster)); assertFalse(exists("$poster.src")); assertFalse(exists("$poster.manual"))
        val entries = history.recent(10).filter { it.action == "artwork_corrupt_removed" }
        assertEquals(1, entries.size)
        assertEquals("show", entries.single().mediaId)
        assertEquals("poster.jpg", entries.single().detail)
        assertEquals(1, service.resizeRunsForTests)

        assertNull(service.serve("show", "poster"))
        assertEquals(1, service.resizeRunsForTests, "the second request starts no ffmpeg")
        assertEquals(1, history.recent(10).count { it.action == "artwork_corrupt_removed" })
    }

    @Test
    fun `an episode still holding an HTML page is repaired the same way`() = runBlocking {
        write(still, html)
        assertNull(service.serveStill("show", "ep1.mkv", 1))
        service.lastRepairForTests?.join()
        assertFalse(exists(still))
        assertEquals("ep1-thumb.jpg", history.recent(10).single { it.action == "artwork_corrupt_removed" }.detail)
    }

    @Test
    fun `a failed resize is one WARN line with no ffmpeg banner`() = runBlocking {
        write(poster, brokenPng())
        assertNull(service.serve("show", "poster"))
        service.lastRepairForTests?.join()

        val warns = resizeWarns()
        assertEquals(1, warns.size)
        val line = warns.single().message
        assertTrue(poster in line && "(poster)" in line, line)
        assertFalse("ffmpeg version" in line || "built with" in line || "configuration:" in line, "no banner: $line")
        assertFalse(line.contains('\n'), "one line")
        assertEquals(0, activity.list(1, 200, null, "WARN").entries.count { it.message.startsWith("ffmpeg exit") })
    }

    @Test
    fun `a real image whose resize fails is kept and not retried until its size or mtime changes`() = runBlocking {
        write(poster, brokenPng())
        assertNull(service.serve("show", "poster"))
        service.lastRepairForTests?.join()
        assertNull(service.serve("show", "poster"))
        assertTrue(exists(poster), "a real image is not removed")
        assertEquals(0, history.recent(10).count { it.action == "artwork_corrupt_removed" })
        assertEquals(1, service.resizeRunsForTests, "the second request started nothing")
        assertEquals(1, resizeWarns().size, "and wrote nothing")

        write(poster, brokenPng(extra = 5))   // size changes
        assertNull(service.serve("show", "poster"))
        assertEquals(2, service.resizeRunsForTests)
        assertNull(service.serve("show", "poster"))
        assertEquals(2, service.resizeRunsForTests)

        platform.posix.system("touch -d '2001-01-01 00:00:00' '$poster'")   // same size, mtime changes
        assertNull(service.serve("show", "poster"))
        assertEquals(3, service.resizeRunsForTests)
        assertEquals(3, resizeWarns().size)
    }
}
