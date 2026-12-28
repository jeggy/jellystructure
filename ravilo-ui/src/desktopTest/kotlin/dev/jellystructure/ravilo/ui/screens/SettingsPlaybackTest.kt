package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertTextContains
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

    /** DEB-11091 (DEB-9778 FR-18) — the Linux and Mac window carries *Old video player*, off, with no badge and no *New video player* row; a click flips the device setting. */
    @Test fun `the desktop preferences show Old video player under Playback and a click flips it`() = runComposeUiTest {
        val before = OldVideoPlayer.setting.enabled
        try {
            OldVideoPlayer.setting.enabled = false
            val store = store()
            setContent {
                DesktopSettingsPanel(store, "Olivar", {}, {}, onChangePassword = {}, onSignOut = {}, onClose = {})
            }
            waitUntil(timeoutMillis = 15_000) { onAllNodes(hasText("Old video player")).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(0, onAllNodes(hasText("EXPERIMENTAL")).fetchSemanticsNodes().size)
            assertEquals(0, onAllNodes(hasText("New video player")).fetchSemanticsNodes().size)
            onNode(hasText("Old video player")).performClick()
            waitForIdle()
            assertEquals(true, OldVideoPlayer.setting.enabled)
        } finally {
            OldVideoPlayer.setting.enabled = before
        }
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

    private fun count(store: SettingsStore) = (store.state.value as SettingsState.Loaded).config.stillWatchingEpisodes

    /** DEB-8928 (FR-5a) — Linux: the switch, then the spin row with its line as the subtitle, the number, − and +; the switch off takes the row away. */
    @Test fun `the Linux preferences draw the still-watching switch and the spin row under Autoplay`() = runComposeUiTest {
        val store = store()
        setContent {
            DesktopSettingsPanel(store, "Olivar", {}, {}, onChangePassword = {}, onSignOut = {}, onClose = {})
        }
        waitUntil(timeoutMillis = 15_000) { onAllNodes(hasText("Ask if I'm still watching", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        onNode(hasText("After this many episodes in a row, if nobody touches anything.")).assertExists()
        assertEquals(10, count(store))
        onNode(hasContentDescription("More")).performClick()
        onNode(hasContentDescription("More")).performClick()
        assertEquals(12, count(store))
        onNode(hasContentDescription("Fewer")).performClick()
        assertEquals(11, count(store))
        onNode(hasText("Ask if I'm still watching", substring = true)).performClick()
        waitUntil(timeoutMillis = 15_000) { count(store) == 0 }
        waitUntil(timeoutMillis = 15_000) { onAllNodes(hasText("Episodes before asking", substring = true)).fetchSemanticsNodes().isEmpty() }
        onNode(hasText("Ask if I'm still watching", substring = true)).performClick()
        waitUntil(timeoutMillis = 15_000) { count(store) == 10 }
        waitUntil(timeoutMillis = 15_000) { onAllNodes(hasText("Episodes before asking", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    /** DEB-8928 (FR-5a) — the Mac: a field and the ▲/▼ beside it, in the row's own place; ▲ steps up, ▼ down, and the ends are disabled. */
    @Test fun `the Mac count row steps with its arrows and disables the ends`() = runComposeUiTest {
        val store = store()
        waitUntil(timeoutMillis = 15_000) { store.state.value is SettingsState.Loaded }
        setContent {
            val shown by store.state.collectAsState()
            val n = (shown as? SettingsState.Loaded)?.config?.stillWatchingEpisodes ?: 10
            MacCountRow("Episodes before asking", n, store::stepStillWatching, store::setStillWatchingCount, store::commitStillWatching)
        }
        onNode(hasContentDescription("More")).performClick()
        assertEquals(11, count(store))
        onNode(hasContentDescription("Fewer")).performClick()
        onNode(hasContentDescription("Fewer")).performClick()
        assertEquals(9, count(store))
        store.setStillWatchingCount(1)
        waitForIdle()
        onNode(hasContentDescription("Fewer")).assertIsNotEnabled()
        store.setStillWatchingCount(99)
        waitForIdle()
        onNode(hasContentDescription("More")).assertIsNotEnabled()
    }

    /** DEB-8928 (FR-5a) — the phone: the switch, then − n + whether Autoplay is on or off; seven taps on + from 10 show 17; the switch off draws no count. */
    @Test fun `the handset page draws the still-watching switch and count`() = runComposeUiTest {
        val store = store()
        setContent {
            CompositionLocalProvider(LocalHandset provides true) {
                SettingsScreen(store = store, displayName = "Olivar", onSignOut = {}, onBack = {})
            }
        }
        waitUntil(timeoutMillis = 15_000) { onAllNodes(hasText("Autoplay next episode")).fetchSemanticsNodes().isNotEmpty() }
        waitUntil(timeoutMillis = 15_000) { onAllNodes(hasText("Episodes before asking")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, onAllNodes(hasText("Ask if I'm still watching")).fetchSemanticsNodes().size)
        assertEquals(1, onAllNodes(hasText("After this many episodes in a row, if nobody touches anything.")).fetchSemanticsNodes().size)
        repeat(7) { onNode(hasContentDescription("More")).performClick() }
        assertEquals(17, count(store))
        onNode(hasText("17")).assertExists()
        // The pick is a switch, not a choice among numbers: none of the old pills is drawn.
        listOf("3", "5").forEach { assertEquals(0, onAllNodes(hasText(it)).fetchSemanticsNodes().size, it) }
        onNode(hasText("Ask if I'm still watching")).performClick()
        waitUntil(timeoutMillis = 15_000) { count(store) == 0 }
        waitUntil(timeoutMillis = 15_000) { onAllNodes(hasText("Episodes before asking")).fetchSemanticsNodes().isEmpty() }
    }

    /** FR-5a — the remote's number keys: a digit replaces the number, a second within 1.5 s makes two, a third starts again; 0 on its own is nothing. */
    @Test fun `typed digits make one or two digits and ignore a lone zero`() {
        val d = DigitEntry()
        assertEquals(1, d.key(1, 0))
        assertEquals(15, d.key(5, 400))
        assertEquals(7, d.key(7, 800), "a third digit starts again")
        assertEquals(null, d.key(0, 10_000), "0 alone is ignored")
        assertEquals(null, d.key(0, 10_100), "00 is ignored")
        assertEquals(3, d.key(3, 20_000))
        assertEquals(3, d.key(3, 22_000), "a pause starts again")
        assertEquals(10, d.key(1, 30_000).let { d.key(0, 30_500) })
    }
}
