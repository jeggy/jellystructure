package dev.jellystructure.tv

import dev.jellystructure.shared.tv.AudioTrack
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * R291 (FR-R291-2) — the composed master: Jellyfin's own variant with its muxed audio as the one default
 * rendition, and every other audio track as an audio-only rendition this server makes itself — with the
 * track mapped, which Jellyfin's audio endpoint never does (2026-09-26).
 */
class AudioRenditionsTest {
    private val jellyfinMaster = """
        #EXTM3U
        #EXT-X-STREAM-INF:BANDWIDTH=20000000,AVERAGE-BANDWIDTH=20000000,VIDEO-RANGE=SDR,CODECS="avc1.640028,mp4a.40.2",RESOLUTION=1920x1080,FRAME-RATE=23.976
        main.m3u8?DeviceId=dev&MediaSourceId=ms&PlaySessionId=psid&ApiKey=secret
    """.trimIndent()

    private val audio = listOf(
        AudioTrack(index = 1, language = "eng", label = "English - DTS - 5.1 - Default", isDefault = true),
        AudioTrack(index = 2, language = "dan", label = "Dansk \"tale\" - AC3 - Stereo"),
        AudioTrack(index = 3, language = "eng", label = "English - Commentary"),
    )

    private fun rendition(pos: Int, uri: String?) = AudioRenditions.Rendition(pos, audio[pos].index, audio[pos].label, audio[pos].language, uri)

    @Test
    fun `the variant joins the audio group and becomes absolute`() {
        val m = composeMaster(jellyfinMaster, "https://jf.example/videos/abc/", listOf(rendition(0, null), rendition(1, "audio/1/main.m3u8")))
        val lines = m.lines()
        assertEquals("#EXTM3U", lines.first())
        val inf = lines.first { it.startsWith("#EXT-X-STREAM-INF:") }
        assertTrue(inf.endsWith(",AUDIO=\"aud\""), inf)
        assertEquals("https://jf.example/videos/abc/main.m3u8?DeviceId=dev&MediaSourceId=ms&PlaySessionId=psid&ApiKey=secret", lines[lines.indexOf(inf) + 1])
        assertEquals(1, m.split("#EXTM3U").size - 1, "one header, not Jellyfin's copied through")
    }

    @Test
    fun `the carried track is the only default and has no URI and the others never autoselect`() {
        val m = composeMaster(jellyfinMaster, "https://jf.example/videos/abc/", listOf(rendition(0, null), rendition(1, "https://x/2"), rendition(2, "https://x/3")))
        val media = m.lines().filter { it.startsWith("#EXT-X-MEDIA:TYPE=AUDIO") }
        assertEquals(3, media.size)
        assertTrue(media[0].contains("DEFAULT=YES,AUTOSELECT=YES") && !media[0].contains("URI="), media[0])
        for (l in media.drop(1)) { assertContains(l, "DEFAULT=NO,AUTOSELECT=NO,URI=\""); assertFalse(l.contains("DEFAULT=YES"), l) }
        // NAME is unique (a player merges renditions sharing one) and keyed by position; a quote cannot break it.
        assertContains(media[0], "NAME=\"a0 English - DTS - 5.1 - Default\"")
        assertContains(media[1], "NAME=\"a1 Dansk 'tale' - AC3 - Stereo\"")
        assertContains(media[1], "LANGUAGE=\"dan\"")
    }

    @Test
    fun `renditions are made in the codec the variant's audio is in`() = runBlocking {
        // Measured on the stue TV 2026-09-26: a carried AC3 track is copied (`ac-3`), and AAC renditions
        // beside it failed the first switch ("Unable to bind a sample queue to TrackGroup with MIME type audio/ac3").
        val ac3 = jellyfinMaster.replace("mp4a.40.2", "ac-3")
        assertEquals("ac3", renditionAudioCodec(ac3))
        assertEquals("eac3", renditionAudioCodec(jellyfinMaster.replace("mp4a.40.2", "ec-3")))
        assertEquals("aac", renditionAudioCodec(jellyfinMaster))
        assertEquals("mp3", renditionAudioCodec(jellyfinMaster.replace("mp4a.40.2", "mp4a.40.34")))
        assertEquals("aac", renditionAudioCodec(jellyfinMaster.replace(",mp4a.40.2", "")), "no audio codec at all")
        assertContains(renditionCommand(src(2, 6), "ac3", 10, "/d"), "-c:a ac3 -b:a 640k -ac 6 ")
        assertContains(renditionCommand(src(2, 2), "aac", 10, "/d"), "-c:a aac -b:a 192k -ac 2 ")
        assertContains(renditionCommand(src(1, 8), "aac", 10, "/d"), "-c:a aac -b:a 640k -ac 6 ", message = "7.1 is folded to 5.1")
        assertContains(renditionCommand(src(2, 6), "mp3", 10, "/d"), "-c:a libmp3lame -b:a 320k -ac 2 ")
    }

    private fun src(audioOrder: Int, channels: Int?) = RenditionSource("/mnt/media/it's a film.mkv", audioOrder, channels, 6_756_352)

