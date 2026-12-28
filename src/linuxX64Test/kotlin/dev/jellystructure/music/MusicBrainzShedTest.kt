package dev.jellystructure.music

import dev.jellystructure.config.ConfigStore
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** FR-276-A7 — a search MusicBrainz sheds with a 503 is asked again, up to six times in all, and then gives up. */
class MusicBrainzShedTest {
    private val run = getpid().toString()

    private fun <T> withServer(refusals: Int, block: suspend (MusicBrainzClient, MutableList<String>) -> T): T = runBlocking {
        val asked = ArrayList<String>()
        val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            routing {
                get("/ws/2/release-group") {
                    asked += call.request.local.uri
                    if (asked.size <= refusals) {
                        call.response.header("Retry-After", "0")
                        call.respond(HttpStatusCode.ServiceUnavailable, "{}")
                    } else call.respondText("""{"release-groups":[{"id":"rg1","title":"T"}]}""", ContentType.Application.Json)
                }
            }
        }.start(wait = false)
        val port = server.engine.resolvedConnectors().first().port
        val path = "/tmp/jellystructure-test-mbshed-$run.toml"
        val cfg = ConfigStore(path).also { it.load() }
        try {
            block(MusicBrainzClient(cfg, FixedRateLimiter(200.0), base = "http://127.0.0.1:$port/ws/2", minWaitMs = 5L), asked)
        } finally {
            server.stop(100, 500)
            runCatching { platform.posix.remove(path) }
        }
    }

    @Test
    fun a_search_refused_four_times_is_answered_on_the_fifth() = withServer<Unit>(refusals = 4) { mb, asked ->
        val groups = mb.searchReleaseGroupsFree("anything")
        assertEquals(listOf("rg1"), groups?.map { it.id })
        assertEquals(5, asked.size)
    }

    @Test
    fun a_search_refused_every_time_is_tried_six_times_and_gives_no_answer() = withServer<Unit>(refusals = 100) { mb, asked ->
        assertNull(mb.searchReleaseGroupsFree("anything"))
        assertEquals(MusicBrainzClient.MAX_TRIES, asked.size)
        assertNotNull(mb.lastOutcome)
    }
}
