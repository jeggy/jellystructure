package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DEB-6523 (FR-5) — the phone's sign-in screen when the server signs in with single sign-on only: no fields and no divider, one provider started by
 * itself on a fresh arrival and never otherwise, several providers as buttons, no provider as a line with Retry, and a refused submit that redraws
 * the screen. With the setting off the screen is exactly what it was. Answers come from an interceptor, so nothing touches a network.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
@OptIn(ExperimentalTestApi::class)
class SsoOnlySignInScreenTest {
    @get:Rule val rule = createComposeRule()

    private class Server(var providers: String?) {
        var loginAnswer: Pair<Int, String> = 401 to """{"error":"invalid"}"""
        var onLogin: () -> Unit = {}
        var startStatus = 200
        var starts = 0
        var logins = 0
        var providerReads = 0
    }

    private fun client(s: Server): TvApiClient {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val http = HttpClient(OkHttp) {
            engine {
                addInterceptor { chain ->
                    val r = chain.request()
                    val (code, body) = when (r.url.encodedPath) {
                        "/api/tv/login/providers" -> { s.providerReads++; if (s.providers == null) 500 to "" else 200 to s.providers!! }
                        "/api/tv/login/sso/start" -> {
                            s.starts++
                            if (s.startStatus == 200) 200 to """{"authorizeUrl":"https://idp.example.net/authorize","attemptId":"a1","secret":"s3cret"}"""
                            else s.startStatus to """{"reason":"unavailable"}"""
                        }
                        "/api/tv/login" -> { s.logins++; s.onLogin(); s.loginAnswer }
                        else -> 404 to ""
                    }
                    Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(code).message(if (code == 200) "OK" else "No")
                        .body(body.toResponseBody("application/json".toMediaType())).build()
                }
            }
        }
        return TvApiClient(http, baseUrl = "http://fake.invalid", deviceToken = { null }, platform = "phone")
    }

    private fun only(vararg names: String) = """{"providers":[${names.joinToString(",") { "\"$it\"" }}],"passwordSignIn":false}"""
    private fun plain(vararg names: String) = """{"providers":[${names.joinToString(",") { "\"$it\"" }}]}"""

    private fun render(api: TvApiClient, fresh: Boolean = false, gate: SsoAutoStart = SsoAutoStart()) {
        rule.setContent { LoginScreen(store = LoginStore(api, autoStart = gate), onSignedIn = {}, freshArrival = fresh) }
        rule.waitForIdle()
    }

