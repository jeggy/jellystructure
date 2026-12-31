package dev.jellystructure.music

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.LibraryMapping
import dev.jellystructure.db.createDatabase
import dev.jellystructure.io.FileIo
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.MusicAlbum
import dev.jellystructure.model.MusicArtist
import dev.jellystructure.model.MusicCredit
import dev.jellystructure.model.MusicMatch
import dev.jellystructure.model.MusicTrack
import dev.jellystructure.tmdb.TmdbClient
import io.ktor.http.ContentType
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-11746 (a-processing-feature-has-its-own-page, FR-5.2) — every part of Music says *n of m* and the album or artist it is on, at most once
 * a second. Each part runs over a library of several albums with a recorder for the sender; the recorder's clock moves a second a call, so
 * the throttle lets every event through and the counts can be read, and one case per part runs on the real clock to show a quick run sends one.
 */
class MusicStepProgressTest {
    private val base = "/tmp/jellystructure-test-music-progress-${getpid()}"
    private val dir = "$base-files"
    private lateinit var store: MusicStore
    private lateinit var config: ConfigStore
    private val hl = MusicCredit("ja1", "Harbour Lights")
    private val titles = listOf("Salt", "Kite Weather", "Low Tide", "Fog Bank")

    /** The sender, recorded. [stepMs] is how far the clock moves on each read. */
    private class Rec(stepMs: Long?) {
        val started = mutableListOf<Int>()
        val events = mutableListOf<Triple<String, Int, Int>>()
        private var now = 0L
        val progress = if (stepMs == null) MusicStepProgress({ started += it }, { i, c, n -> events += Triple(i, c, n) })
            else MusicStepProgress({ started += it }, { i, c, n -> events += Triple(i, c, n) }, 1000, { now += stepMs; now })
    }

    private fun album(i: Int, state: String = MusicMatch.MATCHED, cover: String = "file") = MusicAlbum(
        id = "alb$i", libraryId = "lib", title = titles[i], albumArtists = listOf(hl), trackCount = 1, matchState = state, releaseGroupMbid = "rg$i",
        coverState = cover, path = "$dir/alb$i", matchedAt = 100L,
    )

    private fun song(i: Int) = MusicTrack(id = "t$i", albumId = "alb$i", libraryId = "lib", title = "Song ${titles[i]}", artists = listOf(hl), path = "$dir/alb$i/t$i.flac", position = 1)

    private fun library(state: String = MusicMatch.MATCHED) = MusicLibraryRows("lib", listOf(MusicArtist(id = "ja1", libraryId = "lib", name = "Harbour Lights", path = "$dir/hl", matchState = MusicMatch.MATCHED, mbid = "mb-hl")),
        titles.indices.map { album(it, state) }, titles.indices.map { song(it) })

    private fun expectedItems() = titles.map { "$it · Harbour Lights" }

