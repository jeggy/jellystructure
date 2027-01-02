package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import dev.jellystructure.ravilo.ui.seams.CastLinkState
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
 * DEB-12119 — on a series episode on the TV, OK on a button of the row (Previous, Episodes, Audio & Subs, Next) runs that button's action and the video keeps playing.
 * The state is the real one and the keys are the ones the remote sends: Up, Down, Left / Right, OK.
 */
class PlayerCalmSeriesRowSelectTest {
    private object NoHaptics : HapticFeedback { override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {} }

    private val ready = PlayerSessionState.Ready(StreamTicket(
        jellyfinBaseUrl = "", accessToken = "", itemId = "ep-2", container = "mkv", directPlay = true,
        hlsUrl = "/api/tv/stream/ep-2/master.m3u8", expiresAt = 0L,
    ))

    private fun entry(id: String) = PlayerEpisodeEntry(
        id = id, numberLabel = "1", title = "t-$id", kicker = "S01E01", durationLabel = "42m", progressPct = 0f, watched = false, stillUrls = listOf("/still/$id.jpg"), overview = null,
    )

    private fun state(navigated: MutableList<String>): PlayerScreenState {
        val client = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:1", { "token" }, platform = "tv")
        val inputs = PlayerScreenInputs(
            itemId = "ep-2", itemTitle = "t", itemKicker = null, nextEpisodeId = "ep-3", nextEpisodeLabel = "S01E03", nextEpisodeTitle = "Toka",
            episodes = listOf(entry("ep-1"), entry("ep-2"), entry("ep-3")), currentEpIndex = 1, seriesId = null, originalLanguage = null, posterUrl = null, segments = TvSegmentMarkers(),
            logoUrl = null, logoInk = null, seriesName = null, resume = PlayerResumeStore("", {}), store = PlayerStore(client, boundsStart = false),
            onBack = {}, onNavigateToEpisode = { navigated += it }, startAtMs = null, sessionState = ready, serverBaseUrl = "http://127.0.0.1:1",
            handset = false, lang = "en", nothingFollows = false, haptics = NoHaptics, castLink = CastLinkState.NONE, film = FilmEnd(),
        )
        return PlayerScreenState(inputs, CalmSurface.TV).also {
            it.durationMs = 3_600_000L; it.positionMs = 600_000L
            it.bk.latchedForItemId = "ep-2"
            it.isPlaying = true
            it.arrowsAlwaysSeek = false   // Android TV: ← / → walk the row with the controls up (the desktop's seek on every arrow, R329)
        }
    }

    /** The QA's sequence: controls up with Up, Down to ▶, then [walk] steps of Left (negative) or Right (positive). */
    private fun PlayerScreenState.walkTo(steps: Int) {
        dpadUp(); dpadDown()
        assertEquals(PlFocus.PLAY, focus, "Down from the bar lands on ▶")
        repeat(kotlin.math.abs(steps)) { if (steps < 0) dpadLeft() else dpadRight() }
    }

    @Test fun `OK on Audio and Subs in a series opens the picker and the video keeps playing`() {
        val s = state(mutableListOf())
        s.walkTo(1)
        assertEquals(PlFocus.TRACKS, s.focus)
        s.dpadSelect()
        assertTrue(s.pickerOpen, "the panel opened")
        assertTrue(s.isPlaying, "the video keeps playing")
    }

    @Test fun `OK on Episodes in a series opens the rail and the video keeps playing`() {
        val s = state(mutableListOf())
        s.walkTo(-1)
        assertEquals(PlFocus.EPISODES, s.focus)
        s.dpadSelect()
        assertTrue(s.epRailOpen, "the rail opened")
        assertTrue(s.isPlaying, "the video keeps playing")
    }

    @Test fun `OK on Previous in a series goes to the previous episode and does not pause`() {
        val navigated = mutableListOf<String>()
        val s = state(navigated)
        s.walkTo(-2)
        assertEquals(PlFocus.PREVIOUS_EP, s.focus)
        s.dpadSelect()
        assertEquals(listOf("ep-1"), navigated)
        assertTrue(s.isPlaying, "the video keeps playing")
    }

    @Test fun `OK on Next in a series plays the next episode and does not pause`() {
        val navigated = mutableListOf<String>()
        val s = state(navigated)
        s.walkTo(2)
        assertEquals(PlFocus.NEXT_EP, s.focus)
        s.dpadSelect()
        assertEquals(listOf("ep-3"), navigated)
        assertFalse(s.pickerOpen)
        assertTrue(s.isPlaying, "the video keeps playing")
    }

    /**
     * The symptom of DEB-12119 is also what R178 / R251 / R350 (FR-7) promise when the controls have gone by the time OK lands: the highlight stays on the control, OK on a
     * hidden screen only pauses, and the highlight is put on ▶. The controls auto-hide 3.6 s after the last key ([PLAYER_CHROME_HIDE_MS]), so an OK that comes later than that
     * (a screenshot between the walk and the OK) pauses in a series as in a film.
     */
    @Test fun `OK after the controls have auto-hidden pauses and lands on play, in a series as in a film`() {
        val s = state(mutableListOf())
        s.walkTo(1)
        assertEquals(PlFocus.TRACKS, s.focus)
        s.hideChrome()   // chromeHideTimer's hide, PLAYER_CHROME_HIDE_MS after the last key
        s.dpadSelect()
        assertFalse(s.pickerOpen, "a hidden screen's OK does not run the control the highlight was on")
        assertFalse(s.isPlaying, "it pauses")
        assertEquals(PlFocus.PLAY, s.focus, "and the highlight lands on ▶")
    }
}
