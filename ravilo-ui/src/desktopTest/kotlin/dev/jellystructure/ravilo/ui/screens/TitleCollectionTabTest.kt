package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.components.TILE_MARK_TAG
import dev.jellystructure.ravilo.ui.i18n.WithLocale
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalCompact
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.shared.tv.Episode
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.MovieDetail
import dev.jellystructure.shared.tv.Season
import dev.jellystructure.shared.tv.SeriesDetail
import dev.jellystructure.shared.tv.TvCollection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * DEB-11815 (DEB-11800; a-title-in-a-collection-shows-the-collection-on-a-tab FR-3, FR-4, FR-5, FR-7) — the Collection tab on the TV, the computer and the
 * phone. Every title is composed through [MovieDetailLoaded] / [SeriesDetailLoaded], so what is drawn is what a device draws. The names are stand-ins.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
class TitleCollectionTabTest {
    private fun card(id: String, title: String = "Film $id", kind: MediaKind = MediaKind.MOVIE) =
        MediaCard(id = id, kind = kind, title = title, year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null)

    private val longTitle = "A Collection Film With A Title Long Enough To Need A Second Line"

    // The opened title is `m2`, in its place between `m1` and `m3`.
    private val trilogy = TvCollection("c1", "Collection A", listOf(card("m1"), card("m2"), card("m3", longTitle)))
    private val theme = TvCollection("c2", "Collection B", listOf(card("m2"), card("m4"), card("m5"), card("m6"), card("m7"), card("m8"), card("m9")))

    private fun film(collections: List<TvCollection>, related: List<MediaCard> = emptyList()) = MovieDetail(
        card = card("m2"), synopsis = "An invented synopsis.", runtime = 100, cast = emptyList(), related = related,
        genres = listOf("Drama"), audioLanguages = listOf("en"), subtitleLanguages = listOf("en"), collections = collections,
    )

    private fun ep(s: Int, n: Int) =
        Episode(id = "s${s}e$n", episodeNumber = n, title = "Episode $n", runtime = 40, overview = "An invented overview.", stillUrl = null, file = "/f/s${s}e$n.mkv", airDate = "2020-0$s-0$n")

    private fun series(collections: List<TvCollection>) = SeriesDetail(
        card = card("m2", "Saltwind", MediaKind.SERIES), synopsis = "An invented synopsis.",
        seasons = listOf(Season(index = 1, name = "Season 1", episodes = (1..3).map { ep(1, it) })),
        cast = emptyList(), related = emptyList(), genres = listOf("Drama"), audioLanguages = listOf("en"), subtitleLanguages = listOf("en"), collections = collections,
    )

    private val wide = Size(1920f, 1080f)

    private fun SkikoComposeUiTest.showFilm(
        d: MovieDetail, family: LayoutFamily = LayoutFamily.TV, handset: Boolean = false, target: DetailReturnTarget? = null, opened: MutableList<String> = mutableListOf(), lang: String = "en",
    ) = setContent {
        CompositionLocalProvider(LocalLayoutFamily provides family, LocalCompact provides handset, LocalHandset provides handset, LocalReducedMotion provides true) {
            WithLocale(lang) {
                Box(Modifier.size(if (handset) 412.dp else 1920.dp, if (handset) 900.dp else 1080.dp)) {
                    MovieDetailLoaded(
                        detail = d, overlay = emptyMap(), onBack = {}, onPlay = {}, onMarkPlayed = {}, onMarkFavorite = {}, onRelatedSelect = { opened += it.id },
                        onCastSelect = null, onGenreSelect = null, displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null, onAnother = null,
                        returnTarget = target,
                    )
                }
            }
        }
    }

