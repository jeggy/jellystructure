package dev.jellystructure.ui

import dev.jellystructure.App
import dev.jellystructure.installSystemThemeWatcher
import dev.jellystructure.prefersDark
import dev.jellystructure.api.AuthApi
import dev.jellystructure.api.ConfigApi
import dev.jellystructure.api.MediaApi
import dev.jellystructure.api.UserProfile
import dev.jellystructure.jobs.JobEvent
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.WebSocket
import org.w3c.dom.events.Event

private sealed class NavEntry
private data class NavLink(
    val href: String,
    val label: String,
    val icon: String,
    val count: Int? = null,
    /** Phase 274 — drawn hidden, and shown once the server says it exists (Suggestions needs Seerr, FR-274-1). */
    val hidden: Boolean = false,
) : NavEntry()
private data class NavGroup(val label: String) : NavEntry()

private val dockJson = Json { classDiscriminator = "type"; ignoreUnknownKeys = true }
private var dockSocket: WebSocket? = null
private var dockScanned = 0
private var dockTotal = 0

// DEB-11747 (DEB-11476, FR-10) — the dock follows the feature that is running, not only Find new & changed. What it knows comes from the summaries the server already
// pushes to every page (`processing_run`, `processing_feature`) and the step counts a part reports; a first read seeds it, and a reconnect reads again.
/** A scan is going, as the dock's own events have said (Started … Finished): the dock shows then even before the run says which feature is running. */
private var dockScanLive = false
private var dockRun: dev.jellystructure.model.ActivityRun? = null
private val dockFeatures = LinkedHashMap<String, dev.jellystructure.model.ActivityFeature>()
/** Features whose summary an event delivered since the seeding read was asked for: the event is newer than that answer. */
private val dockFresh = HashSet<String>()
private var dockSeeded = false
private var dockSeeding = false
/** The part now reporting a count: its done count, its total and the item it is on. */
private class DockStep(val current: Int, val total: Int, val item: String)
private var dockStep: DockStep? = null
/** The feature the dock last drew for, so a change of feature clears the line and bar the old one left. */
private var dockShown: String? = null
private var dockChipsHtml = ""
private val ICONS = mapOf(
    "dashboard" to """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="7" height="9" rx="1"/><rect x="14" y="3" width="7" height="5" rx="1"/><rect x="14" y="12" width="7" height="9" rx="1"/><rect x="3" y="16" width="7" height="5" rx="1"/></svg>""",
    "library"   to """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="m16 6 4 14"/><path d="M12 6v14"/><path d="M8 8v12"/><path d="M4 4v16"/></svg>""",
    "triage"    to """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="m21.73 18-8-14a2 2 0 0 0-3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73-3"/><path d="M12 9v4"/><path d="M12 17h.01"/></svg>""",
    "suggestions" to """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3v2M12 19v2M4.2 4.2l1.4 1.4M18.4 18.4l1.4 1.4M3 12h2M19 12h2M4.2 19.8l1.4-1.4M18.4 5.6l1.4-1.4"/><circle cx="12" cy="12" r="4"/></svg>""",
    "ai"        to """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3.5c.6 4.6 3.4 7.4 8 8-4.6.6-7.4 3.4-8 8-.6-4.6-3.4-7.4-8-8 4.6-.6 7.4-3.4 8-8z"/><path d="M19 15.5c.2 1.6 1.2 2.6 2.8 2.8-1.6.2-2.6 1.2-2.8 2.8-.2-1.6-1.2-2.6-2.8-2.8 1.6-.2 2.6-1.2 2.8-2.8z"/></svg>""",
    "activity"  to """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><polyline points="22 12 18 12 15 21 9 3 6 12 2 12"/></svg>""",
    "language"  to """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"/><path d="M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z"/><path d="M2 12h20"/></svg>""",
    "metadata"  to """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="M20.59 13.41l-7.17 7.17a2 2 0 0 1-2.83 0L2 12V2h10l8.59 8.59a2 2 0 0 1 0 2.82z"/><line x1="7" y1="7" x2="7.01" y2="7"/></svg>""",
    "settings"  to """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round"><line x1="3" y1="8" x2="10" y2="8"/><circle cx="12" cy="8" r="2"/><line x1="14" y1="8" x2="21" y2="8"/><line x1="3" y1="16" x2="7" y2="16"/><circle cx="9" cy="16" r="2"/><line x1="11" y1="16" x2="21" y2="16"/></svg>""",
    "tv"        to """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><rect x="2" y="5" width="20" height="13" rx="2"/><polyline points="8 21 12 18 16 21"/></svg>""",
    "livetv"    to """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><rect x="2" y="7" width="20" height="14" rx="2"/><path d="m17 2-5 5-5-5"/></svg>""",
    "requests"  to """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="M12 5v14M5 12h14"/></svg>""",
    "users"     to """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M22 21v-2a4 4 0 0 0-3-3.87"/><path d="M16 3.13a4 4 0 0 1 0 7.75"/></svg>""",
    "prefs"     to """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 0 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z"/></svg>""",
)

