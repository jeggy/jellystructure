package dev.jellystructure.ui

import dev.jellystructure.ravilo.i18n.SUPPORTED_LANGUAGES
import dev.jellystructure.api.BatchCountRequest
import dev.jellystructure.api.JellyfinUser
import dev.jellystructure.api.AdminConfigResponse
import dev.jellystructure.api.RaviloApi
import dev.jellystructure.Router
import dev.jellystructure.historyPushState
import dev.jellystructure.historyReplaceState
import dev.jellystructure.scrollIntoViewSmooth
import dev.jellystructure.shared.tv.ChannelButtonPadding
import dev.jellystructure.shared.tv.RaviloThemes
import dev.jellystructure.shared.tv.STILL_WATCHING_MAX
import dev.jellystructure.shared.tv.ChannelButtonSpec
import dev.jellystructure.shared.tv.ChannelConfig
import dev.jellystructure.shared.tv.ChannelLayout
import dev.jellystructure.shared.tv.TimelineDefaults
import dev.jellystructure.shared.tv.TimelineGroup
import dev.jellystructure.shared.tv.TimelineOrder
import dev.jellystructure.shared.tv.CHANNEL_ORDER_CONTINUE
import dev.jellystructure.shared.tv.CHANNEL_ORDER_NEWLY
import dev.jellystructure.shared.tv.ChannelRowsConfig
import dev.jellystructure.shared.tv.NewlyHideTags
import dev.jellystructure.shared.tv.resolvedOrder
import dev.jellystructure.shared.tv.ChannelSystemRows
import dev.jellystructure.shared.tv.ChannelStyle
import dev.jellystructure.shared.tv.PageHeroConfig
import dev.jellystructure.shared.tv.PickerOption
import dev.jellystructure.shared.tv.SeerrFeed
import dev.jellystructure.shared.tv.SeerrFeedKind
import dev.jellystructure.shared.tv.SeerrDiscoverEndpoint
import dev.jellystructure.shared.tv.Condition
import dev.jellystructure.shared.tv.ConditionGroup
import dev.jellystructure.shared.tv.MatchMode
import dev.jellystructure.shared.tv.QueryJoin
import dev.jellystructure.shared.tv.QueryNode
import dev.jellystructure.shared.tv.effectiveQuery
import dev.jellystructure.shared.tv.isLive
import dev.jellystructure.shared.tv.HeroConfig
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.PortraitConfig
import dev.jellystructure.shared.tv.ResolvedBehaviour
import dev.jellystructure.shared.tv.RowConfig
import dev.jellystructure.shared.tv.RowKind
import dev.jellystructure.shared.tv.Skin
import dev.jellystructure.shared.tv.SkipMode
import dev.jellystructure.shared.tv.TileShape
import dev.jellystructure.shared.tv.UI_SCALE_PCT_OPTIONS
import dev.jellystructure.shared.tv.UiDensity
import dev.jellystructure.shared.tv.snapUiScalePct
import dev.jellystructure.shared.tv.ViewerSettingsRequest
import kotlin.js.JsString
import kotlinx.browser.document
import kotlinx.browser.window
import dev.jellystructure.api.MediaApi
import dev.jellystructure.api.ConfigApi
import org.w3c.files.File
import org.w3c.files.FileReader
import dev.jellystructure.model.MediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue
import kotlin.random.Random
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLSelectElement

// The editor binds directly to the shared `RaviloConfig` (Constitution Invariant 2): the bytes this
// screen PUTs are the same bytes the TV reads via `GET /api/tv/config`.

private const val GLOBAL_SCOPE = "__global__"

private var currentUserId: String = GLOBAL_SCOPE   // R51: default to global scope
private var currentScopeIsGlobal: Boolean = true
private var currentHasOverride: Boolean = false
private var currentConfig: RaviloConfig = RaviloConfig()
private var rcScope: CoroutineScope? = null
private var rcContainerRef: Element? = null
private var popstateWired = false
// Phase 137 — the Seerr discover-endpoint catalogue the "+ Add row" popover offers, grouped exactly
// like the mock: Movies / TV / Mixed. `needsParam` gates the inline param prompt (genre/studio/network
// id, or an ISO-639-1 language code) shown when the operator picks a parameterised entry.
// `needsParam` lives on the shared SeerrDiscoverEndpoint enum itself (single source of truth with
// RaviloConfigService.validate() on the backend) — this metadata only adds the UI-facing label/group.
private data class SeerrEndpointMeta(
    val endpoint: SeerrDiscoverEndpoint,
    val kind: SeerrFeedKind,
    val group: String,
    val label: String,
    val paramLabel: String = "",
)
private val SEERR_ENDPOINTS = listOf(
    SeerrEndpointMeta(SeerrDiscoverEndpoint.MOVIES_POPULAR, SeerrFeedKind.MOVIE, "Movies", "Discover (popular)"),
    SeerrEndpointMeta(SeerrDiscoverEndpoint.MOVIES_GENRE, SeerrFeedKind.MOVIE, "Movies", "By genre", "Genre id"),
    SeerrEndpointMeta(SeerrDiscoverEndpoint.MOVIES_LANGUAGE, SeerrFeedKind.MOVIE, "Movies", "By original language", "ISO-639-1 code, e.g. da"),
    SeerrEndpointMeta(SeerrDiscoverEndpoint.MOVIES_STUDIO, SeerrFeedKind.MOVIE, "Movies", "By studio", "Studio id"),
    SeerrEndpointMeta(SeerrDiscoverEndpoint.MOVIES_UPCOMING, SeerrFeedKind.MOVIE, "Movies", "Upcoming"),
    SeerrEndpointMeta(SeerrDiscoverEndpoint.TV_POPULAR, SeerrFeedKind.TV, "TV", "Discover (popular)"),
    SeerrEndpointMeta(SeerrDiscoverEndpoint.TV_GENRE, SeerrFeedKind.TV, "TV", "By genre", "Genre id"),
    SeerrEndpointMeta(SeerrDiscoverEndpoint.TV_LANGUAGE, SeerrFeedKind.TV, "TV", "By original language", "ISO-639-1 code, e.g. da"),
    SeerrEndpointMeta(SeerrDiscoverEndpoint.TV_NETWORK, SeerrFeedKind.TV, "TV", "By network", "Network id"),
    SeerrEndpointMeta(SeerrDiscoverEndpoint.TV_UPCOMING, SeerrFeedKind.TV, "TV", "Upcoming"),
    SeerrEndpointMeta(SeerrDiscoverEndpoint.TRENDING, SeerrFeedKind.MIXED, "Mixed", "Trending"),
)
/** Phase 274 — the catalogue's *Suggested for you*: not an endpoint (see the change handler). */
private const val SUGGESTED_FEED = "SUGGESTED"
private fun seerrEndpointMeta(endpoint: SeerrDiscoverEndpoint): SeerrEndpointMeta =
    SEERR_ENDPOINTS.first { it.endpoint == endpoint }
private fun seerrKindBadge(kind: SeerrFeedKind): String = when (kind) {
    SeerrFeedKind.MOVIE -> "MOV"; SeerrFeedKind.TV -> "TV"; SeerrFeedKind.MIXED -> "MIX"
}

private var users: List<JellyfinUser> = emptyList()
private var facets: Map<String, List<String>> = emptyMap() // "NETWORK"/"STUDIO"/"GENRE"/"TAG" -> values
// Phase 139 — request-language catalog (id to label), for the per-user "Default request language"
// field below. Loaded once at mount (admin-managed, not per-user) from the same /api/config the
// Settings page's Request-languages card edits. Empty = feature not configured — the field is hidden.
private var requestLanguageOptions: List<Pair<String, String>> = emptyList()
// Phase 147/148 §F — whether Live TV is enabled (fetched once at mount); gates the Layout tab's
// "Live TV on Home" placement section entirely (nav item + section div + collectConfig field).
private var liveTvHomeAvailable: Boolean = false
// Client-side scope config cache: avoids a server round-trip when switching between scopes the user
// has already visited. Invalidated immediately before each successful Save.
private val scopeConfigCache = HashMap<String, AdminConfigResponse>()

private val AUTO_ADVANCE_OPTIONS = listOf(0 to "Off", 4 to "4 s", 6 to "6 s", 7 to "7 s", 8 to "8 s", 10 to "10 s")
private val BRAND_COLOR_PRESETS = listOf(
    "HBO"         to "linear-gradient(135deg,#3b2a78,#15102e)",
    "Netflix"     to "linear-gradient(135deg,#e50914,#831010)",
    "Disney+"     to "linear-gradient(135deg,#003399,#001a66)",
    "Apple TV+"   to "linear-gradient(135deg,#1c1c1e,#000000)",
    "TV 2"        to "linear-gradient(135deg,#e3122b,#7d0a1a)",
    "DR"          to "linear-gradient(135deg,#1455d8,#0a2766)",
    "Teal"        to "linear-gradient(135deg,#0a93a6,#063d47)",
    "Amber"       to "linear-gradient(135deg,#f5a623,#8a620d)",
    "Forest"      to "linear-gradient(135deg,#1a7a3e,#0d3d1e)",
    "Dark"        to "linear-gradient(135deg,#1a1a2e,#0a0a14)",
)

private fun genId(prefix: String) = "$prefix-${Random.nextInt(100_000, 999_999)}"

// Seed the popup's condition tree from a legacy single-typed channel so editing preserves its filter.
private fun legacyToQuery(c: ChannelConfig): ConditionGroup {
    val (kind, value) = c.kindAndValue()
    if (value.isBlank()) return ConditionGroup()
    return ConditionGroup(QueryJoin.AND, children = listOf(ConditionGroup(QueryJoin.OR, children = listOf(Condition(kind.lowercase(), "is_any_of", listOf(value))))))
}

/** The tree to seed the editor with: the migrated query/conditions when live, else the pre-R32 typed
 *  single filter (mirrors HomeFeedService.matchesChannel's query -> conditions -> typed-filter chain). */
private fun ChannelConfig.editorQuery(): ConditionGroup = effectiveQuery().let { if (it.isLive()) it else legacyToQuery(this) }

// Phase 148 — Layout/Requests/Preferences are separate sidebar links to this same page (`?tab=`), so
// switching between them is a real hash navigation that re-invokes this function. Once loaded once in
// this session, later calls skip the reload — otherwise every tab click would refetch users/config and
// reset the scope switcher back to Global, defeating "one shared editor" (spec §B1).
private var raviloLoaded = false

fun renderRaviloConfig(container: Element, scope: CoroutineScope) {
    rcScope = scope
    rcContainerRef = container
    if (raviloLoaded) {
        handleRaviloRoute(container, scope)
        return
    }
    container.innerHTML = buildLoadingShell()
    scope.launch {
        users = runCatching { RaviloApi.getUsers() }.getOrDefault(emptyList())
        if (users.isEmpty()) {
            container.innerHTML = buildErrorShell("Could not load Jellyfin users — check your connection in Settings.")
            return@launch
        }
        facets = loadFacets()
        wbLoadJellyfinCollectionNames()   // DEB-7144 (FR-6): the row list names a Jellyfin collection, never shows its id
        requestLanguageOptions = runCatching { ConfigApi.get()?.config?.requestLanguage?.intents?.map { it.id to it.label } }.getOrNull().orEmpty()
        // Phase 147/148 §F — the "Live TV on Home" placement section only renders once Live TV is
        // enabled on the Live TV page; that page owns connection + lineup, this one owns placement.
        liveTvHomeAvailable = runCatching { dev.jellystructure.api.LiveTvApi.overview()?.enabled }.getOrNull() ?: false
        // R51: always start in global scope
        currentUserId = GLOBAL_SCOPE; currentScopeIsGlobal = true; currentHasOverride = false
        val resp = runCatching { RaviloApi.getConfigWithMeta(scope = "global") }.getOrNull()
        currentConfig = resp?.config ?: RaviloConfig()
        raviloLoaded = true
        if (!popstateWired) {
            popstateWired = true
            window.addEventListener("popstate") { _ ->
                // Bug fix: assigning `location.hash` fires BOTH hashchange and popstate in Chrome/
                // Firefox, and this listener is never removed once installed. Without this guard, ANY
                // later sidebar navigation away from Ravilo (Settings, Metadata, Live TV, Users &
                // devices, anywhere) would hashchange to the right page correctly, then have this stale
                // popstate handler immediately fire too — see no `?tab=` on the new route, canonicalize
                // back to "/ravilo?tab=layout", and re-render Ravilo on top of it, silently undoing the
                // click. Scope this to only the cases it's actually for: the channel-editor sub-page's
                // Back button (pushState-based, genuinely needs popstate) landing back on "/ravilo".
                if (Router.currentPath() != "/ravilo") return@addEventListener
                val c = rcContainerRef ?: return@addEventListener
                val s = rcScope ?: return@addEventListener
                handleRaviloRoute(c, s)
            }
        }
        handleRaviloRoute(container, scope)
    }
}

// Phase 148 — the three sidebar Ravilo tabs (Layout · Requests · Preferences) all share this one
// editor + scope switcher via `?tab=`; "Live TV" and "Users & devices" are separate pages entirely.
private val RAVILO_TABS = listOf("layout", "requests", "preferences")

private fun handleRaviloRoute(container: Element, scope: CoroutineScope) {
    val channelId = Router.currentQuery()["channel"]
    if (!channelId.isNullOrBlank()) {
        val idx = currentConfig.channels.indexOfFirst { it.id == channelId }
        if (idx >= 0) {
            openChannelEditorPage(container, scope, idx, currentConfig.channels[idx])
            return
        }
    }
    if (Router.currentQuery()["tab"] !in RAVILO_TABS) {
        // Canonicalize the bare "/ravilo" (no explicit tab) so the URL — and the sidebar's
        // query-aware active-nav match — always carries one, without adding a history entry.
        Router.navigate("/ravilo", mapOf("tab" to "layout"), replace = true)
        updateActiveNav(Router.current())
    }
    renderFull(container, scope)
}

private suspend fun loadFacets(): Map<String, List<String>> = runCatching {
    // /api/media/meta-facets returns all four in one call (one SQLite pass).
    val f = MediaApi.metaFacets() ?: return@runCatching emptyMap()
    mapOf(
        "NETWORK" to f.networks.map { it.value },
        "STUDIO"  to f.studios.map { it.value },
        "GENRE"   to f.genres.map { it.value },
        "TAG"     to f.tags.map { it.value },
    )
}.getOrDefault(emptyMap())

private fun renderFull(container: Element, scope: CoroutineScope) {
    container.innerHTML = buildShell()
    wireShell(container, scope)
    renderSections(container, scope)
}

private fun buildLoadingShell() = """
    ${raviloPageBar("Ravilo · ${ravTabLabel()}", "app config")}
    <p class="page-sub" style="color:var(--ink-soft)">Loading…</p>
""".trimIndent()

private fun buildErrorShell(msg: String) = """
    ${raviloPageBar("Ravilo · ${ravTabLabel()}", "app config")}
    <div class="card" style="padding:24px;color:var(--bad)">$msg</div>
""".trimIndent()

private fun datalistsHtml(): String = buildString {
    facets.forEach { (kind, values) ->
        append("""<datalist id="facet-${kind.lowercase()}">""")
        values.forEach { append("""<option value="${it.htmlEsc()}">""") }
        append("</datalist>")
    }
}

/** Which `?tab=` this page is showing — defaults to "layout" (handleRaviloRoute canonicalizes the URL to match). */
private fun currentRavTab(): String = Router.currentQuery()["tab"]?.takeIf { it in RAVILO_TABS } ?: "layout"

private fun ravTabLabel(): String = when (currentRavTab()) { "requests" -> "Requests"; "preferences" -> "Preferences"; else -> "Layout" }

private fun ravSectionDivHtml(id: String, ownerTab: String, activeTab: String): String {
    val cls = if (ownerTab == activeTab) "rav-tab-section tab-show" else "rav-tab-section"
    return """<div id="$id" class="$cls" data-rtab="$ownerTab"></div>"""
}

private fun buildShell(): String {
    val tab = currentRavTab()
    val tabLabel = ravTabLabel()
    return """
    <style>
      /* Sticky section nav (anchored side menu) — mirrors wf.css .navitem, with button-chrome reset. */
      .rav-nav-item {
        display:block; width:100%; text-align:left; background:none; border:none; cursor:pointer;
        font-family:inherit; font-size:.9rem; font-weight:500; color:var(--ink-soft);
        padding:9px 11px; border-radius:var(--radius-s);
        transition:background .15s ease, color .15s ease;
      }
      .rav-nav-item:hover { background:var(--fill-3); color:var(--ink); }
      .rav-nav-item.active { background:var(--hi-soft); color:var(--acc-ink); font-weight:600; }
      /* Phase 148 — tab-gated sections: only the active `?tab`'s sections render. */
      .rav-tab-section[data-rtab] { display:none; }
      .rav-tab-section[data-rtab].tab-show { display:block; }
    </style>
    ${datalistsHtml()}
    ${raviloPageBar("Ravilo · $tabLabel", "app config", """<a href="#/ravilo-users" class="btn sm ghost" style="margin-right:8px">Users &amp; devices</a><span class="badge ok" id="rav-synced">saved · synced</span><button id="rav-save" class="btn primary">Save</button>""")}
    <p class="page-sub">
      Lay out the Ravilo home screen your viewers see on their TVs. Ravilo connects only to
      Jellystructure — browsing, search and this layout are served by us; media streams from Jellyfin.
    </p>
    <!-- R51 scope switcher -->
    <div class="note blue" style="margin-bottom:18px;display:flex;gap:12px;align-items:center;flex-wrap:wrap">
      <div style="display:flex;gap:6px;flex:none">
        <button id="rav-scope-global" class="btn sm${if (currentScopeIsGlobal) " primary" else " ghost"}">🌐 Global · all users</button>
        <button id="rav-scope-user"   class="btn sm${if (!currentScopeIsGlobal) " primary" else " ghost"}">👤 A specific user</button>
      </div>
      ${if (!currentScopeIsGlobal) {
          val selOpts = users.joinToString("") { u ->
              val sel = if (u.id == currentUserId) " selected" else ""
              """<option value="${u.id}"$sel>${u.displayName.htmlEsc()}</option>"""
          }
          """<select id="rav-user-pick" class="input input-fs85" style="width:auto;min-width:180px;">$selOpts</select>"""
      } else ""}
      <div class="tiny" id="rav-scope-hint" style="flex:1;color:var(--ink-soft)">
        ${if (currentScopeIsGlobal) "Default layout for all users. Any user without a custom layout sees this."
          else if (currentHasOverride) "Custom <b>layout</b> — overrides the global hero/collections/rows/Top 10 for this user only. <b>Global layout changes won't reach them</b> (their Behaviour &amp; preferences below are unaffected either way)."
          else "This user follows the global layout. Behaviour &amp; preferences below are independent and always editable."}
      </div>
      ${if (!currentScopeIsGlobal && currentHasOverride) """<button id="rav-remove-override" class="btn sm ghost" style="color:var(--bad)">Remove custom layout</button>""" else ""}
    </div>
    ${if (tab != "preferences" && !currentScopeIsGlobal && !currentHasOverride) """
    <div class="card" id="rav-lock-card" style="margin-bottom:18px;padding:18px 20px;display:flex;align-items:center;gap:14px;">
      <span style="font-size:1.4rem">🔒</span>
      <div class="col" style="flex:1">
        <b>${users.find { it.id == currentUserId }?.displayName?.htmlEsc() ?: currentUserId} uses the global layout</b>
        <div class="tiny muted">Create a custom layout to give them their own personalised hero, collections, rows &amp; Top 10 — a
          <b>Behaviour &amp; preferences</b> override doesn't need one, see below.</div>
      </div>
      <button id="rav-create-override" class="btn">Create custom layout</button>
    </div>
    """ else ""}
    <div id="rav-msg" style="display:none;margin-bottom:12px"></div>

    <div class="row" style="align-items:flex-start;gap:22px;flex-wrap:wrap">
      ${if (tab == "layout") """
      <nav style="width:150px;flex-shrink:0;position:sticky;top:88px">
        <div style="display:flex;flex-direction:column;gap:2px">
          <button data-rav-sect="sect-heroes"   class="rav-nav-item">Hero carousel</button>
          <button data-rav-sect="sect-channels" class="rav-nav-item">Collections</button>
          <button data-rav-sect="sect-rows"     class="rav-nav-item">Content rows</button>
          <button data-rav-sect="sect-portrait" class="rav-nav-item">Portrait screen</button>
        </div>
      </nav>
      """ else ""}
      <div class="col fill" style="min-width:280px" id="rav-sections">
        ${ravSectionDivHtml("sect-heroes", "layout", tab)}
        ${ravSectionDivHtml("sect-channels", "layout", tab)}
        ${ravSectionDivHtml("sect-rows", "layout", tab)}
        ${ravSectionDivHtml("sect-portrait", "layout", tab)}
        ${ravSectionDivHtml("sect-discover", "requests", tab)}
        ${ravSectionDivHtml("sect-behaviour", "preferences", tab)}
      </div>
      <div class="card" style="width:280px;flex:none;position:sticky;top:88px;padding:12px">
        <div class="row center" style="margin:2px 4px 10px"><h4 style="margin:0">Live preview</h4><span class="spacer"></span><span class="badge ok" style="font-size:.6rem">this user</span></div>
        <div id="rav-preview"></div>
        <div class="tiny muted" style="margin-top:8px;text-align:center">Reflects the current edits</div>
      </div>
    </div>
    """.trimIndent()
}

private fun reloadScopeIntoSections(container: Element, scope: CoroutineScope) {
    val cacheKey = if (currentScopeIsGlobal) "global" else currentUserId
    val cached = scopeConfigCache[cacheKey]
    if (cached != null) {
        currentConfig = cached.config
        currentHasOverride = cached.hasOverride
        renderFull(container, scope)
        return
    }
    (container.querySelector("#rav-sections") as? HTMLElement)?.innerHTML =
        """<p class="page-sub" style="color:var(--ink-soft);padding:24px 0">Loading…</p>"""
    scope.launch {
        val resp = runCatching {
            if (currentScopeIsGlobal) RaviloApi.getConfigWithMeta(scope = "global")
            else RaviloApi.getConfigWithMeta(userId = currentUserId)
        }.getOrNull()
        if (resp != null) scopeConfigCache[cacheKey] = resp
        currentConfig = resp?.config ?: RaviloConfig()
        currentHasOverride = resp?.hasOverride ?: false
        renderFull(container, scope)
    }
}

/**
 * DEB-1264 (FR-9), DEB-5003 (FR-8) — after a Save, a Continue Watching or Newly Added "Hide titles tagged" list is what the server stored
 * (entries trimmed, empties dropped, case-insensitive duplicates collapsed), read back for the scope just saved.
 * If the read fails the editor keeps what it sent; nothing else in [saved] is touched.
 */
private suspend fun withServerHideTags(saved: RaviloConfig): RaviloConfig {
    val echo = runCatching {
        if (currentScopeIsGlobal) RaviloApi.getConfigWithMeta(scope = "global") else RaviloApi.getConfigWithMeta(userId = currentUserId)
    }.getOrNull()?.config ?: return saved
    return saved.copy(
        rows = saved.rows.map { r -> echo.rows.firstOrNull { it.id == r.id }?.let { r.copy(hideTags = it.hideTags) } ?: r },
        channels = saved.channels.map { c ->
            val stored = echo.channels.firstOrNull { it.id == c.id }?.rows?.system
            val rows = c.rows
            // DEB-5003 (FR-8) — a Custom collection's Newly Added list is read back the same way as its Continue list.
            if (stored == null || rows == null) c
            else c.copy(rows = rows.copy(system = rows.system.copy(
                cont = rows.system.cont.copy(hideTags = stored.cont.hideTags),
                newly = rows.system.newly.copy(hideTags = stored.newly.hideTags, title = stored.newly.title),  // DEB-6513 (FR-6)
            )))
        },
    )
}

