package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.shared.tv.ScrubPreviews
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * DEB-8865 (DEB-8849 FR-6) — the session row a remote draws carries the preview descriptor of the playing place's own ticket: for a film or an
 * episode, for a viewer who may see the title, while it is live — and for nothing else.
 */
class SessionScrubPreviewsViewTest {
    private val cut = ScrubPreviews("/api/tv/previews/ep-8/src-b/320/{sheet}.jpg", 320, 180, 10, 10, 19, 10_000)

    private fun rec(kind: String = SessionKind.EPISODE, ended: Boolean = false) = SessionRec(
        id = "s1", ownerUserId = "u-anna", ownerName = "Anna", targetKind = "cast", targetId = "cast:k", targetName = "Kitchen",
        lane = "video", kind = kind, itemId = "ep-8", bookId = null, queue = listOf(SessionItem("ep-8", "Harbour Lights", "S01E08")), queueIndex = 0,
        positionMs = 0, positionAt = 0, state = if (ended) SessionState.ENDED else SessionState.PLAYING, options = SessionOptions(), revision = 1,
        startedByDeviceId = "pixel", jellyfinPlaySessionId = null, offline = false, endReason = null, endedBy = null,
        createdAt = 0, updatedAt = 0, endedAt = if (ended) 1L else null,
    )

    private val none: (SessionRec) -> List<Pair<String, Long>> = { emptyList() }

    @Test fun `toView carries the descriptor only to a viewer who may see the title`() {
        val r = rec()
        assertEquals(cut, toView(r, mine = true, here = false, controllable = true, visible = true, bookParts = none, scrubPreviews = cut).scrubPreviews)
        assertNull(toView(r, mine = false, here = false, controllable = false, visible = false, bookParts = none, scrubPreviews = cut).scrubPreviews)
        assertNull(toView(r, mine = true, here = false, controllable = true, visible = true, bookParts = none).scrubPreviews)
    }

    /** [owner]: the viewer is the session's owner (always sees the title); otherwise another member on the same address, who sees it only when [canSee]. */
    private fun viewFor(r: SessionRec, canSee: Boolean = true, owner: Boolean = true, lookup: (SessionRec) -> ScrubPreviews? = { cut }): dev.jellystructure.shared.tv.SessionView? {
        val user = if (owner) "u-anna" else "u-bob"
        val device = DeviceData(deviceId = "pixel", deviceToken = "t", jellyfinUserId = user, jellyfinUsername = user, jellyfinUserToken = "jf", isAdmin = false)
        return sessionViewFor(SessionViewer(device, "203.0.113.7"), r, "203.0.113.7", canSee, null, widened = true, scrubPreviews = lookup)
    }

    @Test fun `a live film or episode row carries it and the lookup is by the row`() {
        var asked: SessionRec? = null
        assertEquals(cut, viewFor(rec()) { asked = it; cut }?.scrubPreviews)
        assertEquals("ep-8", asked?.itemId); assertEquals("cast:k", asked?.targetId)
        assertEquals(cut, viewFor(rec(SessionKind.FILM))?.scrubPreviews)
    }

    @Test fun `music or an ended row or a title the viewer may not see or a place with no ticket carries none`() {
        assertNull(viewFor(rec(SessionKind.MUSIC))?.scrubPreviews)
        assertNull(viewFor(rec(ended = true))?.scrubPreviews)
        assertEquals(cut, viewFor(rec(), canSee = true, owner = false)?.scrubPreviews)
        assertNull(viewFor(rec(), canSee = false, owner = false)?.scrubPreviews)
        assertNull(viewFor(rec()) { null }?.scrubPreviews)
    }
}
