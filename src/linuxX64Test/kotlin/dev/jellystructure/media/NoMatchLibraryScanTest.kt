package dev.jellystructure.media

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.JellyfinItem
import dev.jellystructure.bazarr.BazarrMovie
import dev.jellystructure.bazarr.BazarrSteeringTest
import dev.jellystructure.bazarr.BazarrService
import dev.jellystructure.config.ApiKeys
import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.BazarrConfig
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.LibraryMapping
import dev.jellystructure.db.createDatabase
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.tmdb.TmdbClient
import io.ktor.http.ContentType
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.writeString
import kotlin.concurrent.AtomicInt
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-9433 — a library can be kept out of matching, so nothing in it is ever matched to TMDB or Bazarr. Stand-in names only (the repository is
 * public). The TMDB the scanner talks to is a local server that counts every request it gets, so "no TMDB call" is measured, not assumed.
 */
class NoMatchLibraryScanTest {
    private val dir = Path(SystemTemporaryDirectory, "no-match-scan-${kotlin.random.Random.nextLong().toString(16)}")
    private val tmdbHits = AtomicInt(0)
    private val tmdb = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
        routing {
            get("{path...}") {
                tmdbHits.incrementAndGet()
                call.respondText("""{"results":[],"page":1,"total_results":0}""", ContentType.Application.Json)
            }
        }
    }.also { it.start(wait = false) }
    private val tmdbUrl = "http://127.0.0.1:${runBlocking { tmdb.engine.resolvedConnectors().first().port }}"
    private val config = ConfigStore("$dir/config.toml")
    private val tags = JsTagStore("$dir/tags.json")

    init { SystemFileSystem.createDirectories(dir) }

    @AfterTest
    fun cleanUp() {
        tmdb.stop(50, 200)
        platform.posix.system("rm -rf '$dir'")
    }

    private fun library(noMatch: Boolean, collectionType: String = "") =
        LibraryMapping("lib-nm", "Library N", collectionType, "$dir", "$dir", noMatch = noMatch)

    private fun configure(vararg libs: LibraryMapping, bazarr: Boolean = false) = runBlocking {
        config.update(AppConfig(
            apiKeys = ApiKeys(tmdbV3Key = "test-key"), libraries = libs.toList(),
            bazarr = if (bazarr) BazarrConfig(enabled = true, url = "http://bazarr.test", apiKey = "k") else null,
        ))
    }

    private fun scanner() = Scanner(config, TmdbClient(config, tmdbUrl), JellyfinClient(), tags)

    private fun file(name: String): String {
        val p = "$dir/$name"
        SystemFileSystem.sink(Path(p)).buffered().use { it.writeString("not a real video") }
        return p
    }

    private fun jf(id: String, type: String, path: String, tags: List<String> = emptyList()) =
        JellyfinItem(id = id, name = "Video $id", year = 2020, path = path, type = type, tags = tags, overview = "Official words", genres = listOf("G1"))

    private fun stored(jellyfinId: String, path: String, tmdbId: Int? = 77) = MediaItem(
        id = "stored-$jellyfinId", title = "Another Title", year = 1999, kind = MediaKind.MOVIE, path = path, tmdbId = tmdbId, imdbId = "tt0000001",
        originalLanguage = "en", posterPath = "/p.jpg", overview = "Words from a match", tracks = emptyList(), issueCount = 0, scannedAt = 1L,
        jellyfinId = jellyfinId, libraryId = "lib-nm", tags = listOf("a"),
    )

    // ── FR-2 — every item in a library kept out of matching is a home video ───────────────────────────────────

    @Test
    fun `every single video in a kept out library is a home video and a series is not indexed`() = runBlocking<Unit> {
        configure(library(noMatch = true))   // collection_type "" is how Jellyfin reports a mixed library
        val s = scanner()
        val v1 = assertNotNull(s.scanItem(jf("v1", "Movie", file("v1.mkv"), tags = listOf("t"))))
        val v2 = assertNotNull(s.scanItem(jf("v2", "Video", file("v2.mkv"))))
        val v3 = assertNotNull(s.scanItem(jf("v3", "MusicVideo", file("v3.mkv"))))
        for (v in listOf(v1, v2, v3)) {
            assertEquals(MediaKind.HOME_VIDEO, v.kind)
            assertEquals("lib-nm", v.libraryId)
            assertNull(v.tmdbId)
            assertNull(v.posterPath)
            assertEquals("Official words", v.overview)   // Jellyfin's own words, whatever its type said
        }
        assertEquals(listOf("t"), v1.tags)
        val series = jf("s1", "Series", "$dir/Show S1")
        assertNull(s.scanItem(series))
        assertEquals("no-match-series", s.classifySkip(series))
        assertEquals(1, LibraryMatching.seriesSkippedByLibrary()["lib-nm"])
        assertEquals(0, tmdbHits.value, "the scan made a TMDB request")
        // Nothing was written next to the files: no NFO, no artwork.
        assertEquals(setOf("v1.mkv", "v2.mkv", "v3.mkv"), SystemFileSystem.list(dir).map { it.name }.filter { it.endsWith(".mkv") || it.endsWith(".nfo") || it.endsWith(".jpg") }.toSet())
    }

    @Test
    fun `a movie in a library that is not kept out is still a movie that goes to TMDB`() = runBlocking<Unit> {
        configure(library(noMatch = false, collectionType = "movies"))
        val v = scanner().scanItem(jf("v1", "Movie", file("v1.mkv")))
        assertTrue(tmdbHits.value > 0, "the default library's Movie must still be searched on TMDB")
        assertTrue(v == null || v.kind == MediaKind.MOVIE)
    }

    @Test
    fun `a home videos library is kept out whatever its switch says`() = runBlocking<Unit> {
        configure(library(noMatch = false, collectionType = "homevideos"))
        assertTrue(LibraryMatching.keptOut(config.current.libraries.single()))
        assertEquals(MediaKind.HOME_VIDEO, assertNotNull(scanner().scanItem(jf("v1", "Movie", file("v1.mkv")))).kind)
        assertEquals(0, tmdbHits.value)
    }

    @Test
    fun `an empty collection type is a mixed library so a Video there is a home video`() = runBlocking<Unit> {
        configure(library(noMatch = false, collectionType = ""))
        assertEquals(MediaKind.HOME_VIDEO, assertNotNull(scanner().scanItem(jf("v2", "Video", file("v2.mkv")))).kind)
    }

    @Test
    fun `a Video outside a home videos or mixed library is still skipped`() = runBlocking<Unit> {
        configure(library(noMatch = false, collectionType = "movies"))
        assertNull(scanner().scanItem(jf("v2", "Video", file("v2.mkv"))))
    }

    // ── FR-4 — turning it on replaces the stored film; it undoes nothing ──────────────────────────────────────

    @Test
    fun `flipping the switch on turns the stored film into its home video keeps the jellystructure tag and leaves no twin`() = runBlocking<Unit> {
        tags.create(JsTag("a"))
        val db = createDatabase("$dir/test.db")
        val store = MediaStore(db, tags, config)
        configure(library(noMatch = false, collectionType = "movies"))
        val path = file("v1.mkv")
        store.addOrUpdate(stored("v1", path))
        assertEquals(MediaKind.MOVIE, store.get("stored-v1")!!.kind)

        configure(library(noMatch = true, collectionType = "movies"))
        val before = SystemFileSystem.list(dir).map { it.name }.toSet()
        store.addOrUpdate(assertNotNull(scanner().scanItem(jf("v1", "Movie", path))))

        val rows = store.allItems().filter { it.jellyfinId == "v1" }
        val row = rows.single()   // the old row is replaced, not kept beside it, even though the two ids differ
        assertEquals(MediaKind.HOME_VIDEO, row.kind)
        assertNull(row.tmdbId)
        assertNull(row.imdbId)
        assertNull(row.posterPath)
        assertEquals(listOf("a"), row.tags.filter { it == "a" })   // the jellystructure tag follows Key Invariant 6
        assertEquals("Video v1", row.title)
        assertEquals(before, SystemFileSystem.list(dir).map { it.name }.toSet(), "the switch wrote something")
        assertEquals(0, tmdbHits.value)
    }

    // ── FR-3 — the window before the scan reaches a stored row ───────────────────────────────────────────

    @Test
    fun `a film stored before the switch went on is not matched synced or sent to Bazarr until the scan replaces it`() = runBlocking<Unit> {
        configure(library(noMatch = true, collectionType = "movies"), bazarr = true)
        val film = stored("v1", file("v1.mkv"))
        assertTrue(LibraryMatching.awaitsReplacement(film, config.current))
        val s = scanner()
        assertNull(s.rescanMetadata(film))
        assertNull(s.syncMovie(film))
        assertEquals(film, s.syncSeason(film, 1, probeFiles = false).first)
        assertEquals(0, tmdbHits.value)

        val bazarr = BazarrService(config, BazarrSteeringTest.FakeBazarr().apply { movies = listOf(BazarrMovie(title = "x", path = film.path, imdbId = "tt0000001", radarrId = 5)) })
        assertNull(bazarr.resolveMovie(film))
        assertTrue(bazarr.keptOut(film))
        // The same film outside the kept-out library is resolved: the guard is the library, not the fake.
        configure(library(noMatch = false, collectionType = "movies"), bazarr = true)
        assertNotNull(bazarr.resolveMovie(film))
    }

    @Test
    fun `the predicate is the one switch every path reads`() {
        val lib = library(noMatch = true)
        val cfg = AppConfig(libraries = listOf(lib, LibraryMapping("lib-other", "Library O", "movies", "/o", "/o")))
        assertTrue(LibraryMatching.keptOut("lib-nm", cfg))
        assertFalse(LibraryMatching.keptOut("lib-other", cfg))
        assertFalse(LibraryMatching.keptOut(null, cfg))
        assertFalse(LibraryMatching.keptOut("unknown", cfg))
        // A home video already is what the switch asks for, so only the other kinds wait for replacement.
        val home = stored("v9", "/x").copy(kind = MediaKind.HOME_VIDEO)
        assertTrue(LibraryMatching.keptOut(home, cfg))
        assertFalse(LibraryMatching.awaitsReplacement(home, cfg))
    }
}
