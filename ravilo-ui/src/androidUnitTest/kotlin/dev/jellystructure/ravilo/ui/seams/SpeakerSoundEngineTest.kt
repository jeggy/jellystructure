package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.SyncMessage
import dev.jellystructure.shared.tv.SyncState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-8494 (FR-5, FR-6, FR-7, FR-12, FR-13) — the TV's end of a speaker's sound on a fake link and a fake clock. The receiver's clock runs
 * 1000 ms ahead of the TV's; the film is at 10 s when the TV's clock reads 0. The test drives the engine's own [SpeakerSoundEngine.tick].
 */
class SpeakerSoundEngineTest {
    private class FakeLink : SoundLink {
        val sent = mutableListOf<String>()
        var loads = 0
        var stopped = 0
        var closed = 0
        var loss: LinkLoss? = null
        var sink: ((String) -> Unit)? = null
        var openAnswer = true
        var level: Double? = 0.5
        var muted: Boolean? = null
        val volumes = mutableListOf<Double>()
        val muteCalls = mutableListOf<Boolean>()
        override suspend fun open() = openAnswer
        override fun load(url: String, startSec: Double, sessionId: String) { loads++ }
        override fun sendSync(payload: () -> String) { sent += payload() }
        override fun onSync(sink: ((String) -> Unit)?) { this.sink = sink }
        override fun lost() = loss
        override fun volumeLevel() = level
        override fun volumeMuted() = muted
        override fun setVolume(level: Double) { volumes += level }
        override fun setMuted(muted: Boolean) { muteCalls += muted }
        override fun stopApp() { stopped++ }
        override fun close() { closed++ }
        fun kinds() = sent.mapNotNull { SyncMessage.parse(it) }
    }

    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val link = FakeLink()
    private var now = 0.0
    private var delay = 0
    private val log = mutableListOf<String>()
    private val events = mutableListOf<SoundEvent>()
    // The tick loop never runs on its own here: the test calls tick().
    private val timing = SoundTiming(tickMs = 1_000_000L, openRetryMs = 0L)
    private val engine = SpeakerSoundEngine(scope, link, "Stue", { now }, { delay }, { log += it }, { events += it }, timing, speakerModel = "Google Home")

    @After fun tearDown() { scope.cancel() }

    private fun pong() {
        val t1 = now - 10
        link.sink!!(SyncMessage.Pong(0, t1, t1 + 5 + 1000, t1 + 5.1 + 1000).encode())
    }

    /** A `pos` report at the TV's [now]: the film is at (10 s + now) on the speaker. */
    private fun pos(state: SyncState = SyncState.PLAYING, filmSec: Double = 10.0 + now / 1000.0) {
        link.sink!!(SyncMessage.Pos(0, filmSec, now + 1000, state).encode())
    }

    private fun lock() {
        repeat(3) { now += 10; pong() }
        repeat(8) { now += 200; pos() }
    }

    private fun start(playing: Boolean = true, startMs: Long = 10_000L) { engine.start("http://x/sound.m3u8", startMs, "s1", playing) }

    @Test fun `a lock is taken only after PLAYING and enough reports, never from the LOAD`() {
        start()
        assertEquals(1, link.loads)
        assertNull(engine.positionUs(), "right after the LOAD there is no position: the picture holds in buffering")
        repeat(3) { now += 10; pong() }
        repeat(7) { now += 200; pos() }
        assertNull(engine.positionUs(), "seven reports are not a fit yet")
        now += 200; pos()
        val at = assertNotNull(engine.positionMs())
        assertTrue(at in (10_000 + now - 5).toLong()..(10_000 + now + 5).toLong(), "locked on the speaker's place, was $at at tv $now")
        assertEquals(1, events.count { it is SoundEvent.Locked })
    }

    @Test fun `the calibrated delay is taken off the speaker's position`() {
        delay = 120
        start(); lock()
        val at = assertNotNull(engine.positionMs())
        assertTrue(at in (10_000 + now - 120 - 5).toLong()..(10_000 + now - 120 + 5).toLong(), "the picture waits the speaker's output delay: $at")
    }

    @Test fun `a report that is not PLAYING gives the lock up and the picture holds`() {
        start(); lock()
        now += 200; pos(SyncState.BUFFERING)
        assertNull(engine.positionUs())
        assertEquals(1, events.count { it == SoundEvent.Stalled })
        now += 200; pos(); // back to PLAYING: needs the fit again, as a start does
        assertNull(engine.positionUs())
        repeat(8) { now += 200; pos() }
        assertNotNull(engine.positionUs())
    }

    @Test fun `a stall under 10 s is no drop and over 10 s is one at the place the speaker reached`() {
        start(); lock()
        now += 200; pos(SyncState.BUFFERING)
        now += 9_000; assertTrue(engine.tick())
        assertTrue(events.none { it is SoundEvent.Dropped })
        now += 1_500
        assertEquals(false, engine.tick())
        val drop = events.filterIsInstance<SoundEvent.Dropped>().single()
        assertEquals(DropReason.STALL, drop.reason)
        assertTrue(drop.positionMs in 10_000L..40_000L)
        assertEquals(1, link.stopped, "the receiver is told to go")
        assertEquals(drop.positionMs * 1000, engine.positionUs(), "the player stays ready on the held place behind the question")
        assertTrue(log.any { it.startsWith("SOUND: drop") && "stalled over 10 s" in it })
    }

    @Test fun `a lost connection, a stopped receiver and a taken speaker are drops with their own reason`() {
        for ((loss, reason) in listOf(
            LinkLoss("the device closed the connection", false) to DropReason.LOST,
            LinkLoss("the app ended", true) to DropReason.RECEIVER_STOPPED,
            LinkLoss("replaced by another app", true) to DropReason.SPEAKER_TAKEN,
        )) {
            events.clear(); link.loss = null
            val e = SpeakerSoundEngine(scope, link, "Stue", { now }, { 0 }, { log += it }, { events += it }, timing)
            e.start("u", 10_000L, "s", true)
            link.loss = loss
            assertEquals(false, e.tick())
            assertEquals(reason, events.filterIsInstance<SoundEvent.Dropped>().single().reason)
        }
    }

