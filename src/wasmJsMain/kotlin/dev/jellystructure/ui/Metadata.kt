package dev.jellystructure.ui

import dev.jellystructure.App
import dev.jellystructure.api.AgeRatingRow
import dev.jellystructure.api.AgeRatingsResponse
import dev.jellystructure.api.DetectedTrackerGroup
import dev.jellystructure.api.MediaApi
import dev.jellystructure.api.MetadataApi
import dev.jellystructure.api.MetadataEntry
import dev.jellystructure.api.TagsResponse
import dev.jellystructure.api.TrackerEntry
import dev.jellystructure.model.TagScope
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLTextAreaElement

// Phase 155 — "ages" slots in after "tags" per the spec (FR-AGE1-3).
// Phase 278 (FR-278-13, H3's lean) — "musicgenres", its own tab beside Genres: MusicBrainz's genres never merge with TMDB's.
// Phase 292 (FR-292-13) — "versions" after "musicgenres": the ten version types, their colour and meaning.
private val TAB_LABELS = listOf("studios", "networks", "genres", "musicgenres", "versions", "tags", "people", "ages", "trackers")   // DEB-11111 (DEB-11072 FR-11): "people" after "tags"

fun renderMetadata(container: Element, scope: CoroutineScope, initialTab: String = "studios") {
    val activeTab = if (initialTab in TAB_LABELS) initialTab else "studios"
    ageTabUi = AgeTabUi()   // DEB-6462 (FR-9)
    container.innerHTML = buildMetadataShell(activeTab)
    wireMetadataTabs(container, scope, activeTab)
    wireTabStrip(document.getElementById("metadata-tabs"))   // DEB-8242 (FR-4) — `.tabs2` is shared
    loadTab(container, scope, activeTab, "count")
}

private fun buildMetadataShell(activeTab: String): String {
    val tabs = TAB_LABELS.joinToString("") { tab ->
        val label = when (tab) { "ages" -> "Age ratings"; "musicgenres" -> "Music genres"; "versions" -> "Versions"; "people" -> "People"; else -> tab.replaceFirstChar { it.uppercase() } }
        val active = if (tab == activeTab) " on" else ""
        """<span class="$active" data-tab="$tab">$label</span>"""
    }
    return """
        <div class="pagebar">
          <h1>Metadata</h1>
          <span class="spacer"></span>
          <input id="metadata-filter" class="input input-fs85" type="search" placeholder="Filter…" autocomplete="off" style="width:160px;">
          <select id="metadata-sort" class="input input-fs85" style="width:130px;">
            <option value="count">Most items</option>
            <option value="name">A–Z</option>
          </select>
        </div>
        <div class="tabs2" id="metadata-tabs">$tabs</div>
        <p class="page-sub">Browse the library by studio, network, genre and tag. Studios &amp; networks pull their logos from TMDB; tags you define here survive metadata re-syncs.</p>
        <div id="metadata-content"></div>
    """.trimIndent()
}

private fun applyFilter(container: Element) {
    val q = (container.querySelector("#metadata-filter") as? HTMLInputElement)?.value?.trim()?.lowercase() ?: ""
    val items = container.querySelectorAll("#metadata-content [data-filter-name]")
    var shown = 0
    for (i in 0 until items.length) {
        val el = items.item(i) as? HTMLElement ?: continue
        val name = el.getAttribute("data-filter-name") ?: ""
        val visible = q.isEmpty() || name.contains(q)
        el.style.display = if (visible) "" else "none"
        if (visible) shown++
    }
    // Show/hide the empty state message
    val empty = container.querySelector("#metadata-filter-empty") as? HTMLElement
    if (empty != null) empty.style.display = if (shown == 0 && q.isNotEmpty()) "block" else "none"
}

private fun wireMetadataTabs(container: Element, scope: CoroutineScope, activeTab: String) {
    val tabs = container.querySelectorAll("#metadata-tabs [data-tab]")
    for (i in 0 until tabs.length) {
        val btn = tabs.item(i) as? HTMLElement ?: continue
        btn.addEventListener("click") { _ ->
            val tab = btn.getAttribute("data-tab") ?: return@addEventListener
            for (j in 0 until tabs.length) {
                val b = tabs.item(j) as? HTMLElement ?: continue
                b.className = if (b.getAttribute("data-tab") == tab) "on" else ""
            }
            ageTabUi = AgeTabUi()   // DEB-6462 — ticks and the open panel belong to a visit, not to the tab's next one
            // Clear filter on tab switch
            (container.querySelector("#metadata-filter") as? HTMLInputElement)?.value = ""
            val sort = (container.querySelector("#metadata-sort") as? HTMLInputElement)?.value ?: "count"
            // Phase 28 — reflect the active tab in the URL so it is deep-linkable / Back-Forward works.
            dev.jellystructure.Router.updateQuery(mapOf("tab" to tab), replace = true)
            loadTab(container, scope, tab, sort)
        }
    }
    container.querySelector("#metadata-sort")?.addEventListener("change") { _ ->
        val tab = container.querySelector("#metadata-tabs [data-tab].on")?.getAttribute("data-tab") ?: activeTab
        val sort = (container.querySelector("#metadata-sort") as? HTMLInputElement)?.value ?: "count"
        loadTab(container, scope, tab, sort)
    }
    container.querySelector("#metadata-filter")?.addEventListener("input") { _ ->
        applyFilter(container)
    }
}