    @Test
    fun `a rendition job maps the picked track and nothing else — on Jellyfin's timing`() {
        // 2026-09-26: Jellyfin's audio-only job had no -map at all — ffmpeg took the track with the most
        // channels (English TrueHD) whatever was asked, plus a subtitle stream that cut empty segments.
        val cmd = renditionCommand(src(2, 6), "aac", 100, "/tmp/js-renditions/x")
        assertContains(cmd, "-ss 300.000 -i '/mnt/media/it'\\''s a film.mkv' -map 0:a:2 -sn -dn -vn ")
        assertContains(cmd, "-copyts -avoid_negative_ts disabled")
        assertContains(cmd, "-f hls -max_delay 5000000 -hls_time 3 -hls_segment_type mpegts -hls_flags temp_file -start_number 100 ")
        assertContains(cmd, "-hls_segment_filename '/tmp/js-renditions/x/s%d.ts'")
        assertFalse(cmd.contains(" -t "), "with -copyts an output -t counts from the copied timestamps and stops at once (measured)")
    }

    @Test
    fun `a rendition playlist is the whole file in 3 s segments`() {
        val p = renditionPlaylist(7_500)
        assertEquals(listOf("#EXTINF:3.000,", "0.ts", "#EXTINF:3.000,", "1.ts", "#EXTINF:1.500,", "2.ts"), p.lines().filter { it.startsWith("#EXTINF") || it.endsWith(".ts") })
        assertContains(p, "#EXT-X-PLAYLIST-TYPE:VOD")
        assertTrue(p.trimEnd().endsWith("#EXT-X-ENDLIST"))
        assertEquals(2253, renditionPlaylist(6_756_352).lines().count { it.endsWith(".ts") }, "Now You See Me: 1:52:36.352")
    }

    @Test
    fun `a single track or an unknown carried track registers nothing`() = runBlocking {
        val r = AudioRenditions { null }
        val later = kotlin.time.Clock.System.now().toEpochMilliseconds() + 60_000
        assertNull(r.register("P", "https://jf/videos/abc/master.m3u8", audio.take(1), 1, later, "/m/f.mkv", 60_000))
        assertNull(r.register("P", "https://jf/videos/abc/master.m3u8", audio, 9, later, "/m/f.mkv", 60_000))
        assertNull(r.register("P", "https://jf/videos/abc/master.m3u8", audio, 1, later, "/m/f.mkv", 0), "no length, no playlist")
    }

    @Test
    fun `the renditions are this server's own — next to the master`() = runBlocking {
        var fetched: String? = null
        val r = AudioRenditions { url -> fetched = url; jellyfinMaster.replace("mp4a.40.2", "ac-3") }
        val later = kotlin.time.Clock.System.now().toEpochMilliseconds() + 60_000
        val streamId = r.register("P", "https://jf/videos/abc/master.m3u8?ApiKey=tok", audio, 1, later, "/m/f.mkv", 60_000)!!
        val m = r.master(streamId)!!
        assertEquals("https://jf/videos/abc/master.m3u8?ApiKey=tok", fetched)
        assertContains(m, "URI=\"audio/1/main.m3u8\""); assertContains(m, "URI=\"audio/2/main.m3u8\"")
        assertFalse(m.contains("/Audio/"), "never Jellyfin's audio endpoint")
        assertNull(r.playlist(streamId, 0), "the carried track is the video's own audio — no playlist of its own")
        assertEquals(20, r.playlist(streamId, 1)!!.lines().count { it.endsWith(".ts") })
        assertNull(r.playlist(streamId, 7))
        assertNull(r.master("not-an-id"))
        assertNull(r.segment(streamId, 1, 20), "past the end of the file")
    }

    @Test
    fun `a warm-only job stays a few segments ahead and playback a minute`() {
        assertEquals(3, renditionPauseAhead(0))
        assertEquals(3, renditionPauseAhead(1), "one request is the picker's warm: the viewer may never pick it")
        assertEquals(20, renditionPauseAhead(2))
        assertTrue(AudioRenditionJobs.RESUME_AHEAD < AudioRenditionJobs.PAUSE_AHEAD)
    }

    @Test
    fun `a seek back to a segment the job already dropped starts a new job - DEB-10088`() {
        // A job from 0 that has served 20..30 has deleted 0..10: segment 6 will never appear in it.
        assertTrue(jobReaches(stopped = false, floor = 11, highest = 39, exited = false, k = 11))
        assertFalse(jobReaches(stopped = false, floor = 11, highest = 39, exited = false, k = 6))
        assertTrue(jobReaches(stopped = false, floor = 0, highest = 21, exited = false, k = 26), "forward within the reach: the job goes on")
        assertFalse(jobReaches(stopped = false, floor = 0, highest = 21, exited = false, k = 32))
        assertFalse(jobReaches(stopped = false, floor = 0, highest = 39, exited = true, k = 40), "an exited job makes nothing more")
        assertFalse(jobReaches(stopped = true, floor = 0, highest = 21, exited = false, k = 5))
    }

