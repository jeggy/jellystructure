package dev.jellystructure.ravilo.ui.music

import dev.jellystructure.shared.tv.MusicAlbumCard
import dev.jellystructure.shared.tv.MusicArtistCard
import dev.jellystructure.shared.tv.MusicArtistRef
import dev.jellystructure.shared.tv.MusicTrackItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-8544 (a-song-shows-how-often-you-played-it, FR-4 – FR-8, Acceptance 2) — the count as words, pure on (number, language). */
class PlaysTextTest {
    private fun song(plays: Int?, vararg artists: String) =
        MusicTrackItem(id = "t", title = "Stand-in", artists = artists.mapIndexed { i, n -> MusicArtistRef("a$i", n) }, playCount = plays)

    @Test fun `1204 is grouped by the app's language, never the platform's`() {
        assertEquals("1,204 plays", playsText(1204, "en"))
        assertEquals("1.204 afspilninger", playsText(1204, "da"))
        assertEquals("spælt 1.204 ferðir", playsText(1204, "fo"))
    }

    @Test fun `grouping runs in threes and leaves small numbers alone`() {
        assertEquals("999", groupedCount(999, "da"))
        assertEquals("9,999", groupedCount(9999, "en"))
        assertEquals("1.234.567", groupedCount(1_234_567, "fo"))
    }

    @Test fun `one takes the singular in all three languages`() {
        assertEquals("1 play", playsText(1, "en"))
        assertEquals("1 afspilning", playsText(1, "da"))
        assertEquals("spælt 1 ferð", playsText(1, "fo"))
        assertEquals("2 plays", playsText(2, "en"))
    }

    @Test fun `a row with a credit reads credit then the count`() =
        assertEquals("Lena Vík · 214 plays", trackMetaLine(song(214, "Lena Vík"), null, "en"))

    @Test fun `a row with a subtitle reads the subtitle then the count`() =
        assertEquals("feat. B · 3 plays", trackMetaLine(song(3, "A"), "feat. B", "en"))

    @Test fun `a row with no credit shows the count alone as its meta line`() {
        assertEquals("214 plays", trackMetaLine(song(214), null, "en"))
        assertEquals("214 plays", trackMetaLine(song(214, "A"), "", "en"))
    }

    @Test fun `a row with 0 or null plays reads exactly as it does today`() {
        assertEquals("Lena Vík", trackMetaLine(song(0, "Lena Vík"), null, "en"))
        assertEquals("Lena Vík", trackMetaLine(song(null, "Lena Vík"), null, "en"))
        assertEquals("", trackMetaLine(song(0), null, "en"))
        assertEquals("", trackMetaLine(song(null), null, "en"))
        assertFalse(hasPlays(0)); assertFalse(hasPlays(null)); assertTrue(hasPlays(1))
    }

    private fun album(plays: Int?, year: Int? = 2019) =
        MusicAlbumCard(id = "al", title = "T", artists = listOf(MusicArtistRef("a", "Lena Vík")), year = year, playCount = plays)

    @Test fun `an album card under played reads artists then the count, in place of the year`() {
        assertEquals("Lena Vík · 226 plays", albumCardLine(album(226), showYear = true, byPlays = true, lang = "en"))
        assertTrue(albumCardCarriesPlays(album(226), byPlays = true))
    }

    @Test fun `an album card under any other sort is today's line, count or not`() {
        assertEquals("Lena Vík · 2019", albumCardLine(album(226), showYear = true, byPlays = false, lang = "en"))
        assertEquals("Lena Vík", albumCardLine(album(226), showYear = false, byPlays = false, lang = "en"))
        assertFalse(albumCardCarriesPlays(album(226), byPlays = false))
    }

    @Test fun `an album with 0 or null plays under played shows today's line, never 0 plays`() {
        for (zero in listOf(0, null)) {
            assertEquals("Lena Vík · 2019", albumCardLine(album(zero), showYear = true, byPlays = true, lang = "en"))
            assertFalse(albumCardCarriesPlays(album(zero), byPlays = true))
        }
    }

    @Test fun `an album with no artists and plays reads the count alone`() =
        assertEquals("5 plays", albumCardLine(album(5).copy(artists = emptyList()), showYear = true, byPlays = true, lang = "en"))

    private fun artist(plays: Int?, albums: Int = 4) = MusicArtistCard(id = "a", name = "N", albumCount = albums, playCount = plays)

    @Test fun `an artist card under played reads the count in place of the album count`() =
        assertEquals("226 plays", artistCardLine(artist(226), byPlays = true, lang = "en", albums = "4 albums"))

    @Test fun `an artist card under added, or with 0 or null plays, keeps the album count`() {
        assertEquals("4 albums", artistCardLine(artist(226), byPlays = false, lang = "en", albums = "4 albums"))
        assertEquals("4 albums", artistCardLine(artist(0), byPlays = true, lang = "en", albums = "4 albums"))
        assertEquals("4 albums", artistCardLine(artist(null), byPlays = true, lang = "en", albums = "4 albums"))
        assertEquals("", artistCardLine(artist(0, albums = 0), byPlays = true, lang = "en", albums = "0 albums"))
    }

    @Test fun `the Artists sheet has no Year, and Albums and Songs keep it`() {
        assertEquals(listOf("added", "title", "played"), browseSortsFor("artists").map { it.first })
        assertEquals(listOf("added", "title", "year", "played"), browseSortsFor("albums").map { it.first })
        assertEquals(listOf("added", "title", "year", "played"), browseSortsFor("songs").map { it.first })
    }

    @Test fun `a saved Artists year reads as added, and nothing else is rewritten`() {
        assertEquals("added", browseSortFor("artists", "year"))
        assertEquals("year", browseSortFor("albums", "year"))
        assertEquals("year", browseSortFor("songs", "year"))
        assertEquals("played", browseSortFor("artists", "played"))
        assertEquals("title", browseSortFor("artists", "title"))
    }
}
