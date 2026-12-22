package dev.jellystructure.autofetch

import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlin.concurrent.AtomicReference

/**
 * DEB-8874 (DEB-8850, FR-17.3) — the sandbox's one way out. The sandbox has no network; its relay hands each request to this proxy over a unix socket,
 * and this proxy applies FR-2 to it as the model's own `fetch` would be: the site's lane (pacing, `robots.txt`, back-off, a stop), the investigation's
 * request cap, and the recorded hosts (FR-2.7). It refuses a name that resolves anywhere but the public internet, and follows no redirect.
 *
 * This class is the decision and the forwarding. The socket and the wire are [SandboxProxyServer].
 */
data class ProxyRequest(val method: String, val url: String, val headers: List<Pair<String, String>>, val body: ByteArray?)

/** What the upstream answered, before its body. */
data class UpstreamHead(val status: Int, val headers: List<Pair<String, String>>)

fun interface SandboxResolver {
    /** The IP literals [host] resolves to; empty when it does not resolve. */
    suspend fun resolve(host: String): List<String>
}

fun interface SandboxUpstream {
    /** Makes the request and calls [deliver] with its head and body while the answer is open. A redirect is delivered, never followed. */
    suspend fun send(request: ProxyRequest, deliver: suspend (UpstreamHead, ByteReadChannel) -> Unit)
}

/** Where a proxied answer goes: the socket in production, a list in a test. */
fun interface ProxySink {
    suspend fun respond(status: Int, headers: List<Pair<String, String>>, body: ByteReadChannel?)
}

/** What one investigation lends the proxy: its request cap, its seen hosts and the lane of each site. */
class SandboxAccess(
    private val lanes: SiteLanes,
    private val ignoreRobots: Boolean,
    /** One request against the investigation's cap; false when it is spent. */
    private val charge: () -> Boolean,
    /** A host the sandbox reached, to record the way FR-2.7 does for the recipe. */
    private val onHost: (String) -> Unit,
    /** DEB-8876 (FR-17.6) — a request header value a script run produced from the session; told to the scrub, while [capturing]. */
    private val onSecret: (String) -> Unit = {},
    /** DEB-9474 (FR-17.13) — the sentence a request refused for the budget is answered with: the investigation's 60, or a proof's 30. */
    private val refusal: () -> String = { "The request budget of this investigation is spent (${Investigator.MAX_TOOL_REQUESTS} reads). Work with what you have." },
    /** DEB-9621 (FR-17.14) — a request that was answered: where it went (host and path, never the query), the status, whether the run was given the session, and (DEB-8850, FR-17.16) whether the request itself carried a cookie or authorization header. */
    private val onRequest: (where: String, status: Int, session: Boolean, credential: Boolean) -> Unit = { _, _, _, _ -> },
) {
    /** True while a script runs with the site's session: the headers of its requests are then read for values the scrub must know. */
    @kotlin.concurrent.Volatile
    var capturing = false

    suspend fun lane(site: String): SiteLane = lanes.forSite(site, ignoreRobots, proving = true)
    fun charge(): Boolean = charge.invoke()
    fun refusal(): String = refusal.invoke()
    fun host(h: String) = onHost(h)
    fun secret(v: String) = onSecret(v)
    fun request(where: String, status: Int, session: Boolean, credential: Boolean = session) = onRequest(where, status, session, credential)
}

