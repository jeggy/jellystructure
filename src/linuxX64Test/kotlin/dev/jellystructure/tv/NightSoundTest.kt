package dev.jellystructure.tv

import dev.jellystructure.config.EncoderConfig
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import dev.jellystructure.shared.tv.AudioTrack
import dev.jellystructure.shared.tv.ClientCapabilities
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-10059 (Night sound, FR-5 to FR-8, FR-12) — the filter, our encoder's renditions, R291's renditions, and when it applies. */
class NightSoundTest {
    private val n2 = "acompressor=threshold=0.031:ratio=6:attack=10:release=200:makeup=3,alimiter=limit=0.891:level=0:latency=1"

    // ── FR-8 — the chain ─────────────────────────────────────────────────────────────────────────────────────────

    @Test fun `the downmix keeps the centre forward for 5_1 and 7_1 and leaves mono and stereo alone`() {
        assertEquals(n2, nightSoundFilter(1))
        assertEquals(n2, nightSoundFilter(2))
        assertEquals("pan=stereo|c0=c2+0.30*c0+0.30*c4|c1=c2+0.30*c1+0.30*c5,$n2", nightSoundFilter(6))
        assertEquals("pan=stereo|c0=c2+0.30*c0+0.30*c4+0.30*c6|c1=c2+0.30*c1+0.30*c5+0.30*c7,$n2", nightSoundFilter(8))
        assertEquals("aformat=channel_layouts=stereo,$n2", nightSoundFilter(3), "any other count: ffmpeg's own downmix")
        assertEquals("aformat=channel_layouts=stereo,$n2", nightSoundFilter(null), "unknown: ffmpeg's own downmix")
    }

    @Test fun `each candidate is its own levelling and every one ends on the -1 dB ceiling`() {
        assertEquals("acompressor=threshold=0.063:ratio=3:attack=20:release=250:makeup=2,alimiter=limit=0.891:level=0:latency=1",
            nightSoundFilter(2, NightSoundCandidate.N1_GENTLE))
        assertEquals(n2, nightSoundFilter(2, NightSoundCandidate.N2_MEDIUM))
        assertEquals("dynaudnorm=f=250:g=15:p=0.9:m=8,alimiter=limit=0.891:level=0:latency=1", nightSoundFilter(2, NightSoundCandidate.N3_STRONG))
        assertEquals(NightSoundCandidate.N2_MEDIUM, NIGHT_SOUND_CANDIDATE, "N2 ships first; QA's pick (FR-13) moves this one constant")
    }

    // ── FR-5 — when it applies, and the log's words ──────────────────────────────────────────────────────────────

    @Test fun `it applies to a film or episode on this disk for a player that takes renditions and says why not otherwise`() {
        assertNull(nightSoundUnavailable(filmOrEpisode = true, localFile = true, hlsAudioRenditions = true))
        assertEquals("not a film or episode", nightSoundUnavailable(false, true, true))
        assertEquals("file not on this server's disk", nightSoundUnavailable(true, false, true))
        assertEquals("no audio renditions", nightSoundUnavailable(true, true, false))
        assertEquals("night sound off", nightSoundWords(false, null))
        assertEquals("night sound on", nightSoundWords(true, null))
        assertEquals("night sound unavailable (no audio renditions)", nightSoundWords(true, "no audio renditions"))
    }

    // ── FR-6 — our encoder ───────────────────────────────────────────────────────────────────────────────────────

    private val src = EncoderSource("/m/film.mkv", 7_200_000, "h264", 1920, 1080, 8_000_000, hdr = false, frameRate = 24.0)
    private fun plan(night: Boolean) = EncoderPlan(src, EncoderCodec.H264, EncoderMux.TS, encoderRungs(EncoderCodec.H264, 1920, 1080, 8_000_000, null), 0,
        listOf(
            if (night) EncoderAudio(0, 0, "aac", 2, "eng", "English 5.1", true, nightSound = true, sourceChannels = 6) else EncoderAudio(0, 0, "aac", 6, "eng", "English 5.1", true),
            if (night) EncoderAudio(1, 1, "aac", 2, "dan", "Dansk", false, nightSound = true, sourceChannels = 2) else EncoderAudio(1, 1, "aac", 2, "dan", "Dansk", false),
        ), null, 0)

