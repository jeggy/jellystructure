package dev.jellystructure.auth

import io.ktor.http.HttpStatusCode
import io.ktor.server.request.httpMethod
import io.ktor.http.decodeURLPart
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.request.path
import io.ktor.server.response.respond
import io.ktor.util.AttributeKey

val SessionKey = AttributeKey<SessionData>("JsSession")
val DeviceKey = AttributeKey<DeviceData>("RaviloDevice")
val ApiKeyAttr = AttributeKey<ApiKeyData>("RaviloApiKey")

// DEB-1508 (FR-3) — a request that presented Hervør's support seat token carries the token's id here, and no SessionKey.
// The route reads it to write as HERVOR; a handler that finds it knows the call is the seat's and not an admin's.
val SupportSeatKey = AttributeKey<String>("SupportSeatToken")

// DEB-8533 (FR-3) — a request that presented a live monitor token carries the token's id and name here, and no SessionKey. The
// monitor routes read it; a handler that finds it knows the call is the monitor's and not an admin's.
val MonitorTokenKey = AttributeKey<MonitorTokenData>("MonitorToken")

const val MONITOR_TOKEN_PREFIX = "jsm_"

/** DEB-8533 (FR-4) — the three monitor routes. `events` is the WebSocket upgrade, which is a GET. */
internal const val MONITOR_EVENTS_PATH = "/api/monitor/events"
internal val MONITOR_PATHS = setOf("/api/monitor/summary", "/api/monitor/sessions", MONITOR_EVENTS_PATH)

/** DEB-9226 (FR-33) — the fourth route, `GET /api/monitor/image/{type}/{id}`: the only one with path parameters, so the only prefix match. */
internal const val MONITOR_IMAGE_PREFIX = "/api/monitor/image/"

private fun isMonitorPath(path: String): Boolean = path in MONITOR_PATHS || path.startsWith(MONITOR_IMAGE_PREFIX)

/** DEB-1508 (FR-3) — what a `jss_` bearer comes to. Unknown or revoked → 401; live with the switch off → 403; live and on → the call is judged against [SEAT_ROUTES]. */
// Plain objects, compared with `==`: on Kotlin/Native a `data object` answered `is` for its sibling (`Disabled is Invalid` read true).
sealed interface SeatTokenCheck {
    object Invalid : SeatTokenCheck
    object Disabled : SeatTokenCheck
    class Live(val tokenId: String) : SeatTokenCheck
}

const val SEAT_TOKEN_PREFIX = "jss_"

private val SEAT_TICKET = Regex("^/api/support/tickets/[^/]+$")
private val SEAT_TICKET_MESSAGES = Regex("^/api/support/tickets/[^/]+/messages$")
private val SEAT_TICKET_FORWARD = Regex("^/api/support/tickets/[^/]+/forward$")

/**
 * DEB-1508 (FR-4) — the five calls the seat token may make, and nothing else. Method and the *decoded* routing path, the same
 * one every other branch matches on. A ticket outside the seat's reach on one of these is the route's 404, not this 403.
 */
internal fun seatMayCall(method: io.ktor.http.HttpMethod, path: String): Boolean = when (method) {
    io.ktor.http.HttpMethod.Get -> path == "/api/support/summary" || path == "/api/support/tickets" || SEAT_TICKET.matches(path)
    io.ktor.http.HttpMethod.Post -> SEAT_TICKET_MESSAGES.matches(path) || SEAT_TICKET_FORWARD.matches(path)
    else -> false
}

// Phase 236 (FR-236-3, dev review item 5) — every /api/remote/ route now accepts either credential;
// each one reads this one attribute instead of ApiKeyAttr directly. deviceId is null for an API-key
// caller (an API key is bound to a user, not a device) and non-null for a device-token caller —
// viaApiKey is what /api/remote/pair refuses (FR-236-2: an API key has no Jellyfin user token to copy
// onto a receiver's row).
// (Line comments on purpose: Kotlin block comments nest, so a literal "/*" inside "/api/remote/**"
// would open an inner comment that never closes and breaks the whole file — the exact hazard
// web-static-server/Main.kt's own file header already documents.)
data class RemoteCaller(val jellyfinUserId: String, val deviceId: String?, val viaApiKey: Boolean)
val RemoteCallerAttr = AttributeKey<RemoteCaller>("RemoteCaller")

