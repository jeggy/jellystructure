package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.ui.theme.AuroraColors
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalRaviloColors
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.Person
import kotlin.test.Test

/**
 * DEB-12064 — a title reloaded with the same id but a longer *More Like This* or *Cast & Crew* list reaches the grid while the page's requester map
 * still holds the first load's ids. The grid draws the new card; it does not throw `NoSuchElementException` on the main thread (the TV app closed to
 * the launcher in DEB-12051's QA).
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class TitleGridRequesterLagTest {
    private fun card(id: String) = MediaCard(id = id, title = "Title $id", year = null, genre = null, rating = null, posterUrl = null, backdropUrl = null)

    @Test fun `a related list longer than the requesters still draws`() = runComposeUiTest {
        var related by mutableStateOf(listOf(card("a"), card("b")))
        val requesters = mapOf("a" to FocusRequester(), "b" to FocusRequester())
        setContent {
            CompositionLocalProvider(LocalRaviloColors provides AuroraColors, LocalLayoutFamily provides LayoutFamily.TV, LocalReducedMotion provides true) {
                Box { RelatedGrid(related = related, requesters = requesters, onUp = {}, window = null, onFocused = {}, onSelect = {}) }
            }
        }
        runOnIdle { related = related + card("c") }
        waitForIdle()
        onNodeWithTag(TitleTabsTags.related("c")).assertIsDisplayed()
    }

    @Test fun `a cast list longer than the requesters still draws`() = runComposeUiTest {
        var people by mutableStateOf(listOf(Person(id = "a", name = "A", role = null, imageUrl = null), Person(id = "b", name = "B", role = null, imageUrl = null)))
        val requesters = mapOf("a" to FocusRequester(), "b" to FocusRequester())
        setContent {
            CompositionLocalProvider(LocalRaviloColors provides AuroraColors, LocalLayoutFamily provides LayoutFamily.TV, LocalReducedMotion provides true) {
                Box { CastGrid(people = people, requesters = requesters, onUp = {}, window = null, onFocused = {}, onSelect = null) }
            }
        }
        runOnIdle { people = people + Person(id = "c", name = "C", role = null, imageUrl = null) }
        waitForIdle()
        onNodeWithTag(TitleTabsTags.cast("c")).assertIsDisplayed()
    }
}
