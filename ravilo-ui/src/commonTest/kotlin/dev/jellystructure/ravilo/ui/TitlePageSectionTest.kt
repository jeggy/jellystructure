package dev.jellystructure.ravilo.ui

import dev.jellystructure.ravilo.ui.screens.BrowseKind
import dev.jellystructure.ravilo.ui.screens.DiscoverSegment
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-10678 (a-title-page-on-the-tv-has-tabs-under-a-lean-hero, am. 2026-12-25) — the tab a title's page marks. */
class TitlePageSectionTest {

    private val name = "Ana"
    private val home = Dest.Home(name)
    private val movies = Dest.Browse(BrowseKind.MOVIES, name)
    private val series = Dest.Browse(BrowseKind.SERIES, name)
    private val discover = Dest.Discover(name, DiscoverSegment.COMING_SOON)
    private val page = Dest.SeriesDetail("series-1", name)

    @Test fun aPageOpenedFromSeriesMarksSeries() = assertEquals(2, titlePageSection(listOf(home, series, page), page))

    @Test fun aPageOpenedFromMoviesMarksMovies() = assertEquals(1, titlePageSection(listOf(home, movies, Dest.MovieDetail("f", name)), Dest.MovieDetail("f", name)))

    @Test fun aPageOpenedFromHomeMarksHome() = assertEquals(0, titlePageSection(listOf(home, page), page))

    @Test fun aPageOpenedFromDiscoverMarksDiscover() = assertEquals(3, titlePageSection(listOf(home, discover, page), page))

    @Test fun aTitleOpenedFromAnotherTitleKeepsTheSectionTheChainBeganIn() {
        val first = Dest.SeriesDetail("series-1", name)
        val second = Dest.MovieDetail("film-2", name)
        assertEquals(2, titlePageSection(listOf(home, series, first, second), second))
    }

    @Test fun aDrillInThatIsNotATabIsLookedThrough() {
        val first = Dest.SeriesDetail("series-1", name)
        val genre = Dest.Browse(BrowseKind.MY_LIST, name)
        val second = Dest.MovieDetail("film-2", name)
        assertEquals(1, titlePageSection(listOf(home, movies, first, genre, second), second))
    }

    @Test fun aSeededPageThatIsATabCountsAsThatTab() {
        val seeded = Dest.SeededBrowse(null, "series", "t", null, false, name, activeNav = 2)
        assertEquals(2, titlePageSection(listOf(home, seeded, page), page))
    }

    @Test fun aSeededDrillInIsLookedThrough() {
        val seeded = Dest.SeededBrowse(null, "movie", "t", null, false, name)
        assertEquals(1, titlePageSection(listOf(home, movies, seeded, page), page))
    }

    @Test fun nothingBelowIsMinusOne() = assertEquals(-1, titlePageSection(listOf(page), page))

    @Test fun aPageNotOnTheStackReadsTheWholeStack() = assertEquals(2, titlePageSection(listOf(home, series), page))
}
