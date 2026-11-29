package dev.jellystructure.server.routes

import dev.jellystructure.auth.DeviceKey
import dev.jellystructure.server.respondCachedBytes
import dev.jellystructure.tv.PlaybackService
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

/**
 * DEB-5849 (FR-3) — `GET /api/tv/previews/{item}/{source}/{width}/{sheet}.jpg`, device token: one sheet of a title's preview
 * pictures. Not under `/api/tv/image/` (public by item id): a sheet is frames of the title, so it passes the same visibility gate
 * as a start. A title the viewer may not see, a sheet past the last one and a title the media server made none for are all 404.
 */
fun Route.scrubPreviewRoute(playbackService: PlaybackService) {
    get("/tv/previews/{item}/{source}/{width}/{file}") {
        val device = call.attributes[DeviceKey]
        val item = call.parameters["item"] ?: return@get call.respond(HttpStatusCode.NotFound)
        val source = call.parameters["source"] ?: return@get call.respond(HttpStatusCode.NotFound)
        val width = call.parameters["width"]?.toIntOrNull() ?: return@get call.respond(HttpStatusCode.NotFound)
        val sheet = call.parameters["file"]?.takeIf { it.endsWith(".jpg") }?.removeSuffix(".jpg")?.toIntOrNull() ?: return@get call.respond(HttpStatusCode.NotFound)
        val (bytes, type) = playbackService.scrubPreviewSheet(device, item, source, width, sheet) ?: return@get call.respond(HttpStatusCode.NotFound)
        call.respondCachedBytes(bytes, ContentType.parse(type))
    }
}
