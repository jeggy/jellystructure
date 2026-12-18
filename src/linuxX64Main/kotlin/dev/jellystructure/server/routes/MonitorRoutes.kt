package dev.jellystructure.server.routes

import dev.jellystructure.auth.MonitorTokenKey
import dev.jellystructure.log.Logger
import dev.jellystructure.model.MonitorFrame
import dev.jellystructure.monitor.MONITOR_CLOSE_TOO_MANY
import dev.jellystructure.monitor.MonitorHub
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import dev.jellystructure.server.respondCachedBytes
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/** FR-15 — the monitor's wire: snake_case DTOs, a `null` written as `null`, frames discriminated by `type`. */
val MONITOR_JSON = Json { encodeDefaults = true; explicitNulls = true; classDiscriminator = "type" }

/**
 * DEB-8533 (FR-4, FR-12, FR-13, FR-14) + DEB-9226 (FR-33) — the monitor routes. `AuthPlugin` has already judged the call: a `jsm_` bearer and
 * nothing else reaches them (any other credential is a 401 there), read-only, `MonitorTokenKey` on the call. They return the hub's
 * state and make no Jellyfin call of their own, and write nothing.
 */
fun Route.monitorRoutes(hub: MonitorHub, images: dev.jellystructure.monitor.MonitorImageSource? = null) {
    route("/monitor") {
        get("/summary") {
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respondText(MONITOR_JSON.encodeToString(dev.jellystructure.model.MonitorSummary.serializer(), hub.summary()), ContentType.Application.Json)
        }
        get("/sessions") {
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respondText(MONITOR_JSON.encodeToString(dev.jellystructure.model.MonitorSessions.serializer(), hub.sessions()), ContentType.Application.Json)
        }
        // DEB-9226 (FR-33) — one picture, by type and id, and only of what plays now (or ended within 5 minutes). Anything else is the
        // same 404 as an id that does not exist, so the answer says nothing about what the library holds. Never routed through
        // /api/tv/image: a `jsm_` header there is a 403 by design.
        get("/image/{type}/{id}") {
            val type = call.parameters["type"].orEmpty()
            val id = call.parameters["id"].orEmpty()
            val notPlaying = suspend { call.respond(HttpStatusCode.NotFound, mapOf("error" to "not_playing")) }
            if (!hub.imageServable(type, id)) return@get notPlaying()
            val (bytes, contentType) = images?.serve(type, id) ?: return@get notPlaying()
            call.respondCachedBytes(bytes, ContentType.parse(contentType), private = true)
        }
        // The token rides the Authorization header only (FR-3): a browser cannot set one on a WebSocket, and this is not for browsers.
        webSocket("/events") {
            val token = call.attributes.getOrNull(MonitorTokenKey)
            if (token == null) {
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "monitor_token_invalid"))
                return@webSocket
            }
            // AuthPlugin refuses the 5th socket with a 429 before the upgrade; two upgrades racing past it meet this.
            val opened = hub.subscribe(token.id)
            if (opened == null) {
                close(CloseReason(MONITOR_CLOSE_TOO_MANY, "too_many_sockets"))
                return@webSocket
            }
            val sub = opened.subscription
            try {
                send(Frame.Text(MONITOR_JSON.encodeToString(MonitorFrame.serializer(), opened.snapshot)))
                val writer = launch {
                    try {
                        while (true) {
                            val frame = sub.nextFrame() ?: break
                            send(Frame.Text(MONITOR_JSON.encodeToString(MonitorFrame.serializer(), frame)))
                        }
                        val (code, text) = sub.closeReason()
                        if (code != 0.toShort()) close(CloseReason(code, text))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        // The client is gone: the read loop below ends on its own.
                    }
                }
                try {
                    for (frame in incoming) if (frame is Frame.Close) break   // a monitor socket says nothing to the server
                } finally {
                    writer.cancel()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Logger.warn("Monitor socket dropped: ${e::class.simpleName}", "monitor")
            } finally {
                hub.unsubscribe(sub)
            }
        }
    }
}
