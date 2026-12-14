package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.ravilo.castv2.CastDevice
import dev.jellystructure.ravilo.castv2.CastSession
import dev.jellystructure.ravilo.castv2.isOwnCastDevice
import dev.jellystructure.ravilo.castv2.openCastTransport
import dev.jellystructure.ravilo.ui.RaviloAppContext
import dev.jellystructure.shared.tv.CastLoadData
import dev.jellystructure.shared.tv.CastSeenDevice
import dev.jellystructure.shared.tv.newCastQueueId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

/** R378 — only an Android TV relays this way; a phone keeps its Cast SDK (R370). */
actual fun platformTvCastRelay(): TvCastRelay? =
    if (runCatching { RaviloAppContext.isTelevision }.getOrDefault(false)) AndroidTvCastRelay else null

/**
 * R378 (FR-R378-2) / DEB-5251 (FR-3, FR-4) — the devices a TV or a phone's own sender may list and report from what its own
 * discovery found: never its own receiver, never a group, and only a device that said our receiver app can run there
 * ([available], asked once per device as the Mac does, R330 D2). One function for both, so a phone never lists itself or a
 * group either.
 */
internal fun castReachableOf(
    devices: List<CastDevice>, ownName: String?, ownAddresses: Set<String>, available: (CastDevice) -> Boolean?,
): List<CastDevice> = devices
    .filter { it.kind != "group" && !isOwnCastDevice(it, ownName, ownAddresses) && available(it) == true }
    .distinctBy { it.id }
    .sortedBy { it.id }

/** The reach report of [devices] (from [castReachableOf]): same ids and kinds as Google's route list gives (R370 review item 3). */
internal fun castSeenOfReachable(devices: List<CastDevice>): List<CastSeenDevice> = devices
    .map { CastSeenDevice(castDeviceId = it.id, name = it.name, kind = if (it.kind == "speaker") "speaker" else "display") }

/** The reach report from what a device found: [castReachableOf], as [CastSeenDevice]s. */
internal fun tvCastSeenOf(
    devices: List<CastDevice>, ownName: String?, ownAddresses: Set<String>, available: (CastDevice) -> Boolean?,
): List<CastSeenDevice> = castSeenOfReachable(castReachableOf(devices, ownName, ownAddresses, available))

/**
 * R378 (FR-R378-1..-4) — the Android TV's relay: `_googlecast._tcp` through Android's own `NsdManager` ([AndroidCastDiscovery])
 * while the app is on screen, and a relay launch over `:ravilo-castv2` (TLS to port 8009, LAUNCH, LOAD, leave). Logged under
 * `RaviloSessions` like every other relay; nothing is drawn.
 */
internal object AndroidTvCastRelay : TvCastRelay {
    private const val RELAY_TIMEOUT_MS = 45_000L
    private const val LOADED_WAIT_MS = 15_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override val seen: StateFlow<List<CastSeenDevice>> get() = AndroidCastDiscovery.seen

    @Volatile private var appId: String? = null
    /** DEB-8494 (FR-6) — the receiver app id the server named, for a film's sound on a speaker (the relay's own road). */
    val receiverAppId: String? get() = appId
    private var holding = false
    /** FR-R378-4 — one relay at a time. */
    private val relaying = AtomicBoolean(false)

    override fun discover(appId: String?, on: Boolean) {
        if (appId != null) this.appId = appId
        AndroidCastDiscovery.setApp(appId)
        synchronized(this) {
            val want = on && appId != null
            if (want && !holding) { holding = true; AndroidCastDiscovery.acquire() }
            else if (!want && holding) { holding = false; AndroidCastDiscovery.release() }
        }
    }

    override fun relay(castDeviceId: String, appId: String?, load: CastLoadData): Boolean {
        val app = appId ?: this.appId ?: return false
        val device = AndroidCastDiscovery.device(castDeviceId) ?: return false
        if (!relaying.compareAndSet(false, true)) {
            sessionLog("R378: a relay is already in flight; not relaying to ${device.name}")
            return false
        }
        sessionLog("R378: relay launch on ${device.name} ($castDeviceId) for ${load.sessionId} at ${load.positionMs} ms")
        scope.launch {
            try { relayNow(device, app, load) } finally { relaying.set(false) }
        }
        return true
    }

    /**
     * FR-R378-3 — connect, LAUNCH (or join) our receiver, LOAD the hand-off as the Mac's sender does, wait for the
     * receiver to take it, then close the connection: the receiver plays on, joined to the server with its own hand-off,
     * and nothing is mirrored or handed back (FR-R378-4: the TV never holds a lasting link).
     */
    private suspend fun relayNow(d: CastDevice, app: String, load: CastLoadData) {
        var session: CastSession? = null
        val outcome = try {
            withTimeoutOrNull(RELAY_TIMEOUT_MS) {
                runCatching {
                    coroutineScope {
                        val s = CastSession(openCastTransport(d.host, d.port), app, this).also { session = it }
                        s.start()
                        if (!s.launchOrJoin()) {
                            s.close("not launched")
                            return@coroutineScope "the receiver did not start (${s.closedReason ?: "no app"})"
                        }
                        val frames = castRelayFrames(load, newCastQueueId())
                        val bytes = s.load(frames.media, frames.startSec, autoplay = true, customData = null)
                        frames.parts.forEach { s.sendCustom(it) }
                        val media = withTimeoutOrNull(LOADED_WAIT_MS) { s.media.first { it != null && it.playerState != "IDLE" } }
                        s.close("relayed")
                        "LOAD sent (${(bytes + 512) / 1024} KB, ${frames.parts.size} parts); ${media?.playerState?.lowercase() ?: "no media status in ${LOADED_WAIT_MS / 1000} s"}; left it playing"
                    }
                }.getOrElse { "failed: ${it.message ?: it::class.simpleName}" }
            } ?: "gave up after ${RELAY_TIMEOUT_MS / 1000} s"
        } finally {
            session?.close("relayed")
        }
        sessionLog("R378: relay on ${d.name}: $outcome")
    }
}
