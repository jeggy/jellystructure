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
 * DEB-10017 (tv-guide-right-from-channel FR-4) — on Android's own focus search, at a TV's size: Right walks a line of
 * nine programmes to its last one and Left walks it back to the channel's name. The search finds only what is drawn, so
 * the walk used to stop on the programme whose end the guide had brought to the screen's edge, or leave for the line
 * below, whose cells cross that edge. Stand-in channels and programmes only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi")
@OptIn(ExperimentalTestApi::class)
class LiveTvGuideAlongLineAndroidTest {
    @get:Rule val rule = createComposeRule()

    private val shows = listOf("First", "Second", "Third", "Fourth", "Fifth", "Sixth", "Seventh", "Eighth", "Ninth").map { "$it Show" }

    private fun api(): TvApiClient {
        val now = System.currentTimeMillis()
        val m = 60_000L
        val h = 60 * m
        fun programme(channel: Int, name: String, startMs: Long, endMs: Long) =
            """{"channel_id":"c$channel","name":"$name","start_ms":$startMs,"end_ms":$endMs}"""
        val channels = listOf("Chan One", "Chan Two").mapIndexed { i, name ->
            """{"channel_id":"c${i + 1}","name":"$name","number":${i + 1},"order":${i + 1},"shown":true,"logo_url":null,"category":"","has_guide":true}"""
        }.joinToString(",", "[", "]")
        // Chan One: nine one-hour programmes, the second on now. Chan Two: one-hour programmes on the other half hours.
        val guide = buildList {
            shows.forEachIndexed { i, name -> add(programme(1, name, now - 80 * m + i * h, now - 20 * m + i * h)) }
            for (i in 0 until 10) add(programme(2, "Other $i", now - 110 * m + i * h, now - 50 * m + i * h))
        }.joinToString(",", "[", "]")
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
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Second Show", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun assertFocusLandsOn(text: String) {
        runCatching { rule.waitUntil(5_000) { rule.onAllNodes(isFocused() and hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() } }
        rule.waitForIdle()
        rule.onNode(isFocused()).assertTextContains(text, substring = true)
    }

    @Test fun `Right walks the line to its last programme and Left walks it back to the channel's name`() {
        open()
        press(Key.DirectionRight)
        assertFocusLandsOn("Second Show")
        for (show in shows.drop(2)) {
            press(Key.DirectionRight)
            assertFocusLandsOn(show)
        }
        press(Key.DirectionRight)
        assertFocusLandsOn("Ninth Show")
        for (show in shows.dropLast(1).reversed()) {
            press(Key.DirectionLeft)
            assertFocusLandsOn(show)
        }
        press(Key.DirectionLeft)
        assertFocusLandsOn("Chan One")
    }
}