private fun loadTab(container: Element, scope: CoroutineScope, tab: String, sort: String) {
    val content = container.querySelector("#metadata-content") as? HTMLElement ?: return
    content.innerHTML = """<span class="muted tiny">Loading…</span>"""
    scope.launch {
        when (tab) {
            "studios" -> {
                val entries = MetadataApi.getStudios(sort)
                content.innerHTML = if (entries == null) errorHtml() else renderLogoGrid(entries, "studios", "/library?studios=")
                if (entries != null) wireLogoFetch(container, scope, "studios")
            }
            "networks" -> {
                val entries = MetadataApi.getNetworks(sort)
                content.innerHTML = if (entries == null) errorHtml() else renderLogoGrid(entries, "networks", "/library?networks=")
                if (entries != null) wireLogoFetch(container, scope, "networks")
            }
            "genres" -> {
                val entries = MetadataApi.getGenres(sort)
                content.innerHTML = if (entries == null) errorHtml() else renderGenreChips(entries)
            }
            "musicgenres" -> {
                val rows = dev.jellystructure.api.MusicApi.genres()
                content.innerHTML = when {
                    rows == null -> errorHtml()
                    rows.isEmpty() -> """<div class="tiny muted">No music genres yet — they come from the files’ tags, then from MusicBrainz’s votes once an album is matched.</div>"""
                    else -> {
                        val sorted = if (sort == "name") rows.sortedBy { it.name.lowercase() } else rows
                        """<div class="row center" style="margin-bottom:14px;gap:8px;flex-wrap:wrap"><span class="muted tiny">${rows.size} music genres · from MusicBrainz’s votes (and the files’ own tags until an album is matched) · no logos — MusicBrainz genres have none</span></div>""" +
                            """<div class="pill-row">""" + sorted.joinToString("") { g ->
                                """<a class="chip genre-chip" data-filter-name="${g.name.lowercase().esc()}" href="#/library?kind=music&f.genre=${dev.jellystructure.encodeURIComponent(g.name)}">${g.name.esc()} <span class="badge info" style="margin-left:4px;">${g.albums} album${if (g.albums == 1) "" else "s"} · ${g.songs} song${if (g.songs == 1) "" else "s"}</span></a>"""
                            } + "</div>" +
                            """<div class="tiny muted" style="margin-top:14px;line-height:1.6;max-width:720px">A film’s <i>Comedy</i> and an album’s <i>comedy rock</i> are different ids from different providers, so these never merge into the Genres tab. Names are MusicBrainz’s English ones.</div>"""
                    }
                }
            }
            "versions" -> {
                val d = dev.jellystructure.api.MusicApi.versionTypes()
                if (d == null) content.innerHTML = errorHtml()
                else {
                    var palette = d.palette
                    fun paint(x: dev.jellystructure.model.MusicVersionTypesDto) { palette = x.palette.ifEmpty { palette }; content.innerHTML = vrMetadataHtml(x) }
                    paint(d)
                    vrWireMetadata(content, scope, { palette }) { paint(it) }
                }
            }
            "tags" -> {
                val tags = MetadataApi.getTags(sort)
                content.innerHTML = if (tags == null) errorHtml() else renderTagsTab(tags)
                if (tags != null) wireTagsTab(content, scope)
            }
            "people" -> loadOwnPeopleTab(content, scope)   // DEB-11111 (DEB-11072 FR-11)
            "ages" -> {
                val data = MetadataApi.getAgeRatings()
                content.innerHTML = if (data == null) errorHtml() else renderAgeRatingsTab(data)
                if (data != null) wireAgeRatingsTab(content, scope, data)
            }
            "trackers" -> {
                val trackers = MediaApi.getTrackers()
                val groups = MediaApi.getUnmappedTrackers()
                content.innerHTML = renderTrackersTab(trackers, groups)
                wireTrackersTab(content, scope, trackers, groups)
            }
        }
    }
}

private fun renderLogoGrid(entries: List<MetadataEntry>, kind: String, linkPrefix: String): String {
    val singularKind = if (kind == "studios") "studio" else "network"
    if (entries.isEmpty()) return """<p class="muted tiny">No ${singularKind}s found. Run a scan to populate.</p>"""
    val missingCount = entries.count { !it.hasLogo }
    return buildString {
        if (kind == "networks") {
            append("""<p class="hint" style="margin:0 0 14px">TMDB has no network search endpoint — networks are discovered only from the items already scanned. Logos are matched by network name; some may not resolve.</p>""")
        }
        append("""<div style="display:flex;align-items:center;gap:10px;margin-bottom:14px">""")
        append("""<span class="muted tiny">${entries.size} ${singularKind}s · $missingCount without logo</span>""")
        append("""<span style="flex:1"></span>""")
        append("""<button id="fetch-logos-btn" class="btn sm ghost" ${if (missingCount == 0) "disabled" else ""}>Fetch missing logos</button>""")
        append("""<span id="fetch-logos-status" style="font-size:.8rem;color:var(--ink-soft)"></span>""")
        append("</div>")
        append("""<div style="display:grid;grid-template-columns:repeat(auto-fill,minmax(180px,1fr));gap:16px" data-logo-kind="$kind">""")
        for (e in entries) {
            val encoded = dev.jellystructure.encodeURIComponent(e.name)
            val logoHtml = if (e.hasLogo) {
                """<img src="/api/metadata/$kind/$encoded/artwork?w=100" alt="${e.name}" style="max-width:90%;max-height:46px;object-fit:contain" loading="lazy">"""
            } else {
                """<span style="font-size:.72rem;font-weight:600;color:var(--ink-soft);text-align:center;padding:2px 4px;line-height:1.3">${e.name}</span>"""
            }
            append("""<a href="#$linkPrefix$encoded" data-filter-name="${e.name.lowercase()}" style="display:flex;align-items:center;gap:13px;padding:14px 15px;text-decoration:none;border-radius:var(--radius-s);background:var(--card-bg);border:var(--card-bd);box-shadow:var(--shadow-s);color:var(--ink);transition:transform .15s,box-shadow .15s,border-color .15s" data-hover="lift">""")
            append("""<div style="width:54px;height:54px;flex:none;border-radius:10px;display:flex;align-items:center;justify-content:center;background:rgba(160,152,255,.42);overflow:hidden">$logoHtml</div>""")
            append("""<div>""")
            append("""<span style="font-size:.9rem;font-weight:600;display:block">${e.name}</span>""")
            append("""<span class="tiny muted">${e.count} items</span>""")
            append("</div>")
            append("</a>")
        }
        append("</div>")
        append("""<p id="metadata-filter-empty" class="muted tiny" style="display:none;margin-top:16px">No matches.</p>""")
    }
}

private fun wireLogoFetch(container: Element, scope: CoroutineScope, kind: String) {
    val content = container.querySelector("#metadata-content") as? HTMLElement ?: return
    val btn = content.querySelector("#fetch-logos-btn") as? HTMLElement ?: return
    val statusEl = content.querySelector("#fetch-logos-status") as? HTMLElement ?: return
    btn.addEventListener("click") { _ ->
        btn.setAttribute("disabled", "")
        statusEl.textContent = "Fetching…"
        scope.launch {
            val result = MetadataApi.fetchLogoBatch(kind)
            if (result != null) {
                statusEl.textContent = "Done: ${result.fetched} fetched, ${result.skipped} already cached, ${result.failed} failed"
                val sort = (container.querySelector("#metadata-sort") as? HTMLInputElement)?.value ?: "count"
                loadTab(container, scope, kind, sort)
            } else {
                statusEl.textContent = "Failed — check server connection."
                btn.removeAttribute("disabled")
            }
        }
    }
}

