package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performClick
import dev.jellystructure.shared.tv.TvApiClient
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DEB-2233 (FR-5) — the TV's sign-in screen on a 960 × 540 dp television: it opens on the code and QR with focus on
 * *Sign in with a password instead*, that button opens today's form and Back returns to the code, a server that cannot
 * sign a TV in opens the form directly, and without a link there is a code and no QR. Answers come from an interceptor,
 * so nothing touches a network; the poll answers 404 (a dropped poll), which the screen shrugs off.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television")
@OptIn(ExperimentalTestApi::class)
class TvSignInScreenTest {
    @get:Rule val rule = createComposeRule()

    private fun codeBody(link: String?) =
        """{"available":true,"code":"K7P4QX","expiresAt":600,"secret":"s","linkUrl":${if (link == null) "null" else "\"$link\""}}"""

    private fun client(codeJson: String): TvApiClient = fakeTvApiClient { path -> if (path == "/api/tv/signin/code") codeJson else null }

    private var backed = 0
    private var passwordFormShown = false
    private lateinit var host: android.view.View

    private fun render(api: TvApiClient, onBack: (() -> Unit)? = null) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent {
            host = androidx.compose.ui.platform.LocalView.current
            TvSignInScreen(apiClient = api, onSignedIn = {}, onBack = onBack) {
                passwordFormShown = true
                LoginScreen(store = LoginStore(api), onSignedIn = {})
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithTagCount(TvSignInTags.CODE) > 0 || rule.onAllNodesWithTagCount(TvSignInTags.RETRY) > 0 || passwordFormShown }
        rule.waitForIdle()
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTagCount(tag: String) =
        onAllNodesWithTag(tag).fetchSemanticsNodes().size

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private val activity get() = host.context as android.app.Activity

    /** The remote's Back as the set sends it: down and up through the Activity, so a press nobody in the app takes closes it. */
    private fun remoteBack() {
        for (action in listOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP)) {
            rule.runOnUiThread { activity.dispatchKeyEvent(android.view.KeyEvent(action, android.view.KeyEvent.KEYCODE_BACK)) }
        }
        rule.waitForIdle()
    }

    @Test
    fun `it opens on the code and the QR with focus on the password button`() {
        render(client(codeBody("https://ravilo.example.net/tv?c=K7P4QX")))
        rule.onNodeWithTag(TvSignInTags.CODE).assertIsDisplayed().assertTextContains("K7P 4QX")
        rule.onNodeWithTag(TvSignInTags.QR).assertIsDisplayed()
        rule.onNodeWithTag(TvSignInTags.PASSWORD).assertIsDisplayed().assertIsFocused()
        rule.onNodeWithText("Sign in with a password instead").assertIsDisplayed()
    }

