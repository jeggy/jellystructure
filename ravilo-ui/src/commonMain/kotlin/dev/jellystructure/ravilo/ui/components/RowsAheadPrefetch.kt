package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListPrefetchScope
import androidx.compose.foundation.lazy.LazyListPrefetchStrategy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.layout.LazyLayoutPrefetchState
import androidx.compose.foundation.lazy.layout.NestedPrefetchScope
import androidx.compose.foundation.lazy.layout.PrefetchScheduler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import dev.jellystructure.ravilo.ui.isTvPlatform

/**
 * DEB-9978 — a lazy column that composes the next [ahead] items past its last one before a scroll needs them, and does so
 * while the page stands still as well.
 *
 * The stock strategy composes one item ahead and only once a scroll has begun. A page of rows where one Down moves the
 * list by two rows then meets both rows in the scroll's first two frames and composes them there: on the Stue TV a row
 * and its tiles are 50–60 ms of UI-thread work, so Home's first Down held the picture still for 7–12 refreshes. With the
 * rows composed in idle time beforehand those frames only place what is already there.
 *
 * Nothing drawn differs: the items are the same items, composed earlier.
 */
@OptIn(ExperimentalFoundationApi::class)
internal class RowsAheadPrefetchStrategy(
    private val ahead: Int = 2,
    /** When the work runs: the platform's idle time unless a test hands in its own. */
    override val prefetchScheduler: PrefetchScheduler? = null,
) : LazyListPrefetchStrategy {
    private var forward = true
    private val handles = HashMap<Int, LazyLayoutPrefetchState.PrefetchHandle>()

    override fun LazyListPrefetchScope.onScroll(delta: Float, layoutInfo: LazyListLayoutInfo) {
        val visible = layoutInfo.visibleItemsInfo
        if (visible.isEmpty()) return
        if (delta != 0f && (delta < 0f) != forward) {
            // the other way now: what was composed ahead is behind, and the stock strategy lets go of it here too
            cancelAll()
            forward = delta < 0f
        }
        keepAhead(layoutInfo)
        // The nearest one comes on screen within this very scroll step: it must not wait for idle time.
        if (forward) {
            val last = visible.last()
            val toNext = last.offset + last.size + layoutInfo.mainAxisItemSpacing - layoutInfo.viewportEndOffset
            if (toNext < -delta) handles[last.index + 1]?.markAsUrgent()
        } else {
            val first = visible.first()
            if (layoutInfo.viewportStartOffset - first.offset < delta) handles[first.index - 1]?.markAsUrgent()
        }
    }

    override fun LazyListPrefetchScope.onVisibleItemsUpdated(layoutInfo: LazyListLayoutInfo) {
        if (layoutInfo.visibleItemsInfo.isNotEmpty()) keepAhead(layoutInfo) else cancelAll()
    }

    override fun NestedPrefetchScope.onNestedPrefetch(firstVisibleItemIndex: Int) {
        repeat(2) { schedulePrecomposition(firstVisibleItemIndex + it) }   // the stock count
    }

    private fun LazyListPrefetchScope.keepAhead(layoutInfo: LazyListLayoutInfo) {
        val visible = layoutInfo.visibleItemsInfo
        val wanted = wantedIndices(visible.first().index, visible.last().index, layoutInfo.totalItemsCount, forward, ahead)
        if (handles.isNotEmpty()) {
            val it = handles.entries.iterator()
            while (it.hasNext()) {
                val e = it.next()
                if (e.key !in wanted) { e.value.cancel(); it.remove() }   // on screen by now (a no-op), or no longer ahead
            }
        }
        for (i in wanted) if (i !in handles) handles[i] = schedulePrefetch(i)
    }

    private fun cancelAll() {
        handles.values.forEach { it.cancel() }
        handles.clear()
    }

    /** The column has left the composition and its rows composed ahead went with it: the next column asks afresh. */
    fun letGo() = cancelAll()
}

/** The indices [ahead] past the visible ones in the scroll's direction, nearest first, inside the list. */
internal fun wantedIndices(firstVisible: Int, lastVisible: Int, total: Int, forward: Boolean, ahead: Int): IntRange =
    if (forward) (lastVisible + 1)..minOf(lastVisible + ahead, total - 1)
    else maxOf(firstVisible - ahead, 0)..(firstVisible - 1)

/**
 * DEB-9978 — Home's column. On a TV one Down from the hero moves the page by two rows, so two are kept composed ahead;
 * a handset's and a computer's page moves under a finger or a wheel and keeps the stock strategy it was measured with.
 *
 * Home's store outlives the page, and so does [state]: the page calls [Attach] where it draws the column, so that after
 * Back the rows ahead are composed again rather than taken as still there.
 */
@OptIn(ExperimentalFoundationApi::class)
internal class HomeColumn(tv: Boolean = isTvPlatform, prefetchScheduler: PrefetchScheduler? = null) {
    private val rowsAhead = if (tv) RowsAheadPrefetchStrategy(ahead = 2, prefetchScheduler) else null
    val state: LazyListState = if (rowsAhead != null) LazyListState(prefetchStrategy = rowsAhead) else LazyListState()

    @Composable fun Attach() {
        DisposableEffect(this) { onDispose { rowsAhead?.letGo() } }
    }
}
