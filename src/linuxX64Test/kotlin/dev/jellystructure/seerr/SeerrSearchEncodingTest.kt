package dev.jellystructure.seerr

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.uri
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * DEB-8380 (R171, FR-3) — a fake Seerr that, like its request validator, reads the raw query string and
 * answers 400 when the `query` value carries any raw reserved character (`+` included).
 */
class SeerrSearchEncodingTest {
    private val reserved = ":/?#[]@!$&'()*+,;="

    private val seerr = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
        routing {
            get("/api/v1/search") {
                val raw = call.request.uri.substringAfter('?', "").split('&')
                    .first { it.startsWith("query=") }.removePrefix("query=")
                if (raw.any { it in reserved }) {
                    call.respondText("""{"message":"Parameter 'query' must be url encoded"}""", ContentType.Application.Json, HttpStatusCode.BadRequest)
                } else {
                    val q = call.request.queryParameters["query"].orEmpty().replace("\\", "\\\\").replace("\"", "\\\"")
                    call.respondText(
                        """{"page":1,"totalPages":1,"totalResults":1,"results":[{"id":1,"mediaType":"movie","title":"$q"}]}""",
                        ContentType.Application.Json,
                    )
                }
            }
        }
    }.also { it.start(wait = false) }

    @AfterTest
    fun tearDown() {
        seerr.stop(0, 0)
    }

    private fun titlesFor(q: String): List<String?> = runBlocking {
        val port = seerr.engine.resolvedConnectors().first().port
        SeerrClient().search("http://127.0.0.1:$port", "key", q)!!.results.map { it.title }
    }

    @Test fun `one word`() = assertEquals(listOf<String?>("alpha"), titlesFor("alpha"))
    @Test fun `a space is sent as percent 20`() = assertEquals(listOf<String?>("alpha beta"), titlesFor("alpha beta"))
    @Test fun `apostrophe colon parentheses and bang`() =
        assertEquals(listOf<String?>("alpha's beta: gamma (1990)!"), titlesFor("alpha's beta: gamma (1990)!"))
    @Test fun `a literal plus survives`() = assertEquals(listOf<String?>("alpha+beta"), titlesFor("alpha+beta"))
}