private val OPEN_API_PATHS = listOf(
    "/api/auth/login",
    "/api/setup",
    // Phase 141 — no device token exists yet at sign-in; the route itself authenticates the
    // credentials against Jellyfin before minting one. Retires /api/tv/pair/{start,poll,approve}.
    "/api/tv/login",
    // Phase 218 (FR-218-9) — a Chromecast receiver redeems its hand-off code here to GET its device token,
    // so it cannot present one yet. The code is single-use, minutes-lived and minted by an authenticated
    // phone session; the route is rate-limited by the same LoginRateLimiter as /api/tv/login.
    "/api/tv/cast/redeem",
    // /api/tv/events is the live-config WebSocket (R33); browsers can't send a bearer header on the
    // handshake, so the route validates a device token from the query string itself.
    "/api/tv/events",
    // Phase 236 (FR-236-2, dev review item 1) — the receiver-shows-a-code pairing flow. Both open
    // (a receiver holds no credential yet) and rate-limited by the same LoginRateLimiter as /tv/login,
    // same reasoning as /tv/cast/redeem above.
    "/api/tv/screen/code",
    "/api/tv/screen/claim",
    // DEB-2233 (FR-2) — a TV that holds no credential mints a sign-in code and polls for the approval. Only these two: the same
    // prefix's preview and approve routes take a device token. Each has its own rate-limit bucket (FR-16), not /api/tv/login's.
    "/api/tv/signin/code",
    "/api/tv/signin/poll",
    // DEB-2233 (FR-8, FR-9) — the admin's sign-in page has no session yet: which single-sign-on names there are, and the start of one.
    // (The viewers' `/api/tv/login/providers`, `/sso/start` and `/sso/claim` sit under `/api/tv/login` above.) The route the identity
    // provider returns to, `/sso/OID/redirect/{provider}`, is not under /api and so is never asked for a session at all.
    "/api/auth/providers",
    "/api/auth/sso/",
    // Phase 236 (FR-236-3) — the API-caller status stream is a WebSocket; same reasoning as
    // /api/tv/events above (a browser/HA client can't set a header on the handshake), validated from
    // the query string inside the route itself, either credential.
    "/api/remote/events",
    // /api/tv/channel-logos/<file> serves channel-button brand logos (R36); not sensitive, and the TV
    // <img>/Coil loader can't attach a device token. Admin upload/list stays at /api/tv/admin/...
    "/api/tv/channel-logos/",
    // /api/tv/image/{itemId}/{type} is the R85 Jellyfin image proxy cache. Images are not sensitive
    // and Coil can't attach a device token to image requests.
    "/api/tv/image/",
    // Phase 147 — Live TV channel logos (proxied from Jellyfin's ImageTags.Primary); same reasoning as
    // channel-logos/image above — not sensitive, and an <img>/Coil request can't carry a device token.
    "/api/tv/livetv/logo/",
    // DEB-2628 (FR-4) — a radio station's audio relay. <audio> and a Cast receiver's media element cannot send a device header, so
    // the path's 128-bit random `relay_id` is the credential (the constitution's "routes fenced to a credential of their own"):
    // minted per tune for a device-authenticated device, compared in constant time, ended by the tune, and kept out of every log.
    "/api/tv/livetv/radio/",
    // R291 (FR-R291-2) — the composed HLS master a player fetches for a transcode with several audio
    // tracks. Media3/hls.js cannot attach a device token to a playlist fetch; the path's 128-bit random
    // id is the capability, lives as long as the ticket, and what it returns carries only Jellyfin's own
    // credential the ticket's `hls_url` already carries.
    "/api/tv/stream/",
    // Phase 114 — *arr webhooks: authenticated by their own per-install secret query param, since *arr's
    // webhook sender can't attach a cookie/device-token/API-key like every other caller.
    "/api/webhooks/",
)

/**
 * Security fix (2026-08-02 review, finding C1) — [installAuthPlugin] used to prefix-match
 * `call.request.path()` directly, which is Ktor's RAW, still-percent-encoded request path
 * (`ApplicationRequestProperties.kt`: `origin.uri.substringBefore('?')`). The routing layer that
 * actually dispatches the request decodes each `/`-separated segment first
 * (`RoutingResolveContext.parse` → `String.decodeURLPart()`). The two disagreed: a request to
 * `/%61pi/config` doesn't start with `/api/` under raw prefix matching, so the old code let it
 * through with NO auth check at all — while routing decoded it to `/api/config` and dispatched the
 * fully-privileged handler. Full unauthenticated read/write of the entire config, media library,
 * and more.
 *
 * Decoding each segment here — identically to how routing will decode it — closes that gap:
 * whichever route ends up serving the request is exactly the route this plugin authorized. A
 * malformed percent-escape (which routing itself would reject with 400) fails closed here too,
 * before any auth tier is even considered.
 */
