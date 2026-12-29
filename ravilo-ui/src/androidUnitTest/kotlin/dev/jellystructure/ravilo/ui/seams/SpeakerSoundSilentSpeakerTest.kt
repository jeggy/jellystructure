package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.SyncMessage
import dev.jellystructure.shared.tv.SyncState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11488 (FR-27) — the TV never runs its picture on a speaker that is not playing: a FINISHED well before the sound's end, positions that stop
 * while pongs answer, and a position that stands still are each a stall and then FR-7's drop. The receiver's clock runs 1000 ms ahead of the TV's;
 * the film is at 10 s when the TV's clock reads 0. The test drives the engine's own [SpeakerSoundEngine.tick].
 */
class SpeakerSoundSilentSpeakerTest {
    private class FakeLink : SoundLink {
        var stopped = 0
        var sink: ((String) -> Unit)? = null
        override suspend fun open() = true
        override fun load(url: String, startSec: Double, sessionId: String) {}
        override fun sendSync(payload: () -> String) {}
        override fun onSync(sink: ((String) -> Unit)?) { this.sink = sink }
        override fun lost(): LinkLoss? = null
        override fun volumeLevel(): Double? = null
        override fun setVolume(level: Double) {}
        override fun setMuted(muted: Boolean) {}
        override fun stopApp() { stopped++ }
        override fun close() {}
    }

    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val link = FakeLink()
    private var now = 0.0
    private val log = mutableListOf<String>()
    private val events = mutableListOf<SoundEvent>()
    private val timing = SoundTiming(tickMs = 1_000_000L, openRetryMs = 0L)
    private val duration = 3_600_000L
    private val engine = SpeakerSoundEngine(scope, link, "Stue", { now }, { 0 }, { log += it }, { events += it }, timing, speakerModel = "Google Home", soundDurationMs = duration)

    @After fun tearDown() { scope.cancel() }

    private fun pong() {
        val t1 = now - 10
        link.sink!!(SyncMessage.Pong(0, t1, t1 + 5 + 1000, t1 + 5.1 + 1000).encode())
    }

    private fun pos(state: SyncState = SyncState.PLAYING, filmSec: Double = 10.0 + now / 1000.0) {
        link.sink!!(SyncMessage.Pos(0, filmSec, now + 1000, state).encode())
    }

    /** Started and locked; the last report came at the TV's now. */
    private fun locked() {
        engine.start("http://x/sound.m3u8", 10_000L, "s1", true)
        repeat(3) { now += 10; pong() }
        repeat(8) { now += 200; pos() }
        assertNotNull(engine.positionUs(), "locked")
    }

    private fun dropped() = events.filterIsInstance<SoundEvent.Dropped>()

    // ── a FINISHED before the end is a drop ──

    @Test fun `a FINISHED ten minutes before the sound's end is a drop at the place the speaker reached, never the end`() {
        locked()
        now += 200; pos(SyncState.FINISHED, 0.0)
        val drop = dropped().single()
        assertEquals(DropReason.ENDED_EARLY, drop.reason)
        assertEquals("ended_early", drop.reason.cause)
        assertTrue(drop.positionMs in 11_500L..11_700L, "paused where the speaker had got to: ${drop.positionMs}")
        assertFalse(engine.isFinished, "the player's clock must not run on by itself")
        assertTrue(events.none { it == SoundEvent.Finished })
        assertEquals(1, link.stopped, "the receiver is told to go")
        assertTrue(log.any { it.startsWith("SOUND: Stue finished at 116") && "ms before the end; drop (ended_early)" in it }, "$log")
    }

    @Test fun `a FINISHED inside the last 30 s is the end as before`() {
        locked()
        now += 200; pos(SyncState.PLAYING, duration / 1000.0 - 10.0)
        now += 200; pos(SyncState.FINISHED, 0.0)
        assertTrue(engine.isFinished)
        assertEquals(1, events.count { it == SoundEvent.Finished })
        assertTrue(dropped().isEmpty())
    }

    // ── no position while the speaker answers ──

