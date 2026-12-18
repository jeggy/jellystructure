package dev.jellystructure.ravilo.ui.screens

import com.sun.net.httpserver.HttpServer
import dev.jellystructure.ravilo.i18n.LastLanguage
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.Skin
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-5835 (FR-7) — a failed Settings write puts the value back, undoes LastLanguage and reports the failure. */
class SettingsWriteRollbackTest {
    private val failures = AtomicInteger(0)
    private val bodies = java.util.concurrent.CopyOnWriteArrayList<String>()

    /** What the server holds for `still_watching_episodes`: an accepted write moves it, so a pushed config reads it back. */
    private val served = AtomicInteger(10)

    private fun serve(acceptWrites: Boolean, householdDefault: Int = 10): HttpServer {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/tv/config") { ex ->
            val body = RaviloWireJson.encodeToString(
                RaviloConfig.serializer(),
                RaviloConfig(autoplayNext = true, uiLanguage = "en", stillWatchingEpisodes = served.get(), stillWatchingDefault = householdDefault),
            ).toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong()); ex.responseBody.use { it.write(body) }
        }
        server.createContext("/api/tv/settings") { ex ->
            val written = ex.requestBody.readBytes().decodeToString()
            bodies.add(written)
            if (acceptWrites) Regex(""""still_watching_episodes":(\d+)""").find(written)?.let { served.set(it.groupValues[1].toInt()) }
            if (acceptWrites) { ex.sendResponseHeaders(200, -1) } else { ex.sendResponseHeaders(500, -1) }
            ex.close()
        }
        server.start()
        return server
    }

    private fun store(server: HttpServer, debounceMs: Long = STILL_WATCHING_DEBOUNCE_MS): SettingsStore {
        val api = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${server.address.port}", { "token" }, platform = "tv")
        val s = SettingsStore(api, { failures.incrementAndGet() }, debounceMs)
        runBlocking { withTimeout(5000) { while (s.state.value !is SettingsState.Loaded) delay(20) } }
        return s
    }

    private fun config(s: SettingsStore) = (s.state.value as SettingsState.Loaded).config

    private fun waitFor(cond: () -> Boolean) = runBlocking { withTimeout(5000) { while (!cond()) delay(20) } }

    @Test
    fun failedSwitchGoesBackAndToasts() {
        val server = serve(acceptWrites = false)
        try {
            val s = store(server)
            s.saveAutoplayNext(false)
            waitFor { failures.get() == 1 }
            assertTrue(config(s).autoplayNext)
        } finally { server.stop(0) }
    }

    /** DEB-8666 (FR-5) — a pick is taken at once and written alone; a refused write puts the old count back. */
    @Test
    fun aStillWatchingPickIsTakenAtOnceAndWritten() {
        val server = serve(acceptWrites = true)
        try {
            val s = store(server)
            assertEquals(10, config(s).stillWatchingEpisodes)
            s.saveStillWatchingEpisodes(3)
            assertEquals(3, config(s).stillWatchingEpisodes)
            waitFor { bodies.size == 1 }
            assertEquals("""{"still_watching_episodes":3}""", bodies.single())
            assertEquals(0, failures.get())
            assertEquals(3, config(s).stillWatchingEpisodes)
        } finally { server.stop(0) }
    }

    @Test
    fun failedStillWatchingWriteGoesBackAndToasts() {
        val server = serve(acceptWrites = false)
        try {
            val s = store(server)
            s.saveStillWatchingEpisodes(0)
            waitFor { failures.get() == 1 }
            assertEquals(10, config(s).stillWatchingEpisodes)
        } finally { server.stop(0) }
    }

    @Test
    fun failedLanguageWriteGoesBackAndUndoesLastLanguage() {
        val server = serve(acceptWrites = false)
        try {
            LastLanguage.remember("en")
            val s = store(server)
            s.saveUiLanguage("da")
            waitFor { failures.get() == 1 }
            assertEquals("en", config(s).uiLanguage)
            assertEquals("en", LastLanguage.read())
        } finally { server.stop(0) }
    }

    @Test
    fun failedThemeWriteHandsTheOriginalConfigToTheUndo() {
        val server = serve(acceptWrites = false)
        try {
            val s = store(server)
            val original = config(s)
            var undone: RaviloConfig? = null
            s.saveTheme(theme = "other-theme-name", onUndo = { undone = it })
            waitFor { failures.get() == 1 }
            assertEquals(original.theme, undone?.theme)
        } finally { server.stop(0) }
    }

    @Test
    fun failedSkinWriteHandsTheOriginalSkinToTheUndo() {
        val server = serve(acceptWrites = false)
        try {
            val s = store(server)
            val original = config(s).effectiveSkin()
            val other = Skin.entries.first { it != original }
            var undone: Skin? = null
            s.saveSkin(other) { undone = it }
            waitFor { failures.get() == 1 }
            assertEquals(original, undone)
        } finally { server.stop(0) }
    }

    @Test
    fun acceptedWriteKeepsTheValueAndSaysNothing() {
        val server = serve(acceptWrites = true)
        try {
            val s = store(server)
            var undos = 0
            s.saveTheme(theme = "other-theme-name", onUndo = { undos++ })
            s.saveSkin(Skin.entries.first { it != config(s).effectiveSkin() }) { undos++ }
            s.saveAutoplayNext(false)
            runBlocking { delay(500) }
            assertEquals(0, undos)
            assertEquals(false, config(s).autoplayNext)
            assertEquals(0, failures.get())
        } finally { server.stop(0) }
    }

    private fun stillWatching(s: SettingsStore) = config(s).stillWatchingEpisodes

    /** DEB-8928 (FR-5a, acceptance 8) — seven steps on + from 10 show 17 at once and send ONE write, of 17, 1 s after the last. */
    @Test
    fun sevenStepsFromTenSendOneWriteOfSeventeen() {
        val server = serve(acceptWrites = true)
        try {
            val s = store(server)
            repeat(7) { s.stepStillWatching(+1) }
            assertEquals(17, stillWatching(s))
            runBlocking { delay(500) }
            assertEquals(0, bodies.size, "nothing is sent while the run is still inside its second")
            waitFor { bodies.size == 1 }
            runBlocking { delay(1500) }
            assertEquals(listOf("""{"still_watching_episodes":17}"""), bodies.toList())
            assertEquals(17, stillWatching(s))
            assertEquals(0, failures.get())
        } finally { server.stop(0) }
    }

    /** FR-5a — the echo of an earlier step never undoes a later one: a pushed config does not move the number while a write waits. */
    @Test
    fun aPushDuringTheWaitDoesNotMoveTheNumber() {
        val server = serve(acceptWrites = true)
        try {
            val s = store(server, debounceMs = 800)
            repeat(3) { s.stepStillWatching(+1) }
            s.refresh()                              // the server still says 10
            runBlocking { delay(400) }
            assertEquals(13, stillWatching(s), "the pushed 10 did not take the number back")
            waitFor { bodies.size == 1 }
            waitFor { served.get() == 13 }
            s.refresh()
            runBlocking { delay(300) }
            assertEquals(13, stillWatching(s))
            assertEquals(listOf("""{"still_watching_episodes":13}"""), bodies.toList())
        } finally { server.stop(0) }
    }

    /** FR-5a — once the run is written, the pushed config is what is shown (here another device moved it on to 40 meanwhile). */
    @Test
    fun afterTheWriteThePushedConfigIsShown() {
        val server = serve(acceptWrites = true)
        try {
            val s = store(server, debounceMs = 100)
            s.stepStillWatching(+1)
            waitFor { bodies.size == 1 }
            served.set(40)
            s.refresh()
            waitFor { stillWatching(s) == 40 }
        } finally { server.stop(0) }
    }

    /** FR-5a — a failed write puts back the number from before the run, not from before the last step. */
    @Test
    fun aFailedRunPutsBackTheNumberFromBeforeTheRun() {
        val server = serve(acceptWrites = false)
        try {
            val s = store(server, debounceMs = 100)
            repeat(7) { s.stepStillWatching(+1) }
            assertEquals(17, stillWatching(s))
            waitFor { failures.get() == 1 }
            waitFor { stillWatching(s) == 10 }
            assertEquals(1, bodies.size)
        } finally { server.stop(0) }
    }

    /** FR-5a — focus leaving the count sends the waiting run at once, without waiting out the second. */
    @Test
    fun leavingTheCountWritesAtOnce() {
        val server = serve(acceptWrites = true)
        try {
            val s = store(server)
            s.stepStillWatching(-1); s.stepStillWatching(-1)
            s.commitStillWatching()
            waitFor { bodies.size == 1 }
            assertEquals("""{"still_watching_episodes":8}""", bodies.single())
        } finally { server.stop(0) }
    }

    /** FR-5a — the count stops at 1 and at 99 (no wrap, nothing to write at an end), and a typed number is clamped to the range. */
    @Test
    fun theCountStopsAtOneAndNinetyNine() {
        val server = serve(acceptWrites = true)
        try {
            val s = store(server, debounceMs = 100)
            s.setStillWatchingCount(99)
            s.stepStillWatching(+1)
            assertEquals(99, stillWatching(s))
            s.setStillWatchingCount(1)
            s.stepStillWatching(-1)
            assertEquals(1, stillWatching(s))
            s.setStillWatchingCount(250)
            assertEquals(99, stillWatching(s))
            waitFor { served.get() == 99 }
            runBlocking { delay(400) }
            assertEquals(1, bodies.size, "99, 1 and 250 were one run")
        } finally { server.stop(0) }
    }

    /** FR-5a — the switch: off writes 0 at once, on writes the household default (here 5), each as one write. */
    @Test
    fun theSwitchWritesZeroThenTheHouseholdDefault() {
        val server = serve(acceptWrites = true, householdDefault = 5)
        try {
            val s = store(server)
            s.setStillWatchingAsk(false)
            assertEquals(0, stillWatching(s))
            waitFor { bodies.size == 1 }
            s.setStillWatchingAsk(true)
            assertEquals(5, stillWatching(s))
            waitFor { bodies.size == 2 }
            assertEquals(listOf("""{"still_watching_episodes":0}""", """{"still_watching_episodes":5}"""), bodies.toList())
        } finally { server.stop(0) }
    }

    /** FR-5a — turning the switch on against a server from before the default existed writes 10. */
    @Test
    fun theSwitchOnWritesTenWhenTheServerSendsNoDefault() {
        val server = serve(acceptWrites = true, householdDefault = 10)
        try {
            served.set(0)
            val s = store(server)
            s.setStillWatchingAsk(true)
            waitFor { bodies.size == 1 }
            assertEquals("""{"still_watching_episodes":10}""", bodies.single())
        } finally { server.stop(0) }
    }
}
