package dev.jellystructure.ravilo.screen

import dev.jellystructure.ravilo.i18n.SUPPORTED_LANGUAGES
import dev.jellystructure.ravilo.i18n.t
import dev.jellystructure.shared.raviloVersion
import dev.jellystructure.shared.tv.STILL_WATCHING_MAX
import dev.jellystructure.shared.tv.UpdateFirstSeen
import dev.jellystructure.shared.tv.parseRaviloRelease
import dev.jellystructure.shared.tv.raviloUpdateNotice
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window
import kotlin.js.Date
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.w3c.dom.HTMLElement

/** DEB-8928 (FR-5a) — a run of steps or digits is written this long after the last one. */
private const val STILL_WRITE_DELAY_MS = 1000

/** DEB-8928 (FR-5a) — a second digit makes two digits only inside this window; a third starts again. */
private const val DIGIT_WINDOW_MS = 1500

/** DEB-8928 (FR-5a) — the key just used fills with the accent this long. */
private const val KEY_PRESSED_MS = 200

/** DEB-9859 (FR-11) — a focused row rests at least this clear of the page's top and bottom edges: the page's own bottom padding. */
private const val REST_MARGIN_PX = 70.0

/**
 * DEB-5632 (DEB-5621 FR-11, FR-5) — the viewer's playback switch, Autoplay next episode. The app's loaded [config] is
 * the one copy of each value: a flip writes it at once, so the next card and the next Home use it without a reload,
 * and a failed `PUT /api/tv/settings` puts it back. Before the config has loaded both read as on, its defaults.
 * DEB-6479 (FR-1, FR-3, FR-4) — Show progress is no longer a switch: [showProgress] is read-only, the admin's to set.
 */
internal class ScreenPlaybackSwitches(
    private val api: TvApiClient,
    private val config: () -> RaviloConfig?,
    private val onConfig: (RaviloConfig) -> Unit,
) {
    val showProgress: Boolean get() = config()?.showContinueProgress ?: true
    val autoplayNext: Boolean get() = config()?.autoplayNext ?: true

    /**
     * DEB-8928 (FR-1a, FR-5a) — the still-watching count: 0 is off, 1 to 99 is the count. While a run of steps waits to be
     * written, or its write is in flight, this is the number the viewer took, never the pushed config's: the echo of an earlier
     * step must not undo a later one. Before the config has loaded, its default.
     */
    val stillWatchingEpisodes: Int get() = stillPending ?: config()?.stillWatchingEpisodes ?: 10

    /** The household default a switch turned on writes (FR-2a); an older server sends none, so 10. */
    val stillWatchingDefault: Int get() = (config()?.stillWatchingDefault ?: 10).coerceIn(1, STILL_WATCHING_MAX)

    /** Draws a count the viewer did not just pick — the number put back after a refused write. Set by Settings while it is open. */
    var stillShown: (Int) -> Unit = {}

    private var stillPending: Int? = null
    private var stillBefore = 10
    private var stillTimer: Int? = null

    /**
     * The count is taken at once ([stillShown] is the caller's to draw) and written **one second after the last step**, so a run of
     * steps is one `PUT`; [immediately] writes now (the switch). A refused write puts back the number from before the run, unless a
     * newer step has moved it on.
     */
    fun setStillWatching(n: Int, immediately: Boolean = false) {
        val value = n.coerceIn(0, STILL_WATCHING_MAX)
        if (stillPending == null) stillBefore = stillWatchingEpisodes
        stillPending = value
        onConfig((config() ?: RaviloConfig()).copy(stillWatchingEpisodes = value))
        stillTimer?.let { window.clearTimeout(it) }
        stillTimer = null
        if (immediately) writeStillWatching() else stillTimer = window.setTimeout({ writeStillWatching() }, STILL_WRITE_DELAY_MS)
    }

    /** Focus left the count, or Settings did: a run that waits is written now. */
    fun flushStillWatching() {
        if (stillTimer != null) writeStillWatching()
    }

    private fun writeStillWatching() {
        stillTimer?.let { window.clearTimeout(it) }
        stillTimer = null
        val n = stillPending ?: return
        GlobalScope.launch {
            runCatching { api.putViewerSettings(stillWatchingEpisodes = n) }.onSuccess {
                if (stillPending == n) {
                    stillPending = null
                    onConfig((config() ?: RaviloConfig()).copy(stillWatchingEpisodes = n))
                } else stillBefore = n   // a newer step is waiting: if it is refused, the number to go back to is this one
            }.onFailure {
                if (stillPending == n) {
                    stillPending = null
                    onConfig((config() ?: RaviloConfig()).copy(stillWatchingEpisodes = stillBefore))
                    stillShown(stillBefore)
                }
            }
        }
    }

    fun flipAutoplayNext(shown: (Boolean) -> Unit) = flip(shown, { autoplayNext }, { copy(autoplayNext = it) }) {
        api.putViewerSettings(autoplayNext = it)
    }

    private fun flip(
        shown: (Boolean) -> Unit,
        read: () -> Boolean,
        with: RaviloConfig.(Boolean) -> RaviloConfig,
        write: suspend (Boolean) -> Unit,
    ) {
        val value = !read()
        onConfig((config() ?: RaviloConfig()).with(value))
        shown(value)
        GlobalScope.launch {
            runCatching { write(value) }.onFailure {
                // Only while nothing newer has been chosen since.
                if (read() == value) {
                    onConfig((config() ?: RaviloConfig()).with(!value))
                    shown(!value)
                }
            }
        }
    }
}

