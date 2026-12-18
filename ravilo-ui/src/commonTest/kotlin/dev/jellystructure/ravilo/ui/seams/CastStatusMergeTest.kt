package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.CastReceiverMessage
import dev.jellystructure.shared.tv.CastTrack
import dev.jellystructure.shared.tv.CastTrackItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** R330 (FR-R330-3, dev review 5) — the rules both senders share, tested once. */
class CastStatusMergeTest {
    private val playing = CastMediaSnapshot(playerState = "PLAYING", positionMs = 61_000, durationMs = 5_400_000, title = "From the SDK")

    @Test
    fun `the receiver's word wins over the media's own metadata and the media gives the position`() {
        val said = CastReceiverMessage(type = "status", itemId = "i1", title = "From the receiver", hasNext = true)
        val st = mergeCastStatus(null, said, playing, "status", 0)
        assertEquals("From the receiver", st.title); assertEquals("i1", st.itemId)
        assertEquals(61_000, st.positionMs); assertTrue(st.playing); assertTrue(st.loaded); assertTrue(st.hasNext)
        assertEquals("From the SDK", mergeCastStatus(null, null, playing, null, 0).title)
    }

    @Test
    fun `DEB-9167 only the receiver's own status says it has reported since the load, and later words keep it`() {
        val echo = CastRemoteStatus(itemId = "i1", loaded = true, buffering = true)
        assertFalse(mergeCastStatus(echo, null, playing, null, 0).reported)
        val st = mergeCastStatus(echo, CastReceiverMessage(type = "status", itemId = "i1"), playing, "status", 0)
        assertTrue(st.reported)
        assertTrue(mergeCastStatus(st, CastReceiverMessage(type = "busy"), playing, "busy", 0).reported)
    }

    @Test
    fun `DEB-8090 FR-4 a song change inside one media session is the new song playing, never the end, until the queue's own end`() {
        // What both senders read when CAF's queue moves on: the SDK's media status (the phone) or MEDIA_STATUS (the Mac) goes
        // PLAYING → BUFFERING → PLAYING with new media and no IDLE, and the receiver's own status names the new song.
        val queue = listOf("a", "b", "c").map { CastTrackItem(id = it, title = "Song $it", durationMs = 180_000) }
        fun said(i: Int) = CastReceiverMessage(type = "status", itemId = queue[i].id, title = queue[i].title, queue = queue, queueRev = 1, queueIndex = i, hasNext = i < 2)
        fun media(state: String, i: Int, pos: Long) = CastMediaSnapshot(playerState = state, positionMs = pos, durationMs = 180_000, title = "Song ${queue[i].id}")
        var st = mergeCastStatus(null, said(0), media("PLAYING", 0, 170_000), "status", 0)
        // The change: the receiver names song b, the media reads BUFFERING on b (the session did not end).
        st = mergeCastStatus(st, said(1), media("BUFFERING", 1, 0), "status", 1)
        assertEquals("b", st.itemId); assertEquals(1, st.queueIndex); assertEquals("Song b", st.title)
        assertFalse(st.ended, "no idle in between: not the end"); assertTrue(st.loaded); assertTrue(st.buffering)
        assertTrue(st.playing, "buffering keeps the play state it had, as after a seek")
        st = mergeCastStatus(st, null, media("PLAYING", 1, 2_000), null, 2)
        assertTrue(st.playing); assertFalse(st.buffering); assertFalse(st.ended); assertEquals(180_000, st.durationMs); assertEquals(2_000, st.positionMs)
        // The queue's end is the one IDLE/FINISHED, and then it is the end.
        st = mergeCastStatus(st, said(2), media("PLAYING", 2, 1_000), "status", 3)
        val over = mergeCastStatus(st, CastReceiverMessage(type = "ended", itemId = "c"), CastMediaSnapshot(playerState = "IDLE", idleFinished = true), "ended", 4)
        assertTrue(over.ended); assertFalse(over.loaded)
    }

    @Test
    fun `finished is ended and idle with nothing said is not loaded`() {
        val done = mergeCastStatus(null, null, CastMediaSnapshot(playerState = "IDLE", idleFinished = true), null, 0)
        assertTrue(done.ended); assertFalse(done.loaded)
        assertTrue(mergeCastStatus(null, null, CastMediaSnapshot(), "ended", 0).ended, "the receiver's own ended event")
        assertTrue(mergeCastStatus(null, null, CastMediaSnapshot(playerState = "LOADING"), null, 0).buffering)
        // Buffering keeps the play state it had: a seek while playing still reads as playing, while paused as paused.
        val wasPlaying = mergeCastStatus(null, null, CastMediaSnapshot(playerState = "PLAYING"), null, 0)
        assertTrue(mergeCastStatus(wasPlaying, null, CastMediaSnapshot(playerState = "BUFFERING"), null, 1).playing)
        val wasPaused = mergeCastStatus(null, null, CastMediaSnapshot(playerState = "PAUSED"), null, 0)
        assertFalse(mergeCastStatus(wasPaused, null, CastMediaSnapshot(playerState = "BUFFERING"), null, 1).playing)
    }

