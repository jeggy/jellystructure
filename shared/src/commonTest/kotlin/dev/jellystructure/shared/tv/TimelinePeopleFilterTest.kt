package dev.jellystructure.shared.tv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * DEB-11098 (DEB-11072 FR-14, FR-15) — the People filter's every-picked-person rule and Group by People's bands. Stand-in people and titles only.
 */
class TimelinePeopleFilterTest {
    private fun card(id: String, recorded: String?, vararg people: String) = MediaCard(
        id = id, title = id, year = recorded?.take(4)?.toIntOrNull(), genre = null, rating = null,
        posterUrl = null, backdropUrl = null, recorded = recorded, people = people.toList(),
    )
    private fun person(id: String, name: String) = Person(id, name, null, null)

    private val anna = person("-1", "Anna")
    private val ben = person("-2", "Ben")
    private val clara = person("-3", "Clara")
    private val cards = listOf(
        card("beach", "2019-07-14", "-1", "-2"), card("steps", "2019-03", "-1"), card("party", "2016", "-2", "-3"),
        card("snow", "2015-12-24", "-1", "-2", "-3"), card("tape", null, "-3"), card("blank", "2001"),
    )

    @Test fun `no pick leaves every video`() = assertEquals(cards, TimelinePeople.filter(cards, emptySet()))

    @Test fun `two picks keep only the videos with both and bands and counts follow`() {
        val f = TimelinePeople.filter(cards, setOf("-1", "-2"))
        assertEquals(listOf("beach", "snow"), f.map { it.id })
        val b = TimelineBands.bands(f, TimelineOrder.NEWEST, TimelineGroup.FIVE_YEARS)
        assertEquals(listOf("f2015" to 2), b.map { it.id to it.cards.size })
    }

    @Test fun `a pick that leaves nothing is empty`() {
        assertEquals(emptyList(), TimelinePeople.filter(cards, setOf("-1", "-3", "-9")))
    }

    @Test fun `counts are over the whole collection`() {
        assertEquals(mapOf("-1" to 3, "-2" to 3, "-3" to 3), TimelinePeople.counts(cards))
    }

    @Test fun `summary names two then plus n`() {
        assertNull(TimelinePeople.summary(emptyList()))
        assertEquals("Anna, Ben", TimelinePeople.summary(listOf("Anna", "Ben")))
        assertEquals("Anna, Ben +1", TimelinePeople.summary(listOf("Anna", "Ben", "Clara")))
    }

    @Test fun `people bands follow the people list and a video sits in each band with No people added last`() {
        val b = TimelinePeople.bands(cards, listOf(ben, anna, clara), TimelineOrder.NEWEST)
        assertEquals(listOf("p-2", "p-1", "p-3", "nopeople"), b.map { it.id })
        assertEquals(listOf("beach", "party", "snow"), b[0].cards.map { it.id })
        assertEquals(listOf("beach", "steps", "snow"), b[1].cards.map { it.id })
        assertEquals(listOf("party", "snow", "tape"), b[2].cards.map { it.id })   // undated last
        assertEquals(listOf("blank"), b[3].cards.map { it.id })
        assertNull(b[3].person)
    }

    @Test fun `oldest first reverses inside a band but not the bands and undated stay last`() {
        val b = TimelinePeople.bands(cards, listOf(anna, clara), TimelineOrder.OLDEST)
        assertEquals(listOf("p-1", "p-3", "nopeople"), b.map { it.id })
        assertEquals(listOf("snow", "steps", "beach"), b[0].cards.map { it.id })
        assertEquals(listOf("snow", "party", "tape"), b[1].cards.map { it.id })
    }

    @Test fun `no people added is dropped when empty and a picked person still has a band`() {
        val f = TimelinePeople.filter(cards, setOf("-1", "-2"))
        val b = TimelinePeople.bands(f, listOf(anna, ben, clara), TimelineOrder.NEWEST)
        assertEquals(listOf("p-1", "p-2", "p-3"), b.map { it.id })   // Clara is on `snow`
        assertEquals(emptyList(), TimelinePeople.bands(emptyList(), listOf(anna), TimelineOrder.NEWEST))
    }
}
