package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.ui.seams.CastLinkState
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.shared.tv.StreamTicket
import dev.jellystructure.shared.tv.TvApiClient
import dev.jellystructure.shared.tv.TvSegmentMarkers
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-10070 (DEB-9778 FR-6) — the calm player's paused page: it arrives [RaviloMotion.CALM_PAGE_AFTER_MS] after the last key while paused with
 * the chrome up; Back hides everything and cancels it for this pause; an arrow brings the chrome back and re-arms the wait; a Next-up card keeps
 * it away; a key while it is up acts as it would without it. The timer runs on the test clock, the keys are the real ones.
 */
@OptIn(ExperimentalTestApi::class)
class PlayerCalmPausedTest {
    private object NoHaptics : HapticFeedback { override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {} }

    private val ready = PlayerSessionState.Ready(StreamTicket(
        jellyfinBaseUrl = "", accessToken = "", itemId = "ep-1", container = "mkv", directPlay = true,
        hlsUrl = "/api/tv/stream/ep-1/master.m3u8", expiresAt = 0L,
    ))

    private fun entry(id: String, overview: String? = null, stills: List<String?> = listOf("/still/$id.jpg")) = PlayerEpisodeEntry(
        id = id, numberLabel = "1", title = "t-$id", kicker = "S01E01", durationLabel = "42m", progressPct = 0f, watched = false, stillUrls = stills, overview = overview,
    )

    /** A calm TV play of the first of two episodes, paused with the chrome up — the state a press of OK on ▶ leaves. */
    private fun state(film: FilmEnd = FilmEnd(), episodes: List<PlayerEpisodeEntry>? = listOf(entry("ep-1", "A detective returns home."), entry("ep-2")), calm: Boolean = true): PlayerScreenState {
        val client = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:1", { "token" }, platform = "tv")
        val inputs = PlayerScreenInputs(
            itemId = "ep-1", itemTitle = "t", itemKicker = null, nextEpisodeId = "ep-2", nextEpisodeLabel = "S01E02", nextEpisodeTitle = "Toka",
            episodes = episodes, currentEpIndex = 0, seriesId = null, originalLanguage = null, posterUrl = null, segments = TvSegmentMarkers(),
            logoUrl = null, logoInk = null, seriesName = null, resume = PlayerResumeStore("", {}), store = PlayerStore(client, boundsStart = false),
            onBack = {}, onNavigateToEpisode = {}, startAtMs = null, sessionState = ready, serverBaseUrl = "http://127.0.0.1:1",
            handset = false, lang = "en", nothingFollows = false, haptics = NoHaptics, castLink = CastLinkState.NONE, film = film,
        )
        return PlayerScreenState(inputs, if (calm) CalmSurface.TV else null).also {
            it.durationMs = 3_600_000L; it.positionMs = 600_000L
            it.bk.latchedForItemId = "ep-1"   // so Back takes the playing path
            it.isPlaying = false
            it.chromeVisible = true
            it.focus = PlFocus.PLAY
        }
    }

    private val after = RaviloMotion.CALM_PAGE_AFTER_MS

    // ─── The timer ───────────────────────────────────────────────────────────

    @Test fun `the page arrives at 5 s paused with no key, and not before`() = runComposeUiTest {
        val s = state()
        mainClock.autoAdvance = false
        setContent { CalmPageEffect(s.chromeRevision, s.calmPageEligible) { s.calmPageTimer() } }
        mainClock.advanceTimeBy(after - 100)   // the test clock moves in whole frames, so a margin of one is not a margin
        assertFalse(s.calmPage, "4.9 s")
        mainClock.advanceTimeBy(200)
        assertTrue(s.calmPage, "5.1 s")
    }

    @Test fun `5 s is one constant`() {
        assertEquals(5_000L, RaviloMotion.CALM_PAGE_AFTER_MS)
    }

    @Test fun `a key restarts the wait`() = runComposeUiTest {
        val s = state()
        mainClock.autoAdvance = false
        setContent { CalmPageEffect(s.chromeRevision, s.calmPageEligible) { s.calmPageTimer() } }
        mainClock.advanceTimeBy(3_000)
        s.dpadUp()   // focus moves from ▶ to the bar; the chrome is up already, so this is a wake
        mainClock.advanceTimeBy(after - 100)
        assertFalse(s.calmPage, "5 s since the start but only ~5 s minus 100 ms since the key")
        mainClock.advanceTimeBy(200)
        assertTrue(s.calmPage, "5 s after the last key")
    }

