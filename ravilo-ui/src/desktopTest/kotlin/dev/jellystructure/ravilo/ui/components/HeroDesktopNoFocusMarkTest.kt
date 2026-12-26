package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.shared.tv.Hero
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-10684 (R374 FR-R374-9) — the desktop layout's focused hero has no countdown, no woken dots and no OK hint. */
@OptIn(ExperimentalTestApi::class)
class HeroDesktopNoFocusMarkTest {
    private fun hero(id: String, title: String) = Hero(
        item = MediaCard(id = id, kind = MediaKind.MOVIE, title = title, year = 2020, genre = null, rating = null,
            posterUrl = null, backdropUrl = null),
        taglineKicker = null, backdropUrl = "", logoUrl = null, badge = null,
    )

    private fun noneOfThree(items: List<Hero>, seconds: Int) = runComposeUiTest {
        mainClock.autoAdvance = false
        setContent {
            CompositionLocalProvider(LocalLayoutFamily provides LayoutFamily.DESKTOP) {
                val fr = remember { FocusRequester() }
                Box { HeroCarousel(items = items, focusRequester = fr, autoAdvanceSeconds = seconds) }
                LaunchedEffect(Unit) { fr.requestFocus() }
            }
        }
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeBy(3_000)
        for (tag in listOf("hero-countdown", "hero-dots-awake", "hero-key-hint"))
            assertEquals(0, onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().size, tag)
    }

    @Test fun `a focused desktop hero with two slides that advance shows no countdown`() =
        noneOfThree(listOf(hero("a", "Stand-in Lighthouse"), hero("b", "Stand-in Ferry")), 7)

    @Test fun `a focused desktop hero with two slides and no advance wakes nothing`() =
        noneOfThree(listOf(hero("a", "Stand-in Lighthouse"), hero("b", "Stand-in Ferry")), 0)

    @Test fun `a focused desktop hero with one slide shows no OK hint`() =
        noneOfThree(listOf(hero("a", "Stand-in Lighthouse")), 7)
}
