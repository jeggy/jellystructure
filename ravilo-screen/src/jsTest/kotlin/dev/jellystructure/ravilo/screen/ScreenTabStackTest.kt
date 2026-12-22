package dev.jellystructure.ravilo.screen

import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-9988 (seven-small-tv-papercuts FR-14, Acceptance 16) — the bar's tab presses on Ravilo Samsung. */
class ScreenTabStackTest {
    private fun stack() = mutableListOf(ScreenRouteEntry("home", "shell-page-target"))
    private fun MutableList<ScreenRouteEntry>.press(dest: String) {
        if (dest in TAB_DESTINATIONS) setTab(ScreenRouteEntry(dest, "shell-page-target")) else add(ScreenRouteEntry(dest, "x"))
    }
    private fun MutableList<ScreenRouteEntry>.back() { if (size > 1) removeAt(lastIndex) }
    private fun MutableList<ScreenRouteEntry>.names() = map { it.name }

    @Test fun filmPageThenMoviesThenBackIsHome() {
        val s = stack()
        s.add(ScreenRouteEntry("detail", "shell-page-target"))
        s.press("movies")
        assertEquals(listOf("home", "movies"), s.names())
        s.back()
        assertEquals(listOf("home"), s.names())
    }

    @Test fun moviesDiscoverMoviesDiscoverThenBackIsHome() {
        val s = stack()
        listOf("movies", "discover", "movies", "discover").forEach { s.press(it) }
        assertEquals(listOf("home", "discover"), s.names())
        s.back()
        assertEquals(listOf("home"), s.names())
    }

    @Test fun moviesSeriesThenBackIsHome() {
        val s = stack()
        s.press("movies"); s.press("series")
        assertEquals(listOf("home", "series"), s.names())
        s.back()
        assertEquals(listOf("home"), s.names())
    }

    @Test fun homeEntryIsKept() {
        val s = stack()
        val home = s.first()
        home.focusId = "tile-3"
        s.press("movies"); s.press("series")
        assertEquals(true, s.first() === home)
        assertEquals("tile-3", s.first().focusId)
    }

    @Test fun searchStillPushes() {
        val s = stack()
        s.press("movies"); s.press("search")
        assertEquals(listOf("home", "movies", "search"), s.names())
    }
}