// Phase 271 (FR-271-8) — one entry per genre id (the server groups; this only draws): its English name
// and total, and beneath it every label the catalog holds, with the languages that use it and how many
// titles store exactly that name. The link filters the Library by the English name, which the server
// resolves to the id, so it lists the genre's titles whatever language their metadata came in.
private fun renderGenreChips(entries: List<MetadataEntry>): String {
    if (entries.isEmpty()) return """<p class="muted tiny">No genres found.</p>"""
    fun esc(v: String) = v.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    return buildString {
        append("""<div style="display:grid;grid-template-columns:repeat(auto-fill,minmax(280px,1fr));gap:12px">""")
        for (e in entries) {
            val encoded = dev.jellystructure.encodeURIComponent(e.name)
            val filterName = esc((listOf(e.name) + e.labels.map { it.label }).joinToString(" ").lowercase())
            append("""<a href="#/library?genres=$encoded" data-filter-name="$filterName" style="display:flex;flex-direction:column;gap:8px;padding:12px 14px;text-decoration:none;border-radius:var(--radius-s);background:var(--card-bg);border:var(--card-bd);box-shadow:var(--shadow-s);color:var(--ink);transition:box-shadow .15s,border-color .15s" data-hover="card">""")
            append("""<span style="display:flex;align-items:baseline;justify-content:space-between;gap:8px"><span style="font-size:.9rem;font-weight:600">${esc(e.name)}</span><span class="tiny muted">${e.count} titles</span></span>""")
            if (e.handAdded) {
                append("""<span class="tiny muted">Added by hand · not a TMDB genre</span>""")
            } else if (e.labels.isNotEmpty()) {
                append("""<span style="display:flex;flex-wrap:wrap;gap:6px">""")
                for (l in e.labels) {
                    val langs = l.languages.joinToString(" · ")
                    val tip = if (l.titles > 0) "${l.titles} title${if (l.titles == 1) "" else "s"} store this name" else "No title stores this name"
                    val dim = if (l.titles == 0) "opacity:.62;" else ""
                    append("""<span title="${esc(tip)}" style="${dim}display:inline-flex;align-items:center;gap:5px;padding:3px 9px;border-radius:99px;background:var(--fill-3);border:1px solid var(--line-2);font-size:.78rem">""")
                    if (langs.isNotEmpty()) append("""<span style="font-family:var(--mono,monospace);font-size:.68rem;color:var(--ink-soft)">${esc(langs)}</span>""")
                    append(esc(l.label))
                    if (l.titles > 0) append("""<span style="font-size:.7rem;color:var(--ink-soft)">${l.titles}</span>""")
                    append("</span>")
                }
                append("</span>")
            }
            append("</a>")
        }
        append("</div>")
        append("""<p id="metadata-filter-empty" class="muted tiny" style="display:none;margin-top:16px">No matches.</p>""")
    }
}

private fun renderTagsTab(data: TagsResponse): String = buildString {
    append("""<p class="hint" style="margin:0 0 16px">Jellystructure tags are structured labels you define here with a color and description. They survive metadata re-syncs — when pulling fresh data from TMDB, Jellystructure tags on an item are always preserved. All other tags come from TMDB or were added manually and may be overwritten on resync.</p>""")
    append("""<div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:12px"><h3 style="font-size:.95rem;margin:0">Jellystructure Tags</h3><button id="new-tag-btn" class="btn sm">+ New tag</button></div>""")
    if (data.jsTags.isEmpty()) {
        append("""<p class="muted tiny" style="margin-bottom:20px">No tags defined yet.</p>""")
    } else {
        append("""<div style="display:flex;flex-wrap:wrap;gap:12px;margin-bottom:20px">""")
        for (tag in data.jsTags) {
            append("""<div class="card tag-card js-tag-card" data-name="${tag.name}" data-color="${tag.color}" data-desc="${tag.description.replace("\"", "&quot;")}" data-scopes="${tag.scopes.joinToString(",")}" data-outside="${tag.outsideScope}" data-filter-name="${tag.name.lowercase()}" style="min-width:220px;transition:border-color .12s,box-shadow .12s" data-hover="card">""")
            append("""<span class="tag-dot-lg" style="background:${tag.color};box-shadow:0 0 0 2px ${tag.color}33"></span>""")
            append("""<span style="flex:1;min-width:0;display:flex;flex-direction:column;gap:1px">""")
            append("""<span style="color:var(--ink);font-weight:600">${tag.name}</span>""")
            if (tag.description.isNotBlank()) {
                append("""<span class="tiny muted" style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap;max-width:200px">${tag.description}</span>""")
            }
            // DEB-3701 FR-2 / FR-4: the scope, then (after a narrowing) how many items still carry the tag outside it.
            append(tagScopeLineHtml(tag.scopes))
            append(tagOutsideBadgeHtml(tag.name, tag.outsideScope, dev.jellystructure.encodeURIComponent(tag.name)))
            append(tagGoneBadgeHtml(dev.jellystructure.encodeURIComponent(tag.name), tag.goneMusic))   // DEB-3704 FR-8
            append(tagLiveChannelsLineHtml(tag.liveChannels))   // DEB-11491 FR-4
            append("</span>")
            val enc102 = dev.jellystructure.encodeURIComponent(tag.name)
            val libHref = tagLibraryHref(enc102, tag.scopes)
            if (libHref.isEmpty()) append("""<span class="badge info" style="flex-shrink:0">${tag.count}</span>""")
            else append("""<a href="$libHref" data-stop-click class="badge info" style="flex-shrink:0;cursor:pointer;text-decoration:none">${tag.count}</a>""")
            append("</div>")
        }
        append("</div>")
    }
    if (data.otherTags.isNotEmpty()) {
        append("""<h3 style="font-size:.9rem;font-weight:600;margin:0 0 10px;color:var(--ink-soft);text-transform:uppercase;letter-spacing:.06em">Other tags</h3>""")
        append("""<div class="tag-cloud">""")
        for (tag in data.otherTags) {
            val encOther = dev.jellystructure.encodeURIComponent(tag.name)
            append("""<a href="#/library?tags=$encOther" class="chip tag-pill">${tag.name}<span style="font-size:.72rem;color:var(--ink-soft)">${tag.count}</span></a>""")
        }
        append("</div>")
    }
    append("""<p id="metadata-filter-empty" class="muted tiny" style="display:none;margin-top:16px">No matches.</p>""")
    // Modal placeholder
    append("""<div id="tag-modal" style="display:none;position:fixed;inset:0;z-index:200;background:rgba(0,0,0,.45);align-items:center;justify-content:center"></div>""")
}

private fun wireTagsTab(content: HTMLElement, scope: CoroutineScope) {
    content.querySelector("#new-tag-btn")?.addEventListener("click") { _ ->
        showTagModal(content, scope, null)
    }
    // DEB-3704 FR-8 — tagged songs and albums that are gone: listed, each with a manual Remove.
    val gone = content.querySelectorAll("[data-gone-tag]")
    for (i in 0 until gone.length) {
        val a = gone.item(i) as? HTMLElement ?: continue
        a.addEventListener("click") { ev ->
            ev.preventDefault()
            val name = dev.jellystructure.decodeURIComponent(a.getAttribute("data-gone-tag") ?: return@addEventListener)
            scope.launch { mtOpenGone(scope, name) { scope.launch {
                val sort = (content.querySelector("#metadata-sort") as? HTMLInputElement)?.value ?: "count"
                val tags = MetadataApi.getTags(sort)
                content.innerHTML = if (tags == null) errorHtml() else renderTagsTab(tags)
                if (tags != null) wireTagsTab(content, scope)
            } } }
        }
    }
    val cards = content.querySelectorAll(".js-tag-card")
    for (i in 0 until cards.length) {
        val card = cards.item(i) as? HTMLElement ?: continue
        card.addEventListener("click") { ev ->
            if (clickIsInside(ev)) return@addEventListener
            val name = card.getAttribute("data-name") ?: return@addEventListener
            val color = card.getAttribute("data-color")
            val desc = card.getAttribute("data-desc")
            val scopes = card.getAttribute("data-scopes").orEmpty().split(",").filter { it.isNotBlank() }
            val outside = card.getAttribute("data-outside")?.toIntOrNull() ?: 0
            showTagModal(content, scope, name, color, desc, scopes, outside)
        }
    }
}

