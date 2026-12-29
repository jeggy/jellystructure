package dev.jellystructure.shared.tv

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/*
 * DEB-5640 (FR-52) — the pure text behind a Home tile's badges and a row's count, moved here from `ravilo-ui` so the
 * Android TV app and the Samsung (`ravilo-screen`, no Compose) read one copy. [tr] is the viewer's string table.
 */

/** The calendar year a date is compared against (UTC, as the Upcoming calendar's *today*). */
fun currentYearUtc(): Int = Clock.System.now().toLocalDateTime(TimeZone.UTC).year

fun weekdayKey(d: DayOfWeek): String = when (d) {
    DayOfWeek.MONDAY -> "wd.abbr.mon"; DayOfWeek.TUESDAY -> "wd.abbr.tue"; DayOfWeek.WEDNESDAY -> "wd.abbr.wed"
    DayOfWeek.THURSDAY -> "wd.abbr.thu"; DayOfWeek.FRIDAY -> "wd.abbr.fri"; DayOfWeek.SATURDAY -> "wd.abbr.sat"
    else -> "wd.abbr.sun"
}

fun monthKey(m: Month): String = when (m) {
    Month.JANUARY -> "month.jan"; Month.FEBRUARY -> "month.feb"; Month.MARCH -> "month.mar"
    Month.APRIL -> "month.apr"; Month.MAY -> "month.may"; Month.JUNE -> "month.jun"
    Month.JULY -> "month.jul"; Month.AUGUST -> "month.aug"; Month.SEPTEMBER -> "month.sep"
    Month.OCTOBER -> "month.oct"; Month.NOVEMBER -> "month.nov"; else -> "month.dec"
}

/** DEB-1482 (FR-3) — when a poster's upcoming episode airs, in the viewer's own calendar. */
sealed interface UpcomingWhen {
    /** Today, or 1–6 days ahead. */
    data class Weekday(val day: DayOfWeek) : UpcomingWhen
    /** 7 or more days ahead. */
    data class DayMonth(val day: Int, val month: Month) : UpcomingWhen
}

/**
 * DEB-1482 (FR-3) — the decidable half, pure so a fixed [now] and [zone] test it (the R270 `lastSeenKey` split; DEB-11489 FR-7
 * moved it here so the Samsung reads the same rule). [airUtc] is Sonarr's `airDateUtc`. The day is the one in [zone], not the
 * UTC one: `…T01:00:00Z` on a Friday is Thursday evening in New York. Returns null for a missing, unparseable or already-past
 * date, and the tile then keeps `tile.badge_soon` — a row Sonarr has not refreshed, or a server that predates the field, never
 * shows a day that has gone.
 */
fun upcomingWhen(airUtc: String?, now: Instant, zone: TimeZone): UpcomingWhen? {
    val air = airUtc?.takeIf { it.isNotBlank() }?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return null
    val date = air.toLocalDateTime(zone).date
    val days = date.toEpochDays() - now.toLocalDateTime(zone).date.toEpochDays()
    return when {
        days < 0 -> null
        days <= 6 -> UpcomingWhen.Weekday(date.dayOfWeek)
        else -> UpcomingWhen.DayMonth(date.day, date.month)
    }
}

/**
 * DEB-11489 (FR-5, FR-7) — the upcoming badge's text in both of its forms. [oneLine] is `tile.badge_upcoming`
 * (`Thu • S01E07`) or, when there is no readable day, `tile.badge_soon` (`Soon • S01E07`). [whenText] and [label] are
 * the two halves of the two-line form — the day over the code, with no `•` between them — and [whenText] is the
 * `tile.badge_soon_word` for the safety net.
 */
data class UpcomingBadgeParts(val whenText: String, val label: String, val oneLine: String)

fun upcomingBadgeParts(
    label: String, airUtc: String?, now: Instant = Clock.System.now(), zone: TimeZone = TimeZone.currentSystemDefault(),
    tr: (key: String, vars: Map<String, String>) -> String,
): UpcomingBadgeParts {
    val whenAir = upcomingWhen(airUtc, now, zone)
        ?: return UpcomingBadgeParts(tr("tile.badge_soon_word", emptyMap()), label, tr("tile.badge_soon", mapOf("label" to label)))
    val whenText = when (whenAir) {
        is UpcomingWhen.Weekday -> tr(weekdayKey(whenAir.day), emptyMap())
        is UpcomingWhen.DayMonth -> tr("date.day_month", mapOf("day" to whenAir.day.toString(), "month" to tr(monthKey(whenAir.month), emptyMap())))
    }
    return UpcomingBadgeParts(whenText, label, tr("tile.badge_upcoming", mapOf("when" to whenText, "label" to label)))
}

