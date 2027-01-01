package dev.jellystructure.media

import dev.jellystructure.media.AvShiftFixtures.hash
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11781 (FR-4 step 2, acceptance 6) — the proof that a shifted copy is the same file with its sound moved: every pass
 * and fail case, both signs, over packet lists. Tolerances are the amendment's (2027-01-01): 2 ms, and a shift earlier may
 * lose only the leading packets below zero (mkvmerge drops them, ffmpeg keeps them).
 */
class AvShiftProofTest {
    private val moved = setOf(1, 2)

    private fun check(copy: AvProbed, shift: Long, original: AvProbed = AvShiftFixtures.original(), tag: Long = shift, movedSet: Set<Int> = moved) =
        AvShiftProof.check(original, copy, movedSet, shift, tag)

    @Test
    fun `a correct shift later passes — two tracks moved the third the picture and the subtitle untouched`() {
        assertNull(check(AvShiftFixtures.shifted(moved, 160), 160))
    }

    @Test
    fun `a correct shift earlier passes with the leading packets below zero dropped mkvmerge`() {
        val copy = AvShiftFixtures.shifted(moved, -200)
        assertTrue(copy.packets[1]!!.size < 188, "the fixture drops the packets below zero")
        assertNull(check(copy, -200, tag = -200))
    }

    @Test
    fun `a correct shift earlier passes with every packet kept ffmpeg writes them into the edit list`() {
        assertNull(check(AvShiftFixtures.shifted(moved, -200, dropBelowZero = false), -200, tag = -200))
    }

    @Test
    fun `two milliseconds of rounding is inside the bar three is not`() {
        assertNull(check(AvShiftFixtures.shifted(moved, 160, jitter = 2), 160))
        assertNotNull(check(AvShiftFixtures.shifted(moved, 160, jitter = 3), 160))
    }

    @Test
    fun `a wrong amount fails — the copy moved 120 where 160 was asked`() {
        val why = check(AvShiftFixtures.shifted(moved, 120), 160)
        assertNotNull(why)
        assertTrue(why.contains("packet"), why)
    }

    @Test
    fun `a wrong sign fails`() {
        assertNotNull(check(AvShiftFixtures.shifted(moved, -160), 160))
    }

    @Test
    fun `one video packet altered fails`() {
        val copy = AvShiftFixtures.shifted(moved, 160, edit = { s, i, t, h -> if (s == 0 && i == 70) t to (h xor 1L) else t to h })
        assertTrue(check(copy, 160)!!.contains("video stream 0's packet 71 differs"))
    }

    @Test
    fun `an audio packet dropped past zero fails — only the leading ones below zero may go`() {
        val copy = AvShiftFixtures.shifted(moved, 160, edit = { s, i, t, h -> if (s == 1 && i == 90) null else t to h })
        assertTrue(check(copy, 160)!!.contains("audio stream 1 has 187 packets, the original 188"))
    }

    @Test
    fun `one packet more than those below zero fails on a shift earlier`() {
        val copy = AvShiftFixtures.shifted(moved, -200, edit = { s, i, t, h -> if (s == 1 && i == 7) null else t to h })   // packets 0..6 (0..192 ms) are below zero; the eighth is one too many
        assertNotNull(check(copy, -200, tag = -200))
    }

    @Test
    fun `a moved subtitle fails`() {
        val copy = AvShiftFixtures.shifted(moved, 160, edit = { s, _, t, h -> if (s == 4) (t + 160) to h else t to h })
        assertTrue(check(copy, 160)!!.contains("subtitle stream 4"))
    }

    @Test
    fun `the track that was left in place must not have moved`() {
        val copy = AvShiftFixtures.shifted(moved + 3, 160)
        assertTrue(check(copy, 160)!!.contains("audio stream 3"))
    }

    @Test
    fun `a shifted picture fails`() {
        assertNotNull(check(AvShiftFixtures.shifted(moved + 0, 160), 160))
    }

    @Test
    fun `the picture's own length within a frame — a last packet 60 ms out fails even where its hash is equal`() {
        val copy = AvShiftFixtures.shifted(moved, 160, edit = { s, i, t, h -> if (s == 0 && i == 149) (t + 60) to h else t to h })
        assertNotNull(check(copy, 160))
    }

    @Test
    fun `a different stream list fails — a track lost a language or a title changed a flag flipped`() {
        val fewer = AvShiftFixtures.streams.take(4)
        assertNotNull(check(AvShiftFixtures.shifted(moved, 160, streams = fewer), 160))
        val relabelled = AvShiftFixtures.streams.map { if (it.index == 2) it.copy(language = "swe") else it }
        assertNotNull(check(AvShiftFixtures.shifted(moved, 160, streams = relabelled), 160))
        val retitled = AvShiftFixtures.streams.map { if (it.index == 3) it.copy(title = null) else it }
        assertNotNull(check(AvShiftFixtures.shifted(moved, 160, streams = retitled), 160))
        val flagged = AvShiftFixtures.streams.map { if (it.index == 1) it.copy(isDefault = false) else it }
        assertNotNull(check(AvShiftFixtures.shifted(moved, 160, streams = flagged), 160))
    }

    @Test
    fun `the tag must read the total — a second shift of 160 on a file at 160 reads 320`() {
        val first = AvShiftFixtures.original(tag = 160)
        val copy = AvShiftFixtures.shifted(moved, 160, tag = 320)
        assertNull(AvShiftProof.check(first, copy, moved, 160, 320))
        assertTrue(AvShiftProof.check(first, AvShiftFixtures.shifted(moved, 160, tag = 160), moved, 160, 320)!!.contains("its tag reads 160 where 320 belongs"))
        assertTrue(AvShiftProof.check(AvShiftFixtures.original(), AvShiftFixtures.shifted(moved, 160, tag = null), moved, 160, 160)!!.contains("its tag reads 0 where 160 belongs"))
    }

    @Test
    fun `nothing named to move is not a proof`() {
        assertNotNull(AvShiftProof.check(AvShiftFixtures.original(), AvShiftFixtures.original(), emptySet(), 160, 160))
    }

    @Test
    fun `the packet list and probe are read as ffprobe prints them`() {
        val packets = HashMap<Int, AvPacketList>()
        assertTrue(AvShiftProof.addPacketLine("1,-0.023220,-0.023220,SHA256:" + "ab".repeat(32), packets))
        assertTrue(AvShiftProof.addPacketLine("0,N/A,0.080000,SHA256:" + "00".repeat(32), packets))
        assertEquals(-23L, packets[1]!!.times[0])
        assertEquals(80L, packets[0]!!.times[0])
        assertEquals("abababababababab".toULong(16).toLong(), packets[1]!!.hashes[0])
        assertTrue(!AvShiftProof.addPacketLine("not a packet", packets))

        val (streams, tag) = AvShiftProof.parseProbe(AvShiftFixtures.probeJson(AvShiftFixtures.streams, 160))!!
        assertEquals(AvShiftFixtures.streams, streams)
        assertEquals(160L, tag)
        assertNull(AvShiftProof.parseProbe(AvShiftFixtures.probeJson(AvShiftFixtures.streams, null))!!.second)
        assertEquals(setOf(1, 3), AvShiftProof.streamIndexesOf(AvShiftFixtures.streams, listOf("0:a:0", "0:a:2")))
        assertEquals(hash(1, 0), AvShiftFixtures.original().packets[1]!!.hashes[0])
    }
}
