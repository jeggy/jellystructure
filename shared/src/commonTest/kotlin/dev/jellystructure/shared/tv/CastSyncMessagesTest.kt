package dev.jellystructure.shared.tv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** DEB-8494 FR-4 — every message of the sync channel round-trips; a malformed one is refused. */
class CastSyncMessagesTest {
    private fun roundTrip(m: SyncMessage) = assertEquals(m, SyncMessage.parse(m.encode()), m.encode())

    @Test
    fun `every message round-trips`() {
        roundTrip(SyncMessage.Ping(7, 1234.5))
        roundTrip(SyncMessage.Pong(7, 1234.5, 99000.25, 99000.75))
        for (s in SyncState.entries) roundTrip(SyncMessage.Pos(3, 12.345, 98765.4321, s))
        roundTrip(SyncMessage.Play)
        roundTrip(SyncMessage.Pause)
        roundTrip(SyncMessage.Seek(61.5))
        roundTrip(SyncMessage.Stop)
    }

    @Test
    fun `the wire shapes are the spec's`() {
        assertEquals("""{"type":"ping","seq":1,"t1":2.5}""", SyncMessage.Ping(1, 2.5).encode())
        assertEquals("""{"type":"pos","seq":4,"pos":1.5,"rx":10.0,"state":"PLAYING"}""", SyncMessage.Pos(4, 1.5, 10.0, SyncState.PLAYING).encode())
        assertEquals("""{"type":"stop"}""", SyncMessage.Stop.encode())
    }

    @Test
    fun `a pos without rx is refused`() {
        assertNull(SyncMessage.parse("""{"type":"pos","seq":1,"pos":2.0,"state":"PLAYING"}"""))
        assertNull(SyncMessage.parse("""{"type":"pos","seq":1,"pos":2.0,"rx":"10","state":"PLAYING"}"""))
        assertNotNull(SyncMessage.parse("""{"type":"pos","seq":1,"pos":2.0,"rx":10,"state":"PLAYING"}"""))
    }

    @Test
    fun `a message missing a field or of an unknown type or not JSON is refused`() {
        assertNull(SyncMessage.parse("""{"type":"pong","seq":1,"t1":1.0,"t2":2.0}"""))
        assertNull(SyncMessage.parse("""{"type":"pos","seq":1,"pos":2.0,"rx":10.0,"state":"SPINNING"}"""))
        assertNull(SyncMessage.parse("""{"type":"seek"}"""))
        assertNull(SyncMessage.parse("""{"type":"click","at":1.0}"""))
        assertNull(SyncMessage.parse("not json"))
        assertNull(SyncMessage.parse("[1,2]"))
    }

    @Test
    fun `CAF's player states map and IDLE reports nothing`() {
        assertEquals(SyncState.PLAYING, SyncState.ofCaf("PLAYING"))
        assertEquals(SyncState.PAUSED, SyncState.ofCaf("PAUSED"))
        assertEquals(SyncState.BUFFERING, SyncState.ofCaf("BUFFERING"))
        assertNull(SyncState.ofCaf("IDLE"))
        assertNull(SyncState.ofCaf(null))
    }

    @Test
    fun `a finish is the stream's end except the one of the media a new LOAD interrupted`() {
        assertEquals(SyncState.FINISHED, SyncState.ofCafFinished("END_OF_STREAM"))
        assertEquals(SyncState.FINISHED, SyncState.ofCafFinished("STOPPED"))
        assertEquals(SyncState.FINISHED, SyncState.ofCafFinished("ERROR"))
        assertEquals(SyncState.FINISHED, SyncState.ofCafFinished(null))
        assertNull(SyncState.ofCafFinished("INTERRUPTED"))
    }

    @Test
    fun `a field it does not know is ignored`() {
        assertEquals(SyncMessage.Play, SyncMessage.parse("""{"type":"play","later":true}"""))
    }

    @Test
    fun `the sound-for-a-TV mark round-trips and a customData without it carries none`() {
        val text = SoundForTvMark.customData("tv-session-1", "https://example.test/audio/abc.m3u8")
        assertEquals(SoundForTvMark.Mark("tv-session-1", "https://example.test/audio/abc.m3u8", "application/x-mpegURL"), SoundForTvMark.parse(text))
        assertNull(SoundForTvMark.parse(null))
        assertNull(SoundForTvMark.parse("""{"syncHarness":true,"url":"x"}"""))
        assertNull(SoundForTvMark.parse("""{"sound_for_tv":{"url":"x"}}"""))
        assertNull(SoundForTvMark.parse("""{"sound_for_tv":{"session_id":"s","url":""}}"""))
        assertNull(SoundForTvMark.parse("""{"server_url":"https://example.test","code":"c","item_id":"i","title":"t"}"""))
    }

    @Test
    fun `a LOAD's mark is found on the request, where the TV puts it, or on the media (DEB-9678)`() {
        val mark = SoundForTvMark.customData("tv-session-1", "https://example.test/audio/abc.m3u8")
        val expected = SoundForTvMark.Mark("tv-session-1", "https://example.test/audio/abc.m3u8", "application/x-mpegURL")
        // castLoadBody's shape: the mark is the request's customData and the media has none.
        assertEquals(expected, SoundForTvMark.parseLoad(null, mark))
        assertEquals(expected, SoundForTvMark.parseLoad(mark, null))
        // The media's wins when both carry one; an unusable media customData does not hide the request's.
        val other = SoundForTvMark.customData("tv-session-2", "https://example.test/audio/def.m3u8")
        assertEquals("tv-session-2", SoundForTvMark.parseLoad(other, mark)?.sessionId)
        assertEquals(expected, SoundForTvMark.parseLoad("""{"code":"c"}""", mark))
        // A sender's own LOAD (a code in customData) and a LOAD with none are not ours.
        assertNull(SoundForTvMark.parseLoad(null, null))
        assertNull(SoundForTvMark.parseLoad("""{"code":"c"}""", """{"code":"c"}"""))
    }
}
