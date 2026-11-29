package dev.jellystructure.ravilo.ui.screens

import com.sun.net.httpserver.HttpServer
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-5850 (FR-7) — `TvApiClient.healthOk` is true only for a 200 whose JSON says `"status":"ok"`: a refusal, another page or no answer is just false. */
class ServerHealthProbeTest {
    private fun serving(status: Int, body: String, check: (String) -> Unit) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/health") { ex ->
            val bytes = body.toByteArray()
            ex.sendResponseHeaders(status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        try { check("http://127.0.0.1:${server.address.port}") } finally { server.stop(0) }
    }

    private fun ok(url: String) = runBlocking { TvApiClient(HttpClient(OkHttp), url, { null }, platform = "tv").healthOk() }

    @Test fun `a 200 with status ok is a server`() = serving(200, """{"status":"ok","version":"1.0"}""") { assertTrue(ok(it)) }

    @Test fun `a 200 that is another page is not`() = serving(200, "<!doctype html><title>x</title>") { assertFalse(ok(it)) }

    @Test fun `a 200 with another status is not`() = serving(200, """{"status":"starting"}""") { assertFalse(ok(it)) }

    @Test fun `a refusal is not`() = serving(503, """{"status":"ok"}""") { assertFalse(ok(it)) }

    @Test fun `no answer is not`() = assertFalse(ok("http://127.0.0.1:1"))
}