    @Test fun `no pong within 3 s of the LOAD is an old receiver and the TV's own sound`() {
        start()
        now += 2_900; assertTrue(engine.tick())
        now += 200
        assertEquals(false, engine.tick())
        assertEquals(SoundEvent.Unavailable(UnavailableReason.OLD_RECEIVER), events.filterIsInstance<SoundEvent.Unavailable>().single())
        assertEquals(1, link.stopped)
        assertTrue(log.any { "an old receiver" in it })
    }

    @Test fun `a speaker not PLAYING within 8 s is unavailable`() {
        start()
        repeat(3) { now += 10; pong() }
        now += 8_100
        assertEquals(false, engine.tick())
        assertEquals(SoundEvent.Unavailable(UnavailableReason.NOT_PLAYING), events.filterIsInstance<SoundEvent.Unavailable>().single())
    }

    @Test fun `a receiver that cannot be launched is unavailable`() {
        link.openAnswer = false
        start()
        assertEquals(SoundEvent.Unavailable(UnavailableReason.COULD_NOT_CONNECT), events.single())
        assertEquals(0, link.loads)
    }

    // ── DEB-10906 (FR-22): a launch that fails is tried once more ──

    @Test fun `a launch that fails once and opens the second time starts the sound`() {
        var tries = 0
        val flaky = object : SoundLink by link { override suspend fun open() = ++tries >= 2 }
        val e = SpeakerSoundEngine(scope, flaky, "Stue", { now }, { delay }, { log += it }, { events += it }, timing)
        e.start("http://x/sound.m3u8", 10_000L, "s1")
        assertEquals(2, tries)
        assertEquals(1, link.loads, "the LOAD goes out after the second try")
        assertTrue(events.none { it is SoundEvent.Unavailable })
        assertTrue(log.any { "launch on Stue did not open (try 1" in it } && log.any { "launch on Stue (try 2)" in it }, "both tries are logged: $log")
    }

    @Test fun `a launch that fails twice is the receiver that could not be launched`() {
        var tries = 0
        val dead = object : SoundLink by link { override suspend fun open(): Boolean { tries++; return false } }
        val e = SpeakerSoundEngine(scope, dead, "Stue", { now }, { delay }, { log += it }, { events += it }, timing)
        e.start("http://x/sound.m3u8", 10_000L, "s1")
        assertEquals(2, tries, "one more try, not a loop")
        assertEquals(SoundEvent.Unavailable(UnavailableReason.COULD_NOT_CONNECT), events.single())
        assertEquals(0, link.loads)
    }

    // ── DEB-10906 (FR-21): how far a start got ──

    @Test fun `the steps a start reached are named, in ms from the launch`() {
        start()
        assertEquals("load", engine.steps().step, "the LOAD went out at the launch's own moment")
        now += 40; pong()
        now += 600; pos(SyncState.PLAYING)
        val before = engine.steps()
        assertEquals("playing", before.step)
        assertEquals(40L, before.pongMs)
        assertEquals(640L, before.playingMs)
        assertNull(before.lockMs)
        lock()
        val after = engine.steps()
        assertEquals("lock", after.step)
        assertEquals(40L, after.pongMs, "the first pong stays the pong")
        assertNotNull(after.lockMs)
    }

    @Test fun `a start that never got to its LOAD is at the launch`() {
        link.openAnswer = false
        start()
        assertEquals("launch", engine.steps().step)
        assertNull(engine.steps().loadMs)
    }

    @Test fun `a launch that never answers is unavailable inside the launch bound, not a hang`() {
        val hung = object : SoundLink by link { override suspend fun open(): Boolean { kotlinx.coroutines.awaitCancellation() } }
        val e = SpeakerSoundEngine(scope, hung, "Stue", { now }, { delay }, { log += it }, { events += it }, SoundTiming(openMs = 50L, tickMs = 1_000_000L))
        e.start("http://x/sound.m3u8", 10_000L, "s1")
        val until = System.currentTimeMillis() + 5_000
        while (events.isEmpty() && System.currentTimeMillis() < until) Thread.sleep(10)
        assertEquals(SoundEvent.Unavailable(UnavailableReason.COULD_NOT_CONNECT), events.singleOrNull())
        assertEquals(0, link.loads)
        assertTrue(log.any { it.contains("not available") }, "the fallback is logged (FR-13): $log")
    }

    // ── DEB-10445 (FR-6, am. 2026-12-24): the sound starts in the film's play state as it is at the LOAD ──

    /** [link], with a connection that opens when the test says. */
    private fun opening(opened: kotlinx.coroutines.CompletableDeferred<Boolean>) = object : SoundLink by link { override suspend fun open() = opened.await() }
    /** What the speaker was told of the transport (the clock's pings aside). */
    private fun transport() = link.kinds().filterNot { it is SyncMessage.Ping }

    @Test fun `a sound started under a paused film is paused after its LOAD, at the film's place`() {
        engine.start("http://x/sound.m3u8", 120_385L, "s1", playing = false)
        assertEquals(1, link.loads)
        assertEquals(listOf<SyncMessage>(SyncMessage.Pause), transport(), "a LOAD plays by itself: the pause follows it")
        assertEquals(120_385L, engine.positionMs(), "the picture's clock holds where the film is")
        engine.play()
        assertEquals(SyncMessage.Play, transport().last())
    }

