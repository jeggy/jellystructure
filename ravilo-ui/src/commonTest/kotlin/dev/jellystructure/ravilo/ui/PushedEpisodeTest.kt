package dev.jellystructure.ravilo.ui

import dev.jellystructure.ravilo.ui.screens.advanceSeriesEpisode
import dev.jellystructure.ravilo.ui.screens.calmEpisodeLine
import dev.jellystructure.ravilo.ui.sessions.ServerQueueHandover
import dev.jellystructure.shared.tv.Episode
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.PlayItemEnvelope
import dev.jellystructure.shared.tv.Season
import dev.jellystructure.shared.tv.SeriesDetail
import dev.jellystructure.shared.tv.SessionLoadEnvelope
import dev.jellystructure.shared.tv.SessionQueueEntry
import dev.jellystructure.shared.tv.TvSegmentMarkers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * DEB-7879 (R370 FR-R370-11) — a pushed episode binges as far as the same episode started from its series page: the push
 * road's mapping, and the series that fills it in once it has loaded.
 */
class PushedEpisodeTest {
    private fun ep(season: Int, number: Int) = Episode("s${season}e$number", number, "Episode $number", 28, null, null, file = "s${season}e$number.mkv")

    private fun detail(newestFirst: Boolean = false) = SeriesDetail(
        card = MediaCard("series-1", MediaKind.SERIES, "Harbor Stories", null, null, null, null, null),
        synopsis = null,
        seasons = listOf(
            Season(1, "Season 1", listOf(ep(1, 1), ep(1, 2), ep(1, 3))),
            Season(2, "Season 2", listOf(ep(2, 1), ep(2, 2))),
        ),
        cast = emptyList(), related = emptyList(), newestFirst = newestFirst,
    )

    private fun push(
        id: String = "s1e1", next: String? = "s1e2", seriesId: String? = "series-1", kind: String = "episode", shuffled: Boolean = false,
    ) = PlayItemEnvelope(
        type = "play_item", jellyfinId = id, kind = kind, title = "Episode", seriesName = "Harbor Stories",
        nextId = next, nextTitle = next?.let { "Next" }, nextKicker = next?.let { "S01E02" }, seriesId = seriesId, shuffled = shuffled,
    )

    @Test fun `DEB-9778 FR-2 a pushed film's year reaches the player's chrome line, an older server's push draws none`() {
        val film = PlayItemEnvelope(type = "play_item", jellyfinId = "f1", kind = "movie", title = "A Film", year = 2016)
        val dest = playerDestForPush(film, null, "Home")
        assertEquals(2016, dest.year)
        assertEquals("2016", calmEpisodeLine(false, null, null, dest.title, dest.year))
        assertNull(playerDestForPush(film.copy(year = null), null, "Home").year, "an older server writes no year")
        assertNull(playerDestForPush(push().copy(year = 2016), null, "Home").year, "an episode never takes a year")
    }

    /** What the player does at an episode's end (`onNavigateToEpisode`, local road): the next id, then the one after it. */
    private fun advance(dest: Dest.Player) = advanceSeriesEpisode(dest.seriesEpisodes, dest.nextEpId!!, dest.nothingFollows)

    @Test fun `FR-R370-11 a pushed episode with series_id and a loaded series advances twice, each naming the following episode`() {
        val env = push()
        val pushed = playerDestForPush(env, null, "Home")
        assertEquals("series-1", pushed.seriesId, "R181 — the remembered choices bucket under the series")
        assertEquals("series-1", seriesToLoadForPush(env, null))
        val filled = assertNotNull(withLoadedSeries(pushed, "series-1", detail(), "en"))
        assertEquals("s1e2", filled.nextEpId, "the push's own first hop stands")
        assertEquals("Next", filled.nextEpTitle)

        val first = assertNotNull(advance(filled))
        assertEquals("s1e2", first.episode.id)
        assertEquals("s1e3", first.next?.id)
        // The second hop, from what the first advance leaves on the stack: the series order travels with the play.
        val second = assertNotNull(advanceSeriesEpisode(filled.seriesEpisodes, first.next!!.id, filled.nothingFollows))
        assertEquals("s1e3", second.episode.id)
        assertEquals("s2e1", second.next?.id, "FR-R375-8/9 — the season crossing, as on the local road")
    }

    @Test fun `FR-R370-11 a series that lands after the first hop fills the episode now playing`() {
        // The state replaceTop leaves after the first hop with no series: the second episode, no next, the series id kept.
        val afterHop = playerDestForPush(push(), null, "Home").copy(itemId = "s1e2", nextEpId = null, nextEpLabel = null, nextEpTitle = null)
        val filled = assertNotNull(withLoadedSeries(afterHop, "series-1", detail(), "en"))
        assertEquals("s1e3", filled.nextEpId)
        assertEquals(listOf("s1e1", "s1e2", "s1e3"), filled.episodes?.map { it.id })
        assertEquals(1, filled.currentEpIndex)
    }