private fun wireShell(container: Element, scope: CoroutineScope) {
    // R51 scope switcher — global
    container.querySelector("#rav-scope-global")?.addEventListener("click") { _ ->
        if (currentScopeIsGlobal) return@addEventListener
        currentScopeIsGlobal = true; currentUserId = GLOBAL_SCOPE; currentHasOverride = false
        reloadScopeIntoSections(container, scope)
    }

    // R51 scope switcher — specific user
    container.querySelector("#rav-scope-user")?.addEventListener("click") { _ ->
        if (!currentScopeIsGlobal) return@addEventListener
        currentScopeIsGlobal = false
        val firstUser = users.firstOrNull()?.id ?: return@addEventListener
        if (currentUserId == GLOBAL_SCOPE) currentUserId = firstUser
        reloadScopeIntoSections(container, scope)
    }

    // User picker (only present when scope = specific user)
    container.querySelector("#rav-user-pick")?.addEventListener("change") { _ ->
        val sel = container.querySelector("#rav-user-pick") as? HTMLSelectElement ?: return@addEventListener
        currentUserId = sel.value; currentScopeIsGlobal = false
        reloadScopeIntoSections(container, scope)
    }

    // Create custom layout — copy global into user record
    container.querySelector("#rav-create-override")?.addEventListener("click") { _ ->
        val uId = currentUserId
        scope.launch {
            val global = runCatching { RaviloApi.getConfigWithMeta(scope = "global") }.getOrNull()?.config ?: RaviloConfig()
            runCatching { RaviloApi.putConfig(uId, global) }
            currentHasOverride = true
            renderFull(container, scope)
        }
    }

    // Remove custom layout
    container.querySelector("#rav-remove-override")?.addEventListener("click") { _ ->
        val uId = currentUserId
        scope.launch {
            val msg = container.querySelector("#rav-msg") as? HTMLElement ?: return@launch
            runCatching { RaviloApi.removeUserConfig(uId) }.fold(
                onSuccess = {
                    currentHasOverride = false
                    val resp = runCatching { RaviloApi.getConfigWithMeta(scope = "global") }.getOrNull()
                    currentConfig = resp?.config ?: RaviloConfig()
                    renderFull(container, scope)
                },
                onFailure = { showMsg(msg, "Failed: ${it.message}", ok = false) },
            )
        }
    }

    // R162: behaviour & preferences overlay (user scope) — a single delegated listener on the stable
    // #sect-behaviour element (its children are replaced on every renderBehaviour call, but the element
    // itself survives, so this attaches exactly once per full renderFull/wireShell pass). Every change
    // applies immediately via the dedicated /tv/admin/behaviour endpoint — independent of the big Save
    // button's layout-override lock, per FR-R162-1/0.
    val behSect = container.querySelector("#sect-behaviour")
    behSect?.addEventListener("click") { ev ->
        val t = ev.target as? HTMLElement ?: return@addEventListener
        val uid = currentUserId
        when {
            t.id == "beh-retry" -> { resolvedBehaviourUserId = null; renderBehaviour(container) }
            t.hasAttribute("data-beh-tile") -> {
                val shape = runCatching { TileShape.valueOf(t.getAttribute("data-beh-tile") ?: "") }.getOrNull() ?: return@addEventListener
                scope.launch {
                    resolvedBehaviour = runCatching { RaviloApi.setBehaviour(uid, ViewerSettingsRequest(tileShape = shape)) }.getOrNull()
                    if (uid == currentUserId) renderBehaviour(container)
                }
            }
            t.id.startsWith("beh-reset-") -> {
                val field = t.id.removePrefix("beh-reset-")
                scope.launch {
                    resolvedBehaviour = runCatching { RaviloApi.resetBehaviourField(uid, field) }.getOrNull()
                    if (uid == currentUserId) renderBehaviour(container)
                }
            }
        }
    }
    behSect?.addEventListener("change") { ev ->
        val t = ev.target
        val uid = currentUserId
        val req = when {
            t is HTMLSelectElement && t.id == "beh-u-lang" -> ViewerSettingsRequest(uiLanguage = t.value)
            t is HTMLSelectElement && t.id == "beh-u-reqlang" -> ViewerSettingsRequest(requestLanguage = t.value)
            t is HTMLSelectElement && t.id == "beh-u-skin" -> runCatching { Skin.valueOf(t.value) }.getOrNull()?.let { ViewerSettingsRequest(skin = it) }
            // R338 — the theme settings, per viewer
            t is HTMLSelectElement && t.id == "beh-u-theme" -> ViewerSettingsRequest(theme = t.value)
            t is HTMLInputElement && t.id == "beh-u-theme-follow" -> ViewerSettingsRequest(themeFollow = t.checked)
            t is HTMLSelectElement && t.id == "beh-u-theme-light" -> ViewerSettingsRequest(themeLight = t.value)
            t is HTMLSelectElement && t.id == "beh-u-theme-dark" -> ViewerSettingsRequest(themeDark = t.value)
            t is HTMLInputElement && t.id == "beh-u-progress" -> ViewerSettingsRequest(showContinueProgress = t.checked)
            t is HTMLInputElement && t.id == "beh-u-autoplay" -> ViewerSettingsRequest(autoplayNext = t.checked)
            t is HTMLSelectElement && t.id == "beh-u-skip-intro" -> runCatching { SkipMode.valueOf(t.value) }.getOrNull()?.let { ViewerSettingsRequest(skipIntro = it) }
            t is HTMLSelectElement && t.id == "beh-u-skip-credits" -> runCatching { SkipMode.valueOf(t.value) }.getOrNull()?.let { ViewerSettingsRequest(skipCredits = it) }
            t is HTMLInputElement && t.id == "beh-u-still-watching" -> t.value.toIntOrNull()?.let { ViewerSettingsRequest(stillWatchingEpisodes = it) }
            t is HTMLSelectElement && t.id == "beh-u-skip-secs" -> t.value.toIntOrNull()?.let { ViewerSettingsRequest(skipSecs = it) }
            else -> null
        } ?: return@addEventListener
        scope.launch {
            resolvedBehaviour = runCatching { RaviloApi.setBehaviour(uid, req) }.getOrNull()
            if (uid == currentUserId) renderBehaviour(container)
        }
    }

    // Save
    container.querySelector("#rav-save")?.addEventListener("click") { _ ->
        if (!currentScopeIsGlobal && !currentHasOverride) return@addEventListener  // lock state
        collectConfig(container)
        scope.launch {
            val msg = container.querySelector("#rav-msg") as? HTMLElement ?: return@launch
            runCatching {
                if (currentScopeIsGlobal) RaviloApi.putGlobalConfig(currentConfig)
                else RaviloApi.putConfig(currentUserId, currentConfig)
            }.fold(
                onSuccess = {
                    // Invalidate cache so the next scope switch re-fetches fresh data
                    scopeConfigCache.remove(if (currentScopeIsGlobal) "global" else currentUserId)
                    showMsg(msg, "Saved.", ok = true)
                    // DEB-1264 (FR-9) — the Continue rows' lists show what the server stored, not what was typed.
                    val echoed = withServerHideTags(currentConfig)
                    if (echoed != currentConfig) { currentConfig = echoed; renderRows(container) }
                },
                onFailure = { showMsg(msg, "Save failed: ${it.message}", ok = false) },
            )
        }
    }

    // Smooth-scroll nav
    container.querySelectorAll(".rav-nav-item").let { btns ->
        for (i in 0 until btns.length) {
            val btn = btns.item(i) as? HTMLElement ?: continue
            val sectId = btn.getAttribute("data-rav-sect") ?: continue
            btn.addEventListener("click") { _ ->
                for (j in 0 until btns.length) (btns.item(j) as? HTMLElement)?.classList?.remove("active")
                btn.classList.add("active")
                container.querySelector("#$sectId")?.let { scrollIntoViewSmooth(it) }
            }
        }
    }

    // Delegated listeners on the sections host: keep the live preview in sync with edits.
    val sections = container.querySelector("#rav-sections")
    sections?.addEventListener("input") { ev ->
        val t = ev.target
        if (t is HTMLInputElement && t.id == "hero-height") {
            val pct = t.value
            container.querySelector("#hero-height-val")?.textContent = "$pct%"
            // Targeted update: only move the hero bar in the schematic preview — no full rebuild
            val prevHero = container.querySelector("#rav-prev-hero") as? HTMLElement
            if (prevHero != null) {
                prevHero.style.height = "$pct%"
                collectConfig(container)
            } else {
                collectConfig(container); renderPreview(container)
            }
        }
    }
    sections?.addEventListener("change") { ev ->
        val t = ev.target
        if (t is HTMLSelectElement && t.hasAttribute("data-row-kind")) {
            val idx = t.getAttribute("data-row-kind")
            val title = container.querySelector("[data-row-title='$idx']") as? HTMLInputElement
            if (t.value == "GENRE") title?.setAttribute("list", "facet-genre") else title?.removeAttribute("list")
        }
        collectConfig(container); renderPreview(container)
    }
    sections?.addEventListener("click") { ev ->
        val t = ev.target as? HTMLElement ?: return@addEventListener
        if (!t.hasAttribute("data-tile-shape")) return@addEventListener
        val pill = container.querySelector("#beh-tile-pill") ?: return@addEventListener
        val btns = pill.querySelectorAll("button")
        for (k in 0 until btns.length) (btns.item(k) as? HTMLElement)?.classList?.remove("on")
        t.classList.add("on")
        collectConfig(container); renderPreview(container)
    }
    // R159 — portrait hero-height slider: live label + thumbnail (full renderPreview — the portrait
    // thumbnail is small and infrequent to drag, so the landscape slider's targeted-update optimization
    // isn't worth mirroring here).
    sections?.addEventListener("input") { ev ->
        val t = ev.target
        if (t is HTMLInputElement && t.id == "portrait-hero-height") {
            container.querySelector("#portrait-hero-height-val")?.textContent = "${t.value}%"
            collectConfig(container); renderPreview(container)
        }
        // R174 — grid-columns sliders: live number label, then collect into currentConfig.
        if (t is HTMLInputElement && t.id == "portrait-grid-cols") {
            container.querySelector("#portrait-grid-cols-val")?.textContent = t.value
            collectConfig(container)
        }
        if (t is HTMLInputElement && t.id == "beh-grid-cols") {
            container.querySelector("#beh-grid-cols-val")?.textContent = t.value
            collectConfig(container)
        }
        // FR-202-3/6 — live ms readout as the field is typed; no clamping in the UI itself (the server
        // resolves a negative/junk value to the 170 default on save — the client doesn't re-clamp).
        if (t is HTMLInputElement && t.id == "beh-fd-delay") {
            container.querySelector("#beh-fd-delay-val")?.textContent = "${t.value}ms"
            collectConfig(container)
        }
    }
    // FR-202-6 / R254 (FR-R254-6) — the line's row states "On · superseded on TVs" live the moment the row-opens switch flips,
    // without waiting for a full section re-render.
    sections?.addEventListener("change") { ev ->
        val t = ev.target
        if (t is HTMLInputElement && t.id == "beh-fd-rowopen") {
            val badge = container.querySelector("#beh-fd-line-superseded") as? HTMLElement
            if (badge != null) {
                badge.style.display = if (t.checked) "" else "none"
                if (t.checked) { badge.className = "tiny"; badge.setAttribute("style", "color:var(--acc-ink);font-weight:600") }
            }
        }
    }
    // R159 — the toggle enables/disables the slider and flips the live-preview thumbnail.
    sections?.addEventListener("change") { ev ->
        val t = ev.target
        if (t is HTMLInputElement && t.id == "portrait-enable") {
            (container.querySelector("#portrait-hero-height") as? HTMLInputElement)?.disabled = !t.checked
        }
    }
}

private fun renderSections(container: Element, scope: CoroutineScope) {
    renderHeroes(container)
    renderChannels(container)
    renderRows(container)
    renderDiscover(container)
    renderBehaviour(container)
    renderPortrait(container)
    renderPreview(container)
}

/** Capture current DOM edits, apply a structural change, then re-render the given section + preview. */
private fun structural(container: Element, mutate: () -> Unit, rerender: (Element) -> Unit) {
    collectConfig(container)
    mutate()
    rerender(container)
    renderPreview(container)
}

// ── Heroes ────────────────────────────────────────────────────────────────────

private fun heroGradient(id: String): String {
    val hue = id.fold(0) { acc, c -> acc * 31 + c.code }.absoluteValue % 360
    return "linear-gradient(145deg,hsl($hue 48% 36%),hsl(${(hue + 45) % 360} 52% 14%))"
}

/** Resolve display hints for any hero items that predate the display-hint fields. One-shot. */
private var heroHintsResolving = false
private fun resolveHeroDisplayHints(container: Element) {
    if (heroHintsResolving) return
    val toResolve = currentConfig.heroes.withIndex()
        .filter { (_, h) -> h.displayTitle == null && h.itemId.isNotBlank() }
    if (toResolve.isEmpty()) return
    val scope = rcScope ?: return
    heroHintsResolving = true
    scope.launch {
        try {
            // One parallel GET /api/media/{id} per hero item — typically 3–10 calls total vs
            // O(library/100) sequential pages that the previous paginated approach used.
            val fetched = toResolve.map { (idx, h) ->
                scope.async { idx to MediaApi.get(h.itemId) }
            }.awaitAll()
            val results = fetched.toMap()
            val updated = currentConfig.heroes.mapIndexed { i, h ->
                val item = results[i] ?: return@mapIndexed h
                val kindStr = if (item.kind.name == "TV_SHOW") "Series" else "Film"
                val meta = listOfNotNull(kindStr, item.network ?: item.studio, item.year?.toString()).joinToString(" · ")
                h.copy(displayTitle = item.title, displayMeta = meta, displayBackdrop = item.backdropPath)
            }
            if (updated != currentConfig.heroes) {
                currentConfig = currentConfig.copy(heroes = updated)
                renderHeroes(container)
            }
        } finally {
            heroHintsResolving = false
        }
    }
}

// DEB-7451 (FR-173-A3-1, -2) — a backdrop as a CSS layer over the item's gradient. With no TMDB path the layer is the
// item's own art via /api/tv/image; a 404 there leaves the gradient showing, exactly as before.
private fun backdropBackground(path: String?, id: String, gradient: String, tmdbPrefix: String, width: Int): String =
    if (id.isBlank() && path.isNullOrBlank()) gradient
    else "url('${artworkSrc(path, id, backdrop = true, tmdbPrefix = tmdbPrefix, width = width)}') center/cover,$gradient"

private fun backdropThumbStyle(path: String?, id: String, gradient: String): String =
    "background:" + backdropBackground(path, id, gradient, "https://image.tmdb.org/t/p/w300", 300)

private fun heroThumbStyle(h: HeroConfig, gradient: String): String =
    backdropThumbStyle(h.displayBackdrop, h.itemId, gradient)

private fun renderHeroes(container: Element) {
    val sect = container.querySelector("#sect-heroes") ?: return
    val rows = currentConfig.heroes.mapIndexed { i, h ->
        val title = h.displayTitle ?: h.itemId.take(24)
        val meta = h.displayMeta ?: ""
        val bg = heroGradient(h.itemId.ifBlank { "$i" })
        val thumbStyle = heroThumbStyle(h, bg)
        val badgeHtml = h.badge?.takeIf { it.isNotBlank() }?.let {
            """<span class="badge" style="font-size:.6rem;vertical-align:middle">${it.htmlEsc()}</span>"""
        } ?: ""
        val tagHtml = h.tagline?.takeIf { it.isNotBlank() }?.let {
            """<div class="tiny" style="color:var(--ink-soft);margin-top:1px;font-style:italic;overflow:hidden;text-overflow:ellipsis;white-space:nowrap">${it.htmlEsc()}</div>"""
        } ?: ""
        val toggleCls = if (h.enabled) " on" else ""
        val rowCls = if (h.enabled) "" else " off"
        val shortTitle = title.take(12) + if (title.length > 12) "…" else ""
        """
        <div class="cfg-row hero-row$rowCls" draggable="true" data-hero-i="$i">
          <span class="drag-handle" style="cursor:grab;user-select:none;flex-shrink:0">⠿</span>
          <div class="hero-thumb" style="$thumbStyle">
            <span class="t">${shortTitle.htmlEsc()}</span>
          </div>
          <div style="flex:1;min-width:0">
            <div class="nm hero-nm">${title.htmlEsc()} $badgeHtml</div>
            <div class="src">${meta.htmlEsc()}</div>
            $tagHtml
          </div>
          <div class="hero-ctl">
            <button class="btn sm ghost btn-ico hero-edit-btn" data-hero-edit="$i" title="Edit badge &amp; tagline" style="flex-shrink:0">✎</button>
            <span class="muted tiny" style="flex-shrink:0;font-size:.75rem">${if (h.enabled) "show" else "hidden"}</span>
            <span class="toggle$toggleCls" data-hero-tog="$i" style="cursor:pointer;flex-shrink:0"></span>
            <button class="btn sm ghost btn-ico" data-hero-del="$i" style="flex-shrink:0">✕</button>
          </div>
        </div>
        """.trimIndent()
    }.joinToString("\n")
    val autoOptions = AUTO_ADVANCE_OPTIONS.joinToString("") { (v, label) ->
        val sel = if (v == currentConfig.autoAdvanceSeconds) " selected" else ""
        """<option value="$v"$sel>$label</option>"""
    }
    val emptyHint = if (currentConfig.heroes.isEmpty())
        """<div class="tiny muted" style="padding:10px 2px">No hero items yet — click <b>+ Add hero item</b> to pin titles to the top banner.</div>"""
    else ""
    sect.innerHTML = """
        <div class="card" style="padding:18px 20px;margin-bottom:18px">
          <div class="row center" style="margin-bottom:8px">
            <div style="font-weight:600;font-size:1.02rem">Home hero carousel</div>
            <span class="badge info" style="margin-left:8px;flex-shrink:0">1–10 items</span>
            <span class="spacer"></span>
            <button id="hero-add" class="btn sm ghost">+ Add hero item</button>
          </div>
          <p style="font-size:.82rem;color:var(--ink-soft);margin:0 0 14px">
            The top banner on the Home page. Drag to reorder; the carousel auto-advances on the TV.
            Each collection can have its own hero too — set it in the collection's editor.
          </p>
          <div id="herolist" style="display:flex;flex-direction:column;gap:9px">
            $rows
            $emptyHint
          </div>
          <hr class="dash" style="margin:16px 0">
          <div class="row" style="gap:24px;flex-wrap:wrap;align-items:flex-end">
            <div style="flex:1;min-width:220px">
              <label style="display:block;font-size:.85rem;margin-bottom:4px">Hero height <span class="mono" id="hero-height-val">${currentConfig.heroHeightPct}%</span> of screen</label>
              <input type="range" id="hero-height" min="40" max="100" value="${currentConfig.heroHeightPct}" style="width:100%;accent-color:var(--acc,#7b6ef0)">
              <span style="font-size:.76rem;color:var(--ink-soft)">How much of the TV screen the banner fills (40–100%).</span>
            </div>
            <div style="width:180px">
              <label style="display:block;font-size:.85rem;margin-bottom:4px">Auto-advance</label>
              <select id="auto-advance" class="input input-fs85" style="width:100%;">$autoOptions</select>
            </div>
          </div>
          <div style="margin-top:14px">
            <label style="display:flex;align-items:center;gap:10px;font-size:.85rem"><b>Rotating picks</b>
              <input class="input input-fs84" type="number" min="0" max="5" id="hero-daily" value="${currentConfig.heroDaily}" style="width:64px"></label>
            <div class="tiny muted" style="margin-top:3px">Highly rated titles this viewer hasn't started, ${if (currentConfig.rotationDays == 7) "new every week" else "new every ${currentConfig.rotationDays} days"}, shown before your picks. 0 = none.</div>
          </div>
        </div>
    """.trimIndent()
    sect.querySelector("#hero-add")?.addEventListener("click") { _ -> openHeroAddPicker(container) }
    // Drag-and-drop reorder
    val heroList = sect.querySelector("#herolist") as? HTMLElement
    if (heroList != null) {
        var dragFromIdx = -1
        fun clearHeroDragHighlights() {
            val nl = heroList.querySelectorAll("[data-hero-i]")
            for (j in 0 until nl.length) {
                (nl.item(j) as? HTMLElement)?.classList?.remove("dragging", "drop-before", "drop-after")
            }
        }
        heroList.addEventListener("dragstart") { e ->
            val row = (e.target as? HTMLElement)?.closest("[data-hero-i]") as? HTMLElement ?: return@addEventListener
            dragFromIdx = row.getAttribute("data-hero-i")?.toIntOrNull() ?: -1
            row.classList.add("dragging")
        }
        heroList.addEventListener("dragend") { _ ->
            dragFromIdx = -1
            clearHeroDragHighlights()
        }
        heroList.addEventListener("dragover") { e ->
            e.preventDefault()
            val row = (e.target as? HTMLElement)?.closest("[data-hero-i]") as? HTMLElement ?: return@addEventListener
            val toIdx = row.getAttribute("data-hero-i")?.toIntOrNull() ?: return@addEventListener
            clearHeroDragHighlights()
            if (toIdx != dragFromIdx) row.classList.add(if (toIdx < dragFromIdx) "drop-before" else "drop-after")
        }
        heroList.addEventListener("drop") { e ->
            e.preventDefault()
            val row = (e.target as? HTMLElement)?.closest("[data-hero-i]") as? HTMLElement ?: return@addEventListener
            val toIdx = row.getAttribute("data-hero-i")?.toIntOrNull() ?: return@addEventListener
            val fromIdx = dragFromIdx
            dragFromIdx = -1
            if (fromIdx < 0 || fromIdx == toIdx) return@addEventListener
            val list = currentConfig.heroes.toMutableList()
            val item = list.removeAt(fromIdx)
            list.add(toIdx, item)
            currentConfig = currentConfig.copy(heroes = list)
            renderHeroes(container)
        }
    }
    sect.querySelector("#hero-height")?.addEventListener("input") { _ ->
        val v = (sect.querySelector("#hero-height") as? HTMLInputElement)?.value?.toIntOrNull() ?: return@addEventListener
        currentConfig = currentConfig.copy(heroHeightPct = v)
        (sect.querySelector("#hero-height-val") as? HTMLElement)?.textContent = "$v%"
    }
    // DEB-9684 (FR-13) — the number of rotating picks rides the unsaved layout like the hero height; the saved value is checked server-side (0–5).
    sect.querySelector("#hero-daily")?.addEventListener("input") { _ ->
        val box = sect.querySelector("#hero-daily") as? HTMLInputElement ?: return@addEventListener
        val typed = box.value.toIntOrNull() ?: return@addEventListener
        val v = typed.coerceIn(0, 5)
        // DEB-10360 — the box shows what will be saved: a 6 typed in reads 5, never 6 over a stored 5.
        if (v != typed) box.value = v.toString()
        currentConfig = currentConfig.copy(heroDaily = v)
    }
    sect.querySelector("#auto-advance")?.addEventListener("change") { _ ->
        val v = (sect.querySelector("#auto-advance") as? HTMLSelectElement)?.value?.toIntOrNull() ?: return@addEventListener
        currentConfig = currentConfig.copy(autoAdvanceSeconds = v)
    }
    for (i in currentConfig.heroes.indices) {
        sect.querySelector("[data-hero-del='$i']")?.addEventListener("click") { _ ->
            val list = currentConfig.heroes.toMutableList(); list.removeAt(i)
            currentConfig = currentConfig.copy(heroes = list)
            renderHeroes(container)
        }
        sect.querySelector("[data-hero-tog='$i']")?.addEventListener("click") { _ ->
            val list = currentConfig.heroes.toMutableList()
            list[i] = list[i].copy(enabled = !list[i].enabled)
            currentConfig = currentConfig.copy(heroes = list)
            renderHeroes(container)
        }
        sect.querySelector("[data-hero-edit='$i']")?.addEventListener("click") { _ ->
            openHeroEditModal(container, i)
        }
    }
    // The live preview's hero is the first enabled row of this list (FR-173-A3-4), so every redraw of the list —
    // a resolved title, a reorder, add, delete, toggle or edit — redraws the preview too. renderPreview reads
    // currentConfig only.
    renderPreview(container)
    // Backfill display hints for heroes configured before hint fields were added.
    resolveHeroDisplayHints(container)
}

private fun openHeroAddPicker(container: Element) {
    val scope = rcScope ?: return
    document.getElementById("hero-add-ov")?.remove()
    val overlay = document.createElement("div") as HTMLElement
    overlay.id = "hero-add-ov"
    overlay.setAttribute("style", "position:fixed;inset:0;background:#000b;display:flex;align-items:center;justify-content:center;z-index:1200;padding:20px")
    overlay.innerHTML = """
        <div style="background:var(--fill);color:var(--ink);border:1px solid var(--line);border-radius:16px;padding:20px;width:min(520px,100%);box-shadow:var(--shadow);display:flex;flex-direction:column;gap:0;max-height:90vh">
          <div style="font-weight:700;font-size:1.05rem;margin-bottom:12px">Add hero item</div>
          <input id="hero-pick-q" class="input" style="width:100%;margin-bottom:10px" placeholder="Search your library…" autocomplete="off">
          <div id="hero-pick-results" style="flex:1;overflow-y:auto;min-height:80px;max-height:260px;display:flex;flex-direction:column;gap:4px"></div>
          <div id="hero-pick-form" style="display:none;border-top:1px solid var(--line);margin-top:14px;padding-top:14px">
            <div class="tiny muted" style="margin-bottom:10px">Optional — add a badge or tagline for this hero:</div>
            <div class="row" style="gap:10px;flex-wrap:wrap;align-items:center">
              <select id="hero-pick-badge" class="input input-fs85" style="width:148px;">
                <option value="">No badge</option>
                <option>New Season</option><option>4K</option><option>Top 10</option><option>Premiere</option>
              </select>
              <input id="hero-pick-tag" class="input" style="flex:1;min-width:140px" placeholder="Tagline / kicker…">
              <label style="display:flex;gap:6px;align-items:center;font-size:.82rem;white-space:nowrap;flex-shrink:0"><input type="checkbox" id="hero-pick-logo" checked> Logo overlay</label>
            </div>
          </div>
          <div class="row" style="gap:8px;justify-content:flex-end;margin-top:14px;flex-shrink:0">
            <button id="hero-pick-cancel" class="btn sm ghost">Cancel</button>
            <button id="hero-pick-add" class="btn sm" disabled style="opacity:.45">Add to carousel</button>
          </div>
        </div>
    """.trimIndent()
    document.body?.appendChild(overlay)

    var selectedItem: MediaItem? = null
    val addBtn = overlay.querySelector("#hero-pick-add") as? HTMLElement
    val form = overlay.querySelector("#hero-pick-form") as? HTMLElement
    val resultsDiv = overlay.querySelector("#hero-pick-results") as? HTMLElement
    val qInput = overlay.querySelector("#hero-pick-q") as? HTMLInputElement

    fun showResults(items: List<MediaItem>) {
        val content = if (items.isEmpty())
            """<div class="tiny muted" style="padding:10px 2px">No results found.</div>"""
        else items.joinToString("") { item ->
            val bg = heroGradient(item.jellyfinId ?: item.id)
            val thumbStyle = backdropThumbStyle(item.backdropPath, item.jellyfinId ?: item.id, bg)
            val kindStr = if (item.kind.name == "TV_SHOW") "Series" else "Film"
            val metaParts = listOfNotNull(kindStr, item.network ?: item.studio, item.year?.toString())
            val meta = metaParts.joinToString(" · ")
            val pickId = item.jellyfinId ?: item.id
            val short = item.title.take(10) + if (item.title.length > 10) "…" else ""
            """<div data-pick-jid="${pickId.htmlEsc()}" class="cfg-row" style="padding:10px 12px;cursor:pointer;gap:10px;flex-shrink:0;transition:background .1s">
                 <div style="$thumbStyle;width:76px;height:44px;border-radius:6px;flex:none;position:relative;overflow:hidden">
                   <span style="position:absolute;left:5px;bottom:4px;font-weight:700;font-size:.62rem;color:#fff;text-shadow:0 1px 3px rgba(0,0,0,.8)">${short.htmlEsc()}</span>
                 </div>
                 <div style="flex:1;min-width:0">
                   <div class="nm" style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap">${item.title.htmlEsc()}</div>
                   <div class="src">${meta.htmlEsc()}</div>
                 </div>
               </div>"""
        }
        resultsDiv?.innerHTML = content
        val nodeList = resultsDiv?.querySelectorAll("[data-pick-jid]") ?: return
        for (j in 0 until nodeList.length) {
            val el = nodeList.item(j) as? HTMLElement ?: continue
            val pickId = el.getAttribute("data-pick-jid") ?: continue
            val item = items.firstOrNull { (it.jellyfinId ?: it.id) == pickId } ?: continue
            el.addEventListener("click") { _ ->
                // Clear previously selected highlight
                val all = resultsDiv?.querySelectorAll("[data-pick-jid]")
                val n = all?.length ?: 0
                for (k in 0 until n) (all?.item(k) as? HTMLElement)?.setAttribute("style", "padding:10px 12px;cursor:pointer;gap:10px;flex-shrink:0;transition:background .1s")
                el.setAttribute("style", "padding:10px 12px;cursor:pointer;gap:10px;flex-shrink:0;background:var(--hi-soft);border-color:var(--hi)")
                selectedItem = item
                addBtn?.removeAttribute("disabled")
                addBtn?.setAttribute("style", "")
                form?.style?.display = "block"
            }
        }
    }

    scope.launch {
        val recent = MediaApi.list(pageSize = 8)?.items ?: emptyList()
        showResults(recent)
    }
    var searchJob: Job? = null
    qInput?.addEventListener("input") { _ ->
        searchJob?.cancel()
        val q = qInput.value.trim()
        searchJob = scope.launch {
            delay(250)
            val results = if (q.length >= 2) MediaApi.list(search = q, pageSize = 8)?.items ?: emptyList()
                          else MediaApi.list(pageSize = 8)?.items ?: emptyList()
            showResults(results)
            selectedItem = null
            addBtn?.setAttribute("disabled", ""); addBtn?.setAttribute("style", "opacity:.45")
            form?.style?.display = "none"
        }
    }
    overlay.querySelector("#hero-pick-cancel")?.addEventListener("click") { _ -> overlay.remove() }
    addBtn?.addEventListener("click") { _ ->
        val item = selectedItem ?: return@addEventListener
        val badge = (overlay.querySelector("#hero-pick-badge") as? HTMLSelectElement)?.value?.ifEmpty { null }
        val tag = (overlay.querySelector("#hero-pick-tag") as? HTMLInputElement)?.value?.ifEmpty { null }
        val logo = (overlay.querySelector("#hero-pick-logo") as? HTMLInputElement)?.checked ?: true
        val itemId = item.jellyfinId ?: item.id
        val kindStr = if (item.kind.name == "TV_SHOW") "Series" else "Film"
        val meta = listOfNotNull(kindStr, item.network ?: item.studio, item.year?.toString()).joinToString(" · ")
        val newHero = HeroConfig(itemId = itemId, enabled = true, badge = badge, tagline = tag,
            clearlogoOverlay = logo, displayTitle = item.title, displayMeta = meta, displayBackdrop = item.backdropPath)
        val list = currentConfig.heroes.toMutableList()
        val existing = list.indexOfFirst { it.itemId == itemId }
        if (existing >= 0) list[existing] = newHero else list.add(newHero)
        currentConfig = currentConfig.copy(heroes = list)
        overlay.remove()
        renderHeroes(container)
    }
    qInput?.focus()
}

