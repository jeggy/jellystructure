package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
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

/**
 * DEB-10004 (DEB-9897 FR-3) — on Android's own focus search, at a TV's size: Right from a channel's name whose line has
 * nothing to move to keeps focus on the name, where it used to take a cell of the line above; a line whose next programme
 * is hours ahead takes that programme. Stand-in channels and programmes only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi")
@OptIn(ExperimentalTestApi::class)
class LiveTvGuideRightFromChannelAndroidTest {
    @get:Rule val rule = createComposeRule()

    private fun api(): TvApiClient {
        val now = System.currentTimeMillis()
        val m = 60_000L
        val h = 60 * m
        fun programme(channel: Int, name: String, startMs: Long, endMs: Long) =
            """{"channel_id":"c$channel","name":"$name","start_ms":$startMs,"end_ms":$endMs}"""
        val channels = listOf("Chan One", "Chan Two", "Chan Three", "Chan Four").mapIndexed { i, name ->
            """{"channel_id":"c${i + 1}","name":"$name","number":${i + 1},"order":${i + 1},"shown":true,"logo_url":null,"category":"","has_guide":true}"""
        }.joinToString(",", "[", "]")
        val guide = listOf(
            programme(1, "Over Show", now - 3 * h, now - h),
            programme(1, "Live Show", now - h, now + h),
            programme(1, "Later Show", now + h, now + 2 * h),
            // Chan Two: no listing at all.
            programme(3, "Ended Show", now - 4 * h, now - 3 * h),
            programme(4, "Ahead Show", now + 6 * h, now + 7 * h),
        ).joinToString(",", "[", "]")
        val client = HttpClient(OkHttp) {
            engine {
                addInterceptor { chain ->
                    val path = chain.request().url.encodedPath
                    val body = when { path.endsWith("/channels") -> channels; path.endsWith("/guide") -> guide; else -> "[]" }
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                        .body(body.toResponseBody("application/json".toMediaType())).build()
                }
            }
        }
        return TvApiClient(client, baseUrl = "http://fake.invalid", deviceToken = { "test" }, platform = "tv")
    }

    private fun open() {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val store = LiveTvGuideStore(api())
        rule.setContent { LiveTvGuideScreen(store = store, displayName = "A", onBack = {}, onTuneChannel = {}) }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Live Show")).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun assertFocusLandsOn(text: String) {
        runCatching { rule.waitUntil(5_000) { rule.onAllNodes(isFocused() and hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() } }
        rule.waitForIdle()
        rule.onNode(isFocused()).assertTextContains(text, substring = true)
    }

    @Test fun `Right from a channel with no listing keeps focus on its name`() {
        open()
        press(Key.DirectionDown)
        assertFocusLandsOn("Chan Two")
        press(Key.DirectionRight)
        assertFocusLandsOn("Chan Two")
    }

    @Test fun `Right from a channel whose only programme has ended keeps focus on its name`() {
        open()
        press(Key.DirectionDown, times = 2)
        assertFocusLandsOn("Chan Three")
        press(Key.DirectionRight)
        assertFocusLandsOn("Chan Three")
    }

    @Test fun `Right from a channel whose next programme is hours ahead focuses that programme`() {
        open()
        press(Key.DirectionDown, times = 3)
        assertFocusLandsOn("Chan Four")
        press(Key.DirectionRight)
        assertFocusLandsOn("Ahead Show")
    }
}
