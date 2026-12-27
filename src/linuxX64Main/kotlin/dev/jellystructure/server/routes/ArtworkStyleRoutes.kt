package dev.jellystructure.server.routes

import dev.jellystructure.media.ArtworkStyleStore
import dev.jellystructure.media.ArtworkStyleTemplate
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

private val styleJson = Json { ignoreUnknownKeys = true }

/** A style as the studio reads it: the spec is the JSON it saved, not a string of it. */
@Serializable
private data class StyleAnswer(val id: Long, val name: String, val spec: JsonElement, @SerialName("created_at") val createdAt: Long)

private fun ArtworkStyleStore.Style.answer() = StyleAnswer(id, name, styleJson.parseToJsonElement(spec), createdAt)

private const val MAX_STYLE_BYTES = 16_000
private const val MAX_NAME_LENGTH = 60

/**
 * DEB-10843 (DEB-10826 FR-11.5) — `GET /api/artwork/styles`, `POST /api/artwork/styles` (create, or replace by name) and
 * `DELETE /api/artwork/styles/{id}`. Admin session only: the auth plugin gives a device token nothing outside `/api/tv/`. Not on the Ravilo wire.
 *
 * The body is `{"name": "…", "spec": {…}}`. The spec is stored as given; its `template` (FR-11.1) may hold only `{title}`, `{year}`, `{season}` and
 * `{season_name}` (FR-11.2), and a style with any other `{token}` is refused with `400` and the token named.
 */
fun Route.artworkStyleRoutes(styles: ArtworkStyleStore) {
    route("/artwork/styles") {
        get { call.respond(styles.all().map { it.answer() }) }

        post {
            val text = call.receiveText()
            if (text.length > MAX_STYLE_BYTES) return@post call.respond(HttpStatusCode.PayloadTooLarge, mapOf("error" to "That style is too large."))
            val body = runCatching { styleJson.parseToJsonElement(text).jsonObject }.getOrNull()
                ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "The body is not a JSON object."))
            val name = (body["name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (name.isEmpty() || name.length > MAX_NAME_LENGTH) {
                return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "A style needs a name of 1 to $MAX_NAME_LENGTH characters."))
            }
            val spec = body["spec"] as? JsonObject
                ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "A style needs a spec object."))
            val template = (spec["template"] as? JsonPrimitive)?.contentOrNull
            val unknown = template?.let { ArtworkStyleTemplate.unknownToken(it) }
            if (unknown != null) {
                return@post call.respond(HttpStatusCode.BadRequest, mapOf(
                    "error" to "{$unknown} is not a template token. A template takes {title}, {year}, {season} and {season_name}.",
                    "token" to unknown,
                ))
            }
            call.respond(styles.save(name, spec.toString()).answer())
        }

        delete("/{id}") {
            val id = call.parameters["id"]?.toLongOrNull() ?: return@delete call.respond(HttpStatusCode.BadRequest)
            if (styles.delete(id)) call.respond(HttpStatusCode.NoContent) else call.respond(HttpStatusCode.NotFound)
        }
    }
}