private fun openHeroEditModal(container: Element, idx: Int) {
    val h = currentConfig.heroes.getOrNull(idx) ?: return
    document.getElementById("hero-edit-ov")?.remove()
    val overlay = document.createElement("div") as HTMLElement
    overlay.id = "hero-edit-ov"
    overlay.setAttribute("style", "position:fixed;inset:0;background:#000b;display:flex;align-items:center;justify-content:center;z-index:1200;padding:20px")
    val badgeOpts = listOf("", "New Season", "4K", "Top 10", "Premiere").joinToString("") { v ->
        val sel = if ((h.badge ?: "") == v) " selected" else ""
        """<option value="$v"$sel>${if (v.isEmpty()) "No badge" else v.htmlEsc()}</option>"""
    }
    val logoChecked = if (h.clearlogoOverlay) " checked" else ""
    val title = h.displayTitle ?: h.itemId
    overlay.innerHTML = """
        <div style="background:var(--fill);color:var(--ink);border:1px solid var(--line);border-radius:16px;padding:20px;width:min(420px,100%);box-shadow:var(--shadow)">
          <div style="font-weight:700;margin-bottom:14px">Edit — ${title.htmlEsc()}</div>
          <div class="field"><label>Badge</label><select id="heo-badge" class="input">$badgeOpts</select></div>
          <div class="field"><label>Tagline / kicker</label><input id="heo-tag" class="input" placeholder="e.g. The saga concludes" value="${(h.tagline ?: "").htmlEsc()}"></div>
          <label style="display:flex;gap:7px;align-items:center;margin-bottom:16px;font-size:.85rem"><input type="checkbox" id="heo-logo"$logoChecked> Clearlogo overlay (text-title fallback)</label>
          <div class="row" style="gap:8px;justify-content:flex-end">
            <button id="heo-cancel" class="btn sm ghost">Cancel</button>
            <button id="heo-save" class="btn sm">Save</button>
          </div>
        </div>
    """.trimIndent()
    document.body?.appendChild(overlay)
    overlay.querySelector("#heo-cancel")?.addEventListener("click") { _ -> overlay.remove() }
    overlay.querySelector("#heo-save")?.addEventListener("click") { _ ->
        val badge = (overlay.querySelector("#heo-badge") as? HTMLSelectElement)?.value?.ifEmpty { null }
        val tag = (overlay.querySelector("#heo-tag") as? HTMLInputElement)?.value?.ifEmpty { null }
        val logo = (overlay.querySelector("#heo-logo") as? HTMLInputElement)?.checked ?: true
        val list = currentConfig.heroes.toMutableList()
        list[idx] = list[idx].copy(badge = badge, tagline = tag, clearlogoOverlay = logo)
        currentConfig = currentConfig.copy(heroes = list)
        overlay.remove()
        renderHeroes(container)
    }
}

// ── Channels ──────────────────────────────────────────────────────────────────

/** Derive the editor's "kind + value" pair from whichever typed filter is set on the shared config. */
private fun ChannelConfig.kindAndValue(): Pair<String, String> = when {
    filterNetwork != null -> "NETWORK" to filterNetwork!!
    filterStudio  != null -> "STUDIO"  to filterStudio!!
    filterGenre   != null -> "GENRE"   to filterGenre!!
    filterTag     != null -> "TAG"     to filterTag!!
    else                  -> "GENRE"   to ""
}

// R36/R66: the channel-button chip rendered on each config row + in the live preview.
// Scaled to a visible chip size while keeping the canonical 224:94 aspect ratio and 13/224 corner ratio.
private fun channelChipHtml(c: ChannelConfig): String {
    val chipW = 110; val chipH = (chipW / ChannelButtonSpec.ASPECT_RATIO).toInt()
    val chipR = (chipW * ChannelButtonSpec.CORNER_RATIO).toInt()
    val fill = channelFillCss(c.brandColor)
    val logoPad = c.paddingLogo?.let { p ->
        "padding:${p.top}px ${p.right}px ${p.bottom}px ${p.left}px;"
    } ?: ""
    val inner = if (c.style == ChannelStyle.LOGO && !c.logoUrl.isNullOrBlank()) {
        // R66: object-fit:contain matches the TV's ContentScale.Fit (no cropping)
        """<img src="${c.logoUrl!!.htmlEsc()}" alt="" style="width:100%;height:100%;object-fit:${ChannelButtonSpec.LOGO_FIT_CSS};$logoPad">"""
    } else {
        (if (c.style == ChannelStyle.LOGO) c.name.take(3).uppercase() else c.name.take(10).ifEmpty { "Ch" }).htmlEsc()
    }
    return """<div style="background:$fill;width:${chipW}px;height:${chipH}px;border-radius:${chipR}px;display:flex;align-items:center;justify-content:center;color:#fff;font-weight:700;font-size:.7rem;overflow:hidden;flex:none;position:relative">$inner</div>"""
}

/** Convert a channel brandColor (solid hex or linear-gradient) to a CSS background value, with the
 *  TV's forced-diagonal direction (R66: the TV ignores the authored angle; we match it). */
private fun channelFillCss(brandColor: String?): String {
    val t = brandColor?.trim()?.takeIf { it.isNotBlank() }
        ?: return "linear-gradient(135deg,#3b2a78,#15102e)"
    if (t.startsWith("linear-gradient", ignoreCase = true)) {
        // Extract colour stops (skip the angle/direction token); force diagonal 135deg to match TV.
        val inner = t.substringAfter('(').substringBeforeLast(')')
        val stops = inner.split(',').map { it.trim() }
            .filter { it.isNotEmpty() && !it.endsWith("deg") && !it.startsWith("to ") }
        if (stops.isNotEmpty()) return "linear-gradient(135deg,${stops.joinToString(",")})"
    }
    return t // solid hex passes through
}

private fun renderChannels(container: Element) {
    val sect = container.querySelector("#sect-channels") ?: return
    val rows = currentConfig.channels.mapIndexed { i, c ->
        val showChecked = if (c.enabled) " checked" else ""
        // Phase 140 — the tree's own parenthesised summary; falls back to the pre-R32 typed filter.
        val eq = c.effectiveQuery()
        val summary = if (eq.isLive()) {
            groupSummary(eq.toWbGroup(), top = true)
        } else {
            val (kind, value) = c.kindAndValue()
            if (value.isNotBlank()) "${kind.lowercase().replaceFirstChar { it.uppercase() }}: $value" else "No filter yet"
        }
        """
        <div class="cfg-row" draggable="true" data-ch-i="$i" style="display:flex;align-items:center;gap:9px;margin-bottom:8px;flex-wrap:wrap">
          <span class="drag-handle" style="cursor:grab;user-select:none;flex-shrink:0">⠿</span>
          <input type="hidden" data-ch-id="$i" value="${c.id.htmlEsc()}">
          ${channelChipHtml(c)}
          <input class="input" style="width:140px" placeholder="Name" value="${c.name.htmlEsc()}" data-ch-name="$i">
          <span class="badge ch-sum">${summary.htmlEsc()}</span>
          <span id="ch-count-$i" class="badge" style="white-space:nowrap;font-size:.75rem;color:var(--ink-soft)">…</span>
          ${if (c.rows?.mode == "custom") """<span class="badge" style="white-space:nowrap;background:var(--fill-2);font-size:.7rem">▤ custom rows</span>""" else ""}
          <span class="spacer" style="flex:1"></span>
          <button class="btn sm ghost" data-ch-edit="$i" title="Edit collection button + filter">✎ Edit</button>
          <label style="display:flex;align-items:center;gap:5px;font-size:.8rem;white-space:nowrap"><input type="checkbox" data-ch-enabled="$i"$showChecked> Show</label>
          <button class="btn sm ghost btn-ico" data-ch-del="$i">✕</button>
        </div>
        """.trimIndent()
    }.joinToString("")
    sect.innerHTML = """
        <div class="card" style="padding:18px 20px;margin-bottom:18px">
          <div style="font-weight:600;margin-bottom:10px">Collections</div>
          <p style="font-size:.82rem;color:var(--ink-soft);margin-bottom:14px">
            The logo row under the hero. <b>Click ✎ Edit on a collection</b> to set its filter, choose Logo or Text, pick or upload a brand logo, and set the brand fill (solid or gradient).
          </p>
          <div id="ch-list">$rows</div>
          <button id="ch-add" class="btn sm ghost" style="margin-top:6px">+ Add collection</button>
          <button id="ch-workbench" class="btn sm ghost" style="margin-top:6px">⚙ Build with workbench</button>
        </div>
    """.trimIndent()
    // R73/86: single batch-count call instead of N parallel API calls (one per channel).
    val scope = rcScope
    if (scope != null && currentConfig.channels.isNotEmpty()) {
        scope.launch {
            val requests = currentConfig.channels.mapIndexed { i, c -> BatchCountRequest(index = i, query = c.editorQuery()) }
            val results = MediaApi.batchCount(requests) ?: return@launch
            for (result in results) {
                val badge = sect.querySelector("#ch-count-${result.index}") as? HTMLElement ?: continue
                badge.innerHTML = "${result.total} items"
            }
        }
    }
    sect.querySelector("#ch-add")?.addEventListener("click") { _ ->
        structural(container, { currentConfig = currentConfig.copy(channels = currentConfig.channels + ChannelConfig(id = genId("ch"))) }, ::renderChannels)
    }
    sect.querySelector("#ch-workbench")?.addEventListener("click") { _ ->
        val scope = rcScope ?: return@addEventListener
        openWorkbench(scope, "New collection — condition workbench", viewer = currentUserId, applyLabel = "Create collection",
            onApply = { query, include ->
                val label = wbDefaultName(query) ?: "Collection"
                structural(container, {
                    currentConfig = currentConfig.copy(channels = currentConfig.channels +
                        ChannelConfig(id = genId("ch"), name = label, query = query, mediaKind = includeToMediaKind(include)))
                }, ::renderChannels)
            })
    }
    wireDragReorder(container, sect, "ch", "ch-list",
        get = { currentConfig.channels }, set = { currentConfig = currentConfig.copy(channels = it) }, ::renderChannels)
    for (i in currentConfig.channels.indices) {
        sect.querySelector("[data-ch-del='$i']")?.addEventListener("click") { _ ->
            structural(container, {
                val list = currentConfig.channels.toMutableList(); list.removeAt(i)
                currentConfig = currentConfig.copy(channels = list)
            }, ::renderChannels)
        }
        sect.querySelector("[data-ch-edit='$i']")?.addEventListener("click") { _ ->
            val scope = rcScope ?: return@addEventListener
            val c = currentConfig.channels.getOrNull(i) ?: return@addEventListener
            openChannelEditorPage(container, scope, i, c)
        }
    }
}

// ── Channel editor page (R53) ─────────────────────────────────────────────────

