@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.jellystructure.ravilo.ui.seams

import android.os.Handler
import android.os.Looper
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.HandlerWrapper
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.drm.DrmSessionManager
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.media3.test.utils.FakeAudioRenderer
import androidx.media3.test.utils.FakeClock
import androidx.media3.test.utils.FakeMediaPeriod
import androidx.media3.test.utils.FakeMediaSource
import androidx.media3.test.utils.FakeTimeline
import androidx.media3.test.utils.FakeVideoRenderer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.jellystructure.ravilo.castv2.CastDevice
import dev.jellystructure.ravilo.ui.screens.shouldMoveToLadder
import dev.jellystructure.shared.tv.SoundStream
import dev.jellystructure.shared.tv.StallRule
import dev.jellystructure.shared.tv.SyncMessage
import dev.jellystructure.shared.tv.SyncState
import dev.jellystructure.shared.tv.isDeliveryStall
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-10543 (DEB-8494 FR-6, FR-7; DEB-2205 FR-1) — the player's stall counter with the sound on a Cast speaker, on a real ExoPlayer: the
 * real host, the real engine behind a fake link, and the real [QoeCounterFeed] and [QoeCounter].
 *
 * On a BRAVIA every pause and play wrote a `buffer_empty` entry of 1.2–1.4 s with 50 s buffered ahead, and the second moved the direct
 * play to the ladder: the picture waits for the speaker's lock in the player's buffering state, and the counter took that for a buffer
 * run dry.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SpeakerHoldQoeTest {
    private class FakeLink : SoundLink {
        var sink: ((String) -> Unit)? = null
        override suspend fun open() = true
        override fun load(url: String, startSec: Double, sessionId: String) {}
        override fun sendSync(payload: () -> String) { payload() }
        override fun onSync(sink: ((String) -> Unit)?) { this.sink = sink }
        override fun lost(): LinkLoss? = null
        override fun volumeLevel() = 0.5
        override fun setVolume(level: Double) {}
        override fun setMuted(muted: Boolean) {}
        override fun stopApp() {}
        override fun close() {}
    }

    /**
     * `:ravilo-player`'s `RemoteClockRenderer` is out of this module's sight (GPL containment), so its rule of readiness stands on the fake
     * video renderer: with the sound on a speaker the picture is ready only while the speaker's clock has a position, or its sound finished.
     */
    private class ClockedVideoRenderer(h: HandlerWrapper, l: VideoRendererEventListener) : FakeVideoRenderer(h, l) {
        override fun isReady(): Boolean = super.isReady() && (!SpeakerClock.active() || SpeakerClock.positionUs() != null || SpeakerClock.finished())
    }

    private val video = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).setWidth(1280).setHeight(720).build()
    private val audio = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC).build()
    // Not auto-advancing, as in SpeakerSoundHostTest: only the test moves the player's clock (and the main looper's with it).
    private val clock = FakeClock(false)
    private val main = Handler(Looper.getMainLooper())
    private val link = FakeLink()
    private var now = 0.0
    private val counter = QoeCounter()
    private val lock = Any()
    /** False: the counter of a build before the fix, which is told nothing of the speaker. */
    private var told = true
    private var capArmed = 0
    private lateinit var player: ExoPlayer
    private lateinit var host: SpeakerSoundHost
    private val speaker = CastDevice("dev-1", "Stue", "Google Home", "10.0.0.5", 8009, 4, null)
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val delays = object : SpeakerDelays {
        override fun get(castDeviceId: String) = 0
        override fun set(castDeviceId: String, ms: Int) {}
    }

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val renderers = RenderersFactory { handler, videoListener, audioListener, _, _ ->
            val h = clock.createHandler(handler.looper, null)
            arrayOf<Renderer>(ClockedVideoRenderer(h, videoListener), FakeAudioRenderer(h, audioListener))
        }
        player = ExoPlayer.Builder(ctx, renderers).setClock(clock).build()
        player.setVideoSurface(android.view.Surface(android.graphics.SurfaceTexture(0)))   // a first frame needs an output
        // The player's own wiring of the feed (RaviloPlayer.qoeFeed), with the speaker's hold read where the player reads it.
        player.addAnalyticsListener(QoeCounterFeed(
            counter, lock,
            positionOf = { player.currentPosition },
            bufferedAheadOf = { player.bufferedPosition - player.currentPosition },
            onStallBegan = { capArmed++ },
            speakerHoldOf = { if (told) SpeakerClock.hold() else null },
        ))
        synchronized(lock) { counter.beginItem("film"); counter.load(0) }
        // Ten minutes of samples, two a second: a renderer with samples left is asked whether it is ready, an ended one is not.
        val samples = FakeMediaPeriod.TrackDataFactory.samplesWithRateDurationAndKeyframeInterval(
            FakeTimeline.TimelineWindowDefinition.DEFAULT_WINDOW_OFFSET_IN_FIRST_PERIOD_US, 2f, 600_000_000L, 1)
        player.setMediaSource(FakeMediaSource(FakeTimeline(FakeTimeline.TimelineWindowDefinition(true, false, 600_000_000L)),
            DrmSessionManager.DRM_UNSUPPORTED, samples, video, audio))
        player.seekTo(5_000L)
        player.playWhenReady = true
        player.prepare()
        var firstFrame = false
        player.addListener(object : Player.Listener { override fun onRenderedFirstFrame() { firstFrame = true } })
        step("the first frame") { firstFrame && player.playbackState == Player.STATE_READY }
        val port = object : SoundPlayerPort {
            override val exo: ExoPlayer get() = player
            override val mainHandler: Handler get() = main
            override fun restartAt(positionMs: Long) {
                synchronized(lock) { counter.trackSwitch() }   // as RaviloPlayer's port does: a start of the sound is not a stall
                val play = player.playWhenReady
                player.stop(); player.seekTo(positionMs); player.prepare(); player.playWhenReady = play
            }
            override fun jellyfinAudioIndex(row: Int): Int? = row + 1
        }
        host = SpeakerSoundHost(port, scope, { now }, {}, { "RECEIVER" }, { _, _ -> link }, SoundTiming(tickMs = 1_000_000L), delays, { if (it == speaker.id) speaker else null },
            latency = { 43 })
        TvSpeakerSound.source = { SoundStream("http://server/api/tv/stream/x/sound/main.m3u8", 600_000L, it ?: 1) }
    }

    @After fun tearDown() {
        if (::host.isInitialized) host.close("test over")
        TvSpeakerSound.source = null
        TvSpeakerSound.controls = null
        TvSpeakerSound.showDrop(null)
        TvSpeakerSound.showNotice(null)
        TvSpeakerSound.setPlace(null); TvSpeakerSound.hideReadout()
        TvSpeakerSound.chooser = null
        scope.cancel()
        player.release()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** Moves the player's clock a step at a time until [done]: its playback thread is a real one, and its events land on the main looper. */
    private fun step(what: String, done: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000L
        idle()
        while (!done()) {
            check(System.nanoTime() < deadline) { "the player did not reach $what; it is in state ${player.playbackState}" }
            clock.advanceTime(10)
            Thread.sleep(2)
            idle()
        }
    }

    private fun until(state: Int) = step("state $state") { player.playbackState == state }

    /** The speaker takes its lock at the film's [filmMs]: pongs, then eight PLAYING reports (SpeakerSoundHostTest's). */
    private fun lockAt(filmMs: Long) {
        repeat(3) { now += 10; val t1 = now - 10; link.sink!!(SyncMessage.Pong(0, t1, t1 + 1005, t1 + 1005.1).encode()) }
        repeat(8) { i -> now += 200; link.sink!!(SyncMessage.Pos(0, (filmMs + 200L * (i + 1)) / 1000.0, now + 1000, SyncState.PLAYING).encode()) }
    }

    /** The film plays with its sound locked on the speaker. */
    private fun onSpeaker() {
        host.choose(speaker); idle()
        lockAt(5_000L)
        until(Player.STATE_READY)
        assertNull(SpeakerClock.hold(), "locked: the clock does not hold the picture")
    }

    /** What RaviloPlayer.pause() and play() do, and the speaker's lock that follows the play. */
    private fun pauseAndPlay(atMs: Long) {
        host.pause(); player.pause(); idle()
        assertEquals(Player.STATE_READY, player.playbackState, "a paused film is ready behind the held clock")
        host.play(); player.play()
        until(Player.STATE_BUFFERING)   // FR-6: the picture holds until the lock
        lockAt(atMs)
        until(Player.STATE_READY)
    }

    private fun counts() = synchronized(lock) { Triple(counter.rebufferCount, counter.stallEvents(), counter.waitCounts()) }

    @Test fun `three pauses and plays with the sound on a speaker are no stall and leave the direct play alone`() {
        onSpeaker()
        repeat(3) { pauseAndPlay(5_000L) }
        val (rebuffers, stalls, waits) = counts()
        assertEquals(0, rebuffers)
        assertTrue(stalls.isEmpty(), "no stalls_json entry: $stalls")
        assertEquals(3, waits["speaker_lock"], "each play's wait for the lock, by name: $waits")
        assertEquals(0, capArmed, "FR-5.1's timer was never started")
        assertFalse(shouldMoveToLadder(directPlay = true, alreadyMoved = false, stalls = stalls))
    }

    @Test fun `a counter that is not told of the speaker counts each play as a stall of the path - the finding`() {
        told = false
        onSpeaker()
        repeat(3) { pauseAndPlay(5_000L) }
        val (rebuffers, stalls, _) = counts()
        assertEquals(3, rebuffers)
        assertEquals(listOf("buffer_empty", "buffer_empty", "buffer_empty"), stalls.map { it.cause })
        assertTrue(shouldMoveToLadder(directPlay = true, alreadyMoved = false, stalls = stalls), "the play went to the ladder")
    }

    @Test fun `a speaker that stalls while the film plays leaves a stop of its own that no delivery rule reads`() {
        onSpeaker()
        repeat(2) {
            now += 200; link.sink!!(SyncMessage.Pos(0, 7.0, now + 1000, SyncState.BUFFERING).encode())
            until(Player.STATE_BUFFERING)   // FR-7: the picture holds with it
            assertEquals(QoeCounter.SpeakerHold.STALL, SpeakerClock.hold())
            lockAt(7_000L)
            until(Player.STATE_READY)
        }
        val (rebuffers, stalls, waits) = counts()
        assertEquals(2, rebuffers, "the viewer saw the picture stand twice")
        assertEquals(listOf("speaker", "speaker"), stalls.map { it.cause })
        assertNull(waits["speaker_lock"])
        assertTrue(stalls.none { it.isDeliveryStall })
        assertTrue(StallRule.counting(stalls).isEmpty())
        assertEquals(0, capArmed)
        assertFalse(shouldMoveToLadder(directPlay = true, alreadyMoved = false, stalls = stalls))
    }

    @Test fun `a play made while the sound re-starts under a pause waits for a start's lock, not a stall`() {
        onSpeaker()
        host.pause(); player.pause(); idle()
        host.loaded(5_000L, playing = false)   // a stream replaced under the pause: the sound re-starts with it (DEB-10445)
        host.play(); player.play()             // there is no engine to tell in the gap
        until(Player.STATE_BUFFERING)
        assertEquals(QoeCounter.SpeakerHold.LOCK, SpeakerClock.hold())
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500))   // the start's debounce: the new engine
        lockAt(5_000L)
        until(Player.STATE_READY)
        val (rebuffers, stalls, waits) = counts()
        assertEquals(0, rebuffers)
        assertTrue(stalls.isEmpty(), "$stalls")
        assertEquals(1, waits["speaker_lock"], "$waits")
    }
}