/**
 * DEB-4663 (FR-11) — Settings, the minimum: the language, the server, and the two versions. It is a
 * shell route (`settings`), reached from the profile menu, drawn into the shell's body so the bar, the
 * spatial focus and Back all behave as on every other route.
 */
internal object ScreenSettings {
    const val ROUTE = "settings"
    /** DEB-5851 (FR-3) — the newest release this TV has seen the server run, and when it first did: `1.73|<epoch ms>`. */
    private const val UPDATE_RECORD = "ravilo.screen.updateFirstSeen"
    private val json = Json { ignoreUnknownKeys = true }

    /** What `/api/health` said this session; kept so a language switch re-draws without a flash. */
    private var serverVersion: String? = null
    private var fetching = false

    /** The id Settings opens on: the language row's current choice. */
    fun firstFocusId(): String = languageId(ScreenLanguage.choice)

    private fun languageId(choice: String) = "set-lang-$choice"

    /** DEB-8928 (FR-5a) — the switch, and the count under it while the switch is on. */
    const val STILL_SWITCH_ID = "set-still-watching"
    const val STILL_COUNT_ID = "set-still-watching-count"
    private const val STILL_EXTRA_ID = "set-still-watching-extra"

    /** The digits typed on the remote: the number so far and when its last digit came. */
    private var typed = ""
    private var typedAt = 0.0

    fun render(
        body: HTMLElement,
        serverUrl: String,
        playback: ScreenPlaybackSwitches,
        onLanguage: () -> Unit,
        onChangeServer: () -> Unit,
        onFocusLost: (String) -> Unit = {},
    ) {
        typed = ""
        body.textContent = ""
        body.appendChild(line("h1", "set-title", ScreenLanguage.t("nav.settings")))

        body.appendChild(line("h2", null, ScreenLanguage.t("settings.language")))
        val languages = document.createElement("div") as HTMLElement
        languages.className = "set-choices"
        val options = listOf(FOLLOW_TV to ScreenLanguage.t("settings.language_tv")) +
            SUPPORTED_LANGUAGES.map { it.code to it.name }
        for ((code, label) in options) {
            languages.appendChild(target(languageId(code), "lang", label, selected = ScreenLanguage.choice == code) {
                ScreenLanguage.choose(code)
                onLanguage()
            })
        }
        body.appendChild(languages)

        body.appendChild(line("h2", null, ScreenLanguage.t("settings.playback")))
        body.appendChild(switch("set-autoplay-next", ScreenLanguage.t("settings.autoplay_next"), playback.autoplayNext, playback::flipAutoplayNext))
        // DEB-8928 (FR-5a) — under Autoplay, shown whether it is on or off: the switch, and while it is on the count and its line.
        val still = switch(STILL_SWITCH_ID, ScreenLanguage.t("settings.still_watching"), playback.stillWatchingEpisodes > 0) {
            playback.setStillWatching(if (playback.stillWatchingEpisodes > 0) 0 else playback.stillWatchingDefault, immediately = true)
            showStillWatching(playback.stillWatchingEpisodes, onFocusLost)
        }
        body.appendChild(still)
        val extra = document.createElement("div") as HTMLElement
        extra.id = STILL_EXTRA_ID
        body.appendChild(extra)
        playback.stillShown = { n -> showStillWatching(n, onFocusLost) }
        showStillWatching(playback.stillWatchingEpisodes, onFocusLost)

        body.appendChild(line("h2", null, ScreenLanguage.t("settings.server")))
        body.appendChild(line("div", "set-server-address", serverUrl.removePrefix("https://").removePrefix("http://").trimEnd('/')))
        val change = document.createElement("div") as HTMLElement
        change.className = "set-choices"
        change.appendChild(target("set-change-server", "server", ScreenLanguage.t("settings.change_server"), selected = false) { onChangeServer() })
        body.appendChild(change)
        body.appendChild(line("div", "set-server-note", ScreenLanguage.t("settings.server_signs_out")))

        body.appendChild(line("h2", null, ScreenLanguage.t("about.title")))
        body.appendChild(versionLine("set-app-version", ScreenLanguage.t("settings.app_version"), raviloVersion()))
        // DEB-9215 (a-samsung-tv-takes-its-app-from-the-server FR-11) — the package the build runs in, only under the loader.
        ScreenLoader.packageLine?.let { body.appendChild(versionLine("set-package-version", ScreenLanguage.t("settings.package_version"), it)) }
        body.appendChild(versionLine("set-server-version", ScreenLanguage.t("settings.server_version"), serverVersion ?: "…"))
        // DEB-5851 (FR-11) — under the two versions: a newer Ravilo is out (FR-1), after the 48 h hold (FR-3).
        val update = document.createElement("div") as HTMLElement
        update.id = "set-update"
        body.appendChild(update)
        serverVersion?.let { showUpdate(update, it, serverUrl) }
        if (serverVersion == null) loadServerVersion(serverUrl)
    }

