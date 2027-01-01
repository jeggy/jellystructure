package dev.jellystructure.ravilo.screen

import dev.jellystructure.shared.tv.FLAG_STRIP_MAX
import dev.jellystructure.shared.tv.Season
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-10104 (DEB-9839, FR-14; FR-5, FR-6, FR-7, FR-11) — the Samsung title page's tab rules, under Node. */
class ScreenDetailTabsTest {
    private fun season(index: Int) = Season(index = index, name = "", episodes = emptyList())

    @Test fun aSeriesAlwaysHasEpisodesFirst() {
        assertEquals(listOf(DetailTab.EPISODES), detailTabs(series = true, hasRelated = false, hasCast = false, hasDetails = false))
        assertEquals(DetailTab.entries - DetailTab.EXTRAS - DetailTab.COLLECTION, detailTabs(true, true, true, true))   // DEB-11676: Extras only with extras; DEB-11816: Collection only with one
        assertEquals(DetailTab.entries - DetailTab.COLLECTION, detailTabs(true, true, true, true, hasExtras = true))
        assertEquals(DetailTab.entries, detailTabs(true, true, true, true, hasExtras = true, hasCollection = true))
    }

    @Test fun aFilmDrawsOnlyTheTabsThatHaveSomething() {
        assertEquals(emptyList(), detailTabs(series = false, hasRelated = false, hasCast = false, hasDetails = false))
        assertEquals(listOf(DetailTab.RELATED), detailTabs(false, true, false, false))
        assertEquals(listOf(DetailTab.DETAILS, DetailTab.CAST), detailTabs(false, false, true, true))
    }

    // DEB-10873 (DEB-10830, FR-23) — Episodes · Details · Cast & Crew · More Like This; a film opens on Details, its first drawn tab.
    @Test fun theTabsRunEpisodesDetailsCastThenMoreLikeThis() {
        assertEquals(listOf(DetailTab.EPISODES, DetailTab.DETAILS, DetailTab.CAST, DetailTab.RELATED), detailTabs(true, true, true, true))
        assertEquals(listOf(DetailTab.DETAILS, DetailTab.CAST, DetailTab.RELATED), detailTabs(false, true, true, true))
        assertEquals(DetailTab.DETAILS, detailTabs(false, true, true, true).first())
    }

    @Test fun leftAndRightStopAtTheEnds() {
        val tabs = detailTabs(true, true, true, true)
        assertNull(neighbourTab(tabs, DetailTab.EPISODES, -1))
        assertEquals(DetailTab.DETAILS, neighbourTab(tabs, DetailTab.EPISODES, 1))
        assertEquals(DetailTab.RELATED, neighbourTab(tabs, DetailTab.CAST, 1))
        assertNull(neighbourTab(tabs, DetailTab.RELATED, 1))
    }

    @Test fun minutesLeftRoundsUpAndNeverReadsNegative() {
        assertEquals(32, minutesLeft(45, 0.29f))   // 45 × 0.71 = 31.95
        assertEquals(1, minutesLeft(60, 0.999f))
        assertEquals(60, minutesLeft(90, (1800000.0 / 5400000.0).toFloat()))   // a third in: 60 left exactly, never 61 from float noise
        assertNull(minutesLeft(0, 0.5f))
        assertNull(minutesLeft(45, 1f))
    }

    @Test fun theComingCardEndsItsOwnSeasonElseTheLastOne() {
        val seasons = listOf(season(0), season(1), season(2))
        assertEquals(2, comingSeasonIndex(seasons, 2))
        assertEquals(2, comingSeasonIndex(seasons, 3))
        assertNull(comingSeasonIndex(emptyList(), 1))
    }

    @Test fun aNewestFirstSeriesRowRunsNewestToOldest() {
        assertEquals(listOf(1, 2, 3), episodeRowOrder(listOf(1, 2, 3), newestFirst = false))
        assertEquals(listOf(3, 2, 1), episodeRowOrder(listOf(1, 2, 3), newestFirst = true))
        assertEquals(emptyList(), episodeRowOrder(emptyList<Int>(), newestFirst = true))
    }

    @Test fun theHeroFoldsOnlyBelowTheButtons() {
        assertFalse(foldsFor("actions"))
        assertFalse(foldsFor("bar"))
        assertFalse(foldsFor(null))
        assertTrue(foldsFor("tabs"))
        assertTrue(foldsFor("episodes"))
        assertTrue(foldsFor("season-control"))
    }

