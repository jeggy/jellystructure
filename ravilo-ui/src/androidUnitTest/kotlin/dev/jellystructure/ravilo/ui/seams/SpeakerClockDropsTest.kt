package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.ravilo.ui.screens.DECODE_DROP_WINDOW_MS
import dev.jellystructure.ravilo.ui.screens.DecodeHealthMonitor
import dev.jellystructure.ravilo.ui.screens.DecodeSignal
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-10947 (DEB-2205 FR-3, DEB-8494 FR-5) — the frames the picture drops to reach a Cast speaker's clock are counted apart from the
 * decoder's. DEB-10953 (DEB-2205 FR-3) — and the decode watch reads the decoder's live counter, not Media3's notification of it. The player
 * here is a model of what Media3 1.8.0 does with dropped frames: the decoder's counter moves at once, the app is told when 50 have gathered or
 * when the renderer stops (`raw`, which is what the watch used to read).
 */
class SpeakerClockDropsTest {

    /** A player's decoder counter, Media3's late notification of it, a clock for the ledger's 3 s, and the two counts the app keeps. */
    private class Player(var onSpeaker: Boolean = true) {
        var live = 0L                 // the decoder's own count of dropped frames
        var rendered = 0L
        var nowMs = 0L
        var base = 0L                 // the frames of decoders gone, as RaviloPlayerAndroid keeps them
        var raw = 0L                  // what the app counted before DEB-10953: every notified frame
        /** What the app counts as the decoder's: the decode watch's and the report's `dropped_frames`. */
        val decoders get() = base + live - ledger.total()
        /** … and as the speaker's clock's. */
        val clocks get() = ledger.total()
        val lines = mutableListOf<String>()
        private var pending = 0
        private var due: Pair<Runnable, Long>? = null
        val ledger = SpeakerClockDrops(
            live = { live },
            onSpeakerClock = { onSpeaker },
            later = { r, ms -> due = r to nowMs + ms },
            cancel = { r -> if (due?.first === r) due = null },
            log = { lines += it },
        )

        fun advance(ms: Long) {
            nowMs += ms
            due?.let { (r, at) -> if (at <= nowMs) { due = null; r.run() } }
        }

        /** The renderer drops [n] frames: Media3 tells the app once 50 are waiting. */
        fun drop(n: Int) {
            repeat(n) {
                live++; pending++
                if (pending >= MEDIA3_NOTIFY_AT) flush()
            }
        }

        /** The renderer stops (a pause, a wait): Media3 tells the app of what is waiting. */
        fun rendererStops() = flush()

        private fun flush() {
            if (pending == 0) return
            val count = pending
            pending = 0
            raw += count
        }

        /** The video decoder is released and a new one begins at 0. */
        fun newDecoder() { ledger.decoderGone(live); base += live; live = 0 }
    }

    // ── the report: pause 5 s, play 14 s, with the sound on a speaker ──

    /**
     * DEB-10551's step 1 as the Stue TV played it: a lock of 1.3 s after every play, 32 frames dropped in the second after it, 25 frames
     * a second, the watch looking four times a second. At each pause Media3 hands the app the lock's frames, and the watch looks once
     * more before the pause reaches it. Returns the first signal of [cycles] pauses.
     */
    private fun pauseAndPlay(withTheRule: Boolean, cycles: Int = 5, p: Player = Player()): DecodeSignal? {
        val watch = DecodeHealthMonitor()
        fun look(playing: Boolean): DecodeSignal? =
            if (withTheRule) watch.observe(p.nowMs, p.decoders, p.rendered, playing && !p.ledger.catchingUp)
            else watch.observe(p.nowMs, p.raw, p.rendered, playing)
        repeat(cycles) {
            // Play: the sound locks again, the picture waits for it.
            p.ledger.waiting()
            repeat(5) { p.advance(260); look(playing = false) }
            p.ledger.started()
            // 14 s of picture; the clock went on for the 1.3 s, so the first second is dropped to reach it.
            for (tick in 1..56) {
                p.advance(250)
                if (tick <= 4) p.drop(8) else p.rendered += 6
                if (tick % 4 == 0 && tick > 4) p.rendered += 1   // 25 a second
                look(playing = true)?.let { return it }
            }
            // Pause: the renderer stops and tells of its dropped frames; the watch still reads the play as playing for one look.
            p.rendererStops()
            p.advance(20)
            look(playing = true)?.let { return it }
            repeat(20) { p.advance(250); look(playing = false) }
        }
        return null
    }

    @Test fun `pausing and playing on a speaker signalled a failing decoder before the rule`() {
        val p = Player()
        assertEquals(DecodeSignal.DROPPED_FRAMES, pauseAndPlay(withTheRule = false, p = p))
        assertEquals(32L, p.raw, "the first pause's notification carried the lock's frames, all at once")
    }

