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
import dev.jellystructure.shared.tv.AboutFacts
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
 * DEB-9981 (R72, requirement 3) — on the TV's film and series pages, Up from a row back to the buttons puts the page back
 * as it opened. DEB-9839 (DEB-10103): the rows are in tabs now, the hero folds while focus is below it, and Up from a row goes to its
 * tab first (FR-6) — the walks go through the tab; what they hold is unchanged: the buttons' anchor is where it was on arrival. With an About section between the hero and the cast row, the cast row rests with the hero off screen
 * altogether; the reframe measured its way to the top by the first visible item's offset, which was then About's and not
 * the hero's, so Play stayed under the top bar (on a set) or above the screen (here, at -95 dp).
 *
 * Each page is walked on a paused clock: Down to a row, Up to the buttons. The buttons' anchor — Play, or the line that
 * stands in for it on a series with no episodes — must be exactly where it was on arrival, 2 s later too, and the
 * highlight on screen under the bar. Stand-in titles only. A TV-sized configuration, so the layout family is TV.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
@OptIn(ExperimentalTestApi::class)
class TitlePageUpToTheButtonsTest {
    @get:Rule val rule = createComposeRule()

    private val belowBar = 84f  // dp — the detail band's top inset (app bar + 24)

    // ── fixtures ─────────────────────────────────────────────────────────────────────────────

    private fun card(id: String, title: String, kind: MediaKind) = MediaCard(id = id, kind = kind, title = title, year = 2020, genre = null,
        rating = null, posterUrl = null, backdropUrl = null)

    private val people = (1..8).map { Person(id = "p$it", name = "Person $it", role = "Role $it", imageUrl = null) }

    /** Four lines of two facts: with the cast row under it, taller than the screen. */
    private val facts = AboutFacts(runtimeMin = 100, released = "2020-01-01", director = "A Director", studioOrNetwork = "A Studio",
        country = "FO", originalLanguage = "fo", added = 1_700_000_000_000, sizeBytes = 4_000_000_000)

    private fun film(about: AboutFacts?) = MovieDetail(
        card = card("film", "Stand-in film", MediaKind.MOVIE), synopsis = "A stand-in synopsis that says what the film is about.", runtime = 100,
        cast = people, related = (1..8).map { card("r$it", "Related $it", MediaKind.MOVIE) }, about = about, genres = listOf("Drama", "Comedy"),
    )

    private fun series(episodes: Int) = SeriesDetail(
        card = card("series", "Stand-in series", MediaKind.SERIES), synopsis = null,
        seasons = if (episodes == 0) emptyList() else listOf(Season(index = 1, name = "Season 1", episodes = (1..episodes).map {
            Episode(id = "s1e$it", episodeNumber = it, title = "Episode $it", runtime = 11, overview = null, stillUrl = null, file = "/tv/show/S1E$it.mkv")
        })),
        cast = people, related = (1..8).map { card("r$it", "Related $it", MediaKind.SERIES) }, startOver = true, shuffle = false, about = facts,
    )

