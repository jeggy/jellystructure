package dev.jellystructure.ravilo.screen

import dev.jellystructure.shared.tv.upcomingBadgeParts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

/** DEB-11489 (FR-7) — the Samsung's upcoming badge: FR-3's day instead of `Soon`, and the form the measured room picks. */
class ScreenUpcomingBadgeTest {
    private val now = Instant.parse("2026-12-14T12:00:00Z")   // a Monday
    private val fo = mapOf(
        "wd.abbr.sat" to "Ley", "month.dec" to "Des", "tile.badge_soon_word" to "Skjótt",
        "tile.badge_soon" to "Skjótt • {label}", "tile.badge_upcoming" to "{when} • {label}", "date.day_month" to "{day}. {month}",
    )
    private fun tr(k: String, v: Map<String, String>) = v.entries.fold(fo.getValue(k)) { acc, (n, value) -> acc.replace("{$n}", value) }

    @Test fun theDayIsNamedNotSoon() {
        assertEquals("Ley • S01E01", upcomingBadgeParts("S01E01", "2026-12-19T19:00:00Z", now, TimeZone.UTC, ::tr).oneLine)
        val far = upcomingBadgeParts("S38E14", "2026-12-22T19:00:00Z", now, TimeZone.UTC, ::tr)
        assertEquals("22. Des", far.whenText)
        assertEquals("S38E14", far.label)
    }

    @Test fun noReadableDayKeepsTheSafetyNetInBothForms() {
        val soon = upcomingBadgeParts("S12E104", null, now, TimeZone.UTC, ::tr)
        assertEquals("Skjótt • S12E104", soon.oneLine)
        assertEquals("Skjótt", soon.whenText)
        assertEquals("S12E104", soon.label)
    }

    @Test fun theRoomIsTheTileLessTheInsetsTheBesideBadgeAndTheGap() {
        assertEquals(310 - 32, upcomingRoomPx(310, 0))
        assertEquals(310 - 32 - 48 - 12, upcomingRoomPx(310, 48))
    }

    @Test fun oneLineOnlyWhenItsWholeWidthFits() {
        assertTrue(upcomingFitsOneLine(218, upcomingRoomPx(310, 48)))
        assertFalse(upcomingFitsOneLine(219, upcomingRoomPx(310, 48)))
    }
}
