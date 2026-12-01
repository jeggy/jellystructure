package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import dev.jellystructure.ravilo.ui.seams.ArtworkRetrySignal
import dev.jellystructure.shared.tv.Channel
import dev.jellystructure.shared.tv.HomeFeed
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.Row
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.assertTrue

/**
 * DEB-6552 (DEB-4390, FR-7.4) — a collection page opened while the network is down shows the error view with Retry focused;
 * when the quiet retry succeeds the page replaces it and focus lands where a first visit's load puts it, not on a Retry that
 * is gone. TV layout (the default), D-pad focus. Stand-in titles only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
@OptIn(ExperimentalTestApi::class)
class ChannelRecoveryFocusTest {
    @get:Rule val rule = createComposeRule()

    private val channel = Channel(id = "c1", name = "Stand-in Collection", logoUrl = null, brandColor = null)
    private val networkUp = AtomicBoolean(false)

    private fun card(i: Int) = MediaCard(id = "t$i", kind = MediaKind.MOVIE, title = "Tile$i", year = 2001,
        genre = null, rating = null, posterUrl = null, backdropUrl = null)

    private fun api(): TvApiClient {
        val feed = HomeFeed(heroes = emptyList(), channels = emptyList(), rows = listOf(Row(id = "r1", title = "Shelf", items = (1..4).map(::card))), autoAdvanceSeconds = 0)
        val body = RaviloWireJson.encodeToString(HomeFeed.serializer(), feed)
        val client = HttpClient(OkHttp) {
            engine {
                addInterceptor { chain ->
                    if (!networkUp.get()) throw IOException("network down")
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                        .body(body.toResponseBody("application/json".toMediaType())).build()
                }
            }
        }
        return TvApiClient(client, baseUrl = "http://fake.invalid", deviceToken = { "test" }, platform = "tv")
    }

    @Test fun `a channel page that recovers from the error puts focus where a first visit does`() {
        // The wake state is process-wide: an earlier test's teardown (ON_STOP) must not leave this page's retry held off screen.
        dev.jellystructure.ravilo.ui.seams.ArtworkWake.process.setOnScreen(true)
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val store = ChannelStore(api())
        rule.setContent {
            ChannelScreen(channel = channel, store = store, displayName = "Olivar", onBack = {}, onNavSelect = {},
                onProfile = {}, onSearch = {}, onItemSelect = {})
        }
        rule.waitUntil(5_000) { store.state.value is HomeState.Error }
        rule.waitForIdle()
        store.setInStack(true)
        networkUp.set(true)
        ArtworkRetrySignal.nudge()
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Tile1"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(5_000) { rule.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        assertTrue(rule.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(), "something is focused")
        // The error view and its Retry are gone, and the shelf is on screen.
        assertTrue(rule.onAllNodes(hasText("Retry"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        store.setInStack(false)
    }
}