private val PRESET_COLORS = listOf("#7b6ef0", "#2dd49a", "#f5b542", "#3fb6f5", "#ff6f61", "#b15cd0", "#6b7280", "#e0639a")

/** DEB-11055 — the one tag the Lidarr pass writes (`MusicLidarrTags.TAG`, backend side). */
private const val LIDARR_TAG = "lidarr"

private fun showTagModal(content: HTMLElement, scope: CoroutineScope, editName: String?, editColor: String? = null, editDesc: String? = null, editScopes: List<String> = emptyList(), editOutside: Int = 0) {
    val modal = content.querySelector("#tag-modal") as? HTMLElement ?: return
    val isNew = editName == null
    val initialColor = editColor?.takeIf { it.isNotBlank() } ?: "#7b6ef0"
    val initialDesc = editDesc?.takeIf { it.isNotBlank() } ?: ""
    val title = if (isNew) "New tag" else "Edit tag"
    modal.style.display = "flex"
    val swatches = PRESET_COLORS.joinToString("") { color ->
        """<span class="swatch color-swatch" data-color="$color" style="background:$color" title="$color"></span>"""
    }
    val libLink = if (!isNew && tagLibraryHref("x", editScopes).isNotEmpty()) {   // DEB-11491 FR-4 — not offered for a tag used for Live TV only
        val enc = dev.jellystructure.encodeURIComponent(editName!!)
        """<a href="${tagLibraryHref(enc, editScopes)}" class="btn sm ghost" id="modal-lib-btn">View in library →</a>"""
    } else ""
    modal.innerHTML = """
        <div style="background:var(--card-bg);border-radius:10px;padding:24px;width:340px;max-width:calc(100vw - 32px);box-shadow:0 8px 32px rgba(0,0,0,.35);border:1px solid var(--line-2)">
          <h3 style="margin:0 0 16px;font-size:1rem">$title</h3>
          <div class="field">
            <label>Name</label>
            <input id="modal-tag-name" class="input" type="text" placeholder="tag name" style="width:100%" ${if (!isNew) "value=\"${editName!!.replace("\"", "&quot;")}\" readonly" else ""}>
          </div>
          <div class="field">
            <label>Color</label>
            <div id="color-swatches" class="swatches">$swatches</div>
            <input id="modal-tag-color" type="hidden" value="$initialColor">
          </div>
          <div class="field">
            <label>Description</label>
            <input id="modal-tag-desc" class="input" type="text" placeholder="optional description" style="width:100%" value="${initialDesc.replace("\"", "&quot;")}">
          </div>
          <div class="field">
            <label>Used for</label>
            <div id="modal-scope-row">${tagScopeRowHtml(editScopes)}</div>
            <div id="modal-scope-notice" class="tiny muted" style="margin-top:6px"></div>
            ${if (!isNew && editOutside > 0) """<button id="modal-remove-outside-btn" class="btn sm ghost" style="margin-top:6px">${tagRemoveOutsideLabel(editOutside).esc()}</button>""" else ""}
            ${if (editName == LIDARR_TAG) """<div id="modal-not-imported" style="margin-top:6px"></div>""" else ""}
          </div>
          <div id="modal-tag-error" class="badge bad" style="display:none;margin-bottom:10px"></div>
          <div style="display:flex;flex-wrap:wrap;gap:8px;justify-content:space-between;align-items:center">
            <div style="display:flex;gap:8px;align-items:center">
              ${if (!isNew) """<button id="modal-delete-btn" class="btn sm ghost" style="color:var(--bad);border-color:var(--bad)">Delete</button>""" else ""}
              $libLink
            </div>
            <div style="display:flex;gap:8px;align-items:center">
              <button id="modal-cancel-btn" class="btn sm ghost">Cancel</button>
              <button id="modal-save-btn" class="btn sm primary">${if (isNew) "Create" else "Save"}</button>
            </div>
          </div>
        </div>
    """.trimIndent()

    // Wire color swatches
    val swatchEls = modal.querySelectorAll(".color-swatch")
    fun selectSwatch(color: String) {
        (modal.querySelector("#modal-tag-color") as? HTMLInputElement)?.value = color
        for (i in 0 until swatchEls.length) {
            val s = swatchEls.item(i) as? HTMLElement ?: continue
            s.classList.toggle("on", s.getAttribute("data-color") == color)
        }
    }
    selectSwatch(initialColor)

    // DEB-3701 FR-2 — the Used for chips. `TagScope.toggle` holds the rules: All clears the groups, a group clears All,
    // and unticking the last group is All again. FR-4: on an edit the server says how many items the chosen scope leaves
    // outside, before the save; nothing is removed by the save.
    var selectedScopes = editScopes
    fun wireScopeRow() {
        val chips = modal.querySelectorAll("#modal-scope-row [data-scope]")
        for (i in 0 until chips.length) {
            val chip = chips.item(i) as? HTMLElement ?: continue
            chip.addEventListener("click") { _ ->
                val key = chip.getAttribute("data-scope").orEmpty().ifEmpty { null }
                selectedScopes = TagScope.toggle(selectedScopes, key)
                (modal.querySelector("#modal-scope-row") as? HTMLElement)?.innerHTML = tagScopeRowHtml(selectedScopes)
                wireScopeRow()
                if (editName != null) scope.launch {
                    val r = MetadataApi.tagOutsideScope(editName, selectedScopes)
                    (modal.querySelector("#modal-scope-notice") as? HTMLElement)?.textContent = if (r == null) "" else tagOutsideNoticeText(r.outside, r.byKind)
                }
            }
        }
    }
    wireScopeRow()
    modal.querySelector("#modal-remove-outside-btn")?.addEventListener("click") { _ ->
        if (editName != null && window.confirm("Remove \"$editName\" from the $editOutside items outside its scope? This is a removal by hand; it cannot be undone from here.")) {
            scope.launch {
                MetadataApi.removeTagOutsideScope(editName)
                FacetsCache.invalidate()
                modal.style.display = "none"
                val sort = (content.querySelector("#metadata-sort") as? HTMLInputElement)?.value ?: "count"
                val tags = MetadataApi.getTags(sort)
                content.innerHTML = if (tags == null) errorHtml() else renderTagsTab(tags)
                if (tags != null) wireTagsTab(content, scope)
            }
        }
    }

    // DEB-11055 (DEB-7162 FR-7) — on the `lidarr` tag's modal only: Remove from the ‹n› Lidarr did not import, shown when n > 0.
    // The server recomputes at the click; the confirm names the count it showed.
    if (editName == LIDARR_TAG) scope.launch {
        val r = MetadataApi.tagNotImported(LIDARR_TAG)?.takeIf { it.readable && it.albums + it.songs > 0 } ?: return@launch
        val holder = modal.querySelector("#modal-not-imported") as? HTMLElement ?: return@launch
        holder.innerHTML = """<button id="modal-remove-not-imported-btn" class="btn sm ghost">Remove from the ${r.albums + r.songs} Lidarr did not import</button>"""
        holder.querySelector("#modal-remove-not-imported-btn")?.addEventListener("click") { _ ->
            if (window.confirm("Remove \"$LIDARR_TAG\" from ${r.albums} albums and ${r.songs} songs that Lidarr did not import? This is a removal by hand.")) {
                scope.launch {
                    val done = MetadataApi.removeTagNotImported(LIDARR_TAG)
                    if (done == null || !done.readable) { window.alert("Lidarr could not be read, so nothing was removed"); return@launch }
                    FacetsCache.invalidate()
                    modal.style.display = "none"
                    val sort = (content.querySelector("#metadata-sort") as? HTMLInputElement)?.value ?: "count"
                    val tags = MetadataApi.getTags(sort)
                    content.innerHTML = if (tags == null) errorHtml() else renderTagsTab(tags)
                    if (tags != null) wireTagsTab(content, scope)
                }
            }
        }
    }

    // Wire "View in library" link — navigate via SPA router and close modal
    modal.querySelector("#modal-lib-btn")?.addEventListener("click") { ev ->
        ev.preventDefault()
        modal.style.display = "none"
        val href = (ev.target as? HTMLElement)?.getAttribute("href") ?: return@addEventListener
        App.navigate(href.removePrefix("#"))
    }
    for (i in 0 until swatchEls.length) {
        val s = swatchEls.item(i) as? HTMLElement ?: continue
        s.addEventListener("click") { _ -> selectSwatch(s.getAttribute("data-color") ?: "#6b7280") }
    }

    modal.querySelector("#modal-cancel-btn")?.addEventListener("click") { _ -> modal.style.display = "none" }
    modal.addEventListener("click") { ev ->
        if ((ev.target as? Element) == modal) modal.style.display = "none"
    }

    modal.querySelector("#modal-save-btn")?.addEventListener("click") { _ ->
        scope.launch {
            val name = (modal.querySelector("#modal-tag-name") as? HTMLInputElement)?.value?.trim() ?: ""
            val color = (modal.querySelector("#modal-tag-color") as? HTMLInputElement)?.value ?: "#6b7280"
            val desc = (modal.querySelector("#modal-tag-desc") as? HTMLInputElement)?.value?.trim() ?: ""
            val errEl = modal.querySelector("#modal-tag-error") as? HTMLElement
            if (name.isBlank()) { errEl?.let { it.style.display = "block"; it.textContent = "Name is required" }; return@launch }
            val ok = if (isNew) {
                MetadataApi.createTag(name, color, desc, selectedScopes) != null
            } else {
                MetadataApi.updateTag(name, color, desc, selectedScopes) != null
            }
            if (!ok) { errEl?.let { it.style.display = "block"; it.textContent = if (isNew) "Tag name already exists" else "Save failed" }; return@launch }
            FacetsCache.invalidate()
            modal.style.display = "none"
            // Reload tags tab
            val sort = (content.querySelector("#metadata-sort") as? HTMLInputElement)?.value ?: "count"
            val tags = MetadataApi.getTags(sort)
            content.innerHTML = if (tags == null) errorHtml() else renderTagsTab(tags)
            if (tags != null) wireTagsTab(content, scope)
        }
    }

    modal.querySelector("#modal-delete-btn")?.addEventListener("click") { _ ->
        if (editName != null && window.confirm("Delete tag \"$editName\"? The tag will be removed from the definition list. Items that have it will keep the tag string until their next sync.")) {
            scope.launch {
                MetadataApi.deleteTag(editName)
                FacetsCache.invalidate()
                modal.style.display = "none"
                val sort = (content.querySelector("#metadata-sort") as? HTMLInputElement)?.value ?: "count"
                val tags = MetadataApi.getTags(sort)
                content.innerHTML = if (tags == null) errorHtml() else renderTagsTab(tags)
                if (tags != null) wireTagsTab(content, scope)
            }
        }
    }
}