// Phase 148 — "Ravilo" section: one shared editor (ravilo-config, tab-addressable) plus the
// standalone Live TV and Users & devices pages.
private val BASE_NAV: List<NavEntry> = listOf(
    NavLink("/dashboard", "Dashboard", "dashboard"),
    NavLink("/library", "Library", "library"),
    NavLink("/suggestions", "Suggestions", "suggestions", hidden = true),  // Phase 274 (FR-274-8a)
    NavLink("/activity", "Activity", "activity"),
    NavLink("/ai", "AI", "ai", hidden = true),  // DEB-1253 (FR-3) — below Activity, shown while GET /api/ai/page answers 200; DEB-1500 (FR-2) adds the open-ticket count
    NavGroup("Setup"),
    NavLink("/metadata", "Metadata", "metadata"),
    NavLink("/settings", "Settings", "settings"),
    NavGroup("Ravilo"),
    NavLink("/ravilo?tab=layout", "Layout", "tv"),
    NavLink("/livetv", "Live TV", "livetv"),
    NavLink("/ravilo?tab=requests", "Requests", "requests"),
    NavLink("/ravilo-users", "Users & devices", "users"),
    NavLink("/samsung-tv-requests", samsungText("title"), "tv"),
    NavLink("/ravilo?tab=preferences", "Preferences", "prefs"),
)

// Phase 217 (FR-217-1) — the sidebar is BASE_NAV and nothing else. The phase-162 group that used to be
// appended behind a localStorage flag is deleted, not gated: no code reads that key any more, so a
// browser still holding the stale key gets exactly this list.
private fun navEntries(): List<NavEntry> = BASE_NAV

fun renderShell(user: UserProfile) {
    SupportLive.adminName = user.name
    val body = document.body ?: return

    // Apply persisted theme before rendering HTML to avoid flash
    val savedTheme = window.localStorage.getItem("js-theme") ?: "system"
    val effectiveTheme = resolveTheme(savedTheme)
    document.documentElement?.setAttribute("data-theme", effectiveTheme)

    body.innerHTML = shellHtml(user, savedTheme)

    document.querySelectorAll(".app-side a").let { links ->
        for (i in 0 until links.length) {
            val a = links.item(i) as? HTMLElement ?: continue
            // Hrefs are hash routes (e.g. "#/settings") so middle/ctrl-click open the SPA
            // route, not a server path. Strip the leading "#" for the in-app router.
            val href = a.getAttribute("href")?.removePrefix("#") ?: continue
            a.addEventListener("click") { e ->
                e.preventDefault()
                document.body?.classList?.remove("nav-open")
                App.navigate(href)
            }
        }
    }

    // Phase 148 — collapsible sidebar groups, persisted per group.
    document.querySelectorAll(".app-side .group-toggle").let { toggles ->
        for (i in 0 until toggles.length) {
            val btn = toggles.item(i) as? HTMLElement ?: continue
            btn.addEventListener("click") { e ->
                e.preventDefault()
                val wrap = btn.closest(".nav-group") as? HTMLElement ?: return@addEventListener
                val nowCollapsed = !wrap.classList.contains("collapsed")
                wrap.classList.toggle("collapsed")
                val group = btn.getAttribute("data-group") ?: return@addEventListener
                window.localStorage.setItem("js-nav-collapsed:$group", if (nowCollapsed) "1" else "0")
            }
        }
    }

    document.getElementById("nav-burger")?.addEventListener("click") { _ ->
        val cl = document.body?.classList ?: return@addEventListener
        if (cl.contains("nav-open")) cl.remove("nav-open") else cl.add("nav-open")
    }
    document.getElementById("nav-backdrop")?.addEventListener("click") { _ ->
        document.body?.classList?.remove("nav-open")
    }

    document.getElementById("logout-btn")?.addEventListener("click") { e ->
        e.preventDefault()
        MainScope().launch {
            AuthApi.logout()
            App.start()
        }
    }

    // Install OS preference watcher (fires only when preference is "system")
    installSystemThemeWatcher()

    // Three-way theme picker
    document.querySelectorAll("#theme-picker span").let { items ->
        for (i in 0 until items.length) {
            val span = items.item(i) as? HTMLElement ?: continue
            span.addEventListener("click") {
                val opt = span.getAttribute("data-theme-opt") ?: return@addEventListener
                document.documentElement?.setAttribute("data-theme", resolveTheme(opt))
                window.localStorage.setItem("js-theme", opt)
                for (j in 0 until items.length) {
                    (items.item(j) as? HTMLElement)?.className = if (j == i) "on" else ""
                }
            }
        }
    }

    // Inject the ambient scan dock into body (Phase 285 FR-285-13: the attention dock is gone — the Dashboard is the surface).
    injectDock(body as HTMLElement)
    injectCommandPalette(body)
    wireGlobalKeyBindings()

    document.getElementById("cmd-search-pill")?.addEventListener("click") { showPalette() }

    // Phase 274 (FR-274-1) + DEB-1253 (FR-3) — Suggestions is in the sidebar only while Seerr is connected and the AI page does not hold it.
    refreshAiNav()

    MainScope().launch {
        // Phase 285 (FR-285-6) — the sidebar count is the Dashboard's row count, the same number its tile shows.
        // DEB-2499 (FR-285-20) — it reads the held overview beside the other requests, not before them; a server that has not built yet
        // (FR-285-17) leaves the sidebar as it is, since "nothing to fix" would be a claim nobody computed. The push fills it in.
        launch { refreshDashboardFromServer() }
        launch { refreshSamsungNav() }
        // Connection status — retry up to 3 times (5 s apart) to survive a brief cold-start delay
        launch {
            val delayMs = 5_000L
            repeat(4) { attempt ->
                try {
                    val conn = ConfigApi.testConnections()
                    if (conn != null) {
                        (document.getElementById("status-jf") as? HTMLElement)?.apply {
                            innerHTML = """<span class="dot ${if (conn.jellyfin) "ok" else "bad"}"></span> Jellyfin ${if (conn.jellyfin) "online" else "offline"}"""
                        }
                        (document.getElementById("status-tmdb") as? HTMLElement)?.apply {
                            innerHTML = """<span class="dot ${if (conn.tmdb) "ok" else "bad"}"></span> TMDB key ${if (conn.tmdb) "OK" else "invalid"}"""
                        }
                        if (conn.jellyfin) return@launch
                    }
                } catch (_: Exception) {}
                if (attempt < 3) delay(delayMs)
            }
        }

        // Reflect backend scan state — dock count comes from server, not just WS events
        val status = MediaApi.scanStatus()
        if (status?.running == true) {
            dockScanned = status.processedCount
            showDock()
            updateDockCount()
        } else if (status?.status == "CANCELLED") {
            showCancelledBanner(status.processedCount)
        }
        // Always connect dock WS to catch scans started from any page
        connectDockSocket()
    }
}

