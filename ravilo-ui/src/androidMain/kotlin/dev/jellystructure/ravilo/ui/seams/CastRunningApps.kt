package dev.jellystructure.ravilo.ui.seams

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import dev.jellystructure.ravilo.castv2.CastDevice
import dev.jellystructure.ravilo.castv2.castTxtStrings
import dev.jellystructure.ravilo.ui.RaviloAppContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * DEB-6525 (FR-R370-4, FR-R324-2, FR-R330-4) — the receiver app each Cast device says is running, from the `rs` field of its
 * `_googlecast._tcp` record, read through `NsdManager`: the Mac's source, which names the app of any sender. A route's status
 * line (R353) is the app's own status text, and an app that sets none — the Default Media Receiver — leaves the device's
 * model name there, which R353 reads as idle: a speaker playing another app's cast was listed Free and tapping it asked
 * nothing (Pixel 7, 2026-11-30).
 *
 * Reference-counted like the desktop's browse: only while a sheet needs it (the app on screen, R293). A record is resolved
 * again every [REFRESH_MS] — an app started or stopped from another sender changes `rs` without a new service — and read in
 * full by [NsdResolve], the one resolver every Android reader of this service type shares. Keyed by the TXT `id`, which is
 * [CastRoute.deviceKey] on the phone.
 */
internal object CastRunningApps {
    private const val SERVICE_TYPE = "_googlecast._tcp"
    private const val REFRESH_MS = 5_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _byDevice = MutableStateFlow(CastRunning())

    /** The app each device says runs on it, by id and by name; a device that runs nothing, or says nothing, is absent. */
    val byDevice: StateFlow<CastRunning> = _byDevice.asStateFlow()

    private val lock = Any()
    private var users = 0
    private var listener: NsdManager.DiscoveryListener? = null
    private var refresher: Job? = null
    /** By service name (what `onServiceLost` names): the services in view, and the ones among them that resolved. */
    private val services = ConcurrentHashMap<String, NsdServiceInfo>()
    private val devices = ConcurrentHashMap<String, CastDevice>()

    private fun nsd(): NsdManager? = runCatching { RaviloAppContext.get().getSystemService(Context.NSD_SERVICE) as? NsdManager }.getOrNull()

    fun acquire() = synchronized(lock) { if (users++ == 0) begin() }

    fun release() = synchronized(lock) {
        if (users == 0) return
        if (--users == 0) end()
    }

    private fun begin() {
        val mgr = nsd() ?: return
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                sessionLog("DEB-6525: could not read what Cast devices run (NsdManager error $errorCode)")
                synchronized(lock) { if (listener === this) listener = null }
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) { services[info.serviceName] = info; scope.launch { read(info) } }
            override fun onServiceLost(info: NsdServiceInfo) {
                services.remove(info.serviceName)
                if (devices.remove(info.serviceName) != null) publish()
            }
        }
        listener = l
        runCatching { mgr.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, l) }
            .onFailure { listener = null; sessionLog("DEB-6525: could not read what Cast devices run: ${it.message}") }
        refresher = scope.launch {
            while (isActive) {
                delay(REFRESH_MS)
                services.values.forEach { launch { read(it) } }
            }
        }
    }

    private fun end() {
        refresher?.cancel(); refresher = null
        val l = listener
        listener = null
        if (l != null) runCatching { nsd()?.stopServiceDiscovery(l) }
        services.clear()
        devices.clear()
        _byDevice.value = CastRunning()
    }

    private suspend fun read(info: NsdServiceInfo) {
        val mgr = nsd() ?: return
        val (addresses, resolved) = NsdResolve.resolve(mgr, info) ?: return
        val device = CastDevice.fromTxt(castTxtStrings(resolved.attributes.orEmpty()), addresses.firstOrNull().orEmpty(), resolved.port) ?: return
        // A service lost while it resolved stays lost.
        if (!services.containsKey(info.serviceName)) return
        devices[info.serviceName] = device
        publish()
    }

    /** A [MutableStateFlow] ignores an equal map, so a refresh that changed nothing wakes nobody. */
    private fun publish() {
        val running = devices.values.filter { it.runningApp != null }
        _byDevice.value = CastRunning(
            byId = running.associate { it.id to it.runningApp!! },
            byName = running.associate { CastRunning.nameKey(it.name) to it.runningApp!! },
        )
    }
}
