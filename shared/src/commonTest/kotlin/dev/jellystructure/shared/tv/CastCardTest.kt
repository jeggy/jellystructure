package dev.jellystructure.shared.tv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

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

    // ── DEB-8622 (FR-2, FR-3, FR-4, FR-5) — slice 2: the series, the numbers, the year and the poster ──

    private fun episode(vararg change: (CastLoadData) -> CastLoadData): CastLoadData =
        load({ it.copy(title = "The Pilot", kicker = "S01E08", seriesName = "Harbour Lights", season = 1, episode = 8, airDate = "2024-03-01", posterUrl = "/api/tv/image/s1/season/1/poster", episodes = emptyList(), currentIndex = -1) }, *change)

    @Test
    fun anEpisodeWithEveryPartIsATvShowNamingTheSeriesAndTheNumbers() {
        val c = castCardOf(episode())
        assertEquals(CAST_METADATA_TV_SHOW, c.metadataType)
        assertEquals("The Pilot", c.title)
        assertEquals("Harbour Lights · S01E08", c.subtitle)
        assertEquals("Harbour Lights", c.seriesTitle)
        assertEquals(1, c.season)
        assertEquals(8, c.episode)
        assertEquals("2024-03-01", c.originalAirdate)
        assertNull(c.releaseDate)
        assertEquals(listOf("$server/api/tv/image/e1?w=1280", "$server/api/tv/image/s1/season/1/poster"), c.images)
    }

    @Test
    fun aMissingPartIsLeftOutNeverAnEmptyOne() {
        val noDate = castCardOf(episode({ it.copy(airDate = "") }))
        assertNull(noDate.originalAirdate)
        val noNumbers = castCardOf(episode({ it.copy(season = null, episode = null) }))
        assertEquals(CAST_METADATA_TV_SHOW, noNumbers.metadataType)
        assertEquals("Harbour Lights · S01E08", noNumbers.subtitle)   // the sender's kicker stands in for the code
        assertNull(noNumbers.season)
        assertNull(noNumbers.episode)
        val onlyEpisode = castCardOf(episode({ it.copy(season = null) }))
        assertNull(onlyEpisode.season)
        assertEquals(8, onlyEpisode.episode)
        val noKickerNoNumbers = castCardOf(episode({ it.copy(season = null, episode = null, kicker = null) }))
        assertEquals("Harbour Lights", noKickerNoNumbers.subtitle)
        val noPoster = castCardOf(episode({ it.copy(posterUrl = null) }))
        assertEquals(listOf("$server/api/tv/image/e1?w=1280"), noPoster.images)
        val noStill = castCardOf(episode({ it.copy(artUrl = null) }))
        assertEquals(listOf("$server/api/tv/image/s1/season/1/poster"), noStill.images)
    }

    @Test
    fun anEpisodeWithNoSeriesIsTodaysCardTheSendersKickerAndMovie() {
        val c = castCardOf(episode({ it.copy(seriesName = null, season = null, episode = null, airDate = null, posterUrl = null) }))
        assertEquals(CAST_METADATA_MOVIE, c.metadataType)
        assertEquals("S01E08", c.subtitle)
        assertNull(c.seriesTitle)
        // Both numbers but no series: still an episode, the sender's kicker as its line.
        val numbered = castCardOf(episode({ it.copy(seriesName = null) }))
        assertEquals(CAST_METADATA_TV_SHOW, numbered.metadataType)
        assertEquals("S01E08", numbered.subtitle)
    }

    @Test
    fun theNextEpisodesNumbersDateAndPosterComeFromItsListEntry() {
        val list = listOf(
            CastEpisode(id = "e1", title = "Pilot", season = 1, episode = 8, airDate = "2024-03-01", posterUrl = "/api/tv/image/s1/season/1/poster", stillUrl = "/api/tv/image/e1?w=1280"),
            CastEpisode(id = "e2", title = "Second", season = 1, episode = 9, airDate = "2024-03-08", stillUrl = "/api/tv/image/e2?w=1280"),
            CastEpisode(id = "e3", title = "Opener", season = 2, episode = 1, airDate = "2025-01-10", posterUrl = "/api/tv/image/s1/season/2/poster"),
        )
        val base = episode({ it.copy(episodes = list, currentIndex = 0) })
        val second = castCardOf(base.copy(itemId = "e2", title = "Second", kicker = "S01E09", currentIndex = 1, season = null, episode = null, airDate = null))
        assertEquals("Harbour Lights · S01E09", second.subtitle)
        assertEquals(9, second.episode)
        assertEquals("2024-03-08", second.originalAirdate)
        assertEquals(listOf("$server/api/tv/image/e2?w=1280", "$server/api/tv/image/s1/season/1/poster"), second.images)   // the season's poster, written once
        val third = castCardOf(base.copy(itemId = "e3", title = "Opener", kicker = "S02E01", currentIndex = 2, artUrl = null))
        assertEquals("Harbour Lights · S02E01", third.subtitle)
        assertEquals(listOf("$server/api/tv/image/s1/season/2/poster"), third.images)
    }

    @Test
    fun aFilmSaysItsYearAndKeepsTheKickerOnlyWhenTheYearIsUnknown() {
        val film = CastLoadData(serverUrl = server, code = "C1", itemId = "f1", title = "A Film", artUrl = "/api/tv/image/f1/backdrop", posterUrl = "/api/tv/image/f1/poster", year = 1999, airDate = "1999-05-14")
        val c = castCardOf(film)
        assertEquals(CAST_METADATA_MOVIE, c.metadataType)
        assertEquals("1999", c.subtitle)
        assertEquals("1999-05-14", c.releaseDate)
        assertNull(c.originalAirdate)
        assertEquals(listOf("$server/api/tv/image/f1/backdrop", "$server/api/tv/image/f1/poster"), c.images)
        val noYear = castCardOf(film.copy(year = null, airDate = null, kicker = "Drama", posterUrl = null))
        assertEquals("Drama", noYear.subtitle)
        assertNull(noYear.releaseDate)
        assertEquals(listOf("$server/api/tv/image/f1/backdrop"), noYear.images)
        assertNull(castCardOf(film.copy(year = null, kicker = null)).subtitle)
    }

    @Test
    fun aRestreamOfAnEpisodeReportsExactlyTheSameTvShow() {
        val first = episode()
        assertEquals(castCardOf(first), castCardOf(first.copy(code = "", positionMs = 61_000L, startOver = false)))
    }

    @Test
    fun theEpisodePosterIsTheNearestEarlierEntrysThenTheLoads() {
        val l = listOf(CastEpisode("a", "A", posterUrl = "/p1"), CastEpisode("b", "B"), CastEpisode("c", "C", posterUrl = "/p2"), CastEpisode("d", "D"))
        assertEquals("/p1", castEpisodePoster(l, 1))
        assertEquals("/p2", castEpisodePoster(l, 3))
        assertEquals("/own", castEpisodePoster(listOf(CastEpisode("a", "A")), 0, "/own"))
        assertNull(castEpisodePoster(emptyList(), 0))
        assertEquals("/p1", castEpisodePoster(l, 0, "/own"))
        assertNull(castEpisodePoster(listOf(CastEpisode("a", "A")), 0, "  "))
    }

    @Test
    fun thePhonesCardNamesTheSeriesUnlessTheKickerAlreadyDoes() {
        assertEquals("Harbour Lights · S01E08", castShownKicker("Harbour Lights", "S01E08"))
        assertEquals("Harbour Lights · S01E08", castShownKicker("Harbour Lights", "Harbour Lights · S01E08"))
        assertEquals("S01E08", castShownKicker(null, "S01E08"))
        assertEquals("S01E08", castShownKicker("", "S01E08"))
        assertEquals("Harbour Lights", castShownKicker("Harbour Lights", null))
        assertNull(castShownKicker(null, null))
    }

    @Test
    fun anOldLoadWithoutTheNewFieldsStillDecodesAndANewOneRoundTrips() {
        val old = """{"server_url":"$server","code":"C1","item_id":"e1","title":"Pilot","kicker":"S01E01","art_url":"/a","episodes":[{"id":"e1","title":"Pilot","kicker":"S01E01","still_url":"/s"}],"current_index":0}"""
        val d = RaviloWireJsonWithDefaults.decodeFromString(CastLoadData.serializer(), old)
        assertNull(d.seriesName); assertNull(d.season); assertNull(d.episode); assertNull(d.year); assertNull(d.airDate); assertNull(d.posterUrl)
        assertNull(d.episodes[0].seriesName); assertNull(d.episodes[0].season); assertNull(d.episodes[0].posterUrl)
        assertEquals(CAST_METADATA_MOVIE, castCardOf(d).metadataType)
        val full = episode({ it.copy(episodes = listOf(CastEpisode("e1", "The Pilot", seriesName = "Harbour Lights", season = 1, episode = 8, year = 2024, airDate = "2024-03-01", posterUrl = "/p")), currentIndex = 0) })
        val wire = RaviloWireJsonWithDefaults.encodeToString(CastLoadData.serializer(), full)
        for (k in listOf("series_name", "season", "episode", "year", "air_date", "poster_url")) assertTrue("\"$k\"" in wire, k)
        assertEquals(full, RaviloWireJsonWithDefaults.decodeFromString(CastLoadData.serializer(), wire))
        val msg = CastReceiverMessage(type = "status", title = "The Pilot", kicker = "S01E08", seriesName = "Harbour Lights")
        assertTrue("\"series_name\":\"Harbour Lights\"" in RaviloWireJsonWithDefaults.encodeToString(CastReceiverMessage.serializer(), msg))
        assertNull(RaviloWireJsonWithDefaults.decodeFromString(CastReceiverMessage.serializer(), """{"type":"status","title":"x"}""").seriesName)
    }
}