    @Test fun `it does not with the frames of each lock counted as the clock's`() {
        val p = Player()
        assertNull(pauseAndPlay(withTheRule = true, cycles = 15, p = p))
        assertEquals(0L, p.decoders, "nothing here was the decoder's")
        assertEquals(15 * 32L, p.clocks)
        assertEquals(15, p.lines.count { it.startsWith("SOUND: the picture dropped 32 frames reaching the speaker's clock") }, p.lines.toString())
    }

    // ── the ledger ──

    @Test fun `a notification that carries a lock's frames and the decoder's keeps the decoder's`() {
        val p = Player()
        p.ledger.waiting()
        p.ledger.started()
        assertTrue(p.ledger.catchingUp)
        p.drop(30)
        p.advance(CLOCK_CATCH_UP_MS)
        assertFalse(p.ledger.catchingUp, "the three seconds are over")
        p.advance(20_000)
        p.drop(7)                      // long after the lock: the decoder's
        p.rendererStops()
        assertEquals(30L, p.clocks)
        assertEquals(7L, p.decoders)
    }

    @Test fun `a notification inside the three seconds is the clock's as far as the decoder has dropped`() {
        val p = Player()
        p.ledger.waiting()
        p.ledger.started()
        p.drop(60)                     // a long wait: Media3 tells of the first 50 at once
        assertEquals(60L, p.clocks, "read where they happen, not when Media3 tells of them")
        assertEquals(0L, p.decoders)
        p.advance(CLOCK_CATCH_UP_MS)
        assertEquals(listOf("SOUND: the picture dropped 60 frames reaching the speaker's clock (not the decoder's: out of the decode watch's count)"), p.lines)
        p.advance(10_000)
        p.drop(3)
        p.rendererStops()
        assertEquals(60L, p.clocks)
        assertEquals(3L, p.decoders)
    }

    @Test fun `frames dropped before the wait are the decoder's`() {
        val p = Player()
        p.drop(9)                      // playing, not yet told
        p.rendererStops()
        p.ledger.waiting()
        p.ledger.started()
        p.drop(28)
        p.advance(CLOCK_CATCH_UP_MS)
        p.rendererStops()
        assertEquals(9L, p.decoders)
        assertEquals(28L, p.clocks)
    }

    @Test fun `a wait inside the three seconds ends that reach and the next start begins another`() {
        val p = Player()
        p.ledger.waiting()
        p.ledger.started()
        p.drop(12)
        p.advance(1_000)
        p.rendererStops()              // a seek one second in
        p.ledger.waiting()
        assertFalse(p.ledger.catchingUp)
        p.advance(1_500)
        p.ledger.started()
        assertTrue(p.ledger.catchingUp)
        p.drop(36)
        p.advance(2_999)
        assertTrue(p.ledger.catchingUp, "three seconds from the second start, not the first")
        p.advance(1)
        assertFalse(p.ledger.catchingUp)
        p.rendererStops()
        assertEquals(48L, p.clocks)
        assertEquals(0L, p.decoders)
        assertEquals(2, p.lines.size, p.lines.toString())
    }

    @Test fun `a decoder that goes on dropping after the three seconds is still caught`() {
        val p = Player()
        val watch = DecodeHealthMonitor()
        p.ledger.waiting()
        p.ledger.started()
        var signalAt: Long? = null
        for (tick in 1..240) {         // a minute: the lock's 30 frames, then 3 of every 25 for good
            p.advance(250)
            if (tick <= 4) p.drop(8) else { p.rendered += 5; if (tick % 4 == 0) { p.drop(3); p.rendered += 2 } }
            if (watch.observe(p.nowMs, p.decoders, p.rendered, playing = !p.ledger.catchingUp) != null) { signalAt = p.nowMs; break }
        }
        val at = signalAt ?: error("12 % dropped must signal")
        assertTrue(at >= CLOCK_CATCH_UP_MS + DECODE_DROP_WINDOW_MS, "the window starts after the three seconds: $at")
        assertTrue(p.clocks in 32L..41L, "the clock's are the lock's and what fell in its three seconds: ${p.clocks}")
        assertTrue(p.decoders >= 10L, "the rest are the decoder's: ${p.decoders}")
    }

    @Test fun `with the sound on the TV every dropped frame is the decoder's`() {
        val p = Player(onSpeaker = false)
        p.ledger.waiting()
        p.ledger.started()
        assertFalse(p.ledger.catchingUp)
        p.drop(30)
        p.advance(CLOCK_CATCH_UP_MS)
        p.rendererStops()
        assertEquals(30L, p.decoders)
        assertEquals(0L, p.clocks)
        assertTrue(p.lines.isEmpty(), p.lines.toString())
    }