    /**
     * DEB-9859 (FR-11) — where the page rests with [element] focused. The first row of targets shows the page's top and the last row
     * its end, so About, which holds no target, is on screen under *Change server*. A row between them moves the page only as far
     * as keeps it [REST_MARGIN_PX] clear of the top and bottom edges, and no row is ever moved off the screen to show the end.
     */
    fun rest(element: HTMLElement, body: HTMLElement) {
        val view = body.getBoundingClientRect()
        val box = element.getBoundingClientRect()
        var above = false
        var below = false
        val targets = body.getElementsByClassName("shell-target")
        for (index in 0 until targets.length) {
            val other = (targets.item(index) as? HTMLElement)?.getBoundingClientRect() ?: continue
            if (other.height <= 0) continue
            if (other.bottom <= box.top) above = true
            if (other.top >= box.bottom) below = true
        }
        val top = box.top - view.top + body.scrollTop
        val end = (body.scrollHeight - body.clientHeight).toDouble().coerceAtLeast(0.0)
        val wanted = if (!above) 0.0 else if (!below) end else body.scrollTop
        val highest = top - REST_MARGIN_PX                                  // further and the row's top is under the bar
        val lowest = top + box.height + REST_MARGIN_PX - body.clientHeight   // nearer and its bottom is on the screen's edge
        body.scrollTop = wanted.coerceAtLeast(lowest).coerceAtMost(highest).coerceIn(0.0, end)
    }

    /** The page has grown under the focused row (the update lines): it rests again. */
    private fun restAgain() {
        val body = document.getElementById("shell-body") as? HTMLElement ?: return
        if (!body.classList.contains("settings")) return
        (body.querySelector(".shell-target.focused") as? HTMLElement)?.let { rest(it, body) }
    }

    /**
     * Draws the still-watching rows for [n]: the switch on when it is 1–99, and under it the count row and its line, or nothing at all
     * while it is off (FR-5a: the row is not drawn and is not in the focus chain). A count already drawn only changes its number, so the
     * ring on it stays. When the count goes while focus is on it, focus goes to the switch ([onFocusLost]).
     */
    private fun showStillWatching(n: Int, onFocusLost: (String) -> Unit) {
        val on = n > 0
        document.getElementById(STILL_SWITCH_ID)?.let {
            it.setAttribute("aria-checked", on.toString())
            it.classList.toggle("on", on)
        }
        val extra = document.getElementById(STILL_EXTRA_ID) as? HTMLElement ?: return
        if (!on) {
            val lost = document.getElementById(STILL_COUNT_ID)?.classList?.contains("focused") == true
            extra.textContent = ""
            if (lost) onFocusLost(STILL_SWITCH_ID)
            return
        }
        var count = document.getElementById(STILL_COUNT_ID) as? HTMLElement
        if (count == null) {
            count = countRow()
            extra.appendChild(count)
            extra.appendChild(line("div", "set-still-watching-sub", ScreenLanguage.t("settings.still_watching_sub")))
        }
        count.setAttribute("aria-valuenow", n.toString())
        count.querySelector(".set-count-num")?.textContent = n.toString()
        count.querySelector(".set-count-key[data-step=\"-1\"]")?.classList?.toggle("disabled", n <= 1)
        count.querySelector(".set-count-key[data-step=\"1\"]")?.classList?.toggle("disabled", n >= STILL_WATCHING_MAX)
    }

