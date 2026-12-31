package dev.jellystructure.ui

import dev.jellystructure.api.httpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.browser.document
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLSelectElement

// ── a-title-shows-its-extras FR-12/FR-13 (DEB-11750) — Arrange extras: the overview is one table (owner, decision 334abeb8) ──
// The finder's answer, each title's proposal (where each file would go, what would not move, why Apply is off) and each press's
// result all come from the server. This file keeps only what the operator has typed into a row, and sends it to /proposal on change.

@Serializable
private data class XaStep(val step: String, val ok: Boolean, val detail: String)

@Serializable
private data class XaCand(
    val path: String,
    val rel: String,
    @SerialName("size_bytes") val sizeBytes: Long = 0,
    @SerialName("runtime_ms") val runtimeMs: Long? = null,
    val signals: List<String> = emptyList(),
    @SerialName("proposed_main") val proposedMain: Boolean = false,
    @SerialName("default_kind") val defaultKind: String = "extra",
    @SerialName("default_name") val defaultName: String = "",
    @SerialName("name_required") val nameRequired: Boolean = false,
)

@Serializable
private data class XaChoice(@SerialName("main_path") val mainPath: String, val title: String, val year: Int? = null)

@Serializable
private data class XaFinding(
    val key: String,
    val library: String = "",
    val kind: String = "movie",
    val title: String? = null,
    val year: Int? = null,
    @SerialName("media_id") val mediaId: String? = null,
    @SerialName("main_path") val mainPath: String? = null,
    val proposed: Boolean = false,
    val folder: String = "",
    @SerialName("own_folder") val ownFolder: String? = null,
    val others: List<String> = emptyList(),
    val candidates: List<XaCand> = emptyList(),
    val choices: List<XaChoice> = emptyList(),
    val state: String = "waiting",
    val steps: List<XaStep> = emptyList(),
    val error: String? = null,
    @SerialName("history_id") val historyId: Long? = null,
)

@Serializable
private data class XaResult(
    @SerialName("ran_at") val ranAt: Long = 0,
    val running: Boolean = false,
    val applying: Boolean = false,
    val findings: List<XaFinding> = emptyList(),
    val error: String? = null,
)

@Serializable
private data class XaRowChoice(val path: String, val becomes: String, val kind: String? = null, val name: String? = null)

@Serializable
private data class XaRequest(val key: String, @SerialName("main_path") val mainPath: String? = null, val rows: List<XaRowChoice> = emptyList())

@Serializable
private data class XaPropRow(
    val path: String,
    val becomes: String,
    val kind: String? = null,
    val name: String? = null,
    val target: String? = null,
    val refusal: String? = null,
    @SerialName("name_error") val nameError: String? = null,
)

@Serializable
private data class XaProposal(
    val key: String,
    val rows: List<XaPropRow> = emptyList(),
    @SerialName("main_path") val mainPath: String? = null,
    @SerialName("own_folder") val ownFolder: String? = null,
    @SerialName("main_target") val mainTarget: String? = null,
    @SerialName("can_apply") val canApply: Boolean = false,
    val reason: String? = null,
)

@Serializable
private data class XaMoveAnswer(val state: String = "", val steps: List<XaStep> = emptyList(), val error: String? = null)

@Serializable
private data class XaHistoryRequest(@SerialName("history_id") val historyId: Long)

private val xaJson = Json { ignoreUnknownKeys = true; explicitNulls = false }

/** What the operator has chosen for one file: the three things a row lets them change. */
private class XaEdit(var becomes: String, var kind: String, var name: String)

private class XaTitle(val f: XaFinding) {
    val edits = LinkedHashMap<String, XaEdit>()
    var mainPath: String? = f.mainPath
    var proposal: XaProposal? = null
    init {
        for (c in f.candidates) edits[c.path] = XaEdit(if (c.proposedMain) "main" else "extra", c.defaultKind, c.defaultName)
    }
    fun request() = XaRequest(f.key, mainPath.takeIf { f.mainPath == null }, f.candidates.map { c -> edits.getValue(c.path).let { XaRowChoice(c.path, it.becomes, it.kind, it.name) } })
}

