package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.i18n.WithLocale
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.shared.tv.TvImdbRating
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * DEB-10241 (DEB-9839, FR-12) — on the TV's 2 x stage a line of 10 sp is 20 px, under the title page's 22 px floor; the IMDb chip's
 * badge and a tile's corner ribbon are 11 sp there (22 px). Any other layout family keeps its 10 sp.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class TvBadgeFloorTest {
    private fun SemanticsNode.fontSize() = config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.let { get ->
        val out = mutableListOf<TextLayoutResult>()
        if (get(out)) out.first().layoutInput.style.fontSize else null
    }

    private fun sizeOf(family: LayoutFamily, text: String, content: @androidx.compose.runtime.Composable () -> Unit): TextUnit {
        var size: TextUnit = TextUnit.Unspecified
        runComposeUiTest {
            setContent { WithLocale("en") { CompositionLocalProvider(LocalLayoutFamily provides family) { Row { content() } } } }
            size = onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().mapNotNull { it.fontSize() }.first()
        }
        return size
    }

    private val rating = TvImdbRating(aggregateRating = 7.4, voteCount = 24_800)

    @Test fun `the IMDb badge is 11 sp on the TV and 10 sp elsewhere`() {
        assertEquals(11.sp, sizeOf(LayoutFamily.TV, "IMDb") { ImdbChip(rating) })
        assertEquals(10.sp, sizeOf(LayoutFamily.PHONE, "IMDb") { ImdbChip(rating) })
    }

    @Test fun `a tile's upcoming ribbon is 11 sp on the TV and 10 sp elsewhere`() {
        assertEquals(11.sp, sizeOf(LayoutFamily.TV, "S01E23") { Tile(title = "T", posterUrl = null, upcomingLabel = "S01E23") })
        assertEquals(10.sp, sizeOf(LayoutFamily.DESKTOP, "S01E23") { Tile(title = "T", posterUrl = null, upcomingLabel = "S01E23") })
    }
}
