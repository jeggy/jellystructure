package dev.jellystructure.ravilo.ui.remote

import dev.jellystructure.shared.tv.SessionOwner
import dev.jellystructure.shared.tv.SessionTarget
import dev.jellystructure.shared.tv.SessionView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * DEB-8112 (one-remote FR-1, FR-10; R371 FR-R371-2) — the mini bar's and the *Playing* tab's remote is the local driver, and a
 * cast's rooms and *Add a speaker…* come from the session's detail: so it attaches to the cast's row, as the *Playing
 * everywhere* door does, and never to this device's own.
 */
class LocalMusicAttachTest {
    private fun row(id: String, place: String, here: Boolean = false, state: String = "playing", kind: String = "music", created: Long = 1) = SessionView(
        id = id, revision = 1, owner = SessionOwner("u", "Olivar"), mine = true, kind = kind, title = "Track", subtitle = "Artist",
        target = SessionTarget(if (here) "app" else "cast", "t-$id", place, "speaker"), state = state, here = here, createdAt = created,
    )

    @Test fun `a cast's row is the one the casting driver reads, matched by the speaker's name`() {
        val stue = row("a", "Stue")
        val rows = listOf(row("own", "This phone", here = true), stue, row("b", "Køkken"), row("old", "Stue", state = "ended"))
        assertEquals("a", localMusicRow(rows, casting = true, place = " stue ")?.id)
    }

    @Test fun `off a cast the row is this device's own`() {
        val rows = listOf(row("own", "This phone", here = true), row("a", "Stue"))
        assertEquals("own", localMusicRow(rows, casting = false, place = "This phone")?.id)
    }

    @Test fun `the mini bar and the Playing tab attach to the cast's row`() {
        assertEquals("a", localMusicAttachId(row("a", "Stue"), casting = true, attach = true))
    }

    @Test fun `no attach on this device, without a row, or when the one-remote driver already did`() {
        assertNull(localMusicAttachId(row("own", "This phone", here = true), casting = false, attach = true))
        assertNull(localMusicAttachId(null, casting = true, attach = true))
        assertNull(localMusicAttachId(row("a", "Stue"), casting = true, attach = false))
    }
}
