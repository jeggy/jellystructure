package dev.jellystructure.ravilo.ui.screens

import com.sun.net.httpserver.HttpServer
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-5835 (FR-6) — a detail toggle shows its change at once; a failed write puts the overlay back and publishes nothing;
 * a successful one publishes the server's answer; a second press while one is pending is ignored.
 */
class DetailToggleRollbackTest {
    private val agree = AtomicBoolean(false)
    private val writes = AtomicInteger(0)
    private lateinit var server: HttpServer
    private lateinit var api: TvApiClient

    private fun start(holdMs: Long = 0) {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/tv/played") { ex ->
            writes.incrementAndGet()
            if (holdMs > 0) Thread.sleep(holdMs)
            if (agree.get()) {
                val body = RaviloWireJson.encodeToString(
                    MapSerializer(String.serializer(), CardPlayState.serializer()), mapOf("ep1" to CardPlayState(played = true)),
                ).toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, body.size.toLong()); ex.responseBody.use { it.write(body) }
            } else { ex.sendResponseHeaders(500, -1); ex.close() }
        }
        server.executor = java.util.concurrent.Executors.newCachedThreadPool()
        server.start()
        api = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${server.address.port}", { "token" }, platform = "tv")
    }

    private suspend fun <T> until(f: () -> T?): T = withTimeout(5_000) { var v = f(); while (v == null) { delay(20); v = f() }; v!! }

    @Test
    fun `a failed write restores the overlay, publishes nothing and reports the cause`() = runBlocking {
        start()
        try {
            val failures = mutableListOf<Throwable?>()
            val store = SeriesDetailStore(api) { failures += it }
            val published = mutableListOf<Map<String, CardPlayState>>()
            val job = launch(kotlinx.coroutines.Dispatchers.Default) { WatchedBus.patches.collect { published += it } }
            delay(100)
            store.setEpisodePlayed("ep1", true)
            assertEquals(true, store.playstateOverlay.value["ep1"]?.played)   // flipped at once
            until { failures.takeIf { it.isNotEmpty() } }
            assertNull(store.playstateOverlay.value["ep1"])                  // and back
            delay(200)
            assertTrue(published.isEmpty())
            job.cancel()
        } finally { server.stop(0) }
    }

    @Test
    fun `a successful write publishes the server state`() = runBlocking {
        start()
        agree.set(true)
        try {
            val store = SeriesDetailStore(api) { }
            val got = kotlinx.coroutines.CompletableDeferred<Map<String, CardPlayState>>()
            val job = launch(kotlinx.coroutines.Dispatchers.Default) { got.complete(WatchedBus.patches.first()) }
            delay(100)
            store.setEpisodePlayed("ep1", true)
            assertEquals(true, withTimeout(5_000) { got.await() }["ep1"]?.played)
            assertEquals(true, store.playstateOverlay.value["ep1"]?.played)
            job.cancel()
        } finally { server.stop(0) }
    }

    @Test
    fun `a second press is ignored while one is pending`() = runBlocking {
        start(holdMs = 600)
        try {
            val store = SeriesDetailStore(api) { }
            store.setEpisodePlayed("ep1", true)
            store.setEpisodePlayed("ep1", false)
            assertEquals(true, store.playstateOverlay.value["ep1"]?.played)   // the second press changed nothing
            delay(1_200)
            assertEquals(1, writes.get())
        } finally { server.stop(0) }
    }
}
