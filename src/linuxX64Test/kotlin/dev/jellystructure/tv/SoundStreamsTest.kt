package dev.jellystructure.tv

import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.SERVER_FEATURE_NIGHT_SOUND
import dev.jellystructure.shared.tv.SERVER_FEATURE_SPEAKER_SOUND
import dev.jellystructure.shared.tv.SessionQueueReport
import dev.jellystructure.shared.tv.SessionSound
import dev.jellystructure.shared.tv.SessionView
import dev.jellystructure.shared.tv.SoundStream
import dev.jellystructure.shared.tv.SoundStreamRequest
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-8494 (FR-3, FR-10, FR-11, FR-12) — a film's sound as a Cast speaker plays it: the stereo route, the session's `sound`
 * field, the room-op guard and the capability.
 */
class SoundStreamsTest {
    private val source = SoundStreams.Source("/media/film.mkv", audioOrder = 2, channels = 6, durationMs = 7_201_500)

    /** A fake for the segment jobs: records what it was asked for, makes no ffmpeg. */
    private class FakeSegments : SoundSegments() {
        val asked = mutableListOf<Triple<String, RenditionSource, Int>>()
        val stopped = mutableListOf<String>()
        override suspend fun segment(key: String, src: RenditionSource, k: Int): ByteArray? { asked += Triple(key, src, k); return byteArrayOf(1, 2, 3) }
        override suspend fun stop(key: String) { stopped += key }
    }

    private var now = 1_000L
    private val fake = FakeSegments()
    private val streams = SoundStreams(plans = null, clock = { now }, jobs = fake)

    // ── FR-3 — the ffmpeg plan ─────────────────────────────────────────────────

    @Test fun `the plan is AAC-LC stereo at 48 kHz from the picked track and even from a 5_1 source`() {
        val cmd = renditionCommand(SoundStreams.sourceOf(source), "aac", 0, "/d")
        assertContains(cmd, "-map 0:a:2 ", message = "R382's file order, never Jellyfin's number")
        assertContains(cmd, "-c:a aac -b:a 192k -ac 2 -ar 48000 ")
        assertContains(cmd, "-hls_segment_type mpegts ")
        assertFalse("-ac 6" in cmd, "a 5.1 source is downmixed, not kept")
    }

    @Test fun `a seek starts the job at the film's own time and keeps the film's timestamps`() {
        val cmd = renditionCommand(SoundStreams.sourceOf(source), "aac", 100, "/d")
        assertContains(cmd, "-ss 300.000 ", message = "segment 100 of 3 s is the film's 300 s")
        assertContains(cmd, "-avoid_negative_ts disabled -output_ts_offset 300.000 ", message = "the job's first sample is the film's 300 s, whatever the container starts at")
        assertContains(cmd, "-max_delay 0 -muxdelay 0 ", message = "the TS muxer's own delay would move every timestamp (10 s measured with R291's flags)")
        assertFalse("-copyts" in cmd, "-copyts keeps the file's own start time: a speaker reads time 0 as the film's 0")
        assertFalse("-max_delay 5000000" in cmd)
        assertContains(cmd, "-start_number 100 ")
    }

    @Test fun `the ordinary renditions are untouched by the sound mode`() {
        val plain = renditionCommand(RenditionSource("/media/film.mkv", 2, 6, 7_201_500), "ac3", 10, "/d")
        assertContains(plain, "-c:a ac3 -b:a 640k -ac 6 ")
        assertFalse("-ar 48000" in plain)
    }

    // ── FR-3 — the route's registry ────────────────────────────────────────────