private fun openChannelEditorPage(container: Element, scope: CoroutineScope, idx: Int, c: ChannelConfig) {
    historyPushState("#/ravilo?channel=${c.id}")
    val styleChecked = { s: String -> if ((if (c.style == ChannelStyle.LOGO) "logo" else "text") == s) " checked" else "" }
    val pHero = c.pageHero
    val timelineLayout = c.layout == ChannelLayout.TIMELINE   // DEB-11097 (DEB-11072 FR-5)
    val tlDefaults = c.timeline
    val heroEnabled = pHero?.enabled == true
    val heroItemCount = pHero?.items?.size ?: 0
    val rowsCustom = c.rows?.mode == "custom"
    // R143: per-channel system rows (Continue Watching, Newly Added).
    val chSys = c.rows?.system ?: ChannelSystemRows()
    // R233 — retired `scope`; a system row is always scoped to this channel now, in both row-list modes.
    val contShow = chSys.cont.show
    val newlyShow = chSys.newly.show; val newlyMerge = chSys.newly.merge
    val rowsCustomItems = c.rows?.items ?: emptyList()
    // DEB-2850 (DEB-2848 FR-4) — a Custom collection's rows are ONE list, in the resolved order (FR-3): the two system
    // rows and every filter row, each with Home's grab handle. `pos` is the place in that list (the drag key); `i` is
    // the item's index in `rows.items`, which the delete/edit/title handlers below still key on.
    val grabHtml = """<span class="grab" style="cursor:grab;user-select:none;flex-shrink:0">&#x2807;</span>"""
    fun chItemRowHtml(i: Int, r: RowConfig, pos: Int): String {
        if (r.kind == RowKind.RECOMMENDED) {
            val name = r.title?.takeIf { it.isNotBlank() } ?: defaultRowTitle(r.kind)
            return """<div class="cfg-row cr-row" draggable="true" data-chrow-i="$pos" style="margin-bottom:6px">$grabHtml<span class="badge ok" style="flex:none;font-size:.65rem">for you</span><div class="cr-main"><input class="input input-fs84 cr-ttl" style="padding:3px 8px;height:auto" placeholder="Row title" value="${name.htmlEsc()}" data-row-ch-title="$i"><div class="src" style="margin-top:3px">${recommendedRowSource(r, "data-row-ch-limit=\"$i\"")} &middot; only this collection's titles</div></div><div class="cr-ctl"><button class="btn sm ghost btn-ico" data-row-ch-del="$i" style="color:var(--bad)">&#x2715;</button></div></div>"""
        }
        val eq = r.effectiveQuery()
        val condSrc = (if (eq.isLive()) groupSummary(eq.toWbGroup(), top = true) else "No filter — shows all media") +
            dev.jellystructure.shared.tv.RowOrder.summary(r, 3).takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty()   // DEB-2837 (FR-6.6)
        val name = r.title?.takeIf { it.isNotBlank() } ?: "Custom row"
        return """<div class="cfg-row cr-row" draggable="true" data-chrow-i="$pos" style="margin-bottom:6px">$grabHtml<div class="cr-main"><input class="input input-fs84 cr-ttl" style="padding:3px 8px;height:auto" placeholder="Row title" value="${name.htmlEsc()}" data-row-ch-title="$i"><div class="src" style="margin-top:3px">${condSrc.htmlEsc()}${franchiseCountSlot(r)}</div></div><div class="cr-ctl"><button class="btn sm ghost" data-row-ch-edit="$i" style="white-space:nowrap">Edit filter</button><button class="btn sm ghost btn-ico" data-row-ch-del="$i" style="color:var(--bad)">&#x2715;</button></div></div>"""
    }
    val chOrder = (c.rows ?: ChannelRowsConfig(mode = "custom")).resolvedOrder()
    val chRowsListHtml = chOrder.mapIndexed { pos, token ->
        val off = " off"
        when (token) {
            CHANNEL_ORDER_CONTINUE -> """<div class="cfg-row cr-row hascond${if (!contShow) off else ""}" draggable="true" data-chrow-i="$pos" style="margin-bottom:6px;${if (!contShow) "opacity:.5" else ""}">$grabHtml<span class="badge ok" style="flex:none;font-size:.65rem">system</span><div class="cr-main"><div class="nm">Continue Watching</div><div class="src">In-progress titles from this collection</div></div><div class="cr-ctl"><span class="toggle${if (contShow) " on" else ""}" data-systog="continue" style="cursor:pointer;flex:none"></span></div>${hideTagsMountHtml("collection-continue")}</div>"""
            CHANNEL_ORDER_NEWLY -> """<div class="cfg-row cr-row hascond${if (!newlyShow) off else ""}" draggable="true" data-chrow-i="$pos" style="margin-bottom:6px;${if (!newlyShow) "opacity:.5" else ""}">$grabHtml<span class="badge ok" style="flex:none;font-size:.65rem">system</span><div class="cr-main"><input class="input input-fs84 cr-ttl" style="padding:3px 8px;height:auto" placeholder="Newly Added" maxlength="60" value="${(chSys.newly.title ?: "").htmlEsc()}" data-sysnewly-title><div class="src" style="margin-top:3px">Newest titles in this collection${if (newlyMerge) " · combined" else " · Movies + Series"}</div></div><div class="cr-ctl"><span class="toggle${if (newlyShow) " on" else ""}" data-systog="newly" style="cursor:pointer;flex:none"></span></div>${hideTagsMountHtml("collection-newly")}<label class="cf-sysmerge" style="flex-basis:100%;display:flex;align-items:center;gap:8px;margin-top:8px;padding-top:8px;border-top:1px solid var(--line);font-size:.82rem;cursor:pointer"><span class="toggle${if (newlyMerge) " on" else ""}" data-sysmerge style="cursor:pointer;flex:none"></span>Merge movies &amp; series into one Newly Added row</label></div>"""
            else -> rowsCustomItems.indexOfFirst { it.id == token }.let { i -> if (i < 0) "" else chItemRowHtml(i, rowsCustomItems[i], pos) }
        }
    }.joinToString("")
    val padLogo = c.paddingLogo
    val padText = c.paddingText
    val previewBg = c.brandColor?.takeIf { it.isNotBlank() } ?: "linear-gradient(135deg,#3b2a78,#15102e)"
    val solidHex = c.brandColor?.let { Regex("#[0-9a-fA-F]{3,8}").find(it)?.value } ?: "#3b2a78"
    val swatchHtml = BRAND_COLOR_PRESETS.joinToString("") { (name, grad) ->
        val ring = if (c.brandColor == grad) "outline:2px solid var(--hi);outline-offset:2px;" else ""
        """<button title="${name.htmlEsc()}" data-color-preset="${grad.htmlEsc()}" style="width:26px;height:26px;border-radius:6px;border:none;cursor:pointer;background:$grad;box-shadow:inset 0 0 0 1px rgba(255,255,255,.14);$ring"></button>"""
    }

    container.innerHTML = """
        <div class="pagebar" style="margin-bottom:18px">
          <button id="ch-ed-back" class="btn sm ghost">‹ Back to layout</button>
          <h2 style="margin:0;flex:1;text-align:center">${c.name.ifBlank { "Collection" }.htmlEsc()}</h2>
          <button id="ch-ed-cancel" class="btn sm ghost">Cancel</button>
          <button id="ch-ed-save" class="btn primary">Save changes</button>
        </div>
        <div id="ch-ed-msg" style="display:none;margin-bottom:12px"></div>
        <div style="display:grid;grid-template-columns:1fr 1fr;gap:18px;flex-wrap:wrap">

          <!-- Left: Button + Filter -->
          <div>
            <div class="card" style="padding:18px 20px;margin-bottom:14px">
              <b>Collection button</b>
              <div style="margin-top:12px;display:flex;gap:10px;align-items:center;flex-wrap:wrap">
                <label><input type="radio" name="ch-ed-style" value="logo"${styleChecked("logo")}> Logo</label>
                <label><input type="radio" name="ch-ed-style" value="text"${styleChecked("text")}> Text</label>
              </div>
              <div style="margin-top:10px">
                <label class="tiny muted">Name</label>
                <input id="ch-ed-name" class="input" value="${c.name.htmlEsc()}" placeholder="Collection name" style="width:100%;margin-top:4px">
              </div>
              <div style="margin-top:10px" id="ch-logo-section">
                <label class="tiny muted">Logo (for Logo style)</label>
                ${(c.logoUrl ?: "").let { ls -> if (ls.isNotBlank()) """<div style="margin:6px 0 8px;height:44px;display:flex;align-items:center;justify-content:center;background:var(--fill-2);border-radius:8px;overflow:hidden;padding:4px"><img id="ch-logo-preview-img" src="${ls.htmlEsc()}" alt="" style="max-height:36px;max-width:140px;object-fit:contain"></div>""" else """<div id="ch-logo-preview-img" style="display:none"></div>""" }}
                <div style="display:flex;gap:6px;margin-top:6px;align-items:center">
                  <input id="ch-ed-logo" class="input input-fs8" style="flex:1;" value="${(c.logoUrl ?: "").htmlEsc()}" placeholder="https://… or upload below">
                  <button id="ch-logo-upload-btn" class="btn" title="Upload image file" style="flex:none;padding:0 10px;height:34px;font-size:.8rem">⬆ Upload</button>
                  <button id="ch-logo-make-btn" class="btn" title="Make a logo from text" style="flex:none;padding:0 10px;height:34px;font-size:.8rem">✦ Make logo</button>
                  <input type="file" id="ch-logo-file" accept="image/png,image/svg+xml,image/jpeg,image/webp" style="display:none">
                </div>
                <div id="ch-logo-library" style="margin-top:8px"></div>
              </div>
              <div style="margin-top:14px">
                <label class="tiny muted">Brand fill</label>
                <div id="ch-color-preview" style="background:$previewBg;width:100%;aspect-ratio:${ChannelButtonSpec.ASPECT_RATIO};border-radius:${(ChannelButtonSpec.CORNER_RATIO * 100).toInt()}%;margin:6px 0 10px;display:flex;align-items:center;justify-content:center;color:#fff;font-family:var(--font-display,'Space Grotesk',sans-serif);font-weight:700;font-size:.82rem;overflow:hidden;max-height:80px">${c.name.take(12).ifEmpty { "Collection" }.htmlEsc()}</div>
                <div style="display:flex;gap:5px;flex-wrap:wrap;margin-bottom:10px">$swatchHtml</div>
                <div style="display:flex;gap:8px;align-items:center">
                  <input type="color" id="ch-color-native" value="$solidHex" title="Custom colour" style="width:36px;height:36px;padding:2px;border:1px solid var(--line);border-radius:8px;cursor:pointer;background:transparent;flex:none">
                  <input id="ch-ed-color" class="input input-fs8" style="flex:1;" value="${(c.brandColor ?: "").htmlEsc()}" placeholder="#1a1a2e or linear-gradient(…)">
                  <button type="button" id="ch-fb-toggle" class="btn sm" aria-expanded="false" style="flex:none">Fill builder ▾</button>
                </div>
                <div id="ch-fb-host" style="display:none"></div>
              </div>

              <!-- R53 padding per display mode -->
              <details style="margin-top:14px">
                <summary class="tiny" style="cursor:pointer;user-select:none">
                  Padding
                  ${if (padLogo != null && (padLogo.top + padLogo.right + padLogo.bottom + padLogo.left) > 0)
                      """<span class="badge" style="font-size:.6rem">${padLogo.top}/${padLogo.right}/${padLogo.bottom}/${padLogo.left} logo</span>"""
                  else ""}
                  ${if (padText != null && (padText.top + padText.right + padText.bottom + padText.left) > 0)
                      """<span class="badge" style="font-size:.6rem">${padText.top}/${padText.right}/${padText.bottom}/${padText.left} text</span>"""
                  else ""}
                </summary>
                <div style="display:grid;grid-template-columns:1fr 1fr;gap:10px;margin-top:10px">
                  <div>
                    <div class="tiny muted" style="margin-bottom:4px">Logo mode (px)</div>
                    <div style="display:flex;gap:5px;flex-wrap:wrap">
                      ${listOf("T" to "pad-logo-top", "R" to "pad-logo-right", "B" to "pad-logo-bottom", "L" to "pad-logo-left").joinToString("") { (lbl, id) ->
                          val cur = when(lbl) { "T" -> padLogo?.top ?: 0; "R" -> padLogo?.right ?: 0; "B" -> padLogo?.bottom ?: 0; else -> padLogo?.left ?: 0 }
                          """<label class="tiny" style="display:flex;flex-direction:column;align-items:center;gap:2px">$lbl<input id="$id" type="number" class="input" style="width:48px" min="0" max="40" value="$cur"></label>"""
                      }}
                    </div>
                  </div>
                  <div>
                    <div class="tiny muted" style="margin-bottom:4px">Text mode (px)</div>
                    <div style="display:flex;gap:5px;flex-wrap:wrap">
                      ${listOf("T" to "pad-text-top", "R" to "pad-text-right", "B" to "pad-text-bottom", "L" to "pad-text-left").joinToString("") { (lbl, id) ->
                          val cur = when(lbl) { "T" -> padText?.top ?: 0; "R" -> padText?.right ?: 0; "B" -> padText?.bottom ?: 0; else -> padText?.left ?: 0 }
                          """<label class="tiny" style="display:flex;flex-direction:column;align-items:center;gap:2px">$lbl<input id="$id" type="number" class="input" style="width:48px" min="0" max="40" value="$cur"></label>"""
                      }}
                    </div>
                  </div>
                </div>
              </details>
            </div>

            <div class="card" style="padding:18px 20px">
              <div style="display:flex;align-items:center;gap:10px;margin-bottom:10px">
                <b>Content filter</b>
                <button id="ch-ed-filter-edit" class="btn sm ghost" style="margin-left:auto">⚙ Edit filter</button>
              </div>
              <div id="ch-ed-filter-summary"></div>
            </div>
          </div>

          <!-- Right: Layout (DEB-11097), then Page hero (R52) for Rows or the Timeline defaults -->
          <div>
            <div class="card" style="padding:18px 20px;margin-bottom:14px">
              <b>Layout</b>
              <div style="margin-top:12px;display:flex;gap:10px;align-items:center;flex-wrap:wrap">
                <label><input type="radio" name="ch-layout" value="rows"${if (!timelineLayout) " checked" else ""}> Rows</label>
                <label><input type="radio" name="ch-layout" value="timeline"${if (timelineLayout) " checked" else ""}> Timeline</label>
              </div>
              <p id="ch-layout-hint" class="tiny muted" style="margin:8px 0 0">${layoutHint(timelineLayout)}</p>
            </div>
            <div id="ch-timeline-card" class="card" style="padding:18px 20px;${if (!timelineLayout) "display:none" else ""}">
              <b>Timeline</b>
              <p class="tiny muted" style="margin:6px 0 0">What a viewer sees first. Each viewer can change Order and Group on the page; their choice stays on their device.</p>
              <div style="margin-top:12px"><label class="tiny muted">Order</label>
                <div style="margin-top:6px;display:flex;gap:6px 14px;align-items:center;flex-wrap:wrap">
                  <label><input type="radio" name="ch-tl-order" value="NEWEST"${if (tlDefaults.order == TimelineOrder.NEWEST) " checked" else ""}> Newest first</label>
                  <label><input type="radio" name="ch-tl-order" value="OLDEST"${if (tlDefaults.order == TimelineOrder.OLDEST) " checked" else ""}> Oldest first</label>
                </div></div>
              <div style="margin-top:12px"><label class="tiny muted">Group</label>
                <div style="margin-top:6px;display:flex;gap:6px 14px;align-items:center;flex-wrap:wrap">
                  <label><input type="radio" name="ch-tl-group" value="YEAR"${if (tlDefaults.group == TimelineGroup.YEAR) " checked" else ""}> Year</label>
                  <label><input type="radio" name="ch-tl-group" value="FIVE_YEARS"${if (tlDefaults.group == TimelineGroup.FIVE_YEARS) " checked" else ""}> 5 years</label>
                  <label><input type="radio" name="ch-tl-group" value="DECADE"${if (tlDefaults.group == TimelineGroup.DECADE) " checked" else ""}> Decade</label>
                  <label><input type="radio" name="ch-tl-group" value="NONE"${if (tlDefaults.group == TimelineGroup.NONE) " checked" else ""}> None</label>
                </div></div>
              <div style="margin-top:14px;display:flex;align-items:center;gap:10px"><span style="font-size:.88rem">Continue watching at the top</span>
                <span id="ch-tl-continue" class="toggle${if (tlDefaults.continueWatching) " on" else ""}" role="switch" aria-checked="${tlDefaults.continueWatching}" aria-label="Continue watching at the top" style="margin-left:auto;cursor:pointer"></span></div>
              <div id="ch-tl-undated" style="margin-top:14px;padding-top:12px;border-top:1px dashed var(--line-2);font-size:.82rem;color:var(--ink-soft);display:none"></div>
            </div>
            <div id="ch-hero-card" class="card" style="padding:18px 20px;${if (timelineLayout) "display:none" else ""}">
              <div style="display:flex;align-items:center;gap:10px;margin-bottom:12px">
                <b>Page hero</b>
                <label style="display:flex;align-items:center;gap:5px;font-size:.82rem;margin-left:auto">
                  <input type="checkbox" id="ch-hero-enabled"${if (heroEnabled) " checked" else ""}> Enabled
                </label>
              </div>
              <div id="ch-hero-body" style="${if (!heroEnabled) "opacity:.45;pointer-events:none;" else ""}">
                <p class="tiny muted" style="margin:0 0 10px">Height and auto-advance follow the global Home hero settings.</p>
                <div style="font-size:.82rem;color:var(--ink-soft);margin-bottom:8px">Hero items: <b id="ch-hero-count">$heroItemCount</b></div>
                <button id="ch-hero-edit" class="btn sm ghost">✎ Edit hero items</button>
              </div>
            </div>
          </div>
        </div>

        <!-- R59: Content rows (Same as Home / Custom) -->
        <div id="ch-rows-card" class="card" style="padding:18px 20px;margin-top:14px;${if (timelineLayout) "display:none" else ""}">
          <div style="display:flex;align-items:center;gap:12px;margin-bottom:10px">
            <b>Content rows</b>
            <label style="display:flex;align-items:center;gap:5px;font-size:.82rem">
              <input type="radio" name="ch-rows-mode" value="inherit"${if (!rowsCustom) " checked" else ""}> Same as Home
            </label>
            <label style="display:flex;align-items:center;gap:5px;font-size:.82rem">
              <input type="radio" name="ch-rows-mode" value="custom"${if (rowsCustom) " checked" else ""}> Custom
            </label>
          </div>
          <div id="ch-rows-custom-body" style="${if (!rowsCustom) "display:none;" else ""}">
            <p class="tiny muted" style="margin:0 0 10px">Drag rows to reorder them. Continue Watching and Newly Added can be hidden and moved, not removed.</p>
            <div id="ch-rows-list" style="margin-bottom:8px">$chRowsListHtml</div>
            <button id="ch-rows-add" class="btn sm ghost">+ Add row</button>
            ${if (rowsCustomItems.none { it.kind == RowKind.RECOMMENDED }) """<button id="ch-rows-add-rec" class="btn sm ghost">+ Recommended for you</button>""" else ""}
            <!-- R87: row-coverage gap panel (filled async by renderCoverage) -->
            <div id="ch-rows-coverage" style="margin-top:14px"></div>
          </div>
          <p id="ch-rows-inherit-note" class="tiny muted" style="margin:0;${if (rowsCustom) "display:none;" else ""}">Shows the global Home rows scoped to this collection — the default behaviour.</p>
        </div>
    """.trimIndent()

    // Wire back / cancel — history.back() pops the pushState entry and fires popstate → handleRaviloRoute → renderFull
    container.querySelector("#ch-ed-back")?.addEventListener("click") { _ -> window.history.back() }
    container.querySelector("#ch-ed-cancel")?.addEventListener("click") { _ -> window.history.back() }

    // R60: re-render the channel editor after mutating rows (full re-render keeps state consistent).
    fun reRenderChannelRows() {
        val ch = currentConfig.channels.getOrNull(idx) ?: return
        openChannelEditorPage(container, scope, idx, ch)
    }
    // R143: mutate the channel's system-rows block then re-render (descriptions + merge enablement update).
    fun mutateSystem(f: (ChannelSystemRows) -> ChannelSystemRows) {
        val list = currentConfig.channels.toMutableList()
        val cur = list[idx]
        val existing = cur.rows ?: ChannelRowsConfig(mode = "custom")
        list[idx] = cur.copy(rows = existing.copy(mode = "custom", system = f(existing.system)))
        currentConfig = currentConfig.copy(channels = list)
        reRenderChannelRows()
    }
    // DEB-1264 (FR-7) — a Custom collection's own Continue Watching list; shown only inside the Custom body, so a collection
    // on "Same as Home" has none. The edit goes to the unsaved layout without re-rendering the page, so a picker stays open.
    // DEB-5003 (FR-7) — and its own Newly Added list beside it; each mount is picked by key and edits only its own list.
    fun mountCollectionHideTags(key: String, read: (ChannelSystemRows) -> List<String>, write: (ChannelSystemRows, List<String>) -> ChannelSystemRows) {
        val host = findHideTagsMount(container, key) ?: return
        mountHideTags(host, scope,
            tags = { currentConfig.channels.getOrNull(idx)?.rows?.system?.let(read).orEmpty() },
            onChange = { next ->
                val list = currentConfig.channels.toMutableList()
                val cur = list.getOrNull(idx) ?: return@mountHideTags
                val existing = cur.rows ?: ChannelRowsConfig(mode = "custom")
                list[idx] = cur.copy(rows = existing.copy(mode = "custom", system = write(existing.system, next)))
                currentConfig = currentConfig.copy(channels = list)
            })
    }
    mountCollectionHideTags("collection-continue", { it.cont.hideTags }) { sys, next -> sys.copy(cont = sys.cont.copy(hideTags = next)) }
    mountCollectionHideTags("collection-newly", { it.newly.hideTags }) { sys, next -> sys.copy(newly = sys.newly.copy(hideTags = next)) }
    container.querySelectorAll("[data-systog]").let { tg ->
        for (i in 0 until tg.length) {
            val el = tg.item(i) as? HTMLElement ?: continue
            el.addEventListener("click") { _ ->
                when (el.getAttribute("data-systog")) {
                    "continue" -> mutateSystem { it.copy(cont = it.cont.copy(show = !it.cont.show)) }
                    "newly"    -> mutateSystem { it.copy(newly = it.newly.copy(show = !it.newly.show)) }
                }
            }
        }
    }
    // DEB-6513 (FR-6) — the Newly Added row's own name; clearing the input writes null (today's titles).
    container.querySelector("[data-sysnewly-title]")?.addEventListener("change") { _ ->
        val input = container.querySelector("[data-sysnewly-title]") as? HTMLInputElement ?: return@addEventListener
        mutateSystem { it.copy(newly = it.newly.copy(title = input.value.trim().ifBlank { null })) }
    }
    container.querySelector("[data-sysmerge]")?.addEventListener("click") { _ ->
        mutateSystem { it.copy(newly = it.newly.copy(merge = !it.newly.merge)) }
    }
    // R87/Phase 140: a catch-all row = the channel's own blocks verbatim AND a `content_row is_none_of
    // <existing rows>` block — properly scoped to the channel (was: bare conditions = emptyList(),
    // which matched the whole library, not just this channel).
    fun addCatchAllRow() {
        val list = currentConfig.channels.toMutableList()
        val cur = list[idx]
        val existing = cur.rows ?: ChannelRowsConfig(mode = "custom")
        val channelQuery = cur.editorQuery()
        val gapBlock = ConditionGroup(QueryJoin.AND, children = listOf(Condition("content_row", "is_none_of", rows = existing.items.filter { it.enabled })))
        val catchAllQuery = if (channelQuery.isLive()) ConditionGroup(QueryJoin.AND, children = listOf(channelQuery, gapBlock)) else gapBlock
        val catchAll = RowConfig(id = genId("row"), kind = RowKind.CUSTOM, title = "All other titles", query = catchAllQuery, order = existing.nextItemOrder())
        list[idx] = cur.copy(rows = existing.copy(mode = "custom", items = existing.items + catchAll))
        currentConfig = currentConfig.copy(channels = list)
        reRenderChannelRows()
    }
    // R87: row-coverage gap = the channel filter AND `content_row is_none_of <the channel's own rows>`
    // (the shared evaluator's content_row facet, R87a). Rendered into #ch-rows-coverage; recomputed on
    // each (re-)render and when switching to Custom mode. System rows are time-based and excluded.
    fun renderCoverage() {
        val host = container.querySelector("#ch-rows-coverage") as? HTMLElement ?: return
        val ch = currentConfig.channels.getOrNull(idx)
        if (ch == null || ch.rows?.mode != "custom") { host.innerHTML = ""; return }
        val rows = ch.rows?.items?.filter { it.enabled } ?: emptyList()
        val channelQuery = ch.editorQuery()
        host.innerHTML = """<div class="tiny muted">Checking coverage…</div>"""
        scope.launch {
            val pool = MediaApi.list(viewer = currentUserId, query = channelQuery, pageSize = 1)?.total ?: 0
            val gapQuery = ConditionGroup(QueryJoin.AND, children = listOf(channelQuery, ConditionGroup(QueryJoin.AND, children = listOf(Condition("content_row", "is_none_of", rows = rows)))))
            val page = MediaApi.list(viewer = currentUserId, query = gapQuery, pageSize = 24)
            val n = page?.total ?: 0
            if (n == 0) {
                host.innerHTML = """<div class="card" style="padding:12px 14px;background:rgba(56,161,105,.10);border:1px solid rgba(56,161,105,.30)"><div style="display:flex;align-items:center;gap:8px"><b style="flex:1">Not shown by any row</b><span class="badge" style="background:rgba(56,161,105,.22);color:#38a169">0 of $pool</span></div><div class="tiny" style="margin-top:6px;color:var(--ink-soft)">✓ Every title in this collection appears in at least one row — nothing falls through the gaps.</div></div>""".trimIndent()
                return@launch
            }
            val tiles = (page?.items ?: emptyList()).joinToString("") { m ->
                val img = posterImgHtml(m, "https://image.tmdb.org/t/p/w185", 185, phStyle = "display:flex;align-items:center;justify-content:center;width:100%;height:100%;font-size:.7rem;color:var(--ink-soft)", imgStyle = "width:100%;height:100%;object-fit:cover")
                """<div title="${m.title.htmlEsc()}" style="aspect-ratio:2/3;border-radius:6px;overflow:hidden;background:var(--fill-2)">$img</div>"""
            }
            val lead = if (rows.isEmpty()) "No rows yet — all <b>$n</b> titles that match this collection would be unreachable." else "These <b>$n</b> titles match the collection filter but <b>aren’t shown by any content row</b>, so viewers browsing this collection won’t find them."
            host.innerHTML = """<div class="card" style="padding:12px 14px;background:rgba(214,158,46,.10);border:1px solid rgba(214,158,46,.30)"><div style="display:flex;align-items:center;gap:8px"><b style="flex:1">Not shown by any row</b><span class="badge" style="background:rgba(214,158,46,.22);color:#d69e2e">$n of $pool</span></div><div class="tiny" style="margin:6px 0 10px;line-height:1.5;color:var(--ink-soft)">$lead <span class="muted">System rows (Continue, Newly Added) aren’t counted.</span></div><div style="display:grid;grid-template-columns:repeat(auto-fill,minmax(56px,1fr));gap:7px;max-height:200px;overflow:auto;margin-bottom:11px">$tiles</div><div style="display:flex;gap:8px;flex-wrap:wrap"><button type="button" id="cov-addcatchall" class="btn sm ghost">＋ Add a catch-all row for these</button><button type="button" id="cov-openlib" class="btn sm ghost">Open these $n in Library ↗</button></div></div>""".trimIndent()
            host.querySelector("#cov-addcatchall")?.addEventListener("click") { _ -> addCatchAllRow() }
            // Phase 140 — hand the whole gap query (channel blocks AND content_row is_none_of) to the
            // Library verbatim via query=, replacing the old lossy per-facet-params + coverage= pair
            // (which only carried studio/network/genre/tag — anything else in the channel's filter,
            // e.g. audio/age-rating/NOT/sub-blocks, silently dropped on handoff).
            host.querySelector("#cov-openlib")?.addEventListener("click") { _ ->
                val covParam = "query=" + dev.jellystructure.encodeURIComponent(
                    kotlinx.serialization.json.Json.encodeToString(ConditionGroup.serializer(), gapQuery))
                dev.jellystructure.App.navigate("/library?$covParam")
            }
        }
    }
    renderCoverage()

    // Brand colour picker
    val colorInput = container.querySelector("#ch-ed-color") as? HTMLInputElement
    val nativeInput = container.querySelector("#ch-color-native") as? HTMLInputElement
    fun updateColorPreview(color: String) {
        val preview = container.querySelector("#ch-color-preview") as? HTMLElement ?: return
        val bg = channelFillCss(color.ifBlank { null })
        preview.setAttribute("style", "background:$bg;width:100%;aspect-ratio:${ChannelButtonSpec.ASPECT_RATIO};border-radius:${(ChannelButtonSpec.CORNER_RATIO * 100).toInt()}%;margin:6px 0 10px;display:flex;align-items:center;justify-content:center;color:#fff;font-family:var(--font-display,'Space Grotesk',sans-serif);font-weight:700;font-size:.82rem;overflow:hidden;max-height:80px")
        preview.textContent = ((container.querySelector("#ch-ed-name") as? HTMLInputElement)?.value?.take(12) ?: c.name.take(12)).ifEmpty { "Collection" }
    }
    nativeInput?.addEventListener("input") { _ ->
        val hex = nativeInput.value
        colorInput?.value = hex
        updateColorPreview(hex)
    }
    colorInput?.addEventListener("input") { _ ->
        val v = colorInput.value
        updateColorPreview(v)
        Regex("#[0-9a-fA-F]{3,8}").find(v)?.value?.let { nativeInput?.value = it }
    }
    container.querySelector("#ch-ed-name")?.addEventListener("input") { _ ->
        updateColorPreview(colorInput?.value ?: "")
    }
    val swatchNodes = container.querySelectorAll("[data-color-preset]")
    for (si in 0 until swatchNodes.length) {
        val sw = swatchNodes.item(si) as? HTMLElement ?: continue
        val preset = sw.getAttribute("data-color-preset") ?: continue
        sw.addEventListener("click") { _ ->
            colorInput?.value = preset
            updateColorPreview(preset)
            Regex("#[0-9a-fA-F]{3,8}").find(preset)?.value?.let { nativeInput?.value = it }
        }
    }

    // Logo upload + library
    // DEB-1511 FR-3 — the Upload failed line describes the last upload; it goes once the logo field takes a new
    // value. A Save failed line shares the element and is not this one's to clear.
    fun clearUploadFailed() {
        val msg = container.querySelector("#ch-ed-msg") as? HTMLElement ?: return
        if (msg.querySelector("[data-upload-failed]") == null) return
        msg.innerHTML = ""
        msg.setAttribute("style", "display:none;margin-bottom:12px")
    }
    fun setLogoUrl(url: String) {
        clearUploadFailed()
        (container.querySelector("#ch-ed-logo") as? HTMLInputElement)?.value = url
        val previewEl = container.querySelector("#ch-logo-preview-img") as? HTMLElement
        if (previewEl != null) {
            if (url.isNotBlank()) {
                previewEl.setAttribute("src", url)
                previewEl.setAttribute("style", "max-height:36px;max-width:140px;object-fit:contain")
                previewEl.parentElement?.setAttribute("style", "margin:6px 0 8px;height:44px;display:flex;align-items:center;justify-content:center;background:var(--fill-2);border-radius:8px;overflow:hidden;padding:4px")
            } else {
                previewEl.setAttribute("style", "display:none")
            }
        }
    }
    fun renderLogoLibrary(logos: List<dev.jellystructure.shared.tv.ChannelLogo>, currentUrl: String, removeError: String? = null) {
        val lib = container.querySelector("#ch-logo-library") as? HTMLElement ?: return
        if (logos.isEmpty()) { lib.innerHTML = ""; return }
        val field = (container.querySelector("#ch-ed-logo") as? HTMLInputElement)?.value
        lib.innerHTML = """<div class="tiny muted" style="margin-bottom:6px">Uploaded logos — click to use</div>${removeError?.let { removeFailedLine(it) } ?: ""}<div style="display:flex;gap:6px;flex-wrap:wrap">""" +
            logos.joinToString("") { logo ->
                val ring = if (logo.url == currentUrl) "outline:2px solid var(--hi);outline-offset:1px;" else ""
                val caution = "text won't show on web or desktop"
                val title = logo.pickerTitle(caution)
                val tile = """<button data-logo-pick="${logo.url.htmlEsc()}" title="${title.htmlEsc()}" style="width:60px;height:36px;border:1px solid var(--line);border-radius:7px;background:var(--fill-2);cursor:pointer;overflow:hidden;display:flex;align-items:center;justify-content:center;padding:3px;$ring"><img src="${logo.url.htmlEsc()}" alt="${logo.label.htmlEsc()}" style="max-width:100%;max-height:100%;object-fit:contain"></button>"""
                val x = if (logo.removable(field)) """<button class="logo-x" data-logo-remove="${logo.url.htmlEsc()}" title="Remove this logo" aria-label="Remove this logo">✕</button>""" else ""
                val cell = """<div class="logo-cell">$tile$x</div>"""
                if (logo.liveText) """<div data-logo-live-text style="display:flex;flex-direction:column;gap:2px;max-width:96px">$cell<span class="tiny" style="color:var(--warn)">⚠ $caution</span></div>""" else cell
            } + "</div>"
        lib.querySelectorAll("[data-logo-pick]").let { nodes ->
            for (i in 0 until nodes.length) {
                val btn = nodes.item(i) as? HTMLElement ?: continue
                val url = btn.getAttribute("data-logo-pick") ?: continue
                btn.addEventListener("click") { _ ->
                    setLogoUrl(url)
                    renderLogoLibrary(logos, url)
                }
            }
        }
        lib.querySelectorAll("[data-logo-remove]").let { nodes ->
            for (i in 0 until nodes.length) {
                val btn = nodes.item(i) as? HTMLElement ?: continue
                val url = btn.getAttribute("data-logo-remove") ?: continue
                val logo = logos.firstOrNull { it.url == url } ?: continue
                btn.addEventListener("click") { _ ->
                    if (!confirmRemoveLogo(logo)) return@addEventListener
                    scope.launch {
                        val failed = removeStoredLogo(logo)
                        val fresh = runCatching { RaviloApi.listChannelLogos() }.getOrDefault(logos)
                        renderLogoLibrary(fresh, currentUrl, failed)
                    }
                }
            }
        }
    }
    // Typing in or emptying the field is a change of logo too.
    container.querySelector("#ch-ed-logo")?.addEventListener("input") { _ -> clearUploadFailed() }
    val fileInput = container.querySelector("#ch-logo-file") as? HTMLInputElement
    container.querySelector("#ch-logo-upload-btn")?.addEventListener("click") { _ -> fileInput?.click() }
    fileInput?.addEventListener("change") { _ ->
        val file: File = fileInput.files?.item(0) ?: return@addEventListener
        val reader = FileReader()
        reader.onload = { _ ->
            val dataUrl = (reader.result as? JsString)?.toString() ?: ""
            if (dataUrl.isNotEmpty()) scope.launch {
                runCatching { RaviloApi.uploadChannelLogo(file.name, dataUrl) }.onSuccess { logo ->
                    // DEB-1511 FR-1 — an earlier refusal must not stay above the logo that was just picked.
                    (container.querySelector("#ch-ed-msg") as? HTMLElement)?.let { msg ->
                        msg.innerHTML = ""
                        msg.setAttribute("style", "display:none;margin-bottom:12px")
                    }
                    setLogoUrl(logo.url)
                    val logos = runCatching { RaviloApi.listChannelLogos() }.getOrDefault(emptyList())
                    renderLogoLibrary(logos, logo.url)
                }.onFailure {
                    (container.querySelector("#ch-ed-msg") as? HTMLElement)?.let { msg ->
                        msg.innerHTML = """<div class="alert-bad" data-upload-failed>Upload failed: ${it.message?.htmlEsc()}</div>"""
                        msg.setAttribute("style", "display:block;margin-bottom:12px")
                    }
                }
            }
        }
        reader.readAsDataURL(file)
    }
    scope.launch {
        val logos = runCatching { RaviloApi.listChannelLogos() }.getOrDefault(emptyList())
        renderLogoLibrary(logos, c.logoUrl ?: "")
    }

    // DEB-10850 (DEB-10826 FR-15.1–15.3) — *Make logo*: the studio's Text step on the padded tile at ×3 over the brand fill; the PNG goes through the upload above.
    container.querySelector("#ch-logo-make-btn")?.addEventListener("click") { _ ->
        fun pad(id: String) = (container.querySelector("#$id") as? HTMLInputElement)?.value?.toIntOrNull()?.coerceIn(0, 40) ?: 0
        val (cw, chh) = dev.jellystructure.media.CollectionLogoCanvas.size(pad("pad-logo-top"), pad("pad-logo-right"), pad("pad-logo-bottom"), pad("pad-logo-left"))
        val name = (container.querySelector("#ch-ed-name") as? HTMLInputElement)?.value?.trim().orEmpty().ifEmpty { c.name.ifBlank { "Collection" } }
        val brand = channelFillCss((container.querySelector("#ch-ed-color") as? HTMLInputElement)?.value?.trim()?.ifBlank { null })
        val spec = CollLogoSpec(cw, chh, brand, name) { png, done ->
            scope.launch {
                runCatching { RaviloApi.uploadChannelLogo("logo.png", png) }.onSuccess { logo ->
                    setLogoUrl(logo.url)
                    renderLogoLibrary(runCatching { RaviloApi.listChannelLogos() }.getOrDefault(emptyList()), logo.url)
                    done(null)
                }.onFailure { done(it.message ?: "The upload failed.") }
            }
        }
        openArtworkStudio(scope, "", name, "clearlogo", null, emptyList(), hasVideo = false, currentAsset = null, coll = spec, onSaved = {})
    }
    // DEB-10850 (FR-15.4) — the fill builder writes the brand-fill field's own string.
    wireFillBuilder(container, container.querySelector("#ch-fb-toggle") as? HTMLElement, container.querySelector("#ch-fb-host") as? HTMLElement, colorInput,
        logoUrl = { (container.querySelector("#ch-ed-logo") as? HTMLInputElement)?.value.orEmpty() }) { css ->
        colorInput?.value = css
        updateColorPreview(css)
    }

    // DEB-11097 (FR-5) — Layout: Timeline swaps Page hero and Content rows for the Timeline defaults. The hidden cards stay in the page, so
    // Save keeps their settings in the config, unused, and Rows brings them back.
    fun showLayout(timeline: Boolean) {
        (container.querySelector("#ch-timeline-card") as? HTMLElement)?.style?.display = if (timeline) "" else "none"
        (container.querySelector("#ch-hero-card") as? HTMLElement)?.style?.display = if (timeline) "none" else ""
        (container.querySelector("#ch-rows-card") as? HTMLElement)?.style?.display = if (timeline) "none" else ""
        (container.querySelector("#ch-layout-hint") as? HTMLElement)?.textContent = layoutHint(timeline)
    }
    container.querySelectorAll("input[name='ch-layout']").let { radios ->
        for (i in 0 until radios.length) (radios.item(i) as? HTMLInputElement)?.addEventListener("change") { _ ->
            showLayout((container.querySelector("input[name='ch-layout']:checked") as? HTMLInputElement)?.value == "timeline")
        }
    }
    (container.querySelector("#ch-tl-continue") as? HTMLElement)?.addEventListener("click") { _ ->
        val sw = container.querySelector("#ch-tl-continue") as? HTMLElement ?: return@addEventListener
        sw.classList.toggle("on")
        sw.setAttribute("aria-checked", sw.classList.contains("on").toString())
    }
    // FR-5 — the count of titles with no recorded date, for a collection the server already has. A collection not saved yet has none to count.
    scope.launch {
        val n = runCatching { RaviloApi.getUndatedCount(c.id, currentScopeIsGlobal, currentUserId) }.getOrNull() ?: return@launch
        val line = container.querySelector("#ch-tl-undated") as? HTMLElement ?: return@launch
        line.innerHTML = undatedLineHtml(n)
        line.style.display = ""
    }

    // Hero enable toggle
    container.querySelector("#ch-hero-enabled")?.addEventListener("change") { _ ->
        val cb = container.querySelector("#ch-hero-enabled") as? HTMLInputElement ?: return@addEventListener
        val body = container.querySelector("#ch-hero-body") as? HTMLElement ?: return@addEventListener
        body.style.opacity = if (cb.checked) "1" else ".45"
        body.setAttribute("style", "transition:opacity .15s;opacity:${if (cb.checked) "1" else ".45"};${if (!cb.checked) "pointer-events:none;" else ""}")
    }

    // Hero height slider
    container.querySelector("#ch-hero-height")?.addEventListener("input") { _ ->
        val h = (container.querySelector("#ch-hero-height") as? HTMLInputElement)?.value ?: return@addEventListener
        (container.querySelector("#ch-hero-height-val") as? HTMLElement)?.textContent = "$h%"
    }

    // Edit hero items — open the same hero-item workbench used by the home hero
    container.querySelector("#ch-hero-edit")?.addEventListener("click") { _ ->
        val ch = currentConfig.channels.getOrNull(idx) ?: return@addEventListener
        val heroItems = ch.pageHero?.items ?: emptyList()
        openHeroEditorOverlay(container, scope, heroItems, title = "Page hero — ${ch.name.ifBlank { "collection" }}") { updatedItems ->
            val list = currentConfig.channels.toMutableList()
            val cur = list[idx]
            list[idx] = cur.copy(pageHero = (cur.pageHero ?: PageHeroConfig()).copy(items = updatedItems))
            currentConfig = currentConfig.copy(channels = list)
            val countEl = container.querySelector("#ch-hero-count") as? HTMLElement
            countEl?.textContent = "${updatedItems.size}"
        }
    }

    // Save changes
    //
    // Bug fix: this button is labeled "Save changes" but used to only stage the edit into the
    // in-memory `currentConfig` and navigate back to the list — it never actually persisted to the
    // server. That edit only became durable if the user ALSO separately clicked the page-level
    // "Save" button (top navbar); reported live as a channel's custom brandColor gradient silently
    // reverting to whatever was last actually persisted (in this case an earlier preset swatch),
    // with no error shown, because the in-page click genuinely looked/felt like a completed save.
    // Now persists immediately, matching its own label and the write-through convention used
    // elsewhere in the admin (media/series detail). Stays on this page with an error message on
    // failure instead of navigating away, so a failed save is never silently lost.
    container.querySelector("#ch-ed-save")?.addEventListener("click") { _ ->
        if (!currentScopeIsGlobal && !currentHasOverride) return@addEventListener  // lock state
        val name = (container.querySelector("#ch-ed-name") as? HTMLInputElement)?.value?.trim() ?: c.name
        val logo = (container.querySelector("#ch-ed-logo") as? HTMLInputElement)?.value?.trim()?.ifBlank { null }
        val color = (container.querySelector("#ch-ed-color") as? HTMLInputElement)?.value?.trim()?.ifBlank { null }
        val styleVal = (container.querySelector("input[name='ch-ed-style']:checked") as? HTMLInputElement)?.value ?: "logo"
        val heroEn = (container.querySelector("#ch-hero-enabled") as? HTMLInputElement)?.checked ?: false
        val rowsMode = (container.querySelector("input[name='ch-rows-mode']:checked") as? HTMLInputElement)?.value ?: "inherit"
        val layoutVal = (container.querySelector("input[name='ch-layout']:checked") as? HTMLInputElement)?.value ?: "rows"
        val tlOrder = (container.querySelector("input[name='ch-tl-order']:checked") as? HTMLInputElement)?.value ?: "NEWEST"
        val tlGroup = (container.querySelector("input[name='ch-tl-group']:checked") as? HTMLInputElement)?.value ?: "FIVE_YEARS"
        val tlContinue = (container.querySelector("#ch-tl-continue") as? HTMLElement)?.classList?.contains("on") ?: true
        fun padOf(t: String, r: String, b: String, l: String): ChannelButtonPadding? {
            val top = (container.querySelector("#$t") as? HTMLInputElement)?.value?.toIntOrNull() ?: 0
            val right = (container.querySelector("#$r") as? HTMLInputElement)?.value?.toIntOrNull() ?: 0
            val btm = (container.querySelector("#$b") as? HTMLInputElement)?.value?.toIntOrNull() ?: 0
            val left = (container.querySelector("#$l") as? HTMLInputElement)?.value?.toIntOrNull() ?: 0
            return if (top + right + btm + left > 0) ChannelButtonPadding(top, right, btm, left) else null
        }
        val paddingLogo = padOf("pad-logo-top", "pad-logo-right", "pad-logo-bottom", "pad-logo-left")
        val paddingText = padOf("pad-text-top", "pad-text-right", "pad-text-bottom", "pad-text-left")

        val list = currentConfig.channels.toMutableList()
        val cur = list[idx]
        list[idx] = cur.copy(
            name = name,
            style = if (styleVal == "text") ChannelStyle.TEXT else ChannelStyle.LOGO,
            brandColor = color,
            logoUrl = logo,
            pageHero = if (heroEn || cur.pageHero?.items?.isNotEmpty() == true)
                (cur.pageHero ?: PageHeroConfig()).copy(enabled = heroEn)
            else cur.pageHero,
            paddingLogo = paddingLogo,
            paddingText = paddingText,
            layout = if (layoutVal == "timeline") ChannelLayout.TIMELINE else ChannelLayout.ROWS,   // DEB-11097 (FR-3)
            timeline = TimelineDefaults(
                order = if (tlOrder == "OLDEST") TimelineOrder.OLDEST else TimelineOrder.NEWEST,
                group = TimelineGroup.entries.firstOrNull { it.name == tlGroup } ?: TimelineGroup.FIVE_YEARS,
                continueWatching = tlContinue,
            ),
            // R143: the system block is already in cur.rows (mutated live by the system-row toggles); copy preserves it.
            rows = if (rowsMode == "custom") (cur.rows ?: ChannelRowsConfig()).copy(mode = "custom") else null,
        )
        val updatedConfig = currentConfig.copy(channels = list)

        val msg = container.querySelector("#ch-ed-msg") as? HTMLElement
        val saveBtn = container.querySelector("#ch-ed-save") as? HTMLElement
        saveBtn?.setAttribute("disabled", "true")
        scope.launch {
            runCatching {
                if (currentScopeIsGlobal) RaviloApi.putGlobalConfig(updatedConfig)
                else RaviloApi.putConfig(currentUserId, updatedConfig)
            }.fold(
                onSuccess = {
                    currentConfig = withServerHideTags(updatedConfig)   // DEB-1264 (FR-9)
                    scopeConfigCache.remove(if (currentScopeIsGlobal) "global" else currentUserId)
                    historyReplaceState("#/ravilo")
                    renderFull(container, scope)
                },
                onFailure = { e ->
                    saveBtn?.removeAttribute("disabled")
                    msg?.innerHTML = """<div class="alert-bad">Save failed: ${e.message?.htmlEsc()}</div>"""
                    msg?.setAttribute("style", "display:block;margin-bottom:12px")
                },
            )
        }
    }

    // R59: rows mode toggle shows/hides custom body
    container.querySelectorAll("input[name='ch-rows-mode']").let { radios ->
        for (i in 0 until radios.length) {
            (radios.item(i) as? HTMLInputElement)?.addEventListener("change") { _ ->
                val isCustom = (container.querySelector("input[name='ch-rows-mode']:checked") as? HTMLInputElement)?.value == "custom"
                (container.querySelector("#ch-rows-custom-body") as? HTMLElement)?.style?.display = if (isCustom) "" else "none"
                (container.querySelector("#ch-rows-inherit-note") as? HTMLElement)?.style?.display = if (isCustom) "none" else ""
                if (isCustom) renderCoverage()  // R87: surface the gap as soon as Custom is chosen
            }
        }
    }

    // R60/Phase 140: the channel's own query, passed to the row workbench as the locked first block
    // so results are pre-scoped to the channel filter (and rendered read-only, not just narrowed).
    fun chBaseQuery(): ConditionGroup? = currentConfig.channels.getOrNull(idx)?.editorQuery()?.takeIf { it.isLive() }

    // Phase 269 — a collection's own Recommended row: the viewer's list, kept to this collection's titles.
    container.querySelector("#ch-rows-add-rec")?.addEventListener("click") { _ ->
        val list = currentConfig.channels.toMutableList()
        val cur = list[idx]
        val existing = cur.rows ?: ChannelRowsConfig(mode = "custom")
        val newRow = RowConfig(id = genId("row"), kind = RowKind.RECOMMENDED, title = defaultRowTitle(RowKind.RECOMMENDED), limit = RECOMMENDED_DEFAULT_SHOWN, order = existing.nextItemOrder())
        list[idx] = cur.copy(rows = existing.copy(mode = "custom", items = existing.items + newRow))
        currentConfig = currentConfig.copy(channels = list)
        reRenderChannelRows()
    }
    // R59/R60: "Add row" for channel custom rows
    container.querySelector("#ch-rows-add")?.addEventListener("click") { _ ->
        openWorkbench(scope, "New row — ${c.name.ifBlank { "Collection" }}", viewer = currentUserId,
            applyLabel = "Add row",
            baseQuery = chBaseQuery(), baseInclude = mediaKindToInclude(currentConfig.channels.getOrNull(idx)?.mediaKind),
            orderRow = RowConfig(id = "", kind = RowKind.CUSTOM), orderCollectionName = c.name.ifBlank { null },   // Phase 225
            onApply = { query, include ->
                val label = wbDefaultName(query) ?: "Custom row"
                val mediaKind = when (include) { "movies" -> "MOVIE"; "series" -> "SERIES"; "musicvideos" -> "MUSIC_VIDEO"; else -> null }
                val o = workbenchOrderResult()
                val newRow = RowConfig(id = genId("row"), kind = RowKind.CUSTOM, title = label, mediaKind = mediaKind, query = query, sort = o.sort, pinned = o.pinned, limit = o.limit, splitBy = o.splitBy)
                val list = currentConfig.channels.toMutableList()
                val cur = list[idx]
                val existing = cur.rows ?: ChannelRowsConfig(mode = "custom")
                list[idx] = cur.copy(rows = existing.copy(mode = "custom", items = existing.items + newRow.copy(order = existing.nextItemOrder())))
                currentConfig = currentConfig.copy(channels = list)
                reRenderChannelRows()
            })
    }

    // DEB-2850 (FR-5) — a drop writes the WHOLE order and rewrites `items` in the same relative order with order = 0..n, so an
    // older backend that ignores `rows.order` still shows the filter rows in their new relative order. No drag, no write.
    wireDragReorder(container, container, "chrow", "ch-rows-list",
        get = { currentConfig.channels.getOrNull(idx)?.rows?.resolvedOrder() ?: chOrder },
        set = { tokens ->
            val list = currentConfig.channels.toMutableList()
            val cur = list[idx]
            val existing = cur.rows ?: ChannelRowsConfig(mode = "custom")
            val items = existing.items.sortedBy { tokens.indexOf(it.id) }.mapIndexed { n, r -> r.copy(order = n) }
            list[idx] = cur.copy(rows = existing.copy(mode = "custom", items = items, order = tokens))
            currentConfig = currentConfig.copy(channels = list)
        }, { reRenderChannelRows() }, collect = false)

    // R60: wire edit-filter and delete buttons on each existing channel row
    val chRowItems = currentConfig.channels.getOrNull(idx)?.rows?.items ?: emptyList()
    fillFranchiseCounts(container, scope, chRowItems, chBaseQuery())   // DEB-2837 (FR-6.6)
    for (ri in chRowItems.indices) {
        container.querySelector("[data-row-ch-edit='$ri']")?.addEventListener("click") { _ ->
            val row = currentConfig.channels.getOrNull(idx)?.rows?.items?.getOrNull(ri) ?: return@addEventListener
            val inc = when (row.mediaKind) { "MOVIE" -> "movies"; "SERIES" -> "series"; "MUSIC_VIDEO" -> "musicvideos"; else -> "all" }
            openWorkbench(scope, "Edit row — ${(row.title ?: "Custom row").htmlEsc()}", viewer = currentUserId,
                initialQuery = row.effectiveQuery(), initialInclude = inc,
                applyLabel = "Update row",
                baseQuery = chBaseQuery(), baseInclude = mediaKindToInclude(currentConfig.channels.getOrNull(idx)?.mediaKind),
                orderRow = row, orderCollectionName = c.name.ifBlank { null },   // Phase 225
                onApply = { query, inc2 ->
                    val mediaKind = when (inc2) { "movies" -> "MOVIE"; "series" -> "SERIES"; "musicvideos" -> "MUSIC_VIDEO"; else -> null }
                    val list = currentConfig.channels.toMutableList()
                    val cur = list[idx]
                    val items = cur.rows?.items?.toMutableList() ?: return@openWorkbench
                    val o = workbenchOrderResult()
                    items[ri] = items[ri].copy(kind = RowKind.CUSTOM, query = query, mediaKind = mediaKind, sort = o.sort, pinned = o.pinned, limit = o.limit, splitBy = o.splitBy)
                    list[idx] = cur.copy(rows = cur.rows!!.copy(items = items))
                    currentConfig = currentConfig.copy(channels = list)
                    reRenderChannelRows()
                })
        }
        container.querySelector("[data-row-ch-del='$ri']")?.addEventListener("click") { _ ->
            val list = currentConfig.channels.toMutableList()
            val cur = list[idx]
            val items = cur.rows?.items?.toMutableList() ?: return@addEventListener
            val removed = items.removeAt(ri)
            list[idx] = cur.copy(rows = cur.rows!!.copy(items = items, order = cur.rows!!.order.filter { it != removed.id }))   // DEB-2850 (FR-5)
            currentConfig = currentConfig.copy(channels = list)
            reRenderChannelRows()
        }
        container.querySelector("[data-row-ch-title='$ri']")?.addEventListener("change") { _ ->
            val input = container.querySelector("[data-row-ch-title='$ri']") as? HTMLInputElement ?: return@addEventListener
            val list = currentConfig.channels.toMutableList()
            val cur = list[idx]
            val items = cur.rows?.items?.toMutableList() ?: return@addEventListener
            items[ri] = items[ri].copy(title = input.value.ifBlank { null })
            list[idx] = cur.copy(rows = cur.rows!!.copy(items = items))
            currentConfig = currentConfig.copy(channels = list)
        }
        // Phase 269 — a Recommended row's shown count.
        container.querySelector("[data-row-ch-limit='$ri']")?.addEventListener("change") { _ ->
            val sel = container.querySelector("[data-row-ch-limit='$ri']") as? HTMLSelectElement ?: return@addEventListener
            val list = currentConfig.channels.toMutableList()
            val cur = list[idx]
            val items = cur.rows?.items?.toMutableList() ?: return@addEventListener
            items[ri] = items[ri].copy(limit = sel.value.toIntOrNull())
            list[idx] = cur.copy(rows = cur.rows!!.copy(items = items))
            currentConfig = currentConfig.copy(channels = list)
        }
    }

    // Filter summary + workbench popup
    renderFilterSummary(container, idx)
    container.querySelector("#ch-ed-filter-edit")?.addEventListener("click") { _ ->
        val ch = currentConfig.channels.getOrNull(idx) ?: return@addEventListener
        openWorkbench(scope, "Filter — ${ch.name.ifBlank { "Collection" }}", viewer = currentUserId,
            initialQuery = ch.editorQuery(), initialInclude = mediaKindToInclude(ch.mediaKind),
            applyLabel = "Apply filter",
            onApply = { query, include ->
                val list = currentConfig.channels.toMutableList()
                list[idx] = list[idx].copy(query = query, mediaKind = includeToMediaKind(include))
                currentConfig = currentConfig.copy(channels = list)
                renderFilterSummary(container, idx)
            }
        )
    }
}

