package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.ui.RemoteControl
import dev.jellystructure.ravilo.ui.seams.CastLinkState
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import dev.jellystructure.shared.tv.StreamTicket
import dev.jellystructure.shared.tv.TvApiClient
import dev.jellystructure.shared.tv.TvSegmentMarkers
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import kotlin.test.assertTrue

/**
 * DEB-10072 (DEB-9778 FR-9, FR-10) — the calm chrome on the phone held sideways and on the desktop and web: what is drawn, what ⋯ opens and does, the
 * volume, and that a phone held upright and the shipped player are untouched. The state is the real one; the frames themselves are QA's.
 */
@OptIn(ExperimentalTestApi::class)
class PlayerCalmSurfacesTest {
    private object NoHaptics : HapticFeedback { override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {} }

    private val ready = PlayerSessionState.Ready(StreamTicket(
        jellyfinBaseUrl = "", accessToken = "", itemId = "ep-1", container = "mkv", directPlay = true,
        hlsUrl = "/api/tv/stream/ep-1/master.m3u8", expiresAt = 0L,
    ))

    private fun entry(id: String) = PlayerEpisodeEntry(
        id = id, numberLabel = "1", title = "t-$id", kicker = "S01E01", durationLabel = "42m", progressPct = 0f, watched = false, stillUrls = listOf("/still/$id.jpg"), overview = null,
    )

    private fun state(surface: CalmSurface?, handset: Boolean = surface == CalmSurface.PHONE, paused: Boolean = false): PlayerScreenState {
        val client = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:1", { "token" }, platform = "tv")
        val inputs = PlayerScreenInputs(
            itemId = "ep-1", itemTitle = "t", itemKicker = null, nextEpisodeId = "ep-2", nextEpisodeLabel = "S01E02", nextEpisodeTitle = "Toka",
            episodes = listOf(entry("ep-1"), entry("ep-2")), currentEpIndex = 0, seriesId = null, originalLanguage = null, posterUrl = null, segments = TvSegmentMarkers(),
            logoUrl = null, logoInk = null, seriesName = null, resume = PlayerResumeStore("", {}), store = PlayerStore(client, boundsStart = false),
            onBack = {}, onNavigateToEpisode = {}, startAtMs = null, sessionState = ready, serverBaseUrl = "http://127.0.0.1:1",
            handset = handset, lang = "en", nothingFollows = false, haptics = NoHaptics, castLink = CastLinkState.NONE, film = FilmEnd(),
        )
        return PlayerScreenState(inputs, surface).also {
            it.durationMs = 3_600_000L; it.positionMs = 600_000L
            it.bk.latchedForItemId = "ep-1"
            it.isPlaying = !paused
            it.chromeVisible = true
            it.focus = PlFocus.PLAY
        }
    }

    // ─── Which chrome is drawn ───────────────────────────────────────────────

    @Test fun `a phone held upright plays as today, and sideways draws the calm chrome`() {
        val s = state(CalmSurface.PHONE)
        s.upright = false
        assertTrue(s.calm)
        s.upright = true
        assertFalse(s.calm, "upright: the shipped chrome")
        s.upright = false
        assertTrue(s.calm, "turned back sideways")
    }

    @Test fun `the desktop and the TV do not care which way they are held`() {
        for (surface in listOf(CalmSurface.DESKTOP, CalmSurface.TV)) {
            val s = state(surface, handset = false)
            s.upright = true
            assertTrue(s.calm, "$surface")
        }
    }

    @Test fun `with the setting off nothing is calm on any surface`() {
        val s = state(null)
        s.upright = false
        assertFalse(s.calm)
    }

    // ─── What is drawn ───────────────────────────────────────────────────────

