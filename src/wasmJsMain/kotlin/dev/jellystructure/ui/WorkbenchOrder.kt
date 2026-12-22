package dev.jellystructure.ui

import dev.jellystructure.api.MediaApi
import dev.jellystructure.api.SplitRowPreview
import dev.jellystructure.model.sizeBytes
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.franchisesOf
import dev.jellystructure.model.ratingScore
import dev.jellystructure.model.recencyKey
import dev.jellystructure.shared.tv.ConditionGroup
import dev.jellystructure.shared.tv.DEFAULT_MIN_VOTES
import dev.jellystructure.shared.tv.RowConfig
import dev.jellystructure.shared.tv.RowOrder
import dev.jellystructure.shared.tv.RowPool
import dev.jellystructure.shared.tv.RowSort
import dev.jellystructure.shared.tv.RowSplit
import dev.jellystructure.shared.tv.RowWindow
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.events.Event

/**
 * Phase 225 (FR-225-9) — the row editor's **Order** section: a port of the design mockup's `orderHtml()`
 * (`design/app/ravilo-builders.js`, direction 2 · "Arrange the row") into the shipped Kotlin workbench.
 *
 * The preview is lined up by the SAME function the server serves the row with ([RowOrder.resolve]), so
 * what the admin arranges is what the TV shows. Everything is said in words — never "asc"/"desc".
 * State lives here; [Workbench] only opens it, feeds it the row's current matches, and reads the result.
 */
data class WbOrderResult(val sort: RowSort?, val pinned: List<String>, val limit: Int?, val splitBy: String? = null,
                         val pool: String? = null, val window: RowWindow? = null)

private var ordActive = false
private var ordBy = "added"
private var ordDesc = true
private var ordHand = false                       // "Hand-picked first"
private var ordPins = mutableListOf<String>()
private var ordLimit = RowOrder.DEFAULT_LIMIT
private var ordMatches: List<MediaItem> = emptyList()
private var ordScopeName: String? = null          // the collection this row lives in, for the stale-pin note
private var ordSearch = ""
private var ordDragId: String? = null
private var ordSplit: String? = null              // DEB-2837 (FR-6.6), DEB-9684 (FR-8) — RowConfig.splitBy: one row per franchise, theme, director or actor
private var ordFilmsPossible = true               // the row's Include (with the collection's) can hold films
private var ordScope: CoroutineScope? = null
// DEB-9684 (FR-9, FR-11) — Home rows only: the pools on offer (null = a collection's row, which offers neither), the row's pool and its yearly window.
private var ordPools: List<RowPool>? = null
private var ordPool: String? = null
private var ordFrom = ""
private var ordTo = ""
private var ordRotationDays = 3
// DEB-9684 (FR-8) — a row split by theme or person: the row's title and own tree, and the rows the SERVER says it would
// serve. [ordSplitAsked] is what that answer was asked for (split, pool floor, match set); a change asks again.
private var ordTitle: String? = null
private var ordRowTree = ConditionGroup()
private var ordSplitRows: List<SplitRowPreview>? = null
private var ordSplitAsked: String? = null
private var ordMatchGen = 0
private var ordAskSplit: (suspend (split: String, floor: Int?) -> List<SplitRowPreview>?)? = null
// DEB-6225 (FR-225-9) — what a stale pin is: its catalogue entry by id, null = gone from the library altogether.
// A stale pin is by definition not among [ordMatches], so the editor asks the catalogue once per id (the media
// route takes a Jellyfin id) and a re-render never asks again.
private val ordStaleItems = mutableMapOf<String, MediaItem?>()
private val ordStaleAsked = mutableSetOf<String>()

