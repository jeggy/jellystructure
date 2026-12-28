package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.downloads.DownloadPhase
import dev.jellystructure.ravilo.ui.downloads.LocalDownloads
import dev.jellystructure.ravilo.ui.downloads.LocalDownloadsOff
import dev.jellystructure.ravilo.ui.downloads.PageRig
import dev.jellystructure.ravilo.ui.i18n.WithLocale
import dev.jellystructure.ravilo.ui.theme.LocalCompact
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.Episode
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.MovieDetail
import dev.jellystructure.shared.tv.NextAiring
import dev.jellystructure.shared.tv.Person
import dev.jellystructure.shared.tv.Season
import dev.jellystructure.shared.tv.SeriesDetail
import dev.jellystructure.shared.tv.TvApiError
import dev.jellystructure.shared.tv.TvTrailer
import kotlinx.coroutines.runBlocking
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-9839 (DEB-10127; FR-18 to FR-20, acceptance 13 to 19) — the film and series page on the phone. Every case is rendered through
 * [SeriesDetailLoaded] / [MovieDetailLoaded] as a handset, so what it holds is what a phone draws.
 */
@OptIn(ExperimentalTestApi::class, androidx.compose.ui.InternalComposeUiApi::class)
class PhoneTitlePageTest {
    private fun card(id: String, kind: MediaKind) = MediaCard(id = id, kind = kind, title = "Invented", year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null)

    private fun ep(s: Int, n: Int, runtime: Int = 40) =
        Episode(id = "s${s}e$n", episodeNumber = n, title = "Episode $n", runtime = runtime, overview = "An invented overview.", stillUrl = null, file = "/f/s${s}e$n.mkv", airDate = "2020-0$s-0$n")

    private fun person(i: Int, name: String = "Invented Person $i", role: String? = "Actor $i") = Person(id = "p$i", name = name, role = role, imageUrl = null)

    private fun series(
        seasons: Int = 2, perSeason: Int = 4, trailer: Boolean = false, startOver: Boolean = false, shuffle: Boolean = false,
        cast: List<Person> = emptyList(), related: Int = 0, nextAiring: NextAiring? = null, languages: Boolean = true,
    ) = SeriesDetail(
        card = card("s1", MediaKind.SERIES), synopsis = "An invented synopsis that is long enough to be cut at two lines of the hero, so Details shows it whole.",
        seasons = (1..seasons).map { s -> Season(index = s, name = "Season $s", episodes = (1..perSeason).map { ep(s, it) }) },
        genres = listOf("Drama", "Comedy"), audioLanguages = if (languages) listOf("en", "da") else emptyList(), subtitleLanguages = if (languages) listOf("en") else emptyList(),
        cast = cast, related = (1..related).map { card("r$it", MediaKind.MOVIE) },
        startOver = startOver, shuffle = shuffle, trailer = if (trailer) TvTrailer("youtube", "abc") else null, nextAiring = nextAiring,
    )

    /** S01 watched, S02E01 and E02 watched, S02E03 20 % in (40 min long: 32 min left). */
    private fun inProgress(d: SeriesDetail): Map<String, CardPlayState> = buildMap {
        d.seasons.first().episodes.forEach { put(it.id, CardPlayState(played = true)) }
        put("s2e1", CardPlayState(played = true)); put("s2e2", CardPlayState(played = true))
        put("s2e3", CardPlayState(resumeMs = 480_000, playedPct = 0.2f))
        put(d.card.id, CardPlayState(continueEpisodeId = "s2e3", inContinue = true))
    }

    private fun allWatched(d: SeriesDetail): Map<String, CardPlayState> =
        d.seasons.flatMap { it.episodes }.associate { it.id to CardPlayState(played = true) } + (d.card.id to CardPlayState())

    private fun film(trailer: Boolean = true, cast: List<Person> = emptyList(), related: Int = 0) = MovieDetail(
        card = card("m1", MediaKind.MOVIE), synopsis = "An invented synopsis.", runtime = 100, cast = cast, related = (1..related).map { card("r$it", MediaKind.MOVIE) },
        genres = listOf("Drama"), audioLanguages = listOf("en"), subtitleLanguages = listOf("en"), trailer = if (trailer) TvTrailer("youtube", "abc") else null,
    )

    private fun SkikoComposeUiTest.showSeries(w: Int, h: Int, lang: String, d: SeriesDetail, overlay: Map<String, CardPlayState>, rig: PageRig? = null, onCast: ((Person, String) -> Unit)? = null) = setContent {
        CompositionLocalProvider(LocalCompact provides true, LocalHandset provides true, LocalDownloads provides rig?.controller) {
            WithLocale(lang) {
                Box(Modifier.size(w.dp, h.dp)) {
                    SeriesDetailLoaded(
                        wireDetail = d, overlay = overlay, onBack = {}, onPlay = {}, onMarkEpisode = { _, _ -> }, onMarkFavorite = {}, onRelatedSelect = {},
                        onCastSelect = onCast, onGenreSelect = null, displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null,
                    )
                }
            }
        }
    }

    private fun SkikoComposeUiTest.showFilm(w: Int, h: Int, lang: String, d: MovieDetail, overlay: Map<String, CardPlayState>, rig: PageRig? = null, onAnother: (() -> Unit)? = null, off: Boolean = false) = setContent {
        CompositionLocalProvider(LocalCompact provides true, LocalHandset provides true, LocalDownloads provides rig?.controller, LocalDownloadsOff provides off) {
            WithLocale(lang) {
                Box(Modifier.size(w.dp, h.dp)) {
                    MovieDetailLoaded(
                        detail = d, overlay = overlay, onBack = {}, onPlay = {}, onMarkPlayed = {}, onMarkFavorite = {}, onRelatedSelect = {},
                        onCastSelect = null, onGenreSelect = null, displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null, onAnother = onAnother,
                    )
                }
            }
        }
    }

