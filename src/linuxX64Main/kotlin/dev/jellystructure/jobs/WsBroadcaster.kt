package dev.jellystructure.jobs

import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlin.concurrent.AtomicReference

private val json = Json { classDiscriminator = "type" }

class WsBroadcaster {
    private val mutex = Mutex()
    private val sessions = mutableSetOf<DefaultWebSocketServerSession>()

    suspend fun register(session: DefaultWebSocketServerSession) = mutex.withLock {
        sessions.add(session)
    }

    suspend fun unregister(session: DefaultWebSocketServerSession) = mutex.withLock {
        sessions.remove(session)
    }

    /** DEB-2197 (FR-12.2) — in-process readers of the event stream (the run card follows the steps through it). Called before the frames go out, so they must stay cheap and never throw. */
    private val observers = AtomicReference<List<(JobEvent) -> Unit>>(emptyList())

    /** DEB-11658 — copy-on-write: `broadcast` iterates the list it read, so an observer added at start-up from another thread can never make that loop throw `ConcurrentModificationException`. */
    fun observe(observer: (JobEvent) -> Unit) {
        while (true) {
            val current = observers.value
            if (observers.compareAndSet(current, current + observer)) return
        }
    }

    /** DEB-2197 (FR-12.2) — whether anyone is listening; the Activity summary is not even built while nobody is. */
    suspend fun hasSubscribers(): Boolean = mutex.withLock { sessions.isNotEmpty() }

    suspend fun broadcast(event: JobEvent) {
        for (o in observers.value) runCatching { o(event) }
        val text = json.encodeToString(event)
        val frame = Frame.Text(text)
        val active = mutex.withLock { sessions.toList() }
        for (session in active) {
            runCatching { session.send(frame) }
                .onFailure { mutex.withLock { sessions.remove(session) } }
        }
    }

    suspend fun closeAll() {
        val all = mutex.withLock { sessions.toList().also { sessions.clear() } }
        for (session in all) {
            runCatching { session.close(CloseReason(CloseReason.Codes.GOING_AWAY, "server shutdown")) }
        }
    }
}
