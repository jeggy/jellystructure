package dev.jellystructure.tv

import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.createDatabase
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-5842 (FR-6, FR-10) — a viewer's recent searches on a real database: newest first, ten at most, a repeat is one row that
 * moves to the top, an empty or over-long query is not stored, and one profile never reads or clears another's list.
 */
class RecentSearchStoreTest {
    private lateinit var dbPath: String
    private lateinit var db: JellystructureDb
    private lateinit var store: RecentSearchStore
    private var now = 1_000L

    private val ann = "abc00000000000000000000000000001"
    private val bob = "abc00000000000000000000000000002"

    @BeforeTest
    fun setUp() {
        dbPath = "/tmp/jellystructure-test-recent-search-${getpid()}.db"
        db = createDatabase(dbPath)
        store = RecentSearchStore(db, clock = { now })
    }

    @AfterTest
    fun tearDown() {
        for (suffix in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$suffix") }
    }

    private fun record(user: String, q: String) = store.record(user, q).items.map { it.query }.also { now += 1 }

    @Test
    fun `an empty profile has an empty list`() {
        assertEquals(emptyList(), store.list(ann).items)
    }

    @Test
    fun `the newest search is first`() {
        record(ann, "first")
        record(ann, "second")
        assertEquals(listOf("third", "second", "first"), record(ann, "third"))
        assertEquals(listOf("third", "second", "first"), store.list(ann).items.map { it.query })
    }

    @Test
    fun `searched_at is the server clock in milliseconds`() {
        now = 5_000L
        assertEquals(5_000L, store.record(ann, "when").items.single().searchedAt)
    }

    @Test
    fun `twelve different searches leave ten newest first`() {
        for (i in 1..12) record(ann, "q$i")
        val list = store.list(ann).items.map { it.query }
        assertEquals((12 downTo 3).map { "q$it" }, list)
        assertEquals(10L, db.recentSearchQueries.countFor(ann).executeAsOne())
    }

    @Test
    fun `the table never holds an eleventh row for a user`() {
        for (i in 1..25) record(ann, "q$i")
        assertEquals(10L, db.recentSearchQueries.countFor(ann).executeAsOne())
    }

    @Test
    fun `a repeat is one row that moves to the top and leaves ten`() {
        for (i in 1..10) record(ann, "q$i")
        assertEquals(10, store.list(ann).items.size)
        val after = record(ann, "q3")
        assertEquals(10, after.size)
        assertEquals("q3", after.first())
        assertEquals(listOf("q3", "q10", "q9", "q8", "q7", "q6", "q5", "q4", "q2", "q1"), after)
    }

    @Test
    fun `a repeat that differs only in case is the same row and the latest text wins`() {
        record(ann, "Harbour Lights")
        val after = record(ann, "harbour LIGHTS")
        assertEquals(listOf("harbour LIGHTS"), after)
    }

    @Test
    fun `the query is stored as typed after trimming`() {
        assertEquals(listOf("spaced out"), record(ann, "   spaced out \n"))
    }

    @Test
    fun `an empty or blank query is not stored and answers the unchanged list`() {
        record(ann, "keep")
        assertEquals(listOf("keep"), record(ann, ""))
        assertEquals(listOf("keep"), record(ann, "    "))
    }

    @Test
    fun `a query over 100 characters is not stored and 100 is`() {
        record(ann, "keep")
        assertEquals(listOf("keep"), record(ann, "x".repeat(101)))
        assertEquals(listOf("x".repeat(100), "keep"), record(ann, "x".repeat(100)))
    }

    @Test
    fun `a user never reads or clears another user's list`() {
        record(ann, "ann one")
        record(bob, "bob one")
        assertEquals(listOf("ann one"), store.list(ann).items.map { it.query })
        assertEquals(listOf("bob one"), store.list(bob).items.map { it.query })
        store.clear(ann)
        assertEquals(emptyList(), store.list(ann).items)
        assertEquals(listOf("bob one"), store.list(bob).items.map { it.query }, "clearing Ann's list leaves Bob's")
    }

    @Test
    fun `the cap is per user`() {
        for (i in 1..10) { record(ann, "a$i"); record(bob, "b$i") }
        assertEquals(10, store.list(ann).items.size)
        assertEquals(10, store.list(bob).items.size)
    }

    @Test
    fun `the user id is read in any form the device may carry it`() {
        val dashed = "abc00000-0000-0000-0000-000000000001"
        record(dashed.uppercase(), "from a phone")
        assertEquals(listOf("from a phone"), store.list(ann).items.map { it.query })
    }

    @Test
    fun `clear empties the list and is idempotent`() {
        record(ann, "gone")
        assertEquals(emptyList(), store.clear(ann).items)
        assertEquals(emptyList(), store.clear(ann).items)
        assertTrue(store.list(ann).items.isEmpty())
    }

    @Test
    fun `two writes in one millisecond keep their order`() {
        store.record(ann, "one")
        store.record(ann, "two")   // the clock did not move
        assertEquals(listOf("two", "one"), store.list(ann).items.map { it.query })
    }
}
