package dev.jellystructure.ravilo.ui.seams

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-4396 (DEB-4390, FR-1, FR-3) — the retry schedule, the "retry now" nudge, and the 60 s foreground rule. */
@OptIn(ExperimentalCoroutinesApi::class)
class ArtworkRetryTest {
    @Test fun `a 4xx other than 408 and 429 is a verdict, nothing else is`() {
        for (code in listOf(401, 403, 404, 410, 499)) assertTrue(isArtworkVerdict(code), "$code")
        for (code in listOf(408, 429, 500, 503)) assertFalse(isArtworkVerdict(code), "$code")
        assertFalse(isArtworkVerdict(null))
    }

    @Test fun `the wait is 1 2 4 8 16 seconds, then 30 for as long as the tile stays`() {
        assertEquals(listOf(1_000L, 2_000, 4_000, 8_000, 16_000, 30_000, 30_000, 30_000), (1..8).map(ArtworkRetry::delayMs))
    }

    @Test fun `a retry waits out its backoff when nothing nudges`() = runTest {
        val signal = MutableStateFlow(0)
        ArtworkRetry.waitForRetry(3, signal)
        assertEquals(4_000L, currentTime)
    }

    @Test fun `a nudge ends the wait at once`() = runTest {
        val signal = MutableStateFlow(0)
        var done = false
        launch { ArtworkRetry.waitForRetry(6, signal); done = true }
        testScheduler.advanceTimeBy(5_000)
        assertFalse(done)
        signal.value += 1
        testScheduler.runCurrent()
        assertTrue(done)
        assertEquals(5_000L, currentTime)
    }

    @Test fun `waking after 60 seconds or more evicts, a shorter nap does not`() {
        val gate = ForegroundEvictGate()
        gate.onBackground(1_000)
        assertFalse(gate.shouldEvict(60_999))
        gate.onBackground(100_000)
        assertTrue(gate.shouldEvict(160_000))
    }

    @Test fun `a foreground with no background before it never evicts, and a second one does not either`() {
        val gate = ForegroundEvictGate()
        assertFalse(gate.shouldEvict(500_000))
        gate.onBackground(0)
        gate.onBackground(50_000)   // the screen-off after the stop is the same stay
        assertTrue(gate.shouldEvict(120_000))
        assertFalse(gate.shouldEvict(300_000))
    }

    // ─── DEB-6761 (FR-1, 2026-12-01) — the wake window, the schedule restarting, no retries off screen ───────────────

    @Test fun `a failure inside the wake window is retried after 1 second whatever the count`() = runTest {
        val wake = ArtworkWake { currentTime }
        wake.setOnScreen(false); wake.setOnScreen(true, woke = true)
        ArtworkRetry.waitForRetry(5, MutableStateFlow(0), wake)
        assertEquals(1_000L, currentTime)
    }

    @Test fun `the window is 10 seconds, and a short nap does not open one`() = runTest {
        val wake = ArtworkWake { currentTime }
        wake.setOnScreen(false); wake.setOnScreen(true, woke = false)
        assertFalse(wake.inWindow())
        wake.setOnScreen(false); wake.setOnScreen(true, woke = true)
        advanceTimeBy(9_999); assertTrue(wake.inWindow())
        advanceTimeBy(1); assertFalse(wake.inWindow())
        ArtworkRetry.waitForRetry(3, MutableStateFlow(0), wake)
        assertEquals(10_000L + 4_000L, currentTime)
    }

    @Test fun `a failure inside the window is not counted, the first one after it waits 1 second then 2`() = runTest {
        val wake = ArtworkWake { currentTime }
        wake.setOnScreen(false); wake.setOnScreen(true, woke = true)
        var failures = 0
        repeat(3) { failures = ArtworkRetry.failuresAfter(failures, nudged = false, wake); advanceTimeBy(1_000) }
        assertEquals(0, failures)
        advanceTimeBy(7_000)
        failures = ArtworkRetry.failuresAfter(failures, nudged = false, wake)
        assertEquals(1, failures)
        assertEquals(1_000L, ArtworkRetry.waitMs(failures, wake))
        assertEquals(2, ArtworkRetry.failuresAfter(failures, nudged = false, wake))
    }

