package dev.jellystructure.shared.tv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-11787 (FR-1) — the seek model, driven by a fake clock. Position 600 s of a 2 h title unless a test says otherwise. */
class SeekGlideTest {
    private val pos = 600_000L
    private val dur = 7_200_000L
    private val g = SeekGlide()
    private var now = 1_000L

    private fun at(t: Long) { now = t }
    private fun tap(dir: SeekDir) = g.tap(dir, now, pos, dur)
    private fun down(dir: SeekDir) = g.holdStart(dir, now, pos, dur)
    private fun up(dir: SeekDir) = g.holdEnd(dir, now)
    private fun target() = g.targetMs(now)

    @Test fun nothingPending() {
        assertNull(target()); assertFalse(g.isPending); assertFalse(g.landingDue(now + 10_000)); assertEquals(0, g.glideSpeed(now))
    }

    @Test fun oneTapForwardIsThirtySeconds() {
        tap(SeekDir.FORWARD)
        assertEquals(pos + 30_000, target())
        assertFalse(g.landingDue(now + 799))
        assertTrue(g.landingDue(now + 800))
        assertEquals(pos + 30_000, g.land(now + 800))
        assertFalse(g.isPending)
    }

    @Test fun oneTapBackIsTenSeconds() {
        tap(SeekDir.BACK)
        assertEquals(pos - 10_000, target())
    }

    @Test fun threeTapsLandOnceAtNinetySeconds() {
        tap(SeekDir.FORWARD)
        at(now + 500); tap(SeekDir.FORWARD)
        at(now + 500); tap(SeekDir.FORWARD)
        assertEquals(pos + 90_000, target())
        assertFalse(g.landingDue(now + 799))            // the wait counts from the last tap, not the first
        assertTrue(g.landingDue(now + 800))
        assertEquals(pos + 90_000, g.land(now + 800))
        assertNull(g.land(now + 801))                   // landed once
    }

    @Test fun aTapThatOnlyWaitsKeepsTheWaitRunning() {
        tap(SeekDir.FORWARD)
        at(now + 700); tap(SeekDir.BACK)
        assertEquals(pos + 20_000, target())
        assertFalse(g.landingDue(now + 799))
        assertTrue(g.landingDue(now + 800))
    }

    @Test fun aQuickPressIsATapAndLandsEightHundredAfterIt() {
        val t0 = now
        down(SeekDir.FORWARD)
        at(t0 + 200); up(SeekDir.FORWARD)
        assertEquals(pos + 30_000, target())
        assertEquals(0, g.glideSpeed(now))
        assertEquals(t0 + 800, g.landAtMs())
    }

    @Test fun aOneSecondHoldGlidesSixHundredMsAtTwentyTimes() {
        val t0 = now
        down(SeekDir.FORWARD)
        assertEquals(pos + 30_000, target())
        assertEquals(0, g.glideSpeed(now))
        at(t0 + 399); assertEquals(pos + 30_000, target()); assertEquals(0, g.glideSpeed(now))
        at(t0 + 400); assertEquals(20, g.glideSpeed(now))
        at(t0 + 1_000)
        assertEquals(pos + 30_000 + 600 * 20, target())
        assertNull(g.landAtMs())                        // nothing lands under a held key
        assertFalse(g.landingDue(now + 60_000))
        up(SeekDir.FORWARD)
        assertEquals(0, g.glideSpeed(now + 151))
        assertEquals(t0 + 1_800, g.landAtMs())
        assertEquals(pos + 42_000, target())
        at(t0 + 1_799); assertFalse(g.landingDue(now))
        at(t0 + 1_800); assertTrue(g.landingDue(now))
        assertEquals(pos + 42_000, g.land(now))         // the glide stopped at the release
    }

