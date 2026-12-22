package dev.jellystructure.autofetch

import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-10231 (R346 FR-R346-8) — a placed file's series is found by its folder, since the file has no episode row yet. */
class PlacedFileSeriesTest {
    private fun series(id: String, path: String, kind: MediaKind = MediaKind.TV_SHOW) =
        MediaItem(
            id = id, title = id, year = 2000, kind = kind, path = path, tmdbId = null, originalLanguage = null, posterPath = null, overview = null,
            tracks = emptyList(), issueCount = 0, scannedAt = 0L, jellyfinId = "jf-$id",
        )

    @Test fun `the series folder the file sits under is the series`() {
        val a = series("a", "/mnt/series/Show")
        assertEquals("a", PlacedFileSeries.of("/mnt/series/Show/Season 2026/Show S2026E356.mkv", listOf(a, series("b", "/mnt/series/Other")))?.id)
    }

    @Test fun `a sibling folder that shares a name prefix is not the parent`() {
        assertNull(PlacedFileSeries.of("/mnt/series/Show 2/S01E01.mkv", listOf(series("a", "/mnt/series/Show"))))
    }

    @Test fun `the longest folder wins and a trailing slash is ignored`() {
        val outer = series("outer", "/mnt/series/")
        val inner = series("inner", "/mnt/series/Show/")
        assertEquals("inner", PlacedFileSeries.of("/mnt/series/Show/S01E01.mkv", listOf(outer, inner))?.id)
    }

    @Test fun `a title of another kind is not a series`() {
        assertNull(PlacedFileSeries.of("/mnt/films/Film/Film.mkv", listOf(series("f", "/mnt/films/Film", MediaKind.MOVIE))))
    }

    @Test fun `a path under no stored series hands off nothing`() {
        assertNull(PlacedFileSeries.of("/mnt/series/New/S01E01.mkv", listOf(series("a", "/mnt/series/Show"))))
    }
}