    @Test fun `a retry a nudge started, and that fails, starts the schedule again`() = runTest {
        val wake = ArtworkWake { currentTime }
        assertEquals(1, ArtworkRetry.failuresAfter(4, nudged = true, wake))
        assertEquals(5, ArtworkRetry.failuresAfter(4, nudged = false, wake))
    }

    @Test fun `the wait reports whether a nudge ended it`() = runTest {
        val wake = ArtworkWake { currentTime }
        val signal = MutableStateFlow(0)
        var nudged: Boolean? = null
        launch { nudged = ArtworkRetry.waitForRetry(1, signal, wake) }
        testScheduler.runCurrent(); signal.value += 1; testScheduler.runCurrent()
        assertEquals(true, nudged)
        assertFalse(ArtworkRetry.waitForRetry(1, signal, wake))
    }

    @Test fun `a wait that ends off screen is held until the app is back`() = runTest {
        val wake = ArtworkWake { currentTime }
        val signal = MutableStateFlow(0)
        wake.setOnScreen(false)
        var done = false
        val job = launch { ArtworkRetry.waitForRetry(1, signal, wake); done = true }
        testScheduler.advanceTimeBy(60_000); testScheduler.runCurrent()
        assertFalse(done, "no retry while the app is off screen")
        wake.setOnScreen(true, woke = true)
        testScheduler.runCurrent()
        assertTrue(done)
        assertEquals(60_000L, currentTime)
        job.cancel()
    }

    @Test fun `the log line says when the app came on screen`() = runTest {
        val wake = ArtworkWake { currentTime }
        advanceTimeBy(500)
        wake.setOnScreen(false); advanceTimeBy(5_000); wake.setOnScreen(true, woke = true); advanceTimeBy(1_700)
        assertEquals(1_700L, wake.sinceOnScreenMs())
    }

    @Test fun `a page retried inside the wake window tries every second and does not count, then waits 1 s, then 2`() = runTest {
        val wake = ArtworkWake { currentTime }
        wake.setOnScreen(false); wake.setOnScreen(true, woke = true)
        val at = mutableListOf<Long>()
        val retry = PageRetry(backgroundScope, isError = { true }, attempt = { at += currentTime; PageAttempt.RETRY }, signal = MutableStateFlow(0), wake = wake)
        retry.update(inStack = true, retryable = true)
        advanceTimeBy(13_001); runCurrent()
        assertEquals((1..10).map { it * 1_000L } + listOf(11_000L, 13_000L), at)
    }

    @Test fun `a page waiting while the app is off screen makes no attempt until it is back`() = runTest {
        val wake = ArtworkWake { currentTime }
        wake.setOnScreen(false)
        var attempts = 0
        val retry = PageRetry(backgroundScope, isError = { attempts == 0 }, attempt = { attempts++; PageAttempt.LOADED }, signal = MutableStateFlow(0), wake = wake)
        retry.update(inStack = true, retryable = true)
        advanceTimeBy(120_000); runCurrent()
        assertEquals(0, attempts)
        wake.setOnScreen(true, woke = true)
        runCurrent()
        assertEquals(1, attempts)
    }

    @Test fun `the log lines carry the class, status, attempt and window but no url`() {
        assertEquals("load failed: SocketTimeoutException status=- attempt=2 wake=open sinceOnScreen=1700ms",
            artworkFailureLine("SocketTimeoutException", null, 2, true, 1_700))
        assertEquals("load failed: HttpException status=503 attempt=1 wake=closed sinceOnScreen=40ms", artworkFailureLine("HttpException", 503, 1, false, 40))
        assertEquals("returned after 60 s or more: disk=1048576 B memory=0 B", artworkCacheLine(1_048_576, 0))
    }

    @Test fun `only the first report of a return changes the flag and opens the window`() = runTest {
        val wake = ArtworkWake { currentTime }
        wake.setOnScreen(false)
        assertTrue(wake.setOnScreen(true, woke = true))
        advanceTimeBy(4_000)
        assertFalse(wake.setOnScreen(true, woke = true), "a second composable reporting the same return changes nothing")
        advanceTimeBy(6_000)
        assertFalse(wake.inWindow(), "and does not open the window again")
    }
}