class SandboxProxy(
    private val resolver: SandboxResolver,
    private val upstream: SandboxUpstream,
) {
    private val current = AtomicReference<SandboxAccess?>(null)

    /** The investigation that may use the proxy; null when none runs, and then every request is refused. */
    fun open(access: SandboxAccess?) { current.value = access }

    /** DEB-8876 — a run or a proof outside an investigation borrows the proxy while it is free; false when an investigation holds it (its requests then count there). */
    fun lend(access: SandboxAccess): Boolean = current.compareAndSet(null, access)
    fun release(access: SandboxAccess) { current.compareAndSet(access, null) }

    /** DEB-8876 (FR-17.6) — whether the access in use reads its requests' headers for session-derived values. */
    fun capture(on: Boolean) { current.value?.capturing = on }

    companion object {
        /** FR-17.3 — request headers the proxy never forwards: its own hop, and the identity (FR-2.1: every request carries ours). */
        private val DROP_REQUEST = setOf("host", "connection", "proxy-connection", "proxy-authorization", "keep-alive", "te", "trailer", "transfer-encoding", "upgrade", "user-agent", "content-length", "expect")
        private val DROP_RESPONSE = setOf("connection", "proxy-connection", "keep-alive", "te", "trailer", "transfer-encoding", "upgrade", "proxy-authenticate")
        const val MAX_REQUEST_BODY = 1_000_000
        private val CREDENTIAL_HEADERS = setOf("cookie", "authorization")
    }

    suspend fun serve(request: ProxyRequest, sink: ProxySink) {
        when (val v = SandboxProxyPolicy.decide(request.method, request.url)) {
            is ProxyVerdict.Refuse -> return refuse(sink, v.status, v.reason)
            is ProxyVerdict.Registry -> {
                resolveRefusal(request.url)?.let { return refuse(sink, 403, it) }
                try { forward(request, sink, null) } catch (e: Throwable) {
                    if (e is CancellationException && !currentCoroutineContext().isActive) throw e
                    refuse(sink, 502, "The request failed: ${e.message ?: e::class.simpleName}")
                }
            }
            is ProxyVerdict.Lane -> {
                val access = current.value ?: return refuse(sink, 403, "No investigation is running, so nothing may be requested")
                resolveRefusal(request.url)?.let { return refuse(sink, 403, it) }
                if (!access.charge()) return refuse(sink, 429, access.refusal())
                access.host(v.host)
                if (access.capturing) SessionHeaders.capture(request.headers, access::secret)
                val lane = access.lane(v.site)
                val gated = try {
                    lane.pacedProgram(request.url, listing = false) { forward(request, sink, lane, placed = access.capturing, access = access) }
                } catch (e: Throwable) {
                    if (e is CancellationException && !currentCoroutineContext().isActive) throw e
                    return refuse(sink, 502, "The request failed: ${e.message ?: e::class.simpleName}")
                }
                if (gated is Gated.Refused) refuseLane(sink, gated.outcome)
            }
        }
    }

    /** Null when [url]'s host resolves, and only to the public internet; else the sentence for the program. */
    private suspend fun resolveRefusal(url: String): String? {
        val host = Urls.host(url) ?: return "That is not an http or https address"
        val addresses = try { resolver.resolve(host) } catch (e: Throwable) { if (e is CancellationException && !currentCoroutineContext().isActive) throw e; emptyList() }
        if (addresses.isEmpty()) return "$host could not be resolved"
        // Every address, not the first: a name with one public and one private record is refused whole.
        if (addresses.any { SandboxAddress.refused(it) }) return "$host does not resolve to a public address, so it is not reachable from here"
        return null
    }

    private suspend fun forward(request: ProxyRequest, sink: ProxySink, lane: SiteLane?, placed: Boolean = false, access: SandboxAccess? = null) {
        val credential = request.headers.any { it.first.lowercase() in CREDENTIAL_HEADERS }
        val out = ProxyRequest(
            request.method, request.url,
            request.headers.filter { it.first.lowercase() !in DROP_REQUEST } + ("User-Agent" to FetchIdentity.userAgent()),
            request.body,
        )
        upstream.send(out) { head, body ->
            // FR-2.4, FR-2.5 — a `429`/`503` slows the lane and a block stops it; the program is told in the lane's words, not the site's body.
            // DEB-9293 (FR-17.12) — a script's request on a site's lane: whether the run was given the session, whether the request carries a cookie or an authorization, and the status.
            if (lane != null) SessionLog.line("script request ${SessionLog.where(request.url)} · session ${if (placed) "placed in the sandbox" else "not placed"} · ${if (credential) "cookie or authorization header sent" else "no cookie or authorization header sent"} · status ${head.status}")
            if (lane != null) access?.request(SessionLog.where(request.url), head.status, placed, credential)
            val verdict = lane?.judgeProgram(head.status)
            when {
                verdict is LaneOutcome.BackOff || verdict is LaneOutcome.Stopped || verdict is LaneOutcome.Forbidden -> refuseLane(sink, verdict)
                else -> {
                    if (head.status in 200..299) lane?.programSucceeded()
                    sink.respond(head.status, head.headers.filter { it.first.lowercase() !in DROP_RESPONSE }, body)
                }
            }
        }
    }

    private suspend fun refuseLane(sink: ProxySink, o: LaneOutcome) = when (o) {
        is LaneOutcome.Stopped -> refuse(sink, 403, "The site is stopped: ${o.reason}")
        is LaneOutcome.Forbidden -> refuse(sink, 403, o.reason)
        is LaneOutcome.BackOff -> refuse(sink, 429, "The site asked us to slow down: ${o.reason}")
        is LaneOutcome.Failed -> refuse(sink, 502, o.reason)
        is LaneOutcome.Ok -> refuse(sink, 502, "The request was not made")
    }

    private suspend fun refuse(sink: ProxySink, status: Int, reason: String) =
        sink.respond(status, listOf("Content-Type" to "text/plain; charset=utf-8", "X-Autofetch-Refused" to reason.replace('\n', ' ')), ByteReadChannel(reason.encodeToByteArray()))
}

/**
 * DEB-8876 (FR-17.6) — "any value of 24 or more characters that matches a header the session produced": while a script runs with the session, the values it
 * puts in its request headers are the session's by derivation (an `Authorization` bearer, a signed `X-` header, a cookie it re-sent). They join the scrub.
 */
object SessionHeaders {
    const val MIN_VALUE = 24
    private val PLAIN = setOf(
        "accept", "accept-encoding", "accept-language", "cache-control", "content-type", "content-length", "host", "user-agent", "referer", "origin", "pragma",
        "range", "if-modified-since", "if-none-match", "if-range", "connection", "dnt", "upgrade-insecure-requests", "te", "x-requested-with",
    )

    fun capture(headers: List<Pair<String, String>>, found: (String) -> Unit) {
        for ((name, value) in headers) {
            val n = name.lowercase()
            when {
                n == "cookie" -> value.split(';').forEach { part -> part.substringAfter('=', "").trim().takeIf { it.isNotEmpty() }?.let(found) }
                n == "authorization" -> { found(value.trim().substringAfter(' ', value.trim())) }
                n in PLAIN || n.startsWith("sec-") || n.startsWith("if-") -> {}
                value.length >= MIN_VALUE -> found(value.trim())
            }
        }
    }
}
