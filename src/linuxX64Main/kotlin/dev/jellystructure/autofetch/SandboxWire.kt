package dev.jellystructure.autofetch

import io.ktor.network.selector.SelectorManager
import io.ktor.network.sockets.ServerSocket
import io.ktor.network.sockets.Socket
import io.ktor.network.sockets.UnixSocketAddress
import io.ktor.network.sockets.aSocket
import io.ktor.network.sockets.openReadChannel
import io.ktor.network.sockets.openWriteChannel
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.readFully
import io.ktor.utils.io.readUTF8Line
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/**
 * DEB-8874 (DEB-8850, FR-17.1, FR-17.3) — the little HTTP/1.1 the backend and the sandbox speak over a unix socket: one request per connection, the
 * answer closes it. Both directions use these two readers and these two writers, so the proxy and the exec client cannot drift.
 */
internal data class WireHead(val first: String, val headers: List<Pair<String, String>>) {
    fun header(name: String): String? = headers.firstOrNull { it.first.equals(name, true) }?.second
}

internal object Wire {
    const val MAX_HEAD_LINES = 100
    const val MAX_LINE = 16_384

    /** The start line and the headers; null when the peer closed first, or sent more than a head may be. */
    suspend fun readHead(c: ByteReadChannel): WireHead? {
        val first = c.readUTF8Line(MAX_LINE) ?: return null
        val headers = ArrayList<Pair<String, String>>()
        while (true) {
            val line = c.readUTF8Line(MAX_LINE) ?: return null
            if (line.isEmpty()) break
            if (headers.size >= MAX_HEAD_LINES) return null
            val i = line.indexOf(':')
            if (i <= 0) continue
            headers += line.substring(0, i).trim() to line.substring(i + 1).trim()
        }
        return WireHead(first, headers)
    }

    suspend fun readBody(c: ByteReadChannel, length: Int): ByteArray {
        val out = ByteArray(length)
        if (length > 0) c.readFully(out, 0, length)
        return out
    }

    suspend fun writeHead(w: ByteWriteChannel, first: String, headers: List<Pair<String, String>>) {
        val sb = StringBuilder(first).append("\r\n")
        for ((k, v) in headers) {
            // A header value never carries a line break: it would let an upstream or a script split the answer.
            if (k.any { it == '\r' || it == '\n' || it == ':' } ) continue
            sb.append(k).append(": ").append(v.replace('\r', ' ').replace('\n', ' ')).append("\r\n")
        }
        sb.append("\r\n")
        val bytes = sb.toString().encodeToByteArray()
        w.writeFully(bytes, 0, bytes.size)
    }

    suspend fun copy(from: ByteReadChannel, to: ByteWriteChannel, limit: Long): Long {
        val buf = ByteArray(16_384)
        var total = 0L
        while (total < limit) {
            val n = from.readAvailable(buf, 0, buf.size)
            if (n < 0) break
            if (n == 0) continue
            to.writeFully(buf, 0, minOf(n.toLong(), limit - total).toInt())
            total += n
        }
        return total
    }

    fun reason(status: Int): String = when (status) {
        200 -> "OK"; 400 -> "Bad Request"; 403 -> "Forbidden"; 404 -> "Not Found"; 405 -> "Method Not Allowed"; 411 -> "Length Required"
        413 -> "Payload Too Large"; 429 -> "Too Many Requests"; 502 -> "Bad Gateway"; else -> "Status"
    }
}

/**
 * The proxy's socket (`<sandbox_dir>/proxy.sock`). One request per connection, at most [MAX_CONNECTIONS] at once, a head that takes more than
 * [HEAD_TIMEOUT_MS] is dropped. The socket is created for the backend's own user and is the only way the sandbox has out.
 */
class SandboxProxyServer(private val proxy: SandboxProxy, private val path: String, private val scope: CoroutineScope) {
    companion object {
        const val MAX_CONNECTIONS = 8
        const val HEAD_TIMEOUT_MS = 30_000L
        const val MAX_ANSWER_BYTES = 4L * 1024 * 1024 * 1024
    }

    private val permits = Semaphore(MAX_CONNECTIONS)
    private var selector: SelectorManager? = null
    private var server: ServerSocket? = null
    private var job: Job? = null

    suspend fun start() {
        val sel = SelectorManager(Dispatchers.Default)
        selector = sel
        runCatching { SystemFileSystem.delete(Path(path), mustExist = false) }
        val s = aSocket(sel).tcp().bind(UnixSocketAddress(path))
        server = s
        job = scope.launch(Dispatchers.Default + SupervisorJob()) {
            while (true) {
                val client = try { s.accept() } catch (e: Throwable) { if (e is CancellationException && !currentCoroutineContext().isActive) throw e else break }
                launch { permits.withPermit { handle(client) } }
            }
        }
    }

    fun stop() {
        job?.cancel(); server?.close(); selector?.close()
        runCatching { SystemFileSystem.delete(Path(path), mustExist = false) }
    }

    private suspend fun handle(client: Socket) {
        val input = client.openReadChannel()
        val out = client.openWriteChannel(autoFlush = false)
        var answered = false
        val sink = ProxySink { status, headers, body ->
            if (answered) { body?.cancel(null); return@ProxySink }
            answered = true
            val hasLength = headers.any { it.first.equals("Content-Length", true) }
            Wire.writeHead(out, "HTTP/1.1 $status ${Wire.reason(status)}", headers + ("Connection" to "close") + (if (body == null && !hasLength) listOf("Content-Length" to "0") else emptyList()))
            if (body != null) Wire.copy(body, out, MAX_ANSWER_BYTES)
            out.flush()
        }
        try {
            val request = dev.jellystructure.ops.boundedOrNull(HEAD_TIMEOUT_MS, "sandbox proxy head") { readRequest(input, sink) } ?: return
            proxy.serve(request, sink)
        } catch (e: Throwable) {
            if (e is CancellationException && !currentCoroutineContext().isActive) throw e
        } finally {
            runCatching { out.flushAndClose() }
            runCatching { client.close() }
        }
    }

    /** The request, or null once an answer for a malformed one has gone to [sink]. */
    private suspend fun readRequest(input: ByteReadChannel, sink: ProxySink): ProxyRequest? {
        val head = Wire.readHead(input) ?: return null
        val parts = head.first.split(' ')
        if (parts.size != 3 || !parts[2].startsWith("HTTP/1.")) { bad(sink, 400, "That is not an HTTP/1 request"); return null }
        val method = parts[0].uppercase()
        val target = parts[1]
        if (head.header("Transfer-Encoding") != null) { bad(sink, 411, "Send Content-Length, not a chunked body"); return null }
        val length = head.header("Content-Length")?.trim()?.toIntOrNull() ?: 0
        if (length < 0 || length > SandboxProxy.MAX_REQUEST_BODY) { bad(sink, 413, "The request body is at most ${SandboxProxy.MAX_REQUEST_BODY} bytes"); return null }
        // A `CONNECT host:port` has no scheme: the policy refuses it by method, before it looks at the target.
        if (method != "CONNECT" && !target.startsWith("http://", true) && !target.startsWith("https://", true)) { bad(sink, 400, "Send an absolute http(s) address"); return null }
        val body = if (length > 0) Wire.readBody(input, length) else null
        return ProxyRequest(method, target, head.headers, body)
    }

    private suspend fun bad(sink: ProxySink, status: Int, text: String) =
        sink.respond(status, listOf("Content-Type" to "text/plain; charset=utf-8", "X-Autofetch-Refused" to text), ByteReadChannel(text.encodeToByteArray()))
}