    @Test fun `a play made while the speaker's connection opens is not undone by the start's own pause`() {
        val opened = kotlinx.coroutines.CompletableDeferred<Boolean>()
        val e = SpeakerSoundEngine(scope, opening(opened), "Stue", { now }, { delay }, { log += it }, { events += it }, timing)
        e.start("http://x/sound.m3u8", 120_385L, "s1", playing = false)
        e.play()
        link.sent.clear()
        opened.complete(true)
        assertEquals(1, link.loads)
        assertTrue(SyncMessage.Pause !in transport(), "the film plays: nothing pauses the speaker after its LOAD (${transport()})")
    }

    @Test fun `a pause made while the speaker's connection opens reaches the speaker after its LOAD`() {
        val opened = kotlinx.coroutines.CompletableDeferred<Boolean>()
        val e = SpeakerSoundEngine(scope, opening(opened), "Stue", { now }, { delay }, { log += it }, { events += it }, timing)
        e.start("http://x/sound.m3u8", 120_385L, "s1", playing = true)
        e.pause()
        link.sent.clear()
        opened.complete(true)
        assertEquals(1, link.loads)
        assertEquals(listOf<SyncMessage>(SyncMessage.Pause), transport(), "a pause sent before the LOAD is lost to it")
    }

    // ── DEB-10541 (FR-2, am. 2026-12-24): a sound that waits under a pause has its 8 s from the play ──

    private fun unavailable() = events.filterIsInstance<SoundEvent.Unavailable>()

    /** The engine's own look every 100 ms for [ms], as its loop makes it, the receiver [answering] its pings; false once the engine has ended. */
    private fun ticks(ms: Int, answering: Boolean = true): Boolean {
        repeat(ms / 100) { now += 100; if (!engine.tick()) return false; if (answering) pong() }
        return true
    }

    @Test fun `a sound started under a pause is not given up on at the play, however long the pause was`() {
        for (pauseMs in listOf(15_000, 30_000, 60_000)) {
            events.clear(); log.clear()
            start(playing = false)
            repeat(3) { now += 10; pong() }
            assertTrue(ticks(pauseMs), "nothing is watched for while the film is paused")
            engine.play()
            val played = now
            assertTrue(ticks(100), "the first look after a play ${pauseMs / 1000} s after the launch: $log")
            now += 35; pos()
            assertTrue(log.last().endsWith(" ms after play") && " ${(now - played).toLong()} ms after " in log.last(), "the line counts from the play: ${log.last()}")
            repeat(8) { now += 200; pos(); assertTrue(engine.tick()) }
            assertNotNull(engine.positionUs(), "locked after a ${pauseMs / 1000} s pause")
            assertEquals(1, events.count { it is SoundEvent.Locked })
            assertEquals(emptyList(), unavailable())
            assertEquals(0, link.stopped, "the receiver is not told to go")
            engine.detach()
        }
    }

    @Test fun `a pause made before the first lock does not use up the speaker's 8 s either`() {
        start()
        repeat(3) { now += 10; pong() }
        now += 500; pos()                       // PLAYING, and the viewer pauses before the fit
        engine.pause()
        assertTrue(ticks(30_000))
        engine.play()
        assertTrue(ticks(100), log.takeLast(2).toString())
        repeat(8) { now += 200; pos(); assertTrue(engine.tick()) }
        assertNotNull(engine.positionUs())
        assertEquals(emptyList(), unavailable())
    }

    @Test fun `after the play a speaker that is not PLAYING within 8 s is unavailable`() {
        start(playing = false)
        repeat(3) { now += 10; pong() }
        assertTrue(ticks(30_000))
        engine.play()
        assertTrue(ticks(8_000), "8 s from the play, not from the launch")
        assertEquals(false, ticks(100))
        assertEquals(listOf(SoundEvent.Unavailable(UnavailableReason.NOT_PLAYING)), unavailable())
        assertEquals(1, link.stopped)
    }

    @Test fun `after the play a speaker that is PLAYING and has no lock in 12 s is unavailable`() {
        start(playing = false)
        assertTrue(ticks(30_000))
        engine.play()
        now += 35; pos()                        // PLAYING, and then no report more: one is not a fit
        assertTrue(ticks(11_900))
        assertEquals(false, ticks(100))
        assertEquals(listOf(SoundEvent.Unavailable(UnavailableReason.NO_LOCK)), unavailable())   // DEB-10906 (FR-20): its own cause
    }

    @Test fun `a PLAYING the speaker reported before the pause does not stand in for one after the play`() {
        start(playing = false)
        repeat(3) { now += 10; pong() }
        now += 100; pos()                       // a LOAD plays by itself: the speaker played for a moment before the start's pause reached it
        now += 100; pos(SyncState.PAUSED)
        assertTrue(ticks(30_000))
        engine.play()
        assertTrue(ticks(8_000))
        assertEquals(false, ticks(100), "8 s with no PLAYING after the play, not the 12 s of a speaker that is playing")
        assertEquals(listOf(SoundEvent.Unavailable(UnavailableReason.NOT_PLAYING)), unavailable())
    }

    @Test fun `a receiver that never answered ping under a pause is an old receiver at the play`() {
        start(playing = false)
        assertTrue(ticks(30_000, answering = false), "paused: the film has no sound to miss yet")
        engine.play()
        assertEquals(false, ticks(100, answering = false))
        assertEquals(listOf(SoundEvent.Unavailable(UnavailableReason.OLD_RECEIVER)), unavailable())
    }

    // ── DEB-10590 (FR-6, am. 2026-12-24): a speaker does not play under the film's pause ──

    private fun holds() = log.filter { "plays under the pause" in it }

