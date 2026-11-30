package dev.jellystructure.server.routes

import dev.jellystructure.auth.DeviceKey
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.shared.tv.PairResult
import dev.jellystructure.shared.tv.TvLoginRequest
import dev.jellystructure.shared.tv.TvSession
import dev.jellystructure.tv.RaviloDeviceService
import dev.jellystructure.tv.RaviloImageUrl
import dev.jellystructure.tv.TvEventBus
import io.ktor.http.HttpStatusCode
import io.ktor.server.plugins.origin
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post

/**
 * `POST /api/tv/login` (Phase 141) and `POST /api/tv/account/password` (FR-187-4): the two routes a password reaches Jellyfin through.
 * Their own function so a test can mount just them; [tvRoutes] calls it.
 */
fun Route.tvPasswordRoutes(
    deviceService: RaviloDeviceService,
    jellyfinClient: JellyfinClient,
    configStore: ConfigStore,
    loginRateLimiter: dev.jellystructure.auth.LoginRateLimiter,
    tvEventBus: TvEventBus? = null,
) {
    // Phase 141 — proxied username/password login, replacing the code+poll+admin-approve pairing flow.
    // No device token exists yet (OPEN_API_PATHS); jellystructure authenticates the credentials against
    // Jellyfin itself and mints a device token bound to the returned user (never the admin, silently).
    post("/tv/login") {
        // DEB-6523 (FR-3) — single sign-on only: the body is read and dropped, and nothing else happens. No limiter slot, no Jellyfin
        // call, no log line with a username. 403 and not 401, which a Compose app would show as a wrong password.
        if (configStore.signInSsoOnly) {
            runCatching { call.receive<TvLoginRequest>() }
            call.respond(HttpStatusCode.Forbidden, mapOf("reason" to "sso_only"))
            return@post
        }
        val clientKey = dev.jellystructure.auth.LoginRateLimiter.clientKey(
            call.request.origin.remoteHost, call.request.headers["X-Forwarded-For"],
        )
        if (!loginRateLimiter.tryAcquire(clientKey)) {
            call.respond(HttpStatusCode.TooManyRequests, mapOf("error" to "Too many login attempts — try again in a minute"))
            return@post
        }
        val req = runCatching { call.receive<TvLoginRequest>() }.getOrElse {
            call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Invalid request"))
            return@post
        }
        if (req.username.isBlank() || req.password.isBlank() || req.deviceId.isBlank()) {
            call.respond(HttpStatusCode.BadRequest, mapOf("error" to "username, password and deviceId are required"))
            return@post
        }
        val config = configStore.current
        if (config.apiKeys.jellyfinUrl.isBlank()) {
            call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "Jellyfin not configured"))
            return@post
        }
        // The identity presented for THIS auth call, before the Jellyfin userId is known — built from
        // deviceId + username (not forDevice(), which needs a DeviceData row that doesn't exist yet).
        // Folding the username in here is what keeps two different profiles on one shared TV from
        // colliding on a single Jellyfin DeviceId (see JellyfinDeviceIdentity.forDevice's KDoc) —
        // post-login calls use forDevice(device), which folds in the now-known jellyfinUserId instead.
        // Phase 224 (FR-224-2/3) — the build and platform this login comes from, R252's headers; null
        // when an older client is signing in, and then the Jellyfin header carries no Version.
        val appVersion = call.request.headers[dev.jellystructure.shared.RaviloHeaders.VERSION]?.trim()?.take(64)?.ifBlank { null }
        val platform = call.request.headers[dev.jellystructure.shared.RaviloHeaders.PLATFORM]?.trim()?.take(64)?.ifBlank { null }
        val loginIdentity = dev.jellystructure.auth.JellyfinDeviceIdentity(
            "ravilo-${req.deviceId}-${req.username}",
            req.deviceName?.ifBlank { null } ?: "Ravilo TV",
            appVersion,
        )
        val authAttempt = runCatching {
            jellyfinClient.authenticateByName(config.apiKeys.jellyfinUrl, req.username, req.password, loginIdentity)
        }
        val authResult = authAttempt.getOrElse { e ->
            val invalidCredentials = e is IllegalArgumentException
            // Security fix (H4) — there was no authentication audit trail at all; a compromise left no
            // trace. Username only, never the password.
            dev.jellystructure.log.Logger.warn("TV login failed for user '${req.username}' from device ${req.deviceId}", "auth")
            call.respond(
                if (invalidCredentials) HttpStatusCode.Unauthorized else HttpStatusCode.ServiceUnavailable,
                mapOf("error" to if (invalidCredentials) "Invalid username or password" else "Could not reach Jellyfin"),
            )
            return@post
        }
        dev.jellystructure.log.Logger.info("TV login succeeded for user '${authResult.user.name}' on device ${req.deviceId}", "auth")
        // DEB-1854 (FR-3) — the provider answer comes from the sign-in's own User.Policy; other devices of this account follow.
        if (deviceService.passwordManagement.record(authResult.user.id, authResult.user.policy.passwordManagedElsewhere)) {
            tvEventBus?.notifyConfigChanged(authResult.user.id)
        }
        val (device, deviceToken) = deviceService.loginDevice(
            deviceId = req.deviceId,
            deviceName = req.deviceName,
            jellyfinUserId = authResult.user.id,
            jellyfinUsername = authResult.user.name,
            jellyfinUserToken = authResult.accessToken,
            isAdmin = authResult.user.policy.isAdministrator,
            isKids = authResult.user.policy.maxParentalRating != null,   // R18: parental cap ⇒ Kids profile
            // Phase 142 — AuthenticateByName already returns the full Policy inline, so this needs no
            // extra Jellyfin call. EnableAllFolders ⇒ unrestricted (null); else the enabled set (RAW —
            // loginDevice normalizes it).
            allowedLibraries = if (authResult.user.policy.enableAllFolders) null else authResult.user.policy.enabledFolders.toSet(),
            // Phase 142 follow-up — same policy response, its AllowedTags/BlockedTags (RAW; loginDevice
            // lowercases them).
            allowedTags = authResult.user.policy.allowedTags.toSet(),
            blockedTags = authResult.user.policy.blockedTags.toSet(),
            appVersion = appVersion,
            platform = platform,
        )
        call.respond(PairResult(
            session = TvSession(
                deviceId = device.deviceId,
                userId = device.jellyfinUserId,
                displayName = device.jellyfinUsername,
                isAdmin = device.isAdmin,
                isKids = device.isKids,
                // Phase 187 (FR-187-7) — free: AuthenticateByName's own User already carries PrimaryImageTag.
                avatarUrl = RaviloImageUrl.avatar(device.jellyfinUserId, authResult.user.primaryImageTag),
            ),
            deviceToken = deviceToken,
        ))
    }

    // FR-187-4 — the same brute-force exposure as /tv/login (a synchronous credential proxy on an
    // internet-exposable instance, Phase 167), keyed per session AND per source so one compromised
    // device can't exhaust the limit for every other device in the household.
    post("/tv/account/password") {
        val device = call.attributes[DeviceKey]
        // DEB-6523 (FR-3) — single sign-on only: every account is managed elsewhere (DEB-1854 FR-8's answer). The account is not read,
        // the limiter is not touched and nothing goes to Jellyfin.
        if (configStore.signInSsoOnly) {
            runCatching { call.receive<dev.jellystructure.shared.tv.AccountPasswordChangeRequest>() }
            call.respond(HttpStatusCode.OK, dev.jellystructure.shared.tv.AccountPasswordResult(ok = false, managedElsewhere = true))
            return@post
        }
        val clientKey = dev.jellystructure.auth.LoginRateLimiter.clientKey(
            call.request.origin.remoteHost, call.request.headers["X-Forwarded-For"],
        )
        if (!loginRateLimiter.tryAcquire("${device.deviceId}:$clientKey")) {
            call.respond(HttpStatusCode.TooManyRequests, mapOf("error" to "Too many attempts — try again in a moment"))
            return@post
        }
        val req = runCatching { call.receive<dev.jellystructure.shared.tv.AccountPasswordChangeRequest>() }.getOrElse {
            call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Invalid request")); return@post
        }
        val config = configStore.current
        if (config.apiKeys.jellyfinUrl.isBlank() || config.apiKeys.jellyfinToken.isBlank()) {
            call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "Jellyfin not configured")); return@post
        }
        // FR-187-3 — Jellyfin validates the current password; jellystructure never does. The caller's
        // own device token IS a Jellyfin access token (Phase 141 login mints one per device/user), so it
        // is what's sent — never the shared admin token, and never re-authenticated as a side effect.
        var liveUser: dev.jellystructure.auth.JellyfinUser? = null
        val result = dev.jellystructure.tv.AccountPassword.change(
            // DEB-1854 (FR-8) — the account's provider, read live with the server token before anything is relayed.
            readUser = { jellyfinClient.getUserOrNull(config.apiKeys.jellyfinUrl, config.apiKeys.jellyfinToken, device.jellyfinUserId).also { liveUser = it } },
            onProvider = { managed -> if (deviceService.passwordManagement.record(device.jellyfinUserId, managed)) tvEventBus?.notifyConfigChanged(device.jellyfinUserId) },
            relay = {
                jellyfinClient.updateUserPassword(
                    config.apiKeys.jellyfinUrl, device.jellyfinUserToken, device.jellyfinUserId,
                    req.currentPassword, req.newPassword,
                )
            },
            // FR-187-8 — measured, not assumed: re-validate the very token this call used.
            // Phase 194 — only an actual rejection means the password change killed the token. A
            // transient failure here is not evidence it died, and reporting it as death would tell
            // the viewer to sign in again on every device for no reason.
            tokenSurvived = {
                jellyfinClient.checkToken(
                    config.apiKeys.jellyfinUrl, device.jellyfinUserToken, device.jellyfinUserId,
                ).outcome != dev.jellystructure.auth.TokenCheck.REJECTED
            },
            // DEB-1932 (FR-187-8 rules 1-5) — Jellyfin 12.1 revoked every other token of the account: sign each other device
            // back in with the new password. The password is only ever inside this closure, for this request.
            otherDevices = {
                dev.jellystructure.tv.OtherDevicesResign.run(
                    caller = device,
                    rows = deviceService.listByUser(device.jellyfinUserId),
                    liveUsername = liveUser?.name,
                    signIn = { username, identity ->
                        jellyfinClient.authenticateByName(config.apiKeys.jellyfinUrl, username, req.newPassword, identity).accessToken
                    },
                    replaceToken = { row, token -> deviceService.replaceJellyfinToken(row, token) },
                    signOut = { row -> deviceService.unpair(row.deviceToken) },
                    pushSignedOut = { row -> tvEventBus?.notifySignedOut(row.jellyfinUserId, row.deviceId) },
                    forget = { token -> dev.jellystructure.tv.forgetTokenValidity(token) },
                )
            },
        )
        if (result == null) call.respond(HttpStatusCode.BadGateway, mapOf("error" to "Jellyfin rejected the change"))
        else call.respond(HttpStatusCode.OK, result)
    }
}
