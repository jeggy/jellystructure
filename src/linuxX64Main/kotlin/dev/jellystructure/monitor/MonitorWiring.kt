package dev.jellystructure.monitor

import dev.jellystructure.auth.JellyfinDeviceIdentity
import dev.jellystructure.auth.JellyfinServerVersion
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.jobs.JobEvent
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.media.ScanTracker
import dev.jellystructure.model.MonitorScan
import dev.jellystructure.model.MonitorServer
import dev.jellystructure.tv.RaviloDeviceService
import dev.jellystructure.tv.SessionPublisher
import dev.jellystructure.tv.TvEventBus
import dev.jellystructure.tv.isQaOwner
import kotlinx.coroutines.CoroutineScope

/**
 * DEB-8533 (FR-7–FR-14) — builds the monitor's hub from the server's own parts and wires its two triggers: Playing now's feed
 * (`JobEvent.PlaybackSessions`, the broadcast the admin page is driven by) and the Jellyfin watcher's counts. Both only matter
 * while somebody is watching; the hub ignores them otherwise and the watcher does not run.
 */
fun wireMonitor(
    scope: CoroutineScope,
    configStore: ConfigStore,
    publisher: SessionPublisher,
    devices: RaviloDeviceService,
    tvEventBus: TvEventBus,
    scanTracker: ScanTracker,
    broadcaster: WsBroadcaster,
    images: MonitorImageSource? = null,
): MonitorHub {
    val watcher = MonitorJellyfinWatcher(configStore, scope, raviloIds = { devices.allDevices().mapTo(HashSet()) { JellyfinDeviceIdentity.forDevice(it).deviceId } })
    val sources = MonitorSources(
        // FR-7 (1) / FR-10 — Playing now's rows (live channels included), QA left out.
        ravilo = { publisher.adminList(includeQa = false).sessions },
        platformOf = { targetId -> devices.allDevices().firstOrNull { it.deviceId == targetId }?.platform },
        other = { watcher.counts().let { OtherPlays(it.playing, it.transcoding, it.clients) } },
        // FR-11 — a Ravilo device is a client while its events socket is open or it holds a Jellyfin session active lately; once each.
        raviloClients = {
            val connected = tvEventBus.connectedDeviceIds()
            val active = watcher.counts().raviloActive
            devices.allDevices()
                .filter { !isQaOwner(it.jellyfinUsername) && (it.deviceId in connected || JellyfinDeviceIdentity.forDevice(it).deviceId in active) }
                .mapTo(HashSet()) { it.deviceId }.size
        },
        server = { monitorServer(watcher) },
        imageAvailable = { image -> images?.available(image) ?: true },
        scan = {
            val s = scanTracker.status()
            MonitorScan(running = s.running, step = s.activeStep.takeIf { s.running }, nextRun = s.nextScheduledRun?.let { kotlin.time.Instant.fromEpochSeconds(it).toString() })
        },
    )
    val hub = MonitorHub(scope, sources)
    hub.onDemand = { watcher.setDemand(it) }
    watcher.onChange = { hub.poke() }
    broadcaster.observe { event -> if (event is JobEvent.PlaybackSessions) hub.poke() }
    return hub
}

/**
 * FR-12 — `server.status` from what `/api/health` itself reads, never `/api/health/full`: `degraded` when a gate is shedding
 * load (an interactive caller is queuing behind background work, phase 182) or Jellyfin is unreachable. This server cannot
 * answer *down* — a monitor that gets no answer knows that on its own — so it never writes it.
 */
private fun monitorServer(watcher: MonitorJellyfinWatcher): MonitorServer {
    val version = JellyfinServerVersion.current()
    val reachable = watcher.reachable() ?: (version != null)
    val shedding = dev.jellystructure.OutboundHttp.stats().interactiveWaiting > 0 || dev.jellystructure.ops.ProcessGate.stats().interactiveWaiting > 0
    return MonitorServer(
        status = if (shedding || !reachable) "degraded" else "ok",
        version = dev.jellystructure.ServerVersion.current,
        jellyfinVersion = version,
        jellyfinReachable = reachable,
    )
}
