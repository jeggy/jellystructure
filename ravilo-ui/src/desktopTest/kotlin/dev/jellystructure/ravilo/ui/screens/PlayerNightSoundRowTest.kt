package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import com.sun.net.httpserver.HttpServer
import dev.jellystructure.ravilo.ui.seams.CastLinkState
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import dev.jellystructure.shared.tv.RaviloWireJsonWithDefaults
import dev.jellystructure.shared.tv.StreamTicket
import dev.jellystructure.shared.tv.TvApiClient
import dev.jellystructure.shared.tv.TvSegmentMarkers
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * DEB-10059 (FR-1, FR-10, FR-11) — the Night sound row in the TV player's Audio & Subs, run through the player's own keys: Down reaches it
 * after the audio tracks, OK flips it, stores it, asks for one restream with the new value (none when the ticket already says it), and
 * the panel stays open on the row. And drawn: above *Sound plays on*, with `on`/`off` and the hint line.
 */
@OptIn(ExperimentalTestApi::class)
class PlayerNightSoundRowTest {
    private object NoHaptics : HapticFeedback { override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {} }

    private fun ticket(nightSound: Boolean) = StreamTicket(
        jellyfinBaseUrl = "", accessToken = "", itemId = "item-1", container = "mkv", directPlay = false,
        hlsUrl = "/api/tv/stream/item-1/master.m3u8", expiresAt = 0L, audioStreamIndex = 1, nightSound = nightSound,
    )

    private fun <T> withServer(block: (TvApiClient, MutableList<String>) -> T): T {
        val restreams = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val body = ex.requestBody.readBytes().decodeToString()
            val out = if (ex.requestURI.path == "/api/tv/playback/restream") {
                restreams += body
                RaviloWireJsonWithDefaults.encodeToString(StreamTicket.serializer(), ticket(nightSound = true))
            } else "{}"
            val bytes = out.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            return block(TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${server.address.port}", { "token" }, platform = "tv"), restreams)
        } finally { server.stop(0) }
    }

    private fun state(client: TvApiClient, sw: NightSoundSwitch, ticketSays: Boolean): PlayerScreenState {
        val inputs = PlayerScreenInputs(
            itemId = "item-1", itemTitle = "t", itemKicker = null, nextEpisodeId = null, nextEpisodeLabel = null, nextEpisodeTitle = null,
            episodes = null, currentEpIndex = 0, seriesId = null, originalLanguage = null, posterUrl = null, segments = TvSegmentMarkers(),
            logoUrl = null, logoInk = null, seriesName = null, resume = PlayerResumeStore("", {}),
            store = PlayerStore(client, boundsStart = false, nightSound = { sw.forRequest() }),
            onBack = {}, onNavigateToEpisode = null, startAtMs = null, sessionState = PlayerSessionState.Ready(ticket(ticketSays)),
            serverBaseUrl = "http://127.0.0.1:1", handset = false, lang = "en", nothingFollows = false, haptics = NoHaptics,
            castLink = CastLinkState.NONE, film = FilmEnd(),
        )
        return PlayerScreenState(inputs).also { it.nightSound = sw; it.chromeVisible = true }
    }

    private fun waitFor(what: String, timeoutMs: Long = 10_000L, cond: () -> Boolean) {
        val until = System.currentTimeMillis() + timeoutMs
        while (!cond()) {
            if (System.currentTimeMillis() > until) fail("timed out waiting for $what")
            Thread.sleep(20)
        }
    }

    private fun switch(on: Boolean, stored: MutableList<Boolean> = mutableListOf()) =
        NightSoundSwitch(load = { on }, save = { stored += it }, tv = { true }).also { it.setServed(true) }

