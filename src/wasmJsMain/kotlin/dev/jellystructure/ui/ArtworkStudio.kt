@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ui

import dev.jellystructure.media.ArtworkTarget
import dev.jellystructure.media.CropBox
import kotlin.js.JsAny
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLElement

/**
 * DEB-10847 — the artwork studio's shell (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-1, FR-6): the overlay, the steps header,
 * *Back*, and the ask-first when it closes with changes. *Pick a picture* is in ArtworkStudioPick.kt, *Crop and fix* in ArtworkStudioCrop.kt
 * and *Save* in ArtworkStudioSave.kt. The Text step is an empty panel until its own piece.
 *
 * FR-7: the draft is input the admin is making, like a form field before *Save*. Nothing is shown as saved before the server answered 200.
 */

internal enum class StudioFill(val key: String, val label: String) { BLUR("blur", "Blur"), COLOUR("colour", "Colour"), EDGE("edge", "Edge colours") }

/** A tile in the pick grid: a picture, a cut in progress, or a refusal the grid says in words. */
internal class StudioTile(val shot: StudioShot?, val cutting: Boolean = false, val error: String? = null, val errorLabel: String = "")

internal class StudioDraft(
    val itemId: String,
    val title: String,
    val target: String,            // "poster" | "backdrop" | "season:<n>"
    val spec: ArtworkTarget,
    val season: Int?,
    val episodes: List<Pair<String, String>>,   // filename to label
    val hasVideo: Boolean,
    val currentAsset: String?,     // "poster" | "backdrop" when the item has one to start from
    val onSaved: () -> Unit,
) {
    var step = 0                        // 0 Pick a picture, 1 Crop and fix, 2 Text
    val tiles = mutableListOf<StudioTile>()
    var picked: StudioShot? = null
    var pickedTile = -1
    val usedMoments = mutableListOf<Int>()
    var momentError: String? = null
    var cuttingMore = false

    var base: JsAny? = null             // the picture as picked: never changed (FR-13.4)
    var work: JsAny? = null             // base with the erases applied
    var fit = false
    var fill = StudioFill.BLUR
    var fillColor = 0x000000
    var box: CropBox? = null            // in source pixels
    val erases = mutableListOf<DoubleArray>()   // shares of the picture (x0, y0, x1, y1): they survive an Enlarge swapping the source
    val previous = mutableListOf<StudioShot>()  // the pictures before each Enlarge, for *Undo enlarge*
    var eraseMode = false
    var comparing = false
    var busy: String? = null
    var saveError: String? = null
    var saving = false
    var dirty = false
}

internal var studioDraft: StudioDraft? = null
internal var studioScope: CoroutineScope? = null

internal const val OVERLAY_ID = "as-overlay"
private val STEPS = listOf("Pick a picture", "Crop and fix", "Text")

internal fun isPhone(): Boolean = window.innerWidth < 700

/** Opens the studio for one target (FR-1). [onSaved] runs after the server answered 200 and redraws the tab from the server. */
internal fun openArtworkStudio(
    scope: CoroutineScope,
    itemId: String,
    title: String,
    target: String,
    season: Int?,
    episodes: List<Pair<String, String>>,
    hasVideo: Boolean,
    currentAsset: String?,
    onSaved: () -> Unit,
) {
    val spec = ArtworkTarget.of(if (target.startsWith("season")) "poster" else target) ?: return
    studioScope = scope
    val d = StudioDraft(itemId, title, target, spec, season, episodes, hasVideo, currentAsset, onSaved)
    studioDraft = d
    document.getElementById(OVERLAY_ID)?.remove()
    val host = document.createElement("div") as HTMLElement
    host.id = OVERLAY_ID
    host.className = "as-overlay"
    host.setAttribute("role", "dialog"); host.setAttribute("aria-modal", "true")
    document.body?.appendChild(host)
    asLockScroll(true)
    asOnResize { if (studioDraft === d) studioRender() }
    studioRender()
    scope.launch { startPick(d) }
}

internal fun targetName(d: StudioDraft) = when {
    d.target == "poster" -> "Poster"
    d.target == "backdrop" -> "Backdrop"
    d.season == 0 -> "Specials poster"
    else -> "Season ${d.season} poster"
}

internal fun studioRender() {
    val d = studioDraft ?: return
    val host = document.getElementById(OVERLAY_ID) as? HTMLElement ?: return
    host.innerHTML = if (isPhone()) phoneHtml(d) else desktopHtml(d)
    wireShell(d, host)
    wirePick(d, host)
    wireCrop(d, host)
    paintStage(d)
}

private fun stepsHtml(d: StudioDraft): String = STEPS.mapIndexed { i, label ->
    val cls = when { i == d.step -> "on"; i < d.step -> "done"; else -> "" }
    val enabled = i == 0 || d.picked != null
    """<button type="button" class="as-step $cls${if (enabled) "" else " off"}" data-step="$i"${if (enabled) "" else " disabled"}><span class="n">${if (i < d.step) "✓" else "${i + 1}"}</span>$label</button>""" +
        if (i < STEPS.size - 1) """<span class="sep"></span>""" else ""
}.joinToString("")