private fun errorHtml() = """<span class="badge bad">Failed to load — check server connection.</span>"""

// ── Phase 155 — Age ratings tab ──────────────────────────────────────────────────

private fun renderAgeLadder(mapped: List<AgeRatingRow>, unmappedCount: Int, noRatingCount: Int = 0): String {
    val byAge = mapped.filter { it.age != null }.groupBy { it.age!! }.entries.sortedBy { it.key }
    return buildString {
        append("""<div class="age-ladder" id="age-ladder">""")
        for ((age, rows) in byAge) {
            val certWord = if (rows.size == 1) "cert" else "certs"
            val items = rows.sumOf { it.itemCount }
            append("""<span class="age-chip"><b>$age+</b><span class="tiny">${rows.size} $certWord &middot; $items items</span></span>""")
        }
        append(ageNoRatingChipHtml(noRatingCount))   // DEB-6462 (FR-8) — beside n unmapped; gone at 0
        if (unmappedCount > 0) {
            append("""<span class="age-chip warn"><b>$unmappedCount</b><span class="tiny">unmapped</span></span>""")
        }
        append("</div>")
    }
}

// DEB-6462 (FR-8, FR-9) — the section's interface state: which view, the reason filter, the ticks and the bulk panel's draft.
// Held across a repaint of the section and dropped when the tab is left; the lists themselves are always the server's.
private var ageTabUi = AgeTabUi()

