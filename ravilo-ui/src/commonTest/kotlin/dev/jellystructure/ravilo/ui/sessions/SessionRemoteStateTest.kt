package dev.jellystructure.ravilo.ui.sessions

import dev.jellystructure.shared.tv.RemoteCommand
import dev.jellystructure.shared.tv.SessionCommandEnvelope
import dev.jellystructure.shared.tv.SessionCommandRequest
import dev.jellystructure.shared.tv.SessionDetail
import dev.jellystructure.shared.tv.SessionNextUp
import dev.jellystructure.shared.tv.SessionOwner
import dev.jellystructure.shared.tv.SessionTarget
import dev.jellystructure.shared.tv.SessionView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** R369 — the client's half: reading a session command, the stop that asks, the press in flight, the bar's controls. */
class SessionRemoteStateTest {
    private fun env(op: String, item: String? = null, index: Int? = null) =
        SessionCommandEnvelope(sessionId = "s", command = SessionCommandRequest(op = op, index = 2), expectItem = item, expectIndex = index)

    private fun view(mine: Boolean = true, controllable: Boolean = true, state: String = "playing") = SessionView(
        id = "s", revision = 1, owner = SessionOwner("u", "Anna"), mine = mine, kind = "music",
        target = SessionTarget("cast", "d", "Office", "speaker"), state = state, controllable = controllable,
    )

    @Test fun `a session command here is the players own press`() =
        assertEquals(SessionCommandAction.Local(RemoteCommand.Pause), sessionCommandAction(env("pause"), here = true, holdsLink = false, "a", 0, 0))

    @Test fun `a session command for a cast this app sent goes over the link`() =
        assertEquals(SessionCommandAction.ViaLink(RemoteCommand.Next), sessionCommandAction(env("next"), here = false, holdsLink = true, null, null, null))

    @Test fun `a session command with a stale expected item does nothing and reports`() =
        assertEquals(SessionCommandAction.Stale, sessionCommandAction(env("next", item = "song-1"), here = true, holdsLink = false, "song-2", 1, 0))

    @Test fun `an unknown op is ignored`() =
        assertEquals(SessionCommandAction.Ignore, sessionCommandAction(env("teleport"), here = true, holdsLink = false, "a", 0, 0))

    @Test fun `stopping someone elses playback asks every time and your own never`() {
        assertTrue(stopNeedsConfirm(view(mine = false)))
        assertFalse(stopNeedsConfirm(view(mine = true)))
    }

    @Test fun `a press dims for 400 ms then a spinner after 1 s and cant reach after 3 s`() {
        assertEquals(CommandFeedback.DIM, commandFeedback(1_000, 1_300, reflected = false))
        assertEquals(CommandFeedback.NONE, commandFeedback(1_000, 1_700, reflected = false))
        assertEquals(CommandFeedback.SPINNER, commandFeedback(1_000, 2_500, reflected = false))
        assertEquals(CommandFeedback.CANT_REACH, commandFeedback(1_000, 4_100, reflected = false))
        assertEquals(CommandFeedback.NONE, commandFeedback(1_000, 4_100, reflected = true))
        assertEquals(CommandFeedback.NONE, commandFeedback(null, 4_100, reflected = false))
    }

    // DEB-9341 — Watch credits is a detail-only change: the card goes, the revision stays.
    @Test fun `the next-up card going is the reflection of Watch credits though the revision did not move`() {
        val card = SessionNextUp(secs = 8, title = "Next", at = 1)
        val withCard = SessionDetail(session = view(), nextUp = card)
        val cardGone = SessionDetail(session = view())
        assertTrue(detailReflectsPress(withCard, cardGone))
        assertFalse(detailReflectsPress(withCard, withCard.copy(nextUp = card.copy(secs = 7))))
        assertFalse(detailReflectsPress(cardGone, cardGone))
        assertTrue(detailReflectsPress(cardGone, SessionDetail(session = view().copy(revision = 2))))
        assertTrue(detailReflectsPress(null, cardGone))
    }

    @Test fun `the bars play-pause and next are present only when controllable`() {
        assertTrue(barControlsShown(view(controllable = true)))
        assertFalse(barControlsShown(view(controllable = false)))
        assertFalse(barControlsShown(view(controllable = true, state = "ended")))
    }

    @Test fun `attach and detach frames name the session`() {
        assertEquals("{\"type\":\"attach_session\",\"id\":\"ps-1\"}", attachFrame("ps-1"))
        assertEquals("{\"type\":\"detach_session\",\"id\":\"ps-1\"}", detachFrame("ps-1"))
    }

    @Test fun `the TV obeys session commands and since R372 reads the list for its Speakers panel`() =
        assertEquals(setOf("sessions", "session_control"), eventsFeaturesFor(isTv = true, obeysSessionCommands = true))

    // DEB-9354 — a press nothing can reflect must not read Can't reach for good.
    @Test fun `try again drops the press in flight`() {
        SessionRemote.close()
        SessionRemote.pressSent(1)
        assertTrue(SessionRemote.pending.value != null)
        SessionRemote.retry()
        assertEquals(null, SessionRemote.pending.value)
    }

    @Test fun `opening a remote drops a press sent before it opened`() {
        SessionRemote.close()
        SessionRemote.pressSent(1)
        SessionRemote.open("s")
        assertEquals(null, SessionRemote.pending.value)
        SessionRemote.close()
    }

    @Test fun `a fetched detail is judged for reflection like a pushed one`() {
        SessionRemote.close()
        SessionRemote.open("s")
        SessionRemote.seedDetail(SessionDetail(session = view()))
        SessionRemote.pressSent(1)
        SessionRemote.seedDetail(SessionDetail(session = view()))                      // same revision: not reflected
        assertTrue(SessionRemote.pending.value != null)
        SessionRemote.seedDetail(SessionDetail(session = view().copy(revision = 2)))   // a higher one is
        assertEquals(null, SessionRemote.pending.value)
        SessionRemote.close()
    }

    @Test fun `only a seek is answered by the servers 202`() {
        assertTrue(commandAnsweredByAccept(SessionCommandRequest(op = "seek", positionMs = 1_000)))
        assertFalse(commandAnsweredByAccept(SessionCommandRequest(op = "play")))
        assertFalse(commandAnsweredByAccept(SessionCommandRequest(op = "nextup_cancel")))
    }
}
