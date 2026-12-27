package dev.jellystructure.server.routes

import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.shared.tv.ArtworkMissingListDto
import dev.jellystructure.shared.tv.ArtworkMissingRowDto
import dev.jellystructure.shared.tv.ArtworkProblem
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.runBlocking
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-10843 (DEB-10826 FR-12; home-video spec A-4) — `GET /api/media/health/artwork-missing`: each problem kind (a 16:9 poster and seasons without
 * a poster among them), home videos listed here and still not *attention*, and a poster's size read once per file state.
 */
class ArtworkMissingRouteTest {
    private val h = ArtworkStudioHarness("/tmp/jellystructure-test-10843-missing-${getpid()}")
    private val json = Json { ignoreUnknownKeys = true }

    @BeforeTest fun setUp() = h.open()
    @AfterTest fun tearDown() = h.close()

    private fun be32(n: Int) = byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte())
    private fun png(w: Int, h: Int) = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A) +
        be32(13) + "IHDR".encodeToByteArray() + be32(w) + be32(h) + byteArrayOf(8, 6, 0, 0, 0)
    private fun jpeg(w: Int, h: Int) = byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte(), 0xc0.toByte(), 0, 17, 8, (h ushr 8).toByte(), h.toByte(), (w ushr 8).toByte(), w.toByte(), 3) + ByteArray(9)

    private fun put(path: String, bytes: ByteArray) = SystemFileSystem.sink(Path(path)).buffered().use { it.write(bytes, 0, bytes.size) }
    private fun film(id: String, title: String, tmdb: Int? = null): MediaItem {
        val m = h.film(id, jellyfinId = null, folder = "$title (2000)")
        return m.copy(title = title, tmdbId = tmdb)
    }
    private fun dirOf(m: MediaItem) = m.path.substringBeforeLast('/')

    private fun withApp(items: List<MediaItem>, block: suspend HttpClient.() -> Unit) = h.app(items) { client -> client.block() }
    private suspend fun HttpClient.rows(query: String = ""): List<ArtworkMissingRowDto> =
        json.decodeFromString<ArtworkMissingListDto>(get("/api/media/health/artwork-missing$query").bodyAsText()).items
    private fun List<ArtworkMissingRowDto>.of(id: String) = firstOrNull { it.mediaId == id }

    @Test fun `an item with no pictures has every problem in the order the first one opens`() {
        val bare = film("bare", "Bare")
        withApp(listOf(bare)) {
            val row = rows().of("bare")!!
            assertEquals(listOf(ArtworkProblem.NO_POSTER, ArtworkProblem.NO_BACKDROP, ArtworkProblem.NO_LOGO), row.problems)
            assertEquals("MOVIE", row.kind)
            assertEquals("Bare", row.title)
            assertFalse(row.tmdbMatched)
        }
    }

    @Test fun `each problem kind is reported on its own and a complete item is not listed`() {
        val complete = film("complete", "Complete", tmdb = 1)
        val noBackdrop = film("nobackdrop", "NoBackdrop", tmdb = 2)
        val noLogo = film("nologo", "NoLogo", tmdb = 3)
        val wide = film("wide", "Wide", tmdb = 4)
        val ok = png(1000, 1500)
        for (m in listOf(complete, noBackdrop, noLogo)) put("${dirOf(m)}/poster.jpg", jpeg(1000, 1500))
        put("${dirOf(wide)}/poster.jpg", jpeg(1600, 900))
        put("${dirOf(complete)}/fanart.jpg", jpeg(1920, 1080)); put("${dirOf(complete)}/clearlogo.png", ok)
        put("${dirOf(noLogo)}/fanart.jpg", jpeg(1920, 1080))
        put("${dirOf(noBackdrop)}/clearlogo.png", ok)
        put("${dirOf(wide)}/fanart.jpg", jpeg(1920, 1080)); put("${dirOf(wide)}/clearlogo.png", ok)
        withApp(listOf(complete, noBackdrop, noLogo, wide)) {
            val all = rows()
            assertEquals(null, all.of("complete"))
            assertEquals(listOf(ArtworkProblem.NO_BACKDROP), all.of("nobackdrop")!!.problems)
            assertEquals(listOf(ArtworkProblem.NO_LOGO), all.of("nologo")!!.problems)
            assertEquals(listOf(ArtworkProblem.POSTER_SHAPE), all.of("wide")!!.problems, "a 16:9 poster is a problem, and not also 'no poster'")
            assertTrue(all.of("wide")!!.tmdbMatched)
            assertEquals(3, json.decodeFromString<ArtworkMissingListDto>(get("/api/media/health/artwork-missing").bodyAsText()).count)
        }
    }

    @Test fun `a series with seasons that have no poster has one problem and names the seasons`() {
        val show = h.show("show", jellyfinId = null).let { s ->
            s.copy(tmdbId = 9, episodes = listOf(1, 2, 3).map { Episode(filename = "e$it.mkv", path = "${s.path}/e$it.mkv", seasonNumber = it, episodeNumber = 1, tracks = emptyList(), issueCount = 0) })
        }
        put("${show.path}/poster.jpg", jpeg(1000, 1500)); put("${show.path}/fanart.jpg", jpeg(1920, 1080)); put("${show.path}/clearlogo.png", png(800, 310))
        put("${show.path}/season02-poster.jpg", jpeg(1000, 1500))
        withApp(listOf(show)) {
            val row = rows().of("show")!!
            assertEquals(listOf(ArtworkProblem.SEASONS_WITHOUT_POSTER), row.problems, "one problem, however many seasons")
            assertEquals(listOf(1, 3), row.seasons)
            assertEquals("TV_SHOW", row.kind)
        }
        put("${show.path}/season01-poster.jpg", jpeg(1000, 1500)); put("${show.path}/season03-poster.jpg", jpeg(1000, 1500))
        withApp(listOf(show)) { assertEquals(null, rows().of("show"), "every season has its poster") }
    }

    @Test fun `a home video is listed here and is still not an attention item`() {
        val home = h.home("home", jellyfinId = null)
        val bare = film("bare", "Bare")
        withApp(listOf(home, bare)) {
            val row = rows().of("home")!!
            assertEquals("HOME_VIDEO", row.kind)
            assertEquals(listOf(ArtworkProblem.NO_POSTER, ArtworkProblem.NO_BACKDROP, ArtworkProblem.NO_LOGO), row.problems)
            val attention = get("/api/media?filter=attention").bodyAsText()
            assertTrue("\"id\":\"bare\"" in attention, "the film with no poster is an attention item: $attention")
            assertFalse("\"id\":\"home\"" in attention, "the home video is not")
        }
    }

    @Test fun `a home video's own pictures are read under its per-file names`() {
        val home = h.home("home", jellyfinId = null)
        put(home.path.substringBeforeLast('.') + "-poster.jpg", jpeg(1000, 1500))
        withApp(listOf(home)) { assertEquals(listOf(ArtworkProblem.NO_BACKDROP, ArtworkProblem.NO_LOGO), rows().of("home")!!.problems) }
    }

    @Test fun `home videos and unmatched items come first then by title`() {
        val matchedA = film("a", "Alpha", tmdb = 1)
        val unmatchedZ = film("z", "Zulu")
        val matchedB = film("b", "Bravo", tmdb = 2)
        val home = h.home("home", jellyfinId = null).copy(title = "Yacht")
        val unmatchedM = film("m", "mike")
        withApp(listOf(matchedA, unmatchedZ, matchedB, home, unmatchedM)) {
            // Home videos and unmatched items share the first group, ordered by title: mike, Yacht, Zulu; then Alpha, Bravo.
            assertEquals(listOf("m", "home", "z", "a", "b"), rows().map { it.mediaId })
        }
    }

    @Test fun `summary answers the count only`() {
        withApp(listOf(film("x", "X"), film("y", "Y"))) {
            val answer = json.decodeFromString<ArtworkMissingListDto>(get("/api/media/health/artwork-missing?summary=1").bodyAsText())
            assertEquals(2, answer.count)
            assertEquals(emptyList(), answer.items)
        }
    }

    @Test fun `a poster's header is read once while the file is unchanged and again when it changes`() {
        val m = film("m", "M", tmdb = 1)
        put("${dirOf(m)}/poster.jpg", jpeg(1600, 900))
        withApp(listOf(m)) {
            assertEquals(listOf(ArtworkProblem.POSTER_SHAPE), rows().of("m")!!.problems.filter { it == ArtworkProblem.POSTER_SHAPE })
            assertEquals(1, h.missing.headerReads)
            rows(); rows()
            assertEquals(1, h.missing.headerReads, "the same size and modification time: the cached size answers")
            put("${dirOf(m)}/poster.jpg", jpeg(1000, 1500) + ByteArray(40))   // a new file: another size
            assertFalse(ArtworkProblem.POSTER_SHAPE in rows().of("m")!!.problems)
            assertEquals(2, h.missing.headerReads)
        }
    }
}
