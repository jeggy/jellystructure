package dev.jellystructure.autofetch

import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-11819 (DEB-11810, FR-4.3, Acceptance 31) — *A title TMDB names exactly*: the matcher alone, then on a run of a `mapped` fetcher. Stand-in corpus only. */
class TitleMatchTest {
    private val h = Harness()

    @AfterTest
    fun tearDown() = h.close()

    private fun fact(season: Int, ep: Int, name: String) = TmdbEpisodeFact(season, ep, name, "2026-01-12")

    @Test
    fun `case and spacing and composition are ignored and nothing else`() {
        val facts = listOf(fact(1, 4, "The Stand-in Returns"), fact(1, 5, "Cafe\u0301"))
        assertEquals(SeasonEpisode(1, 4), TitleMatch.exact(" the  stand-in RETURNS ", facts))
        assertEquals(SeasonEpisode(1, 5), TitleMatch.exact("Caf\u00e9", facts))
        assertNull(TitleMatch.exact("The Stand-in Returns!", facts))
        assertNull(TitleMatch.exact(null, facts))
    }

    @Test
    fun `two episodes with one name match nothing`() {
        assertNull(TitleMatch.exact("Twin", listOf(fact(1, 1, "Twin"), fact(2, 3, "twin"))))
    }

    @Test
    fun `a placeholder name never counts but a year does`() {
        val facts = listOf(fact(1, 5, "Episode 5"), fact(1, 6, "Afsnit 3"), fact(1, 7, "Part 2"), fact(1, 8, "16"), fact(1, 9, "Stand-in Review 2026"))
        for (t in listOf("Episode 5", "Afsnit 3", "Part 2", "16")) assertNull(TitleMatch.exact(t, facts), t)
        assertEquals(SeasonEpisode(1, 9), TitleMatch.exact("Stand-in Review 2026", facts))
    }

    // ---- on a run -----------------------------------------------------------------------------------------------------------

    private val url = "https://varpid.example.fo/sendingar/royndin"
    private val fourth = "Royndin 2026 · 4. partur"

    private fun mappedFetcher(): Fetcher = runBlocking {
        val recipe = h.royndinRecipe.copy(numbering = NumberingSpec("mapped"), pattern = emptyList())
        val rows = (1..3).map { MapRow("/sendingar/royndin/$it", "Royndin 2026 · $it. partur", 1, it, "same part $it") }
        h.world.tmdbEps = (1..3).map { fact(1, it, "Name $it") }
        val f = (h.service.save(SaveRequest(url, 9000001, false, recipe, mapping = rows, accept = listOf("R1", "R2", "R3"))) as SaveResult.Saved).fetcher
        runBlocking { h.engine.run(f.id, RunTrigger.MANUAL) }
        h.site.royndinParts = listOf(1, 2, 3, 4)
        f
    }

    private fun run(f: Fetcher) = runBlocking { h.engine.run(f.id, RunTrigger.MANUAL)!! }

    @Test
    fun `a title tmdb names exactly is numbered and downloaded on the run`() {
        val f = mappedFetcher()
        h.world.tmdbEps = h.world.tmdbEps!! + fact(1, 4, " ROYNDIN 2026 ·  4. Partur ")
        val r = run(f)
        assertEquals(4, h.tools.downloads.size, r.lines.toString())
        assertTrue(r.lines.any { "$fourth: numbered S01E04 by its TMDB name" in it.text }, r.lines.toString())
    }

    @Test
    fun `every near miss waits`() {
        val f = mappedFetcher()
        val base = h.world.tmdbEps!!
        val cases = mapOf(
            "two episodes share it" to base + fact(1, 4, fourth) + fact(2, 1, fourth),
            "one character off" to base + fact(1, 4, "$fourth!"),
            "a taken number" to base + fact(1, 3, fourth),
            "a placeholder" to base + fact(1, 4, "Episode 4"),
            "tmdb unreachable" to null,
        )
        for ((why, eps) in cases) {
            h.world.tmdbEps = eps
            val r = run(f)
            assertEquals(3, h.tools.downloads.size, why)
            assertTrue(r.lines.any { "$fourth: waiting for a number" in it.text }, "$why: ${r.lines}")
        }
    }
}
