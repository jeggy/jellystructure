@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.jellystructure.ravilo.ui.seams

import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.test.utils.FakeAudioRenderer
import androidx.media3.test.utils.FakeClock
import androidx.media3.test.utils.FakeMediaSource
import androidx.media3.test.utils.FakeTimeline
import androidx.media3.test.utils.FakeVideoRenderer
import androidx.media3.test.utils.robolectric.TestPlayerRunHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.jellystructure.ravilo.castv2.CastDevice
import dev.jellystructure.shared.tv.SessionRoom
import dev.jellystructure.shared.tv.SoundDelayVote
import dev.jellystructure.shared.tv.SoundReport
import dev.jellystructure.shared.tv.SoundStream
import dev.jellystructure.shared.tv.SyncMessage
import dev.jellystructure.shared.tv.SyncState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-8494 (FR-6, FR-7, FR-8) — the host on a real ExoPlayer (fake clock, fake renderers) and a fake link: the TV's own audio is off while the
 * sound is on a speaker; a drop pauses the film at the place the speaker reached and asks; *Play on the TV* plays on from there with the TV's
 * audio; the remote's sound keys are the speaker's on a speaker and pass through on *This TV*.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SpeakerSoundHostTest {
    private class FakeLink : SoundLink {
        var loads = 0
        var stopped = 0
        var loss: LinkLoss? = null
        var sink: ((String) -> Unit)? = null
        val volumes = mutableListOf<Double>()
        val mutes = mutableListOf<Boolean>()
        override suspend fun open() = true
        override fun load(url: String, startSec: Double, sessionId: String) { loads++ }
        val syncs = mutableListOf<String>()
        override fun sendSync(payload: () -> String) { syncs += payload() }
        override fun onSync(sink: ((String) -> Unit)?) { this.sink = sink }
        override fun lost() = loss
        var level = 0.5
        override fun volumeLevel() = level
        override fun setVolume(level: Double) { volumes += level }
        override fun setMuted(muted: Boolean) { mutes += muted }
        override fun stopApp() { stopped++ }
        override fun close() {}
    }

    private val video = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).setWidth(1280).setHeight(720).build()
    private val audio = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC).build()
    // Not auto-advancing: under Robolectric a FakeClock moves the main looper's clock with its own, so a fake player that plays by itself ran the
    // host's own timers (the end wait, a start's debounce) from its playback thread, by as much as the two threads' race gave it. Only a test moves it.
    private val clock = FakeClock(false)
    private val main = Handler(Looper.getMainLooper())
    private val link = FakeLink()
    private var now = 0.0
    private val restarts = mutableListOf<Long>()
    /** DEB-10906 (FR-21) — what the host told the server. */
    private val reports = mutableListOf<SoundReport>()
    private val logged = mutableListOf<String>()
    private var playerNs = 0L
    private lateinit var player: ExoPlayer
    private lateinit var host: SpeakerSoundHost
    private lateinit var port: SoundPlayerPort
    private val speaker = CastDevice("dev-1", "Stue", "Google Home", "10.0.0.5", 8009, 4, null)
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val stored = mutableMapOf<String, Int>()
    private val delays = object : SpeakerDelays {
        override fun get(castDeviceId: String) = stored[castDeviceId] ?: 0
        override fun set(castDeviceId: String, ms: Int) { stored[castDeviceId] = ms }
    }

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val renderers = RenderersFactory { handler, videoListener, audioListener, _, _ ->
            val h = clock.createHandler(handler.looper, null)
            arrayOf<Renderer>(FakeVideoRenderer(h, videoListener), FakeAudioRenderer(h, audioListener))
        }
        player = ExoPlayer.Builder(ctx, renderers).setClock(clock).build()
        player.setMediaSource(FakeMediaSource(FakeTimeline(FakeTimeline.TimelineWindowDefinition(true, false, 600_000_000L)), video, audio))
        player.playWhenReady = true
        player.prepare()
        player.seekTo(5_000L)
        TestPlayerRunHelper.runUntilPlaybackState(player, Player.STATE_READY)
        port = object : SoundPlayerPort {
            override val exo: ExoPlayer get() = player
            override val mainHandler: Handler get() = main
            override fun restartAt(positionMs: Long) {
                restarts += positionMs
                val play = player.playWhenReady
                player.stop(); player.seekTo(positionMs); player.prepare(); player.playWhenReady = play
            }
            override fun jellyfinAudioIndex(row: Int): Int? = row + 1
            override fun vsyncMs() = 20.0
        }
        host = SpeakerSoundHost(port, scope, { now }, { logged += it }, { "RECEIVER" }, { _, _ -> link }, SoundTiming(tickMs = 1_000_000L), delays, { if (it == speaker.id) speaker else null },
            latency = { 43 }, playerNowNs = { playerNs }, nameOf = { if (it == "away") "Kitchen" else null }, build = { "1.85-test" })
        reports.clear()
        TvSpeakerSound.reporter = { reports += it }
        // 30 s long: every FINISHED these tests send is inside FR-27 (DEB-11488)'s last 30 s, so it is the end, as DEB-9924 has it.
        TvSpeakerSound.source = { SoundStream("http://server/api/tv/stream/x/sound/main.m3u8", 30_000L, it ?: 1) }
    }

    @After fun tearDown() {
        host.close("test over")
        TvSpeakerSound.source = null
        TvSpeakerSound.reporter = null
        TvSpeakerSound.controls = null
        TvSpeakerSound.showDrop(null)
        TvSpeakerSound.showNotice(null)
        TvSpeakerSound.setPlace(null); TvSpeakerSound.hideReadout()
        TvSpeakerSound.chooser = null
        SpeakerClock.windowOffsetUs = 0L
        scope.cancel()
        player.release()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun audioDisabled() = C.TRACK_TYPE_AUDIO in player.trackSelectionParameters.disabledTrackTypes

    /** A locked speaker at the film's [filmMs]: pongs, then eight PLAYING reports. */
    private fun lockAt(filmMs: Long) {
        repeat(3) { now += 10; val t1 = now - 10; link.sink!!(SyncMessage.Pong(0, t1, t1 + 1005, t1 + 1005.1).encode()) }
        repeat(8) { i -> now += 200; link.sink!!(SyncMessage.Pos(0, (filmMs + 200L * (i + 1)) / 1000.0, now + 1000, SyncState.PLAYING).encode()) }
    }

    @Test fun `the TV's own audio is off while the sound is on a speaker, and the receiver was asked for the film's sound`() {
        host.choose(speaker)
        idle()
        assertTrue(audioDisabled(), "no audio decoder on the TV while a speaker plays the sound")
        assertTrue(SpeakerClock.wanted)
        assertTrue(host.onSpeaker)
        assertEquals(1, link.loads)
        assertEquals(listOf(5_000L), restarts, "the renderers are enabled afresh as a start")
    }

    @Test fun `a drop pauses the film where the speaker reached, and Play on the TV resumes there with the TV's audio`() {
        host.choose(speaker)
        idle()
        lockAt(5_000L)
        val held = assertNotNull(host.currentEngine?.positionMs())
        link.loss = LinkLoss("the device closed the connection", false)
        assertEquals(false, host.currentEngine!!.tick())
        idle()
        assertFalse(player.playWhenReady, "nothing plays until the viewer chooses")
        assertEquals(SpeakerDrop("Stue"), TvSpeakerSound.drop.value)
        assertTrue(kotlin.math.abs(player.currentPosition - held) < 300, "paused at the speaker's place: ${player.currentPosition} vs $held")
        assertTrue(audioDisabled(), "still no TV audio behind the question")

        host.playOnTv()
        idle()
        assertFalse(audioDisabled(), "the TV's own sound is back")
        assertTrue(player.playWhenReady, "plays on")
        assertNull(TvSpeakerSound.drop.value)
        assertFalse(SpeakerClock.wanted)
        assertFalse(host.onSpeaker)
        assertTrue(kotlin.math.abs(restarts.last() - held) < 300, "from the held place: ${restarts.last()} vs $held")
    }

    /** DEB-11351 (FR-24) — a report from the speaker at the TV's [now], the film at [filmMs] on its clock. */
    private fun report(state: SyncState, filmMs: Long) { link.sink!!(SyncMessage.Pos(0, filmMs / 1000.0, now + 1000, state).encode()) }

    @Test fun `a speaker paused from outside pauses the film at its place, and a play from outside plays it on (DEB-11351, FR-24)`() {
        host.choose(speaker); idle(); lockAt(5_000L); idle()
        assertTrue(player.playWhenReady)
        now += 100; report(SyncState.PAUSED, 6_900L)
        now += 600; host.currentEngine!!.tick(); idle()
        assertFalse(player.playWhenReady, "the film is paused as by the remote's pause, with no question and no ring")
        assertNull(TvSpeakerSound.drop.value, "a pause is not a drop")
        assertTrue(host.onSpeaker, "the sound stays on the speaker")
        assertTrue(kotlin.math.abs(player.currentPosition - 6_900L) < 300, "at the speaker's place: ${player.currentPosition}")
        assertTrue(logged.any { "paused elsewhere" in it }, logged.toString())

        repeat(5) { i -> now += 200; report(SyncState.PLAYING, 6_900L + 200L * (i + 1)) }
        idle()
        assertTrue(player.playWhenReady, "a play made elsewhere plays the film on")
        assertTrue(host.onSpeaker)
        assertTrue(logged.any { "played elsewhere" in it }, logged.toString())
    }

    @Test fun `a PAUSED that the stream's FINISHED follows does not pause the film (DEB-11351, FR-24)`() {
        host.choose(speaker); idle(); lockAt(5_000L); idle()
        now += 100; report(SyncState.PAUSED, 6_900L)
        now += 300; host.currentEngine!!.tick()
        now += 30; report(SyncState.FINISHED, 0L)
        now += 600; host.currentEngine!!.tick(); idle()
        assertTrue(player.playWhenReady, "the film's end is not a pause")
    }

    @Test fun `Back on the drop question leaves the film paused with the sound on This TV`() {
        host.choose(speaker); idle(); lockAt(5_000L)
        link.loss = LinkLoss("the device closed the connection", false)
        host.currentEngine!!.tick(); idle()
        host.dismissDrop(); idle()
        assertFalse(player.playWhenReady)
        assertFalse(audioDisabled())
        assertNull(TvSpeakerSound.drop.value)
        assertFalse(host.onSpeaker)
    }

    @Test fun `Try again starts the sound on the same speaker and the same question comes back when that fails too`() {
        host.choose(speaker); idle(); lockAt(5_000L)
        link.loss = LinkLoss("the device closed the connection", false)
        host.currentEngine!!.tick(); idle()
        link.loss = null
        host.tryAgain(); idle()
        assertEquals(2, link.loads, "a re-start: the LOAD again")
        assertNull(TvSpeakerSound.drop.value)
        now += 8_100
        host.currentEngine!!.tick(); idle()
        assertEquals(SpeakerDrop("Stue"), TvSpeakerSound.drop.value, "the 8 s failed: the question again")
        assertFalse(player.playWhenReady)
    }

    @Test fun `an old receiver puts the sound on the TV with the TV's audio, from where it was`() {
        host.choose(speaker); idle()
        now += 3_100
        host.currentEngine!!.tick(); idle()
        assertFalse(audioDisabled())
        assertFalse(host.onSpeaker)
        assertNull(TvSpeakerSound.drop.value)
        assertTrue(player.playWhenReady)
    }

    @Test fun `the sound keys are the speaker's on a speaker, consumed, and pass through on This TV`() {
        // This TV: nothing consumes
        assertNull(TvSpeakerSound.controls)
        assertFalse(host.volumeKey(TvVolumeKey.UP))
        assertTrue(link.volumes.isEmpty())

        host.choose(speaker); idle()
        assertTrue(host.volumeKey(TvVolumeKey.UP), "consumed")
        assertEquals(0.55, link.volumes.last(), 1e-9)
        assertTrue(host.volumeKey(TvVolumeKey.DOWN))
        assertEquals(0.5, link.volumes.last(), 1e-9)
        assertTrue(host.volumeKey(TvVolumeKey.MUTE))
        assertEquals(listOf(true), link.mutes)
        assertTrue(host.holdsSound())
        assertNotNull(TvSpeakerSound.controls)

        // back on the TV: the keys are the TV's again
        host.choose(null); idle()
        assertFalse(host.volumeKey(TvVolumeKey.UP))
        assertFalse(host.holdsSound())
    }

    @Test fun `a sound key shows the speaker's own level under its name, once per key, and the TV's own keys show nothing (DEB-10281, FR-8)`() {
        assertFalse(host.volumeKey(TvVolumeKey.UP))
        assertNull(TvSpeakerSound.readout.value, "This TV: the platform's overlay is the readout")

        host.choose(speaker); idle()
        assertNull(TvSpeakerSound.readout.value, "no key yet, no readout")
        host.volumeKey(TvVolumeKey.UP)
        val up = TvSpeakerSound.readout.value!!
        assertEquals(speaker.name, up.speaker)
        assertEquals(SoundVolume(55, false), up.volume)
        host.volumeKey(TvVolumeKey.UP)
        assertEquals(SoundVolume(60, false), TvSpeakerSound.readout.value!!.volume)
        assertTrue(TvSpeakerSound.readout.value!!.revision > up.revision, "every key is a new readout, so the timer starts over")
        host.volumeKey(TvVolumeKey.MUTE)
        assertEquals(true, TvSpeakerSound.readout.value!!.volume.muted)

        host.choose(null); idle()
        assertNull(TvSpeakerSound.readout.value, "the sound back on the TV takes the readout down")
    }

    @Test fun `a level set elsewhere reaches the panel's Volume row with no readout, and the next key steps from it (DEB-10446, FR-8)`() {
        host.choose(speaker); idle(); lockAt(5_000L); idle()
        val wrapped = host.wrapForSession(player)
        host.sessionBuilt(); idle()
        host.volumeKey(TvVolumeKey.UP)
        assertEquals(SoundVolume(55, false), TvSpeakerSound.volume.value)
        link.level = 0.55                        // the speaker reports the step
        now += 100; host.currentEngine!!.tick(); idle()
        val shown = TvSpeakerSound.readout.value!!

        link.level = 0.05                        // a second sender turns the speaker down
        now += 3_000; host.currentEngine!!.tick(); idle()
        assertEquals(SoundVolume(5, false), TvSpeakerSound.volume.value, "the panel's Volume row is the speaker's own level")
        assertEquals(5, wrapped.deviceVolume, "and so is the media session's")
        assertEquals(shown, TvSpeakerSound.readout.value, "no key, no new readout")

        host.volumeKey(TvVolumeKey.UP)
        assertEquals(0.10, link.volumes.last(), 1e-9, "5 % and one up: the speaker is asked for 10 %, not 60 %")
        assertEquals(SoundVolume(10, false), TvSpeakerSound.readout.value!!.volume)
    }

    // ── DEB-10445 (FR-6, FR-8, am. 2026-12-24): a re-start of the sound under a paused film, and a key in its gap ──

    private val pauseMsg = SyncMessage.Pause.encode()
    private val playMsg = SyncMessage.Play.encode()
    /** What the speaker was told of the transport (the clock's pings aside). */
    private fun transport() = link.syncs.filter { SyncMessage.parse(it) !is SyncMessage.Ping }

    @Test fun `a stream loaded under a paused film re-starts the sound paused, and play starts it (DEB-10445, FR-6)`() {
        host.choose(speaker); idle(); lockAt(5_000L)
        player.pause(); host.pause()
        link.syncs.clear()
        host.loaded(120_385L, playing = false)           // a replacement's load: the player kept the viewer's pause
        idleFor(500)
        assertEquals(2, link.loads)
        assertEquals(listOf(pauseMsg), transport(), "a LOAD plays by itself: the speaker is paused after it")
        assertEquals(120_385L, host.currentEngine!!.positionMs(), "the picture's clock holds where the film is")
        player.play(); host.play()
        assertEquals(playMsg, transport().last())
    }

    @Test fun `a play made while the sound re-starts is not lost - the sound starts playing`() {
        host.choose(speaker); idle(); lockAt(5_000L)
        player.pause(); host.pause()
        host.loaded(120_385L, playing = false)
        player.play(); host.play()                       // there is no engine to tell in the gap
        link.syncs.clear()
        idleFor(500)
        assertEquals(2, link.loads)
        assertFalse(pauseMsg in transport(), "the film plays: the speaker is not paused after its LOAD")
        host.pause()
        assertEquals(pauseMsg, transport().last(), "the new engine was playing: a pause now is one")
    }

    @Test fun `a pause made while the sound re-starts is not lost either`() {
        host.choose(speaker); idle(); lockAt(5_000L)
        host.loaded(0L, playing = true)                  // the next episode, playing
        player.pause(); host.pause()
        link.syncs.clear()
        idleFor(500)
        assertEquals(2, link.loads)
        assertEquals(listOf(pauseMsg), transport())
    }

    @Test fun `a sound key while the sound re-starts is still the speaker's and draws the readout (DEB-10445, FR-8)`() {
        host.choose(speaker); idle(); lockAt(5_000L)
        player.pause(); host.pause()
        host.loaded(120_385L, playing = false)
        assertNull(host.currentEngine, "the old stream's engine is gone and the new one is not made yet")
        logged.clear()
        assertTrue(host.volumeKey(TvVolumeKey.UP), "the key is the speaker's")
        assertEquals(0.55, link.volumes.last(), 1e-9)
        assertTrue(logged.any { it.startsWith("SOUND: volume 55% on Stue") }, "the key's line: $logged")
        assertEquals(SoundVolume(55, false), TvSpeakerSound.readout.value!!.volume)
        assertEquals(SoundVolume(55, false), TvSpeakerSound.volume.value, "the panel's Volume row follows")

        link.level = 0.55                                // the speaker reports the step
        idleFor(500)                                     // the re-start's own engine
        assertNotNull(host.currentEngine)
        assertTrue(host.volumeKey(TvVolumeKey.UP))
        assertEquals(0.60, link.volumes.last(), 1e-9, "the next key steps on from where the speaker is")
        assertEquals(SoundVolume(60, false), TvSpeakerSound.readout.value!!.volume)
    }

    @Test fun `a key in a re-start's gap is not taken after the film's end stopped the sound, nor on a closed connection`() {
        host.choose(speaker); idle(); lockAt(5_000L)
        speakerFinished(); idle()
        host.filmEnded()                                 // the receiver is stopped
        assertEquals(1, link.stopped)
        host.loaded(0L, playing = true)
        assertFalse(host.volumeKey(TvVolumeKey.UP), "the sound ended on the speaker: the gap's road does not reach past that")
        idleFor(500)                                     // the next episode's own engine

        host.loaded(0L, playing = true)
        link.loss = LinkLoss("the device closed the connection", false)
        assertFalse(host.volumeKey(TvVolumeKey.UP))
        assertTrue(link.volumes.isEmpty(), "nothing is asked of a speaker that is not there")
        assertNull(TvSpeakerSound.readout.value, "and no level is drawn that was not set")
    }

    // ── DEB-10542: a start with a picked row — the screen picks the viewer's track a moment after every load ──

    private fun stream(index: Int) = SoundStream("http://server/api/tv/stream/x/sound/main.m3u8", 30_000L, index)

    /** The numbers the server is asked for from here on (null = the screen's own track), each answered with that track's stream. */
    private fun askedIndexes(): MutableList<Int?> = java.util.concurrent.CopyOnWriteArrayList<Int?>().also { asked ->
        TvSpeakerSound.source = { asked += it; stream(it ?: 1) }
    }

    @Test fun `the track the screen picks after a load is the one the speaker plays already - the next episode's sound is started once (DEB-10542, FR-6)`() {
        host.choose(speaker); idle(); lockAt(5_000L)
        host.loaded(0L, playing = true)                  // the next episode
        idleFor(500)
        assertEquals(2, link.loads)
        host.audioPicked(0)                              // the tracks are known: the screen selects the viewer's, row 0, whose stream the speaker has
        idleFor(500)
        assertEquals(2, link.loads, "one start an episode")
        assertTrue(host.onSpeaker)
        assertTrue(logged.none { "is not used" in it }, logged.takeLast(4).toString())
    }

    @Test fun `a track picked inside a load's wait makes the one start, of that track`() {
        val asked = askedIndexes()
        host.choose(speaker); idle(); lockAt(5_000L)
        host.loaded(0L, playing = true)
        host.audioPicked(1)
        idleFor(500)
        assertEquals(listOf<Int?>(null, 2), asked.toList(), "the first pick, then the next episode with row 1's number")
        assertEquals(2, link.loads)
        assertTrue(host.onSpeaker)
    }

    @Test fun `another track picked in Audio & Subs is that track's stream on the speaker, and the same track again is nothing (FR-3)`() {
        val asked = askedIndexes()
        host.choose(speaker); idle(); lockAt(5_000L)
        host.audioPicked(1)
        idleFor(500)
        assertEquals(listOf<Int?>(null, 2), asked.toList())
        assertEquals(2, link.loads)
        assertTrue(host.onSpeaker)
        host.audioPicked(1)
        idleFor(500)
        assertEquals(2, link.loads)
        host.audioPicked(0)
        idleFor(500)
        assertEquals(listOf<Int?>(null, 2, 1), asked.toList())
        assertEquals(3, link.loads)
    }

    @Test fun `a picked row's number is read on the application thread, where the player's tracks can be read (DEB-10542)`() {
        // As on a TV: the request is made off the application thread, and the row's number comes from ExoPlayer's tracks, which throw on any other.
        val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
        val offMain = CoroutineScope(worker.asCoroutineDispatcher())
        val lines = java.util.concurrent.CopyOnWriteArrayList<String>()
        val tracksPort = object : SoundPlayerPort by port {
            override fun jellyfinAudioIndex(row: Int): Int? { player.currentTracks; return row + 1 }
        }
        fun settle() = repeat(3) { worker.submit {}.get(); idle() }
        host.close("replaced by a host that works off the application thread")
        host = SpeakerSoundHost(tracksPort, offMain, { now }, { lines += it }, { "RECEIVER" }, { _, _ -> link }, SoundTiming(tickMs = 1_000_000L), delays, { speaker }, latency = { null })
        val asked = askedIndexes()
        try {
            host.choose(speaker); settle()
            assertEquals(1, link.loads)
            host.audioPicked(1)
            idleFor(500); settle()
            assertEquals(listOf<Int?>(null, 2), asked.toList(), lines.takeLast(4).toString())
            assertEquals(2, link.loads, lines.takeLast(4).toString())
            assertTrue(host.onSpeaker)
        } finally {
            host.close("test over")
            offMain.cancel()
            worker.shutdownNow()
        }
    }

    @Test fun `a start replaced while it asks the server says nothing - the newer one is the start`() {
        val answers = mutableListOf<CompletableDeferred<SoundStream?>>()
        TvSpeakerSound.source = { CompletableDeferred<SoundStream?>().also { answers += it }.await() }
        host.choose(speaker); idle()                     // asking the server…
        host.audioPicked(1)
        idleFor(500)                                     // …when the screen's pick replaces it: the first request is called off
        assertEquals(2, answers.size)
        idle()
        assertEquals(speaker, host.device, "a request that was called off is not a server with no stream")
        answers[1].complete(stream(2)); idle()
        assertEquals(1, link.loads)
        assertTrue(host.onSpeaker)
        assertTrue(logged.none { "is not used" in it }, logged.toString())
    }

    @Test fun `a request for the sound that fails leaves the sound on the TV, and the log says why`() {
        TvSpeakerSound.source = { throw IllegalStateException("HTTP 500: no") }
        host.choose(speaker); idle()
        assertFalse(host.onSpeaker)
        assertEquals(0, link.loads)
        assertEquals(SpeakerNotice("Stue", SoundFailureCause.STREAM_REQUEST_FAILED), TvSpeakerSound.notice.value)
        assertTrue("SOUND: Stue is not used: the sound stream's request failed (IllegalStateException: HTTP 500: no); the sound is on the TV" in logged, logged.toString())
    }

    @Test fun `a track picked with the sound on the TV is the one a speaker chosen later plays, and a new film forgets it`() {
        val asked = askedIndexes()
        host.audioPicked(2)
        idleFor(500)
        assertTrue(asked.isEmpty(), "on the TV a pick starts nothing")
        host.choose(speaker); idle()
        assertEquals(listOf<Int?>(3), asked.toList())
        host.choose(null); idle()
        host.loaded(0L, playing = true)                  // the next episode, on the TV
        idleFor(500)
        host.choose(speaker); idle()
        assertEquals(listOf<Int?>(3, null), asked.toList(), "a row is a row of the film it was picked in")
    }

    @Test fun `the media session's player is a remote playback whose volume keys reach the speaker`() {
        val wrapped = host.wrapForSession(player)
        assertTrue(wrapped.deviceInfo.playbackType != DeviceInfo.PLAYBACK_TYPE_REMOTE, "built local: media3 only hands the OS a volume provider on a change")
        host.choose(speaker); idle()
        assertEquals(DeviceInfo.PLAYBACK_TYPE_REMOTE, wrapped.deviceInfo.playbackType)
        assertTrue(wrapped.isCommandAvailable(Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS))
        assertTrue(wrapped.isCommandAvailable(Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS))
        wrapped.increaseDeviceVolume(0)
        assertEquals(0.55, link.volumes.last(), 1e-9)
        wrapped.decreaseDeviceVolume(0)
        assertEquals(0.5, link.volumes.last(), 1e-9)
        wrapped.setDeviceMuted(true, 0)
        assertEquals(listOf(true), link.mutes)
        assertEquals(50, wrapped.deviceVolume)

        host.choose(null); idle()
        assertTrue(wrapped.deviceInfo.playbackType != DeviceInfo.PLAYBACK_TYPE_REMOTE, "on This TV the session's volume is the TV's again")
    }

    @Test fun `a session built while the sound is on a speaker is told the change, so the OS routes the volume keys to it (DEB-9805)`() {
        host.choose(speaker); idle()
        val changes = mutableListOf<DeviceInfo>()
        val volumes = mutableListOf<Int>()
        val wrapped = host.wrapForSession(player)   // a rebuilt session: born with the sound already on the speaker
        wrapped.addListener(object : Player.Listener {
            override fun onDeviceInfoChanged(deviceInfo: DeviceInfo) { changes += deviceInfo }
            override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) { volumes += volume }
        })
        assertTrue(wrapped.deviceInfo.playbackType != DeviceInfo.PLAYBACK_TYPE_REMOTE)
        host.sessionBuilt(); idle()
        assertEquals(listOf(DeviceInfo.PLAYBACK_TYPE_REMOTE), changes.map { it.playbackType }, "the session hears the change once")
        assertEquals(100, changes.single().maxVolume)

        host.volumeKey(TvVolumeKey.UP)
        assertEquals(55, volumes.last(), "the OS readout follows the speaker's level")

        host.choose(null); idle()
        assertEquals(2, changes.size, "and hears it when the sound is back on the TV")
    }

    @Test fun `a speaker the server cannot make a stream for leaves the sound on the TV`() {
        TvSpeakerSound.source = { null }
        host.choose(speaker); idle()
        assertFalse(audioDisabled())
        assertFalse(host.onSpeaker)
        assertEquals(0, link.loads)
    }

    /** The speaker says its stream played to the end. */
    private fun speakerFinished() { now += 50; link.sink!!(SyncMessage.Pos(0, 600.0, now + 1000, SyncState.FINISHED).encode()) }

    private fun idleFor(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms))

    @Test fun `ending the film stops the receiver but keeps the speaker for the next episode`() {
        host.choose(speaker); idle(); lockAt(5_000L)
        speakerFinished(); idle()
        assertEquals(0, link.stopped, "the speaker's end is not the film's: the last frames are still to play")
        host.filmEnded()
        assertEquals(1, link.stopped, "the speaker had said its end: nothing to wait for")
        assertTrue(host.onSpeaker)
        host.loaded(0L, true)
        idleFor(500)
        assertEquals(2, link.loads, "the next episode is a start on the same speaker")
    }

    // ── FR-19: the film's end waits for the speaker's, for a second at most ──

    @Test fun `a film that ends before the speaker's FINISHED stops the sound when that comes`() {
        host.choose(speaker); idle(); lockAt(5_000L)
        host.filmEnded()
        idleFor(300)
        assertEquals(0, link.stopped, "the speaker still has sound in its queue")
        speakerFinished(); idle()
        assertEquals(1, link.stopped, "FINISHED 300 ms after the film's end: the stop goes out then")
        assertTrue(host.onSpeaker)
        idleFor(2_000)
        assertEquals(1, link.stopped, "the wait's own end has nothing left to stop")
    }

    @Test fun `with no FINISHED the sound stops a second after the film's end`() {
        host.choose(speaker); idle(); lockAt(5_000L)
        host.filmEnded()
        host.filmEnded()   // told twice is one wait
        idleFor(999)
        assertEquals(0, link.stopped)
        idleFor(1)
        assertEquals(1, link.stopped)
        assertTrue(logged.any { it == "SOUND: stop Stue (the film ended, and no FINISHED within 1000 ms)" }, logged.takeLast(3).toString())
        assertTrue(host.onSpeaker)
    }

    @Test fun `a next episode that loads inside the wait is not stopped by it`() {
        host.choose(speaker); idle(); lockAt(5_000L)
        host.filmEnded()
        idleFor(200)
        host.loaded(0L, true)
        idleFor(2_000)
        assertEquals(0, link.stopped, "the wait ended with the film it was for")
        assertEquals(2, link.loads, "the next episode is a start on the same speaker")
        lockAt(0L)
        speakerFinished(); idle()
        assertEquals(0, link.stopped, "and a FINISHED of the new stream is not the old film's end")
    }

    @Test fun `leaving the player inside the wait stops the sound at once, once`() {
        host.choose(speaker); idle(); lockAt(5_000L)
        host.filmEnded()
        host.close("left")
        assertEquals(1, link.stopped)
        idleFor(2_000)
        assertEquals(1, link.stopped)
    }

    @Test fun `closing the player stops the receiver and ends the sitting`() {
        host.choose(speaker); idle(); lockAt(5_000L)
        host.close("left")
        assertEquals(1, link.stopped)
        assertNull(host.device)
        assertFalse(SpeakerClock.wanted)
    }

    // ── DEB-8494 slice 4: the choice's door (FR-1, FR-2, FR-9, FR-11) ──

    @Test fun `the picker's choice puts the sound on the named speaker, publishes the place, and takes the delay kept for it`() {
        stored[speaker.id] = 40
        host.attach()
        assertEquals(host, TvSpeakerSound.chooser)
        TvSpeakerSound.chooser!!.chooseSpeaker("dev-1")
        idle()
        assertEquals(SoundPlace("dev-1", "Stue"), TvSpeakerSound.place.value)
        assertEquals(40, TvSpeakerSound.delayMs.value)
        assertEquals(40, host.delayMs)
        TvSpeakerSound.chooser!!.chooseSpeaker(null)
        idle()
        assertNull(TvSpeakerSound.place.value, "This TV: no place, so no Speakers button and no session sound")
        assertEquals(0, TvSpeakerSound.delayMs.value)
        assertNull(TvSpeakerSound.volume.value)
    }

    @Test fun `a speaker the TV no longer sees is a choice that cannot be made, and says so`() {
        host.chooseSpeaker("gone")
        idle()
        assertNull(TvSpeakerSound.place.value)
        // DEB-10906 (FR-20) — never nothing: a line, a log line and a report. A speaker never seen by name is *the speaker* (an empty name draws it).
        assertEquals(SpeakerNotice("", SoundFailureCause.NOT_LISTED), TvSpeakerSound.notice.value)
        assertTrue(logged.any { "the picker chose gone, which the TV has not seen" in it }, logged.toString())
        assertEquals(listOf("to_tv" to "not_listed"), reports.map { it.kind to it.cause })
        assertEquals("pick", reports.single().step)
    }

    @Test fun `a pick of a speaker the TV saw by name and lost names it in the line, and leaves the sound where it is`() {
        host.choose(speaker); idle()
        assertTrue(host.onSpeaker)
        host.chooseSpeaker("away"); idle()
        assertEquals(SpeakerNotice("Kitchen", SoundFailureCause.NOT_LISTED), TvSpeakerSound.notice.value)
        assertEquals(speaker, host.device, "the sound on Stue is not taken away by a pick that cannot be made")
        assertTrue(host.onSpeaker)
    }

    @Test fun `each cause shows its group's line and no other`() {
        val lines = SoundFailureCause.entries.associateWith { SpeakerNotice("Stue", it).key }
        assertEquals("sound.fail_unreachable", lines[SoundFailureCause.LAUNCH_FAILED])
        assertEquals("sound.fail_no_answer", lines[SoundFailureCause.NO_PONG])
        assertEquals(setOf("sound.fail_server"), setOf(SoundFailureCause.NO_APP_ID, SoundFailureCause.NO_SOURCE, SoundFailureCause.STREAM_REQUEST_FAILED, SoundFailureCause.NO_STREAM).map { lines[it] }.toSet())
        assertEquals(setOf("sound.fail_not_playing"), setOf(SoundFailureCause.NOT_PLAYING, SoundFailureCause.NO_LOCK).map { lines[it] }.toSet())
        assertEquals(setOf("sound.fail_not_listed"), setOf(SoundFailureCause.NOT_LISTED, SoundFailureCause.ROOM_NOT_SEEN).map { lines[it] }.toSet())
        assertEquals("sound.speaker_unavailable", SpeakerNotice("Stue").key, "a notice with no cause is the shipped line")
    }

    // ── DEB-10906 (FR-21): every failure and each lock reaches the server ──

    @Test fun `an old receiver is told to the server with the step it reached and the build`() {
        host.choose(speaker); idle()
        now += 3_100
        host.currentEngine!!.tick(); idle()
        assertEquals(SoundFailureCause.NO_PONG, (TvSpeakerSound.notice.value)!!.cause)
        val r = reports.single()
        assertEquals("unavailable", r.kind); assertEquals("no_pong", r.cause)
        assertEquals("Stue", r.speaker); assertEquals("Google Home", r.speakerModel)
        assertEquals("load", r.step)
        assertEquals("1.85-test", r.build)
        assertNull(r.pongMs); assertNull(r.lockMs)
    }

    @Test fun `a speaker that is not PLAYING within 8 s is told with its cause`() {
        host.choose(speaker); idle()
        repeat(3) { now += 10; val t1 = now - 10; link.sink!!(SyncMessage.Pong(0, t1, t1 + 1005, t1 + 1005.1).encode()) }
        now += 8_100
        host.currentEngine!!.tick(); idle()
        assertEquals("not_playing", reports.single().cause)
        assertEquals("pong", reports.single().step)
        assertEquals(SoundFailureCause.NOT_PLAYING, TvSpeakerSound.notice.value!!.cause)
    }

    @Test fun `the first lock is reported once with the steps, and a drop after it is reported as a drop`() {
        host.choose(speaker); idle(); lockAt(5_000L); idle()
        val lock = reports.single()
        assertEquals("locked", lock.kind); assertEquals("lock", lock.step)
        assertNotNull(lock.pongMs); assertNotNull(lock.playingMs); assertNotNull(lock.lockMs)
        lockAt(7_000L); idle()
        assertEquals(1, reports.count { it.kind == "locked" }, "a re-lock is not a start")
        link.loss = LinkLoss("the device closed the connection", false)
        host.currentEngine!!.tick(); idle()
        val drop = reports.last()
        assertEquals("dropped", drop.kind); assertEquals("link_lost", drop.cause)
        assertTrue(drop.detail.orEmpty().isNotBlank(), "a drop says why in its own words")
    }

    @Test fun `a speaker that says FINISHED ten minutes before the end pauses the film, asks, and is told to the server as ended_early (DEB-11488, FR-27)`() {
        TvSpeakerSound.source = { SoundStream("http://server/api/tv/stream/x/sound/main.m3u8", 600_000L, it ?: 1) }
        host.choose(speaker); idle(); lockAt(5_000L); idle()
        assertTrue(player.playWhenReady)
        now += 200; report(SyncState.FINISHED, 0L); idle()
        assertFalse(player.playWhenReady, "the picture never runs on by itself, muted")
        assertNotNull(TvSpeakerSound.drop.value, "FR-7's question comes")
        val drop = reports.last()
        assertEquals("dropped", drop.kind); assertEquals("ended_early", drop.cause)
        assertFalse(host.currentEngine!!.isFinished)
    }

    @Test fun `a failure the server cannot be told of does not touch the film`() {
        TvSpeakerSound.reporter = { throw IllegalStateException("offline") }
        TvSpeakerSound.source = null
        host.choose(speaker); idle()
        assertEquals(SpeakerNotice("Stue", SoundFailureCause.NO_SOURCE), TvSpeakerSound.notice.value)
        assertTrue(logged.any { "did not reach the server" in it }, logged.toString())
    }

    @Test fun `a start that cannot ask for a receiver or a sound is told with the step it stopped at`() {
        TvSpeakerSound.source = { null }
        host.choose(speaker); idle()
        val r = reports.single()
        assertEquals("no_stream", r.cause); assertEquals("request", r.step); assertEquals("to_tv", r.kind)
    }

    @Test fun `the Audio delay is kept per speaker, clamped to 300 ms, and applied at once`() {
        host.choose(speaker)
        idle()
        host.setDelay(70)
        assertEquals(70, stored["dev-1"])
        assertEquals(70, host.delayMs)
        assertEquals(70, TvSpeakerSound.delayMs.value)
        host.setDelay(900)
        assertEquals(300, stored["dev-1"])
    }

    @Test fun `a speaker that cannot start leaves the film on the TV and shows the line for the speaker`() {
        TvSpeakerSound.source = null
        host.choose(speaker)
        idle()
        assertNull(TvSpeakerSound.place.value)
        assertEquals(SpeakerNotice("Stue", SoundFailureCause.NO_SOURCE), TvSpeakerSound.notice.value)
    }

    @Test fun `the next episode keeps the speaker and the place`() {
        host.choose(speaker)
        idle()
        host.loaded(0L, playing = true)
        idle()
        assertEquals(SoundPlace("dev-1", "Stue"), TvSpeakerSound.place.value)
    }

    @Test fun `leaving the player ends the sitting - the next title starts on the TV`() {
        host.choose(speaker)
        idle()
        host.close("left the player")
        assertNull(TvSpeakerSound.place.value)
        assertNull(host.device)
    }

    // ── DEB-8494 slice 5: a second speaker (FR-10) ──

    private val other = CastDevice("dev-2", "Gæsteværelse", "Google Home", "10.0.0.6", 8009, 4, null)
    private val group = CastDevice("grp-1", "Stue + Gæsteværelse", "Google Cast Group", "10.0.0.5", 32100, 32, null)
    private fun room(d: CastDevice) = SessionRoom(d.id, d.name, 40)

    /** A second host that reaches both speakers, and the group's record from [endpoint]. Its links: the speaker's [link], and [groupLink] for the group. */
    private fun hostFor(groupLink: FakeLink, endpoint: suspend (CastDevice, Boolean) -> CastDevice? = { _, g -> if (g) group else speaker }): SpeakerSoundHost {
        host.close("replaced by the group's host")
        return SpeakerSoundHost(port, scope, { now }, {}, { "RECEIVER" }, { d, _ -> if (d.id == group.id) groupLink else link }, SoundTiming(tickMs = 1_000_000L), delays,
            { id -> listOf(speaker, other).firstOrNull { it.id == id } }, endpoint, latency = { null }).also { host = it }
    }

    @Test fun `a room added is followed - the link closes, the group's record is found and joined with no LOAD and no restart of the picture`() {
        val groupLink = FakeLink()
        val h = hostFor(groupLink)
        h.choose(speaker); idle()
        lockAt(5_000L); idle()
        val restartsBefore = restarts.size
        h.roomOpSent(); idle()
        h.roomsChanged(listOf(room(speaker), room(other))); idle()
        link.loss = LinkLoss("the device closed the connection", true)
        assertEquals(false, h.currentEngine!!.tick())
        idle()
        assertNotNull(groupLink.sink, "the sync channel is on the group's receiver now")
        assertEquals(0, groupLink.loads, "a join, never a LOAD: the receiver moved alive")
        assertNull(TvSpeakerSound.drop.value, "no question: the sound did not stop")
        assertEquals(restartsBefore, restarts.size, "the picture is not restarted")
        assertTrue(h.onSpeaker)
        assertEquals(SoundPlace("dev-1", "Stue"), TvSpeakerSound.place.value, "the place is still the speaker the sound was on")
    }

    @Test fun `no group record in time pauses and asks, as a drop does`() {
        val h = hostFor(FakeLink()) { _, _ -> null }
        h.choose(speaker); idle()
        lockAt(5_000L); idle()
        h.roomsChanged(listOf(room(speaker), room(other))); idle()
        link.loss = LinkLoss("closed", true)
        h.currentEngine!!.tick()
        idle(); idle()
        assertEquals(SpeakerDrop("Stue"), TvSpeakerSound.drop.value)
    }

    @Test fun `the first room leaving re-starts the sound on the room that remains`() {
        val h = hostFor(FakeLink())
        h.choose(speaker); idle()
        lockAt(5_000L); idle()
        h.roomsChanged(listOf(room(speaker), room(other))); idle()
        h.roomsChanged(listOf(room(other))); idle()
        assertEquals(SoundPlace("dev-2", "Gæsteværelse"), TvSpeakerSound.place.value)
        assertEquals(2, link.loads, "a LOAD again: FR-6's re-start, not a follow")
        assertTrue(link.stopped >= 1, "the room that left is told to stop")
    }

    @Test fun `the Audio delay is kept for the set of rooms, in any order, and the speaker's own is back when the group is gone`() {
        assertEquals("dev-1", delayKeyFor("dev-1", emptyList()))
        assertEquals("dev-1", delayKeyFor("dev-1", listOf("dev-1")))
        assertEquals(delayKeyFor("dev-1", listOf("dev-1", "dev-2")), delayKeyFor("dev-2", listOf("dev-2", "dev-1")))
        stored["set:dev-1+dev-2"] = 60
        stored["dev-1"] = 20
        val h = hostFor(FakeLink())
        h.chooseSpeaker(speaker.id); idle()   // the picker's door: it takes the delay kept for the speaker
        assertEquals(20, h.delayMs)
        h.roomsChanged(listOf(room(speaker), room(other))); idle()
        assertEquals(60, h.delayMs, "the group's own delay")
        h.setDelay(80)
        assertEquals(80, stored["set:dev-1+dev-2"])
        assertEquals(20, stored["dev-1"], "the single speaker's is untouched")
        h.roomsChanged(listOf(room(speaker))); idle()
        assertEquals(20, h.delayMs)
    }

    @Test fun `choosing another speaker stops the first one first`() {
        host.choose(speaker); idle()
        val stoppedBefore = link.stopped
        host.choose(other); idle()
        assertTrue(link.stopped > stoppedBefore, "the first speaker's receiver is told to stop")
        assertEquals(SoundPlace("dev-2", "Gæsteværelse"), TvSpeakerSound.place.value)
    }

    // ── DEB-8494 slice 7: the TV checks its own sync (FR-16, FR-18) ──

    @Test fun `the TV's own audio latency is logged at a start of the sound`() {
        host.choose(speaker); idle()
        assertEquals(1, logged.count { it == "SOUND: tv audio latency 43 ms" }, logged.joinToString("\n"))
    }

    // ── DEB-8504 slice 6: the automatic delay (FR-16) ──

    private fun hostWithTables(speakers: Map<String, Int>, tvs: Map<String, Int>): SpeakerSoundHost {
        host.close("replaced by a host with its own tables")
        return SpeakerSoundHost(port, scope, { now }, { logged += it }, { "RECEIVER" }, { _, _ -> link }, SoundTiming(tickMs = 1_000_000L), delays, { if (it == speaker.id) speaker else null },
            latency = { 43 }, playerNowNs = { playerNs }, tvModel = { "BRAVIA_4K_TEST" }, speakerR = speakers, tvP = tvs).also { host = it }
    }

    @Test fun `a speaker whose R is known gets R minus P minus 20 ms, logged at the start, and the engine's delay carries it`() {
        hostWithTables(mapOf("Google Home" to 210), mapOf("BRAVIA_4K_TEST" to 70))
        host.choose(speaker); idle()
        assertEquals(1, logged.count { it == "SOUND: delay auto 120 ms (R 210 ms from table, P 70 ms from table, bias 20, fine-tune 0)" }, logged.joinToString("\n"))
        assertEquals(120, host.currentEngine!!.delayUsed())
        assertEquals(0, host.delayMs, "the row still shows the viewer's own Audio delay")
    }

    @Test fun `the viewer's Audio delay adds on top of the automatic delay`() {
        hostWithTables(mapOf("Google Home" to 210), mapOf("BRAVIA_4K_TEST" to 70))
        host.choose(speaker); idle()
        host.setDelay(35)
        assertEquals(155, host.currentEngine!!.delayUsed())
        assertEquals(35, host.delayMs)
    }

    @Test fun `a speaker with no R gets 0 and says so, with the viewer's delay alone`() {
        hostWithTables(emptyMap(), mapOf("BRAVIA_4K_TEST" to 70))
        host.choose(speaker); idle()
        assertEquals(1, logged.count { it == "SOUND: delay auto 0 ms (R unknown)" }, logged.joinToString("\n"))
        assertEquals(0, host.currentEngine!!.delayUsed())
        host.setDelay(35)
        assertEquals(35, host.currentEngine!!.delayUsed())
    }

    // ── DEB-9814 slice 8: viewers teach the default (FR-17) ──

    @Test fun `the request names the TV's and the speaker's model, and the correction the server served goes on top of FR-16 and the viewer's delay`() {
        hostWithTables(mapOf("Google Home" to 210), mapOf("BRAVIA_4K_TEST" to 70))
        TvSpeakerSound.source = { SoundStream("http://server/api/tv/stream/x/sound/main.m3u8", 30_000L, it ?: 1, delayCorrectionMs = -25) }
        host.choose(speaker); idle()
        assertEquals(SoundModels("BRAVIA_4K_TEST", "Google Home"), TvSpeakerSound.soundModels)
        assertEquals(1, logged.count { it == "SOUND: delay auto 120 ms (R 210 ms from table, P 70 ms from table, bias 20, fine-tune 0, correction -25)" }, logged.joinToString("\n"))
        assertEquals(95, host.currentEngine!!.delayUsed(), "120 − 25")
        host.setDelay(35)
        assertEquals(130, host.currentEngine!!.delayUsed(), "120 − 25 + 35")
        assertEquals(35, host.delayMs, "the row still shows the viewer's own Audio delay")
    }

    @Test fun `no correction served, an older server, is none`() {
        hostWithTables(mapOf("Google Home" to 210), mapOf("BRAVIA_4K_TEST" to 70))
        host.choose(speaker); idle()
        assertEquals(120, host.currentEngine!!.delayUsed())
        assertEquals(1, logged.count { it.startsWith("SOUND: delay auto 120 ms") && "correction" !in it }, logged.joinToString("\n"))
    }

    @Test fun `20 minutes of play with the delay left alone becomes the vote, FR-16's value and the whole distance from it, and a change takes it back`() {
        hostWithTables(mapOf("Google Home" to 210), mapOf("BRAVIA_4K_TEST" to 70))
        TvSpeakerSound.source = { SoundStream("http://server/api/tv/stream/x/sound/main.m3u8", 30_000L, it ?: 1, delayCorrectionMs = -25) }
        host.choose(speaker); idle(); lockAt(5_000L); idle()
        host.setDelay(35)
        TestPlayerRunHelper.runUntilPlaybackState(player, Player.STATE_READY)
        assertTrue(player.isPlaying, "the film plays behind the lock: state ${player.playbackState}, playWhenReady ${player.playWhenReady}, suppression ${player.playbackSuppressionReason}")
        fun minutes(m: Int) = repeat(m * 12) { now += 5_000; host.settleTick() }
        minutes(19)
        assertNull(TvSpeakerSound.delayVote.value, "19 min")
        minutes(2)
        assertEquals(SoundDelayVote("BRAVIA_4K_TEST", "Google Home", autoMs = 120, fineTuneMs = 10), TvSpeakerSound.delayVote.value, "−25 served + 35 chosen from 120")
        assertEquals(1, logged.count { it == "SOUND: delay settled after 20 min — fine-tune 10 ms from auto 120 ms, reported as a vote for BRAVIA_4K_TEST on Google Home" }, logged.joinToString("\n"))
        host.setDelay(50)
        host.settleTick()
        assertNull(TvSpeakerSound.delayVote.value, "the viewer moved it again")
        assertEquals(1, logged.count { it.startsWith("SOUND: delay vote withdrawn") })
        host.close("done")
        assertNull(TvSpeakerSound.delayVote.value)
    }

    @Test fun `a frame the player releases is measured where the display shows it, on the film's time`() {
        SpeakerClock.windowOffsetUs = 2_000_000L   // the film starts 2 s into its first period
        host.choose(speaker); idle()
        lockAt(5_000L)
        // The speaker is at 6_600 ms of the film now. A frame released 4 ms from now is on a 20 ms display 16 ms after that: at 6_620 ms.
        playerNs = 1_000_000_000L
        host.frameReleased(presentationTimeUs = 2_000_000L + 6_616_750L, releaseTimeNs = playerNs + 4_000_000L)
        host.currentEngine!!.tick()
        val line = logged.last { it.startsWith("SOUND: sync on Stue (lock)") }
        assertTrue("; frames 1, error p50 +3.3 / p95 3.3 / max 3.3 ms, " in line, "the frame of 6_616.75 ms is 3.3 ms late: $line")
        assertTrue("; vsync 20.0 ms, delay 0 ms" in line, line)
    }

    @Test fun `a debug link drop reaches the engine, and says so when no speaker has the sound`() {
        host.debugLinkDrop(40)
        assertEquals("SOUND: debug link drop: the sound is not on a speaker", logged.last())
        host.choose(speaker); idle()
        host.debugLinkDrop(40)
        assertEquals("SOUND: debug link drop: ignoring Stue's sync messages for 40 s", logged.last())
    }
}