    private fun SkikoComposeUiTest.has(tag: String) = onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.tile(collection: String, card: String) = onNodeWithTag(TitleTabsTags.collectionTile(collection, card))
    /** The focus is on the tile's own focus target, inside the cell that carries the tag. */
    private fun SkikoComposeUiTest.assertTileFocused(collection: String, card: String) =
        onNode(isFocused() and hasAnyAncestor(hasTestTag(TitleTabsTags.collectionTile(collection, card))), useUnmergedTree = true).assertExists("$collection/$card is focused")
    private fun SkikoComposeUiTest.height(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().size.height
    private fun SkikoComposeUiTest.key(k: Key) = onNodeWithTag("movie-play").performKeyInput { pressKey(k) }

    private fun SkikoComposeUiTest.openCollectionTab() {
        onNodeWithTag(TitleTabsTags.tab(TitleTab.COLLECTION)).performClick()
        waitForIdle()
    }

    // ── the tab ──

    @Test fun `a film in a collection draws the Collection tab, and one in none draws none`() {
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(listOf(trilogy)))
            waitForIdle()
            assertTrue(has(TitleTabsTags.tab(TitleTab.COLLECTION)))
            onNodeWithTag(TitleTabsTags.tab(TitleTab.COLLECTION)).assertContentDescriptionEquals("Collection")
        }
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(emptyList()))
            waitForIdle()
            assertTrue(!has(TitleTabsTags.tab(TitleTab.COLLECTION)), "no collection, no tab")
        }
    }

    @Test fun `with two collections the tab says Collections, each section is headed by its name alone, and the words are translated`() {
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(listOf(trilogy, theme)))
            waitForIdle()
            onNodeWithTag(TitleTabsTags.tab(TitleTab.COLLECTION)).assertContentDescriptionEquals("Collections")
            openCollectionTab()
            onNodeWithTag(TitleTabsTags.collectionHeading(0), useUnmergedTree = true).assertTextEquals("Collection A")
            onNodeWithTag(TitleTabsTags.collectionHeading(1), useUnmergedTree = true).assertTextEquals("Collection B")
        }
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(listOf(trilogy)), lang = "da")
            waitForIdle()
            onNodeWithTag(TitleTabsTags.tab(TitleTab.COLLECTION)).assertContentDescriptionEquals("Samling")
        }
    }

    @Test fun `the tab stands directly before More Like This`() {
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(listOf(trilogy), related = listOf(card("r1"))))
            waitForIdle()
            val x = { tab: TitleTab -> onNodeWithTag(TitleTabsTags.tab(tab)).fetchSemanticsNode().positionInRoot.x }
            assertTrue(x(TitleTab.DETAILS) < x(TitleTab.COLLECTION) && x(TitleTab.COLLECTION) < x(TitleTab.RELATED))
        }
    }

    // ── the tile (FR-5, FR-3) ──

    @Test fun `the opened title carries THIS TITLE under its name, in its place, and no other tile does`() {
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(listOf(trilogy)))
            waitForIdle()
            openCollectionTab()
            assertEquals(1, onAllNodes(hasTestTag(TILE_MARK_TAG), useUnmergedTree = true).fetchSemanticsNodes().size)
            onNodeWithTag(TILE_MARK_TAG, useUnmergedTree = true).assertTextEquals("THIS TITLE")
            // in its place: m1, m2, m3 left to right
            val x = { id: String -> tile("c1", id).fetchSemanticsNode().positionInRoot.x }
            assertTrue(x("m1") < x("m2") && x("m2") < x("m3"))
        }
    }

    @Test fun `a title in two collections carries the mark in both`() {
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(listOf(trilogy, theme)))
            waitForIdle()
            openCollectionTab()
            assertEquals(2, onAllNodes(hasTestTag(TILE_MARK_TAG), useUnmergedTree = true).fetchSemanticsNodes().size)
        }
    }

    @Test fun `on this tab every row is as tall as a two-line row, and More Like This keeps one line`() {
        var collectionRow = 0
        var shortTitle = 0
        var longer = 0
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(listOf(trilogy), related = listOf(card("r1"), card("r2", longTitle))))
            waitForIdle()
            openCollectionTab()
            shortTitle = height(TitleTabsTags.collectionTile("c1", "m1"))
            longer = height(TitleTabsTags.collectionTile("c1", "m3"))
            collectionRow = shortTitle
        }
        assertEquals(longer, shortTitle, "a one-line title reserves the second line, so the row is even")
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(listOf(trilogy), related = listOf(card("r1"), card("r2", longTitle))))
            waitForIdle()
            onNodeWithTag(TitleTabsTags.tab(TitleTab.RELATED)).performClick()
            waitForIdle()
            val oneLine = height(TitleTabsTags.related("r1"))
            assertEquals(oneLine, height(TitleTabsTags.related("r2")), "More Like This takes one line whatever the title")
            assertTrue(collectionRow > oneLine, "the Collection tab's row ($collectionRow) is taller than More Like This's ($oneLine)")
        }
    }

    // ── the focus walk (FR-4, FR-5, tabs spec FR-15) ──

    @Test fun `from the primary button Down reaches the tabs, Right the Collection tab, Down its first tile, and OK opens that title`() {
        val opened = mutableListOf<String>()
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(listOf(trilogy)), opened = opened)
            waitForIdle()
            onNodeWithTag("movie-play").assertIsFocused()
            key(Key.DirectionDown); waitForIdle()
            onNodeWithTag(TitleTabsTags.tab(TitleTab.DETAILS)).assertIsFocused()
            key(Key.DirectionRight); waitForIdle()
            onNodeWithTag(TitleTabsTags.tab(TitleTab.COLLECTION)).assertIsFocused()
            key(Key.DirectionDown); waitForIdle()
            assertTileFocused("c1", "m1")
            key(Key.DirectionRight); waitForIdle()
            assertTileFocused("c1", "m2")   // the opened title is a focus stop
            key(Key.DirectionRight); waitForIdle()
            assertTileFocused("c1", "m3")
            key(Key.Enter); waitForIdle()
            assertEquals(listOf("m3"), opened)
            key(Key.DirectionUp); waitForIdle()
            onNodeWithTag(TitleTabsTags.tab(TitleTab.COLLECTION)).assertIsFocused()
        }
    }

    @Test fun `OK on the opened title takes focus back to the primary button and opens nothing`() {
        val opened = mutableListOf<String>()
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(listOf(trilogy)), opened = opened)
            waitForIdle()
            openCollectionTab()
            tile("c1", "m2").performClick()
            waitForIdle()
            onNodeWithTag("movie-play").assertIsFocused()
            assertTrue(opened.isEmpty(), "the page does not open itself again")
        }
    }

    @Test fun `Down moves one row at a time across the sections and never skips a row`() {
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(listOf(trilogy, theme)))
            waitForIdle()
            openCollectionTab()
            tile("c1", "m1").performClick()
            waitForIdle()
            key(Key.DirectionDown); waitForIdle()
            assertTileFocused("c2", "m2")   // column 0 of the next collection's first row (six across, so its seventh member is a row further)
            key(Key.DirectionDown); waitForIdle()
            assertTileFocused("c2", "m9")   // the second row has one tile: focus falls to its last
        }
    }

    // ── the way back (FR-4) ──

    @Test fun `a title opened from the tab is held, and the page built again on Back opens the Collection tab with that tile focused`() {
        val target = DetailReturnTarget()
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(listOf(trilogy, theme)), target = target)
            waitForIdle()
            openCollectionTab()
            tile("c2", "m4").performClick()
            waitForIdle()
        }
        val held = target.take()
        assertNotNull(held)
        assertEquals(DetailReturnFocus.Collection("c2", "m4"), held.first)
        target.remember(held.first, held.second)
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(listOf(trilogy, theme)), target = target)
            waitForIdle()
            assertTileFocused("c2", "m4")
        }
    }

    // ── a series ──

    @Test fun `a series draws the tab after Details and OK on the opened title goes to its primary button`() {
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            setContent {
                CompositionLocalProvider(LocalLayoutFamily provides LayoutFamily.TV, LocalReducedMotion provides true) {
                    WithLocale("en") {
                        Box(Modifier.size(1920.dp, 1080.dp)) {
                            SeriesDetailLoaded(
                                wireDetail = series(listOf(trilogy)), overlay = emptyMap(), onBack = {}, onPlay = {}, onMarkEpisode = { _, _ -> }, onMarkFavorite = {}, onRelatedSelect = {},
                                onCastSelect = null, onGenreSelect = null, displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null,
                            )
                        }
                    }
                }
            }
            waitForIdle()
            assertTrue(has(TitleTabsTags.tab(TitleTab.COLLECTION)))
            openCollectionTab()
            assertEquals(1, onAllNodes(hasTestTag(TILE_MARK_TAG), useUnmergedTree = true).fetchSemanticsNodes().size)
            tile("c1", "m2").performClick()
            waitForIdle()
            onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
        }
    }

    // ── the phone (FR-5) ──

    @Test fun `on the phone the tab is three across under the collection's name, with THIS TITLE under the opened title, and a tap opens a title`() {
        val opened = mutableListOf<String>()
        runSkikoComposeUiTest(size = Size(412 * 2.625f, 900 * 2.625f), density = Density(2.625f)) {
            showFilm(film(listOf(trilogy)), family = LayoutFamily.PHONE, handset = true, opened = opened)
            waitForIdle()
            onNodeWithTag(TitleTabsTags.tab(TitleTab.COLLECTION)).performClick()
            waitForIdle()
            onNodeWithTag(TitleTabsTags.collectionHeading(0), useUnmergedTree = true).assertTextEquals("Collection A")
            val y = { id: String -> tile("c1", id).fetchSemanticsNode().positionInRoot.y }
            assertEquals(y("m1"), y("m2")); assertEquals(y("m2"), y("m3"))   // three across
            assertEquals(1, onAllNodes(hasTestTag(TILE_MARK_TAG), useUnmergedTree = true).fetchSemanticsNodes().size)
            tile("c1", "m1").performClick()
            waitForIdle()
            assertEquals(listOf("m1"), opened)
        }
    }
}