/** DEB-1253 (FR-3) — what the server last said: the AI page's tabs (null = no AI page), and whether Seerr is connected. */
private var navAiTabs: List<String>? = null
private var navSuggestions = false

/**
 * Reads `GET /api/ai/page` beside the Seerr probe and shows the sidebar to match: **AI** while the page exists, and
 * *Suggestions* only when Seerr is connected and the AI page does not hold it. Run when the shell mounts and again after
 * Settings saves, so a key set or cleared changes the sidebar without a reload.
 */
fun refreshAiNav() {
    MainScope().launch {
        val tabs = dev.jellystructure.api.AiPageApi.tabs()
        val seerr = dev.jellystructure.api.SuggestionsApi.available()
        navAiTabs = tabs; navSuggestions = seerr
        (document.getElementById("nav-ai") as? HTMLElement)?.style?.display = if (tabs != null) "" else "none"
        // DEB-1500 (FR-2) — the AI entry's count is the support summary's `open`, read when the shell mounts beside the page
        // read; after that every `support_ticket` event on /ws carries it, and the admin never adds or subtracts on its own.
        if (tabs?.contains("support") == true) dev.jellystructure.api.SupportApi.summary()?.let { SupportLive.seed(it) }
        (document.getElementById("nav-suggestions") as? HTMLElement)?.style?.display = if (seerr && tabs?.contains("suggestions") != true) "" else "none"
    }
}

private data class PaletteCmd(val label: String, val detail: String = "", val action: () -> Unit)
private var paletteSearchJob: Job? = null

private fun buildPaletteCommands(): List<PaletteCmd> = listOfNotNull(
    PaletteCmd("Go to Library", "Browse all media") { App.navigate("/library") },
    PaletteCmd("Go to Jellyfin collections", "Hand-made collections, kept in Jellyfin") { App.navigate("/jellyfin-collections") },   // DEB-4075 (DEB-4032, FR-6)
    PaletteCmd("Go to Settings", "Connections, scan & metadata options") { App.navigate("/settings") },
    PaletteCmd("Go to Activity", "Scan log and workers") { App.navigate("/activity") },
    // FR-3 — the palette follows the sidebar: AI or Suggestions, never both.
    if (navAiTabs != null) PaletteCmd("Go to AI", navAiTabs.orEmpty().joinToString(" · ") { t -> t.replaceFirstChar { c -> c.uppercase() } }) { App.navigate("/ai") }
    else if (navSuggestions) PaletteCmd("Go to Suggestions", "Films Seerr can get that the library doesn’t have") { App.navigate("/suggestions") }
    else null,
    PaletteCmd("Go to Metadata", "Studios, networks, genres & tags") { App.navigate("/metadata") },
    PaletteCmd("Go to Dashboard", "Overview and stats") { App.navigate("/") },
    // DEB-1664 (FR-5.1, FR-5.4) — the same dialog as the buttons, opened with *Re-check everything* on: the name promises a full rescan.
    PaletteCmd("Start full scan", "Re-scan all Jellyfin items") { openScanDialog(MainScope(), recheck = true) },
)

private fun injectCommandPalette(body: HTMLElement) {
    val overlay = document.createElement("div") as HTMLElement
    overlay.id = "cmd-palette-overlay"
    overlay.setAttribute("style", "display:none;position:fixed;inset:0;background:rgba(0,0,0,.55);z-index:9000;align-items:flex-start;justify-content:center;padding-top:100px;")
    overlay.innerHTML = """
        <div style="background:var(--fill);border:1px solid var(--line-2);border-radius:var(--radius);width:100%;max-width:540px;box-shadow:var(--shadow);overflow:hidden;">
          <div style="display:flex;align-items:center;gap:8px;padding:12px 16px;border-bottom:1px solid var(--line);">
            <span style="color:var(--ink-soft);font-size:.9rem;">⌘</span>
            <input id="cmd-palette-input" autocomplete="off" spellcheck="false" placeholder="Search commands…"
              style="flex:1;border:none;outline:none;background:transparent;font-size:.95rem;color:var(--ink);">
          </div>
          <div id="cmd-palette-list" style="max-height:320px;overflow-y:auto;padding:6px 0;"></div>
        </div>"""
    body.appendChild(overlay)

    overlay.addEventListener("click") { e ->
        if ((e.target as? HTMLElement) == overlay) hidePalette()
    }
}

private fun hidePalette() {
    val overlay = document.getElementById("cmd-palette-overlay") as? HTMLElement ?: return
    overlay.style.display = "none"
    (document.getElementById("cmd-palette-input") as? HTMLInputElement)?.value = ""
}

