package dev.jellystructure.autofetch

import dev.jellystructure.OutboundHttp
import io.ktor.client.plugins.timeout
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpMethod
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.value
import kotlinx.cinterop.allocPointerTo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.posix.AF_INET
import platform.posix.AF_INET6
import platform.posix.AF_UNSPEC
import platform.posix.SOCK_STREAM
import platform.posix.addrinfo
import platform.posix.freeaddrinfo
import platform.posix.getaddrinfo
import platform.posix.sockaddr_in
import platform.posix.sockaddr_in6

/** DEB-8874 (FR-17.3) — the proxy's resolver: `getaddrinfo`, every A and AAAA record, as literals. */
@OptIn(ExperimentalForeignApi::class)
object PosixSandboxResolver : SandboxResolver {
    override suspend fun resolve(host: String): List<String> = withContext(Dispatchers.Default) { lookup(host) }

    private fun lookup(host: String): List<String> = memScoped {
        val hints = alloc<addrinfo>()
        hints.ai_family = AF_UNSPEC
        hints.ai_socktype = SOCK_STREAM
        val res = allocPointerTo<addrinfo>()
        if (getaddrinfo(host, null, hints.ptr, res.ptr) != 0) return@memScoped emptyList()
        val out = LinkedHashSet<String>()
        var p = res.value
        while (p != null) {
            val ai = p.pointed
            when (ai.ai_family) {
                AF_INET -> {
                    val sa = ai.ai_addr!!.reinterpret<sockaddr_in>().pointed
                    out += sa.sin_addr.ptr.reinterpret<ByteVar>().readBytes(4).joinToString(".") { (it.toInt() and 0xff).toString() }
                }
                AF_INET6 -> {
                    val sa = ai.ai_addr!!.reinterpret<sockaddr_in6>().pointed
                    val b = sa.sin6_addr.ptr.reinterpret<ByteVar>().readBytes(16)
                    out += (0..7).joinToString(":") { i -> (((b[2 * i].toInt() and 0xff) shl 8) or (b[2 * i + 1].toInt() and 0xff)).toString(16) }
                }
            }
            p = ai.ai_next
        }
        freeaddrinfo(res.value)
        out.toList()
    }
}

/** DEB-8874 (FR-17.3) — the proxy's upstream: the shared outbound client with redirects off, so a `3xx` is the program's to follow, through the proxy again. */
object KtorSandboxUpstream : SandboxUpstream {
    private val client by lazy { OutboundHttp.client.config { followRedirects = false; expectSuccess = false } }

    override suspend fun send(request: ProxyRequest, deliver: suspend (UpstreamHead, io.ktor.utils.io.ByteReadChannel) -> Unit) {
        OutboundHttp.withPermit {
            client.prepareRequest(request.url) {
                method = HttpMethod.parse(request.method)
                for ((k, v) in request.headers) header(k, v)
                if (request.body != null) setBody(request.body)
                // A download may run as long as its command; the lane's gate, not this timeout, is what paces it.
                timeout { requestTimeoutMillis = Sandbox.MAX_TIMEOUT_SEC * 1000L; connectTimeoutMillis = 10_000; socketTimeoutMillis = 60_000 }
            }.execute { response ->
                val headers = ArrayList<Pair<String, String>>()
                response.headers.forEach { k, values -> values.forEach { headers += k to it } }
                deliver(UpstreamHead(response.status.value, headers), response.bodyAsChannel())
            }
        }
    }
}
