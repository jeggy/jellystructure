package dev.jellystructure.tv

import dev.jellystructure.media.NextEpisode
import dev.jellystructure.shared.tv.PlayItemEnvelope
import dev.jellystructure.shared.tv.RaviloWireJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/**
 * DEB-7879 (R370 FR-R370-11) — an episode push names its series (`series_id`) so the app can load it and keep binging;
 * a film push never carries the field. The frame is read back through the app's own envelope, so a name drifting on
 * either side fails here.
 */
class PlayItemSeriesIdTest {
    private fun frame(kind: String, seriesId: String?, next: NextEpisode? = null) = playItemFrame(
        jellyfinId = "item-1", kind = kind, title = "T", startPositionMs = 0L, sessionUserId = null, kicker = null,
        seriesName = if (kind == "episode") "Harbor Stories" else null, seriesId = seriesId, logoUrl = null, logoInk = null,
        segments = null, next = next, shuffled = false,
    )

    @Test fun `FR-R370-11 an episode push writes series_id next to series_name`() {
        val text = frame("episode", "series-9", NextEpisode("item-2", "Two", "S01E02"))
        assertEquals(true, text.contains(""""series_name":"Harbor Stories","series_id":"series-9""""))
        val env = RaviloWireJson.decodeFromString(PlayItemEnvelope.serializer(), text)
        assertEquals("series-9", env.seriesId)
        assertEquals("item-2", env.nextId)
    }

    @Test fun `FR-R370-11 a film push does not write series_id`() {
        val text = frame("movie", seriesId = null)
        assertFalse(text.contains("series_id"))
        assertNull(RaviloWireJson.decodeFromString(PlayItemEnvelope.serializer(), text).seriesId)
        // Even handed one, a film never carries it.
        assertFalse(frame("movie", "series-9").contains("series_id"))
    }

    @Test fun `FR-R370-11 an episode with no known series id writes none`() {
        assertFalse(frame("episode", seriesId = null).contains("series_id"))
    }

    @Test fun `DEB-10314 a film push writes year and an episode push or a film with none writes nothing`() {
        fun f(kind: String, year: Int?) = playItemFrame(
            jellyfinId = "item-1", kind = kind, title = "T", startPositionMs = 0L, sessionUserId = null, kicker = null,
            seriesName = null, seriesId = null, logoUrl = null, logoInk = null, segments = null, next = null, shuffled = false, year = year,
        )
        val text = f("movie", 2016)
        assertEquals(2016, RaviloWireJson.decodeFromString(PlayItemEnvelope.serializer(), text).year)
        assertFalse(f("movie", null).contains("\"year\""))
        assertFalse(f("episode", 2016).contains("\"year\""))
    }
}
