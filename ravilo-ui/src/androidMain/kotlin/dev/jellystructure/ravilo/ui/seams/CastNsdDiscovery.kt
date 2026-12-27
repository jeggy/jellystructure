package dev.jellystructure.ravilo.ui.seams

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.provider.Settings
import dev.jellystructure.ravilo.castv2.CastDevice
import dev.jellystructure.ravilo.castv2.CastSession
import dev.jellystructure.ravilo.castv2.castTxtStrings
import dev.jellystructure.ravilo.castv2.isOwnCastDevice
import dev.jellystructure.ravilo.castv2.openCastTransport
import dev.jellystructure.ravilo.castv2.preferredCastHost
import dev.jellystructure.ravilo.ui.RaviloAppContext
import dev.jellystructure.shared.tv.CastSeenDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.net.NetworkInterface
import java.util.concurrent.ConcurrentHashMap

/**
 * R378 (FR-R378-1) / DEB-5251 (FR-3) — `_googlecast._tcp` through Android's own `NsdManager`, one browse for the process,
 * shared by the two readers that have no Google Cast library to ask: an Android TV's relay ([AndroidTvCastRelay]) and a phone
 * running Ravilo's own sender (`PhoneCastSenders`). Reference-counted: the last [release] stops browsing, so nothing is
 * scanned while no reader needs it (R293 — the readers hold it only while the app is on screen).
 */
internal object AndroidCastDiscovery {
    private const val SERVICE_TYPE = "_googlecast._tcp"
    private const val ASK_TIMEOUT_MS = 8_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _found = MutableStateFlow<List<CastDevice>>(emptyList())
    /** Every device that resolved, groups and unanswered ones included — what the own sender looks a remembered device up in. */
    val found: StateFlow<List<CastDevice>> = _found.asStateFlow()
    private val _reachable = MutableStateFlow<List<CastDevice>>(emptyList())
    /** FR-3 — the devices our receiver can run on (never a group, never this device): the phone's Cast routes. */
    val reachable: StateFlow<List<CastDevice>> = _reachable.asStateFlow()
    private val _seen = MutableStateFlow<List<CastSeenDevice>>(emptyList())
    /** FR-R378-2 / FR-4 — [reachable] as the reach report carries it. */
    val seen: StateFlow<List<CastSeenDevice>> = _seen.asStateFlow()

    private val lock = Any()
    /** By service name (what `onServiceLost` names); guarded by [lock]. */
    private val byService = LinkedHashMap<String, CastDevice>()
    private var users = 0
    private var listener: NsdManager.DiscoveryListener? = null
    /** Bumped by every start and stop, so a resolve that finishes after a stop adds nothing. */
    private var generation = 0
    @Volatile private var appId: String? = null
    /** `appId/deviceId` → whether our receiver can run there; only a definite answer is kept (R330 D2). */
    private val availability = ConcurrentHashMap<String, Boolean>()
    private val asking = ConcurrentHashMap.newKeySet<String>()
    /** The name our receiver app runs under, read off a device's status (as the Mac does): a device running it is not *busy*. */
    @Volatile var ourDisplayName: String? = null
        private set

    /** The receiver app the server names; the devices found are asked about it. A null leaves the one already set. */
    fun setApp(appId: String?) {
        if (appId == null || appId == this.appId) return
        this.appId = appId
        // Devices found before the app id was known are asked now.
        synchronized(lock) { byService.values.toList() }.forEach(::ask)
    }

    fun acquire() = synchronized(lock) { if (users++ == 0) start() }

    fun release() = synchronized(lock) {
        if (users == 0) return
        if (--users == 0) stop()
    }

    /**
     * DEB-8494 (FR-10) — the group record a dynamic group made on the leader at [host]: [reachable] drops every group (a relay never casts to one), but a film's
     * sound follows its receiver onto the group, so this is the one reader of them. The newest record on that host.
     */
    fun groupOn(host: String): CastDevice? = synchronized(lock) { byService.values.lastOrNull { it.kind == "group" && it.host == host } }

    /**
     * DEB-10906 (DEB-8494 FR-22) — the devices [reachable] held within the last 30 s, so a speaker the browse has just lost (it drops and is found again about 2 s later)
     * stays choosable from its last record; the sound's picker and a pick read it.
     */
    internal val recent = RecentDevices()

    /** The device with the Cast id [id], from the last browse; failing that, its last record when it was reachable in the last 30 s ([recent]). */
    fun device(id: String): CastDevice? = synchronized(lock) { byService.values.firstOrNull { it.id == id } } ?: recent.find(id)

    /** The name the device with the Cast id [id] had when this process last saw it; null when it never did. */
    fun knownName(id: String): String? = recent.nameOf(id) ?: synchronized(lock) { byService.values.firstOrNull { it.id == id }?.name }