    // DEB-10286 (FR-11) — the More panel is the hero's own, so its rows keep the hero open; the season list's rows fold it.
    @Test fun theMorePanelKeepsTheHeroOpenButTheSeasonListFoldsIt() {
        assertFalse(foldsFor("popup", morePanel = true))
        assertTrue(foldsFor("popup", morePanel = false))
        assertTrue(foldsFor("tabs", morePanel = true))
    }

    // ── DEB-10873 (DEB-10861, FR-27) — the season control is the first tab ────────────────────────────────────────────────────────────

    private fun say(key: String, vars: Map<String, String>) = key + vars.entries.joinToString("") { "|${it.key}=${it.value}" }

    @Test fun theFirstTabNamesTheShownSeasonOnASeriesOfTwoOrMore() {
        assertEquals("detail.season_n|n=2", episodesTabWord(seasonCount = 2, season = 2, say = ::say))
        assertEquals("detail.season_n|n=1", episodesTabWord(seasonCount = 3, season = 1, say = ::say))
        assertTrue(seasonTabDrawn(2))
    }

    @Test fun aOneSeasonSeriesKeepsEpisodes() {
        assertEquals("detail.episodes", episodesTabWord(seasonCount = 1, season = 1, say = ::say))
        assertEquals("detail.episodes", episodesTabWord(seasonCount = 0, season = 0, say = ::say))
        assertFalse(seasonTabDrawn(1))
    }

    // ── FR-22 — the flags line ────────────────────────────────────────────────────────────────────────────────────────────────────────

    private fun name(code: String) = code.uppercase()

    @Test fun twoAudioAndThreeSubtitleLanguagesAreTwoFlagsAndThreeFlags() {
        val line = heroFlags(listOf("en", "da"), listOf("en", "da", "sv"), ::name)!!
        assertEquals(2, line.audio!!.countries.size)
        assertEquals(3, line.subtitles!!.countries.size)
        assertEquals(0, line.audio!!.extra)
        assertEquals(0, line.subtitles!!.extra)
    }

    @Test fun fourteenSubtitleLanguagesDrawFiveFlagsAndTheHonestPlusNine() {
        val subs = listOf("en", "da", "sv", "no", "fi", "de", "fr", "es", "it", "nl", "pt", "pl", "cs", "hu")
        val line = heroFlags(listOf("en", "da", "sv"), subs, ::name)!!
        assertEquals(3, line.audio!!.countries.size)
        assertEquals(FLAG_STRIP_MAX, line.subtitles!!.countries.size)
        assertEquals(9, line.subtitles!!.extra)
    }

    @Test fun aGroupWithNoLanguageIsNotDrawnAndNeitherIsAnEmptyLine() {
        val audioOnly = heroFlags(listOf("en"), emptyList(), ::name)!!
        assertEquals(1, audioOnly.audio!!.countries.size)
        assertNull(audioOnly.subtitles)
        assertNull(heroFlags(emptyList(), emptyList(), ::name))
    }

    @Test fun aLanguageWithNoFlagIsPassedOverButCountedInThePlusN() {
        // "xx" has no flag: it is not drawn, and the +N still counts it.
        val group = heroFlagGroup(listOf("xx", "en"), ::name)!!
        assertEquals(1, group.countries.size)
        assertEquals(1, group.extra)
        assertEquals(listOf("EN"), group.names)
    }

    @Test fun theSentenceNamesTheFlagsAndTheOverflow() {
        val group = heroFlagGroup(listOf("en", "da"), ::name)!!.copy(extra = 9)
        assertEquals("Audio: EN, DA and 9 more.", flagGroupSentence("Audio", group) { n -> "and $n more" })
        assertEquals("Audio: EN, DA.", flagGroupSentence("Audio", group.copy(extra = 0)) { n -> "and $n more" })
    }

    // ── FR-24 — the grids' focus ──────────────────────────────────────────────────────────────────────────────────────────────────────

    private fun step(index: Int, count: Int, key: GridKey) = gridStep(index, count, GRID_COLUMNS, key)

    // The spec's path: More Like This with 20 titles; Down from the tab enters on the first; Right → the second; Down, Down → the second of the
    // third row (the same column); Up ×3 → the tab.
    @Test fun moreLikeThisWithTwentyTitlesWalksTheSpecsPath() {
        var at = 0
        at = (step(at, 20, GridKey.RIGHT) as GridStep.To).index
        assertEquals(1, at)
        at = (step(at, 20, GridKey.DOWN) as GridStep.To).index
        at = (step(at, 20, GridKey.DOWN) as GridStep.To).index
        assertEquals(13, at)   // row 3, column 2
        at = (step(at, 20, GridKey.UP) as GridStep.To).index
        at = (step(at, 20, GridKey.UP) as GridStep.To).index
        assertEquals(1, at)
        assertEquals(GridStep.LeaveUp, step(at, 20, GridKey.UP))
    }

