@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ui

import dev.jellystructure.api.httpClient
import dev.jellystructure.media.ArtworkText
import dev.jellystructure.media.EdgeKind
import dev.jellystructure.media.PosterFont
import dev.jellystructure.media.StyleSpec
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement

/**
 * DEB-10848 — *Save style* and *Apply style* (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-11.1 to FR-11.4): the list is read from
 * `GET /api/artwork/styles` every time the popover opens (FR-7), and a style is written with `POST /api/artwork/styles`, which replaces by name.
 */

@Serializable internal class StudioStyle(val id: Int, val name: String, val spec: StyleSpec = StyleSpec(), val created_at: JsonElement? = null)

/** Keys with a default are written too, so a stored style says what it holds. */
internal val studioJsonFull = Json { ignoreUnknownKeys = true; encodeDefaults = true }

internal suspend fun loadStyles(d: StudioDraft) {
    val r = runCatching { httpClient.get("/api/artwork/styles") }.getOrNull()
    d.styleError = null
    if (r == null || r.status.value != 200) d.styleError = "The styles could not be loaded."
    else d.styles = runCatching { studioJson.decodeFromString(ListSerializer(StudioStyle.serializer()), r.bodyAsText()) }.getOrElse { d.styleError = "The styles could not be read."; emptyList() }
    if (studioDraft === d) studioRender()
}

/** What the template can be filled from: stored data only (FR-11.2). */
internal fun templateValues(d: StudioDraft): Map<String, String?> =
    mapOf("title" to d.title, "year" to d.year, "season" to d.season?.toString(), "season_name" to d.seasonName)

private fun fillLabel(s: StyleSpec) = if (s.fill.gradient) "gradient" else "solid"
private fun edgeLabel(s: StyleSpec) = EdgeKind.of(s.edge.kind).label.lowercase().let { if (it == "none") "no edge" else it }

private fun popHtml(d: StudioDraft): String {
    val rows = d.styles.joinToString("") { st ->
        val sp = st.spec
        val f = PosterFont.of(sp.font)
        """<div class="as-style" data-style="${st.id}"><div class="sp"><span style="font-family:'${f.family}'">${ArtworkText.fillTemplate(sp.template, templateValues(d)).text.ifBlank { st.name }.esc()}</span></div>
            <div><b>${st.name.esc()}</b><div class="m">${f.label} ${(sp.size * 1000).toInt() / 10.0} % · ${fillLabel(sp)} · ${edgeLabel(sp)}</div><code>${sp.template.esc()}</code>
            <div class="as-row" style="margin-top:6px"><button type="button" class="btn sm" data-sapply="${st.id}" data-mode="add">Add layer</button><button type="button" class="btn sm ghost" data-sapply="${st.id}" data-mode="restyle"${if (selected(d) == null) " disabled" else ""}>Restyle selected</button></div></div></div>"""
    }
    val body = when {
        d.styleError != null -> """<div class="as-note" style="padding:8px">${d.styleError!!.esc()}</div>"""
        d.styles.isEmpty() -> """<div class="as-note" style="padding:8px">No styles yet. Select a layer and press Save style.</div>"""
        else -> rows
    }
    val place = if (isPhone()) "left:12px;right:12px;bottom:16px;max-height:60%;overflow:auto" else "right:20px;top:112px;width:332px"
    return """<div class="as-pop" role="dialog" aria-label="Apply style" style="position:absolute;$place;z-index:5"><div class="hd">Apply style</div>$body<div class="as-note" style="padding:8px 8px 4px">Add layer makes a new layer with this look and its template filled in. Restyle selected keeps the layer's own text.</div></div>"""
}

private fun dialogHtml(d: StudioDraft): String {
    val exists = d.styles.any { it.name == d.dlgName.trim() }
    val tokens = ArtworkText.TOKENS.joinToString(", ") { "{$it}" }
    return """<div class="as-scrim"><div class="as-dlg" role="dialog" aria-modal="true" aria-labelledby="as-dlg-h"><h3 id="as-dlg-h">Save style</h3><p>Keeps the selected layer's font, fill, edge, size, spacing and place, for any title.</p>
        <div class="field"><label for="as-sname">Name</label><input class="input" id="as-sname" value="${d.dlgName.esc()}" maxlength="60"><span class="hint as-hint-warn" id="as-sname-hint"${if (exists) "" else " hidden"}>A style called ${d.dlgName.trim().esc()} exists. Saving replaces it.</span></div>
        <div class="field" style="margin-top:12px"><label for="as-stpl">Text</label><input class="input mono" id="as-stpl" value="${d.dlgTpl.esc()}"><span class="hint">Only $tokens, from what is stored.</span></div>
        ${d.dlgErr?.let { """<div class="as-alert bad" role="alert" style="margin-top:12px"><span class="gl">⚠</span><div>${it.esc()}</div><span></span></div>""" } ?: ""}
        <div class="acts"><button type="button" class="btn ghost" data-sdlg="cancel">Cancel</button><button type="button" class="btn primary" id="as-ssave" data-sdlg="save"${if (d.dlgBusy) " disabled" else ""}>${if (exists) "Replace style" else "Save style"}</button></div></div></div>"""
}