    private fun count(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun noForm() {
        assertEquals("username", 0, count(LoginTags.USERNAME))
        assertEquals("password", 0, count(LoginTags.PASSWORD))
        assertEquals("Sign in", 0, count(LoginTags.SIGN_IN))
        assertEquals("OR divider", 0, count(SsoTags.OR))
    }

    @Test fun `one provider off a fresh arrival is the single button with no fields and no divider`() {
        val s = Server(only("Harbour ID"))
        render(client(s), fresh = false)
        rule.waitUntil(5_000) { count(SsoTags.button(0)) > 0 }
        rule.onNodeWithText("Sign in with Harbour ID").assertIsDisplayed()
        rule.onNodeWithTag(LoginTags.CHANGE_SERVER).assertIsDisplayed()
        noForm()
        assertEquals("nothing started by itself", 0, s.starts)
        assertEquals(0, count(SsoTags.WAITING))
    }

    @Test fun `one provider on a fresh arrival starts by itself and Cancel leaves the single button and starts nothing again`() {
        val s = Server(only("Harbour ID"))
        render(client(s), fresh = true)
        rule.waitUntil(5_000) { count(SsoTags.WAITING) > 0 }
        rule.onNodeWithText("Finish signing in in your browser").assertIsDisplayed()
        assertEquals(1, s.starts)
        noForm()
        rule.onNodeWithTag(SsoTags.CANCEL).performClick()
        rule.waitUntil(5_000) { count(SsoTags.button(0)) > 0 }
        rule.waitForIdle()
        assertEquals(0, count(SsoTags.WAITING))
        assertEquals("Cancel does not start it again", 1, s.starts)
        noForm()
        rule.onNodeWithTag(LoginTags.CHANGE_SERVER).assertIsDisplayed()
    }

    @Test fun `several providers are buttons only and nothing starts by itself`() {
        val s = Server(only("Harbour ID", "Fjord Login"))
        render(client(s), fresh = true)
        rule.waitUntil(5_000) { count(SsoTags.button(1)) > 0 }
        rule.onNodeWithText("Sign in with Harbour ID").assertIsDisplayed()
        rule.onNodeWithText("Sign in with Fjord Login").assertIsDisplayed()
        noForm()
        assertEquals(0, s.starts)
    }

    @Test fun `no provider is the line with Retry and Change server and never the form`() {
        val s = Server(only())
        render(client(s), fresh = true)
        rule.waitUntil(5_000) { count(LoginTags.SSO_UNAVAILABLE) > 0 }
        rule.onNodeWithText("Sign-in isn’t available right now — try again in a moment").assertIsDisplayed()
        rule.onNodeWithTag(LoginTags.SSO_RETRY).assertIsDisplayed()
        rule.onNodeWithTag(LoginTags.CHANGE_SERVER).assertIsDisplayed()
        noForm()
        assertEquals(0, s.starts)
        val reads = s.providerReads
        s.providers = only("Harbour ID")
        rule.onNodeWithTag(LoginTags.SSO_RETRY).performClick()
        rule.waitUntil(5_000) { count(SsoTags.button(0)) > 0 }
        assertEquals(reads + 1, s.providerReads)
        assertEquals("Retry offers the button and starts nothing", 0, s.starts)
        assertEquals(0, count(LoginTags.SSO_UNAVAILABLE))
    }

    @Test fun `every start answering unavailable ends on the line, not the form`() {
        val s = Server(only("Harbour ID")).apply { startStatus = 503 }
        render(client(s), fresh = true)
        rule.waitUntil(5_000) { count(LoginTags.SSO_UNAVAILABLE) > 0 }
        noForm()
        assertEquals(1, s.starts)
    }

    @Test fun `Add profile never starts a provider by itself`() {
        val s = Server(only("Harbour ID"))
        rule.setContent { LoginScreen(store = LoginStore(client(s), autoStart = SsoAutoStart()), onSignedIn = {}, onCancel = {}) }
        rule.waitUntil(5_000) { count(SsoTags.button(0)) > 0 }
        assertEquals(0, s.starts)
        rule.onNodeWithTag(LoginTags.CANCEL).assertIsDisplayed()
        noForm()
    }

    @Test fun `a refused submit with the sso_only answer redraws as the buttons and says nothing about a password or the network`() {
        // The list could not be read, so the form was drawn; the submit is then refused, and the list is read again.
        val s = Server(null)
        s.loginAnswer = 403 to """{"reason":"sso_only"}"""
        s.onLogin = { s.providers = only("Harbour ID", "Fjord Login") }
        render(client(s), fresh = true)
        rule.waitUntil(5_000) { count(LoginTags.USERNAME) > 0 }
        rule.onNodeWithTag(LoginTags.USERNAME).performTextInput("anna")
        rule.onNodeWithTag(LoginTags.PASSWORD).performTextInput("hunter2")
        rule.onNodeWithTag(LoginTags.SIGN_IN).performClick()
        rule.waitUntil(5_000) { count(SsoTags.button(1)) > 0 }
        noForm()
        assertEquals(1, s.logins)
        assertEquals(0, rule.onAllNodesWithText("Wrong username or password", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("Couldn't reach the server", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, s.starts)
    }

    @Test fun `a failed read of the list keeps the form`() {
        val s = Server(null)
        render(client(s), fresh = true)
        rule.waitUntil(5_000) { s.providerReads > 0 }
        rule.waitForIdle()
        rule.onNodeWithTag(LoginTags.USERNAME).assertIsDisplayed()
        assertEquals(0, s.starts)
    }

    @Test fun `with password sign-in on one provider is today's button above the form and nothing starts by itself`() {
        val s = Server(plain("Harbour ID"))
        render(client(s), fresh = true)
        rule.waitUntil(5_000) { count(SsoTags.button(0)) > 0 }
        rule.waitForIdle()
        rule.onNodeWithTag(LoginTags.USERNAME).assertIsDisplayed()
        rule.onNodeWithTag(LoginTags.PASSWORD).assertIsDisplayed()
        rule.onNodeWithTag(LoginTags.SIGN_IN).assertIsDisplayed()
        assertEquals(1, count(SsoTags.OR))
        rule.onNodeWithText("Use your username and password to sign in on this device.").assertIsDisplayed()
        assertEquals(0, s.starts)
    }
}
