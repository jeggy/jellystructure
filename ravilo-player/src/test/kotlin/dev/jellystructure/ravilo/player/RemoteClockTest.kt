package dev.jellystructure.ravilo.player

import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.test.utils.FakeClock
import androidx.media3.test.utils.FakeMediaSource
import androidx.media3.test.utils.FakeTimeline
import androidx.media3.test.utils.FakeVideoRenderer
import androidx.media3.test.utils.robolectric.TestPlayerRunHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** DEB-8494 (FR-5) — a fake remote clock moves and the player's position, and so the frames it releases, follow it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RemoteClockTest {
    /** ExoPlayer's offset of the first period's stream in the renderers' time, and FakeTimeline's window offset into that period: the period's time is the film's plus the second. */
    private val RENDERER_OFFSET_US = 1_000_000_000_000L + FakeTimeline.TimelineWindowDefinition.DEFAULT_WINDOW_OFFSET_IN_FIRST_PERIOD_US
    private val video = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).setWidth(1280).setHeight(720).build()

    /** A speaker whose sound runs at the fake clock's pace, [offsetUs] ahead of it; [heard] false is a sync channel with no lock yet. */
    private inner class Remote {
        @Volatile var on = true
        @Volatile var heard = false
        @Volatile var offsetUs = 0L
        @Volatile var done = false
        /** The position the video renderer was last asked to render: what frames are released against. */
        @Volatile var rendered = -1L
        var calls = 0
        val positionUs: Long? get() = if (heard) offsetUs + clock.elapsedRealtime() * 1000 + FakeTimeline.TimelineWindowDefinition.DEFAULT_WINDOW_OFFSET_IN_FIRST_PERIOD_US else null
        val port = RemoteClockPort(active = { on }, positionUs = { calls++; positionUs }, finished = { done })
    }

    private val clock = FakeClock(true)

    private fun player(remote: Remote, durationUs: Long = 600_000_000L): ExoPlayer {
        val factory = RenderersFactory { handler, videoListener, _, _, _ ->
            arrayOf(
                object : FakeVideoRenderer(clock.createHandler(handler.looper, null), videoListener) {
                    override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
                        remote.rendered = positionUs
                        super.render(positionUs, elapsedRealtimeUs)
                    }
                },
                RemoteClockRenderer(remote.port),
            )
        }
        return ExoPlayer.Builder(ApplicationProvider.getApplicationContext(), factory).setClock(clock).build().also {
            it.setMediaSource(FakeMediaSource(FakeTimeline(FakeTimeline.TimelineWindowDefinition(true, false, durationUs)), video))
        }
    }

    @Test fun `the player holds in buffering until the speaker has a position, then starts there`() {
        val remote = Remote()
        val p = player(remote)
        p.playWhenReady = true
        p.prepare()
        TestPlayerRunHelper.runUntilPendingCommandsAreFullyHandled(p)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("no speaker position: the normal buffering state", Player.STATE_BUFFERING, p.playbackState)

        remote.offsetUs = 5_000_000L - clock.elapsedRealtime() * 1000; remote.heard = true
        TestPlayerRunHelper.runUntilPlaybackState(p, Player.STATE_READY)
        assertTrue(p.isPlaying)
        p.release()
    }

    @Test fun `the picture starts where the speaker is, not where it was asked to start`() {
        val remote = Remote()
        val p = player(remote)
        p.seekTo(5_000L)
        p.playWhenReady = true
        p.prepare()
        TestPlayerRunHelper.runUntilPendingCommandsAreFullyHandled(p)
        assertEquals(Player.STATE_BUFFERING, p.playbackState)
        // The sound was loaded a moment after the picture: when it locks it is at 5.4 s.
        remote.offsetUs = 5_400_000L - clock.elapsedRealtime() * 1000
        remote.heard = true
        TestPlayerRunHelper.runUntilPlaybackState(p, Player.STATE_READY)
        TestPlayerRunHelper.runUntilPendingCommandsAreFullyHandled(p)
        clock.advanceTime(100)
        TestPlayerRunHelper.runUntilPendingCommandsAreFullyHandled(p)
        assertTrue("frames are released against the speaker's 5.4 s: ${remote.rendered}", remote.rendered - RENDERER_OFFSET_US in 5_400_000L..5_700_000L)
        p.release()
    }

    // DEB-10542 — the place the speaker last reported is the film before's (or the place before a seek): the player is where it was put.
    @Test fun `the next film is at its own start while its sound has no position, and a seek is at its target`() {
        val remote = Remote().apply { heard = true; offsetUs = 300_000_000L - clock.elapsedRealtime() * 1000 }
        val p = player(remote)
        p.playWhenReady = true
        p.prepare()
        TestPlayerRunHelper.runUntilPlaybackState(p, Player.STATE_READY)
        TestPlayerRunHelper.runUntilPendingCommandsAreFullyHandled(p)
        assertTrue("the first film follows its speaker: ${remote.rendered}", remote.rendered - RENDERER_OFFSET_US >= 300_000_000L)

        // The next episode in the same player, its sound not locked yet.
        remote.heard = false
        remote.rendered = -1L
        p.setMediaSource(FakeMediaSource(FakeTimeline(FakeTimeline.TimelineWindowDefinition(true, false, 600_000_000L)), video))
        p.seekTo(0L)
        p.prepare()
        repeat(5) { TestPlayerRunHelper.runUntilPendingCommandsAreFullyHandled(p); shadowOf(Looper.getMainLooper()).idle() }
        assertEquals(Player.STATE_BUFFERING, p.playbackState)
        assertEquals("the first frame asked for is the new film's first", 0L, remote.rendered - RENDERER_OFFSET_US)
        assertEquals("and the player says so", 0L, p.currentPosition)

        p.seekTo(42_000L)
        repeat(5) { TestPlayerRunHelper.runUntilPendingCommandsAreFullyHandled(p); shadowOf(Looper.getMainLooper()).idle() }
        assertEquals(42_000_000L, remote.rendered - RENDERER_OFFSET_US)
        assertEquals(42_000L, p.currentPosition)
        p.release()
    }

    @Test fun `a speaker that has finished lets the player's own clock play out the last frames`() {
        val remote = Remote().apply { heard = true; offsetUs = 5_000_000L - clock.elapsedRealtime() * 1000 }
        val p = player(remote)
        p.playWhenReady = true
        p.prepare()
        TestPlayerRunHelper.runUntilPlaybackState(p, Player.STATE_READY)
        remote.heard = false
        remote.done = true
        TestPlayerRunHelper.runUntilPendingCommandsAreFullyHandled(p)
        assertEquals("finished is ready, not buffering", Player.STATE_READY, p.playbackState)
        p.release()
    }

    // FR-19 — the film's end is told after the speaker's: a stop sent at the film's end cannot come before the speaker's FINISHED.
    @Test fun `the film does not end before the speaker has finished, however far past the end its position is`() {
        val remote = Remote().apply { heard = true; offsetUs = 1_500_000L - clock.elapsedRealtime() * 1000 }
        val p = player(remote, durationUs = 2_000_000L)
        p.playWhenReady = true
        p.prepare()
        TestPlayerRunHelper.runUntilPlaybackState(p, Player.STATE_READY)
        repeat(30) { clock.advanceTime(100); TestPlayerRunHelper.runUntilPendingCommandsAreFullyHandled(p); shadowOf(Looper.getMainLooper()).idle() }
        assertTrue("the speaker's position is past the film's 2 s: ${remote.positionUs}", remote.positionUs!! > 4_000_000L)
        assertTrue("the film has not ended: ${p.playbackState}", p.playbackState != Player.STATE_ENDED)
        remote.done = true
        TestPlayerRunHelper.runUntilPlaybackState(p, Player.STATE_ENDED)
        p.release()
    }

    @Test fun `on the TV the renderer is inert - ready, no clock, nothing to wait for`() {
        val remote = Remote().apply { on = false }
        val r = RemoteClockRenderer(remote.port)
        assertTrue(r.isReady)
        assertTrue(r.isEnded)
        assertEquals(null, r.mediaClock)
        remote.on = true
        r.onEnabled(false, true)
        assertFalse("on a speaker with no position it is not ready", r.isReady)
        assertTrue(r.mediaClock != null)
        remote.heard = true
        assertTrue(r.isReady)
    }
}
