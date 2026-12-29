package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
import dev.jellystructure.shared.tv.TvExtra
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11525 (DEB-11501; a-title-shows-its-extras FR-7, FR-10) — the Extras tab on the TV, the computer and the phone, and the way back from the player.
 * Every title is composed through [MovieDetailLoaded] / [SeriesDetailLoaded], so what is drawn is what a device draws.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
class TitleExtrasTabTest {
    private fun card(id: String, kind: MediaKind) = MediaCard(id = id, kind = kind, title = "Invented", year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null)

    private fun x(id: String, name: String = "Extra $id", kind: String = "featurette", season: Int? = null, ms: Long? = 12 * 60_000L, progress: Float = 0f, played: Boolean = false) =
        TvExtra(id = id, title = name, kind = kind, runtimeMs = ms, season = season, progress = progress, played = played)

    private fun film(extras: List<TvExtra>) = MovieDetail(
        card = card("m1", MediaKind.MOVIE), synopsis = "An invented synopsis.", runtime = 100, cast = emptyList(), related = emptyList(),
        genres = listOf("Drama"), audioLanguages = listOf("en"), subtitleLanguages = listOf("en"), extras = extras,
    )

    private fun ep(s: Int, n: Int) =
        Episode(id = "s${s}e$n", episodeNumber = n, title = "Episode $n", runtime = 40, overview = "An invented overview.", stillUrl = null, file = "/f/s${s}e$n.mkv", airDate = "2020-0$s-0$n")

    private fun series(extras: List<TvExtra>) = SeriesDetail(
        card = card("s1", MediaKind.SERIES).copy(title = "Saltwind"), synopsis = "An invented synopsis.",
        seasons = (1..2).map { s -> Season(index = s, name = "Season $s", episodes = (1..3).map { ep(s, it) }) },
        cast = emptyList(), related = emptyList(), genres = listOf("Drama"), audioLanguages = listOf("en"), subtitleLanguages = listOf("en"), extras = extras,
    )

    private val wide = Size(1920f, 1080f)

    private fun SkikoComposeUiTest.showFilm(
        d: MovieDetail, family: LayoutFamily = LayoutFamily.TV, handset: Boolean = false, target: DetailReturnTarget? = null, played: MutableList<String> = mutableListOf(),
    ) = setContent {
        CompositionLocalProvider(LocalLayoutFamily provides family, LocalCompact provides handset, LocalHandset provides handset, LocalReducedMotion provides true) {
            WithLocale("en") {
                Box(Modifier.size(if (handset) 412.dp else 1920.dp, if (handset) 900.dp else 1080.dp)) {
                    MovieDetailLoaded(
                        detail = d, overlay = emptyMap(), onBack = {}, onPlay = {}, onMarkPlayed = {}, onMarkFavorite = {}, onRelatedSelect = {},
                        onPlayExtra = { _, e -> played += e.id },
                        onCastSelect = null, onGenreSelect = null, displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null, onAnother = null,
                        returnTarget = target,
                    )
                }
            }
        }
    }

    private fun SkikoComposeUiTest.has(tag: String) = onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    // ── the tab ──

