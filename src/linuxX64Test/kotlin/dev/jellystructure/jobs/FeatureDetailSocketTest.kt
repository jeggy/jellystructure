package dev.jellystructure.jobs

import dev.jellystructure.model.FeatureDetail
import dev.jellystructure.tv.openDescriptorCount
import io.ktor.client.HttpClient
import io.ktor.client.engine.curl.Curl
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * DEB-11744 (DEB-11476, FR-12.2, acceptance 7) — over real sockets and the real [WsBroadcaster]: `processing_feature_detail` reaches a socket only when that socket
 * subscribed to that feature. A second tab on Activity ▸ Now, which never subscribes, receives none, and every other event still reaches everyone.
 */
class FeatureDetailSocketTest {
    private class Sock(scope: CoroutineScope, client: HttpClient, port: Int, val sendOnOpen: List<String>) {
        private val lock = Mutex()
        private val got = mutableListOf<String>()
        @kotlin.concurrent.Volatile var session: DefaultClientWebSocketSession? = null
        val job = scope.launch {
            runCatching {
                client.webSocket("ws://127.0.0.1:$port/ws") {
                    session = this
                    sendOnOpen.forEach { send(Frame.Text(it)) }
                    for (fr in incoming) if (fr is Frame.Text) lock.withLock { got += fr.readText() }
                }
            }
        }
        suspend fun frames(): List<String> = lock.withLock { got.toList() }
        suspend fun details(): List<String> = frames().filter { "\"processing_feature_detail\"" in it }
        suspend fun send(text: String) { session!!.send(Frame.Text(text)) }
    }

    private suspend fun waitFor(what: String, check: suspend () -> Boolean) {
        val ok = runCatching { withTimeout(10_000) { while (!check()) delay(25) } }.isSuccess
        if (!ok) fail("timed out waiting for: $what")
    }

    private val known = setOf("music", "segments")
    private suspend fun detailOf(id: String): FeatureDetail? = if (id in known) FeatureDetail(id = id, name = id) else null

    @Test fun aDetailGoesOnlyToTheSocketsThatHaveThatFeatureOpen() = runBlocking {
        if (openDescriptorCount() > 700) { println("FeatureDetailSocketTest: too many descriptors already open — skipped in this run"); return@runBlocking }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val broadcaster = WsBroadcaster()
        val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            install(WebSockets)
            routing {
                webSocket("/ws") {
                    broadcaster.register(this)
                    try { for (f in incoming) if (f is Frame.Text) broadcaster.handleClientText(this, f.readText(), ::detailOf) } finally { broadcaster.unregister(this) }
                }
            }
        }.start(wait = false)
        val port = server.engine.resolvedConnectors().first().port
        val client = HttpClient(Curl) { install(io.ktor.client.plugins.websocket.WebSockets) }
        try {
            val musicPage = Sock(scope, client, port, listOf("""{"type":"subscribe_feature_detail","feature":"music"}"""))
            val nowTab = Sock(scope, client, port, emptyList())   // Activity ▸ Now: never subscribes
            val introPage = Sock(scope, client, port, listOf("""{"type":"subscribe_feature_detail","feature":"segments"}"""))
            val nobody = Sock(scope, client, port, listOf("""{"type":"subscribe_feature_detail","feature":"no-such-feature"}"""))
            waitFor("both pages got the detail they subscribed to") { musicPage.details().size == 1 && introPage.details().size == 1 }
            assertTrue("\"id\":\"music\"" in musicPage.details().single())
            assertEquals(setOf("music", "segments"), broadcaster.subscribedFeatures(), "an id that is no feature is no subscription")

            // A push for Music reaches the Music page and no other socket.
            broadcaster.broadcast(JobEvent.ProcessingFeatureDetailChanged(FeatureDetail(id = "music", name = "Music", state = "running")))
            waitFor("the Music page got the push") { musicPage.details().size == 2 }
            delay(300)
            assertEquals(emptyList(), nowTab.details(), "Activity ▸ Now never receives a feature's detail")
            assertEquals(1, introPage.details().size, "a page open on another feature gets nothing")
            assertEquals(emptyList(), nobody.details())

            // Every other event still reaches everyone.
            broadcaster.broadcast(JobEvent.Started("job-1", 3))
            waitFor("every socket got the ordinary event") { listOf(musicPage, nowTab, introPage, nobody).all { s -> s.frames().any { "\"started\"" in it } } }

            // Unsubscribing stops it, and re-subscribing to another feature moves it.
            musicPage.send("""{"type":"unsubscribe_feature_detail"}""")
            waitFor("Music is no longer open anywhere") { broadcaster.subscribedFeatures() == setOf("segments") }
            broadcaster.broadcastFeatureDetail("music", JobEvent.ProcessingFeatureDetailChanged(FeatureDetail(id = "music", name = "Music")))
            delay(300)
            assertEquals(2, musicPage.details().size)
            musicPage.send("""{"type":"subscribe_feature_detail","feature":"segments"}""")
            waitFor("the page moved to Intro & credits") { musicPage.details().size == 3 && "\"id\":\"segments\"" in musicPage.details().last() }
            assertEquals(setOf("segments"), broadcaster.subscribedFeatures())

            // A closed socket drops its subscription.
            introPage.job.cancel(); musicPage.job.cancel()
            waitFor("no feature is open once the pages close") { broadcaster.subscribedFeatures().isEmpty() }
        } finally {
            runCatching { client.close() }
            runCatching { server.stop(100, 500) }
            scope.cancel()
        }
    }

    @Test fun theDetailEventNeverTravelsThroughTheGeneralBroadcastToASocketThatDidNotAsk() = runBlocking {
        val broadcaster = WsBroadcaster()
        val seen = mutableListOf<JobEvent>()
        broadcaster.observe { seen += it }
        broadcaster.broadcast(JobEvent.ProcessingFeatureDetailChanged(FeatureDetail(id = "music", name = "Music")))
        assertEquals(emptyList(), seen, "it is routed to subscribers only, and in-process observers are not a socket")
        assertEquals(emptySet(), broadcaster.subscribedFeatures())
    }
}
