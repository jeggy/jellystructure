package dev.jellystructure.tv

import dev.jellystructure.shared.tv.SessionCard
import dev.jellystructure.shared.tv.castCardOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-8622 (FR-5) — the LOAD a relayed launch carries names the episode, not only its series. */
class RelayLoadCardTest {
    private val server = "https://media.example.test"

    private val episode = SessionItem(
        "ep-8", "Harbour Lights", "S01E08", "/api/tv/image/s1/still/ep8.jpg", seriesName = "Harbour Lights",
        card = SessionCard(episodeTitle = "The Pilot", season = 1, episode = 8, airDate = "2024-03-01", posterUrl = "/api/tv/image/s1/poster"),
    )

    private fun relay(cur: SessionItem) = relayLoadOf(server, "C1", cur, "Kitchen", emptyList(), -1, 5_000L, "off", false, "sess-1")

    @Test fun `a relayed episode is titled by its own name and carries the series and the numbers and the date and the poster`() {
        val load = relay(episode)
        assertEquals("The Pilot", load.title)
        assertEquals("S01E08", load.kicker)
        assertEquals("Harbour Lights", load.seriesName)
        assertEquals(1, load.season)
        assertEquals(8, load.episode)
        assertEquals("2024-03-01", load.airDate)
        assertEquals("/api/tv/image/s1/poster", load.posterUrl)
        assertEquals("$server/api/tv/image/s1/still/ep8.jpg", load.artUrl)
        val card = castCardOf(load)
        assertEquals(2, card.metadataType)
        assertEquals("Harbour Lights · S01E08", card.subtitle)
        assertEquals(listOf("$server/api/tv/image/s1/still/ep8.jpg", "$server/api/tv/image/s1/poster"), card.images)
    }

    @Test fun `a relayed film carries its year and release date and no series`() {
        val film = SessionItem("f1", "A Film", null, "/api/tv/image/f1/backdrop", card = SessionCard(year = 1999, airDate = "1999-05-14", posterUrl = "/api/tv/image/f1/poster"))
        val load = relay(film)
        assertEquals("A Film", load.title)
        assertNull(load.seriesName)
        assertEquals(1999, load.year)
        val card = castCardOf(load)
        assertEquals(1, card.metadataType)
        assertEquals("1999", card.subtitle)
        assertEquals("1999-05-14", card.releaseDate)
    }

    @Test fun `a row stored before the card existed relays as it did`() {
        val old = SessionItem("ep-8", "Harbour Lights", "S01E08", "/art", seriesName = "Harbour Lights")
        val load = relay(old)
        assertEquals("Harbour Lights", load.title)
        assertEquals("S01E08", load.kicker)
        assertNull(load.season)
        assertNull(load.posterUrl)
    }

    @Test fun `the session view hands the card only to a viewer who may see the session`() {
        val rec = SessionRec(
            id = "s1", ownerUserId = "u-anna", ownerName = "Anna", targetKind = "cast", targetId = "cast:k", targetName = "Kitchen",
            lane = "video", kind = SessionKind.EPISODE, itemId = "ep-8", bookId = null, queue = listOf(episode), queueIndex = 0,
            positionMs = 0, positionAt = 0, state = SessionState.PLAYING, options = SessionOptions(), revision = 1,
            startedByDeviceId = "pixel", jellyfinPlaySessionId = null, offline = false, endReason = null, endedBy = null,
            createdAt = 0, updatedAt = 0, endedAt = null,
        )
        val none: (SessionRec) -> List<Pair<String, Long>> = { emptyList() }
        assertEquals("The Pilot", toView(rec, mine = true, here = false, controllable = true, visible = true, bookParts = none).card?.episodeTitle)
        assertNull(toView(rec, mine = false, here = false, controllable = false, visible = false, bookParts = none).card)
    }
}