private fun idOf(m: MediaItem) = m.jellyfinId ?: m.id
private fun splitFranchise() = ordSplit == RowOrder.SPLIT_FRANCHISE
/** A split by theme or person, which keeps the row's sort (FR-8); a franchise split is always in release order. */
private fun splitNamed() = ordSplit != null && !splitFranchise()
private fun poolFloor(): Int? = ordPool?.let { id -> ordPools?.firstOrNull { it.id == id }?.minTitles }
/** DEB-9684 (FR-12) — the keys on offer: `rotating` is for Home rows, and the server rejects it on a collection's row. */
private fun keysOnOffer() = RowOrder.KEYS.filter { it != RowOrder.SORT_ROTATING || ordScopeName == null }
private fun words() = RowOrder.directionWords(ordBy, ordDesc, ordRotationDays)
private fun keyLabel(by: String) = when (by) { "title" -> "Title"; "year" -> "Release year"; "size" -> "Size"; "rating" -> "Rating"; RowOrder.SORT_ROTATING -> "Rotates"; else -> "Date added" }

internal fun wbOrderOpen(row: RowConfig?, collectionName: String?, scope: CoroutineScope? = null, pools: List<RowPool>? = null, rotationDays: Int = 3) {
    ordActive = row != null
    ordPools = pools; ordRotationDays = rotationDays
    ordPool = row?.pool?.takeIf { p -> pools?.any { it.id == p } == true }; ordFrom = row?.window?.from.orEmpty(); ordTo = row?.window?.to.orEmpty()
    ordScope = scope; ordStaleItems.clear(); ordStaleAsked.clear()
    val s = row?.sort ?: RowSort()
    ordBy = s.by.takeIf { it in RowOrder.KEYS && (it != RowOrder.SORT_ROTATING || collectionName == null) } ?: "added"; ordDesc = s.descending
    ordPins = row?.pinned.orEmpty().distinct().toMutableList()
    ordHand = ordPins.isNotEmpty()
    ordLimit = RowOrder.effectiveLimit(row?.limit)
    ordMatches = emptyList(); ordScopeName = collectionName; ordSearch = ""
    ordSplit = row?.splitBy?.takeIf { it in RowOrder.SPLITS }; ordFilmsPossible = true
    if (splitNamed()) ordHand = false   // FR-8 — hand-picks are ignored
    ordTitle = row?.title; ordRowTree = ConditionGroup(); ordSplitRows = null; ordSplitAsked = null; ordAskSplit = null
}

/** DEB-2837 (FR-6.6) — the franchise split is on offer only while the row can contain films; an Include of Series or
 *  Music videos switches it off, since such a row would serve nothing. */
internal fun wbOrderSetFilmsPossible(possible: Boolean) { ordFilmsPossible = possible; if (!possible && splitFranchise()) ordSplit = null }

internal fun wbOrderActive() = ordActive

/** What Apply writes. Absent stays absent (FR-225-11): the default order/count are `null`, and *Hand-picked
 *  first* with nothing picked saves as the plain key. */
fun workbenchOrderResult(): WbOrderResult {
    // DEB-2837 (FR-6.4) — a split row is always in release order: no sort and no hand-picks are saved for it.
    val window = if (ordPools == null || (ordFrom.isBlank() && ordTo.isBlank())) null else RowWindow(ordFrom.trim(), ordTo.trim())
    val pool = ordPool.takeIf { ordPools != null }
    if (splitFranchise()) return WbOrderResult(null, emptyList(), ordLimit.takeIf { it != RowOrder.DEFAULT_LIMIT }, RowOrder.SPLIT_FRANCHISE, pool, window)
    val sort = RowSort(ordBy, ordDesc).takeIf { it != RowSort() }
    // DEB-9684 (FR-8) — a row split by theme or person keeps its sort; its hand-picks are ignored, so none are saved.
    return WbOrderResult(sort, if (ordHand && ordSplit == null) ordPins.toList() else emptyList(), ordLimit.takeIf { it != RowOrder.DEFAULT_LIMIT }, ordSplit, pool, window)
}

/** [rowTree] is the row's own tree (a theme split reads its themes from it) and [askSplit] asks the server which rows a
 *  split by theme or person would serve from these matches (DEB-9684, FR-8). */
