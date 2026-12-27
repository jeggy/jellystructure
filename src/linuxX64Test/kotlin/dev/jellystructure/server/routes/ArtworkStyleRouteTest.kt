package dev.jellystructure.server.routes

import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.ArtworkStyleStore
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-10843 (DEB-10826 FR-11.2, FR-11.5) — the style routes: create, replace by name, delete, one name once, and a template that takes only stored data. */
class ArtworkStyleRouteTest {
    private val dbPath = "/tmp/jellystructure-test-10843-styles-${getpid()}.db"
    private val db: JellystructureDb = createDatabase(dbPath)
    private var now = 100L
    private val styles = ArtworkStyleStore(db) { now++ }

    @AfterTest fun cleanup() {
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.unlink(dbPath)
    }

    private fun run(block: suspend HttpClient.() -> Unit) = testApplication {
        application {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            routing { route("/api") { artworkStyleRoutes(styles) } }
        }
        client.block()
    }

    private suspend fun HttpClient.save(body: String) = post("/api/artwork/styles") { contentType(ContentType.Application.Json); setBody(body) }
    private fun style(name: String, template: String = "{title}", size: Double = 0.09) =
        """{"name":"$name","spec":{"font":"Bebas","fill":"#ffffff","size":$size,"template":"$template","align":"center"}}"""
    private suspend fun HttpClient.list(): JsonArray = Json.parseToJsonElement(get("/api/artwork/styles").bodyAsText()).jsonArray

    @Test fun `a style is created and listed with its spec as the studio saved it`() = run {
        val r = save(style("Bold centred", "{title} ({year})"))
        assertEquals(HttpStatusCode.OK, r.status)
        val rows = list()
        assertEquals(1, rows.size)
        val row = rows[0].jsonObject
        assertEquals("Bold centred", row["name"]!!.jsonPrimitive.content)
        assertEquals(100L, row["created_at"]!!.jsonPrimitive.content.toLong(), "the creation time is the store's clock")
        val spec = row["spec"] as JsonObject
        assertEquals("{title} ({year})", spec["template"]!!.jsonPrimitive.content)
        assertEquals("Bebas", spec["font"]!!.jsonPrimitive.content)
        assertEquals("center", spec["align"]!!.jsonPrimitive.content)
    }

    @Test fun `saving under a name that exists replaces that style and there is never a second`() = run {
        val first = Json.parseToJsonElement(save(style("Poster title", size = 0.09)).bodyAsText()).jsonObject
        val again = Json.parseToJsonElement(save(style("Poster title", "{title} · {season_name}", size = 0.12)).bodyAsText()).jsonObject
        save(style("Another"))
        val rows = list()
        assertEquals(listOf("Another", "Poster title"), rows.map { it.jsonObject["name"]!!.jsonPrimitive.content })
        assertEquals(first["id"], again["id"], "the replaced style keeps its id")
        val replaced = rows.first { it.jsonObject["name"]!!.jsonPrimitive.content == "Poster title" }.jsonObject
        assertEquals("{title} · {season_name}", replaced["spec"]!!.jsonObject["template"]!!.jsonPrimitive.content)
        assertEquals(first["created_at"], replaced["created_at"], "and the time it was first saved")
    }

    @Test fun `the name is unique in the table itself`() {
        styles.save("One", """{"template":"{title}"}""")
        val duplicate = runCatching { db.artworkStyleQueries.insertStyle("One", "{}", 1L) }
        assertTrue(duplicate.isFailure, "the UNIQUE constraint, not Kotlin, keeps a name once")
        assertEquals(1, styles.all().size)
    }

    @Test fun `a style is deleted by id and an id that is not there is a 404`() = run {
        val a = Json.parseToJsonElement(save(style("A")).bodyAsText()).jsonObject["id"]!!.jsonPrimitive.int
        save(style("B"))
        assertEquals(HttpStatusCode.NoContent, delete("/api/artwork/styles/$a").status)
        assertEquals(listOf("B"), list().map { it.jsonObject["name"]!!.jsonPrimitive.content })
        assertEquals(HttpStatusCode.NotFound, delete("/api/artwork/styles/$a").status)
        assertEquals(HttpStatusCode.BadRequest, delete("/api/artwork/styles/abc").status)
    }

    @Test fun `a template token other than title year season and season_name is refused and nothing is stored`() = run {
        for (bad in listOf("{title} {director}", "{Title}", "{}", "{season name}", "{ title }")) {
            val r = save(style("Bad", bad))
            assertEquals(HttpStatusCode.BadRequest, r.status, bad)
            assertTrue("template" in r.bodyAsText(), bad)
        }
        assertEquals("director", Json.parseToJsonElement(save(style("Bad", "{title} {director}")).bodyAsText()).jsonObject["token"]!!.jsonPrimitive.content)
        assertEquals(0, list().size)
        assertEquals(HttpStatusCode.OK, save(style("Every token", "{title} {year} S{season} {season_name}")).status)
        assertEquals(HttpStatusCode.OK, save(style("Plain text", "Coming soon")).status)
        assertEquals(HttpStatusCode.OK, save("""{"name":"No template","spec":{"font":"Bebas"}}""").status)
    }

    @Test fun `a body without a name or a spec object is a 400`() = run {
        assertEquals(HttpStatusCode.BadRequest, save("""{"spec":{}}""").status)
        assertEquals(HttpStatusCode.BadRequest, save("""{"name":"  ","spec":{}}""").status)
        assertEquals(HttpStatusCode.BadRequest, save("""{"name":"${"x".repeat(61)}","spec":{}}""").status)
        assertEquals(HttpStatusCode.BadRequest, save("""{"name":"X"}""").status)
        assertEquals(HttpStatusCode.BadRequest, save("""{"name":"X","spec":"{title}"}""").status)
        assertEquals(HttpStatusCode.BadRequest, save("not json").status)
        assertEquals(0, list().size)
    }
}
