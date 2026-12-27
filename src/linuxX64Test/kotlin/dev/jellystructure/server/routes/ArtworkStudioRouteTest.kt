package dev.jellystructure.server.routes

import dev.jellystructure.media.ArtworkAsset
import dev.jellystructure.media.ArtworkPrevious
import dev.jellystructure.media.ArtworkVault
import dev.jellystructure.media.LibraryRootsRegistry
import dev.jellystructure.media.assetFilePath
import dev.jellystructure.server.routes.ArtworkStudioHarness.Companion.jpeg
import dev.jellystructure.server.routes.ArtworkStudioHarness.Companion.png
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-10842 (DEB-10826; studio FR-5, FR-14) — the studio's save, recipe and *Previous* routes, with the real `mediaRoutes` upload and clear
 * beside them against a fake Jellyfin: a studio save is the same write and lock as an upload, the recipe is kept and goes on *Clear*, history
 * keeps five per target and a restore puts the current file into history first.
 */
class ArtworkStudioRouteTest {
    private val h = ArtworkStudioHarness("/tmp/jellystructure-test-10842-${getpid()}")
    private val json = Json { ignoreUnknownKeys = true }
    private var savedRoots: List<String> = emptyList()

    @BeforeTest fun setUp() { h.open(); savedRoots = LibraryRootsRegistry.roots }
    @AfterTest fun tearDown() { LibraryRootsRegistry.roots = savedRoots; h.close() }

    private fun withApp(vararg items: dev.jellystructure.model.MediaItem, block: suspend io.ktor.client.HttpClient.() -> Unit) =
        h.app(items.toList()) { client -> client.block() }

    private fun previous(text: String): List<ArtworkPrevious> = json.decodeFromString(ListSerializer(ArtworkPrevious.serializer()), text)

    private suspend fun io.ktor.client.HttpClient.previous(id: String, target: String) = previous(get("/api/media/$id/artwork/history/$target").bodyAsText())

    @Test fun `a studio save writes the same file and marker and lock as an upload for each asset`() = withApp(h.film("up", "jf-up", "Up (2000)"), h.film("st", "jf-st", "St (2000)")) {
        val up = h.store.resolve("up")!!
        val st = h.store.resolve("st")!!
        for ((target, type, bytes) in listOf(Triple("poster", "poster", jpeg(1)), Triple("backdrop", "backdrop", jpeg(2)), Triple("clearlogo", "clearlogo", png(3)))) {
            assertEquals(HttpStatusCode.OK, with(h) { upload("up", type, bytes) }.status, target)
            assertEquals(HttpStatusCode.OK, with(h) { studio("st", target, bytes) }.status, target)
            val file = if (target == "poster") "poster.jpg" else if (target == "backdrop") "fanart.jpg" else "clearlogo.png"
            val a = assetFilePath(up, file)
            val b = assetFilePath(st, file)
            assertContentEquals(h.read(a), h.read(b), "$target: the same bytes")
            assertContentEquals(bytes, h.read(b), target)
            assertTrue(h.exists("$a.manual") && h.exists("$b.manual"), "$target: both carry the .manual marker")
        }
        val upItem = h.store.resolve("up")!!
        val stItem = h.store.resolve("st")!!
        assertEquals(upItem.lockedArtwork.sorted(), stItem.lockedArtwork.sorted())
        assertEquals(listOf(ArtworkAsset.BACKDROP, ArtworkAsset.CLEARLOGO, ArtworkAsset.POSTER), stItem.lockedArtwork.sorted())
        assertEquals("/tv/image/st/poster", stItem.posterPath)
        assertEquals("/tv/image/st/backdrop", stItem.backdropPath)
        // The same Jellyfin refresh after each: the light one, never ReplaceAllMetadata.
        val sent = h.refreshes
        assertEquals(3, sent.count { "/Items/jf-up/Refresh" in it }); assertEquals(3, sent.count { "/Items/jf-st/Refresh" in it })
        assertEquals(sent.filter { "jf-up" in it }.map { it.substringAfter('?') }, sent.filter { "jf-st" in it }.map { it.substringAfter('?') })
        assertTrue(sent.none { "ReplaceAllMetadata" in it })
    }

