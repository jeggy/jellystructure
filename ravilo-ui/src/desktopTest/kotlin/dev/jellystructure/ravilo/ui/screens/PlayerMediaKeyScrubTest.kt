package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.focus.MediaKey
import dev.jellystructure.ravilo.ui.seams.CastLinkState
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.shared.tv.ScrubPreviewFrame
import dev.jellystructure.shared.tv.SeekDir
import dev.jellystructure.shared.tv.SeekGlide
import dev.jellystructure.shared.tv.SeekGlideTuning
import dev.jellystructure.shared.tv.StreamTicket
import dev.jellystructure.shared.tv.TvApiClient
import dev.jellystructure.shared.tv.TvSegmentMarkers
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-8849 (FR-1, FR-2), DEB-11787 (FR-1, FR-2) — ◀◀/▶▶ (and ←/→ where they seek) start or move a scrub instead of skipping at once: a tap
 * is −10 s / +30 s, a key held 400 ms glides, and the seek lands once through `commitScrub`: 0.8 s after the last tap or the release of a
 * glide, at once on OK/Play, never on Back. `bk.viewerSeek` is what `commitScrub` sets and nothing else on this path does, so it is the
 * witness that a seek landed. The state's clock is the test clock, so a key's time is the time the test advanced to.
 */
@OptIn(ExperimentalTestApi::class)
class PlayerMediaKeyScrubTest {
    private object NoHaptics : HapticFeedback { override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {} }

    private val ready = PlayerSessionState.Ready(StreamTicket(
        jellyfinBaseUrl = "", accessToken = "", itemId = "item-1", container = "mkv", directPlay = true,
        hlsUrl = "/api/tv/stream/item-1/master.m3u8", expiresAt = 0L,
    ))

    private fun state(duration: Long = 3_600_000L, position: Long = 0L, surface: CalmSurface? = null, clock: () -> Long = { 0L }): PlayerScreenState {
        val client = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:1", { "token" }, platform = "tv")
        val inputs = PlayerScreenInputs(
            itemId = "item-1", itemTitle = "t", itemKicker = null, nextEpisodeId = null, nextEpisodeLabel = null, nextEpisodeTitle = null,
            episodes = null, currentEpIndex = 0, seriesId = null, originalLanguage = null, posterUrl = null, segments = TvSegmentMarkers(),
            logoUrl = null, logoInk = null, seriesName = null, resume = PlayerResumeStore("", {}), store = PlayerStore(client, boundsStart = false),
            onBack = {}, onNavigateToEpisode = null, startAtMs = null, sessionState = ready, serverBaseUrl = "http://127.0.0.1:1",
            handset = false, lang = "en", nothingFollows = false, haptics = NoHaptics, castLink = CastLinkState.NONE, film = FilmEnd(),
        )
        return PlayerScreenState(inputs, surface).also { it.durationMs = duration; it.positionMs = position; it.isPlaying = true; it.seekClock = clock }
    }

    /** The test clock by exactly [ms]: `advanceTimeBy` rounds up to whole frames unless told not to, and the seek model's times are the test's. */
    private fun ComposeUiTest.adv(ms: Long) = mainClock.advanceTimeBy(ms, ignoreFrameDuration = true)

    /** A tap of [key]: down and up at once. */
    private fun PlayerScreenState.tapKey(key: MediaKey) {
        onMediaKey(key)
        seekKeyUp(if (key == MediaKey.FAST_FORWARD) SeekDir.FORWARD else SeekDir.BACK)
    }

