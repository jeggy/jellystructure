package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.RaviloThemes
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * DEB-6479 (FR-1) — Settings' Playback section holds *Autoplay next episode* alone: the desktop's preferences and the
 * handset/web page both draw it, and neither draws *Show progress on Continue Watching* any more. The TV layout's walk
 * is `SettingsFocusTest`'s; the remaining switch's write is `SettingsWriteRollbackTest`'s.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsPlaybackTest {
    private fun store(): SettingsStore {
        val config = RaviloConfig(themeFollow = false, theme = RaviloThemes.NOIR, themeDark = RaviloThemes.NOIR)
        val body = RaviloWireJson.encodeToString(RaviloConfig.serializer(), config)
        val client = HttpClient(OkHttp) {
            engine {
                addInterceptor { chain ->
                    val request = chain.request()
                    // The config is served and a viewer-settings write is accepted: a refused write rolls the pick back
                    // (SettingsStore.write), and a test that waits for the pick would race that rollback on a loaded runner.
                    val answer = when {
                        request.url.encodedPath == "/api/tv/config" -> body
                        request.method == "PUT" && request.url.encodedPath == "/api/tv/settings" -> "{}"
                        else -> null
                    }
                    Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                        .code(if (answer != null) 200 else 404).message(if (answer != null) "OK" else "Not Found")
                        .body((answer ?: "").toResponseBody("application/json".toMediaType())).build()
                }
            }
        }
        return SettingsStore(TvApiClient(client, baseUrl = "http://fake.invalid", deviceToken = { "test" }, platform = "desktop"))
    }

    @Test fun `the desktop preferences show Autoplay under Playback and no Show progress`() = runComposeUiTest {
        val store = store()
        setContent {
            DesktopSettingsPanel(store, "Olivar", {}, {}, onChangePassword = {}, onSignOut = {}, onClose = {})
        }
        waitUntil(timeoutMillis = 15_000) { onAllNodes(hasText("Autoplay next episode")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, onAllNodes(hasText("Playback")).fetchSemanticsNodes().size)
        assertEquals(0, onAllNodes(hasText("Show progress on Continue Watching")).fetchSemanticsNodes().size)
    }

    @Test fun `the handset page shows Autoplay under Playback and no Show progress`() = runComposeUiTest {
        val store = store()
        setContent {
            CompositionLocalProvider(LocalHandset provides true) {
                SettingsScreen(store = store, displayName = "Olivar", onSignOut = {}, onBack = {})
            }
        }
        waitUntil(timeoutMillis = 15_000) { onAllNodes(hasText("Autoplay next episode")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, onAllNodes(hasText("Playback")).fetchSemanticsNodes().size)
        assertEquals(0, onAllNodes(hasText("Show progress on Continue Watching")).fetchSemanticsNodes().size)
    }

    /** DEB-8666 (FR-5) — Linux: an `AdwCombo` under Autoplay, the line as its subtitle, the resolved count shown; a pick writes it. */
    @Test fun `the Linux preferences draw the still-watching combo under Autoplay and a pick selects it`() = runComposeUiTest {
        val store = store()
        setContent {
            DesktopSettingsPanel(store, "Olivar", {}, {}, onChangePassword = {}, onSignOut = {}, onClose = {})
        }
        waitUntil(timeoutMillis = 15_000) { onAllNodes(hasText("Ask if I'm still watching", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        onNode(hasText("Ask if I'm still watching", substring = true)).assertTextContains("After this many episodes in a row, if nobody touches anything.", substring = true)
        onNode(hasText("Ask if I'm still watching", substring = true)).assertTextContains("10", substring = true)
        assertEquals(10, (store.state.value as SettingsState.Loaded).config.stillWatchingEpisodes)
        onNode(hasText("Ask if I'm still watching", substring = true)).performClick()
        listOf("Off", "3", "5").forEach { waitUntil(timeoutMillis = 15_000) { onAllNodes(hasText(it)).fetchSemanticsNodes().isNotEmpty() } }
        onNode(hasText("5")).performClick()
        waitUntil(timeoutMillis = 15_000) { (store.state.value as SettingsState.Loaded).config.stillWatchingEpisodes == 5 }
    }

    @Test fun `the handset page draws the still-watching choices whether Autoplay is on or off`() = runComposeUiTest {
        val store = store()
        setContent {
            CompositionLocalProvider(LocalHandset provides true) {
                SettingsScreen(store = store, displayName = "Olivar", onSignOut = {}, onBack = {})
            }
        }
        waitUntil(timeoutMillis = 15_000) { onAllNodes(hasText("Autoplay next episode")).fetchSemanticsNodes().isNotEmpty() }
        waitUntil(timeoutMillis = 15_000) { onAllNodes(hasText("Ask if I'm still watching")).fetchSemanticsNodes().isNotEmpty() }
        listOf("3", "5", "10").forEach { assertEquals(1, onAllNodes(hasText(it)).fetchSemanticsNodes().size, it) }
        // The theme's own *Off* sits above: the still-watching one is the last on the page.
        onAllNodes(hasText("Off")).onLast().performClick()
        waitUntil(timeoutMillis = 15_000) { (store.state.value as SettingsState.Loaded).config.stillWatchingEpisodes == 0 }
    }
}