    @Test fun `a film with an extra draws the Extras tab after Details, and one with none draws none`() {
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(listOf(x("e1"))))
            waitForIdle()
            assertTrue(has(TitleTabsTags.tab(TitleTab.EXTRAS)))
            assertTrue(has(TitleTabsTags.tab(TitleTab.DETAILS)))
        }
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(emptyList()))
            waitForIdle()
            assertTrue(!has(TitleTabsTags.tab(TitleTab.EXTRAS)), "no extra, no tab")
        }
    }

    @Test fun `on the TV the tab holds a card per extra with its kind and runtime, and a click plays that extra`() {
        val played = mutableListOf<String>()
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(listOf(x("e1", "Making It", kind = "behind_the_scenes", ms = 24 * 60_000L, progress = 0.4f), x("e2", "Cut scenes", kind = "deleted_scene", played = true))), played = played)
            waitForIdle()
            onNodeWithTag(TitleTabsTags.tab(TitleTab.EXTRAS)).performClick()
            waitForIdle()
            assertTrue(has(TitleTabsTags.extra("e1")) && has(TitleTabsTags.extra("e2")))
            val spoken1 = onNodeWithTag(TitleTabsTags.extra("e1")).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            assertEquals("Making It, Behind the scenes, 24 minutes, 40 percent watched", spoken1)
            val spoken2 = onNodeWithTag(TitleTabsTags.extra("e2")).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            assertTrue(spoken2!!.endsWith("Watched"), spoken2)
            onNodeWithTag(TitleTabsTags.extra("e2")).performClick()
            waitForIdle()
            assertEquals(listOf("e2"), played)
        }
    }

    @Test fun `a kind the app does not know is drawn as Extra`() {
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(listOf(x("e1", "Odd", kind = "something_new"))))
            waitForIdle()
            onNodeWithTag(TitleTabsTags.tab(TitleTab.EXTRAS)).performClick()
            waitForIdle()
            val spoken = onNodeWithTag(TitleTabsTags.extra("e1")).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            assertEquals("Odd, Extra, 12 minutes", spoken)
        }
    }

    // ── the way back from the player (FR-10) ──

    @Test fun `playing an extra holds its card, and the page built again on Back opens the Extras tab with that card focused`() {
        val target = DetailReturnTarget()
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(listOf(x("e1"), x("e2"), x("e3"))), target = target)
            waitForIdle()
            onNodeWithTag(TitleTabsTags.tab(TitleTab.EXTRAS)).performClick()
            waitForIdle()
            onNodeWithTag(TitleTabsTags.extra("e2")).performClick()
            waitForIdle()
        }
        // The page is gone with the player on top; Back builds it again from the same target.
        val held = target.take()
        assertNotNull(held)
        assertEquals(DetailReturnFocus.Extra("e2"), held.first)
        target.remember(held.first, held.second)
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(listOf(x("e1"), x("e2"), x("e3"))), target = target)
            waitForIdle()
            assertTrue(has(TitleTabsTags.extra("e2")), "the Extras tab is open")
            onNodeWithTag(TitleTabsTags.extra("e2")).assertIsFocused()
        }
        assertNull(target.take(), "a return target is read once")
    }

    @Test fun `a card that is gone by the time the page is built again falls back to Play`() {
        val target = DetailReturnTarget()
        target.remember(DetailReturnFocus.Extra("gone"), ListScroll(0, 0))
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film(listOf(x("e1"))), target = target)
            waitForIdle()
            onNodeWithTag("movie-play").assertIsFocused()
        }
    }

    // ── a series' headings ──

    private fun SkikoComposeUiTest.showSeries(d: SeriesDetail, target: SeriesReturnTarget? = null, played: MutableList<String> = mutableListOf()) = setContent {
        CompositionLocalProvider(LocalLayoutFamily provides LayoutFamily.TV, LocalReducedMotion provides true) {
            WithLocale("en") {
                Box(Modifier.size(1920.dp, 1080.dp)) {
                    SeriesDetailLoaded(
                        wireDetail = d, overlay = emptyMap(), onBack = {}, onPlay = {}, onMarkEpisode = { _, _ -> }, onMarkFavorite = {}, onRelatedSelect = {},
                        onPlayExtra = { _, e -> played += e.id },
                        onCastSelect = null, onGenreSelect = null, displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null,
                        returnTarget = target,
                    )
                }
            }
        }
    }

    @Test fun `a series heads its own extras with its name and then each season, and one with only its own draws no heading`() {
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showSeries(series(listOf(x("own"), x("a", season = 1), x("b", season = 2))))
            waitForIdle()
            onNodeWithTag(TitleTabsTags.tab(TitleTab.EXTRAS)).performClick()
            waitForIdle()
            assertTrue(has(TitleTabsTags.extrasHeading(0)) && has(TitleTabsTags.extrasHeading(1)) && has(TitleTabsTags.extrasHeading(2)))
            onNodeWithTag(TitleTabsTags.extrasHeading(0), useUnmergedTree = true).assertTextEquals("Saltwind")
            onNodeWithTag(TitleTabsTags.extrasHeading(1), useUnmergedTree = true).assertTextEquals("Season 1")
            onNodeWithTag(TitleTabsTags.extrasHeading(2), useUnmergedTree = true).assertTextEquals("Season 2")
        }
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showSeries(series(listOf(x("own"), x("own2"))))
            waitForIdle()
            onNodeWithTag(TitleTabsTags.tab(TitleTab.EXTRAS)).performClick()
            waitForIdle()
            assertTrue(has(TitleTabsTags.extra("own")))
            assertTrue(!has(TitleTabsTags.extrasHeading(0)), "no heading for a series with only its own extras")
        }
    }

    @Test fun `a series' tabs are Episodes, Details, Extras`() {
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showSeries(series(listOf(x("own"))))
            waitForIdle()
            val tops = listOf(TitleTab.EPISODES, TitleTab.DETAILS, TitleTab.EXTRAS).map { onNodeWithTag(TitleTabsTags.tab(it)).fetchSemanticsNode().positionInRoot.x }
            assertEquals(tops.sorted(), tops, "left to right, in the settled order")
        }
    }

    @Test fun `playing a series' extra holds its card and Back opens the Extras tab on it`() {
        val target = SeriesReturnTarget()
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showSeries(series(listOf(x("own"), x("a", season = 1))), target = target)
            waitForIdle()
            onNodeWithTag(TitleTabsTags.tab(TitleTab.EXTRAS)).performClick()
            waitForIdle()
            onNodeWithTag(TitleTabsTags.extra("a")).performClick()
            waitForIdle()
        }
        val held = target.peek()
        assertTrue(held is SeriesReturnFocus.Extra && held.extraId == "a", "held: $held")
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showSeries(series(listOf(x("own"), x("a", season = 1))), target = target)
            waitForIdle()
            onNodeWithTag(TitleTabsTags.extra("a")).assertIsFocused()
        }
    }

    // ── the TV's keys and its window ──

    private fun SkikoComposeUiTest.press(from: String, key: Key) {
        onNodeWithTag(from, useUnmergedTree = true).performKeyInput { pressKey(key) }
        waitForIdle()
    }

    @Test fun `Down from the Extras tab enters the first card, arrows move inside the grid and Up from its first row returns to the tab`() {
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film((1..5).map { x("e$it") }))
            waitForIdle()
            onNodeWithTag(TitleTabsTags.tab(TitleTab.EXTRAS)).performClick()
            waitForIdle()
            press(TitleTabsTags.tab(TitleTab.EXTRAS), Key.DirectionDown)
            onNodeWithTag(TitleTabsTags.extra("e1")).assertIsFocused()
            press(TitleTabsTags.extra("e1"), Key.DirectionRight)
            onNodeWithTag(TitleTabsTags.extra("e2")).assertIsFocused()
            press(TitleTabsTags.extra("e2"), Key.DirectionDown)
            onNodeWithTag(TitleTabsTags.extra("e5")).assertIsFocused()   // the second row has one card: Down falls to its last
            press(TitleTabsTags.extra("e5"), Key.DirectionUp)
            onNodeWithTag(TitleTabsTags.extra("e1")).assertIsFocused()
            press(TitleTabsTags.extra("e1"), Key.DirectionLeft)
            onNodeWithTag(TitleTabsTags.extra("e1")).assertIsFocused()   // nothing wraps
            press(TitleTabsTags.extra("e1"), Key.DirectionUp)
            onNodeWithTag(TitleTabsTags.tab(TitleTab.EXTRAS)).assertIsFocused()
        }
    }

    @Test fun `on the TV a section's heading travels with its row to the window's top, even for the last section`() {
        val sections = (1..3).map { ExtraSection("Season $it", listOf(x("s$it", season = it))) }
        val frs = sections.flatMap { it.extras }.associate { it.id to FocusRequester() }
        runSkikoComposeUiTest(size = Size(1200f, 260f), density = Density(1f)) {
            setContent {
                CompositionLocalProvider(LocalLayoutFamily provides LayoutFamily.TV, LocalReducedMotion provides true) {
                    WithLocale("en") {
                        Box(Modifier.size(1200.dp, 260.dp)) { ExtrasTab(sections, frs, onUp = {}, window = 260.dp, onFocused = {}, onSelect = {}) }
                    }
                }
            }
            waitForIdle()
            fun headingTop(n: Int) = onNodeWithTag(TitleTabsTags.extrasHeading(n), useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y
            runOnIdle { frs.getValue("s2").requestFocus() }
            waitForIdle()
            assertTrue(headingTop(1) < 40f, "Season 2's heading is at the window's top, was ${headingTop(1)}")
            runOnIdle { frs.getValue("s3").requestFocus() }
            waitForIdle()
            assertTrue(headingTop(2) < 40f, "so is the last section's, past the end of the content, was ${headingTop(2)}")
            runOnIdle { frs.getValue("s1").requestFocus() }
            waitForIdle()
            assertTrue(headingTop(0) < 40f && headingTop(0) >= 0f, "and Up brings the first back, was ${headingTop(0)}")
        }
    }

    // ── the computer and the phone ──

    @Test fun `on the computer the cards are a grid of at least 240 px and a click plays`() {
        val played = mutableListOf<String>()
        runSkikoComposeUiTest(size = wide, density = Density(1f)) {
            showFilm(film((1..16).map { x("e$it") }), family = LayoutFamily.DESKTOP, played = played)
            waitForIdle()
            onNodeWithTag(TitleTabsTags.tab(TitleTab.EXTRAS)).performClick()
            waitForIdle()
            val nodes = (1..16).map { onNodeWithTag(TitleTabsTags.extra("e$it")).fetchSemanticsNode() }
            val rows = nodes.map { it.positionInRoot.y }.distinct()
            assertTrue(rows.size >= 2, "a long list runs onto more rows than one: $rows")
            val perRow = nodes.count { it.positionInRoot.y == nodes[0].positionInRoot.y }
            assertTrue(perRow in 2 until 16, "several across, not one column and not all: $perRow")
            assertTrue(nodes.all { it.size.width >= 240 }, "cards are at least 240 wide, was ${nodes.map { it.size.width }.distinct()}")
            onNodeWithTag(TitleTabsTags.extra("e3")).performClick()
            waitForIdle()
            assertEquals(listOf("e3"), played)
        }
    }

    @Test fun `on the phone the extras are list rows 102 dp tall and a tap plays`() {
        val played = mutableListOf<String>()
        runSkikoComposeUiTest(size = Size(412 * 2.625f, 900 * 2.625f), density = Density(2.625f)) {
            showFilm(film(listOf(x("e1", "A name long enough to wrap onto a second line of the list row, however wide"), x("e2"))), family = LayoutFamily.PHONE, handset = true, played = played)
            waitForIdle()
            onNodeWithTag(TitleTabsTags.tab(TitleTab.EXTRAS)).performClick()
            waitForIdle()
            val h = onNodeWithTag(TitleTabsTags.extra("e1")).fetchSemanticsNode().size.height
            assertTrue(kotlin.math.abs(h - 102 * 2.625f) <= 1f, "a row is 102 dp tall, was $h px")
            onNodeWithTag(TitleTabsTags.extra("e2")).performClick()
            waitForIdle()
            assertEquals(listOf("e2"), played)
        }
    }
}
