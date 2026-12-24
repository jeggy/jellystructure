package dev.jellystructure.ravilo.castv2

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndIncrement
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * R330 (FR-R330-1) — one sender's conversation with one Cast device, over any [CastTransport]:
 *
 * - [start] opens the platform connection (`CONNECT` to `receiver-0`), starts reading, and pings every
 *   [heartbeatMs]; [maxMissedPongs] pings without any answer close the session (dev review 4: CAF drops a quiet
 *   sender after ~10 s, so three missed 5 s pings is the right rule). Any message from the device counts as an
 *   answer, and a `PING` from it is answered with `PONG`.
 * - [appAvailable] asks `GET_APP_AVAILABILITY` (D2); [launchOrJoin] joins [appId] when it already runs (FR-R330-4)
 *   and otherwise `LAUNCH`es it — replacing whatever ran, the sheet having asked first — then `CONNECT`s to its
 *   transport and asks the media channel for its status.
 * - Media commands carry the last `MEDIA_STATUS`'s `mediaSessionId`; our own channel ([CastNamespaces.RAVILO])
 *   is carried as it is, both ways.
 *
 * The app closing or being replaced by another sender's app ends the session ([closedReason]). Nothing here knows
 * what Ravilo plays; `CastSenderDesktop` (ravilo-ui) turns it into the `CastSender` seam.
 */
