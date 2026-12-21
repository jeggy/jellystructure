package dev.jellystructure.shared.tv

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-8494 (FR-18) — the sync line's numbers, from frames and reports whose truth the test knows. */
class SyncSelfCheckTest {
    /** A minute of 200 ms reports of a speaker at `tv + 5_000`, each [jitter] ms off at most. */
    private fun minute(check: SyncSelfCheck, run: Int, from: Double, jitter: Double, rnd: Random) {
        for (i in 0 until 300) { val tv = from + i * 200.0; check.report(run, tv, tv + 5_000.0 + (rnd.nextDouble() * 2 - 1) * jitter) }
    }

    @Test fun `the error is the signed median and the size that 95 percent and all of the frames are within`() {
        val check = SyncSelfCheck()
        // 100 frames: 1..95 ms early, then four that are 200 ms late and one that is 300.
        for (i in 1..95) check.frame(1, i.toDouble(), 0.0, -i.toDouble())
        repeat(4) { check.frame(1, 96.0 + it, 0.0, 200.0) }
        check.frame(1, 100.0, 0.0, 300.0)
        check.unlockedFrame()
        val s = check.take()
        assertEquals(100, s.frames)
        assertEquals(1, s.unlocked)
        assertEquals(-46.0, s.errorP50)
        assertEquals(95.0, s.errorP95)
        assertEquals(300.0, s.errorMax)
        assertEquals(0, s.judged, "no report, so nothing to judge the estimate by")
    }

    @Test fun `the hindsight error is the estimate used against a line through the whole minute's reports`() {
        val rnd = Random(4)
        val check = SyncSelfCheck()
        minute(check, 1, 0.0, 10.0, rnd)
        // The estimate was 3 ms ahead of the speaker for the first half of the minute and right for the second.
        for (i in 0 until 1_440) { val tv = i * 41.7; check.frame(1, tv, tv + 5_000.0 + if (i < 720) 3.0 else 0.0, 0.0) }
        val s = check.take()
        assertEquals(1_440, s.judged)
        assertTrue(abs(s.hindsightMax - 3.0) < 1.0, "max ${s.hindsightMax}")
        assertTrue(s.hindsightP50 > -1.0 && s.hindsightP50 < 4.0, "p50 ${s.hindsightP50}")
    }

    @Test fun `each unbroken run is judged by its own reports`() {
        val rnd = Random(5)
        val check = SyncSelfCheck()
        // A seek: run 1 plays around 5 s into the film, run 2 around 65 min.
        for (i in 0 until 100) { val tv = i * 200.0; check.report(1, tv, tv + 5_000.0 + (rnd.nextDouble() * 2 - 1) * 10) }
        for (i in 0 until 100) { val tv = 30_000.0 + i * 200.0; check.report(2, tv, tv + 3_900_000.0 + (rnd.nextDouble() * 2 - 1) * 10) }
        for (i in 0 until 400) { val tv = i * 50.0; check.frame(1, tv, tv + 5_000.0, 0.0) }
        for (i in 0 until 400) { val tv = 30_000.0 + i * 50.0; check.frame(2, tv, tv + 3_900_000.0, 0.0) }
        val s = check.take()
        assertEquals(800, s.judged)
        assertTrue(s.hindsightMax < 2.0, "max ${s.hindsightMax}")
    }

    @Test fun `a run with too few reports is not judged`() {
        val check = SyncSelfCheck()
        repeat(SyncSelfCheck.MIN_REPORTS - 1) { check.report(1, it * 200.0, it * 200.0) }
        repeat(10) { check.frame(1, it * 40.0, it * 40.0, 0.0) }
        val s = check.take()
        assertEquals(10, s.frames)
        assertEquals(0, s.judged)
    }

    @Test fun `a take starts a new stretch and keeps only the reports of the run it is told to`() {
        val check = SyncSelfCheck()
        // The lock's eight reports come before its first frame: the line at the lock keeps them for the frames after it.
        repeat(8) { check.report(7, it * 200.0, it * 200.0 + 4.0) }
        check.unlockedFrame()
        val atLock = check.take(keepRun = 7)
        assertEquals(0, atLock.frames)
        assertEquals(1, atLock.unlocked)
        assertTrue(check.isEmpty)
        repeat(10) { check.frame(7, 1_600.0 + it * 40.0, 1_600.0 + it * 40.0, 0.0) }
        val after = check.take()
        assertEquals(10, after.judged)
        assertEquals(-4.0, after.hindsightP50, 0.001)   // the estimate was 4 ms behind what the eight reports say
        repeat(10) { check.frame(7, 2_000.0 + it * 40.0, 0.0, 0.0) }
        assertEquals(0, check.take().judged, "the reports went with the stretch they were taken in")
    }

    @Test fun `a stretch longer than the frames kept still counts every frame`() {
        val check = SyncSelfCheck(frameCap = 16)
        repeat(40) { check.frame(1, it.toDouble(), 0.0, if (it < 16) 1.0 else 50.0) }
        val s = check.take()
        assertEquals(40, s.frames)
        assertEquals(1.0, s.errorMax)   // of the first 16
    }
}
