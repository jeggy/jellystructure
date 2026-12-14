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
}