    @Test fun `a season poster is written and locked like a picked season poster`() = withApp(h.show(), h.film()) {
        val r = with(h) { studio("show", "season:1", jpeg(7)) }
        assertEquals(HttpStatusCode.OK, r.status, r.bodyAsText())
        val file = "${h.dir}/lib/Show (2020)/season01-poster.jpg"
        assertContentEquals(jpeg(7), h.read(file))
        assertTrue(h.exists("$file.manual"))
        assertTrue(h.artwork.isSeasonPosterManual(h.store.resolve("show")!!, 1))
        assertEquals(1, h.refreshes.count { "/Items/jf-show/Refresh" in it })
        // A season of a film is refused, and so is a season target the series has no folder for.
        assertEquals(HttpStatusCode.BadRequest, with(h) { studio("film", "season:1", jpeg(7)) }.status)
    }

    @Test fun `it stores the recipe with its source picture and Edit reopens it`() = withApp(h.film()) {
        val frame = post("/api/media/film/artwork/snapshots") { contentType(ContentType.Application.Json); setBody("""{"count":1}""") }
        val token = Regex(""""token":"([^"]+)"""").find(frame.bodyAsText())!!.groupValues[1]
        val recipe = """{"source":{"token":"$token"},"crop":{"x":0,"y":0},"layers":[{"text":"A"}]}"""
        assertEquals(HttpStatusCode.OK, with(h) { studio("film", "poster", jpeg(9), recipe) }.status)
        assertEquals(listOf("poster"), json.decodeFromString(ListSerializer(kotlinx.serialization.serializer<String>()), get("/api/media/film/artwork/recipes").bodyAsText()))
        val stored = h.vault.readRecipe("film", "poster")!!
        assertEquals(recipe, stored.recipe)
        assertEquals("snapshot", stored.source)
        assertContentEquals(ArtworkStudioHarness.JPEG_1, h.vault.recipeSource("film", "poster"), "the token's picture, copied")
        assertTrue(h.exists("${h.dir}/data/artwork-recipes/film/poster/source.jpg"))
        // The session's tokens went with the save (FR-2.7), so the copy is the only way back to the picture.
        assertEquals(HttpStatusCode.NotFound, get("/api/media/film/artwork/snapshots/$token").status)
        val again = get("/api/media/film/artwork/recipe/poster")
        assertEquals(HttpStatusCode.OK, again.status)
        val body = again.bodyAsText()
        assertTrue("\"layers\"" in body && "\"A\"" in body, body)
        val fresh = Regex(""""token":"([^"]+)"""").findAll(body).map { it.groupValues[1] }.toList().filter { it != token }
        assertTrue(fresh.isNotEmpty(), "the source comes back as a new token: $body")
        assertEquals(HttpStatusCode.OK, get("/api/media/film/artwork/snapshots/${fresh.first()}").status)
    }

    @Test fun `a studio save records artwork_made with the target and the source`() = withApp(h.film()) {
        val frame = post("/api/media/film/artwork/snapshots") { contentType(ContentType.Application.Json); setBody("""{"count":1,"at":125}""") }
        val token = Regex(""""token":"([^"]+)"""").find(frame.bodyAsText())!!.groupValues[1]
        with(h) { studio("film", "backdrop", jpeg(4), """{"source":{"token":"$token"}}""") }
        val made = h.history.forItem("film").single { it.action == "artwork_made" }
        assertEquals("target=backdrop source=snapshot at 2:05", made.detail)
        with(h) { studio("film", "poster", jpeg(5), """{"layers":[]}""") }
        assertEquals("target=poster source=none", h.history.forItem("film").first { it.action == "artwork_made" && "poster" in it.detail }.detail)
    }

    @Test fun `a following scan leaves the file and the marker and the lock in place`() = withApp(h.film()) {
        with(h) { studio("film", "poster", jpeg(11)) }
        val film = h.store.resolve("film")!!
        val path = assetFilePath(film, "poster.jpg")
        h.artwork.fetch(film)
        // The scan's own write of the item, with TMDB's poster path, may not take the locked one back.
        h.store.addOrUpdate(film.copy(posterPath = "/tmdb.jpg", lockedArtwork = emptyList()))
        assertContentEquals(jpeg(11), h.read(path))
        assertTrue(h.exists("$path.manual"))
        assertEquals("/tv/image/film/poster", h.store.resolve("film")!!.posterPath)
        assertTrue(ArtworkAsset.POSTER in h.store.resolve("film")!!.lockedArtwork)
    }

    @Test fun `Clear deletes the recipe and keeps the old file in Previous with its recipe`() = withApp(h.film()) {
        with(h) { studio("film", "poster", jpeg(21), """{"layers":[1]}""") }
        assertNotNull(h.vault.readRecipe("film", "poster"))
        assertEquals(HttpStatusCode.OK, post("/api/media/film/artwork/poster/clear").status)
        assertNull(h.vault.readRecipe("film", "poster"))
        assertFalse(h.exists(assetFilePath(h.film(), "poster.jpg")))
        val prev = previous("film", "poster").single()
        assertTrue(prev.manual && prev.hasRecipe && prev.ext == "jpg")
        assertEquals(listOf("artwork_clear"), h.history.forItem("film").map { it.action }.filter { it == "artwork_clear" })
    }

    @Test fun `history keeps five per target and the newest five are the ones kept`() = withApp(h.film()) {
        for (n in 1..8) assertEquals(HttpStatusCode.OK, with(h) { studio("film", "poster", jpeg(n)) }.status)
        // Eight saves replaced seven files: the five newest of those are the previous ones.
        val list = previous("film", "poster")
        assertEquals(5, list.size)
        assertEquals(list.map { it.at }.sortedDescending(), list.map { it.at }, "newest first")
        val pictures = list.map { get("/api/media/film/artwork/history/poster/${it.id}").bodyAsBytes() }
        assertEquals((7 downTo 3).map { jpeg(it).toList() }, pictures.map { it.toList() })
        assertEquals(5, SystemFileSystemHelper.count("${h.dir}/data/artwork-history/film/poster", ".jpg") { !it.endsWith(".source.jpg") }, "no sixth file is left on disk")
        // Another target has its own five.
        with(h) { studio("film", "backdrop", jpeg(1)) }; with(h) { studio("film", "backdrop", jpeg(2)) }
        assertEquals(1, previous("film", "backdrop").size)
    }

    @Test fun `a restore writes the chosen file back locked and and the current file goes into history so it can be undone`() = withApp(h.film()) {
        with(h) { studio("film", "poster", jpeg(1), """{"layers":["one"]}""") }
        with(h) { studio("film", "poster", jpeg(2), """{"layers":["two"]}""") }
        val path = assetFilePath(h.film(), "poster.jpg")
        val one = previous("film", "poster").single()
        // Take the lock off, to see that a restore puts it back.
        h.store.updateOne(h.store.resolve("film")!!.let { it.copy(lockedArtwork = it.lockedArtwork - ArtworkAsset.POSTER) }, respectArtworkLock = false)
        val r = post("/api/media/film/artwork/history/poster/${one.id}/restore")
        assertEquals(HttpStatusCode.OK, r.status, r.bodyAsText())
        assertContentEquals(jpeg(1), h.read(path))
        assertTrue(h.exists("$path.manual"))
        assertTrue(ArtworkAsset.POSTER in h.store.resolve("film")!!.lockedArtwork)
        assertTrue("one" in h.vault.readRecipe("film", "poster")!!.recipe, "the restored picture's own recipe comes back")
        // The one restored is now current; the picture it replaced is the previous one.
        val after = previous("film", "poster").single()
        assertContentEquals(jpeg(2), get("/api/media/film/artwork/history/poster/${after.id}").bodyAsBytes())
        assertTrue(after.hasRecipe)
        // Undo: restoring that brings picture 2 back.
        assertEquals(HttpStatusCode.OK, post("/api/media/film/artwork/history/poster/${after.id}/restore").status)
        assertContentEquals(jpeg(2), h.read(path))
        assertContentEquals(jpeg(1), get("/api/media/film/artwork/history/poster/${previous("film", "poster").single().id}").bodyAsBytes())
        assertEquals(HttpStatusCode.NotFound, post("/api/media/film/artwork/history/poster/12345/restore").status)
    }

    @Test fun `a restore with five kept still works and loses only the oldest`() = withApp(h.film()) {
        for (n in 1..7) with(h) { studio("film", "poster", jpeg(n)) }
        val kept = previous("film", "poster")
        assertEquals(5, kept.size)
        val oldest = kept.last()   // picture 2
        assertEquals(HttpStatusCode.OK, post("/api/media/film/artwork/history/poster/${oldest.id}/restore").status)
        assertContentEquals(jpeg(2), h.read(assetFilePath(h.film(), "poster.jpg")))
        val now = previous("film", "poster")
        assertEquals(5, now.size)
        assertTrue(now.none { it.id == oldest.id }, "the restored entry is current, not also listed")
        assertContentEquals(jpeg(7), get("/api/media/film/artwork/history/poster/${now.first().id}").bodyAsBytes(), "the file it replaced is the newest previous")
    }

    @Test fun `an upload and Clear keep what they replace and and an upload drops the recipe it no longer matches`() = withApp(h.film()) {
        with(h) { studio("film", "backdrop", jpeg(1), """{"layers":[]}""") }
        assertEquals(HttpStatusCode.OK, with(h) { upload("film", "fanart", jpeg(2)) }.status)
        assertNull(h.vault.readRecipe("film", "backdrop"), "the upload is not what the recipe made")
        val prev = previous("film", "backdrop").single()
        assertTrue(prev.hasRecipe, "…but the old file kept its own")
        assertEquals(HttpStatusCode.OK, post("/api/media/film/artwork/backdrop/clear").status)
        assertEquals(2, previous("film", "backdrop").size)
    }

    @Test fun `a write that puts its own file keeps the old one only when it succeeded`() = withApp(h.film()) {
        with(h) { studio("film", "poster", jpeg(1)) }
        val film = h.store.resolve("film")!!
        val path = assetFilePath(film, "poster.jpg")
        assertFalse(h.writes.replacing(film, "poster") { false })
        assertEquals(0, previous("film", "poster").size, "a failed download changed nothing, so nothing was kept")
        assertTrue(h.writes.replacing(film, "poster") { h.artwork.writeFileAtomically(path, jpeg(2)); true })
        assertContentEquals(jpeg(1), get("/api/media/film/artwork/history/poster/${previous("film", "poster").single().id}").bodyAsBytes())
    }

    @Test fun `a film loose in a library root gets Jellyfin's per-file name and and a series folder that is a root refuses a folder-named image`() =
        withApp(h.film("loose").let { it.copy(path = "${h.dir}/lib/Loose (1999).mkv") }, h.show()) {
            LibraryRootsRegistry.roots = listOf("${h.dir}/lib", "${h.dir}/lib/Show (2020)")
            val ok = with(h) { studio("loose", "poster", jpeg(1)) }
            assertEquals(HttpStatusCode.OK, ok.status, ok.bodyAsText())
            assertTrue(h.exists("${h.dir}/lib/Loose (1999)-poster.jpg"))
            assertFalse(h.exists("${h.dir}/lib/poster.jpg"))
            // Phase 316 (FR-316-2): the upload and the studio refuse the same way, and write and keep nothing.
            val studio = with(h) { studio("show", "poster", jpeg(1)) }
            val upload = with(h) { upload("show", "poster", jpeg(1)) }
            assertEquals(HttpStatusCode.Conflict, studio.status)
            assertEquals(HttpStatusCode.Conflict, upload.status)
            assertEquals(upload.bodyAsText(), studio.bodyAsText())
            assertFalse(h.exists("${h.dir}/lib/Show (2020)/poster.jpg"))
            assertEquals(0, h.refreshes.count { "jf-show" in it })
            assertNull(h.vault.readRecipe("show", "poster"))
        }

    @Test fun `what is not a studio picture is refused`() = withApp(h.film()) {
        assertEquals(HttpStatusCode.BadRequest, with(h) { studio("film", "avatar", jpeg(1)) }.status)
        assertEquals(HttpStatusCode.BadRequest, with(h) { studio("film", "poster", png(1)) }.status, "a poster is a JPEG")
        assertEquals(HttpStatusCode.BadRequest, with(h) { studio("film", "clearlogo", jpeg(1)) }.status, "a logo is a PNG")
        assertEquals(HttpStatusCode.BadRequest, with(h) { studio("film", "poster", jpeg(1), "[1]") }.status, "a recipe is an object")
        assertEquals(HttpStatusCode.BadRequest, with(h) { studio("film", "poster", jpeg(1), "not json") }.status)
        assertEquals(HttpStatusCode.NotFound, with(h) { studio("nope", "poster", jpeg(1)) }.status)
        assertFalse(h.exists(assetFilePath(h.film(), "poster.jpg")))
        assertTrue(h.refreshes.isEmpty())
    }

    @Test fun `an item that leaves the library loses its recipes and history`() = withApp(h.film()) {
        with(h) { studio("film", "poster", jpeg(1)) }; with(h) { studio("film", "poster", jpeg(2)) }
        assertTrue(h.exists("${h.dir}/data/artwork-recipes/film") && h.exists("${h.dir}/data/artwork-history/film"))
        h.vault.purge("film")
        assertFalse(h.exists("${h.dir}/data/artwork-recipes/film") || h.exists("${h.dir}/data/artwork-history/film"))
        assertEquals(emptyList(), h.vault.listAll("film").keys.toList())
    }

    @Test fun `nothing is kept under the media folder`() = withApp(h.film()) {
        for (n in 1..3) with(h) { studio("film", "poster", jpeg(n), """{"layers":[]}""") }
        val names = SystemFileSystemHelper.names("${h.dir}/lib/Film (2000)")
        assertTrue(names.none { "history" in it || "recipe" in it || it.endsWith(".source.jpg") || it.endsWith(".meta.json") }, names.toString())
    }

    @Test fun `entries of the same millisecond do not overwrite each other`() {
        val vault = ArtworkVault("${h.dir}/data2") { 1_000L }
        val file = "${h.dir}/lib/x.jpg"
        for (n in 1..3) {
            dev.jellystructure.io.FileIo.writeBytes(kotlinx.io.files.Path(file), jpeg(n))
            vault.commit(vault.capture("i", "poster", file, true)!!)
        }
        assertEquals(3, vault.list("i", "poster").size)
        assertEquals(3, vault.list("i", "poster").map { it.id }.toSet().size)
    }
}

/** Small file-system reads for the tests above. */
internal object SystemFileSystemHelper {
    fun mkdir(path: String) = kotlinx.io.files.SystemFileSystem.createDirectories(kotlinx.io.files.Path(path))
    fun names(dir: String): List<String> = kotlinx.io.files.SystemFileSystem.list(kotlinx.io.files.Path(dir)).map { it.name }
    fun count(dir: String, suffix: String, accept: (String) -> Boolean): Int = names(dir).count { it.endsWith(suffix) && accept(it) }
}
