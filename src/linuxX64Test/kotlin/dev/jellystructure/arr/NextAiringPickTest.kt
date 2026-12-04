package dev.jellystructure.arr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-7410 (FR-1, FR-3, FR-4) — which episode a continuing series names as "next". */
class NextAiringPickTest {
    private val today = "2026-12-04"
    private val yesterday = "2026-12-03"
    private val tomorrow = "2026-12-05"

    private fun ep(number: Int, day: String, hasFile: Boolean = false, monitored: Boolean = true) = ArrEpisode(
        seasonNumber = 1,
        episodeNumber = number,
        monitored = monitored,
        hasFile = hasFile,
        airDateUtc = "${day}T08:00:00Z",
    )

    @Test
    fun todaysEpisodeSonarrHasFiledButLibraryLacksIsStillNext() {
        val picked = pickNextAiring(listOf(ep(4, today, hasFile = true), ep(5, tomorrow)), setOf(1 to 3), today)
        assertEquals(4, picked?.episodeNumber)
    }

    @Test
    fun todaysEpisodeInTheLibraryMovesOnToTomorrows() {
        val picked = pickNextAiring(listOf(ep(4, today, hasFile = true), ep(5, tomorrow)), setOf(1 to 3, 1 to 4), today)
        assertEquals(5, picked?.episodeNumber)
    }

    @Test
    fun earliestMissingEpisodeWins() {
        val picked = pickNextAiring(listOf(ep(3, yesterday), ep(4, today)), emptySet(), today)
        assertEquals(4, picked?.episodeNumber)
    }

    @Test
    fun yesterdaysMissedEpisodeMovesOn() {
        val picked = pickNextAiring(listOf(ep(4, yesterday), ep(5, today)), setOf(1 to 3), today)
        assertEquals(5, picked?.episodeNumber)
    }

    @Test
    fun multiEpisodeFileCountsForEveryEpisodeItHolds() {
        val picked = pickNextAiring(
            listOf(ep(4, today), ep(5, today), ep(6, tomorrow)),
            setOf(1 to 3, 1 to 4, 1 to 5),
            today,
        )
        assertEquals(6, picked?.episodeNumber)
    }

    @Test
    fun unmonitoredEpisodeIsNeverChosen() {
        val picked = pickNextAiring(listOf(ep(4, today, monitored = false), ep(5, tomorrow)), emptySet(), today)
        assertEquals(5, picked?.episodeNumber)
    }

    @Test
    fun seasonIsPartOfTheKey() {
        val s2 = ArrEpisode(seasonNumber = 2, episodeNumber = 1, monitored = true, airDateUtc = "${today}T08:00:00Z")
        assertEquals(2, pickNextAiring(listOf(s2), setOf(1 to 1), today)?.seasonNumber)
    }

    @Test
    fun nothingQualifiesIsNull() {
        assertNull(pickNextAiring(listOf(ep(3, yesterday), ep(4, today), ep(5, tomorrow, monitored = false)), setOf(1 to 4), today))
        assertNull(pickNextAiring(emptyList(), emptySet(), today))
        assertNull(pickNextAiring(listOf(ArrEpisode(seasonNumber = 1, episodeNumber = 9, monitored = true)), emptySet(), today))
    }
}
