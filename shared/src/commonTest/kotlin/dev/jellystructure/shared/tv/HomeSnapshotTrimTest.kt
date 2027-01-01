package dev.jellystructure.shared.tv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

/** DEB-11831 (FR-4) — an over-cap Home feed is trimmed, never skipped. The encoding is a stand-in: one char per card, so sizes are exact. */
class HomeSnapshotTrimTest {
    private fun card(i: Int) = MediaCard(id = "c$i", title = "Invented $i", year = null, genre = null, rating = null, posterUrl = null, backdropUrl = null)
    private fun row(id: String, cards: Int) = Row(id = id, title = id, items = (0 until cards).map(::card))
    private fun feed(vararg rows: Row) = HomeFeed(heroes = emptyList(), channels = emptyList(), rows = rows.toList())
    private val encode: (HomeFeed) -> String = { f -> "x".repeat(f.rows.sumOf { it.items.size }) }

    @Test fun aFeedUnderTheCapIsReturnedUnchanged() {
        val f = feed(row("a", 50))
        assertSame(f, trimToFit(f, encode, 50))
    }

    @Test fun anOverCapFeedIsCutToTwentyCardsARow() {
        val out = assertNotNull(trimToFit(feed(row("a", 50), row("b", 30)), encode, 40))
        assertEquals(listOf(20, 20), out.rows.map { it.items.size })
        assertEquals(listOf("a", "b"), out.rows.map { it.id })
    }

    @Test fun rowsDropFromTheEndUntilItFits() {
        val out = assertNotNull(trimToFit(feed(row("a", 50), row("b", 50), row("c", 50)), encode, 45))
        assertEquals(listOf("a", "b"), out.rows.map { it.id })
    }

    @Test fun heroesAreKept() {
        val hero = feed(row("a", 50)).copy(heroes = listOf(Hero(item = card(99), taglineKicker = null, backdropUrl = "b", logoUrl = null, badge = null)))
        assertEquals(1, hero.heroes.size)
        val out = assertNotNull(trimToFit(hero, encode, 20))
        assertEquals(hero.heroes, out.heroes)
    }

    @Test fun nullWhenEvenNoRowsDoNotFit() {
        assertNull(trimToFit(feed(row("a", 5)), { "xxxxxxxx" }, 3))
    }
}
