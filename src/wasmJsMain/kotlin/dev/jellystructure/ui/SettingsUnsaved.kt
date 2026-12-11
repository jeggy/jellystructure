package dev.jellystructure.ui

import dev.jellystructure.api.AppConfig
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLSelectElement
import org.w3c.dom.HTMLTextAreaElement

// DEB-8240 — Settings knows what it has not sent, says so, and asks before it is left.
// Spec: specs/requirements/settings-saves-from-anywhere-and-never-loses-an-edit.md (FR-1 … FR-9).
//
// Nothing here is a status the server owes: "unsaved" is the admin's own form compared with the config the server last sent
// (on load, and after every successful save) — the same comparison Processing's `pf-dirty` has made since DEB-1664.

/** The config the server last sent, one signature per tab. Empty until the page has loaded, and an empty baseline says nothing is unsaved. */
private var baseline: Map<String, String> = emptyMap()

/** The tab the admin is looking at, and what the bar last said (idle · saved · refused). */
private var hereTab = "connections"
private var barKind = "idle"
private var barText = ""
private var savedClear: Job? = null
private var saving = false
private var renderedBar = ""
private var pageGen = 0
private var stripTouched = false
private var unloadWired = false

/** Controls that act at once, or that no Save reads: they never carry the edited mark (FR-2). */
private val INSTANT_PREFIXES = listOf("apikey-", "subcheck-", "ingest-", "mem-budget", "ai-key-test")

// ── what Save would send, tab by tab ────────────────────────────────────────────────────────────────────────────────────

/**
 * One string per tab, of everything Save would send from it. It is [readForm] — the very thing Save sends — cut by where the
 * control lives, so a toggle, a qBittorrent mapping, Processing's draft and a blank secret (`##KEEP##`) all count, or don't, exactly
 * as they do on the wire. A field that Save sends and that is missing here would be a field that can be lost without a word.
 */
internal fun settingsTabSignatures(c: AppConfig = readForm()): Map<String, String> = linkedMapOf(
    "connections" to listOf(c.apiKeys, c.passwordChangeUrl, c.raviloWebUrl, c.jellyfinInternalUrl, c.signInSsoOnly, c.publicUrl, c.chromecast).toString(),
    "libraries" to listOf(c.libraries, c.behavior.scanWorkers, c.behavior.jobWorkers, c.behavior.scanThreads, c.behavior.scanEpisodeCap).toString(),
    "processing" to listOf(c.processing, c.scan.deferWhilePlaying).toString(),
    "metadata" to listOf(c.languageRules, c.metadata, c.behavior.overwriteNfo, c.behavior.fetchImages, c.behavior.tellJellyfin).toString(),
    "downloads" to listOf(c.qbittorrent, c.radarr, c.sonarr, c.lidarr, c.seerr, c.bazarr, c.requestLanguage).toString(),
    "notifications" to listOf(
        c.behavior.notificationsWebhook, c.behavior.notifyOnScanDone, c.behavior.notifyOnNoMatch,
        c.behavior.notifyOnWriteFailed, c.behavior.notifyOnDrift, c.behavior.notifyOnCrash,
    ).toString(),
    "ai" to c.ai.toString(),
    "advanced" to listOf(c.avsync, c.fileFix, c.behavior.tvImageCacheMb).toString(),
)

/** The tabs whose form differs from what the server last sent, in the rail's order. The Metadata providers (a card on Connections) are compared by the card itself. */
internal fun settingsUnsavedTabs(): List<String> {
    if (baseline.isEmpty()) return emptyList()
    val now = settingsTabSignatures()
    return SETTINGS_TABS.filter { tab -> now[tab] != baseline[tab] || (tab == "connections" && metadataProvidersDirty()) }
}

private fun settingsMounted(): Boolean = document.getElementById("set-bar") != null

/** True while Settings is on the screen and holds something the server has not been sent. */
fun settingsHasUnsaved(): Boolean = settingsMounted() && settingsUnsavedTabs().isNotEmpty()

/** The address of Settings as it is now, with the tab the admin is on: what the URL goes back to when a leave is stopped. */
fun settingsRoute(): String = "/settings?tab=$hereTab"

/** The server's config is the baseline: on load, and again after a save or a discard. */
internal fun settingsRebaseline(sigs: Map<String, String> = settingsTabSignatures()) {
    baseline = sigs
    clearMarks()
    if (barKind != "saved") { barKind = "idle"; barText = "" }
    settingsRefresh()
}

