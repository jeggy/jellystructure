package dev.jellystructure.ravilo.screen

import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.browser.window
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * DEB-9215 (a-samsung-tv-takes-its-app-from-the-server FR-3, FR-6, FR-7, FR-8, FR-11) — this build's half of `window.raviloLoader`.
 * The package's loader (ravilo-screen/wgt/loader.js) owns every decision; this only calls it at the right moments. A build must run when
 * the object is absent (the CI test stack, a package from before the loader), so every call here is a no-op then.
 */
internal object ScreenLoader {
    /** FR-6 — and again after every 24 h the app stays open. */
    private const val RECHECK_MS = 24 * 60 * 60 * 1000

    private val loader: dynamic get() = window.asDynamic().raviloLoader

    val present: Boolean get() = loader != null && loader != undefined

    /** FR-3 — `raviloLoader.api`; 0 when there is no loader. */
    val api: Int get() = if (present) (loader.api as? Int ?: 0) else 0

    /** FR-11 — the package's `config.xml` version as MAJOR.MINOR, or null when there is no loader or it has not read it. */
    val packageLine: String?
        get() = if (!present) null else (loader.packageVersion as? String)?.takeIf { it.isNotBlank() }?.split('.')?.take(2)?.joinToString(".")

    private var playerOpen: () -> Boolean = { false }
    private var checked = false
    private var due = false
    private var timer = -1

    /** FR-3 — the first screen has drawn (setup, sign-in, the profile picker or Home's first frame). Stops the loader's watchdog. */
    fun booted() {
        if (present) runCatching { loader.booted() }
    }

    /** [playerOpen] answers whether a player is on screen, which holds a check and a reload back (FR-6, FR-7). */
    fun attach(playerOpen: () -> Boolean) {
        this.playerOpen = playerOpen
    }

    /** FR-6 — Home has drawn its first content: one check per app start, then one every 24 h. */
    fun homeDrawn() {
        if (!present || checked) return
        checked = true
        due = true
        tryCheck()
        timer = window.setInterval({ due = true; tryCheck() }, RECHECK_MS)
    }

    /** FR-6 — a call that fell due during a play waits until the player closes. */
    fun playerClosed() = tryCheck()

    private fun tryCheck() {
        if (!present || !due || playerOpen()) return
        due = false
        runCatching { loader.check() }
    }

    /** FR-7 — the app became visible again after [hiddenMs]; the loader's rule says whether the pending build starts now. */
    fun returned(hiddenMs: Double) {
        if (!present) return
        val reload = runCatching { loader.reloadDue(hiddenMs, playerOpen()) as? Boolean }.getOrNull() == true
        if (reload) runCatching { loader.reload() }
    }

    /**
     * FR-11 of an-old-app-quietly-says-an-update-exists, as amended 2026-12-18 — whether this TV takes the server's build by itself. It does when
     * there is a loader, the server is `https://`, `/screen/manifest.json` is the server's own (`X-Ravilo-Screen: build`) and its `loader_min`
     * is at most the loader's `api`. Read only when Settings is open and an update would otherwise be named, so no check the loader runs is repeated.
     */
    suspend fun takesServerBuild(serverUrl: String): Boolean {
        if (!present || !serverUrl.trim().startsWith("https://", ignoreCase = true)) return false
        val client = HttpClient(Js) { install(HttpTimeout) { requestTimeoutMillis = 10_000L } }
        return try {
            val response = client.get("${serverUrl.trim().trimEnd('/')}/screen/manifest.json")
            takesManifest(api, response.status.value, response.headers["X-Ravilo-Screen"], runCatching { response.bodyAsText() }.getOrNull())
        } catch (e: Throwable) {
            false
        } finally {
            runCatching { client.close() }
        }
    }

    /** The decision over a manifest answer: 200, the server's own header, and a `loader_min` the loader's [api] reaches. */
    internal fun takesManifest(api: Int, status: Int, header: String?, body: String?): Boolean {
        if (status != 200 || header != "build" || body == null) return false
        val min = runCatching { Json.parseToJsonElement(body).jsonObject["loader_min"]?.jsonPrimitive?.intOrNull }.getOrNull() ?: return false
        return min <= api
    }
}
