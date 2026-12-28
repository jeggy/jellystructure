package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.RaviloThemes
import dev.jellystructure.shared.tv.RaviloWireJson
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Collections
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * R350 re-test (FR-R350-16) — Settings on a TV, key by key: it opens at the top with focus on its first control
 * (‹ Back), a stray OK there changes no setting, and the D-pad walks down through the sections and back up to Back.
 * Before the fix the page put focus on the first Playback switch once the settings loaded, scrolled to it. DEB-6479 (FR-1,
 * FR-2): Playback holds *Autoplay next episode* alone, so Language steps straight down to it, and there is no *Show
 * progress* node on the page.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television")
@OptIn(ExperimentalTestApi::class)
class SettingsFocusTest {
    @get:Rule val rule = createComposeRule()

    /** Every request path the screen sent; a write to the viewer's settings is `/api/tv/settings`. */
    private val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private var backs = 0

    private fun writes() = requests.count { it == "/api/tv/settings" }

    private fun render(stillWatching: Int = 10) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        // A TV viewer on Noir: the TV lists the dark themes only, so the first pill (Aurora) is NOT the one in use —
        // an OK on it would change the theme.
        val config = RaviloConfig(themeFollow = false, theme = RaviloThemes.NOIR, themeDark = RaviloThemes.NOIR, stillWatchingEpisodes = stillWatching)
        val body = RaviloWireJson.encodeToString(RaviloConfig.serializer(), config)
        val api = fakeTvApiClient { path ->
            requests += path
            when (path) {
                "/api/tv/config" -> body
                "/api/tv/settings" -> "{}"
                else -> null
            }
        }
        val store = SettingsStore(api)
        rule.setContent {
            SettingsScreen(store = store, displayName = "Olivar", onSignOut = {}, onBack = { backs++ })
        }
        rule.waitUntil(5_000) {
            rule.onAllNodes(hasText("Autoplay next episode"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.waitForIdle()
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun focusedWith(text: String) =
        rule.onNode(isFocused() and (hasText(text, substring = true) or hasAnyDescendant(hasText(text, substring = true))), useUnmergedTree = true)
            .assertExists()

    private fun back() = focusedWith("Back")

    @Test fun `opens at the top with focus on Back, not on a Playback toggle`() {
        render()
        back()
        rule.onNode(hasText("Settings"), useUnmergedTree = true).assertIsDisplayed()   // not scrolled away from the top
        rule.onNode(isFocused() and hasAnyDescendant(hasText("Autoplay next episode")), useUnmergedTree = true)
            .assertDoesNotExist()
        assertEquals(0, rule.onAllNodes(hasText("Show progress on Continue Watching"), useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test fun `a stray OK on arrival changes no setting`() {
        render()
        press(Key.DirectionCenter)
        assertEquals(1, backs, "OK on Back leaves Settings")
        assertEquals(0, writes(), "and writes nothing")
    }

    @Test fun `the D-pad walks down the sections and back up to Back`() {
        render()
        back()
        press(Key.DirectionDown); focusedWith("Aurora")                                   // Appearance: the first theme
        press(Key.DirectionUp); back()
        press(Key.DirectionDown); focusedWith("Aurora")
        press(Key.DirectionDown); focusedWith("English")                                  // Language
        press(Key.DirectionDown); focusedWith("Autoplay next episode")                    // Playback
        press(Key.DirectionDown); focusedWith("Ask if I'm still watching")                // DEB-8928: the switch
        press(Key.DirectionDown); focusedWith("Episodes before asking")                   // and the count, one focus target
        press(Key.DirectionDown); focusedWith("Old video player")                  // DEB-11091 (FR-18): the TV's last Playback row
        press(Key.DirectionDown); focusedWith("Change password")                          // Account
        press(Key.DirectionUp); focusedWith("Old video player")
        press(Key.DirectionUp); focusedWith("Episodes before asking")                     // Up from the row lands on the count
        press(Key.DirectionUp); focusedWith("Ask if I'm still watching")
        press(Key.DirectionUp); focusedWith("Autoplay next episode")
        press(Key.DirectionUp); focusedWith("English")
        press(Key.DirectionUp); focusedWith("Aurora")
        press(Key.DirectionUp); back()
        rule.onNode(hasText("Settings"), useUnmergedTree = true).assertIsDisplayed()
        assertEquals(0, writes(), "walking writes nothing")
        assertTrue(requests.contains("/api/tv/config"))
    }

    /** DEB-10670 (FR-1) — Left and Right on a control with nothing beside it do nothing, down the whole page. */
    @Test fun `Left and Right on a control with nothing beside it stay put`() {
        render()
        fun stays(text: String) {
            focusedWith(text)
            press(Key.DirectionRight); focusedWith(text)
            press(Key.DirectionLeft); focusedWith(text)
        }
        stays("Back")
        press(Key.DirectionDown); press(Key.DirectionDown); press(Key.DirectionDown)      // Aurora, English, Autoplay
        stays("Autoplay next episode")
        press(Key.DirectionDown); stays("Ask if I'm still watching")
        press(Key.DirectionDown); press(Key.DirectionDown); stays("Old video player")   // past the count
        press(Key.DirectionDown); stays("Change password")
        press(Key.DirectionDown)
        stays("Sign out")
        assertEquals(0, writes(), "no key wrote a setting")
    }

    /** DEB-8928 (FR-5a, acceptance 7) — switch off: the count is not drawn and not in the chain; Down from the switch reaches Account, Up from Account lands on the switch. */
    @Test fun `with the switch off the count is gone and the chain skips it`() {
        render(stillWatching = 0)
        assertEquals(0, rule.onAllNodes(hasText("Episodes before asking"), useUnmergedTree = true).fetchSemanticsNodes().size)
        press(Key.DirectionDown); press(Key.DirectionDown); press(Key.DirectionDown)    // Aurora, English, Autoplay
        focusedWith("Autoplay next episode")
        press(Key.DirectionDown); focusedWith("Ask if I'm still watching")
        press(Key.DirectionDown); focusedWith("Old video player")   // DEB-10068
        press(Key.DirectionDown); focusedWith("Change password")
        press(Key.DirectionUp); focusedWith("Old video player")
        press(Key.DirectionUp); focusedWith("Ask if I'm still watching")
        assertEquals(0, writes())
    }

    private fun focusCount() {
        press(Key.DirectionDown); press(Key.DirectionDown); press(Key.DirectionDown); press(Key.DirectionDown); press(Key.DirectionDown)
        focusedWith("Episodes before asking")
    }

    /** DEB-8928 (FR-5a) — Left and Right step the number at once, and a run of them is ONE write, sent 1 s after the last. */
    @Test fun `Left and Right step the count and a run is one write`() {
        render()
        focusCount()
        press(Key.DirectionLeft); press(Key.DirectionLeft); press(Key.DirectionLeft)
        press(Key.DirectionRight)
        focusedWith("Episodes before asking")
        rule.onNode(hasText("8"), useUnmergedTree = true).assertExists()
        assertEquals(0, writes(), "nothing is sent inside the second")
        rule.waitUntil(5_000) { writes() == 1 }
        Thread.sleep(1_500)
        assertEquals(1, writes())
    }

    /** DEB-8928 (FR-5a) — the number keys type: 1 then 5 makes 15; leaving the count writes it at once. */
    @Test fun `the number keys type the count and leaving it writes at once`() {
        render()
        focusCount()
        press(Key.One); press(Key.Five)
        rule.onNode(hasText("15"), useUnmergedTree = true).assertExists()
        assertEquals(0, writes())
        press(Key.DirectionUp)                                                             // focus leaves the count
        rule.waitUntil(900) { writes() == 1 }
    }
}
