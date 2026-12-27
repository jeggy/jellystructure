package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.seams.CastLinkState
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.shared.tv.SkipMode
import dev.jellystructure.shared.tv.StreamTicket
import dev.jellystructure.shared.tv.TvApiClient
import dev.jellystructure.shared.tv.TvSegmentMarkers
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-10071 (DEB-9778 FR-7, FR-8) — Skip Intro and the Next-up card in the calm player, the look only: the picture of the episode the card names (or
 * none), the ring that runs down smoothly, the words of each mode, the one place both stand, and that when each appears and the countdown's seconds are
 * the shipped player's for the same inputs.
 */
@OptIn(ExperimentalTestApi::class)
class PlayerCalmSlotTest {
    private fun entry(id: String, stills: List<String?> = listOf("/still/$id.jpg")) = PlayerEpisodeEntry(
        id = id, numberLabel = "1", title = "t-$id", kicker = "S01E01", durationLabel = "42m", progressPct = 0f, watched = false, stillUrls = stills,
    )

    // ─── FR-7: the card's picture is the picture of the episode it names ─────────────────

    @Test fun `the card shows the next episode's own picture, found by its id`() {
        val episodes = listOf(entry("a"), entry("b"), entry("c"))
        assertEquals(listOf<String?>("/still/b.jpg"), calmCardStills(CreditsCardMode.NEXT_EPISODE, episodes, "b"))
        assertEquals(listOf<String?>("/still/b.jpg"), calmCardStills(CreditsCardMode.STILL_WATCHING, episodes, "b"))
    }

    @Test fun `in a shuffle the card shows the episode it names, not the one after this one in the list`() {
        val episodes = listOf(entry("a"), entry("b"), entry("c"), entry("d"))
        // playing "a" (index 0); the shuffle's next is "d", not episodes[1] = "b"
        assertEquals(listOf<String?>("/still/d.jpg"), calmCardStills(CreditsCardMode.NEXT_EPISODE, episodes, "d"))
    }

    @Test fun `a season's last episode shows no picture when the next one is outside the list`() {
        val season = listOf(entry("s1e1"), entry("s1e2"))   // playing s1e2: index + 1 is out of range, and the next (season 2) is not in it
        assertTrue(calmCardStills(CreditsCardMode.NEXT_EPISODE, season, "s2e1").isEmpty())
    }

    @Test fun `the two film modes name no episode and show no picture`() {
        val episodes = listOf(entry("a"), entry("b"))
        assertTrue(calmCardStills(CreditsCardMode.STINGER, episodes, "b").isEmpty())
        assertTrue(calmCardStills(CreditsCardMode.SKIP_CREDITS, episodes, "b").isEmpty())
        assertTrue(calmCardStills(CreditsCardMode.SKIP_CREDITS, null, null).isEmpty())
    }

    @Test fun `no next episode, no list, or a next with no still is no picture`() {
        assertTrue(calmCardStills(CreditsCardMode.NEXT_EPISODE, listOf(entry("a")), null).isEmpty())
        assertTrue(calmCardStills(CreditsCardMode.NEXT_EPISODE, null, "b").isEmpty())
        assertTrue(calmCardStills(CreditsCardMode.NEXT_EPISODE, listOf(entry("a"), entry("b", stills = listOf(null))), "b").isEmpty())
        assertTrue(calmCardStills(CreditsCardMode.NEXT_EPISODE, listOf(entry("a"), entry("b", stills = emptyList())), "b").isEmpty())
    }

    @Test fun `a card with no picture draws no picture box, and one with a picture draws it`() = runSkikoComposeUiTest(size = Size(960f, 540f), density = Density(1f)) {
        var stills by mutableStateOf<List<String?>>(emptyList())
        setContent { CalmNextUpCard(face(CreditsCardMode.NEXT_EPISODE, stills), NuFocus.PLAY, shuffled = false) }
        waitForIdle()
        onNodeWithTag(CALM_NEXT_UP_PICTURE_TAG).assertDoesNotExist()
        stills = listOf("/still/b.jpg")
        waitForIdle()
        onNodeWithTag(CALM_NEXT_UP_PICTURE_TAG).assertExists()
    }

