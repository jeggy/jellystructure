package dev.jellystructure.server.routes

import dev.jellystructure.config.ConfigStore
import dev.jellystructure.model.PublicUrl
import dev.jellystructure.tv.InvitePages
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

/**
 * DEB-5850 (FR-3) — `GET /join` on the backend's public origin, NOT under `/api`: a page for someone with no app yet, so it is open. Built from
 * configuration per request ([ConfigStore.current] and `raviloWebUrl`, the same two values `SingleSignOnService.webBase()` reads) and from nothing a
 * request carries, so its query string is ignored. It reveals nothing the open code mint already does, so it has no rate limit of its own.
 * Registered ahead of the admin console's catch-all.
 */
fun Route.invitePageRoute(configStore: ConfigStore) {
    get("/join") {
        call.response.header("Referrer-Policy", "no-referrer")
        call.response.header(HttpHeaders.CacheControl, "no-store")
        val lang = InvitePages.languageFor(call.request.headers[HttpHeaders.AcceptLanguage])
        val html = ContentType.parse("text/html; charset=utf-8")
        val publicUrl = PublicUrl.effective(configStore.current.publicUrl)
        if (publicUrl == null) {
            call.respondText(InvitePages.renderNotSetUp(lang), html, HttpStatusCode.NotFound)
        } else {
            call.respondText(InvitePages.render(lang, publicUrl, configStore.raviloWebUrl ?: publicUrl), html)
        }
    }
}
