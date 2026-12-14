package dev.jellystructure.monitor

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.JellyfinDeviceIdentity
import dev.jellystructure.auth.jellyfinAuth
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.log.Logger
import dev.jellystructure.ops.SpinLock
import dev.jellystructure.tv.isQaOwner
import dev.jellystructure.util.isoToEpochSeconds
import io.ktor.client.HttpClient
import io.ktor.client.engine.curl.Curl
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// DEB-8533 (FR-7 (2), FR-8, FR-11) — the other clients' plays, as numbers. Jellyfin announces its sessions over a WebSocket
// (`SessionsStart`), and this keeps **only** what the monitor may show of them: how many are playing, how many of those are
// transcoding, how many distinct devices were active lately, and which of the household's Ravilo devices have a session (for the
// `clients` count). No user, no device, no title and no position of a non-Ravilo session is held, logged or returned.

/** FR-8 — the monitor's own Jellyfin device. Its session is never a client. */
internal const val MONITOR_JELLYFIN_DEVICE_ID = "jellystructure-monitor"

/** FR-11 — a Jellyfin session counts as a client for this long after its last activity. */
internal const val CLIENT_ACTIVE_SEC = 600L

/** FR-8 — how often the poll reads `/Sessions` while the socket is down, and how soon the socket is tried again. */
private const val POLL_EVERY_MS = 10_000L
private const val KEEPALIVE_EVERY_MS = 30_000L

/** What one read of Jellyfin's `Sessions` leaves behind. [raviloActive] holds Jellyfin device ids of Ravilo's own devices only. */
internal data class SessionCounts(
    val playing: Int = 0,
    val transcoding: Int = 0,
    val clients: Int = 0,
    val raviloActive: Set<String> = emptySet(),
)

/** A Ravilo device's Jellyfin device id is `ravilo-<device>-<user>` (`JellyfinDeviceIdentity.forDevice`). */
private const val RAVILO_DEVICE_PREFIX = "ravilo-"

/**
 * FR-7 (2) — Jellyfin's `Sessions` (the `/Sessions` body, or a socket message's `Data`) → the counts.
 *  - **playing**: a session with a `NowPlayingItem`, paused included, whose `DeviceId` is not Ravilo's ([isRavilo]);
 *  - **transcoding**: those of them carrying `TranscodingInfo`;
 *  - **clients**: distinct non-Ravilo `DeviceId`s with a session active in the last [CLIENT_ACTIVE_SEC] (or playing);
 *  - **raviloActive**: the Ravilo `DeviceId`s active in that window, so the caller can count each device once.
 * A QA user's session (FR-10) and the monitor's own are left out of everything.
 */
internal fun countSessions(sessions: JsonArray, isRavilo: (String) -> Boolean, nowSec: Long): SessionCounts {
    var playing = 0
    var transcoding = 0
    val clients = HashSet<String>()
    val ravilo = HashSet<String>()
    for (el in sessions) {
        val o = el as? JsonObject ?: continue
        val deviceId = (o["DeviceId"] as? JsonPrimitive)?.contentOrNull ?: continue
        if (deviceId == MONITOR_JELLYFIN_DEVICE_ID) continue
        if ((o["UserName"] as? JsonPrimitive)?.contentOrNull?.let(::isQaOwner) == true) continue
        val nowPlaying = o["NowPlayingItem"] is JsonObject
        val last = (o["LastActivityDate"] as? JsonPrimitive)?.contentOrNull?.let { isoToEpochSeconds(it) }
        val recent = nowPlaying || (last != null && nowSec - last <= CLIENT_ACTIVE_SEC)
        if (isRavilo(deviceId)) {
            if (recent) ravilo += deviceId
            continue   // a Ravilo play is already one of the Ravilo plays (FR-7 (1)); it is counted once
        }
        if (recent) clients += deviceId
        if (nowPlaying) {
            playing++
            if (o["TranscodingInfo"] is JsonObject) transcoding++
        }
    }
    return SessionCounts(playing, transcoding, clients.size, ravilo)
}

/** [countSessions] over a raw `/Sessions` body; null when it is not a JSON array. */
internal fun countSessionsBody(body: String, isRavilo: (String) -> Boolean, nowSec: Long): SessionCounts? {
    val arr = runCatching { Json.parseToJsonElement(body) as? JsonArray }.getOrNull() ?: return null
    return countSessions(arr, isRavilo, nowSec)
}

/** [countSessions] over one socket message; null for any message that is not `Sessions`. */
internal fun countSessionsMessage(text: String, isRavilo: (String) -> Boolean, nowSec: Long): SessionCounts? {
    val o = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
    if ((o["MessageType"] as? JsonPrimitive)?.contentOrNull != "Sessions") return null
    val data = o["Data"] as? JsonArray ?: return null
    return countSessions(data, isRavilo, nowSec)
}

