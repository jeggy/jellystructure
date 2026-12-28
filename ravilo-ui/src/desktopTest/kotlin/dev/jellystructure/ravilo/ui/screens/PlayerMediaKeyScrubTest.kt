package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.focus.MediaKey
import dev.jellystructure.ravilo.ui.seams.CastLinkState
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.shared.tv.ScrubPreviewFrame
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
 * DEB-8849 (FR-1, FR-2) — ◀◀/▶▶ (and the desktop's ←/→) start or move a scrub instead of skipping at once, and the seek lands
 * once through `commitScrub`: 1.5 s after the last key, at once on OK/Play, never on Back. `bk.viewerSeek` is what `commitScrub`
 * sets and nothing else on this path does, so it is the witness that a seek landed.
 */
@OptIn(ExperimentalTestApi::class)
class PlayerMediaKeyScrubTest {
    private object NoHaptics : HapticFeedback { override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {} }

    private val ready = PlayerSessionState.Ready(StreamTicket(
        jellyfinBaseUrl = "", accessToken = "", itemId = "item-1", container = "mkv", directPlay = true,
        hlsUrl = "/api/tv/stream/item-1/master.m3u8", expiresAt = 0L,
    ))

    private fun state(duration: Long = 3_600_000L, position: Long = 0L): PlayerScreenState {
        val client = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:1", { "token" }, platform = "tv")
        val inputs = PlayerScreenInputs(
            itemId = "item-1", itemTitle = "t", itemKicker = null, nextEpisodeId = null, nextEpisodeLabel = null, nextEpisodeTitle = null,
            episodes = null, currentEpIndex = 0, seriesId = null, originalLanguage = null, posterUrl = null, segments = TvSegmentMarkers(),
            logoUrl = null, logoInk = null, seriesName = null, resume = PlayerResumeStore("", {}), store = PlayerStore(client, boundsStart = false),
            onBack = {}, onNavigateToEpisode = null, startAtMs = null, sessionState = ready, serverBaseUrl = "http://127.0.0.1:1",
            handset = false, lang = "en", nothingFollows = false, haptics = NoHaptics, castLink = CastLinkState.NONE, film = FilmEnd(),
        )
        return PlayerScreenState(inputs).also { it.durationMs = duration; it.positionMs = position; it.isPlaying = true }
    }

    @Test fun `three forward keys give one landing at plus 90 s after 1500 ms`() = runComposeUiTest {
        val s = state(position = 0L)
        mainClock.autoAdvance = false
        setContent { KeyScrubLandingEffect(s.keyScrubRevision) { s.keyScrubTimer() } }
        repeat(3) { s.onMediaKey(MediaKey.FAST_FORWARD); mainClock.advanceTimeBy(400) }
        assertTrue(s.scrubbing, "the scrub is running")
        assertEquals(90_000L, s.scrubPos)
        assertEquals(PlFocus.SEEK_BAR, s.focus)
        assertTrue(s.isPlaying, "playback does not pause")
        assertFalse(s.bk.viewerSeek, "nothing has seeked yet")
        assertEquals(0L, s.positionMs)
        mainClock.advanceTimeBy(1_000)   // 2.2 s since the first key, 1.0 s since the last
        assertFalse(s.bk.viewerSeek, "1.5 s after the LAST key, not the first")
        mainClock.advanceTimeBy(600)
        assertTrue(s.bk.viewerSeek, "landed through commitScrub")
        assertEquals(90_000L, s.positionMs)
        assertFalse(s.scrubbing)
        s.bk.viewerSeek = false
        mainClock.advanceTimeBy(10_000)
        assertFalse(s.bk.viewerSeek, "one landing, not a second")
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
        val s = state(position = 10_000L)
        s.bk.latchedForItemId = "item-1"
        mainClock.autoAdvance = false
        setContent { KeyScrubLandingEffect(s.keyScrubRevision) { s.keyScrubTimer() } }
        s.onMediaKey(MediaKey.FAST_FORWARD)
        mainClock.advanceTimeBy(200)
        s.playerBack()
        assertFalse(s.scrubbing)
        assertFalse(s.keyScrub)
        mainClock.advanceTimeBy(5_000)
        assertFalse(s.bk.viewerSeek, "no seek")
        assertEquals(10_000L, s.positionMs, "playback stays where it was")
    }

    @Test fun `the desktop arrows are the same two keys`() = runComposeUiTest {
        val s = state(position = 100_000L)
        s.dpadRight()
        s.dpadRight()
        s.dpadLeft()
        assertTrue(s.scrubbing)
        assertEquals(150_000L, s.scrubPos, "+30 +30 −10")
        assertFalse(s.bk.viewerSeek)
        s.dpadSelect()   // Return
        assertEquals(150_000L, s.positionMs)
    }

    @Test fun `a title with no descriptor lands the same way with the time only`() = runComposeUiTest {
        // The ticket has no descriptor, so the host builds no sheets and the row draws no tile — the landing is unchanged.
        val s = state(position = 0L)
        mainClock.autoAdvance = false
        setContent { KeyScrubLandingEffect(s.keyScrubRevision) { s.keyScrubTimer() } }
        s.onMediaKey(MediaKey.FAST_FORWARD)
        s.onMediaKey(MediaKey.FAST_FORWARD)
        mainClock.advanceTimeBy(1_600)
        assertTrue(s.bk.viewerSeek)
        assertEquals(60_000L, s.positionMs)
    }

    @Test fun `the tile is on screen while the key scrub runs and gone once it lands`() = runComposeUiTest {
        val s = state(position = 0L)
        mainClock.autoAdvance = false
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
        mainClock.advanceTimeBy(100)
        assertEquals(0, onAllNodesWithTag(SCRUB_TILE_TAG).fetchSemanticsNodes().size)
        s.onMediaKey(MediaKey.FAST_FORWARD)
        mainClock.advanceTimeBy(100)
        assertEquals(1, onAllNodesWithTag(SCRUB_TILE_TAG).fetchSemanticsNodes().size, "the tile shows on the first key")
        assertEquals(1, onAllNodesWithTag(SCRUB_TILE_SPINNER_TAG).fetchSemanticsNodes().size, "with its spinner until the sheet decodes")
        mainClock.advanceTimeBy(1_600)
        assertEquals(0, onAllNodesWithTag(SCRUB_TILE_TAG).fetchSemanticsNodes().size, "and goes when the seek lands")
    }
}
