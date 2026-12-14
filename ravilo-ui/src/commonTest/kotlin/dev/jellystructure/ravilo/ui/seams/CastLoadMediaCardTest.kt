package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.CastLoadData
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** DEB-8622 (FR-1, FR-3, FR-4) — the Mac, web and relay sender's film or episode card: the shared builder's, picture absolute. */
class CastLoadMediaCardTest {
    private fun metadata(d: CastLoadData): JsonObject = castLoadMedia(d).getValue("metadata").jsonObject

    @Test
    fun aFilmsCardIsAMovieWithAnAbsolutePicture() {
        val m = metadata(CastLoadData(serverUrl = "https://media.example.test/", code = "C", itemId = "f1", title = "A Film", kicker = "Drama", artUrl = "/api/tv/image/f1"))
        assertEquals(1, m.getValue("metadataType").jsonPrimitive.int)
        assertEquals("A Film", m.getValue("title").jsonPrimitive.content)
        assertEquals("Drama", m.getValue("subtitle").jsonPrimitive.content)
        assertEquals("https://media.example.test/api/tv/image/f1", m.getValue("images").jsonArray.single().jsonObject.getValue("url").jsonPrimitive.content)
    }

    @Test
    fun noPictureMeansNoImagesKeyNeverAnEmptyOne() {
        val m = metadata(CastLoadData(serverUrl = "https://media.example.test", code = "C", itemId = "f1", title = "A Film"))
        assertFalse("images" in m)
        assertFalse("subtitle" in m)
    }

    @Test
    fun anEpisodesCardIsATvShowNamingTheSeriesTheNumbersAndBothPictures() {
        val m = metadata(CastLoadData(
            serverUrl = "https://media.example.test", code = "C", itemId = "e8", title = "The Pilot", kicker = "S01E08", artUrl = "/api/tv/image/e8",
            seriesName = "Harbour Lights", season = 1, episode = 8, airDate = "2024-03-01", posterUrl = "/api/tv/image/s/season/1/poster",
        ))
        assertEquals(2, m.getValue("metadataType").jsonPrimitive.int)
        assertEquals("The Pilot", m.getValue("title").jsonPrimitive.content)
        assertEquals("Harbour Lights · S01E08", m.getValue("subtitle").jsonPrimitive.content)
        assertEquals("Harbour Lights", m.getValue("seriesTitle").jsonPrimitive.content)
        assertEquals(1, m.getValue("season").jsonPrimitive.int)
        assertEquals(8, m.getValue("episode").jsonPrimitive.int)
        assertEquals("2024-03-01", m.getValue("originalAirdate").jsonPrimitive.content)
        assertEquals(
            listOf("https://media.example.test/api/tv/image/e8", "https://media.example.test/api/tv/image/s/season/1/poster"),
            m.getValue("images").jsonArray.map { it.jsonObject.getValue("url").jsonPrimitive.content },
        )
    }

    @Test
    fun aFilmsCardSaysItsYearAndReleaseDate() {
        val m = metadata(CastLoadData(serverUrl = "https://media.example.test", code = "C", itemId = "f1", title = "A Film", year = 1999, airDate = "1999-05-14"))
        assertEquals(1, m.getValue("metadataType").jsonPrimitive.int)
        assertEquals("1999", m.getValue("subtitle").jsonPrimitive.content)
        assertEquals("1999-05-14", m.getValue("releaseDate").jsonPrimitive.content)
        assertFalse("seriesTitle" in m)
    }

    @Test
    fun anOlderSendersEpisodeKeepsItsKickerAndNamesNoSeries() {
        val m = metadata(CastLoadData(serverUrl = "https://media.example.test", code = "C", itemId = "e8", title = "Episode 8", kicker = "S01E08"))
        assertEquals(1, m.getValue("metadataType").jsonPrimitive.int)
        assertEquals("S01E08", m.getValue("subtitle").jsonPrimitive.content)
        assertFalse("seriesTitle" in m)
    }
}