/**
 * FR-8 — holds one Jellyfin WebSocket on the machine token, as the device [MONITOR_JELLYFIN_DEVICE_ID], and sends `SessionsStart`
 * with `0,2000`. While that socket is down it reads `/Sessions?ActiveWithinSeconds=600` every 10 s and tries the socket again.
 * Separate from `JellyfinSessionBridge` and outside its cap of 16. [setDemand] starts and stops it: an unmonitored server makes no
 * Jellyfin call on its behalf.
 */
class MonitorJellyfinWatcher(
    private val configStore: ConfigStore,
    private val scope: CoroutineScope,
    /** The Jellyfin device ids of the Ravilo devices this server knows. A `ravilo-…` id is Ravilo's whether or not it is listed. */
    private val raviloIds: () -> Set<String>,
    private val nowSec: () -> Long = { dev.jellystructure.nowEpochSec() },
    private val pollEveryMs: Long = POLL_EVERY_MS,
) {
    private val http = HttpClient(Curl) { install(WebSockets) }
    private val jellyfin = JellyfinClient()
    private val lock = SpinLock()
    private var counts = SessionCounts()
    private var reachable: Boolean? = null
    private var job: Job? = null

    /** Called when the counts change, so the hub looks again. */
    var onChange: () -> Unit = {}

    internal fun counts(): SessionCounts = lock.withLock { counts }

    /** Whether the last contact with Jellyfin worked; null before any. */
    fun reachable(): Boolean? = lock.withLock { reachable }

    fun setDemand(on: Boolean) {
        val toCancel = lock.withLock {
            if (on) {
                if (job?.isActive == true) return@withLock null
                job = scope.launch { run() }
                null
            } else {
                job.also { job = null }.also { counts = SessionCounts(); reachable = null }
            }
        }
        toCancel?.cancel()
    }

    private fun isRavilo(deviceId: String): Boolean = deviceId.startsWith(RAVILO_DEVICE_PREFIX) || deviceId in raviloIds()

    private fun store(next: SessionCounts, ok: Boolean) {
        val changed = lock.withLock {
            val before = counts
            counts = next
            reachable = ok
            before != next
        }
        if (changed) onChange()
    }

    private suspend fun run() {
        var logged = false
        while (currentCoroutineContext().isActive) {
            val cfg = configStore.current
            val base = cfg.apiKeys.jellyfinUrl.trimEnd('/')
            val token = cfg.apiKeys.jellyfinToken
            if (base.isBlank() || token.isBlank()) {
                lock.withLock { reachable = false }
                delay(pollEveryMs)
                continue
            }
            try {
                socket(base, token)
                logged = false
            } catch (e: Throwable) {
                if (e is CancellationException && !currentCoroutineContext().isActive) throw e   // only the caller's own
                // Classified, never `e.message`: curl's text can carry the request URL.
                if (!logged) Logger.warn("Monitor: the Jellyfin socket is down; polling every ${pollEveryMs / 1000}s", "monitor")
                logged = true
            }
            poll(base, token)
            delay(pollEveryMs)
        }
    }

    private suspend fun socket(base: String, token: String) {
        val identity = JellyfinDeviceIdentity(MONITOR_JELLYFIN_DEVICE_ID, "jellystructure monitor")
        val url = base.replaceFirst(Regex("^http"), "ws") + "/socket?deviceId=${identity.deviceId}"
        http.webSocket(url, request = { jellyfinAuth(token, identity) }) {
            send(Frame.Text("""{"MessageType":"SessionsStart","Data":"0,2000"}"""))
            val keepalive = launch {
                while (isActive) {
                    delay(KEEPALIVE_EVERY_MS)
                    runCatching { send(Frame.Text("""{"MessageType":"KeepAlive"}""")) }
                }
            }
            try {
                for (frame in incoming) {
                    if (frame !is Frame.Text) continue
                    // An escaping exception in a read loop kills the whole process on Kotlin/Native: catch everything here.
                    val next = runCatching { countSessionsMessage(frame.readText(), ::isRavilo, nowSec()) }.getOrNull() ?: continue
                    store(next, ok = true)
                }
            } finally {
                keepalive.cancel()
            }
        }
    }

    private suspend fun poll(base: String, token: String) {
        val body = jellyfin.getSessionsBody(base, token, CLIENT_ACTIVE_SEC.toInt())
        val next = body?.let { countSessionsBody(it, ::isRavilo, nowSec()) }
        if (next != null) store(next, ok = true) else lock.withLock { reachable = false }
    }
}