    @Test fun `a night-sound plan filters every rendition and writes stereo AAC at 48 kHz and never a copy`() {
        val cmd = encoderCommand(plan(night = true), 0, "/tmp/x")
        assertContains(cmd, " -filter:a:0 '${nightSoundFilter(6)}' -c:a:0 aac -b:a:0 192000 -ac:a:0 2 -ar:a:0 48000")
        assertContains(cmd, " -filter:a:1 '$n2' -c:a:1 aac -b:a:1 192000 -ac:a:1 2 -ar:a:1 48000")
        assertFalse(Regex("-c:a:\\d+ copy").containsMatchIn(cmd), cmd)
        val graph = Regex("-filter_complex '([^']*)'").find(cmd)!!.groupValues[1]
        assertEquals(Regex("-filter_complex '([^']*)'").find(encoderCommand(plan(night = false), 0, "/tmp/x"))!!.groupValues[1], graph, "the picture's graph is untouched")
        val m = encoderMaster(plan(night = true))
        assertTrue(m.lines().filter { it.startsWith("#EXT-X-MEDIA:TYPE=AUDIO") }.all { it.contains("CHANNELS=\"2\"") }, m)
        assertTrue(m.lines().filter { it.startsWith("#EXT-X-STREAM-INF") }.all { it.contains("mp4a.40.2") })
        assertEquals(192_000L, audioBitrate(plan(night = true).audio[0]))
        assertTrue(encoderWords(plan(night = true)).endsWith(" · H.264 · night sound"), encoderWords(plan(night = true)))
        assertFalse(encoderWords(plan(night = false)).contains("night"))
    }

