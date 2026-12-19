package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.ravilo.castv2.CastDevice
import dev.jellystructure.ravilo.castv2.CastSession
import dev.jellystructure.ravilo.castv2.openCastTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/**
 * DEB-1959 (R371, FR-R371-4/-5) — one room's own level, set on its speaker over CASTV2. `MediaRouter2.setRouteVolume` is
 * for privileged proxy routers: on this app's own router it always throws, so no room level ever moved. The member's
 * receiver is found as R378's relay finds a device ([AndroidCastDiscovery]), matched to the room ([matchCastRoom]), and
 * told `SET_VOLUME` on the platform receiver ([CastSession.setVolumeConfirmed]). Every refusal says why under `RaviloSessions`.
 */
internal object CastRoomVolume {
    private const val FIND_TIMEOUT_MS = 10_000L
    /** DEB-9204 — how long the browse is kept after a room op, so the next op (un-mute, the other room) finds the speakers at once. */
    private const val LINGER_MS = 30_000L
    private const val FIND_POLL_MS = 200L
    private const val WRITE_TIMEOUT_MS = 8_000L

    private val browsing = Mutex()
    private val lingerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Whether this object holds one [AndroidCastDiscovery.acquire]; guarded by [browsing]. */
    private var held = false
    private var lingering: Job? = null

    /** What the shared browse ([AndroidCastDiscovery], R378/DEB-5251) has found so far. */
    private fun seen(): List<CastDevice> = AndroidCastDiscovery.found.value

    /** The room's device among [seen], with how it matched. */
    private fun match(castDeviceId: String, roomName: String?): Pair<CastDevice, RoomMatchBy>? {
        val devices = seen()
        val m = matchCastRoom(devices.map { CastRoomCandidate(it.id, it.name, it.kind == "group") }, castDeviceId, roomName) ?: return null
        return devices.first { it.id == m.candidate.id && it.name == m.candidate.name } to m.by
    }

    /** What each room's speaker said it has after the last write (DEB-8110), for the group controller to draw. */
    val answered = RoomLevelOverlay()

    /** [routeNow] reads the room's route level once the write is done, so the overlay knows what the route said then. */
    suspend fun set(castDeviceId: String, roomName: String?, percent: Int, routeNow: () -> Int? = { null }): Boolean = withContext(Dispatchers.IO) {
        val level = percent.coerceIn(0, 100) / 100.0
        val routeBefore = withContext(Dispatchers.Main) { routeNow() }   // DEB-9270 — the level the route shows before the write is the stale one it may return to
        val m = find(castDeviceId, roomName)
            ?: return@withContext false.also {
                sessionLog("R371: room $castDeviceId${roomName?.let { " ($it)" }.orEmpty()} — no Cast device matched in ${FIND_TIMEOUT_MS / 1000} s (saw: ${seen().joinToString { "${it.name}/${it.id}" }.ifEmpty { "none" }})")
            }
        write(m, level).also { (_, said) ->
            if (said != null) withContext(Dispatchers.Main) { answered.record(castDeviceId, percent, (said * 100).roundToInt(), routeNow(), routeBefore) }
        }.first
    }

    /**
     * The room's device: from what the browse already holds, else browsing (the shared browse) until it shows. DEB-9204 — the browse is
     * kept [LINGER_MS] after the last room op instead of stopped at once: stopping empties it, and a browse started again right after
     * can take longer than the wait to resolve the speakers, which dropped an un-mute with *no Cast device matched* (saw: none).
     */
    private suspend fun find(castDeviceId: String, roomName: String?): Pair<CastDevice, RoomMatchBy>? {
        match(castDeviceId, roomName)?.let { return it }
        return browsing.withLock {
            lingering?.cancel()
            lingering = null
            if (!held) { AndroidCastDiscovery.acquire(); held = true }
            try {
                withTimeoutOrNull(FIND_TIMEOUT_MS) {
                    var m = match(castDeviceId, roomName)
                    while (m == null) { delay(FIND_POLL_MS); m = match(castDeviceId, roomName) }
                    m
                }
            } finally {
                lingering = lingerScope.launch {
                    delay(LINGER_MS)
                    browsing.withLock { if (held) { AndroidCastDiscovery.release(); held = false } }
                }
            }
        }
    }

    private suspend fun write(m: Pair<CastDevice, RoomMatchBy>, level: Double): Pair<Boolean, Double?> {
        val d = m.first
        var session: CastSession? = null
        var said: Double? = null
        val outcome = try {
            withTimeoutOrNull(WRITE_TIMEOUT_MS) {
                runCatching {
                    coroutineScope {
                        val s = CastSession(openCastTransport(d.host, d.port), "", this).also { session = it }
                        s.start()
                        val answered = s.setVolumeConfirmed(level)
                        s.close("volume set")
                        said = answered
                        if (answered == null) "SET_VOLUME ${"%.2f".format(level)} sent, no answer" else "SET_VOLUME ${"%.2f".format(level)} → device says ${"%.2f".format(answered)}"
                    }
                }.getOrElse { "failed: ${it.message ?: it::class.simpleName}" }
            } ?: "gave up after ${WRITE_TIMEOUT_MS / 1000} s"
        } finally {
            session?.close("volume set")
        }
        sessionLog("R371: room volume on ${d.name} (matched by ${m.second.name.lowercase()}, ${d.host}): $outcome")
        return outcome.startsWith("SET_VOLUME") to said
    }
}