private class XaState(var titles: List<XaTitle>, var running: Boolean, var applying: Boolean, var error: String?)

/** Jellyfin's own kind folders, in the order the spec lists them (a-title-shows-its-extras FR-12). */
private val XA_KINDS = listOf(
    "extra" to "Extra", "behind_the_scenes" to "Behind the scenes", "featurette" to "Featurette", "deleted_scene" to "Deleted scene",
    "interview" to "Interview", "scene" to "Scene", "short" to "Short", "clip" to "Clip", "trailer" to "Trailer",
)

private val XA_BECOMES = listOf("extra" to "An extra", "main" to "The main title", "leave" to "Leave it")

private const val XA_MODAL = "xa-modal"

private suspend fun xaGet(): XaResult? = runCatching {
    val r = httpClient.get("/api/extras-arrange")
    if (r.status == HttpStatusCode.NoContent) null else xaJson.decodeFromString(XaResult.serializer(), r.body<String>())
}.getOrNull()

private suspend fun xaProposal(t: XaTitle): XaProposal? = runCatching {
    httpClient.post("/api/extras-arrange/proposal") { contentType(ContentType.Application.Json); setBody(xaJson.encodeToString(XaRequest.serializer(), t.request())) }
        .body<String>().let { xaJson.decodeFromString(XaProposal.serializer(), it) }
}.getOrNull()

private fun xaTitles(r: XaResult?, old: List<XaTitle>?): List<XaTitle> =
    (r?.findings ?: emptyList()).map { f ->
        // A finding the operator has already been editing keeps what they typed; a result changes only its own state.
        old?.firstOrNull { it.f.key == f.key && it.f.candidates.map { c -> c.path } == f.candidates.map { c -> c.path } }
            ?.let { prev -> XaTitle(f).also { n -> n.edits.putAll(prev.edits); n.mainPath = prev.mainPath; n.proposal = prev.proposal } }
            ?: XaTitle(f)
    }

private fun xaOpen(t: XaTitle) = t.f.state == "waiting" || t.f.state == "failed"

/** Opens the overview. [focusMediaId] opens it at that title (the title page's *Arrange…*). */
internal fun openArrangeExtras(scope: CoroutineScope, focusMediaId: String? = null, after: () -> Unit) {
    xaModal("""<h3>Videos that look like extras</h3><p class="tiny muted">Looking at the library…</p>""")
    scope.launch {
        val first = xaGet()
        val st = XaState(xaTitles(first, null), first?.running == true, first?.applying == true, first?.error)
        xaRender(scope, st, after)
        xaProposeAll(scope, st, after)
        xaFocus(focusMediaId, st)
        if (st.running || st.applying) xaFollow(scope, st, after)
    }
}

private suspend fun xaProposeAll(scope: CoroutineScope, st: XaState, after: () -> Unit) {
    for (t in st.titles) if (xaOpen(t) && t.proposal == null) { t.proposal = xaProposal(t); xaRenderTitle(scope, st, t, after) }
}

private fun xaFocus(mediaId: String?, st: XaState) {
    val t = st.titles.firstOrNull { mediaId != null && it.f.mediaId == mediaId } ?: return
    (document.querySelector("[data-xa-key=\"${st.titles.indexOf(t)}\"]") as? HTMLElement)?.scrollIntoView()
}

/** Follows a scan or an Apply until the server says it is done, drawing each push. */
private suspend fun xaFollow(scope: CoroutineScope, st: XaState, after: () -> Unit) {
    var r: XaResult? = xaGet()
    while (r != null && (r.running || r.applying) && document.getElementById(XA_MODAL) != null) {
        st.titles = xaTitles(r, st.titles); st.running = r.running; st.applying = r.applying; st.error = r.error
        xaRender(scope, st, after)
        delay(2_000)
        r = xaGet()
    }
    if (document.getElementById(XA_MODAL) == null) return
    st.titles = xaTitles(r, st.titles); st.running = false; st.applying = false; st.error = r?.error
    xaRender(scope, st, after)
    xaProposeAll(scope, st, after)
    after()
}