    // Cast & Crew with 7 faces: Right ×5 → the sixth; Right → still the sixth; Down → the seventh; Down → still the seventh.
    @Test fun castWithSevenFacesWalksTheSpecsPath() {
        var at = 0
        repeat(5) { at = (step(at, 7, GridKey.RIGHT) as GridStep.To).index }
        assertEquals(5, at)
        assertEquals(GridStep.Stay, step(at, 7, GridKey.RIGHT))   // nothing wraps
        at = (step(at, 7, GridKey.DOWN) as GridStep.To).index
        assertEquals(6, at)   // the row below is shorter: its last item
        assertEquals(GridStep.Stay, step(at, 7, GridKey.DOWN))
        assertEquals(GridStep.Stay, step(at, 7, GridKey.RIGHT))   // the last item has nothing to its right
        assertEquals(GridStep.To(0), step(at, 7, GridKey.UP))   // the seventh is the first of the second row: Up is the first row's first
    }

    @Test fun leftFromTheFirstOfARowStaysPut() {
        assertEquals(GridStep.Stay, step(0, 20, GridKey.LEFT))
        assertEquals(GridStep.Stay, step(6, 20, GridKey.LEFT))
        assertEquals(GridStep.To(0), step(6, 20, GridKey.UP))   // Up keeps the column
    }

    @Test fun anEmptyGridOrAStrayIndexMovesNothing() {
        assertEquals(GridStep.Stay, step(0, 0, GridKey.DOWN))
        assertEquals(GridStep.Stay, step(9, 3, GridKey.LEFT))
    }

    @Test fun onlyTheArrowsAreGridKeys() {
        assertEquals(GridKey.DOWN, gridKeyOf("ArrowDown"))
        assertNull(gridKeyOf("Enter"))
    }

    @Test fun aGridThatFitsDoesNotScrollAndOneBelowTheFootScrollsToClearIt() {
        assertEquals(0.0, gridScrollDelta(top = 300.0, bottom = 750.0, windowTop = 100.0, windowBottom = 1080.0))
        // foot at 1000: 24 px clear of a 1080 window means up to 1056 is fine; at 1070 it moves 14 px.
        assertEquals(0.0, gridScrollDelta(top = 600.0, bottom = 1056.0, windowTop = 100.0, windowBottom = 1080.0))
        assertEquals(14.0, gridScrollDelta(top = 620.0, bottom = 1070.0, windowTop = 100.0, windowBottom = 1080.0))
    }

    @Test fun goingUpScrollsJustFarEnoughForTheTopToBeTheWindowsTop() {
        assertEquals(-60.0, gridScrollDelta(top = 40.0, bottom = 490.0, windowTop = 100.0, windowBottom = 1080.0))
    }

    @Test fun anItemTallerThanTheWindowRestsWithItsTopAtTheWindowsTop() {
        assertEquals(500.0, gridScrollDelta(top = 600.0, bottom = 1700.0, windowTop = 100.0, windowBottom = 1080.0))
    }

    // ── FR-25 — the move ──────────────────────────────────────────────────────────────────────────────────────────────────────────────

    private val tabs = listOf(DetailTab.EPISODES, DetailTab.DETAILS, DetailTab.CAST, DetailTab.RELATED)

    @Test fun aLonePressLandsAt220MsAndBuildsTheTargetAt120() {
        val move = TabMove.restart(null, tabs, DetailTab.EPISODES, DetailTab.DETAILS, nowMs = 1000)
        assertEquals(listOf(DetailTab.EPISODES), move.built(1050))   // only the old one is on screen until 120 ms
        assertEquals(listOf(DetailTab.DETAILS), move.built(1120))   // the outgoing has faded out by 100 ms
        assertFalse(move.settled(1219))
        assertTrue(move.settled(1220))
        assertEquals(TabLayer(DetailTab.DETAILS, 0.0, 1.0), move.incomingLayer(1220))
    }

