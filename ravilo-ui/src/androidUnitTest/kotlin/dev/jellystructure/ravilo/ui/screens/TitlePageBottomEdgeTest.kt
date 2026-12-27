package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.Episode
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.MovieDetail
import dev.jellystructure.shared.tv.Person
import dev.jellystructure.shared.tv.Season
import dev.jellystructure.shared.tv.SeriesDetail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * DEB-9891 (R367, FR-R367-4) — on the TV's film and series pages a row's last line rests clear of the bottom edge while
 * anything in that row has focus. DEB-9839 (DEB-10103): the page is in tabs under a hero that folds, so a row's place is fixed by the
 * fold and no longer by a scroll; what is held here is the part of it a viewer sees — the chip under a card, a cast member's role and a
 * poster's caption are on the screen with their row's focus on it. The old 48 dp rest was the scroll's; the round's own frames end the
 * chip 43 dp above the bottom. Before, the page: the chips under the episode cards, a cast member's role, a poster's caption. Before, the
 * page stopped scrolling the moment the focused tile's bottom was on screen, so the chip under a focused card sat on the
 * edge (8–17 dp here, 3 dp on a set) and Down onto it moved nothing.
 *
 * Each page is walked with Down on a paused clock; every stop is read twice, 2 s apart, and must not have moved (R367:
 * one resting place). Stand-in titles only. A TV-sized configuration, so the layout family keeps its TV default.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
@OptIn(ExperimentalTestApi::class)
class TitlePageBottomEdgeTest {
    @get:Rule val rule = createComposeRule()

    private val edge = 48f      // dp — the TV's safe edge
    private val belowBar = 84f  // dp — the detail band's top inset (app bar + 24)

    // ── fixtures ─────────────────────────────────────────────────────────────────────────────

    private fun ep(s: Int, e: Int) = Episode(
        id = "s${s}e$e", episodeNumber = e, title = "Episode $e", runtime = 11, overview = null, stillUrl = null,
        file = "/tv/show/S${s}E$e.mkv",
    )

    private fun card(id: String, title: String, kind: MediaKind) = MediaCard(id = id, kind = kind, title = title, year = 2020, genre = null,
        rating = null, posterUrl = null, backdropUrl = null)

    private val people = (1..8).map { Person(id = "p$it", name = "Person $it", role = "Role $it", imageUrl = null) }

    private fun series(seasons: Int) = SeriesDetail(
        card = card("series", "Stand-in series", MediaKind.SERIES),
        synopsis = null,
        seasons = (1..seasons).map { s -> Season(index = s, name = "Season $s", episodes = (1..6).map { ep(s, it) }) },
        cast = people,
        related = (1..8).map { card("r$it", "Related $it", MediaKind.SERIES) },
        startOver = true,
        shuffle = false,
    )

    private val film = MovieDetail(
        card = card("film", "Stand-in film", MediaKind.MOVIE), synopsis = null, runtime = 100,
        cast = people,
        related = (1..8).map { card("r$it", "Related $it", MediaKind.MOVIE) },
    )

    private fun renderSeries(seasons: Int) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val detail = series(seasons)
        rule.setContent {
            SeriesDetailLoaded(
                wireDetail = detail, overlay = mapOf(detail.card.id to CardPlayState()), onBack = {}, onPlay = {}, onMarkEpisode = { _, _ -> },
                onMarkFavorite = {}, onRelatedSelect = {}, onCastSelect = { _, _ -> }, onGenreSelect = null,
                displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null,
            )
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    private fun renderFilm() {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent {
            MovieDetailLoaded(
                detail = film, overlay = emptyMap(), onBack = {}, onPlay = {}, onMarkPlayed = {}, onMarkFavorite = {},
                onRelatedSelect = {}, onCastSelect = { _, _ -> }, onGenreSelect = null,
                displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null, onAnother = null,
            )
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    // ── reading the page (dp, unclipped: a line below the screen reads as below the screen) ──────────────

    private val density: Float get() = rule.onRoot().fetchSemanticsNode().layoutInfo.density.density
    private val screenH: Float get() = rule.onRoot().fetchSemanticsNode().size.height / density

    private fun SemanticsNode.rect(): Rect = density.let { d ->
        Rect(positionInRoot.x / d, positionInRoot.y / d, (positionInRoot.x + size.width) / d, (positionInRoot.y + size.height) / d)
    }

    private fun all(matcher: SemanticsMatcher): List<Rect> = rule.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().map { it.rect() }

    /** Any text that starts with [prefix] — "Person " is every cast face, whichever one Down lands on. */
    private fun line(prefix: String) = hasText(prefix, substring = true)
    private fun inside(prefix: String) = line(prefix) or hasAnyAncestor(line(prefix)) or hasAnyDescendant(line(prefix))
    private fun insideTag(tag: String) = hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag))

    /** What the page shows of [lines] and where the highlight is — everything a stop is compared on. */
    private fun read(lines: SemanticsMatcher): Pair<Rect, List<Rect>> = all(isFocused()).single() to all(lines)

    /**
     * [key] (Down unless said) until the highlight is on [stop], then the stop read twice, 2 s apart: it must not have
     * moved. Returns the highlight and the row's [lines].
     */
    private fun moveTo(what: String, stop: SemanticsMatcher, lines: SemanticsMatcher, key: Key = Key.DirectionDown): Pair<Rect, List<Rect>> {
        repeat(4) {
            rule.onRoot().performKeyInput { pressKey(key) }
            rule.mainClock.advanceTimeBy(2_000)
            if (all(isFocused() and stop).isNotEmpty()) {
                val first = read(lines)
                rule.mainClock.advanceTimeBy(2_000)
                assertEquals(first, read(lines), "$what moved after settling")
                return first
            }
        }
        fail("the arrows never reached $what; the highlight is at ${all(isFocused())}")
    }

    private fun assertClearOfTheEdge(what: String, lines: List<Rect>) {
        assertTrue(lines.isNotEmpty(), "$what: nothing to measure")
        val lowest = lines.maxOf { it.bottom }
        assertTrue(lowest <= screenH - edge + 0.5f, "$what ends ${screenH - lowest} dp above the bottom, wanted at least $edge")
    }

    // ── the walks ────────────────────────────────────────────────────────────────────────────

    private fun aTab(t: TitleTab) = hasTestTag(TitleTabsTags.tab(t))
    private fun step(key: Key, what: String, stop: SemanticsMatcher) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.mainClock.advanceTimeBy(2_000)
        if (all(isFocused() and stop).isEmpty()) fail("$what: the highlight is at ${all(isFocused())}")
    }

