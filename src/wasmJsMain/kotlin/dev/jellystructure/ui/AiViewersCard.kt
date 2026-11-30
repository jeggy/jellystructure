package dev.jellystructure.ui

import dev.jellystructure.api.AiApi
import dev.jellystructure.api.AiViewerRow
import dev.jellystructure.api.AiViewersSummary
import kotlinx.browser.document
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.events.KeyboardEvent

/*
 * DEB-2830 (DEB-2823, FR-1.1, FR-1.2) — Settings ▸ AI ▸ the Re-rank job: one switch per Jellyfin user, drawn from the design round
 * `2026-10-29-ai-per-viewer-and-schedule` (`vw-*` in wf.css, `.pfx` for the note and the disabled switch).
 *
 * Everything on it is the server's: `GET /api/ai/viewers` (every user, with the sentences for the default, the last-seen line and the AI order) and
 * `GET /api/ai/viewers/summary` (the count line, the three tabs, the fold, why every switch is disabled). A press calls `PUT /api/ai/viewers/{id}`
 * and the row becomes the answer; the switch stays where it was, dimmed, until then (no optimistic state). The filter and the three tabs are view
 * controls over the server's list, and the fold opens in place; none of them is a round trip.
 */
internal object AiViewersCard {
    const val HOST = "ai-rerank-viewers"

    private var rows: List<AiViewerRow>? = null
    private var summary: AiViewersSummary? = null
    private var failed = false
    private var filter = ""
    private var tab = "all"
    private var foldOpen = false
    private val saving = mutableSetOf<String>()
    private val refused = mutableMapOf<String, String>()
    private var scope: CoroutineScope? = null

    /** The host the card is drawn into; Settings ▸ AI puts it under the Re-rank job's status lines. */
    fun hostHtml(): String = """<div id="$HOST" class="pfx" style="margin-top:14px"></div>"""

    fun wire(s: CoroutineScope) {
        scope = s
        rows = null; summary = null; failed = false; filter = ""; tab = "all"; foldOpen = false
        saving.clear(); refused.clear()
        val host = document.getElementById(HOST) ?: return
        host.addEventListener("click") { e -> onClick(e.target as? HTMLElement ?: return@addEventListener) }
        host.addEventListener("input") { e ->
            val input = e.target as? HTMLInputElement ?: return@addEventListener
            if (input.getAttribute("data-vw-filter") == null) return@addEventListener
            filter = input.value
            // Only the list changes while typing: the box keeps its focus and its caret.
            paintList()
        }
        host.addEventListener("keydown") { e ->
            val k = (e as? KeyboardEvent)?.key
            val t = e.target as? HTMLElement ?: return@addEventListener
            if ((k == "Enter" || k == " ") && t.getAttribute("data-vw-user") != null) { e.preventDefault(); onClick(t) }
        }
        paint()
        load()
    }

    private fun load() {
        val s = scope ?: return
        s.launch {
            val r = AiApi.viewers()
            val sum = AiApi.viewersSummary()
            failed = r == null || sum == null
            rows = r; summary = sum
            paint()
        }
    }

    private fun onClick(target: HTMLElement) {
        val tabEl = target.closest("[data-vw-tab]") as? HTMLElement
        if (tabEl != null) { tab = tabEl.getAttribute("data-vw-tab") ?: "all"; paint(); return }
        if ((target.closest("[data-vw-fold]") as? HTMLElement) != null) { foldOpen = true; paint(); return }
        val sw = target.closest("[data-vw-user]") as? HTMLElement ?: return
        val id = sw.getAttribute("data-vw-user") ?: return
        val row = rows?.firstOrNull { it.userId == id } ?: return
        if (summary?.aiOff != null || id in saving) return
        saving += id; refused.remove(id)
        paint()
        scope?.launch {
            val answer = AiApi.setViewer(id, !row.rerank)
            saving -= id
            if (answer == null) refused[id] = "The server did not take that — the switch is as it was."
            else rows = rows?.map { if (it.userId == id) answer else it }
            // The counts, the tabs and the fold are the server's, and they moved with the switch.
            summary = AiApi.viewersSummary() ?: summary
            paint()
        }
    }

    private fun visible(all: List<AiViewerRow>): Pair<List<AiViewerRow>, Boolean> {
        val byTab = when (tab) { "people" -> all.filter { !it.test }; "test" -> all.filter { it.test }; else -> all }
        val q = filter.trim().lowercase()
        val byName = if (q.isEmpty()) byTab else byTab.filter { q in it.name.lowercase() }
        val folding = q.isEmpty() && !foldOpen && byName.any { it.folded }
        return (if (folding) byName.filter { !it.folded } else byName) to folding
    }