    // ─── FR-7, FR-8: the ring ────────────────────────────────────────────────────────────

    @Test fun `the ring runs from this second's share to the next second's`() {
        assertEquals(1f, calmRingFrom(6, 6)); assertEquals(5f / 6f, calmRingTo(6, 6))
        assertEquals(4f / 6f, calmRingFrom(4, 6)); assertEquals(3f / 6f, calmRingTo(4, 6))
        // the last second ends at nothing, as the number does
        assertEquals(1f / 6f, calmRingFrom(1, 6)); assertEquals(0f, calmRingTo(1, 6))
    }

    @Test fun `the ring never leaves 0 to 1, whatever the countdown says`() {
        assertEquals(0f, calmRingFrom(0, 6)); assertEquals(0f, calmRingTo(0, 6))
        assertEquals(0f, calmRingFrom(-3, 6)); assertEquals(1f, calmRingFrom(9, 6))
        assertEquals(0f, calmRingFrom(4, 0)); assertEquals(0f, calmRingTo(4, 0))
    }

    @Test fun `each of the viewer's three countdowns is one smooth sweep over its seconds`() {
        for (total in listOf(4, 6, 8)) {
            var covered = 0f
            for (n in total downTo 1) {
                assertEquals(calmRingFrom(n, total), 1f - covered, 1e-6f)
                covered += calmRingFrom(n, total) - calmRingTo(n, total)
            }
            assertEquals(1f, covered, 1e-6f)
        }
    }

    // ─── FR-7: the words ─────────────────────────────────────────────────────────────────

    private val en = mapOf(
        "player.up_next" to "UP NEXT", "player.up_next_shuffled" to "UP NEXT · SHUFFLED", "player.still_watching" to "Are you still watching?",
        "player.credits_kicker" to "Credits", "player.stinger_badge" to "Post-credits scene", "player.stinger_title" to "There's a scene after this",
        "player.end_of_episode" to "End of episode", "player.end_of_movie" to "End of film", "detail.episode" to "Episode",
    )

    @Test fun `Are you still watching is the big line and what would play is under it`() {
        val w = calmCardWords(CreditsCardMode.STILL_WATCHING, true, false, "S38E02", "Toka") { en.getValue(it) }
        assertEquals("Are you still watching?", w.big)
        assertEquals("S38E02 · Toka", w.under)
    }

    @Test fun `the other modes keep the shipped words`() {
        // DEB-10344 — the code rides the small line and the whole title is the big line: a two-digit season no longer eats the title.
        val next = calmCardWords(CreditsCardMode.NEXT_EPISODE, true, false, "S38E02", "Diary of a Wimpy Kid") { en.getValue(it) }
        assertEquals(CalmCardWords("UP NEXT · S38E02", null, "Diary of a Wimpy Kid", null), next)
        assertEquals("UP NEXT · SHUFFLED", calmCardWords(CreditsCardMode.NEXT_EPISODE, true, true, null, null) { en.getValue(it) }.kicker)
        assertEquals("Episode", calmCardWords(CreditsCardMode.NEXT_EPISODE, true, false, null, null) { en.getValue(it) }.big)
        assertEquals(CalmCardWords("Credits", "★ Post-credits scene", "There's a scene after this", null), calmCardWords(CreditsCardMode.STINGER, false, false, null, null) { en.getValue(it) })
        assertEquals("End of film", calmCardWords(CreditsCardMode.SKIP_CREDITS, false, false, null, null) { en.getValue(it) }.big)
        assertEquals("End of episode", calmCardWords(CreditsCardMode.SKIP_CREDITS, true, false, null, null) { en.getValue(it) }.big)
    }

