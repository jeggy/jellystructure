package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DEB-5850 (FR-7) — Connect checks the address before it saves it. A failed check keeps the text, saves nothing, says so under the field and leaves
 * focus on Connect; a good one saves once; a second press while it waits does nothing; Ravilo Web (no probe) saves at once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television")
@OptIn(ExperimentalTestApi::class)
class ServerSetupProbeTest {
    @get:Rule val rule = createComposeRule()

    private val saved = mutableListOf<String>()
    private val asked = mutableListOf<String>()
    private var answer = CompletableDeferred<Boolean>()

    private fun render(initial: String = "https://media.example.org", probe: (suspend (String) -> Boolean)? = { asked += it; answer.await() }) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent { ServerSetupScreen(onUrlSaved = saved::add, initialAddress = initial, probe = probe) }
        rule.waitForIdle()
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    @Test fun `a failed check keeps the text and saves nothing and says so with focus still on Connect`() {
        render()
        rule.onNodeWithTag(ServerSetupTags.CONNECT).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("https://media.example.org"), asked)
        answer.complete(false)
        rule.waitForIdle()
        assertEquals(emptyList<String>(), saved)
        rule.onNodeWithTag(ServerSetupTags.NOT_FOUND).assertIsDisplayed()
        rule.onNodeWithText("There’s no Ravilo server at that address").assertIsDisplayed()
        rule.onNodeWithTag(ServerSetupTags.ADDRESS_FIELD).assertTextContains("media.example.org")
        rule.onNodeWithTag(ServerSetupTags.CONNECT).assertIsFocused()
        rule.onNodeWithText("Connect").assertIsDisplayed()
    }

    @Test fun `a good check saves the checked address once`() {
        render()
        press(Key.DirectionCenter)
        answer.complete(true)
        rule.waitForIdle()
        assertEquals(listOf("https://media.example.org"), saved)
        rule.onNodeWithTag(ServerSetupTags.NOT_FOUND).assertDoesNotExist()
    }

    @Test fun `while it waits the button says so and a second press does nothing`() {
        render()
        press(Key.DirectionCenter)
        rule.onNodeWithText("Trying to connect…").assertIsDisplayed()
        press(Key.DirectionCenter)
        press(Key.DirectionCenter)
        assertEquals(1, asked.size)
        assertEquals(emptyList<String>(), saved)
        answer.complete(true)
        rule.waitForIdle()
        assertEquals(1, saved.size)
    }

    @Test fun `a second try after a failure asks again`() {
        render()
        press(Key.DirectionCenter)
        answer.complete(false)
        rule.waitForIdle()
        answer = CompletableDeferred()
        press(Key.DirectionCenter)
        assertEquals(2, asked.size)
        rule.onNodeWithTag(ServerSetupTags.NOT_FOUND).assertDoesNotExist()   // the line goes while it tries again
        answer.complete(true)
        rule.waitForIdle()
        assertEquals(listOf("https://media.example.org"), saved)
    }

    @Test fun `editing the address takes the not-found line away`() {
        render()
        press(Key.DirectionCenter)
        answer.complete(false)
        rule.waitForIdle()
        rule.onNodeWithTag(ServerSetupTags.NOT_FOUND).assertIsDisplayed()
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        rule.onNodeWithTag(ServerSetupTags.ADDRESS_FIELD).performTextInput("x")
        rule.waitForIdle()
        rule.onNodeWithTag(ServerSetupTags.NOT_FOUND).assertDoesNotExist()
    }

    // DEB-9890 (FR-2)
    @Test fun `Connect on an empty address says an address is needed and asks nothing`() {
        render(initial = "")
        press(Key.DirectionDown)
        rule.onNodeWithTag(ServerSetupTags.CONNECT).assertIsFocused()
        press(Key.DirectionCenter)
        rule.onNodeWithText("Enter your server’s address").assertIsDisplayed()
        assertEquals(emptyList<String>(), asked)
        assertEquals(emptyList<String>(), saved)
    }

    @Test fun `with no probe Connect saves at once, as Ravilo Web does`() {
        render(probe = null)
        press(Key.DirectionCenter)
        assertEquals(listOf("https://media.example.org"), saved)
        assertEquals(emptyList<String>(), asked)
    }

    @Test fun `the empty field shows the example address once it is being edited`() {
        render(initial = "")
        press(Key.DirectionCenter)   // OK on the address makes it the text field; the label floats and the example shows
        rule.onNodeWithText("ravilo.example.com").assertIsDisplayed()
    }
}