/** DEB-2850 (FR-3.3) — a row added after the list was ordered sorts after every row already in it, on an older backend too. */
private fun ChannelRowsConfig.nextItemOrder(): Int = (items.maxOfOrNull { it.order } ?: -1) + 1

/** DEB-2847 — the workbench's Include switch ("all" / "movies" / "series" / "musicvideos") and a stored
 *  `media_kind` ("MOVIE" / "SERIES" / "MUSIC_VIDEO" / null), mapped both ways for a collection. */
private fun includeToMediaKind(include: String): String? = when (include) { "movies" -> "MOVIE"; "series" -> "SERIES"; "musicvideos" -> "MUSIC_VIDEO"; else -> null }
private fun mediaKindToInclude(mediaKind: String?): String = when (mediaKind) { "MOVIE" -> "movies"; "SERIES" -> "series"; "MUSIC_VIDEO" -> "musicvideos"; else -> "all" }
private fun mediaKindLabel(mediaKind: String?): String? = when (mediaKind) { "MOVIE" -> "Movies"; "SERIES" -> "Series"; "MUSIC_VIDEO" -> "Music videos"; "HOME_VIDEO" -> "Home video"; else -> null }   // DEB-11097 (FR-5)

/** DEB-11097 (DEB-11072 FR-5) — the one line under the Layout choice. */
private fun layoutHint(timeline: Boolean): String =
    if (timeline) "Every video in this collection, in bands by the year it was recorded. Viewers can change the order and the bands on the page."
    else "A page hero and content rows, as on Home."

/** DEB-11097 (DEB-11072 FR-5) — the Timeline card's count of titles with no recorded date, linking to the Library's Home videos view filtered to them. */
private fun undatedLineHtml(n: Int): String =
    if (n == 0) "Every title in this collection has a recorded date."
    else "<b style=\"color:var(--ink)\">$n title${if (n == 1) "" else "s"}</b> in this collection ${if (n == 1) "has" else "have"} no recorded date. They show under Undated. " +
        "<a href=\"#/library?kind=HOME_VIDEO&amp;filter=no_recorded\">Show them in the Library →</a>"

/** Rich hero-items editor overlay: thumbnail rows + DnD reorder + search picker for adding. */
private fun openHeroEditorOverlay(
    container: Element,
    scope: CoroutineScope,
    heroItems: List<HeroConfig>,
    title: String,
    onSave: (List<HeroConfig>) -> Unit,
) {
    document.getElementById("hero-ov")?.remove()
    val ov = document.createElement("div") as HTMLElement
    ov.id = "hero-ov"
    ov.style.cssText = "position:fixed;inset:0;background:#000a;display:flex;align-items:center;justify-content:center;z-index:9000"
    val editItems = heroItems.toMutableList()

    fun rowHtml(i: Int, h: HeroConfig): String {
        val bg = heroGradient(h.itemId)
        val thumbStyle = heroThumbStyle(h, bg)
        val displayTitle = h.displayTitle?.ifBlank { null } ?: h.itemId.take(14)
        val displayMeta = h.displayMeta ?: ""
        val shortTitle = displayTitle.take(8) + if (displayTitle.length > 8) "…" else ""
        return """
            <div class="cfg-row" draggable="true" data-hov-i="$i" style="display:flex;align-items:center;gap:10px;margin-bottom:8px">
              <span class="drag-handle" style="cursor:grab;user-select:none;flex-shrink:0">⠿</span>
              <div style="${thumbStyle};width:76px;height:44px;border-radius:6px;flex:none;position:relative;overflow:hidden">
                <span style="position:absolute;left:5px;bottom:4px;font-weight:700;font-size:.62rem;color:#fff;text-shadow:0 1px 3px rgba(0,0,0,.8)">${shortTitle.htmlEsc()}</span>
              </div>
              <div style="flex:1;min-width:0">
                <div class="nm" style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap">${displayTitle.htmlEsc()}</div>
                <div class="src">${displayMeta.htmlEsc()}</div>
              </div>
              <button class="btn sm ghost btn-ico" data-hov-del="$i">✕</button>
            </div>
        """.trimIndent()
    }

    fun buildHtml(): String = """
        <div style="background:var(--fill);border-radius:14px;padding:24px;max-width:500px;width:100%;max-height:85vh;overflow:auto">
          <div style="display:flex;align-items:center;gap:10px;margin-bottom:16px">
            <b>${title.htmlEsc()}</b><span class="spacer"></span>
            <button id="hero-ov-close" class="btn sm ghost btn-ico">✕</button>
          </div>
          <div id="hero-ov-list">
            ${if (editItems.isEmpty()) """<p class="tiny muted" style="padding:4px 0 12px">No items yet — click Add to pick from your library.</p>"""
              else editItems.mapIndexed { i, h -> rowHtml(i, h) }.joinToString("")}
          </div>
          <button id="hero-ov-add" class="btn sm ghost" style="margin-bottom:16px">⊕ Add item</button>
          <div style="display:flex;justify-content:flex-end;gap:8px">
            <button id="hero-ov-cancel" class="btn sm ghost">Cancel</button>
            <button id="hero-ov-save" class="btn primary">Save hero items</button>
          </div>
        </div>
    """.trimIndent()

    fun rewire() {
        ov.querySelector("#hero-ov-close")?.addEventListener("click") { _ -> ov.remove() }
        ov.querySelector("#hero-ov-cancel")?.addEventListener("click") { _ -> ov.remove() }
        ov.querySelector("#hero-ov-save")?.addEventListener("click") { _ ->
            onSave(editItems.toList()); ov.remove()
        }
        ov.querySelector("#hero-ov-add")?.addEventListener("click") { _ ->
            openItemSearchPicker(scope) { picked ->
                val kindStr = if (picked.kind.name == "TV_SHOW") "Series" else "Film"
                val meta = listOfNotNull(kindStr, picked.network ?: picked.studio, picked.year?.toString()).joinToString(" · ")
                val itemId = picked.jellyfinId ?: picked.id
                if (editItems.none { it.itemId == itemId }) {
                    editItems.add(HeroConfig(itemId = itemId, enabled = true,
                        displayTitle = picked.title, displayMeta = meta, displayBackdrop = picked.backdropPath))
                }
                ov.innerHTML = buildHtml(); rewire()
            }
        }
        for (j in editItems.indices) {
            ov.querySelector("[data-hov-del='$j']")?.addEventListener("click") { _ ->
                editItems.removeAt(j); ov.innerHTML = buildHtml(); rewire()
            }
        }
        val listEl = ov.querySelector("#hero-ov-list") as? HTMLElement ?: return
        var dragFrom = -1
        fun clearH() {
            val nl = listEl.querySelectorAll("[data-hov-i]")
            for (j in 0 until nl.length) (nl.item(j) as? HTMLElement)?.classList?.remove("dragging", "drop-before", "drop-after")
        }
        listEl.addEventListener("dragstart") { e ->
            val row = (e.target as? HTMLElement)?.closest("[data-hov-i]") as? HTMLElement ?: return@addEventListener
            dragFrom = row.getAttribute("data-hov-i")?.toIntOrNull() ?: -1; row.classList.add("dragging")
        }
        listEl.addEventListener("dragend") { _ -> dragFrom = -1; clearH() }
        listEl.addEventListener("dragover") { e ->
            e.preventDefault()
            val row = (e.target as? HTMLElement)?.closest("[data-hov-i]") as? HTMLElement ?: return@addEventListener
            val toIdx = row.getAttribute("data-hov-i")?.toIntOrNull() ?: return@addEventListener
            clearH()
            if (toIdx != dragFrom) row.classList.add(if (toIdx < dragFrom) "drop-before" else "drop-after")
        }
        listEl.addEventListener("drop") { e ->
            e.preventDefault()
            val row = (e.target as? HTMLElement)?.closest("[data-hov-i]") as? HTMLElement ?: return@addEventListener
            val toIdx = row.getAttribute("data-hov-i")?.toIntOrNull() ?: return@addEventListener
            val fromIdx = dragFrom; dragFrom = -1
            if (fromIdx < 0 || fromIdx == toIdx) return@addEventListener
            val item = editItems.removeAt(fromIdx); editItems.add(toIdx, item)
            ov.innerHTML = buildHtml(); rewire()
        }
    }

    ov.innerHTML = buildHtml()
    document.body?.appendChild(ov)
    rewire()
}

/** Search-and-select overlay for picking a single media item from the library. */
private fun openItemSearchPicker(scope: CoroutineScope, onPick: (MediaItem) -> Unit) {
    document.getElementById("item-pick-ov")?.remove()
    val overlay = document.createElement("div") as HTMLElement
    overlay.id = "item-pick-ov"
    overlay.setAttribute("style", "position:fixed;inset:0;background:#000b;display:flex;align-items:center;justify-content:center;z-index:9500;padding:20px")
    overlay.innerHTML = """
        <div style="background:var(--fill);color:var(--ink);border:1px solid var(--line);border-radius:16px;padding:20px;width:min(520px,100%);box-shadow:var(--shadow);display:flex;flex-direction:column;gap:0;max-height:80vh">
          <div style="font-weight:700;font-size:1.05rem;margin-bottom:12px">Pick an item</div>
          <input id="item-pick-q" class="input" style="width:100%;margin-bottom:10px" placeholder="Search your library…" autocomplete="off">
          <div id="item-pick-results" style="flex:1;overflow-y:auto;min-height:80px;max-height:320px;display:flex;flex-direction:column;gap:4px"></div>
          <div style="display:flex;justify-content:flex-end;margin-top:14px;flex-shrink:0">
            <button id="item-pick-cancel" class="btn sm ghost">Cancel</button>
          </div>
        </div>
    """.trimIndent()
    document.body?.appendChild(overlay)

    val resultsDiv = overlay.querySelector("#item-pick-results") as? HTMLElement
    val qInput = overlay.querySelector("#item-pick-q") as? HTMLInputElement

    fun showResults(items: List<MediaItem>) {
        resultsDiv?.innerHTML = if (items.isEmpty())
            """<div class="tiny muted" style="padding:10px 2px">No results found.</div>"""
        else items.joinToString("") { item ->
            val bg = heroGradient(item.jellyfinId ?: item.id)
            val thumbStyle = backdropThumbStyle(item.backdropPath, item.jellyfinId ?: item.id, bg)
            val kindStr = if (item.kind.name == "TV_SHOW") "Series" else "Film"
            val meta = listOfNotNull(kindStr, item.network ?: item.studio, item.year?.toString()).joinToString(" · ")
            val pickId = item.jellyfinId ?: item.id
            val short = item.title.take(10) + if (item.title.length > 10) "…" else ""
            """<div data-ipick-jid="${pickId.htmlEsc()}" class="cfg-row" style="padding:10px 12px;cursor:pointer;gap:10px;flex-shrink:0;transition:background .1s">
                 <div style="$thumbStyle;width:76px;height:44px;border-radius:6px;flex:none;position:relative;overflow:hidden">
                   <span style="position:absolute;left:5px;bottom:4px;font-weight:700;font-size:.62rem;color:#fff;text-shadow:0 1px 3px rgba(0,0,0,.8)">${short.htmlEsc()}</span>
                 </div>
                 <div style="flex:1;min-width:0">
                   <div class="nm" style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap">${item.title.htmlEsc()}</div>
                   <div class="src">${meta.htmlEsc()}</div>
                 </div>
               </div>"""
        }
        val nodeList = resultsDiv?.querySelectorAll("[data-ipick-jid]") ?: return
        for (j in 0 until nodeList.length) {
            val el = nodeList.item(j) as? HTMLElement ?: continue
            val pickId = el.getAttribute("data-ipick-jid") ?: continue
            val item = items.firstOrNull { (it.jellyfinId ?: it.id) == pickId } ?: continue
            el.addEventListener("click") { _ -> overlay.remove(); onPick(item) }
        }
    }

    scope.launch { showResults(MediaApi.list(pageSize = 8)?.items ?: emptyList()) }
    var searchJob: Job? = null
    qInput?.addEventListener("input") { _ ->
        searchJob?.cancel()
        val q = qInput.value.trim()
        searchJob = scope.launch {
            delay(250)
            showResults(if (q.length >= 2) MediaApi.list(search = q, pageSize = 8)?.items ?: emptyList()
                        else MediaApi.list(pageSize = 8)?.items ?: emptyList())
        }
    }
    overlay.querySelector("#item-pick-cancel")?.addEventListener("click") { _ -> overlay.remove() }
}

private fun renderFilterSummary(container: Element, channelIdx: Int) {
    val host = container.querySelector("#ch-ed-filter-summary") as? HTMLElement ?: return
    val ch = currentConfig.channels.getOrNull(channelIdx)
    if (ch == null) { host.innerHTML = ""; return }
    val eq = ch.editorQuery()
    val kind = mediaKindLabel(ch.mediaKind)
    host.innerHTML = if (!eq.isLive()) {
        if (kind == null) """<span class="tiny muted">No filter — shows all content</span>"""
        else """<div style="font-size:.8rem;color:var(--ink-soft)">${kind.htmlEsc()} only</div>"""
    } else {
        val summary = groupSummary(eq.toWbGroup(), top = true)
        """<div style="font-size:.8rem;color:var(--ink-soft)">${(if (kind == null) summary else "$kind · $summary").htmlEsc()}</div>"""
    }
}

/** Inline filter workbench — renders condition rows directly into [host] without a modal. */
// ── Rows ──────────────────────────────────────────────────────────────────────

private fun RowKind.isSystem() = this == RowKind.CONTINUE || this == RowKind.NEWLY_ADDED

/** Phase 269 (FR-269-1) — the Recommended row's default size; the stored list is 50, *See all* shows them. */
private const val RECOMMENDED_DEFAULT_SHOWN = 20
private val RECOMMENDED_SHOWN_OPTIONS = listOf(10, 15, 20, 25, 30)

/** Phase 269 — the row's one line: what it is, how many it shows, and why it has no filter or order. */
private fun recommendedRowSource(r: RowConfig, limitAttr: String): String {
    val shown = r.limit ?: RECOMMENDED_DEFAULT_SHOWN
    val opts = RECOMMENDED_SHOWN_OPTIONS.joinToString("") { n -> """<option value="$n"${if (n == shown) " selected" else ""}>$n</option>""" }
    return """Each viewer's own list, rebuilt in the background &middot; shows <select $limitAttr class="row-limit-sel">$opts</select> of 50 (<i>See all</i> shows the rest) &middot; no filter or order: the list <i>is</i> the order"""
}

private fun systemRowSource(r: RowConfig): String = when (r.kind) {
    RowKind.CONTINUE -> "Continue + Next Up, merged"
    RowKind.NEWLY_ADDED -> when (r.mediaKind) {
        "MOVIE" -> "kind = movie · sort newest"
        "SERIES" -> "kind = series · sort newest"
        "MUSIC_VIDEO" -> "kind = music video · sort newest"
        else -> "movies + series combined · sort newest"
    }
    else -> ""
}

private val SYSTEM_ROW_DEFAULTS = listOf(
    RowConfig(id = "continue",  kind = RowKind.CONTINUE,    title = "Continue Watching", enabled = true, order = 0),
    RowConfig(id = "newly-all", kind = RowKind.NEWLY_ADDED, title = "Newly Added",       enabled = true, order = 1),
)

private fun normalizedRows(rows: List<RowConfig>): List<RowConfig> {
    val existingIds = rows.map { it.id }.toSet()
    val missing = SYSTEM_ROW_DEFAULTS.filter { it.id !in existingIds }
    if (missing.isEmpty()) return rows
    return (missing + rows).mapIndexed { i, r -> r.copy(order = i) }
}

// User request: Live TV's "On now" row used to be a separate card with its own numeric position
// input, split away from the row list it actually interleaves with — hard to see the full Home
// layout in one place. It's now a pinned pseudo-row IN the same draggable list as Continue Watching /
// Newly Added, exactly like those system rows: RowSlot merges currentConfig.rows with a synthetic
// LiveTv entry (only when liveTvHomeAvailable) at index onNowRowPosition — which needs no backend
// change at all, since that's already precisely how HomeScreen.kt (the Ravilo TV client) interprets
// onNowRowPosition: a splice-index into the *other* rows. Its position in the combined list IS the
// splice index; dragging it directly edits onNowRowPosition, no translation needed on save beyond
// "where did it end up" / "what are the real rows without it".
private sealed class RowSlot {
    data class Real(val row: RowConfig) : RowSlot()
    data object LiveTv : RowSlot()
}

private fun buildRowSlots(): List<RowSlot> {
    val real: List<RowSlot> = currentConfig.rows.map { RowSlot.Real(it) }
    if (!liveTvHomeAvailable) return real
    val pos = (currentConfig.liveTvHome?.onNowRowPosition ?: 0).coerceIn(0, real.size)
    return real.toMutableList().apply { add(pos, RowSlot.LiveTv) }
}

/**
 * Greys out (`off`) each *Hide titles tagged* sub-row to match the layout, without redrawing the list so an open picker
 * is not lost: the Continue one follows its own row's switch (DEB-1264 FR-7), the Newly Added one is off only when the
 * layout shows no Newly Added row at all (DEB-5003 FR-7).
 */
private fun syncHideTagsOff(sect: Element) {
    val rows = currentConfig.rows
    val continueId = rows.sortedBy { it.order }.firstOrNull { it.kind == RowKind.CONTINUE }?.id
    val newlyId = NewlyHideTags.hostRowId(rows)
    val newlyOff = NewlyHideTags.homeSubRowOff(rows, currentConfig.mergeNewlyAdded)
    for ((id, off) in listOf(continueId to (rows.firstOrNull { it.id == continueId }?.enabled == false), newlyId to newlyOff)) {
        if (id == null) continue
        (findHideTagsMount(sect, id)?.closest(".cfg-row") as? HTMLElement)?.classList?.toggle("off", off)
    }
}

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private fun monthDayWords(md: String): String? = dev.jellystructure.shared.tv.RowRotation.monthDay(md)?.let { "${MONTHS[it / 100 - 1]} ${it % 100}" }

