package dev.jellystructure.server.routes

import dev.jellystructure.auth.DeviceKey
import dev.jellystructure.shared.tv.RecentSearchRequest
import dev.jellystructure.tv.RecentSearchStore
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post

/**
 * DEB-5842 (FR-10, FR-11) — `/api/tv/search/recent`, the viewer's last ten searches. Device-token routes like
 * `GET /tv/search`, and the user is always the device's own `jellyfinUserId`, never a value in the request. The query
 * travels in the POST body, so no access log or proxy log holds it, and nothing here logs one. A query the store does not
 * keep answers the unchanged list with 200, not an error.
 */
fun Route.recentSearchRoutes(store: RecentSearchStore) {
    get("/tv/search/recent") {
        call.respond(store.list(call.attributes[DeviceKey].jellyfinUserId))
    }
    post("/tv/search/recent") {
        val request = call.receive<RecentSearchRequest>()
        call.respond(store.record(call.attributes[DeviceKey].jellyfinUserId, request.query))
    }
    delete("/tv/search/recent") {
        call.respond(store.clear(call.attributes[DeviceKey].jellyfinUserId))
    }
}