    @Test fun `Down reaches the row after the audio tracks, OK flips it, stores it and asks for one restream with the new value`() = runComposeUiTest {
        withServer { client, restreams ->
            val stored = mutableListOf<Boolean>()
            val sw = switch(on = false, stored = stored)
            val s = state(client, sw, ticketSays = false)
            s.bk.sessionAudioIndex = 1   // a single-audio stream carrying track 1, with subtitle 6 burned in (what the ticket's load sets)
            s.bk.burnedSubIndex = 6
            s.openPicker()
            val groups = s.pickerGroups.size
            s.dpadDown()
            assertEquals(groups, s.pickerIdx, "one past the last language")
            assertEquals(AudioTailRow.NIGHT_SOUND, s.audioTailRowFocused())
            s.dpadDown()
            assertEquals(groups, s.pickerIdx, "the last row on this TV (no speaker seen): Down stops")
            s.dpadSelect()
            assertTrue(sw.on.value, "flipped")
            assertEquals(listOf(true), stored, "remembered on the TV")
            assertTrue(s.pickerOpen, "the panel stays open")
            assertEquals(groups, s.pickerIdx, "on the row")
            waitFor("the restream") { restreams.size == 1 }
            assertTrue("\"night_sound\":true" in restreams.single(), restreams.single())
            assertTrue("\"audio_stream_index\":1" in restreams.single(), "the audio track the viewer is on: ${restreams.single()}")
            assertTrue("\"subtitle_stream_index\":6" in restreams.single(), "the burned-in subtitle: ${restreams.single()}")
            Thread.sleep(300)
            assertEquals(1, restreams.size, "exactly one")
            s.store.close()
        }
    }

    @Test fun `OK does not restream when the ticket already says the new value`() = runComposeUiTest {
        withServer { client, restreams ->
            // FR-10: On was asked for and the ticket said no; Off is what plays already.
            val sw = switch(on = true)
            val s = state(client, sw, ticketSays = false)
            s.openPicker()
            s.dpadDown()
            s.dpadSelect()
            assertFalse(sw.on.value)
            Thread.sleep(500)
            assertEquals(emptyList(), restreams.toList(), "nothing restreams")
            s.store.close()
        }
    }

    @Test fun `no row without the server's feature - Down stays on the audio tracks`() = runComposeUiTest {
        withServer { client, _ ->
            val sw = NightSoundSwitch(load = { false }, save = {}, tv = { true })
            val s = state(client, sw, ticketSays = false)
            s.openPicker()
            s.dpadDown()
            assertEquals(s.pickerGroups.size - 1, s.pickerIdx)
            assertEquals(null, s.audioTailRowFocused())
            s.store.close()
        }
    }

    // TrackPicker's own list cannot be laid out in this harness (two scroll effects await its first layout and the desktop test's
    // AwaitFirstLayoutModifier throws), so the tail is drawn here exactly as TrackPicker draws it: [audioTailRows]' order, one
    // [AudioTailRowView] each, the first carrying the rule.
    @Test fun `drawn above Sound plays on, with its value on the right and the unavailable line`() = runComposeUiTest {
        val night = NightSoundUi(on = true, focused = true, hintKey = "sound.night_unavailable")
        val sound = SoundPickerUi(place = "This TV", rowFocused = false, level = false, rows = emptyList(), idx = 0)
        setContent {
            Column {
                audioTailRows(nightSound = true, soundPlaysOn = true).forEachIndexed { i, row ->
                    AudioTailRowView(row, first = i == 0, night, sound, DaylightColors, onTapNight = {}, onTapSound = {})
                }
            }
        }
        val n = onNodeWithTag("tv-night-sound").getBoundsInRoot()
        val p = onNodeWithTag("tv-sound-plays-on").getBoundsInRoot()
        assertTrue(n.bottom <= p.top, "Night sound is above Sound plays on ($n, $p)")
        onNodeWithText("Night sound").assertExists()
        onNodeWithText("On").assertExists()
        onNodeWithText("Not available for this title").assertExists()
        onNodeWithText("Voices up, loud moments down").assertDoesNotExist()
    }

    @Test fun `off, with the plain hint line`() = runComposeUiTest {
        setContent { NightSoundRow(NightSoundUi(on = false, focused = false, hintKey = "sound.night_hint"), DaylightColors) {} }
        onNodeWithText("Off").assertExists()
        onNodeWithText("Voices up, loud moments down").assertExists()
    }
}
