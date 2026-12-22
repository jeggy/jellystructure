package dev.jellystructure.ravilo.ui.screens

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

    private fun renderFilm(target: DetailReturnTarget = DetailReturnTarget()) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent {
            MovieDetailLoaded(
                detail = film, overlay = emptyMap(), onBack = {}, onPlay = {}, onMarkPlayed = {}, onMarkFavorite = {},
                onRelatedSelect = {}, onCastSelect = { _, _ -> }, onGenreSelect = null,
                displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null, onAnother = null,
                returnTarget = target,
            )
        }
        rule.waitForIdle()
    }

    private fun renderSeries() {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent {
            SeriesDetailLoaded(
                wireDetail = series, overlay = mapOf("series" to CardPlayState()), onBack = {}, onPlay = {}, onMarkEpisode = { _, _ -> },
                onMarkFavorite = {}, onRelatedSelect = {}, onCastSelect = { _, _ -> }, onGenreSelect = null,
                displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null,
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

    @Test fun `film — Down from the page's controls lands on the first face, and Down again on the first related title`() {
        renderFilm()
        assertEquals("Person 1", downToARow())
        press(Key.DirectionDown)
        assertEquals("Title rel1", focusedTile())
    }

    @Test fun `film — a row entered again gives back the tile that was left`() {
        renderFilm()
        assertEquals("Person 1", downToARow())
        press(Key.DirectionRight, 3)
        assertEquals("Person 4", focusedTile())
        press(Key.DirectionDown)
        assertEquals("Title rel1", focusedTile())
        press(Key.DirectionRight, 2)
        assertEquals("Title rel3", focusedTile())
        press(Key.DirectionUp)
        assertEquals("Person 4", focusedTile())
        press(Key.DirectionDown)
        assertEquals("Title rel3", focusedTile())
    }

    @Test fun `film — Back to a face keeps that face, and Down from it enters the related row at its first title`() {
        val target = DetailReturnTarget()
        target.remember(DetailReturnFocus.Cast("p9"), ListScroll(1, 0))
        renderFilm(target)
        assertEquals("Person 9", focusedTile())
        press(Key.DirectionDown)
        assertEquals("Title rel1", focusedTile())
        press(Key.DirectionUp)
        assertEquals("Person 9", focusedTile())
    }

    @Test fun `series — Down from an episode's watched chip lands on the first face, and Down again on the first related title`() {
        renderSeries()
        assertEquals("Person 1", downToARow())
        press(Key.DirectionDown)
        assertEquals("Title rel1", focusedTile())
    }

    @Test fun `series — Down from a later episode's watched chip still lands on the first face the first time`() {
        renderSeries()
        press(Key.DirectionDown)                 // Play → the rail's first card
        press(Key.DirectionRight, 2)             // the third episode
        assertEquals("Person 1", downToARow())
        press(Key.DirectionRight, 2)
        press(Key.DirectionDown)
        assertEquals("Title rel1", focusedTile())
        press(Key.DirectionUp)
        assertEquals("Person 3", focusedTile())
    }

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