/** Takes a server-side change to one tab (the reconciled library list) without calling it an edit — unless that tab already held one. */
internal fun settingsAdopt(tab: String, apply: () -> Unit) {
    val wasClean = baseline.isNotEmpty() && tab !in settingsUnsavedTabs()
    apply()
    if (wasClean) settingsTabSignatures()[tab]?.let { baseline = baseline + (tab to it) }
    settingsRefresh()
}

// ── the page ────────────────────────────────────────────────────────────────────────────────────────────────────────────

internal fun wireSettingsUnsaved(container: org.w3c.dom.Element, scope: CoroutineScope) {
    pageGen++
    val gen = pageGen
    baseline = emptyMap(); barKind = "idle"; barText = ""; renderedBar = ""; saving = false; stripTouched = false
    savedClear?.cancel()
    hereTab = "connections"

    // The value a field held before the admin touched it, remembered the first time they reach for it (focus, press, key), so a typed-back value is clean again.
    for (type in listOf("focusin", "pointerdown", "keydown")) {
        container.addEventListener(type) { ev -> (ev.target as? HTMLElement)?.let { recordBase(it) } }
    }
    for (type in listOf("input", "change", "click")) {
        container.addEventListener(type) { ev ->
            (ev.target as? HTMLElement)?.let { t -> fieldOf(t)?.let { recordBase(it); refreshMark(it) } }
            settingsRefresh()
        }
    }
    (container.querySelector(".set-tabs") as? HTMLElement)?.let { strip ->
        strip.addEventListener("scroll") { updateFades() }
        for (type in listOf("pointerdown", "touchstart", "wheel")) strip.addEventListener(type) { stripTouched = true }
    }

    (document.getElementById("set-bar") as? HTMLElement)?.addEventListener("click") { ev ->
        val t = ev.target as? HTMLElement ?: return@addEventListener
        t.closest("[data-tab]")?.getAttribute("data-tab")?.let { tab ->
            ev.preventDefault()
            showTab(tab); settingsTabChosen()
            return@addEventListener
        }
        when (t.closest("button")?.id) {
            "set-bar-save" -> scope.launch { saveSettings(scope) }
            "set-bar-discard" -> scope.launch { discardSettings(scope) }
        }
    }

    if (!unloadWired) {
        unloadWired = true
        // FR-5 — a reload or a closed tab: the browser's own prompt, whose words the page cannot set.
        window.addEventListener("beforeunload") { ev -> if (settingsHasUnsaved()) ev.preventDefault() }
    }

    // Edits that no event announces (a list redrawn, Processing's draft, a field filled by code) are caught here, and the strip finds its chip once the fonts have set the widths.
    scope.launch {
        var rounds = 0
        while (gen == pageGen && settingsMounted()) {
            delay(500)
            if (gen != pageGen) break
            settingsRefresh()
            if (!stripTouched && rounds++ < 4) scrollChipIntoView()
        }
    }
}

/** Called when Settings is left (the route handler), so the bar's room and the dock's offset do not follow the admin to another page. */
fun leaveSettingsPage() {
    if (pageGen == 0 && baseline.isEmpty()) return
    pageGen++
    baseline = emptyMap(); barKind = "idle"; renderedBar = ""
    savedClear?.cancel()
    document.body?.classList?.remove("set-has-bar")
    document.documentElement?.let { (it as HTMLElement).style.removeProperty("--set-bar-h") }
}

/** The tab was switched (by a chip, the rail, a bar link, a failing check or a URL): the chip scrolls into view and the bar re-words itself. */
internal fun settingsTabShown(tab: String) {
    hereTab = tab
    scrollChipIntoView()
    settingsRefresh()
}

/** FR-1 — choosing a tab from the strip or the bar scrolls the page to the top of that tab's content. */
internal fun settingsTabChosen() {
    val wrap = document.querySelector(".set-tabwrap") as? HTMLElement ?: return
    if (wrap.offsetParent == null) return   // the strip is a phone's: above 640 px the rail does not scroll anything
    val top = wrap.getBoundingClientRect().top + window.scrollY - 62.0   // the phone's 54 px top bar and a little air
    window.scrollTo(0.0, if (top < 0.0) 0.0 else top)
}

private fun scrollChipIntoView() {
    val strip = document.querySelector(".set-tabs") as? HTMLElement ?: return
    val on = strip.querySelector(".set-tab.on") as? HTMLElement
    if (on != null && strip.offsetParent != null) {
        // 44 px of lead-in clears the 30 px edge fade, so the current chip is never dimmed. No scroll-snap: a snap container re-snaps after this and eats the strip's padding.
        val left = on.offsetLeft - strip.offsetLeft - 44
        strip.scrollLeft = if (left < 0) 0.0 else left.toDouble()
    }
    updateFades()
}