    private fun renderFilm(about: AboutFacts?) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val detail = film(about)
        rule.setContent {
            MovieDetailLoaded(
                detail = detail, overlay = emptyMap(), onBack = {}, onPlay = {}, onMarkPlayed = {}, onMarkFavorite = {},
                onRelatedSelect = {}, onCastSelect = { _, _ -> }, onGenreSelect = null,
                displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null, onAnother = null,
            )
        }
        settleOnArrival()
    }

    private fun renderSeries(episodes: Int) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val detail = series(episodes)
        rule.setContent {
            SeriesDetailLoaded(
                wireDetail = detail, overlay = mapOf(detail.card.id to CardPlayState()), onBack = {}, onPlay = {}, onMarkEpisode = { _, _ -> },
                onMarkFavorite = {}, onRelatedSelect = {}, onCastSelect = { _, _ -> }, onGenreSelect = null,
                displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null,
            )
        }
        settleOnArrival()
    }

    private fun settleOnArrival() {
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(2_000)
    }

    // ── reading the page (dp, unclipped: a button above the screen reads as above the screen) ──────────────

    private val density: Float get() = rule.onRoot().fetchSemanticsNode().layoutInfo.density.density
    private val screenH: Float get() = rule.onRoot().fetchSemanticsNode().size.height / density

    private fun SemanticsNode.rect(): Rect = density.let { d ->
        Rect(positionInRoot.x / d, positionInRoot.y / d, (positionInRoot.x + size.width) / d, (positionInRoot.y + size.height) / d)
    }

    private fun all(matcher: SemanticsMatcher): List<Rect> = rule.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().map { it.rect() }

    private fun line(prefix: String) = hasText(prefix, substring = true)
    private fun inside(prefix: String) = line(prefix) or hasAnyAncestor(line(prefix)) or hasAnyDescendant(line(prefix))
    private val onAFace = inside("Person ")
    private val onARelatedTitle = inside("Related ")
    private val onACard = hasTestTag(SeriesDetailTags.card("s1e1")) or hasAnyAncestor(hasTestTag(SeriesDetailTags.card("s1e1")))

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.mainClock.advanceTimeBy(2_000)
    }

    /** One [key] press, and the highlight must be on [stop]. */
    private fun step(key: Key, what: String, stop: SemanticsMatcher) {
        press(key)
        if (all(isFocused() and stop).isEmpty()) fail("$what: the highlight is at ${all(isFocused())}")
    }

    /**
     * The page as it opened, then [walk] (which ends on a row under the buttons), then Up [upsToTheButtons] times: the
     * [anchor] is back exactly where it was, the highlight is on screen under the bar, and neither moves in the next 2 s.
     * [heroLeavesTheScreen] is checked where the walk ends, so each case keeps walking the page it says it walks.
     */
    private fun backAsItOpened(anchor: SemanticsMatcher, heroLeavesTheScreen: Boolean, upsToTheButtons: Int = 1, walk: () -> Unit) {
        val opened = all(anchor).single()
        assertTrue(opened.top >= belowBar && opened.bottom <= screenH, "the buttons' anchor opened at $opened, off the screen")

        walk()
        // The hero folds (FR-11): the page has risen by most of a screen and the hero's own opacity is gone, so nothing of it is read as a button.
        val folded = all(anchor).single().top < opened.top - 100f
        assertEquals(heroLeavesTheScreen, folded, "on the row, the buttons' anchor is at ${all(anchor)}, it opened at $opened")

        press(Key.DirectionUp, upsToTheButtons)
        val back = all(anchor).singleOrNull() to all(isFocused()).single()
        assertEquals(opened, back.first, "Up to the buttons did not put the page back as it opened")
        assertTrue(back.second.top >= belowBar && back.second.bottom <= screenH, "the highlight is at ${back.second}, off the screen or under the bar")
        rule.mainClock.advanceTimeBy(2_000)
        assertEquals(back, all(anchor).singleOrNull() to all(isFocused()).single(), "the page moved after settling")
    }

    // ── the walks ────────────────────────────────────────────────────────────────────────────

    private val play = hasTestTag("movie-play")
    private fun aTab(t: TitleTab) = hasTestTag(TitleTabsTags.tab(t))
    private val onAChip = hasTestTag(SeriesDetailTags.toggle("s1e1"))
    private fun anyTab() = aTab(TitleTab.EPISODES) or aTab(TitleTab.DETAILS) or aTab(TitleTab.CAST) or aTab(TitleTab.RELATED)

    /** Right along the tab row until [t] has the highlight (the row is Episodes · Details · Cast & Crew · More Like This, FR-23). */
    private fun rightToTab(t: TitleTab) {
        repeat(4) {
            if (all(isFocused() and aTab(t)).isNotEmpty()) return
            step(Key.DirectionRight, "Right to $t", anyTab())
        }
        if (all(isFocused() and aTab(t)).isEmpty()) fail("the arrows never reached the $t tab; the highlight is at ${all(isFocused())}")
    }

    @Test fun `a film with an About section - Up from the first cast face, through its tab, puts the page back as it opened`() {
        renderFilm(facts)
        backAsItOpened(play, heroLeavesTheScreen = true, upsToTheButtons = 2) {
            step(Key.DirectionDown, "Down to the first tab", anyTab())
            rightToTab(TitleTab.CAST)
            step(Key.DirectionDown, "Down to the cast row", onAFace)
        }
    }

    @Test fun `a film with an About section - Up from the third cast face too, onto its tab and the button above it`() {
        renderFilm(facts)
        backAsItOpened(play, heroLeavesTheScreen = true, upsToTheButtons = 2) {
            step(Key.DirectionDown, "Down to the first tab", anyTab())
            rightToTab(TitleTab.CAST)
            step(Key.DirectionDown, "Down to the cast row", onAFace)
            press(Key.DirectionRight, 2)
        }
    }

    @Test fun `a film with an About section - Up from the related row, through its tab`() {
        renderFilm(facts)
        backAsItOpened(play, heroLeavesTheScreen = true, upsToTheButtons = 2) {
            step(Key.DirectionDown, "Down to the first tab", anyTab())
            rightToTab(TitleTab.RELATED)
            step(Key.DirectionDown, "Down to the related grid", onARelatedTitle)
        }
    }

    @Test fun `a film without one - Up from the cast row puts the page back as it opened`() {
        renderFilm(null)
        backAsItOpened(play, heroLeavesTheScreen = true, upsToTheButtons = 2) {
            step(Key.DirectionDown, "Down to the first tab", anyTab())
            rightToTab(TitleTab.CAST)
            step(Key.DirectionDown, "Down to the cast row", onAFace)
        }
    }

    @Test fun `a series with no episodes and an About section - Up from the cast row puts the page back as it opened`() {
        renderSeries(episodes = 0)
        backAsItOpened(hasTestTag(SeriesDetailTags.NO_EPISODES), heroLeavesTheScreen = true, upsToTheButtons = 2) {
            step(Key.DirectionDown, "Down to the Episodes tab", aTab(TitleTab.EPISODES))
            rightToTab(TitleTab.CAST)
            step(Key.DirectionDown, "Down to the cast grid", onAFace)
        }
    }

    @Test fun `a one-season series with an About section - Up from its chip, its card and its tab`() {
        renderSeries(episodes = 6)
        backAsItOpened(hasTestTag(SeriesDetailTags.PLAY), heroLeavesTheScreen = true, upsToTheButtons = 3) {
            step(Key.DirectionDown, "Down to the Episodes tab", aTab(TitleTab.EPISODES))
            step(Key.DirectionDown, "Down to the episode cards", onACard)
            step(Key.DirectionDown, "Down to the chip under the card", onAChip)
        }
    }

    // ── DEB-10112: a burst of Down and Up after a walk through the rows. The cause it fixed (a bring-into-view animation left in flight
    // on a scrolled list) is gone with the list: the page folds by one transform and one alpha, so Play is where it opened or it is not.
    // The end state is kept as a guard (DEB-9986 A1.4–A1.5) ──────────────────────────────────────────────────────────────

    private fun pressFast(key: Key, gapMs: Long) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.mainClock.advanceTimeBy(gapMs)
    }

    private fun burstAfterAWalk(gapMs: Long) {
        renderFilm(facts)
        val opened = all(play).single()
        // The ticket's walk: the cast face, the related poster, back to the face; then from the buttons, the second button and back.
        step(Key.DirectionDown, "Down to the first tab", anyTab())
        rightToTab(TitleTab.CAST)
        step(Key.DirectionDown, "Down to the cast row", onAFace)
        press(Key.DirectionUp, 2)
        assertEquals(opened, all(play).single(), "the first walk did not come back")
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionUp, 2)
        assertEquals(opened, all(play).single(), "the second walk did not come back")
        repeat(3) { pressFast(Key.DirectionDown, gapMs); pressFast(Key.DirectionUp, gapMs) }
        rule.mainClock.advanceTimeBy(2_000)
        assertEquals(opened, all(play).single(), "a Down/Up burst ($gapMs ms apart) left the page folded")
    }

    @Test fun `a burst of Down and Up 1 ms apart after the walk leaves Play where it opened`() = burstAfterAWalk(1)
    @Test fun `a burst of Down and Up 16 ms apart after the walk leaves Play where it opened`() = burstAfterAWalk(16)
    @Test fun `a burst of Down and Up 100 ms apart after the walk leaves Play where it opened`() = burstAfterAWalk(100)
    @Test fun `a burst of Down and Up 300 ms apart after the walk leaves Play where it opened`() = burstAfterAWalk(300)
}