    @BeforeTest fun setUp() {
        runBlocking {
            for (s in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$base.db$s") }
            SystemFileSystem.createDirectories(Path(dir))
            titles.indices.forEach { SystemFileSystem.createDirectories(Path("$dir/alb$it")) }
            SystemFileSystem.createDirectories(Path("$dir/hl"))
            store = MusicStore(createDatabase("$base.db"))
            config = ConfigStore("$base.toml").also { it.load() }
        }
    }

    @AfterTest fun tearDown() {
        dev.jellystructure.db.closeLastDatabaseForTests()
        runCatching { SystemFileSystem.list(Path(dir)).forEach { d -> runCatching { SystemFileSystem.list(d).forEach { f -> platform.posix.remove(f.toString()) } }; platform.posix.remove(d.toString()) } }
        runCatching { platform.posix.remove(dir) }
        listOf("$base.db", "$base.db-wal", "$base.db-shm", "$base.toml").forEach { runCatching { platform.posix.remove(it) } }
    }

    private fun media() = MusicMediaService(store, ArtworkDownloader(TmdbClient(config), Screengrabber()), config, JellyfinClient(), FanartTvClient { "" })

    // ── the reporter ──

    @Test
    fun the_first_event_goes_at_once_and_the_rest_wait_a_second() = runBlocking<Unit> {
        var now = 0L
        val sent = mutableListOf<Triple<String, Int, Int>>()
        val p = MusicStepProgress({ }, { i, c, n -> sent += Triple(i, c, n) }, 1000, { now })
        p.begin(10)
        for ((at, n) in listOf(0L to 1, 200L to 2, 999L to 3, 1000L to 4, 1500L to 5, 2300L to 6)) { now = at; p.at("Album $n", n) }
        assertEquals(listOf("Album 1", "Album 4", "Album 6"), sent.map { it.first }, "one a second: $sent")
        assertEquals(listOf(10, 10, 10), sent.map { it.third })
    }

    @Test
    fun begin_says_the_total_every_time_it_is_called() = runBlocking<Unit> {
        val r = Rec(1000)
        r.progress.begin(4); r.progress.begin(9)
        assertEquals(listOf(4, 9), r.started)
    }

    // ── the seven parts ──

    @Test
    fun match_reports_each_album_of_the_pass() = runBlocking<Unit> {
        store.replaceLibrary(library(MusicMatch.UNMATCHED))
        val mb = object : MusicBrainzClient(config) {
            override suspend fun searchReleaseGroups(artist: String, album: String, limit: Int): List<MbReleaseGroup>? = null
        }
        val r = Rec(1000)
        MusicMatchService(store, mb, AcoustIdClient({ "" }), config, fingerprint = { null }).matchAlbums(null, scopeAll = false, progress = r.progress)
        assertEquals(listOf(4), r.started)
        assertEquals(listOf(1, 2, 3, 4), r.events.map { it.second })
        assertEquals(setOf(4), r.events.map { it.third }.toSet())
        assertEquals(expectedItems().sorted(), r.events.map { it.first }.sorted())
    }

    @Test
    fun match_on_the_real_clock_sends_one_event_in_a_quick_run() = runBlocking<Unit> {
        store.replaceLibrary(library(MusicMatch.UNMATCHED))
        val mb = object : MusicBrainzClient(config) {
            override suspend fun searchReleaseGroups(artist: String, album: String, limit: Int): List<MbReleaseGroup>? = null
        }
        val r = Rec(null)
        MusicMatchService(store, mb, AcoustIdClient({ "" }), config, fingerprint = { null }).matchAlbums(null, scopeAll = false, progress = r.progress)
        assertEquals(listOf(4), r.started)
        assertTrue(r.events.size <= 1, "a run of a few milliseconds sends no more than the first: ${r.events}")
    }

    @Test
    fun songs_held_twice_reports_the_files_it_fingerprints() = runBlocking<Unit> {
        val twice = (0 until 3).map { i -> MusicTrack(id = "tw$i", albumId = "alb${i % 2}", libraryId = "lib", title = "Low Tide", artists = listOf(hl), path = "$dir/tw$i.flac", position = i + 1) }
        store.replaceLibrary(MusicLibraryRows("lib", listOf(MusicArtist(id = "ja1", libraryId = "lib", name = "Harbour Lights")), library().albums, twice))
        val cache = MusicFingerprintCache("$base-fp", { listOf(1, 2, 3) }, { 1L to 1L })
        val r = Rec(1000)
        MusicCompareSongsStep(store, cache).run(r.progress)
        assertEquals(listOf(3), r.started, "three files to fingerprint")
        assertEquals(3, r.events.size)
        assertEquals(setOf(1, 2, 3), r.events.map { it.second }.toSet())
        assertEquals(setOf("Low Tide"), r.events.map { it.first }.toSet())
        runCatching { SystemFileSystem.list(Path("$base-fp/fingerprints/music")).forEach { platform.posix.remove(it.toString()) } }
    }

    @Test
    fun covers_and_pictures_report_each_album() = runBlocking<Unit> {
        store.replaceLibrary(library())   // every cover is on disk already, so nothing is asked of the Cover Art Archive
        val r = Rec(1000)
        media().fetchArtwork(scopeAll = false, progress = r.progress)
        assertEquals(listOf(5), r.started, "four albums, then the one artist")
        assertEquals(expectedItems().sorted(), r.events.map { it.first }.dropLast(1).sorted())
        assertEquals("Harbour Lights", r.events.last().first)
        assertEquals(listOf(1, 2, 3, 4, 5), r.events.map { it.second })
    }

    @Test
    fun lyrics_report_each_song_with_its_album() = runBlocking<Unit> {
        store.replaceLibrary(library())
        val m = media().also { it.lrclibFind = { _, _, _, _ -> null } }
        val r = Rec(1000)
        m.fetchLyrics(scopeAll = false, progress = r.progress)
        assertEquals(listOf(4), r.started)
        assertEquals(listOf(1, 2, 3, 4), r.events.map { it.second })
        assertEquals(expectedItems().sorted(), r.events.map { it.first }.sorted())
    }

    @Test
    fun nfo_files_report_the_albums_then_the_artists() = runBlocking<Unit> {
        store.replaceLibrary(library())
        val r = Rec(1000)
        media().writeNfos(r.progress)
        assertEquals(listOf(5), r.started, "four albums and one artist")
        assertEquals(listOf(1, 2, 3, 4, 5), r.events.map { it.second })
        assertEquals("Harbour Lights", r.events.last().first)
        assertTrue(SystemFileSystem.exists(Path("$dir/alb0/album.nfo")), "the NFO is still written")
    }

    @Test
    fun write_tags_reports_each_album_due() = runBlocking<Unit> {
        store.replaceLibrary(library())
        val r = Rec(1000)
        val writer = MusicTagWriter(store, config, null, JellyfinClient(), null)
        writer.writeDue(store.snapshot().albums.values.sortedBy { it.id }, r.progress)
        assertEquals(listOf(4), r.started)
        assertEquals(listOf(1, 2, 3, 4), r.events.map { it.second })
        assertEquals(expectedItems(), r.events.map { it.first })
    }

    @Test
    fun the_scan_reports_each_library_it_reads() = runBlocking<Unit> {
        val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            routing {
                get("/Artists") { call.respondText("""{"Items":[],"TotalRecordCount":0}""", ContentType.Application.Json) }
                get("/Items") { call.respondText("""{"Items":[],"TotalRecordCount":0}""", ContentType.Application.Json) }
            }
        }.start(wait = false)
        try {
            val port = server.engine.resolvedConnectors().first().port
            val cur = config.current
            config.update(cur.copy(
                apiKeys = cur.apiKeys.copy(jellyfinUrl = "http://127.0.0.1:$port", jellyfinToken = "t"),
                libraries = listOf("Musik", "Live").mapIndexed { i, n -> LibraryMapping(jellyfinId = "l$i", name = n, collectionType = "music", jellyfinPath = "/media/m$i/", localPath = "$dir/m$i/") },
            ))
            val r = Rec(1000)
            MusicScanner(config, JellyfinClient(), store).scan(progress = r.progress)
            assertEquals(listOf(2), r.started)
            assertEquals(listOf("Musik" to 1, "Live" to 2), r.events.map { it.first to it.second })
        } finally { server.stop(0, 0) }
    }
}
