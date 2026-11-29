package dev.jellystructure.server.routes

import dev.jellystructure.auth.SessionKey
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.model.PublicUrl
import dev.jellystructure.tv.InvitePages
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.serialization.Serializable

/** DEB-5850 (FR-1) — what an admin hands a new viewer: the invite link and the address to type on a TV. Both null while `public_url` is unset or invalid. */
@Serializable
internal data class RaviloInvite(val url: String? = null, val address: String? = null)

/** DEB-5850 (FR-1) — both values come from [publicUrl] (configuration) and nothing a request carried (FR-227-4). `address` is the host and port with no scheme, as `SingleSignOnService.publicHost()`. */
internal fun raviloInviteFor(publicUrl: String): RaviloInvite {
    val origin = PublicUrl.effective(publicUrl) ?: return RaviloInvite()
    return RaviloInvite(url = "$origin/join", address = origin.substringAfter("://"))
}

/** DEB-5850 (FR-1) — `GET /tv/admin/invite`, admin session only (a device token or no session is refused, like `/tv/admin/overview`). */
internal fun Route.inviteRoute(configStore: ConfigStore) {
    get("/tv/admin/invite") {
        runCatching { call.attributes[SessionKey] }.getOrNull()
            ?: return@get call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "Not logged in"))
        call.respond(raviloInviteFor(configStore.current.publicUrl))
    }
}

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
