package dev.jellystructure.ravilo.ui.sessions

import dev.jellystructure.ravilo.ui.seams.MediaSocketHold
import dev.jellystructure.shared.tv.SessionCommandRequest
import dev.jellystructure.shared.tv.SessionDetail
import dev.jellystructure.shared.tv.SessionDetailEnvelope
import dev.jellystructure.shared.tv.SessionOwner
import dev.jellystructure.shared.tv.SessionTarget
import dev.jellystructure.shared.tv.SessionView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-8851 (FR-R356-16, -17, -18) — which plays the phone's media card mirrors, what the card shows and offers, and what a
 * press sends. The Android side (CastRemotePlayerTest) proves the card reaches the platform; this is the decision.
 */
class PlayMirrorTest {
    private fun v(
        id: String = "s1", state: String = "playing", kind: String = "film", mine: Boolean = true, here: Boolean = false,
        controllable: Boolean = true, title: String? = "A Film", subtitle: String? = null, series: String? = null,
    ) = SessionView(
        id = id, revision = 3, owner = SessionOwner("u1", "Anna"), mine = mine, kind = kind, title = title, subtitle = subtitle,
        artwork = "/Items/x/Images/Primary", target = SessionTarget("app", "tv-1", "Stue TV", "tv"), state = state,
        positionMs = 60_000, positionAt = 1_000, durationMs = 7_200_000, here = here, controllable = controllable, seriesName = series,
    )

    private fun detail(view: SessionView, ops: List<String>, volume: Int? = 40) = SessionDetail(session = view, ops = ops, volume = volume)

    private val allOps = listOf("play", "pause", "seek", "next", "previous", "stop", "set_volume")

    @AfterTest fun tidy() { PlayMirror.reset(); PlayMirror.send = { id, c -> SessionRemote.command(id, c) } }

    // ── DEB-9325 (one-remote FR-6): the screen that picked a move onto a server-driven place is told ──

    @Test fun `an accepted move onto a place the server drives is announced and mirrored`() {
        val told = mutableListOf<String>()
        val scope = CoroutineScope(Dispatchers.Unconfined)
        scope.launch { SessionRemote.moved.collect { told += it } }
        SessionRemote.moveAccepted("s1", "app-tv-1", loadHere = false)
        scope.cancel()
        assertEquals(listOf("s1"), told)
        assertEquals("s1", PlayMirror.sessionId)
    }

    @Test fun `a move to this phone or one this app LOADs itself is not announced`() {
        val told = mutableListOf<String>()
        val scope = CoroutineScope(Dispatchers.Unconfined)
        scope.launch { SessionRemote.moved.collect { told += it } }
        SessionRemote.moveAccepted("s1", "here", loadHere = false)
        SessionRemote.moveAccepted("s1", "cast:abc", loadHere = true)
        scope.cancel()
        assertEquals(emptyList(), told)
        assertNull(PlayMirror.sessionId)
    }

    // ── FR-R356-16: which plays are the card's ──

    @Test fun `a row not listed yet is waited for, and a live one elsewhere is kept`() {
        val m = MirrorState("s1")
        assertEquals(m, advanceMirror(m, emptyList()), "the answer came before the push")
        assertEquals(MirrorState("s1", seen = true), advanceMirror(m, listOf(v())))
        assertEquals(MirrorState("s1", seen = true), advanceMirror(MirrorState("s1", seen = true), listOf(v(state = "paused"))))
    }

    @Test fun `a session that ended, failed, left the list or is someone else's drops the card`() {
        val seen = MirrorState("s1", seen = true)
        assertNull(advanceMirror(seen, listOf(v(state = "ended"))))
        assertNull(advanceMirror(seen, listOf(v(state = "failed"))))
        assertNull(advanceMirror(seen, emptyList()), "gone from the list after it was seen")
        assertNull(advanceMirror(MirrorState("s1"), listOf(v(mine = false))), "someone else's play is never mirrored")
        assertNull(advanceMirror(null, listOf(v())))
    }

    @Test fun `a session that moves to this phone is the phone's own player, not the card's`() {
        assertNull(advanceMirror(MirrorState("s1", seen = true), listOf(v(here = true))))
        // …but the row still saying *here* for the moment after a move away is waited out.
        assertEquals(MirrorState("s1"), advanceMirror(MirrorState("s1"), listOf(v(here = true))))
    }

    @Test fun `the newest play this app started is the one mirrored`() {
        PlayMirror.adopt("s1")
        PlayMirror.adopt("s2")
        assertEquals("s2", PlayMirror.sessionId)
    }

    // ── what the card shows ──

    @Test fun `the card is the session's title, kicker, picture, length and place`() {
        val view = v(kind = "episode", subtitle = "S01E08", series = "A Series", title = "An Episode")
        val c = assertNotNull(sessionMirrorCard(view, detail(view, allOps), serverNowMs = 11_000, receivedAtMs = 5_000, nowMs = 5_000))
        assertEquals("An Episode", c.title)
        assertEquals("A Series · S01E08 · Stue TV", c.subtitle)   // FR-R356-16a — the place on the line System UI draws
        assertNull(c.album)
        assertEquals("/Items/x/Images/Primary", c.artUrl)
        assertEquals(7_200_000L, c.durationMs)
        assertTrue(c.playing)
        assertEquals(0.4, c.volume)
        assertTrue(c.hasNext, "an episode with *next* in its ops")
    }

