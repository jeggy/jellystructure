package dev.jellystructure.tv

import dev.jellystructure.shared.tv.CardPlayState
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11899 (a-title-shows-its-extras FR-10, amended 2027-01-01) — Jellyfin marks an extra played when its play starts;
 * the card says what the server is about to write instead, until the stop's write has landed.
 */
class ExtraHoldsTest {
    private val user = "u1"
    private val t0 = 1_000_000L

    @BeforeTest fun reset() = ExtraHolds.clearForTest()
    @AfterTest fun clean() = ExtraHolds.clearForTest()

    private val jellyfinsStartMark = mapOf("x" to CardPlayState(played = true, resumeMs = 0, playedPct = 0f, favorite = true), "y" to CardPlayState(played = true))

    @Test fun without_a_hold_the_answer_is_jellyfins() {
        assertEquals(jellyfinsStartMark, ExtraHolds.overlay(user, jellyfinsStartMark, listOf("x", "y"), t0))
    }

    @Test fun a_held_extra_reads_as_the_viewer_had_it_then_at_its_stop_place() {
        ExtraHolds.hold(user, "x", played = false, positionMs = 0, durationMs = 240_000, nowMs = t0)
        assertEquals(false, ExtraHolds.overlay(user, jellyfinsStartMark, listOf("x", "y"), t0)["x"]!!.played)
        ExtraHolds.hold(user, "x", played = false, positionMs = 60_000, durationMs = 240_000, nowMs = t0 + 5_000)
        val out = ExtraHolds.overlay(user, jellyfinsStartMark, listOf("x", "y"), t0 + 5_000)
        assertEquals(CardPlayState(played = false, resumeMs = 60_000, playedPct = 0.25f, favorite = true), out["x"])
        assertTrue(out["y"]!!.played, "an extra with no hold is Jellyfin's")
    }

    @Test fun a_finished_extra_is_watched_with_no_place_and_a_watched_one_keeps_its_tick() {
        ExtraHolds.hold(user, "x", played = true, positionMs = 90_000, durationMs = 240_000, nowMs = t0)
        assertEquals(CardPlayState(played = true, resumeMs = 0, playedPct = 0f, favorite = true), ExtraHolds.overlay(user, jellyfinsStartMark, listOf("x"), t0)["x"])
    }

    @Test fun a_held_extra_jellyfin_has_no_state_for_is_answered_when_asked() {
        ExtraHolds.hold(user, "z", played = false, positionMs = 30_000, durationMs = 60_000, nowMs = t0)
        assertEquals(0.5f, ExtraHolds.overlay(user, emptyMap(), listOf("z"), t0)["z"]!!.playedPct)
        assertEquals(emptyMap<String, CardPlayState>(), ExtraHolds.overlay(user, emptyMap(), listOf("other"), t0))
    }

    @Test fun a_release_ends_it_and_a_hold_expires_on_its_own_and_is_per_viewer() {
        ExtraHolds.hold(user, "x", played = false, positionMs = 0, durationMs = 1, nowMs = t0)
        assertNull(ExtraHolds.get("someone-else", "x", t0))
        assertEquals(false, ExtraHolds.get(user, "x", t0 + ExtraHolds.TTL_MS - 1)!!.played)
        assertNull(ExtraHolds.get(user, "x", t0 + ExtraHolds.TTL_MS))
        ExtraHolds.release(user, "x")
        assertNull(ExtraHolds.get(user, "x", t0))
    }

    // DEB-11962 — the title page reads before the stop reaches the server: the play's own reports carry the place.
    @Test fun a_progress_report_moves_an_unwatched_extras_hold_so_a_read_before_the_stop_shows_the_bar() {
        ExtraHolds.hold(user, "x", played = false, positionMs = 0, durationMs = 240_000, nowMs = t0)
        ExtraHolds.move(user, "x", 60_000, t0 + 10_000)
        val out = ExtraHolds.overlay(user, jellyfinsStartMark, listOf("x"), t0 + 10_000)["x"]!!
        assertEquals(false, out.played)
        assertEquals(0.25f, out.playedPct)
        assertEquals(60_000L, out.resumeMs)
    }

    @Test fun a_report_below_the_resume_floor_leaves_no_place_as_the_stop_would() {
        ExtraHolds.hold(user, "x", played = false, positionMs = 0, durationMs = 240_000, nowMs = t0)
        ExtraHolds.move(user, "x", 11_000, t0 + 5_000)   // 4.6 % of 240 s, under the 5 % floor
        assertEquals(0f, ExtraHolds.overlay(user, jellyfinsStartMark, listOf("x"), t0 + 5_000)["x"]!!.playedPct)
    }

    @Test fun a_report_leaves_a_watched_extras_tick_and_an_extra_with_no_hold_alone() {
        ExtraHolds.hold(user, "x", played = true, positionMs = 0, durationMs = 240_000, nowMs = t0)
        ExtraHolds.move(user, "x", 120_000, t0 + 5_000)
        assertEquals(true, ExtraHolds.get(user, "x", t0 + 5_000)!!.played)
        ExtraHolds.move(user, "none", 120_000, t0)
        assertNull(ExtraHolds.get(user, "none", t0))
    }

    @Test fun a_late_report_after_the_release_holds_nothing_and_an_expired_hold_is_not_revived() {
        ExtraHolds.hold(user, "x", played = false, positionMs = 0, durationMs = 240_000, nowMs = t0)
        ExtraHolds.release(user, "x")
        ExtraHolds.move(user, "x", 60_000, t0 + 1_000)
        assertNull(ExtraHolds.get(user, "x", t0 + 1_000))
        ExtraHolds.hold(user, "y", played = false, positionMs = 0, durationMs = 240_000, nowMs = t0)
        ExtraHolds.move(user, "y", 60_000, t0 + ExtraHolds.TTL_MS)
        assertNull(ExtraHolds.get(user, "y", t0 + ExtraHolds.TTL_MS))
    }
}
