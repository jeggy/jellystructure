package dev.jellystructure.ravilo.ui.focus

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-9887 (FR-4) — the return to a bar control waits under the pages opened from the page it opened. */
class BarReturnTest {

    private class Page(val name: String)

    private val home = Page("home")
    private val search = Page("search")
    private val title = Page("title")

    @Test fun itIsOfferedOnlyToItsPageAndOnlyWhileThatPageIsOnTop() {
        val r = BarReturn<Page>()
        assertFalse(r.isOfferedTo(home, home), "nothing waits until a page is opened from the bar")
        r.pushedFrom(home); r.waitOn(home)   // the bar's Search on Home: the push, then the return
        assertFalse(r.isOfferedTo(home, search), "Home is sliding out under Search")
        assertFalse(r.isOfferedTo(search, search), "the opened page is not the one it waits on")
        assertTrue(r.isOfferedTo(home, home))
    }

    @Test fun itSurvivesAPushFromAPageAboveIt() {
        val r = BarReturn<Page>()
        r.pushedFrom(home); r.waitOn(home)
        r.pushedFrom(search)   // a result is opened from Search
        assertFalse(r.isOfferedTo(home, title))
        assertTrue(r.isOfferedTo(home, home), "Back, Back: Home is on top again")
    }

    @Test fun aPushFromItsOwnPageDropsIt() {
        val r = BarReturn<Page>()
        r.pushedFrom(home); r.waitOn(home)
        r.pushedFrom(home)   // back on Home, the viewer opens a title instead
        assertFalse(r.isOfferedTo(home, home))
    }

    @Test fun aResetDropsItAndLandingSpendsItOnce() {
        val r = BarReturn<Page>()
        r.waitOn(home)
        r.spend()
        assertFalse(r.isOfferedTo(home, home))
    }

    @Test fun theSameDestinationTwiceIsTwoPages() {
        val r = BarReturn<Page>()
        val homeAgain = Page("home")
        r.waitOn(home)
        assertFalse(r.isOfferedTo(homeAgain, homeAgain))
        r.pushedFrom(homeAgain)
        assertTrue(r.isOfferedTo(home, home), "a push from the other Home is not a push from this one")
    }
}