private fun renderAgeRatingsTab(data: AgeRatingsResponse): String = buildString {
    append("""<div class="note blue" style="margin-bottom:18px;">Certifications arrive from TMDB in every country&rsquo;s own system &mdash; <b>G</b>, <b>TV-MA</b>, <b>Fr&aring;n 15 &aring;r</b>, <b>Btl</b>&hellip; Map each cascade-resolved value to one <b>normalized age (0&ndash;18)</b>. Ravilo&rsquo;s Maturity filter and kids profiles use only the number &mdash; a title rated <span class="mono-cert">PG-13</span> simply becomes <b>13+</b>, nothing is ever shown as &ldquo;G&rdquo; or &ldquo;TV-PG&rdquo;, and anything with <b>no (mapped) rating is treated as 18</b> when filtering &mdash; never shown as an 18+ badge, and still listed when no maturity range is set. Changes are written through immediately. Which raw certification gets picked per title is a separate setting: <a href="#/settings?tab=metadata">Settings &rarr; Age ratings (region cascade)</a>.</div>""")

    if (!data.cascadeConfigured) {
        append("""<p class="muted tiny">No region cascade is configured yet, so every title currently resolves to no certification (age 18). Configure one in <a href="#/settings?tab=metadata">Settings &rarr; Age ratings</a> to populate this tab.</p>""")
        return@buildString
    }

    append("""<div class="row center" style="margin-bottom:10px;"><h3 style="margin:0;font-size:1.15rem;">Normalized scale</h3><span class="tiny muted" style="margin-left:10px;">what viewers see in Ravilo</span><span class="spacer"></span><span class="tiny" id="age-msg" style="margin-right:10px;"></span><span class="btn sm ghost" id="age-suggest">Suggest mappings</span></div>""")
    append(renderAgeLadder(data.mapped, data.unmapped.size, data.noRating.size))
    append(ageTitlesSectionHtml(data.noRating, data.setHere, ageTabUi, data.titleCount))   // DEB-6462 (FR-8, FR-9)

    append("""<div class="row center" style="margin:22px 0 10px;"><h3 style="margin:0;font-size:1.05rem;">Certification mappings</h3><span class="tiny muted" style="margin-left:10px;">${data.mapped.size} mapped${if (data.unmapped.isNotEmpty()) " &middot; ${data.unmapped.size} unmapped" else ""}</span></div>""")
    if (data.mapped.isEmpty()) {
        append("""<p class="muted tiny">No mapped certifications yet — every raw value found is listed under Unmapped below.</p>""")
    } else {
        append("""<div class="age-table" id="age-table">""")
        for (row in data.mapped) {
            append("""<div class="age-row" data-code="${row.code.esc()}"><span class="mono-cert">${row.code.esc()}</span><span class="sysbadge">${(row.system ?: "—").esc()}</span><span class="tiny muted">${row.itemCount} items</span><span class="spacer"></span><span class="tiny muted arrow">&rarr;</span><span class="age-step"><span class="st-btn" data-d="-1">&minus;</span><span class="st-val">${row.age}+</span><span class="st-btn" data-d="1">+</span></span></div>""")
        }
        append("</div>")
    }

    if (data.unmapped.isNotEmpty()) {
        append("""<h3 style="margin:24px 0 4px;font-size:1.05rem;">Unmapped certifications <span class="tiny muted" style="font-weight:400;">&mdash; seen in the library but not on the scale yet; these titles are treated as <b>18+</b> (hidden from kids profiles) until mapped</span></h3>""")
        append("""<div class="col" style="gap:8px;margin-top:8px;" id="age-unmapped">""")
        for (row in data.unmapped) {
            append("""<div class="unmapped-row age-un" data-code="${row.code.esc()}"><span class="mono-cert">${row.code.esc()}</span><span class="sysbadge">${(row.system ?: "—").esc()}</span><span class="tiny muted">on <b>${row.itemCount}</b> item${if (row.itemCount != 1) "s" else ""}</span><span class="spacer"></span><span class="age-step"><span class="st-btn" data-d="-1">&minus;</span><span class="st-val">18</span><span class="st-btn" data-d="1">+</span></span><span class="btn sm" data-map="1">Map</span></div>""")
        }
        append("</div>")
    }
}

private fun wireAgeRatingsTab(content: HTMLElement, scope: CoroutineScope, data: AgeRatingsResponse) {
    fun reload() { loadTab(content.parentElement ?: content, scope, "ages", "count") }

    // Bug fix (live report, 2026-08-14) — these write-through calls used to ignore their result and
    // always reload as if the save had worked; a persist failure (e.g. the ktoml age_rating_map bug,
    // see ConfigStore.fixAgeRatingMapKeys) was invisible — the page just silently looked unchanged.
    // On failure, show why instead of reloading (a reload would just re-render the same stale state).
    fun showSaveError() {
        val msg = content.querySelector("#age-msg") as? HTMLElement ?: return
        msg.textContent = "Couldn't save — check the server log"
        msg.setAttribute("style", "margin-right:10px;color:var(--bad);")
    }

    // Mapped rows: +/- stepper, write-through on every click.
    val rows = content.querySelectorAll("#age-table .age-row")
    for (i in 0 until rows.length) {
        val row = rows.item(i) as? HTMLElement ?: continue
        val code = row.getAttribute("data-code") ?: continue
        val valEl = row.querySelector(".st-val") as? HTMLElement
        val current = valEl?.textContent?.removeSuffix("+")?.toIntOrNull() ?: continue
        val buttons = row.querySelectorAll(".st-btn")
        for (j in 0 until buttons.length) {
            val btn = buttons.item(j) as? HTMLElement ?: continue
            val delta = btn.getAttribute("data-d")?.toIntOrNull() ?: continue
            btn.addEventListener("click") { _ ->
                val newAge = (current + delta).coerceIn(0, 18)
                if (newAge == current) return@addEventListener
                scope.launch {
                    if (MetadataApi.setAgeRating(code, newAge)) reload() else showSaveError()
                }
            }
        }
    }

    // Unmapped rows: stepper adjusts a local (unpersisted) value, Map commits it.
    val unmapped = content.querySelectorAll("#age-unmapped .age-un")
    for (i in 0 until unmapped.length) {
        val row = unmapped.item(i) as? HTMLElement ?: continue
        val code = row.getAttribute("data-code") ?: continue
        val valEl = row.querySelector(".st-val") as? HTMLElement ?: continue
        val buttons = row.querySelectorAll(".st-btn")
        for (j in 0 until buttons.length) {
            val btn = buttons.item(j) as? HTMLElement ?: continue
            val delta = btn.getAttribute("data-d")?.toIntOrNull() ?: continue
            btn.addEventListener("click") { _ ->
                val cur = valEl.textContent?.toIntOrNull() ?: 18
                valEl.textContent = (cur + delta).coerceIn(0, 18).toString()
            }
        }
        row.querySelector("[data-map]")?.addEventListener("click") { _ ->
            val age = valEl.textContent?.toIntOrNull() ?: 18
            scope.launch {
                if (MetadataApi.setAgeRating(code, age)) reload() else showSaveError()
            }
        }
    }

    wireAgeTitles(content, scope, data)

    content.querySelector("#age-suggest")?.addEventListener("click") { _ ->
        scope.launch {
            if (MetadataApi.suggestAgeRatings() != null) reload() else showSaveError()
        }
    }
}

// DEB-6462 (FR-8, FR-9) — the two lists under the ladder. A tick, a filter or the bulk panel's stepper repaints only the section from
// [ageTabUi]; an apply or a Clear is the server's answer, so the whole tab is reloaded to show what it now holds.
private fun wireAgeTitles(content: HTMLElement, scope: CoroutineScope, data: AgeRatingsResponse) {
    fun repaint(ui: AgeTabUi) {
        ageTabUi = ui
        val mount = content.querySelector("#age-titles") as? HTMLElement ?: return
        mount.outerHTML = ageTitlesSectionHtml(data.noRating, data.setHere, ui, data.titleCount)
        wireAgeTitles(content, scope, data)
    }
    fun reload() { loadTab(content.parentElement ?: content, scope, "ages", "count") }
    val ui = ageTabUi
    fun on(action: String, handler: (HTMLElement) -> Unit) {
        val hits = content.querySelectorAll("#age-titles [data-ar=\"$action\"]")
        for (i in 0 until hits.length) (hits.item(i) as? HTMLElement)?.let { el -> el.addEventListener("click") { if (ui.phase != AgeCardPhase.SAVING) handler(el) } }
    }
    on("view") { repaint(ui.copy(view = it.getAttribute("data-view") ?: "none", applied = null, bulkAge = null, phase = AgeCardPhase.IDLE)) }
    on("reason") { repaint(ui.copy(reason = it.getAttribute("data-reason") ?: "all")) }
    on("tick") { el ->
        val id = el.getAttribute("data-id") ?: return@on
        repaint(ui.copy(ticked = if (id in ui.ticked) ui.ticked - id else ui.ticked + id, applied = null, bulkAge = null))
    }
    on("clear-selection") { repaint(ui.copy(ticked = emptySet(), bulkAge = null)) }
    on("bulk-open") { repaint(ui.copy(bulkAge = if (ui.bulkAge == null) 0 else null, phase = AgeCardPhase.IDLE)) }
    on("minus") { ui.bulkAge?.let { repaint(ui.copy(bulkAge = (it - 1).coerceAtLeast(0), phase = AgeCardPhase.IDLE)) } }
    on("plus") { ui.bulkAge?.let { repaint(ui.copy(bulkAge = (it + 1).coerceAtMost(18), phase = AgeCardPhase.IDLE)) } }
    on("cancel") { repaint(ui.copy(bulkAge = null, phase = AgeCardPhase.IDLE)) }
    on("save") {
        val age = ui.bulkAge ?: return@on
        val ids = ui.ticked.toList()
        repaint(ui.copy(phase = AgeCardPhase.SAVING))
        scope.launch {
            val answer = MediaApi.setAgeRatingBulk(ids, age)
            if (answer == null) { repaint(ui.copy(phase = AgeCardPhase.ERROR)); return@launch }
            // The titles it set leave *No rating* and appear under *Set here*; anything it skipped stays ticked.
            ageTabUi = AgeTabUi(view = ui.view, reason = ui.reason, ticked = answer.skipped.toSet(), applied = answer.set.size to age)
            reload()
        }
    }
    on("clear-row") { el ->
        val id = el.getAttribute("data-id") ?: return@on
        repaint(ui.copy(phase = AgeCardPhase.SAVING))
        scope.launch {
            if (MediaApi.clearAgeRating(id) != null) { ageTabUi = ui.copy(phase = AgeCardPhase.IDLE, applied = null); reload() } else repaint(ui.copy(phase = AgeCardPhase.ERROR))
        }
    }
}

