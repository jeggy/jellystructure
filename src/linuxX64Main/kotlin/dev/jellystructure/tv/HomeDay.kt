package dev.jellystructure.tv

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

/**
 * DEB-9684 (FR-1) — the viewer's day on Home: the local date in `[general] timezone`, turning at 04:00 local time so a
 * film started at 23:30 does not change Home under the viewer at midnight. [number] is the days since 1970-01-01 of [date].
 */
class HomeDay(val date: LocalDate) {
    val number: Long get() = date.toEpochDays()

    companion object {
        const val TURNS_AT_HOUR = 4

        /** By the wall clock, so a DST change moves no viewer's day: before 04:00 local it is still yesterday. */
        fun of(epochMs: Long, zone: TimeZone): HomeDay {
            val local = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(zone)
            return HomeDay(if (local.hour < TURNS_AT_HOUR) local.date.minus(1, DateTimeUnit.DAY) else local.date)
        }
    }
}