private fun decodeRoutingPath(raw: String): String? {
    if (raw.isEmpty() || raw == "/") return raw
    return runCatching { raw.split('/').joinToString("/") { it.decodeURLPart() } }.getOrNull()
}

/**
 * DEB-9863 (271's amendment of 2026-12-22) — what `X-Ravilo-Language` says: the tag's primary subtag, lower-cased (`en-GB` → `en`).
 * A value that is not a plausible language tag is no header at all, so the answer is worded by the viewer's `ui_language` as before.
 */
internal fun appLanguageOf(header: String?): String? =
    header?.trim()?.takeIf { APP_LANGUAGE_TAG.matches(it) }?.substringBefore('-')?.lowercase()

private val APP_LANGUAGE_TAG = Regex("^[A-Za-z]{2,3}(-[A-Za-z0-9]{1,8}){0,3}$")

fun Application.installAuthPlugin(
    sessionService: SessionService,
    // Phase 224 (FR-224-2): the request's X-Ravilo-Version / X-Ravilo-Platform ride along so the device
    // row can be updated on change — the token is durable across app updates, so this is the only
    // moment the backend ever learns which build is speaking.
    validateDeviceToken: ((token: String, appVersion: String?, platform: String?) -> DeviceData?)? = null,
    // Phase 111 — least-privilege by design: an API key is accepted ONLY for /api/remote/**, never for
    // the admin/media/TV surfaces. Widening that is a deliberate future decision, not a default.
    validateApiKey: ((String) -> ApiKeyData?)? = null,
    // DEB-1508 (FR-3) — Hervør's support seat token. Null (the tests that do not care) fails closed: every `jss_` bearer is a 401.
    validateSeatToken: ((String) -> SeatTokenCheck)? = null,
    // DEB-8533 (FR-3) — the monitor token. Null (the tests that do not care) fails closed: every `jsm_` bearer is a 401.
    validateMonitorToken: ((String) -> MonitorTokenData?)? = null,
    // DEB-8533 (FR-5) — 60 HTTP requests a minute per token, keyed by the token's id. Null (the tests that do not care) limits nothing.
    monitorLimiter: LoginRateLimiter? = null,
    // DEB-9226 (FR-33) — the picture route's own budget (120 a minute per token), so a screen of pictures never starves FR-5's 60.
    monitorImageLimiter: LoginRateLimiter? = null,
    // DEB-8533 (FR-5) — is this token already holding its 4 sockets? Asked before the upgrade of `/api/monitor/events`: the 5th is a 429.
    monitorSocketsFull: (suspend (tokenId: String) -> Boolean)? = null,
    // DEB-6700 (DEB-5835 FR-1) — the origin the route's CORS policy would echo for a path and an Origin, or null. This plugin answers
    // a refusal before routing, where the route-scoped CORS plugins cannot see it; a browser shown a 401 with no
    // Access-Control-Allow-Origin fails it as a network error. Null (the tests that do not care) adds no header.
    corsOriginFor: ((path: String, origin: String) -> String?)? = null,
) {
    intercept(ApplicationCallPipeline.Plugins) {
        // Called before every refusal below, with the path the request routes to.
        fun allowOriginOfRefusal(forPath: String) {
            val origin = call.request.headers["Origin"] ?: return
            val admitted = corsOriginFor?.invoke(forPath, origin) ?: return
            call.response.headers.append("Access-Control-Allow-Origin", admitted)
            call.response.headers.append("Access-Control-Allow-Credentials", "true")
            call.response.headers.append("Vary", "Origin")
        }
        // R225 amendment (2026-09-18) — a CORS preflight never carries credentials (the browser strips
        // Authorization and cookies from it by design), so asking it for a token answers 401 to every
        // authenticated route and the browser then blocks the real request: a cross-origin Ravilo web
        // could sign in (an open path) and do nothing else. A preflight runs no handler and returns no
        // data — the CORS plugin answers it, 403 for an origin that is not allowed.
        if (call.request.httpMethod == io.ktor.http.HttpMethod.Options &&
            call.request.headers["Origin"] != null &&
            call.request.headers["Access-Control-Request-Method"] != null
        ) return@intercept
        val rawPath = call.request.path()
        val path = decodeRoutingPath(rawPath)
        if (path == null) {
            // Same malformed-encoding rejection routing itself would apply — fail closed rather
            // than falling through to native-path (raw) matching, which is the bug this fixes.
            allowOriginOfRefusal(rawPath)
            call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Malformed request path"))
            finish()
            return@intercept
        }

        // DEB-8533 (FR-3) — a `jsm_` bearer is judged as a monitor call on every /api/** path and on the /ws upgrade, before any other
        // branch (the seat token's rule, and the same place): the open paths and /api/health included, never falling through to the
        // cookie branch. The token rides the Authorization header only: a `jsm_` in a query string or a cookie is not read here, so
        // that request is judged as if it carried nothing.
        val monitorBearer = call.request.headers["Authorization"]
            ?.takeIf { it.startsWith("Bearer $MONITOR_TOKEN_PREFIX") }?.removePrefix("Bearer ")
        if (monitorBearer != null && (path.startsWith("/api/") || path == "/ws")) {
            // Logged as status, code and path — never the token, never its hash, never a body.
            suspend fun refuse(status: HttpStatusCode, code: String, retryAfter: Int? = null) {
                dev.jellystructure.log.Logger.warn("Monitor call refused: ${status.value} $code ${call.request.httpMethod.value} $path", "monitor")
                allowOriginOfRefusal(path)
                if (retryAfter != null) call.response.headers.append("Retry-After", retryAfter.toString())
                if (status == HttpStatusCode.MethodNotAllowed) call.response.headers.append("Allow", "GET")
                call.respond(status, mapOf("error" to code))
                finish()
            }
            val token = validateMonitorToken?.invoke(monitorBearer)
            when {
                token == null -> refuse(HttpStatusCode.Unauthorized, "monitor_token_invalid")
                path.startsWith(MONITOR_IMAGE_PREFIX) && monitorImageLimiter?.tryAcquire(token.id) == false ->
                    refuse(HttpStatusCode.TooManyRequests, "monitor_rate_limited", monitorImageLimiter.retryAfterSeconds(token.id))
                !path.startsWith(MONITOR_IMAGE_PREFIX) && monitorLimiter?.tryAcquire(token.id) == false ->
                    refuse(HttpStatusCode.TooManyRequests, "monitor_rate_limited", monitorLimiter.retryAfterSeconds(token.id))
                !isMonitorPath(path) -> refuse(HttpStatusCode.Forbidden, "not_for_monitor")
                call.request.httpMethod != io.ktor.http.HttpMethod.Get -> refuse(HttpStatusCode.MethodNotAllowed, "method_not_allowed")
                path == MONITOR_EVENTS_PATH && monitorSocketsFull?.invoke(token.id) == true -> refuse(HttpStatusCode.TooManyRequests, "monitor_socket_limit", 5)
                else -> {
                    call.attributes.put(MonitorTokenKey, token)
                    proceed()
                }
            }
            return@intercept
        }

        // DEB-1508 (FR-3) — a `jss_` bearer is judged as a seat call on every /api/** path and on the /ws upgrade, before
        // any other branch: the open paths and /api/health included, and never falling through to the cookie branch.
        // That is what makes "anything outside its scope is refused with 403" hold on routes that would otherwise answer
        // 401 to an unknown bearer, or not ask for one at all. An admin's browser never sends a bearer.
        val seatBearer = call.request.headers["Authorization"]
            ?.takeIf { it.startsWith("Bearer $SEAT_TOKEN_PREFIX") }?.removePrefix("Bearer ")
        if (seatBearer != null && (path.startsWith("/api/") || path == "/ws")) {
            val check = validateSeatToken?.invoke(seatBearer) ?: SeatTokenCheck.Invalid
            // Logged as status, code and path — never the token, never its hash, never a body (FR-14).
            suspend fun refuse(status: HttpStatusCode, code: String) {
                dev.jellystructure.log.Logger.warn("Support seat call refused: ${status.value} $code ${call.request.httpMethod.value} $path", "support")
                allowOriginOfRefusal(path)
                call.respond(status, mapOf("error" to code))
                finish()
            }
            when {
                check === SeatTokenCheck.Invalid -> refuse(HttpStatusCode.Unauthorized, "seat_token_invalid")
                check === SeatTokenCheck.Disabled -> refuse(HttpStatusCode.Forbidden, "hervor_disabled")
                check !is SeatTokenCheck.Live || !seatMayCall(call.request.httpMethod, path) -> refuse(HttpStatusCode.Forbidden, "not_for_seat")
                else -> {
                    call.attributes.put(SupportSeatKey, check.tokenId)
                    proceed()
                }
            }
            return@intercept
        }

        // DEB-8533 (FR-4) — the monitor routes accept nothing but a `jsm_` bearer: with none (or a bearer of another kind) a cookie, a
        // device token or a `jsk_` key is refused here and never reaches the cookie branch below.
        if (isMonitorPath(path)) {
            allowOriginOfRefusal(path)
            call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "monitor_token_invalid"))
            finish()
            return@intercept
        }

        if (!path.startsWith("/api/")) {
            proceed()
            return@intercept
        }

        // Exact match, not prefix — the lightweight liveness probe (fd_count/high_water_mark only,
        // see Server.kt's own "for a monitoring scraper" comment) is meant to be hit by container/
        // orchestration health checks that can't carry a session cookie. /api/health/full is a
        // DIFFERENT, deliberately admin-only endpoint (exposes *arr/TMDB connectivity + config state)
        // and must NOT be swept in by a prefix match here.
        if (path == "/api/health") {
            proceed()
            return@intercept
        }

        if (OPEN_API_PATHS.any { path.startsWith(it) }) {
            proceed()
            return@intercept
        }

        // Phase 236 (FR-236-3, dev review item 5) — one device-control API, two credentials: an API key
        // (bound to a user) or a Ravilo device token (bound to a device+user) — both `Bearer`, tried in
        // that order so an existing Home Assistant integration's request shape is unchanged.
        if (path.startsWith("/api/remote/") && (validateApiKey != null || validateDeviceToken != null)) {
            val bearer = call.request.headers["Authorization"]
                ?.takeIf { it.startsWith("Bearer ") }
                ?.removePrefix("Bearer ")
                ?: call.request.headers["X-JS-Api-Key"]

            val keyData = bearer?.let { validateApiKey?.invoke(it) }
            if (keyData != null) {
                call.attributes.put(ApiKeyAttr, keyData)
                call.attributes.put(RemoteCallerAttr, RemoteCaller(keyData.jellyfinUserId, deviceId = null, viaApiKey = true))
                proceed()
                return@intercept
            }

            val device = bearer?.let {
                validateDeviceToken?.invoke(
                    it,
                    call.request.headers[dev.jellystructure.shared.RaviloHeaders.VERSION],
                    call.request.headers[dev.jellystructure.shared.RaviloHeaders.PLATFORM],
                )
            }
            if (device != null) {
                call.attributes.put(DeviceKey, device.copy(appLanguage = appLanguageOf(call.request.headers[dev.jellystructure.shared.RaviloHeaders.LANGUAGE])))
                call.attributes.put(RemoteCallerAttr, RemoteCaller(device.jellyfinUserId, deviceId = device.deviceId, viaApiKey = false))
                proceed()
                return@intercept
            }

            allowOriginOfRefusal(path)
            call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "Invalid or missing API key or device token"))
            finish()
            return@intercept
        }

        // /api/tv/admin/** is the operator-facing config surface (jellystructure web app); it is
        // authenticated by the admin cookie session, not a TV device token — fall through to the
        // cookie-session branch below.
        // /api/tv/** (excluding admin + the open paths above): must carry a device token.
        if (path.startsWith("/api/tv/") && !path.startsWith("/api/tv/admin/") && validateDeviceToken != null) {
            val bearer = call.request.headers["Authorization"]
                ?.takeIf { it.startsWith("Bearer ") }
                ?.removePrefix("Bearer ")
                ?: call.request.headers["X-Ravilo-Device"]

            val device = bearer?.let {
                validateDeviceToken(
                    it,
                    call.request.headers[dev.jellystructure.shared.RaviloHeaders.VERSION],
                    call.request.headers[dev.jellystructure.shared.RaviloHeaders.PLATFORM],
                )
            }
            if (device != null) {
                call.attributes.put(DeviceKey, device.copy(appLanguage = appLanguageOf(call.request.headers[dev.jellystructure.shared.RaviloHeaders.LANGUAGE])))
                proceed()
                return@intercept
            }

            // DEB-2233 (FR-3) — an API key on the sign-in approval is a known credential used where it has no meaning: it acts as a
            // user but holds no sign-in of its own to approve with, so it is refused rather than treated as unauthenticated.
            if (path.startsWith("/api/tv/signin/") && bearer?.let { validateApiKey?.invoke(it) } != null) {
                allowOriginOfRefusal(path)
                call.respond(HttpStatusCode.Forbidden, mapOf("error" to "This credential can't sign a TV in"))
                finish()
                return@intercept
            }

            allowOriginOfRefusal(path)
            call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "Invalid or missing device token"))
            finish()
            return@intercept
        }

        // All other /api/** routes: require cookie session.
        val token = call.request.cookies["js_session"]
        val session = token?.let { sessionService.validate(it) }

        if (session == null) {
            allowOriginOfRefusal(path)
            call.respond(
                HttpStatusCode.Unauthorized,
                mapOf("error" to "Not authenticated"),
            )
            finish()
            return@intercept
        }

        call.attributes.put(SessionKey, session)
        proceed()
    }
}