    @Test fun `Back hides the chrome and the page never arrives for this pause`() = runComposeUiTest {
        val s = state()
        mainClock.autoAdvance = false
        setContent { CalmPageEffect(s.chromeRevision, s.calmPageEligible) { s.calmPageTimer() } }
        mainClock.advanceTimeBy(2_000)
        s.playerBack()
        assertFalse(s.chromeVisible, "Back hides everything")
        assertTrue(s.calmHushed)
        assertFalse(s.calmPage)
        mainClock.advanceTimeBy(60_000)
        assertFalse(s.calmPage, "a minute on, still no page")
        assertFalse(s.chromeVisible)
    }

    @Test fun `Back from the page clears it at once`() = runComposeUiTest {
        val s = state()
        mainClock.autoAdvance = false
        setContent { CalmPageEffect(s.chromeRevision, s.calmPageEligible) { s.calmPageTimer() } }
        mainClock.advanceTimeBy(after + 100)
        assertTrue(s.calmPage)
        s.playerBack()
        assertFalse(s.calmPage)
        assertFalse(s.chromeVisible)
    }

    @Test fun `an arrow after Back brings the chrome back with a new 5 s wait`() = runComposeUiTest {
        val s = state()
        mainClock.autoAdvance = false
        setContent { CalmPageEffect(s.chromeRevision, s.calmPageEligible) { s.calmPageTimer() } }
        s.playerBack()
        mainClock.advanceTimeBy(30_000)
        assertFalse(s.calmPage)
        s.dpadUp()   // the first press on a hidden chrome only reveals it (R251)
        assertTrue(s.chromeVisible, "the chrome is back")
        assertFalse(s.calmHushed, "and the page may arrive again")
        mainClock.advanceTimeBy(after - 100)
        assertFalse(s.calmPage, "the wait is a new 5 s")
        mainClock.advanceTimeBy(200)
        assertTrue(s.calmPage)
    }

    @Test fun `OK after Back plays, and the pause that follows gets its own page`() = runComposeUiTest {
        val s = state()
        mainClock.autoAdvance = false
        setContent { CalmPageEffect(s.chromeRevision, s.calmPageEligible) { s.calmPageTimer() } }
        s.playerBack()
        s.dpadSelect()   // the chrome is hidden: OK plays
        assertTrue(s.isPlaying)
        mainClock.advanceTimeBy(10_000)
        assertFalse(s.calmPage, "nothing paused, nothing to show")
        s.togglePlay()   // pause again: the chrome comes up
        assertFalse(s.calmHushed, "a new pause is not the old Back")
        mainClock.advanceTimeBy(after + 100)
        assertTrue(s.calmPage)
    }

    @Test fun `the calm player raises no centre flash on play or on pause, the shipped player still does`() {
        val calm = state(calm = true)
        calm.togglePlay()
        assertTrue(calm.isPlaying); assertFalse(calm.bk.pauseFlash, "play, calm")
        calm.togglePlay()
        assertFalse(calm.isPlaying); assertFalse(calm.bk.pauseFlash, "pause, calm")
        val shipped = state(calm = false)
        shipped.togglePlay()
        assertTrue(shipped.bk.pauseFlash, "play, shipped")
        assertTrue(shipped.bk.pauseFlashIsPlay)
        shipped.togglePlay()
        assertTrue(shipped.bk.pauseFlash, "pause, shipped")
        assertFalse(shipped.bk.pauseFlashIsPlay)
    }

    @Test fun `a Next-up card keeps the page away`() = runComposeUiTest {
        val s = state()
        s.nextUpVisible = true
        mainClock.autoAdvance = false
        setContent { CalmPageEffect(s.chromeRevision, s.calmPageEligible) { s.calmPageTimer() } }
        mainClock.advanceTimeBy(60_000)
        assertFalse(s.calmPage)
        s.nextUpVisible = false
        mainClock.advanceTimeBy(after + 100)
        assertTrue(s.calmPage, "the card gone, the wait ran")
    }