internal fun wbOrderSetMatches(items: List<MediaItem>, rowTree: ConditionGroup = ConditionGroup(), askSplit: (suspend (split: String, floor: Int?) -> List<SplitRowPreview>?)? = null) {
    ordMatches = items; ordRowTree = rowTree; ordAskSplit = askSplit; ordMatchGen++
    wbOrderRender()
}

private fun ordered(): List<MediaItem> = RowOrder.resolveAll(
    ordMatches, RowSort(ordBy, ordDesc), if (ordHand) ordPins else emptyList(),
    id = ::idOf, added = { it.recencyKey() }, year = { it.year }, title = { it.title }, sortName = { it.sortName },
    size = { it.sizeBytes() },   // Phase 268 — the same rule the server serves the row with
    rating = { it.ratingScore(DEFAULT_MIN_VOTES) },   // DEB-2837 (FR-4) — and the rating
)

// A toast is usually raised right BEFORE a re-render (which replaces the toast element), so it is held
// here and shown by the render that follows — seen in the browser 2026-09-17: the "released N hand-picks"
// message never appeared.
private var ordPendingToast: String? = null
private fun ordToast(msg: String) { ordPendingToast = msg }
private fun ordShowToast() {
    val msg = ordPendingToast ?: return
    val host = document.getElementById("wb-order-toast") as? HTMLElement ?: return
    ordPendingToast = null
    host.textContent = msg; host.style.opacity = "1"
    window.setTimeout({ (document.getElementById("wb-order-toast") as? HTMLElement)?.let { if (it.textContent == msg) it.style.opacity = "0" }; null }, 3200)
}

/** Asks the catalogue for each stale pin not yet asked (one lookup each; a 404 = no longer in the library) and
 *  re-renders when one lands, unless the editor was reopened on another row meanwhile. */
private fun ordResolveStale(ids: List<String>) {
    val scope = ordScope ?: return
    for (id in ids) {
        if (!ordStaleAsked.add(id)) continue
        scope.launch {
            val found = MediaApi.get(id)
            if (!ordActive || id !in ordStaleAsked) return@launch
            ordStaleItems[id] = found
            wbOrderRender()
        }
    }
}

/** FR-225-9's note for one stale pin; none while its lookup is still out, so an id is never printed. */
private fun staleNote(id: String): String? {
    if (!ordStaleItems.containsKey(id)) return null
    val m = ordStaleItems[id]
    val where = ordScopeName?.let { " in <b>${it.esc()}</b>" } ?: ""
    val lead = if (m == null) "A hand-picked title that is no longer in the library no longer matches this row$where."
        else "<b>${m.title.esc()}</b> is hand-picked but no longer matches this row$where."
    return """<div class="note warn" style="margin-top:8px"><span class="tiny">$lead It stays in your list and is skipped on the TV until it matches again, or you release it.</span></div>"""
}

private fun thumb(m: MediaItem): String =
    posterImgHtml(m, "https://image.tmdb.org/t/p/w185", 185, phClass = "wb-noimg")