    @Test fun `a stored plan without the field decodes as plain and writes today's command byte for byte`() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val stored = json.encodeToString(EncoderPlan.serializer(), plan(night = false))
            .replace(",\"nightSound\":false", "").replace(",\"sourceChannels\":null", "")
        assertFalse(stored.contains("nightSound") || stored.contains("sourceChannels"), stored)
        val back = json.decodeFromString(EncoderPlan.serializer(), stored)
        assertTrue(back.audio.none { it.nightSound })
        assertEquals(encoderCommand(plan(night = false), 3, "/d"), encoderCommand(back, 3, "/d"))
        assertContains(encoderCommand(back, 3, "/d"), " -c:a:0 aac -b:a:0 384000 -ac:a:0 6")
    }

    private val tracks = listOf(
        Track(0, "v:0", TrackKind.VIDEO, "h264", null, null, true, false, width = 1920, height = 1080, videoRange = "SDR", videoBitrate = 8_000_000, durationMs = 7_200_000),
        Track(1, "a:0", TrackKind.AUDIO, "eac3", "eng", null, true, false),
        Track(2, "a:1", TrackKind.AUDIO, "ac3", "dan", null, false, false),
    )
    private val audio = listOf(AudioTrack(1, "eng", "English", "eac3", 6, true), AudioTrack(2, "dan", "Dansk", "ac3", 2, false))
    private fun encoder() = Encoder({ EncoderConfig(enabled = true, workDir = "/tmp/js-encoder-test") }, cardsOverride = { listOf(EncoderCard(0, "Quadro P4000", null, 0)) }, ffmpegOverride = { true })
    private val dolbyTv = ClientCapabilities(videoCodecs = listOf("h264"), hlsAdaptive = true, hlsAudioRenditions = true, maxAudioChannels = 6, platformAudioDecoders = listOf("ac3", "eac3"))

    @Test fun `planFor with Night sound makes every track a filtered AAC rendition whatever the device decodes`() = runBlocking<Unit> {
        val enc = encoder()
        val plain = enc.planFor(dolbyTv, "tv", "/m/film.mkv", 7_200_000, tracks, audio, 1, takeBps = null, noRecord = true, sourceVideoRange = "SDR").first!!
        assertEquals(listOf("eac3", "eac3"), plain.audio.map { it.codec }, "FR-313-5a: a Dolby device's master is the film's own family")
        val night = enc.planFor(dolbyTv, "tv", "/m/film.mkv", 7_200_000, tracks, audio, 1, takeBps = null, noRecord = true, sourceVideoRange = "SDR", nightSound = true).first!!
        assertEquals(listOf("aac", "aac"), night.audio.map { it.codec })
        assertEquals(listOf(2, 2), night.audio.map { it.channels })
        assertEquals(listOf(6, 2), night.audio.map { it.sourceChannels }, "the chain's downmix reads the track's own channels")
        assertTrue(night.audio.all { it.nightSound && !it.copy })
        assertEquals(listOf(true, false), night.audio.map { it.default })
    }

    @Test fun `a prewarm made with the other value is never adopted`() = runBlocking<Unit> {
        val enc = encoder().also { it.kickJobs = false }
        val far = Long.MAX_VALUE / 2
        val plain = enc.planFor(dolbyTv, "tv", "/m/film.mkv", 7_200_000, tracks, audio, 1, takeBps = null, noRecord = true, sourceVideoRange = "SDR").first!!
        val night = enc.planFor(dolbyTv, "tv", "/m/film.mkv", 7_200_000, tracks, audio, 1, takeBps = null, noRecord = true, sourceVideoRange = "SDR", nightSound = true).first!!
        enc.prewarm(plain, "dev", "item", 0, far)
        assertNull(enc.adoptPrewarm("dev", "item", night, 0, "ps-night", far), "a plain warm stream is not a night-sound play's")
        enc.cancelPrewarm("dev", "item")
        enc.prewarm(night, "dev", "item2", 0, far)
        assertNull(enc.adoptPrewarm("dev", "item2", plain, 0, "ps-plain", far), "nor the other way round")
        enc.cancelPrewarm("dev", "item2")
        enc.prewarm(night, "dev", "item3", 0, far)
        assertNotNull(enc.adoptPrewarm("dev", "item3", night, 0, "ps-same", far), "the same value is adopted as before")
    }

    // ── FR-7 — R291's renditions on Jellyfin's master ────────────────────────────────────────────────────────────

    @Test fun `a night-sound rendition carries the chain on the file's clock and the 3 s grid`() {
        val cmd = renditionCommand(RenditionSource("/m/f.mkv", 1, 6, 6_000_000, nightSound = true), "ac3", 100, "/d")
        assertContains(cmd, "-af '${nightSoundFilter(6)}' -c:a aac -b:a 192k -ac 2 -ar 48000 ")
        assertContains(cmd, "-copyts -avoid_negative_ts disabled")
        assertContains(cmd, "-f hls -max_delay 5000000 -hls_time 3 -hls_segment_type mpegts -hls_flags temp_file -start_number 100 ")
        val plain = renditionCommand(RenditionSource("/m/f.mkv", 1, 6, 6_000_000), "ac3", 100, "/d")
        assertFalse(plain.contains("-af "), plain)
        assertContains(plain, "-c:a ac3 -b:a 640k -ac 6 ")
    }

    private val jellyfinMaster = """
        #EXTM3U
        #EXT-X-STREAM-INF:BANDWIDTH=9000000,AVERAGE-BANDWIDTH=9000000,VIDEO-RANGE=SDR,CODECS="avc1.640028,ac-3",RESOLUTION=1920x1080,FRAME-RATE=23.976
        main.m3u8?DeviceId=dev&MediaSourceId=ms&PlaySessionId=psid&ApiKey=secret
    """.trimIndent()
    private val three = listOf(
        AudioTrack(index = 1, language = "eng", label = "English", isDefault = true, channels = 6),
        AudioTrack(index = 2, language = "dan", label = "Dansk", channels = 2),
        AudioTrack(index = 3, language = "eng", label = "Commentary", channels = 2),
    )
    private val later get() = kotlin.time.Clock.System.now().toEpochMilliseconds() + 60_000

    @Test fun `a one-track file gets one night rendition with a URI as the default`() = runBlocking<Unit> {
        val r = AudioRenditions { jellyfinMaster }
        assertNull(r.register("P", "https://jf/videos/abc/master.m3u8", three.take(1), 1, later, "/m/f.mkv", 60_000), "a plain master for one track: nothing, as today")
        val id = r.register("P", "https://jf/videos/abc/master.m3u8", three.take(1), 1, later, "/m/f.mkv", 60_000, nightSound = true)!!
        assertTrue(r.isNightSound(id))
        val media = r.master(id)!!.lines().filter { it.startsWith("#EXT-X-MEDIA:TYPE=AUDIO") }
        assertEquals(listOf("#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"aud\",NAME=\"a0 English\",LANGUAGE=\"eng\",DEFAULT=YES,AUTOSELECT=YES,CHANNELS=\"2\",URI=\"audio/0/main.m3u8\""), media)
        assertNotNull(r.playlist(id, 0), "the playing track has its own playlist: Jellyfin's muxed audio is never what is heard")
    }

    @Test fun `a three-track night master lists three renditions with the playing one the default and AAC in the variant`() = runBlocking<Unit> {
        val r = AudioRenditions { jellyfinMaster }
        val id = r.register("P", "https://jf/videos/abc/master.m3u8", three, 2, later, "/m/f.mkv", 60_000, nightSound = true)!!
        val m = r.master(id)!!
        val media = m.lines().filter { it.startsWith("#EXT-X-MEDIA:TYPE=AUDIO") }
        assertEquals(3, media.size)
        assertTrue(media.all { it.contains("URI=\"audio/") && it.contains("CHANNELS=\"2\"") }, m)
        assertEquals(listOf(false, true, false), media.map { it.contains("DEFAULT=YES") })
        val inf = m.lines().first { it.startsWith("#EXT-X-STREAM-INF:") }
        assertContains(inf, "CODECS=\"avc1.640028,mp4a.40.2\"")
        assertTrue(inf.endsWith(",AUDIO=\"aud\""), inf)
    }

    @Test fun `a plain master is unchanged`() = runBlocking<Unit> {
        val r = AudioRenditions { jellyfinMaster }
        val id = r.register("P", "https://jf/videos/abc/master.m3u8", three, 2, later, "/m/f.mkv", 60_000)!!
        assertFalse(r.isNightSound(id))
        val m = r.master(id)!!
        assertEquals(composeMaster(jellyfinMaster, "https://jf/videos/abc/", listOf(
            AudioRenditions.Rendition(0, 1, "English", "eng", "audio/0/main.m3u8", 6, 0),
            AudioRenditions.Rendition(1, 2, "Dansk", "dan", null, 2, 1),
            AudioRenditions.Rendition(2, 3, "Commentary", "eng", "audio/2/main.m3u8", 2, 2),
        )), m)
        assertContains(m, "CODECS=\"avc1.640028,ac-3\"")
        assertFalse(m.contains("CHANNELS="))
        assertEquals(jellyfinMaster.lines()[1], nightStreamInf(jellyfinMaster.lines()[1], null))
    }

    @Test fun `the variant's audio codec is named AAC whatever Jellyfin muxed`() {
        fun codecs(c: String) = nightStreamInf("#EXT-X-STREAM-INF:BANDWIDTH=1,CODECS=\"$c\",RESOLUTION=1x1", 0)
        assertContains(codecs("hvc1.2.4.L150.B0,ec-3"), "CODECS=\"hvc1.2.4.L150.B0,mp4a.40.2\"")
        assertContains(codecs("avc1.640028,mp4a.40.2"), "CODECS=\"avc1.640028,mp4a.40.2\"")
        assertContains(codecs("avc1.640028"), "CODECS=\"avc1.640028,mp4a.40.2\"")
        assertContains(codecs("avc1.640028,mp4a.40.34"), "CODECS=\"avc1.640028,mp4a.40.2\"")
    }
}