    @Test fun `a card that arrives under the page takes it down`() = runComposeUiTest {
        val s = state()
        mainClock.autoAdvance = false
        setContent { CalmPageEffect(s.chromeRevision, s.calmPageEligible) { s.calmPageTimer() } }
        mainClock.advanceTimeBy(after + 100)
        assertTrue(s.calmPage)
        s.nextUpVisible = true
        mainClock.advanceTimeBy(50)
        assertFalse(s.calmPage)
    }

    @Test fun `a key while the page is up acts as it would without it`() = runComposeUiTest {
        val s = state()
        mainClock.autoAdvance = false
        setContent { CalmPageEffect(s.chromeRevision, s.calmPageEligible) { s.calmPageTimer() } }
        mainClock.advanceTimeBy(after + 100)
        assertTrue(s.calmPage)
        s.dpadUp()
        assertEquals(PlFocus.SEEK_BAR, s.focus, "Up moves focus from ▶ to the bar, page or no page")
        mainClock.advanceTimeBy(100)
        assertTrue(s.calmPage, "an arrow does not take the page down")
        s.dpadDown()
        s.focus = PlFocus.PLAY
        s.dpadSelect()
        assertTrue(s.isPlaying, "OK on ▶ plays from the page")
        mainClock.advanceTimeBy(100)
        assertFalse(s.calmPage, "and playing takes the page back")
    }

    @Test fun `playing, and a shipped player, never have a page`() = runComposeUiTest {
        val playing = state().also { it.isPlaying = true }
        val shipped = state(calm = false)
        mainClock.autoAdvance = false
        setContent {
            CalmPageEffect(playing.chromeRevision, playing.calmPageEligible) { playing.calmPageTimer() }
            CalmPageEffect(shipped.chromeRevision, shipped.calmPageEligible) { shipped.calmPageTimer() }
        }
        mainClock.advanceTimeBy(60_000)
        assertFalse(playing.calmPage)
        assertFalse(shipped.calmPage, "with the setting off the shipped player draws unchanged")
    }

    @Test fun `hiding the chrome by any road while paused hushes the page, and a wake clears it`() {
        val s = state()
        s.hideChrome()   // a tap on the phone, Esc on the desktop and Back all come through here
        assertTrue(s.calmHushed)
        s.wake()
        assertFalse(s.calmHushed)
        val shipped = state(calm = false)
        shipped.hideChrome()
        assertFalse(shipped.calmHushed, "the shipped player keeps no such state")
    }

    // ─── The rule, the synopsis and the next episode ─────────────────────────

    @Test fun `the page may arrive only paused on a calm chrome that is up, with no card and no Back`() {
        assertTrue(calmPageMayArrive(calm = true, isPlaying = false, chromeVisible = true, nextUpVisible = false, hushed = false))
        assertFalse(calmPageMayArrive(calm = false, isPlaying = false, chromeVisible = true, nextUpVisible = false, hushed = false))
        assertFalse(calmPageMayArrive(calm = true, isPlaying = true, chromeVisible = true, nextUpVisible = false, hushed = false))
        assertFalse(calmPageMayArrive(calm = true, isPlaying = false, chromeVisible = false, nextUpVisible = false, hushed = false))
        assertFalse(calmPageMayArrive(calm = true, isPlaying = false, chromeVisible = true, nextUpVisible = true, hushed = false))
        assertFalse(calmPageMayArrive(calm = true, isPlaying = false, chromeVisible = true, nextUpVisible = false, hushed = true))
    }

    @Test fun `an episode's synopsis is its overview carried through PlayerEpisodeEntry`() {
        assertEquals("A detective returns home.", state().calmSynopsis)
        assertNull(state(episodes = listOf(entry("ep-1", null))).calmSynopsis, "no overview, no line")
        assertNull(state(episodes = listOf(entry("ep-1", "   \n "))).calmSynopsis, "a blank one neither")
    }

    @Test fun `a film's synopsis is the film's overview`() {
        val film = state(film = FilmEnd(isFilm = true, overview = "A fog-bound town."), episodes = null)
        assertEquals("A fog-bound town.", film.calmSynopsis)
        assertNull(state(film = FilmEnd(isFilm = true), episodes = null).calmSynopsis)
    }