internal fun wbOrderRender() {
    if (!ordActive) return
    val host = document.getElementById("wb-order") as? HTMLElement ?: return
    val byId = ordMatches.associateBy(::idOf)
    val livePins = ordPins.filter { it in byId }
    val stale = ordPins.filter { it !in byId }
    ordResolveStale(stale)
    val atCeiling = ordPins.size >= ordLimit
    fun seg(sel: String, extraHand: Boolean) = buildString {
        append("""<span class="seg">""")
        for (k in keysOnOffer()) append("""<span class="${if (!ordHand && ordBy == k && !extraHand || extraHand && ordBy == k) "on" else ""}" data-$sel="$k">${keyLabel(k)}</span>""")
        if (!extraHand) append("""<span class="${if (ordHand) "on" else ""}" data-$sel="hand">Hand-picked first</span>""")
        append("</span>")
    }
    val strip = if (ordSplit != null || !ordHand) "" else buildString {
        append("""<div class="wbo-strip" id="wbo-strip"><div class="wbo-zone" data-zone="pins">""")
        ordPins.forEachIndexed { i, id ->
            val m = byId[id]
            if (m != null) append("""<div class="wbo-tile pin" draggable="true" data-id="${id.esc()}" title="${m.title.esc()}"><b class="wbo-n">${i + 1}</b>${thumb(m)}<span class="wbo-x" data-unpin="${id.esc()}">✕</span></div>""")
            else {
                val known = ordStaleItems[id]   // null while asked or when gone: today's ? tile
                val tip = known?.let { "${it.title} — no longer matches this row" } ?: "No longer matches this row"
                append("""<div class="wbo-tile pin stale" data-id="${id.esc()}" title="${tip.esc()}"><b class="wbo-n">${i + 1}</b>${if (known != null) thumb(known) else """<div class="wb-noimg">?</div>"""}<span class="wbo-x" data-unpin="${id.esc()}">✕</span></div>""")
            }
        }
        if (ordPins.isEmpty()) append("""<span class="tiny muted" style="align-self:center;padding:0 8px">Click a title to hand-pick it →</span>""")
        append("""</div><div class="wbo-seam"><span>then ${if (ordBy == "title") "title " else ""}${words()}</span></div><div class="wbo-zone rest" data-zone="rest">""")
        val rest = ordered().filter { idOf(it) !in livePins }
        rest.take(14).forEach { m -> append("""<div class="wbo-tile${if (atCeiling) " locked" else ""}" draggable="${!atCeiling}" data-id="${idOf(m).esc()}" title="${m.title.esc()}">${thumb(m)}</div>""") }
        if (rest.size > 14) append("""<span class="wbo-more">+${rest.size - 14}</span>""")
        append("</div></div>")
        if (atCeiling) append("""<div class="tiny muted" style="margin-top:6px">All $ordLimit places are hand-picked — release one, or show more titles, to pick another.</div>""")
        else {
            append("""<div style="display:flex;gap:8px;align-items:center;margin-top:8px"><input id="wbo-search" class="input" placeholder="Pin a title…" value="${ordSearch.esc()}" style="max-width:240px">""")
            if (ordSearch.length >= 2) {
                val hits = ordMatches.filter { it.title.contains(ordSearch, ignoreCase = true) && idOf(it) !in ordPins }.take(6)
                append("""<span class="wbo-hits">""" + (if (hits.isEmpty()) """<span class="tiny muted">No match in this row</span>""" else hits.joinToString("") { """<span class="chip" style="cursor:pointer" data-pinhit="${idOf(it).esc()}">${it.title.esc()}</span>""" }) + "</span>")
            }
            append("</div>")
        }
        append("""<div style="display:flex;gap:10px;align-items:center;margin-top:10px"><span class="tiny muted">Then the rest by</span>${seg("rest", true)}<button class="btn sm ghost" id="wbo-dir2" type="button">${words()}</button></div>""")
        for (id in stale) staleNote(id)?.let { append(it) }
    }
    // DEB-2837 (FR-6.6), DEB-9684 (FR-8) — one row, or one row per franchise (only while the row can hold films), theme, director or actor.
    val splitSwitch = run {
        val offered = listOf(null) + RowOrder.SPLITS.filter { it != RowOrder.SPLIT_FRANCHISE || ordFilmsPossible }
        val opts = offered.joinToString("") { v -> """<option value="${v.orEmpty()}"${if (ordSplit == v) " selected" else ""}>${if (v == null) "One row" else "One row per ${RowSplit.word(v)}"}</option>""" }
        val hint = when (ordSplit) {
            null -> ""
            RowOrder.SPLIT_FRANCHISE -> "Each film series gets its own row, in release order."
            RowOrder.SPLIT_KEYWORD -> "Each theme this row's Theme condition names gets its own row. Put {name} in the row's title for the theme."
            RowOrder.SPLIT_DIRECTOR -> "Each director gets a row. Put {name} in the row's title: Directed by {name}."
            else -> "Each of a title's first ${RowSplit.ACTOR_BILLING} billed actors gets a row. Put {name} in the row's title: Starring {name}."
        }
        """<div class="wbo-split"><b>Serve as</b> <select id="wbo-split">$opts</select> <span class="tiny muted">$hint</span></div>"""
    }
    // DEB-9684 (FR-9, FR-11) — Home rows only: which pool the row rotates in, and the dates it shows between each year.
    val rotation = ordPools?.let { pools ->
        val opts = """<option value=""${if (ordPool == null) " selected" else ""}>none</option>""" + pools.joinToString("") { """<option value="${it.id.esc()}"${if (ordPool == it.id) " selected" else ""}>${it.name.ifBlank { it.id }.esc()}</option>""" }
        """<div class="wbo-rot" style="display:flex;gap:10px;align-items:center;flex-wrap:wrap;margin-bottom:10px"><span class="tiny muted">Rotates in</span><select id="wbo-pool">$opts</select>
          <span class="tiny muted">Show between</span><input id="wbo-from" class="input" placeholder="MM-DD" maxlength="5" value="${ordFrom.esc()}" style="width:84px"><span class="tiny muted">and</span><input id="wbo-to" class="input" placeholder="MM-DD" maxlength="5" value="${ordTo.esc()}" style="width:84px"><span class="tiny muted">every year</span></div>"""
    }.orEmpty()
    host.innerHTML = """
      <div class="wbo">
        $rotation
        $splitSwitch
        <div class="wbo-head"><b>Order</b>
          ${if (splitFranchise()) """<span class="tiny muted">Each franchise in release order, newest franchise first</span>""" else if (splitNamed()) seg("rest", true) else seg("by", false)}
          ${if (ordHand || splitFranchise() || ordBy == RowOrder.SORT_ROTATING) "" else """<button class="btn sm ghost" id="wbo-dir" type="button">${words()}</button>"""}
          <span class="spacer"></span>
          <span style="display:inline-flex;align-items:center;gap:8px;white-space:nowrap"><span class="tiny muted">Show</span><span class="wbo-step"><b id="wbo-dec" class="${if (ordLimit <= maxOf(RowOrder.MIN_LIMIT, ordPins.size)) "off" else ""}">−</b><span id="wbo-limit">$ordLimit</span><b id="wbo-inc" class="${if (ordLimit >= RowOrder.DEFAULT_LIMIT) "off" else ""}">+</b></span><span class="tiny muted">titles</span></span>
        </div>
        $strip
        <div id="wb-order-toast" class="wbo-toast"></div>
      </div>"""
    wbOrderWire()
    wbOrderRenderPreview()
    ordShowToast()
}