    @Test fun theIncomingStartsAtTheEdgeOnItsSideAndTheOutgoingLeavesTowardsItsOwn() {
        val right = TabMove.restart(null, tabs, DetailTab.EPISODES, DetailTab.DETAILS, nowMs = 0)
        val inFirst = right.incomingLayer(120)!!
        assertTrue(inFirst.offsetPx > 0.0 && inFirst.offsetPx <= TAB_IN_SHIFT_PX, "comes in from the right")
        assertTrue(inFirst.alpha < 0.5, "and fades in")
        val out = right.outgoingLayer(50)!!
        assertTrue(out.offsetPx < 0.0 && out.offsetPx >= -TAB_OUT_SHIFT_PX, "the old content moves left")
        val left = TabMove.restart(null, tabs, DetailTab.DETAILS, DetailTab.EPISODES, nowMs = 0)
        assertTrue(left.incomingLayer(150)!!.offsetPx < 0.0, "Left brings it in from the left")
        assertTrue(left.outgoingLayer(50)!!.offsetPx > 0.0)
    }

    @Test fun theOutgoingIsGoneAt100MsSoTheTwoAreNeverFullTogether() {
        val move = TabMove.restart(null, tabs, DetailTab.EPISODES, DetailTab.DETAILS, nowMs = 0)
        assertNull(move.outgoingLayer(100))
        for (at in 0L..220L step 5) {
            val a = move.layers(at).sumOf { it.alpha }
            assertTrue(a <= 1.0 + 1e-9, "at $at the two layers add to $a")
        }
    }

    @Test fun aPressAt60MsRestartsTheMoveFromTheDrawnOffset() {
        val first = TabMove.restart(null, tabs, DetailTab.EPISODES, DetailTab.DETAILS, nowMs = 0)
        val drawn = first.outgoingLayer(60)!!
        val second = TabMove.restart(first, tabs, DetailTab.DETAILS, DetailTab.CAST, nowMs = 60)
        assertEquals(DetailTab.EPISODES, second.outgoing)
        assertEquals(drawn.offsetPx, second.outFromOffset)
        assertEquals(drawn.alpha, second.outFromAlpha)
        assertEquals(60L, second.startMs)
    }

    @Test fun aTabPassedThroughIn80MsIsNeverBuilt() {
        val first = TabMove.restart(null, tabs, DetailTab.EPISODES, DetailTab.DETAILS, nowMs = 0)
        val second = TabMove.restart(first, tabs, DetailTab.DETAILS, DetailTab.CAST, nowMs = 80)
        for (at in 0L..80L) assertFalse(DetailTab.DETAILS in first.built(at), "Details built at $at")
        for (at in 80L..400L) assertFalse(DetailTab.DETAILS in second.built(at), "Details built at $at")
        assertEquals(listOf(DetailTab.CAST), second.built(80 + 220))
    }

    @Test fun aPressAfterTheOutgoingFadedButBeforeTheTargetBuiltDrawsNothingUntilItsOwnBuilds() {
        val first = TabMove.restart(null, tabs, DetailTab.EPISODES, DetailTab.DETAILS, nowMs = 0)
        val second = TabMove.restart(first, tabs, DetailTab.DETAILS, DetailTab.CAST, nowMs = 110)
        assertNull(second.outgoing)
        assertTrue(second.layers(110 + 50).isEmpty())
        assertEquals(listOf(DetailTab.CAST), second.built(110 + 120))
    }

    @Test fun aSettledMoveRestartsFromTheShownTabWhole() {
        val first = TabMove.restart(null, tabs, DetailTab.EPISODES, DetailTab.DETAILS, nowMs = 0)
        val second = TabMove.restart(first, tabs, DetailTab.DETAILS, DetailTab.CAST, nowMs = 500)
        assertEquals(DetailTab.DETAILS, second.outgoing)
        assertEquals(1.0, second.outFromAlpha)
        assertEquals(0.0, second.outFromOffset)
    }

    @Test fun holdingRightFromEpisodesLandsOnMoreLikeThisWithOneTabBuilt() {
        var move: TabMove? = null
        var shown = DetailTab.EPISODES
        var now = 0L
        for (to in listOf(DetailTab.DETAILS, DetailTab.CAST, DetailTab.RELATED)) {
            move = TabMove.restart(move, tabs, shown, to, now)
            shown = to
            now += 40   // a held key repeats faster than 120 ms
        }
        val last = move!!
        for (at in (now - 40)..(now + 400)) assertTrue(last.built(at).size <= 2)
        for (at in last.startMs until last.startMs + TAB_BUILD_AFTER_MS) assertFalse(DetailTab.RELATED in last.built(at), "More Like This built at $at")
        assertEquals(listOf(DetailTab.RELATED), last.built(last.startMs + TAB_MOVE_MS))
    }
}