private fun showPalette() {
    val overlay = document.getElementById("cmd-palette-overlay") as? HTMLElement ?: return
    overlay.style.display = "flex"
    val input = document.getElementById("cmd-palette-input") as? HTMLInputElement ?: return
    input.focus()
    renderPaletteList("")
    input.addEventListener("input") {
        renderPaletteList((document.getElementById("cmd-palette-input") as? HTMLInputElement)?.value ?: "")
    }
    input.addEventListener("keydown") { e ->
        val kev = (e as? org.w3c.dom.events.KeyboardEvent) ?: return@addEventListener
        when (kev.key) {
            "Escape" -> hidePalette()
            "Enter" -> {
                val sel = document.querySelector("#cmd-palette-list .cmdp-item.sel") as? HTMLElement
                    ?: document.querySelector("#cmd-palette-list .cmdp-item") as? HTMLElement
                sel?.click()
            }
            "ArrowDown", "ArrowUp" -> {
                kev.preventDefault()
                val items = document.querySelectorAll("#cmd-palette-list .cmdp-item")
                if (items.length == 0) return@addEventListener
                val curEl = document.querySelector("#cmd-palette-list .cmdp-item.sel")
                curEl?.classList?.remove("sel")
                val curIdx = if (curEl != null) (0 until items.length).indexOfFirst { items.item(it) == curEl } else -1
                val nextIdx = when {
                    kev.key == "ArrowDown" -> if (curIdx < 0) 0 else (curIdx + 1) % items.length
                    curIdx < 0 -> items.length - 1
                    else -> (curIdx - 1 + items.length) % items.length
                }
                (items.item(nextIdx) as? HTMLElement)?.classList?.add("sel")
            }
        }
    }
}

private fun renderPaletteList(query: String) {
    val listEl = document.getElementById("cmd-palette-list") as? HTMLElement ?: return

    paletteSearchJob?.cancel()
    paletteSearchJob = null

    val cmds = buildPaletteCommands()
    val filtered = if (query.isBlank()) cmds else cmds.filter {
        it.label.contains(query, ignoreCase = true) || it.detail.contains(query, ignoreCase = true)
    }

    val sectionHd = """<div style="padding:4px 12px 2px;font-size:.65rem;text-transform:uppercase;letter-spacing:.07em;color:var(--ink-soft);font-weight:600;">"""

    val cmdsHtml = buildString {
        if (filtered.isNotEmpty()) {
            if (query.length >= 2) append("${sectionHd}Commands</div>")
            filtered.forEachIndexed { i, cmd ->
                append("""<div class="cmdp-item" data-ci="$i">""")
                append("""<span class="cmdp-ico">→</span>""")
                append("""<span style="flex:1;min-width:0;"><span class="cmdp-label">${cmd.label.esc()}</span>""")
                if (cmd.detail.isNotBlank()) append("""<br><span class="cmdp-sub">${cmd.detail.esc()}</span>""")
                append("""</span></div>""")
            }
        } else if (query.isNotBlank() && query.length < 2) {
            append("""<div class="cmdp-empty">Keep typing…</div>""")
        } else if (query.isNotBlank()) {
            append("""<div class="cmdp-empty">No commands match</div>""")
        }
        if (query.length >= 2) {
            append("""<div id="cmd-palette-media"><div class="cmdp-empty" style="padding:8px 16px;">Searching library…</div></div>""")
        }
    }

    listEl.innerHTML = cmdsHtml

    // Wire command item clicks
    val cmdItems = listEl.querySelectorAll(".cmdp-item[data-ci]")
    for (i in 0 until cmdItems.length) {
        val el = cmdItems.item(i) as? HTMLElement ?: continue
        val idx = el.getAttribute("data-ci")?.toIntOrNull() ?: continue
        el.addEventListener("click") { hidePalette(); filtered.getOrNull(idx)?.action?.invoke() }
    }

    if (query.length < 2) return

    // Debounced media search
    paletteSearchJob = MainScope().launch {
        delay(200)
        val mediaSection = document.getElementById("cmd-palette-media") as? HTMLElement ?: return@launch
        val items = MediaApi.list(search = query, pageSize = 6)?.items ?: emptyList()
        if (items.isEmpty()) {
            mediaSection.innerHTML = """<div class="cmdp-empty" style="padding:8px 16px;">No titles found</div>"""
            return@launch
        }
        val sep = if (filtered.isNotEmpty()) """<hr style="border:none;border-top:1px solid var(--line);margin:4px 0 0;">""" else ""
        mediaSection.innerHTML = sep + "${sectionHd}Library</div>" + items.joinToString("") { item ->
            val isTv = item.kind == dev.jellystructure.model.MediaKind.TV_SHOW
            val kindLabel = if (isTv) "TV" else "MOVIE"
            val yearStr = if (item.year != null) " (${item.year})" else ""
            val ico = if (isTv) "📺" else "🎬"
            """<div class="cmdp-item" data-mid="${item.id.esc()}">
               <span class="cmdp-ico">$ico</span>
               <span style="flex:1;min-width:0;"><span class="cmdp-label">${item.title.esc()}$yearStr</span></span>
               <span class="cmdp-kind">$kindLabel</span>
             </div>"""
        }
        // Wire media item clicks
        val mediaItems = mediaSection.querySelectorAll(".cmdp-item[data-mid]")
        for (i in 0 until mediaItems.length) {
            val el = mediaItems.item(i) as? HTMLElement ?: continue
            val mid = el.getAttribute("data-mid") ?: continue
            el.addEventListener("click") { hidePalette(); App.navigate("/media/$mid") }
        }
    }
}

