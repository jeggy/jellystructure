package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import dev.jellystructure.ravilo.ui.seams.CastLinkState
import dev.jellystructure.shared.tv.StreamTicket
import dev.jellystructure.shared.tv.TvApiClient
import dev.jellystructure.shared.tv.TvSegmentMarkers
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-11209 (DEB-11168 FR-23) — a Next-up card up does not keep the calm player's controls up: the hide timer takes them down (and the slot travels back
 * down with them), and the handset's gesture layer stays live for the tap that hides them. The shipped player still holds its controls while the card is up.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerCalmNextUpHidesControlsTest {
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
            it.isPlaying = true
            it.chromeVisible = true
            it.focus = PlFocus.PLAY
        }
    }

    @Test fun the_helper_holds_only_the_shipped_players_controls() {
        assertTrue(nextUpHoldsControls(calm = false, nextUpVisible = true))
        assertFalse(nextUpHoldsControls(calm = true, nextUpVisible = true))
        assertFalse(nextUpHoldsControls(calm = false, nextUpVisible = false))
        assertFalse(nextUpHoldsControls(calm = true, nextUpVisible = false))
    }

    @Test fun the_calm_players_controls_hide_on_their_timer_with_the_card_up() = runTest {
        val s = state()
        s.nextUpVisible = true
        s.wake()
        s.chromeHideTimer()
        assertFalse(s.chromeVisible, "the controls hide while the card stands")
        assertTrue(s.nextUpVisible, "and the card stays")
    }

    @Test fun the_shipped_players_controls_stay_up_while_the_card_is_up() = runTest {
        val s = state(calm = false)
        s.nextUpVisible = true
        s.wake()
        s.chromeHideTimer()
        assertTrue(s.chromeVisible)
    }
}
