@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ui

import dev.jellystructure.api.MediaApi
import dev.jellystructure.api.httpClient
import dev.jellystructure.media.ApplyResult
import dev.jellystructure.media.TrackCommandBuilder
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import dev.jellystructure.resolver.LanguageResolver
import dev.jellystructure.shared.tv.AudioEditionTrackDto
import dev.jellystructure.shared.tv.AudioEditionsDto
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.http.HttpStatusCode
import kotlinx.browser.document
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.events.KeyboardEvent

// ── Model ──────────────────────────────────────────────────────────────────────

internal data class TrkModel(
    val sp: String,
    val kind: TrackKind,
    val codec: String,
    val title: String?,
    var lang: String?,
    var def: Boolean,
    var forced: Boolean,
    val streamIndex: Int = -1,
)

private fun Track.toModel() = TrkModel(specifier, kind, codec, title, language, default, forced, streamIndex)

/** Phase 255 (FR-255-9) — measured short-track ends per file (`path → streamIndex → (endsMs, referenceMs)`),
 *  set by the detail page once `/health/tracks` answers. A row whose stream is here carries *ends at 4:41
 *  of 22:34* in `--bad` ink, so the warning and the track it is about cannot be read apart. Only measured
 *  ends reach this map — a tag hint is never shown as a length. */
object TrackCoverageMarks {
    var byFile: Map<String, Map<Int, Pair<Long, Long>>> = emptyMap()
    fun html(filePath: String, streamIndex: Int): String {
        val (ends, ref) = byFile[filePath]?.get(streamIndex) ?: return ""
        return """<span class="trk-short" style="color:var(--bad);font-weight:600;font-size:.72rem;white-space:nowrap;">ends at ${dev.jellystructure.media.TrackCoverage.mmss(ends)} of ${dev.jellystructure.media.TrackCoverage.mmss(ref)}</span>"""
    }
}

/**
 * Phase 317 (FR-317-15) — the measured audio track's A/V sync mark per file and stream index
 * (*160 ms early*), set by the detail page once `/avsync` answers.
 *
 * 255's [TrackCoverageMarks] shape, and for the same reason: the Tracks & subtitles tab's `.trk` rows do
 * not exist until the tab is opened, so the row renderer asks the store for its own mark instead of the
 * banner reaching into rows that are not there. Reaching in at page load alone left the mark unreachable
 * by construction — three rows, zero marks, measured in a browser (DEB-722).
 */
object AvSyncMarks {
    var byFile: Map<String, Map<Int, String>> = emptyMap()
    fun html(filePath: String, streamIndex: Int): String {
        val mark = byFile[filePath]?.get(streamIndex) ?: return ""
        return """ <span class="trk-avsync badge warn tiny">${mark.esc()}</span>"""
    }
}

/** Phase 273 (FR-273-20) — each sidecar's verdict chips by file name, set by the detail page once
 *  `/subtitles/checks` answers, so a sidecar row rendered later still carries them. */
object SidecarVerdictMarks {
    var byName: Map<String, String> = emptyMap()
    fun html(externalPath: String?): String = externalPath?.substringAfterLast('/')?.let { byName[it] } ?: ""
}

// Phase 127: shared by buildCommandText/renderPending/applyChanges for both audio and subtitle blocks —
// factored out after the Phase 120 bug where this exact diff, duplicated per call site, was fixed
// incorrectly in one place at a time. A per-track flag diff (not just comparing the first default)
// so "keep this one" registers even when the kept track was already first-default.
private fun defaultChanged(model: List<TrkModel>, original: List<TrkModel>): Boolean =
    model.any { m -> original.find { it.sp == m.sp }?.def != m.def }

// ── JS helpers (must be top-level for WASM interop) ──────────────────────────

private fun trkRectBottom(el: HTMLElement): Double = js("el.getBoundingClientRect().bottom")
private fun trkRectLeft(el: HTMLElement): Double = js("el.getBoundingClientRect().left")
private fun trkWinInnerWidth(): Double = js("window.innerWidth")

// ── Searchable language menu ───────────────────────────────────────────────────

private var trkLangMenuEl: HTMLElement? = null
private var trkMenuListenerInstalled = false

private fun ensureTrkMenuDocumentListener() {
    if (trkMenuListenerInstalled) return
    trkMenuListenerInstalled = true
    document.addEventListener("click") { _ ->
        trkLangMenuEl?.remove()
        trkLangMenuEl = null
    }
}

internal fun closeTrkLangMenu() {
    trkLangMenuEl?.remove()
    trkLangMenuEl = null
}

internal fun openTrkLangMenu(anchor: HTMLElement, currentCode: String?, onPick: (String) -> Unit) {
    ensureTrkMenuDocumentListener()
    closeTrkLangMenu()
    injectPickerStyles()  // reuse the shared searchable-picker styling (.lp-*) — no bespoke menu CSS

    // ffprobe languages are often 3-letter (fao/eng); the option list is 2-letter — normalize so the
    // current-selection marker highlights the right row (Phase 45 C). Independent of the Phase 46 writes.
    val current = currentCode?.let { LanguageResolver.normalize(it.trim().lowercase()) }
    val langs = getLanguages()

    val menu = document.createElement("div") as HTMLElement
    menu.className = "lp-dropdown"
    val searchInput = document.createElement("input") as HTMLInputElement
    searchInput.type = "text"
    searchInput.className = "lp-search"
    searchInput.placeholder = "Search language…"
    searchInput.setAttribute("autocomplete", "off")
    val listEl = document.createElement("div") as HTMLElement
    listEl.className = "lp-list"
    menu.appendChild(searchInput)
    menu.appendChild(listEl)
    document.body?.appendChild(menu)
    trkLangMenuEl = menu

    // Stop clicks inside the menu from closing it via the document listener
    menu.addEventListener("click") { it.stopPropagation() }

    // Body-mounted + position:fixed so the menu is never clipped by the episode modal's overflow.
    val bottom = trkRectBottom(anchor)
    val left = trkRectLeft(anchor)
    val winW = trkWinInnerWidth()
    menu.style.setProperty("top", "${bottom + 3}px")
    menu.style.setProperty("left", "${minOf(left, winW - 248)}px")
    menu.style.setProperty("width", "240px")

    var filtered = langs
    var activeIdx = 0

    fun draw() {
        listEl.innerHTML = if (filtered.isEmpty()) {
            """<div class="lp-opt" style="opacity:.6;cursor:default;">No language matches</div>"""
        } else {
            filtered.mapIndexed { i, (code, name) ->
                val cls = "lp-opt" + (if (i == activeIdx) " active" else "") + (if (code == current) " cur" else "")
                """<div class="$cls" data-code="$code">${name.esc()} (${code.esc()})</div>"""
            }.joinToString("")
        }
    }

    fun filter() {
        val q = searchInput.value.trim().lowercase()
        filtered = if (q.isEmpty()) langs
        else langs.filter { (code, name) -> name.lowercase().contains(q) || code.contains(q) }
        activeIdx = 0
        draw()
    }

    fun choose(code: String) {
        onPick(code)
        closeTrkLangMenu()
    }

    searchInput.addEventListener("input") { filter() }
    searchInput.addEventListener("keydown") { e ->
        val ke = e as? KeyboardEvent ?: return@addEventListener
        when (ke.key) {
            "ArrowDown" -> { ke.preventDefault(); activeIdx = minOf(filtered.size - 1, activeIdx + 1); draw() }
            "ArrowUp" -> { ke.preventDefault(); activeIdx = maxOf(0, activeIdx - 1); draw() }
            "Enter" -> { ke.preventDefault(); if (activeIdx < filtered.size) choose(filtered[activeIdx].first) }
            "Escape" -> { ke.preventDefault(); closeTrkLangMenu() }
        }
    }
    listEl.addEventListener("click") { e ->
        val opt = (e.target as? HTMLElement)?.closest(".lp-opt") as? HTMLElement ?: return@addEventListener
        val code = opt.getAttribute("data-code") ?: return@addEventListener
        choose(code)
    }

    draw()
    searchInput.focus()
}

