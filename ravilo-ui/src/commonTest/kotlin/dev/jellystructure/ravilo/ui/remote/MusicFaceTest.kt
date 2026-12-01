package dev.jellystructure.ravilo.ui.remote

import dev.jellystructure.ravilo.ui.music.MusicPlayerState
import dev.jellystructure.ravilo.ui.screens.remoteFillArtSize
import dev.jellystructure.ravilo.ui.screens.remoteSquareArtSize
import dev.jellystructure.shared.tv.MusicArtistRef
import dev.jellystructure.shared.tv.MusicTrackItem
import dev.jellystructure.shared.tv.SessionDetail
import dev.jellystructure.shared.tv.SessionOwner
import dev.jellystructure.shared.tv.SessionQueueEntry
import dev.jellystructure.shared.tv.SessionTarget
import dev.jellystructure.shared.tv.SessionView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-2225 (one-remote FR-3, FR-4) — the pure parts of the music remote: the queue a song's *Up next* lists from either
 * driver, which parts the face says are there, and the cover's and the lyrics' room.
 */
class MusicFaceTest {
    private fun track(n: Int, durationMs: Long? = 200_000L + n) =
        MusicTrackItem(id = "t$n", title = "Song $n", artists = listOf(MusicArtistRef("a1", "Marra Quay")), durationMs = durationMs)

    @Test fun `this apps queue lists the playing song and the songs after it with their place in the queue`() {
        val st = MusicPlayerState(queue = (0..4).map(::track), index = 2)
        val (now, up) = upNextOf(st)
        assertEquals(2, now?.index)
        assertEquals("Song 2", now?.title)
        assertEquals(listOf(3, 4), up.map { it.index })
        assertEquals("Marra Quay", up.first().subtitle)
        assertEquals(200_003L, up.first().durationMs)
    }

    @Test fun `an empty queue lists nothing`() {
        val (now, up) = upNextOf(MusicPlayerState())
        assertNull(now)
        assertTrue(up.isEmpty())
    }

    private fun detail(offset: Int, index: Int, size: Int): SessionDetail {
        val v = SessionView(id = "s", revision = 1, owner = SessionOwner("u", "Olivar"), kind = "music", target = SessionTarget("cast", "t", "Stue", "speaker"), state = "playing")
        return SessionDetail(session = v, queue = (0 until size).map { SessionQueueEntry("q${offset + it}", "Song ${offset + it}", "Artist") }, queueOffset = offset, queueIndex = index, queueSize = 40)
    }

    @Test fun `the servers window gives each row its place in the whole queue`() {
        // The window starts at 10 of a queue of 40; the song playing is the 13th.
        val (now, up) = upNextOf(detail(offset = 10, index = 12, size = 6))
        assertEquals(12, now?.index)
        assertEquals("Song 12", now?.title)
        assertEquals(listOf(13, 14, 15), up.map { it.index })
    }

    @Test fun `a window that does not hold the playing song or has no queue lists nothing`() {
        assertNull(upNextOf(detail(offset = 10, index = 3, size = 6)).first)
        assertNull(upNextOf(detail(offset = 0, index = 0, size = 0)).first)
    }

    @Test fun `the face offers lyrics only when the playing song has them`() {
        val withLyrics = MusicFace(track = track(1).copy(hasLyrics = true), local = true)
        assertTrue(withLyrics.hasLyrics)
        assertTrue(withLyrics.copy(local = false).hasLyrics, "a song reached through the server has its own facts once they arrive (DEB-6646)")
        assertFalse(MusicFace(track = track(1), local = true).hasLyrics)
        assertFalse(MusicFace(local = true).hasLyrics)
        assertFalse(MusicFace().hasLyrics, "a server road whose facts have not arrived has no lyrics")
    }

    // ── DEB-6646 (FR-3) — a song reached through the server keeps its own facts ──

    private val place = setOf("next", "previous", "jump", "seek")

