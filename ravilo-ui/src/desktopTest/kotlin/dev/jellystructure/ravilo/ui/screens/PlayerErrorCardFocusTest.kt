package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.ui.components.LoadErrorKind
import dev.jellystructure.ravilo.ui.theme.AuroraColors
import dev.jellystructure.ravilo.ui.theme.LocalRaviloColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-10048 (R237 FR-R237-7) — the failed-start card's two actions reach each other with Right and Left, and no arrow the
 * card leaves alone goes on to the player's own handler under it.
 */
@OptIn(ExperimentalTestApi::class)
class PlayerErrorCardFocusTest {
    private fun card(kind: LoadErrorKind, retries: () -> Unit, backs: () -> Unit, reachedScreen: (Key) -> Unit) = @androidx.compose.runtime.Composable {
        CompositionLocalProvider(LocalRaviloColors provides AuroraColors) {
            Box(Modifier.fillMaxSize().onKeyEvent { if (it.type == KeyEventType.KeyDown) reachedScreen(it.key); false }) {
                PlayerSessionErrorOverlay(
                    error = PlayerSessionState.Error(message = "m", kind = kind),
                    colors = AuroraColors,
                    onReauthRequired = null,
                    onRetry = retries,
                    onBack = backs,
                )
            }
        }
    }

    @Test
    fun `Right moves the ring to Back and Left returns to Try again, and OK on Back goes back`() = runComposeUiTest {
        var retried = 0; var backed = 0
        val reached = mutableListOf<Key>()
        setContent(card(LoadErrorKind.GENERIC, { retried++ }, { backed++ }, { reached += it }))
        waitForIdle()
        onNodeWithTag(PLAYER_ERROR_RETRY_TAG).assertIsFocused()
        for (k in listOf(Key.DirectionLeft, Key.DirectionUp, Key.DirectionDown)) {
            onRoot().performKeyInput { pressKey(k) }; waitForIdle()
            onNodeWithTag(PLAYER_ERROR_RETRY_TAG).assertIsFocused()
        }
        onRoot().performKeyInput { pressKey(Key.DirectionRight) }; waitForIdle()
        onNodeWithTag(PLAYER_ERROR_BACK_TAG).assertIsFocused()
        for (k in listOf(Key.DirectionRight, Key.DirectionUp, Key.DirectionDown)) {
            onRoot().performKeyInput { pressKey(k) }; waitForIdle()
            onNodeWithTag(PLAYER_ERROR_BACK_TAG).assertIsFocused()
        }
        onRoot().performKeyInput { pressKey(Key.DirectionLeft) }; waitForIdle()
        onNodeWithTag(PLAYER_ERROR_RETRY_TAG).assertIsFocused()
        onRoot().performKeyInput { pressKey(Key.DirectionRight) }; waitForIdle()
        onRoot().performKeyInput { pressKey(Key.DirectionCenter) }; waitForIdle()
        assertEquals(1, backed)
        assertEquals(0, retried)
        assertTrue(reached.none { it in ARROWS }, "an arrow the card handled reached the screen under it: $reached")
    }

    @Test
    fun `with Back alone every arrow stays on it`() = runComposeUiTest {
        setContent(card(LoadErrorKind.FORBIDDEN, {}, {}, {}))
        waitForIdle()
        onNodeWithTag(PLAYER_ERROR_BACK_TAG).assertIsFocused()
        for (k in ARROWS) {
            onRoot().performKeyInput { pressKey(k) }; waitForIdle()
            onNodeWithTag(PLAYER_ERROR_BACK_TAG).assertIsFocused()
        }
    }

    private companion object {
        val ARROWS = listOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown)
    }
}