// ── drawing ────────────────────────────────────────────────────────────────────────────────────────────

private fun xaBadge(kind: String, text: String) = """<span class="badge $kind">${text.esc()}</span>"""

private fun xaWb(s: String) = s.esc().replace("/", "/<wbr>")

private fun xaSignal(s: String): String = when {
    s.startsWith("extras_word:") -> "Name says “${s.removePrefix("extras_word:")}”"
    s == "disc_rip" -> "Disc-rip name"
    s.startsWith("extras_folder:") -> "In a folder called ${s.removePrefix("extras_folder:")}"
    s == "short" -> "Much shorter than the film"
    s == "not_an_episode" -> "Not an episode"
    else -> s
}

private fun xaSize(b: Long) = if (b >= 1_000_000_000L) "${(b / 100_000_000L) / 10.0} GB" else "${b / 1_000_000L} MB"

private fun xaMeta(c: XaCand) = (c.runtimeMs?.let { "${(it / 60_000L).coerceAtLeast(1)} min · " } ?: "") + xaSize(c.sizeBytes)

private fun xaCell(label: String, inner: String = "", cls: String = "") = """<td data-label="$label"${if (cls.isEmpty()) "" else " class=\"$cls\""}>$inner</td>"""

private fun xaFileCell(path: String, meta: String, signals: List<String>) =
    xaCell("File", """<code class="xa-path">${xaWb(path)}</code><div class="xa-meta">${meta.esc()}</div>""" +
        (if (signals.isEmpty()) "" else """<div class="xa-sig">${signals.joinToString("") { xaBadge("flat", xaSignal(it)) }}</div>"""), "xa-fc")

private fun xaGoesTo(t: XaTitle, c: XaCand, e: XaEdit, row: XaPropRow?): String {
    row?.refusal?.let { return """<span class="xa-rf">${xaBadge("bad", "Won’t move")} <span class="xa-rsn">${it.esc()}</span></span>""" }
    return when (e.becomes) {
        "leave" -> """<span class="xa-left">Stays where it is. It isn’t proposed again unless the file changes.</span>"""
        "main" -> {
            val to = t.proposal?.takeIf { it.mainPath == c.path }?.mainTarget
            when {
                to != null -> """<code class="xa-goes">${xaWb(to)}</code>"""
                row == null -> ""
                else -> """<span class="xa-left">Stays where it is, as the main title.</span>"""
            }
        }
        else -> when {
            row == null -> ""
            row.target != null -> """<code class="xa-goes">${xaWb(row.target)}</code>"""
            row.nameError != null -> """<span class="xa-gap xa-gapbad">${e.name.esc()}</span>"""
            else -> """<span class="xa-gap">name</span>"""
        }
    }
}

private fun xaFileRow(ti: Int, ci: Int, t: XaTitle, c: XaCand): String {
    val e = t.edits.getValue(c.path)
    val row = t.proposal?.rows?.firstOrNull { it.path == c.path }
    val refused = row?.refusal != null
    val id = "$ti|$ci"
    val live = !refused && e.becomes == "extra"
    val empty = live && e.name.isBlank()
    val bad = live && row?.nameError != null
    val becomes = if (refused) "" else """<select class="input" data-xa="$id|becomes" aria-label="${c.rel.esc()} becomes">${
        XA_BECOMES.joinToString("") { (v, l) -> """<option value="$v"${if (v == e.becomes) " selected" else ""}>$l</option>""" }}</select>"""
    val kind = if (!live) "" else """<select class="input" data-xa="$id|kind" aria-label="Kind of ${c.rel.esc()}">${
        XA_KINDS.joinToString("") { (v, l) -> """<option value="$v"${if (v == e.kind) " selected" else ""}>$l</option>""" }}</select>"""
    val name = if (!live) "" else """<div><input class="input${if (empty || bad) " rec-bad" else ""}" data-xa="$id|name" aria-label="Name of ${c.rel.esc()}" aria-required="true" value="${e.name.esc()}"${
        if (empty) """ placeholder="Name it as viewers should see it"""" else ""}>${row?.nameError?.let { """<span class="rec-err">${it.esc()}</span>""" } ?: ""}</div>"""
    val extra = (if (c.proposedMain) " · proposed as the main title" else "")
    return """<tr class="xa-fr${if (refused) " xa-r-refused" else ""}${if (e.becomes == "leave") " xa-r-left" else ""}">""" +
        xaFileCell(c.rel, xaMeta(c) + extra, c.signals) +
        xaCell("Becomes", becomes) + xaCell("Kind", kind) + xaCell("Name", name, if (empty) "xa-nc xa-empty" else "xa-nc") +
        xaCell("Goes to", xaGoesTo(t, c, e, row), "xa-gc") + "</tr>"
}