    @Test fun `FR-R370-11 with no series_id the push is today's one hop`() {
        val env = push(seriesId = null)
        assertNull(seriesToLoadForPush(env, null))
        val dest = playerDestForPush(env, null, "Home")
        assertEquals("s1e1", dest.seriesId, "no series_id: bucketed exactly as before")
        assertEquals("s1e2", dest.nextEpId)
        assertEquals(emptyList(), dest.seriesEpisodes)
        assertNull(advance(dest), "an empty series order places nothing: the hop plays, and nothing follows it")
    }

    @Test fun `FR-R370-11 a shuffled push, a film and a hand-over do not use the series`() {
        assertNull(seriesToLoadForPush(push(shuffled = true), null))
        assertNull(seriesToLoadForPush(push(kind = "movie", seriesId = null), null))
        assertNull(seriesToLoadForPush(push(kind = "movie"), null), "a film never loads a series, whatever the frame says")
        val handover = ServerQueueHandover.Claim("sess", listOf(SessionQueueEntry("s1e1"), SessionQueueEntry("s1e2")), 0)
        assertNull(seriesToLoadForPush(push(), handover), "a hand-over keeps chaining through serverQueue")
        val shuffledDest = playerDestForPush(push(shuffled = true), null, "Home")
        assertEquals("series-1", shuffledDest.seriesId)
        assertEquals(true, shuffledDest.shuffledNextUp)
    }

    @Test fun `FR-R370-11 a landed series is not given to a player it does not belong to`() {
        val pushed = playerDestForPush(push(), null, "Home")
        assertNull(withLoadedSeries(pushed, "series-2", detail(), "en"), "another series")
        assertNull(withLoadedSeries(Dest.Home("Home"), "series-1", detail(), "en"), "the viewer has left the player")
        assertNull(withLoadedSeries(pushed.copy(itemId = "elsewhere"), "series-1", detail(), "en"), "an episode the series does not hold")
        val filled = assertNotNull(withLoadedSeries(pushed, "series-1", detail(), "en"))
        assertNull(withLoadedSeries(filled, "series-1", detail(), "en"), "already holds a series order")
    }

    @Test fun `FR-R370-11 a newest-first series pushes nothing after the episode`() {
        val pushed = playerDestForPush(push(next = null), null, "Home")
        val filled = assertNotNull(withLoadedSeries(pushed, "series-1", detail(newestFirst = true), "en"))
        assertNull(filled.nextEpId)
        assertEquals(true, filled.nothingFollows)
    }

    @Test fun `FR-R370-13 a session_load of one picked episode loads its series and advances twice`() {
        val env = push(next = null)
        val handover = ServerQueueHandover.Claim("session-1", listOf(SessionQueueEntry("s1e1")), 0)
        assertEquals("series-1", seriesToLoadForPush(env, handover))
        val pushed = playerDestForPush(env, handover, "Home")
        val filled = assertNotNull(withLoadedSeries(pushed, "series-1", detail(), "en"))
        assertEquals("s1e2", filled.nextEpId, "nothing followed the picked episode until the series landed")
        val first = assertNotNull(advance(filled))
        assertEquals("s1e3", first.next?.id)
        val second = assertNotNull(advanceSeriesEpisode(filled.seriesEpisodes, first.next!!.id, filled.nothingFollows))
        assertEquals("s2e1", second.next?.id)
    }

    @Test fun `FR-R370-13 a hand-over with an entry after the opened one keeps chaining through its queue`() {
        val env = push(next = "s1e2")
        val handover = ServerQueueHandover.Claim("session-1", listOf(SessionQueueEntry("s1e1"), SessionQueueEntry("s1e2")), 0)
        assertNull(seriesToLoadForPush(env, handover))
        assertNull(withLoadedSeries(playerDestForPush(env, handover, "Home"), "series-1", detail(), "en"))
    }

    @Test fun `FR-R370-14 a session_load's markers reach the player, so Skip Intro is offered on a start from another app`() {
        val markers = TvSegmentMarkers(introStartMs = 2_600, introEndMs = 129_500, creditsStartMs = 1_300_000)
        val env = SessionLoadEnvelope(
            sessionId = "session-1", kind = "episode", items = listOf("s1e1"), startMs = 30_000, seriesId = "series-1", segments = markers,
        )
        val play = playItemForSessionLoad(env, "s1e1", null)
        assertEquals(markers, play.segments)
        assertEquals(30_000L, play.startPositionMs)
        assertEquals(markers, playerDestForPush(play, null, "Home").segments, "both players read Dest.Player.segments")
    }

    @Test fun `FR-R370-14 a session_load from an older server carries no markers and the player shows no pill`() {
        val env = SessionLoadEnvelope(sessionId = "session-1", kind = "episode", items = listOf("s1e1"), seriesId = "series-1")
        val play = playItemForSessionLoad(env, "s1e1", null)
        assertNull(play.segments)
        assertEquals(TvSegmentMarkers(), playerDestForPush(play, null, "Home").segments)
    }
}
