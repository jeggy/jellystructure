package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.SyncMessage
import dev.jellystructure.shared.tv.SyncState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Test
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-8494 (FR-18) — the TV's own sync check on a fake link and a fake clock: the `SOUND: sync` line at each lock, a while after
 * it and each minute, what it says of the frames, and the debug build's silent speaker. The receiver's clock runs 1000 ms ahead of
 * the TV's; the film is at 10 s when the TV's clock reads 0, and the picture's frames come every 40 ms.
 */
class SpeakerSoundSyncLineTest {
    private class FakeLink : SoundLink {
        var sink: ((String) -> Unit)? = null
        var stopped = 0
        override suspend fun open() = true
        override fun load(url: String, startSec: Double, sessionId: String) {}
        override fun sendSync(payload: () -> String) {}
        override fun onSync(sink: ((String) -> Unit)?) { this.sink = sink }
        override fun lost(): LinkLoss? = null
        override fun volumeLevel() = 0.5
        override fun setVolume(level: Double) {}
        override fun setMuted(muted: Boolean) {}
        override fun stopApp() { stopped++ }
        override fun close() {}
    }

    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val link = FakeLink()
    private var now = 0.0
    private var delay = 0
    private var dropped = 0L
    private val log = mutableListOf<String>()
    private val events = mutableListOf<SoundEvent>()
    private val engine = SpeakerSoundEngine(scope, link, "Stue", { now }, { delay }, { log += it }, { events += it }, SoundTiming(tickMs = 1_000_000L), { dropped }, { 16.7 })
    private val locale = Locale.getDefault()

    @After fun tearDown() { scope.cancel(); Locale.setDefault(locale) }

    private fun pong() {
        val t1 = now - 10
        link.sink?.invoke(SyncMessage.Pong(0, t1, t1 + 5 + 1000, t1 + 5 + 1000).encode())
    }

    private fun pos() { link.sink?.invoke(SyncMessage.Pos(0, 10.0 + now / 1000.0, now + 1000, SyncState.PLAYING).encode()) }

    private fun lock() {
        repeat(3) { now += 10; pong() }
        repeat(8) { now += 200; pos() }
    }

    /** [ms] of locked playing: a report every 200 ms, a pong every second, a frame every 40 ms shown [late] ms after its time, and the engine's own tick. */
    private fun play(ms: Int, late: Double = 0.0) {
        repeat(ms / 40) { i ->
            now += 40
            engine.frameReleased(10_000.0 + now - delay - late, now)
            if (i % 5 == 4) { pos(); engine.tick() }
            if (i % 25 == 24) pong()
        }
    }

    private fun syncLines() = log.filter { it.startsWith("SOUND: sync on Stue") }

    @Test fun `a sync line at every lock, 10 s after it and then each minute of playing`() {
        engine.start("http://x/sound.m3u8", 10_000L, "s1", true)
        lock()
        assertTrue(syncLines().isEmpty(), "the line is the tick's to write, not the link's reader")
        engine.tick()
        val atLock = syncLines().single()
        assertTrue(atLock.startsWith("SOUND: sync on Stue (lock): offset 1000.0 ms, rate 1.000000, RTT p50 10.0 / p95 10.0 ms; frames 0, dropped 0, unlocked 0; hindsight n/a; vsync 16.7 ms, delay 0 ms"), atLock)

        play(9_800)
        assertEquals(1, syncLines().size, "not yet 10 s")
        play(200)
        val afterLock = syncLines().last()
        assertEquals(2, syncLines().size)
        assertTrue(afterLock.startsWith("SOUND: sync on Stue (lock + 10 s): "), afterLock)
        assertTrue("; frames 250, error p50 +0.0 / p95 0.0 / max 0.0 ms, dropped 0, unlocked 0; hindsight p50 +0.0 / p95 0.0 / max 0.0 ms; " in afterLock, afterLock)

        play(59_800)
        assertEquals(2, syncLines().size, "not yet a minute")
        play(200)
        assertEquals(3, syncLines().size)
        assertTrue(syncLines().last().startsWith("SOUND: sync on Stue (minute): "), syncLines().last())
        assertTrue("; frames 1500, " in syncLines().last(), syncLines().last())
        play(60_000)
        assertEquals(4, syncLines().size)
    }