private fun wireGlobalKeyBindings() {
    document.addEventListener("keydown") { e ->
        val kev = e as? org.w3c.dom.events.KeyboardEvent ?: return@addEventListener
        val target = e.target as? HTMLElement
        val inInput = target?.tagName in setOf("INPUT", "TEXTAREA") || target?.isContentEditable == true
        // ⌘K / Ctrl+K — open command palette
        if (kev.key == "k" && (kev.ctrlKey || kev.metaKey)) {
            e.preventDefault()
            val overlay = document.getElementById("cmd-palette-overlay") as? HTMLElement
            if (overlay?.style?.display == "none" || overlay?.style?.display == "") showPalette() else hidePalette()
            return@addEventListener
        }
        if (inInput) return@addEventListener
    }
}
private fun isPhoneViewport(): Boolean = js("window.matchMedia('(max-width: 640px)').matches")

private fun injectDock(body: HTMLElement) {
    val el = document.createElement("div") as HTMLElement
    el.id = "ambient-dock"
    // DEB-8256 (FR-3) — on a phone the dock starts as the one-row strip; the toggle below opens it, and the state is not remembered.
    val phone = isPhoneViewport()
    el.className = if (phone) "dock collapsed" else "dock"
    el.style.display = "none"
    el.innerHTML = """
        <div class="dock-head" id="dock-head">
          <span class="dot ok" id="dock-dot"></span>
          <b id="dock-title">Scanning</b>
          <span class="spacer"></span>
          <span class="tiny mono" id="dock-count"></span>
          <span class="kbd toggle-dock" id="dock-toggle" style="cursor:pointer;padding:0 4px">${if (phone) "⌃" else "⌄"}</span>
        </div>
        <div class="dock-body">
          <div class="bar"><i id="dock-bar" style="width:0%"></i></div>
          <div class="mono tiny" id="dock-file" style="margin-top:9px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap"></div>
          <div class="row center" style="gap:7px;margin-top:11px">
            <span class="chip" style="font-size:.68rem" id="dock-chip-scanned"><span class="dot ok"></span> 0</span>
            <span id="dock-feature-chips" style="display:contents"></span>
            <span class="spacer"></span>
            <a href="#" id="dock-activity-link" class="tiny">open console ↗</a>
          </div>
        </div>
    """.trimIndent()
    body.appendChild(el)

    el.querySelector("#dock-toggle")?.addEventListener("click") { e ->
        e.stopPropagation()
        val dock = document.getElementById("ambient-dock") as? HTMLElement ?: return@addEventListener
        val collapsed = dock.className.contains("collapsed")
        dock.className = if (collapsed) "dock" else "dock collapsed"
        (el.querySelector("#dock-toggle") as? HTMLElement)?.textContent = if (collapsed) "⌄" else "⌃"
    }

    el.querySelector("#dock-activity-link")?.addEventListener("click") { e ->
        e.preventDefault()
        dockOpen((e.currentTarget as? HTMLElement)?.getAttribute("data-feature"))
    }
    // A chip for a second running feature opens that feature's own page (FR-10.2).
    el.querySelector("#dock-feature-chips")?.addEventListener("click") { e ->
        val chip = (e.target as? org.w3c.dom.Element)?.closest("[data-feature]") as? HTMLElement ?: return@addEventListener
        e.preventDefault()
        dockOpen(chip.getAttribute("data-feature"))
    }
}
private fun connectDockSocket() {
    val proto = if (window.location.protocol == "https:") "wss" else "ws"
    val ws = WebSocket("$proto://${window.location.host}/ws")
    dockSocket = ws

    ws.onmessage = { ev ->
        val text = ev.data.toString()
        runCatching {
            when (val event = dockJson.decodeFromString<JobEvent>(text)) {
                is JobEvent.Started -> {
                    // Only reset to 0 for a fresh scan; resume keeps the existing dockScanned base
                    if (dockScanned == 0) dockTotal = event.total
                    dockScanLive = true
                    showDock()
                    updateDockCount()
                    syncDock()
                }
                is JobEvent.ItemScanned -> {
                    dockScanned++
                    updateDockCount()
                }
                // DEB-11747 (FR-10.1) — a part of the run reporting n of m and the item it is on; the dock shows it while a feature other than Find new & changed runs in the scan.
                is JobEvent.StepStarted -> { dockStep = DockStep(0, event.total, ""); syncDock() }
                is JobEvent.StepProgress -> { dockStep = DockStep(event.current, event.total, event.item); syncDock() }
                is JobEvent.ProcessingFeatureChanged -> { dockFeatures[event.feature.id] = event.feature; dockFresh += event.feature.id; syncDock() }
                is JobEvent.ProcessingRunChanged -> { dockRun = event.run; syncDock() }
                is JobEvent.FileProgress -> {
                    if (dockShown != null && dockShown != ProcessingFeatureIdFind) return@runCatching
                    val short = event.file.substringAfterLast('/')
                    (document.getElementById("dock-file") as? HTMLElement)?.textContent = short
                    if (event.total > 0) {
                        val pct = (event.current * 100 / event.total).coerceIn(0, 100)
                        (document.getElementById("dock-bar") as? HTMLElement)?.setAttribute("style", "width:${pct}%")
                    }
                }
                is JobEvent.Finished -> {
                    ScanToasts.finished(event, MainScope())   // FR-5.10 — for a run this browser started
                    dockScanLive = false
                    dockStep = null
                    hideDock()
                    dockScanned = 0
                    hideCancelledBanner()
                    syncDock()   // a queued feature may still be running: the dock follows it
                }
                // DEB-1500 (FR-2, FR-6) — the count in the sidebar, and the open Support tab or log, follow the push.
                is JobEvent.SupportTicketChanged -> SupportLive.event(event)
                // DEB-2051 (FR-9) — a conversion job's progress is the push Activity ▸ Jobs uses; the media page asks the server again.
                is JobEvent.MediaJobUpdate -> { ContainerConversionUi.onJob(event.job); AvShiftLive.onJob(event.job) }   // DEB-11781 — the A/V sync banner follows a shift's steps
                // DEB-2498 (FR-285-18) — a Dashboard build landed: the sidebar count, and the list if the Dashboard is open, follow the push.
                is JobEvent.DashboardUpdated -> MainScope().launch { refreshDashboardFromServer() }
                // DEB-5909 (DEB-5905, FR-9, FR-10) — the menu count is the event's, and an open Samsung TV requests page reads the list again.
                is JobEvent.SamsungTvRequestsChanged -> SamsungLive.event(event)
                // DEB-2198 (FR-10.5) — work a person started for a title finished: an open title page asks for its Checks again.
                is JobEvent.TitleChecksChanged -> TitleChecksLive.event(event.itemId)
                // DEB-6732 (FR-2) — a subtitle fix press moved: an open Subtitles page and the Dashboard read the server again.
                is JobEvent.SubtitleFixChanged -> { SubtitleFixLive.event(); MainScope().launch { refreshDashboardFromServer() } }
                else -> {}
            }
        }
    }

    ws.onopen = { _: Event ->
        ContainerConversionUi.connection(true)
        dockSeeded = false
        dockFresh.clear()
        seedDock()
    }

    ws.onclose = { _: Event ->
        if (dockSocket == ws) {
            dockSocket = null
            ContainerConversionUi.connection(false)   // DEB-2051 (FR-9) — a running conversion's notice says the server is unaffected
            // DEB-1500 (FR-2) — the count is only as current as this socket, so a dropped one is reopened (while the shell is
            // still on the page), and the count is read again for whatever was pushed while it was down.
            window.setTimeout({
                if (dockSocket == null && document.getElementById("ambient-dock") != null) {
                    connectDockSocket()
                    refreshAiNav()
                    // DEB-2499 (FR-285-18) — a build that landed while the socket was down was pushed to nobody.
                    MainScope().launch { refreshDashboardFromServer() }
                    // DEB-5909 (FR-10) — and a request that came in while it was down.
                    MainScope().launch { refreshSamsungNav() }
                }
                null
            }, 5_000)
        }
    }
}