    @Test fun `the server face takes the hearts chips menu and lyrics from the playing items facts`() {
        // The window holds q10..q15, queue_index 12: the playing item is q12.
        val d = detail(offset = 10, index = 12, size = 6)
        val facts = MusicTrackItem(id = "q12", title = "Song 12", favorite = true, versions = listOf("live"), extra = true, hasLyrics = true, albumId = "al", album = "Album")
        val face = serverMusicFace(d, facts, place)
        assertEquals("q12", playingIdOf(d))
        assertEquals(facts, face.track, "♥, the chips, Bonus and ⋯ read the track")
        assertTrue(face.hasLyrics)
        assertFalse(face.local, "this device's own queue actions are not offered")
        assertEquals(listOf(13, 14, 15), face.upNext.map { it.index }, "the queue's titles stay as they were")
    }

    @Test fun `the server face drops the facts when queue_index moves until the new items facts arrive`() {
        val facts12 = MusicTrackItem(id = "q12", title = "Song 12", favorite = true, versions = listOf("live"), hasLyrics = true)
        // The place moved on to q13 and the last answer is still the old song's.
        val moved = detail(offset = 10, index = 13, size = 6)
        val stale = serverMusicFace(moved, facts12, place)
        assertNull(stale.track, "never the last song's ♥, chips or lyrics")
        assertFalse(stale.hasLyrics)
        assertEquals("Song 13", stale.now?.title, "the title row is the new item's")
        // The new item's facts arrive.
        val facts13 = MusicTrackItem(id = "q13", title = "Song 13", hasLyrics = false)
        assertEquals(facts13, serverMusicFace(moved, facts13, place).track)
        // Nothing fetched yet, no detail, or a window that does not hold the item: no part at all.
        assertNull(serverMusicFace(moved, null, place).track)
        assertNull(serverMusicFace(null, facts12, place).track)
        assertNull(serverMusicFace(detail(offset = 10, index = 3, size = 6), facts12, place).track)
    }

    @Test fun `Playing from and the reorder grip follow what the place reports and obeys`() {
        val d = detail(offset = 0, index = 0, size = 3)
        val plain = serverMusicFace(d, null, place)
        assertNull(plain.playingFrom, "an older holder reports none: no line")
        assertFalse(plain.canReorder, "a place that does not obey queue_move shows no grip")
        val face = serverMusicFace(d.copy(playingFrom = "Harbour Lights"), null, place + "queue_move")
        assertEquals("Harbour Lights", face.playingFrom)
        assertTrue(face.canReorder)
        assertNull(serverMusicFace(d.copy(playingFrom = " "), null, place).playingFrom)
        assertTrue(MusicFace(local = true).canReorder, "this app's own queue reorders as it did")
    }

    @Test fun `the covers swipe is there only where the place offers next and previous`() {
        val d = detail(offset = 0, index = 0, size = 3)
        assertTrue(serverMusicFace(d, null, place).canSwipe)
        assertFalse(serverMusicFace(d, null, setOf("next", "jump")).canSwipe, "no previous: the cover does not slide")
        assertFalse(serverMusicFace(d, null, emptySet()).canSwipe, "a place that obeys nothing (view-only, ended)")
        assertTrue(MusicFace(local = true).canSwipe, "this app's own queue swipes as it did")
    }

    @Test fun `Up next is offered when a song is playing`() {
        assertFalse(MusicFace().hasQueue)
        assertTrue(MusicFace(now = UpNextRow(0, "t0", "Song 0")).hasQueue)
    }

    @Test fun `the state line of a playback on this device says here`() {
        assertEquals("cast.playing_here", hereLineKey(true))
        assertEquals("cast.paused_here", hereLineKey(false))
    }

    @Test fun `the cover is a square no larger than eighty percent of the width and shrinks to the room the controls leave`() {
        assertEquals(320 to 320, remoteSquareArtSize(width = 400, fraction = 0.8f, room = null, minHeight = 72))
        assertEquals(320 to 320, remoteSquareArtSize(400, 0.8f, room = 500, minHeight = 72))
        assertEquals(180 to 180, remoteSquareArtSize(400, 0.8f, room = 180, minHeight = 72))
        assertNull(remoteSquareArtSize(400, 0.8f, room = 60, minHeight = 72), "below the minimum the cover is left out, not drawn as a sliver")
    }

    @Test fun `the lyrics take the whole width and the room that is left`() {
        assertEquals(400 to 260, remoteFillArtSize(400, room = 260, minHeight = 72))
        assertNull(remoteFillArtSize(400, room = 40, minHeight = 72))
        assertNull(remoteFillArtSize(400, room = null, minHeight = 72))
    }
}