/** Everything the Text step puts over the studio: the style list, and the *Save style* dialog. */
internal fun overlaysHtml(d: StudioDraft): String = (if (d.stylePop && d.step == 2) popHtml(d) else "") + (if (d.dlgOpen) dialogHtml(d) else "")

internal fun openSaveStyle(d: StudioDraft) {
    val l = selected(d) ?: return
    d.dlgOpen = true; d.dlgErr = null; d.dlgBusy = false
    d.dlgName = d.dlgName.ifBlank { "" }
    d.dlgTpl = if (l.text == d.title) "{title}" else l.text
    studioScope?.launch { loadStyles(d) }
    studioRender()
}

internal fun wireStyles(d: StudioDraft, host: HTMLElement) {
    val scope = studioScope ?: return
    studioOn(host, "[data-sapply]") { el ->
        val id = el.getAttribute("data-sapply")?.toIntOrNull() ?: return@studioOn
        val st = d.styles.firstOrNull { it.id == id } ?: return@studioOn
        val add = el.getAttribute("data-mode") == "add"
        d.stylePop = false
        applyStyle(d, st, add)
    }
    studioOn(host, "[data-sdlg=cancel]") { d.dlgOpen = false; studioRender() }
    studioOn(host, "[data-sdlg=save]") { scope.launch { saveStyle(d, host) } }
    val name = host.querySelector("#as-sname") as? HTMLInputElement
    name?.addEventListener("input") {
        d.dlgName = name.value
        val exists = d.styles.any { it.name == name.value.trim() }
        (host.querySelector("#as-sname-hint") as? HTMLElement)?.let { it.hidden = !exists; it.textContent = "A style called ${name.value.trim()} exists. Saving replaces it." }
        (host.querySelector("#as-ssave") as? HTMLElement)?.textContent = if (exists) "Replace style" else "Save style"
    }
    (host.querySelector("#as-stpl") as? HTMLInputElement)?.let { tpl -> tpl.addEventListener("input") { d.dlgTpl = tpl.value } }
    name?.focus()
}

/** FR-11.3: a new layer with the look and its template filled, or the selected layer restyled with its own text kept. Each is one *Undo* step. */
internal fun applyStyle(d: StudioDraft, st: StudioStyle, add: Boolean) {
    val (layer, missing) = ArtworkText.fromStyle(st.spec, templateValues(d))
    d.styleNote = missing.takeIf { it.isNotEmpty() && add }?.joinToString(" ") { "{$it} has no stored value for this title, so it is left empty." }
    d.walk?.let { it.style = st.spec; it.styleName = st.name }
    if (add || selected(d) == null) addLayer(d, layer) else editLayer(d) { ArtworkText.restyle(it, st.spec) }
}

private suspend fun saveStyle(d: StudioDraft, host: HTMLElement) {
    val l = selected(d) ?: return
    val name = d.dlgName.trim()
    if (name.isEmpty()) { d.dlgErr = "Give the style a name."; studioRender(); return }
    d.dlgBusy = true; d.dlgErr = null; studioRender()
    val spec = ArtworkText.styleOf(l, d.dlgTpl)
    val body = """{"name":${jsonString(name)},"spec":${studioJsonFull.encodeToString(StyleSpec.serializer(), spec)}}"""
    val (status, text) = studioPostJson("/api/artwork/styles", body)
    d.dlgBusy = false
    if (status in 200..299) {
        d.dlgOpen = false
        d.walk?.let { it.style = spec; it.styleName = name }
        loadStyles(d)
        return
    }
    d.dlgErr = errorLine(status, text).let { if (status == 400) "The server refused the style: $it" else it }
    if (studioDraft === d) studioRender()
}