// ── Shell HTML ─────────────────────────────────────────────────────────────────

/**
 * Returns the HTML skeleton for the unified track editor.
 * All element IDs are prefixed with [prefix].
 * For the movie Tracks tab use prefix="trk", for the episode modal use prefix="te".
 */
fun buildUnifiedTrackEditorShell(prefix: String, filePath: String): String {
    val fileName = filePath.substringAfterLast('/')
    return """
        <div id="$prefix-cascade" class="note" style="background:var(--warn-soft);border-color:rgba(245,181,66,.4);display:none;flex;gap:11px;align-items:flex-start;">
          <span class="badge warn" style="flex:none;">Default ≠ resolved</span>
          <div class="tiny" style="line-height:1.6;">The default audio track is <b id="$prefix-cascade-def"></b> but metadata resolves differently. Viewers would <b>read</b> one language while <b>hearing</b> another.
            <span class="btn sm" id="$prefix-cascade-fix" style="margin-left:4px;">Fix default</span>
          </div>
        </div>
        <div class="card" id="$prefix-main-card" style="margin-top:0;">
          <div class="row center">
            <h4 style="margin:0;white-space:nowrap;">Tracks — language &amp; order</h4>
            <span class="seg" id="$prefix-seg" style="margin-left:12px;">
              <span class="on" data-tk="audio">Audio</span><span data-tk="subs">Subtitles</span>
            </span>
            <span class="spacer"></span>
            <span class="chip seeded" id="$prefix-guard" title="qBittorrent seeding guard active — edits blocked while this file is being seeded." style="display:none;">⛨ guard active</span>
            <span class="mono tiny muted wrap-any" id="$prefix-file">${fileName.esc()}</span>
          </div>
          <div class="row center" style="margin-top:8px;gap:10px;flex-wrap:wrap;">
            <span class="tiny muted" id="$prefix-probe-line"></span>
            <span class="spacer"></span>
            <button class="btn sm ghost" id="$prefix-probe-btn">Re-probe file</button>
          </div>
          <div class="tiny muted" style="margin-top:4px;">Reads the file's tracks again. Your track edits are in the file, so none are lost.</div>
          <hr class="dash" style="margin:12px 0;">
          <div class="trk-cols" style="display:grid;grid-template-columns:30px 30px 58px 1fr auto;gap:12px;align-items:center;padding:0 12px 8px;font-size:.68rem;text-transform:uppercase;letter-spacing:.06em;color:var(--ink-dim);font-weight:600;">
            <span></span><span>#</span><span>track</span>
            <span id="$prefix-col-mid">language &amp; codec</span>
            <span style="text-align:right;">default</span>
          </div>
          <div id="$prefix-list"></div>
          <div class="note blue" id="$prefix-explain" style="margin-top:14px;"></div>
            <div class="tiny muted" id="$prefix-reorder-hint" style="margin-top:10px;">Reorder by dragging the grip or the ▲▼ buttons · click a language to change it · ★ sets the default. Changes are <b>saved only when you click Apply</b>.</div>
          <div id="$prefix-pending" style="display:none;margin-top:14px;border:1px solid rgba(245,181,66,.45);border-radius:var(--radius-s);background:var(--warn-soft);padding:14px 16px;">
            <div class="row center" style="margin-bottom:10px;gap:8px;">
              <span class="badge warn" id="$prefix-pending-badge">0 pending</span>
              <span class="spacer"></span>
              <span id="$prefix-apply-msg" class="tiny" style="font-weight:600;"></span>
              <button id="$prefix-discard" class="btn sm ghost">Discard</button>
              <button id="$prefix-apply" class="btn sm">Apply</button>
            </div>
            <div id="$prefix-pending-list" style="display:flex;flex-direction:column;gap:6px;"></div>
          <div id="$prefix-cmd-wrap" style="margin-top:12px;">
            <div class="tiny muted" style="margin-bottom:5px;letter-spacing:.05em;text-transform:uppercase;font-size:.65rem;font-weight:600;">Command preview</div>
            <pre id="$prefix-cmd" style="margin:0;background:var(--fill-2);border:1px solid var(--line);border-radius:var(--radius-s);padding:10px 12px;font-family:'JetBrains Mono',monospace;font-size:.72rem;line-height:1.6;overflow-x:auto;white-space:pre;color:var(--ink-soft);max-height:200px;overflow-y:auto;"></pre>
          </div>
          </div>
        </div>
    """.trimIndent()
}

// ── Wiring ─────────────────────────────────────────────────────────────────────

/**
 * Sets up the full model-driven track editor after the shell HTML is in the DOM.
 *
 * @param prefix       ID prefix matching the shell ("trk" for movie, "te" for episode)
 * @param tracks       Tracks from the media item or episode
 * @param mediaId      Media item ID for API calls
 * @param epFilename   Episode filename for episode-scoped API calls (null → movie)
 * @param scope        CoroutineScope for async API calls
 * @param resolvedLanguage  Resolved metadata language (used for cascade alert on audio)
 * @param filePath     Full file path (for command preview)
 */
