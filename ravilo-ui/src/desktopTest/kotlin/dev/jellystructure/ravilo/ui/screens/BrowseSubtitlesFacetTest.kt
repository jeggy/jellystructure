package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.shared.tv.BrowseCard
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-8863 (DEB-8848, FR-2, FR-5) — the *Subtitles* facet: counted, ordered, matched by canonical language, placed after *Audio*. Stand-in cards only. */
class BrowseSubtitlesFacetTest {
    private fun store() = SeededBrowseStore(TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:1", { "token" }, platform = "tv"),
        seedQuery = null, seedMediaKind = "MOVIE", continueWatching = false)

    private fun card(i: Int, subs: List<String> = emptyList(), audio: List<String> = emptyList()) = BrowseCard(
        card = MediaCard(id = "m$i", kind = MediaKind.MOVIE, title = "Stand-in $i", year = 2000 + i, genre = null,
            rating = null, posterUrl = null, backdropUrl = null),
        audioLanguages = audio, subtitleLanguages = subs,
    )

    private val cards = listOf(
        card(1, subs = listOf("da", "en"), audio = listOf("en")),
        card(2, subs = listOf("dan"), audio = listOf("da")),
        card(3, subs = listOf("fr"), audio = listOf("en")),
        card(4, subs = listOf("eng", "da"), audio = listOf("en")),
        card(5),
    )

    private fun ids(s: SeededBrowseStore) = cards.filter { s.matches(it, null) }.map { it.card.id }

    @Test fun `values are counted and ordered by count, highest first`() {
        val values = store().valuesFor(cards, BrowseFacetKey.SUBTITLES)
        assertEquals(listOf("da" to 3, "en" to 2, "fr" to 1), values.map { it.value to it.count })
    }

    @Test fun `da and dan are one value`() {
        val values = store().valuesFor(cards, BrowseFacetKey.SUBTITLES)
        assertEquals(1, values.count { it.value == "da" })
        assertTrue(values.none { it.value == "dan" || it.value == "eng" })
        val s = store()
        s.subtitles = setOf("da")
        assertEquals(listOf("m1", "m2", "m4"), ids(s))
    }

    @Test fun `two selected values give their union`() {
        val s = store()
        s.subtitles = setOf("fr", "en")
        assertEquals(listOf("m1", "m3", "m4"), ids(s))
    }

    @Test fun `combined with Audio the result is the intersection`() {
        val s = store()
        s.subtitles = setOf("da")
        s.audio = setOf("en")
        assertEquals(listOf("m1", "m4"), ids(s))
    }

    @Test fun `Reset clears the selection and the facet counts as an active filter`() {
        val s = store()
        s.subtitles = setOf("fr")
        assertTrue(s.hasActiveFilters)
        s.resetFilters()
        assertTrue(s.subtitles.isEmpty() && !s.hasActiveFilters)
    }

    @Test fun `the facet is absent when every card's list is empty`() {
        assertTrue(BrowseFacetKey.SUBTITLES !in browseFacetKeys(listOf(card(1), card(2)), showTypeFacet = true))
    }

    @Test fun `the facet comes directly after Audio`() {
        val keys = browseFacetKeys(cards, showTypeFacet = true)
        assertEquals(keys.indexOf(BrowseFacetKey.AUDIO) + 1, keys.indexOf(BrowseFacetKey.SUBTITLES))
    }
}
