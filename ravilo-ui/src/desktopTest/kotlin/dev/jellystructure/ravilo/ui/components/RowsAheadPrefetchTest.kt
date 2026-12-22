package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.layout.PrefetchRequest
import androidx.compose.foundation.lazy.layout.PrefetchRequestScope
import androidx.compose.foundation.lazy.layout.PrefetchScheduler
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * DEB-9978 — Home's column on a TV composes two rows ahead of where a scroll is going, and does so before the first key.
 * The stock strategy composes one, and none until a scroll has begun: the Stue TV's first Down from the hero then composed
 * two rows inside the scroll's first two frames (51–71 ms each) and the picture stood still for 8–12 refreshes.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalFoundationApi::class)
class RowsAheadPrefetchTest {
    @Test fun `the rows wanted are the next ones in the scroll's direction, inside the list`() {
        assertEquals(listOf(2, 3), wantedIndices(firstVisible = 0, lastVisible = 1, total = 10, forward = true, ahead = 2).toList())
        assertEquals(listOf(9), wantedIndices(firstVisible = 6, lastVisible = 8, total = 10, forward = true, ahead = 2).toList(), "one row left")
        assertEquals(emptyList(), wantedIndices(firstVisible = 7, lastVisible = 9, total = 10, forward = true, ahead = 2).toList(), "the list's end")
        assertEquals(listOf(2, 3), wantedIndices(firstVisible = 4, lastVisible = 6, total = 10, forward = false, ahead = 2).toList())
        assertEquals(listOf(0), wantedIndices(firstVisible = 1, lastVisible = 3, total = 10, forward = false, ahead = 2).toList(), "one row left above")
        assertEquals(emptyList(), wantedIndices(firstVisible = 0, lastVisible = 2, total = 10, forward = false, ahead = 2).toList(), "the list's top")
        assertEquals(emptyList(), wantedIndices(firstVisible = 0, lastVisible = 0, total = 1, forward = true, ahead = 2).toList(), "a list of one")
    }

    // A unit test has no idle time between frames, so the platform's scheduler never runs: this one keeps what the column
    // asked for and the test runs it between two frames, with all the time it wants.
    private class Idle : PrefetchScheduler {
        val asked = ArrayDeque<PrefetchRequest>()
        override fun schedulePrefetch(prefetchRequest: PrefetchRequest) { asked += prefetchRequest }
        fun run() {
            val unhurried = object : PrefetchRequestScope { override fun availableTimeNanos() = Long.MAX_VALUE }
            while (asked.isNotEmpty()) with(asked.removeFirst()) { while (unhurried.execute()) Unit }
        }
    }
    private val idle = Idle()

    // Twenty rows of 100 px in a column 250 px tall: rows 0, 1 and 2 are on screen. [live] is what is composed right now.
    private fun ComposeUiTest.column(column: HomeColumn, live: MutableSet<Int>) {
        setContent {
            val px = with(LocalDensity.current) { 1.toDp() }
            column.Attach()
            Box(Modifier.requiredSize(px * 400, px * 250)) {
                LazyColumn(state = column.state) {
                    items(20) { i ->
                        DisposableEffect(Unit) { live += i; onDispose { live -= i } }
                        Box(Modifier.fillMaxWidth().height(px * 100))
                    }
                }
            }
        }
        settle()
    }

    private fun ComposeUiTest.settle() { waitForIdle(); runOnIdle { idle.run() }; waitForIdle() }

    private fun ComposeUiTest.scroll(state: LazyListState, px: Float) {
        runOnIdle { runBlocking { state.scrollBy(px) } }
        settle()
    }

    @Test fun `a TV's Home column has two rows composed past the last one before any scroll`() = runComposeUiTest {
        val live = sortedSetOf<Int>()
        column(HomeColumn(tv = true, idle), live)
        assertEquals(listOf(0, 1, 2, 3, 4), live.toList(), "rows 3 and 4 are below the fold and composed")
    }

    @Test fun `the stock column composes nothing ahead until a scroll has begun`() = runComposeUiTest {
        val live = sortedSetOf<Int>()
        column(HomeColumn(tv = false, idle), live)
        assertEquals(listOf(0, 1, 2), live.toList())
    }

    @Test fun `the two rows ahead follow the scroll, and turn round with it`() = runComposeUiTest {
        val live = sortedSetOf<Int>()
        val home = HomeColumn(tv = true, idle)
        val state = home.state
        column(home, live)
        scroll(state, 300f)   // rows 3, 4 and 5 on screen
        assertEquals(listOf(3, 4, 5), state.layoutInfo.visibleItemsInfo.map { it.index })
        assertEquals(true, live.containsAll(listOf(6, 7)), "rows 6 and 7 are composed ahead: $live")
        assertEquals(false, 8 in live, "and no further: $live")
        scroll(state, -100f)   // back up: rows 2, 3 and 4 on screen
        assertEquals(listOf(2, 3, 4), state.layoutInfo.visibleItemsInfo.map { it.index })
        assertEquals(true, live.containsAll(listOf(0, 1)), "rows 0 and 1 are composed above: $live")
        assertEquals(false, 7 in live, "what was ahead is let go: $live")
    }

    // Home's store outlives the page: Back from a title page composes the column again on the same state.
    @Test fun `a column composed again on the same state has its two rows ahead again`() = runComposeUiTest {
        val live = sortedSetOf<Int>()
        val home = HomeColumn(tv = true, idle)
        val shown = mutableStateOf(true)
        setContent {
            val px = with(LocalDensity.current) { 1.toDp() }
            if (shown.value) Box(Modifier.requiredSize(px * 400, px * 250)) {
                home.Attach()
                LazyColumn(state = home.state) {
                    items(20) { i ->
                        DisposableEffect(Unit) { live += i; onDispose { live -= i } }
                        Box(Modifier.fillMaxWidth().height(px * 100))
                    }
                }
            }
        }
        settle()
        assertEquals(listOf(0, 1, 2, 3, 4), live.toList())
        runOnIdle { shown.value = false }
        settle()
        assertEquals(emptyList(), live.toList(), "the page has gone")
        runOnIdle { shown.value = true }
        settle()
        assertEquals(listOf(0, 1, 2, 3, 4), live.toList(), "rows 3 and 4 are composed ahead again")
    }
}
