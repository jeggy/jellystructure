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
}