    private fun SkikoComposeUiTest.bounds(tag: String) = onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    private fun SkikoComposeUiTest.has(tag: String) = onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.dp(px: Float) = px / density.density
    private fun SemanticsNodeInteraction.assertTextIs(expected: String) {
        val said = fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
        assertEquals(expected, said)
    }

    // ── acceptance 13: a series in progress opens with all of these on the first screen ──

    private fun firstScreen(w: Int, h: Int) = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(w * 2.625f, h * 2.625f), density = Density(2.625f)) {
        val d = series()
        showSeries(w, h, "en", d, inProgress(d))
        waitForIdle()
        val screen = h * density.density
        val play = bounds(SeriesDetailTags.PLAY)
        val myList = bounds(PhoneTitleTags.MY_LIST)
        val more = bounds(PhoneTitleTags.MORE)
        assertTrue(abs(play.top - myList.top) < 1f && abs(play.top - more.top) < 1f, "Resume, ＋ and ⋯ are on one line")
        assertTrue(more.left > myList.left && myList.left > play.right, "Resume · ＋ · ⋯, in that order")
        val minutes = bounds(PhoneTitleTags.MINUTES)
        assertTrue(minutes.top >= play.bottom, "the minutes are under the line")
        val tabs = bounds(PhoneTitleTags.TAB_ROW)
        val season = bounds(PhoneTitleTags.SEASON_LINE)
        val card = bounds(SeriesDetailTags.card("s2e1"))   // FR-26 — the list starts at the season's first episode, not at the primary's own
        assertTrue(tabs.bottom <= screen && season.bottom <= screen, "the tab row and the season line are on the first screen")
        assertTrue(card.top < screen, "the top of the first row is on the first screen: ${card.top} of $screen")
        assertTrue(abs(dp(play.height) - 52f) < 0.6f, "the primary is 52 dp tall: ${dp(play.height)}")
        assertTrue(abs(dp(myList.width) - 52f) < 0.6f && abs(dp(myList.height) - 52f) < 0.6f, "an icon button is 52 × 52 dp")
        assertTrue(abs(dp(myList.left - play.right) - 8f) < 0.6f && abs(dp(more.left - myList.right) - 8f) < 0.6f, "the buttons are 8 dp apart")
        assertTrue(abs(dp(play.width) - (w - 40 - 2 * 60).toFloat()) < 0.8f, "the primary takes the rest of the line: ${dp(play.width)} dp at $w")
        assertTrue(!has(TitleTabsTags.STATUS), "no status line on a series in progress")
    }

    @Test fun `a series in progress opens with the hero, the primary line, the tab row, the season line and a row, at 412 dp`() = firstScreen(412, 914)
    @Test fun `a series in progress opens with the hero, the primary line, the tab row, the season line and a row, at 360 dp`() = firstScreen(360, 800)

    @Test fun `the hero is about 330 dp and the primary line is under it`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 914 * 2.625f), density = Density(2.625f)) {
        val d = series()
        showSeries(412, 914, "en", d, inProgress(d))
        waitForIdle()
        val play = bounds(SeriesDetailTags.PLAY)
        assertTrue(abs(dp(play.top) - (PhoneLine.HERO + 18f)) < 1f, "the primary line starts 18 dp under a 330 dp hero: ${dp(play.top)}")
    }

    // ── acceptance 19: the label, with the minutes under the line ──

    @Test fun `at 360 dp in Danish Fortsæt · S02E03 fits whole beside the two icon buttons, with the minutes under the line`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(360 * 2.625f, 800 * 2.625f), density = Density(2.625f)) {
        val d = series()
        showSeries(360, 800, "da", d, inProgress(d))
        waitForIdle()
        val play = bounds(SeriesDetailTags.PLAY)
        val text = bounds(PhoneTitleTags.PRIMARY_TEXT)
        assertTrue(text.left >= play.left && text.right <= play.right, "the label is inside the button, whole")
        assertTrue(!has(PhoneTitleTags.PRIMARY_VERB), "one line")
        onNodeWithTag(PhoneTitleTags.PRIMARY_TEXT, useUnmergedTree = true).assertTextIs("Fortsæt · S02E03")
        onNodeWithTag(PhoneTitleTags.MINUTES, useUnmergedTree = true).assertTextIs("32 min tilbage")
        assertTrue(bounds(PhoneTitleTags.MINUTES).top >= play.bottom)
    }

    @Test fun `at 360 dp in Faroese Byrja av nýggjum and S01E01 go on two lines inside the button, the code whole`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(360 * 2.625f, 800 * 2.625f), density = Density(2.625f)) {
        val d = series(trailer = true, startOver = true)
        showSeries(360, 800, "fo", d, allWatched(d))
        waitForIdle()
        val play = bounds(SeriesDetailTags.PLAY)
        assertTrue(has(PhoneTitleTags.PRIMARY_VERB) && has(PhoneTitleTags.PRIMARY_CODE), "the verb and the code are two lines")
        assertTrue(!has(PhoneTitleTags.PRIMARY_TEXT), "not one line")
        val verb = bounds(PhoneTitleTags.PRIMARY_VERB)
        val code = bounds(PhoneTitleTags.PRIMARY_CODE)
        onNodeWithTag(PhoneTitleTags.PRIMARY_VERB, useUnmergedTree = true).assertTextIs("Byrja av nýggjum")
        onNodeWithTag(PhoneTitleTags.PRIMARY_CODE, useUnmergedTree = true).assertTextIs("S01E01")
        assertTrue(code.top >= verb.bottom - 1f, "the code is under the verb")
        assertTrue(code.left >= play.left && code.right <= play.right && code.bottom <= play.bottom && verb.top >= play.top, "both lines are inside the button")
        assertTrue(!has(PhoneTitleTags.MINUTES), "a finished series has no minutes line")
    }

    // ── acceptance 14: the season line ──

    @Test fun `at 360 dp in Faroese the season line fits on one line with the control, the count and both buttons`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(360 * 2.625f, 800 * 2.625f), density = Density(2.625f)) {
        setContent {
            CompositionLocalProvider(LocalCompact provides true) {
                WithLocale("fo") {
                    Box(Modifier.size(360.dp, 100.dp)) {
                        PhoneSeasonLine("Sesong 2", "3 av 10 sædd", {}, "Tak røðina niður", {}, "Blanda", {})
                    }
                }
            }
        }
        waitForIdle()
        val line = bounds(PhoneTitleTags.SEASON_LINE)
        listOf(TitleTabsTags.SEASON_CONTROL, PhoneTitleTags.DOWNLOAD_SEASON, PhoneTitleTags.SHUFFLE).forEach { tag ->
            val b = bounds(tag)
            assertTrue(b.left >= line.left && b.right <= line.right, "$tag is inside the line")
            assertTrue(b.top >= line.top && b.bottom <= line.bottom, "$tag is on the one line")
        }
        assertTrue(bounds(PhoneTitleTags.DOWNLOAD_SEASON).right <= bounds(PhoneTitleTags.SHUFFLE).left + 1f, "Download season first, then Shuffle")
    }

    @Test fun `on Season 14 at 360 dp the count gives way and both buttons stay, and at 412 dp the count is back`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 800 * 2.625f), density = Density(2.625f)) {
        var w by androidx.compose.runtime.mutableStateOf(360)
        setContent {
            CompositionLocalProvider(LocalCompact provides true) {
                WithLocale("en") {
                    Box(Modifier.size(w.dp, 100.dp)) { PhoneSeasonLine(if (w == 360) "Season 14" else "Season 2", "3 of 10 watched", {}, "Download season", {}, "Shuffle", {}) }
                }
            }
        }
        waitForIdle()
        assertTrue(!has(PhoneTitleTags.SEASON_COUNT), "the count gave way at 360 dp")
        assertTrue(has(TitleTabsTags.SEASON_CONTROL) && has(PhoneTitleTags.DOWNLOAD_SEASON) && has(PhoneTitleTags.SHUFFLE), "the control and both buttons stay")
        val line = bounds(PhoneTitleTags.SEASON_LINE)
        assertTrue(bounds(PhoneTitleTags.SHUFFLE).right <= line.right, "Shuffle is inside the line")
        w = 412; waitForIdle()
        assertTrue(has(PhoneTitleTags.SEASON_COUNT), "the count shows at 412 dp")
    }

    @Test fun `each round button is a 44 dp circle in a 48 dp hit area and is named for a screen reader`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 400 * 2.625f), density = Density(2.625f)) {
        setContent { CompositionLocalProvider(LocalCompact provides true) { WithLocale("en") { Box(Modifier.size(412.dp, 100.dp)) { PhoneSeasonLine("Season 2", null, {}, "Download season", {}, "Shuffle", {}) } } } }
        waitForIdle()
        listOf(PhoneTitleTags.DOWNLOAD_SEASON to "Download season", PhoneTitleTags.SHUFFLE to "Shuffle").forEach { (tag, name) ->
            val b = bounds(tag)
            assertTrue(abs(dp(b.width) - 48f) < 0.6f && abs(dp(b.height) - 48f) < 0.6f, "$tag has a 48 dp hit area")
            onNodeWithTag(tag, useUnmergedTree = true).assertContentDescriptionEquals(name)
        }
    }

    // ── acceptance 15: a film's primary line, the five download states ──

    private fun filmWith(phase: DownloadPhase?, lang: String = "en", w: Int = 360, mutate: (PageRig) -> Unit = {}): SkikoComposeUiTest.() -> Unit = {
        val rig = PageRig().also { if (phase != null) it.add("alice", "m1", phase, 1_000_000L, kind = "movie") }.also(mutate)
        showFilm(w, 800, lang, film(), mapOf("m1" to CardPlayState(favorite = false)), rig)
    }

    @Test fun `a film's primary line is Play then My List, Download and More as icon buttons, each named`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(360 * 2.625f, 800 * 2.625f), density = Density(2.625f)) {
        filmWith(null)()
        waitForIdle()
        val play = bounds("movie-play")
        val tags = listOf(PhoneTitleTags.MY_LIST, PhoneTitleTags.DOWNLOAD, PhoneTitleTags.MORE)
        tags.fold(play.right) { prev, tag ->
            val b = bounds(tag)
            assertTrue(b.left > prev - 0.5f && abs(b.top - play.top) < 1f, "$tag follows on the same line")
            b.right
        }
        assertTrue(abs(dp(play.width) - 140f) < 1.3f, "the primary is 140 dp at 360: ${dp(play.width)}")
        onNodeWithTag(PhoneTitleTags.MY_LIST, useUnmergedTree = true).assertContentDescriptionEquals("My List")
        onNodeWithTag(PhoneTitleTags.DOWNLOAD, useUnmergedTree = true).assertContentDescriptionEquals("Download")
        onNodeWithTag(PhoneTitleTags.MORE, useUnmergedTree = true).assertContentDescriptionEquals("More")
    }

    @Test fun `the Download button speaks each state's word, and the percent goes on the line under the primary line`() {
        listOf(
            DownloadPhase.None to "Download", DownloadPhase.Queued to "Queued", DownloadPhase.Running(42) to "42 %",
            DownloadPhase.Downloaded to "Downloaded", DownloadPhase.Failed(500) to "Retry",
        ).forEach { (phase, word) ->
            runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 800 * 2.625f), density = Density(2.625f)) {
                filmWith(phase, w = 412)()
                waitForIdle()
                onNodeWithTag(PhoneTitleTags.DOWNLOAD, useUnmergedTree = true).assertContentDescriptionEquals(word)
                when (phase) {
                    is DownloadPhase.Running -> {
                        onNodeWithTag(PhoneTitleTags.STATUS, useUnmergedTree = true).assertTextIs("42 %")
                        assertTrue(bounds(PhoneTitleTags.STATUS).top >= bounds("movie-play").bottom, "the percent is under the line")
                    }
                    is DownloadPhase.Failed -> onNodeWithTag(PhoneTitleTags.STATUS, useUnmergedTree = true).assertTextIs("The download didn't finish")
                    else -> assertTrue(!has(PhoneTitleTags.STATUS), "$word: nothing to say under the line")
                }
            }
        }
    }

    @Test fun `More opens the sheet with Trailer first, then Mark Watched`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 800 * 2.625f), density = Density(2.625f)) {
        filmWith(null, w = 412)()
        waitForIdle()
        onNodeWithTag(PhoneTitleTags.MORE).performClick()
        waitForIdle()
        val trailer = bounds(TitleTabsTags.TRAILER)
        val mark = bounds(TitleTabsTags.MORE_MARK)
        assertTrue(trailer.top < mark.top, "Trailer is the first row, Mark Watched the second")
    }

    // ── acceptance 16: a viewer who may not download ──

    private fun denied(): PageRig = PageRig().also { rig ->
        rig.api.optionsError = TvApiError.Http(403, "no")
        runBlocking { runCatching { rig.controller.options("m1", null) } }
    }

    @Test fun `a film for a viewer who may not download has no Download button and says why under the line`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 800 * 2.625f), density = Density(2.625f)) {
        showFilm(412, 800, "en", film(), emptyMap(), denied())
        waitForIdle()
        assertTrue(!has(PhoneTitleTags.DOWNLOAD), "no Download button")
        onNodeWithTag(PhoneTitleTags.NOT_ALLOWED, useUnmergedTree = true).assertTextIs("Downloading isn't switched on for your account.")
        assertTrue(bounds(PhoneTitleTags.NOT_ALLOWED).top >= bounds("movie-play").bottom)
        assertTrue(has(PhoneTitleTags.MY_LIST) && has(PhoneTitleTags.MORE))
    }

    @Test fun `a film for a viewer the config says is switched off has no Download button and says why, with no controller at all`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(360 * 2.625f, 800 * 2.625f), density = Density(2.625f)) {
        showFilm(360, 800, "en", film(), emptyMap(), rig = null, off = true)
        waitForIdle()
        assertTrue(!has(PhoneTitleTags.DOWNLOAD), "no Download button")
        onNodeWithTag(PhoneTitleTags.NOT_ALLOWED, useUnmergedTree = true).assertTextIs("Downloading isn't switched on for your account.")
        assertTrue(bounds(PhoneTitleTags.NOT_ALLOWED).top >= bounds("movie-play").bottom)
        assertTrue(has(PhoneTitleTags.MY_LIST) && has(PhoneTitleTags.MORE))
    }

    @Test fun `a film with no controller and no switched-off flag says nothing about downloads`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(360 * 2.625f, 800 * 2.625f), density = Density(2.625f)) {
        showFilm(360, 800, "en", film(), emptyMap())
        waitForIdle()
        assertTrue(!has(PhoneTitleTags.DOWNLOAD) && !has(PhoneTitleTags.NOT_ALLOWED))
    }

    @Test fun `a series for a viewer who may not download has no Download season and no control under its cards, and Shuffle is the same button`() {
        val d = series(perSeason = 9, shuffle = true)
        val overlay = inProgress(d)
        fun run(rig: PageRig?, check: SkikoComposeUiTest.() -> Float) = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 914 * 2.625f), density = Density(2.625f)) {
            showSeries(412, 914, "en", d, overlay, rig); waitForIdle(); check()
        }
        val withDownloads = run(PageRig()) {
            assertTrue(has(PhoneTitleTags.DOWNLOAD_SEASON), "a viewer who may has Download season")
            bounds(PhoneTitleTags.SHUFFLE).width
        }
        val without = run(denied()) {
            assertTrue(!has(PhoneTitleTags.DOWNLOAD_SEASON), "no Download season")
            assertTrue(onAllNodesWithTag(PhoneTitleTags.EPISODE_LINE, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(), "the line under a card keeps its toggle")
            assertTrue(!has(dev.jellystructure.ravilo.ui.downloads.EpisodeDownloadTags.control("s2e3")), "no control under its cards")
            bounds(PhoneTitleTags.SHUFFLE).width
        }
        assertEquals(withDownloads, without, "Shuffle is the same icon button with and without downloads")
    }

    @Test fun `with no downloads on the server the season line has the control, the count and Shuffle, and the line under a row holds the toggle alone, at its start`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 914 * 2.625f), density = Density(2.625f)) {
        val d = series(perSeason = 9, shuffle = true)
        showSeries(412, 914, "en", d, inProgress(d))
        waitForIdle()
        assertTrue(has(TitleTabsTags.SEASON_CONTROL) && has(PhoneTitleTags.SEASON_COUNT) && has(PhoneTitleTags.SHUFFLE) && !has(PhoneTitleTags.DOWNLOAD_SEASON))
        val toggle = bounds(SeriesDetailTags.toggle("s2e1"))
        val line = onAllNodes(hasTestTag(PhoneTitleTags.EPISODE_LINE), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }.first { toggle.center.y in it.top..it.bottom }
        assertTrue(abs(toggle.left - line.left) < 1.5f, "the toggle is at the line's start")
        assertTrue(abs(dp(line.height) - 48f) < 0.6f && abs(dp(line.width) - (412 - 40).toFloat()) < 1.3f, "the line is the list's width (372 dp) × 48 dp: ${dp(line.width)} × ${dp(line.height)}")
    }

    // ── acceptance 17: the tab row sticks, and a short tab does not move the page ──

    @Test fun `scrolling sticks the tab row under the top bar, and opening a short tab from there does not move it`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 700 * 2.625f), density = Density(2.625f)) {
        val d = series()
        showSeries(412, 700, "en", d, inProgress(d))
        waitForIdle()
        val rest = bounds(PhoneTitleTags.TAB_ROW).top
        onRoot().performTouchInput { swipeUp() }
        waitForIdle()
        val stuck = bounds(PhoneTitleTags.TAB_ROW).top
        assertTrue(stuck < rest, "the page scrolled: $rest to $stuck")
        assertTrue(dp(stuck) in 40f..120f, "the row rests under the top bar, not at the screen's edge: ${dp(stuck)} dp")
        onNodeWithTag(TitleTabsTags.tab(TitleTab.DETAILS)).performClick()
        waitForIdle()
        assertTrue(abs(bounds(PhoneTitleTags.TAB_ROW).top - stuck) < 1f, "the row did not move")
        assertTrue(has(TitleTabsTags.DETAILS), "Details is open")
    }

    // ── acceptance 18: the season sheet ──

    @Test fun `a tap on Season 2 opens the season sheet and a tap on Season 1 shows Season 1 and closes it`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 914 * 2.625f), density = Density(2.625f)) {
        val d = series()
        showSeries(412, 914, "en", d, inProgress(d))
        waitForIdle()
        onNodeWithText("Season 2", useUnmergedTree = true).assertExists()
        onNodeWithTag(TitleTabsTags.SEASON_CONTROL, useUnmergedTree = true).performClick()
        waitForIdle()
        assertTrue(has(PhoneTitleTags.SEASON_SHEET), "the sheet is open")
        onNodeWithTag(TitleTabsTags.seasonRow(0), useUnmergedTree = true).performClick()
        waitForIdle()
        onNodeWithText("Season 1", useUnmergedTree = true).assertExists()
        assertTrue(has(SeriesDetailTags.card("s1e1")), "Season 1's first row is in the list")
    }

    // ── DEB-10872 (DEB-10830) — FR-22: the flags in the hero ──

    @Test fun `the hero has the flags line under the meta line as one sentence, and the tab row stays where it was`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 915 * 2.625f), density = Density(2.625f)) {
        val withFlags = series()
        showSeries(412, 915, "en", withFlags, inProgress(withFlags))
        waitForIdle()
        assertTrue(has(TitleTabsTags.FLAGS), "the flags line is drawn")
        val said = onNodeWithTag(TitleTabsTags.FLAGS, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.joinToString(" ")
        assertEquals("Audio: English, Danish. Subtitles: English.", said)
        val flags = bounds(TitleTabsTags.FLAGS)
        assertTrue(dp(flags.bottom) <= PhoneLine.HERO, "the line is inside the 330 dp hero: ${dp(flags.bottom)}")
        assertTrue(dp(flags.height) in 16f..22f, "one line of 16 dp flags: ${dp(flags.height)}")
        val tabRowWith = bounds(PhoneTitleTags.TAB_ROW).top
        assertTrue(dp(bounds(PhoneTitleTags.TAB_ROW).bottom) <= 559f, "the tab row is on the first screen at 465–559 dp: ${dp(tabRowWith)}")
    }

    @Test fun `a title with no language at all has no flags line, and the tab row is where the line's absence leaves it`() {
        fun tabTop(languages: Boolean): Float {
            var top = 0f
            runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 915 * 2.625f), density = Density(2.625f)) {
                val d = series(languages = languages)
                showSeries(412, 915, "en", d, inProgress(d))
                waitForIdle()
                assertEquals(languages, has(TitleTabsTags.FLAGS))
                top = bounds(PhoneTitleTags.TAB_ROW).top
            }
            return top
        }
        assertEquals(tabTop(languages = true), tabTop(languages = false), "the hero is 330 dp either way, so the line moves the text up, not the tab row down")
    }

    @Test fun `a film's hero has the flags line too`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(360 * 2.625f, 800 * 2.625f), density = Density(2.625f)) {
        showFilm(360, 800, "en", film(), emptyMap())
        waitForIdle()
        assertTrue(has(TitleTabsTags.FLAGS))
        assertTrue(bounds(TitleTabsTags.FLAGS).right <= bounds(PhoneTitleTags.TAB_ROW).right, "it fits the line at 360 dp, fewer flags rather than clipped")
    }

    // ── FR-23: the tab order ──

    @Test fun `a series' tabs read Episodes, Details, Cast and Crew, More Like This and it opens on Episodes`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 914 * 2.625f), density = Density(2.625f)) {
        val d = series(cast = listOf(person(1)), related = 3)
        showSeries(412, 914, "en", d, inProgress(d))
        waitForIdle()
        val lefts = listOf(TitleTab.EPISODES, TitleTab.DETAILS, TitleTab.CAST, TitleTab.RELATED).map { bounds(TitleTabsTags.tab(it)).left }
        assertEquals(lefts.sorted(), lefts, "in that order along the row")
        onNodeWithTag(TitleTabsTags.tab(TitleTab.EPISODES), useUnmergedTree = true).assertIsSelected()
        assertTrue(has(PhoneTitleTags.SEASON_LINE), "Episodes is open")
    }

    // ── FR-29: About before the languages, on one edge ──

    private fun aboutOrder(w: Int) = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(w * 2.625f, 1400 * 2.625f), density = Density(2.625f)) {
        val d = film().copy(
            genres = listOf("Drama", "Comedy"), audioLanguages = listOf("en", "da"), subtitleLanguages = listOf("en", "da", "fo"),
            about = dev.jellystructure.shared.tv.AboutFacts(runtimeMin = 100, released = "2020-01-02"),
        )
        showFilm(w, 1400, "en", d, emptyMap())
        waitForIdle()
        val about = bounds(TitleTabsTags.ABOUT)
        val audio = onNodeWithText("AUDIO", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val subs = onNodeWithText("SUBTITLES", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val chip = bounds(PhoneTitleTags.genre("Drama"))
        assertTrue(about.top < audio.top && audio.top < subs.top, "About, then Audio, then Subtitles")
        assertTrue(abs(dp(about.left) - dp(audio.left)) < 1f, "About on the Audio label's edge")
        assertTrue(abs(dp(about.left) - dp(chip.left)) < 1f, "About on the first genre chip's edge")
    }

    @Test fun `About comes before Audio and Subtitles on the tab's one left edge, at 412 dp`() = aboutOrder(412)
    @Test fun `About comes before Audio and Subtitles on the tab's one left edge, at 360 dp`() = aboutOrder(360)

    @Test fun `a series' watched count is above About`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 1400 * 2.625f), density = Density(2.625f)) {
        val d = series().copy(about = dev.jellystructure.shared.tv.AboutFacts(seasons = 2, episodes = 8))
        showSeries(412, 1400, "en", d, inProgress(d))
        waitForIdle()
        onNodeWithTag(TitleTabsTags.tab(TitleTab.DETAILS), useUnmergedTree = true).performClick()
        waitForIdle()
        val count = onAllNodesWithText("watched", substring = true, ignoreCase = true, useUnmergedTree = true).fetchSemanticsNodes()
            .map { it.boundsInRoot }.filter { it.top > bounds(TitleTabsTags.tab(TitleTab.DETAILS)).bottom }
        assertTrue(count.isNotEmpty() && count.first().top < bounds(TitleTabsTags.ABOUT).top, "the count is above About")
    }

    @Test fun `a film opens on Details`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 914 * 2.625f), density = Density(2.625f)) {
        showFilm(412, 914, "en", film(cast = listOf(person(1)), related = 3), emptyMap())
        waitForIdle()
        onNodeWithTag(TitleTabsTags.tab(TitleTab.DETAILS), useUnmergedTree = true).assertIsSelected()
        assertTrue(has(TitleTabsTags.DETAILS), "Details is open")
        assertTrue(bounds(TitleTabsTags.tab(TitleTab.DETAILS)).left < bounds(TitleTabsTags.tab(TitleTab.CAST)).left && bounds(TitleTabsTags.tab(TitleTab.CAST)).left < bounds(TitleTabsTags.tab(TitleTab.RELATED)).left)
    }

    // ── FR-26: the episodes are a list ──

    @Test fun `the Episodes tab is a vertical list from the season's first episode, UP NEXT on the resumed row, FR-19's line under each row across the list's width`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 1400 * 2.625f), density = Density(2.625f)) {
        val d = series()
        showSeries(412, 1400, "en", d, inProgress(d))
        waitForIdle()
        val rows = (1..4).map { bounds(SeriesDetailTags.card("s2e$it")) }
        rows.zipWithNext().forEach { (a, b) -> assertTrue(b.top >= a.bottom - 1f && abs(a.left - b.left) < 1f, "rows stack downwards at one left edge") }
        assertTrue(bounds(PhoneTitleTags.SEASON_LINE).bottom <= rows.first().top, "the list starts under the season line, at Season 2's first episode")
        assertTrue(abs(dp(rows.first().left) - 20f) < 1f, "inside the gutter")
        val lines = onAllNodes(hasTestTag(PhoneTitleTags.EPISODE_LINE), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }
        assertEquals(4, lines.size, "one line under each row")
        lines.forEach { assertTrue(abs(dp(it.width) - 372f) < 1.3f && abs(dp(it.height) - 48f) < 0.6f, "372 × 48 dp: ${dp(it.width)} × ${dp(it.height)}") }
        val ribbon = onAllNodesWithText("UP NEXT", useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }
        assertEquals(1, ribbon.size, "one UP NEXT")
        val resumed = bounds(SeriesDetailTags.card("s2e3"))
        assertTrue(ribbon.single().top >= resumed.top && ribbon.single().bottom <= resumed.bottom, "on the row of S02E03")
        assertTrue(has(SeriesDetailTags.toggle("s2e3")) && has(SeriesDetailTags.toggle("s2e4")), "each row has its Watched toggle")
    }

    @Test fun `a row reads S02E03 and its title, the runtime and the air date, and two lines of overview`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 1400 * 2.625f), density = Density(2.625f)) {
        val d = series()
        showSeries(412, 1400, "en", d, inProgress(d))
        waitForIdle()
        onNodeWithText("S02E03 · Episode 3", useUnmergedTree = true).assertExists()
        assertTrue(onAllNodesWithText("An invented overview.", useUnmergedTree = true, substring = true).fetchSemanticsNodes().size >= 4, "each row has its overview")
        assertTrue(onAllNodesWithText("40 min", useUnmergedTree = true, substring = true).fetchSemanticsNodes().isNotEmpty(), "the runtime is on the second line")
    }

    @Test fun `the Coming row is the list's last, text with no line under it and no tap`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 1400 * 2.625f), density = Density(2.625f)) {
        val d = series(nextAiring = NextAiring(season = 3, episode = 1, title = "Invented Premiere", airDate = "2099-01-03"))
        showSeries(412, 1400, "en", d, inProgress(d))
        waitForIdle()
        assertTrue(has(TitleTabsTags.COMING), "the Coming row is drawn")
        val said = onNodeWithTag(TitleTabsTags.COMING, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()
        assertTrue(said.startsWith("Coming ") && "S03E01" in said && "Invented Premiere" in said, "read whole: $said")
        val coming = bounds(TitleTabsTags.COMING)
        assertTrue(coming.top >= bounds(SeriesDetailTags.card("s2e4")).bottom, "after the last episode")
        val lines = onAllNodes(hasTestTag(PhoneTitleTags.EPISODE_LINE), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }
        assertTrue(lines.none { it.top >= coming.top }, "no line under it")
        onNodeWithTag(TitleTabsTags.COMING, useUnmergedTree = true).assertHasNoClickAction()
    }

    // ── FR-24: More Like This three across, Cast & Crew a list ──

    @Test fun `More Like This is posters three across at 412 dp, 116 dp wide`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 1400 * 2.625f), density = Density(2.625f)) {
        val d = series(related = 7)
        showSeries(412, 1400, "en", d, inProgress(d))
        waitForIdle()
        onNodeWithTag(TitleTabsTags.tab(TitleTab.RELATED)).performClick()
        waitForIdle()
        val tiles = (1..7).map { bounds(TitleTabsTags.related("r$it")) }
        assertTrue(abs(tiles[0].top - tiles[1].top) < 1f && abs(tiles[1].top - tiles[2].top) < 1f, "three on the first row")
        assertTrue(tiles[3].top > tiles[0].bottom - 1f && abs(tiles[3].left - tiles[0].left) < 1f, "the fourth starts the second row")
        assertTrue(tiles[6].top > tiles[3].bottom - 1f, "the seventh is alone on the third row")
        assertTrue(tiles[0].left < tiles[1].left && tiles[1].left < tiles[2].left)
        assertTrue(abs(dp(tiles[0].width) - 116f) < 1.3f, "116 dp wide: ${dp(tiles[0].width)}")
        assertTrue(dp(tiles[2].right) <= 412f - 20f + 1f, "inside the gutter")
    }

    @Test fun `at 360 dp More Like This still fits three across inside the gutter`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(360 * 2.625f, 1400 * 2.625f), density = Density(2.625f)) {
        showFilm(360, 1400, "en", film(related = 4), emptyMap())
        waitForIdle()
        onNodeWithTag(TitleTabsTags.tab(TitleTab.RELATED)).performClick()
        waitForIdle()
        val tiles = (1..3).map { bounds(TitleTabsTags.related("r$it")) }
        assertTrue(abs(tiles[0].top - tiles[2].top) < 1f, "three on a row")
        assertTrue(dp(tiles[2].right) <= 360f - 20f + 1f && dp(tiles[0].left) >= 19f, "inside the gutter")
        assertTrue(bounds(TitleTabsTags.related("r4")).top > tiles[0].bottom - 1f, "the fourth is on the next row")
    }

    @Test fun `Cast and Crew is a list of 64 dp rows with whole names and roles, and a tap opens the person`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(360 * 2.625f, 1400 * 2.625f), density = Density(2.625f)) {
        val people = listOf(person(1, "Sunneva Ellefsen", "Cinematographer"), person(2, "Invented Person", "Actor"))
        val opened = mutableListOf<String>()
        val d = series(cast = people)
        showSeries(360, 1400, "en", d, inProgress(d), onCast = { p, _ -> opened += p.id })
        waitForIdle()
        onNodeWithTag(TitleTabsTags.tab(TitleTab.CAST)).performClick()
        waitForIdle()
        val first = bounds(TitleTabsTags.cast("p1"))
        val second = bounds(TitleTabsTags.cast("p2"))
        assertTrue(abs(dp(first.height) - 64f) < 0.6f, "a 64 dp row: ${dp(first.height)}")
        assertTrue(second.top >= first.bottom - 1f && abs(first.left - second.left) < 1f, "rows run downwards")
        assertTrue(dp(first.width) >= 359f, "the row is the list's width")
        val name = bounds("Sunneva Ellefsen".let { TitleTabsTags.cast("p1") })
        onNodeWithText("Sunneva Ellefsen", useUnmergedTree = true).assertExists()
        onNodeWithText("Cinematographer", useUnmergedTree = true).assertExists()
        val nameBox = onNodeWithText("Sunneva Ellefsen", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val roleBox = onNodeWithText("Cinematographer", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(nameBox.right <= name.right && roleBox.right <= name.right, "whole, inside the row")
        assertTrue(roleBox.top >= nameBox.bottom - 1f, "the role is under the name")
        onNodeWithTag(TitleTabsTags.cast("p2")).performClick()
        assertEquals(listOf("p2"), opened)
    }

    // ── FR-26: the sideways swipe ──

    /** Puts a finger on the open tab's content near its top and drags it [fraction] of the width in [steps] steps of [stepMs] ms; [release] lifts it. */
    private fun SkikoComposeUiTest.drag(fraction: Float, left: Boolean = true, steps: Int = 10, stepMs: Long = 100, release: Boolean = true) {
        onNodeWithTag(PhoneTitleTags.TAB_BODY).performTouchInput {
            val w = width.toFloat()
            val sign = if (left) -1f else 1f
            down(Offset(if (left) w * 0.9f else w * 0.1f, 160f))
            repeat(steps) { moveBy(Offset(sign * w * fraction / steps, 0f), delayMillis = stepMs) }
            if (release) up()
        }
        waitForIdle()
    }

    private fun SkikoComposeUiTest.showThreeTabFilm() {
        showFilm(412, 914, "en", film(cast = listOf(person(1)), related = 3), emptyMap())
        waitForIdle()
    }

    @Test fun `a slow swipe left that lets go at two fifths of the width springs back and Details stays open`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 914 * 2.625f), density = Density(2.625f)) {
        showThreeTabFilm()
        val rest = bounds(TitleTabsTags.DETAILS).left
        drag(0.4f)
        onNodeWithTag(TitleTabsTags.tab(TitleTab.DETAILS), useUnmergedTree = true).assertIsSelected()
        assertTrue(has(TitleTabsTags.DETAILS) && !has(TitleTabsTags.cast("p1")), "Details is open, Cast & Crew was not kept")
        assertTrue(abs(bounds(TitleTabsTags.DETAILS).left - rest) < 1f, "the content is back at rest")
    }

    @Test fun `a slow swipe left past half opens Cast and Crew`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 914 * 2.625f), density = Density(2.625f)) {
        showThreeTabFilm()
        drag(0.7f)
        onNodeWithTag(TitleTabsTags.tab(TitleTab.CAST), useUnmergedTree = true).assertIsSelected()
        assertTrue(has(TitleTabsTags.cast("p1")) && !has(TitleTabsTags.DETAILS), "Cast & Crew is open, Details is gone")
        assertTrue(abs(bounds(TitleTabsTags.cast("p1")).left) < 1f, "and at rest, with no second move under it")
    }

    @Test fun `a short fast swipe is a fling and finishes`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 914 * 2.625f), density = Density(2.625f)) {
        showThreeTabFilm()
        drag(0.3f, steps = 3, stepMs = 15)
        onNodeWithTag(TitleTabsTags.tab(TitleTab.CAST), useUnmergedTree = true).assertIsSelected()
    }

    @Test fun `a swipe right goes back a tab`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 914 * 2.625f), density = Density(2.625f)) {
        showThreeTabFilm()
        onNodeWithTag(TitleTabsTags.tab(TitleTab.CAST)).performClick()
        waitForIdle()
        drag(0.7f, left = false)
        onNodeWithTag(TitleTabsTags.tab(TitleTab.DETAILS), useUnmergedTree = true).assertIsSelected()
    }

    @Test fun `the content follows the finger 1 to 1 with the neighbour beside it, and nothing fades`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 914 * 2.625f), density = Density(2.625f)) {
        showThreeTabFilm()
        fun x(tag: String) = onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.x   // not clipped to the screen, as boundsInRoot is
        val before = x(TitleTabsTags.DETAILS)
        drag(0.5f, release = false)
        val shift = x(TitleTabsTags.DETAILS) - before
        val w = 412f * density.density
        assertTrue(has(TitleTabsTags.cast("p1")), "Cast & Crew is beside it")
        assertTrue(shift < -0.3f * w && shift > -0.55f * w, "the content moved with the finger, less its touch slop: ${shift / w} of the width")
        assertTrue(abs(x(TitleTabsTags.cast("p1")) - (w + shift)) < 2f, "the neighbour sits one width to the right of the open content")
        onRoot().performTouchInput { up() }
    }

    @Test fun `from the first tab rightwards and the last tab leftwards the tab does not change`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 914 * 2.625f), density = Density(2.625f)) {
        showThreeTabFilm()
        val rest = bounds(TitleTabsTags.DETAILS).left
        drag(0.9f, left = false)   // Details is the first tab of a film
        onNodeWithTag(TitleTabsTags.tab(TitleTab.DETAILS), useUnmergedTree = true).assertIsSelected()
        assertTrue(abs(bounds(TitleTabsTags.DETAILS).left - rest) < 1f, "it sprang back")
        onNodeWithTag(TitleTabsTags.tab(TitleTab.RELATED)).performClick()
        waitForIdle()
        drag(0.9f, left = true, steps = 3, stepMs = 15)   // even a fling
        onNodeWithTag(TitleTabsTags.tab(TitleTab.RELATED), useUnmergedTree = true).assertIsSelected()
        assertTrue(has(TitleTabsTags.related("r1")))
    }

    @Test fun `a mostly vertical drag scrolls the page and does not change tab`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 700 * 2.625f), density = Density(2.625f)) {
        val d = series(related = 3)
        showSeries(412, 700, "en", d, inProgress(d))
        waitForIdle()
        val rest = bounds(PhoneTitleTags.TAB_ROW).top
        onNodeWithTag(PhoneTitleTags.TAB_BODY).performTouchInput {
            down(Offset(width * 0.5f, 300f))
            repeat(6) { moveBy(Offset(-6f, -160f), delayMillis = 20) }
            up()
        }
        waitForIdle()
        onNodeWithTag(TitleTabsTags.tab(TitleTab.EPISODES), useUnmergedTree = true).assertIsSelected()
        assertTrue(bounds(PhoneTitleTags.TAB_ROW).top < rest, "the page scrolled")
    }

    @Test fun `a tap on a word still opens its tab, and a tab row swipe does not change tab`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(412 * 2.625f, 914 * 2.625f), density = Density(2.625f)) {
        showThreeTabFilm()
        onNodeWithTag(PhoneTitleTags.TAB_ROW).performTouchInput { swipeLeft() }
        waitForIdle()
        onNodeWithTag(TitleTabsTags.tab(TitleTab.DETAILS), useUnmergedTree = true).assertIsSelected()
        onNodeWithTag(TitleTabsTags.tab(TitleTab.RELATED)).performClick()
        waitForIdle()
        onNodeWithTag(TitleTabsTags.tab(TitleTab.RELATED), useUnmergedTree = true).assertIsSelected()
        assertTrue(has(TitleTabsTags.related("r1")))
    }
}