/** The Matches panel: in the chosen order, numbered when that order is not the default, faded with a
 *  dashed edge past the limit; the count line says where the limit falls. */
private fun wbOrderRenderPreview() {
    val prev = document.getElementById("wb-preview") as? HTMLElement ?: return
    if (splitFranchise()) { wbOrderRenderFranchises(prev); return }
    if (splitNamed()) { wbOrderRenderSplitRows(prev); return }
    val list = ordered()
    val numbered = ordHand || RowSort(ordBy, ordDesc) != RowSort() || ordLimit != RowOrder.DEFAULT_LIMIT
    prev.innerHTML = list.take(60).mapIndexed { i, m ->
        val past = i >= ordLimit
        """<div class="wb-pcard${if (past) " wbo-past" else ""}" title="${m.title.esc()}" style="position:relative">${thumb(m)}${if (numbered && !past) """<b class="wbo-n">${i + 1}</b>""" else ""}</div>"""
    }.joinToString("")
    (document.getElementById("wb-count") as? HTMLElement)?.let { el ->
        val total = list.size
        el.innerHTML = "<b>$total title(s) match</b>" + if (total > ordLimit) """<div class="tiny muted" style="margin-top:3px">The TV shows the first $ordLimit in this order, See all shows every one.</div>""" else ""
    }
}

