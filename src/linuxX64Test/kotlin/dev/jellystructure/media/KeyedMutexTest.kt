package dev.jellystructure.media

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-8896 (FR-10.2 of processing-runs-as-nine-features) — two refreshes of one title never overlap, so the second reads the title
 * after the first wrote it; refreshes of two titles do not wait on each other.
 */
class KeyedMutexTest {
    @Test
    fun `runs under one key never overlap and keep their order`() = runBlocking {
        val mutex = KeyedMutex()
        val log = mutableListOf<String>()
        listOf("find", "metadata").map { name ->
            async {
                mutex.withLock("title") { log += "$name start"; delay(50); log += "$name end" }
            }
        }.awaitAll()
        assertEquals(listOf("find start", "find end", "metadata start", "metadata end"), log)
    }

    @Test
    fun `runs under different keys overlap`() = runBlocking {
        val mutex = KeyedMutex()
        val log = mutableListOf<String>()
        listOf("a", "b").map { key ->
            async {
                mutex.withLock(key) { log += "$key start"; delay(50); log += "$key end" }
            }
        }.awaitAll()
        assertTrue(log.indexOf("b start") < log.indexOf("a end"), log.toString())
    }

    @Test
    fun `a failing run releases the key`() = runBlocking {
        val mutex = KeyedMutex()
        runCatching { mutex.withLock("title") { error("boom") } }
        assertEquals("ok", mutex.withLock("title") { "ok" })
    }
}
