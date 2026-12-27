package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.screens.SeriesHeroButton.ANOTHER
import dev.jellystructure.ravilo.ui.screens.SeriesHeroButton.MORE
import dev.jellystructure.ravilo.ui.screens.SeriesHeroButton.MY_LIST
import dev.jellystructure.ravilo.ui.screens.SeriesHeroButton.PRIMARY
import dev.jellystructure.ravilo.ui.screens.SeriesHeroButton.SHUFFLE
import dev.jellystructure.ravilo.ui.screens.SeriesHeroButton.TRAILER
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-10861 (FR-28) — the series hero's row on the TV and the computer: which buttons, in which order, and when *Trailer* moves into
 * *More*. The six combinations of the spec's *Tests* block; the walk through them is `SeriesDetailFocusTest`.
 */
class SeriesHeroButtonsTest {
    private fun row(another: Boolean = false, shuffle: Boolean = false, trailer: Boolean = false, continueItem: Boolean = false, primary: Boolean = true) =
        seriesHeroButtons(hasPrimary = primary, another = another, shuffle = shuffle, trailer = trailer, hasContinueItem = continueItem)

    @Test fun `1 — a series of 9 or more episodes with nothing else reads Play, Shuffle, My List`() {
        val r = row(shuffle = true)
        assertEquals(listOf(PRIMARY, SHUFFLE, MY_LIST), r.buttons)
        assertFalse(r.trailerInMore)
    }

    @Test fun `2 — Shuffle sits between the primary button and My List, with a trailer and a Continue Watching item the row is five and Trailer stays a button`() {
        val r = row(shuffle = true, trailer = true, continueItem = true)
        assertEquals(listOf(PRIMARY, SHUFFLE, MY_LIST, TRAILER, MORE), r.buttons)
        assertFalse(r.trailerInMore)
    }

    @Test fun `3 — a Surprise me page with a trailer and no Continue Watching item is five buttons with no More`() {
        val r = row(another = true, shuffle = true, trailer = true)
        assertEquals(listOf(PRIMARY, ANOTHER, SHUFFLE, MY_LIST, TRAILER), r.buttons)
        assertFalse(r.trailerInMore)
    }

    @Test fun `4 — a Surprise me page with Shuffle, a trailer and a Continue Watching item would be six, so Trailer is the first row of More`() {
        val r = row(another = true, shuffle = true, trailer = true, continueItem = true)
        assertEquals(listOf(PRIMARY, ANOTHER, SHUFFLE, MY_LIST, MORE), r.buttons)
        assertTrue(r.trailerInMore)
    }

    @Test fun `5 — a series of fewer than 9 episodes has no Shuffle, so Right from Play is My List`() {
        assertEquals(listOf(PRIMARY, MY_LIST), row().buttons)
        assertEquals(listOf(PRIMARY, ANOTHER, MY_LIST), row(another = true).buttons)
    }

    @Test fun `6 — a Surprise me page without Shuffle keeps Trailer a button with More after it`() {
        val r = row(another = true, trailer = true, continueItem = true)
        assertEquals(listOf(PRIMARY, ANOTHER, MY_LIST, TRAILER, MORE), r.buttons)
        assertFalse(r.trailerInMore)
    }

    @Test fun `a series with nothing to play has no primary button and is never wider than five`() {
        val r = row(primary = false, another = true, shuffle = true, trailer = true, continueItem = true)
        assertEquals(listOf(ANOTHER, SHUFFLE, MY_LIST, TRAILER, MORE), r.buttons)
        assertFalse(r.trailerInMore)
        for (a in listOf(false, true)) for (s in listOf(false, true)) for (t in listOf(false, true)) for (c in listOf(false, true)) for (p in listOf(false, true)) {
            assertTrue(row(a, s, t, c, p).buttons.size <= SERIES_HERO_MAX_BUTTONS, "another=$a shuffle=$s trailer=$t continue=$c primary=$p")
        }
    }
}
