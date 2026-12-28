@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ui

import dev.jellystructure.media.ArtworkTarget
import dev.jellystructure.media.CropBox
import dev.jellystructure.media.StudioResize
import dev.jellystructure.media.TextLayer
import dev.jellystructure.media.TextLayout
import dev.jellystructure.media.ArtworkText
import dev.jellystructure.media.UndoHistory
import dev.jellystructure.model.MediaItem
import kotlin.js.JsAny
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLElement

/**
 * DEB-10847 — the artwork studio's shell (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-1, FR-6): the overlay, the steps header,
 * *Back*, and the ask-first when it closes with changes. *Pick a picture* is in ArtworkStudioPick.kt, *Crop and fix* in ArtworkStudioCrop.kt
 * and *Save* in ArtworkStudioSave.kt. The Text step (DEB-10848) is ArtworkStudioText.kt, its styles ArtworkStudioStyles.kt, the season walk ArtworkStudioWalk.kt.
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
    val year: String?,             // stored data a style's template may use (FR-11.2)
    val seasonName: String?,
    val hasLogo: Boolean,          // FR-8.1: the logo tick is on when the item has none
    val textOnly: Boolean,         // the *Logo* target has no picture and opens on Text (FR-8.3)
    val walk: StudioWalk?,
    val onSaved: () -> Unit,
) {
    var step = if (textOnly) 2 else 0   // 0 Pick a picture, 1 Crop and fix, 2 Text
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

    // The Text step (DEB-10848)
    var layers: List<TextLayer> = emptyList()
    var layouts: List<TextLayout> = emptyList()
    var sel = -1
    val history = UndoHistory<LayerSnap>(50)
    var pending: LayerSnap? = null      // the layers as they were before the gesture in progress, so one drag is one Undo
    var textBase: JsAny? = null         // the picture at output size, drawn once for the Text step
    var logoChoice: Boolean? = null     // null until the admin ticks or unticks it (FR-8.1)
    var slot = "a"                      // which fill colour a swatch sets
    var sheetTab = "Layers"
    var sheetUp = false
    var stylePop = false
    var styles: List<StudioStyle> = emptyList()
    var styleError: String? = null
    var styleNote: String? = null
    var dlgOpen = false
    var dlgName = ""
    var dlgTpl = "{title}"
    var dlgErr: String? = null
    var dlgBusy = false
    var coll: CollLogoSpec? = null      // *Make logo* on a collection (DEB-10850, FR-15): the canvas, the brand backdrop and where *Save* goes
    var pictureSaved = false            // the picture answered 200 and only the logo is left (FR-5.5)

    // Guides and the preview (DEB-10849, FR-9)
    var guides = true                   // *Guides* is on by default (FR-9.1)
    var previewOpen = false             // the phone's Preview sheet
    var pvLogo: JsAny? = null           // the item's own logo, loaded once for the preview
    var pvBackdrop: JsAny? = null       // the item's backdrop, for a *Logo*'s preview
    var pvRequested = false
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
    year: String? = null,
    seasonName: String? = null,
    hasLogo: Boolean = false,
    walk: StudioWalk? = null,
    restore: StudioRecipeAnswer? = null,   // *Edit* (FR-14.2): the stored recipe, put back in the draft
    coll: CollLogoSpec? = null,            // a collection's logo (FR-15): target is "clearlogo" and [itemId] is empty
    onSaved: () -> Unit,
) {
    val textOnly = target == "clearlogo"
    val spec = (if (textOnly) ArtworkTarget.POSTER else ArtworkTarget.of(if (target.startsWith("season")) "poster" else target)) ?: return
    studioScope = scope
    val d = StudioDraft(itemId, title, target, spec, season, episodes, hasVideo, currentAsset, year, seasonName, hasLogo, textOnly, walk, onSaved)
    d.coll = coll
    studioDraft = d
    // The last style used in a season walk is applied to the next season's draft (FR-11.6).
    walk?.style?.let { st ->
        val (layer, missing) = ArtworkText.fromStyle(st, templateValues(d))
        d.layers = listOf(layer); d.sel = 0
        d.styleNote = missing.joinToString(" ") { "{$it} has no stored value for this title, so it is left empty." }.ifBlank { null }
    }
    if (restore != null) { applyRecipe(d, restore); if (!textOnly && d.picked != null) d.step = 2 }
    asFontsReady { if (studioDraft === d && d.step == 2) studioRender() }
    document.getElementById(OVERLAY_ID)?.remove()
    val host = document.createElement("div") as HTMLElement
    host.id = OVERLAY_ID
    host.className = "as-overlay"
    host.setAttribute("role", "dialog"); host.setAttribute("aria-modal", "true")
    document.body?.appendChild(host)
    asLockScroll(true)
    var lastWidth = window.innerWidth
    asOnResize {
        val w = window.innerWidth
        // The phone keyboard fires resize with the width unchanged; a redraw would replace the box being typed in (FR-6.7).
        if (studioDraft === d && StudioResize.shouldRedraw(asFieldFocused(OVERLAY_ID), lastWidth, w)) studioRender()
        lastWidth = w
    }
    studioRender()
    if (restore != null && d.picked != null && !textOnly) loadRecipePicture(d)
    else if (!textOnly) scope.launch { startPick(d) }
}

internal fun targetName(d: StudioDraft) = when {
    d.target == "poster" -> "Poster"
    d.target == "backdrop" -> "Backdrop"
    d.target == "clearlogo" -> "Logo"
    d.season == 0 -> "Specials poster"
    else -> "Season ${d.season} poster"
}

private fun headTitle(d: StudioDraft) = if (d.coll != null) "Make logo" else "Make artwork"
private fun headWhat(d: StudioDraft) = if (d.coll != null) "${d.title.esc()} · Collection logo" else "${targetName(d).esc()} · ${d.title.esc()}"

internal fun studioRender() {
    val d = studioDraft ?: return
    val host = document.getElementById(OVERLAY_ID) as? HTMLElement ?: return
    if (d.step != 2 && !d.textOnly) d.textBase = null   // the Text step's picture is drawn again after any change in Crop
    host.innerHTML = (if (isPhone()) phoneHtml(d) else desktopHtml(d)) + overlaysHtml(d) + previewSheetHtml(d)
    wireShell(d, host)
    wirePreview(d, host)
    wirePick(d, host)
    wireCrop(d, host)
    wireText(d, host)
    paintStage(d)
    loadPreviewPictures(d)
    paintPreview(d)
}

private fun stepsHtml(d: StudioDraft): String = STEPS.mapIndexed { i, label ->
    val cls = when { i == d.step -> "on"; i < d.step -> "done"; else -> "" }
    val enabled = if (d.textOnly) i == 2 else i == 0 || d.picked != null
    """<button type="button" class="as-step $cls${if (enabled) "" else " off"}" data-step="$i"${if (enabled) "" else " disabled"}><span class="n">${if (i < d.step) "✓" else "${i + 1}"}</span>$label</button>""" +
        if (i < STEPS.size - 1) """<span class="sep"></span>""" else ""
}.joinToString("")

internal fun primaryHtml(d: StudioDraft): String = when (d.step) {
    0 -> """<button type="button" class="btn primary" data-as="next"${if (d.picked == null) " disabled" else ""}>Crop and fix →</button>"""
    1 -> """<button type="button" class="btn primary" data-as="next">Text →</button>"""
    else -> {
        val what = if (d.pictureSaved) "logo" else targetName(d).lowercase()
        val next = d.walk?.takeIf { it.hasNext() && !d.pictureSaved }?.let { ", then season ${it.nextSeason()}" } ?: ""
        """<button type="button" class="btn primary" data-as="save"${if (d.saving) " disabled aria-busy=\"true\"" else ""}>${if (d.saving) "Saving $what…" else "Save $what$next"}</button>"""
    }
}

private fun footHtml(d: StudioDraft): String =
    (d.saveError?.let { """<div class="as-alert bad" role="alert"><span class="gl">⚠</span><div>${it.esc()}</div><span></span></div>""" } ?: "") +
        """<div class="as-footrow">${if (d.step == 2) logoCheckHtml(d) else ""}${primaryHtml(d)}</div>"""

private fun panelHtml(d: StudioDraft): String = when (d.step) {
    1 -> cropPanelHtml(d)
    2 -> textPanelHtml(d)
    else -> ""
}

private fun stageToolsHtml(d: StudioDraft) = when (d.step) { 1 -> cropToolsHtml(d); 2 -> textToolsHtml(d); else -> "" }

private fun desktopHtml(d: StudioDraft): String = """
  <div class="as-studio">
    <div class="as-head">
      <div class="as-title"><b>${headTitle(d)}</b><span class="as-what">${headWhat(d)}</span></div>
      <div class="as-steps">${stepsHtml(d)}</div>
      <div class="as-acts">
        ${if (d.step > 0 && !d.textOnly) """<button type="button" class="btn sm ghost" data-as="back">Back</button>""" else ""}
        <button type="button" class="btn sm ghost btn-ico" data-as="close" aria-label="Close the studio" title="Close the studio">✕</button>
      </div>
    </div>
    ${d.walk?.let { walkHtml(it) } ?: "<div></div>"}
    ${if (d.step == 0) """<div class="as-pick">${pickHtml(d)}</div>""" else """<div class="as-body">
      <div class="as-stagecol">
        <div class="as-tools">${stageToolsHtml(d)}</div>
        <div class="as-stage" id="as-stage"></div>
        ${previewStripHtml(d)}
      </div>
      <div class="as-panel"><div class="as-scroll">${panelHtml(d)}</div><div class="as-foot">${footHtml(d)}</div></div>
    </div>"""}
  </div>"""

private fun phoneHtml(d: StudioDraft): String = """
  <div class="as-ph">
    <div class="as-ph-top">
      <button type="button" class="btn ghost btn-ico" data-as="close" aria-label="Close the studio">✕</button>
      <div class="t"><b>${headTitle(d)}</b><span>${headWhat(d)}</span></div>
      <div class="as-ph-tools" style="padding:0;border:0;background:none;display:flex;gap:6px;align-items:center">${previewButtonHtml(d)}${if (d.step == 2) textToolsHtml(d) else ""}</div>
    </div>
    ${d.walk?.let { walkHtml(it) } ?: ""}
    <div class="as-ph-steps">
      ${STEPS.indices.joinToString("") { """<span class="${if (it == d.step) "on" else if (it < d.step) "done" else ""}"></span>""" }}
      <em>Step ${d.step + 1} of 3 · <b>${STEPS[d.step]}</b></em>
    </div>
    ${if (d.step == 0) """<div class="as-pick as-ph-main">${pickHtml(d)}</div>""" else if (d.step == 2) """<div class="as-ph-main" style="grid-template-rows:minmax(0,1fr)">
      <div class="as-ph-stage" id="as-stage" style="height:${if (d.sheetUp) 26 else 56}%"></div>
      ${sheetHtml(d)}${d.saveError?.let { """<div class="as-alert bad" role="alert" style="position:absolute;left:12px;right:12px;bottom:8px;z-index:4"><span class="gl">⚠</span><div>${it.esc()}</div><span></span></div>""" } ?: ""}
    </div>""" else """<div class="as-ph-main as-ph-crop">
      <div class="as-ph-stage" id="as-stage"></div>
      <div class="as-ph-ctl"><div class="as-tools" style="padding:0 0 10px;border:0">${cropToolsHtml(d)}</div>${panelHtml(d)}${d.saveError?.let { """<div class="as-alert bad" role="alert"><span class="gl">⚠</span><div>${it.esc()}</div><span></span></div>""" } ?: ""}</div>
    </div>"""}
    <div class="as-bar">
      ${if (d.step > 0 && !d.textOnly) """<button type="button" class="btn ghost" data-as="back">Back</button>""" else """<button type="button" class="btn ghost" data-as="close">Close</button>"""}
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
    // The picture was saved and only the logo failed (FR-5.5): closing is the end, so the tab is redrawn from the server.
    if (d.pictureSaved) d.onSaved()
}

internal fun goTo(d: StudioDraft, step: Int) {
    if (step > 0 && d.picked == null) return
    d.step = step
    // *Edit* opens past the pick; going Back to it cuts the frames then (FR-14.2: every step can be changed).
    if (step == 0 && d.tiles.isEmpty() && !d.textOnly) studioScope?.launch { startPick(d) }
    if (step > 0 && d.work == null) adoptPicture(d, d.picked!!, keepBox = false) else studioRender()
}

private fun wireShell(d: StudioDraft, host: HTMLElement) {
    val scope = studioScope ?: return
    studioOn(host, "[data-as=close]") { closeStudio(confirm = true) }
    studioOn(host, "[data-as=back]") { goTo(d, d.step - 1) }
    studioOn(host, "[data-as=next]") { goTo(d, d.step + 1) }
    studioOn(host, "[data-step]") { el -> goTo(d, el.getAttribute("data-step")?.toIntOrNull() ?: return@studioOn) }
    studioOn(host, "[data-as=save]") { saveDraft(d) }
    studioOn(host, "[data-w=skip]") { d.walk?.let { w -> closeStudio(confirm = true).also { if (studioDraft == null) w.advance(scope) } } }
    studioOn(host, "[data-w=stop]") { if (d.dirty && !window.confirm("Stop the walk? Your changes to this season are thrown away.")) return@studioOn; closeStudio(confirm = false); d.walk?.stop() }
}
