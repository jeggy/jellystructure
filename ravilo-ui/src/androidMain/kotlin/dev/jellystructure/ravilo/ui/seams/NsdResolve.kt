package dev.jellystructure.ravilo.ui.seams

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.annotation.RequiresApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executor
import kotlin.coroutines.resume

/**
 * R378 (FR-R378-1) — resolving one `NsdManager` service to its addresses and TXT record, shared by every Android reader
 * of `_googlecast._tcp` (the TV's relay, [CastRunningApps]) so the process has one way of asking and one lock around it.
 */
internal object NsdResolve {
    private const val TIMEOUT_MS = 5_000L

    /** Below Android 14 `NsdManager` resolves one service at a time (a second is refused as already active), process-wide. */
    private val legacyLock = Mutex()

    /** The addresses [info] resolved to and the resolved record; null when it did not resolve. */
    suspend fun resolve(mgr: NsdManager, info: NsdServiceInfo): Pair<List<String>, NsdServiceInfo>? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) now(mgr, info) else legacyLock.withLock { legacy(mgr, info) }

    /** Android 14+: the service's every address (`getHostAddresses`), waiting a moment for an IPv4 one to arrive. */
    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun now(mgr: NsdManager, info: NsdServiceInfo): Pair<List<String>, NsdServiceInfo>? {
        val updates = Channel<NsdServiceInfo>(Channel.CONFLATED)
        val callback = object : NsdManager.ServiceInfoCallback {
            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) { updates.close() }
            override fun onServiceUpdated(serviceInfo: NsdServiceInfo) { updates.trySend(serviceInfo) }
            override fun onServiceLost() {}
            override fun onServiceInfoCallbackUnregistered() { updates.close() }
        }
        val direct = Executor { it.run() }
        if (runCatching { mgr.registerServiceInfoCallback(info, direct, callback) }.isFailure) return null
        var last: NsdServiceInfo? = null
        try {
            withTimeoutOrNull(TIMEOUT_MS) {
                for (u in updates) {
                    last = u
                    if (u.hostAddresses.any { it is java.net.Inet4Address }) break
                }
            }
        } finally {
            runCatching { mgr.unregisterServiceInfoCallback(callback) }
        }
        val r = last ?: return null
        return r.hostAddresses.mapNotNull { it.hostAddress } to r
    }

    /** Below Android 14: `resolveService`, one at a time; a refusal as already active is tried again once. */
    @Suppress("DEPRECATION")
    private suspend fun legacy(mgr: NsdManager, info: NsdServiceInfo): Pair<List<String>, NsdServiceInfo>? {
        repeat(2) { attempt ->
            val outcome = withTimeoutOrNull(TIMEOUT_MS) {
                suspendCancellableCoroutine<Pair<NsdServiceInfo?, Int>> { cont ->
                    val l = object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) { if (cont.isActive) cont.resume(null to errorCode) }
                        override fun onServiceResolved(serviceInfo: NsdServiceInfo) { if (cont.isActive) cont.resume(serviceInfo to 0) }
                    }
                    runCatching { mgr.resolveService(info, l) }.onFailure { if (cont.isActive) cont.resume(null to -1) }
                }
            } ?: return null
            val r = outcome.first
            if (r != null) return listOfNotNull(r.host?.hostAddress) to r
            if (outcome.second != NsdManager.FAILURE_ALREADY_ACTIVE || attempt == 1) return null
            delay(500)
        }
        return null
    }
}