    @Test fun `a speaker that plays on under a paused start is paused again and put back at the film's place`() {
        delay = 120
        start(playing = false, startMs = 786_000L)
        repeat(3) { now += 10; pong() }
        link.sent.clear()
        now += 800; pos(filmSec = 786.0)        // the LOAD played by itself
        now += 200; pos(filmSec = 786.2)
        now += 200; pos(filmSec = 786.4)
        assertEquals(emptyList(), transport(), "under half a second of PLAYING is not answered")
        now += 200; pos(filmSec = 786.6)
        assertEquals(listOf(SyncMessage.Pause, SyncMessage.Seek(786.12)), transport(), "paused again, and back where the picture is (its place plus the delay)")
        assertEquals(listOf("SOUND: Stue plays under the pause, at 786600 ms; paused again and put back at 786120 ms"), holds())
        assertEquals(786_000L, engine.positionMs(), "the picture did not move")
        now += 50; pos(SyncState.PAUSED, 786.12)
        assertTrue(ticks(30_000))
        assertEquals(2, transport().size, "a speaker that stays paused is asked nothing more")
        engine.play()
        repeat(8) { now += 200; pos(filmSec = 786.12 + 0.2 * (it + 1)) }
        val at = assertNotNull(engine.positionMs())
        assertTrue(at in 787_500L..787_700L, "the film goes on from its pause, 1.6 s of play later: $at")
    }

    @Test fun `a moment of PLAYING under a pause is left alone, and two moments are not one`() {
        start(playing = false)
        repeat(3) { now += 10; pong() }
        link.sent.clear()
        repeat(2) {
            now += 900; pos()                   // a LOAD may play for a moment before its pause takes
            now += 400; pos()
            now += 50; pos(SyncState.PAUSED)
        }
        assertEquals(emptyList(), transport())
        assertEquals(emptyList(), holds())
    }

    @Test fun `reports made before the viewer's pause reached the speaker are not answered`() {
        start(); lock()
        engine.pause()
        val paused = now
        link.sent.clear()
        now += 100; pos()
        now += 300; pos()                       // 400 ms after the pause: still on its way
        // Made 50 ms before the pause and 700 ms on the way: its `rx` says when, not its arrival.
        now += 300; link.sink!!(SyncMessage.Pos(0, 10.0 + paused / 1000.0, paused - 50 + 1000, SyncState.PLAYING).encode())
        now += 10; pos(SyncState.PAUSED)
        assertEquals(emptyList(), transport())
        assertEquals(emptyList(), holds())
    }

    @Test fun `a speaker started elsewhere under a pause is held at the pause's place for as long as it plays`() {
        delay = 120
        start(); lock()
        val at = engine.positionMs()!!
        engine.pause()
        assertTrue(ticks(30_000))   // the pause never reaches it (no PAUSED report): a speaker that took it and plays is FR-24's, below
        link.sent.clear()
        val back = SyncMessage.Seek((at + 120) / 1000.0)
        repeat(3) { now += 200; pos() }         // 400 ms of PLAYING from its first report
        assertEquals(emptyList(), transport())
        now += 200; pos()
        assertEquals(listOf(SyncMessage.Pause, back), transport())
        repeat(2) { now += 200; pos() }         // it plays on: the half second counts again, from the ask
        assertEquals(2, transport().size)
        now += 200; pos()
        assertEquals(listOf(SyncMessage.Pause, back, SyncMessage.Pause, back), transport(), "asked again, at the same place")
        assertEquals(at, engine.positionMs(), "the picture holds its pause throughout")
        now += 50; pos(SyncState.PAUSED, (at + 120) / 1000.0)
        engine.play()
        repeat(8) { now += 200; pos(filmSec = (at + 120) / 1000.0 + 0.2 * (it + 1)) }
        val after = assertNotNull(engine.positionMs())
        assertTrue(after in at + 1_500..at + 1_700, "the film goes on from its pause ($at): $after")
        assertEquals(2, holds().size)
    }

    // ── DEB-11351 (FR-24, am. 2026-12-28): a pause or a play made on the speaker is the film's ──

    private fun elsewhere() = events.filter { it is SoundEvent.PausedElsewhere || it is SoundEvent.PlayedElsewhere }

    @Test fun `a locked sound whose speaker is paused from outside pauses the film at its place less the delay, after 500 ms`() {
        delay = 120
        start(); lock()
        assertTrue(ticks(1_000))
        link.sent.clear()
        now += 100; pos(SyncState.PAUSED, 15.0)
        assertTrue(ticks(400))
        assertEquals(emptyList(), elsewhere(), "under 500 ms of PAUSED is not yet a pause")
        assertTrue(ticks(200))
        assertEquals(listOf<SoundEvent>(SoundEvent.PausedElsewhere(14_880L)), elsewhere())
        assertEquals(listOf("SOUND: Stue paused elsewhere at 15000 ms; the film pauses at 14880 ms"), log.filter { "paused elsewhere" in it })
        assertEquals(14_880L, engine.positionMs(), "the picture holds the speaker's place, with no ring")
        assertEquals(emptyList(), transport(), "the speaker is never steered")
        assertTrue(ticks(5_000))
        assertEquals(1, elsewhere().size, "once")
    }

    @Test fun `a PAUSED that FINISHED follows inside 500 ms is the stream's end, not a pause`() {
        start(); lock()
        now += 100; pos(SyncState.PAUSED, 15.0)
        assertTrue(ticks(300))
        now += 30; pos(SyncState.FINISHED, 0.0)
        assertTrue(ticks(2_000))
        assertEquals(emptyList(), elsewhere())
        assertEquals(1, events.count { it == SoundEvent.Finished })
    }

    @Test fun `a PAUSED before the speaker's first PLAYING of a start is the LOAD's own and gives nothing`() {
        start()
        repeat(3) { now += 10; pong() }
        now += 100; pos(SyncState.PAUSED, 10.0)
        assertTrue(ticks(2_000))
        assertEquals(emptyList(), elsewhere())
    }