/** DEB-2837 (FR-6.6) — the Matches panel of a split row: the rows the server would serve (the same [franchisesOf]
 *  it builds them from): name, film count, then the films in release order. */
private fun wbOrderRenderFranchises(prev: HTMLElement) {
    val franchises = franchisesOf(ordMatches)
    prev.innerHTML = franchises.joinToString("") { f ->
        """<div class="wbo-fr"><div class="wbo-fr-h"><b>${f.name.esc()}</b> <span class="tiny muted">${f.films.size} films</span></div><div class="wbo-fr-films">${f.films.take(ordLimit).joinToString("") { m -> """<div class="wb-pcard" title="${m.title.esc()}">${thumb(m)}</div>""" }}</div></div>"""
    }
    (document.getElementById("wb-count") as? HTMLElement)?.innerHTML =
        if (franchises.isEmpty()) "<b>No franchise of two or more films</b>" else "<b>${franchises.size} franchise${if (franchises.size == 1) "" else "s"}</b>"
}

/** DEB-9684 (FR-8) — the Matches panel of a row split by theme or person: the rows the server says it would serve from
 *  these matches (asked once per split, pool floor and match set), each with its title and its titles in the row's order. */
private fun wbOrderRenderSplitRows(prev: HTMLElement) {
    val split = ordSplit ?: return
    val count = document.getElementById("wb-count") as? HTMLElement
    if (split == RowOrder.SPLIT_KEYWORD && RowSplit.themes(ordRowTree).isEmpty()) {
        prev.innerHTML = ""; count?.innerHTML = "<b>${RowSplit.KEYWORD_PROBLEM.esc()}</b>"; return
    }
    val floor = poolFloor()
    val asked = "$split|$floor|$ordMatchGen"
    if (ordSplitAsked != asked) {
        ordSplitAsked = asked; ordSplitRows = null
        val ask = ordAskSplit
        if (ask != null) ordScope?.launch {
            val rows = ask(split, floor)
            if (!ordActive || ordSplitAsked != asked) return@launch
            ordSplitRows = rows ?: emptyList()
            wbOrderRenderPreview()
        }
    }
    val rows = ordSplitRows
    if (rows == null) { prev.innerHTML = ""; count?.innerHTML = """<span class="muted tiny">Computing…</span>"""; return }
    val inOrder = ordered()
    prev.innerHTML = rows.joinToString("") { r ->
        val ids = r.ids.toSet()
        """<div class="wbo-fr"><div class="wbo-fr-h"><b>${RowSplit.title(ordTitle, r.name).esc()}</b> <span class="tiny muted">${r.ids.size} titles</span></div><div class="wbo-fr-films">${inOrder.filter { idOf(it) in ids }.take(ordLimit).joinToString("") { m -> """<div class="wb-pcard" title="${m.title.esc()}">${thumb(m)}</div>""" }}</div></div>"""
    }
    val word = RowSplit.word(split)
    val rule = if (floor != null) "Every $word with $floor or more titles; the pool picks from them."
        else "Every $word with ${RowSplit.MIN_TITLES} or more titles, at most ${RowSplit.MAX_ROWS} rows: the ones with the most titles."
    count?.innerHTML = (if (rows.isEmpty()) "<b>No $word with ${floor ?: RowSplit.MIN_TITLES} or more titles</b>" else "<b>${rows.size} row${if (rows.size == 1) "" else "s"}</b>") +
        """<div class="tiny muted" style="margin-top:3px">$rule</div>"""
}

private fun on(sel: String, type: String, handler: (HTMLElement, Event) -> Unit) {
    val els = document.querySelectorAll("#wb-order $sel")
    for (i in 0 until els.length) { val el = els.item(i) as? HTMLElement ?: continue; el.addEventListener(type) { e -> handler(el, e) } }
}