    @Test fun `a film has no kicker and its second line is the place, never empty`() {
        val view = v(kind = "film")
        val c = assertNotNull(sessionMirrorCard(view, detail(view, allOps), 0, 0, 0))
        assertEquals("Stue TV", c.subtitle)
    }

    @Test fun `one media item per play, a new one when the item changes`() {
        val a = v(kind = "episode", title = "One")
        val b = v(kind = "episode", title = "Two")
        assertNotEquals(sessionMirrorCard(a, null, 0, 0, 0)?.key, sessionMirrorCard(b, null, 0, 0, 0)?.key)
    }

    @Test fun `no volume row when the place reports no volume`() {
        val view = v()
        val c = assertNotNull(sessionMirrorCard(view, detail(view, allOps, volume = null), 0, 0, 0))
        assertNull(c.volume)
        assertFalse(c.hasVolume)
    }

    @Test fun `a control the place does not list is absent`() {
        val view = v()
        val c = assertNotNull(sessionMirrorCard(view, detail(view, listOf("play", "pause")), 0, 0, 0))
        assertTrue(c.canPlayPause)
        assertFalse(c.canSeek)
        assertFalse(c.canStop)
        assertFalse(c.hasNext)
        assertFalse(c.hasVolume)
    }

    @Test fun `a row the viewer may not control, or whose detail has not come, offers no control`() {
        val view = v(controllable = false)
        val c = assertNotNull(sessionMirrorCard(view, detail(view, allOps), 0, 0, 0))
        assertFalse(c.canPlayPause); assertFalse(c.canStop)
        val before = assertNotNull(sessionMirrorCard(v(), null, 0, 0, 0), "the card still shows what plays")
        assertFalse(before.canPlayPause)
    }

    @Test fun `an ended or failed session has no card`() {
        assertNull(sessionMirrorCard(v(state = "ended"), null, 0, 0, 0))
        assertNull(sessionMirrorCard(v(state = "failed"), null, 0, 0, 0))
        assertNull(sessionMirrorCard(v(title = null), null, 0, 0, 0))
    }

    // ── FR-R356-17: what a press sends ──

    @Test fun `each press is the command the remote's button sends, and only when the op is offered`() {
        assertEquals(SessionCommandRequest(op = "pause"), mirrorCommand(MirrorPress.Pause, allOps.toSet()))
        assertEquals(SessionCommandRequest(op = "play"), mirrorCommand(MirrorPress.Play, allOps.toSet()))
        assertEquals(SessionCommandRequest(op = "next"), mirrorCommand(MirrorPress.Next, allOps.toSet()))
        assertEquals(SessionCommandRequest(op = "stop"), mirrorCommand(MirrorPress.Stop, allOps.toSet()))
        assertEquals(SessionCommandRequest(op = "seek", positionMs = 90_000), mirrorSeekCommand(90_000, allOps.toSet()))
        assertNull(mirrorCommand(MirrorPress.Next, setOf("play", "pause")))
        assertNull(mirrorSeekCommand(90_000, setOf("play", "pause")))
    }

    @Test fun `a press reaches the server for the mirrored session with its attached detail's ops`() {
        val sent = mutableListOf<Pair<String, SessionCommandRequest>>()
        PlayMirror.send = { id, c -> sent += id to c }
        PlayMirror.adopt("s1")
        PlayMirror.press(MirrorPress.Pause)
        assertEquals(emptyList(), sent, "no detail yet, so no ops: nothing is sent")
        SessionRemote.onDetail(SessionDetailEnvelope(detail = detail(v(), allOps)))
        PlayMirror.press(MirrorPress.Pause)
        PlayMirror.seekTo(120_000)
        PlayMirror.press(MirrorPress.Stop)
        PlayMirror.setVolume(0.5)
        assertEquals(
            listOf(
                "s1" to SessionCommandRequest(op = "pause"),
                "s1" to SessionCommandRequest(op = "seek", positionMs = 120_000),
                "s1" to SessionCommandRequest(op = "stop"),
                "s1" to SessionCommandRequest(op = "set_volume", level = 50),
            ),
            sent,
        )
    }

    @Test fun `the mirrored session's detail rides its own attachment, apart from the open remote's`() {
        PlayMirror.adopt("s1")
        SessionRemote.onDetail(SessionDetailEnvelope(detail = detail(v(), allOps)))
        assertEquals("s1", SessionRemote.mirrorDetail.value?.session?.id)
        assertNull(SessionRemote.detail.value, "no remote is open")
        SessionRemote.onDetail(SessionDetailEnvelope(detail = detail(v(id = "other"), allOps)))
        assertEquals("s1", SessionRemote.mirrorDetail.value?.session?.id, "another session's detail is not the card's")
    }

    // ── FR-R356-18: the span ──

    @Test fun `a mirrored play holds the events socket while it plays and for ten minutes after a pause`() {
        val hold = MediaSocketHold(tailMs = 600_000L)
        hold.update(active = true, playing = true, nowMs = 0)
        assertTrue(hold.holds(300_000))
        hold.update(active = true, playing = false, nowMs = 400_000)
        assertTrue(hold.holds(400_000 + 599_000))
        assertFalse(hold.holds(400_000 + 601_000))
        hold.update(active = false, playing = false, nowMs = 1_100_000)
        assertFalse(hold.holds(1_100_000), "an ended or stopped play holds nothing")
    }
}
