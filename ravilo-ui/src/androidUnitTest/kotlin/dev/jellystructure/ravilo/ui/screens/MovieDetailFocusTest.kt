package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import dev.jellystructure.shared.tv.CardPlayState
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MovieDetail
import dev.jellystructure.shared.tv.Person
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-5839 (FR-1) — Back to a film page lands where it was left. Opening a cast face, a related title, a genre chip or Play
 * records the control and the page's scroll in the store's [DetailReturnTarget]; the page rebuilt on Back puts focus back on
 * it, once. A later arrival, or a control the page no longer holds, focuses Play. A TV-sized configuration.
 *
 * DEB-9839 (DEB-10103, FR-15) — the page is a lean hero with *Details · Cast & Crew · More Like This* under it (FR-23), one tab's content at
 * a time: the film's paths are the last block of this file. A return to a cast face or a related title opens its tab first.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
@OptIn(ExperimentalTestApi::class)
class MovieDetailFocusTest {
    @get:Rule val rule = createComposeRule()

    private fun card(id: String) = MediaCard(id = id, title = "Title $id", year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null)

    private val detail = MovieDetail(
        card = card("film"), synopsis = null, runtime = 100,
        cast = (1..12).map { Person(id = "p$it", name = "Person $it", role = null, imageUrl = null) },
        related = (1..12).map { card("rel$it") },
        genres = listOf("Drama", "Comedy"),
    )