    @Test fun `a PAUSED that PLAYING answers inside 500 ms is nothing`() {
        start(); lock()
        now += 100; pos(SyncState.PAUSED, 15.0)
        assertTrue(ticks(300))
        pos(SyncState.PLAYING, 15.3)
        assertTrue(ticks(2_000))
        assertEquals(emptyList(), elsewhere())
    }

    @Test fun `a PLAYING after a pause made elsewhere plays the film after 500 ms, and the lock is taken again`() {
        delay = 120
        start(); lock()
        now += 100; pos(SyncState.PAUSED, 15.0)
        assertTrue(ticks(600))
        assertEquals(1, elsewhere().size)
        link.sent.clear()
        repeat(2) { now += 200; pos(SyncState.PAUSED, 15.0) }
        assertEquals(1, elsewhere().size, "still paused")
        repeat(3) { now += 200; pos(filmSec = 15.0 + 0.2 * (it + 1)) }
        assertEquals(1, elsewhere().size, "400 ms of PLAYING is not yet a play")
        now += 200; pos(filmSec = 15.8)
        assertEquals(SoundEvent.PlayedElsewhere(15_680L), elsewhere().last())
        assertEquals(listOf("SOUND: Stue played elsewhere at 15800 ms; the film plays from 15680 ms"), log.filter { "played elsewhere" in it })
        assertNull(engine.positionUs(), "no lock yet: the picture waits for it, as after a play")
        repeat(8) { now += 200; pos(filmSec = 15.8 + 0.2 * (it + 1)) }
        assertNotNull(engine.positionUs())
        assertEquals(emptyList(), transport(), "the speaker is never steered")
        assertEquals(2, elsewhere().size)
    }

    @Test fun `a PLAYING after a TV pause that the speaker took plays the film`() {
        start(); lock()
        engine.pause()
        link.sent.clear()
        now += 100; pos(SyncState.PAUSED, 12.0)
        assertTrue(ticks(2_000))
        assertEquals(emptyList(), elsewhere(), "the TV asked for this pause")
        repeat(3) { now += 200; pos(filmSec = 12.0 + 0.2 * (it + 1)) }
        assertEquals(emptyList(), elsewhere())
        now += 200; pos(filmSec = 12.8)
        assertEquals(1, events.count { it is SoundEvent.PlayedElsewhere })
        assertEquals(emptyList(), transport(), "not paused again, not put back")
    }

    @Test fun `a PLAYING under a pause the speaker never took is still paused again and put back`() {
        start(); lock()
        engine.pause()
        link.sent.clear()
        repeat(4) { now += 200; pos(filmSec = 12.0 + 0.2 * it) }      // no PAUSED ever: the pause did not reach it
        assertEquals(listOf(SyncMessage.Pause, SyncMessage.Seek(engine.positionMs()!! / 1000.0 + delay / 1000.0)), transport())
        assertEquals(emptyList(), elsewhere())
    }

    @Test fun `with no clock matched yet a report's arrival is its time`() {
        start(playing = false)
        link.sent.clear()
        now += 900; pos()
        now += 400; pos()
        assertEquals(emptyList(), transport())
        now += 100; pos()
        assertEquals(listOf(SyncMessage.Pause, SyncMessage.Seek(10.0)), transport())
    }

    @Test fun `pause holds the picture's place and play locks again from fresh reports`() {
        start(); lock()
        val at = engine.positionMs()!!
        engine.pause()
        assertEquals(at * 1000, engine.positionUs(), "ready and held while paused: no buffering behind a pause")
        assertTrue(link.kinds().contains(SyncMessage.Pause))
        now += 5_000
        assertEquals(at * 1000, engine.positionUs())
        engine.play()
        assertTrue(link.kinds().contains(SyncMessage.Play))
        assertNull(engine.positionUs(), "after a play the picture waits for the lock, as at a start")
        repeat(8) { now += 200; pos(filmSec = at / 1000.0 + 0.2 * (it + 1)) }
        assertNotNull(engine.positionUs())
    }

    @Test fun `a seek sends the position and holds the picture until the speaker has locked there`() {
        start(); lock()
        engine.seek(60_000)
        val seek = link.kinds().filterIsInstance<SyncMessage.Seek>().single()
        assertEquals(60.0, seek.pos)
        assertNull(engine.positionUs())
        now += 200; pos(SyncState.SEEKED, 60.0)
        repeat(8) { now += 200; pos(filmSec = 60.0 + 0.2 * (it + 1)) }
        val at = assertNotNull(engine.positionMs())
        assertTrue(at in 61_000L..62_000L, "locked at the seek's place: $at")
    }

    @Test fun `the pings run every 200 ms until locked and once a second after`() {
        start()
        val before = link.kinds().count { it is SyncMessage.Ping }
        repeat(5) { now += 200; engine.tick() }
        assertEquals(before + 5, link.kinds().count { it is SyncMessage.Ping }, "one a tick while locking")
        lock()
        val locked = link.kinds().count { it is SyncMessage.Ping }
        repeat(4) { now += 200; engine.tick() }
        assertTrue(link.kinds().count { it is SyncMessage.Ping } - locked <= 1, "at most one in 800 ms once locked")
    }

    @Test fun `pings that stop for 30 s end the lock and FR-7 applies`() {
        start(); lock()
        now += 31_000
        assertEquals(false, engine.tick())
        assertEquals(DropReason.PINGS_STOPPED, events.filterIsInstance<SoundEvent.Dropped>().single().reason)
    }