    private fun rowHtml(r: AiViewerRow): String {
        val busy = r.userId in saving
        val off = summary?.aiOff != null
        val none = r.lastSeen.startsWith("Never")
        val noOrder = r.aiOrder == "No AI order yet"
        return """
          <div class="vw-row${if (r.test) " vw-test" else ""}${if (busy) " vw-saving" else ""}" data-vw-row="${r.userId.esc()}">
            <div class="vw-n">${r.name.esc()}<span class="vw-why">${(if (busy) "Saving…" else r.reason).esc()}</span></div>
            <div class="vw-cell${if (none) " vw-none" else ""}">${if (none) r.lastSeen.esc() else "<b>${r.lastSeen.esc()}</b>"}</div>
            <div class="vw-cell${if (noOrder) " vw-none" else ""}">${r.aiOrder.esc()}</div>
            <div class="vw-sw"><span class="toggle${if (r.rerank) " on" else ""}${if (off) " dis" else ""}" role="switch" aria-checked="${r.rerank}" aria-label="Re-rank ${r.name.esc()} with AI" tabindex="0" data-vw-user="${r.userId.esc()}"></span></div>
            ${r.said?.let { """<div class="vw-said">${it.esc()}</div>""" } ?: ""}
            ${refused[r.userId]?.let { """<div class="vw-said" style="border-left-color:var(--bad)">${it.esc()}</div>""" } ?: ""}
          </div>"""
    }

    private fun skeleton(): String {
        val row = """<div class="vw-sk-row"><span class="vw-sk w3"></span><span class="vw-sk w2"></span><span class="vw-sk w1"></span><span class="vw-sk-sw"></span></div>"""
        return """<div class="vw-list">$row$row$row$row</div><div class="vw-shown">Reading the users from the media server…</div>"""
    }

    private fun listHtml(all: List<AiViewerRow>): String {
        val (shown, folding) = visible(all)
        val sum = summary
        val head = """<div class="vw-head"><span>Jellyfin user</span><span>Ravilo device</span><span>Recommended row</span><span>Re-rank</span></div>"""
        val fold = if (folding && sum?.foldedHead != null) """
          <div class="vw-fold"><div><div class="t">${sum.foldedHead.esc()}</div><div class="s">${(sum.foldedSub ?: "").esc()}</div></div>
          <button type="button" class="btn sm ghost" data-vw-fold="1">Show them</button></div>""" else ""
        val line = if (folding && sum?.shownLine != null) """<div class="vw-shown">${sum.shownLine.esc()}</div>""" else ""
        val empty = if (shown.isEmpty()) """<div class="vw-shown">No user matches.</div>""" else ""
        return """$head<div class="vw-list">${shown.joinToString("") { rowHtml(it) }}$fold</div>$line$empty"""
    }

    private fun paintList() {
        val all = rows ?: return
        (document.getElementById("ai-vw-list") as? HTMLElement)?.innerHTML = listHtml(all)
    }

    private fun paint() {
        val host = document.getElementById(HOST) as? HTMLElement ?: return
        val all = rows
        val sum = summary
        val focusFilter = (document.activeElement as? HTMLElement)?.getAttribute("data-vw-filter") != null
        val caret = (document.activeElement as? HTMLInputElement)?.selectionStart
        val note = sum?.aiOff?.let { """<div class="pf-note warn" style="margin-bottom:14px"><b>Use AI is off</b> ${it.esc()}</div>""" } ?: ""
        val bar = if (sum == null) "" else """
          <div class="vw-bar">
            <input class="input" type="search" placeholder="Filter by name" value="${filter.esc()}" data-vw-filter="1" aria-label="Filter the users by name">
            <span class="seg">${sum.tabs.mapIndexed { i, t ->
                val key = listOf("all", "people", "test").getOrElse(i) { "all" }
                """<span${if (key == tab) """ class="on"""" else ""} data-vw-tab="$key">${t.esc()}</span>"""
            }.joinToString("")}</span>
            <span class="spacer" style="flex:1"></span>
            <span class="vw-count">${sum.line.esc()}</span>
          </div>"""
        host.innerHTML = """
          $note
          <div style="font-size:.86rem;font-weight:600">Re-rank with AI</div>
          <p class="hint" style="margin:4px 0 0">Every user the media server can read, so one can be switched off before their first device signs in. A user with no choice of their own is on — unless their name starts with <b>Test</b> or <b>qa-</b>, which is a test account and is off.</p>
          $bar
          <div id="ai-vw-list">${when {
              failed -> """<div class="vw-shown">Couldn't read the users — the rest of this page is unaffected.</div>"""
              all == null -> skeleton()
              else -> listHtml(all)
          }}</div>"""
        if (focusFilter) (host.querySelector("[data-vw-filter]") as? HTMLInputElement)?.let { it.focus(); if (caret != null) it.setSelectionRange(caret, caret) }
    }
}
