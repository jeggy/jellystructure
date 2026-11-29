package dev.jellystructure.tv

import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.createDatabase
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-5840 (FR-1, FR-3) — the hidden-from-Continue-Watching rows on a real database: kept per user, written through, read back by a
 * fresh store, and an entry is hidden only until a play moves its activity past the later of `activity_at` and `hidden_at`.
 */
class ContinueHiddenStoreTest {
    private lateinit var dbPath: String
    private lateinit var db: JellystructureDb
    private var now = 10_000L
    private lateinit var store: ContinueHiddenStore

    private val ann = "abc00000000000000000000000000001"
    private val bob = "abc00000000000000000000000000002"
    private val film = "f1100000000000000000000000000001"

    @BeforeTest
    fun setUp() {
        dbPath = "/tmp/jellystructure-test-continue-hidden-${getpid()}.db"
        db = createDatabase(dbPath)
        store = ContinueHiddenStore(db, clock = { now })
    }

    @AfterTest
    fun tearDown() {
        for (suffix in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$suffix") }
    }

    @Test
    fun `a user with no rows hides nothing`() {
        assertFalse(store.isHidden(ann, film, 1L))
        assertEquals(emptyMap(), store.rowsFor(ann))
    }

    @Test
    fun `a hidden title stays hidden at its own activity and returns once a play moves it past the threshold`() {
        store.hide(ann, film, activityAt = 5_000L)
        assertTrue(store.isHidden(ann, film, 5_000L))
        assertTrue(store.isHidden(ann, film, 4_000L))
        // The threshold is the later of activity_at (5 000) and hidden_at (10 000): a report stamped just after the hide stays hidden.
        assertTrue(store.isHidden(ann, film, 9_999L))
        assertTrue(store.isHidden(ann, film, 10_000L))
        assertFalse(store.isHidden(ann, film, 10_001L))
    }

    @Test
    fun `an activity later than the server clock sets the threshold`() {
        store.hide(ann, film, activityAt = 20_000L)
        assertTrue(store.isHidden(ann, film, 20_000L))
        assertFalse(store.isHidden(ann, film, 20_001L))
    }

    @Test
    fun `a row is per user`() {
        store.hide(ann, film, 1L)
        assertTrue(store.isHidden(ann, film, 1L))
        assertFalse(store.isHidden(bob, film, 1L))
    }

    @Test
    fun `a dashed or upper-case id finds the same row`() {
        store.hide("ABC00000-0000-0000-0000-000000000001", "F1100000-0000-0000-0000-000000000001", 1L)
        assertTrue(store.isHidden(ann, film, 1L))
    }

    @Test
    fun `hiding twice is one row and restore deletes it`() {
        store.hide(ann, film, 1L)
        now = 20_000L
        store.hide(ann, film, 15_000L)
        assertEquals(1, db.continueHiddenQueries.forUser(ann).executeAsList().size)
        assertEquals(ContinueHiddenStore.Hidden(15_000L, 20_000L), store.rowsFor(ann).getValue(film))
        store.restore(ann, film)
        store.restore(ann, film)   // idempotent
        assertFalse(store.isHidden(ann, film, 1L))
        assertEquals(0, db.continueHiddenQueries.forUser(ann).executeAsList().size)
    }

    @Test
    fun `a write goes through to the database and a fresh store reads it back`() {
        store.hide(ann, film, 5_000L)
        val fresh = ContinueHiddenStore(db, clock = { now })
        assertEquals(ContinueHiddenStore.Hidden(5_000L, 10_000L), fresh.rowsFor(ann).getValue(film))
    }

    @Test
    fun `reads after the first never touch the database`() {
        store.hide(ann, film, 5_000L)
        // Remove the row behind the store's back: memory still answers, which is FR-1's "no feed build reads the database".
        db.continueHiddenQueries.remove(ann, film)
        assertTrue(store.isHidden(ann, film, 5_000L))
        store.forget(ann)
        assertFalse(store.isHidden(ann, film, 5_000L))
    }
}