    @Test
    fun `the password button opens today's form and Back returns to the code`() {
        render(client(codeBody("https://ravilo.example.net/tv?c=K7P4QX")))
        press(Key.DirectionCenter)
        rule.onNodeWithTag(LoginTags.USERNAME).assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithTagCount(TvSignInTags.CODE))
        press(Key.Back)
        rule.waitUntil(5_000) { rule.onAllNodesWithTagCount(TvSignInTags.CODE) > 0 }
        rule.onNodeWithTag(TvSignInTags.PASSWORD).assertIsFocused()
    }

    @Test
    fun `a click on the password button opens the form too`() {
        render(client(codeBody("https://ravilo.example.net/tv?c=K7P4QX")))
        rule.onNodeWithTag(TvSignInTags.PASSWORD).performClick()
        rule.onNodeWithTag(LoginTags.USERNAME).assertIsDisplayed()
    }

    @Test
    fun `without a link there is the code and no QR`() {
        render(client(codeBody(null)))
        rule.onNodeWithTag(TvSignInTags.CODE).assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithTagCount(TvSignInTags.QR))
        rule.onNodeWithText("Open Ravilo on a phone or computer and choose Sign in a TV.").assertIsDisplayed()
        rule.onNodeWithTag(TvSignInTags.PASSWORD).assertIsFocused()
    }

    @Test
    fun `a server that cannot sign a TV in opens the password form directly`() {
        render(client("""{"available":false}"""))
        rule.waitUntil(5_000) { rule.onAllNodesWithTagCount(LoginTags.USERNAME) > 0 }
        assertEquals(0, rule.onAllNodesWithTagCount(TvSignInTags.CODE))
        assertEquals(0, rule.onAllNodesWithTagCount(TvSignInTags.QR))
    }

    @Test
    fun `an unreachable server shows the ordinary message with retry focused and the password button after it`() {
        render(fakeTvApiClient { null })
        rule.waitUntil(5_000) { rule.onAllNodesWithTagCount(TvSignInTags.RETRY) > 0 }
        rule.onNodeWithText("Couldn't reach the server — try again").assertIsDisplayed()
        rule.onNodeWithTag(TvSignInTags.RETRY).assertIsFocused()
        rule.onNodeWithTag(TvSignInTags.PASSWORD).assertIsDisplayed()
    }

    // DEB-4912 (FR-12) — with the hook on, Apps is one press from the sign-in screen; with it off the footer is today's.
    @Test
    fun `the sign-in screen has an Apps button while the hook is on and none while it is off`() {
        var opened = 0
        val api = client(codeBody("https://ravilo.example.net/tv?c=K7P4QX"))
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(dev.jellystructure.ravilo.ui.components.LocalOpenApps provides { opened++ }) {
                TvSignInScreen(apiClient = api, onSignedIn = {}) { LoginScreen(store = LoginStore(api), onSignedIn = {}) }
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithTagCount(TvSignInTags.CODE) > 0 }
        rule.onNodeWithTag(TvSignInTags.PASSWORD).assertIsFocused()   // the first target does not move
        rule.onNodeWithTag(TvSignInTags.APPS).assertIsDisplayed().performClick()
        assertEquals(1, opened)
    }

    @Test
    fun `the sign-in screen has no Apps button when the frame gives it no action`() {
        render(client(codeBody("https://ravilo.example.net/tv?c=K7P4QX")))
        assertEquals(0, rule.onAllNodesWithTagCount(TvSignInTags.APPS))
    }

    @Test
    fun `an unreachable server keeps retry as the first focus and offers Apps after the password button`() {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(dev.jellystructure.ravilo.ui.components.LocalOpenApps provides {}) {
                TvSignInScreen(apiClient = fakeTvApiClient { null }, onSignedIn = {}) { }
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithTagCount(TvSignInTags.RETRY) > 0 }
        rule.onNodeWithTag(TvSignInTags.RETRY).assertIsFocused()
        rule.onNodeWithTag(TvSignInTags.APPS).assertIsDisplayed()
    }

    @Test
    fun `add user says Back returns to the profiles and Back goes there`() {
        render(client(codeBody("https://ravilo.example.net/tv?c=K7P4QX")), onBack = { backed++ })
        rule.onNodeWithText("Back returns to the profiles").assertIsDisplayed()
        press(Key.Back)
        assertEquals(1, backed)
    }

    // ─── DEB-6523 (FR-6) — a server that signs in with single sign-on only ──────────────────────────────

    @Test
    fun `with password sign-in off the code is shown and there is no password button`() {
        render(client("""{"available":true,"code":"K7P4QX","expiresAt":600,"secret":"s","linkUrl":"https://ravilo.example.net/tv?c=K7P4QX","passwordSignIn":false}"""))
        rule.onNodeWithTag(TvSignInTags.CODE).assertIsDisplayed().assertTextContains("K7P 4QX")
        rule.onNodeWithTag(TvSignInTags.QR).assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithTagCount(TvSignInTags.PASSWORD))
        assertEquals(0, rule.onAllNodesWithText("Sign in with a password instead").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithTagCount(LoginTags.USERNAME))
    }

    @Test
    fun `with password sign-in off Add user opens the same screen and Back goes to the profiles`() {
        render(client("""{"available":true,"code":"K7P4QX","expiresAt":600,"secret":"s","linkUrl":null,"passwordSignIn":false}"""), onBack = { backed++ })
        assertEquals(0, rule.onAllNodesWithTagCount(TvSignInTags.PASSWORD))
        rule.onNodeWithText("Back returns to the profiles").assertIsDisplayed()
        // DEB-7282 — nothing on the screen holds focus here, and Back still goes to the profiles, once.
        press(Key.Back)
        assertEquals(1, backed)
    }

    // ─── DEB-9965 (FR-7) — with nothing beneath the code screen, Back is the system's on the first press ──

    @Test
    fun `Back on a code screen with nothing beneath it leaves the app on the first press`() {
        render(client(codeBody("https://ravilo.example.net/tv?c=K7P4QX")))
        rule.onNodeWithTag(TvSignInTags.PASSWORD).assertIsFocused()
        assertEquals(false, activity.isFinishing)
        remoteBack()
        assertEquals(true, activity.isFinishing)
        // Nothing took the highlight on the way out (DEB-9889).
        rule.onNodeWithTag(TvSignInTags.PASSWORD).assertIsFocused()
    }

    @Test
    fun `Back from Retry with nothing beneath the screen leaves the app on the first press`() {
        render(fakeTvApiClient { null })
        rule.waitUntil(5_000) { rule.onAllNodesWithTagCount(TvSignInTags.RETRY) > 0 }
        rule.onNodeWithTag(TvSignInTags.RETRY).assertIsFocused()
        remoteBack()
        assertEquals(true, activity.isFinishing)
    }

    @Test
    fun `Add user with the password button - Back goes to the profiles once and the app stays`() {
        render(client(codeBody("https://ravilo.example.net/tv?c=K7P4QX")), onBack = { backed++ })
        rule.onNodeWithTag(TvSignInTags.PASSWORD).assertIsFocused()
        remoteBack()
        assertEquals(1, backed)
        assertEquals(false, activity.isFinishing)
    }

    @Test
    fun `with password sign-in on the answer is as it was`() {
        render(client("""{"available":true,"code":"K7P4QX","expiresAt":600,"secret":"s","linkUrl":null,"passwordSignIn":true}"""))
        rule.onNodeWithTag(TvSignInTags.PASSWORD).assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun `a code turned off on a single sign-on server says so with Try again and never opens the form`() {
        var codeCalls = 0
        val api = fakeTvApiClient { path ->
            if (path == "/api/tv/signin/code") {
                codeCalls++
                if (codeCalls == 1) """{"available":false,"passwordSignIn":false}"""
                else """{"available":true,"code":"K7P4QX","expiresAt":600,"secret":"s","linkUrl":null,"passwordSignIn":false}"""
            } else null
        }
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent { TvSignInScreen(apiClient = api, onSignedIn = {}) { passwordFormShown = true; LoginScreen(store = LoginStore(api), onSignedIn = {}) } }
        rule.waitUntil(5_000) { rule.onAllNodesWithTagCount(TvSignInTags.CODE_OFF) > 0 }
        rule.onNodeWithText("Signing in with a code is turned off on this server. Ask whoever runs it to turn it on.").assertIsDisplayed()
        rule.onNodeWithTag(TvSignInTags.TRY_AGAIN).assertIsDisplayed().assertIsFocused()
        assertEquals(0, rule.onAllNodesWithTagCount(TvSignInTags.PASSWORD))
        assertEquals(0, rule.onAllNodesWithTagCount(LoginTags.USERNAME))
        assertEquals(false, passwordFormShown)
        rule.onNodeWithTag(TvSignInTags.TRY_AGAIN).performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTagCount(TvSignInTags.CODE) > 0 }
        assertEquals(2, codeCalls)
    }

    @Test
    fun `available false with password sign-in on still opens the form directly`() {
        render(client("""{"available":false,"passwordSignIn":true}"""))
        rule.waitUntil(5_000) { rule.onAllNodesWithTagCount(LoginTags.USERNAME) > 0 }
        assertEquals(0, rule.onAllNodesWithTagCount(TvSignInTags.CODE_OFF))
    }

    @Test
    fun `no single sign-on button anywhere on the screen`() {
        render(client(codeBody("https://ravilo.example.net/tv?c=K7P4QX")))
        // The one "Sign in with ..." on the screen is the password button.
        assertEquals(1, rule.onAllNodesWithText("Sign in with ", substring = true, ignoreCase = true).fetchSemanticsNodes().size)
        for (word in listOf("single sign-on", "SSO")) {
            assertEquals("'$word' on the TV screen", 0, rule.onAllNodesWithText(word, substring = true, ignoreCase = true).fetchSemanticsNodes().size)
        }
    }

    // ─── DEB-7285 (FR-6, 2026-12-03) — a 403 sso_only from the TV's password form returns to the code screen ───

    @Test
    fun `a 403 sso_only from the password form lands on the code screen with no password button and no error line`() {
        var codeCalls = 0
        val api = fakeTvApiClientWithStatus { path ->
            when (path) {
                "/api/tv/signin/code" -> {
                    codeCalls++
                    // The first answer is from before the switch was turned on; the fresh one carries it.
                    val off = if (codeCalls == 1) "true" else "false"
                    200 to """{"available":true,"code":"K7P4QX","expiresAt":600,"secret":"s","linkUrl":null,"passwordSignIn":$off}"""
                }
                "/api/tv/login" -> 403 to """{"reason":"sso_only"}"""
                // Whatever FR-5's redraw would read: it must not be asked for.
                "/api/tv/login/providers" -> 200 to """{"providers":["Example"],"passwordSignIn":false}"""
                else -> null
            }
        }
        render(api)
        rule.onNodeWithTag(TvSignInTags.PASSWORD).assertIsFocused()
        press(Key.DirectionCenter)
        rule.onNodeWithTag(LoginTags.USERNAME).assertIsDisplayed()
        // On a TV a field is read-only until OK opens it for typing.
        press(Key.DirectionCenter)
        rule.onNodeWithTag(LoginTags.USERNAME).performTextInput("someone")
        rule.onNodeWithTag(LoginTags.PASSWORD).performClick()
        press(Key.DirectionCenter)
        rule.onNodeWithTag(LoginTags.PASSWORD).performTextInput("secret")
        rule.onNodeWithTag(LoginTags.SIGN_IN).performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTagCount(TvSignInTags.CODE) > 0 && rule.onAllNodesWithTagCount(LoginTags.USERNAME) == 0 }
        rule.waitForIdle()
        assertEquals(2, codeCalls)
        rule.onNodeWithTag(TvSignInTags.CODE).assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithTagCount(TvSignInTags.PASSWORD))
        assertEquals(0, rule.onAllNodesWithText("Sign in with a password instead").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("Sign in with Example").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("Couldn't reach the server", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("password", substring = true, ignoreCase = true).fetchSemanticsNodes().size)
    }

    @Test
    fun `a cold start whose code read fails draws the password button beside Retry`() {
        render(fakeTvApiClient { null })
        rule.waitUntil(5_000) { rule.onAllNodesWithTagCount(TvSignInTags.RETRY) > 0 }
        rule.onNodeWithTag(TvSignInTags.RETRY).assertIsDisplayed().assertIsFocused()
        rule.onNodeWithTag(TvSignInTags.PASSWORD).assertIsDisplayed()
        rule.onNodeWithText("Sign in with a password instead").assertIsDisplayed()
    }
}
