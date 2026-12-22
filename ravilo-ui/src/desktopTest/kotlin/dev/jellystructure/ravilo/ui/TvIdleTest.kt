package dev.jellystructure.ravilo.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-10063 (the-tv-rests FR-1, FR-2, FR-5) — the idle clock walked with a fake clock. */
class TvIdleTest {
    private var t = 0L
    private val clock = IdleClock { t }
    private fun at(min: Int, sec: Int = 0) { t = (min * 60 + sec) * 1000L }

    @Test fun thresholds() {
        at(4, 59); assertEquals(IdleState.Awake, clock.state())
        at(5); assertEquals(IdleState.Resting, clock.state())
        at(29, 59); assertEquals(IdleState.Resting, clock.state())
        at(30); assertEquals(IdleState.Released, clock.state())
    }

    @Test fun aKeyAt2959ReturnsToAwake() {
        at(29, 59); clock.activity()
        assertEquals(IdleState.Awake, clock.state())
        at(34, 58); assertEquals(IdleState.Awake, clock.state())
        at(34, 59); assertEquals(IdleState.Resting, clock.state())
    }

    @Test fun busyStaysAwakeHoweverLong() {
        clock.setBusy(true)
        at(31); assertEquals(IdleState.Awake, clock.state())
    }

    @Test fun leavingBusyStartsTheIdleTimeFromZero() {
        clock.setBusy(true)
        at(40); clock.setBusy(false)
        assertEquals(IdleState.Awake, clock.state())
        at(44, 59); assertEquals(IdleState.Awake, clock.state())
        at(45); assertEquals(IdleState.Resting, clock.state())
    }

    @Test fun repeatedBusyDoesNotRestartTheClock() {
        at(10); clock.setBusy(false)
        assertEquals(IdleState.Resting, clock.state())
    }

    @Test fun holderStateFollowsTheClock() {
        var now = 0L
        TvIdle.resetForTest { now }
        now = 31 * 60_000L; TvIdle.refresh()
        assertEquals(IdleState.Released, TvIdle.state.value)
        TvIdle.activity()
        assertEquals(IdleState.Awake, TvIdle.state.value)
        TvIdle.setBusy(true); now += 40 * 60_000L; TvIdle.refresh()
        assertEquals(IdleState.Awake, TvIdle.state.value)
    }
}