/** DEB-9684 (FR-9, FR-11) — a Home row's yearly window and pool, in words, for its summary line (`· Dec 1 – Dec 31 · in Genres`). */
private fun rotationWords(r: RowConfig): String {
    val window = r.window?.let { w -> val a = monthDayWords(w.from); val b = monthDayWords(w.to); if (a != null && b != null) "$a – $b" else null }
    val pool = r.pool?.let { id -> currentConfig.rowPools.firstOrNull { it.id == id } }?.let { "in ${it.name.ifBlank { it.id }}" }
    return listOfNotNull(window, pool).joinToString(" · ").let { if (it.isEmpty()) "" else " · $it" }
}

/** DEB-9684 (FR-1, FR-11) — the Home rows header's rotation period and pool list. A pool's period is *layout*, 3 days or a week. */
private fun rotationHeaderHtml(): String {
    val days = currentConfig.rotationDays
    val pools = currentConfig.rowPools.mapIndexed { i, p ->
        fun opt(v: Int?, label: String) = """<option value="${v ?: ""}"${if (p.everyDays == v) " selected" else ""}>$label</option>"""
        """<div style="display:flex;gap:8px;align-items:center;flex-wrap:wrap;margin-top:6px"><input class="input input-fs84" data-pool-name="$i" value="${p.name.htmlEsc()}" placeholder="Pool name" style="width:150px">
          <span class="tiny muted">Show</span><input class="input input-fs84" type="number" min="1" max="10" data-pool-shows="$i" value="${p.shows}" style="width:60px">
          <span class="tiny muted">at least</span><input class="input input-fs84" type="number" min="1" max="30" data-pool-min="$i" value="${p.minTitles}" style="width:64px"><span class="tiny muted">titles, every</span>
          <select data-pool-every="$i">${opt(null, "layout")}${opt(3, "3 days")}${opt(7, "week")}</select>
          <button class="btn sm ghost btn-ico" data-pool-del="$i" style="color:var(--bad)">&#x2715;</button></div>"""
    }.joinToString("")
    return """<div class="box flat" style="border:1px solid var(--line);border-radius:8px;padding:12px 14px;margin-bottom:14px">
      <label style="display:flex;align-items:center;gap:10px;font-size:.9rem"><b>Rotating rows change</b>
        <select id="rotation-days"><option value="3"${if (days == 3) " selected" else ""}>every 3 days</option><option value="7"${if (days == 7) " selected" else ""}>every week</option></select></label>
      <div class="tiny muted" style="margin-top:3px">Rows in a pool show a few at a time, a different few each period, and rows sorted <i>Rotates</i> get a new order each period. Each viewer gets their own mix.</div>
      $pools
      <button id="pool-add" class="btn sm ghost" style="margin-top:8px">+ Add pool</button></div>"""
}