private fun pin(id: String, at: Int? = null) {
    if (id in ordPins) { if (at != null) { ordPins.remove(id); ordPins.add(at.coerceIn(0, ordPins.size), id) }; return }
    if (ordPins.size >= ordLimit) { ordToast("All $ordLimit places are hand-picked — release one, or show more titles, to pick another."); return }   // shown by the render every caller does next
    if (ordMatches.none { idOf(it) == id }) return                       // pins come only from the row's matches (FR-225-4)
    if (at == null) ordPins.add(id) else ordPins.add(at.coerceIn(0, ordPins.size), id)
}

private fun wbOrderWire() {
    (document.getElementById("wbo-pool") as? org.w3c.dom.HTMLSelectElement)?.addEventListener("change") { e ->
        ordPool = (e.target as? org.w3c.dom.HTMLSelectElement)?.value?.ifBlank { null }
        if (splitNamed()) wbOrderRenderPreview()   // FR-8 — the pool's floor decides which rows qualify
    }
    (document.getElementById("wbo-from") as? HTMLInputElement)?.addEventListener("input") { e -> ordFrom = (e.target as? HTMLInputElement)?.value.orEmpty() }
    (document.getElementById("wbo-to") as? HTMLInputElement)?.addEventListener("input") { e -> ordTo = (e.target as? HTMLInputElement)?.value.orEmpty() }
    (document.getElementById("wbo-split") as? org.w3c.dom.HTMLSelectElement)?.addEventListener("change") { e ->
        ordSplit = (e.target as? org.w3c.dom.HTMLSelectElement)?.value?.takeIf { it in RowOrder.SPLITS }
        if (splitNamed()) ordHand = false   // FR-8 — hand-picks are ignored; they come back with "Hand-picked first" on one row
        wbOrderRender()
    }
    on("[data-by]", "click") { el, _ ->
        val v = el.getAttribute("data-by") ?: return@on
        if (v == "hand") ordHand = true
        else {
            if (ordHand && ordPins.isNotEmpty()) ordToast("Released ${ordPins.size} hand-pick${if (ordPins.size == 1) "" else "s"} — the row is now lined up by ${keyLabel(v).lowercase()}.")
            if (ordHand) ordPins.clear()
            ordHand = false
            if (ordBy != v) { ordBy = v; ordDesc = v != "title" }        // each key's natural first direction
        }
        wbOrderRender()
    }
    on("[data-rest]", "click") { el, _ -> val v = el.getAttribute("data-rest") ?: return@on; if (ordBy != v) { ordBy = v; ordDesc = v != "title" }; wbOrderRender() }
    on("#wbo-dir", "click") { _, _ -> ordDesc = !ordDesc; wbOrderRender() }
    on("#wbo-dir2", "click") { _, _ -> ordDesc = !ordDesc; wbOrderRender() }
    on("#wbo-inc", "click") { _, _ -> if (ordLimit < RowOrder.DEFAULT_LIMIT) { ordLimit++; wbOrderRender() } }
    on("#wbo-dec", "click") { _, _ ->
        when {
            ordLimit <= RowOrder.MIN_LIMIT -> Unit
            ordLimit <= ordPins.size -> { ordToast("Release a hand-pick to show fewer than $ordLimit."); ordShowToast() }   // a pin is never dropped behind your back
            else -> { ordLimit--; wbOrderRender() }
        }
    }
    on("[data-unpin]", "click") { el, e -> e.stopPropagation(); ordPins.remove(el.getAttribute("data-unpin")); wbOrderRender() }
    on(".wbo-zone.rest .wbo-tile", "click") { el, _ -> el.getAttribute("data-id")?.let { pin(it) }; wbOrderRender() }
    on("[data-pinhit]", "click") { el, _ -> el.getAttribute("data-pinhit")?.let { pin(it) }; ordSearch = ""; wbOrderRender() }
    (document.getElementById("wbo-search") as? HTMLInputElement)?.let { input ->
        input.addEventListener("input") { ordSearch = input.value; wbOrderRender(); (document.getElementById("wbo-search") as? HTMLInputElement)?.let { n -> n.focus(); n.setSelectionRange(n.value.length, n.value.length) } }
    }
    // Drag: within the pins to reorder, across the seam to pin / release.
    on(".wbo-tile[draggable=true]", "dragstart") { el, _ -> ordDragId = el.getAttribute("data-id") }
    on(".wbo-zone", "dragover") { _, e -> e.preventDefault() }
    on(".wbo-zone", "drop") { zone, e ->
        e.preventDefault()
        val id = ordDragId ?: return@on; ordDragId = null
        if (zone.getAttribute("data-zone") == "rest") { ordPins.remove(id); wbOrderRender(); return@on }
        // drop index = the pin tile under the pointer, else the end
        val target = (e.target as? HTMLElement)?.closest(".wbo-tile.pin") as? HTMLElement
        val at = target?.getAttribute("data-id")?.let { ordPins.indexOf(it) }?.takeIf { it >= 0 }
        pin(id, at ?: ordPins.size.let { if (id in ordPins) it - 1 else it })
        wbOrderRender()
    }
}

