package dev.jellystructure.ravilo.ui

import dev.jellystructure.ravilo.ui.screens.BrowseKind
import dev.jellystructure.ravilo.ui.screens.DiscoverSegment

/**
 * DEB-9987 (seven-small-tv-papercuts FR-14) — on the TV layout, Movies, Series or Discover in the bar leaves the stack as
 * Home with that tab on top, from any page. The stack up to and including its first Home is kept as it is (Home's kept
 * store and focus come back on Back; the base is the one `openFromUrl` keeps); everything above it goes. A stack with no
 * Home (a lone tab page, a cast's cold start) gets one. Pure list work, so a test can walk it without composing the app.
 * Ravilo Samsung's twin is `ScreenTabStack.setTab`.
 */
internal fun tvTabStack(stack: List<Dest>, tab: Dest, displayName: String): List<Dest> {
    val home = stack.indexOfFirst { it is Dest.Home }
    return (if (home < 0) listOf(Dest.Home(displayName)) else stack.take(home + 1)) + tab
}

/** FR-14 — the TV layout's tab pages: Back on one alone on the stack goes Home. Home and Search are not tabs here. */
internal fun isTvTabPage(d: Dest?): Boolean = (d is Dest.Browse && d.kind != BrowseKind.MY_LIST) || d is Dest.Discover

/**
 * DEB-10677 (R262 FR-R262-A1) — the app bar's Discover tab opens the page with focus asked for on the segment strip,
 * the page's first control, as Movies and Series put it on their first card. Without a segment there is no strip.
 */
internal fun discoverTabDest(displayName: String, segment: DiscoverSegment?): Dest.Discover =
    Dest.Discover(displayName, segment, focusSegment = segment != null)