private fun renderRows(container: Element) {
    val sect = container.querySelector("#sect-rows") ?: return
    val merging = currentConfig.mergeNewlyAdded
    val mergeChecked = if (merging) " checked" else ""

    val normalRows = normalizedRows(currentConfig.rows)
    if (normalRows.size != currentConfig.rows.size) currentConfig = currentConfig.copy(rows = normalRows)

    val slots = buildRowSlots()
    val placement = currentConfig.liveTvHome ?: dev.jellystructure.shared.tv.LiveTvHomePlacement()
    // DEB-1264 (FR-3, FR-7) — the admin offers one list; a layout with several Continue rows gets it on the first in order.
    val hideTagsRowId = currentConfig.rows.sortedBy { it.order }.firstOrNull { it.kind == RowKind.CONTINUE }?.id
    // DEB-5003 (FR-3, FR-7) — and the layout's one Newly Added list on the first Newly Added row in order, on or off.
    val newlyTagsRowId = NewlyHideTags.hostRowId(currentConfig.rows)
    val newlyTagsOff = NewlyHideTags.homeSubRowOff(currentConfig.rows, merging)

    val rows = slots.mapIndexed { i, slot ->
        if (slot is RowSlot.LiveTv) {
            val checked = if (placement.showOnNowRow) " checked" else ""
            val showLabel = if (placement.showOnNowRow) "show" else "hidden"
            val toggleHtml = """<label style="display:flex;align-items:center;gap:4px;font-size:.8rem;white-space:nowrap;cursor:pointer"><span class="muted tiny">$showLabel</span><span class="toggle${if (placement.showOnNowRow) " on" else ""}" data-row-toggle="$i" style="margin-left:4px"></span><input type="checkbox" data-row-enabled="$i"$checked style="display:none"></label>"""
            return@mapIndexed """<div class="cfg-row cr-row" draggable="true" data-row-i="$i"><span class="grab" style="cursor:grab;user-select:none;flex-shrink:0">&#x2807;</span><span class="badge ok" style="flex:none;font-size:.65rem">system</span><div class="cr-main"><div class="nm">Live TV — On now</div><div class="src">Currently-airing channel tiles · connection &amp; lineup on the <a href="#/livetv">Live TV</a> page</div></div><div class="cr-ctl">$toggleHtml</div></div>"""
        }
        val r = (slot as RowSlot.Real).row
        val system = r.kind.isSystem()
        // Only grey out typed NEWLY_ADDED rows (MOVIE/SERIES) when merge is ON — they're superseded.
        // The all-media (mediaKind=null) row is always active: it shows as 1 row (merge ON) or 2 (OFF).
        val isMergedOut = merging && r.kind == RowKind.NEWLY_ADDED && r.mediaKind != null
        val rowOpacity = if (isMergedOut) "opacity:0.45;" else ""
        val showChecked = if (r.enabled) " checked" else ""
        val showLabel = if (r.enabled) "show" else "hidden"
        val toggleHtml = """<label style="display:flex;align-items:center;gap:4px;font-size:.8rem;white-space:nowrap;cursor:pointer"><span class="muted tiny">$showLabel</span><span class="toggle${if (r.enabled) " on" else ""}" data-row-toggle="$i" style="margin-left:4px"></span><input type="checkbox" data-row-enabled="$i"$showChecked style="display:none"></label>"""

        if (system) {
            val srcLine = systemRowSource(r)
            val name = r.title?.takeIf { it.isNotBlank() } ?: defaultRowTitle(r.kind, r.mediaKind)
            // DEB-1264 (FR-7) — the first Continue Watching row carries the "Hide titles tagged" sub-row; `hascond` lets it
            // wrap onto its own line and `off` hides it (the tags are kept) while the row is switched off.
            val hasTags = r.id == hideTagsRowId
            // DEB-5003 (FR-7) — the Newly Added sub-row is `off` only when the layout shows no Newly Added row at all.
            val hasNewlyTags = r.id == newlyTagsRowId
            val rowCls = "cfg-row cr-row" + (if (hasTags || hasNewlyTags) " hascond" else "") +
                (if ((hasTags && !r.enabled) || (hasNewlyTags && newlyTagsOff)) " off" else "")
            """<div class="$rowCls" draggable="true" data-row-i="$i" style="${rowOpacity}transition:opacity .2s"><span class="grab" style="cursor:grab;user-select:none;flex-shrink:0">&#x2807;</span><span class="badge ok" style="flex:none;font-size:.65rem">system</span><div class="cr-main"><div class="nm">${name.htmlEsc()}</div>${if (srcLine.isNotEmpty()) """<div class="src">${srcLine.htmlEsc()}</div>""" else ""}</div><div class="cr-ctl">$toggleHtml</div>${if (hasTags) hideTagsMountHtml(r.id) else ""}${if (hasNewlyTags) hideTagsMountHtml(r.id) else ""}</div>"""
        } else if (r.kind == RowKind.RECOMMENDED) {
            val name = r.title?.takeIf { it.isNotBlank() } ?: defaultRowTitle(r.kind)
            """<div class="cfg-row cr-row" draggable="true" data-row-i="$i" style="${rowOpacity}transition:opacity .2s"><span class="grab" style="cursor:grab;user-select:none;flex-shrink:0">&#x2807;</span><span class="badge ok" style="flex:none;font-size:.65rem">for you</span><div class="cr-main"><input class="input input-fs84 cr-ttl" style="padding:3px 8px;height:auto" placeholder="Row title" value="${name.htmlEsc()}" data-row-title="$i"><div class="src" style="margin-top:3px">${recommendedRowSource(r, "data-row-limit=\"$i\"")}</div></div><div class="cr-ctl">$toggleHtml<button class="btn sm ghost btn-ico" data-row-del="$i" style="color:var(--bad)">&#x2715;</button></div></div>"""
        } else {
            val badgeLabel = if (r.kind == RowKind.GENRE) "genre" else "filter"
            val eq = r.effectiveQuery()
            // Phase 225 (FR-225-10) — the order in words, appended only when it differs from the default.
            val orderWords = (dev.jellystructure.shared.tv.RowOrder.summary(r, currentConfig.rotationDays) + rotationWords(r)).takeIf { it.isNotEmpty() }?.let { " · $it".replace(" ·  · ", " · ") }.orEmpty()   // DEB-9684 (FR-9, FR-10)
            val condSrc = (if (eq.isLive()) groupSummary(eq.toWbGroup(), top = true) else "No filter — shows all media") + orderWords
            val name = r.title?.takeIf { it.isNotBlank() } ?: "Custom row"
            """<div class="cfg-row cr-row" draggable="true" data-row-i="$i" style="${rowOpacity}transition:opacity .2s"><span class="grab" style="cursor:grab;user-select:none;flex-shrink:0">&#x2807;</span><span class="badge info" style="flex:none;font-size:.65rem">$badgeLabel</span><div class="cr-main"><input class="input input-fs84 cr-ttl" style="padding:3px 8px;height:auto" placeholder="Row title" value="${name.htmlEsc()}" data-row-title="$i"><div class="src" style="margin-top:3px">${condSrc.htmlEsc()}${franchiseCountSlot(r)}</div></div><div class="cr-ctl"><button class="btn sm ghost" data-row-edit="$i" style="white-space:nowrap">Edit filter</button>$toggleHtml<button class="btn sm ghost btn-ico" data-row-del="$i" style="color:var(--bad)">&#x2715;</button></div></div>"""
        }
    }.joinToString("")

    sect.innerHTML = """
        <div class="card" style="padding:18px 20px;margin-bottom:18px">
          <div style="font-weight:600;margin-bottom:10px">Content rows</div>
          <p style="font-size:.82rem;color:var(--ink-soft);margin-bottom:14px">The vertical stack on Home. System rows can be hidden and reordered but not removed.${if (liveTvHomeAvailable) """ Live TV's "On now" row is pinned into the same list, same as Continue Watching / Newly Added — connection, the channel lineup and the guide live on the <a href="#/livetv">Live TV</a> page.""" else ""}</p>
          <div class="box flat" style="background:var(--hi-soft);border:1px solid rgba(255,180,0,.25);border-radius:8px;padding:12px 14px;margin-bottom:14px">
            <label style="display:flex;align-items:center;gap:10px;font-size:.9rem;cursor:pointer">
              <input type="checkbox" id="merge-newly-added"$mergeChecked>
              <div><b>Merge newly added</b> <span style="font-size:.8rem;color:var(--ink-soft)">&mdash; ${if (merging) "one combined row (all media)" else "two rows: Movies + Series"}</span>
                <div class="tiny muted" style="margin-top:3px">ON: one "Newly Added" row for all media. OFF: separate "Movies — Newly Added" and "Series — Newly Added" rows. Applies to Home and to collections set to "Same as Home"; each collection can override this in its own editor.</div></div>
            </label>
          </div>
          ${rotationHeaderHtml()}
          <div id="row-list">$rows</div>
          <button id="row-add" class="btn sm ghost" style="margin-top:6px">+ Add row</button>
          ${if (currentConfig.rows.none { it.kind == RowKind.RECOMMENDED }) """<button id="row-add-rec" class="btn sm ghost" style="margin-top:6px" title="Each viewer's own list, built in the background from what they watch">+ Recommended for you</button>""" else ""}
          ${if (liveTvHomeAvailable) """
          <label style="display:flex;align-items:center;gap:10px;font-size:.85rem;margin-top:14px;padding-top:14px;border-top:1px solid var(--line)">
            <input type="checkbox" id="livetv-home-collection"${if (placement.showCollection) " checked" else ""}>
            Also show a Live TV collection in the Collections rail
          </label>
          """ else ""}
        </div>
    """.trimIndent()

    rcScope?.let { fillFranchiseCounts(sect, it, currentConfig.rows, null) }
    sect.querySelectorAll("[data-row-toggle]").let { toggles ->
        for (k in 0 until toggles.length) {
            val tog = toggles.item(k) as? HTMLElement ?: continue
            val idx = tog.getAttribute("data-row-toggle") ?: continue
            tog.addEventListener("click") { ev ->
                // The toggle sits inside a <label> that owns the checkbox: without this the label's own activation flips the
                // checkbox a second time, so a row could be switched off but never on, and Save read the stale value.
                ev.preventDefault()
                val cb = sect.querySelector("[data-row-enabled='$idx']") as? HTMLInputElement ?: return@addEventListener
                cb.checked = !cb.checked; tog.classList.toggle("on", cb.checked)
                val lbl = tog.previousElementSibling as? HTMLElement; lbl?.textContent = if (cb.checked) "show" else "hidden"
                collectConfig(container); renderPreview(container)
                syncHideTagsOff(sect)   // DEB-1264 (FR-7), DEB-5003 (FR-7)
            }
        }
    }
    // DEB-1264 (FR-7..FR-9) — the list is edited in the unsaved layout and rides the existing Save, like a row toggle.
    // DEB-5003 (FR-7) — the Newly Added list is a second, independent mount; each is picked by its row's id.
    for (rowId in listOfNotNull(hideTagsRowId, newlyTagsRowId)) {
        val host = findHideTagsMount(sect, rowId) ?: continue
        mountHideTags(host, rcScope ?: continue,
            tags = { currentConfig.rows.firstOrNull { it.id == rowId }?.hideTags.orEmpty() },
            onChange = { next -> currentConfig = currentConfig.copy(rows = currentConfig.rows.map { if (it.id == rowId) it.copy(hideTags = next) else it }) })
    }
    sect.querySelector("#merge-newly-added")?.addEventListener("change") { _ ->
        val checked = (sect.querySelector("#merge-newly-added") as? HTMLInputElement)?.checked ?: false
        structural(container, { currentConfig = currentConfig.copy(mergeNewlyAdded = checked) }, ::renderRows)
    }
    // DEB-9684 (FR-1, FR-11) — the rotation period and the pools ride the unsaved layout like any other edit.
    sect.querySelector("#rotation-days")?.addEventListener("change") { _ ->
        val v = (sect.querySelector("#rotation-days") as? HTMLSelectElement)?.value?.toIntOrNull() ?: 3
        structural(container, { currentConfig = currentConfig.copy(rotationDays = v) }, ::renderRows)
        renderHeroes(container)   // DEB-9684 (FR-13) — the rotating picks' line names the period
    }
    sect.querySelector("#pool-add")?.addEventListener("click") { _ ->
        structural(container, { currentConfig = currentConfig.copy(rowPools = currentConfig.rowPools + dev.jellystructure.shared.tv.RowPool(id = genId("pool"), name = "Pool ${currentConfig.rowPools.size + 1}")) }, ::renderRows)
    }
    fun editPool(attr: String, change: (dev.jellystructure.shared.tv.RowPool, String) -> dev.jellystructure.shared.tv.RowPool, rerender: Boolean = false) {
        val els = sect.querySelectorAll("[$attr]")
        for (k in 0 until els.length) {
            val el = els.item(k) as? HTMLElement ?: continue
            val i = el.getAttribute(attr)?.toIntOrNull() ?: continue
            el.addEventListener(if (el is HTMLSelectElement) "change" else "input") { _ ->
                val v = (el as? HTMLInputElement)?.value ?: (el as? HTMLSelectElement)?.value ?: ""
                val next = currentConfig.rowPools.mapIndexed { j, p -> if (j == i) change(p, v) else p }
                if (rerender) structural(container, { currentConfig = currentConfig.copy(rowPools = next) }, ::renderRows) else currentConfig = currentConfig.copy(rowPools = next)
            }
        }
    }
    editPool("data-pool-name", { p, v -> p.copy(name = v) })
    editPool("data-pool-shows", { p, v -> p.copy(shows = v.toIntOrNull() ?: p.shows) })
    editPool("data-pool-min", { p, v -> p.copy(minTitles = v.toIntOrNull() ?: p.minTitles) })
    editPool("data-pool-every", { p, v -> p.copy(everyDays = v.toIntOrNull()) })
    val poolDels = sect.querySelectorAll("[data-pool-del]")
    for (k in 0 until poolDels.length) {
        val el = poolDels.item(k) as? HTMLElement ?: continue
        el.addEventListener("click") { _ ->
            val i = el.getAttribute("data-pool-del")?.toIntOrNull() ?: return@addEventListener
            val gone = currentConfig.rowPools.getOrNull(i)?.id
            // FR-12 — a pool deleted here clears `pool` from its members in the same save.
            structural(container, { currentConfig = currentConfig.copy(rowPools = currentConfig.rowPools.filterIndexed { j, _ -> j != i }, rows = currentConfig.rows.map { if (it.pool == gone) it.copy(pool = null) else it }) }, ::renderRows)
        }
    }
    // Phase 269 (FR-269-1) — the Recommended row: no workbench, it takes no conditions, sort or hand-picks.
    sect.querySelector("#row-add-rec")?.addEventListener("click") { _ ->
        structural(container, {
            currentConfig = currentConfig.copy(rows = currentConfig.rows +
                RowConfig(id = genId("row"), kind = RowKind.RECOMMENDED, title = defaultRowTitle(RowKind.RECOMMENDED), limit = RECOMMENDED_DEFAULT_SHOWN))
        }, ::renderRows)
    }
    sect.querySelector("#row-add")?.addEventListener("click") { _ ->
        val scope = rcScope ?: return@addEventListener
        openWorkbench(scope, "New content row", viewer = currentUserId, applyLabel = "Add row",
            orderRow = RowConfig(id = "", kind = RowKind.CUSTOM),   // Phase 225
            orderPools = currentConfig.rowPools, orderRotationDays = currentConfig.rotationDays,
            onApply = { query, include ->
                val label = wbDefaultName(query) ?: "Custom row"
                val mediaKind = when (include) { "movies" -> "MOVIE"; "series" -> "SERIES"; "musicvideos" -> "MUSIC_VIDEO"; else -> null }
                structural(container, {
                    currentConfig = currentConfig.copy(rows = currentConfig.rows +
                        workbenchOrderResult().let { o -> RowConfig(id = genId("row"), kind = RowKind.CUSTOM, title = label, mediaKind = mediaKind, query = query, sort = o.sort, pinned = o.pinned, limit = o.limit, splitBy = o.splitBy, pool = o.pool, window = o.window) })
                }, ::renderRows)
            })
    }
    // Combined-list drag reorder — the Live TV pseudo-slot moves through the exact same mechanism as
    // any real row; its position in the reordered list directly becomes onNowRowPosition (a splice
    // index into the *other* rows, which is precisely what's left once the LiveTv entry is filtered
    // back out — no translation needed beyond "where did it end up").
    wireDragReorder(container, sect, "row", "row-list",
        get = { slots }, set = { newSlots ->
            val newRows = newSlots.filterIsInstance<RowSlot.Real>().mapIndexed { j, s -> s.row.copy(order = j) }
            val newPos = newSlots.indexOfFirst { it is RowSlot.LiveTv }
            currentConfig = currentConfig.copy(
                rows = newRows,
                liveTvHome = if (liveTvHomeAvailable && newPos >= 0)
                    placement.copy(onNowRowPosition = newPos)
                else currentConfig.liveTvHome,
            )
        }, ::renderRows)
    // Delete/edit are keyed by the row's own stable id, not its position in the combined slots list
    // (that index shifts depending on where the Live TV pseudo-slot happens to sit).
    for (slot in slots) {
        if (slot !is RowSlot.Real) continue
        val rowId = slot.row.id
        val i = slots.indexOf(slot)
        sect.querySelector("[data-row-del='$i']")?.addEventListener("click") { _ ->
            structural(container, {
                currentConfig = currentConfig.copy(rows = currentConfig.rows.filterNot { it.id == rowId })
            }, ::renderRows)
        }
        sect.querySelector("[data-row-edit='$i']")?.addEventListener("click") { _ ->
            val scope = rcScope ?: return@addEventListener
            val r = currentConfig.rows.find { it.id == rowId } ?: return@addEventListener
            val include = when (r.mediaKind) { "MOVIE" -> "movies"; "SERIES" -> "series"; "MUSIC_VIDEO" -> "musicvideos"; else -> "all" }
            openWorkbench(scope, "Edit row — ${(r.title ?: "custom row")}", viewer = currentUserId,
                initialQuery = r.effectiveQuery(), initialInclude = include, applyLabel = "Update row",
                orderRow = r,   // Phase 225
                orderPools = currentConfig.rowPools, orderRotationDays = currentConfig.rotationDays,
                onApply = { query, inc ->
                    val mediaKind = when (inc) { "movies" -> "MOVIE"; "series" -> "SERIES"; "musicvideos" -> "MUSIC_VIDEO"; else -> null }
                    structural(container, {
                        currentConfig = currentConfig.copy(rows = currentConfig.rows.map {
                            if (it.id == rowId) workbenchOrderResult().let { o -> it.copy(kind = RowKind.CUSTOM, query = query, mediaKind = mediaKind, sort = o.sort, pinned = o.pinned, limit = o.limit, splitBy = o.splitBy, pool = o.pool, window = o.window) } else it
                        })
                    }, ::renderRows)
                })
        }
    }
}

// ── Reorder helpers ─────────────────────────────────────────────────────────────

// ── Request / Seerr discover feeds (Phase 137 — replaces R50's chart-list Top 10) ────────────────

private fun renderDiscover(container: Element) {
    val sect = container.querySelector("#sect-discover") ?: return
    val d = currentConfig.discover
    val enabledChecked = if (d.enabled) " checked" else ""
    val canReqChecked = if (d.canRequest) " checked" else ""

    val rows = d.feeds.mapIndexed { i, feed ->
        val meta = seerrEndpointMeta(feed.endpoint)
        // Phase 274 (FR-274-15) — the viewer's own suggestions: no parameter to pick, and a row that differs per viewer.
        val sub = if (feed.suggested) "From this viewer's watching · no genre or studio to pick — their own history is the parameter. " +
            "The preview is schematic; a viewer with no history gets no row, and a kids profile only rated films its age allows."
        else buildString {
            append(meta.group).append(" · ").append(meta.label)
            if (!feed.param.isNullOrBlank()) append(" · ").append(feed.param)
        }
        val offCls = if (!feed.visible) " off" else ""
        """
        <div class="cfg-row$offCls" draggable="true" data-req-i="$i" style="display:flex;align-items:center;gap:8px;margin-bottom:8px">
          <span class="drag-handle" style="cursor:grab;user-select:none;flex-shrink:0">⠿</span>
          <span class="badge" style="flex:none;font-size:.62rem">${seerrKindBadge(feed.kind)}</span>
          <div style="flex:1">
            <div style="font-size:.9rem">${feed.name.htmlEsc()}</div>
            <div class="tiny muted">${sub.htmlEsc()}</div>
          </div>
          <span class="muted tiny">show</span>
          <span class="toggle${if (feed.visible) " on" else ""}" data-req-vistoggle="$i" style="cursor:pointer"></span>
          <button class="btn sm ghost btn-ico" data-req-del="$i">✕</button>
        </div>
        """.trimIndent()
    }.joinToString("")

    val groupedOptions = """<optgroup label="From this viewer's watching"><option value="$SUGGESTED_FEED">Suggested for you</option></optgroup>""" +
        SEERR_ENDPOINTS.groupBy { it.group }.entries.joinToString("") { (group, metas) ->
        """<optgroup label="${group.htmlEsc()}">${metas.joinToString("") { m ->
            """<option value="${m.endpoint.name}">${m.label.htmlEsc()}</option>"""
        }}</optgroup>"""
    }

    sect.innerHTML = """
        <div class="card" style="padding:18px 20px;margin-bottom:18px">
          <div style="display:flex;align-items:center;gap:8px;margin-bottom:6px">
            <div style="font-weight:600">Request</div>
            <span class="badge info" style="font-size:.6rem">Jellyseerr</span>
            <span style="flex:1"></span>
            <label style="display:flex;align-items:center;gap:6px;font-size:.85rem"><input type="checkbox" id="top10-enable"$enabledChecked> show this tab</label>
          </div>
          <p style="font-size:.82rem;color:var(--ink-soft);margin-bottom:12px">
            Powered by the Seerr server connected in <a href="#/settings?tab=downloads">Settings → Download tools</a>.
            Each row below is a Seerr discover feed — browse the catalogue and request what's missing; requests
            &amp; approvals are handled by Seerr, then the title is organised by Jellystructure.
          </p>
          <div id="top10-body" style="display:grid;gap:12px">
            <label style="display:flex;align-items:center;gap:10px;font-size:.9rem">
              <input type="checkbox" id="top10-canrequest"$canReqChecked>
              Allow this user to request downloads <span class="tiny muted">(admins always can)</span>
            </label>
            <div>
              <div class="row center" style="margin-bottom:6px">
                <div style="font-size:.85rem;font-weight:500">Rows shown in Request</div>
                <span class="spacer"></span>
                <span class="tiny muted">drag to reorder</span>
              </div>
              <div id="t10-list">$rows</div>
              <div style="position:relative;margin-top:8px">
                <button id="req-add-btn" class="btn sm ghost">＋ Add row</button>
                <!-- Bug fix: .card sets backdrop-filter, which creates its own CSS stacking context —
                     that traps this popover's z-index below a LATER sibling card no matter how high
                     it's set, once the popover extends past the Request card's bottom edge. Anchoring
                     upward (bottom, not top) keeps it entirely within this card's own bounds instead. -->
                <div id="req-addmenu" class="req-addmenu" style="display:none;position:absolute;right:0;bottom:calc(100% + 6px);z-index:30;width:284px;padding:10px;border-radius:12px;background:var(--fill);border:1px solid var(--line-2);box-shadow:0 18px 50px rgba(0,0,0,.45)">
                  <select id="req-add-endpoint" class="input input-fs85" style="width:100%;margin-bottom:8px">
                    <option value="">Choose a feed…</option>
                    $groupedOptions
                  </select>
                  <div id="req-add-fields" style="display:none">
                    <!-- Phase 138 — genre/studio/network get a dropdown/search picker instead of a raw
                         TMDB id text field; #req-add-param stays a single hidden carrier so the confirm
                         handler below is unchanged regardless of which widget set it. -->
                    <div class="field" id="req-add-lang-wrap" style="margin-bottom:8px;display:none">
                      <label id="req-add-param-label" class="tiny">Value</label>
                      <input id="req-add-lang-input" class="input" style="width:100%">
                    </div>
                    <div class="field" id="req-add-genre-wrap" style="margin-bottom:8px;display:none">
                      <label class="tiny">Genre</label>
                      <select id="req-add-genre-select" class="input input-fs85" style="width:100%;"><option value="">Loading…</option></select>
                    </div>
                    <div class="field" id="req-add-picker-wrap" style="margin-bottom:8px;display:none">
                      <label id="req-add-picker-label" class="tiny">Studio</label>
                      <input id="req-add-picker-search" class="input input-fs85" style="width:100%;margin-bottom:6px" placeholder="Search…" autocomplete="off">
                      <div id="req-add-picker-results" style="display:flex;flex-direction:column;gap:2px;max-height:220px;overflow-y:auto"></div>
                    </div>
                    <input type="hidden" id="req-add-param">
                    <div class="field" style="margin-bottom:8px"><label class="tiny">Display name</label><input id="req-add-name" class="input" style="width:100%"></div>
                    <button id="req-add-confirm" class="btn sm" style="width:100%">Add</button>
                  </div>
                </div>
              </div>
              ${if (d.feeds.isEmpty()) """<p class="tiny muted" style="margin-top:6px">No feeds added — this user's Request tab will be empty.</p>""" else ""}
            </div>
          </div>
        </div>
    """.trimIndent()

    wireDragReorder(container, sect, "req", "t10-list",
        get = { currentConfig.discover.feeds },
        set = { currentConfig = currentConfig.copy(discover = currentConfig.discover.copy(feeds = it)) },
        ::renderDiscover)
    for (i in d.feeds.indices) {
        sect.querySelector("[data-req-del='$i']")?.addEventListener("click") { _ ->
            structural(container, {
                val fs = currentConfig.discover.feeds.toMutableList(); fs.removeAt(i)
                currentConfig = currentConfig.copy(discover = currentConfig.discover.copy(feeds = fs))
            }, ::renderDiscover)
        }
        sect.querySelector("[data-req-vistoggle='$i']")?.addEventListener("click") { _ ->
            structural(container, {
                val fs = currentConfig.discover.feeds.toMutableList()
                fs[i] = fs[i].copy(visible = !fs[i].visible)
                currentConfig = currentConfig.copy(discover = currentConfig.discover.copy(feeds = fs))
            }, ::renderDiscover)
        }
    }

    val addBtn = sect.querySelector("#req-add-btn") as? HTMLElement
    val addMenu = sect.querySelector("#req-addmenu") as? HTMLElement
    addBtn?.addEventListener("click") { _ -> addMenu?.setPopup(addMenu.style.display == "none") }
    val endpointSel = sect.querySelector("#req-add-endpoint") as? HTMLSelectElement
    val fieldsEl = sect.querySelector("#req-add-fields") as? HTMLElement
    val paramLabelEl = sect.querySelector("#req-add-param-label") as? HTMLElement
    val paramInput = sect.querySelector("#req-add-param") as? HTMLInputElement
    val nameInput = sect.querySelector("#req-add-name") as? HTMLInputElement
    val langWrap = sect.querySelector("#req-add-lang-wrap") as? HTMLElement
    val langInput = sect.querySelector("#req-add-lang-input") as? HTMLInputElement
    val genreWrap = sect.querySelector("#req-add-genre-wrap") as? HTMLElement
    val genreSelect = sect.querySelector("#req-add-genre-select") as? HTMLSelectElement
    val pickerWrap = sect.querySelector("#req-add-picker-wrap") as? HTMLElement
    val pickerLabelEl = sect.querySelector("#req-add-picker-label") as? HTMLElement
    val pickerSearchInput = sect.querySelector("#req-add-picker-search") as? HTMLInputElement
    val pickerResultsEl = sect.querySelector("#req-add-picker-results") as? HTMLElement

    fun closeAddMenu() {
        addMenu?.setPopup(false)
        fieldsEl?.style?.display = "none"
        if (endpointSel != null) endpointSel.value = ""
    }

    fun pickerRowHtml(item: PickerOption): String {
        val logoHtml = item.logoPath?.let {
            """<img src="https://image.tmdb.org/t/p/w92$it" style="max-width:100%;max-height:100%;object-fit:contain">"""
        } ?: """<span style="font-size:.6rem;color:#666">—</span>"""
        return """<div data-pick-id="${item.id}" class="cfg-row" style="padding:6px 8px;cursor:pointer;gap:8px">
            <div style="width:34px;height:22px;flex:none;display:flex;align-items:center;justify-content:center;background:#fff;border-radius:4px;overflow:hidden">$logoHtml</div>
            <div style="font-size:.85rem;flex:1">${item.name.htmlEsc()}</div>
          </div>"""
    }
    fun showPickerResults(items: List<PickerOption>) {
        pickerResultsEl?.innerHTML = if (items.isEmpty())
            """<div class="tiny muted" style="padding:8px 2px">No results.</div>"""
        else items.joinToString("") { pickerRowHtml(it) }
        val nodeList = pickerResultsEl?.querySelectorAll("[data-pick-id]") ?: return
        for (j in 0 until nodeList.length) {
            val el = nodeList.item(j) as? HTMLElement ?: continue
            val idStr = el.getAttribute("data-pick-id") ?: continue
            val item = items.firstOrNull { it.id.toString() == idStr } ?: continue
            el.addEventListener("click") { _ ->
                val all = pickerResultsEl.querySelectorAll("[data-pick-id]")
                for (k in 0 until all.length) (all.item(k) as? HTMLElement)?.setAttribute("style", "padding:6px 8px;cursor:pointer;gap:8px")
                el.setAttribute("style", "padding:6px 8px;cursor:pointer;gap:8px;background:var(--hi-soft)")
                if (paramInput != null) paramInput.value = item.id.toString()
                if (nameInput != null) nameInput.value = item.name
            }
        }
    }

    var loadedGenres: List<PickerOption> = emptyList()
    var pickerKind: String? = null   // "studio" (live TMDB search) | "network" (client-filter over the curated list — TMDB has no network search)
    var networkCache: List<PickerOption> = emptyList()
    var pickerSearchJob: Job? = null

    endpointSel?.addEventListener("change") { _ ->
        // Phase 274 / R320 — stored as an existing endpoint plus `suggested`, so no installed app meets a new enum value.
        if (endpointSel.value == SUGGESTED_FEED) {
            structural(container, {
                val fs = currentConfig.discover.feeds + SeerrFeed(
                    id = genId("feed"), kind = SeerrFeedKind.MOVIE, endpoint = SeerrDiscoverEndpoint.TRENDING, param = null,
                    name = "Suggested for you", suggested = true,
                )
                currentConfig = currentConfig.copy(discover = currentConfig.discover.copy(feeds = fs))
            }, ::renderDiscover)
            closeAddMenu()
            return@addEventListener
        }
        val chosen = runCatching { SeerrDiscoverEndpoint.valueOf(endpointSel.value) }.getOrNull()
        if (chosen == null) { fieldsEl?.style?.display = "none"; return@addEventListener }
        val meta = seerrEndpointMeta(chosen)
        if (!chosen.needsParam) {
            structural(container, {
                val fs = currentConfig.discover.feeds + SeerrFeed(
                    id = genId("feed"), kind = meta.kind, endpoint = chosen, param = null, name = meta.label,
                )
                currentConfig = currentConfig.copy(discover = currentConfig.discover.copy(feeds = fs))
            }, ::renderDiscover)
            closeAddMenu()
            return@addEventListener
        }
        fieldsEl?.style?.display = "block"
        if (paramInput != null) paramInput.value = ""
        if (nameInput != null) nameInput.value = ""
        langWrap?.style?.display = "none"
        genreWrap?.style?.display = "none"
        pickerWrap?.style?.display = "none"
        pickerKind = null
        val scope = rcScope
        when (chosen) {
            SeerrDiscoverEndpoint.MOVIES_LANGUAGE, SeerrDiscoverEndpoint.TV_LANGUAGE -> {
                langWrap?.style?.display = "block"
                paramLabelEl?.textContent = meta.paramLabel
                if (langInput != null) langInput.value = ""
            }
            SeerrDiscoverEndpoint.MOVIES_GENRE, SeerrDiscoverEndpoint.TV_GENRE -> {
                genreWrap?.style?.display = "block"
                genreSelect?.innerHTML = """<option value="">Loading…</option>"""
                val kind = if (chosen == SeerrDiscoverEndpoint.TV_GENRE) "tv" else "movie"
                scope?.launch {
                    val genres = runCatching { RaviloApi.getSeerrGenres(kind) }.getOrDefault(emptyList())
                    loadedGenres = genres
                    genreSelect?.innerHTML = """<option value="">Choose a genre…</option>""" +
                        genres.joinToString("") { g -> """<option value="${g.id}">${g.name.htmlEsc()}</option>""" }
                }
            }
            SeerrDiscoverEndpoint.MOVIES_STUDIO -> {
                pickerWrap?.style?.display = "block"
                pickerKind = "studio"
                pickerLabelEl?.textContent = "Studio"
                if (pickerSearchInput != null) pickerSearchInput.value = ""
                pickerResultsEl?.innerHTML = """<div class="tiny muted" style="padding:8px 2px">Loading…</div>"""
                scope?.launch { showPickerResults(runCatching { RaviloApi.getSeerrStudios() }.getOrDefault(emptyList())) }
            }
            SeerrDiscoverEndpoint.TV_NETWORK -> {
                pickerWrap?.style?.display = "block"
                pickerKind = "network"
                pickerLabelEl?.textContent = "Network"
                if (pickerSearchInput != null) pickerSearchInput.value = ""
                pickerResultsEl?.innerHTML = """<div class="tiny muted" style="padding:8px 2px">Loading…</div>"""
                scope?.launch {
                    val networks = runCatching { RaviloApi.getSeerrNetworks() }.getOrDefault(emptyList())
                    networkCache = networks
                    showPickerResults(networks)
                }
            }
            else -> {}
        }
    }

    // Bug fix: Seerr's language-discover route matches the ISO-639-1 code case-sensitively (an
    // uppercase "DA" silently returns zero results) — lowercase whatever's stored so a feed can't go
    // silently empty just because the operator typed it in a different case.
    langInput?.addEventListener("input") { _ -> if (paramInput != null) paramInput.value = langInput.value.trim().lowercase() }
    genreSelect?.addEventListener("change") { _ ->
        if (paramInput != null) paramInput.value = genreSelect.value
        val picked = loadedGenres.firstOrNull { it.id.toString() == genreSelect.value }
        if (nameInput != null && picked != null) nameInput.value = picked.name
    }
    pickerSearchInput?.addEventListener("input") { _ ->
        val q = pickerSearchInput.value.trim()
        when (pickerKind) {
            "studio" -> {
                pickerSearchJob?.cancel()
                pickerSearchJob = rcScope?.launch {
                    delay(250)
                    showPickerResults(runCatching { RaviloApi.getSeerrStudios(q) }.getOrDefault(emptyList()))
                }
            }
            "network" -> showPickerResults(
                if (q.isBlank()) networkCache else networkCache.filter { it.name.contains(q, ignoreCase = true) },
            )
        }
    }

    sect.querySelector("#req-add-confirm")?.addEventListener("click") { _ ->
        val chosen = runCatching { SeerrDiscoverEndpoint.valueOf(endpointSel?.value ?: "") }.getOrNull() ?: return@addEventListener
        val meta = seerrEndpointMeta(chosen)
        val param = paramInput?.value?.trim().orEmpty()
        if (param.isBlank()) return@addEventListener
        val name = nameInput?.value?.trim()?.ifBlank { "${meta.label} · $param" } ?: "${meta.label} · $param"
        structural(container, {
            val fs = currentConfig.discover.feeds + SeerrFeed(
                id = genId("feed"), kind = meta.kind, endpoint = chosen, param = param, name = name,
            )
            currentConfig = currentConfig.copy(discover = currentConfig.discover.copy(feeds = fs))
        }, ::renderDiscover)
        closeAddMenu()
    }
}

private fun <T> wireDragReorder(
    container: Element,
    sect: Element,
    prefix: String,
    listContainerId: String,
    get: () -> List<T>,
    set: (List<T>) -> Unit,
    rerender: (Element) -> Unit,
    collect: Boolean = true,   // false = the page keeps its edits in currentConfig and has no DOM for collectConfig to read (the collection editor)
) {
    val listEl = sect.querySelector("#$listContainerId") as? HTMLElement ?: return
    var dragFromIdx = -1
    fun clearHighlights() {
        val nl = listEl.querySelectorAll("[data-$prefix-i]")
        for (j in 0 until nl.length) {
            (nl.item(j) as? HTMLElement)?.classList?.remove("dragging", "drop-before", "drop-after")
        }
    }
    listEl.addEventListener("dragstart") { e ->
        val row = (e.target as? HTMLElement)?.closest("[data-$prefix-i]") as? HTMLElement ?: return@addEventListener
        dragFromIdx = row.getAttribute("data-$prefix-i")?.toIntOrNull() ?: -1
        row.classList.add("dragging")
    }
    listEl.addEventListener("dragend") { _ ->
        dragFromIdx = -1
        clearHighlights()
    }
    listEl.addEventListener("dragover") { e ->
        e.preventDefault()
        val row = (e.target as? HTMLElement)?.closest("[data-$prefix-i]") as? HTMLElement ?: return@addEventListener
        val toIdx = row.getAttribute("data-$prefix-i")?.toIntOrNull() ?: return@addEventListener
        clearHighlights()
        if (toIdx != dragFromIdx) row.classList.add(if (toIdx < dragFromIdx) "drop-before" else "drop-after")
    }
    listEl.addEventListener("drop") { e ->
        e.preventDefault()
        val row = (e.target as? HTMLElement)?.closest("[data-$prefix-i]") as? HTMLElement ?: return@addEventListener
        val toIdx = row.getAttribute("data-$prefix-i")?.toIntOrNull() ?: return@addEventListener
        val fromIdx = dragFromIdx
        dragFromIdx = -1
        if (fromIdx < 0 || fromIdx == toIdx) return@addEventListener
        val reorder = {
            val list = get().toMutableList()
            val item = list.removeAt(fromIdx)
            list.add(toIdx, item)
            set(list)
        }
        if (collect) structural(container, reorder, rerender) else { reorder(); rerender(container) }
    }
}

// ── Behaviour ─────────────────────────────────────────────────────────────────

private val TILE_SHAPE_LABELS = mapOf(TileShape.POSTER to "Standard poster", TileShape.LANDSCAPE to "Wide landscape", TileShape.SQUARE to "Square")
private val DENSITY_LABELS = mapOf(UiDensity.COMPACT to "Compact (smaller)", UiDensity.COZY to "Cozy", UiDensity.COMFORTABLE to "Comfortable (default)")
// DEB-3966 (FR-7) — Screen scale options, labelled as the spec words them.
private fun uiScaleLabel(pct: Int) = when (pct) { 100 -> "100 % (default)"; 85 -> "85 % (smallest)"; else -> "$pct %" }
// R182 — Skip Intro / Skip Credits behaviour.
private val SKIP_MODE_LABELS = mapOf(SkipMode.OFF to "Off", SkipMode.PROMPT to "Prompt", SkipMode.AUTO to "Auto")
private val SKIP_SECS_CHOICES = listOf(4, 6, 8)
// R279 — Ravilo's interface languages, from the one place that knows them: `i18n/*.json`.
// This list used to be written out here AND in Ravilo's own SettingsScreen, so adding a language
// meant remembering both. Endonyms, per R161.
private val LANGS: List<Pair<String, String>> get() = SUPPORTED_LANGUAGES.map { it.code to it.name }

// R162: cache of the resolved per-user behaviour overlay, keyed by user id so a scope/user switch
// re-fetches rather than showing stale state. Null value = not fetched yet / fetch failed.
private var resolvedBehaviour: ResolvedBehaviour? = null
private var resolvedBehaviourUserId: String? = null

private fun renderBehaviour(container: Element) {
    val sect = container.querySelector("#sect-behaviour") ?: return
    if (currentScopeIsGlobal) {
        renderBehaviourGlobal(sect)
        return
    }
    if (resolvedBehaviourUserId != currentUserId) {
        resolvedBehaviour = null
        sect.innerHTML = """<div class="card" style="padding:18px 20px;margin-bottom:18px"><div class="tiny muted">Loading…</div></div>"""
        val scope = rcScope ?: return
        val uid = currentUserId
        scope.launch {
            val resolved = runCatching { RaviloApi.getBehaviour(uid) }.getOrNull()
            if (uid == currentUserId) {
                resolvedBehaviour = resolved
                resolvedBehaviourUserId = uid
                renderBehaviour(container)
            }
        }
        return
    }
    renderBehaviourUser(sect)
}

/** Global scope: no overlay concept — these fields ARE the shared defaults, bundled into `currentConfig`
 *  and saved through the normal Save button like heroes/channels/rows. */
private fun renderBehaviourGlobal(sect: Element) {
    val tileButtons = TileShape.entries.joinToString("") { s ->
        val onAttr = if (s == currentConfig.tileShape) " class=\"on\"" else ""
        """<button data-tile-shape="${s.name}"$onAttr>${TILE_SHAPE_LABELS[s] ?: s.name}</button>"""
    }
    val densityOptions = UiDensity.entries.joinToString("") { d ->
        val sel = if (d == currentConfig.uiDensity) " selected" else ""
        """<option value="${d.name}"$sel>${DENSITY_LABELS[d] ?: d.name}</option>"""
    }
    val uiScaleOptions = UI_SCALE_PCT_OPTIONS.joinToString("") { pct ->
        val sel = if (pct == snapUiScalePct(currentConfig.uiScalePct)) " selected" else ""
        """<option value="$pct"$sel>${uiScaleLabel(pct)}</option>"""
    }
    // R338 — the theme defaults (FR-R338-5): one pick, follow the system, the light pick and the dark pick.
    fun themeOptions(ids: List<String>, current: String) = ids.joinToString("") { id ->
        val sel = if (id == current) " selected" else ""
        """<option value="$id"$sel>${themeLabel(id)}</option>"""
    }
    val themeAllOptions = themeOptions(RaviloThemes.all, currentConfig.globalTheme())
    val themeLightOptions = themeOptions(RaviloThemes.lightThemes, currentConfig.globalThemeLight())
    val themeDarkOptions = themeOptions(RaviloThemes.darkThemes, currentConfig.globalThemeDark())
    val themeFollowChecked = if (currentConfig.globalThemeFollow()) " checked" else ""
    val overrideChecked = if (currentConfig.allowSkinOverride) " checked" else ""
    val progressChecked = if (currentConfig.showContinueProgress) " checked" else ""
    val autoplayChecked = if (currentConfig.autoplayNext) " checked" else ""
    val langOptions = LANGS.joinToString("") { (code, label) ->
        val sel = if (code == currentConfig.uiLanguage) " selected" else ""
        """<option value="$code"$sel>$label</option>"""
    }
    val skipIntroOptions = SkipMode.entries.joinToString("") { m ->
        val sel = if (m == currentConfig.skipIntro) " selected" else ""
        """<option value="${m.name}"$sel>${SKIP_MODE_LABELS[m] ?: m.name}</option>"""
    }
    val skipCreditsOptions = SkipMode.entries.joinToString("") { m ->
        val sel = if (m == currentConfig.skipCredits) " selected" else ""
        """<option value="${m.name}"$sel>${SKIP_MODE_LABELS[m] ?: m.name}</option>"""
    }
    val skipSecsOptions = SKIP_SECS_CHOICES.joinToString("") { s ->
        val sel = if (s == currentConfig.skipSecs) " selected" else ""
        """<option value="$s"$sel>${s}s</option>"""
    }
    val focusLineChecked = if (currentConfig.focusDetailLine) " checked" else ""
    val focusRowOpenChecked = if (currentConfig.focusDetailRowOpen) " checked" else ""
    // FR-202-6 — states the whole rule, including the part that's off: J supersedes L whenever both
    // are on, so the line's own row must say so rather than silently disagreeing with the screen.
    val focusLineSuperseded = if (currentConfig.focusDetailRowOpen)
        """<span class="tiny" id="beh-fd-line-superseded" style="color:var(--acc-ink);font-weight:600">On · superseded on TVs</span>"""
        else """<span class="tiny muted" id="beh-fd-line-superseded" style="display:none">On · superseded on TVs</span>"""
    sect.innerHTML = """
        <div class="card" style="padding:18px 20px;margin-bottom:18px">
          <div style="font-weight:600;margin-bottom:2px">Behaviour &amp; preferences</div>
          <div class="tiny muted" style="margin-bottom:14px">Defaults for every user. A per-user override (set below when viewing a specific user) or the
            viewer's own on-TV choice (language/skin) takes precedence over these — see R161/R162. This is
            separate from the <b>layout</b> override above (hero/collections/rows/Top 10).</div>
          <div style="display:grid;gap:14px">
            <label style="display:flex;align-items:center;justify-content:space-between;gap:12px">
              <span style="font-size:.9rem">Interface language <span class="tiny muted">· viewer-editable on the TV</span></span>
              <select id="beh-lang" class="input input-fs85" style="width:160px;">$langOptions</select>
            </label>
            <label style="display:flex;align-items:center;justify-content:space-between;gap:12px">
              <span style="font-size:.9rem">Default theme <span class="tiny muted">· when the device does not follow its system · viewer-editable</span></span>
              <select id="beh-theme" class="input input-fs85" style="width:160px;">$themeAllOptions</select>
            </label>
            <label style="display:flex;align-items:center;gap:10px;font-size:.9rem">
              <input type="checkbox" id="beh-theme-follow"$themeFollowChecked>
              Follow the device's light and dark <span class="tiny muted">· phones and computers; a TV always shows the dark theme</span>
            </label>
            <label style="display:flex;align-items:center;justify-content:space-between;gap:12px">
              <span style="font-size:.9rem">Light theme <span class="tiny muted">· when the device is light</span></span>
              <select id="beh-theme-light" class="input input-fs85" style="width:160px;">$themeLightOptions</select>
            </label>
            <label style="display:flex;align-items:center;justify-content:space-between;gap:12px">
              <span style="font-size:.9rem">Dark theme <span class="tiny muted">· when the device is dark, and always on a TV</span></span>
              <select id="beh-theme-dark" class="input input-fs85" style="width:160px;">$themeDarkOptions</select>
            </label>
            <div style="display:flex;align-items:center;justify-content:space-between;gap:12px">
              <div><span style="font-size:.9rem">Tile shape</span><div class="tiny muted">How rows render on the TV. Continue Watching stays landscape.</div></div>
              <span class="seg-pill" id="beh-tile-pill">$tileButtons</span>
            </div>
            <label style="display:flex;align-items:center;justify-content:space-between;gap:12px">
              <span style="font-size:.9rem">Content size <span class="tiny muted">· grid/row tiles on the TV</span></span>
              <select id="beh-density" class="input input-fs85" style="width:180px;">$densityOptions</select>
            </label>
            <label style="display:flex;align-items:center;justify-content:space-between;gap:12px">
              <span style="font-size:.9rem">Screen scale <span class="tiny muted">· whole TV screen</span></span>
              <select id="beh-ui-scale" class="input input-fs85" style="width:180px;">$uiScaleOptions</select>
            </label>
            <div>
              <label style="display:block;font-size:.9rem">Items per row on grids <span class="mono" id="beh-grid-cols-val">${currentConfig.gridColumns}</span> <span class="tiny muted">· all-movies/series &amp; search, on TV/landscape</span></label>
              <input type="range" id="beh-grid-cols" min="2" max="10" value="${currentConfig.gridColumns}" style="width:100%;margin-top:6px;accent-color:var(--acc,#7b6ef0)">
            </div>
            <label style="display:flex;align-items:center;gap:10px;font-size:.9rem">
              <input type="checkbox" id="beh-skin-override"$overrideChecked>
              Allow users to pick their own theme on their devices
            </label>
            <label style="display:flex;align-items:center;gap:10px;font-size:.9rem">
              <input type="checkbox" id="beh-progress"$progressChecked>
              Show progress bar on Continue Watching tiles
            </label>
            <label style="display:flex;align-items:center;gap:10px;font-size:.9rem">
              <input type="checkbox" id="beh-autoplay"$autoplayChecked>
              Autoplay next episode
            </label>
            <label style="display:flex;align-items:center;justify-content:space-between;gap:12px">
              <span style="font-size:.9rem">Ask &quot;Are you still watching?&quot; after</span>
              <span style="display:flex;align-items:center;gap:8px"><input type="number" id="beh-still-watching" min="0" max="$STILL_WATCHING_MAX" step="1" value="${currentConfig.stillWatchingEpisodes}" class="input input-fs85" style="width:80px;"><span class="tiny muted">$STILL_WATCHING_UNIT</span></span>
            </label>
            <label style="display:flex;align-items:center;justify-content:space-between;gap:12px">
              <span style="font-size:.9rem">Skip intros <span class="tiny muted">· R182</span></span>
              <select id="beh-skip-intro" class="input input-fs85" style="width:160px;">$skipIntroOptions</select>
            </label>
            <label style="display:flex;align-items:center;justify-content:space-between;gap:12px">
              <span style="font-size:.9rem">Skip credits <span class="tiny muted">· R182</span></span>
              <select id="beh-skip-credits" class="input input-fs85" style="width:160px;">$skipCreditsOptions</select>
            </label>
            <label style="display:flex;align-items:center;justify-content:space-between;gap:12px">
              <span style="font-size:.9rem">Skip button countdown</span>
              <select id="beh-skip-secs" class="input input-fs85" style="width:160px;">$skipSecsOptions</select>
            </label>
          </div>
        </div>
        <div class="card" style="padding:18px 20px;margin-bottom:18px" id="sect-focus">
          <div style="font-weight:600;margin-bottom:2px">Focus detail <span class="tiny muted">· Phase 202/R240 · TVs only</span></div>
          <div class="tiny muted" style="margin-bottom:14px"><b>TVs only</b> — phones and the web app never show focus detail (R314).
            What a highlighted Home-row title says before you open it, on every TV in the household. Scoped to <b>Home rows</b> only —
            not the channel rail, hero, browse, search, Discover or Live TV. No viewer-facing setting anywhere in Ravilo.</div>
          <div style="display:grid;gap:14px">
            <label style="display:flex;align-items:center;gap:10px;font-size:.9rem">
              <input type="checkbox" id="beh-fd-line"$focusLineChecked>
              Status line — an 88px strip at the foot of the screen states the focused title's facts
              $focusLineSuperseded
            </label>
            <label style="display:flex;align-items:center;gap:10px;font-size:.9rem">
              <input type="checkbox" id="beh-fd-rowopen"$focusRowOpenChecked>
              Row opens in place — the focused row grows to show a panel beside the tile
            </label>
            <label style="display:flex;align-items:center;justify-content:space-between;gap:12px">
              <span style="font-size:.9rem">Wait before it appears <span class="mono" id="beh-fd-delay-val">${currentConfig.focusDetailDelayMs}ms</span>
                <span class="tiny muted">· how still the D-pad must be first</span></span>
              <input type="number" id="beh-fd-delay" min="0" step="10" value="${currentConfig.focusDetailDelayMs}" class="input input-fs85" style="width:100px;">
            </label>
          </div>
        </div>
    """.trimIndent()
}

/** One resolved-field row: control + its "Following global"/"Overridden"/"Set by viewer" state,
 *  with a Reset action when there's something to reset. `disabledAttr` locks the control itself when
 *  the viewer set it on their TV — the editor's only action there is Reset (R161's guardrail). */
/** R338 — a theme's name in the admin (the ids are lower-case). */
private fun themeLabel(id: String): String = id.replaceFirstChar { it.uppercase() }

private fun userThemeOptions(ids: List<String>, current: String): String = ids.joinToString("") { id ->
    val sel = if (id == current) " selected" else ""
    """<option value="$id"$sel>${themeLabel(id)}</option>"""
}

private fun behFieldRow(label: String, sub: String?, controlHtml: String, source: String, resetAttr: String): String {
    val stateHtml = when (source) {
        "viewer" -> """<span class="tiny" style="color:#2dd49a;font-weight:600">✱ Set by viewer on their TV</span><span class="btn sm ghost" $resetAttr style="padding:2px 9px;font-size:.72rem">Reset to default</span>"""
        "admin"  -> """<span class="tiny" style="color:var(--acc-ink);font-weight:600">Overridden for this user</span><span class="btn sm ghost" $resetAttr style="padding:2px 9px;font-size:.72rem">Reset to global</span>"""
        else     -> """<span class="tiny muted">Following global</span>"""
    }
    val subHtml = if (sub != null) """<div class="tiny muted">$sub</div>""" else ""
    return """
        <div style="display:flex;align-items:center;justify-content:space-between;gap:12px;padding:10px 0;border-bottom:1px solid var(--line)">
          <div><span style="font-size:.9rem">$label</span>$subHtml</div>
          <div style="display:flex;flex-direction:column;align-items:flex-end;gap:5px">
            $controlHtml
            <div style="display:flex;align-items:center;gap:8px">$stateHtml</div>
          </div>
        </div>"""
}

/**
 * R162: user scope — each field independently resolves viewer → admin → global, is editable here
 * (never gated by "Create custom layout"), and applies **immediately** on change (not the big Save
 * button — setting/clearing one of these never touches the layout record, so it has nothing to do
 * with that button's lock/scope). A viewer-set value locks its control; only Reset is offered.
 */
private fun renderBehaviourUser(sect: Element) {
    val r = resolvedBehaviour
    if (r == null) {
        sect.innerHTML = """<div class="card" style="padding:18px 20px;margin-bottom:18px"><div class="tiny muted">Couldn't load behaviour preferences. <span class="btn sm ghost" id="beh-retry">Retry</span></div></div>"""
        return
    }
    val userName = users.find { it.id == currentUserId }?.displayName?.htmlEsc() ?: currentUserId
    val langDisabled = if (r.uiLanguage.source == "viewer") " disabled" else ""
    val langOptions = LANGS.joinToString("") { (code, label) ->
        val sel = if (code == r.uiLanguage.value) " selected" else ""
        """<option value="$code"$sel>$label</option>"""
    }
    val tileButtons = TileShape.entries.joinToString("") { s ->
        val onAttr = if (s == r.tileShape.value) " class=\"on\"" else ""
        """<button data-beh-tile="${s.name}"$onAttr>${TILE_SHAPE_LABELS[s] ?: s.name}</button>"""
    }
    val progressChecked = if (r.showContinueProgress.value) " checked" else ""
    val autoplayChecked = if (r.autoplayNext.value) " checked" else ""
    val skipIntroDisabled = if (r.skipIntro.source == "viewer") " disabled" else ""
    val skipIntroOptions = SkipMode.entries.joinToString("") { m ->
        val sel = if (m == r.skipIntro.value) " selected" else ""
        """<option value="${m.name}"$sel>${SKIP_MODE_LABELS[m] ?: m.name}</option>"""
    }
    val skipCreditsDisabled = if (r.skipCredits.source == "viewer") " disabled" else ""
    val skipCreditsOptions = SkipMode.entries.joinToString("") { m ->
        val sel = if (m == r.skipCredits.value) " selected" else ""
        """<option value="${m.name}"$sel>${SKIP_MODE_LABELS[m] ?: m.name}</option>"""
    }
    val skipSecsDisabled = if (r.skipSecs.source == "viewer") " disabled" else ""
    val stillWatchingDisabled = if (r.stillWatchingEpisodes.source == "viewer") " disabled" else ""
    val skipSecsOptions = SKIP_SECS_CHOICES.joinToString("") { s ->
        val sel = if (s == r.skipSecs.value) " selected" else ""
        """<option value="$s"$sel>${s}s</option>"""
    }
    sect.innerHTML = """
        <div class="card" style="padding:18px 20px;margin-bottom:18px">
          <div style="font-weight:600;margin-bottom:2px">Behaviour &amp; preferences — ${userName.htmlEsc()}</div>
          <div class="tiny muted" style="margin-bottom:6px">Field-level — separate from the <b>layout</b> override above (hero/collections/rows/Top 10).
            Overriding a preference here never creates a custom layout; ${userName.htmlEsc()} keeps following the global layout
            and its future updates.</div>
          ${behFieldRow(
              "Interface language", "Viewer-editable on the TV",
              """<select id="beh-u-lang" class="input input-fs85" style="width:160px;"$langDisabled>$langOptions</select>""",
              r.uiLanguage.source, "id=\"beh-reset-ui_language\"",
          )}
          ${behFieldRow(
              "Theme", "When the device does not follow its system · viewer-editable",
              """<select id="beh-u-theme" class="input input-fs85" style="width:160px;"${if (r.theme.source == "viewer") " disabled" else ""}>${userThemeOptions(RaviloThemes.all, r.theme.value)}</select>""",
              r.theme.source, "id=\"beh-reset-theme\"",
          )}
          ${behFieldRow(
              "Follow the device's light and dark", "Phones and computers; a TV always shows the dark theme",
              """<label style="display:flex;align-items:center;gap:8px"><input type="checkbox" id="beh-u-theme-follow"${if (r.themeFollow.value) " checked" else ""}${if (r.themeFollow.source == "viewer") " disabled" else ""}></label>""",
              r.themeFollow.source, "id=\"beh-reset-theme_follow\"",
          )}
          ${behFieldRow(
              "Light theme", "When the device is light",
              """<select id="beh-u-theme-light" class="input input-fs85" style="width:160px;"${if (r.themeLight.source == "viewer") " disabled" else ""}>${userThemeOptions(RaviloThemes.lightThemes, r.themeLight.value)}</select>""",
              r.themeLight.source, "id=\"beh-reset-theme_light\"",
          )}
          ${behFieldRow(
              "Dark theme", "When the device is dark, and always on a TV",
              """<select id="beh-u-theme-dark" class="input input-fs85" style="width:160px;"${if (r.themeDark.source == "viewer") " disabled" else ""}>${userThemeOptions(RaviloThemes.darkThemes, r.themeDark.value)}</select>""",
              r.themeDark.source, "id=\"beh-reset-theme_dark\"",
          )}
          ${behFieldRow(
              "Tile shape", "How rows render on the TV. Continue Watching stays landscape.",
              """<span class="seg-pill" id="beh-u-tile-pill">$tileButtons</span>""",
              r.tileShape.source, "id=\"beh-reset-tile_shape\"",
          )}
          ${behFieldRow(
              "Continue-Watching progress bars", null,
              """<label style="display:flex;align-items:center;gap:8px"><input type="checkbox" id="beh-u-progress"$progressChecked></label>""",
              r.showContinueProgress.source, "id=\"beh-reset-show_continue_progress\"",
          )}
          ${behFieldRow(
              "Autoplay next episode", null,
              """<label style="display:flex;align-items:center;gap:8px"><input type="checkbox" id="beh-u-autoplay"$autoplayChecked></label>""",
              r.autoplayNext.source, "id=\"beh-reset-autoplay_next\"",
          )}
          ${behFieldRow(
              "Ask &quot;Are you still watching?&quot; after", null,
              """<span style="display:flex;align-items:center;gap:8px"><input type="number" id="beh-u-still-watching" min="0" max="$STILL_WATCHING_MAX" step="1" value="${r.stillWatchingEpisodes.value}" class="input input-fs85" style="width:80px;"$stillWatchingDisabled><span class="tiny muted">$STILL_WATCHING_UNIT</span></span>""",
              r.stillWatchingEpisodes.source, "id=\"beh-reset-still_watching_episodes\"",
          )}
          ${behFieldRow(
              "Skip intros", "R182",
              """<select id="beh-u-skip-intro" class="input input-fs85" style="width:160px;"$skipIntroDisabled>$skipIntroOptions</select>""",
              r.skipIntro.source, "id=\"beh-reset-skip_intro\"",
          )}
          ${behFieldRow(
              "Skip credits", "R182",
              """<select id="beh-u-skip-credits" class="input input-fs85" style="width:160px;"$skipCreditsDisabled>$skipCreditsOptions</select>""",
              r.skipCredits.source, "id=\"beh-reset-skip_credits\"",
          )}
          ${behFieldRow(
              "Skip button countdown", null,
              """<select id="beh-u-skip-secs" class="input input-fs85" style="width:160px;"$skipSecsDisabled>$skipSecsOptions</select>""",
              r.skipSecs.source, "id=\"beh-reset-skip_secs\"",
          )}
          ${if (requestLanguageOptions.isEmpty()) "" else {
              val reqLangDisabled = if (r.requestLanguage.source == "viewer") " disabled" else ""
              val reqLangOptions = requestLanguageOptions.joinToString("") { (id, label) ->
                  val sel = if (id == r.requestLanguage.value) " selected" else ""
                  """<option value="${id}"$sel>${label.htmlEsc()}</option>"""
              }
              behFieldRow(
                  "Default request language", "Which language the Request/Discover tab pre-selects for this viewer",
                  """<select id="beh-u-reqlang" class="input input-fs85" style="width:160px;"$reqLangDisabled>$reqLangOptions</select>""",
                  r.requestLanguage.source, "id=\"beh-reset-request_language\"",
              )
          }}
        </div>
    """.trimIndent()
}