    @Test fun `a synopsis is one run of words, so a stored line break does not cost a line`() {
        assertEquals("one two three", calmSynopsisOf(isEpisode = false, episodeOverview = "x", filmOverview = " one\n two\r\n  three "))
        assertEquals("x", calmSynopsisOf(isEpisode = true, episodeOverview = "x", filmOverview = "y"), "an episode reads its own overview, never the film's")
    }

    @Test fun `the page names the next episode and that episode's own picture`() {
        val eps = listOf(entry("a"), entry("b", stills = listOf("/b1.jpg", "/b2.jpg")), entry("c"))
        val next = calmPageNextOf(eps, "b", "S01E02", "Toka")
        assertEquals("S01E02 · Toka", next?.line)
        assertEquals(listOf("/b1.jpg", "/b2.jpg"), next?.stillUrls, "by id, not current + 1")
    }

    @Test fun `a next episode outside the list draws its line and no picture box, and nothing following draws no row`() {
        val eps = listOf(entry("a"))
        val out = calmPageNextOf(eps, "other-season", "S02E01", "Opener")
        assertEquals("S02E01 · Opener", out?.line)
        assertTrue(out!!.stillUrls.isEmpty(), "no picture, so no box")
        assertTrue(calmPageNextOf(listOf(entry("a", stills = listOf(null))), "a", "L", "T")!!.stillUrls.isEmpty(), "stills that are all null are none")
        assertNull(calmPageNextOf(eps, null, "L", "T"))
        assertNull(calmPageNextOf(null, "a", "L", "T"), "a film has no next episode")
    }

    // ─── What is drawn ───────────────────────────────────────────────────────

    private fun chrome(paused: Boolean, page: Boolean = false, synopsis: String? = null, pageNext: CalmPageNext? = null): @androidx.compose.runtime.Composable () -> Unit = {
        PlayerCalmChrome(
            colors = DaylightColors, itemTitle = "t", episodeLine = "S01E01 · t", logoUrl = null, logoInk = null, seriesName = null,
            positionMs = 600_000L, durationMs = 3_600_000L, bufferedMs = 0L, scrubbing = false, scrubPos = 0L, scrubPreview = null,
            isPlaying = !paused, focus = PlFocus.PLAY, items = calmRowItems(CalmSurface.TV, isEpisode = true, hasNextEp = true), stallActive = false,
            paused = paused, page = page, synopsis = synopsis, pageNext = pageNext,
            onControlClick = {}, onControlHover = {}, onSeekStart = {}, onSeekDrag = {}, onSeekEnd = {},
        )
    }

    @Test fun `paused draws the synopsis and the hint Back, Hide controls`() = runComposeUiTest {
        setContent { chrome(paused = true, synopsis = "A detective returns home.")() }
        onNodeWithTag(CALM_SYNOPSIS_TAG).assertExists()
        onNodeWithText("A detective returns home.").assertExists()
        onNodeWithTag(CALM_HINT_TAG).assertExists()
        onNodeWithText("Hide controls").assertExists()
    }

    @Test fun `playing draws neither the synopsis nor the hint`() = runComposeUiTest {
        setContent { chrome(paused = false, synopsis = "A detective returns home.")() }
        onNodeWithTag(CALM_SYNOPSIS_TAG).assertDoesNotExist()
        onNodeWithTag(CALM_HINT_TAG).assertDoesNotExist()
    }

    @Test fun `a title with no overview draws no synopsis line, but still says what Back does`() = runComposeUiTest {
        setContent { chrome(paused = true, synopsis = null)() }
        onNodeWithTag(CALM_SYNOPSIS_TAG).assertDoesNotExist()
        onNodeWithTag(CALM_HINT_TAG).assertExists()
    }

    @Test fun `the page names the next episode, with its picture only when it has one`() = runComposeUiTest {
        setContent { chrome(paused = true, page = true, synopsis = "x", pageNext = CalmPageNext("S01E02 · Toka", emptyList()))() }
        mainClock.advanceTimeBy(2_000)
        onNodeWithTag(CALM_PAGE_NEXT_TAG).assertExists()
        onNodeWithText("Next episode").assertExists()
        onNodeWithText("S01E02 · Toka").assertExists()
    }
}
