package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import com.sun.net.httpserver.HttpServer
import dev.jellystructure.ravilo.ui.focus.arrowKeysMoveFocus
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * DEB-10787 (tv-guide-right-from-channel FR-4) — Left from a line of short programmes ends on the channel's name, however
 * many programmes the line has and whether or not they are a whole number of minutes long. A cell cut to whole minutes
 * drifts ahead of the clock the viewport is measured in, and Left then stopped on a programme whose predecessor was scrolled
 * off and never drawn. Stand-in channels and programmes only; the short line is the fourth, behind three long ones.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class LiveTvGuideShortLineLeftTest {
    private val m = 60_000L
    private val s = 1_000L

    private fun channel(i: Int, name: String) =
        """{"channel_id":"c$i","name":"$name","number":$i,"order":$i,"shown":true,"logo_url":null,"category":"","has_guide":true,"kind":"tv"}"""

    private fun programme(channel: Int, name: String, startMs: Long, endMs: Long) =
        """{"channel_id":"c$channel","name":"$name","start_ms":$startMs,"end_ms":$endMs}"""

    /** Chan One: [count] short programmes of [lengthMs] from [firstOffsetMs] before now, the one holding now among them. Chan Two: long ones. */
    private fun withGuide(count: Int, lengthMs: Long, firstOffsetMs: Long, block: ComposeUiTest.(now: Long) -> Unit) {
        val now = System.currentTimeMillis()
        val channels = listOf(channel(1, "Chan A"), channel(2, "Chan B"), channel(3, "Chan C"), channel(4, "Chan One"))
        val programmes = buildList {
            for (i in 0 until count) add(programme(4, "Short $i", now - firstOffsetMs + i * lengthMs, now - firstOffsetMs + (i + 1) * lengthMs))
            for (c in 1..3) { add(programme(c, "Long Before $c", now - 4 * 60 * m, now - 30 * m)); add(programme(c, "Long Now $c", now - 30 * m, now + 180 * m)) }
        }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val body = when {
                ex.requestURI.path.endsWith("/channels") -> channels.joinToString(",", "[", "]")
                ex.requestURI.path.endsWith("/guide") -> programmes.joinToString(",", "[", "]")
                else -> "[]"
            }
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val client = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${server.address.port}", { "token" }, platform = "tv")
            runComposeUiTest {
                setContent {
                    Box(Modifier.arrowKeysMoveFocus(true)) {
                        LiveTvGuideScreen(store = LiveTvGuideStore(client), displayName = "A", onBack = {}, onTuneChannel = {})
                    }
                }
                waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Short ", substring = true)).fetchSemanticsNodes().isNotEmpty() }
                waitForIdle()
                block(now)
            }
        } finally { server.stop(0) }
    }

    private fun ComposeUiTest.press(key: Key) {
        onRoot().performKeyInput { pressKey(key) }
        waitForIdle()
        mainClock.advanceTimeBy(600)
        waitForIdle()
    }

    private fun ComposeUiTest.focusedTexts(): List<String> =
        onAllNodes(isFocused()).fetchSemanticsNodes().flatMap { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }

    private fun ComposeUiTest.leftEndsOnTheName(count: Int) {
        // From the channel's name Right lands on the on-now programme; Left then walks the line back.
        repeat(3) { press(Key.DirectionDown) }
        press(Key.DirectionRight)
        val trail = mutableListOf<String>()
        repeat(count + 5) {
            press(Key.DirectionLeft)
            trail += focusedTexts().joinToString("|")
        }
        assertTrue(trail.last().contains("Chan One"), "Left ends on the channel's name; focus trail: $trail")
    }

    @Test
    fun `Left along a line of ten-minute programmes ends on the channel's name`() =
        withGuide(count = 24, lengthMs = 10 * m, firstOffsetMs = 110 * m) { leftEndsOnTheName(24) }

    @Test
    fun `Left along a line of programmes 59 seconds past the minute ends on the channel's name`() =
        withGuide(count = 30, lengthMs = 10 * m + 59 * s, firstOffsetMs = 110 * m) { leftEndsOnTheName(30) }

    @Test
    fun `Left along 210 programmes of 9 min 54 s, the guide opening four hours back, ends on the channel's name`() =
        withGuide(count = 210, lengthMs = 9 * m + 54 * s, firstOffsetMs = 4 * 60 * m - 4 * m - 24 * s) { leftEndsOnTheName(40) }
}