    @Test fun `the next episode's line is its code and its title, or none`() {
        assertEquals("S3 · E2 · Toka", calmCardNextLine("S3 · E2", "Toka"))
        assertEquals("Toka", calmCardNextLine(" ", "Toka"))
        assertEquals(null, calmCardNextLine(null, ""))
    }

    // ─── FR-7: one place ─────────────────────────────────────────────────────────────────

    @Test fun `the card and Skip Intro stand at the same place, one gap above the bar`() = runSkikoComposeUiTest(size = Size(1920f, 1080f), density = Density(1f)) {
        var card by mutableStateOf(true)
        setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                Box(Modifier.fillMaxSize()) {
                    CalmNextUpSlot(visible = card, face = face(CreditsCardMode.NEXT_EPISODE, emptyList()), nuFocus = NuFocus.PLAY, shuffled = false)
                    CalmSkipIntroSlot(visible = !card, countdown = 4, totalSecs = 6, focused = false, showRing = false)
                }
            }
        }
        waitForIdle()
        val cardBottom = onNodeWithTag(NEXT_UP_CARD_TAG).getUnclippedBoundsInRoot().bottom
        card = false
        waitForIdle()
        val skipBottom = onNodeWithTag(CALM_SKIP_INTRO_TAG).getUnclippedBoundsInRoot().bottom
        // the card's face grows 5 % in focus only; here nothing is, so both stand on the same line, CALM_SLOT_BOTTOM above the screen's foot
        assertEquals(1080.dp - CALM_SLOT_BOTTOM, cardBottom)
        assertEquals(cardBottom, skipBottom)
        assertTrue(CALM_SLOT_BOTTOM > CALM_PLAY_SIZE + CALM_TIMES_HEIGHT + CALM_BAR_BAND, "above the bar, not on the row")
    }

    // ─── DEB-11169 (DEB-11168 FR-23): the slot follows the controls ──────────────────────

    @Test fun `the card and Skip Intro stand on each surface's foot with the controls hidden and one gap above the bar with them up`() {
        for (surface in CalmSurface.entries) for (up in listOf(false, true)) for (card in listOf(false, true)) {
            runSkikoComposeUiTest(size = Size(1280f, 720f), density = Density(1f)) {
                setContent {
                    CompositionLocalProvider(LocalReducedMotion provides true) {
                        Box(Modifier.fillMaxSize()) {
                            if (card) CalmNextUpSlot(visible = true, face = face(CreditsCardMode.NEXT_EPISODE, emptyList()), nuFocus = NuFocus.PLAY, shuffled = false, surface = surface, controlsUp = up)
                            else CalmSkipIntroSlot(visible = true, countdown = 4, totalSecs = 6, focused = false, showRing = false, surface = surface, controlsUp = up)
                        }
                    }
                }
                waitForIdle()
                val bottom = onNodeWithTag(if (card) NEXT_UP_CARD_TAG else CALM_SKIP_INTRO_TAG).getUnclippedBoundsInRoot().bottom
                val expected = if (up) calmSlotBottom(surface) else calmMetrics(surface).padBottom
                assertEquals(720.dp - expected, bottom, "$surface controlsUp=$up card=$card")
            }
        }
        assertEquals(27.dp, calmMetrics(CalmSurface.TV).padBottom); assertEquals(8.dp, calmMetrics(CalmSurface.PHONE).padBottom)
        assertEquals(26.dp, calmMetrics(CalmSurface.DESKTOP).padBottom)
    }

    @Test fun `the journey is 300 ms up and 200 ms down on the journey curve, and a cut under reduced motion`() = runSkikoComposeUiTest(size = Size(1920f, 1080f), density = Density(1f)) {
        assertEquals(300, RaviloMotion.CHROME_FADE_IN_MS); assertEquals(200, RaviloMotion.CHROME_FADE_OUT_MS)
        var up by mutableStateOf(false)
        var reduced by mutableStateOf(false)
        setContent {
            CompositionLocalProvider(LocalReducedMotion provides reduced) {
                Box(Modifier.fillMaxSize()) { CalmSkipIntroSlot(visible = true, countdown = 4, totalSecs = 6, focused = false, showRing = false, controlsUp = up) }
            }
        }
        waitForIdle()
        fun bottom() = onNodeWithTag(CALM_SKIP_INTRO_TAG).getUnclippedBoundsInRoot().bottom
        assertEquals(1080.dp - calmMetrics(CalmSurface.TV).padBottom, bottom())
        mainClock.autoAdvance = false
        up = true
        mainClock.advanceTimeByFrame(); mainClock.advanceTimeBy(100)
        assertTrue(bottom() < 1080.dp - calmMetrics(CalmSurface.TV).padBottom && bottom() > 1080.dp - CALM_SLOT_BOTTOM, "in flight after 100 ms: ${bottom()}")
        mainClock.advanceTimeBy(400)
        assertEquals(1080.dp - CALM_SLOT_BOTTOM, bottom())
        reduced = true
        mainClock.advanceTimeByFrame()
        up = false
        mainClock.advanceTimeByFrame(); mainClock.advanceTimeByFrame()
        assertEquals(1080.dp - calmMetrics(CalmSurface.TV).padBottom, bottom(), "a cut under reduced motion")
    }

    @Test fun `the slot reports its height while it holds something and 0 when it leaves`() = runSkikoComposeUiTest(size = Size(1920f, 1080f), density = Density(1f)) {
        var shown by mutableStateOf(true)
        var height = -1
        setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                Box(Modifier.fillMaxSize()) {
                    if (shown) CalmSkipIntroSlot(visible = true, countdown = 4, totalSecs = 6, focused = false, showRing = false, onHeight = { height = it })
                }
            }
        }
        waitForIdle()
        assertTrue(height > 0, "measured: $height")
        shown = false
        waitForIdle()
        assertEquals(0, height)
    }

    // ─── FR-7: Skip Intro's ring only where it skips by itself ───────────────────────────

    @Test fun `Skip Intro draws its ring only when the viewer's setting skips by itself`() = runSkikoComposeUiTest(size = Size(960f, 540f), density = Density(1f)) {
        var ring by mutableStateOf(true)
        setContent { CalmSkipIntro(countdown = 4, totalSecs = 6, focused = false, showRing = ring) }
        waitForIdle()
        onNodeWithTag(SKIP_INTRO_RING_TAG).assertExists()
        ring = false
        waitForIdle()
        onNodeWithTag(SKIP_INTRO_RING_TAG).assertDoesNotExist()
        onNodeWithText("Skip Intro").assertIsDisplayed()
    }

    // ─── FR-7, FR-8: when each appears and how long is the shipped player's ──────────────

    private object NoHaptics : HapticFeedback { override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {} }

    private val ready = PlayerSessionState.Ready(StreamTicket(
        jellyfinBaseUrl = "", accessToken = "", itemId = "ep-1", container = "mkv", directPlay = true,
        hlsUrl = "/api/tv/stream/ep-1/master.m3u8", expiresAt = 0L,
    ))

    private fun state(calm: Boolean, skipSecs: Int): PlayerScreenState {
        val client = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:1", { "token" }, platform = "tv")
        val inputs = PlayerScreenInputs(
            itemId = "ep-1", itemTitle = "t", itemKicker = null, nextEpisodeId = "ep-2", nextEpisodeLabel = "S01E02", nextEpisodeTitle = "Toka",
            episodes = listOf(entry("ep-1"), entry("ep-2")), currentEpIndex = 0, seriesId = null, originalLanguage = null, posterUrl = null,
            segments = TvSegmentMarkers(introStartMs = 10_000L, introEndMs = 70_000L, creditsStartMs = 3_000_000L),
            logoUrl = null, logoInk = null, seriesName = null, resume = PlayerResumeStore("", {}), store = PlayerStore(client, boundsStart = false),
            onBack = {}, onNavigateToEpisode = {}, startAtMs = null, sessionState = ready, serverBaseUrl = "http://127.0.0.1:1",
            handset = false, lang = "en", nothingFollows = false, haptics = NoHaptics, castLink = CastLinkState.NONE, film = FilmEnd(),
        )
        return PlayerScreenState(inputs, if (calm) CalmSurface.TV else null).also {
            it.durationMs = 3_600_000L
            it.bk.skipSecs = skipSecs
            it.bk.skipIntroMode = SkipMode.PROMPT
        }
    }

    @Test fun `Skip Intro appears and leaves at the same moments in both players`() {
        val shipped = state(calm = false, skipSecs = 6)
        val calm = state(calm = true, skipSecs = 6)
        for (pos in listOf(0L, 9_999L, 10_000L, 40_000L, 69_999L, 70_000L, 90_000L)) for (chrome in listOf(false, true)) for (counting in listOf(false, true)) {
            for (s in listOf(shipped, calm)) { s.positionMs = pos; s.chromeVisible = chrome; s.bk.skipIntroCountingDown = counting }
            assertEquals(shipped.skipIntroPillVisible, calm.skipIntroPillVisible, "pos=$pos chrome=$chrome counting=$counting")
        }
        for (s in listOf(shipped, calm)) { s.positionMs = 40_000L; s.chromeVisible = true; s.nextUpVisible = true }
        assertEquals(false, calm.skipIntroPillVisible, "the card keeps Skip Intro away, as in the shipped player")
        assertEquals(shipped.skipIntroPillVisible, calm.skipIntroPillVisible)
    }

    @Test fun `the card's mode and its countdown run the viewer's seconds in both players`() = runComposeUiTest {
        val pairs = listOf(4, 6, 8).associateWith { secs -> state(calm = false, skipSecs = secs) to state(calm = true, skipSecs = secs) }
        for ((_, p) in pairs) { assertEquals(p.first.creditsCardMode, p.second.creditsCardMode); p.first.nextUpVisible = true; p.second.nextUpVisible = true }
        mainClock.autoAdvance = false
        setContent {
            for ((_, p) in pairs) {
                LaunchedEffect(p.first) { p.first.nextUpCountdown() }
                LaunchedEffect(p.second) { p.second.nextUpCountdown() }
            }
        }
        // stop before the shortest countdown (4 s) runs out, where the shipped player advances: the numbers it passes are what is compared
        for (tick in 0..3) {
            for ((secs, p) in pairs) {
                assertEquals(secs - tick, p.first.countdown, "shipped secs=$secs tick=$tick")
                assertEquals(p.first.countdown, p.second.countdown, "secs=$secs tick=$tick")
            }
            mainClock.advanceTimeBy(1_000L)
        }
    }

    @Test fun `Skip Intro arrives in 240 ms and leaves in 200 ms, the card in 340 ms and 200 ms`() {
        assertEquals(240, RaviloMotion.CALM_SKIP_IN_MS); assertEquals(200, RaviloMotion.CALM_SKIP_OUT_MS)
        assertEquals(340, RaviloMotion.CALM_NEXT_UP_IN_MS); assertEquals(200, RaviloMotion.CALM_NEXT_UP_OUT_MS)
        assertEquals(24, RaviloMotion.CALM_NEXT_UP_RISE_DP); assertEquals(1000, RaviloMotion.CALM_RING_MS_PER_SECOND)
    }

    private fun face(mode: CreditsCardMode, stills: List<String?>) = NextUpFace(
        mode = mode, itemKicker = "S01E01", isSeries = true, nextEpLabel = "S3 · E2", nextEpTitle = "Toka",
        nextEpStillUrls = stills, countdown = 4, totalSecs = 6,
    )
}