    @Test fun `stop tells the receiver to stop and close, and every step is a SOUND log line`() {
        start(); lock()
        engine.stop("the film ended")
        assertTrue(link.kinds().contains(SyncMessage.Stop))
        assertEquals(1, link.stopped)
        assertNull(engine.positionUs())
        val lines = log.filter { it.startsWith("SOUND: ") }
        assertTrue(lines.any { it.startsWith("SOUND: launch on Stue") })
        assertTrue(lines.any { it.startsWith("SOUND: LOAD sent") })
        assertTrue(lines.any { it.startsWith("SOUND: PLAYING") })
        assertTrue(lines.any { it.startsWith("SOUND: lock on Stue") && "RTT p50" in it && "p95" in it && "offset" in it && "rate" in it && "delay" in it })
        assertTrue(lines.any { it.startsWith("SOUND: stop Stue") })
    }

    @Test fun `the volume moves five percent a press from the speaker's own level, mute is the speaker's`() {
        link.level = 0.5
        assertEquals(0.55, engine.stepVolume(true), 1e-9)
        assertEquals(0.5, engine.stepVolume(false), 1e-9)
        repeat(30) { engine.stepVolume(true) }
        assertEquals(1.0, link.volumes.last(), 1e-9)
        assertTrue(engine.toggleMute())
        assertEquals(listOf(true), link.muteCalls)
        engine.stepVolume(false)   // a level key unmutes
        assertEquals(listOf(true, false), link.muteCalls)
    }

    @Test fun `a key steps from the level the speaker is at now, not from the one this TV last asked for (DEB-10446, FR-8)`() {
        start(); lock()
        link.level = 0.30
        assertEquals(0.35, engine.stepVolume(true), 1e-9)
        link.level = 0.35                      // the speaker reports the step
        now += 100; engine.tick()
        link.level = 0.05                      // a second sender turns it down, inside the 2 s the TV's own ask could stand in for
        now += 300
        assertEquals(0.10, engine.stepVolume(true), 1e-9, "5 % and one up is 10 %, not 35 % and one up")
        assertEquals(10, engine.volumePercent(), "the readout's number is that level")
        assertTrue(log.any { it == "SOUND: volume 10% on Stue (the speaker was at 5%)" }, log.takeLast(3).toString())

        // The speaker never reported the 10 % (a speaker that rounds to its own steps): after 2 s its report is the level, whatever it says.
        link.level = 0.62
        now += timing.volumeEchoMs
        assertEquals(0.55, engine.stepVolume(false), 1e-9)
    }

    @Test fun `a held key counts every step while the speaker's answers are on their way (DEB-10446, FR-8)`() {
        start(); lock()
        events.removeAll { it == SoundEvent.VolumeChanged }   // the first look's seed (DEB-10544): the host is told the speaker's level once
        link.level = 0.30
        assertEquals(0.35, engine.stepVolume(true), 1e-9)
        now += 50
        assertEquals(0.40, engine.stepVolume(true), 1e-9, "the speaker still says 30 %: the step is from the 35 % just asked for")
        link.level = 0.35                      // the first step's report lands between two repeats
        now += 50; engine.tick()
        assertEquals(0.45, engine.stepVolume(true), 1e-9)
        assertEquals(45, engine.volumePercent())
        assertEquals(listOf(0.35, 0.40, 0.45), link.volumes)
        assertTrue(events.none { it == SoundEvent.VolumeChanged } && log.none { "changed elsewhere" in it }, "the TV's own steps are not a change made elsewhere")
    }

    @Test fun `the mute key flips the speaker's own flag, and a level key unmutes a speaker muted elsewhere (DEB-10446, FR-8)`() {
        start(); lock()
        link.muted = true                      // muted from another app
        assertTrue(engine.isMuted())
        assertEquals(false, engine.toggleMute(), "one press unmutes: the flag is the speaker's, not this TV's own")
        assertEquals(listOf(false), link.muteCalls)
        link.muted = false
        now += 100; engine.tick()
        link.muted = true
        now += 100
        engine.stepVolume(true)
        assertEquals(listOf(false, false), link.muteCalls, "a level key unmutes")
    }

    @Test fun `a level changed elsewhere is told to the host once, a key of this TV's is not (DEB-10446, FR-8)`() {
        start(); lock()
        link.level = 0.35; link.muted = false
        now += 100; engine.tick()
        events.clear()
        now += 100; engine.tick()
        assertTrue(events.isEmpty(), "nothing moved")
        engine.stepVolume(true)
        link.level = 0.40
        now += 100; engine.tick()
        assertTrue(events.isEmpty(), "the TV's own key: the host already showed it")
        link.level = 0.05
        now += 100; engine.tick()
        now += 100; engine.tick()
        assertEquals(listOf<SoundEvent>(SoundEvent.VolumeChanged), events)
        assertEquals(5, engine.volumePercent())
        assertTrue(log.any { it == "SOUND: Stue is at 5% (changed elsewhere)" }, log.takeLast(3).toString())
        link.muted = true
        now += 100; engine.tick()
        assertEquals(2, events.size)
        assertTrue(log.any { it == "SOUND: Stue is at 5%, muted (changed elsewhere)" })
    }

    @Test fun `a sound that waits under a pause follows a level set elsewhere with no lock (DEB-10544, FR-8)`() {
        start(playing = false)                 // re-started under a pause: it never locks until the viewer plays
        link.level = 0.10
        now += 1_000; engine.tick()
        events.clear(); log.clear()
        now += 30_000
        link.level = 0.30                      // a second sender sets it 30 s into the pause
        engine.tick()
        assertEquals(listOf<SoundEvent>(SoundEvent.VolumeChanged), events)
        assertEquals(30, engine.volumePercent())
        assertEquals(listOf("SOUND: Stue is at 30% (changed elsewhere)"), log.filter { "changed elsewhere" in it })
        now += 1_000; engine.tick()
        assertEquals(1, events.size, "once per change")
    }

    @Test fun `a sound paused after its lock follows a level set elsewhere (DEB-10544, FR-8)`() {
        start(); lock()
        now += 100; engine.tick()
        engine.pause()
        events.clear()
        link.level = 0.40
        now += 5_000; engine.tick()
        assertEquals(listOf<SoundEvent>(SoundEvent.VolumeChanged), events)
        assertTrue(log.any { it == "SOUND: Stue is at 40% (changed elsewhere)" })
    }

