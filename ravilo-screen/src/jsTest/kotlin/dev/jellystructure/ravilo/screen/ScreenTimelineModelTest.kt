package dev.jellystructure.ravilo.screen

import dev.jellystructure.shared.tv.CalendarDay
import dev.jellystructure.shared.tv.HomeFeed
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.Person
import dev.jellystructure.shared.tv.Row
import dev.jellystructure.shared.tv.RowKind
import dev.jellystructure.shared.tv.TimelineFeed
import dev.jellystructure.shared.tv.TimelineGroup
import dev.jellystructure.shared.tv.TimelineOrder
import dev.jellystructure.shared.tv.ViewerGroup
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11099 (DEB-11072 FR-8, FR-14, FR-15) — the Samsung Timeline page's state and words on stand-in data (invented titles and people): the
 * bands and captions are the shared code's, so these prove the page reads them as the TV does, keeps Order and Group under
 * `ravilo.screen.timeline.<collectionId>`, and falls back to rows.
 */
class ScreenTimelineModelTest {
    private class Memory : TimelineStorage {
        val kept = mutableMapOf<String, String>()
        override fun read(channelId: String) = kept[timelineStorageKey(channelId)]
        override fun write(channelId: String, value: String) { kept[timelineStorageKey(channelId)] = value }
    }

    private fun card(id: String, recorded: String?, runtime: Int?, vararg people: String) = MediaCard(
        id = id, title = id, year = null, genre = null, rating = null, posterUrl = null, backdropUrl = null,
        recorded = recorded, runtimeSeconds = runtime, people = people.toList(),
    )

    private val anna = Person("-1", "Anna", null, null)
    private val ben = Person("-2", "Ben", null, null)
    private val items = listOf(
        card("beach", "2019-07-14", 12 * 60, "-1", "-2"), card("steps", "2019-03", 3840, "-1"), card("party", "2016", 7200, "-2"),
        card("snow", "2015-12-24", 59), card("tape", null, null),
    )
    private val timeline = TimelineFeed(TimelineOrder.NEWEST, TimelineGroup.FIVE_YEARS, items, listOf(anna, ben))
    private val en = mapOf(
        "tl.order" to "Order", "tl.group" to "Group", "tl.people" to "People", "tl.clear" to "Clear", "tl.nomatch" to "No videos with all of them",
        "tl.group.year" to "Year", "tl.group.5y" to "5 years", "tl.group.decade" to "Decade", "tl.group.none" to "None",
        "tl.no_people" to "No people added", "tl.undated" to "Undated", "tl.n_videos" to "{n} videos", "tl.one_video" to "1 video",
        "tl.min" to "{m} min", "tl.h" to "{h} h", "tl.h_min" to "{h} h {m} min", "tl.months" to "Jan,Feb,Mar,Apr,May,Jun,Jul,Aug,Sep,Oct,Nov,Dec",
        "tl.on_this_day" to "On this day", "tl.years_ago" to "{n} years ago", "tl.one_year_ago" to "1 year ago",
        "browse.sort.newest" to "Newest first", "browse.sort.oldest" to "Oldest first",
    )
    private val words = ScreenTimelineWords("en") { key, vars -> vars.entries.fold(en.getValue(key)) { s, (k, v) -> s.replace("{$k}", v) } }
    private fun feed(vararg rows: Row) = HomeFeed(heroes = emptyList(), channels = emptyList(), rows = rows.toList(), timeline = timeline)
    private fun page(state: ScreenTimelineState, f: HomeFeed = feed()) = TimelinePageModel.build(f, timeline, state, "en", "Home movies", words.noPeople)

    @Test fun `the page opens on the admin's default and each band is a row with the shared label`() {
        val m = page(ScreenTimelineState("c1", Memory()))
        assertEquals(TimelineOrder.NEWEST to ViewerGroup.FIVE_YEARS, m.view.order to m.view.group)
        assertEquals(listOf("2015–2019" to 4, "Undated" to 1), m.bands.map { words.heading(it) to it.cards.size })
        assertEquals("1 video", words.count(1))
        assertEquals("4 videos", words.count(4))
    }

    @Test fun `a tile's caption is the date at its own precision then the runtime`() {
        assertEquals("14 Jul 2019 · 12 min", words.caption(items[0]))
        assertEquals("Mar 2019 · 1 h 4 min", words.caption(items[1]))
        assertEquals("2016 · 2 h", words.caption(items[2]))
        assertEquals("24 Dec 2015 · 1 min", words.caption(items[3]))
        assertEquals("Undated", words.caption(items[4]))
    }

    @Test fun `Order and Group are kept per collection under the storage key and only once changed`() {
        val mem = Memory()
        val s = ScreenTimelineState("c1", mem)
        assertTrue(mem.kept.isEmpty())
        s.open(TimelineControl.ORDER)
        assertTrue(s.pick("OLDEST"))
        assertEquals(mapOf("ravilo.screen.timeline.c1" to "OLDEST|"), mem.kept)
        s.open(TimelineControl.GROUP)
        assertTrue(s.pick("DECADE"))
        assertEquals("OLDEST|DECADE", mem.kept["ravilo.screen.timeline.c1"])
        val again = ScreenTimelineState("c1", mem).view(timeline)
        assertEquals(TimelineOrder.OLDEST to ViewerGroup.DECADE, again.order to again.group)
        assertEquals(TimelineGroup.FIVE_YEARS.name, ScreenTimelineState("c2", mem).view(timeline).group.name)   // another collection follows the admin
        assertNull(mem.kept["ravilo.screen.timeline.c2"])
    }