    private fun render(target: DetailReturnTarget, opened: MutableList<String> = mutableListOf(), shown: MovieDetail = detail) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent {
            MovieDetailLoaded(
                detail = shown, overlay = emptyMap(), onBack = {}, onPlay = { opened += "play" }, onMarkPlayed = {}, onMarkFavorite = {},
                onRelatedSelect = { opened += "related:${it.id}" },
                onPlayExtra = { _, e -> opened += "extra:${e.id}" },
                onCastSelect = { p, _ -> opened += "cast:${p.id}" }, onGenreSelect = null,
                displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null, onAnother = null,
                returnTarget = target,
            )
        }
        rule.waitForIdle()
    }

    private fun playFocused() =
        rule.onNode(isFocused() and (hasTestTag("movie-play") or hasAnyAncestor(hasTestTag("movie-play"))), useUnmergedTree = true).assertExists()

    private fun focusedInsideText(text: String) =
        rule.onNode(isFocused() and (hasText(text) or hasAnyAncestor(hasText(text)) or hasAnyDescendant(hasText(text))), useUnmergedTree = true).assertExists()

    @Test fun `a cast face opened and Back lands on that face`() {
        val target = DetailReturnTarget()
        target.remember(DetailReturnFocus.Cast("p9"), ListScroll(1, 0))
        render(target)
        focusedInsideText("Person 9")
        tab(TitleTab.CAST).assertExists()
    }

    /** DEB-11525 (DEB-11501 FR-10) — an extra played from the Extras tab: Back opens that tab with the card focused; a card the page no longer holds falls back to Play. */
    private val withExtras = detail.copy(extras = (1..6).map { dev.jellystructure.shared.tv.TvExtra(id = "x$it", title = "Extra $it", kind = "featurette") })

    @Test fun `an extra played and Back lands on its card with the Extras tab open`() {
        val target = DetailReturnTarget()
        target.remember(DetailReturnFocus.Extra("x5"), ListScroll(0, 0))
        render(target, shown = withExtras)
        focusedInsideText("Extra 5")
        tab(TitleTab.EXTRAS).assertExists()
    }

    @Test fun `an extra the page no longer holds falls back to Play`() {
        val target = DetailReturnTarget()
        target.remember(DetailReturnFocus.Extra("gone"), ListScroll(0, 0))
        render(target, shown = withExtras)
        playFocused()
    }

    @Test fun `a related title opened and Back lands on that title`() {
        val target = DetailReturnTarget()
        target.remember(DetailReturnFocus.Related("rel8"), ListScroll(2, 0))
        render(target)
        focusedInsideText("Title rel8")
    }

    @Test fun `DEB-10678 — a film opened from Movies, Up from Play lands on the Movies tab, and with no section on the first tab`() {
        renderFilm(bare, section = 1)
        press(Key.DirectionUp)
        rule.onNodeWithTag(dev.jellystructure.ravilo.ui.components.appBarTabTag(1), useUnmergedTree = true).assertIsFocused()
    }

    @Test fun `DEB-10678 — a film with no section below it still lands Up on the first tab`() {
        renderFilm(bare)
        press(Key.DirectionUp)
        rule.onNodeWithTag(dev.jellystructure.ravilo.ui.components.appBarTabTag(0), useUnmergedTree = true).assertIsFocused()
    }

    @Test fun `a first arrival focuses Play`() {
        render(DetailReturnTarget())
        playFocused()
    }

    @Test fun `Play pressed and Back lands on Play`() {
        val target = DetailReturnTarget()
        target.remember(DetailReturnFocus.Play, ListScroll(0, 0))
        render(target)
        playFocused()
    }

    @Test fun `a return target is read once`() {
        val target = DetailReturnTarget()
        target.remember(DetailReturnFocus.Cast("p3"), ListScroll(2, 10))
        assertEquals(DetailReturnFocus.Cast("p3") to ListScroll(2, 10), target.take())
        assertEquals(null, target.take())
    }

    @Test fun `a cast face the page no longer holds falls back to Play`() {
        val target = DetailReturnTarget()
        target.remember(DetailReturnFocus.Cast("gone"), ListScroll(2, 0))
        render(target)
        playFocused()
    }

    @Test fun `a related title the page no longer holds falls back to Play`() {
        val target = DetailReturnTarget()
        target.remember(DetailReturnFocus.Related("gone"), ListScroll(3, 0))
        render(target)
        playFocused()
    }

    /** DEB-6771 — an arrival from a tile has nothing to return to, so a target left unread is gone. */
    @Test fun `a target never read is cleared by a fresh arrival and the page focuses Play`() {
        val target = DetailReturnTarget()
        target.remember(DetailReturnFocus.Related("rel8"), ListScroll(2, 0))
        target.clear()
        assertEquals(null, target.take())
        render(target)
        playFocused()
    }

    // ── DEB-9839 (DEB-10103) — the film in tabs ───────────────────────────────────────────────────────

    private fun renderFilm(d: MovieDetail, overlay: Map<String, CardPlayState> = emptyMap(), played: MutableList<Boolean> = mutableListOf(), hidden: MutableList<Boolean> = mutableListOf(), favorites: MutableList<Boolean> = mutableListOf(), section: Int = -1) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(dev.jellystructure.ravilo.ui.LocalTitlePageSection provides section) {
            MovieDetailLoaded(
                detail = d, overlay = overlay, onBack = {}, onPlay = {}, onMarkPlayed = { played += it }, onMarkFavorite = {}, onMarkFavoriteFromMore = { favorites += it },
                onContinueHidden = { hidden += it },
                onRelatedSelect = {}, onCastSelect = { _, _ -> }, onGenreSelect = null,
                displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null, onAnother = null,
                returnTarget = DetailReturnTarget(),
            )
            }
        }
        rule.waitForIdle()
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun tab(t: TitleTab) = rule.onNodeWithTag(TitleTabsTags.tab(t), useUnmergedTree = true)

    private val bare = MovieDetail(card = card("bare"), synopsis = null, runtime = 100, cast = emptyList(), related = emptyList())

    @Test fun `FR-15 FR-23 — a film opens on Details, Down from Play focuses it, and Up returns to Play`() {
        renderFilm(detail)
        playFocused()
        tab(TitleTab.EPISODES).assertDoesNotExist()   // a film has no Episodes tab
        press(Key.DirectionDown)
        tab(TitleTab.DETAILS).assertIsFocused()
        rule.onNodeWithTag(TitleTabsTags.DETAILS, useUnmergedTree = true).assertExists()   // the first drawn tab is open
        press(Key.DirectionUp)
        playFocused()
    }

    @Test fun `FR-23 — Right along a film's tabs is Details, Cast and Crew, More Like This, and the last stays`() {
        renderFilm(detail)
        press(Key.DirectionDown)
        tab(TitleTab.DETAILS).assertIsFocused()
        press(Key.DirectionRight); tab(TitleTab.CAST).assertIsFocused()
        press(Key.DirectionRight); tab(TitleTab.RELATED).assertIsFocused()
        press(Key.DirectionRight); tab(TitleTab.RELATED).assertIsFocused()
    }

    private fun focusedTile(text: String) = focusedInsideText(text)
    private fun rights(n: Int) = repeat(n) { press(Key.DirectionRight) }

    @Test fun `FR-24 — More Like This is a grid, six across - Down from the tab is the first title, Down twice is the third row, Up three times returns to the tab`() {
        val d = detail.copy(related = (1..20).map { card("rel$it") })
        renderFilm(d)
        press(Key.DirectionDown); rights(2)
        tab(TitleTab.RELATED).assertIsFocused()
        press(Key.DirectionDown)
        focusedTile("Title rel1")
        press(Key.DirectionRight)
        focusedTile("Title rel2")
        press(Key.DirectionDown); press(Key.DirectionDown)
        focusedTile("Title rel14")                    // the same column, the third row: 2 + 12
        press(Key.DirectionLeft)
        focusedTile("Title rel13")
        press(Key.DirectionLeft)
        focusedTile("Title rel13")                    // Left from the first of a row stays put: nothing wraps
        press(Key.DirectionUp); press(Key.DirectionUp); press(Key.DirectionUp)
        tab(TitleTab.RELATED).assertIsFocused()
        press(Key.DirectionDown)
        press(Key.DirectionDown); press(Key.DirectionDown); press(Key.DirectionDown)
        focusedTile("Title rel19")                    // the last row has two titles: the first column of it is 19
        press(Key.DirectionDown)
        focusedTile("Title rel19")                    // Down from the last row does nothing
    }

    @Test fun `FR-24 — a third-row title comes wholly into the window, inside the gutter`() {
        val d = detail.copy(related = (1..20).map { card("rel$it") })
        renderFilm(d)
        press(Key.DirectionDown); rights(2)
        press(Key.DirectionDown); press(Key.DirectionDown); press(Key.DirectionDown)
        val screen = rule.onRoot().fetchSemanticsNode().size
        val tile = rule.onNode(isFocused() and (hasText("Title rel13") or hasAnyAncestor(hasText("Title rel13")) or hasAnyDescendant(hasText("Title rel13"))), useUnmergedTree = true).fetchSemanticsNode()
        val box = tile.boundsInRoot
        assertTrue(box.top >= 0f && box.bottom <= screen.height, "wholly on screen: $box in $screen")
        assertTrue(box.left >= 48f * 1.0f - 1f && box.right <= screen.width - 48f + 1f, "inside the gutter: $box")
    }

    @Test fun `FR-24 — Cast and Crew with seven faces - Right to the sixth stays, Down is the seventh, Down again stays`() {
        val d = detail.copy(cast = (1..7).map { Person(id = "p$it", name = "Person $it", role = null, imageUrl = null) })
        renderFilm(d)
        press(Key.DirectionDown); rights(1)
        tab(TitleTab.CAST).assertIsFocused()
        press(Key.DirectionDown)
        focusedTile("Person 1")
        rights(5)
        focusedTile("Person 6")
        press(Key.DirectionRight)
        focusedTile("Person 6")
        press(Key.DirectionDown)
        focusedTile("Person 7")
        press(Key.DirectionDown)
        focusedTile("Person 7")
        press(Key.DirectionUp); press(Key.DirectionUp)
        tab(TitleTab.CAST).assertIsFocused()
    }

    @Test fun `FR-15 FR-30 — Down from More is the open tab, and Up returns to More, the button focus last left`() {
        renderFilm(detail)
        press(Key.DirectionRight)
        rule.onNodeWithTag(TitleTabsTags.MORE, useUnmergedTree = true).assertIsFocused()   // FR-30: no My List button, so Play · More
        rule.onNodeWithTag(TitleTabsTags.MY_LIST, useUnmergedTree = true).assertDoesNotExist()
        press(Key.DirectionDown)
        tab(TitleTab.DETAILS).assertIsFocused()
        press(Key.DirectionUp)
        rule.onNodeWithTag(TitleTabsTags.MORE, useUnmergedTree = true).assertIsFocused()
    }

    @Test fun `FR-15 FR-30 — More opens on + My List, Down is Mark Watched, Back closes the panel and focus returns to More`() {
        val played = mutableListOf<Boolean>()
        renderFilm(detail, played = played)
        press(Key.DirectionRight)   // More (no trailer on this fixture)
        rule.onNodeWithTag(TitleTabsTags.MORE, useUnmergedTree = true).assertIsFocused()
        press(Key.Enter)
        rule.onNodeWithTag(TitleTabsTags.MORE_PANEL, useUnmergedTree = true).assertExists()
        rule.onNodeWithTag(TitleTabsTags.MORE_MY_LIST, useUnmergedTree = true).assertIsFocused()
        rule.onNodeWithText("+ My List", useUnmergedTree = true).assertExists()
        press(Key.DirectionDown)
        rule.onNodeWithTag(TitleTabsTags.MORE_MARK, useUnmergedTree = true).assertIsFocused()
        rule.onNodeWithText("Mark Watched", useUnmergedTree = true).assertExists()
        press(Key.Back)
        rule.onNodeWithTag(TitleTabsTags.MORE_PANEL, useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag(TitleTabsTags.MORE, useUnmergedTree = true).assertIsFocused()
        assertEquals(emptyList<Boolean>(), played)   // Back changed nothing
    }

    @Test fun `FR-4 — More holds Mark Watched, which writes at once, and Remove from Continue Watching when the playstate gives one`() {
        val played = mutableListOf<Boolean>(); val hidden = mutableListOf<Boolean>()
        renderFilm(detail, overlay = mapOf("film" to CardPlayState(resumeMs = 600_000L, inContinue = true)), played = played, hidden = hidden)
        press(Key.DirectionRight)
        rule.onNodeWithTag(TitleTabsTags.MORE, useUnmergedTree = true).assertIsFocused()
        press(Key.Enter)
        rule.onNodeWithTag(TitleTabsTags.MORE_MY_LIST, useUnmergedTree = true).assertIsFocused()
        press(Key.DirectionDown)
        rule.onNodeWithTag(TitleTabsTags.MORE_MARK, useUnmergedTree = true).assertIsFocused()
        rule.onNodeWithTag(TitleTabsTags.MORE_CONTINUE, useUnmergedTree = true).assertExists()
        press(Key.DirectionDown)
        rule.onNodeWithTag(TitleTabsTags.MORE_CONTINUE, useUnmergedTree = true).assertIsFocused()
        press(Key.DirectionUp)
        press(Key.Enter)
        assertEquals(listOf(true), played)
        rule.onNodeWithTag(TitleTabsTags.MORE_PANEL, useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag(TitleTabsTags.MORE, useUnmergedTree = true).assertIsFocused()
    }

    @Test fun `FR-30 — OK on + My List sets the favourite, closes the panel and leaves focus on More, and the next open reads In My List`() {
        val favorites = mutableListOf<Boolean>()
        renderFilm(detail, favorites = favorites)
        press(Key.DirectionRight); press(Key.Enter)
        rule.onNodeWithTag(TitleTabsTags.MORE_MY_LIST, useUnmergedTree = true).assertIsFocused()
        press(Key.Enter)
        assertEquals(listOf(true), favorites)
        rule.onNodeWithTag(TitleTabsTags.MORE_PANEL, useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag(TitleTabsTags.MORE, useUnmergedTree = true).assertIsFocused()
    }

    @Test fun `FR-30 — a film in My List reads In My List in More, and OK takes it out`() {
        val favorites = mutableListOf<Boolean>()
        renderFilm(detail, overlay = mapOf("film" to CardPlayState(favorite = true)), favorites = favorites)
        press(Key.DirectionRight); press(Key.Enter)
        rule.onNodeWithText("✓ In My List", useUnmergedTree = true).assertExists()
        press(Key.Enter)
        assertEquals(listOf(false), favorites)
    }

    @Test fun `FR-30 — the More button's dots are a leading glyph, its word is More`() {
        renderFilm(detail)
        rule.onNodeWithTag(TitleTabsTags.MORE, useUnmergedTree = true).assertExists()
        rule.onNodeWithText("⋯ More", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("More", useUnmergedTree = true).assertExists()
    }

    @Test fun `FR-4 — a watched film reads Play again, has no Watched chip, and More offers Mark Unwatched`() {
        renderFilm(detail, overlay = mapOf("film" to CardPlayState(played = true, playedPct = 1f)))
        rule.onNodeWithText("Play Again").assertExists()
        rule.onAllNodesWithText("✓ Watched", useUnmergedTree = true).assertCountEquals(0)
        press(Key.DirectionRight); press(Key.DirectionRight); press(Key.Enter)
        rule.onNodeWithText("Mark Unwatched", useUnmergedTree = true).assertExists()
    }

    @Test fun `FR-4 — an unwatched film has no Watched anywhere in the hero, and a resuming one reads minutes left, rounded up, over a progress line`() {
        // 112 min at 0:41:12 = 70.8 min left → 71.
        val d = detail.copy(runtime = 112)
        renderFilm(d, overlay = mapOf("film" to CardPlayState(resumeMs = 2_472_000L)))
        rule.onNodeWithText("Resume · 71 min left").assertExists()
        rule.onAllNodesWithText("✓ Watched", useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodesWithText("Mark Watched", useUnmergedTree = true).assertCountEquals(0)   // it is in More, closed
        rule.onNodeWithText("1 h 52 min").assertExists()                                        // the runtime is on the meta line
    }

    @Test fun `FR-5 — a film with nothing for any tab has no tab row, and with only related titles it has one tab`() {
        renderFilm(bare)
        listOf(TitleTab.RELATED, TitleTab.CAST, TitleTab.DETAILS).forEach { tab(it).assertDoesNotExist() }
        playFocused()
        press(Key.DirectionDown)                      // no tab to go to: focus stays
        playFocused()
    }

    @Test fun `FR-5 — a film with only related titles draws one tab`() {
        rule.mainClock.autoAdvance = true
        renderFilm(bare.copy(related = (1..3).map { card("r$it") }))
        tab(TitleTab.RELATED).assertExists()
        tab(TitleTab.CAST).assertDoesNotExist()
        tab(TitleTab.DETAILS).assertDoesNotExist()
    }

    @Test fun `DEB-10668 FR-9 — a film's tall Details tab is paged by Down from a genre chip and by Up, as a series' is`() {
        renderFilm(detail.copy(genres = (1..60).map { "Genre $it" }))
        press(Key.DirectionDown)                      // a film opens on Details (FR-23)
        tab(TitleTab.DETAILS).assertIsFocused()
        press(Key.DirectionDown)
        val y = { rule.onNodeWithText("Genre 1", useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y }
        val top = y()
        press(Key.DirectionDown)
        assertTrue(y() < top, "Down moved the content up")
        var ups = 0
        while (y() < top && ups++ < 20) press(Key.DirectionUp)   // each Up is a step back; one more would leave the chip
        assertEquals(top, y())
        press(Key.DirectionUp)
        tab(TitleTab.DETAILS).assertIsFocused()
    }

    @Test fun `DEB-11583 FR-R315-10 — the hero row's Trailer carries a drawn glyph, not a typed one, and is as tall as More`() {
        renderFilm(detail.copy(trailer = dev.jellystructure.shared.tv.TvTrailer("youtube", "abc")))
        rule.onAllNodesWithText("▷", substring = true, useUnmergedTree = true).assertCountEquals(0)
        val h = { tag: String -> rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().size.height }
        assertEquals(h(TitleTabsTags.MORE), h(TitleTabsTags.TRAILER), "Trailer and More are one height")
        assertEquals(h("movie-play"), h(TitleTabsTags.TRAILER), "Trailer and Play are one height")
    }
}