    @Test fun `a link that has reported no level is not looked at, and 0 percent is not a level (DEB-10544, FR-8)`() {
        link.level = null
        start(playing = false)
        now += 1_000; engine.tick()
        assertTrue(events.none { it == SoundEvent.VolumeChanged } && log.none { "changed elsewhere" in it })
        link.level = 0.30                      // the first report is the level the TV starts from, not a change from 0 %
        now += 1_000; engine.tick()
        assertTrue(log.none { "changed elsewhere" in it }, log.toString())
        link.level = 0.35
        now += 1_000; engine.tick()
        assertTrue(log.any { it == "SOUND: Stue is at 35% (changed elsewhere)" })
    }

    @Test fun `a film that finished lets the player play out`() {
        start(); lock()
        now += 200; pos(SyncState.FINISHED)
        assertTrue(engine.isFinished)
        assertEquals(1, events.count { it == SoundEvent.Finished })
    }

    // ── FR-19: the end gap ──

    /**
     * [reports] more of them, then a stream that ends 70 ms after the last: one report stands at its end, and the end is told 180 ms after
     * the position got there — as a speaker tells it, by a PAUSED report at the end and FINISHED at 0, 30 ms later.
     */
    private fun playToTheEnd(reports: Int = 12, sink: (String) -> Unit = link.sink!!, from: () -> Double = { 10.0 + now / 1000.0 }) {
        repeat(reports) { now += 200; sink(SyncMessage.Pos(0, from(), now + 1000, SyncState.PLAYING).encode()) }
        now += 70
        val end = from()
        now += 130; sink(SyncMessage.Pos(0, end, now + 1000, SyncState.PLAYING).encode())
        now += 50; sink(SyncMessage.Pos(0, end, now + 1000, SyncState.PAUSED).encode())
        now += 30; sink(SyncMessage.Pos(0, 0.0, now + 1000, SyncState.FINISHED).encode())
    }

    private fun endGapLines() = log.filter { it.startsWith("SOUND: end gap") }

    @Test fun `a stream that plays to its end while locked logs the end gap, with the speaker's model`() {
        start(); lock()
        playToTheEnd()
        // lock() ends at 1630; twelve reports to 4030; the stream ends at 14.1 s, which the position reaches at the TV's 4100, the receiver's 5100.
        assertEquals(
            listOf(
                "SOUND: end gap 180.0 ms on Stue (Google Home): end told at 5280.0 ms, position at its end at 5100.0 ms, held at 14100.0 ms; " +
                    "held is the stream's end from the end's pause, FINISHED 30.0 ms later; reports standing still: 1, at 14100.0 ms",
            ),
            endGapLines(),
        )
        assertTrue(engine.isFinished)
    }

    @Test fun `every FINISHED logs the speaker's last 8 reports - after the finished line and before the gap's`() {
        start(); lock()
        playToTheEnd()
        // The reports' times are against FINISHED's own: the standing report 80 ms before it, the end's pause 30 ms.
        assertEquals(
            listOf(
                "SOUND: Stue finished at 0 ms",
                "SOUND: end reports on Stue: PLAYING 13230.0 ms at -1080.0 ms, PLAYING 13430.0 ms at -880.0 ms, PLAYING 13630.0 ms at -680.0 ms, " +
                    "PLAYING 13830.0 ms at -480.0 ms, PLAYING 14030.0 ms at -280.0 ms, PLAYING 14100.0 ms at -80.0 ms, PAUSED 14100.0 ms at -30.0 ms, " +
                    "FINISHED 0.0 ms at 0.0 ms",
            ),
            log.takeLast(3).take(2),
        )
        assertEquals(endGapLines().single(), log.last())
    }

    @Test fun `a FINISHED with no pause before it is a stop - its reports are logged and the line says why there is no gap`() {
        start(); lock()
        repeat(12) { now += 200; pos() }
        now += 150; pos(SyncState.FINISHED, 0.0)
        assertEquals(emptyList(), endGapLines())
        assertEquals("SOUND: no end gap on Stue (Google Home): no pause before FINISHED, as a stop has it (the last report was PLAYING, 150 ms before)", log.last())
        assertTrue(log[log.size - 2].startsWith("SOUND: end reports on Stue: PLAYING ") && log[log.size - 2].endsWith(", PLAYING 14030.0 ms at -150.0 ms, FINISHED 0.0 ms at 0.0 ms"), log[log.size - 2])
        assertEquals("SOUND: Stue finished at 0 ms", log[log.size - 3])
    }

    @Test fun `a pause the speaker made that was not the end's leaves no gap - and a locked play never says no lock`() {
        start(); lock()
        repeat(12) { now += 200; pos() }
        // Someone else paused the speaker, and it was stopped 800 ms later.
        now += 100; pos(SyncState.PAUSED)
        now += 800; pos(SyncState.FINISHED, 0.0)
        assertEquals(emptyList(), endGapLines())
        assertEquals("SOUND: no end gap on Stue (Google Home): a pause 800 ms before FINISHED, more than 500: not the stream's end", log.last())
        assertTrue(log.none { "no lock at the stream's end" in it })
    }

    @Test fun `a speaker with no model in its record is an unknown model in the line`() {
        val lines = mutableListOf<String>()
        val other = FakeLink()
        val e = SpeakerSoundEngine(scope, other, "Stue", { now }, { delay }, { lines += it }, {}, timing)
        e.start("http://x/sound.m3u8", 10_000L, "s1", true)
        repeat(3) { now += 10; val t1 = now - 10; other.sink!!(SyncMessage.Pong(0, t1, t1 + 5 + 1000, t1 + 5.1 + 1000).encode()) }
        playToTheEnd(reports = 20, sink = other.sink!!)
        assertTrue(lines.single { it.startsWith("SOUND: end gap") }.startsWith("SOUND: end gap 180.0 ms on Stue (unknown model): "), lines.last())
    }