// ---------- Phase 98: Tracker registry tab ----------

private fun renderTrackersTab(trackers: List<TrackerEntry>, groups: List<DetectedTrackerGroup>): String = buildString {
    append("""<div class="note blue" style="margin-bottom:18px;">A torrent announces to one <b>tracker</b>, but that tracker often exposes several announce URLs (mirrors). Define each tracker here with a name and the set of announce <b>hosts</b> that belong to it — the seeding view resolves every torrent to a single named tracker, regardless of which mirror URL it carries.</div>""")
    append("""<div class="row center" style="margin-bottom:12px;"><h3 style="margin:0;font-size:1.15rem;">Trackers</h3>""")
    if (trackers.isNotEmpty()) append("""<span class="muted tiny" style="margin-left:10px;">${trackers.size} defined</span>""")
    append("""<span class="spacer"></span><button id="new-tracker-btn" class="btn sm primary">＋ New tracker</button></div>""")
    if (trackers.isEmpty()) {
        append("""<p class="muted tiny">No trackers defined yet. Name an auto-detected host below or add one manually.</p>""")
    } else {
        append("""<div style="display:grid;grid-template-columns:repeat(auto-fill,minmax(330px,1fr));gap:14px;">""")
        trackers.forEach { t -> append(trackerCardHtml(t)) }
        append("</div>")
    }
    if (groups.isNotEmpty()) {
        append("""<h3 style="margin:28px 0 10px;font-size:1.05rem;">Unmapped announce hosts <span class="tiny muted" style="font-weight:400;">— seen in torrents but not yet assigned to a tracker</span></h3>""")
        append("""<div class="col" style="gap:8px;">""")
        groups.forEach { g ->
            val hostsAttr = g.hosts.joinToString("|") { it.esc() }
            val hostsDisplay = if (g.hosts.size == 1) {
                """<span class="host-name">${g.hosts.first().esc()}</span>"""
            } else {
                """<span class="host-name" style="display:flex;flex-direction:column;gap:2px">${g.hosts.joinToString("") { """<span>${it.esc()}</span>""" }}</span>"""
            }
            append("""<div class="unmapped-row" data-hosts="$hostsAttr">""")
            append(hostsDisplay)
            append("""<span class="tiny muted">seen in <b>${g.torrentCount}</b> torrent${if (g.torrentCount != 1) "s" else ""}</span>""")
            append("""<span class="spacer"></span>""")
            if (trackers.isNotEmpty()) {
                append("""<select class="input trk-assign-select input-fs78" style="padding:2px 8px;height:auto;width:auto" data-hosts="$hostsAttr">""")
                append("""<option value="">Assign to…</option>""")
                trackers.forEach { t -> append("""<option value="${t.name.esc()}">${t.name.esc()}</option>""") }
                append("</select>")
            }
            append("""<button class="btn sm unmapped-name-btn" data-hosts="$hostsAttr">＋ Name as new tracker</button>""")
            append("</div>")
        }
        append("</div>")
    }
}

private fun trackerCardHtml(t: TrackerEntry): String = buildString {
    val encName = dev.jellystructure.encodeURIComponent(t.name)
    val privClass = if (t.isPrivate) "private" else "public"
    append("""<div class="card trk-card" data-tracker="${t.name.esc()}">""")
    // Header row
    append("""<div class="trk-top">""")
    append("""<span class="nm">${t.name.esc()}</span>""")
    append("""<span class="pvt-badge $privClass">$privClass</span>""")
    append("""<span class="spacer"></span>""")
    append("""<button class="btn sm ghost edit-tracker-btn">Edit</button>""")
    append("</div>")
    // Inline host list using design classes
    append("""<div class="host-list">""")
    if (t.hosts.isEmpty()) {
        append("""<span class="muted tiny">No announce hosts — add one below.</span>""")
    } else {
        t.hosts.forEach { h ->
            append("""<div class="host"><span>${h.esc()}</span><span class="hx trk-rm-host" data-host="${h.esc()}" title="Remove mirror">✕</span></div>""")
        }
    }
    append("</div>")
    // Add mirror host field
    append("""<div class="add-host"><input class="input trk-add-host-input" placeholder="add mirror host… e.g. t.newmirror.org" style="flex:1;"><button class="btn sm ghost trk-add-host-btn">Add</button></div>""")
    // Library link with count
    if (t.torrentCount > 0) {
        append("""<div class="trk-meta"><a class="trk-link" href="#/library?tracker=$encName"><b>${t.torrentCount}</b> torrent${if (t.torrentCount != 1) "s" else ""} seeded →</a></div>""")
    } else {
        append("""<div class="trk-meta"><a class="trk-link" href="#/library?tracker=$encName">Library →</a></div>""")
    }
    append("</div>")
}