internal const val WB_ORDER_CSS = """
        .wbo { margin:14px 0 4px; padding:12px 14px; border:1px solid var(--line); border-radius:10px; }
        .wbo-split { display:flex; gap:8px; align-items:center; flex-wrap:wrap; margin-bottom:10px; }
        .wbo-fr { margin-bottom:12px; } .wbo-fr-h { margin-bottom:4px; }
        .wbo-fr-films { display:flex; gap:6px; flex-wrap:wrap; }
        .wbo-head { display:flex; gap:10px; align-items:center; flex-wrap:wrap; }
        .wbo-step { display:inline-flex; align-items:center; gap:8px; border:1px solid var(--line); border-radius:8px; padding:2px 8px; }
        .wbo-step b { cursor:pointer; user-select:none; padding:0 4px; } .wbo-step b.off { opacity:.3; cursor:default; }
        .wbo-strip { display:flex; align-items:stretch; gap:0; margin-top:12px; overflow-x:auto; padding-bottom:4px; }
        .wbo-zone { display:flex; gap:6px; min-height:96px; align-items:stretch; padding:2px; }
        .wbo-zone.rest { opacity:.55; }
        .wbo-seam { flex:none; display:flex; align-items:center; margin:0 10px; border-left:2px dashed var(--line-2, rgba(255,255,255,.28)); padding-left:8px; }
        .wbo-seam span { writing-mode:vertical-rl; transform:rotate(180deg); font-size:.68rem; color:var(--ink-dim, #8a8fa3); white-space:nowrap; }
        .wbo-tile { position:relative; flex:none; width:62px; aspect-ratio:2/3; border-radius:7px; overflow:hidden; background:var(--fill-3); cursor:pointer; }
        .wbo-tile img { width:100%; height:100%; object-fit:cover; pointer-events:none; }
        .wbo-tile.pin { cursor:grab; outline:2px solid var(--acc, #7b6ef0); }
        .wbo-tile.stale { outline-style:dashed; opacity:.5; } .wbo-tile.locked { cursor:not-allowed; }
        .wbo-n { position:absolute; top:3px; left:3px; min-width:16px; padding:0 4px; border-radius:6px; background:rgba(0,0,0,.72); color:#fff; font-size:.66rem; line-height:16px; text-align:center; }
        .wbo-x { position:absolute; top:3px; right:3px; width:16px; height:16px; border-radius:50%; background:rgba(0,0,0,.72); color:#fff; font-size:.6rem; line-height:16px; text-align:center; cursor:pointer; }
        .wbo-more { align-self:center; padding:0 8px; font-size:.75rem; color:var(--ink-dim, #8a8fa3); }
        .wbo-hits { display:flex; gap:6px; flex-wrap:wrap; }
        .wbo-past { opacity:.35; outline:1px dashed var(--line-2, rgba(255,255,255,.28)); }
        .wbo-toast { margin-top:8px; font-size:.78rem; color:var(--warn, #f5b74a); opacity:0; transition:opacity .25s; min-height:1em; }
"""