private fun showCancelledBanner(processedCount: Int) {
    val statusEl = document.getElementById("status-triage") as? HTMLElement ?: return
    val existing = document.getElementById("scan-cancelled-banner")
    if (existing != null) return
    val banner = document.createElement("div") as HTMLElement
    banner.id = "scan-cancelled-banner"
    banner.setAttribute(
        "style",
        "margin-top:6px;padding:6px 8px;background:color-mix(in srgb,var(--warn) 12%,transparent);border:1px solid color-mix(in srgb,var(--warn) 40%,transparent);border-radius:6px;font-size:.73rem;line-height:1.4;",
    )
    banner.innerHTML = """
        <div style="color:var(--warn);font-weight:600;margin-bottom:2px;">Scan paused</div>
        <div style="color:var(--ink-soft);">$processedCount item${if (processedCount != 1) "s" else ""} done — <a href="#/dashboard" style="color:var(--hi);text-decoration:none;">resume from Dashboard →</a></div>
    """.trimIndent()
    statusEl.parentElement?.insertBefore(banner, statusEl)
}

private fun hideCancelledBanner() {
    document.getElementById("scan-cancelled-banner")?.remove()
}

private const val ProcessingFeatureIdFind = "find"

/** Reads the nine summaries and the run once, so a page opened mid-run knows what is running. Not on Activity, which holds the same facts itself and is not showing the dock. */
private fun seedDock() {
    if (dockSeeded || dockSeeding || window.location.hash.removePrefix("#").startsWith("/activity")) return
    dockSeeding = true
    MainScope().launch {
        val view = dev.jellystructure.api.ProcessingApi.activity()
        dockSeeding = false
        if (view == null) return@launch
        for (f in view.features) if (f.id !in dockFresh) dockFeatures[f.id] = f
        if (dockRun == null || dockFresh.isEmpty()) dockRun = view.run
        dockSeeded = true
        syncDock()
    }
}

/** The dock's door: a feature's own page, or the console when nothing is named. */
private fun dockOpen(featureId: String?) {
    ActivityNav.from = "now"
    if (featureId.isNullOrBlank()) App.navigate("/activity") else window.location.hash = "#/activity?feature=$featureId"
}

/**
 * FR-10 — which feature the dock names. The scan's feature first (the run's line that is running or holding); with no scan, the first feature reading queued work.
 * A feature reading queued work while the scan runs another is the chip. Null when nothing is running.
 */
private class DockPick(
    val primary: dev.jellystructure.model.ActivityFeature?, val chips: List<dev.jellystructure.model.ActivityFeature>, val inScan: Boolean,
    /** The run card's line for the scan's feature: what the server says of it before the part has reported a count. */
    val scanLine: dev.jellystructure.model.ActivityRunLine? = null,
)

private fun dockPick(): DockPick {
    val run = dockRun
    val scanLine = if (run != null && (run.state == "running" || run.state == "holding")) run.lines.firstOrNull { it.state == "running" || it.state == "holding" } else null
    val scanFeature = scanLine?.let { dockFeatures[it.featureId] }
    val queued = dockFeatures.values.filter { it.queuesWork && it.state == "running" && it.id != scanFeature?.id }
    return if (scanFeature != null) DockPick(scanFeature, queued, true, scanLine) else DockPick(queued.firstOrNull(), queued.drop(1), false)
}

