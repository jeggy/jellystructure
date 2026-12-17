package dev.jellystructure.autofetch

import io.ktor.network.selector.SelectorManager
import io.ktor.network.sockets.UnixSocketAddress
import io.ktor.network.sockets.aSocket
import io.ktor.network.sockets.openReadChannel
import io.ktor.network.sockets.openWriteChannel
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readRemaining
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-8874 (FR-17.3) — the proxy on a real unix socket: what a program in the sandbox actually sends and gets back. */
class SandboxWireTest {
    private class MemStore : SiteStore {
        val rows = HashMap<String, SiteState>()
        override fun get(site: String) = rows[site] ?: SiteState(site)
        override fun put(state: SiteState) { rows[state.site] = state }
    }

    private class RobotsOnly : Transport {
        override suspend fun get(url: String) = if (url.endsWith("/robots.txt")) HttpReply(200, emptyMap(), "") else HttpReply(404, emptyMap(), "")
    }

    private suspend fun exchange(path: String, raw: String): String {
        val selector = SelectorManager(Dispatchers.Default)
        try {
            val socket = aSocket(selector).tcp().connect(UnixSocketAddress(path))
            val out = socket.openWriteChannel(autoFlush = false)
            val bytes = raw.encodeToByteArray()
            out.writeFully(bytes, 0, bytes.size); out.flush()
            val text = socket.openReadChannel().readRemaining().readByteArray().decodeToString()
            socket.close()
            return text
        } finally {
            selector.close()
        }
    }

    @Test
    fun `a request over the socket is paced answered and closed and a tunnel or a relative address is refused`() = runBlocking<Unit> {
        val dir = "/tmp/sandbox-wire-test-${kotlin.random.Random.nextLong().toString().filter { it.isDigit() }}"
        SystemFileSystem.createDirectories(Path(dir))
        val clock = FakeClock()
        val lanes = SiteLanes(MemStore(), RobotsOnly(), clock)
        val asked = ArrayList<String>()
        val proxy = SandboxProxy({ listOf("93.184.216.34") }, { req, deliver -> asked += req.url; deliver(UpstreamHead(200, listOf("Content-Type" to "text/plain", "Content-Length" to "5", "Transfer-Encoding" to "chunked")), ByteReadChannel("hello".encodeToByteArray())) })
        proxy.open(SandboxAccess(lanes, false, { true }, {}))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val server = SandboxProxyServer(proxy, "$dir/proxy.sock", scope)
        try {
            server.start()
            val ok = exchange("$dir/proxy.sock", "GET https://www.varpid.example.fo/a HTTP/1.1\r\nHost: www.varpid.example.fo\r\nUser-Agent: curl\r\n\r\n")
            assertTrue(ok.startsWith("HTTP/1.1 200 OK\r\n"), ok)
            assertTrue(ok.endsWith("\r\n\r\nhello"), ok)
            assertTrue(ok.contains("Connection: close"), ok)
            assertTrue(!ok.contains("Transfer-Encoding"), "the hop's framing is not forwarded")
            assertEquals(listOf("https://www.varpid.example.fo/a"), asked)

            val tunnel = exchange("$dir/proxy.sock", "CONNECT www.varpid.example.fo:443 HTTP/1.1\r\nHost: www.varpid.example.fo:443\r\n\r\n")
            assertTrue(tunnel.startsWith("HTTP/1.1 405"), tunnel)
            val relative = exchange("$dir/proxy.sock", "GET /api/health HTTP/1.1\r\nHost: backend:9505\r\n\r\n")
            assertTrue(relative.startsWith("HTTP/1.1 400"), relative)
            val chunked = exchange("$dir/proxy.sock", "POST https://www.varpid.example.fo/a HTTP/1.1\r\nTransfer-Encoding: chunked\r\n\r\n0\r\n\r\n")
            assertTrue(chunked.startsWith("HTTP/1.1 411"), chunked)
            val internal = exchange("$dir/proxy.sock", "GET http://10.20.30.40/ HTTP/1.1\r\nHost: 10.20.30.40\r\n\r\n")
            assertTrue(internal.startsWith("HTTP/1.1 403"), internal)
            assertEquals(1, asked.size, "nothing but the first request was made")
        } finally {
            server.stop(); scope.cancel()
            runCatching { SystemFileSystem.delete(Path("$dir/proxy.sock"), mustExist = false); SystemFileSystem.delete(Path(dir), mustExist = false) }
        }
    }
}
