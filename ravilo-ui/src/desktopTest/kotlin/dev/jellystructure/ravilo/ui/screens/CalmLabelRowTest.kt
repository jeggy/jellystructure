package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * DEB-10337 (DEB-9778 FR-5: the rows are today's) — in an Audio or Subtitles row the language name takes its width before the chips and before
 * *n versions ›*; a chip that does not fit is left off whole, and the name is never cut down to an ellipsis to make room for one.
 */
@OptIn(ExperimentalTestApi::class)
class CalmLabelRowTest {
    @Test fun `the name keeps its whole width when three chips would not fit beside it`() = runComposeUiTest {
        var nameWidth = 0
        setContent {
            CalmLabelRow(
                Modifier.width(150.dp),
                name = { Text("Swedish", maxLines = 1, onTextLayout = { nameWidth = it.size.width; assertTrue(!it.hasVisualOverflow) }) },
                chips = listOf<@androidx.compose.runtime.Composable () -> Unit>({ Text("Default") }, { Text("Surround 5.1") }, { Text("Dubbed") }),
            )
        }
        onNodeWithText("Swedish").assertIsDisplayed()
        onNodeWithText("Default").assertIsDisplayed()
        assertTrue(nameWidth > 0)
    }

    @Test fun `a chosen row with versions keeps its name and its versions tail, and drops the chip that does not fit`() = runComposeUiTest {
        setContent {
            CalmLabelRow(
                Modifier.width(110.dp),
                name = { Text("English", maxLines = 1) },
                chips = listOf<@androidx.compose.runtime.Composable () -> Unit>({ Text("Sound described") }),
                tail = { Text("2 versions") },
            )
        }
        onNodeWithText("English").assertIsDisplayed()
        onNodeWithText("2 versions").assertIsDisplayed()
        onNodeWithText("Sound described").assertIsNotDisplayed()   // left off whole; not cut
    }

    /** DEB-10390 — R238: a row with several versions captions itself with the chip of the one that is on; the chip outranks the *n versions* words. */
    @Test fun `a chosen row with versions shortens its tail to make room for the chip of the version that is on`() = runComposeUiTest {
        setContent {
            CalmLabelRow(
                Modifier.width(200.dp),
                name = { Text("English", maxLines = 1) },
                chips = listOf<@androidx.compose.runtime.Composable () -> Unit>({ Text("Sound described") }),
                tail = { Text("2 versions") },
                shortTails = listOf<@androidx.compose.runtime.Composable androidx.compose.foundation.layout.RowScope.() -> Unit>({ Text("2 ›") }),
            )
        }
        onNodeWithText("English").assertIsDisplayed()
        onNodeWithText("Sound described").assertIsDisplayed()
        onNodeWithText("2 ›").assertIsDisplayed()
        onNodeWithText("2 versions").assertIsNotDisplayed()
    }

    @Test fun `a chip that fits beside the whole tail keeps the whole tail`() = runComposeUiTest {
        setContent {
            CalmLabelRow(
                Modifier.width(400.dp),
                name = { Text("English", maxLines = 1) },
                chips = listOf<@androidx.compose.runtime.Composable () -> Unit>({ Text("Sound described") }),
                tail = { Text("2 versions") },
                shortTails = listOf<@androidx.compose.runtime.Composable androidx.compose.foundation.layout.RowScope.() -> Unit>({ Text("2 ›") }),
            )
        }
        onNodeWithText("Sound described").assertIsDisplayed()
        onNodeWithText("2 versions").assertIsDisplayed()
    }

    /** DEB-10444 — a chip too wide even beside *›* is shown cut, not left off, so the row never reads like the standard version. */
    @Test fun `a chip too wide for the row beside the narrowest tail is cut rather than left off`() = runComposeUiTest {
        var chipLines = 0
        setContent {
            CalmLabelRow(
                Modifier.width(150.dp),
                name = { Text("English", maxLines = 1) },
                chips = listOf<@androidx.compose.runtime.Composable () -> Unit>({ Text("Sound described and more words", maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, onTextLayout = { chipLines = it.lineCount }) }),
                tail = { Text("4 versions") },
                shortTails = listOf<@androidx.compose.runtime.Composable androidx.compose.foundation.layout.RowScope.() -> Unit>({ Text("4 ›") }, { Text("›") }),
            )
        }
        onNodeWithText("English").assertIsDisplayed()
        onNodeWithText("Sound described and more words").assertIsDisplayed()
        onNodeWithText("›").assertIsDisplayed()
        onNodeWithText("4 versions").assertIsNotDisplayed()
    }
}