    @Test fun `three forward taps give one landing at plus 90 s 0_8 s after the last`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val s = state(position = 0L, clock = { mainClock.currentTime })
        setContent { KeyScrubLandingEffect(s.keyScrubRevision) { s.keyScrubTimer() } }
        repeat(3) { s.tapKey(MediaKey.FAST_FORWARD); adv(400) }
        assertTrue(s.scrubbing, "the scrub is running")
        assertEquals(90_000L, s.scrubPos)
        assertEquals(PlFocus.SEEK_BAR, s.focus)
        assertTrue(s.isPlaying, "playback does not pause")
        assertFalse(s.bk.viewerSeek, "nothing has seeked yet")
        assertEquals(0L, s.positionMs)
        adv(300)   // 1.5 s since the first tap, 0.7 s since the last
        assertFalse(s.bk.viewerSeek, "0.8 s after the LAST tap, not the first")
        adv(200)
        assertTrue(s.bk.viewerSeek, "landed through commitScrub")
        assertEquals(90_000L, s.positionMs)
        assertFalse(s.scrubbing)
        s.bk.viewerSeek = false
        adv(10_000)
        assertFalse(s.bk.viewerSeek, "one landing, not a second")
        assertEquals(KEY_SCRUB_LAND_MS, SeekGlide.LAND_MS)
    }

    @Test fun `a held forward key glides, its repeats never step, and it lands once 0_8 s after the release`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val s = state(position = 0L, clock = { mainClock.currentTime })
        setContent { KeyScrubLandingEffect(s.keyScrubRevision) { s.keyScrubTimer() } }
        val tuning = SeekGlideTuning()
        s.onMediaKey(MediaKey.FAST_FORWARD)   // down at 0
        assertEquals(30_000L, s.scrubPos, "a press is a tap step at once")
        repeat(40) { adv(50); s.onMediaKey(MediaKey.FAST_FORWARD) }   // repeats to 2.0 s
        assertTrue(s.scrubPos in 30_000L + tuning.distanceMs(1_550, 3_600_000)..30_000L + tuning.distanceMs(1_600, 3_600_000), "glided 1.6 s: ${s.scrubPos}")
        assertTrue(s.glideSpeedX > 100, "a 1.6 s glide runs past 100×: ${s.glideSpeedX}")
        s.seekKeyUp(SeekDir.FORWARD)
        assertFalse(s.bk.viewerSeek)
        adv(700)
        assertFalse(s.bk.viewerSeek, "0.8 s after the release, not before")
        adv(200)
        assertTrue(s.bk.viewerSeek)
        assertEquals(30_000L + tuning.distanceMs(1_400, 3_600_000), s.positionMs, "the last 0.2 s of travel is taken back")
        assertFalse(s.scrubbing)
        s.bk.viewerSeek = false
        adv(10_000)
        assertFalse(s.bk.viewerSeek, "it lands once")
    }

    @Test fun `a remote that sends down and up pairs 110 ms apart glides the same way`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val s = state(position = 0L, clock = { mainClock.currentTime })
        setContent { KeyScrubLandingEffect(s.keyScrubRevision) { s.keyScrubTimer() } }
        repeat(20) {
            s.onMediaKey(MediaKey.FAST_FORWARD); adv(30)
            s.seekKeyUp(SeekDir.FORWARD); adv(80)
        }
        assertFalse(s.bk.viewerSeek, "no pair landed")
        assertTrue(s.scrubPos > 100_000L, "a glide, not twenty taps of 30 s each landing… or one: ${s.scrubPos}")
        assertTrue(s.glideSpeedX > 0, "still gliding between the pairs")
        adv(1_500)
        assertTrue(s.bk.viewerSeek)
        assertTrue(s.positionMs > 100_000L)
        s.bk.viewerSeek = false
        adv(5_000)
        assertFalse(s.bk.viewerSeek, "one landing")
    }

    @Test fun `a key whose release was lost ends its press by itself`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val s = state(position = 0L, clock = { mainClock.currentTime })
        setContent { KeyScrubLandingEffect(s.keyScrubRevision) { s.keyScrubTimer() } }
        s.onMediaKey(MediaKey.FAST_FORWARD)   // never released, never repeated
        adv(3_000)
        assertTrue(s.bk.viewerSeek, "not a glide to the end of the film")
        assertEquals(30_000L, s.positionMs)
    }

    @Test fun `left and right with the controls hidden show them, seek and leave focus on the bar`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val s = state(position = 100_000L, surface = CalmSurface.TV, clock = { mainClock.currentTime })
        s.arrowsAlwaysSeek = false   // Android TV and Ravilo Web
        setContent { KeyScrubLandingEffect(s.keyScrubRevision) { s.keyScrubTimer() } }
        s.chromeVisible = false
        s.focus = PlFocus.TRACKS
        s.dpadRight()
        assertTrue(s.chromeVisible, "the first press shows the controls")
        assertEquals(PlFocus.SEEK_BAR, s.focus)
        assertTrue(s.scrubbing)
        assertEquals(130_000L, s.scrubPos)
        s.seekKeyUp(SeekDir.FORWARD)
        adv(900)
        assertTrue(s.bk.viewerSeek)
        assertEquals(130_000L, s.positionMs)
        // And back the same way, from hidden.
        s.bk.viewerSeek = false
        s.chromeVisible = false
        s.dpadLeft(); s.seekKeyUp(SeekDir.BACK)
        assertEquals(PlFocus.SEEK_BAR, s.focus)
        assertEquals(120_000L, s.scrubPos)
    }

    @Test fun `right with the controls up walks the row and seeks only from the bar`() = runComposeUiTest {
        val s = state(position = 100_000L, surface = CalmSurface.TV)
        s.arrowsAlwaysSeek = false
        s.chromeVisible = true
        s.focus = PlFocus.PLAY
        s.dpadRight()
        assertFalse(s.scrubbing, "on the row, → walks the row")
        assertTrue(s.focus != PlFocus.PLAY && s.focus != PlFocus.SEEK_BAR)
        s.focus = PlFocus.SEEK_BAR
        s.dpadRight()
        assertTrue(s.scrubbing)
        assertEquals(130_000L, s.scrubPos)
    }

    @Test fun `right with a card, the rail, the picker or the ask up does what it does today`() = runComposeUiTest {
        val next = state(position = 100_000L, surface = CalmSurface.TV).also { it.arrowsAlwaysSeek = false; it.nextUpVisible = true; it.nuFocus = NuFocus.PLAY }
        next.dpadRight()
        assertEquals(NuFocus.STAY, next.nuFocus)
        assertFalse(next.scrubbing)
        val picker = state(position = 100_000L, surface = CalmSurface.TV).also { it.arrowsAlwaysSeek = false; it.pickerOpen = true }
        picker.dpadRight()
        assertFalse(picker.scrubbing)
        val ask = state(position = 100_000L, surface = CalmSurface.TV).also { it.arrowsAlwaysSeek = false; it.chromeVisible = false; it.stillWatchingAsk = true }
        ask.dpadRight()
        assertFalse(ask.scrubbing, "Still watching? keeps its keys with the controls hidden")
        val more = state(position = 100_000L, surface = CalmSurface.TV).also { it.arrowsAlwaysSeek = false; it.chromeVisible = false; it.calmMoreOpen = true }
        more.dpadRight()
        assertFalse(more.scrubbing, "⋯ keeps its keys")
    }

    @Test fun `media keys over a card skip once and ignore the key's repeats`() = runComposeUiTest {
        val s = state(position = 100_000L, clock = { 0L })
        s.nextUpVisible = true
        s.onMediaKey(MediaKey.FAST_FORWARD); s.onMediaKey(MediaKey.FAST_FORWARD); s.onMediaKey(MediaKey.FAST_FORWARD)
        assertEquals(130_000L, s.positionMs, "one skip: the other two are repeats")
        assertFalse(s.scrubbing)
    }

    @Test fun `Back during a glide cancels it and playback stays where it was`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val s = state(position = 10_000L, clock = { mainClock.currentTime })
        s.bk.latchedForItemId = "item-1"
        setContent { KeyScrubLandingEffect(s.keyScrubRevision) { s.keyScrubTimer() } }
        s.onMediaKey(MediaKey.FAST_FORWARD)
        repeat(30) { adv(50); s.onMediaKey(MediaKey.FAST_FORWARD) }
        assertTrue(s.glideSpeedX > 0)
        s.playerBack()
        s.seekKeyUp(SeekDir.FORWARD)
        assertFalse(s.scrubbing)
        assertFalse(s.glide.isPending)
        assertEquals(0, s.glideSpeedX)
        adv(5_000)
        assertFalse(s.bk.viewerSeek, "no seek")
        assertEquals(10_000L, s.positionMs, "playback stays where it was")
    }

    @Test fun `OK during a glide lands it at once`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val s = state(position = 0L, clock = { mainClock.currentTime })
        setContent { KeyScrubLandingEffect(s.keyScrubRevision) { s.keyScrubTimer() } }
        s.onMediaKey(MediaKey.FAST_FORWARD)
        repeat(30) { adv(50); s.onMediaKey(MediaKey.FAST_FORWARD) }
        s.dpadSelect()
        assertTrue(s.bk.viewerSeek)
        assertTrue(s.positionMs > 30_000L)
        assertFalse(s.scrubbing)
    }

    @Test fun `a seek that is loading spins the play button and keeps the controls up`() = runComposeUiTest {
        val s = state(surface = CalmSurface.TV)
        s.displayedBufferMoment = PlBufferMoment.SEEK
        assertTrue(s.seekMomentUp)
        assertFalse(s.stallActive, "it is not a stall: no dim, no deepening")
        s.displayedBufferMoment = PlBufferMoment.NONE
        assertFalse(s.seekMomentUp)
        val old = state(surface = null)
        old.displayedBufferMoment = PlBufferMoment.SEEK
        assertFalse(old.seekMomentUp, "only the new player draws it")
    }

    @Test fun `rewind steps back 10 s from the playing position and never below zero`() = runComposeUiTest {
        val s = state(position = 4_000L)
        s.onMediaKey(MediaKey.REWIND)
        assertEquals(0L, s.scrubPos)
        val t = state(position = 60_000L)
        t.onMediaKey(MediaKey.REWIND)
        t.onMediaKey(MediaKey.FAST_FORWARD)
        assertEquals(80_000L, t.scrubPos)
    }

    @Test fun `OK lands at once and Play does too`() = runComposeUiTest {
        val s = state(position = 10_000L)
        s.onMediaKey(MediaKey.FAST_FORWARD)
        s.dpadSelect()
        assertTrue(s.bk.viewerSeek)
        assertEquals(40_000L, s.positionMs)
        assertFalse(s.scrubbing)

        val p = state(position = 10_000L)
        p.onMediaKey(MediaKey.FAST_FORWARD)
        p.onMediaKey(MediaKey.PLAY)
        assertTrue(p.bk.viewerSeek)
        assertEquals(40_000L, p.positionMs)
    }

    @Test fun `Back cancels with no seek and the timer finds nothing to land`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val s = state(position = 10_000L, clock = { mainClock.currentTime })
        s.bk.latchedForItemId = "item-1"
        setContent { KeyScrubLandingEffect(s.keyScrubRevision) { s.keyScrubTimer() } }
        s.onMediaKey(MediaKey.FAST_FORWARD)
        adv(200)
        s.playerBack()
        assertFalse(s.scrubbing)
        assertFalse(s.keyScrub)
        adv(5_000)
        assertFalse(s.bk.viewerSeek, "no seek")
        assertEquals(10_000L, s.positionMs, "playback stays where it was")
    }

    @Test fun `the desktop arrows are the same two keys`() = runComposeUiTest {
        var now = 0L
        val s = state(position = 100_000L, clock = { now })
        // A second press of a key within 150 ms of its release would continue the press (an IR pair), so the presses are 200 ms apart.
        s.dpadRight(); s.seekKeyUp(SeekDir.FORWARD); now += 200
        s.dpadRight(); s.seekKeyUp(SeekDir.FORWARD); now += 200
        s.dpadLeft(); s.seekKeyUp(SeekDir.BACK)
        assertTrue(s.scrubbing)
        assertEquals(150_000L, s.scrubPos, "+30 +30 −10")
        assertFalse(s.bk.viewerSeek)
        s.dpadSelect()   // Return
        assertEquals(150_000L, s.positionMs)
    }

    @Test fun `a title with no descriptor lands the same way with the time only`() = runComposeUiTest {
        // The ticket has no descriptor, so the host builds no sheets and the row draws no tile — the landing is unchanged.
        mainClock.autoAdvance = false
        val s = state(position = 0L, clock = { mainClock.currentTime })
        setContent { KeyScrubLandingEffect(s.keyScrubRevision) { s.keyScrubTimer() } }
        s.tapKey(MediaKey.FAST_FORWARD); adv(300)
        s.tapKey(MediaKey.FAST_FORWARD)
        adv(900)
        assertTrue(s.bk.viewerSeek)
        assertEquals(60_000L, s.positionMs)
    }

    @Test fun `the tile is on screen while the key scrub runs and gone once it lands`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val s = state(position = 0L, clock = { mainClock.currentTime })
        setContent {
            RaviloTheme {
                KeyScrubLandingEffect(s.keyScrubRevision) { s.keyScrubTimer() }
                Box(Modifier.width(800.dp).height(450.dp)) {
                    // DEB-11092 (FR-19) — the calm chrome's bar is the one that draws the tile now.
                    PlayerCalmChrome(
                        colors = RaviloTheme.colors, itemTitle = "t", episodeLine = null, logoUrl = null, logoInk = null, seriesName = null,
                        positionMs = s.positionMs, durationMs = s.durationMs, bufferedMs = 0L,
                        scrubbing = s.scrubbing, scrubPos = s.scrubPos, scrubPreview = { ScrubPreviewFrame.Loading },
                        isPlaying = true, focus = s.focus, items = calmRowItems(CalmSurface.TV, false, false), stallActive = false, surface = CalmSurface.TV,
                        onControlClick = {}, onControlHover = {}, onSeekStart = {}, onSeekDrag = {}, onSeekEnd = {},
                    )
                }
            }
        }
        adv(100)
        assertEquals(0, onAllNodesWithTag(SCRUB_TILE_TAG).fetchSemanticsNodes().size)
        s.tapKey(MediaKey.FAST_FORWARD)
        adv(100)
        assertEquals(1, onAllNodesWithTag(SCRUB_TILE_TAG).fetchSemanticsNodes().size, "the tile shows on the first key")
        assertEquals(1, onAllNodesWithTag(SCRUB_TILE_SPINNER_TAG).fetchSemanticsNodes().size, "with its spinner until the sheet decodes")
        adv(900)
        assertEquals(0, onAllNodesWithTag(SCRUB_TILE_TAG).fetchSemanticsNodes().size, "and goes when the seek lands")
    }
}