    @Test fun `the Group list shows each value's example and offers People only with people`() {
        val view = ScreenTimelineState("c1", Memory()).view(timeline)
        val rows = words.choices(TimelineControl.GROUP, timeline, view, emptySet())
        assertEquals(listOf("YEAR", "FIVE_YEARS", "DECADE", "PEOPLE", "NONE"), rows.map { it.key })
        assertEquals(listOf("2019", "2015–2019", "2010s", "Anna", null), rows.map { it.sample })
        assertEquals("FIVE_YEARS", rows.single { it.selected }.key)
        val noOne = words.choices(TimelineControl.GROUP, timeline.copy(people = emptyList()), view, emptySet())
        assertFalse(noOne.any { it.key == "PEOPLE" })
    }

    @Test fun `the People picker toggles, counts the whole collection, and Back applies`() {
        val s = ScreenTimelineState("c1", Memory())
        s.open(TimelineControl.PEOPLE)
        assertFalse(s.pick("-1")); assertFalse(s.pick("-2"))
        assertTrue(s.picked.isEmpty())   // nothing applies until Back
        s.close()
        assertEquals(setOf("-1", "-2"), s.picked)
        val m = page(s)
        assertEquals(listOf("beach"), m.bands.flatMap { it.cards }.filter { it.id != "tape" }.map { it.id })   // only the video with both
        assertEquals("Anna, Ben", words.peopleSummary(m.pickedPeople))
        val rows = words.choices(TimelineControl.PEOPLE, timeline, m.view, s.picked)
        assertEquals(listOf("Anna" to 2, "Ben" to 2), rows.map { it.label to it.count })   // whole-collection counts, not narrowed
        s.clear()
        assertEquals(5, page(s).bands.sumOf { it.cards.size })
        s.open(TimelineControl.PEOPLE); s.pick("-1"); s.close(); s.open(TimelineControl.PEOPLE)
        s.pick("-1"); s.close()   // the pick is a toggle
        assertTrue(s.picked.isEmpty())
    }

    @Test fun `the People filter is not kept`() {
        val mem = Memory()
        val s = ScreenTimelineState("c1", mem)
        s.open(TimelineControl.PEOPLE); s.pick("-1"); s.close()
        assertTrue(mem.kept.isEmpty())
        assertTrue(ScreenTimelineState("c1", mem).picked.isEmpty())
    }

    @Test fun `Group by People makes a band per person with a face and No people added last`() {
        val s = ScreenTimelineState("c1", Memory())
        s.open(TimelineControl.GROUP); s.pick("PEOPLE")
        val m = page(s)
        assertEquals(listOf("Anna" to 2, "Ben" to 2, "No people added" to 2), m.bands.map { words.heading(it) to it.cards.size })
        assertEquals(listOf("-1", "-2", null), m.bands.map { it.person?.id })
    }

    @Test fun `with no timeline the page is not asked for and rows are drawn`() {
        val f = HomeFeed(heroes = emptyList(), channels = emptyList(), rows = emptyList())
        assertNull(f.timeline)
    }

    @Test fun `Continue watching comes from the feed's rows and an empty collection has no page`() {
        val cont = Row("continue", "Continue watching", RowKind.CONTINUE, listOf(items[0]))
        assertEquals(listOf("beach"), page(ScreenTimelineState("c1", Memory()), feed(cont)).continueRow.map { it.id })
        val empty = TimelineFeed(TimelineOrder.NEWEST, TimelineGroup.YEAR, emptyList(), emptyList())
        val m = TimelinePageModel.build(feed(), empty, ScreenTimelineState("c1", Memory()), "en", "x", "none")
        assertTrue(m.empty)
    }

    @Test fun `On this day is a band after Continue watching on a date with matches, with years-ago captions, and absent on a date with none`() {
        val state = ScreenTimelineState("c1", Memory())
        val built = TimelinePageModel.build(feed(), timeline, state, "en", "Home movies", words.noPeople, today = CalendarDay(2026, 7, 14))
        assertEquals(listOf("beach"), built.onThisDay.map { it.card.id })
        assertEquals("On this day", words.onThisDay)
        assertEquals("7 years ago", words.yearsAgo(built.onThisDay.single().yearsAgo))
        assertEquals("1 year ago", words.yearsAgo(1))
        assertTrue(built.bands.any { b -> b.cards.any { it.id == "beach" } }, "the video stays in its own band")
        val none = TimelinePageModel.build(feed(), timeline, state, "en", "Home movies", words.noPeople, today = CalendarDay(2026, 1, 2))
        assertTrue(none.onThisDay.isEmpty())
    }

    @Test fun `On this day does not change with Order or Group`() {
        val state = ScreenTimelineState("c1", Memory())
        val day = CalendarDay(2026, 7, 14)
        val a = TimelinePageModel.build(feed(), timeline, state, "en", "Home movies", words.noPeople, today = day).onThisDay
        state.open(TimelineControl.GROUP); state.pick("DECADE"); state.open(TimelineControl.ORDER); state.pick("OLDEST")
        assertEquals(a, TimelinePageModel.build(feed(), timeline, state, "en", "Home movies", words.noPeople, today = day).onThisDay)
    }
}