/** Draws the dock for what is running; with nothing running it behaves as it did (shown while a scan is, hidden otherwise). */
private fun syncDock() {
    val pick = dockPick()
    val primary = pick.primary
    val chips = pick.chips
    val dock = document.getElementById("ambient-dock") as? HTMLElement ?: return
    val title = document.getElementById("dock-title") as? HTMLElement
    val count = document.getElementById("dock-count") as? HTMLElement
    val file = document.getElementById("dock-file") as? HTMLElement
    val bar = document.getElementById("dock-bar") as? HTMLElement
    val scanned = document.getElementById("dock-chip-scanned") as? HTMLElement
    val link = document.getElementById("dock-activity-link") as? HTMLElement
    val chipHost = document.getElementById("dock-feature-chips") as? HTMLElement
    val chipsHtml = chips.joinToString("") { f ->
        """<a href="#/activity?feature=${f.id.esc()}" class="chip" style="font-size:.68rem" data-feature="${f.id.esc()}"><span class="dot ok"></span> ${f.name.esc()}</a>"""
    }
    if (chipsHtml != dockChipsHtml) { dockChipsHtml = chipsHtml; chipHost?.innerHTML = chipsHtml }
    if (primary == null) {
        // Nothing named: today's dock. A change from a feature's line goes back to the scan's.
        if (dockShown != null) {
            dockShown = null
            title?.textContent = "Scanning"
            file?.textContent = ""
            bar?.setAttribute("style", "width:0%")
            scanned?.style?.display = ""
            link?.removeAttribute("data-feature")
            link?.textContent = "open console ↗"
            updateDockCount()
            if (!dockScanLive && dockScanned == 0) hideDock()
        }
        return
    }
    if (dockShown != primary.id) {
        dockShown = primary.id
        file?.textContent = ""
        bar?.setAttribute("style", "width:0%")
    }
    title?.textContent = primary.name
    link?.setAttribute("data-feature", primary.id)
    link?.textContent = "open ↗"
    if (primary.id == ProcessingFeatureIdFind) {
        scanned?.style?.display = ""
        updateDockCount()
    } else {
        scanned?.style?.display = "none"
        val step = dockStep
        if (pick.inScan && step != null && step.total > 0) {
            count?.textContent = "${step.current}/${step.total}"
            file?.textContent = step.item
            bar?.setAttribute("style", "width:${(step.current * 100 / step.total).coerceIn(0, 100)}%")
        } else if (pick.inScan) {
            // FR-10.1: the part has not reported yet (the first seconds, or a page opened mid-run). The run card's own line for it says where it is, so the dock is never a bare bar.
            count?.textContent = ""
            file?.textContent = pick.scanLine?.text?.takeIf { it.isNotBlank() } ?: primary.runningLabel ?: primary.line
            bar?.setAttribute("style", "width:${primary.pct ?: 0}%")
        } else {
            // A feature reading queued work: what is waiting, the item being read and its own bar, all as the server worded them.
            count?.textContent = if (primary.waiting > 0) "${primary.waitingText} waiting" else ""
            file?.textContent = primary.runningLabel ?: primary.line
            bar?.setAttribute("style", "width:${primary.pct ?: 0}%")
        }
    }
    val onActivity = window.location.hash.removePrefix("#").startsWith("/activity")
    if (!onActivity) dock.style.display = ""
}

private fun showDock() {
    // Don't show dock on the Activity page
    val currentRoute = window.location.hash.removePrefix("#")
    if (currentRoute.startsWith("/activity")) return
    (document.getElementById("ambient-dock") as? HTMLElement)?.style?.display = ""
}

private fun hideDock() {
    (document.getElementById("ambient-dock") as? HTMLElement)?.style?.display = "none"
}

private fun updateDockCount() {
    (document.getElementById("dock-count") as? HTMLElement)?.textContent =
        if (dockTotal > 0) "$dockScanned/$dockTotal" else "$dockScanned"
    (document.getElementById("dock-chip-scanned") as? HTMLElement)?.innerHTML =
        """<span class="dot ok"></span> $dockScanned"""
}

/** Reads the held overview once; the sidebar count and, if the Dashboard is open, its list take that one answer. */
private suspend fun refreshDashboardFromServer() {
    val d = dev.jellystructure.api.DashboardApi.get() ?: return
    if (!d.built) return
    updateSidebarStatus(d.headline.rows)
    dashboardPushed(d, MainScope())
}

private fun updateSidebarStatus(triageCount: Int) {
    (document.getElementById("status-triage") as? HTMLElement)?.apply {
        innerHTML = """<span class="dot ${if (triageCount > 0) "warn" else "ok"}"></span> ${if (triageCount > 0) "$triageCount could be fixed" else "nothing to fix"}"""
    }
}

/**
 * An href matches the current route when their paths agree; if the href also carries a `tab=`
 * query param (the three Ravilo-editor tabs all share the `/ravilo` path), the current route's
 * `tab` must match too — plain hrefs (no query) match on path alone regardless of any query the
 * current route happens to carry (e.g. `/library?filter=…` still highlights Library).
 */
private fun hrefMatchesRoute(href: String, currentRoute: String): Boolean {
    val hrefPath = href.substringBefore('?')
    val curPath = currentRoute.substringBefore('?')
    if (hrefPath != curPath) return false
    val hrefTab = href.substringAfter('?', "").split('&').firstOrNull { it.startsWith("tab=") } ?: return true
    val curTab = currentRoute.substringAfter('?', "").split('&').firstOrNull { it.startsWith("tab=") }
    return hrefTab == curTab
}

