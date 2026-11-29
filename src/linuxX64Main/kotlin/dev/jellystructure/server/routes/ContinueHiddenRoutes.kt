package dev.jellystructure.server.routes

import dev.jellystructure.auth.DeviceKey
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.ContinueHiddenRequest
import dev.jellystructure.tv.DetailService
import dev.jellystructure.tv.HomeFeedService
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.put

/**
 * DEB-5840 (FR-4) — `PUT /api/tv/continue/hidden`: take a movie or series out of the viewer's own Continue Watching row, or put it back.
 * The user is always the device's own `jellyfinUserId`. Jellyfin is never asked and no playstate is refreshed: the answer is the item's
 * [CardPlayState] from the caches, with FR-5's `in_continue` and `continue_hidden` as the write left them. An id that is not in the
 * viewer's list is not stored and answers `in_continue: false`.
 */
fun Route.continueHiddenRoute(homeFeedService: HomeFeedService, detailService: DetailService) {
    put("/tv/continue/hidden") {
        val device = call.attributes[DeviceKey]
        val req = call.receive<ContinueHiddenRequest>()
        homeFeedService.setContinueHidden(device, req.itemId, req.hidden)
        val ids = listOf(req.itemId)
        val answer = playstateAnswer(
            device.jellyfinUserId, detailService.getPlaystate(device, ids), ids, homeFeedService.continueEpisodes(device),
            newestEpisodes = homeFeedService.newestEpisodes(device, ids), continueFlags = homeFeedService.continueFlags(device, ids),
        )
        call.respond(answer[req.itemId] ?: CardPlayState())
    }
}
