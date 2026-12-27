package dev.jellystructure.server.routes

import dev.jellystructure.media.ArtworkAsset
import dev.jellystructure.media.assetFilePath
import dev.jellystructure.server.routes.ArtworkStudioHarness.Companion.jpeg
import dev.jellystructure.server.routes.ArtworkStudioHarness.Companion.png
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-10842 (DEB-10826; home-video spec A-1, A-2, amendment 2026-12-26) — a home video's picture is written only by the admin: an upload, the
 * studio's save or a restore, under a per-file name beside the video, locked with a `.manual` marker. The scan, `fetch_artwork` and the
 * artwork routes write nothing for it, and *Clear* takes away only a file that carries the marker.
 */
class HomeVideoPipelineTest {
    private val h = ArtworkStudioHarness("/tmp/jellystructure-test-10842-hv-${getpid()}")

    @BeforeTest fun setUp() = h.open()
    @AfterTest fun tearDown() = h.close()

    private fun withApp(block: suspend io.ktor.client.HttpClient.() -> Unit) = h.app(listOf(h.home())) { client -> client.block() }

    private fun folder() = SystemFileSystemHelper.names("${h.dir}/lib/Home").sorted()

    @Test fun `an upload with type poster writes the per-file poster and its marker and and a following scan leaves both in place`() = withApp {
        val home = h.store.resolve("home")!!
        val poster = "${h.dir}/lib/Home/Holiday-poster.jpg"
        assertEquals(poster, assetFilePath(home, "poster.jpg"))
        assertEquals(HttpStatusCode.OK, with(h) { upload("home", "poster", jpeg(1)) }.status)
        assertContentEquals(jpeg(1), h.read(poster))
        assertTrue(h.exists("$poster.manual"))
        assertEquals(listOf("Holiday-poster.jpg", "Holiday-poster.jpg.manual"), folder())

        // What a scan and the pipeline do for a home video: fetch_artwork, the incomplete check, the scan's own write of the item.
        val after = h.store.resolve("home")!!
        assertEquals(poster, assetFilePath(after, "poster.jpg"))
        h.artwork.fetch(after)
        assertFalse(h.artwork.isArtworkIncomplete(after), "FR-7: a home video is never incomplete")
        assertFalse(h.artwork.saveAsset(after, ArtworkAsset.POSTER, "/tmdb.jpg"), "FR-4: nothing downloads a home video's picture")
        h.store.addOrUpdate(after.copy(posterPath = null, lockedArtwork = emptyList()))
        assertContentEquals(jpeg(1), h.read(poster))
        assertTrue(h.exists("$poster.manual"))
        assertEquals(listOf("Holiday-poster.jpg", "Holiday-poster.jpg.manual"), folder())
    }

    @Test fun `the scan and fetch_artwork and the artwork routes write nothing for a home video`() = withApp {
        val home = h.store.resolve("home")!!
        h.artwork.fetch(home)
        assertEquals(HttpStatusCode.OK, post("/api/media/home/artwork").status, "the fetch route answers with what is there")
        assertEquals(HttpStatusCode.BadGateway, post("/api/media/home/artwork/candidates/save") {
            contentType(ContentType.Application.Json); setBody("""{"asset":"poster","source":"https://example.invalid/p.jpg"}""")
        }.status, "no Paste URL for a home video")
        assertEquals(emptyList(), folder())
        assertTrue(h.refreshes.isEmpty(), "nothing was written, so Jellyfin is not asked")
    }

    @Test fun `the studio saves and restores a home video's poster and backdrop and logo under per-file names`() = withApp {
        for ((target, file, bytes) in listOf(Triple("poster", "Holiday-poster.jpg", jpeg(1)), Triple("backdrop", "Holiday-fanart.jpg", jpeg(2)), Triple("clearlogo", "Holiday-clearlogo.png", png(3)))) {
            val r = with(h) { studio("home", target, bytes) }
            assertEquals(HttpStatusCode.OK, r.status, "$target ${r.bodyAsText()}")
            assertContentEquals(bytes, h.read("${h.dir}/lib/Home/$file"), target)
            assertTrue(h.exists("${h.dir}/lib/Home/$file.manual"), target)
        }
        assertTrue(ArtworkAsset.POSTER in h.store.resolve("home")!!.lockedArtwork)
        with(h) { studio("home", "poster", jpeg(9)) }
        val prev = h.vault.list("home", "poster").single()
        assertEquals(HttpStatusCode.OK, post("/api/media/home/artwork/history/poster/${prev.id}/restore").status)
        assertContentEquals(jpeg(1), h.read("${h.dir}/lib/Home/Holiday-poster.jpg"))
        assertTrue(h.exists("${h.dir}/lib/Home/Holiday-poster.jpg.manual"))
        // Nothing of the studio's is beside the video except the pictures and their markers.
        assertTrue(folder().all { it.endsWith(".jpg") || it.endsWith(".png") || it.endsWith(".manual") }, folder().toString())
    }

    @Test fun `Clear removes only a file that carries a manual marker`() = withApp {
        val poster = "${h.dir}/lib/Home/Holiday-poster.jpg"
        // A picture the admin did not make: Jellyfin's, or one put there by hand.
        dev.jellystructure.io.FileIo.writeBytes(kotlinx.io.files.Path(poster), jpeg(5))
        val refused = post("/api/media/home/artwork/poster/clear")
        assertEquals(HttpStatusCode.Conflict, refused.status, refused.bodyAsText())
        assertContentEquals(jpeg(5), h.read(poster))
        assertTrue(h.history.forItem("home").none { it.action == "artwork_clear" })
        assertTrue(h.refreshes.isEmpty())
        // The admin's own: it goes, with its marker, and is kept in Previous.
        with(h) { upload("home", "poster", jpeg(6)) }
        assertEquals(HttpStatusCode.OK, post("/api/media/home/artwork/poster/clear").status)
        assertFalse(h.exists(poster)); assertFalse(h.exists("$poster.manual"))
        assertEquals(2, h.vault.list("home", "poster").size, "the file the upload replaced and the one it wrote are both kept")
        assertNull(h.store.resolve("home")!!.posterPath)
        assertEquals(HttpStatusCode.OK, post("/api/media/home/artwork/poster/clear").status, "nothing on disk is a no-op, not a refusal")
    }

    @Test fun `Jellyfin is asked for the light item refresh and never ReplaceAllMetadata`() = withApp {
        with(h) { upload("home", "poster", jpeg(1)) }
        with(h) { studio("home", "backdrop", jpeg(2)) }
        val sent = h.calls.value
        assertEquals(2, sent.size, sent.toString())
        for (line in sent) {
            assertTrue(line.startsWith("POST /Items/jf-home/Refresh?"), line)
            // The same call every admin artwork write makes: it validates the item and re-reads its images. ReplaceAllMetadata would
            // replace what Jellyfin holds for the video, which FR-4 forbids.
            assertTrue("MetadataRefreshMode=ValidationOnly" in line && "ImageRefreshMode=ValidationOnly" in line, line)
            assertFalse("ReplaceAllMetadata" in line || "ReplaceAllImages" in line || "Recursive" in line, line)
        }
    }
}
