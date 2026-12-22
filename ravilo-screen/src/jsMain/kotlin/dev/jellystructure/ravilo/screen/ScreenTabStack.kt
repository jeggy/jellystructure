package dev.jellystructure.ravilo.screen

/**
 * DEB-9988 (seven-small-tv-papercuts FR-14) — Movies, Series and Discover in the bar set the Back stack to Home with that tab on top. Home, the
 * entry at the bottom, is kept as it is (its focus and rows come back on Back); everything above it goes. Pure list work, so a test can walk it
 * without a DOM.
 */
internal val TAB_DESTINATIONS = setOf("movies", "series", "discover")

internal fun MutableList<ScreenRouteEntry>.setTab(entry: ScreenRouteEntry) {
    while (size > 1) removeAt(lastIndex)
    add(entry)
}