fun updateActiveNav(currentRoute: String) {
    val links = document.querySelectorAll(".app-side a.nav")
    for (i in 0 until links.length) {
        val a = links.item(i) as? HTMLElement ?: continue
        val href = a.getAttribute("href")?.removePrefix("#") ?: continue
        a.className = if (hrefMatchesRoute(href, currentRoute)) "nav active" else "nav"
    }
    // Hide scan dock on Activity page, restore it elsewhere if scan is running
    val dock = document.getElementById("ambient-dock") as? HTMLElement ?: return
    if (currentRoute.startsWith("/activity")) {
        dock.style.display = "none"
    } else {
        if (dock.style.display == "none" && (dockScanned > 0 || dockShown != null)) dock.style.display = ""
        seedDock()   // leaving Activity: the dock has not read what is running yet
    }
}

private fun resolveTheme(pref: String): String = when (pref) {
    "system" -> if (prefersDark()) "dark" else "light"
    else -> pref
}

private const val NAV_CHEVRON = """<svg class="grp-chev" width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M6 9l6 6 6-6"/></svg>"""

private fun navGroupCollapsed(label: String): Boolean =
    window.localStorage.getItem("js-nav-collapsed:$label") == "1"

private fun navLinkHtml(entry: NavLink): String {
    val countHtml = when {
        entry.href == "/triage" -> """<span class="count" id="triage-count-badge"></span>"""
        // DEB-1500 (FR-2) — the open tickets, from the support summary; hidden at 0 and while the lane is closed.
        entry.href == "/ai" -> """<span class="count" id="ai-count-badge" style="display:none"></span>"""
        // DEB-5909 (FR-10) — the Requested Samsung TV rows, read when the shell mounts and set by every `samsung_tv_requests` event; hidden at 0.
        entry.href == "/samsung-tv-requests" -> """<span class="count" id="samsung-count-badge" style="display:none"></span>"""
        entry.count != null -> """<span class="count">${entry.count}</span>"""
        else -> ""
    }
    val hide = if (entry.hidden) """ id="nav-${entry.icon}" style="display:none"""" else ""
    return """<a class="nav" href="#${entry.href}"$hide><span class="l"><span class="ico">${ICONS[entry.icon] ?: entry.icon}</span>${entry.label}</span>$countHtml</a>"""
}

/** Renders [NAV], wrapping each [NavGroup]'s following links in a collapsible `.nav-group` (Phase 148). */
private fun navHtml(): String {
    val pre = StringBuilder()
    val groups = StringBuilder()
    var groupLabel: String? = null
    var groupItems = StringBuilder()
    fun flushGroup() {
        val label = groupLabel ?: return
        val collapsedCls = if (navGroupCollapsed(label)) " collapsed" else ""
        groups.append(
            """<div class="nav-group$collapsedCls" data-group="$label"><button type="button" class="group-label group-toggle" data-group="$label">$label$NAV_CHEVRON</button><div class="nav-group-items">$groupItems</div></div>""",
        )
        groupItems = StringBuilder()
    }
    for (entry in navEntries()) {
        when (entry) {
            is NavGroup -> { flushGroup(); groupLabel = entry.label }
            is NavLink -> {
                val html = navLinkHtml(entry)
                if (groupLabel == null) pre.append(html) else groupItems.append(html)
            }
        }
    }
    flushGroup()
    return pre.toString() + groups.toString()
}

private fun shellHtml(user: UserProfile, savedPref: String = "system"): String {
    val navHtml = navHtml()
    return """
        <div class="nav-backdrop" id="nav-backdrop"></div>
        <div class="shell">
          <aside class="app-side">
            <div class="logo">${brandMarkSvg("jsg-side", "class=\"brand-mark\"")} Jellystructure</div>
            <button class="cmdk-pill" id="cmd-search-pill"><span>⌕ Search…</span><span class="kbd">⌘K</span></button>
            $navHtml
            <div class="grow"></div>
            <div class="status">
              <div class="row" id="status-jf"><span class="dot ok"></span> Jellyfin…</div>
              <div class="row" id="status-tmdb" style="margin-top:2px"><span class="dot ok"></span> TMDB…</div>
              <div class="row" id="status-triage" style="margin-top:2px"><span class="dot ok"></span> — to triage</div>
              <div class="row" style="margin-top:6px">
                <span class="dot ok"></span> ${user.name}
              </div>
              <div class="row" style="margin-top:3px">
                <a id="logout-btn" href="#">Sign out</a>
              </div>
            </div>
            <div style="padding:8px 0 4px">
              <div class="seg" id="theme-picker" style="width:100%;font-size:.75rem;">
                <span class="${"on".takeIf { savedPref == "light" } ?: ""}" data-theme-opt="light">Light</span>
                <span class="${"on".takeIf { savedPref == "dark" } ?: ""}" data-theme-opt="dark">Dark</span>
                <span class="${"on".takeIf { savedPref == "system" || (savedPref != "light" && savedPref != "dark") } ?: ""}" data-theme-opt="system">System</span>
              </div>
            </div>
          </aside>
          <div class="app-main-col">
            <header class="app-topbar">
              <button class="burger" id="nav-burger" aria-label="Open navigation">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><line x1="3" y1="6" x2="21" y2="6"/><line x1="3" y1="12" x2="21" y2="12"/><line x1="3" y1="18" x2="21" y2="18"/></svg>
              </button>
              <div class="tb-logo">${brandMarkSvg("jsg-tb", "class=\"brand-mark\"")} Jellystructure</div>
            </header>
            <main class="app-main2 wide" id="page-content"></main>
          </div>
        </div>
    """.trimIndent()
}