    @Test
    fun `a film that finishes under the receiver's countdown is not the end of the cast`() {
        // R384 (FR-R384-3) — the card went up 1 s before the end; the film finishes; the countdown runs on.
        val counting = mergeCastStatus(null, CastReceiverMessage(type = "nextup", nextupSecs = 6, nextTitle = "E2"), playing, "nextup", 0)
        val finished = CastMediaSnapshot(playerState = "IDLE", idleFinished = true, positionMs = 5_400_000, durationMs = 5_400_000)
        val after = mergeCastStatus(counting, CastReceiverMessage(type = "nextup", nextupSecs = 6, nextTitle = "E2"), finished, null, 1)
        assertFalse(after.ended); assertTrue(after.loaded); assertTrue(after.playing); assertEquals(6, after.nextUpSecs)
        // The player's IDLE makes the receiver send a status: it carries the seconds, so the card stays.
        val status = mergeCastStatus(after, CastReceiverMessage(type = "status", itemId = "e1", nextupSecs = 5), finished, "status", 2)
        assertFalse(status.ended); assertEquals(5, status.nextUpSecs)
        // The countdown cancelled after the end: the receiver says ended, and it is.
        val over = mergeCastStatus(status, CastReceiverMessage(type = "ended", itemId = "e1"), finished, "ended", 3)
        assertTrue(over.ended); assertNull(over.nextUpSecs)
        // A status with no countdown on a finished film is the end, as before.
        assertTrue(mergeCastStatus(status, CastReceiverMessage(type = "status", itemId = "e1"), finished, "status", 4).ended)
    }

    @Test
    fun `a busy server is remembered until a status or tracks message clears it`() {
        val busy = mergeCastStatus(null, CastReceiverMessage(type = "busy", retryAfter = 30), playing, "busy", 1_000)
        assertEquals(30, busy.busyRetryAfter); assertEquals(1_000, busy.busySinceMs)
        val still = mergeCastStatus(busy, CastReceiverMessage(type = "nextup", nextupSecs = 10), playing, "nextup", 2_000)
        assertEquals(30, still.busyRetryAfter); assertEquals(10, still.nextUpSecs)
        val cleared = mergeCastStatus(still, CastReceiverMessage(type = "status"), playing, "status", 3_000)
        assertNull(cleared.busyRetryAfter); assertNull(cleared.nextUpSecs)
    }

    @Test
    fun `an active CAF text track is the selection and otherwise a burn-in only the receiver knows`() {
        val subs = listOf(CastTrack(index = 0, label = "English", trackId = 11), CastTrack(index = 1, label = "PGS", trackId = 99))
        val text = mergeCastStatus(null, CastReceiverMessage(type = "tracks", subtitleTracks = subs, selectedSub = 1),
            playing.copy(activeTrackIds = setOf(11), mediaTrackIds = setOf(11)), "tracks", 0)
        assertEquals(0, text.selectedSub)
        val burned = mergeCastStatus(null, CastReceiverMessage(type = "tracks", subtitleTracks = subs, selectedSub = 1),
            playing.copy(mediaTrackIds = setOf(11)), "tracks", 0)
        assertEquals(1, burned.selectedSub, "track 99 has no CAF track: it is burned in")
        assertTrue(isCastBurnIn(subs[1], playing.copy(mediaTrackIds = setOf(11))))
        assertFalse(isCastBurnIn(subs[1], playing), "no media loaded: nothing is a burn-in")
    }

    @Test
    fun `the queue snapshot comes from the receiver and a partial message keeps the rest`() {
        val q = listOf(CastTrackItem(id = "a", title = "A"), CastTrackItem(id = "b", title = "B"))
        val st = mergeCastStatus(null, CastReceiverMessage(type = "status", queue = q, queueIndex = 1, repeat = "all"), playing, "status", 0)
        assertTrue(st.music); assertEquals(1, st.queueIndex); assertEquals("all", st.repeat)
        val folded = foldReceiverMessage(CastReceiverMessage(type = "status", queue = q, queueIndex = 1, receiverId = "r1"),
            CastReceiverMessage(type = "nextup", nextupSecs = 5))
        assertEquals(q, folded.queue); assertEquals("r1", folded.receiverId); assertEquals(5, folded.nextupSecs)
    }

