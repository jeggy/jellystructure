package dev.jellystructure.ravilo.ui.sessions

import dev.jellystructure.ravilo.ui.music.MusicToasts
import dev.jellystructure.shared.tv.SessionOwner
import dev.jellystructure.shared.tv.SessionTarget
import dev.jellystructure.shared.tv.SessionView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** DEB-7939 (FR-R372-2) — a move that never reaches its new place says *Couldn't move to {place}*, once, on any remote. */
class MoveFailedToastTest {
    private fun view(id: String = "ps-1", moveFailed: String? = null, mine: Boolean = true) = SessionView(
        id = id, revision = 1, owner = SessionOwner("u", "Anna"), mine = mine, kind = "music",
        target = SessionTarget("device", "d", "This phone", "phone"), state = "playing", moveFailed = moveFailed,
    )

    @Test fun `the first list says nothing, a stale line is not news`() =
        assertEquals(emptyList(), newMoveFailures(null, listOf(view(moveFailed = "Stue"))))

    @Test fun `a line that turns up on a session this person owns is news`() =
        assertEquals(listOf("ps-1" to "Stue"), newMoveFailures(mapOf("ps-1" to null), listOf(view(moveFailed = "Stue"))))

    @Test fun `a line that was already there is not news again`() =
        assertEquals(emptyList(), newMoveFailures(mapOf("ps-1" to "Stue"), listOf(view(moveFailed = "Stue"))))

    @Test fun `someone else's session is not this phone's to toast`() =
        assertEquals(emptyList(), newMoveFailures(mapOf("ps-1" to null), listOf(view(moveFailed = "Stue", mine = false))))

    @Test fun `the phone's own failure and the server's 10 s line are one toast`() {
        MoveFailedToast.reset()
        assertTrue(MoveFailedToast.show("ps-1", "Stue", "en", nowMs = 1_000L))
        assertNotNull(MusicToasts.message.value)
        assertTrue(MusicToasts.message.value!!.first.contains("Stue"), MusicToasts.message.value.toString())
        assertFalse(MoveFailedToast.show("ps-1", "Stue", "en", nowMs = 11_000L))
        assertTrue(MoveFailedToast.show("ps-1", "Stue", "en", nowMs = 1_000L + MoveFailedToast.QUIET_MS))
    }
}
