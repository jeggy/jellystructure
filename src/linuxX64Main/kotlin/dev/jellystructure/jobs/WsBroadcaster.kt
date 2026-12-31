package dev.jellystructure.jobs

import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.concurrent.AtomicReference

private val json = Json { classDiscriminator = "type" }
private val clientJson = Json { ignoreUnknownKeys = true }

/** DEB-11744 (DEB-11476, FR-12.2) — what a page sends up `/ws`: it subscribes to one feature's detail when it opens and unsubscribes when it closes or changes feature. */
@Serializable
private class ClientMessage(val type: String = "", val feature: String? = null)

class WsBroadcaster {
    private val mutex = Mutex()
    private val sessions = mutableSetOf<DefaultWebSocketServerSession>()

    suspend fun register(session: DefaultWebSocketServerSession) = mutex.withLock {
        sessions.add(session)
    }

    suspend fun unregister(session: DefaultWebSocketServerSession) = mutex.withLock {
        featureDetail.remove(session)
        sessions.remove(session)
    }

    /** DEB-11744 (FR-12.2) — the feature each socket has open, if any. A socket never subscribed is never sent `processing_feature_detail`. Guarded by [mutex]. */
    private val featureDetail = HashMap<DefaultWebSocketServerSession, String>()

    suspend fun subscribeFeature(session: DefaultWebSocketServerSession, feature: String) = mutex.withLock { if (session in sessions) featureDetail[session] = feature }

    suspend fun unsubscribeFeature(session: DefaultWebSocketServerSession) = mutex.withLock { featureDetail.remove(session) }

    /** The features some socket has open right now; nothing is built for a feature in none of them. */
    suspend fun subscribedFeatures(): Set<String> = mutex.withLock { featureDetail.values.toSet() }

    /**
     * Applies one text frame a page sent: `{"type":"subscribe_feature_detail","feature":"music"}` (answered at once with the current detail, so the page needs no gap-free
     * ordering between its `GET` and its subscription) or `{"type":"unsubscribe_feature_detail"}`. Anything else is ignored; a feature id that is none drops the subscription.
     * [detailOf] builds the detail for the reply, null for an id that is no feature.
     */
    suspend fun handleClientText(session: DefaultWebSocketServerSession, text: String, detailOf: suspend (String) -> dev.jellystructure.model.FeatureDetail?) {
        if (text.length > MAX_CLIENT_TEXT) return
        val msg = runCatching { clientJson.decodeFromString(ClientMessage.serializer(), text) }.getOrNull() ?: return
        when (msg.type) {
            SUBSCRIBE_FEATURE_DETAIL -> {
                val id = msg.feature
                val detail = id?.let { runCatching { detailOf(it) }.getOrNull() }
                if (id == null || detail == null) { unsubscribeFeature(session); return }
                subscribeFeature(session, id)
                runCatching { session.send(Frame.Text(json.encodeToString<JobEvent>(JobEvent.ProcessingFeatureDetailChanged(detail)))) }
            }
            UNSUBSCRIBE_FEATURE_DETAIL -> unsubscribeFeature(session)
        }
    }

    /** Sends [event] to the sockets that have [feature] open, and to no other. */
    suspend fun broadcastFeatureDetail(feature: String, event: JobEvent) {
        val frame = Frame.Text(json.encodeToString(event))
        val targets = mutex.withLock { featureDetail.filterValues { it == feature }.keys.toList() }
        for (session in targets) {
            runCatching { session.send(frame) }
                .onFailure { mutex.withLock { sessions.remove(session); featureDetail.remove(session) } }
        }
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
        // DEB-11744 (FR-12.2) — the one event that is not for everyone: it goes to the sockets that have its feature open, whoever calls this.
        if (event is JobEvent.ProcessingFeatureDetailChanged) return broadcastFeatureDetail(event.detail.id, event)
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

    companion object {
        const val SUBSCRIBE_FEATURE_DETAIL = "subscribe_feature_detail"
        const val UNSUBSCRIBE_FEATURE_DETAIL = "unsubscribe_feature_detail"
        private const val MAX_CLIENT_TEXT = 512
    }
}