private fun xaOwnLine(inner: String) = """<tr class="xa-own"><td colspan="5">$inner</td></tr>"""

private fun xaResultRow(t: XaTitle): String {
    val f = t.f
    val (kind, label) = when (f.state) {
        "moved" -> "ok" to "Moved"
        "partial" -> "warn" to "Partly done"
        "failed" -> "bad" to "Stopped"
        else -> return ""
    }
    val msg = when (f.state) {
        "partial" -> f.error ?: "Jellyfin hasn’t found it in its new place yet"
        else -> f.error
    }
    val steps = if (f.steps.isEmpty()) "" else """<div class="xa-steps">${f.steps.joinToString("") { s ->
        """<div><span class="${if (s.ok) "xa-y" else "xa-q"}">${if (s.ok) "✓" else "✗"}</span>${s.detail.esc()}</div>""" }}</div>"""
    val buttons = (if (f.state == "partial" && f.historyId != null) """<button class="btn sm ghost" type="button" data-xa-check="${f.historyId}">Check again</button>""" else "") +
        (if ((f.state == "moved" || f.state == "partial") && f.historyId != null) """<button class="btn sm ghost" type="button" data-xa-undo="${f.historyId}">Undo</button>""" else "")
    return """<tr class="xa-res"><td colspan="5">${xaBadge(kind, label)} ${msg?.esc() ?: ""}$steps${if (buttons.isEmpty()) "" else """<div class="row" style="gap:8px;margin-top:8px">$buttons</div>"""}</td></tr>"""
}

