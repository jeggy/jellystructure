package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performMouseInput
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.pressKey
import dev.jellystructure.ravilo.ui.focus.arrowKeysMoveFocus
import dev.jellystructure.ravilo.ui.focus.keyboardMode
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.Episode
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.Season
import dev.jellystructure.shared.tv.SeriesDetail
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R343 (FR-R343-9, owner: *"make sure that we don't keep falling into these D-pad focus issues that we keep on
 * having"*) — the series page's D-pad path, walked key by key on the JVM under Robolectric.
 *
 * DEB-9839 (DEB-10103, FR-15) — the page is now tabs under a lean hero, so every path starts with Down from the buttons to the open
 * tab, and the season pills of R343 are the one season control and its list (FR-8). The fixtures that broke before are kept:
 * the overlay landing a frame late (R232), the 11th season of 11 being the shown one (R201), one season with and without a Shuffle
 * (R296), a finished series, the return from the player and from a cast face or a related title (R350, DEB-5839), Another one
 * (DEB-4280). FR-15's seven paths are here and in [MovieDetailFocusTest].
 *
 * A TV-sized configuration, so `LocalCompact` keeps its TV default.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
@OptIn(ExperimentalTestApi::class)
class SeriesDetailFocusTest {
    @get:Rule val rule = createComposeRule()

    // ── fixtures ───────────────────────────────────────────────────────────────────────────────────

    private fun ep(s: Int, e: Int, runtime: Int = 11) = Episode(
        id = "s${s}e$e", episodeNumber = e, title = "Episode $e", runtime = runtime, overview = null, stillUrl = null,
        file = "/tv/show/S${s}E$e.mkv",
    )

    private fun series(seasons: Int, perSeason: Int, shuffle: Boolean, startOver: Boolean = true) = SeriesDetail(
        card = MediaCard(id = "series", kind = MediaKind.SERIES, title = "Stand-in series", year = 2020, genre = null,
            rating = null, posterUrl = null, backdropUrl = null),
        synopsis = null,
        seasons = (1..seasons).map { s -> Season(index = s, name = "Season $s", episodes = (1..perSeason).map { ep(s, it) }) },
        cast = emptyList(),
        related = emptyList(),
        startOver = startOver,
        shuffle = shuffle,
    )

    private fun watched(detail: SeriesDetail, upToSeason: Int): Map<String, CardPlayState> =
        detail.seasons.filter { it.index <= upToSeason }.flatMap { it.episodes }.associate { it.id to CardPlayState(played = true, playedPct = 1f) } +
            mapOf(detail.card.id to CardPlayState())   // never empty: the overlay "has landed"

    /**
     * R350 (FR-R350-11) — the Mac/Linux app as the test sees it: the desktop layout family, and arrow keys that move
     * focus ONLY through the app root's `arrowKeysMoveFocus` (Compose's desktop owner maps no arrow to a focus move;
     * on Android the platform does). Wrapping the page in the helper makes it consume every arrow it can move, so
     * Android's own native move never runs and the walk exercises the desktop's path.
     */
    @androidx.compose.runtime.Composable
    private fun Platform(desktop: Boolean, content: @androidx.compose.runtime.Composable () -> Unit) {
        if (!desktop) { content(); return }
        androidx.compose.runtime.CompositionLocalProvider(
            dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily provides dev.jellystructure.ravilo.ui.theme.LayoutFamily.DESKTOP,
        ) {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.arrowKeysMoveFocus(true)) { content() }
        }
    }

    private fun render(detail: SeriesDetail, overlay: Map<String, CardPlayState>, overlayLate: Boolean = false, desktop: Boolean = false, section: Int = -1) {
        // What the app's Application.onCreate does (the platform seams read it, e.g. the cast state).
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        var shown by mutableStateOf(if (overlayLate) emptyMap() else overlay)
        rule.setContent {
            Platform(desktop) {
                androidx.compose.runtime.CompositionLocalProvider(dev.jellystructure.ravilo.ui.LocalTitlePageSection provides section) {
                SeriesDetailLoaded(
                    wireDetail = detail, overlay = shown, onBack = {}, onPlay = {}, onMarkEpisode = { _, _ -> },
                    onMarkFavorite = {}, onRelatedSelect = {}, onCastSelect = null, onGenreSelect = null,
                    displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null,
                )
                }
            }
        }
        if (overlayLate) {
            // R84 — the overlay lands after the catalog paint: one frame after the first composition.
            rule.mainClock.advanceTimeByFrame()
            shown = overlay
        }
        rule.waitForIdle()
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun focusedInside(tag: String) =
        rule.onNode(isFocused() and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true).assertExists()


    // ── helpers for the tabs ───────────────────────────────────────────────────────────────────────

    private fun tab(t: TitleTab) = rule.onNodeWithTag(TitleTabsTags.tab(t), useUnmergedTree = true)
    private fun shuffle() = rule.onNodeWithTag(TitleTabsTags.SHUFFLE, useUnmergedTree = true)
    private fun toggle(id: String) = rule.onNodeWithTag(SeriesDetailTags.toggle(id), useUnmergedTree = true)
    private fun focusedWithText(text: String) = rule.onNode(
        isFocused() and (androidx.compose.ui.test.hasText(text) or hasAnyAncestor(androidx.compose.ui.test.hasText(text)) or androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasText(text))),
        useUnmergedTree = true,
    )
    private fun rights(n: Int) = repeat(n) { press(Key.DirectionRight) }

    /** DEB-10666 — the id of the episode card that ends furthest right and still lies inside the window. */
    private fun lastCardOnScreen(): String {
        val width = rule.onRoot().fetchSemanticsNode().size.width
        return rule.onAllNodes(SemanticsMatcher("an episode card") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("series-card-") == true }, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .filter { it.positionInRoot.x >= 0f && it.positionInRoot.x + it.size.width <= width }
            .maxByOrNull { it.positionInRoot.x }!!.config[SemanticsProperties.TestTag].removePrefix("series-card-")
    }

    /** DEB-10666 — Right along the row until focus is on the card that ends furthest right on screen; returns its id. */
    private fun walkRightToLastCardOnScreen(): String {
        repeat(13) {
            val last = lastCardOnScreen()
            val focused = rule.onNode(isFocused() and hasAnyAncestor(hasTestTag(SeriesDetailTags.card(last))), useUnmergedTree = true)
            if (runCatching { focused.assertExists() }.isSuccess) return last
            press(Key.DirectionRight)
        }
        error("never reached the last card on screen")
    }

    private fun withRails(d: SeriesDetail, genres: List<String> = emptyList()) = d.copy(
        cast = (1..8).map { dev.jellystructure.shared.tv.Person(id = "p$it", name = "Person $it", role = null, imageUrl = null) },
        related = (1..8).map { MediaCard(id = "rel$it", title = "Related $it", year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null) },
        genres = genres,
    )

    // ── FR-15, path 1 — the tabs ───────────────────────────────────────────────────────────────────

    @Test fun `FR-15 FR-23 — primary, Down to the open tab, Right opens Details, Down to the first genre, Up to Details, Up to the primary`() {
        val d = withRails(series(2, 6, shuffle = false), genres = listOf("Drama", "Mystery"))
        render(d, watched(d, upToSeason = 0))
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
        press(Key.DirectionDown)
        tab(TitleTab.EPISODES).assertIsFocused()
        rights(1)                                                                              // FR-23: Episodes · Details · Cast & Crew · More Like This
        tab(TitleTab.DETAILS).assertIsFocused()
        rule.onNodeWithTag(TitleTabsTags.DETAILS, useUnmergedTree = true).assertExists()   // the tab that has focus is open
        rule.onNodeWithTag(SeriesDetailTags.RAIL, useUnmergedTree = true).assertDoesNotExist()   // only the open tab's content is drawn
        press(Key.DirectionDown)
        focusedWithText("Drama").assertExists()
        press(Key.DirectionUp)
        tab(TitleTab.DETAILS).assertIsFocused()
        press(Key.DirectionUp)
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
        press(Key.DirectionDown)                                                               // Down from a button is the OPEN tab, never the first
        tab(TitleTab.DETAILS).assertIsFocused()
    }

    @Test fun `FR-6 FR-23 — Left from the first tab does nothing, Right ends on More Like This, and Left walks back opening each tab`() {
        val d = withRails(series(2, 6, shuffle = false))   // no genres, so no Details tab: Episodes · Cast & Crew · More Like This
        render(d, watched(d, upToSeason = 0))
        press(Key.DirectionDown)
        tab(TitleTab.EPISODES).assertIsFocused()
        press(Key.DirectionLeft)
        tab(TitleTab.EPISODES).assertIsFocused()
        rights(1)
        tab(TitleTab.CAST).assertIsFocused()
        rights(1)
        tab(TitleTab.RELATED).assertIsFocused()
        rule.onNodeWithTag(SeriesDetailTags.RAIL, useUnmergedTree = true).assertDoesNotExist()
        press(Key.DirectionRight)                                                              // the last tab: nothing
        tab(TitleTab.RELATED).assertIsFocused()
        press(Key.DirectionLeft)
        tab(TitleTab.CAST).assertIsFocused()
        press(Key.DirectionLeft)
        tab(TitleTab.EPISODES).assertIsFocused()
        rule.onNodeWithTag(SeriesDetailTags.RAIL, useUnmergedTree = true).assertExists()
    }

    // ── FR-15, path 2 — the season list ────────────────────────────────────────────────────────────

    @Test fun `FR-27 — the first tab reads Season 2, OK opens the list on Season 2, Up and OK choose Season 1, the tab reads Season 1 and the row walks back up`() {
        val d = series(2, 6, shuffle = false)
        render(d, watched(d, upToSeason = 1))   // Season 1 watched: Season 2 is the shown one
        press(Key.DirectionDown)
        tab(TitleTab.EPISODES).assertIsFocused()
        rule.onNodeWithText("Season 2", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag(SeriesDetailTags.RAIL, useUnmergedTree = true).assertExists()   // the tab is the Episodes tab: the row is under it
        press(Key.Enter)
        rule.onNodeWithTag(TitleTabsTags.seasonRow(1), useUnmergedTree = true).assertIsFocused()   // on the shown season
        press(Key.DirectionUp)
        rule.onNodeWithTag(TitleTabsTags.seasonRow(0), useUnmergedTree = true).assertIsFocused()
        press(Key.Enter)
        tab(TitleTab.EPISODES).assertIsFocused()
        rule.onNodeWithTag(TitleTabsTags.SEASON_LIST, useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("Season 1", useUnmergedTree = true).assertExists()                       // the tab now reads Season 1
        rule.onNodeWithText("Season 2", useUnmergedTree = true).assertDoesNotExist()
        press(Key.DirectionDown)
        focusedInside(SeriesDetailTags.card("s1e1"))
        press(Key.DirectionDown)
        toggle("s1e1").assertIsFocused()
        press(Key.DirectionUp)
        focusedInside(SeriesDetailTags.card("s1e1"))
        press(Key.DirectionUp)
        tab(TitleTab.EPISODES).assertIsFocused()
        press(Key.DirectionUp)
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
    }

    @Test fun `FR-27 FR-8 — Back closes the list without a change and focus stays on the tab`() {
        val d = series(2, 6, shuffle = false)
        render(d, watched(d, upToSeason = 1))
        press(Key.DirectionDown); press(Key.Enter)
        rule.onNodeWithTag(TitleTabsTags.SEASON_LIST, useUnmergedTree = true).assertExists()
        press(Key.DirectionUp)
        press(Key.Back)
        rule.onNodeWithTag(TitleTabsTags.SEASON_LIST, useUnmergedTree = true).assertDoesNotExist()
        tab(TitleTab.EPISODES).assertIsFocused()
        rule.onNodeWithText("Season 2", useUnmergedTree = true).assertExists()   // unchanged
    }

    @Test fun `FR-27 — a series of one season keeps Episodes and OK on it opens no list`() {
        val d = series(1, 6, shuffle = false)
        render(d, watched(d, upToSeason = 0))
        press(Key.DirectionDown)
        tab(TitleTab.EPISODES).assertIsFocused()
        rule.onNodeWithText("Episodes", useUnmergedTree = true).assertExists()
        press(Key.Enter)
        rule.onNodeWithTag(TitleTabsTags.SEASON_LIST, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun `FR-27 — the season tab speaks its a11y line, selected when open, and the season line is not drawn`() {
        val d = series(2, 14, shuffle = true)
        render(d, watched(d, upToSeason = 1))
        val node = tab(TitleTab.EPISODES).fetchSemanticsNode()
        assertEquals(listOf("Season 2, episodes, opens a list of seasons"), node.config[SemanticsProperties.ContentDescription])
        tab(TitleTab.EPISODES).assertIsSelected()
        rule.onAllNodesWithText("of 14 watched", substring = true, useUnmergedTree = true).assertCountEquals(0)   // FR-28: the count is on the list's row
        press(Key.DirectionDown); press(Key.Enter)
        rule.onNodeWithText("14 of 14 watched", useUnmergedTree = true).assertExists()   // Season 1, all watched, on its row in the list
    }

    // ── DEB-10678 — the bar's entry is the section the page was opened from ────────────────────────

    @Test fun `DEB-10678 — a page opened from Series, Up from Play lands on the Series tab, Left walks to Movies`() {
        val d = series(1, 6, shuffle = false)
        render(d, watched(d, upToSeason = 0), section = 2)
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
        press(Key.DirectionUp)
        rule.onNodeWithTag(dev.jellystructure.ravilo.ui.components.appBarTabTag(2), useUnmergedTree = true).assertIsFocused()
        press(Key.DirectionLeft)
        rule.onNodeWithTag(dev.jellystructure.ravilo.ui.components.appBarTabTag(1), useUnmergedTree = true).assertIsFocused()
    }

    @Test fun `DEB-10678 — a page with no section below it still lands Up on the first tab`() {
        val d = series(1, 6, shuffle = false)
        render(d, watched(d, upToSeason = 0))
        press(Key.DirectionUp)
        rule.onNodeWithTag(dev.jellystructure.ravilo.ui.components.appBarTabTag(0), useUnmergedTree = true).assertIsFocused()
    }

    // ── FR-15, paths 3 and 4 — one season ──────────────────────────────────────────────────────────

    @Test fun `FR-28 FR-15 — a one-season series of 6 has no season tab or Shuffle, Down, Down reaches the UP NEXT card, Up the Episodes tab`() {
        val d = series(1, 6, shuffle = false)
        render(d, watched(d, upToSeason = 0))
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
        shuffle().assertDoesNotExist()
        press(Key.DirectionRight)
        rule.onNodeWithTag(TitleTabsTags.MORE, useUnmergedTree = true).assertIsFocused()   // FR-28, FR-30: no Shuffle in the row, and More where My List was
        press(Key.DirectionLeft)
        press(Key.DirectionDown)
        tab(TitleTab.EPISODES).assertIsFocused()
        press(Key.DirectionDown)
        focusedInside(SeriesDetailTags.card("s1e1"))
        press(Key.DirectionDown)
        toggle("s1e1").assertIsFocused()
        press(Key.DirectionUp)
        focusedInside(SeriesDetailTags.card("s1e1"))
        press(Key.DirectionUp)
        tab(TitleTab.EPISODES).assertIsFocused()
        press(Key.DirectionUp)
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
    }

    @Test fun `FR-28 — a one-season series of 13, Right from the primary is Shuffle, Down is Episodes, Down enters the row, Up from the last card on screen is Episodes`() {
        val d = series(1, 13, shuffle = true)
        render(d, watched(d, upToSeason = 0))
        press(Key.DirectionRight)
        shuffle().assertIsFocused()
        press(Key.DirectionDown)
        tab(TitleTab.EPISODES).assertIsFocused()
        press(Key.DirectionDown)
        focusedInside(SeriesDetailTags.card("s1e1"))
        val last = walkRightToLastCardOnScreen()
        kotlin.test.assertNotEquals("s1e1", last)
        press(Key.DirectionUp)
        tab(TitleTab.EPISODES).assertIsFocused()   // Up from any card is the tab, never a jump across it to Shuffle
        press(Key.DirectionUp)
        shuffle().assertIsFocused()                // the button last left
    }

    /** DEB-10671 — the bounds of the focused episode card in the window: left and right edge, and the window's width. */
    private fun focusedCardBounds(): Triple<Float, Float, Int> {
        val width = rule.onRoot().fetchSemanticsNode().size.width
        val n = rule.onAllNodes(SemanticsMatcher("the focused episode card") { node ->
            node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("series-card-") == true
        }, useUnmergedTree = true).fetchSemanticsNodes().first { node ->
            rule.onNode(isFocused() and hasAnyAncestor(hasTestTag(node.config[SemanticsProperties.TestTag])), useUnmergedTree = true)
                .let { runCatching { it.assertExists() }.isSuccess }
        }
        return Triple(n.positionInRoot.x, n.positionInRoot.x + n.size.width, width)
    }

    @Test fun `DEB-10671 FR-11 — Right and Left along the episode row keep the focused card between the two gutters`() {
        val d = series(1, 13, shuffle = true)
        render(d, watched(d, upToSeason = 0))
        press(Key.DirectionDown); press(Key.DirectionDown)
        focusedInside(SeriesDetailTags.card("s1e1"))
        val gutter = 48f   // raviloHPad, 1 px per dp in this configuration
        fun assertBetweenGutters(step: String) {
            val (left, right, width) = focusedCardBounds()
            assertTrue(left >= gutter - 0.5f, "$step: the focused card starts at $left, inside the start gutter")
            assertTrue(right <= width - gutter + 0.5f, "$step: the focused card ends at $right of $width, inside the end gutter")
        }
        repeat(12) { i -> press(Key.DirectionRight); assertBetweenGutters("Right ${i + 1}") }
        repeat(12) { i -> press(Key.DirectionLeft); assertBetweenGutters("Left ${i + 1}") }
    }

    // ── FR-15, path 5 — 14 seasons ─────────────────────────────────────────────────────────────────

    @Test fun `FR-15 — 14 seasons with the 14th shown, the list opens with Season 14 focused and on screen`() {
        val d = series(14, 2, shuffle = true)
        render(d, watched(d, upToSeason = 13))
        press(Key.DirectionDown)
        tab(TitleTab.EPISODES).assertIsFocused()
        rule.onNodeWithText("Season 14", useUnmergedTree = true).assertExists()
        press(Key.Enter)
        val row = rule.onNodeWithTag(TitleTabsTags.seasonRow(13), useUnmergedTree = true)
        row.assertIsFocused()
        val root = rule.onRoot().fetchSemanticsNode().size
        val node = row.fetchSemanticsNode()
        kotlin.test.assertTrue(node.positionInRoot.y >= 0f && node.positionInRoot.y + node.size.height <= root.height, "Season 14's row is inside the window")
        kotlin.test.assertTrue(node.positionInRoot.x >= 0f && node.positionInRoot.x + node.size.width <= root.width, "…and inside its width")
        press(Key.DirectionDown)                       // the end of the list: nothing, focus stays
        row.assertIsFocused()
    }

    @Test fun `FR-28 — 14 seasons, Right from the primary reaches Shuffle fully inside the window (TV), and the row is Resume, Shuffle, More`() {
        val d = series(14, 2, shuffle = true)
        render(d, watched(d, upToSeason = 0))
        press(Key.DirectionRight)
        shuffle().assertIsFocused()
        val root = rule.onRoot().fetchSemanticsNode().size.width
        val node = shuffle().fetchSemanticsNode()
        kotlin.test.assertTrue(node.positionInRoot.x + node.size.width <= root, "Shuffle ends inside the window")
        press(Key.DirectionRight)
        rule.onNodeWithTag(TitleTabsTags.MORE, useUnmergedTree = true).assertIsFocused()
        rule.onNodeWithTag(TitleTabsTags.MY_LIST, useUnmergedTree = true).assertDoesNotExist()
    }

    // ── R138 / R232 / R201 — the overlay landing late, and the last season ─────────────────────────

    /** FR-28's first path: 2 seasons, 14 episodes, resuming S02E03 (the overlay lands a frame late, R232). */
    private fun resumingS02E03(d: SeriesDetail) = watched(d, upToSeason = 1) +
        ("s2e1" to CardPlayState(played = true, playedPct = 1f)) + ("s2e2" to CardPlayState(played = true, playedPct = 1f)) +
        ("s2e3" to CardPlayState(playedPct = 0.47f, resumeMs = 1_692_000L)) + ("series" to CardPlayState(continueEpisodeId = "s2e3"))

    @Test fun `FR-28 — 2 seasons of 14, resuming S02E03 — primary, Right, Shuffle, Down, Season 2, Up, Shuffle, Left, primary, Down, Season 2, Down, the UP NEXT card, Down, its toggle, Up, the card, Up, Season 2, Up, primary`() {
        val d = series(2, 14, shuffle = true)
        render(d, resumingS02E03(d), overlayLate = true)
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
        press(Key.DirectionRight)
        shuffle().assertIsFocused()
        press(Key.DirectionDown)
        tab(TitleTab.EPISODES).assertIsFocused()
        rule.onNodeWithText("Season 2", useUnmergedTree = true).assertExists()
        press(Key.DirectionUp)
        shuffle().assertIsFocused()
        press(Key.DirectionLeft)
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
        press(Key.DirectionDown)
        tab(TitleTab.EPISODES).assertIsFocused()
        press(Key.DirectionDown)
        focusedInside(SeriesDetailTags.card("s2e3"))   // UP NEXT
        press(Key.DirectionDown)
        toggle("s2e3").assertIsFocused()
        press(Key.DirectionUp)
        focusedInside(SeriesDetailTags.card("s2e3"))
        press(Key.DirectionUp)
        tab(TitleTab.EPISODES).assertIsFocused()
        press(Key.DirectionUp)
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
    }

    @Test fun `FR-28 — the presses from the primary, Shuffle 1, the UP NEXT card 2, the season list open 2, and the card back to the primary 2`() {
        val d = withRails(series(2, 14, shuffle = true), genres = listOf("Drama"))
        render(d, resumingS02E03(d))
        press(Key.DirectionRight)                                                                  // 1
        shuffle().assertIsFocused()
        press(Key.DirectionLeft)
        press(Key.DirectionDown); press(Key.DirectionDown)                                         // 2
        focusedInside(SeriesDetailTags.card("s2e3"))
        press(Key.DirectionUp); press(Key.DirectionUp)                                             // 2
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
        press(Key.DirectionDown); press(Key.Enter)                                                 // 2
        rule.onNodeWithTag(TitleTabsTags.seasonRow(1), useUnmergedTree = true).assertIsFocused()
        press(Key.Back)
        press(Key.DirectionUp)
        press(Key.DirectionDown); press(Key.DirectionRight)                                        // Details: 2 (unchanged)
        tab(TitleTab.DETAILS).assertIsFocused()
    }

    @Test fun `11 seasons, active season 11 — Down focuses the first tab on the first press and it reads Season 11`() {
        val d = series(11, 4, shuffle = true)
        render(d, watched(d, upToSeason = 10))
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
        press(Key.DirectionDown)
        tab(TitleTab.EPISODES).assertIsFocused()
        rule.onNodeWithText("Season 11", useUnmergedTree = true).assertExists()
    }

    // ── a finished series ──────────────────────────────────────────────────────────────────────────

    @Test fun `a finished 3 x 13 series opens on Season 1, Play reads Start over, and the status line says it once`() {
        val d = series(3, 13, shuffle = true)
        render(d, watched(d, upToSeason = 3))
        rule.onNodeWithText("Start over · S01E01").assertExists()
        rule.onNodeWithText("All 39 episodes watched").assertExists()
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
        press(Key.DirectionDown)
        tab(TitleTab.EPISODES).assertIsFocused()
        rule.onNodeWithText("Season 1", useUnmergedTree = true).assertExists()
    }

    /** R375 (FR-R375-5) — a finished series being re-watched: the server names S03E10, so the page resumes it. */
    @Test fun `R375 — a finished series with a named episode opens on Season 3 and Resume plays it without start_over`() {
        val d = series(3, 13, shuffle = true)
        val overlay = watched(d, upToSeason = 3) + ("series" to CardPlayState(continueEpisodeId = "s3e10"))
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        var played: EpisodePlayContext? = null
        rule.setContent {
            SeriesDetailLoaded(
                wireDetail = d, overlay = overlay, onBack = {}, onPlay = { played = it }, onMarkEpisode = { _, _ -> },
                onMarkFavorite = {}, onRelatedSelect = {}, onCastSelect = null, onGenreSelect = null,
                displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null,
            )
        }
        rule.waitForIdle()
        rule.onNodeWithText("Resume · S03E10").assertExists()
        rule.onNodeWithText("All 39 episodes watched").assertExists()   // the finished line stays
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
        press(Key.DirectionDown)
        tab(TitleTab.EPISODES).assertIsFocused()
        rule.onNodeWithText("Season 3", useUnmergedTree = true).assertExists()
        press(Key.DirectionUp)
        press(Key.Enter)
        val ctx = played ?: error("OK did not play")
        org.junit.Assert.assertEquals("s3e10", ctx.episodeId)
        org.junit.Assert.assertFalse("no start_over: the series is not cleared", ctx.startOver)
    }

    @Test fun `an older server that cannot clear reads Play on a finished series and draws no Shuffle`() {
        val d = series(3, 13, shuffle = false, startOver = false)
        render(d, watched(d, upToSeason = 3))
        rule.onNodeWithText("Play · S01E01").assertExists()
        press(Key.DirectionDown)
        tab(TitleTab.EPISODES).assertIsFocused()
        shuffle().assertDoesNotExist()
    }

    // ── the hero (FR-1, FR-2, FR-4) ────────────────────────────────────────────────────────────────

    @Test fun `FR-4 — a series in progress reads Resume with the code and the minutes left, rounded up`() {
        // S02E03, 60 min, 47 % played: 60 × 0.53 = 31.8 → 32 min left.
        val base = series(2, 6, shuffle = false)
        val d = base.copy(seasons = base.seasons.map { s -> s.copy(episodes = s.episodes.map { e -> e.copy(runtime = 60) }) })
        val overlay = watched(d, upToSeason = 1) +
            ("s2e1" to CardPlayState(played = true, playedPct = 1f)) + ("s2e2" to CardPlayState(played = true, playedPct = 1f)) +
            ("s2e3" to CardPlayState(playedPct = 0.47f, resumeMs = 1_692_000L)) + ("series" to CardPlayState(continueEpisodeId = "s2e3"))
        render(d, overlay)
        rule.onNodeWithText("Resume · S02E03 · 32 min left").assertExists()
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
    }

    @Test fun `FR-1 FR-2 — the hero names the seasons, shows no genre and no watched count, and the synopsis is not a stop (the flags line is FR-22's, drawn in TitleHeroFlagsLineTest)`() {
        val d = withRails(series(2, 6, shuffle = false), genres = listOf("Drama")).copy(synopsis = "A stand-in synopsis about a lighthouse keeper.")
        render(d, watched(d, upToSeason = 0))
        rule.onAllNodesWithTag(TitleTabsTags.FLAGS, useUnmergedTree = true).assertCountEquals(0)   // a title with no language has no flags line (FR-22)
        rule.onNodeWithText("2 seasons").assertExists()
        rule.onAllNodesWithText("Drama", useUnmergedTree = true).assertCountEquals(0)                    // the genre is in Details
        rule.onAllNodesWithText("episodes watched", substring = true, useUnmergedTree = true).assertCountEquals(0)
        rule.onNodeWithText("A stand-in synopsis", substring = true, useUnmergedTree = true).assertExists()
        press(Key.DirectionUp)                                                                           // not the synopsis: nothing here is focusable above
        rule.onNode(isFocused() and androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasText("lighthouse", substring = true)), useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun `FR-5 — a tab with nothing in it is not drawn, Episodes always is`() {
        val bare = series(1, 3, shuffle = false)
        render(bare, watched(bare, upToSeason = 0))
        tab(TitleTab.EPISODES).assertExists()
        tab(TitleTab.RELATED).assertDoesNotExist()
        tab(TitleTab.CAST).assertDoesNotExist()
        tab(TitleTab.DETAILS).assertDoesNotExist()
    }

    @Test fun `FR-11 — the hero folds while focus is on a tab, the band names the title and is read only then, and unfolds on a button`() {
        val d = withRails(series(2, 6, shuffle = false))
        render(d, watched(d, upToSeason = 0))
        rule.onAllNodesWithText("2 seasons").assertCountEquals(1)     // the hero's meta line; the band is not read while it is not drawn
        val atRest = rule.onNodeWithTag(SeriesDetailTags.PLAY).fetchSemanticsNode().positionInRoot.y
        press(Key.DirectionDown)
        tab(TitleTab.EPISODES).assertIsFocused()
        rule.onAllNodesWithText("2 seasons").assertCountEquals(2)     // folded: the band is drawn and read
        kotlin.test.assertTrue(rule.onNodeWithTag(SeriesDetailTags.PLAY).fetchSemanticsNode().positionInRoot.y < 0f, "the hero is above the screen")
        press(Key.DirectionUp)
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
        rule.onAllNodesWithText("2 seasons").assertCountEquals(1)
        kotlin.test.assertEquals(atRest, rule.onNodeWithTag(SeriesDetailTags.PLAY).fetchSemanticsNode().positionInRoot.y, 1f, "unfolded: the hero is where it was")
    }

    // ── R350 — the return from the player ──────────────────────────────────────────────────────────

    /** The page as the app shows it: gone while the player is on top, rebuilt from scratch on Back (only the top
     *  of the stack is composed), with the store's [SeriesReturnTarget] surviving in between. */
    private fun renderLeavingForThePlayer(detail: SeriesDetail, overlay: Map<String, CardPlayState>, target: SeriesReturnTarget, desktop: Boolean = false): () -> Unit {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        var shown by mutableStateOf(true)
        rule.setContent {
            Platform(desktop) { if (shown) SeriesDetailLoaded(
                wireDetail = detail, overlay = overlay, onBack = {}, onPlay = { shown = false }, onMarkEpisode = { _, _ -> },
                onMarkFavorite = {}, onRelatedSelect = {}, onCastSelect = null, onGenreSelect = null,
                displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null,
                onShuffle = { shown = false }, returnTarget = target,
            ) }
        }
        rule.waitForIdle()
        return { shown = true; rule.waitForIdle() }
    }

    @Test fun `R350-2 — Shuffle, the player, Back lands on Shuffle again, on the Episodes tab`() {
        val d = series(3, 13, shuffle = true)
        val back = renderLeavingForThePlayer(d, watched(d, upToSeason = 0), SeriesReturnTarget())
        press(Key.DirectionRight)
        shuffle().assertIsFocused()
        press(Key.Enter)
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertDoesNotExist()   // the player is on top
        back()
        shuffle().assertIsFocused()
        tab(TitleTab.EPISODES).assertIsSelected()                        // on the Episodes tab
        press(Key.DirectionLeft)
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
    }

    @Test fun `R350-2 — an episode card in Season 2, the player, Back lands on that card, on Season 2, on Episodes`() {
        val d = series(3, 6, shuffle = false)
        val back = renderLeavingForThePlayer(d, watched(d, upToSeason = 0), SeriesReturnTarget())
        press(Key.DirectionDown)
        tab(TitleTab.EPISODES).assertIsFocused()
        press(Key.Enter)
        press(Key.DirectionDown)       // the list opened on Season 1
        press(Key.Enter)               // open Season 2
        tab(TitleTab.EPISODES).assertIsFocused()
        press(Key.DirectionDown)
        focusedInside(SeriesDetailTags.card("s2e1"))
        press(Key.DirectionRight)
        focusedInside(SeriesDetailTags.card("s2e2"))
        press(Key.Enter)
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertDoesNotExist()
        back()
        focusedInside(SeriesDetailTags.card("s2e2"))
        rule.onNodeWithText("Season 2", useUnmergedTree = true).assertExists()
        press(Key.DirectionUp)
        tab(TitleTab.EPISODES).assertIsFocused()
    }

    @Test fun `R350-2 — Play, the player, Back lands on Play`() {
        val d = series(3, 6, shuffle = true)
        val back = renderLeavingForThePlayer(d, watched(d, upToSeason = 0), SeriesReturnTarget())
        press(Key.Enter)
        back()
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
    }

    // DEB-10240 (FR-6, FR-9; acceptance 1 and 9) — a series in Continue Watching has a More button, and More must not take the page's
    // opening focus from Play, or from the card the player was left from.
    @Test fun `DEB-10240 — a series in Continue Watching opens on Play, not on More`() {
        val d = series(2, 6, shuffle = false)
        val overlay = watched(d, upToSeason = 0) + ("series" to CardPlayState(inContinue = true, continueEpisodeId = "s2e1"))
        render(d, overlay)
        rule.onNodeWithTag(TitleTabsTags.MORE, useUnmergedTree = true).assertExists()
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
    }

    // DEB-11497 (FR-30) — My List is More's first row; More is on every page.
    @Test fun `FR-30 — More opens on + My List with the Continue Watching item under it, and Back lands on More`() {
        val d = series(2, 6, shuffle = false)
        val overlay = watched(d, upToSeason = 0) + ("series" to CardPlayState(inContinue = true, continueEpisodeId = "s2e1"))
        render(d, overlay)
        press(Key.DirectionRight)
        rule.onNodeWithTag(TitleTabsTags.MORE, useUnmergedTree = true).assertIsFocused()
        press(Key.Enter)
        rule.onNodeWithTag(TitleTabsTags.MORE_MY_LIST, useUnmergedTree = true).assertIsFocused()
        rule.onNodeWithText("+ My List", useUnmergedTree = true).assertExists()
        press(Key.DirectionDown)
        rule.onNodeWithTag(TitleTabsTags.MORE_CONTINUE, useUnmergedTree = true).assertIsFocused()
        press(Key.Back)
        rule.onNodeWithTag(TitleTabsTags.MORE, useUnmergedTree = true).assertIsFocused()
    }

    @Test fun `FR-30 — a series with no Continue Watching item still has More, and it holds only My List`() {
        val d = series(2, 6, shuffle = false)
        render(d, watched(d, upToSeason = 0))
        press(Key.DirectionRight)
        rule.onNodeWithTag(TitleTabsTags.MORE, useUnmergedTree = true).assertIsFocused()
        press(Key.Enter)
        rule.onNodeWithTag(TitleTabsTags.MORE_MY_LIST, useUnmergedTree = true).assertIsFocused()
        rule.onNodeWithTag(TitleTabsTags.MORE_CONTINUE, useUnmergedTree = true).assertDoesNotExist()
        press(Key.DirectionDown)
        rule.onNodeWithTag(TitleTabsTags.MORE_MY_LIST, useUnmergedTree = true).assertIsFocused()
    }

    @Test fun `FR-30 — a series with nothing to play opens with focus on More`() {
        val d = series(0, 0, shuffle = false)
        render(d, mapOf("series" to CardPlayState()))
        rule.onNodeWithTag(TitleTabsTags.MORE, useUnmergedTree = true).assertIsFocused()
    }

    @Test fun `DEB-10240 — a series in Continue Watching, an episode of Season 1, the player, Back lands on that card and not on More`() {
        val d = series(2, 6, shuffle = false)
        val overlay = mapOf("series" to CardPlayState(inContinue = true, continueEpisodeId = "s2e1"))
        val back = renderLeavingForThePlayer(d, overlay, SeriesReturnTarget())
        press(Key.DirectionDown)
        tab(TitleTab.EPISODES).assertIsFocused()
        press(Key.Enter)
        press(Key.DirectionUp)         // the list opened on Season 2
        press(Key.Enter)               // choose Season 1
        press(Key.DirectionDown)
        focusedInside(SeriesDetailTags.card("s1e1"))
        press(Key.Enter)
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertDoesNotExist()
        back()
        focusedInside(SeriesDetailTags.card("s1e1"))
    }

    @Test fun `R350-3 — Resume names an episode in Season 3 — the page opens there, the control says so, and Down enters on that card`() {
        val d = series(3, 13, shuffle = true)
        val overlay = watched(d, upToSeason = 0) + ("series" to CardPlayState(continueEpisodeId = "s3e10")) +
            ("s3e9" to CardPlayState(played = true, playedPct = 1f))
        render(d, overlay)
        rule.onNodeWithText("Resume · S03E10").assertExists()
        press(Key.DirectionDown)
        tab(TitleTab.EPISODES).assertIsFocused()
        rule.onNodeWithText("Season 3", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag(SeriesDetailTags.card("s3e10"), useUnmergedTree = true).assertExists()   // the row opened on it
        press(Key.DirectionDown)
        focusedInside(SeriesDetailTags.card("s3e10"))
    }

    @Test fun `R365 FR-3 — Down after choosing a season lands on the card the row opened on`() {
        val d = series(3, 6, shuffle = false)
        val overlay = mapOf(
            "s2e1" to CardPlayState(played = true, playedPct = 1f),
            "s2e2" to CardPlayState(played = true, playedPct = 1f),
            d.card.id to CardPlayState(),
        )
        render(d, overlay)
        press(Key.DirectionDown)
        tab(TitleTab.EPISODES).assertIsFocused()
        press(Key.Enter)
        press(Key.DirectionDown)                // Season 2 in the list
        press(Key.Enter)
        tab(TitleTab.EPISODES).assertIsFocused()
        press(Key.DirectionDown)
        focusedInside(SeriesDetailTags.card("s2e3"))   // the first unwatched, not the card under the control
    }

    @Test fun `R365 FR-9 — an episode the player moved on to is where Back lands, on its season`() {
        val d = series(3, 6, shuffle = false)
        val target = SeriesReturnTarget().apply { remember(SeriesReturnFocus.EpisodeId("s2e5")) }
        renderLeavingForThePlayer(d, watched(d, upToSeason = 0), target)
        focusedInside(SeriesDetailTags.card("s2e5"))
        rule.onNodeWithText("Season 2", useUnmergedTree = true).assertExists()
    }

    // ── a computer: the page, its keys, and the keyboard's ring ────────────────────────────────────

    @Test fun `desktop — Right, Down, Down, Up, Up, Left, Down walk the buttons, the tab and the row`() {
        val d = series(3, 13, shuffle = true)
        render(d, watched(d, upToSeason = 0), desktop = true)
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
        press(Key.DirectionRight)
        shuffle().assertIsFocused()
        press(Key.DirectionDown)
        tab(TitleTab.EPISODES).assertIsFocused()
        press(Key.DirectionDown)
        focusedInside(SeriesDetailTags.RAIL)
        press(Key.DirectionUp)
        tab(TitleTab.EPISODES).assertIsFocused()
        press(Key.DirectionUp)
        shuffle().assertIsFocused()
        press(Key.DirectionLeft)
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
        press(Key.DirectionDown)
        tab(TitleTab.EPISODES).assertIsFocused()
    }

    @Test fun `desktop — Mark watched answers Up, Right and Down`() {
        val d = series(2, 6, shuffle = false)
        render(d, watched(d, upToSeason = 0), desktop = true)
        press(Key.DirectionDown)                              // the tab
        press(Key.DirectionDown)                              // the rail
        focusedInside(SeriesDetailTags.card("s1e1"))
        press(Key.DirectionDown)
        toggle("s1e1").assertIsFocused()
        press(Key.DirectionRight)
        toggle("s1e2").assertIsFocused()
        press(Key.DirectionUp)
        focusedInside(SeriesDetailTags.card("s1e2"))
        press(Key.DirectionDown)
        toggle("s1e2").assertIsFocused()
        press(Key.DirectionDown)                              // nothing below on this fixture: it stays, never lost
        toggle("s1e2").assertIsFocused()
    }

    @Test fun `desktop — an episode card, the player, Back lands on that card`() {
        val d = series(3, 6, shuffle = true)
        val back = renderLeavingForThePlayer(d, watched(d, upToSeason = 0), SeriesReturnTarget(), desktop = true)
        press(Key.DirectionDown); press(Key.DirectionDown)
        focusedInside(SeriesDetailTags.card("s1e1"))
        press(Key.DirectionRight); press(Key.DirectionRight)
        focusedInside(SeriesDetailTags.card("s1e3"))
        press(Key.Enter)
        back()
        focusedInside(SeriesDetailTags.card("s1e3"))
    }

    @Test fun `FR-13 — on a computer a click opens a tab, hovering one does not, and the hero does not fold`() {
        val d = withRails(series(2, 6, shuffle = false))
        render(d, watched(d, upToSeason = 0), desktop = true)
        rule.onNodeWithTag(SeriesDetailTags.RAIL, useUnmergedTree = true).assertExists()
        rule.onNodeWithTag(TitleTabsTags.tab(TitleTab.CAST), useUnmergedTree = true).performMouseInput { moveTo(center) }
        rule.waitForIdle()
        rule.onNodeWithTag(SeriesDetailTags.RAIL, useUnmergedTree = true).assertExists()   // hover: still Episodes
        rule.onNodeWithTag(TitleTabsTags.tab(TitleTab.CAST), useUnmergedTree = true).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SeriesDetailTags.RAIL, useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("Person 2", useUnmergedTree = true).assertExists()             // Cast & Crew is open
    }

    // ── R350 (FR-R350-17) — the Mac's ring after Back ──────────────────────────────────────────────

    /** Whether the focused control under [tag] draws its ring (the button says so in its semantics). */
    private fun ringShown(tag: String): Boolean =
        rule.onAllNodes(hasAnyAncestor(hasTestTag(tag)) and SemanticsMatcher.keyIsDefined(dev.jellystructure.ravilo.ui.focus.FocusRingShown), useUnmergedTree = true)
            .fetchSemanticsNodes().any { it.config.getOrNull(dev.jellystructure.ravilo.ui.focus.FocusRingShown) == true }

    /** A pointer event at [at] with the pointer kept where it is: what Compose Desktop sends by itself when the layout
     *  under a resting pointer changes (`SyntheticEventSender`). */
    private fun pointerAt(at: androidx.compose.ui.geometry.Offset) {
        rule.onRoot().performMouseInput { moveTo(at) }
        rule.waitForIdle()
    }

    @Test fun `desktop — keyboard to Resume, Enter, Esc — Resume is focused again and draws its ring`() {
        val d = series(3, 6, shuffle = true)
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val mode = dev.jellystructure.ravilo.ui.focus.KeyboardMode()
        var shown by mutableStateOf(true)
        rule.setContent {
            // The app root on a computer: the keyboard mode decides whether focus is drawn (R337).
            androidx.compose.runtime.CompositionLocalProvider(
                dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily provides dev.jellystructure.ravilo.ui.theme.LayoutFamily.DESKTOP,
                dev.jellystructure.ravilo.ui.focus.LocalFocusVisible provides mode.on,
            ) {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.fillMaxSize().keyboardMode(mode).arrowKeysMoveFocus(true),
                ) {
                    if (shown) SeriesDetailLoaded(
                        wireDetail = d, overlay = watched(d, upToSeason = 0), onBack = {}, onPlay = { shown = false }, onMarkEpisode = { _, _ -> },
                        onMarkFavorite = {}, onRelatedSelect = {}, onCastSelect = null, onGenreSelect = null,
                        displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null,
                        onShuffle = { shown = false }, returnTarget = SeriesReturnTarget(),
                    )
                }
            }
        }
        rule.waitForIdle()
        val resting = androidx.compose.ui.geometry.Offset(40f, 40f)
        pointerAt(resting)                                   // the pointer is in the window and stays there
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
        kotlin.test.assertFalse(ringShown(SeriesDetailTags.PLAY), "no key yet: no ring")
        press(Key.DirectionDown); press(Key.DirectionUp)     // the keyboard reaches Play
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
        kotlin.test.assertTrue(ringShown(SeriesDetailTags.PLAY), "the keyboard's focus is drawn")
        press(Key.Enter)                                     // the player
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertDoesNotExist()
        pointerAt(resting)                                   // the player's layout under the resting pointer
        shown = true; rule.waitForIdle()                     // Back — the page is rebuilt (the player had the Esc)
        pointerAt(resting)                                   // the page's layout under the same resting pointer
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
        kotlin.test.assertTrue(ringShown(SeriesDetailTags.PLAY), "the restored focus is drawn: the page was entered by keyboard")
        // A pointer that really moves still hands the window back to the mouse.
        pointerAt(resting + androidx.compose.ui.geometry.Offset(30f, 0f))
        kotlin.test.assertFalse(ringShown(SeriesDetailTags.PLAY), "a real move hides the ring")
        press(Key.Escape)                                    // and a key brings it back
        kotlin.test.assertTrue(ringShown(SeriesDetailTags.PLAY))
    }

    // ── the synopsis is not a stop (FR-1); R365 FR-2's case is replaced by the hero case above ──

    private fun renderSurprisePage(detail: SeriesDetail, anotherEntryFocus: Boolean, onSpent: () -> Unit = {}) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent {
            SeriesDetailLoaded(
                wireDetail = detail, overlay = mapOf(detail.card.id to CardPlayState()), onBack = {}, onPlay = {}, onMarkEpisode = { _, _ -> },
                onMarkFavorite = {}, onRelatedSelect = {}, onCastSelect = null, onGenreSelect = null,
                displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null,
                onAnother = {}, anotherEntryFocus = anotherEntryFocus, onAnotherFocused = onSpent,
            )
        }
        rule.waitForIdle()
    }

    @Test fun `DEB-4280 — the page Another one opened has focus on Another one, so the next OK rolls again, and spends the mark`() {
        var spent = 0
        renderSurprisePage(series(1, 3, shuffle = false), anotherEntryFocus = true) { spent++ }
        rule.onNodeWithTag(SeriesDetailTags.ANOTHER, useUnmergedTree = true).assertIsFocused()
        assertEquals(1, spent)
    }

    @Test fun `DEB-4280 — the page the pill opened still starts on Play`() {
        renderSurprisePage(series(1, 3, shuffle = false), anotherEntryFocus = false)
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
    }

    // ── DEB-5839 (FR-1) — a cast face or a related title, opened and come back from ───────────────

    private fun renderLeavingForTheRails(d: SeriesDetail, target: SeriesReturnTarget): () -> Unit {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        var shown by mutableStateOf(true)
        rule.setContent {
            if (shown) SeriesDetailLoaded(
                wireDetail = d, overlay = watched(d, upToSeason = 0), onBack = {}, onPlay = {}, onMarkEpisode = { _, _ -> },
                onMarkFavorite = {}, onRelatedSelect = { shown = false }, onCastSelect = { _, _ -> shown = false }, onGenreSelect = null,
                displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null, returnTarget = target,
            )
        }
        rule.waitForIdle()
        return { shown = true; rule.waitForIdle() }
    }

    @Test fun `FR-15 — coming back from a cast member's page, Cast and Crew is open and that face is focused, once`() {
        val d = withRails(series(2, 6, shuffle = false))
        val target = SeriesReturnTarget()
        val back = renderLeavingForTheRails(d, target)
        press(Key.DirectionDown); rights(1)
        tab(TitleTab.CAST).assertIsFocused()
        press(Key.DirectionDown)
        focusedWithText("Person 1").assertExists()
        press(Key.DirectionRight)
        focusedWithText("Person 2").assertExists()
        press(Key.Enter)
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertDoesNotExist()   // the browse page is on top
        back()
        focusedWithText("Person 2").assertExists()
        tab(TitleTab.CAST).assertExists()
        assertEquals(null, target.peek())   // read once: a later arrival finds nothing and focuses Play
    }

    @Test fun `DEB-5839 FR-1 — a related title opened, Back lands on that title on More Like This`() {
        val d = withRails(series(2, 6, shuffle = false))
        val back = renderLeavingForTheRails(d, SeriesReturnTarget())
        press(Key.DirectionDown); rights(2)
        tab(TitleTab.RELATED).assertIsFocused()
        press(Key.DirectionDown)
        focusedWithText("Related 1").assertExists()
        press(Key.DirectionRight)
        focusedWithText("Related 2").assertExists()
        press(Key.Enter)
        back()
        focusedWithText("Related 2").assertExists()
    }

    // ── FR-7 — the Coming card ─────────────────────────────────────────────────────────────────────

    @Test fun `FR-7 — the next episode that has not aired is a card at the end of the last season's row, and Right from the last real card does not land on it`() {
        val base = series(2, 3, shuffle = false)
        val d = base.copy(nextAiring = dev.jellystructure.shared.tv.NextAiring(season = 3, episode = 1, title = "The Return", airDate = "2027-01-03"))
        render(d, watched(d, upToSeason = 0))
        // Season 1 is shown (nothing watched); the card ends the LAST season's row, so choose Season 2.
        press(Key.DirectionDown); press(Key.Enter)
        press(Key.DirectionDown); press(Key.Enter)
        press(Key.DirectionDown)
        focusedInside(SeriesDetailTags.card("s2e1"))
        rights(2)
        focusedInside(SeriesDetailTags.card("s2e3"))
        rule.onNodeWithTag(SeriesDetailTags.RAIL, useUnmergedTree = true).performScrollToKey("coming")
        rule.waitForIdle()
        rule.onNodeWithTag(TitleTabsTags.COMING, useUnmergedTree = true).assertExists()
        press(Key.DirectionRight)
        focusedInside(SeriesDetailTags.card("s2e3"))   // it is not a stop
    }

    // DEB-10241 (FR-3) — a finished series' status line ends with the next airing's date whole. Robolectric's text metrics cannot wrap a
    // line, so what is held is the shape that keeps it whole: the date is a text of its own that does not wrap, and the episode's title
    // (the part that gives way, with an ellipsis) is another.
    @Test fun `DEB-10241 FR-3 — a finished series' status line draws the date apart from the episode's title`() {
        val base = series(2, 3, shuffle = false)
        val d = base.copy(nextAiring = dev.jellystructure.shared.tv.NextAiring(season = 3, episode = 1, title = "The Return", airDate = "2027-01-03"))
        render(d, watched(d, upToSeason = 2))
        val inStatus = hasAnyAncestor(hasTestTag(TitleTabsTags.STATUS))
        val title = rule.onNode(hasText("The Return", substring = true) and inStatus, useUnmergedTree = true).fetchSemanticsNode()
        val date = rule.onNode(hasText("Jan", substring = true) and inStatus, useUnmergedTree = true).fetchSemanticsNode()
        assertTrue(title.id != date.id, "the date and the episode's title are one text")
        val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        date.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        assertTrue(!results.single().layoutInput.softWrap, "the date may wrap")
    }

    // ── DEB-10668 (FR-9) — a Details tab taller than the screen is paged by Down and Up ───────────────

    /** Sixty genre chips: the Details tab's left column is then well over the window the TV leaves it. */
    private fun tallDetails() = withRails(series(2, 6, shuffle = false), genres = (1..60).map { "Genre $it" })

    private fun firstChipTop() = rule.onNodeWithText("Genre 1", useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y

    @Test fun `DEB-10668 FR-9 — Down from a genre chip scrolls a tall Details tab to its end and Up scrolls it back before it leaves the chip`() {
        val d = tallDetails()
        render(d, watched(d, upToSeason = 0))
        press(Key.DirectionDown); rights(1)
        tab(TitleTab.DETAILS).assertIsFocused()
        press(Key.DirectionDown)
        focusedWithText("Genre 1").assertExists()
        val top = firstChipTop()
        press(Key.DirectionDown)
        focusedWithText("Genre 1").assertExists()                 // focus stays on the chip
        assertTrue(firstChipTop() < top, "Down moved the content up")
        repeat(12) { press(Key.DirectionDown) }
        val end = firstChipTop()
        press(Key.DirectionDown)
        assertEquals(end, firstChipTop(), "at the end Down does nothing")
        focusedWithText("Genre 1").assertExists()
        var ups = 0
        while (firstChipTop() < top && ups++ < 20) press(Key.DirectionUp)   // each Up is a step back; one more would leave the chip
        assertEquals(top, firstChipTop(), "Up brought the content back to the top")
        focusedWithText("Genre 1").assertExists()
        press(Key.DirectionUp)
        tab(TitleTab.DETAILS).assertIsFocused()
    }

    @Test fun `DEB-10668 FR-9 — a Details tab that fits does not scroll, and Down from a chip does nothing`() {
        val d = withRails(series(2, 6, shuffle = false), genres = listOf("Drama")).copy(synopsis = "A stand-in synopsis about a lighthouse keeper.")
        render(d, watched(d, upToSeason = 0))
        press(Key.DirectionDown); rights(1)
        press(Key.DirectionDown)
        focusedWithText("Drama").assertExists()
        press(Key.DirectionDown)
        focusedWithText("Drama").assertExists()
    }
}
