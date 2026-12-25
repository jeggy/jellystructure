package dev.jellystructure.ravilo.ui

import androidx.compose.runtime.compositionLocalOf
import dev.jellystructure.ravilo.ui.screens.BrowseKind

/**
 * DEB-10678 (a-title-page-on-the-tv-has-tabs-under-a-lean-hero, am. 2026-12-25) — the bar's tab (an index into
 * `raviloNavItems()`) that a film's or a series' page marks and puts Up on: the section it was opened from. -1 draws
 * no mark and leaves the bar's entry on the first item, as every other page without a section does. The frame provides
 * it per page; the four bar calls of the title pages (the loaded page and the loading shell, film and series) read it.
 */
internal val LocalTitlePageSection = compositionLocalOf { -1 }

/**
 * The tab of the nearest page under [page] on [stack] that is a tab's own page: Home 0, Movies 1, Series 2, Discover 3,
 * or a seeded browse page that carries a tab. A drill-in that is not a tab (a person, a genre, My List, Search, another
 * title) is looked through, so a title opened from another title keeps the section the chain began in. -1 with none.
 */
internal fun titlePageSection(stack: List<Dest>, page: Dest): Int {
    val at = stack.lastIndexOf(page).let { if (it < 0) stack.size else it }
    for (i in at - 1 downTo 0) {
        when (val d = stack[i]) {
            is Dest.Home -> return 0
            is Dest.Browse -> when (d.kind) {
                BrowseKind.MOVIES -> return 1
                BrowseKind.SERIES -> return 2
                else -> Unit
            }
            is Dest.Discover -> return 3
            is Dest.SeededBrowse -> if (d.activeNav in 0..3) return d.activeNav
            else -> Unit
        }
    }
    return -1
}
