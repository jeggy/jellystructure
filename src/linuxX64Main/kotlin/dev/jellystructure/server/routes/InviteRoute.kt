package dev.jellystructure.server.routes

import dev.jellystructure.auth.SessionKey
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.model.PublicUrl
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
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
