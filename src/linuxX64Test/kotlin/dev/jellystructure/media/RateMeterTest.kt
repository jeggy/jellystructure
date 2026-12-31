package dev.jellystructure.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-11744 (DEB-11476, FR-12.6) — Intro & credits' time left is measured, never guessed. */
class RateMeterTest {
    @Test
    fun `one sample says nothing and the second measures the pace`() {
        val m = RateMeter()
        assertNull(m.note("j", 1, 10, 0), "the first sample is the starting line")
        assertEquals(210L, m.note("j", 3, 10, 60_000), "2 episodes in 60 s, 7 left")
    }

    @Test
    fun `a phase that starts over starts a new line`() {
        val m = RateMeter()
        m.note("j", 1, 10, 0); m.note("j", 5, 10, 40_000)
        assertNull(m.note("j", 0, 10, 50_000), "the count fell: a new pass")
        assertNull(m.note("j", 0, 12, 60_000), "the total changed: a new pass")
    }

    @Test
    fun `a finished phase and a forgotten job have no estimate`() {
        val m = RateMeter()
        m.note("j", 0, 4, 0)
        assertNull(m.note("j", 4, 4, 10_000))
        m.forget("j")
        assertNull(m.etaSeconds("j"))
        assertNull(m.secondsPerUnit("j"))
    }

    @Test
    fun `seconds a unit are the average since the line began`() {
        val m = RateMeter()
        m.note("j", 0, 10, 0); m.note("j", 4, 10, 240_000)
        assertEquals(60L, m.secondsPerUnit("j"))
        assertEquals(360L, m.etaSeconds("j"))
    }

    @Test
    fun `the fingerprint detail names its episode count and a correlation line does not`() {
        assertEquals(3 to 10, SegmentDetail.position("fingerprinting Show S01E03 (3/10)"))
        assertEquals(2 to 5, SegmentDetail.position("outro-fingerprinting Show S01E02 (2/5)"))
        assertNull(SegmentDetail.position("correlating 2/9 (Show S01E01 × Show S01E02)"))
        assertNull(SegmentDetail.position(null))
        assertNull(SegmentDetail.position("fingerprinting x (11/10)"))
    }
}
