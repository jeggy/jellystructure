package dev.jellystructure.ravilo.castv2

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** FR-R330-2b (DEB-11263) — a callback loop is cut off; ordinary browsing is untouched. */
class CastBrowseGuardTest {
    @Test fun a_flood_inside_the_window_trips_and_stays_tripped() {
        var t = 0L
        val g = CastBrowseGuard(limit = 200, windowMs = 5_000, now = { t })
        repeat(200) { assertTrue(g.allow()) }
        assertFalse(g.allow())
        t += 60_000
        assertFalse(g.allow(), "tripped stays tripped until reset")
        g.reset()
        assertTrue(g.allow())
    }

    @Test fun a_household_rate_never_trips() {
        var t = 0L
        val g = CastBrowseGuard(limit = 200, windowMs = 5_000, now = { t })
        repeat(5_000) { t += 100; assertTrue(g.allow()) }   // 10 a second: 50 per window
    }
}

class JmdnsCastBrowserFloodTest {
    private fun device(i: Int) = CastDevice.fromTxt(mapOf("id" to "d$i", "fn" to "Speaker $i", "md" to "Google Home", "ca" to "5", "rs" to ""), "10.0.0.$i", 8009)!!

    @Test fun ten_thousand_callbacks_trip_once_and_ask_for_at_most_the_limit() {
        var asks = 0
        var trips = 0
        val core = CastBrowseCore(CastBrowseGuard(limit = 200, windowMs = 5_000, now = { 0L }), { asks++ }, { trips++ }, {})
        repeat(10_000) { core.added("flood-$it") }
        assertEquals(1, trips)
        assertEquals(200, asks)
    }

    @Test fun a_resolved_device_is_not_asked_about_again_and_retries_survive_a_remove() {
        val asked = ArrayList<String>()
        var listed = emptyList<CastDevice>()
        val core = CastBrowseCore(CastBrowseGuard(), { asked += it }, {}, { listed = it })
        core.resolved("a", device(1))
        core.added("a")
        assertEquals(emptyList(), asked)
        assertEquals(1, listed.size)
        repeat(6) { core.resolved("b", null); core.removed("b") }
        assertEquals(3, asked.count { it == "b" }, "three re-asks, however often the service is removed and added")
    }
}
