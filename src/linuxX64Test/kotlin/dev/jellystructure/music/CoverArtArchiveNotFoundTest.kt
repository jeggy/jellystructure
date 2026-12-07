package dev.jellystructure.music

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-7997 (FR-277-2a) — a 404 from the Cover Art Archive is "no images", so the Discogs lookup still runs; only a failure or a 5xx is "no answer". */
class CoverArtArchiveNotFoundTest {
    private val rel = "11111111-1111-1111-1111-111111111111"
    private val rg = "22222222-2222-2222-2222-222222222222"
    private val asked = mutableListOf<String>()

    private fun run(r: String?, g: String?, answers: Map<String, Pair<Int?, String?>>) = runBlocking {
        CoverArtArchive.images(r, g) { url -> asked += url; answers[url] ?: (null to null) }
    }

    @Test fun `404 on both the release and the release-group is an empty list - not no answer`() {
        val out = run(rel, rg, mapOf(
            "https://coverartarchive.org/release/$rel/" to (404 to null),
            "https://coverartarchive.org/release-group/$rg/" to (404 to null),
        ))
        assertEquals(emptyList(), out)
        assertEquals(2, asked.size)
    }

    @Test fun `404 on a lone release-group is an empty list`() {
        assertEquals(emptyList(), run(null, rg, mapOf("https://coverartarchive.org/release-group/$rg/" to (404 to null))))
    }

    @Test fun `a 5xx on the release-group is no answer`() {
        assertNull(run(null, rg, mapOf("https://coverartarchive.org/release-group/$rg/" to (503 to null))))
    }

    @Test fun `a failed request is no answer`() {
        assertNull(run(rel, rg, emptyMap()))
    }

    @Test fun `a 404 on the release falls back to the release-group's images`() {
        val body = """{"images":[{"image":"https://x/f.jpg","front":true,"types":["Front"],"approved":true,"thumbnails":{"500":"https://x/f500.jpg"}}]}"""
        val out = run(rel, rg, mapOf(
            "https://coverartarchive.org/release/$rel/" to (404 to null),
            "https://coverartarchive.org/release-group/$rg/" to (200 to body),
        ))
        assertNotNull(out)
        assertTrue(out.single().kind == "front")
    }
}