    @Test fun `the sound leaving the speaker ends it at the next start`() {
        val p = Player()
        p.ledger.waiting()
        p.ledger.started()
        p.drop(30)
        p.advance(CLOCK_CATCH_UP_MS)
        p.rendererStops()
        p.onSpeaker = false            // back on the TV: the player's own clock
        p.ledger.waiting()
        p.ledger.started()
        p.drop(6)
        p.advance(CLOCK_CATCH_UP_MS)
        p.rendererStops()
        assertEquals(30L, p.clocks)
        assertEquals(6L, p.decoders)
    }

    @Test fun `a new decoder starts the count again`() {
        val p = Player()
        p.ledger.waiting()
        p.ledger.started()
        p.drop(30)
        p.advance(1_000)
        p.rendererStops()              // the stream is replaced one second in: told of the 30, then the decoder goes
        p.newDecoder()
        assertFalse(p.ledger.catchingUp)
        assertEquals(30L, p.clocks)
        assertEquals(0L, p.decoders)
        p.ledger.waiting()
        p.ledger.started()
        p.drop(5)
        p.advance(CLOCK_CATCH_UP_MS)
        p.advance(10_000)
        p.drop(4)
        p.rendererStops()
        assertEquals(35L, p.clocks)
        assertEquals(4L, p.decoders, "the old decoder's count is not held against the new one")
    }

    @Test fun `a new engine keeps nothing`() {
        val p = Player()
        p.ledger.waiting()
        p.ledger.started()
        p.drop(30)                     // never told: the engine was released
        p.ledger.reset()
        assertFalse(p.ledger.catchingUp)
        p.advance(CLOCK_CATCH_UP_MS)   // the old engine's three seconds do not run out on the new one
        assertTrue(p.lines.isEmpty(), p.lines.toString())
        assertEquals(0L, p.ledger.total(), "nothing is kept from the old engine")
    }

    // ── DEB-10953: the watch reads the decoder's live counter ──

    /** A play of [seconds] at 24 frames a second, the watch looking four times a second; [each] runs every tick with its number. Returns when the watch signalled. */
    private fun play(p: Player, watch: DecodeHealthMonitor, live: Boolean, seconds: Int, each: (Int) -> Unit = {}): Long? {
        for (tick in 1..seconds * 4) {
            p.advance(250)
            p.rendered += 6
            each(tick)
            if (watch.observe(p.nowMs, if (live) p.decoders else p.raw, p.rendered, playing = true) != null) return p.nowMs
        }
        return null
    }

    @Test fun `a trickle of one frame every ten seconds for ten minutes is not a decoder that cannot keep up`() {
        fun run(live: Boolean): Long? {
            val p = Player(onSpeaker = false)
            return play(p, DecodeHealthMonitor(), live, seconds = 600) { tick -> if (tick % 40 == 0) p.drop(1) }
        }
        val before = run(live = false)
        assertTrue(before != null && before > 400_000, "before: the 50th frame was told of all at once, at $before ms, over 2 % of the last 10 s")
        assertNull(run(live = true), "no 10 s window ever held more than one dropped frame")
    }

    @Test fun `a pause after a few gathered frames is not a decoder that cannot keep up`() {
        fun run(live: Boolean): Long? {
            val p = Player(onSpeaker = false)
            val watch = DecodeHealthMonitor()
            play(p, watch, live, seconds = 500) { tick -> if (tick % 400 == 0) p.drop(1) }   // five in eight minutes, one every 100 s
            p.rendererStops()                                                                   // the pause: Media3 hands over the five
            p.advance(20)
            return watch.observe(p.nowMs, if (live) p.decoders else p.raw, p.rendered, playing = true)?.let { p.nowMs }
        }
        assertTrue(run(live = false) != null, "before: five frames told of at once read as 2 % of the window")
        assertNull(run(live = true))
    }

    @Test fun `a burst of six frames inside ten seconds is caught within the window`() {
        fun run(live: Boolean): Long? {
            val p = Player(onSpeaker = false)
            // 20 s of clean play, then 6 frames over 1.5 s (one a tick), then 40 s more and no pause
            return play(p, DecodeHealthMonitor(), live, seconds = 60) { tick -> if (tick in 81..86) p.drop(1) }
        }
        assertNull(run(live = false), "before: 6 of 50 gathered, the watch was blind to it")
        val at = run(live = true) ?: error("6 of about 240 is over 2 %")
        assertTrue(at <= 20_000 + 2_000, "caught as the sixth frame dropped, not at a pause: $at ms")
    }

    @Test fun `a decoder replaced mid-play keeps what the first dropped in the count`() {
        val p = Player(onSpeaker = false)
        p.drop(4)
        p.newDecoder()
        p.drop(3)
        assertEquals(7L, p.decoders)
    }

    private companion object {
        /** `MediaCodecVideoRenderer`'s default `maxDroppedFramesToNotify`. */
        const val MEDIA3_NOTIFY_AT = 50
    }
}
