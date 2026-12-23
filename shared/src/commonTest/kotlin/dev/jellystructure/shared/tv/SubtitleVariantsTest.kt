package dev.jellystructure.shared.tv

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** DEB-10266 (DEB-9839, FR-21) — `subtitle_variants` on the wire, and what *Details* draws from it. */
class SubtitleVariantsTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val film = MovieDetail(
        card = MediaCard(id = "m", title = "Invented", year = null, genre = null, rating = null, posterUrl = null, backdropUrl = null),
        synopsis = null, runtime = 1, cast = emptyList(), related = emptyList(), subtitleLanguages = listOf("en", "da"),
        subtitleVariants = listOf(SubtitleVariant("en"), SubtitleVariant("en", sdh = true), SubtitleVariant("da")),
    )

    @Test fun anOlderServersDetailParsesWithNoVariantsAndDrawsTodaysList() {
        val old = JsonObject(json.parseToJsonElement(json.encodeToString(film)).jsonObject - "subtitle_variants")
        val d = json.decodeFromString<MovieDetail>(old.toString())
        assertEquals(emptyList(), d.subtitleVariants)
        assertEquals(listOf(SubtitleVariant("en"), SubtitleVariant("da")), subtitleEntriesOf(d.subtitleVariants, d.subtitleLanguages))
    }

    @Test fun theNewFieldRoundTripsAndWinsOverTheLanguageList() {
        val wire = json.parseToJsonElement(json.encodeToString(film)).jsonObject
        assertEquals(3, (wire["subtitle_variants"] as JsonArray).size)
        assertFalse("subtitleVariants" in wire)
        val d = json.decodeFromString<MovieDetail>(wire.toString())
        assertEquals(film.subtitleVariants, subtitleEntriesOf(d.subtitleVariants, d.subtitleLanguages))
    }
}