fun wireUnifiedTrackEditor(
    prefix: String,
    tracks: List<Track>,
    mediaId: String,
    epFilename: String?,
    scope: CoroutineScope,
    resolvedLanguage: String?,
    filePath: String,
    postApply: (() -> Unit)? = null,
) {
    val audioModel = tracks.filter { it.kind == TrackKind.AUDIO }.map { it.toModel() }.toMutableList()
    // Phase 200 — sidecar subtitles are never part of this editable model: there is no container flag
    // to set/reorder on a file that isn't muxed in, and the backend now rejects any edit attempt on
    // one (FR-200-2's doc). Listed separately, read-only, below the editable rows (FR-200-5).
    val subsModel = tracks.filter { it.kind == TrackKind.SUBTITLE && !it.external }.map { it.toModel() }.toMutableList()
    val externalSubs = tracks.filter { it.kind == TrackKind.SUBTITLE && it.external }
    // Snapshots of the on-disk state — diff against these to compute pending changes.
    val audioOriginal = audioModel.map { it.copy() }.toMutableList()
    val subsOriginal = subsModel.map { it.copy() }.toMutableList()
    var currentKind = "audio"
    var dragIdx: Int? = null

    fun model() = if (currentKind == "audio") audioModel else subsModel

    // Bug fix: this function is called anew every time the Tracks tab is (re-)activated — MediaDetail.kt
    // wires it both at initial render (when ?tab=tracks is already in the URL) and again on every
    // tab-segment click — with no guard against re-entry. Each call attached a fresh set of listeners on
    // top of any already there (getElementById returns the SAME persistent node across calls; nothing
    // ever removed the old ones), so after a reload-then-reclick a single Apply press could fire multiple
    // independent applyChanges() coroutines concurrently, each issuing its own mkvpropedit invocation
    // against the same file — a real race that can leave the file's tracks unchanged. Cloning-and-
    // replacing every element this function attaches a listener to guarantees each call starts from a
    // listener-free node, however many times it's invoked.
    fun freshById(id: String): HTMLElement? {
        val el = document.getElementById(id) as? HTMLElement ?: return null
        val clone = el.cloneNode(true) as HTMLElement
        el.parentNode?.replaceChild(clone, el)
        return clone
    }

    val listEl = freshById("$prefix-list") ?: return
    // DEB-2051 — languages this editor saw refused (an AVI cannot keep one), by track; the row says so (FR-2).
    val refusedHere = LinkedHashMap<String, String>()
    val isMovieEditor = epFilename == null
    // DEB-10766 (DEB-10754 FR-5) — each audio track's edition as the server reads it, by stream index: the Version cell draws from this
    // and nothing else. Read once the editor is up and again from every answer; it never joins Apply.
    var editions: Map<Int, AudioEditionTrackDto> = emptyMap()
    val episodeKey = epFilename.orEmpty()
    val segEl = freshById("$prefix-seg") ?: return
    val colMidEl = document.getElementById("$prefix-col-mid") as? HTMLElement
    val explainEl = document.getElementById("$prefix-explain") as? HTMLElement
    val reorderHintEl = document.getElementById("$prefix-reorder-hint") as? HTMLElement
    val cascadeEl = document.getElementById("$prefix-cascade") as? HTMLElement
    val cascadeDefEl = document.getElementById("$prefix-cascade-def") as? HTMLElement
    val probeLineEl = document.getElementById("$prefix-probe-line") as? HTMLElement
    val probeBtn = freshById("$prefix-probe-btn")

    fun langShortName(code: String?): String {
        if (code.isNullOrBlank()) return "untagged"
        // Phase 72: normalize so a 3-letter tag (eng) resolves to its name, not the raw code.
        val norm = LanguageResolver.normalize(code.trim().lowercase())
        val found = getLanguages().find { it.first == norm || it.first == code }
        return found?.second ?: code
    }

    fun cascade() {
        cascadeEl ?: return
        if (currentKind != "audio" || resolvedLanguage.isNullOrBlank()) {
            cascadeEl.style.display = "none"
            return
        }
        val def = audioModel.find { it.def }
        // Phase 72: compare via canonical equivalence so eng==en doesn't false-fire the banner.
        val show = def != null && !def.lang.isNullOrBlank() && !LanguageResolver.sameLanguage(def.lang, resolvedLanguage)
        cascadeEl.style.display = if (show) "flex" else "none"
        if (show && cascadeDefEl != null && def != null) {
            cascadeDefEl.innerHTML = """<span class="lang">${def.lang!!.esc()}</span> (${langShortName(def.lang)})"""
        }
    }

    val audioExplain = """<div style="display:grid;grid-template-columns:auto 1fr;gap:7px 12px;align-items:baseline;">
        <b style="white-space:nowrap;">▲▼ Order</b><span class="tiny">The track's index in the file. Jellystructure reads audio tracks <b>top-down</b> to decide the <b>metadata language</b> (first match wins); players also fall back to the first track.</span>
        <b style="white-space:nowrap;">★ Default</b><span class="tiny">The track the player <b>auto-selects on playback</b>. Independent of order, changing it <b>never</b> affects the metadata language.</span>
    </div>"""

    val subsExplain = """<div style="display:grid;grid-template-columns:auto 1fr;gap:7px 12px;align-items:baseline;">
        <b style="white-space:nowrap;">★ Default</b><span class="tiny">The subtitle shown automatically when subtitles are on.</span>
        <b style="white-space:nowrap;">⮕ Forced</b><span class="tiny">A <b>separate</b> flag — shows only foreign-dialogue lines over a known-language audio. A track can be forced without being default.</span>
    </div>"""

    // Phase 128 — empty-state (zero tracks, most often a corrupt/truncated file) diagnosis, fetched
    // once lazily and cached; renderList() re-runs when it arrives.
    var diagnosis: MediaApi.ProbeDiagnosis? = null
    var diagnosisLoading = false

    // Pure — renders the current diagnosis state; never triggers a fetch itself (renderList's own
    // empty-list branch owns that, so it can call itself again once the fetch resolves).
    fun emptyStateHtml(): String {
        val d = diagnosis
        if (d == null) {
            return """<div class="note" style="padding:16px;"><span class="muted">Diagnosing…</span></div>"""
        }
        val reason = when (d.status) {
            MediaApi.ProbeStatus.CORRUPT -> "Corrupt container — ${d.detail.esc()}. The file is likely a truncated/incomplete download; replace it to recover the audio."
            MediaApi.ProbeStatus.UNREADABLE -> "File unreadable — ${d.detail.esc()}. Check the path exists and Jellystructure can read it."
            MediaApi.ProbeStatus.PROBE_MISSING -> "ffprobe isn't available on the server — install it to enable track diagnosis."
            MediaApi.ProbeStatus.NO_AUDIO -> "The container was read successfully but has no audio stream at all."
            MediaApi.ProbeStatus.OK -> "Probe found streams, but none landed here — try Re-probe."
            MediaApi.ProbeStatus.UNKNOWN -> "Unknown probe failure — ${d.detail.esc()}"
        }
        val repairAction = if (d.managed)
            """<span class="btn sm" data-act="reacquire">Re-acquire via Sonarr/Radarr</span>"""
        else
            """<div class="tiny muted" style="margin-top:4px;">This file isn't managed by Sonarr/Radarr — replace it at the path above with a complete copy, then Re-probe.</div>"""
        val kindLabel = if (currentKind == "audio") "audio" else "subtitle"
        return """<div class="note" style="background:var(--bad-soft);border:1px solid var(--bad);border-radius:var(--radius-s);padding:14px 16px;">
              <b style="color:var(--bad);">⚠ No $kindLabel tracks detected</b>
              <div class="tiny" style="margin-top:6px;line-height:1.5;">$reason</div>
              <div class="row center" style="gap:6px;margin-top:10px;flex-wrap:wrap;">
                <span class="mono tiny" style="background:var(--fill-2);padding:4px 8px;border-radius:6px;user-select:all;">${filePath.esc()}</span>
                <button data-copy="${filePath.esc()}" class="btn sm ghost" style="font-size:.72rem;padding:3px 8px;">Copy</button>
              </div>
              <div class="row center" style="gap:8px;margin-top:10px;flex-wrap:wrap;">
                <span class="btn sm" data-act="reprobe">Re-probe file</span>
                $repairAction
              </div>
            </div>"""
    }

    // Phase 200 (FR-200-5) — sidecar subtitles, read-only: no drag handle, no order/default/forced
    // controls (there is no container flag on a file that isn't muxed in), visually distinguished with
    // a "sidecar" pill so an operator never mistakes one for an embedded track that just isn't wired up.
    fun externalSubsHtml(): String {
        if (currentKind != "subs" || externalSubs.isEmpty()) return ""
        val rows = externalSubs.joinToString("") { t ->
            val lang = if (t.language.isNullOrBlank()) {
                """<span class="badge bad">no language</span>"""
            } else {
                """<span class="lang">${t.language!!.esc()}</span> <span class="muted tiny">${langShortName(t.language).esc()}</span>"""
            }
            val flags = buildList {
                if (t.sdh) add("SDH")
                if (t.forced) add("forced")
            }.joinToString(" · ")
            """<div class="trk" style="opacity:.85;" data-sidecar="${t.externalPath?.substringAfterLast('/')?.esc() ?: ""}">
              <div class="trk-main">
                <span class="grip" style="visibility:hidden;">⠿</span>
                <span class="pos" style="visibility:hidden;">·</span>
                <span class="trk-mid">
                  <span class="badge" style="font-size:.68rem;" title="Sidecar file: ${t.externalPath?.esc() ?: ""}">sidecar</span>
                  $lang
                  <span class="muted tiny mono">${t.codec.esc()}${if (flags.isNotEmpty()) " · $flags" else ""}</span>
                  <span class="subv">${SidecarVerdictMarks.html(t.externalPath)}</span>
                </span>
              </div>
            </div>"""
        }
        return """<div class="muted tiny" style="margin:10px 0 4px;">Sidecar subtitles (read-only — files beside the video, not part of the container)</div>$rows"""
    }

    // DEB-10766 (FR-5) — the Version cell, on every audio track (not only an ambiguous one, so the owner can label ahead of a second dub).
    fun versionRowHtml(t: TrkModel): String {
        if (currentKind != "audio") return ""
        val v = editions[t.streamIndex] ?: return ""
        return """<div class="trk-ver"><span class="tiny muted">Version</span>${AudioEditionCell.html(mediaId, episodeKey, v)}</div>"""
    }

    fun renderList() {
        val arr = model()
        colMidEl?.textContent = if (currentKind == "audio") "language & codec" else "language, codec & forced"

        // Phase 128 — a zero-track list used to render as a silently blank tab, indistinguishable from
        // "no changes needed"; show why and offer a repair path instead (and hide the now-irrelevant
        // reorder/default explanation while it's up).
        if (arr.isEmpty()) {
            explainEl?.innerHTML = ""
            // DEB-11851 (DEB-11736 FR-1) — an empty subtitle list has nothing to reorder: the explanation's box and the
            // reorder sentence are hidden, not just emptied. The zero-audio card keeps both, as Phase 128 drew it.
            val noSubs = currentKind == "subs"
            explainEl?.style?.display = if (noSubs) "none" else ""
            reorderHintEl?.style?.display = if (noSubs) "none" else ""
            // DEB-11736 (FR-1, FR-2) — a file with no embedded subtitles is ordinary, not a broken one: one
            // muted line (never the diagnosis card, never a diagnose fetch), any sidecars listed under it.
            if (currentKind == "subs") {
                val line = if (externalSubs.isEmpty()) "No subtitles in this file." else "No subtitles inside the file."
                listEl.innerHTML = """<div class="muted tiny" style="padding:12px 4px;">$line</div>""" + externalSubsHtml()
                cascade()
                return
            }
            if (diagnosis == null && !diagnosisLoading) {
                diagnosisLoading = true
                scope.launch {
                    diagnosis = if (epFilename == null) MediaApi.diagnoseTracks(mediaId) else MediaApi.diagnoseEpisodeTracks(mediaId, epFilename)
                    diagnosisLoading = false
                    renderList()
                }
            }
            listEl.innerHTML = emptyStateHtml()
            cascade()
            return
        }

        explainEl?.style?.display = ""
        reorderHintEl?.style?.display = ""
        explainEl?.innerHTML = if (currentKind == "audio") audioExplain else subsExplain
        listEl.innerHTML = arr.mapIndexed { i, t ->
            val isUntagged = t.lang.isNullOrBlank()
            val defsCount = arr.count { it.def }
            val langBadge = if (isUntagged) {
                """<span class="badge bad">no language</span>"""
            } else {
                """<span class="lang">${t.lang!!.esc()}</span> <span class="muted tiny">${langShortName(t.lang).esc()}</span>"""
            }
            val langCell = """<span class="lang-pickwrap" data-act="lang" data-i="$i" style="cursor:pointer;display:inline-flex;align-items:center;gap:3px;padding:2px 4px;border-radius:6px;">$langBadge <span class="muted" style="font-size:.7rem;">▾</span></span>"""
            val metaCell = """<span class="muted tiny mono">${t.codec.esc()}${if (!t.title.isNullOrBlank()) " · &quot;${t.title!!.esc()}&quot;" else ""}</span>"""
            val forcedCell = if (currentKind == "subs") {
                """<label class="row center tiny" style="gap:6px;cursor:pointer;"><span class="mini-toggle${if (t.forced) " on" else ""}" data-act="forced" data-i="$i"></span> forced</label>"""
            } else ""
            val starBtn = when {
                t.def && defsCount == 1 -> """<span class="badge warn">★ default</span>"""
                t.def -> """<span class="btn sm star-btn" data-act="default" data-i="$i">★ keep this one</span>"""
                else -> """<span class="btn sm ghost star-btn" data-act="default" data-i="$i">set default ★</span>"""
            }
            val cvCls = if (isMovieEditor) ContainerConversionUi.rowClass(t.sp) else ""
            val trkCls = buildList {
                if (isUntagged) add("untagged")
                if (t.def) add("isdef")
                if (cvCls.isNotEmpty()) add(cvCls)
            }.joinToString(" ")
            val cvNote = if (isMovieEditor) ContainerConversionUi.rowNoteHtml(t.sp) else ContainerConversionUi.episodeRowNoteHtml(refusedHere[t.sp])
            """<div class="trk $trkCls" data-trk-i="$i" data-stream="${t.streamIndex}" data-file="${filePath.esc()}" draggable="true">
              <div class="trk-main">
                <span class="grip" title="Drag to reorder">⠿</span>
                <span class="ord">
                  <span class="ord-btn" data-act="up" data-i="$i"${if (i == 0) " disabled" else ""}>▲</span>
                  <span class="ord-btn" data-act="down" data-i="$i"${if (i == arr.size - 1) " disabled" else ""}>▼</span>
                </span>
                <span class="pos">${i + 1}</span>
                <span class="trk-mid">
                  <span class="num" style="width:48px;font-size:.75rem;">${t.sp.esc()}</span>
                  $langCell
                  $metaCell
                  ${TrackCoverageMarks.html(filePath, t.streamIndex)}
                  ${AvSyncMarks.html(filePath, t.streamIndex)}
                </span>
                <span class="trk-right">$forcedCell $starBtn</span>
              </div>$cvNote${versionRowHtml(t)}
            </div>"""
        }.joinToString("") + externalSubsHtml()

        cascade()
        // Keep the pagebar audio-flag strip in sync with language/order changes (Phase 87).
        if (currentKind == "audio") refreshPagebarAudioFlags(audioModel)
    }

    // ── Pending-changes panel ───────────────────────────────────────────────────
    val isMkv = filePath.substringAfterLast('.').lowercase() == "mkv"
    val pendingEl  = document.getElementById("$prefix-pending") as? HTMLElement
    val pendingBadge = document.getElementById("$prefix-pending-badge") as? HTMLElement
    val pendingList  = document.getElementById("$prefix-pending-list") as? HTMLElement
    val cmdEl = document.getElementById("$prefix-cmd") as? HTMLElement

    fun pendingRow(desc: String, tool: String, slow: Boolean): String {
        val toolLabel = if (slow) "$tool · slow (remux)" else "$tool · ~40 ms"
        val toolColor = if (slow) "var(--bad)" else "var(--ok)"
        return """<div style="display:flex;align-items:center;justify-content:space-between;gap:12px;font-size:.82rem;">
            <span>${desc.esc()}</span>
            <span style="white-space:nowrap;font-family:'JetBrains Mono',monospace;font-size:.7rem;color:$toolColor;flex:none;">${toolLabel.esc()}</span>
          </div>"""
    }

    // Generates the exact shell commands that Apply will run — mirrors applyChanges() step-by-step.
    // Uses TrackCommandBuilder (shared with the backend runners) so the preview is always faithful.
    fun buildCommandText(): String {
        val cmds = mutableListOf<String>()
        // 1. Language changes — one command per changed track (audio then subs)
        for (trk in audioModel) {
            val orig = audioOriginal.find { it.sp == trk.sp } ?: continue
            if (trk.lang != orig.lang && !trk.lang.isNullOrBlank()) {
                val cmd = if (isMkv) TrackCommandBuilder.mkvLanguage(filePath, trk.streamIndex, trk.lang!!)
                          else       TrackCommandBuilder.ffmpegLanguage(filePath, trk.sp, trk.lang!!)
                cmd?.let { cmds += it }
            }
        }
        for (trk in subsModel) {
            val orig = subsOriginal.find { it.sp == trk.sp } ?: continue
            if (trk.lang != orig.lang && !trk.lang.isNullOrBlank()) {
                val cmd = if (isMkv) TrackCommandBuilder.mkvLanguage(filePath, trk.streamIndex, trk.lang!!)
                          else       TrackCommandBuilder.ffmpegLanguage(filePath, trk.sp, trk.lang!!)
                cmd?.let { cmds += it }
            }
        }
        // 2. Audio default change
        val audioDefChanged = defaultChanged(audioModel, audioOriginal)
        val newDefAudio = audioModel.firstOrNull { it.def }
        if (audioDefChanged && newDefAudio != null) {
            val sameIdx = audioModel.map { it.streamIndex }
            cmds += if (isMkv) TrackCommandBuilder.mkvDefault(filePath, newDefAudio.streamIndex, sameIdx)
                    else       TrackCommandBuilder.ffmpegDefault(filePath, newDefAudio.streamIndex, sameIdx, "a")
        }
        // 3. Subtitle default change
        val subDefChanged = defaultChanged(subsModel, subsOriginal)
        val newDefSub = subsModel.firstOrNull { it.def }
        if (subDefChanged && newDefSub != null) {
            val sameIdx = subsModel.map { it.streamIndex }
            cmds += if (isMkv) TrackCommandBuilder.mkvDefault(filePath, newDefSub.streamIndex, sameIdx)
                    else       TrackCommandBuilder.ffmpegDefault(filePath, newDefSub.streamIndex, sameIdx, "s")
        }
        // 4. Forced flag changes (MKV only — one command per changed track, clears all others)
        if (isMkv) {
            for (trk in subsModel) {
                val orig = subsOriginal.find { it.sp == trk.sp } ?: continue
                if (trk.forced != orig.forced) {
                    val forcedIdx = if (trk.forced) trk.streamIndex else -1
                    cmds += TrackCommandBuilder.mkvForced(filePath, forcedIdx, subsModel.map { it.streamIndex })
                }
            }
        }
        // 5. Reorder — ffmpeg for both MKV and non-MKV (mkvpropedit can't reorder)
        if (audioModel.map { it.sp } != audioOriginal.map { it.sp })
            cmds += TrackCommandBuilder.ffmpegReorder(filePath, audioModel.map { it.streamIndex }, isAudio = true)
        if (subsModel.map { it.sp } != subsOriginal.map { it.sp })
            cmds += TrackCommandBuilder.ffmpegReorder(filePath, subsModel.map { it.streamIndex }, isAudio = false)
        return cmds.joinToString("\n\n")
    }

    fun renderPending() {
        val pendEl = pendingEl ?: return
        val rows = mutableListOf<String>()

        // Audio language changes
        audioModel.forEachIndexed { i, trk ->
            val orig = audioOriginal.getOrNull(i) ?: return@forEachIndexed
            if (trk.lang != orig.lang) {
                val from = if (orig.lang.isNullOrBlank()) "none" else "${orig.lang} (${langShortName(orig.lang)})"
                val to   = if (trk.lang.isNullOrBlank()) "none" else "${trk.lang} (${langShortName(trk.lang)})"
                rows += pendingRow("Audio ${i+1} (${trk.sp}): language  $from → $to", if (isMkv) "mkvpropedit" else "ffmpeg", !isMkv)
            }
        }

        // Audio default change
        val audioDefChanged = defaultChanged(audioModel, audioOriginal)
        val newDefAudio  = audioModel.firstOrNull  { it.def }
        if (audioDefChanged) {
            val pos = audioModel.indexOf(newDefAudio) + 1
            val name = langShortName(newDefAudio?.lang)
            rows += pendingRow("Audio $pos ($name): set as default", if (isMkv) "mkvpropedit" else "ffmpeg", !isMkv)
        }

        // Audio reorder
        if (audioModel.map { it.sp } != audioOriginal.map { it.sp }) {
            val seq = audioModel.joinToString(" → ") { langShortName(it.lang).ifBlank { it.sp } }
            rows += pendingRow("Audio tracks reordered: $seq", "ffmpeg", true)
        }

        // Subtitle language changes
        subsModel.forEachIndexed { i, trk ->
            val orig = subsOriginal.getOrNull(i) ?: return@forEachIndexed
            if (trk.lang != orig.lang) {
                val from = if (orig.lang.isNullOrBlank()) "none" else "${orig.lang} (${langShortName(orig.lang)})"
                val to   = if (trk.lang.isNullOrBlank()) "none" else "${trk.lang} (${langShortName(trk.lang)})"
                rows += pendingRow("Subtitle ${i+1} (${trk.sp}): language  $from → $to", if (isMkv) "mkvpropedit" else "ffmpeg", !isMkv)
            }
        }

        // Subtitle default change
        val subDefChanged = defaultChanged(subsModel, subsOriginal)
        val newDefSub  = subsModel.firstOrNull  { it.def }
        if (subDefChanged) {
            val pos = subsModel.indexOf(newDefSub) + 1
            rows += pendingRow("Subtitle $pos: set as default", if (isMkv) "mkvpropedit" else "ffmpeg", !isMkv)
        }

        // Subtitle forced changes
        subsModel.forEachIndexed { i, trk ->
            val orig = subsOriginal.getOrNull(i) ?: return@forEachIndexed
            if (trk.forced != orig.forced) {
                rows += pendingRow("Subtitle ${i+1}: forced → ${if (trk.forced) "on" else "off"}", if (isMkv) "mkvpropedit" else "ffmpeg", !isMkv)
            }
        }

        // Subtitle reorder
        if (subsModel.map { it.sp } != subsOriginal.map { it.sp }) {
            rows += pendingRow("Subtitle tracks reordered", "ffmpeg", true)
        }

        // FR-9 — no state prints a command: an AVI's language edit can't be run, so its command is not shown either.
        (document.getElementById("$prefix-cmd-wrap") as? HTMLElement)?.style?.display =
            if (filePath.substringAfterLast('.').lowercase() == "avi") "none" else ""
        if (rows.isEmpty()) {
            pendEl.style.display = "none"
        } else {
            pendEl.style.display = "block"
            pendingBadge?.textContent = "${rows.size} pending ${if (rows.size == 1) "change" else "changes"}"
            pendingList?.innerHTML = rows.joinToString("")
            cmdEl?.textContent = buildCommandText()
        }
    }

    // ── Apply / Discard ─────────────────────────────────────────────────────────

    fun discardChanges() {
        // Restore audio model from snapshot
        audioModel.clear()
        audioModel.addAll(audioOriginal.map { it.copy() })
        // Restore sub model from snapshot
        subsModel.clear()
        subsModel.addAll(subsOriginal.map { it.copy() })
        renderList()
        renderPending()
    }

    fun applyChanges() {
        // DEB-2051 (FR-9) — while a conversion runs the rows are locked; nothing here may write to the file under it.
        if (isMovieEditor && ContainerConversionUi.locked()) return
        val applyBtn = document.getElementById("$prefix-apply") as? HTMLElement ?: return
        applyBtn.setAttribute("disabled", "")
        applyBtn.textContent = "Applying…"

        scope.launch {
            var failed = false
            var failureDetail: String? = null   // DEB-11734 (FR-4) — the first language edit's failure line
            var refused = false
            var othersApplied = false
            // DEB-2051 (FR-1/FR-2) — what the server refused because the container (AVI) cannot keep a language. The
            // row goes back to what is on disk — Unknown — and says what was asked for and why it was not kept.
            val newlyRefused = LinkedHashMap<String, String>()

            // 1. Language changes (mkvpropedit/fast — before reorder so specifiers stay valid)
            for (trk in audioModel + subsModel) {
                val orig = (audioOriginal + subsOriginal).find { it.sp == trk.sp }
                if (orig != null && trk.lang != orig.lang && !trk.lang.isNullOrBlank()) {
                    val res = if (epFilename == null) MediaApi.setTrackLanguage(mediaId, trk.sp, trk.lang!!)
                              else MediaApi.setEpisodeTrackLanguage(mediaId, epFilename, trk.sp, trk.lang!!)
                    if (res.refusal != null) { newlyRefused[trk.sp] = trk.lang!!; trk.lang = orig.lang; refused = true }
                    else if (res.error != null) { failed = true; if (failureDetail == null) failureDetail = res.detail }
                    else { res.language?.let { trk.lang = it }; othersApplied = true }
                }
            }
            refusedHere.putAll(newlyRefused)

            // 2. Default changes
            val audioDefChanged = defaultChanged(audioModel, audioOriginal)
            val newDefAudio    = audioModel.firstOrNull { it.def }
            if (audioDefChanged && newDefAudio != null) {
                val err = if (epFilename == null) MediaApi.setDefaultTrack(mediaId, newDefAudio.sp)
                          else MediaApi.setEpisodeDefaultTrack(mediaId, epFilename, newDefAudio.sp)
                if (err != null) failed = true else othersApplied = true
            }
            val subDefChanged = defaultChanged(subsModel, subsOriginal)
            val newDefSub    = subsModel.firstOrNull { it.def }
            if (subDefChanged && newDefSub != null) {
                val err = if (epFilename == null) MediaApi.setDefaultTrack(mediaId, newDefSub.sp)
                          else MediaApi.setEpisodeDefaultTrack(mediaId, epFilename, newDefSub.sp)
                if (err != null) failed = true else othersApplied = true
            }

            // 3. Forced flag changes (subtitles only)
            for (trk in subsModel) {
                val orig = subsOriginal.find { it.sp == trk.sp }
                if (orig != null && trk.forced != orig.forced) {
                    val ok = if (epFilename == null) MediaApi.setForcedFlag(mediaId, trk.sp, trk.forced)
                              else MediaApi.setEpisodeForcedFlag(mediaId, epFilename, trk.sp, trk.forced)
                    if (!ok) failed = true else othersApplied = true
                }
            }

            // 4. Reorder (ffmpeg remux — last, as it changes stream indices on disk). Phase 109: this now
            // enqueues a background job instead of remuxing inline — the order shown here is what will
            // land once the job runs, not what's on disk yet.
            var reorderQueued = false
            val audioNewOrder = audioModel.map { it.sp }
            if (audioNewOrder != audioOriginal.map { it.sp }) {
                val jobId = if (epFilename == null) MediaApi.reorderTracks(mediaId, "audio", audioNewOrder)
                          else MediaApi.reorderEpisodeTracks(mediaId, epFilename, "audio", audioNewOrder)
                if (jobId == null) failed = true else { reorderQueued = true; othersApplied = true }
            }
            val subsNewOrder = subsModel.map { it.sp }
            if (subsNewOrder != subsOriginal.map { it.sp }) {
                val jobId = if (epFilename == null) MediaApi.reorderTracks(mediaId, "subtitle", subsNewOrder)
                          else MediaApi.reorderEpisodeTracks(mediaId, epFilename, "subtitle", subsNewOrder)
                if (jobId == null) failed = true else { reorderQueued = true; othersApplied = true }
            }

            if (!failed) {
                // Update snapshots to match newly-applied disk state
                audioOriginal.clear(); audioOriginal.addAll(audioModel.map { it.copy() })
                subsOriginal.clear();  subsOriginal.addAll(subsModel.map { it.copy() })
            }

            renderList()
            renderPending()
            if (isMovieEditor && newlyRefused.isNotEmpty()) ContainerConversionUi.refused(newlyRefused)
            // DEB-2051 FR-2 (amended 2026-10-23) — a refusal alone says nothing; null = show no message at all.
            val finalMsg = ApplyResult(failed, refused, othersApplied, reorderQueued, failureDetail).messageOf()
            if (finalMsg != null) {
                // Bug fix: #detail-msg lives at the top of the page, well above the fold on the Tracks tab —
                // a "nothing happened" report turned out to be this message firing invisibly off-screen.
                // Show it right next to the button the user is actually looking at too.
                showDetailMsg(finalMsg.esc(), !failed)   // DEB-11734 — the detail is ffmpeg's text, and showDetailMsg writes innerHTML
                (document.getElementById("$prefix-apply-msg") as? HTMLElement)?.let { msgEl ->
                    msgEl.textContent = finalMsg
                    msgEl.style.color = if (failed) "var(--bad)" else "var(--ok)"
                    kotlinx.browser.window.setTimeout({ msgEl.textContent = ""; null }, 5000)
                }
            }

            applyBtn.removeAttribute("disabled")
            applyBtn.textContent = "Apply"

            if (!failed) postApply?.invoke()
        }
    }

    // DEB-8897 (FR-6, FR-7) — the line under the file name is the server's words and tone; the editor derives nothing. Read again after every
    // Re-probe. The button is always live, whether or not the file changed (a stamp that matches does not prove the content is the same).
    fun refreshProbeLine() {
        scope.launch {
            val p = if (epFilename == null) MediaApi.probeLine(mediaId) else MediaApi.probeLineEpisode(mediaId, epFilename)
            probeLineEl?.textContent = p?.line ?: ""
            probeLineEl?.setAttribute("style", if (p?.changed == true) "color:var(--warn);font-weight:600;" else "")
            probeBtn?.setAttribute("class", if (p?.changed == true) "btn sm" else "btn sm ghost")
        }
    }

    // DEB-10766 (FR-5, FR-8) — the editions and the title's suggestions. A read that fails leaves the rows without a cell, as before.
    fun loadEditions() {
        scope.launch {
            try {
                val response = httpClient.get("/api/media/$mediaId/tracks/editions") { if (epFilename != null) parameter("episode", epFilename) }
                if (response.status == HttpStatusCode.OK) {
                    editions = response.body<AudioEditionsDto>().tracks.associateBy { it.streamIndex }
                    renderList()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) { /* no cell — the rest of the editor works */ }
        }
    }

    fun reprobeFile(el: HTMLElement) {
        el.setAttribute("disabled", ""); el.textContent = "Re-probing…"
        scope.launch {
            val fresh = if (epFilename == null) MediaApi.reprobeTracks(mediaId) else MediaApi.reprobeEpisodeTracks(mediaId, epFilename)
            if (fresh != null) {
                val freshModel = fresh.map { it.toModel() }
                audioModel.clear(); audioModel.addAll(freshModel.filter { it.kind == TrackKind.AUDIO })
                subsModel.clear(); subsModel.addAll(freshModel.filter { it.kind == TrackKind.SUBTITLE })
                audioOriginal.clear(); audioOriginal.addAll(audioModel.map { it.copy() })
                subsOriginal.clear(); subsOriginal.addAll(subsModel.map { it.copy() })
                diagnosis = null  // stale — re-fetched lazily only if still empty
                renderList(); renderPending()
                loadEditions()   // DEB-10766 — a file that changed may have made an edition stale
            }
            el.removeAttribute("disabled"); el.textContent = "Re-probe file"
            refreshProbeLine()
        }
    }

    AudioEditionCell.wire(listEl, scope) { _, _, answer -> editions = answer.tracks.associateBy { it.streamIndex } }
    // A row is draggable; a text field inside a draggable row cannot be selected in every browser, so the row stands still while a cell is in use.
    listEl.addEventListener("focusin") { e ->
        val row = (e.target as? HTMLElement)?.closest("[data-trk-i]") as? HTMLElement
        if ((e.target as? HTMLElement)?.closest(".aed") != null) row?.setAttribute("draggable", "false")
    }
    listEl.addEventListener("focusout") { e ->
        (e.target as? HTMLElement)?.closest("[data-trk-i]")?.setAttribute("draggable", "true")
    }

    // ── Event wiring ────────────────────────────────────────────────────────────
    probeBtn?.addEventListener("click") { probeBtn.let { reprobeFile(it) } }
    refreshProbeLine()
    loadEditions()


    // Event delegation on track list — all actions update the local model only; Apply writes to disk.
    listEl.addEventListener("click") { e ->
        val el = (e.target as? HTMLElement)?.closest("[data-act]") as? HTMLElement ?: return@addEventListener
        val act = el.getAttribute("data-act") ?: return@addEventListener

        // Phase 128 — empty-state actions (no track index involved).
        if (act == "reprobe") {
            reprobeFile(el)
            return@addEventListener
        }
        if (act == "reacquire") {
            el.setAttribute("disabled", ""); el.textContent = "Requesting…"
            scope.launch {
                val result = if (epFilename == null) MediaApi.reacquire(mediaId) else MediaApi.reacquireEpisode(mediaId, epFilename)
                el.removeAttribute("disabled")
                el.textContent = when {
                    result == null -> "Request failed"
                    result.ok -> "Rescan queued ✓"
                    else -> result.detail
                }
            }
            return@addEventListener
        }

        val i = el.getAttribute("data-i")?.toIntOrNull() ?: return@addEventListener
        if (isMovieEditor && ContainerConversionUi.locked()) return@addEventListener   // FR-9 — locked while the conversion runs
        val arr = model()
        when (act) {
            "up" -> if (i > 0) {
                val tmp = arr[i - 1]; arr[i - 1] = arr[i]; arr[i] = tmp
                renderList(); renderPending()
            }
            "down" -> if (i < arr.size - 1) {
                val tmp = arr[i + 1]; arr[i + 1] = arr[i]; arr[i] = tmp
                renderList(); renderPending()
            }
            "default" -> {
                arr.forEach { it.def = false }; arr[i].def = true
                renderList(); renderPending()
            }
            "forced" -> {
                arr[i].forced = !arr[i].forced
                renderList(); renderPending()
            }
            "lang" -> {
                e.stopPropagation()
                val anchor = (e.target as? HTMLElement)?.closest(".lang-pickwrap") as? HTMLElement ?: el
                openTrkLangMenu(anchor, arr[i].lang) { code ->
                    arr[i].lang = code
                    renderList(); renderPending()
                }
            }
        }
    }

    // Drag-and-drop reorder
    listEl.addEventListener("dragstart") { e ->
        val row = (e.target as? HTMLElement)?.closest("[data-trk-i]") as? HTMLElement ?: return@addEventListener
        dragIdx = row.getAttribute("data-trk-i")?.toIntOrNull()
        row.classList.add("dragging")
    }
    listEl.addEventListener("dragend") { _ ->
        dragIdx = null
        clearDragHighlights(listEl)
    }
    listEl.addEventListener("dragover") { e ->
        e.preventDefault()
        val row = (e.target as? HTMLElement)?.closest("[data-trk-i]") as? HTMLElement ?: return@addEventListener
        val to = row.getAttribute("data-trk-i")?.toIntOrNull() ?: return@addEventListener
        val from = dragIdx ?: return@addEventListener
        clearDragHighlights(listEl)
        if (to != from) row.classList.add(if (to < from) "drop-before" else "drop-after")
    }
    listEl.addEventListener("drop") { e ->
        e.preventDefault()
        if (isMovieEditor && ContainerConversionUi.locked()) return@addEventListener
        val row = (e.target as? HTMLElement)?.closest("[data-trk-i]") as? HTMLElement ?: return@addEventListener
        val to = row.getAttribute("data-trk-i")?.toIntOrNull() ?: return@addEventListener
        val from = dragIdx ?: return@addEventListener
        if (from == to) return@addEventListener
        val arr = model()
        val moved = arr.removeAt(from)
        arr.add(to, moved)
        dragIdx = null
        renderList(); renderPending()
    }

    // Segment switch
    segEl.addEventListener("click") { e ->
        val s = (e.target as? HTMLElement)?.closest("[data-tk]") as? HTMLElement ?: return@addEventListener
        segEl.querySelectorAll("[data-tk]").let { nodes ->
            for (i in 0 until nodes.length) (nodes.item(i) as? HTMLElement)?.classList?.remove("on")
        }
        s.classList.add("on")
        currentKind = if (s.getAttribute("data-tk") == "subs") "subs" else "audio"
        renderList()
    }

    // Cascade fix — deferred like all other edits
    freshById("$prefix-cascade-fix")?.addEventListener("click") { _ ->
        if (resolvedLanguage.isNullOrBlank()) return@addEventListener
        val target = audioModel.find { it.lang == resolvedLanguage } ?: audioModel.firstOrNull() ?: return@addEventListener
        audioModel.forEach { it.def = false }
        target.def = true
        renderList(); renderPending()
    }

    freshById("$prefix-apply")?.addEventListener("click") { _ -> applyChanges() }
    freshById("$prefix-discard")?.addEventListener("click") { _ -> discardChanges() }

    // Initial render
    if (isMovieEditor) ContainerConversionUi.onChange = { renderList() }   // the row sub-line and lock follow the notice
    renderList()
}

private fun clearDragHighlights(listEl: HTMLElement) {
    val nodes = listEl.querySelectorAll(".trk")
    for (i in 0 until nodes.length) {
        val el = nodes.item(i) as? HTMLElement ?: continue
        el.classList.remove("dragging", "drop-before", "drop-after")
    }
}

// ── CSS Injection ──────────────────────────────────────────────────────────────

fun injectTrackEditorStyles() {
    if (document.getElementById("trk-editor-styles") != null) return
    val style = document.createElement("style") as? org.w3c.dom.HTMLStyleElement ?: return
    style.id = "trk-editor-styles"
    style.textContent = """
        .trk { border:1px solid var(--line);border-radius:var(--radius-s);background:var(--fill-2);padding:10px 12px;transition:border-color .15s,box-shadow .15s,opacity .15s,transform .12s; }
        .trk+.trk { margin-top:8px; }
        .trk.untagged { background:var(--bad-soft);border-color:var(--bad); }
        .trk.isdef { border-color:rgba(245,181,66,.45);box-shadow:inset 3px 0 0 var(--warn); }
        .trk.dragging { opacity:.4; }
        .trk.drop-before { box-shadow:0 -3px 0 var(--hi); }
        .trk.drop-after { box-shadow:0 3px 0 var(--hi); }
        /* .trk-main's grid is detail.css's (DEB-2051): a copy here, injected later, would beat its phone-width restack. */
        .grip { cursor:grab;color:var(--ink-dim);font-size:1.05rem;line-height:1;text-align:center;user-select:none;letter-spacing:-2px; }
        .grip:active { cursor:grabbing; }
        .ord { display:flex;flex-direction:column;gap:3px; }
        .ord-btn { width:26px;height:16px;display:inline-flex;align-items:center;justify-content:center;font-size:.6rem;border:1px solid var(--line-2);border-radius:5px;background:var(--fill-3);color:var(--ink-soft);cursor:pointer;transition:all .12s; }
        .ord-btn:hover { background:var(--hi-soft);color:var(--hi);border-color:var(--hi); }
        .ord-btn[disabled] { opacity:.3;pointer-events:none; }
        .trk .pos { font-family:'JetBrains Mono',monospace;font-size:.9rem;font-weight:600;color:var(--ink);text-align:center; }
        .trk-mid { display:flex;align-items:center;gap:11px;flex-wrap:wrap;min-width:0; }
        .trk-right { display:flex;align-items:center;gap:8px;justify-content:flex-end; }
        .lang-pickwrap:hover { background:var(--hi-soft); }
        .star-btn { cursor:pointer; }
        .mini-toggle { width:38px;height:21px;border:1px solid var(--line-2);border-radius:20px;background:var(--fill-3);position:relative;cursor:pointer;flex:none;transition:background .2s;display:inline-block; }
        .mini-toggle::after { content:'';position:absolute;top:2px;left:2px;width:15px;height:15px;border-radius:50%;background:var(--ink-soft);transition:left .2s,background .2s; }
        .mini-toggle.on { background:var(--grad);border-color:transparent; }
        .mini-toggle.on::after { left:auto;right:2px;background:#fff; }
        .seeded { background:var(--warn-soft);border-color:rgba(245,181,66,.4);color:var(--warn);cursor:help; }
    """.trimIndent()
    document.head?.appendChild(style)
}

/**
 * Update `#audio-flags` in the pagebar from the current (possibly mutated) audio model,
 * keeping the flag strip live without a full page rebuild.
 */
internal fun refreshPagebarAudioFlags(audioModel: List<TrkModel>) {
    val el = document.getElementById("audio-flags") as? HTMLElement ?: return
    el.innerHTML = flagStripHtml("Audio", audioModel.map { it.lang })
}