private fun wireTrackersTab(content: HTMLElement, scope: CoroutineScope, trackers: List<TrackerEntry>, groups: List<DetectedTrackerGroup>) {
    fun reload() { loadTab(content.parentElement ?: content, scope, "trackers", "count") }

    content.querySelector("#new-tracker-btn")?.addEventListener("click") { _ ->
        showTrackerModal(content, scope, null, null)
    }

    // Per-card wiring
    val cards = content.querySelectorAll(".trk-card")
    for (i in 0 until cards.length) {
        val card = cards.item(i) as? HTMLElement ?: continue
        val tname = card.getAttribute("data-tracker") ?: continue
        val t = trackers.firstOrNull { it.name == tname } ?: continue

        // Edit button — opens modal for name/type changes
        card.querySelector(".edit-tracker-btn")?.addEventListener("click") { _ ->
            showTrackerModal(content, scope, t, t.name)
        }

        // ✕ per host (span.hx.trk-rm-host)
        val rmSpans = card.querySelectorAll(".trk-rm-host")
        for (j in 0 until rmSpans.length) {
            val span = rmSpans.item(j) as? HTMLElement ?: continue
            val host = span.getAttribute("data-host") ?: continue
            span.addEventListener("click") { _ ->
                scope.launch {
                    MediaApi.updateTracker(t.name, null, null, t.hosts.filter { it != host })
                    reload()
                }
            }
        }

        // Add mirror host
        val addInput = card.querySelector(".trk-add-host-input") as? HTMLInputElement ?: continue
        val addBtn = card.querySelector(".trk-add-host-btn") as? HTMLElement ?: continue
        addBtn.addEventListener("click") { _ ->
            val newHost = addInput.value.trim()
            if (newHost.isBlank()) return@addEventListener
            scope.launch {
                MediaApi.updateTracker(t.name, null, null, (t.hosts + newHost).distinct())
                reload()
            }
        }
    }

    // Unmapped: "Assign to existing tracker" dropdown
    val assignSelects = content.querySelectorAll(".trk-assign-select")
    for (i in 0 until assignSelects.length) {
        val sel = assignSelects.item(i) as? HTMLElement ?: continue
        val hostsAttr = sel.getAttribute("data-hosts") ?: continue
        val groupHosts = hostsAttr.split("|").filter { it.isNotBlank() }
        sel.addEventListener("change") { _ ->
            val selectedName = (sel as? HTMLInputElement)?.value?.takeIf { it.isNotBlank() } ?: return@addEventListener
            val tracker = trackers.firstOrNull { it.name == selectedName } ?: return@addEventListener
            scope.launch {
                val newHosts = (tracker.hosts + groupHosts).distinct()
                MediaApi.updateTracker(selectedName, null, null, newHosts)
                reload()
            }
        }
    }

    // Unmapped: "Name as new tracker" button
    val nameBtns = content.querySelectorAll(".unmapped-name-btn")
    for (i in 0 until nameBtns.length) {
        val btn = nameBtns.item(i) as? HTMLElement ?: continue
        val hostsAttr = btn.getAttribute("data-hosts") ?: continue
        val groupHosts = hostsAttr.split("|").filter { it.isNotBlank() }
        btn.addEventListener("click") { _ ->
            val stub = TrackerEntry(name = "", isPrivate = true, hosts = groupHosts)
            showTrackerModal(content, scope, stub, null)
        }
    }
}

private fun showTrackerModal(content: HTMLElement, scope: CoroutineScope, existing: TrackerEntry?, editName: String?) {
    val isEdit = editName != null
    val back = document.createElement("div") as HTMLElement
    back.className = "modal-back open"
    val hostLines = (existing?.hosts ?: emptyList()).joinToString("\n") { it.esc() }
    back.innerHTML = """
        <div class="modal">
          <span class="x" id="trk-x">✕</span>
          <h3>${if (isEdit) "Edit tracker" else "New tracker"}</h3>
          <div class="field"><label>Name</label><input id="trk-name" class="input" style="width:100%" placeholder="e.g. FrostSeed" value="${(existing?.name ?: "").esc()}"></div>
          <div class="field"><label>Type</label>
            <div class="seg">
              <span id="trk-priv-btn" ${if (existing?.isPrivate != false) """class="on" """ else ""}>Private</span>
              <span id="trk-pub-btn" ${if (existing?.isPrivate == false) """class="on" """ else ""}>Public</span>
            </div>
            <input type="hidden" id="trk-priv-val" value="${if (existing?.isPrivate != false) "true" else "false"}">
          </div>
          <div class="field">
            <label>Announce hosts <span class="tiny muted">— one per line; all mirrors of this tracker</span></label>
            <textarea id="trk-hosts" class="input input-fs78" rows="3" style="font-family:var(--font-mono);resize:vertical;width:100%" placeholder="t.nordicswarm.org&#10;t.polarswarm.org">$hostLines</textarea>
          </div>
          <div class="tiny muted" style="margin:-4px 0 8px;line-height:1.5;">Match is by host only — the passkey in the path differs per user and is ignored.</div>
          ${if (isEdit) """<div style="margin-bottom:10px"><button id="trk-delete" class="btn sm ghost" style="color:var(--bad)">Delete tracker</button></div>""" else ""}
          <div class="row" style="justify-content:flex-end;gap:8px;margin-top:6px;">
            <button id="trk-cancel" class="btn ghost">Cancel</button>
            <button id="trk-save" class="btn primary">${if (isEdit) "Save" else "Create tracker"}</button>
          </div>
          <span id="trk-msg" class="muted tiny" style="display:block;margin-top:6px"></span>
        </div>""".trimIndent()
    document.body?.appendChild(back)

    // Private/Public toggle via .seg spans
    val privBtn = back.querySelector("#trk-priv-btn") as? HTMLElement
    val pubBtn = back.querySelector("#trk-pub-btn") as? HTMLElement
    val privVal = back.querySelector("#trk-priv-val") as? HTMLInputElement
    privBtn?.addEventListener("click") { _ ->
        privBtn.className = "on"; pubBtn?.className = ""; privVal?.value = "true"
    }
    pubBtn?.addEventListener("click") { _ ->
        pubBtn.className = "on"; privBtn?.className = ""; privVal?.value = "false"
    }

    fun close() { back.remove() }
    back.querySelector("#trk-x")?.addEventListener("click") { _ -> close() }
    back.querySelector("#trk-cancel")?.addEventListener("click") { _ -> close() }
    back.addEventListener("click") { e -> if (e.target == back) close() }

    back.querySelector("#trk-delete")?.addEventListener("click") { _ ->
        if (editName != null && window.confirm("Delete tracker '$editName'?")) {
            scope.launch { MediaApi.deleteTracker(editName); close(); loadTab(content.parentElement ?: content, scope, "trackers", "count") }
        }
    }

    back.querySelector("#trk-save")?.addEventListener("click") { _ ->
        val name = (back.querySelector("#trk-name") as? HTMLInputElement)?.value?.trim() ?: ""
        val priv = privVal?.value != "false"
        val hostsRaw = (back.querySelector("#trk-hosts") as? HTMLTextAreaElement)?.value ?: ""
        val hosts = hostsRaw.split("\n").map { it.trim() }.filter { it.isNotBlank() }
        val msgEl = back.querySelector("#trk-msg") as? HTMLElement
        if (name.isEmpty()) { msgEl?.textContent = "Name is required."; return@addEventListener }
        scope.launch {
            val ok = if (isEdit) MediaApi.updateTracker(editName!!, name.takeIf { it != editName }, priv, hosts)
                     else MediaApi.createTracker(name, priv, hosts)
            if (ok) { close(); loadTab(content.parentElement ?: content, scope, "trackers", "count") }
            else msgEl?.textContent = if (isEdit) "Save failed." else "Name already exists."
        }
    }
}