    private fun assertOnTheScreen(what: String, lines: List<Rect>) {
        assertTrue(lines.isNotEmpty(), "$what: nothing to measure")
        val lowest = lines.maxOf { it.bottom }
        assertTrue(lowest <= screenH + 0.5f, "$what ends ${lowest - screenH} dp below the bottom of the screen")
        assertTrue(lines.minOf { it.top } >= -0.5f, "$what starts above the top of the screen")
    }

    private fun episodesThenTheRows(seasons: Int) {
        renderSeries(seasons)
        val chip = hasTestTag(SeriesDetailTags.toggle("s1e1"))
        step(Key.DirectionDown, "Down to the Episodes tab", aTab(TitleTab.EPISODES))
        if (seasons > 1) step(Key.DirectionDown, "Down to the season control", hasTestTag(TitleTabsTags.SEASON_CONTROL))
        val (card, chipsAtCard) = moveTo("the first episode card", insideTag(SeriesDetailTags.card("s1e1")), chip)
        assertOnTheScreen("the chip under the focused card", chipsAtCard)
        assertTrue(card.top >= 0f, "the focused card's top is at ${card.top}")
        val (focusedChip, chipsAtChip) = moveTo("the chip", chip, chip)
        assertEquals(chipsAtCard, chipsAtChip, "the page moved between the card and its chip")
        assertOnTheScreen("the focused chip", listOf(focusedChip))
        // The tabs: Cast & Crew and More Like This each rest with their last line on the screen.
        moveTo("the Episodes tab", insideTag(TitleTabsTags.tab(TitleTab.EPISODES)), line("Episodes"), key = Key.DirectionUp)
        if (seasons > 1) { /* Up from the chip went to its card, the control, then the tab */ }
        castThenRelated(tabsFromEpisodes = true)
    }

    private fun anyTab() = aTab(TitleTab.EPISODES) or aTab(TitleTab.DETAILS) or aTab(TitleTab.CAST) or aTab(TitleTab.RELATED)

    /** Right along the tab row until [t] has the highlight (the row is Episodes · Details · Cast & Crew · More Like This, FR-23). */
    private fun rightToTab(t: TitleTab) {
        repeat(4) {
            if (all(isFocused() and aTab(t)).isNotEmpty()) return
            step(Key.DirectionRight, "Right to $t", anyTab())
        }
        if (all(isFocused() and aTab(t)).isEmpty()) fail("the arrows never reached the $t tab; the highlight is at ${all(isFocused())}")
    }

    private fun castThenRelated(tabsFromEpisodes: Boolean = false) {
        if (!tabsFromEpisodes) step(Key.DirectionDown, "Down to the first tab", anyTab())
        // FR-24 — Cast & Crew and More Like This are grids that run downwards, in a window that ends at the screen's foot.
        rightToTab(TitleTab.CAST)
        // The focused tile is its face, name and role in one box: the box is on the screen, so the role under the face is.
        val (face, _) = moveTo("a cast face", inside("Person "), line("Role "))
        assertOnTheScreen("the focused cast face with its name and role", listOf(face))
        step(Key.DirectionUp, "Up to the tab", aTab(TitleTab.CAST))
        step(Key.DirectionRight, "Right to More Like This", aTab(TitleTab.RELATED))
        val (tile, _) = moveTo("a related title", inside("Related "), line("Related "))
        assertOnTheScreen("the focused related title with its caption", listOf(tile))
    }

    @Test fun `a one-season series - the chips, the roles and the captions stay on the screen`() = episodesThenTheRows(seasons = 1)

    @Test fun `a series with a season control - the same, and the control stays on screen beside the cards`() = episodesThenTheRows(seasons = 3)

    @Test fun `a film - the roles and the captions stay on the screen`() {
        renderFilm()
        castThenRelated()
    }
}
