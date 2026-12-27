package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import dev.jellystructure.shared.tv.AcquisitionRecord
import dev.jellystructure.shared.tv.BrowseFacets
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.DiscoverEntry
import dev.jellystructure.shared.tv.DiscoverResponse
import dev.jellystructure.shared.tv.DiscoverRow
import dev.jellystructure.shared.tv.Episode
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.MovieDetail
import dev.jellystructure.shared.tv.Person
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.RequestEntry
import dev.jellystructure.shared.tv.Season
import dev.jellystructure.shared.tv.SeriesDetail
import dev.jellystructure.shared.tv.UpcomingFeed
import dev.jellystructure.shared.tv.UpcomingItem
import kotlinx.coroutines.flow.first
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/**
 * DEB-9895 (FR-1, FR-2, FR-3) — Up or Down into a row lands on the row's first tile the first time and on the tile that
 * was left on a return, walked key by key on the film page, the series page, Coming Soon and the Request tab. Between two
 * rows of Coming Soon or of the Request tab the column is kept. Stand-in titles only. A TV-sized configuration.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
@OptIn(ExperimentalTestApi::class)
class RowFirstTileEntryTest {
    @get:Rule val rule = createComposeRule()

    private fun card(id: String) = MediaCard(id = id, title = "Title $id", year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null)
    private val people = (1..12).map { Person(id = "p$it", name = "Person $it", role = null, imageUrl = null) }
    private val related = (1..12).map { card("rel$it") }

    private val film = MovieDetail(card = card("film"), synopsis = null, runtime = 100, cast = people, related = related, genres = listOf("Drama"))

    private fun ep(e: Int) = Episode(id = "s1e$e", episodeNumber = e, title = "Episode $e", runtime = 11, overview = null, stillUrl = null, file = "/tv/show/S1E$e.mkv")
    private val series = SeriesDetail(
        card = MediaCard(id = "series", kind = MediaKind.SERIES, title = "Stand-in series", year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null),
        synopsis = null,
        seasons = listOf(Season(index = 1, name = "Season 1", episodes = (1..6).map { ep(it) })),
        cast = people, related = related, startOver = false, shuffle = false,
    )

    /** The page as the app shows it: gone while another page is on top, built again from scratch when that page is
     *  left, with the store's return target surviving in between. OK on a face opens the person's page. */
    private var shown by mutableStateOf(true)
    private fun leave() { shown = false; rule.waitForIdle() }
    private fun comeBack() { shown = true; rule.waitForIdle() }

    private fun renderFilm(target: DetailReturnTarget = DetailReturnTarget()) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent {
            if (shown) MovieDetailLoaded(
                detail = film, overlay = emptyMap(), onBack = {}, onPlay = {}, onMarkPlayed = {}, onMarkFavorite = {},
                onRelatedSelect = {}, onCastSelect = { _, _ -> shown = false }, onGenreSelect = null,
                displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null, onAnother = null,
                returnTarget = target,
            )
        }
        rule.waitForIdle()
    }

    private fun renderSeries(target: SeriesReturnTarget = SeriesReturnTarget()) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent {
            if (shown) SeriesDetailLoaded(
                wireDetail = series, overlay = mapOf("series" to CardPlayState()), onBack = {}, onPlay = {}, onMarkEpisode = { _, _ -> },
                onMarkFavorite = {}, onRelatedSelect = {}, onCastSelect = { _, _ -> shown = false }, onGenreSelect = null,
                displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null, returnTarget = target,
            )
        }
        rule.waitForIdle()
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun focusedOn(text: String): Boolean =
        rule.onAllNodes(isFocused() and (hasText(text) or hasAnyAncestor(hasText(text)) or hasAnyDescendant(hasText(text))), useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty()

    /** Which of the page's faces or related titles holds the focus, or null when neither row does. */
    private fun focusedTile(): String? = (people.map { it.name } + related.map { it.title }).firstOrNull { focusedOn(it) }

    /** Down until a tile of a row is focused; a page has a handful of controls above its first row. */
    private fun downToARow(): String? {
        repeat(8) { press(Key.DirectionDown); focusedTile()?.let { return it } }
        return null
    }

    // DEB-9839 (DEB-10103) — the cast row and the related row are no longer stacked on one page: each is the content of its own tab
    // (*More Like This*, *Cast & Crew*), and only the open tab's row is drawn. The rules of DEB-9895 FR-1 and DEB-9984 FR-4 hold
    // inside the tabs: a row is entered at its first tile the first time, and a visit that came back from a person's page gives a row
    // the tile it was left on, though the tab's content was gone in between.

    // DEB-10870 (DEB-10830 FR-23, FR-24) — the tabs run Episodes · Details · Cast & Crew · More Like This, and the rows are grids: Down from the
    // tab enters on the FIRST item every time (DEB-9984's *the tile the row was left on* is superseded); a return from a person's page still
    // lands on that face (DEB-5839 FR-1, FR-6).
    private fun tabFocused(t: TitleTab) =
        rule.onAllNodes(isFocused() and androidx.compose.ui.test.hasTestTag(TitleTabsTags.tab(t)), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun toTab(isSeries: Boolean, cast: Boolean) {
        press(Key.DirectionDown)                                   // the open tab
        val tab = if (cast) TitleTab.CAST else TitleTab.RELATED
        repeat(4) { if (!tabFocused(tab)) press(Key.DirectionRight) }
    }

    /** Right and Down to the [n]th related title in a grid six across: the first row by Right, the second by Down and Right. */
    private fun toRelated(n: Int) {
        if (n > 6) { press(Key.DirectionDown); press(Key.DirectionRight, n - 7) } else press(Key.DirectionRight, n - 1)
    }

    private fun render(isSeries: Boolean, film: DetailReturnTarget = DetailReturnTarget(), series: SeriesReturnTarget = SeriesReturnTarget()) =
        if (isSeries) renderSeries(series) else renderFilm(film)

    private fun enterRow(isSeries: Boolean, cast: Boolean): String? {
        toTab(isSeries, cast)
        press(Key.DirectionDown)
        return focusedTile()
    }

    private fun backToTab(cast: Boolean) {
        press(Key.DirectionUp)                                       // the grid's own tab (a second row needs two Ups: the caller)
        press(if (cast) Key.DirectionRight else Key.DirectionLeft)  // the other one
    }

    @Test fun `film — Down from the Cast tab lands on the first face, and from the Related tab on the first related title`() {
        renderFilm()
        assertEquals("Person 1", enterRow(isSeries = false, cast = true))
        backToTab(cast = true)
        press(Key.DirectionDown)
        assertEquals("Title rel1", focusedTile())
    }

    @Test fun `series — Down from the Cast tab lands on the first face, and from the Related tab on the first related title`() {
        renderSeries()
        assertEquals("Person 1", enterRow(isSeries = true, cast = true))
        backToTab(cast = true)
        press(Key.DirectionDown)
        assertEquals("Title rel1", focusedTile())
    }

    @Test fun `film — a grid entered again from its tab starts at its first item (FR-24 supersedes the tile that was left)`() {
        renderFilm()
        assertEquals("Person 1", enterRow(isSeries = false, cast = true))
        press(Key.DirectionRight, 3)
        assertEquals("Person 4", focusedTile())
        backToTab(cast = true)
        press(Key.DirectionDown)
        assertEquals("Title rel1", focusedTile())
        press(Key.DirectionRight, 2)
        assertEquals("Title rel3", focusedTile())
        backToTab(cast = false)
        press(Key.DirectionDown)
        assertEquals("Person 1", focusedTile())
        backToTab(cast = true)
        press(Key.DirectionDown)
        assertEquals("Title rel1", focusedTile())
    }

    // ── FR-4 (DEB-9984) — a page opened from this one and Back is the same visit ────────────────────

    /** DEB-9942's walk, by tabs: the 4th face, the [title]th related title, back to the face, OK on it, and Back from the person's page. */
    private fun walkToATitleThenOpenTheFaceAndComeBack(isSeries: Boolean, title: Int) {
        assertEquals("Person 1", enterRow(isSeries, cast = true))
        press(Key.DirectionRight, 3)
        backToTab(cast = true)
        press(Key.DirectionDown)
        assertEquals("Title rel1", focusedTile())
        toRelated(title)
        assertEquals("Title rel$title", focusedTile())
        if (title > 6) press(Key.DirectionUp)         // the second row's Up is the first row; the tab is one more
        backToTab(cast = false)
        press(Key.DirectionDown)
        assertEquals("Person 1", focusedTile())      // FR-24: the first face, not the one left
        press(Key.DirectionRight, 3)
        assertEquals("Person 4", focusedTile())
        press(Key.Enter)
        assertEquals(null, focusedTile())            // the person's page is on top
        comeBack()
        assertEquals("Person 4", focusedTile())      // DEB-5839 FR-1, unchanged: Cast & Crew is open, that face focused
    }

    private fun backFromAPersonThenTheRelatedRow(isSeries: Boolean, title: Int) {
        render(isSeries)
        walkToATitleThenOpenTheFaceAndComeBack(isSeries, title)
        backToTab(cast = true)
        press(Key.DirectionDown)
        assertEquals("Title rel1", focusedTile())        // FR-24: Down from the tab is the first item, whatever was left
        press(Key.DirectionUp)
        assertEquals(null, focusedTile())                // the tab
    }

    @Test fun `series — Back from a person, and the related grid is entered at its first title`() = backFromAPersonThenTheRelatedRow(true, 3)
    @Test fun `series — the title that was left is in the grid's second row, and Down from the tab still lands on the first`() = backFromAPersonThenTheRelatedRow(true, 10)
    @Test fun `film — Back from a person, and the related grid is entered at its first title`() = backFromAPersonThenTheRelatedRow(false, 3)
    @Test fun `film — the title that was left is in the grid's second row, and Down from the tab still lands on the first`() = backFromAPersonThenTheRelatedRow(false, 10)

    @Test fun `film — a second page opened without the grids being touched still lands on that face, and the related grid starts at its first title`() {
        renderFilm()
        walkToATitleThenOpenTheFaceAndComeBack(isSeries = false, title = 3)
        press(Key.Enter)                             // the same face again, straight away
        comeBack()
        assertEquals("Person 4", focusedTile())
        backToTab(cast = true)
        press(Key.DirectionDown)
        assertEquals("Title rel1", focusedTile())
    }

    private fun aNewVisitEntersAtTheFirstTile(isSeries: Boolean) {
        render(isSeries)
        assertEquals("Person 1", enterRow(isSeries, cast = true))
        press(Key.DirectionRight, 3)
        backToTab(cast = true)
        press(Key.DirectionDown)
        press(Key.DirectionRight, 2)
        assertEquals("Title rel3", focusedTile())
        leave()                                      // Back: nothing was opened, so nothing is held to return to
        comeBack()
        assertEquals("Person 1", enterRow(isSeries, cast = true))
        backToTab(cast = true)
        press(Key.DirectionDown)
        assertEquals("Title rel1", focusedTile())
    }

    @Test fun `film — left with Back and opened again is a new visit, both rows are entered at the first tile`() = aNewVisitEntersAtTheFirstTile(false)
    @Test fun `series — left with Back and opened again is a new visit, both rows are entered at the first tile`() = aNewVisitEntersAtTheFirstTile(true)

    // ── FR-3 — Coming Soon and the Request tab ─────────────────────────────────────────────────────

    private fun wish(r: Int, i: Int) = DiscoverEntry(
        entry = RequestEntry(tmdbId = r * 100 + i, title = "Wish $r-$i", year = 2000 + i, genre = "Drama"),
        acquisition = AcquisitionRecord(itemKey = "tmdb:${r * 100 + i}"),
    )
    private val discover = DiscoverResponse(available = true, canRequest = true,
        rows = (1..3).map { r -> DiscoverRow(feedId = "feed$r", feedName = "Wishlist $r", entries = (1..10).map { wish(r, it) }) })
    // Nine days, so the date strip reaches well past the first card of a day.
    private val upcoming = UpcomingFeed(enabled = true, items = (1..9).flatMap { day ->
        (1..6).map { i -> UpcomingItem(id = "u$day-$i", title = "Soon $day-$i", date = "2026-10-1$day") }
    })

    private fun renderDiscover(segment: DiscoverSegment) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val api = fakeTvApiClient { path ->
            when (path) {
                "/api/tv/discover" -> RaviloWireJson.encodeToString(DiscoverResponse.serializer(), discover)
                "/api/tv/discover/requests/mine" -> "[]"
                "/api/tv/upcoming" -> RaviloWireJson.encodeToString(UpcomingFeed.serializer(), upcoming)
                else -> null
            }
        }
        val request = DiscoverStore(api)
        val coming = UpcomingStore(api)
        // The app keeps these stores across a visit; wait for the answers on real time so the arrival focus races no fetch.
        kotlinx.coroutines.runBlocking {
            kotlinx.coroutines.withTimeout(5_000) { coming.state.first { it is UpcomingState.Loaded }; request.state.first { it is DiscoverState.Loaded } }
        }
        rule.setContent {
            DiscoverScreen(
                segment = segment,
                // Request is the fifth tab, so its chip sits well to the right of the rows' first tile.
                segments = listOf(DiscoverSegment.COMING_SOON, DiscoverSegment.NETWORKS, DiscoverSegment.STUDIOS, DiscoverSegment.GENRES, DiscoverSegment.REQUEST),
                onSegment = {}, focusSegmentOnEntry = false, onFocusSegmentConsumed = {},
                displayName = "Olivar", onNavSelect = {}, onProfile = {}, onSearch = {},
                upcomingStore = coming, onUpcomingItemSelect = {}, requestStore = request, onEntrySelect = { _, _ -> },
                onSearchSeerr = {}, taxonomyStore = TaxonomyStore { BrowseFacets() }, onTileSelect = { _, _, _ -> },
            )
        }
        val probe = if (segment == DiscoverSegment.REQUEST) "Wish 1-1" else "Soon 1-1"
        rule.waitUntil(5_000) { rule.onAllNodes(hasText(probe), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    private fun focusedRowTile(): String? = (1..3).flatMap { r -> (1..10).map { "Wish $r-$it" } }.firstOrNull { focusedOn(it) }

    /** A Coming Soon card's title is drawn under the card, outside its focus stop: the title right below the focused node. */
    private fun focusedCard(): String? {
        val focused = rule.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot ?: return null
        return (1..9).flatMap { d -> (1..6).map { "Soon $d-$it" } }
            .mapNotNull { title -> rule.onAllNodes(hasText(title), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.let { title to it } }
            .filter { (_, b) -> b.center.x in focused.left..focused.right && b.top >= focused.center.y && b.top - focused.bottom < focused.height }
            .minByOrNull { (_, b) -> b.top }?.first
    }

    @Test fun `Request — Down from the tabs lands on the first tile of the first row, and between two rows the column is kept`() {
        renderDiscover(DiscoverSegment.REQUEST)
        press(Key.DirectionDown)                 // the top bar → the selected tab, Request
        assertEquals(true, focusedOn("Request"))
        press(Key.DirectionDown)
        assertEquals("Wish 1-1", focusedRowTile())
        press(Key.DirectionRight, 2)
        assertEquals("Wish 1-3", focusedRowTile())
        press(Key.DirectionDown)
        assertEquals("Wish 2-3", focusedRowTile())   // a row not entered before, from a row of the same band: the column
        press(Key.DirectionUp)
        assertEquals("Wish 1-3", focusedRowTile())
        press(Key.DirectionUp)
        assertEquals(true, focusedOn("Request"))
        press(Key.DirectionDown)
        assertEquals("Wish 1-3", focusedRowTile())   // the tile that was left
    }

    @Test fun `Coming Soon — Down from the date strip lands on the day's first card, and between two days the column is kept`() {
        renderDiscover(DiscoverSegment.COMING_SOON)
        press(Key.DirectionDown)                 // the top bar → the selected tab
        press(Key.DirectionDown)                 // the type chips: All
        assertEquals(true, focusedOn("All"))
        press(Key.DirectionDown)                 // the date strip
        assertEquals(null, focusedCard())
        press(Key.DirectionRight, 8)             // the last date: it sits over the day's second card, not its first
        assertEquals(null, focusedCard())
        press(Key.DirectionDown)
        assertEquals("Soon 1-1", focusedCard())
        press(Key.DirectionRight)
        assertEquals("Soon 1-2", focusedCard())
        press(Key.DirectionDown)
        assertEquals("Soon 2-2", focusedCard())      // a day not entered before, from another day: the column
        press(Key.DirectionUp)
        assertEquals("Soon 1-2", focusedCard())
        press(Key.DirectionUp)                   // back to the date strip
        assertEquals(null, focusedCard())
        press(Key.DirectionDown)
        assertEquals("Soon 1-2", focusedCard())      // the card that was left
    }
}