private fun xaTitleBody(ti: Int, t: XaTitle): String {
    val f = t.f
    val p = t.proposal
    val open = xaOpen(t)
    val name = f.title ?: "Videos in ${f.folder.substringAfterLast('/').ifBlank { f.library }}"
    val canApply = open && p?.canApply == true
    val why = if (!open || canApply) null else p?.reason
    val whyId = "xa-why-$ti"
    val head = """<tr class="xa-tg"><td colspan="5"><div class="xa-tgi"><div class="xa-tgt"><b>${name.esc()}</b>${f.year?.let { """ <span class="muted">($it)</span>""" } ?: ""} ${
        xaBadge("flat", f.library)} <code class="xa-folder">${xaWb(f.folder)}/</code></div><div class="xa-tga">${
        if (why != null) """<span class="tiny xa-whynot" id="$whyId">${why.esc()}</span>""" else ""}${
        if (open) """<button class="btn sm primary" type="button" data-xa-apply="$ti"${if (canApply) "" else " disabled"}${if (why != null) """ aria-describedby="$whyId"""" else ""}>Apply</button>""" else ""
    }</div></div></td></tr>"""
    if (!open) return """<tbody class="xa-grp" data-xa-key="$ti">$head${xaResultRow(t)}</tbody>"""
    val root = f.candidates.firstOrNull()?.let { it.path.removeSuffix(it.rel) } ?: ""
    val own = p?.ownFolder ?: f.ownFolder
    val mainRel = f.mainPath?.removePrefix(root)
    val sb = StringBuilder(head)
    sb.append(xaResultRow(t))
    if (f.mainPath == null && f.choices.isNotEmpty()) {
        sb.append(xaOwnLine("""<span class="dot info"></span>These belong to <select class="input" data-xa="$ti|main" aria-label="These belong to"><option value="">Choose a title…</option>${
            f.choices.joinToString("") { c -> """<option value="${c.mainPath.esc()}"${if (c.mainPath == t.mainPath) " selected" else ""}>${c.title.esc()}${c.year?.let { " ($it)" } ?: ""}</option>""" }}</select>"""))
    }
    if (own != null) {
        sb.append(xaOwnLine("""<span class="dot info"></span>Gets a folder of its own: Jellyfin only finds extras beside a video that has one."""))
        f.others.forEach { o -> sb.append(xaOwnLine("""<span class="xa-left">Another title, not touched:</span> <code class="xa-path">${xaWb(o)}</code>""")) }
        if (!f.proposed && mainRel != null) {
            sb.append("""<tr class="xa-fr xa-r-title">""" + xaFileCell(mainRel, "Jellyfin’s title", emptyList()) +
                xaCell("Becomes", """<span class="xa-fixed">The main title</span>""") + xaCell("Kind") + xaCell("Name", "", "xa-nc") +
                xaCell("Goes to", p?.mainTarget?.let { """<code class="xa-goes">${xaWb(it)}</code>""" } ?: "", "xa-gc") + "</tr>")
        }
    }
    f.candidates.forEachIndexed { ci, c -> sb.append(xaFileRow(ti, ci, t, c)) }
    return """<tbody class="xa-grp" data-xa-key="$ti">$sb</tbody>"""
}

private fun xaRender(scope: CoroutineScope, st: XaState, after: () -> Unit) {
    val body = when {
        st.titles.isEmpty() -> """<p>${if (st.running) "Looking at the library…" else "No videos look like extras right now."}</p>"""
        else -> """<table class="wf-table xa-tbl"><colgroup><col class="xa-c1"><col class="xa-c2"><col class="xa-c3"><col class="xa-c4"><col class="xa-c5"></colgroup>
            <thead><tr><th>File</th><th>Becomes</th><th>Kind</th><th>Name</th><th>Goes to</th></tr></thead>${st.titles.mapIndexed { i, t -> xaTitleBody(i, t) }.joinToString("")}</table>"""
    }
    xaModal(
        """<div class="xa-mh"><h3 id="xa-h">Videos that look like extras</h3><span class="spacer"></span><span class="btn ghost sm" role="button" tabindex="0" data-xa-close>Close</span></div>
           <p class="tiny muted">These videos sit where Jellyfin doesn’t look for extras, so viewers can’t find them. Choose what each one becomes, name it as viewers should see it, then apply each title on its own.
           A move renames the file on the same disk: torrents keep seeding, Radarr keeps its file, watch history comes along. <b>Nothing changes until you press a title’s Apply.</b></p>
           ${if (st.error != null) """<p class="tiny"><span class="badge bad">Couldn’t look</span> ${st.error!!.esc()}</p>""" else ""}
           <div id="xa-body">$body</div>
           <div class="row" style="justify-content:flex-end;gap:8px;margin-top:12px">${
            if (st.running || st.applying) """<span class="tiny muted">${if (st.applying) "Moving…" else "Looking…"}</span>"""
            else """<button class="btn ghost sm" type="button" data-xa-scan>Look again</button>"""}</div>""",
        { t -> xaClick(scope, st, t, after) }, { el -> xaChange(scope, st, el, after) },
    )
}

/** Redraws one title's rows after a push or a proposal, keeping the focus where the operator left it. */
private fun xaRenderTitle(scope: CoroutineScope, st: XaState, t: XaTitle, after: () -> Unit) {
    val ti = st.titles.indexOf(t)
    val host = document.querySelector("[data-xa-key=\"$ti\"]") as? HTMLElement ?: return
    val focused = (document.activeElement as? HTMLElement)?.getAttribute("data-xa")
    val tmp = document.createElement("table") as HTMLElement
    tmp.innerHTML = xaTitleBody(ti, t)
    val fresh = tmp.querySelector("tbody") as? HTMLElement ?: return
    host.innerHTML = fresh.innerHTML
    if (focused != null) (host.querySelector("[data-xa=\"$focused\"]") as? HTMLElement)?.focus()
}

private fun xaClick(scope: CoroutineScope, st: XaState, target: Element, after: () -> Unit) {
    target.closest("[data-xa-scan]")?.let {
        scope.launch {
            runCatching { httpClient.post("/api/extras-arrange/scan") }
            st.running = true; xaRender(scope, st, after); xaFollow(scope, st, after)
        }
        return
    }
    target.closest("[data-xa-apply]")?.let { b ->
        if (b.hasAttribute("disabled")) return
        val t = b.getAttribute("data-xa-apply")?.toIntOrNull()?.let { st.titles.getOrNull(it) } ?: return
        b.setAttribute("disabled", "true"); b.textContent = "Moving…"
        scope.launch {
            val r = runCatching { httpClient.post("/api/extras-arrange/apply") { contentType(ContentType.Application.Json); setBody(xaJson.encodeToString(XaRequest.serializer(), t.request())) } }.getOrNull()
            if (r?.status != HttpStatusCode.Accepted) {
                // The server refused (the view is stale, or another move is running): its proposal says why, and Apply goes back to what it was.
                t.proposal = xaProposal(t); xaRenderTitle(scope, st, t, after); return@launch
            }
            st.applying = true
            xaFollow(scope, st, after)
        }
        return
    }
    target.closest("[data-xa-check]")?.let { b -> xaHistoryPress(scope, st, b, "check", "Checking…", after); return }
    target.closest("[data-xa-undo]")?.let { b ->
        if (!kotlinx.browser.window.confirm("Put these files back where they were?")) return
        xaHistoryPress(scope, st, b, "undo", "Putting back…", after); return
    }
}

private fun xaHistoryPress(scope: CoroutineScope, st: XaState, b: Element, route: String, busy: String, after: () -> Unit) {
    val id = b.getAttribute(if (route == "check") "data-xa-check" else "data-xa-undo")?.toLongOrNull() ?: return
    (b as? HTMLElement)?.let { it.setAttribute("disabled", "true"); it.textContent = busy }
    scope.launch {
        runCatching { httpClient.post("/api/extras-arrange/$route") { contentType(ContentType.Application.Json); setBody(xaJson.encodeToString(XaHistoryRequest.serializer(), XaHistoryRequest(id))) } }
        val r = xaGet()
        st.titles = xaTitles(r, st.titles)
        xaRender(scope, st, after)
        after()
    }
}

private fun xaModal(html: String, onClick: ((Element) -> Unit)? = null, onChange: ((Element) -> Unit)? = null) {
    val scrolled = (document.getElementById(XA_MODAL)?.querySelector(".card") as? HTMLElement)?.scrollTop
    (document.getElementById(XA_MODAL) as? HTMLElement)?.remove()
    val m = document.createElement("div") as HTMLElement
    m.id = XA_MODAL; m.className = "mu-modal xa-modal on"
    m.setAttribute("role", "dialog"); m.setAttribute("aria-labelledby", "xa-h")
    m.innerHTML = """<div class="card xa">$html</div>"""
    document.body?.appendChild(m)
    if (scrolled != null) (m.querySelector(".card") as? HTMLElement)?.scrollTop = scrolled
    m.addEventListener("click") { ev ->
        val t = ev.target as? Element ?: return@addEventListener
        if (t == m || t.closest("[data-xa-close]") != null) { m.remove(); return@addEventListener }
        onClick?.invoke(t)
    }
    m.addEventListener("change") { ev -> (ev.target as? Element)?.let { onChange?.invoke(it) } }
}

/** A row's three fields and the title picker send what they hold to /proposal when they change; the answer redraws the title. */
private fun xaChange(scope: CoroutineScope, st: XaState, el: Element, after: () -> Unit) {
    val parts = el.getAttribute("data-xa")?.split("|") ?: return
    val t = st.titles.getOrNull(parts[0].toIntOrNull() ?: return) ?: return
    val v = (el as? HTMLSelectElement)?.value ?: (el as? HTMLInputElement)?.value ?: return
    if (parts.size == 2) t.mainPath = v.ifBlank { null }
    else {
        val e = t.edits[t.f.candidates.getOrNull(parts[1].toIntOrNull() ?: return)?.path] ?: return
        when (parts[2]) { "becomes" -> e.becomes = v; "kind" -> e.kind = v; "name" -> e.name = v }
    }
    scope.launch { t.proposal = xaProposal(t); xaRenderTitle(scope, st, t, after) }
}

// ── the title's History tab: Undo and Check again for a `moved_into_extras` entry (FR-13 steps 6 and 7) ──

/** Wires the buttons [extrasHistoryButtons] drew. [reload] redraws the History tab when a press is done. */
internal fun extrasHistoryButtons(entryId: String, action: String, undoneIds: Set<String>): String {
    if (action != "moved_into_extras" || entryId in undoneIds) return ""
    return """<button class="btn sm ghost" type="button" data-xh-check="$entryId" style="font-size:.72rem;margin-left:8px;">Check again</button>
              <button class="btn sm ghost" type="button" data-xh-undo="$entryId" style="font-size:.72rem;margin-left:4px;">Undo</button>"""
}

internal fun extrasHistoryUndoneIds(entries: List<dev.jellystructure.api.HistoryEntry>): Set<String> =
    entries.filter { it.action == "moved_into_extras_undone" }.mapNotNull { Regex("\"undoes\":(\\d+)").find(it.beforeSnapshot)?.groupValues?.get(1) }.toSet()

internal fun wireExtrasHistory(list: Element, scope: CoroutineScope, reload: () -> Unit) {
    for (route in listOf("check", "undo")) {
        val btns = list.querySelectorAll("[data-xh-$route]")
        for (i in 0 until btns.length) {
            val b = btns.item(i) as? HTMLElement ?: continue
            b.addEventListener("click") {
                val id = b.getAttribute("data-xh-$route")?.toLongOrNull() ?: return@addEventListener
                if (route == "undo" && !kotlinx.browser.window.confirm("Put these files back where they were?")) return@addEventListener
                b.setAttribute("disabled", "true"); b.textContent = if (route == "undo") "Putting back…" else "Checking…"
                scope.launch {
                    val r = runCatching { httpClient.post("/api/extras-arrange/$route") { contentType(ContentType.Application.Json); setBody(xaJson.encodeToString(XaHistoryRequest.serializer(), XaHistoryRequest(id))) } }.getOrNull()
                    val a = runCatching { xaJson.decodeFromString(XaMoveAnswer.serializer(), r!!.body<String>()) }.getOrNull()
                    val line = document.createElement("div") as HTMLElement
                    line.className = "tiny"
                    line.textContent = when {
                        a == null -> "That didn’t work."
                        a.error != null -> a.error
                        else -> a.steps.joinToString(" · ") { "${it.step} ${if (it.ok) "✓" else "✗"} ${it.detail}" }.ifBlank { "Done." }
                    }
                    b.parentElement?.appendChild(line)
                    if (route == "undo" && a?.error == null) reload()
                }
            }
        }
    }
}

// ── the title page: FR-9's line on the Extras card ──

/** What the admin title page shows when the finder has files for this title: the count and the door to the overview. Null when it has none. */
internal suspend fun extrasArrangeLine(mediaId: String): Int? {
    val r = xaGet() ?: return null
    val f = r.findings.firstOrNull { it.mediaId == mediaId && (it.state == "waiting" || it.state == "failed") } ?: return null
    return f.candidates.count { !it.proposedMain }.takeIf { it > 0 }
}

internal fun wireExtrasArrangeDoor(root: Element, scope: CoroutineScope, mediaId: String, after: () -> Unit) {
    val a = root.querySelector("[data-xa-door]") as? HTMLElement ?: return
    a.addEventListener("click") { ev -> ev.preventDefault(); openArrangeExtras(scope, mediaId, after) }
}

internal fun extrasArrangeLineHtml(n: Int, kindWord: String): String =
    """<div class="row center" id="extras-arrange-line" style="gap:8px;margin-top:8px"><span class="badge warn">$n</span><span>$n ${if (n == 1) "video beside this $kindWord looks" else "videos beside this $kindWord look"} like ${if (n == 1) "an extra" else "extras"}</span> · <a href="javascript:void(0)" data-xa-door>Arrange…</a></div>"""
