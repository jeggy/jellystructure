package dev.jellystructure.ravilo.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

/** DEB-9824 (DEB-5839, FR-3) — a cold start decodes the opening profile's snapshot once: Home's seed is the root's copy. */
class ColdStartReadTest {
    private class Stored(private val values: MutableMap<String, Any> = mutableMapOf()) {
        val reads = mutableListOf<String>()
        operator fun set(userId: String, value: Any?) { if (value == null) values.remove(userId) else values[userId] = value }
        fun read(userId: String): Any? { reads += userId; return values[userId] }
    }

    private val a1 = Any()
    private val a2 = Any()
    private val b1 = Any()

    @Test
    fun theSecondReadOfTheSameProfileIsTheFirstOnesCopy() {
        val stored = Stored(mutableMapOf("user-a" to a1))
        val cold = ColdStartRead<Any>()
        assertSame(a1, cold.read("user-a", stored::read))
        assertSame(a1, cold.read("user-a", stored::read))
        assertEquals(listOf("user-a"), stored.reads)
    }

    @Test
    fun aProfileWithNothingStoredIsNotReadTwiceEither() {
        val stored = Stored()
        val cold = ColdStartRead<Any>()
        assertNull(cold.read("user-a", stored::read))
        assertNull(cold.read("user-a", stored::read))
        assertEquals(listOf("user-a"), stored.reads)
    }

    @Test
    fun theCopyIsHandedOutOnce() {
        val stored = Stored(mutableMapOf("user-a" to a1))
        val cold = ColdStartRead<Any>()
        cold.read("user-a", stored::read)
        cold.read("user-a", stored::read)
        stored["user-a"] = a2
        assertSame(a2, cold.read("user-a", stored::read))
        assertSame(a2, cold.read("user-a", stored::read))
        assertEquals(listOf("user-a", "user-a", "user-a"), stored.reads)
    }

    @Test
    fun anotherProfileReadsItsOwnAndTheCopyIsDropped() {
        val stored = Stored(mutableMapOf("user-a" to a1, "user-b" to b1))
        val cold = ColdStartRead<Any>()
        assertSame(a1, cold.read("user-a", stored::read))
        assertSame(b1, cold.read("user-b", stored::read))
        stored["user-a"] = a2
        assertSame(a2, cold.read("user-a", stored::read))
        assertSame(b1, cold.read("user-b", stored::read))
        assertEquals(listOf("user-a", "user-b", "user-a", "user-b"), stored.reads)
    }

    @Test
    fun aSaveOrAClearSinceTheFirstReadIsReadFromWhatIsStored() {
        val stored = Stored(mutableMapOf("user-a" to a1))
        val cold = ColdStartRead<Any>()
        assertSame(a1, cold.read("user-a", stored::read))
        cold.written()
        stored["user-a"] = null
        assertNull(cold.read("user-a", stored::read))
        assertEquals(listOf("user-a", "user-a"), stored.reads)
    }

    @Test
    fun aFirstReadAfterAWriteIsNeverKept() {
        val stored = Stored(mutableMapOf("user-a" to a1))
        val cold = ColdStartRead<Any>()
        cold.written()
        assertSame(a1, cold.read("user-a", stored::read))
        stored["user-a"] = a2
        assertSame(a2, cold.read("user-a", stored::read))
    }
}
