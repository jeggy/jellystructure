package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.ravilo.ui.sessions.eventsFeaturesFor
import dev.jellystructure.shared.tv.SessionRoom
import kotlin.test.Test
import dev.jellystructure.ravilo.ui.sessions.unreachableRoomReport
import dev.jellystructure.shared.tv.SessionCommandRequest
import dev.jellystructure.shared.tv.SessionMembersReport
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** R371 (review items 7, 8 and 10) — a room op on the app that holds the link, a relay that joins first, and removals. */
class RoomJoinPlanTest {
    @Test fun `the link holder acts at once`() =
        assertEquals(RoomJoin.ACT, roomOpJoinPlan(CastLinkState.CONNECTED, "c-office", "c-office", seesPlace = true))

    @Test fun `a relay with no link joins the session's Cast device first`() =
        assertEquals(RoomJoin.JOIN, roomOpJoinPlan(CastLinkState.NONE, null, "c-office", seesPlace = true))

    @Test fun `linked to another device or blind to this one it cannot`() {
        assertEquals(RoomJoin.CANNOT, roomOpJoinPlan(CastLinkState.CONNECTED, "c-den", "c-office", seesPlace = true))
        assertEquals(RoomJoin.CANNOT, roomOpJoinPlan(CastLinkState.NONE, null, "c-office", seesPlace = false))
        assertEquals(RoomJoin.CANNOT, roomOpJoinPlan(CastLinkState.CONNECTING, null, "c-office", seesPlace = true))
    }

    @Test fun `only an app that can group declares group control`() {
        assertEquals(setOf("sessions", "session_control", "group_control"), eventsFeaturesFor(isTv = false, obeysSessionCommands = true, groupControl = true))
        assertEquals(setOf("sessions", "session_control"), eventsFeaturesFor(isTv = false, obeysSessionCommands = true, groupControl = false))
        assertEquals(setOf("sessions", "session_control"), eventsFeaturesFor(isTv = true, obeysSessionCommands = true, groupControl = true))
    }

    @Test fun `removing the first room is a move to the next and the last room stops`() {
        val rooms = listOf(SessionRoom("a", "Office"), SessionRoom("b", "Guest room"), SessionRoom("c", "Kitchen"))
        assertEquals(RoomRemoval.MoveTo("b"), removeRoomPlan(rooms, "a"))
        assertEquals(RoomRemoval.Deselect("c"), removeRoomPlan(rooms, "c"))
        assertEquals(RoomRemoval.Stop, removeRoomPlan(rooms.take(1), "a"))
    }

    // DEB-8808 (restores FR-R371-2) — the phone that lists the speaker under another key, or not at all, is not left with a tap that does nothing.
    private fun route(id: String, name: String, key: String = id, kind: String = "speaker") = CastRoute(id, name, false, {}, kind = kind, deviceKey = key)

    @Test fun `a route is found by its key, then by the tail of its id, then by name`() {
        val routes = listOf(route("p:81d2", "Office", key = "c-office"), route("provider:c-den", "Den"), route("p:x9", "Lounge"))
        assertEquals("p:81d2", routeForKey(routes, "c-office")?.id)
        assertEquals("provider:c-den", routeForKey(routes, "c-den")?.id)
        assertEquals("p:x9", routeForKey(routes, "c-lounge", "Lounge")?.id)
        assertNull(routeForKey(routes, "c-lounge"))
        assertNull(routeForKey(routes, null, "Lounge"))
    }

    @Test fun `a group is never taken for a device by its id tail or its name`() {
        val routes = listOf(route("p:c-office", "Office + 1", kind = "group"))
        assertNull(routeForKey(routes, "c-office", "Office + 1"))
    }

    @Test fun `an add this phone cannot act on is reported failed by session, a removal is not`() {
        val add = SessionCommandRequest(op = "add_room", castDeviceId = "c-den")
        assertEquals(SessionMembersReport("", emptyList(), null, "Den", "s-1"), unreachableRoomReport(add, null, "s-1") { "Den" })
        assertEquals("song-1", unreachableRoomReport(add, "song-1", "s-1") { "Den" }?.itemId)
        assertNull(unreachableRoomReport(SessionCommandRequest(op = "remove_room", castDeviceId = "c-den"), null, "s-1") { "Den" })
    }
}