internal fun primaryHtml(d: StudioDraft): String = when (d.step) {
    0 -> """<button type="button" class="btn primary" data-as="next"${if (d.picked == null) " disabled" else ""}>Crop and fix →</button>"""
    1 -> """<button type="button" class="btn primary" data-as="next">Text →</button>"""
    else -> """<button type="button" class="btn primary" data-as="save"${if (d.saving) " disabled" else ""}>${if (d.saving) "Saving ${targetName(d).lowercase()}…" else "Save ${targetName(d).lowercase()}"}</button>"""
}

private fun footHtml(d: StudioDraft): String =
    (d.saveError?.let { """<div class="as-alert bad" role="alert"><span class="gl">⚠</span><div>${it.esc()}</div><span></span></div>""" } ?: "") +
        """<div class="as-footrow">${primaryHtml(d)}</div>"""

private fun panelHtml(d: StudioDraft): String = when (d.step) {
    1 -> cropPanelHtml(d)
    2 -> """<div class="as-sec"><h4>Text</h4><div class="tiny muted">The picture as it will be saved.</div></div>"""
    else -> ""
}

private fun desktopHtml(d: StudioDraft): String = """
  <div class="as-studio">
    <div class="as-head">
      <div class="as-title"><b>Make artwork</b><span class="as-what">${targetName(d).esc()} · ${d.title.esc()}</span></div>
      <div class="as-steps">${stepsHtml(d)}</div>
      <div class="as-acts">
        ${if (d.step > 0) """<button type="button" class="btn sm ghost" data-as="back">Back</button>""" else ""}
        <button type="button" class="btn sm ghost btn-ico" data-as="close" aria-label="Close the studio" title="Close the studio">✕</button>
      </div>
    </div>
    ${if (d.step == 0) """<div class="as-pick">${pickHtml(d)}</div>""" else """<div class="as-body">
      <div class="as-stagecol">
        <div class="as-tools">${cropToolsHtml(d)}</div>
        <div class="as-stage" id="as-stage"></div>
        <div></div>
      </div>
      <div class="as-panel"><div class="as-scroll">${panelHtml(d)}</div><div class="as-foot">${footHtml(d)}</div></div>
    </div>"""}
  </div>"""

private fun phoneHtml(d: StudioDraft): String = """
  <div class="as-ph">
    <div class="as-ph-top">
      <button type="button" class="btn ghost btn-ico" data-as="close" aria-label="Close the studio">✕</button>
      <div class="t"><b>Make artwork</b><span>${targetName(d).esc()} · ${d.title.esc()}</span></div>
    </div>
    <div class="as-ph-steps">
      ${STEPS.indices.joinToString("") { """<span class="${if (it == d.step) "on" else if (it < d.step) "done" else ""}"></span>""" }}
      <em>Step ${d.step + 1} of 3 · <b>${STEPS[d.step]}</b></em>
    </div>
    ${if (d.step == 0) """<div class="as-pick as-ph-main">${pickHtml(d)}</div>""" else """<div class="as-ph-main">
      <div class="as-ph-stage" id="as-stage"></div>
      <div class="as-ph-ctl"><div class="as-tools" style="padding:0 0 10px;border:0">${cropToolsHtml(d)}</div>${panelHtml(d)}${d.saveError?.let { """<div class="as-alert bad" role="alert"><span class="gl">⚠</span><div>${it.esc()}</div><span></span></div>""" } ?: ""}</div>
    </div>"""}
    <div class="as-bar">
      ${if (d.step > 0) """<button type="button" class="btn ghost" data-as="back">Back</button>""" else """<button type="button" class="btn ghost" data-as="close">Close</button>"""}
      ${primaryHtml(d)}
    </div>
  </div>"""

internal fun studioOn(host: HTMLElement, selector: String, handler: (HTMLElement) -> Unit) {
    val all = host.querySelectorAll(selector)
    for (i in 0 until all.length) { val el = all.item(i) as? HTMLElement ?: continue; el.addEventListener("click") { handler(el) } }
}

/** Closing throws the draft away; it asks first only when there is a crop change, a fix or a layer (FR-1). */
internal fun closeStudio(confirm: Boolean) {
    val d = studioDraft ?: return
    if (confirm && d.dirty && !window.confirm("Close the studio? Your crop and fixes will be thrown away.")) return
    document.getElementById(OVERLAY_ID)?.remove()
    asLockScroll(false)
    studioDraft = null
}

internal fun goTo(d: StudioDraft, step: Int) {
    if (step > 0 && d.picked == null) return
    d.step = step
    if (step > 0 && d.work == null) adoptPicture(d, d.picked!!, keepBox = false) else studioRender()
}

private fun wireShell(d: StudioDraft, host: HTMLElement) {
    val scope = studioScope ?: return
    studioOn(host, "[data-as=close]") { closeStudio(confirm = true) }
    studioOn(host, "[data-as=back]") { goTo(d, d.step - 1) }
    studioOn(host, "[data-as=next]") { goTo(d, d.step + 1) }
    studioOn(host, "[data-step]") { el -> goTo(d, el.getAttribute("data-step")?.toIntOrNull() ?: return@studioOn) }
    studioOn(host, "[data-as=save]") { scope.launch { saveDraft(d) } }
}
