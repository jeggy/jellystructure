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

    /** How far a key held [heldMs] has glided once released and settled: the ramp, minus the last 0.2 s of travel. */
    private fun settled(heldMs: Long, duration: Long = dur) =
        SeekGlideTuning().distanceMs(heldMs - SeekGlide.HOLD_MS - 200, duration)

    /** How far it has glided while still held (or resting between a remote's pairs). */
    private fun held(heldMs: Long, duration: Long = dur) = SeekGlideTuning().distanceMs(heldMs - SeekGlide.HOLD_MS, duration)

    private fun assertNear(expected: Long, actual: Long?, tolerance: Long) =
        assertTrue(actual != null && kotlin.math.abs(actual - expected) <= tolerance, "expected $expected ±$tolerance but was $actual")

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

    @Test fun aOneSecondHoldCoversAboutFiftyThreeSecondsAtFiftyTimes() {
        val t0 = now
        down(SeekDir.FORWARD)
        assertEquals(pos + 30_000, target())
        assertEquals(0, g.glideSpeed(now))
        at(t0 + 399); assertEquals(pos + 30_000, target()); assertEquals(0, g.glideSpeed(now))
        at(t0 + 400); assertEquals(30, g.glideSpeed(now))
        at(t0 + 1_000)
        assertEquals(50, g.glideSpeed(now))
        assertNear(pos + 53_600, target(), 500)          // the tap's 30 s and about 23.6 s of glide
        assertEquals(pos + 30_000 + held(1_000), target())
        assertNull(g.landAtMs())                        // nothing lands under a held key
        assertFalse(g.landingDue(now + 60_000))
        up(SeekDir.FORWARD)
        assertEquals(t0 + 1_800, g.landAtMs())
        assertEquals(50, g.glideSpeed(now + 150))
        assertEquals(0, g.glideSpeed(now + 151))
        at(t0 + 1_799); assertFalse(g.landingDue(now))
        at(t0 + 1_800); assertTrue(g.landingDue(now))
        assertEquals(pos + 30_000 + settled(1_000), g.land(now))
    }

    @Test fun theSpeedDoublesEveryEightHundredMsWithoutSteps() {
        down(SeekDir.FORWARD)
        val t0 = now
        at(t0 + 400); assertEquals(30, g.glideSpeed(now))
        at(t0 + 1_200); assertEquals(60, g.glideSpeed(now))
        at(t0 + 2_000); assertEquals(120, g.glideSpeed(now))
        at(t0 + 3_000); assertEquals(285, g.glideSpeed(now))
        at(t0 + 1_600); assertEquals(84, g.glideSpeed(now))     // between two doublings, not held at 60
    }

    @Test fun releaseTakesBackTheLastTwoHundredMsOfTravel() {
        val t0 = now
        down(SeekDir.FORWARD)
        at(t0 + 2_000)
        val held = pos + 30_000 + held(2_000)
        assertEquals(held, target())
        up(SeekDir.FORWARD)
        assertEquals(held, target())                    // a next pair may still continue the press
        at(t0 + 2_000 + 151)
        val settled = pos + 30_000 + settled(2_000)
        assertEquals(settled, target())
        assertNear(held - 22_000, settled, 1_000)         // 0.2 s at 100× to 120×
        at(t0 + 2_800)
        assertEquals(settled, g.land(now))
    }

    @Test fun okOnAReleasedGlideLandsWithTheTakeBack() {
        val t0 = now
        down(SeekDir.FORWARD)
        at(t0 + 2_000); up(SeekDir.FORWARD)
        assertEquals(pos + 30_000 + settled(2_000), g.land(now))
    }

    @Test fun aFourSecondHoldOnAFortyFourMinuteEpisodeReachesItsTopSpeed() {
        val ep = 2_640_000L                              // top speed 2 640 s ÷ 5 s = 528×
        g.holdStart(SeekDir.FORWARD, now, 0, ep)
        at(now + 3_000); assertTrue(g.glideSpeed(now) < 528)
        at(now + 1_000)
        assertEquals(528, g.glideSpeed(now))
        assertNear(758_000, g.targetMs(now), 10_000)     // the tap and about 12½ min
        at(now + 1_000)
        assertEquals(528, g.glideSpeed(now))             // and no higher
    }

    @Test fun aFiveSecondHoldOnATwoHourFilmReachesItsTopSpeedAndFourSecondsIsStillRamping() {
        val t0 = now
        down(SeekDir.FORWARD)
        at(t0 + 4_000)
        assertEquals(678, g.glideSpeed(now))             // the table's 680×
        assertNear(pos + 30_000 + 13 * 60_000, target(), 60_000)
        at(t0 + 5_000)
        assertEquals(1_440, g.glideSpeed(now))           // 7 200 s ÷ 5 s
        assertNear(pos + 30_000 + 31 * 60_000, target(), 90_000)
    }

    @Test fun aShortTitleKeepsTheTopSpeedFloorOfTwoHundredFortyTimes() {
        g.holdStart(SeekDir.FORWARD, now, 0, 600_000)   // 120× by the divisor, so the floor wins
        at(now + 9_000)
        assertEquals(240, g.glideSpeed(now))
    }

    @Test fun theTuningIsOneConstantChange() {
        val slow = SeekGlide(SeekGlideTuning(startSpeed = 15.0, doublingMs = 1_600L, topFloor = 100.0, takeBackMs = 0))
        slow.holdStart(SeekDir.FORWARD, now, pos, dur)
        assertEquals(15, slow.glideSpeed(now + 400))
        assertEquals(30, slow.glideSpeed(now + 2_000))
        assertEquals(1_440, slow.glideSpeed(now + 60_000))
    }

    @Test fun theSpeedsAreTheSameBackwards() {
        val t0 = now
        down(SeekDir.BACK)
        at(t0 + 3_000)
        assertEquals(pos - 10_000 - held(3_000), target())
        assertEquals(285, g.glideSpeed(now))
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
        assertEquals(pos + 30_000 + held(released), target())
        assertTrue(target()!! > pos + 30_000 + 200_000)    // one step, then a glide: not a step per pair
        assertTrue(g.glideSpeed(now) > 200)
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
        assertEquals(50, g.glideSpeed(now))             // not over yet: the next pair may be on its way
        assertFalse(g.landingDue(now))
        at(t0 + 1_200)
        assertEquals(0, g.glideSpeed(now))
    }

    @Test fun theOtherDirectionDuringAGlideEndsItAndIsATap() {
        val t0 = now
        down(SeekDir.FORWARD)
        at(t0 + 2_000)
        val reached = pos + 30_000 + held(2_000)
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
        val reached = pos + 30_000 + settled(1_000)
        at(t0 + 1_300); down(SeekDir.BACK)
        at(t0 + 1_300 + 1_400)
        assertEquals(reached - 10_000 - held(1_400), target())
        assertEquals(71, g.glideSpeed(now))
    }

    @Test fun aTapRightAfterAGlideNudgesAndRestartsTheWait() {
        val t0 = now
        down(SeekDir.FORWARD)
        at(t0 + 1_000); up(SeekDir.FORWARD)
        val reached = pos + 30_000 + settled(1_000)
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
        assertEquals(pos + 30_000 + settled(1_000) + 30_000, target())
        at(t0 + 1_500 + 1_000)
        assertEquals(pos + 30_000 + settled(1_000) + 30_000 + held(1_000), target())
    }

    @Test fun okLandsAtOnceWithoutWaitingAndMidGlide() {
        val t0 = now
        down(SeekDir.FORWARD)
        at(t0 + 2_000)
        assertEquals(pos + 30_000 + held(2_000), g.land(now))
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

    // DEB-11794 (FR-6, DEB-12097) — the speed mark's chevrons: two, three from 100×, four only at the top speed of the title.
    @Test fun theSpeedMarkCountsChevronsAtTheThresholds() {
        val tuning = SeekGlideTuning()
        val ep = 2_652_000L          // 44:12: top speed 530×
        val film = 7_200_000L        // 2 h: 1440×
        assertEquals(0, tuning.chevrons(0, ep), "a tap glides nothing")
        assertEquals(2, tuning.chevrons(30, ep))
        assertEquals(2, tuning.chevrons(99, ep))
        assertEquals(3, tuning.chevrons(100, ep))
        assertEquals(3, tuning.chevrons(529, ep))
        assertEquals(4, tuning.chevrons(530, ep))
        assertEquals(3, tuning.chevrons(530, film), "530× is not the top of a 2 h film")
        assertEquals(4, tuning.chevrons(1440, film))
        assertEquals(3, tuning.chevrons(-285, ep), "backward counts the same")
    }

    @Test fun theMarkFollowsTheRampOnAnEpisode() {
        // glideMs counts from the moment the press became a hold (0.4 s in): 100× is 1.39 s into the glide (1.79 s held), the top 3.3 s (3.7 s held).
        val tuning = SeekGlideTuning()
        val ep = 2_652_000L
        assertEquals(2, tuning.chevrons(tuning.speedAt(0, ep).toInt(), ep))
        assertEquals(2, tuning.chevrons(tuning.speedAt(1_300, ep).toInt(), ep), "still under 100×")
        assertEquals(3, tuning.chevrons(tuning.speedAt(1_400, ep).toInt(), ep), "100× about 1.8 s held")
        assertEquals(3, tuning.chevrons(tuning.speedAt(3_200, ep).toInt(), ep))
        assertEquals(4, tuning.chevrons(tuning.speedAt(3_400, ep).toInt(), ep), "the top, about 3.7 s held")
    }
}
