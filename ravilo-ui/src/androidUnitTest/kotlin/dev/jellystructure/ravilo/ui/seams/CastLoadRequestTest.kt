package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.CAST_MESSAGE_BUDGET_BYTES
import dev.jellystructure.shared.tv.CastCommand
import dev.jellystructure.shared.tv.CastLoadData
import dev.jellystructure.shared.tv.CastTrackItem
import dev.jellystructure.shared.tv.RaviloWireJsonWithDefaults
import dev.jellystructure.shared.tv.castLoadPlan
import dev.jellystructure.shared.tv.castWireBytes
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** R359 (FR-R359-1/2) — the phone's LOAD, as the Cast SDK writes it (`MediaLoadRequestData.toJson`), at any queue length. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CastLoadRequestTest {
    private val json = RaviloWireJsonWithDefaults

    private fun songs(n: Int, long: Boolean) = List(n) { i ->
        CastTrackItem(
            id = (i * 2654435761L).toString(16).padStart(32, '0').takeLast(32),
            title = if (long) "Ein sehr langer Liedtitel – Live at the Harbour (Remastered) · ".repeat(5) + i else "Song $i",
            artist = "Harbour Lights", album = "Tide Tables 1999–2012 (Deluxe Anniversary Box Set)", albumArtist = "Harbour Lights", year = 2011,
            coverUrl = "/api/tv/music/albums/${(i / 12).toString(16).padStart(32, '0')}/cover?v=1727890000", durationMs = 215_000L,
        )
    }

    private fun data(tracks: List<CastTrackItem>, cur: Int) = CastLoadData(
        serverUrl = "https://media.example.org", code = "ABC123", itemId = tracks[cur].id, title = tracks[cur].title,
        tracks = tracks, currentIndex = cur, positionMs = 30_000L,
    )

    @Test
    fun everyLoadAndPartFits() {
        for (n in listOf(1, 30, 487, 5_000)) for (long in listOf(false, true)) {
            val plan = castLoadPlan(data(songs(n, long), n / 2), "q", json)
            val load = castWireBytes(castLoadRequest(plan.load).toJson().toString())
            assertTrue(load <= CAST_MESSAGE_BUDGET_BYTES, "$n songs: LOAD $load B")
            if (n == 487 && !long) {
                // Before R359: the whole queue in the media's customData, and the same again as the request's.
                val whole = data(songs(n, long), n / 2)
                val before = castWireBytes(castLoadRequest(whole).toJson().toString()) + castWireBytes(json.encodeToString(CastLoadData.serializer(), whole))
                println("R359 (Android): 487 songs — LOAD before ${before / 1024} KB; after ${load / 1024} KB + ${plan.parts.size} parts")
            }
            plan.parts.forEach { p ->
                val bytes = castWireBytes(json.encodeToString(CastCommand.serializer(), p))
                assertTrue(bytes <= CAST_MESSAGE_BUDGET_BYTES, "$n songs: part $bytes B")
            }
        }
    }

    @Test
    fun theLoadCarriesCastLoadDataOnceAsTheMedias() {
        val req = castLoadRequest(castLoadPlan(data(songs(26, long = false), 3), "q", json).load).toJson()
        assertFalse(req.has("customData") && !req.isNull("customData"), "the request carries none (FR-R359-2)")
        val custom = req.getJSONObject("media").getJSONObject("customData")
        assertEquals(26, custom.getJSONArray("tracks").length())
        assertEquals("q", custom.getString("queue_id"))
    }

    // DEB-8622 (FR-2, FR-3, FR-4) — the card of a film or an episode, as the Cast SDK writes it.
    @Test
    fun anEpisodeLoadsAsATvShowWithItsSeriesNumbersAirDateAndPictures() {
        val d = CastLoadData(
            serverUrl = "https://media.example.org", code = "C", itemId = "e8", title = "The Pilot", kicker = "S01E08", artUrl = "/api/tv/image/e8",
            seriesName = "Harbour Lights", season = 1, episode = 8, airDate = "2024-03-01", posterUrl = "/api/tv/image/s/season/1/poster",
        )
        val meta = castLoadRequest(d).toJson().getJSONObject("media").getJSONObject("metadata")
        assertEquals(2, meta.getInt("metadataType"))
        assertEquals("The Pilot", meta.getString("title"))
        // The SDK writes no `subtitle` for a TV_SHOW (its record has the series, season and episode instead); the receiver reports the
        // full card, subtitle included, from its own intercept (DEB-8622 FR-1), and the builder's line is asserted in CastCardTest.
        assertEquals("Harbour Lights", meta.getString("seriesTitle"))
        assertEquals(1, meta.getInt("season"))
        assertEquals(8, meta.getInt("episode"))
        assertTrue(Regex("2024-?03-?01").containsMatchIn(meta.getString("originalAirdate")), meta.getString("originalAirdate"))   // the SDK's own date spelling
        val images = meta.getJSONArray("images")
        assertEquals("https://media.example.org/api/tv/image/e8", images.getJSONObject(0).getString("url"))
        assertEquals("https://media.example.org/api/tv/image/s/season/1/poster", images.getJSONObject(1).getString("url"))
    }

    @Test
    fun aFilmLoadsAsAMovieWithItsYearAndReleaseDate() {
        val d = CastLoadData(serverUrl = "https://media.example.org", code = "C", itemId = "f1", title = "A Film", year = 1999, airDate = "1999-05-14")
        val meta = castLoadRequest(d).toJson().getJSONObject("media").getJSONObject("metadata")
        assertEquals(1, meta.getInt("metadataType"))
        assertEquals("1999", meta.getString("subtitle"))
        assertTrue(Regex("1999-?05-?14").containsMatchIn(meta.getString("releaseDate")), meta.getString("releaseDate"))
        assertFalse(meta.has("seriesTitle"))
    }

    @Test
    fun anIsoDateIsUtcMidnightAndAnythingElseIsNone() {
        val c = castCalendarOf("2024-03-01T20:00:00Z")!!
        assertEquals(2024, c.get(java.util.Calendar.YEAR)); assertEquals(2, c.get(java.util.Calendar.MONTH)); assertEquals(1, c.get(java.util.Calendar.DAY_OF_MONTH))
        assertEquals(null, castCalendarOf("March"))
    }
}
