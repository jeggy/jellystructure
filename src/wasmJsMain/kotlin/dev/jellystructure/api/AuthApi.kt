package dev.jellystructure.api

import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import dev.jellystructure.shared.tv.AdminSsoStartRequest
import dev.jellystructure.shared.tv.AdminSsoStartResponse
import dev.jellystructure.shared.tv.SsoProviders
import kotlinx.browser.window
import kotlinx.serialization.Serializable

@Serializable
data class UserProfile(val id: String, val name: String)

@Serializable
data class LoginRequest(val username: String, val password: String)

@Serializable
data class LoginError(val error: String)

/** DEB-6523 (FR-8) — what the admin's sign-in page learns from `GET /api/auth/providers`. [passwordSignIn] is true when the list could not be read:
 *  the setting is then unknown, and the form is drawn as it always was. */
data class SsoSignIn(val providers: List<String>, val passwordSignIn: Boolean)

/** DEB-6523 (FR-3) — `POST /api/auth/login` answered 403 `{"reason":"sso_only"}`: the page was drawn before the switch went on. */
class SsoOnlyRefused : Exception("sso_only")

@Serializable
private data class RefusalBody(val reason: String? = null)

object AuthApi {
    /** DEB-6523 (FR-8) — the `sessionStorage` marker that stops the sign-in page starting single sign-on by itself: set when an attempt starts
     *  or the admin signs out, cleared once a signed-in page has loaded. So a refusal, a failure or a cancel lands on the button and waits. */
    private const val SSO_HOLD = "jsg-sso-hold"
    fun ssoHeld(): Boolean = runCatching { window.sessionStorage.getItem(SSO_HOLD) != null }.getOrDefault(false)
    fun holdSso() { runCatching { window.sessionStorage.setItem(SSO_HOLD, "1") } }
    fun releaseSso() { runCatching { window.sessionStorage.removeItem(SSO_HOLD) } }

    suspend fun isSetupNeeded(): Boolean = runCatching {
        val response = httpClient.get("/api/setup")
        response.status == HttpStatusCode.OK
    }.getOrDefault(false)

    suspend fun me(): UserProfile? = runCatching {
        val response = httpClient.get("/api/auth/me")
        if (response.status == HttpStatusCode.OK) response.body<UserProfile>() else null
    }.getOrNull()

    suspend fun login(username: String, password: String): Result<UserProfile> = runCatching {
        val response = httpClient.post("/api/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(LoginRequest(username, password))
        }
        when (response.status) {
            HttpStatusCode.OK -> response.body<UserProfile>()
            else -> {
                if (response.status == HttpStatusCode.Forbidden && runCatching { response.body<RefusalBody>() }.getOrNull()?.reason == "sso_only") throw SsoOnlyRefused()
                val err = runCatching { response.body<LoginError>() }.getOrNull()
                throw Exception(err?.error ?: "Login failed (${response.status.value})")
            }
        }
    }

    /** DEB-2233 (FR-8, FR-13) — the names the server's single sign-on lists, for *Sign in with ‹name›*. `[]` when there is none or it cannot be asked.
     *  DEB-6523 (FR-8) — with whether a password may be typed at all; an unreadable answer keeps the form. */
    suspend fun ssoSignIn(): SsoSignIn = runCatching {
        val response = httpClient.get("/api/auth/providers")
        if (response.status == HttpStatusCode.OK) response.body<SsoProviders>().let { SsoSignIn(it.providers, it.passwordSignIn) } else SsoSignIn(emptyList(), true)
    }.getOrDefault(SsoSignIn(emptyList(), true))

    /** DEB-2233 (FR-9, FR-13) — where to send this browser. The server also sets the `js_sso` cookie that binds the return to this browser. */
    suspend fun ssoStart(provider: String): Result<String> = runCatching {
        val response = httpClient.post("/api/auth/sso/start") {
            contentType(ContentType.Application.Json)
            setBody(AdminSsoStartRequest(provider))
        }
        when (response.status) {
            HttpStatusCode.OK -> response.body<AdminSsoStartResponse>().authorizeUrl
            HttpStatusCode.ServiceUnavailable -> throw Exception("Single sign-on is set up wrong — check the dashboard")
            HttpStatusCode.TooManyRequests -> throw Exception("Too many attempts — try again in a minute")
            else -> throw Exception("Single sign-on can’t be started (${response.status.value})")
        }
    }

    suspend fun logout() {
        holdSso()   // DEB-6523 (FR-8) — a signed-out admin lands on the button and is not sent straight back in
        runCatching { httpClient.post("/api/auth/logout") }
    }

    suspend fun setup(jellyfinUrl: String, jellyfinToken: String, tmdbKey: String): Result<Unit> = runCatching {
        val response = httpClient.post("/api/setup") {
            contentType(ContentType.Application.Json)
            setBody("""{"jellyfinUrl":"$jellyfinUrl","jellyfinToken":"$jellyfinToken","tmdbKey":"$tmdbKey"}""")
        }
        if (response.status != HttpStatusCode.NoContent) {
            val err = runCatching { response.body<LoginError>() }.getOrNull()
            throw Exception(err?.error ?: "Setup failed")
        }
    }
}
