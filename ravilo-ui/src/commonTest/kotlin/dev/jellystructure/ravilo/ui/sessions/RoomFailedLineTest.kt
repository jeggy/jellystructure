package dev.jellystructure.ravilo.ui.sessions

import dev.jellystructure.shared.tv.SessionOwner
import dev.jellystructure.shared.tv.SessionTarget
import dev.jellystructure.shared.tv.SessionView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-11017 (R371, amendment 2026-12-27) — *Couldn't add {room}* stays on the remote's state line for 5 s, on the server's clock. */
class RoomFailedLineTest {
    private fun view(room: String?, at: Long?) = SessionView(
        id = "s", revision = 1, owner = SessionOwner("u", "Anna"), kind = "music", target = SessionTarget("cast", "rx", "Lounge", "speaker"),
        state = "playing", roomFailed = room, roomFailedAt = at)

    @Test fun `shown for five seconds from the server's stamp`() {
        // The list arrived at the phone's 100_000 ms, when the server's clock read 1_000_000; the add failed at 998_000.
        assertEquals("Guest room", roomFailedShown(view("Guest room", 998_000), 1_000_000, 100_000, 100_000))
        assertEquals("Guest room", roomFailedShown(view("Guest room", 998_000), 1_000_000, 100_000, 102_999))
        assertNull(roomFailedShown(view("Guest room", 998_000), 1_000_000, 100_000, 103_000), "5 s after the stamp it is gone")
    }

    @Test fun `a phone whose own clock is far off still reads the server's`() {
        assertEquals("Guest room", roomFailedShown(view("Guest room", 999_000), 1_000_000, 5_000_000_000, 5_000_001_000))
        assertNull(roomFailedShown(view("Guest room", 999_000), 1_000_000, 5_000_000_000, 5_000_006_000))
    }

    @Test fun `nothing failed, or no stamp, says nothing`() {
        assertNull(roomFailedShown(view(null, null), 1_000_000, 0, 0))
        assertNull(roomFailedShown(view("Guest room", null), 1_000_000, 0, 0))
    }

    @Test fun `an older server with no clock falls back to the phone's`() {
        assertEquals("Guest room", roomFailedShown(view("Guest room", 50_000), 0, 0, 52_000))
        assertNull(roomFailedShown(view("Guest room", 50_000), 0, 0, 56_000))
    }
}