/** Each edge fades only while there is more strip past it. */
private fun updateFades() {
    val strip = document.querySelector(".set-tabs") as? HTMLElement ?: return
    val wrap = strip.parentElement as? HTMLElement ?: return
    wrap.classList.toggle("set-tabwrap-l", strip.scrollLeft > 2.0)
    wrap.classList.toggle("set-tabwrap-r", strip.scrollLeft < strip.scrollWidth - strip.clientWidth - 2.0)
}

// ── the edited mark (every width) ───────────────────────────────────────────────────────────────────────────────────────

private fun fieldOf(t: HTMLElement): HTMLElement? {
    val el = if (t.classList.contains("toggle")) t else t.closest("input, select, textarea, .toggle") as? HTMLElement ?: return null
    if (el.closest(".set-section") == null || el.closest("#pf-list") != null) return null   // Processing's rows are drawn from its draft and say so themselves
    if (el is HTMLInputElement && el.type in listOf("button", "submit", "hidden", "file")) return null
    val id = el.id
    if (id.isNotEmpty() && INSTANT_PREFIXES.any { id.startsWith(it) }) return null
    return el
}

private fun valueOf(el: HTMLElement): String = when {
    el.classList.contains("toggle") -> el.classList.contains("on").toString()
    el is HTMLInputElement && (el.type == "checkbox" || el.type == "radio") -> el.checked.toString()
    el is HTMLInputElement -> el.value
    el is HTMLSelectElement -> el.value
    el is HTMLTextAreaElement -> el.value
    else -> ""
}

private fun recordBase(t: HTMLElement) {
    val el = fieldOf(t) ?: return
    if (!el.hasAttribute("data-set-base")) el.setAttribute("data-set-base", valueOf(el))
}

private fun refreshMark(el: HTMLElement) {
    val base = el.getAttribute("data-set-base") ?: return
    el.classList.toggle("set-edited", valueOf(el) != base)
}

private fun clearMarks() {
    val nodes = document.querySelectorAll("[data-set-base]")
    for (i in 0 until nodes.length) {
        val el = nodes.item(i) as? HTMLElement ?: continue
        el.removeAttribute("data-set-base")
        el.classList.remove("set-edited")
    }
}

// ── the bar ─────────────────────────────────────────────────────────────────────────────────────────────────────────────

private fun names(tabs: List<String>): String = when (tabs.size) {
    0 -> ""
    1 -> label(tabs[0])
    else -> tabs.dropLast(1).joinToString(", ") { label(it) } + " and " + label(tabs.last())
}

private fun label(tab: String) = SETTINGS_TAB_LABELS[tab] ?: tab

/** FR-3 — the sentence never names the tab the admin is on, so a name in it always means "somewhere else", and each name is a link there. */
private fun barSentence(unsaved: List<String>): String {
    val others = unsaved.filter { it != hereTab }
    if (others.isEmpty()) return "Unsaved changes"
    val links = others.map { """<a class="set-barlink" href="#/settings?tab=$it" data-tab="$it">${label(it).esc()}</a>""" }
    val joined = if (links.size == 1) links[0] else links.dropLast(1).joinToString(", ") + " and " + links.last()
    return "Unsaved changes on $joined"
}

private const val BAR_ACTS =
    """<div class="set-baracts"><button type="button" class="btn set-barbtn" id="set-bar-discard">Discard</button><button type="button" class="btn primary set-barbtn set-barsave" id="set-bar-save">Save</button></div>"""

/** Re-measures what is unsaved and redraws the bar if its words changed. Cheap enough to call from every event and a half-second tick. */
internal fun settingsRefresh() {
    val bar = document.getElementById("set-bar") as? HTMLElement ?: return
    val unsaved = settingsUnsavedTabs()
    if (unsaved.isNotEmpty() && barKind == "saved") barKind = "idle"   // an edit inside the three seconds brings the bar back
    val kind = when {
        unsaved.isNotEmpty() -> if (barKind == "refused") "refused" else "dirty"
        barKind == "saved" -> "saved"
        else -> { barKind = "idle"; "hidden" }
    }
    val html = when (kind) {
        "dirty" -> """<div class="set-barmsg"><span class="set-bardot"></span><span class="set-bartext">${barSentence(unsaved)}</span></div>$BAR_ACTS"""
        "refused" -> """<div class="set-barmsg"><span class="badge bad">${barText.esc()}</span></div>$BAR_ACTS"""
        "saved" -> """<div class="set-barmsg"><span class="badge ok">Saved.</span></div>"""
        else -> ""
    }
    val key = "$kind|$html"
    if (key != renderedBar) {
        renderedBar = key
        bar.innerHTML = html
        bar.className = "set-bar" + if (kind == "hidden") "" else " on set-bar-$kind"
    }
    val on = kind != "hidden"
    document.body?.classList?.toggle("set-has-bar", on)
    // FR-7 — the dock rises by what the bar measures, so the offset cannot drift from the bar it clears.
    val h = if (on) bar.getBoundingClientRect().height else 0.0
    (document.documentElement as? HTMLElement)?.style?.setProperty("--set-bar-h", "${kotlin.math.round(h).toInt()}px")
    updateFades()
}