class CastSession(
    private val transport: CastTransport,
    val appId: String,
    parent: CoroutineScope,
    private val senderId: String = DEFAULT_SENDER,
    private val heartbeatMs: Long = 5_000L,
    private val maxMissedPongs: Int = 3,
    private val requestTimeoutMs: Long = 10_000L,
    /** After a LAUNCH that was not answered with the app: how often, and how many times, the device is asked for it. */
    private val launchPollMs: Long = 2_000L,
    private val launchPolls: Int = 10,
) {
    enum class State { CONNECTING, CONNECTED, JOINED, CLOSED }

    private val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]))
    private val outbox = Channel<() -> CastMessage>(Channel.UNLIMITED)
    private val reader = CastFrameReader()
    private val lock = Mutex()
    private val pending = mutableMapOf<Int, CompletableDeferred<JsonObject>>()
    /**
     * DEB-10590 — handed out without suspending: a request is queued by the call that asks for it, so frames leave in the order they
     * were asked for. A LOAD queued from a job of its own went out behind the sync `pause` its caller sent after it.
     */
    @OptIn(ExperimentalAtomicApi::class)
    private val nextRequestId = AtomicInt(1)
    private var unanswered = 0

    private val _state = MutableStateFlow(State.CONNECTING)
    val state: StateFlow<State> = _state.asStateFlow()
    private val _receiver = MutableStateFlow<CastReceiverStatus?>(null)
    val receiver: StateFlow<CastReceiverStatus?> = _receiver.asStateFlow()
    private val _media = MutableStateFlow<CastMediaStatus?>(null)
    val media: StateFlow<CastMediaStatus?> = _media.asStateFlow()
    private val _mediaRaw = MutableSharedFlow<CastMediaStatus>(extraBufferCapacity = 64)
    /** DEB-2312 — every `MEDIA_STATUS` as it arrives, before [media] drops an identical one (a StateFlow does). */
    val mediaArrivals: SharedFlow<CastMediaStatus> = _mediaRaw.asSharedFlow()
    private val _mediaFrames = MutableSharedFlow<String>(extraBufferCapacity = 64)
    /**
     * DEB-2456 (FR-R330-7c) — every media-channel frame that is not a `MEDIA_STATUS` with a media session (an empty
     * `status`, `INVALID_REQUEST`, `LOAD_FAILED`, anything else), as `<type> <the frame's start>`: for the log only, so a
     * report can say whether CAF answered at all.
     */
    val mediaFrames: SharedFlow<String> = _mediaFrames.asSharedFlow()
    private val _loadRefused = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    /**
     * DEB-8996 (FR-R372-2a) — the receiver refused the LATEST `LOAD` this session sent: a `LOAD_FAILED` or `INVALID_REQUEST` that
     * answers its request id. A refusal of an older LOAD (a newer one replaced it) and a `LOAD_CANCELLED` say nothing here.
     */
    val loadRefused: SharedFlow<Unit> = _loadRefused.asSharedFlow()
    @kotlin.concurrent.Volatile private var lastLoadId = 0
    private val _custom = MutableSharedFlow<String>(extraBufferCapacity = 64)
    /** Every payload the app sent on [CastNamespaces.RAVILO]. */
    val custom: SharedFlow<String> = _custom.asSharedFlow()
    private val _notes = MutableSharedFlow<String>(extraBufferCapacity = 64)
    /** Every payload the app sent on [CastNamespaces.RAVILO_LOG] — for the log only (289). */
    val notes: SharedFlow<String> = _notes.asSharedFlow()

    /** The app this session joined, once [launchOrJoin] succeeded. */
    var app: CastApp? = null
        private set
    var closedReason: String? = null
        private set
    /**
     * DEB-3670 (FR-R330-3a) — the device's own answer, a receiver status that lists the applications, said our session
     * is gone ([closedReason] is *replaced by another app* or *the app ended*). Nothing else the device does ends a
     * session for good: a `CLOSE`, its TCP closing, silence and a failed send are a dropped connection.
     */
    var appGone: Boolean = false
        private set
    private var lastPingAt: TimeMark? = null
    private var lastFrameAt: TimeMark? = null

    fun start() {
        scope.launch { for (m in outbox) runCatching { transport.send(m().frame()) }.onFailure { close("send failed") } }
        scope.launch {
            try {
                for (chunk in transport.incoming) for (m in reader.feed(chunk)) dispatch(m)
            } catch (e: Exception) {
                close("unreadable stream: ${e.message}")
            }
            close("the device closed the connection")
        }
        post(CastNamespaces.CONNECTION, PLATFORM_RECEIVER, obj("type" to "CONNECT"))
        scope.launch {
            while (isActive) {
                delay(heartbeatMs)
                if (unanswered >= maxMissedPongs) { close("no answer to $maxMissedPongs pings"); break }
                unanswered++
                lastPingAt = TimeSource.Monotonic.markNow()
                post(CastNamespaces.HEARTBEAT, PLATFORM_RECEIVER, obj("type" to "PING"))
            }
        }
        _state.value = State.CONNECTED
    }

    // ── questions ──

    /** DEB-3670 — the device has answered a `GET_STATUS` of ours at least once: a "not running" after it is the device's word. */
    var statusAnswered: Boolean = false
        private set

    suspend fun requestReceiverStatus(): CastReceiverStatus? =
        request(CastNamespaces.RECEIVER, PLATFORM_RECEIVER, obj("type" to "GET_STATUS"))?.let(CastParse::receiverStatus)
            ?.also { statusAnswered = true }

    /** D2 — whether [appId] can run on this device at all. */
    suspend fun appAvailable(): Boolean = appAvailableOrNull() ?: false

    /** As [appAvailable], but null when the device gave no answer in time — not a "no", and not to be remembered as one. */
    suspend fun appAvailableOrNull(): Boolean? =
        request(CastNamespaces.RECEIVER, PLATFORM_RECEIVER, obj("type" to "GET_APP_AVAILABILITY", "appId" to listOf(appId)))
            ?.let { CastParse.available(it, appId) }

    /** FR-R330-3/4 — joins [appId] when it runs, else launches it; true once its transport is connected. */
    suspend fun launchOrJoin(): Boolean {
        val running = (requestReceiverStatus() ?: return false).apps.firstOrNull { it.appId == appId }
        var target = running
        if (target == null) {
            val answer = request(CastNamespaces.RECEIVER, PLATFORM_RECEIVER, obj("type" to "LAUNCH", "appId" to appId))
            if (answer != null && CastParse.type(answer) == "LAUNCH_ERROR") return false
            target = answer?.let(CastParse::receiverStatus)?.apps?.firstOrNull { it.appId == appId }
            // A TV asleep wakes for the launch and answers late — after the request has given up, or with a status
            // from before the app was up. The app is asked for until it is there (found on a BRAVIA, 2026-09-30: the
            // receiver came up on the TV while the sender had already dropped the connection).
            var tries = 0
            while (target == null && tries++ < launchPolls && _state.value != State.CLOSED) {
                delay(launchPollMs)
                target = requestReceiverStatus()?.apps?.firstOrNull { it.appId == appId }
            }
        }
        join(target ?: return false)
        return true
    }

    /** FR-R330-5 — joins [appId] only if it already runs; never launches. */
    suspend fun joinIfRunning(): Boolean {
        val running = requestReceiverStatus()?.apps?.firstOrNull { it.appId == appId } ?: return false
        join(running)
        return true
    }

    private fun join(target: CastApp) {
        app = target
        post(CastNamespaces.CONNECTION, target.transportId, obj("type" to "CONNECT"))
        _state.value = State.JOINED
        requestMediaStatus()
    }

    /**
     * Asks the app for its media status: the receiver answers with a fresh `MEDIA_STATUS`. Done at join, and by the
     * sender when the status it holds has read BUFFERING for too long (DEB-2294). A no-op before an app is joined.
     */
    fun requestMediaStatus() {
        val a = app ?: return
        postRequest(CastNamespaces.MEDIA, a.transportId, obj("type" to "GET_STATUS"))
    }

    // ── commands ──

    /**
     * `LOAD` on the media channel; [media] and [customData] are the caller's (FR-R330-3). R359 (FR-R359-7): returns the
     * frame's size in bytes (0 when no app is joined), for the caller's log.
     */
    fun load(media: JsonObject, currentTimeSec: Double, autoplay: Boolean, customData: JsonObject?): Int {
        val a = app ?: return 0
        val body = castLoadBody(a.sessionId, media, currentTimeSec, autoplay, customData)
        val id = requestId()
        lastLoadId = id
        post(CastNamespaces.MEDIA, a.transportId, JsonObject(body + ("requestId" to JsonPrimitive(id))))
        return castFrameBytes(a.transportId, CastNamespaces.MEDIA, body, senderId)
    }

    fun play() = mediaCommand("PLAY")
    fun pause() = mediaCommand("PAUSE")
    fun seek(positionMs: Long) = mediaCommand("SEEK", "currentTime" to positionMs.coerceAtLeast(0L) / 1000.0)
    fun stopMedia() = mediaCommand("STOP")
    fun queueNext() = mediaCommand("QUEUE_NEXT")
    fun queuePrev() = mediaCommand("QUEUE_PREV")
    fun setActiveTracks(ids: List<Long>) = mediaCommand("EDIT_TRACKS_INFO", "activeTrackIds" to ids)

    private fun mediaCommand(type: String, vararg extra: Pair<String, Any?>) {
        val a = app ?: return
        val id = _media.value?.mediaSessionId ?: return
        postRequest(CastNamespaces.MEDIA, a.transportId, obj("type" to type, "mediaSessionId" to id, *extra))
    }

    /**
     * DEB-8494 (FR-4) — a frame on [CastNamespaces.RAVILO_SYNC]. [payload] is built on the sender loop the moment the frame goes to
     * the socket, so a timestamp taken inside it (a ping's `t1`) is the send time and not the time the command was queued.
     */
    fun sendSync(payload: () -> String) {
        val a = app ?: return
        outbox.trySend { CastMessage(senderId, a.transportId, CastNamespaces.RAVILO_SYNC, payload()) }
    }

    /** DEB-8494 (FR-4) — called on the reader loop, synchronously, with every frame the app sent on [CastNamespaces.RAVILO_SYNC]; the caller stamps its own clock (a pong's arrival time). */
    @kotlin.concurrent.Volatile var syncSink: ((String) -> Unit)? = null

    /** Our own channel ([CastNamespaces.RAVILO]): a `CastCommand`, already JSON. */
    fun sendCustom(json: String) {
        val a = app ?: return
        outbox.trySend { CastMessage(senderId, a.transportId, CastNamespaces.RAVILO, json) }
    }

    /** FR-R324-5 — the device's (or group's) volume, 0.0–1.0. */
    fun setVolume(level: Double) =
        postRequest(CastNamespaces.RECEIVER, PLATFORM_RECEIVER, obj("type" to "SET_VOLUME", "volume" to mapOf("level" to level.coerceIn(0.0, 1.0))))

    /** DEB-8494 (FR-8) — mute or unmute the device on the platform receiver, as the remote's mute key does; the level is kept. */
    fun setMuted(muted: Boolean) =
        postRequest(CastNamespaces.RECEIVER, PLATFORM_RECEIVER, obj("type" to "SET_VOLUME", "volume" to mapOf("muted" to muted)))

    /**
     * DEB-1959 (R371, FR-R371-4/-5) — one speaker's own level, 0.0–1.0, and the level the device answers with (its
     * `RECEIVER_STATUS`); null when it gave no answer in time. Needs no app joined: it is the platform receiver's own volume.
     */
    suspend fun setVolumeConfirmed(level: Double): Double? =
        request(CastNamespaces.RECEIVER, PLATFORM_RECEIVER, obj("type" to "SET_VOLUME", "volume" to mapOf("level" to level.coerceIn(0.0, 1.0))))
            ?.let(CastParse::receiverStatus)?.volumeLevel

    /** Stops the app on the device — only ever explicit (FR-R245-10) — and ends the session. */
    fun stopApp() {
        val a = app ?: return close("stopped")
        postRequest(CastNamespaces.RECEIVER, PLATFORM_RECEIVER, obj("type" to "STOP", "sessionId" to a.sessionId))
        scope.launch { delay(300); close("stopped") }
    }

    /** Leaves the device as it is (the app plays on) and closes the connection. */
    fun close(reason: String = "closed") {
        if (_state.value == State.CLOSED) return
        closedReason = reason
        _state.value = State.CLOSED
        app?.let { outbox.trySend { CastMessage(senderId, it.transportId, CastNamespaces.CONNECTION, obj("type" to "CLOSE").toString()) } }
        val later = scope.launch {
            delay(50)   // let the CLOSE go out
            teardown()
        }
        // The owner's scope is already gone (a timeout around the whole conversation): nothing will run later.
        if (later.isCancelled) teardown()
    }

    private fun teardown() {
        runCatching { transport.close() }
        pending.values.toList().forEach { it.cancel() }
        outbox.close()
        scope.cancel()
    }

    // ── the wire ──

    private fun post(namespace: String, destination: String, body: JsonObject) {
        outbox.trySend { CastMessage(senderId, destination, namespace, body.toString()) }
    }

    @OptIn(ExperimentalAtomicApi::class)
    private fun requestId(): Int = nextRequestId.fetchAndIncrement()

    private fun postRequest(namespace: String, destination: String, body: JsonObject) {
        post(namespace, destination, JsonObject(body + ("requestId" to JsonPrimitive(requestId()))))
    }

    private suspend fun request(namespace: String, destination: String, body: JsonObject): JsonObject? {
        if (_state.value == State.CLOSED) return null
        val answer = CompletableDeferred<JsonObject>()
        val id = requestId()
        lock.withLock { pending[id] = answer }
        post(namespace, destination, JsonObject(body + ("requestId" to JsonPrimitive(id))))
        return try {
            withTimeoutOrNull(requestTimeoutMs) { answer.await() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            null
        } finally {
            lock.withLock { pending.remove(id) }
        }
    }

    /** DEB-3670 (FR-R330-3f) — `last ping 14.2 s ago · last frame 9.8 s ago`: what shows a heartbeat that was napped. */
    fun silenceNote(): String = "last ping ${agoNote(lastPingAt)} · last frame ${agoNote(lastFrameAt)}"

    private fun agoNote(at: TimeMark?): String = at?.let { "${it.elapsedNow().inWholeMilliseconds / 100 / 10.0} s ago" } ?: "never"

    private suspend fun dispatch(m: CastMessage) {
        unanswered = 0
        lastFrameAt = TimeSource.Monotonic.markNow()
        if (m.destinationId != senderId && m.destinationId != "*") return
        val body = parsePayload(m.payloadUtf8)
        when (m.namespace) {
            CastNamespaces.HEARTBEAT -> if (body != null && CastParse.type(body) == "PING") post(CastNamespaces.HEARTBEAT, m.sourceId, obj("type" to "PONG"))
            CastNamespaces.CONNECTION -> if (body != null && CastParse.type(body) == "CLOSE") {
                // DEB-3670 (FR-R330-3a) — a CLOSE means the device dropped THIS connection (CAF sends one to a sender it
                // thinks has gone quiet), not that our app ended: the receiver's status says that. A drop, then.
                if (m.sourceId == PLATFORM_RECEIVER || m.sourceId == app?.transportId) {
                    val source = if (m.sourceId == PLATFORM_RECEIVER) PLATFORM_RECEIVER else "transport"
                    val code = body["reasonCode"]?.let { (it as? JsonPrimitive)?.intOrNull }?.let { ", reasonCode $it" } ?: ""
                    close("the device closed the connection (CLOSE from $source$code)")
                }
            }
            CastNamespaces.RECEIVER -> if (body != null && CastParse.type(body) == "RECEIVER_STATUS") {
                val status = CastParse.receiverStatus(body)
                _receiver.value = status
                // Another sender launched something else: ours is gone (FR-R330-4's other side).
                val joined = app
                // 2026-10-05 — the receiver ending on its own (the last song of a queue) left nothing but the idle
                // screen and was logged as *replaced by another app*; only another sender's app is a replacement.
                // DEB-3670 — and only a status that LISTS the applications can say so: one without the key is silent on them.
                if (joined != null && status != null && status.appsListed && status.apps.none { it.sessionId == joined.sessionId }) {
                    appGone = true
                    close(if (status.apps.all { it.appId == BACKDROP_APP_ID }) "the app ended" else "replaced by another app")
                }
            }
            CastNamespaces.MEDIA -> if (body != null) {
                val read = if (CastParse.type(body) == "MEDIA_STATUS") CastParse.mediaStatus(body) else null
                if (read == null) _mediaFrames.tryEmit(castMediaFrameNote(body))
                if (castLoadRefusal(body, lastLoadId)) _loadRefused.tryEmit(Unit)
                if (CastParse.type(body) == "MEDIA_STATUS") {
                    read?.let { _mediaRaw.tryEmit(it) }
                    _media.value = read?.withMediaFrom(_media.value)
                }
            }
            CastNamespaces.RAVILO -> m.payloadUtf8?.let { _custom.tryEmit(it) }
            CastNamespaces.RAVILO_LOG -> m.payloadUtf8?.let { _notes.tryEmit(it) }
            CastNamespaces.RAVILO_SYNC -> m.payloadUtf8?.let { syncSink?.invoke(it) }
        }
        val id = body?.let(CastParse::requestId) ?: return
        if (id == 0) return
        lock.withLock { pending[id] }?.complete(body)
    }
}