    @Test
    fun `a song's length comes from the queue when the device reports none`() {
        // A speaker plays a FLAC and reports no duration at all: the bar read 2:17 of 0:00.
        val queue = listOf(CastTrackItem(id = "a", title = "One", durationMs = 217_000), CastTrackItem(id = "b", title = "Two"))
        val noLength = CastMediaSnapshot(playerState = "PLAYING", positionMs = 137_000)
        val first = mergeCastStatus(null, CastReceiverMessage(type = "status", itemId = "a", queue = queue, queueIndex = 0), noLength, "status", 0)
        assertEquals(217_000, first.durationMs)
        // The device's own word wins when it has one.
        assertEquals(216_500, mergeCastStatus(first, null, noLength.copy(durationMs = 216_500), null, 0).durationMs)
        // The next song has no length anywhere: nothing is shown, not the last song's.
        val second = mergeCastStatus(first, CastReceiverMessage(type = "status", itemId = "b", queue = queue, queueIndex = 1), noLength.copy(positionMs = 1_000), "status", 0)
        assertEquals(0, second.durationMs)
        // A film's report without a length keeps the one it had.
        assertEquals(5_400_000, mergeCastStatus(mergeCastStatus(null, null, playing, null, 0), null, CastMediaSnapshot(playerState = "PAUSED", positionMs = 5), null, 0).durationMs)
    }

    // ── R356 ──

    private val q3 = listOf(CastTrackItem(id = "a", title = "A"), CastTrackItem(id = "b", title = "B"), CastTrackItem(id = "c", title = "C"))

    @Test
    fun `a status without the queue keeps the copy held, and its revision`() {
        val full = mergeCastStatus(null, CastReceiverMessage(type = "status", itemId = "a", queue = q3, queueIndex = 0, queueRev = 4, queueSize = 3), playing, "status", 0)
        assertEquals(4, full.queueRev); assertEquals(q3, full.queue)
        val slim = mergeCastStatus(full, CastReceiverMessage(type = "status", itemId = "b", queueIndex = 1, queueRev = 4, queueSize = 3), playing, "status", 1)
        assertEquals(q3, slim.queue); assertEquals(1, slim.queueIndex); assertEquals(4, slim.queueRev); assertTrue(slim.music)
        assertFalse(castQueueGap(full, CastReceiverMessage(type = "status", queueIndex = 1, queueRev = 4)))
    }

    @Test
    fun `a newer revision without the queue is a gap, and the named song is found in the queue held`() {
        val full = mergeCastStatus(null, CastReceiverMessage(type = "status", itemId = "a", queue = q3, queueIndex = 0, queueRev = 4), playing, "status", 0)
        // The receiver moved "c" to the front (rev 5) and plays it; this sender missed the full status.
        val said = CastReceiverMessage(type = "status", itemId = "c", queueIndex = 0, queueRev = 5)
        assertTrue(castQueueGap(full, said))
        val st = mergeCastStatus(full, said, playing, "status", 1)
        assertEquals(2, st.queueIndex, "index 0 of the new queue is not 'c' in the queue held"); assertEquals(4, st.queueRev)
        // `get_queue` answers: the new queue and its revision.
        val healed = mergeCastStatus(st, CastReceiverMessage(type = "status", itemId = "c", queue = listOf(q3[2], q3[0], q3[1]), queueIndex = 0, queueRev = 5), playing, "status", 2)
        assertEquals(0, healed.queueIndex); assertEquals(5, healed.queueRev); assertFalse(castQueueGap(healed, said))
    }

    @Test
    fun `a queue that follows in parts is not a gap, and whole it is held at the place said`() {
        // R359 (FR-R359-5) — the sender cast 3 songs; the receiver's status leaves the queue out and says 2 parts follow.
        val sent = CastRemoteStatus(itemId = "a", loaded = true, music = true, queue = q3, queueIndex = 0)
        val said = CastReceiverMessage(type = "status", itemId = "b", queueIndex = 1, queueRev = 1, queueSize = 3, queueParts = 2)
        assertFalse(castQueueGap(sent, said), "no get_queue: the parts are on their way")
        val st = mergeCastStatus(sent, said, playing, "status", 1)
        assertEquals(q3, st.queue); assertEquals(1, st.queueIndex); assertNull(st.queueRev)
        val whole = castStatusWithQueue(st, listOf(q3[0], q3[1], q3[2]), 1, said.queueIndex)
        assertEquals(1, whole.queueRev); assertEquals(1, whole.queueIndex); assertTrue(whole.music)
        // The next status of the same revision, without the queue, keeps it and is no gap.
        val next = CastReceiverMessage(type = "status", itemId = "c", queueIndex = 2, queueRev = 1, queueSize = 3)
        assertFalse(castQueueGap(whole, next))
        assertEquals(2, mergeCastStatus(whole, next, playing, "status", 2).queueIndex)
    }

