package dev.jellystructure.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Phase 149 — multi-episode filename parsing (`parseSeasonEpisodes`). */
class ScannerFilenameParsingTest {

    @Test
    fun `single episode SxxEyy still parses as one episode`() {
        val (season, episodes) = parseSeasonEpisodes("/mnt/series/Show/Show.S01E05.mkv")
        assertEquals(1, season)
        assertEquals(listOf(5), episodes)
    }

    @Test
    fun `repeated-token multi-episode SxxEyyEzz parses every contained episode`() {
        val (season, episodes) = parseSeasonEpisodes(
            "/mnt/series/Johnny Bravo/Johnny.Bravo.S01E01E02E03.NORDIC.PDTV.x264-ROCKETRACCOON.mkv",
        )
        assertEquals(1, season)
        assertEquals(listOf(1, 2, 3), episodes)
    }

    @Test
    fun `dash range SxxEyy-Ezz expands the middle episode numbers`() {
        val (season, episodes) = parseSeasonEpisodes("/mnt/series/Show/Show.S02E04-E06.mkv")
        assertEquals(2, season)
        assertEquals(listOf(4, 5, 6), episodes)
    }

    @Test
    fun `chained Kodi-style 1x01x02x03 parses every contained episode`() {
        val (season, episodes) = parseSeasonEpisodes("/mnt/series/Show/Show.1x01x02x03.mkv")
        assertEquals(1, season)
        assertEquals(listOf(1, 2, 3), episodes)
    }

    @Test
    fun `single Kodi-style 2x01 still parses as one episode`() {
        val (season, episodes) = parseSeasonEpisodes("/mnt/series/Show/Show.2x01.mkv")
        assertEquals(2, season)
        assertEquals(listOf(1), episodes)
    }

    @Test
    fun `resolution token is not mistaken for chained Kodi-style numbering`() {
        val (season, episodes) = parseSeasonEpisodes("/mnt/movies/Show/Show.1920x1080.mkv")
        assertEquals(null, season)
        assertEquals(emptyList(), episodes)
    }

    @Test
    fun `unparseable filename returns no season and no episodes`() {
        val (season, episodes) = parseSeasonEpisodes("/mnt/series/Show/random-file-name.mkv")
        assertEquals(null, season)
        assertEquals(emptyList(), episodes)
    }

    // Phase 160 — resolveSeasonEpisode: Jellyfin-numbering fallback when our own filename regexes miss.

    @Test
    fun `resolveSeasonEpisode falls back to Jellyfin numbering when the filename parse found nothing`() {
        val (season, episodes) = resolveSeasonEpisode(Pair(null, emptyList()), jfSeason = 1, jfEpisode = 3)
        assertEquals(1, season)
        assertEquals(listOf(3), episodes)
    }

    @Test
    fun `resolveSeasonEpisode never overrides a successful filename parse`() {
        val (season, episodes) = resolveSeasonEpisode(Pair(2, listOf(4)), jfSeason = 9, jfEpisode = 9)
        assertEquals(2, season)
        assertEquals(listOf(4), episodes)
    }

    @Test
    fun `resolveSeasonEpisode stays unresolved when Jellyfin has no numbering either`() {
        val (season, episodes) = resolveSeasonEpisode(Pair(null, emptyList()), jfSeason = null, jfEpisode = null)
        assertEquals(null, season)
        assertEquals(emptyList(), episodes)
    }

    @Test
    fun `resolveSeasonEpisode requires both season and episode from Jellyfin not just one`() {
        val (season, episodes) = resolveSeasonEpisode(Pair(null, emptyList()), jfSeason = 1, jfEpisode = null)
        assertEquals(null, season)
        assertEquals(emptyList(), episodes)
    }

    @Test
    fun `a date numbered episode reads as season 2026 episode 300 and no range`() {
        // DEB-2476 (FR-4.5, Acceptance 10) — the ISO date straight after the code, then a name that starts with E.
        val (season, episodes) = parseSeasonEpisodes("/mnt/series/Dagbók/Season 2026/Dagbók - S2026E300 - 2026-10-27 - E3 Dagbók · 27. oktober.mkv")
        assertEquals(2026, season)
        assertEquals(listOf(300), episodes)
    }

    @Test
    fun `a datetime file name is season 2644 episode 808 with no range - DEB-3567`() {
        val (season, episodes) = parseSeasonEpisodes("/mnt/series/Kvøldbók/Season 2644/Kvøldbók - S2644E808 - 2026-11-03 18.30 - Kvøldbók · 3.mkv")
        assertEquals(2644, season)
        assertEquals(listOf(808), episodes)
    }

    // DEB-6379 (FR-1) — date-named releases.
    @Test
    fun `dotted and dashed air dates in a filename read as yyyy-MM-dd`() {
        assertEquals("2026-11-27", parseAirDate("/mnt/series/Show/Season 2026/Show.2026.11.27.NORDiC.1080p.HDTV.x264-GRP.mkv"))
        assertEquals("2026-11-27", parseAirDate("/mnt/series/Show/Show 2026-11-27 720p.mkv"))
        assertEquals("2020-12-24", parseAirDate("Special.2020.12.24.DANiSH.1080p.HDTV.x264-GRP.mkv"))
        assertEquals("2026-11-27", parseAirDate("Show_2026_11_27.mkv"))
    }

    @Test
    fun `resolution and codec tokens are not dates`() {
        assertNull(parseAirDate("/mnt/series/Show/Show.1080p.HDTV.x264-GRP.mkv"))
        assertNull(parseAirDate("/mnt/series/Show/Show.H.264.5.1.1080p.mkv"))
        assertNull(parseAirDate("/mnt/series/Show/Show.2160p.DDP5.1.x265.mkv"))
        assertNull(parseAirDate("/mnt/series/Show/Show.2026.13.27.mkv"))   // month 13
        assertNull(parseAirDate("/mnt/series/Show/Show.2026.11.32.mkv"))   // day 32
        assertNull(parseAirDate("/mnt/series/Show/Show.12026.11.27.mkv"))  // a digit before the year
        assertNull(parseAirDate("/mnt/series/Show/Show.2026.11.271.mkv"))  // a digit after the day
    }

    @Test
    fun `only the filename is read and never a folder`() {
        assertNull(parseAirDate("/mnt/series/Show 2026.11.27/Show.mkv"))
    }

    @Test
    fun `a date-named file still has no season or episode from the filename rules`() {
        val (season, episodes) = parseSeasonEpisodes("/mnt/series/Show/Show.2026.11.27.NORDiC.1080p.HDTV.x264-GRP.mkv")
        assertNull(season)
        assertEquals(emptyList(), episodes)
    }
}