    @Test fun `there is no end gap line after a stop`() {
        start(); lock()
        val sink = link.sink!!
        repeat(12) { now += 200; pos() }
        engine.stop("the viewer left")
        playToTheEnd(reports = 0, sink = sink)
        assertEquals(emptyList(), endGapLines(), "a stop")
        assertTrue(log.none { it.startsWith("SOUND: no end gap") })
    }

    @Test fun `there is no end gap line after a drop`() {
        start(); lock()
        val sink = link.sink!!
        repeat(12) { now += 200; pos() }
        link.loss = LinkLoss("the device closed the connection", false)
        assertEquals(false, engine.tick())
        assertTrue(events.any { it is SoundEvent.Dropped })
        playToTheEnd(reports = 0, sink = sink)
        assertEquals(emptyList(), endGapLines())
    }

    @Test fun `a seek in the stream's last 2 s leaves no end gap line, and one before that does not matter`() {
        for ((reports, reads) in listOf(7 to false, 15 to true)) {
            log.clear()
            start(); lock()
            repeat(12) { now += 200; pos() }
            engine.seek(60_000)
            now += 300; pos(SyncState.SEEKED, 60.0)
            val at = now
            // The lock is taken again on the eighth report after the seek, 1.4 s after the first of them.
            playToTheEnd(reports + 1, from = { 60.0 + (now - at) / 1000.0 })
            if (reads) assertTrue(endGapLines().single().startsWith("SOUND: end gap 180.0 ms on Stue (Google Home): "), endGapLines().toString())
            else {
                assertEquals(emptyList(), endGapLines(), "$reports reports after the seek")
                assertEquals(1, log.count { it == "SOUND: no end gap on Stue (Google Home): the speaker's reports ran unbroken for 1650 ms only: a seek 1880 ms before FINISHED" }, log.takeLast(3).toString())
            }
            engine.stop("next")
        }
    }

    @Test fun `with no lock there is no end gap line`() {
        start()
        // No pong was ever answered: the reports are there, and the clock has no offset to lock with.
        playToTheEnd(reports = 20)
        assertEquals(emptyList(), endGapLines())
        assertEquals(1, log.count { it == "SOUND: no end gap on Stue (Google Home): no lock at the stream's end" })
    }

    // ── FR-10: the receiver moves onto a group ──

    @Test fun `a link that closes inside a move is followed - the lock is held, the new link joins and nothing is a drop`() {
        start(); lock()
        engine.expectMove()
        link.loss = LinkLoss("the device closed the connection", true)
        assertEquals(false, engine.tick(), "this link's loop is done")
        assertEquals(1, events.count { it == SoundEvent.Moved })
        assertTrue(events.none { it is SoundEvent.Dropped })
        assertEquals(0, link.stopped, "the receiver moved alive: it is not told to stop")
        now += 3_000
        assertNotNull(engine.positionUs(), "the last lock is held while the TV looks for the group (FR-5)")
        val group = FakeLink()
        engine.follow(group)
        assertEquals(1, link.closed)
        assertNotNull(group.sink, "the reports now come from the group's receiver")
        assertTrue(group.kinds().any { it is SyncMessage.Ping }, "it pings at once on the new link")
        val t1 = now - 10
        group.sink!!(SyncMessage.Pong(0, t1, t1 + 5 + 1000, t1 + 5.1 + 1000).encode())
        repeat(3) { now += 1_000; group.sink!!(SyncMessage.Pos(0, 10.0 + now / 1000.0, now + 1000, SyncState.PLAYING).encode()) }
        val at = assertNotNull(engine.positionMs(), "re-locked with no pause")
        assertTrue(at in (10_000 + now - 20).toLong()..(10_000 + now + 20).toLong(), "still on the film's place: $at at tv $now")
        assertTrue(events.none { it is SoundEvent.Dropped })
        engine.stop("done")
        assertEquals(1, group.stopped, "a later stop reaches the receiver where it runs now")
    }

    @Test fun `a link that closes with no move expected is a drop as before, and so is one after the window`() {
        start(); lock()
        link.loss = LinkLoss("the device closed the connection", true)
        assertEquals(false, engine.tick())
        assertEquals(DropReason.RECEIVER_STOPPED, events.filterIsInstance<SoundEvent.Dropped>().single().reason)
    }

    @Test fun `a move that is not followed in time is a drop`() {
        start(); lock()
        engine.expectMove()
        now += 31_000
        link.loss = LinkLoss("the device closed the connection", false)
        assertEquals(false, engine.tick())
        assertTrue(events.none { it == SoundEvent.Moved }, "the window had closed")
        assertEquals(DropReason.LOST, events.filterIsInstance<SoundEvent.Dropped>().single().reason)
    }

    @Test fun `a group that cannot be joined is a drop at the place the speaker reached`() {
        start(); lock()
        engine.expectMove()
        link.loss = LinkLoss("closed", true)
        engine.tick()
        val group = FakeLink().apply { openAnswer = false }
        engine.follow(group)
        val drop = events.filterIsInstance<SoundEvent.Dropped>().single()
        assertEquals(DropReason.FOLLOW_FAILED, drop.reason)
        assertTrue(log.any { "could not follow the receiver onto the group" in it })
    }

    @Test fun `no record of the group in time is a drop through followFailed`() {
        start(); lock()
        engine.expectMove()
        link.loss = LinkLoss("closed", true)
        engine.tick()
        engine.followFailed("no group record on Stue")
        assertEquals(DropReason.FOLLOW_FAILED, events.filterIsInstance<SoundEvent.Dropped>().single().reason)
    }
}
