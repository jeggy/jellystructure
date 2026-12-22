package dev.jellystructure.ravilo.ui.focus

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * R365 (FR-R365-5), DEB-9887 (FR-4) — a one-shot return of focus to a control of the bar (the avatar, Search) on the
 * page a page was opened from. The app frame keeps one per control and tells it about every push and reset; the bar of
 * the page it [isOfferedTo] takes focus and [spend]s it.
 *
 * Pages are compared by identity: the same destination twice on the stack is two pages.
 */
class BarReturn<T : Any> {
    private var page by mutableStateOf<T?>(null)

    /** The page [under] opened a page from this control: Back to it lands here. */
    fun waitOn(under: T) { page = under }

    /** Focus landed (or the stack was reset): nothing waits any more. */
    fun spend() { page = null }

    /**
     * A page is being pushed over [top]. A push from the page the return waits on goes somewhere else and drops it;
     * a push from a page above it leaves it waiting underneath.
     */
    fun pushedFrom(top: T?) { if (page != null && page === top) page = null }

    /** Only to the page it waits on, and only while that page is the top (never while it slides out underneath). */
    fun isOfferedTo(dest: T, top: T?): Boolean = page != null && page === dest && top === dest
}