// R159 — "Portrait screen" section: overrides applied only when the viewer's app is in portrait
// (phone held upright, or a portrait browser window). This phase's only override is hero height; the
// section is deliberately the home for future portrait-only settings, not a one-off toggle.
private fun renderPortrait(container: Element) {
    val sect = container.querySelector("#sect-portrait") ?: return
    val portraitHero = currentConfig.portrait?.heroHeightPct
    val enabled = portraitHero != null
    val checkedAttr = if (enabled) " checked" else ""
    val disabledAttr = if (!enabled) " disabled" else ""
    val sliderVal = portraitHero ?: 30
    val portraitGridCols = currentConfig.portrait?.gridColumns ?: 2  // R174 — built-in portrait default is 2
    sect.innerHTML = """
        <div class="card" style="padding:18px 20px;margin-bottom:18px">
          <div style="font-weight:600;margin-bottom:6px">Portrait screen</div>
          <p class="tiny muted" style="margin:0 0 14px">Ravilo detects two display modes automatically: landscape (TVs, desktop web) and portrait
            (a phone held upright, or a resized browser window). Overrides set here apply <strong>only</strong> in portrait — landscape is
            untouched. This section is the home for future portrait-only settings.</p>
          <label style="display:flex;align-items:center;gap:10px;font-size:.9rem;margin-bottom:12px">
            <input type="checkbox" id="portrait-enable"$checkedAttr>
            Override hero height in portrait
          </label>
          <label style="display:block;font-size:.85rem;margin-bottom:4px">Hero height <span class="mono" id="portrait-hero-height-val">${sliderVal}%</span> of screen</label>
          <input type="range" id="portrait-hero-height" min="20" max="100" value="$sliderVal"$disabledAttr style="width:100%;accent-color:var(--acc,#7b6ef0)">
          <label style="display:block;font-size:.85rem;margin:16px 0 4px">Items per row <span class="mono" id="portrait-grid-cols-val">$portraitGridCols</span> <span class="tiny muted">· all-movies/series &amp; search grids (default 2)</span></label>
          <input type="range" id="portrait-grid-cols" min="1" max="4" value="$portraitGridCols" style="width:100%;accent-color:var(--acc,#7b6ef0)">
        </div>
    """.trimIndent()
}

// ── Live preview (schematic) ───────────────────────────────────────────────────

/** DEB-2837 (FR-6.6) — the empty slot a split row's list line carries; [fillFranchiseCounts] writes ` · N franchises` into it. */
private fun franchiseCountSlot(r: RowConfig): String =
    if (r.splitBy == dev.jellystructure.shared.tv.RowOrder.SPLIT_FRANCHISE) """<span data-split-n="${r.id.htmlEsc()}"></span>""" else ""

/** DEB-2837 (FR-6.6) — how many franchises each split row in [rows] would serve, from the narrowed facets of its own
 *  query (inside [base], the owning collection's, when given): the franchises with two or more films. */
private fun fillFranchiseCounts(root: Element, scope: CoroutineScope, rows: List<RowConfig>, base: ConditionGroup?) {
    for (r in rows) {
        if (r.splitBy != dev.jellystructure.shared.tv.RowOrder.SPLIT_FRANCHISE) continue
        scope.launch {
            val own = r.effectiveQuery()
            val query = if (base != null) ConditionGroup(QueryJoin.AND, children = listOf(base, own)) else own
            val n = MediaApi.narrowedFacets(query)?.franchises?.count { it.count >= 2 } ?: return@launch
            root.querySelector("[data-split-n=\"${r.id}\"]")?.textContent = " · $n franchise${if (n == 1) "" else "s"}"
        }
    }
}

private fun defaultRowTitle(kind: RowKind, mediaKind: String? = null) = when (kind) {
    RowKind.CONTINUE    -> "Continue Watching"
    RowKind.NEWLY_ADDED -> when (mediaKind) {
        "MOVIE"  -> "Movies — Newly Added"
        "SERIES" -> "Series — Newly Added"
        "MUSIC_VIDEO" -> "Music videos — Newly Added"
        else     -> "Newly Added"
    }
    RowKind.GENRE       -> "Genre"
    RowKind.CUSTOM      -> "Custom"
    RowKind.RECOMMENDED -> "Recommended for you"
}

private fun previewRowTitles(cfg: RaviloConfig): List<String> {
    val enabled = cfg.rows.filter { it.enabled }.sortedBy { it.order }
    val out = mutableListOf<String>()
    var mergedAdded = false
    for (r in enabled) {
        if (r.kind == RowKind.NEWLY_ADDED) {
            if (cfg.mergeNewlyAdded) {
                // merge ON → one combined row
                if (!mergedAdded) { out.add(r.title?.takeIf { it.isNotBlank() } ?: "Newly Added"); mergedAdded = true }
                continue
            }
            if (r.mediaKind == null) {
                // merge OFF + all-media row → show as two typed rows (matches feed behaviour)
                val base = r.title?.takeIf { it.isNotBlank() }
                out.add(base?.let { "$it — Movies" } ?: "Movies — Newly Added")
                out.add(base?.let { "$it — Series" } ?: "Series — Newly Added")
                continue
            }
        }
        out.add(r.title?.takeIf { it.isNotBlank() } ?: defaultRowTitle(r.kind, r.mediaKind))
    }
    return out
}

private fun renderPreview(container: Element) {
    val host = container.querySelector("#rav-preview") ?: return
    val cfg = currentConfig
    val firstHero = cfg.heroes.firstOrNull { it.enabled }
    // FR-173-A3-4: the resolved title, "Hero" until it has loaded — never the raw item id.
    val heroLabel = firstHero?.displayTitle?.takeIf { it.isNotBlank() } ?: "Hero"
    val heroBg = if (firstHero == null) heroGradient("")
        else backdropBackground(firstHero.displayBackdrop, firstHero.itemId, heroGradient(firstHero.itemId), "https://image.tmdb.org/t/p/w780", 780)
    val heroPct = cfg.heroHeightPct.coerceIn(40, 100)
    val channels = cfg.channels.filter { it.enabled }
    val rowTitles = previewRowTitles(cfg)
    val portraitPct = cfg.portrait?.heroHeightPct
    host.innerHTML = buildString {
        append("""<div style="display:flex;gap:10px;align-items:flex-start">""")
        append("""<div style="flex:1;border-radius:10px;overflow:hidden;border:1px solid var(--line);background:#0a0c13;aspect-ratio:16/10;display:flex;flex-direction:column">""")
        append("""<div id="rav-prev-hero" style="height:$heroPct%;background:$heroBg;display:flex;align-items:flex-end;padding:8px"><span style="color:#fff;font-weight:700;font-size:.68rem;text-shadow:0 1px 4px rgba(0,0,0,.6)">${heroLabel.htmlEsc()}</span></div>""")
        if (channels.isNotEmpty()) {
            append("""<div style="display:flex;gap:4px;padding:6px 8px;overflow:hidden">""")
            channels.take(5).forEach { c ->
                val bg = c.brandColor?.takeIf { it.isNotBlank() } ?: "#1b2031"
                append("""<span style="background:$bg;color:#fff;font-size:.52rem;padding:2px 6px;border-radius:5px;white-space:nowrap">${c.name.ifBlank { "Collection" }.htmlEsc()}</span>""")
            }
            append("</div>")
        }
        append("""<div style="flex:1;padding:4px 8px;overflow:hidden">""")
        rowTitles.take(5).forEach { append("""<div style="color:#aeb4cb;font-size:.58rem;margin-bottom:5px">${it.htmlEsc()} <span style="opacity:.35">▦ ▦ ▦</span></div>""") }
        append("</div>")
        append("</div>")
        // R159 — portrait thumbnail: only shown when an override is actually set, so it never implies
        // portrait behaviour exists when the toggle is off.
        if (portraitPct != null) {
            append("""<div style="flex:none;width:64px" title="Portrait preview">""")
            append("""<div style="border-radius:8px;overflow:hidden;border:1px solid var(--line);background:#0a0c13;aspect-ratio:9/16;display:flex;flex-direction:column">""")
            append("""<div style="height:${portraitPct.coerceIn(20, 100)}%;background:$heroBg"></div>""")
            append("""<div style="flex:1"></div>""")
            append("</div>")
            append("""<div class="tiny muted" style="text-align:center;margin-top:4px">Portrait</div>""")
            append("</div>")
        }
        append("</div>")
    }
}

// ── Collect current form state into the shared RaviloConfig ────────────────────

private fun collectConfig(container: Element) {
    // Heroes are managed fully in-memory — each add/remove/toggle/edit updates currentConfig.heroes
    // directly, so no DOM collection is needed here.
    val heroes = currentConfig.heroes.mapIndexed { i, h -> h.copy(order = i) }
    // Channels — overlay DOM edits onto the existing entries (render order == currentConfig order),
    // so workbench-built `match`/`conditions` survive a collect (R32; was dropped — see P0-1).
    // Channel name + Show are edited inline; style / brandColor / logoUrl / conditions are set via the
    // channel-button popup (R36) directly into currentConfig, so they ride along on `existing`.
    val channels = currentConfig.channels.mapIndexed { i, existing ->
        fun q(attr: String) = container.querySelector("[$attr='$i']")
        existing.copy(
            name = (q("data-ch-name") as? HTMLInputElement)?.value?.trim() ?: existing.name,
            enabled = (q("data-ch-enabled") as? HTMLInputElement)?.checked ?: existing.enabled,
            order = i,
        )
    }
    // Live TV's "On now" row is a pinned pseudo-slot in the same #row-list DOM as real rows (see
    // renderRows/buildRowSlots) — walk the same combined-slot shape so `data-row-*='$i'` lookups line
    // up, splitting the Live TV slot's own state back out into liveTvShowOnNow/liveTvPos rather than
    // a RowConfig (it isn't backed by one).
    var liveTvShowOnNow = currentConfig.liveTvHome?.showOnNowRow ?: true
    var liveTvPos = currentConfig.liveTvHome?.onNowRowPosition ?: 0
    val rows = buildRowSlots().mapIndexedNotNull { i, slot ->
        fun q(attr: String) = container.querySelector("[$attr='$i']")
        when (slot) {
            is RowSlot.LiveTv -> {
                liveTvShowOnNow = (q("data-row-enabled") as? HTMLInputElement)?.checked ?: liveTvShowOnNow
                liveTvPos = i
                null
            }
            is RowSlot.Real -> {
                val existing = slot.row
                val titleEl = q("data-row-title") as? HTMLInputElement
                val title   = if (titleEl != null) titleEl.value.trim().ifEmpty { null } else existing.title
                val enabled = (q("data-row-enabled") as? HTMLInputElement)?.checked ?: existing.enabled
                val limit = (q("data-row-limit") as? HTMLSelectElement)?.value?.toIntOrNull() ?: existing.limit  // Phase 269
                existing.copy(title = title, enabled = enabled, limit = limit)
            }
        }
    }.mapIndexed { j, r -> r.copy(order = j) }
    val mergeNewlyAdded = (container.querySelector("#merge-newly-added") as? HTMLInputElement)?.checked ?: currentConfig.mergeNewlyAdded
    val heroHeight   = (container.querySelector("#hero-height") as? HTMLInputElement)?.value?.toIntOrNull() ?: 56
    val autoAdvance  = (container.querySelector("#auto-advance") as? HTMLSelectElement)?.value?.toIntOrNull() ?: 7
    val uiLanguage   = (container.querySelector("#beh-lang") as? HTMLSelectElement)?.value ?: "en"
    // R338 — the theme defaults; per-user scope keeps what is stored (the controls render in global scope only).
    val defaultTheme = (container.querySelector("#beh-theme") as? HTMLSelectElement)?.value?.takeIf { RaviloThemes.isKnown(it) }
        ?: currentConfig.defaultTheme
    val defaultThemeFollow = (container.querySelector("#beh-theme-follow") as? HTMLInputElement)?.checked ?: currentConfig.defaultThemeFollow
    val defaultThemeLight = (container.querySelector("#beh-theme-light") as? HTMLSelectElement)?.value?.takeIf { RaviloThemes.isLight(it) }
        ?: currentConfig.defaultThemeLight
    val defaultThemeDark = (container.querySelector("#beh-theme-dark") as? HTMLSelectElement)?.value?.takeIf { RaviloThemes.isDark(it) }
        ?: currentConfig.defaultThemeDark
    // The three-value skin older apps draw: the mirror of the default theme (the server writes the same on save).
    val defaultSkin = defaultTheme?.let { RaviloThemes.legacySkin(it, defaultThemeDark) } ?: currentConfig.defaultSkin
    val tileShape = run {
        val btns = container.querySelectorAll("[data-tile-shape]")
        var shapeName = "POSTER"
        for (k in 0 until btns.length) {
            val btn = btns.item(k) as? HTMLElement ?: continue
            if (btn.classList.contains("on")) { shapeName = btn.getAttribute("data-tile-shape") ?: "POSTER"; break }
        }
        runCatching { TileShape.valueOf(shapeName) }.getOrDefault(TileShape.POSTER)
    }
    val uiDensity    = runCatching { UiDensity.valueOf((container.querySelector("#beh-density") as? HTMLSelectElement)?.value ?: "COMFORTABLE") }
        .getOrDefault(UiDensity.COMFORTABLE)
    // DEB-3966 (FR-7) — global scope only; per-user scope keeps the stored value, as it does for gridColumns.
    val uiScalePct = (container.querySelector("#beh-ui-scale") as? HTMLSelectElement)?.value?.toIntOrNull()
        ?.let { snapUiScalePct(it) } ?: currentConfig.uiScalePct
    val allowOverride = (container.querySelector("#beh-skin-override") as? HTMLInputElement)?.checked ?: true
    val showProgress  = (container.querySelector("#beh-progress") as? HTMLInputElement)?.checked ?: true
    val autoplayNext  = (container.querySelector("#beh-autoplay") as? HTMLInputElement)?.checked ?: currentConfig.autoplayNext
    val skipIntro = runCatching { SkipMode.valueOf((container.querySelector("#beh-skip-intro") as? HTMLSelectElement)?.value ?: "") }
        .getOrDefault(currentConfig.skipIntro)
    val skipCredits = runCatching { SkipMode.valueOf((container.querySelector("#beh-skip-credits") as? HTMLSelectElement)?.value ?: "") }
        .getOrDefault(currentConfig.skipCredits)
    val stillWatching = (container.querySelector("#beh-still-watching") as? HTMLInputElement)?.value?.toIntOrNull() ?: currentConfig.stillWatchingEpisodes
    val skipSecs = (container.querySelector("#beh-skip-secs") as? HTMLSelectElement)?.value?.toIntOrNull() ?: currentConfig.skipSecs
    // Phase 202 — global scope only (renderBehaviourGlobal is where these controls render); per-user
    // scope preserves whatever the layout record already stored, same fallback as gridColumns above.
    val focusDetailLine = (container.querySelector("#beh-fd-line") as? HTMLInputElement)?.checked ?: currentConfig.focusDetailLine
    val focusDetailRowOpen = (container.querySelector("#beh-fd-rowopen") as? HTMLInputElement)?.checked ?: currentConfig.focusDetailRowOpen
    val focusDetailDelayMs = (container.querySelector("#beh-fd-delay") as? HTMLInputElement)?.value?.toIntOrNull() ?: currentConfig.focusDetailDelayMs
    // R159 — toggled off saves null (no override; portrait behaves exactly like landscape).
    val portraitEnabled = (container.querySelector("#portrait-enable") as? HTMLInputElement)?.checked ?: (currentConfig.portrait?.heroHeightPct != null)
    val portraitHeroHeight = (container.querySelector("#portrait-hero-height") as? HTMLInputElement)?.value?.toIntOrNull()
    val portraitHero = if (portraitEnabled) (portraitHeroHeight ?: currentConfig.portrait?.heroHeightPct ?: 30) else null
    // R174 — grid columns. Landscape lives on the config directly (behaviour card, global scope only —
    // fall back to the stored value in per-user scope where the control isn't rendered). Portrait grid
    // columns store null when at the built-in default (2), so the portrait block only exists when it
    // actually carries an override (hero height and/or a non-default column count).
    val gridColumns = (container.querySelector("#beh-grid-cols") as? HTMLInputElement)?.value?.toIntOrNull()?.coerceIn(2, 10)
        ?: currentConfig.gridColumns
    val portraitGridCols = ((container.querySelector("#portrait-grid-cols") as? HTMLInputElement)?.value?.toIntOrNull()
        ?: currentConfig.portrait?.gridColumns ?: 2).coerceIn(1, 4).takeIf { it != 2 }
    val portrait = if (portraitHero != null || portraitGridCols != null)
        PortraitConfig(heroHeightPct = portraitHero, gridColumns = portraitGridCols) else null
    // Request (Phase 137) — toggles from the DOM; the ordered `feeds` (rows + visibility) are managed
    // structurally by renderDiscover's add/remove/drag-reorder handlers, not read from the DOM here.
    val discover = currentConfig.discover.copy(
        enabled    = (container.querySelector("#top10-enable") as? HTMLInputElement)?.checked ?: currentConfig.discover.enabled,
        canRequest = (container.querySelector("#top10-canrequest") as? HTMLInputElement)?.checked ?: currentConfig.discover.canRequest,
    )
    // Phase 147/148 §F — showOnNowRow/onNowRowPosition come from the Live TV pseudo-slot in the row
    // list above (liveTvShowOnNow/liveTvPos); only present in the DOM when liveTvHomeAvailable —
    // otherwise preserve whatever was already stored (a config saved while Live TV was disabled must
    // not lose its placement).
    val liveTvHome = if (liveTvHomeAvailable) dev.jellystructure.shared.tv.LiveTvHomePlacement(
        showOnNowRow = liveTvShowOnNow,
        onNowRowPosition = liveTvPos.coerceIn(0, 20),
        showCollection = (container.querySelector("#livetv-home-collection") as? HTMLInputElement)?.checked ?: false,
    ) else currentConfig.liveTvHome
    currentConfig = RaviloConfig(
        heroes = heroes,
        channels = channels,
        rows = rows,
        mergeNewlyAdded = mergeNewlyAdded,
        rowPools = currentConfig.rowPools, rotationDays = currentConfig.rotationDays, heroDaily = currentConfig.heroDaily,   // DEB-9684 — edited in place by the Home rows header and the hero carousel's
        defaultSkin = defaultSkin,
        defaultTheme = defaultTheme,
        defaultThemeFollow = defaultThemeFollow,
        defaultThemeLight = defaultThemeLight,
        defaultThemeDark = defaultThemeDark,
        allowSkinOverride = allowOverride,
        // Preserve viewer-set fields that are not exposed in the admin UI.
        viewerSkinOverride = currentConfig.viewerSkinOverride,
        autoplayNext = autoplayNext,
        skipIntro = skipIntro,
        skipCredits = skipCredits,
        skipSecs = skipSecs,
        stillWatchingEpisodes = stillWatching,
        showContinueProgress = showProgress,
        tileShape = tileShape,
        uiDensity = uiDensity,
        uiScalePct = uiScalePct,
        uiLanguage = uiLanguage,
        heroHeightPct = heroHeight,
        autoAdvanceSeconds = autoAdvance,
        gridColumns = gridColumns,
        discover = discover,
        portrait = portrait,
        liveTvHome = liveTvHome,
        focusDetailLine = focusDetailLine,
        focusDetailRowOpen = focusDetailRowOpen,
        focusDetailDelayMs = focusDetailDelayMs,
    )
}

// ── Helpers ───────────────────────────────────────────────────────────────────

private fun String.htmlEsc() = replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;")

private fun showMsg(el: HTMLElement, msg: String, ok: Boolean) {
    el.textContent = msg
    el.className = if (ok) "msg ok" else "msg bad"
    el.style.display = "block"
    window.setTimeout({ el.style.display = "none"; null }, 4_000)
}

// DEB-8928 (FR-6a) — what follows the number: it is a count of episodes, and 0 is the off switch.
private const val STILL_WATCHING_UNIT = "episodes · 0 = never"
