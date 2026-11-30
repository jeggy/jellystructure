package dev.jellystructure.media

import dev.jellystructure.arr.ArrEpisode
import dev.jellystructure.arr.ArrEpisodeFile
import dev.jellystructure.arr.matchSeriesFolder
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-6379 — a date-named file takes its season/episode from TMDB by air date, then from Sonarr. */
class DateNamedEpisodesTest {
    private val sonarrEpisodes = listOf(
        ArrEpisode(seasonNumber = 2026, episodeNumber = 45, airDate = "2026-11-06", title = "2026-11-06", episodeFileId = 1),
        ArrEpisode(seasonNumber = 2026, episodeNumber = 48, airDate = "2026-11-27", title = "TBA", episodeFileId = 2),
        ArrEpisode(seasonNumber = 0, episodeNumber = 6, airDate = "2020-12-24", title = "Special 2020", overview = "Plot", episodeFileId = 3),
        ArrEpisode(seasonNumber = 2026, episodeNumber = 49, airDate = "2026-12-04", title = "Real title"),
        ArrEpisode(seasonNumber = 2025, episodeNumber = 1, airDate = "2025-01-01", title = "A"),
        ArrEpisode(seasonNumber = 2025, episodeNumber = 2, airDate = "2025-01-01", title = "B"),
    )
    private val sonarrFiles = listOf(
        ArrEpisodeFile(1, "/tv/Show/Season 2026/Show.2026.11.06.NORDiC.1080p.mkv", "Season 2026/Show.2026.11.06.NORDiC.1080p.mkv"),
        ArrEpisodeFile(2, "/tv/Show/Season 2026/Show.2026.11.27.NORDiC.1080p.mkv", "Season 2026/Show.2026.11.27.NORDiC.1080p.mkv"),
        ArrEpisodeFile(3, "/tv/Show/Specials/Programme.Name.DANiSH.1080p.mkv", "Specials/Programme.Name.DANiSH.1080p.mkv"),
    )

    private fun resolver(tmdb: List<DatedEpisode> = emptyList(), sonarr: SonarrEpisodes? = SonarrEpisodes(sonarrEpisodes, sonarrFiles), calls: IntArray = IntArray(2)) =
        DateNamedEpisodes(tmdb = { calls[0]++; tmdb }, sonarr = { calls[1]++; sonarr })

    @Test
    fun `sonarr numbers a dated file when TMDB has no episode for the date`() = runBlocking {
        val r = resolver(tmdb = listOf(DatedEpisode(1, 1, "2024-04-05")))
        val hit = r.resolve("/mnt/series/Show/Season 2026/Show.2026.11.27.NORDiC.1080p.HDTV.x264-GRP.mkv")!!
        assertEquals(NumberingSource.SONARR, hit.source)
        assertEquals(2026 to 48, hit.season to hit.number)
        assertEquals("2026-11-27", hit.episode.airDate)
        assertNull(hit.episode.title)   // "TBA" is no title
    }

    @Test
    fun `a dashed date numbers the same way`() = runBlocking {
        val hit = resolver().resolve("/mnt/series/Show/Show 2026-11-06 1080p.mkv")!!
        assertEquals(2026 to 45, hit.season to hit.number)
        assertNull(hit.episode.title)   // a title that is only the date is no title
    }

    @Test
    fun `TMDB is read first when it lists the date`() = runBlocking {
        val r = resolver(tmdb = listOf(DatedEpisode(3, 7, "2026-11-27", "TMDB name", "TMDB plot")))
        val hit = r.resolve("/mnt/series/Show/Show.2026.11.27.mkv")!!
        assertEquals(NumberingSource.TMDB, hit.source)
        assertEquals(3 to 7, hit.season to hit.number)
        assertEquals("TMDB name", hit.episode.title)
    }

    @Test
    fun `a file with no date and no number is found in sonarr by its file name`() = runBlocking {
        val hit = resolver().resolve("/mnt/series/Show/Specials/Programme.Name.DANiSH.1080p.mkv")!!
        assertEquals(NumberingSource.SONARR, hit.source)
        assertEquals(0 to 6, hit.season to hit.number)
        assertEquals("Special 2020", hit.episode.title)
        assertEquals("Plot", hit.episode.overview)
    }

    @Test
    fun `two episodes on one date are not guessed`() = runBlocking {
        assertNull(resolver().resolve("/mnt/series/Show/Show.2025.01.01.mkv"))
    }

    @Test
    fun `an unknown date or name or a series Sonarr lacks stays unnumbered`() = runBlocking {
        assertNull(resolver().resolve("/mnt/series/Show/Show.2030.01.01.mkv"))
        assertNull(resolver().resolve("/mnt/series/Show/Unrelated.mkv"))
        assertNull(resolver(sonarr = null).resolve("/mnt/series/Show/Show.2026.11.27.mkv"))
    }

    @Test
    fun `each list is fetched once however many files ask`() = runBlocking {
        val calls = IntArray(2)
        val r = resolver(calls = calls)
        r.resolve("/m/Show.2026.11.06.mkv"); r.resolve("/m/Show.2026.11.27.mkv"); r.resolve("/m/Unrelated.mkv")
        assertEquals(1, calls[0])
        assertEquals(1, calls[1])
    }

    @Test
    fun `a series folder is found by path prefix or else by folder name`() {
        val series = listOf(1 to "/tv/Other", 2 to "/tv/Show", 3 to "/tv/Show Two")
        assertEquals(2, matchSeriesFolder(series, listOf("/mnt/series/Show", "/tv/Show")))
        assertEquals(2, matchSeriesFolder(series, listOf("/media/series/show")))
        assertNull(matchSeriesFolder(series, listOf("/media/series/Missing")))
    }
}
