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

    private fun serve(acceptWrites: Boolean): HttpServer {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/tv/config") { ex ->
            val body = RaviloWireJson.encodeToString(RaviloConfig.serializer(), RaviloConfig(autoplayNext = true, uiLanguage = "en")).toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong()); ex.responseBody.use { it.write(body) }
        }
        server.createContext("/api/tv/settings") { ex ->
            bodies.add(ex.requestBody.readBytes().decodeToString())
            if (acceptWrites) { ex.sendResponseHeaders(200, -1) } else { ex.sendResponseHeaders(500, -1) }
            ex.close()
        }
        server.start()
        return server
    }

    private fun store(server: HttpServer): SettingsStore {
        val api = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${server.address.port}", { "token" }, platform = "tv")
        val s = SettingsStore(api) { failures.incrementAndGet() }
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
}