    @Test fun aFiveSecondHoldReachesOneHundredEightyTimes() {
        val t0 = now
        down(SeekDir.FORWARD)
        at(t0 + 2_000)
        assertEquals(60, g.glideSpeed(now))
        assertEquals(pos + 30_000 + 1_600 * 20, target())
        at(t0 + 4_000)
        assertEquals(180, g.glideSpeed(now))
        assertEquals(pos + 30_000 + 1_600 * 20 + 2_000 * 60, target())
        at(t0 + 5_000)
        assertEquals(180, g.glideSpeed(now))
        assertEquals(pos + 30_000 + 32_000 + 120_000 + 180_000, target())
        up(SeekDir.FORWARD)
        at(t0 + 5_800)
        assertTrue(g.landingDue(now))
        assertEquals(pos + 362_000, g.land(now))
    }

    @Test fun theSpeedsAreTheSameBackwards() {
        val t0 = now
        down(SeekDir.BACK)
        at(t0 + 5_000)
        assertEquals(pos - 10_000 - 332_000, target())
        assertEquals(180, g.glideSpeed(now))
    }

    @Test fun aGlideBackToTheStartWaitsAtZero() {
        g.holdStart(SeekDir.BACK, now, 100_000, dur)
        at(now + 5_000)
        assertEquals(0L, g.targetMs(now))
        at(now + 2_000)
        assertEquals(0L, g.targetMs(now))
        g.holdEnd(SeekDir.BACK, now)
        assertEquals(0L, g.land(now + 800))
    }

    @Test fun aGlideToTheEndWaitsAtTheDuration() {
        g.holdStart(SeekDir.FORWARD, now, dur - 100_000, dur)
        at(now + 5_000)
        assertEquals(dur, g.targetMs(now))
        at(now + 3_000)
        assertEquals(dur, g.targetMs(now))
        g.holdEnd(SeekDir.FORWARD, now)
        assertEquals(dur, g.land(now + 800))
    }

    @Test fun aTapNearTheEndIsClamped() {
        g.tap(SeekDir.FORWARD, now, dur - 5_000, dur)
        assertEquals(dur, g.targetMs(now))
        g.tap(SeekDir.BACK, now + 10, dur - 5_000, dur)
        assertEquals(dur - 10_000, g.targetMs(now))     // back steps from the clamped end, as today
    }

    @Test fun repeatsWhileHeldAreNotSteps() {
        val t0 = now
        down(SeekDir.FORWARD)
        at(t0 + 50); down(SeekDir.FORWARD)
        at(t0 + 100); down(SeekDir.FORWARD)
        assertEquals(pos + 30_000, target())
    }

    @Test fun downUpPairsOneHundredTenApartGlideLikeAHold() {
        val t0 = now
        var t = t0
        while (t < t0 + 3_000) {                        // a down/up pair per IR frame
            at(t); down(SeekDir.FORWARD)
            at(t + 20); up(SeekDir.FORWARD)
            t += 110
        }
        at(t - 110 + 20)
        val released = now - t0
        assertEquals(pos + 30_000 + SeekGlide.glideDistanceMs(released), target())
        assertTrue(target()!! > pos + 30_000 + 90_000)     // one step, then a glide: not a step per pair
        assertEquals(60, g.glideSpeed(now))
        assertFalse(g.landingDue(now))
        assertEquals(now + 800, g.landAtMs())
        at(now + 800)
        assertTrue(g.landingDue(now))
    }

    @Test fun aPairWithAGapOverOneHundredFiftyIsANewTap() {
        val t0 = now
        down(SeekDir.FORWARD)
        at(t0 + 20); up(SeekDir.FORWARD)
        at(t0 + 171); down(SeekDir.FORWARD)
        assertEquals(pos + 60_000, target())
    }

    @Test fun aPairAtExactlyOneHundredFiftyContinues() {
        val t0 = now
        down(SeekDir.FORWARD)
        at(t0 + 20); up(SeekDir.FORWARD)
        at(t0 + 170); down(SeekDir.FORWARD)
        assertEquals(pos + 30_000, target())
    }

    @Test fun aGlideThatWaitsForTheNextPairDoesNotLandOrStop() {
        val t0 = now
        down(SeekDir.FORWARD)
        at(t0 + 1_000); up(SeekDir.FORWARD)
        at(t0 + 1_100)
        assertEquals(20, g.glideSpeed(now))             // not over yet: the next pair may be on its way
        assertFalse(g.landingDue(now))
        at(t0 + 1_200)
        assertEquals(0, g.glideSpeed(now))
    }

