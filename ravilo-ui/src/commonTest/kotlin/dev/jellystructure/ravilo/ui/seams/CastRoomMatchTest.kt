package dev.jellystructure.ravilo.ui.seams

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-1959 (R371, FR-R371-4/-5) — which Cast device on the network a room is. */
class CastRoomMatchTest {
    private fun dev(id: String, name: String, group: Boolean = false) = CastRoomCandidate(id, name, group)
    private val lounge = dev("id-lounge", "Lounge")
    private val study = dev("id-study", "Study")
    private val all = listOf(lounge, study, dev("id-all", "Lounge", group = true))

    @Test fun `a room is matched by its device id first`() {
        val m = matchCastRoom(all, "id-study", "Lounge")!!
        assertEquals(study, m.candidate); assertEquals(RoomMatchBy.ID, m.by)
    }

    @Test fun `with no id match the room's name finds it, and never a group of that name`() {
        val m = matchCastRoom(all, "unknown", "Lounge")!!
        assertEquals(lounge, m.candidate); assertEquals(RoomMatchBy.NAME, m.by)
    }

    @Test fun `no id and no name is no match`() {
        assertNull(matchCastRoom(all, "unknown", null))
        assertNull(matchCastRoom(all, "unknown", "Attic"))
        assertNull(matchCastRoom(listOf(all.last()), "id-all", "Lounge"))
    }
}
