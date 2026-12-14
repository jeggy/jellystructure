package dev.jellystructure.shared.tv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-5843 (FR-1) — the "Are you still watching?" rule. */
class StillWatchingTest {
    private val min = 60_000L

    private val n = STILL_WATCHING_EPISODES

    @Test
    fun `the first episodes play on their own and the next one asks`() {
        val s = StillWatching(tvClass = false)
        s.onInput(0L)
        repeat(n - 1) { assertFalse(s.decide((it + 1) * 6 * min), "advance ${it + 1}") }
        assertTrue(s.decide(n * 6 * min), "the ask")
    }

    @Test
    fun `an ask does not count as an advance`() {
        val s = StillWatching(tvClass = false)
        repeat(n - 1) { s.decide(0L) }
        assertTrue(s.decide(0L))
        assertTrue(s.decide(0L))
        assertEquals(n - 1, s.unattended)
    }

    @Test
    fun `a TV needs 90 minutes since the last input as well`() {
        val s = StillWatching(tvClass = true)
        s.onInput(0L)
        repeat(n) { assertFalse(s.decide((it + 1) * 6 * min), "short episodes inside an hour do not ask on a TV") }
        assertFalse(s.decide(89 * min))
        assertTrue(s.decide(90 * min))
    }

    @Test
    fun `phone web and desktop ignore the clock`() {
        val s = StillWatching(tvClass = false)
        s.onInput(0L)
        repeat(n - 1) { assertFalse(s.decide(it + 1L)) }
        assertTrue(s.decide(n.toLong()))
    }

    @Test
    fun `input zeroes the count and the clock`() {
        val s = StillWatching(tvClass = true)
        s.onInput(0L)
        repeat(n - 1) { s.decide(10 * min) }
        s.onInput(100 * min)
        assertEquals(0, s.unattended)
        assertEquals(100 * min, s.lastInputMs)
        repeat(n - 1) { assertFalse(s.decide((120 + it) * min)) }
        assertFalse(s.decide(160 * min), "only 60 minutes since the input")
        assertTrue(s.decide(190 * min))
    }

    @Test
    fun `one input during the last unattended episode pushes the ask a full run on`() {
        val s = StillWatching(tvClass = false)
        repeat(n - 1) { assertFalse(s.decide(0L)) }
        s.onInput(0L)
        repeat(n - 1) { assertFalse(s.decide(0L)) }
        assertTrue(s.decide(0L))
    }

    @Test
    fun `the pure rule matches the constants`() {
        assertFalse(stillWatchingDue(0, STILL_WATCHING_TV_MS, tvClass = false))
        assertFalse(stillWatchingDue(1, STILL_WATCHING_TV_MS, tvClass = false))
        assertTrue(stillWatchingDue(STILL_WATCHING_EPISODES - 1, 0L, tvClass = false))
        assertFalse(stillWatchingDue(STILL_WATCHING_EPISODES - 1, STILL_WATCHING_TV_MS - 1, tvClass = true))
        assertTrue(stillWatchingDue(STILL_WATCHING_EPISODES - 1, STILL_WATCHING_TV_MS, tvClass = true))
        assertEquals(30 * min, STILL_WATCHING_CLOSE_MS)
    }

    @Test
    fun `0 is never due whatever has been counted and however long since input`() {
        assertFalse(stillWatchingDue(0, 0L, tvClass = false, episodes = 0))
        assertFalse(stillWatchingDue(500, STILL_WATCHING_TV_MS * 10, tvClass = false, episodes = 0))
        assertFalse(stillWatchingDue(500, STILL_WATCHING_TV_MS * 10, tvClass = true, episodes = 0))
        val s = StillWatching(tvClass = false)
        repeat(40) { assertFalse(s.decide(0L, episodes = 0)) }
        assertEquals(40, s.unattended, "the count goes on, harmlessly")
    }

    @Test
    fun `3 and 5 are due at the third and the fifth unattended advance`() {
        for (count in listOf(3, 5)) {
            assertFalse(stillWatchingDue(count - 2, 0L, tvClass = false, episodes = count))
            assertTrue(stillWatchingDue(count - 1, 0L, tvClass = false, episodes = count))
            val s = StillWatching(tvClass = false)
            repeat(count - 1) { assertFalse(s.decide(0L, count), "advance ${it + 1} of $count") }
            assertTrue(s.decide(0L, count))
        }
    }

    @Test
    fun `the TV clock still applies with a shorter count`() {
        assertFalse(stillWatchingDue(2, STILL_WATCHING_TV_MS - 1, tvClass = true, episodes = 3))
        assertTrue(stillWatchingDue(2, STILL_WATCHING_TV_MS, tvClass = true, episodes = 3))
    }

    @Test
    fun `no count given is the household default of 10`() {
        assertEquals(10, STILL_WATCHING_EPISODES)
        assertTrue(stillWatchingDue(9, 0L, tvClass = false))
        assertFalse(stillWatchingDue(8, 0L, tvClass = false))
    }

    @Test
    fun `any number snaps to 0 or 3 or 5 or 10`() {
        val expected = mapOf(
            Int.MIN_VALUE to 0, -1 to 0, 0 to 0, 1 to 3, 2 to 3, 3 to 3, 4 to 5, 5 to 5, 6 to 5, 7 to 5,
            8 to 10, 9 to 10, 10 to 10, 11 to 10, 1000 to 10, Int.MAX_VALUE to 10,
        )
        for ((input, want) in expected) assertEquals(want, snapStillWatchingEpisodes(input), "snap($input)")
        assertEquals(STILL_WATCHING_OPTIONS.toSet(), expected.values.toSet())
    }
}