/** DEB-8996 — [body] is the receiver refusing the `LOAD` whose request id is [loadId] (a cancelled or replaced one is not a refusal). */
internal fun castLoadRefusal(body: JsonObject, loadId: Int): Boolean =
    loadId != 0 && CastParse.requestId(body) == loadId && CastParse.type(body).let { it == "LOAD_FAILED" || it == "INVALID_REQUEST" }

/** DEB-2456 (FR-R330-7c) — a media frame that carried no media session, as one short line: its type, then its start. */
internal fun castMediaFrameNote(body: JsonObject): String = "${CastParse.type(body) ?: "?"} ${body.toString().take(160)}"

/** The body of a `LOAD` ([CastSession.load]) as it goes out, but for its request id. */
fun castLoadBody(sessionId: String, media: JsonObject, currentTimeSec: Double, autoplay: Boolean, customData: JsonObject?): JsonObject = obj(
    "type" to "LOAD", "sessionId" to sessionId, "media" to media, "autoplay" to autoplay,
    "currentTime" to currentTimeSec, "customData" to customData,
)

/**
 * R359 (FR-R359-1) — the size of the frame [body] goes out in to [destination] on [namespace] (a request id included):
 * what the device's 64 KB ceiling is measured against.
 */
fun castFrameBytes(destination: String, namespace: String, body: JsonObject, senderId: String = DEFAULT_SENDER): Int =
    CastMessage(senderId, destination, namespace, JsonObject(body + ("requestId" to JsonPrimitive(Int.MAX_VALUE))).toString()).frame().size