    /** FR-5a — one focus target: the label, then a − key, the number and a + key. Left and Right step it, the digit keys type it. */
    private fun countRow(): HTMLElement {
        val row = document.createElement("div") as HTMLElement
        row.id = STILL_COUNT_ID
        row.className = "shell-target set-count"
        row.setAttribute("data-row", STILL_COUNT_ID)
        row.setAttribute("tabindex", "-1")
        row.setAttribute("role", "spinbutton")
        row.setAttribute("aria-valuemin", "1")
        row.setAttribute("aria-valuemax", STILL_WATCHING_MAX.toString())
        row.appendChild(line("span", null, ScreenLanguage.t("settings.still_watching_count")))
        val step = line("span", null, "").also { it.className = "set-count-step" }
        step.appendChild(countKey(-1, "M3.5 8h9", ScreenLanguage.t("settings.still_watching_fewer")))
        step.appendChild(line("span", null, "").also { it.className = "set-count-num" })
        step.appendChild(countKey(1, "M3.5 8h9M8 3.5v9", ScreenLanguage.t("settings.still_watching_more")))
        row.appendChild(step)
        return row
    }

    private fun countKey(direction: Int, path: String, label: String): HTMLElement =
        (document.createElement("span") as HTMLElement).apply {
            className = "set-count-key"
            setAttribute("data-step", direction.toString())
            setAttribute("aria-label", label)
            innerHTML = "<svg viewBox=\"0 0 16 16\"><path d=\"$path\"/></svg>"
        }

    /**
     * FR-5a — a key pressed while focus is on the count. Left steps −1 and Right +1 (stopping at 1 and 99, no wrap); a digit replaces
     * the number, a second digit inside 1.5 s makes two digits and a third starts again; 0 alone is ignored, because Off is the
     * switch; OK has nothing more to do. Up and Down are not taken: they leave the count. True when the key was this row's.
     */
    fun onCountKey(event: org.w3c.dom.events.KeyboardEvent, playback: ScreenPlaybackSwitches): Boolean {
        val key = event.key
        val current = playback.stillWatchingEpisodes
        val value = when {
            key == "ArrowLeft" -> { typed = ""; pressed(-1); (current - 1).coerceAtLeast(1) }
            key == "ArrowRight" -> { typed = ""; pressed(1); (current + 1).coerceAtMost(STILL_WATCHING_MAX) }
            key.length == 1 && key[0] in '0'..'9' -> {
                val now = Date.now()
                val joined = if (typed.length == 1 && now - typedAt <= DIGIT_WINDOW_MS) typed + key else key
                typed = if (joined.toInt() == 0) "" else joined
                typedAt = now
                joined.toInt().takeIf { it > 0 }
            }
            key == "Enter" -> return true
            else -> return false
        }
        if (value != null && value != current) {
            playback.setStillWatching(value)
            showStillWatching(value) {}
        }
        return true
    }

    /** The key just used fills with the accent for 200 ms (the stylesheet draws the fill as a cut, so reduced motion needs no case). */
    private fun pressed(direction: Int) {
        val key = document.querySelector("#$STILL_COUNT_ID .set-count-key[data-step=\"$direction\"]") ?: return
        key.classList.add("pressed")
        window.setTimeout({ key.classList.remove("pressed") }, KEY_PRESSED_MS)
    }

    /** The digit keys, registered with `tvinputdevice` while Settings is open (FR-5a); an unregistered key never reaches the page on a Samsung. */
    fun digitKeys(open: Boolean) {
        if (open == digitKeysOpen) return
        digitKeysOpen = open
        if (open) registerDigitKeys() else unregisterDigitKeys()
    }

    private var digitKeysOpen = false

