package dev.jellystructure.ravilo.castv2

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.InetAddress
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.jmdns.JmDNS
import javax.jmdns.ServiceEvent
import javax.jmdns.ServiceInfo
import javax.jmdns.ServiceListener

/**
 * FR-R330-2b — counts listener callbacks and trips when there are more than [limit] inside [windowMs]. A household
 * produces a handful a minute; a loop produces thousands a second. Once tripped it stays tripped ([reset] clears it).
 */
internal class CastBrowseGuard(
    private val limit: Int = 200,
    private val windowMs: Long = 5_000,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val stamps = ArrayDeque<Long>()
    var tripped = false
        private set

    /** Records one callback; true while browsing may go on, false once the flood limit is passed. */
    @Synchronized fun allow(): Boolean {
        if (tripped) return false
        val t = now()
        stamps.addLast(t)
        while (stamps.isNotEmpty() && t - stamps.first() > windowMs) stamps.removeFirst()
        if (stamps.size > limit) tripped = true
        return !tripped
    }

    @Synchronized fun reset() { stamps.clear(); tripped = false }
}

/**
 * The browser's decisions, apart from JmDNS so that a flood can be driven in a test. [resolve] asks for a service's
 * record and must not block; [trip] is called once, from the callback that passed the limit.
 */
internal class CastBrowseCore(
    private val guard: CastBrowseGuard,
    private val resolve: (name: String) -> Unit,
    private val trip: () -> Unit,
    private val publish: (List<CastDevice>) -> Unit,
) {
    private val found = LinkedHashMap<String, CastDevice>()
    private val retries = HashMap<String, Int>()

    private fun admit(): Boolean {
        val was = guard.tripped
        val ok = guard.allow()
        if (!ok && !was) trip()
        return ok
    }

    fun added(name: String) {
        if (!admit()) return
        if (synchronized(found) { name in found }) return
        resolve(name)
    }

    fun removed(name: String) {
        if (!admit()) return
        synchronized(found) { found.remove(name); publish(found.values.toList()) }
    }

    fun resolved(name: String, device: CastDevice?) {
        if (!admit()) return
        if (device == null) {
            // No address that can be reached yet (FR-R330-2): the IPv4 record may still be on its way.
            val again = synchronized(found) {
                val n = retries.getOrDefault(name, 0)
                if (n < MAX_RETRIES) { retries[name] = n + 1; true } else false
            }
            if (again) resolve(name)
            return
        }
        synchronized(found) { found[name] = device; retries.remove(name); publish(found.values.toList()) }
    }

    fun clear() = synchronized(found) { found.clear(); retries.clear(); publish(emptyList()) }

    private companion object { const val MAX_RETRIES = 3 }
}

/**
 * R330 (FR-R330-2, dev review 1) — `_googlecast._tcp.local.` on the Linux development build, where JmDNS is the
 * only Bonjour there is. The Mac browses with macOS's own (`NWBrowser`, in the Swift library), which is what its
 * Local Network permission is built around. Browsing runs only between [start] and [stop] (R293: on screen only).
 * FR-R330-2b: the listener never blocks JmDNS's thread, and a callback flood closes JmDNS until the next [start].
 */
class JmdnsCastBrowser {
    private val _devices = MutableStateFlow<List<CastDevice>>(emptyList())
    val devices: StateFlow<List<CastDevice>> = _devices.asStateFlow()
    private var jmdns: JmDNS? = null
    private var worker: ExecutorService? = null
    private val guard = CastBrowseGuard()
    private val core = CastBrowseCore(guard, ::resolve, ::trip) { _devices.value = it }

    private fun resolve(name: String) {
        val dns = jmdns ?: return
        // Off JmDNS's single listener thread: requestServiceInfo waits for the answer (FR-R330-2b).
        runCatching { worker?.execute { runCatching { dns.requestServiceInfo(TYPE, name, 3_000) } } }
    }

    /** Closing JmDNS drops what it had queued; the devices already found stay listed until [stop]. */
    private fun trip() {
        val dns = jmdns
        val w = worker
        // On a thread of our own: close() waits for JmDNS's executors, one of which is the thread calling here.
        Thread({
            runCatching { dns?.removeServiceListener(TYPE, listener); dns?.close() }
            w?.shutdownNow()
        }, "ravilo-jmdns-trip").apply { isDaemon = true }.start()
    }

    private val listener = object : ServiceListener {
        override fun serviceAdded(event: ServiceEvent) = core.added(event.name)
        override fun serviceRemoved(event: ServiceEvent) = core.removed(event.name)
        override fun serviceResolved(event: ServiceEvent) = core.resolved(event.name, event.info.toDevice())
    }

    @Synchronized fun start() {
        if (jmdns != null) return
        val dns = runCatching { JmDNS.create(InetAddress.getLocalHost()) }.getOrNull() ?: return
        guard.reset()
        jmdns = dns
        worker = Executors.newSingleThreadExecutor { r -> Thread(r, "ravilo-jmdns-resolve").apply { isDaemon = true } }
        dns.addServiceListener(TYPE, listener)
    }

    @Synchronized fun stop() {
        val dns = jmdns ?: return
        jmdns = null
        worker?.shutdownNow(); worker = null
        runCatching { dns.removeServiceListener(TYPE, listener); dns.close() }
        core.clear()
    }

    private fun ServiceInfo.toDevice(): CastDevice? {
        val txt = propertyNames.toList().associateWith { getPropertyString(it).orEmpty() }
        return castDeviceOfRecord(txt, inetAddresses.map { it.hostAddress }, port)
    }

    private companion object {
        const val TYPE = "_googlecast._tcp.local."
    }
}