// ── Save, Discard ───────────────────────────────────────────────────────────────────────────────────────────────────────

/** False when a save is already on its way: the bar's Save and the page's Save are one button, and two presses are one PUT. */
internal fun settingsSaveStarted(): Boolean {
    if (saving) return false
    saving = true
    if (barKind == "refused") { barKind = "idle"; barText = "" }
    return true
}

/** FR-2, FR-4 — after a save the server holds what was sent; the bar says how it went where Save was pressed. */
internal fun settingsSaveFinished(sent: Map<String, String>, ok: Boolean, providersOk: Boolean, message: String, scope: CoroutineScope) {
    saving = false
    savedClear?.cancel()
    if (ok) {
        baseline = sent
        clearMarks()
    }
    if (ok && providersOk) {
        barKind = "saved"
        savedClear = scope.launch {
            delay(3000)
            if (barKind == "saved") { barKind = "idle"; settingsRefresh() }
        }
    } else {
        barKind = "refused"
        barText = message
    }
    settingsRefresh()
}

/** FR-3 — every tab goes back to the config the server holds, without asking. */
internal suspend fun discardSettings(scope: CoroutineScope) {
    val response = dev.jellystructure.api.ConfigApi.get()
    if (response == null) {
        barKind = "refused"; barText = "Couldn't put the saved values back — the server did not answer."
        settingsRefresh()
        return
    }
    savedClear?.cancel()
    barKind = "idle"; barText = ""
    populateForm(response)
    // A secret that was typed is not in the response, and populateForm leaves a secret field alone.
    val secrets = document.querySelectorAll(".set-section input[type=password]")
    for (i in 0 until secrets.length) (secrets.item(i) as? HTMLInputElement)?.value = ""
    wireMusicProvidersCard(scope)
    settingsRebaseline()
}

// ── leaving (FR-5) ──────────────────────────────────────────────────────────────────────────────────────────────────────

/**
 * Asks, in the page, whether to leave Settings with edits that were not sent. [onLeave] is the navigation that was stopped; it runs only
 * on *Leave without saving*, after the edits are given up so nothing asks twice. *Keep editing* closes the dialog and changes nothing.
 */
fun askLeaveSettings(onLeave: () -> Unit) {
    if (document.getElementById("set-leave") != null) return
    val tabs = settingsUnsavedTabs()
    val verb = if (tabs.size == 1) "has" else "have"
    val host = document.createElement("div") as HTMLElement
    host.id = "set-leave"
    host.className = "pair-back open set-leave"
    host.setAttribute("role", "dialog")
    host.setAttribute("aria-modal", "true")
    host.setAttribute("aria-labelledby", "set-leave-title")
    host.innerHTML = """<div class="card pair-modal set-leavecard">
        <h3 id="set-leave-title" style="font-size:1.05rem;margin:0 0 10px">Leave Settings without saving?</h3>
        <p class="set-leavebody">${names(tabs).esc()} $verb changes that have not been sent to the server. Leaving loses them.</p>
        <div class="set-leaveacts">
          <button type="button" class="btn set-leavego" id="set-leave-go">Leave without saving</button>
          <button type="button" class="btn primary set-leavestay" id="set-leave-stay">Keep editing</button>
        </div></div>"""
    // One scrim: with the drawer open beneath this, the drawer's own backdrop steps aside.
    document.body?.classList?.add("set-leave-open")
    document.body?.appendChild(host)
    fun close() {
        host.remove()
        document.body?.classList?.remove("set-leave-open")
    }
    host.addEventListener("click") { ev -> if ((ev.target as? HTMLElement)?.id == "set-leave") close() }
    host.addEventListener("keydown") { ev -> if ((ev as? org.w3c.dom.events.KeyboardEvent)?.key == "Escape") close() }
    document.getElementById("set-leave-stay")?.addEventListener("click") { close() }
    document.getElementById("set-leave-go")?.addEventListener("click") {
        baseline = settingsTabSignatures()   // the edits are given up: nothing is unsaved from here, so the navigation is not asked about again
        barKind = "idle"
        close()
        onLeave()
    }
    (document.getElementById("set-leave-stay") as? HTMLElement)?.focus()
}
