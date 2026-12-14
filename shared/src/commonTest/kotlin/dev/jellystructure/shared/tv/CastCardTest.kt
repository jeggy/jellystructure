package dev.jellystructure.shared.tv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-8622 (FR-1, FR-3, FR-4) — the card a film or an episode reports, built once for the receiver and both senders. */
class CastCardTest {
    private val server = "https://media.example.test"
    private val eps = listOf(
        CastEpisode(id = "e1", title = "Pilot", kicker = "S01E01", stillUrl = "/api/tv/image/e1?w=1280"),
        CastEpisode(id = "e2", title = "Second", kicker = "S01E02", stillUrl = "/api/tv/image/e2?w=1280"),
    )

    private fun load(vararg change: (CastLoadData) -> CastLoadData): CastLoadData =
        change.fold(CastLoadData(serverUrl = server, code = "C1", itemId = "e1", title = "Pilot", kicker = "S01E01", artUrl = "/api/tv/image/e1?w=1280", episodes = eps, currentIndex = 0)) { d, f -> f(d) }

    @Test
    fun anEpisodeIsATitleTheKickerAndAnAbsoluteStill() {
        val c = castCardOf(load())
        assertEquals(CAST_METADATA_MOVIE, c.metadataType)
        assertEquals("Pilot", c.title)
        assertEquals("S01E01", c.subtitle)
        assertEquals(listOf("$server/api/tv/image/e1?w=1280"), c.images)
    }

    @Test
    fun aFilmIsAMovieWithItsTitleKickerAndPicture() {
        val c = castCardOf(CastLoadData(serverUrl = "$server/", code = "C1", itemId = "f1", title = "A Film", kicker = "Drama", artUrl = "/api/tv/image/f1"))
        assertEquals(CastCard(CAST_METADATA_MOVIE, "A Film", "Drama", listOf("$server/api/tv/image/f1")), c)
    }

    @Test
    fun aRestreamReportsTheCardItReportedBefore() {
        val first = load()
        val restream = first.copy(code = "", positionMs = 61_000L, startOver = false)
        assertEquals(castCardOf(first), castCardOf(restream))
    }

    @Test
    fun theNextEpisodesCardIsItsOwnTitleAndStill() {
        // What the receiver's loadEpisode(+1) builds from the list: the entry's id, title, kicker and still, one index on.
        val e = eps[1]
        val next = load().copy(itemId = e.id, title = e.title, kicker = e.kicker, artUrl = e.stillUrl, currentIndex = 1, code = "")
        val c = castCardOf(next)
        assertEquals("Second", c.title)
        assertEquals("S01E02", c.subtitle)
        assertEquals(listOf("$server/api/tv/image/e2?w=1280"), c.images)
    }

    @Test
    fun theListEntrysStillWinsAndItsKickerFillsAMissingOne() {
        val c = castCardOf(load({ it.copy(kicker = null, artUrl = "/api/tv/image/series-backdrop") }))
        assertEquals("S01E01", c.subtitle)
        assertEquals(listOf("$server/api/tv/image/e1?w=1280"), c.images)
    }

    @Test
    fun anEpisodeWithNoStillKeepsThePreviousArt() {
        val noStill = eps.map { it.copy(stillUrl = null) }
        val c = castCardOf(load({ it.copy(episodes = noStill, artUrl = "/api/tv/image/previous") }))
        assertEquals(listOf("$server/api/tv/image/previous"), c.images)
    }

    @Test
    fun anAbsoluteUrlIsKeptAndAMissingOrBlankOneIsLeftOut() {
        assertEquals(listOf("https://cdn.example.test/p.jpg"), castCardOf(load({ it.copy(episodes = emptyList(), artUrl = "https://cdn.example.test/p.jpg") })).images)
        assertEquals(emptyList(), castCardOf(load({ it.copy(episodes = emptyList(), artUrl = null) })).images)
        assertEquals(emptyList(), castCardOf(load({ it.copy(episodes = emptyList(), artUrl = "  ") })).images)
        assertEquals("$server/x", castAbsoluteUrl("$server/", "x"))
        assertNull(castAbsoluteUrl(server, ""))
    }

    @Test
    fun noKickerMeansNoSubtitleNeverAnEmptyOne() {
        val c = castCardOf(load({ it.copy(kicker = "", episodes = emptyList()) }))
        assertNull(c.subtitle)
    }
}
