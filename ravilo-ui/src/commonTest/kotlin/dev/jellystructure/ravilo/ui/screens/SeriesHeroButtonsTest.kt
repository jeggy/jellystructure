package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.screens.SeriesHeroButton.ANOTHER
import dev.jellystructure.ravilo.ui.screens.SeriesHeroButton.MORE
import dev.jellystructure.ravilo.ui.screens.SeriesHeroButton.PRIMARY
import dev.jellystructure.ravilo.ui.screens.SeriesHeroButton.SHUFFLE
import dev.jellystructure.ravilo.ui.screens.SeriesHeroButton.TRAILER
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-10861 (FR-28), DEB-11497 (FR-30) — the series hero's row on the TV and the computer: which buttons, in which order. *My List* is
 * not a button and *More* is always the last one; *Trailer* never moves into *More*. The walk through them is `SeriesDetailFocusTest`.
 */
class SeriesHeroButtonsTest {
    private fun row(another: Boolean = false, shuffle: Boolean = false, trailer: Boolean = false, primary: Boolean = true) =
        seriesHeroButtons(hasPrimary = primary, another = another, shuffle = shuffle, trailer = trailer)

    @Test fun `1 — a series of 9 or more episodes with nothing else reads Play, Shuffle, More`() {
        val r = row(shuffle = true)
        assertEquals(listOf(PRIMARY, SHUFFLE, MORE), r.buttons)
        assertFalse(r.trailerInMore)
    }

    @Test fun `2 — a trailer stays a button between Shuffle and More`() {
        val r = row(shuffle = true, trailer = true)
        assertEquals(listOf(PRIMARY, SHUFFLE, TRAILER, MORE), r.buttons)
        assertFalse(r.trailerInMore)
    }

    @Test fun `3 — the Surprise me page with Shuffle and a trailer is Resume, Another one, Shuffle, Trailer, More`() {
        val r = row(another = true, shuffle = true, trailer = true)
        assertEquals(listOf(PRIMARY, ANOTHER, SHUFFLE, TRAILER, MORE), r.buttons)
        assertFalse(r.trailerInMore)
    }

    @Test fun `4 — a series of fewer than 9 episodes has no Shuffle, so Right from Play is More`() {
        assertEquals(listOf(PRIMARY, MORE), row().buttons)
        assertEquals(listOf(PRIMARY, ANOTHER, MORE), row(another = true).buttons)
    }

    @Test fun `a series with nothing to play has no primary button and More is its first stop`() {
        assertEquals(listOf(MORE), row(primary = false).buttons)
        assertEquals(listOf(ANOTHER, SHUFFLE, TRAILER, MORE), row(primary = false, another = true, shuffle = true, trailer = true).buttons)
    }

    @Test fun `no combination has a My List button, More is last, Trailer never moves into More, and the row is never wider than five`() {
        for (a in listOf(false, true)) for (s in listOf(false, true)) for (t in listOf(false, true)) for (p in listOf(false, true)) {
            val r = row(a, s, t, p)
            val why = "another=$a shuffle=$s trailer=$t primary=$p"
            assertEquals(MORE, r.buttons.last(), why)
            assertEquals(1, r.buttons.count { it == MORE }, why)
            assertFalse(r.trailerInMore, why)
            assertEquals(t, TRAILER in r.buttons, why)
            assertTrue(r.buttons.size <= SERIES_HERO_MAX_BUTTONS, why)
        }
    }
}