    @Test fun theOtherDirectionDuringAGlideEndsItAndIsATap() {
        val t0 = now
        down(SeekDir.FORWARD)
        at(t0 + 2_000)
        val reached = pos + 30_000 + 1_600 * 20
        assertEquals(reached, target())
        down(SeekDir.BACK)
        assertEquals(reached - 10_000, target())
        assertEquals(0, g.glideSpeed(now))
        at(t0 + 2_300)
        assertEquals(reached - 10_000, target())        // the forward glide is over, though its key is still down
        up(SeekDir.FORWARD)                             // and its release changes nothing
        assertEquals(reached - 10_000, target())
        up(SeekDir.BACK)
        assertEquals(t0 + 2_000 + 800, g.landAtMs())
    }

    @Test fun theOtherDirectionHeldLongEnoughGlidesBack() {
        val t0 = now
        down(SeekDir.FORWARD)
        at(t0 + 1_000); up(SeekDir.FORWARD)
        val reached = pos + 30_000 + 600 * 20
        at(t0 + 1_300); down(SeekDir.BACK)
        at(t0 + 1_300 + 1_400)
        assertEquals(reached - 10_000 - 1_000 * 20, target())
        assertEquals(20, g.glideSpeed(now))
    }

    @Test fun aTapRightAfterAGlideNudgesAndRestartsTheWait() {
        val t0 = now
        down(SeekDir.FORWARD)
        at(t0 + 1_000); up(SeekDir.FORWARD)
        val reached = pos + 42_000
        at(t0 + 1_600)
        tap(SeekDir.FORWARD)
        assertEquals(reached + 30_000, target())
        assertEquals(t0 + 2_400, g.landAtMs())          // 0.8 s from the nudge, not from the release
        at(t0 + 2_399); assertFalse(g.landingDue(now))
        at(t0 + 2_400); assertTrue(g.landingDue(now))
    }

    @Test fun aPressRightAfterAGlideIsANudgeAndMayGlideAgain() {
        val t0 = now
        down(SeekDir.FORWARD)
        at(t0 + 1_000); up(SeekDir.FORWARD)
        at(t0 + 1_500); down(SeekDir.FORWARD)           // 500 ms after the release: a new press, not the old one
        assertEquals(pos + 42_000 + 30_000, target())
        at(t0 + 1_500 + 1_000)
        assertEquals(pos + 42_000 + 30_000 + 600 * 20, target())
    }

    @Test fun okLandsAtOnceWithoutWaitingAndMidGlide() {
        val t0 = now
        down(SeekDir.FORWARD)
        at(t0 + 2_000)
        assertEquals(pos + 62_000, g.land(now))
        assertFalse(g.isPending)
        assertNull(target())
        assertEquals(0, g.glideSpeed(now))
        up(SeekDir.FORWARD)                             // the held key's release finds nothing to do
        assertNull(target())
        assertNull(g.landAtMs())
    }

    @Test fun okLandsAPendingTap() {
        tap(SeekDir.BACK)
        at(now + 100)
        assertEquals(pos - 10_000, g.land(now))
    }

    @Test fun backCancelsAndNothingLands() {
        tap(SeekDir.FORWARD)
        g.cancel()
        assertFalse(g.isPending)
        assertNull(target())
        assertFalse(g.landingDue(now + 10_000))
        assertNull(g.land(now + 10_000))
    }

    @Test fun backCancelsAGlideAndTheNextPressStartsFromThePlayingPosition() {
        val t0 = now
        down(SeekDir.FORWARD)
        at(t0 + 3_000)
        g.cancel()
        assertNull(target())
        assertEquals(0, g.glideSpeed(now))
        at(t0 + 3_100)
        tap(SeekDir.FORWARD)
        assertEquals(pos + 30_000, target())
    }

    @Test fun aRestPressAfterALandingStartsFromThePlayingPosition() {
        tap(SeekDir.FORWARD)
        g.land(now + 800)
        at(now + 5_000)
        g.tap(SeekDir.FORWARD, now, pos + 30_000, dur)
        assertEquals(pos + 60_000, target())
    }
}
