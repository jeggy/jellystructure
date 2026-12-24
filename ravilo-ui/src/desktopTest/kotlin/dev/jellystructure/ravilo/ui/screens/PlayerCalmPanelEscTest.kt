package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * DEB-10460 (DEB-9778 FR-5, FR-10) — Ravilo Web, Audio & Subs: a click on a row focuses the row (a `clickable` is a focus target) and the row leaves with the
 * panel, so the next Esc reached no handler and the reopened panel stayed open. Laid out as the player lays it out: the key handler on the root, the panel's
 * row inside it, and [KeysReturnWhenPanelCloses] beside them.
 */
@OptIn(ExperimentalTestApi::class)
class PlayerCalmPanelEscTest {
    private fun run(withReturn: Boolean): Int {
        var backs = 0
        runComposeUiTest {
            val fr = FocusRequester()
            var open by mutableStateOf(false)
            setContent {
                Box(Modifier.testTag("root").size(200.dp).dpadFocusable(focusRequester = fr, onBack = { if (open) open = false; backs++ })) {
                    if (withReturn) KeysReturnWhenPanelCloses(open, fr)
                    if (open) Box(Modifier.testTag("row").size(80.dp).clickable { open = false })
                }
            }
            runOnIdle { fr.requestFocus() }
            runOnIdle { open = true }
            onNodeWithTag("row").performClick()        // a choice: the panel closes, the row leaves
            waitForIdle()
            runOnIdle { open = true }                  // Audio & Subs again
            waitForIdle()
            backs = 0
            onNodeWithTag("root").performKeyInput { keyDown(Key.Escape); keyUp(Key.Escape) }
            waitForIdle()
        }
        return backs
    }

    @Test fun `Esc reaches the key handler after a row was chosen in the panel`() {
        assertEquals(1, run(withReturn = true))
    }

    @Test fun `without the return the click leaves the key handler out of focus (the defect)`() {
        assertEquals(0, run(withReturn = false))
    }
}
