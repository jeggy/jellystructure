package dev.jellystructure.shared.tv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * DEB-11097 (DEB-11072 FR-6) — the bands a Timeline page is built from: the group, the labels, both orders, the Undated band and the empty-band rule.
 * Stand-in titles only.
 */
class TimelineGroupingTest {
    private fun card(id: String, recorded: String?, year: Int? = null, title: String = id) = MediaCard(
        id = id, title = title, year = year ?: recorded?.take(4)?.toIntOrNull(), genre = null, rating = null,
        posterUrl = null, backdropUrl = null, recorded = recorded,
    )

    private val videos = listOf(
        card("beach", "2019-07-14"), card("steps", "2019-03"), card("party", "2016"), card("snow", "2015-12-24"),
        card("play", "2023-06-02"), card("old", "1998"), card("tape1", null), card("tape2", null),
    )

    private fun ids(bands: List<TimelineBand>) = bands.map { it.id to it.cards.map { c -> c.id } }

    @Test fun `year gives one band per year newest first with the newest video first`() {
        val b = TimelineBands.bands(videos, TimelineOrder.NEWEST, TimelineGroup.YEAR)
        assertEquals(listOf("y2023", "y2019", "y2016", "y2015", "y1998", "undated"), b.map { it.id })
        assertEquals(listOf("beach", "steps"), b[1].cards.map { it.id })
        assertEquals(listOf("2023", "2019", "2016", "2015", "1998", "Undated"), b.map { TimelineBands.label(it, TimelineGroup.YEAR, "en") })
    }

    @Test fun `five years starts a band on a year divisible by five`() {
        val b = TimelineBands.bands(videos, TimelineOrder.NEWEST, TimelineGroup.FIVE_YEARS)
        assertEquals(
            listOf("f2020" to listOf("play"), "f2015" to listOf("beach", "steps", "party", "snow"), "f1995" to listOf("old"), "undated" to listOf("tape1", "tape2")),
            ids(b),
        )
        assertEquals(listOf("2020–2024", "2015–2019", "1995–1999", "Undated"), b.map { TimelineBands.label(it, TimelineGroup.FIVE_YEARS, "en") })
        assertEquals(2015 to 2019, b[1].startYear to b[1].endYear)
    }

    @Test fun `decade starts a band on a year divisible by ten and is labelled in the viewers language`() {
        val b = TimelineBands.bands(videos, TimelineOrder.NEWEST, TimelineGroup.DECADE)
        assertEquals(listOf("d2020", "d2010", "d1990", "undated"), b.map { it.id })
        assertEquals("2010s", TimelineBands.label(b[1], TimelineGroup.DECADE, "en"))
        assertEquals("2010'erne", TimelineBands.label(b[1], TimelineGroup.DECADE, "da"))
        assertEquals("2010-árini", TimelineBands.label(b[1], TimelineGroup.DECADE, "fo-FO"))
        assertEquals("Udateret", TimelineBands.label(b.last(), TimelineGroup.DECADE, "da-DK"))
        assertEquals("Ódagfest", TimelineBands.label(b.last(), TimelineGroup.DECADE, "fo"))
    }

    @Test fun `none gives one unlabelled band and Undated stays its own labelled band after it`() {
        val b = TimelineBands.bands(videos, TimelineOrder.NEWEST, TimelineGroup.NONE)
        assertEquals(listOf("all", "undated"), b.map { it.id })
        assertNull(TimelineBands.label(b[0], TimelineGroup.NONE, "en"))
        assertEquals("Undated", TimelineBands.label(b[1], TimelineGroup.NONE, "en"))
        assertEquals(listOf("play", "beach", "steps", "party", "snow", "old"), b[0].cards.map { it.id })
    }

    @Test fun `oldest first reverses the bands and the videos inside them and Undated is still last`() {
        val b = TimelineBands.bands(videos, TimelineOrder.OLDEST, TimelineGroup.FIVE_YEARS)
        assertEquals(listOf("f1995", "f2015", "f2020", "undated"), b.map { it.id })
        assertEquals(listOf("snow", "party", "steps", "beach"), b[1].cards.map { it.id })
        assertEquals(listOf("tape1", "tape2"), b.last().cards.map { it.id })
    }

    @Test fun `a year-only date sorts as 1 January and a month-only date as the 1st`() {
        val mixed = listOf(card("year-only", "2019"), card("month", "2019-01"), card("day", "2019-01-01"), card("later", "2019-01-02"))
        // 2019, 2019-01 and 2019-01-01 are the same instant: the tie breaks by title.
        assertEquals(listOf("later", "day", "month", "year-only"), TimelineBands.bands(mixed, TimelineOrder.NEWEST, TimelineGroup.YEAR)[0].cards.map { it.id })
        assertEquals(listOf("day", "month", "year-only", "later"), TimelineBands.bands(mixed, TimelineOrder.OLDEST, TimelineGroup.YEAR)[0].cards.map { it.id })
    }

