package dev.jellystructure.music

import dev.jellystructure.config.ConfigStore
import io.ktor.http.ContentType
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * FR-276-A1 / FR-276-A2 — the real [MusicBrainzClient] against a loopback MusicBrainz, with an injected clock: a cached
 * answer lives 24 hours, and one release-group's answers can be dropped without touching any other.
 */
class MusicBrainzCacheTest {
    private val run = getpid().toString()

    private class Env(val mb: MusicBrainzClient, val asked: MutableList<String>, val clock: Clock)
    private class Clock(var now: Long)

    private fun <T> withServer(block: suspend Env.() -> T): T = runBlocking {
        val asked = ArrayList<String>()
        val json = ContentType.Application.Json
        val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            routing {
                get("/ws/2/release-group/{id}") { asked += call.request.local.uri; call.respondText("""{"id":"${call.parameters["id"]}","title":"T"}""", json) }
                get("/ws/2/release") {
                    asked += call.request.local.uri
                    val ids = when (call.request.queryParameters["release-group"]) { "rgA" -> listOf("a-r1", "a-r2"); else -> listOf("b-r1") }
                    call.respondText("""{"release-count":${ids.size},"release-offset":0,"releases":[${ids.joinToString(",") { """{"id":"$it","title":"R"}""" }}]}""", json)
                }
                get("/ws/2/release/{id}") {
                    asked += call.request.local.uri
                    val id = call.parameters["id"]!!
                    val rg = if (id.startsWith("a-")) "rgA" else "rgB"
                    call.respondText("""{"id":"$id","title":"R","release-group":{"id":"$rg"}}""", json)
                }
                get("/ws/2/artist/{id}") { asked += call.request.local.uri; call.respondText("""{"id":"${call.parameters["id"]}","name":"N"}""", json) }
            }
        }.start(wait = false)
        val port = server.engine.resolvedConnectors().first().port
        val cfg = ConfigStore("/tmp/jellystructure-test-mbcache-$run.toml").also { it.load() }
        val clock = Clock(1_000_000L)
        try {
            Env(MusicBrainzClient(cfg, FixedRateLimiter(200.0), base = "http://127.0.0.1:$port/ws/2", clock = { clock.now }), asked, clock).block()
        } finally {
            server.stop(100, 500)
            runCatching { platform.posix.remove("/tmp/jellystructure-test-mbcache-$run.toml") }
        }
    }

    @Test
    fun an_answer_is_served_for_a_day_and_read_again_after() = withServer<Unit> {
        mb.artist("art-1")
        assertEquals(1, asked.size)
        clock.now += 23 * 3600 + 59 * 60
        mb.artist("art-1")
        assertEquals(1, asked.size, "served from the cache at +23 h 59 m")
        clock.now += 61                      // +24 h 1 s after the read
        mb.artist("art-1")
        assertEquals(2, asked.size, "read again at +24 h 1 s")
        mb.artist("art-1")
        assertEquals(2, asked.size, "the fresh answer is cached again")
    }

    @Test
    fun refreshing_one_group_drops_its_answers_and_nothing_else() = withServer<Unit> {
        suspend fun readAll() {
            mb.releaseGroup("rgA"); mb.releasesOf("rgA"); mb.release("a-r1"); mb.releaseUrlRels("a-r1")
            mb.release("a-r9")                         // a pasted release URL: in no browse page, only its own answer names the group
            mb.releaseGroup("rgB"); mb.releasesOf("rgB"); mb.release("b-r1"); mb.artist("art-1")
        }
        readAll()
        val first = asked.size
        readAll()
        assertEquals(first, asked.size, "everything is served from the cache")

        mb.evictReleaseGroup("rgA")
        asked.clear()
        readAll()
        // A's group, its browse page, a-r1 under both `inc`s and the pasted a-r9 are asked again — and only those.
        assertEquals(5, asked.size, asked.toString())
        assertTrue(asked.none { "rgB" in it || "b-r1" in it || "/artist/" in it }, asked.toString())
        assertTrue(asked.any { it.startsWith("/ws/2/release/a-r9") }, asked.toString())
    }

    @Test
    fun the_cap_of_600_answers_stays() = withServer<Unit> {
        repeat(601) { mb.artist("art-$it") }
        val n = asked.size
        mb.artist("art-600"); assertEquals(n, asked.size)   // newest still cached
        mb.artist("art-0"); assertEquals(n + 1, asked.size) // oldest was dropped
    }
}
