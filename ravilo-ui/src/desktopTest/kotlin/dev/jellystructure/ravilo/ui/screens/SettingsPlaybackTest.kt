package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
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
                    val answer = if (request.url.encodedPath == "/api/tv/config") body else null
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
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Autoplay next episode")).fetchSemanticsNodes().isNotEmpty() }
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
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Autoplay next episode")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, onAllNodes(hasText("Playback")).fetchSemanticsNodes().size)
        assertEquals(0, onAllNodes(hasText("Show progress on Continue Watching")).fetchSemanticsNodes().size)
    }
}
