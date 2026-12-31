package dev.jellystructure.shared.tv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-11727 (FR-1, FR-2, FR-4) — the Intent to Join URI's routing, and the one rule that decides whether the phone keeps the Cast link it joined. */
class CastIntentToJoinTest {
    @Test fun `the constant is the URI the console holds`() {
        assertEquals("dev.jellystructure.ravilo://cast/intent-to-join", CAST_INTENT_TO_JOIN_URI)
    }

    // ── routing (acceptance 1): the join URI reaches only the join handler ──
    @Test fun `the join URI is the join URI, with or without a query`() {
        assertTrue(isCastIntentToJoin("dev.jellystructure.ravilo", "cast", "/intent-to-join"))
        assertTrue(isCastIntentToJoin("DEV.jellystructure.RAVILO", "Cast", "/intent-to-join"), "scheme and host are not case-sensitive; the path is read as given")
    }

    @Test fun `the sign-in return, an invite, a TV link and the join URI's neighbours never reach it`() {
        assertFalse(isCastIntentToJoin("dev.jellystructure.ravilo", null, "/signin"))
        assertFalse(isCastIntentToJoin("dev.jellystructure.ravilo", null, "/join"))
        assertFalse(isCastIntentToJoin("dev.jellystructure.ravilo", "cast", "/join"))
        assertFalse(isCastIntentToJoin("https", "media.example.org", "/tv"))
        assertFalse(isCastIntentToJoin("https", "cast", "/intent-to-join"), "another scheme")
        assertFalse(isCastIntentToJoin("dev.jellystructure.ravilo", "other", "/intent-to-join"), "another host")
        assertFalse(isCastIntentToJoin("dev.jellystructure.ravilo", "cast", "/intent-to-join/"))
        assertFalse(isCastIntentToJoin("dev.jellystructure.ravilo", "cast", "/intent-to-join/x"))
        assertFalse(isCastIntentToJoin("dev.jellystructure.ravilo", "cast", null))
        assertFalse(isCastIntentToJoin(null, null, null))
    }

    // ── the decision (acceptance 2) ──
    private fun row(id: String, device: String?, controllable: Boolean, state: String = "playing", createdAt: Long = 1L) = SessionView(
        id = id, revision = 1, owner = SessionOwner(id = "u", name = "U"), kind = "music", state = state, controllable = controllable, createdAt = createdAt,
        target = SessionTarget(kind = "cast", id = "t-$id", name = "Kitchen", icon = "speaker", castDeviceId = device),
    )

    @Test fun `a controllable row keeps the link`() {
        assertEquals(CastJoinDecision.KEEP, castJoinDecision("dev-1", listOf(row("a", "dev-1", controllable = true)), 300))
    }

    @Test fun `a row that is not controllable drops the link and opens view-only`() {
        assertEquals(CastJoinDecision.DROP_VIEW_ONLY, castJoinDecision("dev-1", listOf(row("a", "dev-1", controllable = false)), 300))
    }

    @Test fun `no matching row waits inside the window and drops the link at its end`() {
        val others = listOf(row("a", "dev-2", controllable = true), row("b", null, controllable = true))
        assertEquals(CastJoinDecision.WAIT, castJoinDecision("dev-1", others, 0))
        assertEquals(CastJoinDecision.WAIT, castJoinDecision("dev-1", emptyList(), 4_999))
        assertEquals(CastJoinDecision.DROP_STAY, castJoinDecision("dev-1", others, 5_000))
        assertEquals(CastJoinDecision.DROP_STAY, castJoinDecision("dev-1", emptyList(), 5_001))
    }

    @Test fun `a match at 4_9 s is decided on its row and one at 5_1 s is too late`() {
        val controllable = listOf(row("a", "dev-1", controllable = true))
        val viewOnly = listOf(row("a", "dev-1", controllable = false))
        assertEquals(CastJoinDecision.KEEP, castJoinDecision("dev-1", controllable, 4_900))
        assertEquals(CastJoinDecision.DROP_VIEW_ONLY, castJoinDecision("dev-1", viewOnly, 4_900))
        assertEquals(CastJoinDecision.DROP_STAY, castJoinDecision("dev-1", controllable, 5_100))
        assertEquals(CastJoinDecision.DROP_STAY, castJoinDecision("dev-1", viewOnly, 5_100))
    }

    @Test fun `an ended row is no match, and the newest of two live rows decides`() {
        assertEquals(CastJoinDecision.WAIT, castJoinDecision("dev-1", listOf(row("a", "dev-1", controllable = true, state = "ended")), 100))
        val two = listOf(row("old", "dev-1", controllable = true, createdAt = 1), row("new", "dev-1", controllable = false, createdAt = 2))
        assertEquals(CastJoinDecision.DROP_VIEW_ONLY, castJoinDecision("dev-1", two, 100))
    }

    @Test fun `a joined device with no id never matches`() {
        val rows = listOf(row("a", null, controllable = true))
        assertEquals(CastJoinDecision.WAIT, castJoinDecision(null, rows, 100))
        assertEquals(CastJoinDecision.WAIT, castJoinDecision("", rows, 100))
        assertEquals(CastJoinDecision.DROP_STAY, castJoinDecision(null, rows, 5_000))
    }
}
