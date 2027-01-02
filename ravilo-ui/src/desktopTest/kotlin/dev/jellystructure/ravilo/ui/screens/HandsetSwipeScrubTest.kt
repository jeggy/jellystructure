package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.up
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.seams.CastLinkState
import dev.jellystructure.shared.tv.SeekDir
import dev.jellystructure.shared.tv.SeekGlide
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
 * DEB-11794 (FR-4; acceptance 8 of fast-forward-and-rewind-a-tap-jumps-a-hold-glides) — the phone's sideways swipe scrubs (3 minutes for the width of the
 * video, landing once on lift), and double-taps and the −10/+30 buttons add up through the seek model and land once 0.8 s after the last. The real
 * [HandsetGestureLayer] is driven with touch input against a real [PlayerScreenState]; the release haptic (`tick`) is the witness that a seek landed,
 * so its count is the count of landings. The state's clock is the test clock.
 */
@OptIn(ExperimentalTestApi::class)
class HandsetSwipeScrubTest {
    private class CountingHaptics : HapticFeedback {
        var count = 0
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) { count++ }
    }

    private val ready = PlayerSessionState.Ready(StreamTicket(
        jellyfinBaseUrl = "", accessToken = "", itemId = "item-1", container = "mkv", directPlay = true,
        hlsUrl = "/api/tv/stream/item-1/master.m3u8", expiresAt = 0L,
    ))

    private fun state(haptics: HapticFeedback, duration: Long = 7_200_000L, position: Long = 1_000_000L, clock: () -> Long): PlayerScreenState {
        val client = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:1", { "token" }, platform = "phone")
        val inputs = PlayerScreenInputs(
            itemId = "item-1", itemTitle = "t", itemKicker = null, nextEpisodeId = null, nextEpisodeLabel = null, nextEpisodeTitle = null,
            episodes = null, currentEpIndex = 0, seriesId = null, originalLanguage = null, posterUrl = null, segments = TvSegmentMarkers(),
            logoUrl = null, logoInk = null, seriesName = null, resume = PlayerResumeStore("", {}), store = PlayerStore(client, boundsStart = false),
            onBack = {}, onNavigateToEpisode = null, startAtMs = null, sessionState = ready, serverBaseUrl = "http://127.0.0.1:1",
            handset = true, lang = "en", nothingFollows = false, haptics = haptics, castLink = CastLinkState.NONE, film = FilmEnd(),
        )
        return PlayerScreenState(inputs, null).also { it.durationMs = duration; it.positionMs = position; it.isPlaying = true; it.seekClock = clock }
    }

    private fun ComposeUiTest.adv(ms: Long) = mainClock.advanceTimeBy(ms, ignoreFrameDuration = true)

    private class Probe { var brightness = 0; var volume = 0; val tapTimes = mutableListOf<Long>() }

    /** The gesture layer, 400 × 200 dp, wired to [s] as the player wires it, and the timers that land what it starts. */
    private fun ComposeUiTest.layer(s: PlayerScreenState, probe: Probe, scrubEnabled: Boolean = true, enabled: Boolean = true) = setContent {
        KeyScrubLandingEffect(s.keyScrubRevision) { s.keyScrubTimer() }
        KeyScrubLandingEffect(s.tapRunRevision) { s.tapRunTimer() }
        Box(Modifier.width(400.dp).height(200.dp).testTag("layer")) {
            HandsetGestureLayer(
                enabled = enabled, brightness = 0.5f, setBrightness = { probe.brightness++ }, volume = 0.5f, setVolume = { probe.volume++ },
                fill = false, onSingleTap = {},
                onDoubleTapSeek = { probe.tapTimes += mainClock.currentTime; s.doubleTapSeek(it) },
                onFillChange = {},
                scrubEnabled = scrubEnabled,
                onScrubStart = { s.swipeScrubBegin() }, onScrubTo = { s.swipeScrubTo(it) }, onScrubEnd = { s.swipeScrubEnd(it) },
            )
        }
    }

    @Test fun `a swipe across half the width moves the target 90 s with the controls up and lands once on lift`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val haptics = CountingHaptics()
        val s = state(haptics, clock = { mainClock.currentTime })
        layer(s, Probe())
        onNodeWithTag("layer").performTouchInput {
            down(Offset(20f, height / 2f))
            moveBy(Offset(100f, 0f))             // past the slop: the swipe begins here
            moveBy(Offset(width / 2f, 0f))       // half the width of the video
        }
        assertTrue(s.scrubbing, "the scrub is running while the finger is down")
        assertTrue(s.chromeVisible, "the controls rise")
        assertEquals(1_000_000L + 90_000L, s.scrubPos)
        assertEquals(1_000_000L, s.positionMs, "nothing has landed")
        assertFalse(s.bk.viewerSeek)
        assertEquals(0, haptics.count)
        onNodeWithTag("layer").performTouchInput { up() }
        assertEquals(1_090_000L, s.positionMs)
        assertTrue(s.bk.viewerSeek, "landed through commitScrub")
        assertEquals(1, haptics.count, "once, with the release haptic")
        assertFalse(s.scrubbing)
        adv(5_000)
        assertEquals(1, haptics.count, "no second landing")
    }

    @Test fun `a swipe to the left moves the target back and a swipe past the start stops at zero`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val s = state(CountingHaptics(), position = 60_000L, clock = { mainClock.currentTime })
        layer(s, Probe())
        onNodeWithTag("layer").performTouchInput {
            down(Offset(380f, height / 2f))
            moveBy(Offset(-100f, 0f))
            moveBy(Offset(-width / 4f, 0f))      // a quarter of the width: −45 s
        }
        assertEquals(15_000L, s.scrubPos)
        onNodeWithTag("layer").performTouchInput { moveBy(Offset(-width / 2f, 0f)) }
        assertEquals(0L, s.scrubPos, "never below the start of the film")
        onNodeWithTag("layer").performTouchInput { up() }
        assertEquals(0L, s.positionMs)
    }

    @Test fun `a swipe that ends back at its start lands nothing`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val haptics = CountingHaptics()
        val s = state(haptics, clock = { mainClock.currentTime })
        layer(s, Probe())
        onNodeWithTag("layer").performTouchInput {
            down(Offset(20f, height / 2f))
            moveBy(Offset(100f, 0f))
            moveBy(Offset(150f, 0f))
            moveBy(Offset(-150f, 0f))            // back to where the swipe began
        }
        assertTrue(s.scrubbing)
        onNodeWithTag("layer").performTouchInput { up() }
        assertFalse(s.scrubbing)
        assertFalse(s.bk.viewerSeek, "no seek")
        assertEquals(0, haptics.count)
        assertEquals(1_000_000L, s.positionMs)
    }

    @Test fun `a vertical drag stays brightness or volume for its whole length and never scrubs`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val haptics = CountingHaptics()
        val s = state(haptics, clock = { mainClock.currentTime })
        val probe = Probe()
        layer(s, probe)
        onNodeWithTag("layer").performTouchInput {
            down(Offset(60f, height / 2f))       // the left half
            moveBy(Offset(0f, -60f))
            moveBy(Offset(300f, -20f))           // it then goes far sideways: still the same drag
        }
        assertFalse(s.scrubbing, "no scrub")
        assertTrue(probe.brightness > 0, "the left half sets the brightness")
        assertEquals(0, probe.volume)
        onNodeWithTag("layer").performTouchInput { up() }
        assertFalse(s.bk.viewerSeek)
        assertEquals(0, haptics.count)
        assertEquals(1_000_000L, s.positionMs)
        // and the right half sets the volume
        onNodeWithTag("layer").performTouchInput {
            down(Offset(340f, height / 2f)); moveBy(Offset(0f, -60f)); up()
        }
        assertTrue(probe.volume > 0)
    }

    @Test fun `a sideways swipe does nothing where scrubbing is off and when the layer is disabled`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val s = state(CountingHaptics(), clock = { mainClock.currentTime })
        val probe = Probe()
        layer(s, probe, scrubEnabled = false)
        onNodeWithTag("layer").performTouchInput { down(Offset(20f, 100f)); moveBy(Offset(100f, 0f)); moveBy(Offset(200f, 0f)); up() }
        assertFalse(s.scrubbing)
        assertEquals(0, probe.brightness + probe.volume, "a sideways drag is not a brightness swipe either")
        assertEquals(1_000_000L, s.positionMs)
    }

    @Test fun `a locked screen scrubs nothing`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val s = state(CountingHaptics(), clock = { mainClock.currentTime })
        layer(s, Probe(), enabled = false)
        onNodeWithTag("layer").performTouchInput { down(Offset(20f, 100f)); moveBy(Offset(100f, 0f)); moveBy(Offset(200f, 0f)); up() }
        assertFalse(s.scrubbing)
        assertEquals(1_000_000L, s.positionMs)
    }

    @Test fun `a second finger ends a swipe and lands nothing`() = runComposeUiTest {
        val s = state(CountingHaptics(), clock = { 0L })
        s.swipeScrubBegin()
        s.swipeScrubTo(0.5f)
        assertEquals(1_090_000L, s.scrubPos)
        s.swipeScrubEnd(cancelled = true)
        assertFalse(s.scrubbing)
        assertFalse(s.bk.viewerSeek)
        assertEquals(1_000_000L, s.positionMs)
    }

    @Test fun `three double-taps on the right land once at plus 90 s 0_8 s after the last and never raise the controls`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val haptics = CountingHaptics()
        val s = state(haptics, clock = { mainClock.currentTime })
        val probe = Probe()
        layer(s, probe)
        repeat(3) {
            onNodeWithTag("layer").performTouchInput { doubleClick(Offset(360f, height / 2f)) }
            adv(200)
        }
        assertEquals(3, probe.tapTimes.size)
        assertFalse(s.chromeVisible, "a double-tap is not a request to see the controls")
        assertFalse(s.scrubbing, "the bar shows nothing of it")
        assertTrue(s.isPlaying, "the video keeps playing")
        assertEquals(1_000_000L, s.positionMs, "nothing has seeked")
        assertEquals(0, haptics.count)
        val last = probe.tapTimes.last()
        adv(last + SeekGlide.LAND_MS - 1 - mainClock.currentTime)
        assertEquals(1_000_000L, s.positionMs, "0.8 s after the last tap, not before")
        adv(2)
        assertEquals(1_090_000L, s.positionMs)
        assertEquals(1, haptics.count, "one landing")
        assertFalse(s.bk.viewerSeek, "a double-tap's landing sets no viewerSeek, as before")
        adv(10_000)
        assertEquals(1, haptics.count)
        assertEquals(1_090_000L, s.positionMs)
    }

    @Test fun `double-taps on the left take 10 s each and the centre third is never a seek`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val s = state(CountingHaptics(), clock = { mainClock.currentTime })
        val probe = Probe()
        layer(s, probe)
        onNodeWithTag("layer").performTouchInput { doubleClick(Offset(200f, 100f)) }
        adv(2_000)
        assertEquals(1_000_000L, s.positionMs)
        repeat(2) { onNodeWithTag("layer").performTouchInput { doubleClick(Offset(30f, 100f)) }; adv(100) }
        adv(2_000)
        assertEquals(980_000L, s.positionMs)
    }

    @Test fun `three presses of the plus 30 button land once at plus 90 s 0_8 s after the last`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val haptics = CountingHaptics()
        val s = state(haptics, clock = { mainClock.currentTime })
        setContent { KeyScrubLandingEffect(s.keyScrubRevision) { s.keyScrubTimer() } }
        repeat(3) { s.tapSeek(SeekDir.FORWARD); adv(300) }
        assertTrue(s.scrubbing, "the controls show the target")
        assertEquals(1_090_000L, s.scrubPos)
        assertEquals(1_000_000L, s.positionMs)
        adv(499)
        assertEquals(1_000_000L, s.positionMs, "0.8 s after the LAST press")
        adv(2)
        assertEquals(1_090_000L, s.positionMs)
        assertEquals(1, haptics.count)
        adv(10_000)
        assertEquals(1, haptics.count, "once")
    }

    @Test fun `a double-tap while the buttons' run is pending joins it`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val haptics = CountingHaptics()
        val s = state(haptics, clock = { mainClock.currentTime })
        setContent {
            KeyScrubLandingEffect(s.keyScrubRevision) { s.keyScrubTimer() }
            KeyScrubLandingEffect(s.tapRunRevision) { s.tapRunTimer() }
        }
        s.tapSeek(SeekDir.FORWARD); adv(200)
        s.doubleTapSeek(30_000L); adv(200)
        s.doubleTapSeek(-10_000L)
        assertEquals(1_050_000L, s.scrubPos)
        adv(1_000)
        assertEquals(1_050_000L, s.positionMs)
        assertEquals(1, haptics.count, "one landing, not two")
    }

    @Test fun `a double-tap run and then a button press is one landing`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val haptics = CountingHaptics()
        val s = state(haptics, clock = { mainClock.currentTime })
        setContent {
            KeyScrubLandingEffect(s.keyScrubRevision) { s.keyScrubTimer() }
            KeyScrubLandingEffect(s.tapRunRevision) { s.tapRunTimer() }
        }
        s.doubleTapSeek(30_000L); adv(300)
        s.tapSeek(SeekDir.FORWARD)
        assertEquals(1_060_000L, s.scrubPos, "the button continues the run's target")
        adv(2_000)
        assertEquals(1_060_000L, s.positionMs)
        assertEquals(1, haptics.count)
    }

    // DEB-12097 (FR-6) — what the drawn parts read from the state.
    @Test fun `the swipe tile flag is set for a swipe and not for a bar drag, and ends with the scrub`() = runComposeUiTest {
        val s = state(CountingHaptics(), clock = { 0L })
        s.swipeScrubBegin()
        assertTrue(s.swipeScrub, "a sideways swipe stands its tile in the fixed place")
        s.swipeScrubTo(0.25f)
        s.swipeScrubEnd()
        assertFalse(s.swipeScrub, "gone with the landing")
        s.beginScrubAt(500_000L)
        assertFalse(s.swipeScrub, "a drag on the bar keeps its tile over the knob")
        s.swipeScrubBegin(); s.swipeScrubEnd(cancelled = true)
        assertFalse(s.swipeScrub)
    }

    @Test fun `the run bar's target follows the double-taps and goes with the landing`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val s = state(CountingHaptics(), clock = { mainClock.currentTime })
        setContent { KeyScrubLandingEffect(s.tapRunRevision) { s.tapRunTimer() } }
        assertNull(s.tapRunTargetMs)
        s.doubleTapSeek(30_000L); adv(100)
        assertEquals(1_030_000L, s.tapRunTargetMs)
        s.doubleTapSeek(30_000L); adv(100)
        assertEquals(1_060_000L, s.tapRunTargetMs, "the bar's knob is at the running total")
        adv(900)
        assertNull(s.tapRunTargetMs, "the bar goes with the landing")
        assertEquals(1_060_000L, s.positionMs)
    }

    @Test fun `a swipe or a button press takes over a pending run and the run bar goes`() = runComposeUiTest {
        val s = state(CountingHaptics(), clock = { 0L })
        s.doubleTapSeek(30_000L)
        assertEquals(1_030_000L, s.tapRunTargetMs)
        s.tapSeek(SeekDir.FORWARD)
        assertNull(s.tapRunTargetMs, "the buttons' run shows on the controls instead")
        val t = state(CountingHaptics(), clock = { 0L })
        t.doubleTapSeek(30_000L)
        t.swipeScrubBegin()
        assertNull(t.tapRunTargetMs)
    }

    @Test fun `a tap shows no speed mark and a hold shows two, three and four chevrons as it ramps`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val s = state(CountingHaptics(), duration = 2_652_000L, position = 1_084_000L, clock = { mainClock.currentTime })
        setContent { KeyScrubLandingEffect(s.keyScrubRevision) { s.keyScrubTimer() } }
        val tuning = dev.jellystructure.shared.tv.SeekGlideTuning()
        s.onMediaKey(dev.jellystructure.ravilo.ui.focus.MediaKey.FAST_FORWARD)
        assertEquals(0, tuning.chevrons(s.glideSpeedX, s.durationMs), "a press is a tap: no glide, no mark")
        val seen = mutableSetOf<Int>()
        repeat(120) { adv(50); s.onMediaKey(dev.jellystructure.ravilo.ui.focus.MediaKey.FAST_FORWARD); seen += tuning.chevrons(s.glideSpeedX, s.durationMs) }
        assertEquals(setOf(0, 2, 3, 4), seen, "from nothing to two, three and the top's four")
    }
}