    @Test fun `the playlist starts at the film's 0 and covers the whole film`() = runBlocking {
        val id = streams.register(source, "ps-1", expiresAt = 1_000_000)
        val text = assertNotNull(streams.playlist(id))
        val lines = text.lines()
        assertEquals("#EXTM3U", lines.first())
        assertContains(text, "#EXT-X-PLAYLIST-TYPE:VOD")
        assertEquals("#EXTINF:3.000,", lines[lines.indexOfFirst { it.startsWith("#EXTINF") }])
        assertEquals("0.ts", lines[lines.indexOfFirst { it.startsWith("#EXTINF") } + 1], "its first segment is the film's time 0")
        assertEquals(2401, text.lines().count { it.endsWith(".ts") }, "7 201.5 s is 2 401 segments of 3 s")
        assertContains(text, "#EXTINF:1.500,", message = "the last one is the half second the film has left")
    }

    @Test fun `an unknown id and an expired one are refused`() = runBlocking {
        assertNull(streams.playlist("nope"))
        assertNull(streams.segment("nope", 0))
        val id = streams.register(source, "ps-1", expiresAt = 5_000)
        now = 6_000
        assertNull(streams.playlist(id), "it lives exactly as long as the stream id does")
    }

    @Test fun `a read renews the stream like the ticket it belongs to`() = runBlocking {
        val id = streams.register(source, "ps-1", expiresAt = 5_000)
        assertNotNull(streams.playlist(id))   // a read at 1 000 renews it past 5 000
        now = 6_000
        assertNotNull(streams.playlist(id), "a film does not outlive its ticket while a speaker is still reading it")
        Unit
    }

    @Test fun `a segment is made from the picked track as stereo sound and past the film there is none`() = runBlocking {
        val id = streams.register(source, "ps-1", expiresAt = 1_000_000)
        assertNotNull(streams.segment(id, 100))
        val (key, src, k) = fake.asked.single()
        assertEquals("$id:sound", key)
        assertEquals(100, k)
        assertTrue(src.stereoSound)
        assertEquals(2, src.audioOrder)
        assertNull(streams.segment(id, 2_401), "segment 2 401 starts at 7 203 s, past the film's 7 201.5")
        assertNull(streams.segment(id, -1))
        assertTrue(streams.worthRetry(id, 100), "the stream exists, so a miss is the job being late")
        assertFalse(streams.worthRetry(id, 9_999))
        assertFalse(streams.worthRetry("nope", 0))
    }

    @Test fun `the sound ends with its play`() = runBlocking {
        val a = streams.register(source, "ps-1", expiresAt = 1_000_000)
        val b = streams.register(source, "ps-2", expiresAt = 1_000_000)
        streams.stopFor("ps-1")
        assertNull(streams.playlist(a))
        assertNotNull(streams.playlist(b))
        assertEquals(listOf("$a:sound"), fake.stopped)
    }

    @Test fun `a restream hands the sound to the new play session and the old one's release leaves it playing - DEB-10088`() = runBlocking {
        val a = streams.register(source, "ps-old", expiresAt = 1_000_000)
        val other = streams.register(source, "ps-other", expiresAt = 1_000_000)
        streams.adopt("ps-old", "ps-new")
        streams.stopFor("ps-old")   // the superseded stream is released behind the new one
        assertNotNull(streams.playlist(a), "the speaker is still playing it")
        assertTrue(fake.stopped.isEmpty())
        streams.stopFor("ps-new")   // the viewer's own stop of the play that went on
        assertNull(streams.playlist(a))
        assertNotNull(streams.playlist(other), "another play's sound is not touched")
        streams.adopt("", "ps-x"); streams.adopt("ps-other", "ps-other"); streams.adopt("ps-other", "")
        streams.stopFor("ps-other")
        assertNull(streams.playlist(other))
    }

    // ── FR-11 — the session's `sound` ──────────────────────────────────────────