    @Test fun `pongs with no position for 2 s are a stall and the picture holds, and 12 s are a drop`() {
        locked()
        now += 1_000; pong(); assertTrue(engine.tick())
        assertNotNull(engine.positionUs(), "1 s is a gap, not a stall")
        now += 1_000; pong(); assertTrue(engine.tick())
        assertNull(engine.positionUs(), "2 s without a position while pongs answer: the picture holds")
        assertEquals(1, events.count { it == SoundEvent.Stalled })
        assertTrue(log.any { it == "SOUND: no position from Stue for 2 s (pongs answer); stall" }, "$log")
        repeat(10) { now += 1_000; pong(); engine.tick() }
        assertTrue(dropped().isEmpty(), "10 s of the stall is not over yet")
        now += 100; pong()
        assertFalse(engine.tick())
        val drop = dropped().single()
        assertEquals(DropReason.NO_POSITION, drop.reason)
        assertEquals("no_position", drop.reason.cause)
        assertEquals(1, link.stopped)
    }

    @Test fun `pongs and positions that both stop keep the lock for 30 s, as FR-5 has it`() {
        locked()
        now += 28_000
        assertTrue(engine.tick())
        assertNotNull(engine.positionUs(), "the link, not the speaker: the last lock is kept")
        assertTrue(events.none { it == SoundEvent.Stalled } && dropped().isEmpty())
        now += 3_500
        assertFalse(engine.tick())
        assertEquals(DropReason.PINGS_STOPPED, dropped().single().reason)
    }

    @Test fun `a stall that a PLAYING position follows ends, and the lock is taken again from the reports`() {
        locked()
        repeat(2) { now += 1_000; pong() }
        engine.tick()
        assertNull(engine.positionUs())
        now += 200; pos()
        assertTrue(log.any { it == "SOUND: Stue resumed after a stall" })
        assertNull(engine.positionUs(), "a stall's end needs the fit again, as after any stall")
        repeat(8) { now += 200; pos() }
        assertNotNull(engine.positionUs())
        assertTrue(dropped().isEmpty())
    }

    @Test fun `a paused speaker reports no position and is not a stall`() {
        locked()
        now += 200; pos(SyncState.PAUSED)
        repeat(15) { now += 1_000; pong(); engine.tick() }
        assertTrue(events.none { it == SoundEvent.Stalled } && dropped().isEmpty())
    }

    // ── a position that stands still ──

    @Test fun `PLAYING reports at one position are a stall after 2 s and a drop after 10 s more`() {
        locked()
        val at = 10.0 + now / 1000.0
        repeat(12) { now += 200; pos(filmSec = at); engine.tick() }
        assertEquals(1, events.count { it == SoundEvent.Stalled })
        assertNull(engine.positionUs(), "the picture holds")
        assertTrue(log.any { it.startsWith("SOUND: Stue's position stands at ") && it.endsWith(" ms; stall") }, "$log")
        repeat(40) { now += 200; pos(filmSec = at); engine.tick() }
        assertTrue(dropped().isEmpty(), "10 s of the stall are not over")
        var more = 0
        while (link.sink != null && more++ < 30) { now += 200; pos(filmSec = at); engine.tick() }
        val drop = dropped().single()
        assertEquals(DropReason.POSITION_FROZEN, drop.reason)
        assertEquals("position_frozen", drop.reason.cause)
    }

    @Test fun `a position that moves half a second in 2 s is playing`() {
        locked()
        var at = 10.0 + now / 1000.0
        repeat(40) { now += 200; at += 0.06; pos(filmSec = at); engine.tick() }
        assertTrue(events.none { it == SoundEvent.Stalled } && dropped().isEmpty())
    }

    @Test fun `the position standing still and then moving again ends the stall`() {
        locked()
        val at = 10.0 + now / 1000.0
        repeat(12) { now += 200; pos(filmSec = at); engine.tick() }
        assertEquals(1, events.count { it == SoundEvent.Stalled })
        repeat(10) { now += 200; pos(filmSec = 10.0 + now / 1000.0); engine.tick() }
        assertTrue(log.any { it == "SOUND: Stue resumed after a stall" })
        assertNotNull(engine.positionUs(), "re-locked from the moving reports")
        assertTrue(dropped().isEmpty())
    }
}
