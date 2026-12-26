package dev.jellystructure.server.routes

import dev.jellystructure.media.ArtworkSnapshots
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.SnapshotRefused
import dev.jellystructure.media.assetFilePath
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.http.contentType
import io.ktor.server.request.receiveMultipart
import io.ktor.server.request.receiveText
import io.ktor.server.request.contentType
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.utils.io.readRemaining
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The studio's `POST …/artwork/snapshots` body (studio FR-2.7). [season] is additive: a season poster's frames come from that season's episodes (FR-2.1). */
@Serializable
private data class SnapshotsRequest(
    val count: Int = 6,
    val exclude: List<Double> = emptyList(),
    val at: Double? = null,
    val episode: String? = null,
    val season: Int? = null,
)

@Serializable private data class FromRequest(val asset: String = "")

/** [target] is additive: the picture is enlarged only when it is below that target's minimum (FR-13.2, FR-3.4). */
@Serializable private data class EnlargeRequest(val factor: Double = 0.0, val target: String? = null)

private val json = Json { ignoreUnknownKeys = true }

/**
 * DEB-10841 (studio FR-2.7, FR-13.2) — the artwork studio's snapshot routes. Admin session only: they sit under `/api/media`, which the auth
 * plugin gates to the admin cookie, never under `/api/tv/`. Nothing here is on the Ravilo wire.
 */
fun Route.artworkSnapshotRoutes(store: MediaStore, snapshots: ArtworkSnapshots) {
    route("/media/{id}/artwork/snapshots") {
        post {
            val item = store.resolve(call.parameters["id"] ?: return@post call.respond(HttpStatusCode.BadRequest))
                ?: return@post call.respond(HttpStatusCode.NotFound)
            val req = decode<SnapshotsRequest>(call.receiveText()) ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "that body is not a snapshot request"))
            answer(call) {
                snapshots.cutSnapshots(item, req.count, req.exclude.map { it.toInt() }, req.at?.toInt(), req.episode, req.season)
            }
        }

        post("/from") {
            val item = store.resolve(call.parameters["id"] ?: return@post call.respond(HttpStatusCode.BadRequest))
                ?: return@post call.respond(HttpStatusCode.NotFound)
            if (call.request.contentType().match(ContentType.MultiPart.FormData)) {
                var bytes: ByteArray? = null
                call.receiveMultipart().forEachPart { part ->
                    if (part is PartData.FileItem && part.name == "file") bytes = part.provider().readRemaining().readByteArray()
                    part.dispose()
                }
                val body = bytes?.takeIf { it.isNotEmpty() } ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "no file data received"))
                answer(call) { snapshots.ingest(item, body, "upload") }
            } else {
                val req = decode<FromRequest>(call.receiveText()) ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "that body is not a picture request"))
                val file = when (req.asset) {
                    "poster" -> "poster.jpg"
                    "backdrop" -> "fanart.jpg"
                    else -> return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "asset must be poster or backdrop"))
                }
                val path = Path(assetFilePath(item, file))
                val bytes = runCatching { if (SystemFileSystem.exists(path)) SystemFileSystem.source(path).buffered().use { it.readByteArray() } else null }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "This title has no ${req.asset} yet."))
                answer(call) { snapshots.ingest(item, bytes, req.asset) }
            }
        }

        get("/{token}") {
            val item = store.resolve(call.parameters["id"] ?: return@get call.respond(HttpStatusCode.BadRequest))
                ?: return@get call.respond(HttpStatusCode.NotFound)
            val bytes = snapshots.read(item.id, call.parameters["token"].orEmpty()) ?: return@get call.respond(HttpStatusCode.NotFound)
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respondBytes(bytes, ContentType.Image.JPEG)
        }

        post("/{token}/enlarge") {
            val item = store.resolve(call.parameters["id"] ?: return@post call.respond(HttpStatusCode.BadRequest))
                ?: return@post call.respond(HttpStatusCode.NotFound)
            val req = decode<EnlargeRequest>(call.receiveText()) ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "that body is not an enlarge request"))
            answer(call) { snapshots.enlarge(item.id, call.parameters["token"].orEmpty(), req.factor, req.target) }
        }
    }
}

private inline fun <reified T> decode(text: String): T? =
    if (text.isBlank()) json.decodeFromString<T>("{}") else runCatching { json.decodeFromString<T>(text) }.getOrNull()

/** Runs [block] and answers its value, or a [SnapshotRefused] as its status and `{"error": …}`. */
private suspend inline fun <reified T : Any> answer(call: io.ktor.server.application.ApplicationCall, block: () -> T) {
    val result = try { block() } catch (e: SnapshotRefused) {
        call.response.header(HttpHeaders.CacheControl, "no-store")
        call.respond(HttpStatusCode.fromValue(e.status), mapOf("error" to (e.message ?: "refused")))
        return
    }
    call.respond(result)
}
