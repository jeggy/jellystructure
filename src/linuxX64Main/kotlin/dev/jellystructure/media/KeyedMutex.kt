package dev.jellystructure.media

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One [Mutex] per key: work under the same key runs one at a time, work under different keys does not wait on each other. */
class KeyedMutex {
    private val guard = Mutex()
    private val locks = HashMap<String, Mutex>()

    suspend fun <T> withLock(key: String, block: suspend () -> T): T {
        val lock = guard.withLock { locks.getOrPut(key) { Mutex() } }
        return lock.withLock { block() }
    }
}
