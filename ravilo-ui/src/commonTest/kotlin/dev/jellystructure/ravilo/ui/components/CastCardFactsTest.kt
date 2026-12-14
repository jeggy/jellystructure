package dev.jellystructure.ravilo.ui.components

import dev.jellystructure.ravilo.ui.screens.PlayerEpisodeEntry
import dev.jellystructure.shared.tv.CastCardFacts
import dev.jellystructure.shared.tv.CastLoadData
import dev.jellystructure.shared.tv.SessionCard
import dev.jellystructure.shared.tv.SessionOwner
import dev.jellystructure.shared.tv.SessionTarget
import dev.jellystructure.shared.tv.SessionView
import dev.jellystructure.shared.tv.castCardOf
import dev.jellystructure.shared.tv.withFacts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-8622 (FR-2, FR-5) — what each road that starts a film or an episode puts on the LOAD, and so on the card. */
class CastCardFactsTest {
    private val server = "https://media.example.test"

    private fun entry(id: String, season: Int, number: Int?, still: String, seasonPoster: String? = null, air: String? = null) = PlayerEpisodeEntry(
        id = id, numberLabel = number?.toString(), title = "Episode $id", kicker = "S0${season}E0${number ?: 1}", durationLabel = "42m", progressPct = 0f, watched = false,
        stillUrls = listOf(still), seasonPosterUrl = seasonPoster, seasonNumber = season, episodeNumber = number, airDate = air,
    )

    private val season1 = listOf(
        entry("a", 1, 1, "/s/a", "/p/1", "2024-01-05"),
        entry("b", 1, 2, "/s/b", "/p/1", "2024-01-12"),
        entry("c", 2, 1, "/s/c", "/p/2", "2025-02-01"),
    )

    @Test fun `the episode list carries each entrys numbers and date and a season's poster once`() {
        val list = castEpisodes(season1, "/p/series")
        assertEquals(listOf(1 to 1, 1 to 2, 2 to 1), list.map { it.season!! to it.episode!! })
        assertEquals(listOf("2024-01-05", "2024-01-12", "2025-02-01"), list.map { it.airDate })
        assertEquals(listOf("/p/1", null, "/p/2"), list.map { it.posterUrl })
    }

    @Test fun `an entry with no season poster takes the series poster and a group has no episode number`() {
        val list = castEpisodes(listOf(entry("a", 1, null, "/s/a"), entry("b", 1, 3, "/s/b")), "/p/series")
        assertEquals(listOf("/p/series", null), list.map { it.posterUrl })
        assertNull(list[0].episode)
        assertEquals(1, list[0].season)
        assertEquals(emptyList(), castEpisodes(null))
    }

    @Test fun `a series Play names the series and the numbers and the poster R194 chose`() {
        val f = castFactsOf(season1[1], "Harbour Lights", "/p/series")
        val d = CastLoadData(serverUrl = server, code = "C", itemId = "b", title = "Second", kicker = "S01E02", artUrl = "/s/b").withFacts(f)
        val card = castCardOf(d)
        assertEquals(2, card.metadataType)
        assertEquals("Harbour Lights · S01E02", card.subtitle)
        assertEquals(2, card.episode)
        assertEquals("2024-01-12", card.originalAirdate)
        assertEquals(listOf("$server/s/b", "$server/p/1"), card.images)
        assertEquals("/p/series", castFactsOf(entry("x", 1, 1, "/s/x"), "S", "/p/series").posterUrl)
        assertEquals("/p/series", castFactsOf(null, "S", "/p/series").posterUrl)
    }

    @Test fun `Play there names the kicker and the picture it used to leave out`() {
        val d = CastLoadData(serverUrl = server, code = "C", itemId = "b", title = "Second", kicker = "S01E02", artUrl = "$server/s/b", sessionId = "sess")
            .withFacts(castFactsOf(season1[1], "Harbour Lights", null))
        val card = castCardOf(d)
        assertEquals("Harbour Lights · S01E02", card.subtitle)
        assertEquals(listOf("$server/s/b", "$server/p/1"), card.images)
        assertEquals("Second", card.title)
    }

    @Test fun `a film Play says its year and its poster`() {
        val d = CastLoadData(serverUrl = server, code = "C", itemId = "f", title = "A Film", artUrl = "/b/f").withFacts(CastCardFacts(year = 1999, posterUrl = "/p/f"))
        val card = castCardOf(d)
        assertEquals(1, card.metadataType)
        assertEquals("1999", card.subtitle)
        assertEquals(listOf("$server/b/f", "$server/p/f"), card.images)
    }

    @Test fun `blank parts are left out of a load`() {
        val d = CastLoadData(serverUrl = server, code = "C", itemId = "f", title = "A Film").withFacts(CastCardFacts(seriesName = " ", airDate = "", posterUrl = ""))
        assertNull(d.seriesName); assertNull(d.airDate); assertNull(d.posterUrl)
    }

    private fun session(card: SessionCard?, series: String?, title: String?) = SessionView(
        id = "s", revision = 1, owner = SessionOwner("u", "Anna"), kind = "episode", title = title, subtitle = "S01E08", seriesName = series, card = card,
        target = SessionTarget(kind = "cast", id = "cast:k", name = "Kitchen", icon = "cast"), state = "playing",
    )

    @Test fun `a move titles an episode by its own name and carries its parts`() {
        val v = session(SessionCard(episodeTitle = "The Pilot", season = 1, episode = 8, airDate = "2024-03-01", posterUrl = "/p/1"), "Harbour Lights", "Harbour Lights")
        assertEquals("The Pilot", castMoveTitleOf(v))
        val card = castCardOf(CastLoadData(serverUrl = server, code = "C", itemId = "e", title = castMoveTitleOf(v), kicker = v.subtitle, artUrl = "/s/e").withFacts(castFactsOfSession(v)))
        assertEquals("The Pilot", card.title)
        assertEquals("Harbour Lights · S01E08", card.subtitle)
        assertEquals(8, card.episode)
    }

    @Test fun `a move of a session from an older backend keeps its title`() {
        val v = session(null, null, "Harbour Lights")
        assertEquals("Harbour Lights", castMoveTitleOf(v))
        assertNull(castFactsOfSession(v).season)
    }
}