    private fun chrome(surface: CalmSurface, episode: Boolean = true, next: Boolean = true, cast: Boolean = false, onMore: () -> Unit = {}, onClick: (PlFocus) -> Unit = {}, onVolume: (Float) -> Unit = {}, onMute: () -> Unit = {}): @Composable () -> Unit = {
        PlayerCalmChrome(
            colors = DaylightColors, itemTitle = "t", episodeLine = "S01E01 · t", logoUrl = null, logoInk = null, seriesName = null,
            positionMs = 600_000L, durationMs = 3_600_000L, bufferedMs = 0L, scrubbing = false, scrubPos = 0L, scrubPreview = null,
            isPlaying = true, focus = PlFocus.PLAY, items = calmRowItems(surface, episode, next, hasPip = surface == CalmSurface.DESKTOP, hasFullscreen = surface == CalmSurface.DESKTOP),
            stallActive = false, surface = surface,
            castSlot = if (cast) ({ androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.testTag("cast-slot")) }) else null,
            onMore = onMore, onVolume = onVolume, onMute = onMute,
            onControlClick = onClick, onControlHover = {}, onSeekStart = {}, onSeekDrag = {}, onSeekEnd = {},
        )
    }

    @Test fun `the phone draws Back, the clock and Play on a TV in the top strip, minus 10, plus 30, Audio and Subs and the dots`() = runComposeUiTest {
        setContent { chrome(CalmSurface.PHONE, cast = true)() }
        onNodeWithTag(PLAYER_BACK_TAG).assertExists()
        onNodeWithTag(CALM_CLOCK_TAG).assertExists()
        onNodeWithTag("cast-slot").assertExists()
        onNodeWithTag(PLAYER_SKIP_BACK_TAG).assertExists()
        onNodeWithTag(PLAYER_PLAY_TAG).assertExists()
        onNodeWithTag(PLAYER_SKIP_FWD_TAG).assertExists()
        onNodeWithTag(CALM_MORE_TAG).assertExists()
        onNodeWithTag(PLAYER_EPISODES_TAG).assertDoesNotExist()   // in the dots
        onNodeWithTag(CALM_VOLUME_TAG).assertDoesNotExist()
    }

    @Test fun `with nothing to cast to the phone draws no Play on a TV`() = runComposeUiTest {
        setContent { chrome(CalmSurface.PHONE, cast = false)() }
        onNodeWithTag("cast-slot").assertDoesNotExist()
    }

    @Test fun `the desktop draws the volume, minus 10, plus 30 and Episodes for an episode, and no dots`() = runComposeUiTest {
        setContent { chrome(CalmSurface.DESKTOP)() }
        onNodeWithTag(PLAYER_BACK_TAG).assertExists()
        onNodeWithTag(CALM_CLOCK_TAG).assertExists()
        onNodeWithTag(CALM_VOLUME_TAG).assertExists()
        onNodeWithTag(PLAYER_SKIP_BACK_TAG).assertExists()
        onNodeWithTag(PLAYER_SKIP_FWD_TAG).assertExists()
        onNodeWithTag(PLAYER_EPISODES_TAG).assertExists()
        onNodeWithTag(CALM_MORE_TAG).assertDoesNotExist()
    }

    @Test fun `a film on the desktop has no Episodes button`() = runComposeUiTest {
        setContent { chrome(CalmSurface.DESKTOP, episode = false)() }
        onNodeWithTag(PLAYER_EPISODES_TAG).assertDoesNotExist()
        onNodeWithTag(CALM_VOLUME_TAG).assertExists()
    }

    @Test fun `the TV draws no Back, no minus 10 and no volume`() = runComposeUiTest {
        setContent { chrome(CalmSurface.TV)() }
        onNodeWithTag(PLAYER_BACK_TAG).assertDoesNotExist()
        onNodeWithTag(PLAYER_SKIP_BACK_TAG).assertDoesNotExist()
        onNodeWithTag(CALM_VOLUME_TAG).assertDoesNotExist()
        onNodeWithTag(PLAYER_EPISODES_TAG).assertExists()
    }

    @Test fun `a tap on the dots and on Back reaches the host`() = runComposeUiTest {
        var more = 0
        val clicks = ArrayList<PlFocus>()
        setContent { chrome(CalmSurface.PHONE, onMore = { more++ }, onClick = { clicks += it })() }
        onNodeWithTag(CALM_MORE_TAG).performClick()
        onNodeWithTag(PLAYER_BACK_TAG).performClick()
        onNodeWithTag(PLAYER_SKIP_BACK_TAG).performClick()
        onNodeWithTag(PLAYER_SKIP_FWD_TAG).performClick()
        assertEquals(1, more)
        assertEquals(listOf(PlFocus.BACK, PlFocus.SKIP_BACK, PlFocus.SKIP_FWD), clicks)
    }

    @Test fun `the speaker beside the slider mutes, and a click on the slider sets the level where it was clicked`() = runComposeUiTest {
        var mutes = 0
        val levels = ArrayList<Float>()
        setContent { chrome(CalmSurface.DESKTOP, onMute = { mutes++ }, onVolume = { levels += it })() }
        onNodeWithTag(CALM_MUTE_TAG).performClick()
        assertEquals(1, mutes)
        onNodeWithTag(CALM_VOLUME_SLIDER_TAG).performTouchInput { click(Offset(width * 0.25f, height / 2f)) }
        assertEquals(1, levels.size)
        assertEquals(0.25f, levels.single(), 0.02f)
    }

    // ─── ⋯ ───────────────────────────────────────────────────────────────────

    @Test fun `the dots menu lists what it holds and a row picks`() = runComposeUiTest {
        val picked = ArrayList<CalmMoreItem>()
        setContent {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                CalmMoreMenuLayer(open = true, items = calmMoreItems(isEpisode = true, hasNextEp = true, hasPip = true), onPick = { picked += it }, onDismiss = {})
            }
        }
        for (item in CalmMoreItem.values().filter { it != CalmMoreItem.FULLSCREEN && it != CalmMoreItem.ROTATE && it != CalmMoreItem.TRACKS }) onNodeWithTag(calmMoreTag(item)).assertExists()
        onNodeWithTag(calmMoreTag(CalmMoreItem.LOCK)).performClick()
        assertEquals(listOf(CalmMoreItem.LOCK), picked)
    }

    @Test fun `the dots menu draws Audio and Subs first when the desktop's row has no room for it (DEB-11125, FR-21 step 4), and a row picks`() = runComposeUiTest {
        val picked = ArrayList<CalmMoreItem>()
        setContent {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                CalmMoreMenuLayer(open = true, items = calmMoreItems(true, true, false, hasFullscreen = true, hasLock = false, hasTracks = true), onPick = { picked += it }, onDismiss = {})
            }
        }
        onNodeWithText("Audio & Subs").assertExists()
        val top = { t: CalmMoreItem -> onNodeWithTag(calmMoreTag(t)).getUnclippedBoundsInRoot().top.value }
        assertTrue(top(CalmMoreItem.TRACKS) < top(CalmMoreItem.EPISODES), "Audio & Subs stands first")
        onNodeWithTag(calmMoreTag(CalmMoreItem.TRACKS)).performClick()
        assertEquals(listOf(CalmMoreItem.TRACKS), picked)
    }

    @Test fun `the dots menu draws Full screen and Rotate when they are offered, Rotate last, and a row picks`() = runComposeUiTest {
        val picked = ArrayList<CalmMoreItem>()
        setContent {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                CalmMoreMenuLayer(open = true, items = calmMoreItems(false, false, hasPip = true, hasFullscreen = true, hasRotate = true), onPick = { picked += it }, onDismiss = {})
            }
        }
        onNodeWithTag(calmMoreTag(CalmMoreItem.FULLSCREEN)).assertExists()
        onNodeWithTag(calmMoreTag(CalmMoreItem.ROTATE)).performClick()
        assertEquals(listOf(CalmMoreItem.ROTATE), picked)
    }

    @Test fun `Rotate in the dots turns the phone to the other orientation and back, as the shipped button does`() {
        val s = state(CalmSurface.PHONE)
        assertFalse(s.landscapeForced)
        s.calmMoreOpen = true
        s.calmMore(CalmMoreItem.ROTATE)
        assertTrue(s.landscapeForced)
        assertFalse(s.calmMoreOpen, "a row closes the menu")
        s.calmMore(CalmMoreItem.ROTATE)
        assertFalse(s.landscapeForced)
    }

    @Test fun `closed, the dots menu draws nothing`() = runComposeUiTest {
        setContent {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                CalmMoreMenuLayer(open = false, items = calmMoreItems(true, true, true), onPick = {}, onDismiss = {})
            }
        }
        onNodeWithTag(CALM_MORE_MENU_TAG).assertDoesNotExist()
    }

    @Test fun `Lock in the dots locks the phone and hides the chrome, as the rail's did`() {
        val s = state(CalmSurface.PHONE)
        s.calmMoreOpen = true
        s.calmMore(CalmMoreItem.LOCK)
        assertTrue(s.locked)
        assertFalse(s.calmMoreOpen)
        assertFalse(s.chromeVisible)
    }

    @Test fun `Episodes in the dots opens the season sheet`() {
        val s = state(CalmSurface.PHONE)
        s.epRailOpen = false
        s.calmMoreOpen = true
        s.calmMore(CalmMoreItem.EPISODES)
        assertTrue(s.epRailOpen)
        assertFalse(s.calmMoreOpen)
    }

    @Test fun `Back out of the dots closes the menu and leaves the chrome and the film where they are`() {
        val s = state(CalmSurface.PHONE)
        s.calmMoreOpen = true
        s.playerBack()
        assertFalse(s.calmMoreOpen)
        assertTrue(s.chromeVisible)
    }

    // ─── Esc on the desktop (FR-6, FR-10) ────────────────────────────────────

    @Test fun `Esc while paused hides the chrome on the desktop and the page never arrives for that pause`() {
        val s = state(CalmSurface.DESKTOP, paused = true)
        s.playerBack()
        assertFalse(s.chromeVisible)
        assertTrue(s.calmHushed)
        assertFalse(s.calmPageEligible)
        s.wake()
        assertTrue(s.chromeVisible, "a key or the mouse brings it back")
        assertTrue(s.calmPageEligible, "and a new wait with it")
    }

    // ─── The volume (FR-10) ──────────────────────────────────────────────────

    @Test fun `the slider sets the film's own level and un-mutes, and the speaker mutes and restores`() {
        RemoteControl.videoVolume.sync(1f, false)
        val v = CalmVolumeState()
        v.set(0.4f)
        assertEquals(40, RemoteControl.videoVolume.percent)
        assertFalse(RemoteControl.videoVolume.muted)
        v.toggleMute()
        assertTrue(v.muted)
        assertEquals(40, RemoteControl.videoVolume.percent, "muted, the level it had is kept")
        v.toggleMute()
        assertFalse(v.muted)
        assertEquals(0.4f, v.level)
        RemoteControl.videoVolume.sync(1f, false)
    }
}