    @Test
    fun `a receiver older than R356 sends the queue every time and is never a gap`() {
        val old = CastReceiverMessage(type = "status", itemId = "b", queue = q3, queueIndex = 1)
        assertFalse(castQueueGap(null, old))
        val st = mergeCastStatus(null, old, playing, "status", 0)
        assertNull(st.queueRev); assertEquals(1, st.queueIndex)
    }

    @Test
    fun `no media status keeps the last known song, place and state`() {
        val live = mergeCastStatus(null, CastReceiverMessage(type = "status", itemId = "b", queue = q3, queueIndex = 1), playing, "status", 0)
        assertTrue(live.playing)
        // The SDK lost its media status (a frozen app, a rejoin): not "paused at 0:00".
        val lost = mergeCastStatus(live, null, CastMediaSnapshot(), null, 1)
        assertTrue(lost.playing); assertTrue(lost.loaded); assertFalse(lost.buffering)
        assertEquals(61_000, lost.positionMs); assertEquals(5_400_000, lost.durationMs); assertEquals(1, lost.queueIndex)
        // A real idle report still ends it.
        assertFalse(mergeCastStatus(lost, null, CastMediaSnapshot(playerState = "IDLE"), null, 2).playing)
    }

    @Test
    fun `DEB-5843 FR-7 a status that says still_watching shows the ask and is not the end of the cast`() {
        val paused = CastMediaSnapshot(playerState = "PAUSED", positionMs = 1_300_000, durationMs = 1_320_000)
        val st = mergeCastStatus(null, CastReceiverMessage(type = "status", itemId = "e3", nextTitle = "E4", hasNext = true, stillWatching = true), paused, "status", 0)
        assertTrue(st.stillWatching); assertTrue(st.loaded); assertFalse(st.ended); assertFalse(st.playing); assertNull(st.nextUpSecs)
        assertEquals("E4", st.nextTitle)
        // Finished under the countdown, then asked: the idle finished media does not end the cast either.
        val finished = CastMediaSnapshot(playerState = "IDLE", idleFinished = true)
        val after = mergeCastStatus(st, CastReceiverMessage(type = "status", itemId = "e3", stillWatching = true), finished, "status", 1)
        assertTrue(after.stillWatching); assertFalse(after.ended); assertTrue(after.loaded)
    }

    @Test
    fun `DEB-5843 FR-7 an absent field is today's state, and the next load or an end clears the ask`() {
        val paused = CastMediaSnapshot(playerState = "PAUSED")
        val old = mergeCastStatus(null, CastReceiverMessage(type = "status", itemId = "e3"), paused, "status", 0)
        assertFalse(old.stillWatching)
        val asked = mergeCastStatus(null, CastReceiverMessage(type = "status", itemId = "e3", stillWatching = true), paused, "status", 0)
        val next = mergeCastStatus(asked, CastReceiverMessage(type = "status", itemId = "e4"), CastMediaSnapshot(playerState = "PLAYING"), "status", 1)
        assertFalse(next.stillWatching)
        assertFalse(mergeCastStatus(asked, CastReceiverMessage(type = "ended", itemId = "e3"), CastMediaSnapshot(), "ended", 1).stillWatching)
        assertTrue(mergeCastStatus(asked, null, paused, null, 1).stillWatching, "a media-only update keeps the ask")
    }

    @Test
    fun `DEB-8622 FR-6 an episode's status names its series and the kicker reads Series then S01E08`() {
        val said = CastReceiverMessage(type = "status", itemId = "e8", title = "The Pilot", kicker = "S01E08", seriesName = "Harbour Lights")
        val st = mergeCastStatus(null, said, playing, "status", 0)
        assertEquals("The Pilot", st.title)
        assertEquals("Harbour Lights", st.seriesName)
        assertEquals("Harbour Lights · S01E08", st.kicker)
        // A position tick with no word of the receiver's keeps both lines.
        val tick = mergeCastStatus(st, null, playing, null, 1)
        assertEquals("Harbour Lights · S01E08", tick.kicker)
        assertEquals("Harbour Lights", tick.seriesName)
        // The next status is a film's: no series, and the kicker is what it says.
        val film = mergeCastStatus(st, CastReceiverMessage(type = "status", itemId = "f1", title = "A Film", kicker = "1999"), playing, "status", 2)
        assertNull(film.seriesName)
        assertEquals("1999", film.kicker)
    }

    @Test
    fun `DEB-8622 a receiver that names no series leaves the kicker as it said it`() {
        val st = mergeCastStatus(null, CastReceiverMessage(type = "status", itemId = "e8", title = "Episode 8", kicker = "S01E08"), playing, "status", 0)
        assertNull(st.seriesName)
        assertEquals("S01E08", st.kicker)
    }
}
