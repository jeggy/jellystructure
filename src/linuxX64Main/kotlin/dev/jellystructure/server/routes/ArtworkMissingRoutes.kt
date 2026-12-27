package dev.jellystructure.server.routes

import dev.jellystructure.media.ArtworkMissing
import dev.jellystructure.media.MediaStore
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

/**
 * DEB-10843 (DEB-10826 FR-12.5) — `GET /api/media/health/artwork-missing[?summary=1]`, the *Artwork to make* list, modelled on
 * `GET /media/health/audio-editions` (DEB-10766). `summary=1` answers the count only, for the Library's chip. Admin session only.
 */
fun Route.artworkMissingRoutes(store: MediaStore, missing: ArtworkMissing) {
    get("/media/health/artwork-missing") {
        call.respond(missing.list(store.allItems(), summary = call.request.queryParameters["summary"] == "1"))
    }
}
