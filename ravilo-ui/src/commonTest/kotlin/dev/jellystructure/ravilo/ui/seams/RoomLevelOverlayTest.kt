package dev.jellystructure.ravilo.ui.seams

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-8110 (FR-R371-4, one-remote FR-11.5) — a room's read-out is the level its speaker answered. */
class RoomLevelOverlayTest {
    @Test fun `a room the speaker rounded to its own step reads that step, not the request`() {
        val o = RoomLevelOverlay()
        o.record("r1", requested = 16, answered = 29, routeNow = 16)
        assertEquals(29, o.level("r1", 16))
        assertEquals(29, o.level("r1", 16))
    }

    @Test fun `a route that moved on its own is the fresher read`() {
        val o = RoomLevelOverlay()
        o.record("r1", 16, 29, 16)
        assertEquals(55, o.level("r1", 55))
        assertEquals(16, o.level("r1", 16))
    }

    @Test fun `a room with no answer reads the route, and a missing level stays missing`() {
        val o = RoomLevelOverlay()
        assertEquals(40, o.level("r1", 40))
        assertNull(o.level("r1", null))
    }

    @Test fun `a later answer replaces the earlier`() {
        val o = RoomLevelOverlay()
        o.record("r1", 16, 29, 16)
        o.record("r1", 16, 23, 16)
        assertEquals(23, o.level("r1", 16))
    }

    /** DEB-9270 (FR-R371-5) — a muted room whose route flickers and then settles back on its old level stays muted. */
    @Test fun `a muted room stays muted when the route returns to the level it had before the write`() {
        val o = RoomLevelOverlay()
        o.record("r1", requested = 0, answered = 0, routeNow = 3, routeBefore = 4)
        assertEquals(0, o.level("r1", 3))
        assertEquals(0, o.level("r1", 4))
        assertEquals(0, o.level("r1", 0))
        assertEquals(0, o.level("r1", 4))
    }

    @Test fun `a level the route never showed around the write still wins`() {
        val o = RoomLevelOverlay()
        o.record("r1", 0, 0, routeNow = 4, routeBefore = 4)
        assertEquals(37, o.level("r1", 37))
        assertEquals(4, o.level("r1", 4))
    }
}