    @Test fun `sound round-trips on the report and on the view and an old reader ignores it`() {
        val sound = SessionSound("cast-stue", "Stue")
        val report = SessionQueueReport(itemId = "film-1", sound = sound)
        assertEquals(sound, RaviloWireJson.decodeFromString<SessionQueueReport>(RaviloWireJson.encodeToString(SessionQueueReport.serializer(), report)).sound)
        assertNull(RaviloWireJson.decodeFromString<SessionQueueReport>("""{"item_id":"film-1"}""").sound, "absent = on the TV (and an older app)")
        val json = """{"url":"/api/tv/stream/x/sound/main.m3u8","duration_ms":7201500,"audio_stream_index":3}"""
        assertEquals(SoundStream("/api/tv/stream/x/sound/main.m3u8", 7_201_500, 3), RaviloWireJson.decodeFromString<SoundStream>(json))
        assertEquals(SoundStreamRequest("film-1", null), RaviloWireJson.decodeFromString<SoundStreamRequest>("""{"item_id":"film-1"}"""))
        assertTrue("cast_device_id" in RaviloWireJson.encodeToString(SessionSound.serializer(), sound))
        assertNull(RaviloWireJson.decodeFromString<SessionView>(
            """{"id":"s","revision":1,"owner":{"id":"u","name":"A"},"kind":"film","target":{"kind":"app","id":"tv","name":"Stue TV","icon":"tv"},"state":"playing"}""").sound)
    }

    // ── FR-10 — room ops for a film whose sound is on a speaker ─────────────────

    private fun rec(kind: String, sound: SessionSound? = null) = SessionRec(
        id = "s1", ownerUserId = "u", ownerName = "Anna", targetKind = "app", targetId = "tv-1", targetName = "Stue TV",
        lane = "video", kind = kind, itemId = "film-1", bookId = null, queue = listOf(SessionItem("film-1")), queueIndex = 0,
        positionMs = 0, positionAt = 0, state = SessionState.PLAYING, options = SessionOptions(sound = sound), revision = 1,
        startedByDeviceId = "tv-1", jellyfinPlaySessionId = null, offline = false, endReason = null, endedBy = null,
        createdAt = 0, updatedAt = 0, endedAt = null,
    )

    @Test fun `a film or an episode with its sound on a speaker has rooms and one on the TV has none`() {
        val sound = SessionSound("cast-stue", "Stue")
        assertTrue(hasSpeakerSound(rec(SessionKind.FILM, sound)))
        assertTrue(hasSpeakerSound(rec(SessionKind.EPISODE, sound)))
        assertFalse(hasSpeakerSound(rec(SessionKind.FILM)), "no sound field = This TV")
        assertFalse(hasSpeakerSound(rec(SessionKind.MUSIC, sound)), "music's rooms are R371's own")
        assertEquals(listOf("add_room", "remove_room", "room_volume"), roomOps(hasSpeakerSound(rec(SessionKind.FILM, sound)), reachable = true))
        assertTrue(roomOps(hasSpeakerSound(rec(SessionKind.FILM)), reachable = true).isEmpty())
    }

    // ── FR-12 — the capability ─────────────────────────────────────────────────

    @Test fun `speaker_sound is announced only when the bundled receiver answers the sync channel`() {
        assertEquals(listOf(SERVER_FEATURE_SPEAKER_SOUND, SERVER_FEATURE_NIGHT_SOUND), serverFeatures(receiverAnswersSoundSync = true))
        assertEquals("[\"speaker_sound\",\"night_sound\"]", serverFeaturesJson(serverFeatures(receiverAnswersSoundSync = true)))
        // DEB-10059 (FR-3) — Night sound is the server's alone: announced whatever the receiver can do.
        assertEquals(listOf(SERVER_FEATURE_NIGHT_SOUND), serverFeatures(receiverAnswersSoundSync = false))
        assertEquals("[]", serverFeaturesJson(emptyList()))
        // Slice 4 (the TV's panel) is what announces it: the receiver's half shipped with slice 2.
        assertTrue(BUNDLED_RECEIVER_ANSWERS_SOUND_SYNC)
        assertEquals(BUNDLED_RECEIVER_ANSWERS_SOUND_SYNC, SERVER_FEATURE_SPEAKER_SOUND in serverFeatures())
    }
}