    private fun loadServerVersion(serverUrl: String) {
        if (fetching) return
        fetching = true
        GlobalScope.launch {
            val client = HttpClient(Js)
            val found = runCatching {
                val response = client.get("${serverUrl.trimEnd('/')}/api/health")
                if (response.status.isSuccess()) parseHealthVersion(response.bodyAsText()) else null
            }.getOrNull()
            runCatching { client.close() }
            fetching = false
            serverVersion = found ?: "—"
            document.getElementById("set-server-version")?.textContent = serverVersion
            found?.let { v -> document.getElementById("set-update")?.let { showUpdate(it as HTMLElement, v, serverUrl) } }
        }
    }

    /**
     * DEB-5851 (FR-11) — FR-1's rule over this app's own version and the server's, held for 48 h by a first-seen record kept
     * in the TV's `localStorage`. Two lines, in the About block's own `set-version` class, and nothing at all when the
     * rule answers nothing. Read only when Settings opens, as the version itself is.
     *
     * DEB-9215 (an-old-app-quietly-says-an-update-exists FR-11, amended 2026-12-18) — and only when this TV can't take the server's build by itself:
     * a TV under the loader is behind its server only until its next launch, so *Update it from Ravilo on your Android phone* would be wrong.
     */
    private fun showUpdate(host: HTMLElement, server: String, serverUrl: String) {
        val seen = runCatching { localStorage.getItem(UPDATE_RECORD) }.getOrNull()?.let { raw ->
            val (release, at) = raw.split('|').takeIf { it.size == 2 } ?: return@let null
            UpdateFirstSeen(parseRaviloRelease(release) ?: return@let null, at.toLongOrNull() ?: return@let null)
        }
        val outcome = raviloUpdateNotice(raviloVersion(), server, seen, Date.now().toLong())
        runCatching {
            val record = outcome.record
            if (record == null) localStorage.removeItem(UPDATE_RECORD) else localStorage.setItem(UPDATE_RECORD, "${record.release}|${record.atMs}")
        }
        val release = outcome.release ?: return
        val draw = {
            host.textContent = ""
            host.appendChild(line("div", "set-update-line", t("update.available", ScreenLanguage.lang, mapOf("version" to release.toString()))).also { it.className = "set-version" })
            host.appendChild(line("div", "set-update-how", t("update.available_samsung", ScreenLanguage.lang)).also { it.className = "set-version" })
            restAgain()
        }
        if (!ScreenLoader.present) { draw(); return }   // a package from before the loader, and the CI test stack
        GlobalScope.launch { if (!ScreenLoader.takesServerBuild(serverUrl) && document.getElementById("set-update") === host) draw() }
    }

    /** The `version` of `/api/health`'s `{"status":"ok","version":"…"}`, or null. */
    internal fun parseHealthVersion(body: String): String? =
        runCatching { json.parseToJsonElement(body).jsonObject["version"]?.jsonPrimitive?.content }
            .getOrNull()?.takeIf { it.isNotBlank() }

    private fun line(tag: String, id: String?, text: String): HTMLElement =
        (document.createElement(tag) as HTMLElement).also { if (id != null) it.id = id; it.textContent = text }

    private fun versionLine(id: String, label: String, value: String): HTMLElement {
        val row = document.createElement("div") as HTMLElement
        row.className = "set-version"
        row.appendChild(line("span", null, label))
        row.appendChild(line("b", id, value))
        return row
    }

    /** One focus target in its own row (Down reaches the next); OK flips it, the flip is [flip]'s to draw. */
    private fun switch(id: String, label: String, on: Boolean, flip: ((Boolean) -> Unit) -> Unit): HTMLElement {
        val row = document.createElement("div") as HTMLElement
        row.id = id
        row.className = "shell-target set-switch"
        row.setAttribute("data-row", id)
        row.setAttribute("tabindex", "-1")
        row.setAttribute("role", "switch")
        fun draw(value: Boolean) {
            row.setAttribute("aria-checked", value.toString())
            if (value) row.classList.add("on") else row.classList.remove("on")
        }
        draw(on)
        row.appendChild(line("span", null, label))
        row.appendChild(line("span", "$id-knob", "").also { it.className = "set-switch-track" })
        row.onclick = { flip(::draw) }
        return row
    }

    private fun target(id: String, row: String, label: String, selected: Boolean, action: () -> Unit): HTMLElement =
        (document.createElement("div") as HTMLElement).apply {
            this.id = id
            className = "shell-target set-choice" + if (selected) " cur" else ""
            setAttribute("data-row", row)
            setAttribute("tabindex", "-1")
            textContent = label
            onclick = { action() }
        }
}