    @Test fun `a frame shown late against the speaker's clock is a positive error, with the delay taken off`() {
        delay = 120
        engine.start("http://x/sound.m3u8", 10_000L, "s1", true)
        lock(); engine.tick()
        play(10_000, late = 7.0)
        val line = syncLines().last()
        assertTrue("error p50 +7.0 / p95 7.0 / max 7.0 ms" in line, line)
        assertTrue(line.endsWith("delay 120 ms"), line)
        play(60_000, late = -4.0)
        assertTrue("error p50 -4.0 / p95 4.0 / max 4.0 ms" in syncLines().last(), syncLines().last())
    }

    @Test fun `a frame released with no lock is counted and not measured, and a paused picture's frame is neither`() {
        engine.start("http://x/sound.m3u8", 10_000L, "s1", true)
        engine.frameReleased(10_000.0, now)   // the still frame of a start
        lock(); engine.tick()
        assertTrue("; frames 0, dropped 0, unlocked 1; " in syncLines().single(), syncLines().single())
        play(2_000)
        engine.seek(600_000L)
        engine.frameReleased(600_000.0, now)   // and of a seek
        engine.pause()
        engine.frameReleased(600_000.0, now)
        engine.play()
        lock(); engine.tick()
        val relock = syncLines().last()
        assertTrue(relock.startsWith("SOUND: sync on Stue (re-lock): "), relock)
        assertTrue("; frames 50, " in relock && ", unlocked 1; " in relock, "the frames before the seek, and its one still frame: $relock")
    }

    @Test fun `the frames dropped are the ones since the last line, and a new decoder counts from 0 again`() {
        dropped = 40
        engine.start("http://x/sound.m3u8", 10_000L, "s1", true)
        dropped = 43
        lock(); engine.tick()
        assertTrue(", dropped 3, " in syncLines().last(), syncLines().last())
        dropped = 2   // a new decoder
        play(10_200)
        assertTrue(", dropped 2, " in syncLines().last(), syncLines().last())
        play(60_200)
        assertTrue(", dropped 0, " in syncLines().last(), syncLines().last())
    }

    @Test fun `the numbers read the same on a Danish TV`() {
        Locale.setDefault(Locale.forLanguageTag("da-DK"))
        engine.start("http://x/sound.m3u8", 10_000L, "s1", true)
        lock(); engine.tick()
        val lockLine = log.single { it.startsWith("SOUND: lock on Stue") }
        assertTrue("offset 1000.0 ms, rate 1.000000, RTT p50 10.0 / p95 10.0 ms" in lockLine, lockLine)
        assertTrue("offset 1000.0 ms, rate 1.000000, RTT p50 10.0 / p95 10.0 ms" in syncLines().single(), syncLines().single())
    }

    @Test fun `the frames since the last line are told when the sound stops`() {
        engine.start("http://x/sound.m3u8", 10_000L, "s1", true)
        lock(); engine.tick()
        play(4_000)
        engine.stop("the film ended")
        assertTrue(syncLines().last().startsWith("SOUND: sync on Stue (end): "), syncLines().last())
        assertTrue("; frames 100, " in syncLines().last(), syncLines().last())
        assertEquals(2, syncLines().size)
    }

    @Test fun `a debug link drop is a speaker gone silent - the lock is held 30 s and then it is a drop`() {
        engine.start("http://x/sound.m3u8", 10_000L, "s1", true)
        lock(); engine.tick()
        play(2_000)
        engine.debugIgnoreSync(40)
        assertTrue(log.last() == "SOUND: debug link drop: ignoring Stue's sync messages for 40 s", log.last())
        var alive = true
        var held = 0
        // The speaker goes on answering; the TV does not hear it.
        repeat(160) { if (alive) { now += 200; pong(); pos(); if (engine.positionUs() != null) held++; alive = engine.tick() } }
        assertTrue(held in 145..150, "the picture plays on by the held lock for 30 s: $held reports' worth")
        val drop = events.filterIsInstance<SoundEvent.Dropped>().single()
        assertEquals(DropReason.PINGS_STOPPED, drop.reason)
        assertEquals(1, link.stopped)
        assertTrue(log.any { it.startsWith("SOUND: drop on Stue") && "no answer for 30 s" in it })
    }

    @Test fun `a debug link drop shorter than the hold is heard out and nothing drops`() {
        engine.start("http://x/sound.m3u8", 10_000L, "s1", true)
        lock(); engine.tick()
        engine.debugIgnoreSync(5)
        repeat(100) { now += 200; pong(); pos(); assertTrue(engine.tick()) }
        assertTrue(events.none { it is SoundEvent.Dropped })
        assertNotNull(engine.positionUs())
        engine.stop("over")
        assertNull(engine.positionUs())
    }
}