    // R382 — ffmpeg is given the track's place among the file's own audio streams, never Jellyfin's number.
    private fun ft(index: Int, kind: dev.jellystructure.model.TrackKind, codec: String, lang: String?) =
        dev.jellystructure.model.Track(index, "$index", kind, codec, lang, null, false, false)

    @Test
    fun `external subtitles shift Jellyfin's numbers - the rendition maps the file's own audio order`() {
        // 2026-10-08, a real film: 3 external subtitles, so Jellyfin lists the embedded audio as 4 and 5; in the file
        // they are streams 1 and 2 (0 is the video), i.e. audio 0 and 1.
        val jf = listOf(AudioTrack(index = 4, language = "eng", label = "TrueHD 7.1", codec = "truehd"), AudioTrack(index = 5, language = "eng", label = "AC3 5.1", codec = "ac3"))
        val file = listOf(ft(0, dev.jellystructure.model.TrackKind.VIDEO, "h264", "eng"), ft(1, dev.jellystructure.model.TrackKind.AUDIO, "truehd", "eng"),
            ft(2, dev.jellystructure.model.TrackKind.AUDIO, "ac3", "eng"), ft(3, dev.jellystructure.model.TrackKind.SUBTITLE, "hdmv_pgs_subtitle", "eng"))
        assertEquals(listOf(0, 1), fileAudioOrder(jf, file))
        assertContains(renditionCommand(src(1, 6), "aac", 0, "/d"), "-map 0:a:1 ")
    }

    @Test
    fun `no confident match means no rendition`() {
        val jf = listOf(AudioTrack(index = 2, language = "eng", label = "a", codec = "ac3"), AudioTrack(index = 3, language = "dan", label = "b", codec = "aac"))
        val two = listOf(ft(1, dev.jellystructure.model.TrackKind.AUDIO, "ac3", "eng"), ft(2, dev.jellystructure.model.TrackKind.AUDIO, "aac", "dan"))
        assertEquals(listOf(0, 1), fileAudioOrder(jf, two))
        // An external audio file (314's sidecar) makes Jellyfin list one more track than the file holds.
        assertNull(fileAudioOrder(jf + AudioTrack(index = 0, language = "eng", label = "c", codec = "aac"), two))
        // The languages disagree track by track.
        assertNull(fileAudioOrder(jf, listOf(ft(1, dev.jellystructure.model.TrackKind.AUDIO, "ac3", "dan"), ft(2, dev.jellystructure.model.TrackKind.AUDIO, "aac", "eng"))))
        // The codecs disagree (dca is ffprobe's old name for DTS and still matches).
        assertNull(fileAudioOrder(jf, listOf(ft(1, dev.jellystructure.model.TrackKind.AUDIO, "eac3", "eng"), ft(2, dev.jellystructure.model.TrackKind.AUDIO, "aac", "dan"))))
        assertEquals(listOf(0), fileAudioOrder(listOf(AudioTrack(index = 5, language = null, label = null, codec = "dts")), listOf(ft(1, dev.jellystructure.model.TrackKind.AUDIO, "dca", null))))
    }

    @Test
    fun `a language named by its other code still matches - fra is fre`() {
        // 2026-10-09, live: Jellyfin says `fra` (639-2/T) for a track the file tags `fre` (639-2/B); the film went to Jellyfin.
        val jf = listOf(AudioTrack(index = 4, language = "eng", label = "a", codec = "truehd"), AudioTrack(index = 5, language = "fra", label = "b", codec = "ac3"),
            AudioTrack(index = 6, language = "deu", label = "c", codec = "ac3"))
        val file = listOf(ft(1, dev.jellystructure.model.TrackKind.AUDIO, "truehd", "eng"), ft(2, dev.jellystructure.model.TrackKind.AUDIO, "ac3", "fre"),
            ft(3, dev.jellystructure.model.TrackKind.AUDIO, "ac3", "ger"))
        assertEquals(listOf(0, 1, 2), fileAudioOrder(jf, file))
        // Two letters against three still matches; a different language still doesn't.
        assertEquals(listOf(0), fileAudioOrder(listOf(AudioTrack(index = 2, language = "fr", label = null, codec = "ac3")), listOf(ft(1, dev.jellystructure.model.TrackKind.AUDIO, "ac3", "fre"))))
        assertNull(fileAudioOrder(listOf(AudioTrack(index = 2, language = "fra", label = null, codec = "ac3")), listOf(ft(1, dev.jellystructure.model.TrackKind.AUDIO, "ac3", "spa"))))
    }

    @Test
    fun `register offers no renditions when the file's audio can't be matched`(): Unit = kotlinx.coroutines.runBlocking {
        val r = AudioRenditions { null }
        val later = kotlin.time.Clock.System.now().toEpochMilliseconds() + 60_000
        val jf = listOf(AudioTrack(index = 4, language = "eng", label = "a", codec = "truehd"), AudioTrack(index = 5, language = "dan", label = "b", codec = "ac3"))
        val mismatch = listOf(ft(1, dev.jellystructure.model.TrackKind.AUDIO, "truehd", "eng"))
        assertNull(r.register("P", "https://jf/videos/abc/master.m3u8", jf, 4, later, "/m/f.mkv", 60_000, fileTracks = mismatch))
    }
}
