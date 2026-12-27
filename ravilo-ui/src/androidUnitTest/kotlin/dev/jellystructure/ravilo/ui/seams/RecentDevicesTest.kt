package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.ravilo.castv2.CastDevice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-10906 (DEB-8494 FR-22) — a speaker the discovery lost in the last 30 s stays choosable from its last record. */
class RecentDevicesTest {
    private var now = 1_000L
    private val recent = RecentDevices(30_000L) { now }
    private fun speaker(id: String, name: String = "Stue", host: String = "10.0.0.5") = CastDevice(id, name, "Google Home", host, 8009, 4, null)

    @Test fun `a speaker the discovery lost is found from its last record for 30 s and not after`() {
        val stue = speaker("a")
        recent.observe(listOf(stue))
        recent.observe(emptyList())            // the list empties, as it does for about 2 s
        now += 29_000
        assertEquals(stue, recent.find("a"))
        now += 1_001
        assertNull(recent.find("a"))
    }

    @Test fun `a speaker never seen is not found`() {
        recent.observe(listOf(speaker("a")))
        assertNull(recent.find("b"))
    }

    @Test fun `a speaker that is found again takes its new record at once`() {
        recent.observe(listOf(speaker("a", host = "10.0.0.5")))
        now += 2_000
        recent.observe(listOf(speaker("a", host = "10.0.0.9")))
        assertEquals("10.0.0.9", recent.find("a")!!.host)
    }

    @Test fun `gone is what was lost inside the window, with the time left for the first to expire`() {
        val a = speaker("a"); val b = speaker("b", "Gæsteværelse")
        recent.observe(listOf(a, b))
        now += 10_000
        recent.observe(listOf(b))              // a is lost
        now += 5_000
        val (gone, left) = recent.gone(listOf(b))
        assertEquals(listOf(a), gone)
        assertEquals(15_000L, left, "a was last seen 15 s ago: 15 s of its 30 are left")
        now += 15_001
        assertEquals(emptyList(), recent.gone(listOf(b)).first)
        assertNull(recent.gone(listOf(b)).second)
    }

    @Test fun `a speaker that is there is never gone`() {
        val a = speaker("a")
        recent.observe(listOf(a))
        now += 5_000
        assertTrue(recent.gone(listOf(a)).first.isEmpty())
    }

    @Test fun `the name outlives the window, for the line about a speaker that is not in the list`() {
        recent.observe(listOf(speaker("a", "Stue")))
        now += 10 * 60_000
        assertNull(recent.find("a"))
        assertEquals("Stue", recent.nameOf("a"))
        assertNull(recent.nameOf("zzz"))
    }

    @Test fun `a stop of the discovery forgets everything`() {
        recent.observe(listOf(speaker("a")))
        recent.clear()
        assertNull(recent.find("a"))
        assertNull(recent.nameOf("a"))
    }
}

/** DEB-10906 (FR-22) — the picker's rows keep a speaker the discovery has just lost, after the ones that are there. */
class SoundSpeakersWithRecentTest {
    private fun speaker(id: String, name: String) = CastDevice(id, name, "Google Home", "10.0.0.5", 8009, 4, null)

    @Test fun `a lost speaker keeps its row at the end`() {
        val rows = soundSpeakersWithRecent(listOf(speaker("b", "Gæsteværelse")), listOf(speaker("a", "Stue")), null)
        assertEquals(listOf("b", "a"), rows.map { it.castDeviceId })
    }

    @Test fun `nothing lost is the list as it was`() {
        val here = listOf(speaker("a", "Stue"))
        assertEquals(soundSpeakersOf(here, null), soundSpeakersWithRecent(here, emptyList(), null))
    }
}