/**
 * DEB-2938 (FR-9) — an air date (`yyyy-MM-dd`) as the viewer reads it: `date.weekday_day_month` (*Thu 29 Oct*), or
 * `date.month_day_year` when it is not in [thisYear]. Null for a blank, malformed or impossible date, so the
 * caller keeps the episode's code.
 */
fun airDateText(iso: String?, thisYear: Int, tr: (key: String, vars: Map<String, String>) -> String): String? {
    val date = iso?.trim()?.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
    val day = date.day.toString()
    val month = tr(monthKey(date.month), emptyMap())
    return if (date.year == thisYear) {
        tr("date.weekday_day_month", mapOf("weekday" to tr(weekdayKey(date.dayOfWeek), emptyMap()), "day" to day, "month" to month))
    } else {
        tr("date.month_day_year", mapOf("month" to month, "day" to day, "year" to date.year.toString()))
    }
}

/**
 * DEB-5432 (FR-5a, FR-16a) — an air time (`HH:mm`, a 24-hour clock with no time zone) as the viewer's language writes
 * it: `time.hour_minute` (`21:00` in en, `21.00` in da and fo). Null for a blank or malformed time.
 */
fun airTimeText(time: String?, tr: (key: String, vars: Map<String, String>) -> String): String? {
    val m = time?.trim()?.let { Regex("""^([01]\d|2[0-3]):([0-5]\d)$""").matchEntire(it) } ?: return null
    return tr("time.hour_minute", mapOf("h" to m.groupValues[1], "m" to m.groupValues[2]))
}

/**
 * DEB-5432 (FR-9) — an episode's *when*: its air date ([airDateText]), then ` · ` and its air time when it has one
 * (*Mon 23 Nov · 21.00*). Null — keep the code — when there is no readable date; a time without a date is not shown.
 */
fun airWhenText(
    iso: String?, time: String?, thisYear: Int = currentYearUtc(),
    tr: (key: String, vars: Map<String, String>) -> String,
): String? {
    val date = airDateText(iso, thisYear, tr) ?: return null
    val at = airTimeText(time, tr) ?: return date
    return "$date · $at"
}

/**
 * DEB-2938 (FR-15) — the Continue tile's corner badge for a card that carries `episode_air_date` (a newest-first
 * series): *New · Thu 29 Oct* (`tile.new_on`) when there is no progress, the date alone beside the progress bar when
 * there is. Null — keep the code — for a card with no date, or one the date will not parse.
 */
fun continueDateBadge(
    airDate: String?, progressPct: Float, thisYear: Int = currentYearUtc(),
    tr: (key: String, vars: Map<String, String>) -> String,
): String? = continueBadgeFor(airDateText(airDate, thisYear, tr), progressPct, tr)

/**
 * DEB-5432 (FR-15) — [continueDateBadge] for a card that also carries `episode_air_time`: the time follows the date
 * in both forms (*New · Mon 23 Nov · 21.00*, *Mon 23 Nov · 21.00* beside the bar). A card with no time reads as
 * [continueDateBadge] does.
 */
fun continueWhenBadge(
    airDate: String?, airTime: String?, progressPct: Float, thisYear: Int = currentYearUtc(),
    tr: (key: String, vars: Map<String, String>) -> String,
): String? = continueBadgeFor(airWhenText(airDate, airTime, thisYear, tr), progressPct, tr)

private fun continueBadgeFor(`when`: String?, progressPct: Float, tr: (key: String, vars: Map<String, String>) -> String): String? =
    `when`?.let { if (progressPct > 0f) it else tr("tile.new_on", mapOf("date" to it)) }

/**
 * DEB-3983 (FR-14) — the count that sits beside a content row's heading on the TV: the seed's true total when the
 * server sent one, else the items the row holds. A row of one item or fewer has no meaningful count, so none shows.
 */
fun rowHeadingCount(seedTotalCount: Int?, itemCount: Int): Int? = (seedTotalCount ?: itemCount).takeIf { it > 1 }