    private fun nsd(): NsdManager? = runCatching { RaviloAppContext.get().getSystemService(Context.NSD_SERVICE) as? NsdManager }.getOrNull()

    private fun start() {
        val mgr = nsd() ?: return
        val gen = ++generation
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) { sessionLog("R378: looking for Cast devices") }
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                sessionLog("R378: could not look for Cast devices (NsdManager error $errorCode)")
                synchronized(lock) { if (listener === this) listener = null }
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) { scope.launch { resolve(info, gen) } }
            override fun onServiceLost(info: NsdServiceInfo) {
                val gone = synchronized(lock) { byService.remove(info.serviceName) }
                if (gone != null) { sessionLog("R378: ${gone.name} is gone"); publish() }
            }
        }
        listener = l
        runCatching { mgr.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, l) }
            .onFailure { listener = null; sessionLog("R378: could not look for Cast devices: ${it.message}") }
    }

    private fun stop() {
        val l = listener
        listener = null
        generation++
        if (l != null) runCatching { nsd()?.stopServiceDiscovery(l) }
        byService.clear()
        _found.value = emptyList()
        _reachable.value = emptyList()
        _seen.value = emptyList()
        recent.clear()
    }

    private suspend fun resolve(info: NsdServiceInfo, gen: Int) {
        val (addresses, resolved) = NsdResolve.resolve(nsd() ?: return, info)
            ?: return sessionLog("R378: ${info.serviceName} did not resolve")
        // FR-R378-1 — IPv4 first: a link-local IPv6 address without its scope cannot be reached (the Mac's lesson).
        val host = preferredCastHost(addresses) ?: return sessionLog("R378: ${info.serviceName} has no address to reach (${addresses.joinToString()})")
        val device = CastDevice.fromTxt(castTxtStrings(resolved.attributes.orEmpty()), host, resolved.port) ?: return
        val added = synchronized(lock) {
            if (gen != generation) false else { byService[info.serviceName] = device; true }
        }
        if (!added) return
        sessionLog("R378: found ${device.name} [${device.model}] at $host (${device.kind})")
        ask(device)
        publish()
    }

    /** R330 D2 — asked once per device: can our receiver run there? A device that gave no answer is asked again when seen again. */
    private fun ask(device: CastDevice) {
        val app = appId ?: return
        if (device.kind == "group" || isOwnCastDevice(device, ownName(), ownAddresses())) return
        val key = "$app/${device.id}"
        if (availability.containsKey(key) || !asking.add(key)) return
        scope.launch {
            var session: CastSession? = null
            val answer = try {
                withTimeoutOrNull(ASK_TIMEOUT_MS) {
                    runCatching {
                        coroutineScope {
                            val s = CastSession(openCastTransport(device.host, device.port), app, this).also { session = it }
                            s.start()
                            val available = s.appAvailableOrNull()
                            if (available == true) runCatching { s.requestReceiverStatus()?.apps?.firstOrNull { it.appId == app }?.displayName }
                                .getOrNull()?.let { ourDisplayName = it }
                            available.also { s.close("asked") }
                        }
                    }.getOrNull()
                }
            } finally {
                session?.close("asked")
            }
            asking.remove(key)
            if (answer != null) {
                availability[key] = answer
                if (!answer) sessionLog("R378: ${device.name} cannot run the Ravilo receiver; not reported")
                publish()
            }
        }
    }

    /** DEB-9269 — one snapshot-then-write at a time, so six resolves finishing within 20 ms never leave a shorter, earlier list in [found] after a fuller one. */
    private val publisher = SnapshotPublisher(
        read = { synchronized(lock) { byService.values.toList() } },
        write = { list ->
            val app = appId
            val reachable = castReachableOf(list, ownName(), ownAddresses()) { d -> app?.let { availability["$it/${d.id}"] } }
            _found.value = list
            recent.observe(reachable)
            _reachable.value = reachable
            _seen.value = castSeenOfReachable(reachable)
        },
    )

    private fun publish() = publisher.publish()

    /** The device's own name, as its built-in receiver would advertise it (`fn`). `DEVICE_NAME` is Android 7.1+. */
    private fun ownName(): String? =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) null
        else runCatching { Settings.Global.getString(RaviloAppContext.get().contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()

    private fun ownAddresses(): Set<String> = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .flatMap { it.inetAddresses.toList() }
            .mapNotNull { it.hostAddress }
            .toSet()
    }.getOrDefault(emptySet())
}

/** DEB-9269 — [publish] reads and writes under one lock, so the last write is always the last read. */
internal class SnapshotPublisher<T>(private val read: () -> T, private val write: (T) -> Unit) {
    private val gate = Any()
    fun publish() = synchronized(gate) { write(read()) }
}
