package dev.jellystructure.shared.tv

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/** DEB-11100 (DEB-11072 FR-9) — one video of the On this day band and how many whole years ago it was recorded. */
data class OnThisDayEntry(val card: MediaCard, val yearsAgo: Int)

/** A calendar date, as the device reads it. */
data class CalendarDay(val year: Int, val month: Int, val day: Int)

/**
 * DEB-11100 (DEB-11072 FR-9) — the one rule for the On this day band, read by the Compose apps and the Samsung page alike. Client only: it
 * works from `timeline.items`, so it needs no server change.
 */
object TimelineOnThisDay {
    /** Today in the **device's** local time zone. */
    fun today(): CalendarDay = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).let { CalendarDay(it.year, it.monthNumber, it.dayOfMonth) }

    private fun leap(y: Int) = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0

    /** A card's recorded date when it has **day** precision (`YYYY-MM-DD`), else null. A month or a year alone never matches a day. */
    private fun dayOf(card: MediaCard): CalendarDay? {
        val p = card.recorded?.split('-') ?: return null
        if (p.size != 3) return null
        val y = p[0].takeIf { it.length == 4 }?.toIntOrNull() ?: return null
        val m = p[1].toIntOrNull()?.takeIf { it in 1..12 } ?: return null
        val d = p[2].toIntOrNull()?.takeIf { it in 1..31 } ?: return null
        return CalendarDay(y, m, d)
    }

    /**
     * The videos recorded on [today]'s month and day in an earlier year, newest first (ties by title), each with its years ago. In a year that is not a
     * leap year a 29 February video shows on 28 February.
     */
    fun band(items: List<MediaCard>, today: CalendarDay): List<OnThisDayEntry> {
        val feb28InCommonYear = today.month == 2 && today.day == 28 && !leap(today.year)
        return items.mapNotNull { c ->
            val r = dayOf(c) ?: return@mapNotNull null
            val same = (r.month == today.month && r.day == today.day) || (feb28InCommonYear && r.month == 2 && r.day == 29)
            if (same && r.year < today.year) OnThisDayEntry(c, today.year - r.year) else null
        }.sortedWith(compareByDescending<OnThisDayEntry> { TimelineBands.dateKey(it.card) ?: 0 }.thenBy { it.card.title.lowercase() }.thenBy { it.card.title }.thenBy { it.card.id })
    }

    /** The band's id, for a row id or a focus key. */
    const val ID = "onthisday"
}
