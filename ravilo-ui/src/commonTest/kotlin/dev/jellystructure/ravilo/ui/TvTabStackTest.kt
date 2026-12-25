package dev.jellystructure.ravilo.ui

import dev.jellystructure.ravilo.ui.screens.BrowseKind
import dev.jellystructure.ravilo.ui.screens.DiscoverSegment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-9987 (seven-small-tv-papercuts FR-14, Acceptance 15) — the TV layout's navigation: a tab sets the stack to Home and
 * that tab, and Back from a tab is Home. [Tv] walks the stack the way `RaviloApp`'s bar and Back handlers do on the TV
 * layout: a tab press is [tvTabStack], a title is a push, and Back pops, sends a lone tab page Home, or leaves at Home.
 */
class TvTabStackTest {

    private val name = "Ana"
    private val home = Dest.Home(name)
    private val movies = Dest.Browse(BrowseKind.MOVIES, name)
    private val series = Dest.Browse(BrowseKind.SERIES, name)
    private val discover = Dest.Discover(name, DiscoverSegment.COMING_SOON)
    private val film = Dest.MovieDetail("film-1", name)

    private class Tv(var stack: List<Dest>) {
        var exited = false
        fun tab(d: Dest) { stack = tvTabStack(stack, d, "Ana") }
        fun push(d: Dest) { stack = stack + d }
        fun back() = when {
            stack.size > 1 -> stack = stack.dropLast(1)
            isTvTabPage(stack.single()) -> stack = listOf(Dest.Home("Ana"))
            stack.single() is Dest.Home -> exited = true
            else -> Unit
        }
    }

    @Test fun aTabFromAFilmsPageThenBackIsHomeAndOneMoreBackLeaves() {
        val tv = Tv(listOf(home))
        tv.push(film)
        tv.tab(movies)
        assertEquals(listOf(home, movies), tv.stack, "the film's page is gone, Home is under Movies")
        tv.back()
        assertEquals(listOf<Dest>(home), tv.stack)
        assertFalse(tv.exited)
        tv.back()
        assertTrue(tv.exited, "one more Back is the app's exit")
    }

    @Test fun tabHopsDoNotPileUp() {
        val tv = Tv(listOf(home))
        tv.tab(movies); tv.tab(discover); tv.tab(movies); tv.tab(discover)
        assertEquals(listOf(home, discover), tv.stack)
        tv.back()
        assertEquals(listOf<Dest>(home), tv.stack)
    }

    @Test fun moviesToSeriesThenBackIsHome() {
        val tv = Tv(listOf(home))
        tv.tab(movies); tv.tab(series)
        tv.back()
        assertEquals(listOf<Dest>(home), tv.stack)
    }

    @Test fun aLoneTabPageGoesHomeOnBackInsteadOfLeaving() {
        val tv = Tv(listOf(series))
        tv.back()
        assertEquals(listOf<Dest>(home), tv.stack)
        assertFalse(tv.exited)
    }

    @Test fun theStackUpToItsFirstHomeIsKeptAndAStackWithoutHomeGetsOne() {
        val search = Dest.Search(name)
        assertEquals(listOf(Dest.ProfilePicker, home, discover), tvTabStack(listOf(Dest.ProfilePicker, home, film, search), discover, name))
        assertEquals(listOf(home, movies), tvTabStack(listOf(series, film), movies, name))
    }

    @Test fun onlyMoviesSeriesAndDiscoverAreTabPages() {
        assertTrue(isTvTabPage(movies)); assertTrue(isTvTabPage(series)); assertTrue(isTvTabPage(discover))
        assertFalse(isTvTabPage(home))
        assertFalse(isTvTabPage(Dest.Browse(BrowseKind.MY_LIST, name)), "My List is the avatar's page")
        assertFalse(isTvTabPage(Dest.Search(name)), "Search keeps its push and its Back (R295)")
        assertFalse(isTvTabPage(film))
    }

    @Test fun theDiscoverTabAsksForFocusOnTheSegmentStripUnlessThereIsNone() {
        // DEB-10677 (R262 FR-R262-A1)
        assertTrue(discoverTabDest(name, DiscoverSegment.COMING_SOON).focusSegment)
        assertFalse(discoverTabDest(name, null).focusSegment, "no segment, no strip (R310)")
        assertEquals(DiscoverSegment.COMING_SOON, discoverTabDest(name, DiscoverSegment.COMING_SOON).segment)
    }
}