    @Test fun `a title with the same date breaks the tie by title whatever the case`() {
        val same = listOf(card("b", "2020-05-05", title = "birthday"), card("a", "2020-05-05", title = "Beach"), card("c", "2020-05-05", title = "Zoo"))
        assertEquals(listOf("a", "b", "c"), TimelineBands.bands(same, TimelineOrder.NEWEST, TimelineGroup.YEAR)[0].cards.map { it.id })
    }

    @Test fun `a card with no recorded date but a year is placed by its year`() {
        val film = card("film", null, year = 2004)
        val b = TimelineBands.bands(listOf(film), TimelineOrder.NEWEST, TimelineGroup.DECADE)
        assertEquals(listOf("d2000"), b.map { it.id })
    }

    @Test fun `a band with no videos is not drawn and Undated is absent when nothing is undated`() {
        val b = TimelineBands.bands(listOf(card("a", "2019"), card("b", "2001")), TimelineOrder.NEWEST, TimelineGroup.YEAR)
        assertEquals(listOf("y2019", "y2001"), b.map { it.id })
        assertEquals(emptyList(), TimelineBands.bands(emptyList(), TimelineOrder.NEWEST, TimelineGroup.FIVE_YEARS))
    }

    @Test fun `a collection of only undated videos is the Undated band alone`() {
        val b = TimelineBands.bands(listOf(card("x", null), card("y", null)), TimelineOrder.NEWEST, TimelineGroup.NONE)
        assertEquals(listOf("undated"), b.map { it.id })
    }

    @Test fun `a malformed recorded value falls back to the year then to Undated`() {
        assertEquals(2010 * 10_000 + 101, TimelineBands.dateKey(card("a", "oops", year = 2010)))
        assertNull(TimelineBands.dateKey(card("b", "oops", year = null).copy(year = null)))
    }

    @Test fun `the range of a year is the one the band is seeded with`() {
        assertEquals(2015 to 2019, TimelineBands.range(2019, TimelineGroup.FIVE_YEARS))
        assertEquals(2010 to 2019, TimelineBands.range(2010, TimelineGroup.DECADE))
        assertEquals(2019 to 2019, TimelineBands.range(2019, TimelineGroup.YEAR))
        assertNull(TimelineBands.range(2019, TimelineGroup.NONE))
    }

    // DEB-11100 (DEB-11072 FR-9) — On this day.
    private fun otd(today: CalendarDay, vararg c: MediaCard) = TimelineOnThisDay.band(c.toList(), today).map { it.card.id to it.yearsAgo }

    @Test fun `On this day holds day-precision videos on today's month and day in an earlier year, newest first with years ago`() {
        val items = listOf(
            card("a", "2019-07-14"), card("b", "2023-07-14"), card("c", "2016-07-14"), card("same-year", "2026-07-14"), card("later-year", "2030-07-14"),
            card("other-day", "2019-07-15"), card("other-month", "2019-08-14"), card("month-only", "2019-07"), card("year-only", "2019"), card("none", null),
        )
        assertEquals(listOf("b" to 3, "a" to 7, "c" to 10), TimelineOnThisDay.band(items, CalendarDay(2026, 7, 14)).map { it.card.id to it.yearsAgo })
    }

    @Test fun `On this day is empty on a date with no match so the band is not drawn`() {
        assertEquals(emptyList(), otd(CalendarDay(2026, 1, 2), card("a", "2019-07-14"), card("b", "2019")))
    }

    @Test fun `a 29 February video shows on 28 February in a year that is not a leap year, and on 29 February in one that is`() {
        val leapDay = card("leap", "2016-02-29")
        assertEquals(listOf("leap" to 10), otd(CalendarDay(2026, 2, 28), leapDay))
        assertEquals(emptyList(), otd(CalendarDay(2028, 2, 28), leapDay), "a leap year keeps it for the 29th")
        assertEquals(listOf("leap" to 12), otd(CalendarDay(2028, 2, 29), leapDay))
        assertEquals(listOf("feb" to 7, "leap" to 10), otd(CalendarDay(2026, 2, 28), leapDay, card("feb", "2019-02-28")), "both on 28 February, newest first")
    }

    @Test fun `On this day is the same whatever the Order and Group, and its videos stay in their own bands`() {
        val items = listOf(card("a", "2019-07-14"), card("b", "2023-07-14"), card("c", "2016-03-02"))
        val today = CalendarDay(2026, 7, 14)
        val before = TimelineOnThisDay.band(items, today)
        TimelineGroup.entries.forEach { g -> TimelineOrder.entries.forEach { o -> TimelineBands.bands(items, o, g) } }
        assertEquals(before, TimelineOnThisDay.band(items, today))
        assertEquals(listOf("y2023", "y2019", "y2016"), TimelineBands.bands(items, TimelineOrder.NEWEST, TimelineGroup.YEAR).map { it.id })
    }
}
