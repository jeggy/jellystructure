@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ui

import dev.jellystructure.media.ArtworkContrast
import dev.jellystructure.media.ArtworkSwatches
import dev.jellystructure.media.ArtworkText
import dev.jellystructure.media.EdgeKind
import dev.jellystructure.media.PosterFont
import dev.jellystructure.media.SnapGuide
import dev.jellystructure.media.TextAlign
import dev.jellystructure.media.TextEdge
import dev.jellystructure.media.TextFill
import dev.jellystructure.media.TextLayer
import dev.jellystructure.media.TextLayout
import kotlin.js.JsAny
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.browser.document
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLTextAreaElement
import org.w3c.dom.events.KeyboardEvent

/**
 * DEB-10848 — the *Text* step (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-4, FR-10, FR-8.4, FR-6.2): the layers drawn on the canvas, dragged,
 * pinched and nudged, snapped to the centre and the safe margin, with the panel on desktop and the bottom sheet on a phone. The maths is `ArtworkText`
 * and `ArtworkContrast` in commonMain; this only draws and wires. The draft is input the admin is making (FR-7), never derived state from the server.
 */

/** What *Undo* steps back through: the layers and which is selected. */
internal class LayerSnap(val layers: List<TextLayer>, val sel: Int)

private const val LOGO_W = 1600
private const val LOGO_H = 500

// Canvas bridges ─────────────────────────────────────────────────────────────────────────────────────────────────────────────────────

/** One line's width at [px], letter spacing included, for the layout's wrapping. A shared 2D context, never in the page. */
internal fun asMeasure(family: String, weight: Int, px: Double, spacingPx: Double, text: String): Double =
    js("""{ const g = (window.__asg = window.__asg || document.createElement('canvas').getContext('2d'));
        g.font = weight + ' ' + px + 'px "' + family + '"';
        if (!spacingPx) return g.measureText(text).width;
        let w = 0, n = 0; for (const ch of text) { w += g.measureText(ch).width + spacingPx; n++; }
        return Math.max(0, w - spacingPx); }""")

/** The poster fonts are served by CSS and fetched when first used; the canvas needs them loaded before it draws or measures. */
internal fun asFontsReady(done: () -> Unit): Unit =
    js("""Promise.all(['700 24px "Space Grotesk"', '400 24px "Bebas Neue"', '400 24px "Archivo Black"', '700 24px "Playfair Display"', '700 24px "Caveat"']
        .map(f => document.fonts.load(f))).then(() => done(), () => done())""")

/** Draws one laid-out layer (FR-4.2): the edge under the fill, so a gradient and an edge combine. [k] scales the layout and [ox], [oy] move it. */
internal fun asPaintText(
    cv: JsAny, family: String, weight: Int, fontPx: Double, spacingPx: Double, align: String, lines: String,
    left: Double, top: Double, width: Double, height: Double, lineStep: Double,
    gradient: Boolean, a: String, b: String, angle: Int, edge: String, edgeColor: String, strength: Int,
    ox: Double, oy: Double, k: Double,
): Unit = js("""{
    const g = cv.getContext('2d'); g.save(); g.translate(ox, oy); g.scale(k, k);
    g.font = weight + ' ' + fontPx + 'px "' + family + '"'; g.textBaseline = 'top'; g.textAlign = 'left'; g.lineJoin = 'round';
    const rows = lines.split('\n'), s = strength / 100;
    const wOf = t => { if (!spacingPx) return g.measureText(t).width; let w = 0; for (const c of t) w += g.measureText(c).width + spacingPx; return Math.max(0, w - spacingPx); };
    const put = (t, x, y, stroke) => {
      if (!spacingPx) { stroke ? g.strokeText(t, x, y) : g.fillText(t, x, y); return; }
      let cx = x; for (const c of t) { stroke ? g.strokeText(c, cx, y) : g.fillText(c, cx, y); cx += g.measureText(c).width + spacingPx; } };
    const each = (fn) => rows.forEach((t, i) => { const w = wOf(t);
      const x = align === 'left' ? left : align === 'right' ? left + width - w : left + (width - w) / 2; fn(t, x, top + i * lineStep); });
    let fill = a;
    if (gradient) {
      const r = angle * Math.PI / 180, dx = Math.sin(r), dy = -Math.cos(r), cx = left + width / 2, cy = top + height / 2;
      const hl = (Math.abs(width * dx) + Math.abs(height * dy)) / 2;
      fill = g.createLinearGradient(cx - dx * hl, cy - dy * hl, cx + dx * hl, cy + dy * hl); fill.addColorStop(0, a); fill.addColorStop(1, b);
    }
    const rgba = (hex, al) => { const n = parseInt(hex.slice(1), 16); return 'rgba(' + (n >> 16) + ',' + ((n >> 8) & 255) + ',' + (n & 255) + ',' + al + ')'; };
    if (edge === 'outline') { g.strokeStyle = edgeColor; g.lineWidth = Math.max(1.5, s * 0.16 * fontPx); each((t, x, y) => put(t, x, y, true)); }
    if (edge === 'shadow') { g.shadowColor = rgba(edgeColor, Math.min(1, 0.35 + s)); g.shadowBlur = 0.12 * fontPx; g.shadowOffsetY = 0.04 * fontPx; }
    if (edge === 'glow') { g.shadowColor = edgeColor; g.shadowBlur = (0.1 + 0.3 * s) * fontPx; }
    g.fillStyle = fill; each((t, x, y) => put(t, x, y, false));
    if (edge === 'glow') { g.shadowBlur = 0.3 * fontPx * (0.4 + s); each((t, x, y) => put(t, x, y, false)); }
    g.restore(); }""")

internal fun asClear(cv: JsAny): Unit = js("{ cv.getContext('2d').clearRect(0, 0, cv.width, cv.height); }")

// Layout and drawing ─────────────────────────────────────────────────────────────────────────────────────────────────────────────────

internal fun layoutOf(layer: TextLayer, cw: Double, ch: Double): TextLayout {
    val f = layer.poster
    return ArtworkText.layout(layer, cw, ch) { text, px -> asMeasure(f.family, f.weight, px, layer.spacing * px, text) }
}

private fun css(rgb: Int) = ArtworkSwatches.hex(rgb)

internal fun paintLayer(cv: JsAny, layer: TextLayer, lay: TextLayout, ox: Double = 0.0, oy: Double = 0.0, k: Double = 1.0) {
    if (lay.lines.isEmpty()) return
    val f = layer.poster
    asPaintText(
        cv, f.family, f.weight, lay.fontPx, layer.spacing * lay.fontPx, layer.align, lay.lines.joinToString("\n"),
        lay.left, lay.top, lay.width, lay.height, lay.lineStep,
        layer.fill.gradient, css(layer.fill.a), css(layer.fill.b), layer.fill.angle, layer.edge.kind, css(layer.edge.color), layer.edge.strength,
        ox, oy, k,
    )
}

/** The picture the layers sit on, at the output size: the crop or Fit, drawn once and kept. A *Logo* has none, only a transparent canvas. */
internal fun textBase(d: StudioDraft): JsAny? {
    if (d.textOnly) return d.textBase ?: asCanvas(d.coll?.w ?: LOGO_W, d.coll?.h ?: LOGO_H).also { d.textBase = it }
    return d.textBase ?: renderOutput(d)?.also { d.textBase = it }
}

internal fun relayout(d: StudioDraft) {
    val base = textBase(d) ?: return
    val cw = asDimW(base).toDouble(); val ch = asDimH(base).toDouble()
    d.layouts = d.layers.map { layoutOf(it, cw, ch) }
}

/** The picture's average colour under a layer's box, for FR-10.2. Null on a *Logo*, which has no picture. */
private fun behindOf(d: StudioDraft, lay: TextLayout): Int? {
    if (d.textOnly) return null
    val base = textBase(d) ?: return null
    val m = Regex("\\d+").findAll(asAvg(base, max(0.0, lay.left), max(0.0, lay.top), max(1.0, lay.width), max(1.0, lay.height))).map { it.value.toInt() }.toList()
    return if (m.size >= 3) (m[0] shl 16) or (m[1] shl 8) or m[2] else null
}

/** The layers over [base] on a canvas of its size; the draft and the saved file are drawn by this one function. */
internal fun renderWithText(d: StudioDraft): JsAny? {
    val base = textBase(d) ?: return null
    val cw = asDimW(base); val ch = asDimH(base)
    val out = asCanvas(cw, ch)
    if (!d.textOnly) asDraw(out, base, 0.0, 0.0, cw.toDouble(), ch.toDouble(), 0.0, 0.0, cw.toDouble(), ch.toDouble())
    d.layers.forEach { paintLayer(out, it, layoutOf(it, cw.toDouble(), ch.toDouble())) }
    return out
}

/** FR-8.2: the layers alone on a transparent canvas, trimmed to their bounds plus 4 % and drawn at a scale that makes it at least 800 px wide. */
internal fun renderLogo(d: StudioDraft): JsAny? {
    val base = textBase(d) ?: return null
    val cw = asDimW(base).toDouble(); val ch = asDimH(base).toDouble()
    val lays = d.layers.map { layoutOf(it, cw, ch) }
    val box = ArtworkText.bounds(lays.filter { it.lines.isNotEmpty() }, 0.04) ?: return null
    val k = ArtworkText.logoScale(box.w)
    val out = asCanvas(max(1, (box.w * k).roundToInt()), max(1, (box.h * k).roundToInt()))
    d.layers.forEachIndexed { i, l -> paintLayer(out, l, lays[i], -box.x * k, -box.y * k, k) }
    return out
}

// The stage ───────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────

internal fun paintTextStage(d: StudioDraft, stage: HTMLElement) {
    val base = textBase(d) ?: return
    val cw = asDimW(base); val ch = asDimH(base)
    val r = asRect(stage.unsafeCast<JsAny>()).split(",").map { it.toDouble() }
    val k = min(max(60.0, r[2] - 36.0) / cw, max(60.0, r[3] - 36.0) / ch)
    val vw = (cw * k).roundToInt(); val vh = (ch * k).roundToInt()
    val coll = d.coll
    stage.innerHTML = """<div class="as-cv${if (d.textOnly && coll == null) " checker" else ""}" id="as-cv" style="width:${vw}px;height:${vh}px">${if (coll != null) collBackdropHtml(coll, vw) else ""}<canvas id="as-canvas" width="$cw" height="$ch" style="width:100%;height:100%;display:block;position:relative"></canvas>${guidesHtml(d)}<div id="as-ov" style="position:absolute;inset:0"></div></div><div id="as-flags" class="as-flags"></div>"""
    relayout(d)
    repaintCanvas(d)
    buildOverlay(d)
}

/** Redraws the picture and every layer on the stage's canvas. Cheap enough to run on each pointer move. */
internal fun repaintCanvas(d: StudioDraft) {
    val cv = document.getElementById("as-canvas")?.unsafeCast<JsAny>() ?: return
    val base = textBase(d) ?: return
    val cw = asDimW(base).toDouble(); val ch = asDimH(base).toDouble()
    asClear(cv)
    if (!d.textOnly) asDraw(cv, base, 0.0, 0.0, cw, ch, 0.0, 0.0, cw, ch)
    d.layers.forEachIndexed { i, l -> d.layouts.getOrNull(i)?.let { paintLayer(cv, l, it) } }
    paintPreview(d)
}

private fun pct(v: Double, of: Double) = "${(v / of * 100)}%"

/** The warning words for a layer (FR-10.2), or null. */
internal fun readability(d: StudioDraft, i: Int): String? {
    val l = d.layers.getOrNull(i) ?: return null
    val lay = d.layouts.getOrNull(i) ?: return null
    val behind = behindOf(d, lay) ?: return null
    return if (ArtworkContrast.hardToRead(l, behind)) ArtworkContrast.label(ArtworkContrast.layerRatio(l.fill, behind)) else null
}

/** One transparent box per layer to grab, and handles and the warning on the selected one. Rebuilt on select and on any panel change, never mid-drag. */
internal fun buildOverlay(d: StudioDraft) {
    val ov = document.getElementById("as-ov") as? HTMLElement ?: return
    val base = textBase(d) ?: return
    val cw = asDimW(base).toDouble(); val ch = asDimH(base).toDouble()
    ov.innerHTML = d.layers.indices.joinToString("") { i ->
        val lay = d.layouts.getOrNull(i) ?: return@joinToString ""
        val sel = i == d.sel
        val said = flagLine(d, i, cw, ch)
        val pad = 4.0
        """<div class="as-layer left${if (sel) " sel" else ""}${if (said != null) " warn" else ""}" data-layer="$i" tabindex="${if (sel) 0 else -1}" role="button" aria-label="Text layer ${i + 1}: ${d.layers[i].text.esc()}" style="left:${pct(lay.left - pad, cw)};top:${pct(lay.top - pad, ch)};width:${pct(lay.width + 2 * pad, cw)};height:${pct(lay.height + 2 * pad, ch)};touch-action:none">${if (sel) """<span class="lh tl" data-lh="tl"></span><span class="lh br" data-lh="br"></span>""" else ""}</div>"""
    } + "<div id=\"as-snaps\"></div>"
    syncFlags(d, cw, ch)
    wireOverlay(d, ov, cw, ch)
}

private fun showGuides(d: StudioDraft, guides: List<SnapGuide>) {
    val el = document.getElementById("as-snaps") as? HTMLElement ?: return
    el.innerHTML = guides.joinToString("") { g ->
        when (g) {
            SnapGuide.CENTRE -> """<div class="as-snapline v" style="left:50%"></div>"""
            SnapGuide.LEFT -> """<div class="as-snapline v" style="left:${ArtworkText.MARGIN * 100}%"></div>"""
            SnapGuide.RIGHT -> """<div class="as-snapline v" style="left:${(1 - ArtworkText.MARGIN) * 100}%"></div>"""
            SnapGuide.TOP -> """<div class="as-snapline h" style="top:${ArtworkText.MARGIN * 100}%"></div>"""
            SnapGuide.BOTTOM -> """<div class="as-snapline h" style="top:${(1 - ArtworkText.MARGIN) * 100}%"></div>"""
        }
    }
}

/** The words on a layer's warning flag: *Hard to read here* (on the selected layer, FR-10.2) and what Ravilo does to its place (FR-9.3), or null. */
private fun flagLine(d: StudioDraft, i: Int, cw: Double, ch: Double): String? {
    val hard = if (i == d.sel && readability(d, i) != null) "Hard to read here" else null
    return listOfNotNull(hard, guideWarn(d, i, cw, ch)?.label).joinToString(" · ").ifBlank { null }
}

private fun moveBox(d: StudioDraft, i: Int, cw: Double, ch: Double) {
    val el = document.querySelector("#as-ov [data-layer=\"$i\"]") as? HTMLElement ?: return
    val lay = d.layouts.getOrNull(i) ?: return
    el.style.left = pct(lay.left - 4.0, cw); el.style.top = pct(lay.top - 4.0, ch)
    el.style.width = pct(lay.width + 8.0, cw); el.style.height = pct(lay.height + 8.0, ch)
    // The warning follows the box while it is dragged (FR-9.3).
    val said = flagLine(d, i, cw, ch)
    if (said != null) el.classList.add("warn") else el.classList.remove("warn")
    syncFlags(d, cw, ch)
}

/**
 * The warning tags (FR-9.3, FR-10.2) live beside the picture, not in it: the picture clips its children, so a tag drawn under
 * a layer at the right or bottom edge was cut off. Each sits below its layer, flips above it when the stage has no room
 * below, and is held inside the stage on both axes so its words can always be read.
 */
private fun syncFlags(d: StudioDraft, cw: Double, ch: Double) {
    val host = document.getElementById("as-flags") as? HTMLElement ?: return
    val stage = host.parentElement as? HTMLElement ?: return
    fun rect(el: HTMLElement) = asRect(el.unsafeCast<JsAny>()).split(",").map { it.toDouble() }
    host.innerHTML = d.layers.indices.joinToString("") { i ->
        val said = flagLine(d, i, cw, ch) ?: return@joinToString ""
        """<span class="as-flag" data-flag="$i">⚠ ${said.esc()}</span>"""
    }
    val s = rect(stage)
    val gap = 12.0; val edge = 4.0
    for (i in d.layers.indices) {
        val flag = host.querySelector("[data-flag=\"$i\"]") as? HTMLElement ?: continue
        val box = document.querySelector("#as-ov [data-layer=\"$i\"]") as? HTMLElement ?: continue
        val b = rect(box); val f = rect(flag)
        val below = b[1] + b[3] + gap
        val above = b[1] - gap - f[3]
        val top = when {
            below + f[3] <= s[1] + s[3] - edge -> below
            above >= s[1] + edge -> above
            else -> s[1] + s[3] - edge - f[3]
        }
        val left = b[0].coerceIn(s[0] + edge, max(s[0] + edge, s[0] + s[2] - edge - f[2]))
        flag.style.left = "${left - s[0]}px"; flag.style.top = "${top - s[1]}px"
    }
}

/** A live change from a drag or a nudge: the first of a gesture records the *Undo* step, the picture and box follow, the panel waits for the gesture's end. */
private fun liveLayer(d: StudioDraft, i: Int, layer: TextLayer, cw: Double, ch: Double) {
    d.layers = d.layers.toMutableList().also { it[i] = layer }
    d.layouts = d.layouts.toMutableList().also { it[i] = layoutOf(layer, cw, ch) }
    d.dirty = true
    repaintCanvas(d); moveBox(d, i, cw, ch)
}

private fun wireOverlay(d: StudioDraft, ov: HTMLElement, cw: Double, ch: Double) {
    fun rect(): List<Double> = document.getElementById("as-cv")?.let { asRect(it.unsafeCast<JsAny>()).split(",").map { n -> n.toDouble() } } ?: listOf(0.0, 0.0, 1.0, 1.0)
    for (i in d.layers.indices) {
        val box = ov.querySelector("[data-layer=\"$i\"]") as? HTMLElement ?: continue
        var start = d.layers[i]; var startLay = d.layouts[i]; var lx = 0.0; var ly = 0.0; var moved = false
        asPointer(box.unsafeCast<JsAny>()) { kind, x, y, scale ->
            when (kind) {
                "down" -> { d.sel = i; start = d.layers[i]; startLay = d.layouts[i]; lx = x; ly = y; moved = false; beginGesture(d) }
                "move" -> {
                    val rr = rect()
                    val dx = (x - lx) / rr[2]; val dy = (y - ly) / rr[3]
                    if (abs(dx) + abs(dy) > 0.002) moved = true
                    val l0 = startLay.left / cw + dx; val t0 = startLay.top / ch + dy
                    val s = ArtworkText.snap(l0, t0, startLay.width / cw, startLay.height / ch)
                    liveLayer(d, i, start.copy(x = ArtworkText.clampShare(start.x + dx + s.dx), y = ArtworkText.clampShare(start.y + dy + s.dy)), cw, ch)
                    showGuides(d, s.guides)
                }
                "pinchstart" -> { start = d.layers[i]; beginGesture(d) }
                "pinch" -> liveLayer(d, i, ArtworkText.withSize(start, start.size * scale), cw, ch)
                "up" -> { showGuides(d, emptyList()); endGesture(d, moved || d.pending != null) }
            }
        }
        for (corner in listOf("tl", "br")) {
            val h = box.querySelector("[data-lh=\"$corner\"]") ?: continue
            var s0 = d.layers[i]; var x0 = 0.0; var w0 = 1.0
            asPointer(h.unsafeCast<JsAny>()) { kind, x, _, _ ->
                when (kind) {
                    "down" -> { s0 = d.layers[i]; x0 = x; w0 = max(8.0, rect()[2] * d.layouts[i].width / cw); beginGesture(d) }
                    "move" -> { val dx = (x - x0) * (if (corner == "br") 1 else -1); liveLayer(d, i, ArtworkText.withSize(s0, s0.size * (w0 + dx) / w0), cw, ch) }
                    "up" -> endGesture(d, true)
                }
            }
        }
        box.addEventListener("keydown") { ev ->
            val key = ev as KeyboardEvent
            val (dx, dy) = when (key.key) {
                "ArrowLeft" -> -1 to 0; "ArrowRight" -> 1 to 0; "ArrowUp" -> 0 to -1; "ArrowDown" -> 0 to 1
                "Delete", "Backspace" -> { ev.preventDefault(); deleteLayer(d); return@addEventListener }
                else -> return@addEventListener
            }
            ev.preventDefault()
            d.history.record(LayerSnap(d.layers, d.sel))
            liveLayer(d, i, ArtworkText.nudge(d.layers[i], dx, dy, key.shiftKey), cw, ch)
        }
    }
}

/** The first change of a gesture keeps the layers as they were, so one drag is one *Undo* step. */
private fun beginGesture(d: StudioDraft) { if (d.pending == null) d.pending = LayerSnap(d.layers, d.sel) }

private fun endGesture(d: StudioDraft, changed: Boolean) {
    val p = d.pending; d.pending = null
    if (changed && p != null && (p.layers != d.layers)) d.history.record(p)
    studioRender()
}

// The panel's actions ─────────────────────────────────────────────────────────────────────────────────────────────────────────────

internal fun selected(d: StudioDraft): TextLayer? = d.layers.getOrNull(d.sel)

/** One undoable edit of the selected layer, then a full redraw (the panel's chips, swatches and buttons). */
internal fun editLayer(d: StudioDraft, change: (TextLayer) -> TextLayer) {
    val cur = selected(d) ?: return
    d.history.record(LayerSnap(d.layers, d.sel))
    d.layers = d.layers.toMutableList().also { it[d.sel] = change(cur) }
    d.dirty = true
    studioRender()
}

internal fun addLayer(d: StudioDraft, layer: TextLayer) {
    d.history.record(LayerSnap(d.layers, d.sel))
    d.layers = d.layers + layer
    d.sel = d.layers.lastIndex
    d.dirty = true
    studioRender()
}

internal fun deleteLayer(d: StudioDraft) {
    if (selected(d) == null) return
    d.history.record(LayerSnap(d.layers, d.sel))
    d.layers = d.layers.filterIndexed { i, _ -> i != d.sel }
    d.sel = d.layers.lastIndex
    d.dirty = true
    studioRender()
}

internal fun undoText(d: StudioDraft) { d.history.undo(LayerSnap(d.layers, d.sel))?.let { d.layers = it.layers; d.sel = it.sel; studioRender() } }
internal fun redoText(d: StudioDraft) { d.history.redo(LayerSnap(d.layers, d.sel))?.let { d.layers = it.layers; d.sel = it.sel; studioRender() } }

/** FR-8.1: ticked by default when the item has no logo, unticked when it has one. A *Logo* target is the logo, so there is no tick. */
internal fun alsoLogo(d: StudioDraft): Boolean = d.logoChoice ?: !d.hasLogo

internal fun logoTickShown(d: StudioDraft): Boolean = !d.textOnly && !d.target.startsWith("season") && d.layers.isNotEmpty()

// The panel ───────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────

private fun pctText(v: Double) = "${(v * 1000).roundToInt() / 10.0}".removeSuffix(".0")

private fun range(id: String, min: Double, max: Double, step: Double, value: Double, shown: String, label: String) =
    """<div class="as-range"><input type="range" data-r="$id" min="$min" max="$max" step="$step" value="$value" aria-label="$label" style="width:100%;accent-color:var(--hi)"><span class="v">$shown</span></div>"""

private fun seg(attr: String, items: List<Pair<String, String>>, on: String) =
    """<span class="seg">${items.joinToString("") { (k, label) -> """<span class="${if (k == on) "on" else ""}" $attr="$k" role="button" tabindex="0" aria-pressed="${k == on}">$label</span>""" }}</span>"""

private fun colorChip(slot: String, rgb: Int, on: Boolean, label: String) =
    """<label class="as-color${if (on) " on" else ""}" data-slot="$slot" style="position:relative"><i style="background:${css(rgb)}"></i>${css(rgb)}<input type="color" value="${css(rgb)}" data-c="$slot" aria-label="$label" style="position:absolute;inset:0;width:100%;height:100%;opacity:0;cursor:pointer"></label>"""

private fun layersSec(d: StudioDraft): String {
    val l = selected(d)
    val rows = d.layers.mapIndexed { i, ly ->
        val lay = d.layouts.getOrNull(i)
        val m = readability(d, i)?.let { "Hard to read · $it" } ?: if (lay?.shrunk == true) "Shrunk to fit" else ly.poster.label
        """<div class="as-li${if (i == d.sel) " sel" else ""}${if (m != ly.poster.label) " warn" else ""}" data-layer-row="$i" role="button" tabindex="0" aria-pressed="${i == d.sel}"><span class="g" style="--f:'${ly.poster.family}'">Aa</span><span class="t">${(ly.text.ifBlank { "(empty)" }).esc()}</span><span class="m">${m.esc()}</span></div>"""
    }.joinToString("")
    val edit = if (l == null) "" else {
        val lacks = ArtworkText.missingGlyphs(l.poster, l.text)
        val note = lacks.joinToString(" ") { """<div class="tiny as-hint-warn" role="status">This font has no “${it.toString().esc()}”</div>""" }
        val miss = d.styleNote?.let { """<div class="tiny as-hint-warn" role="status">${it.esc()}</div>""" } ?: ""
        """<div class="field" style="margin-top:10px"><label for="as-text">Text</label><textarea class="input" id="as-text" rows="2" data-t="text">${l.text.esc()}</textarea>$note$miss</div>
           <div class="as-row" style="margin-top:8px"><button type="button" class="btn sm" data-t="savestyle">Save style</button><span class="grow"></span><button type="button" class="btn sm ghost as-del" data-t="del">Delete layer</button></div>"""
    }
    return """<div class="as-sec"><h4>Layers<span class="grow"></span><button type="button" class="btn sm" data-t="add">+ Add text</button><button type="button" class="btn sm" data-t="apply" aria-haspopup="dialog">Apply style ▾</button></h4>
        <div class="as-layers">${rows.ifEmpty { """<div class="tiny muted">No text yet. Add text, or apply a style.</div>""" }}</div>$edit</div>"""
}

private fun fontSec(l: TextLayer): String =
    """<div class="as-sec"><h4>Font</h4><div class="as-fonts">${PosterFont.entries.joinToString("") { f ->
        """<button type="button" class="as-font${if (f == l.poster) " on" else ""}" data-font="${f.key}" aria-pressed="${f == l.poster}" style="font-family:'${f.family}';font-weight:${f.weight}">${f.label}</button>"""
    }}</div></div>"""

private fun sizeSec(l: TextLayer): String =
    """<div class="as-sec"><h4>Size and spacing</h4>
        <div class="as-row"><span class="lbl">Size</span><div class="grow">${range("size", 2.0, 40.0, 0.5, l.size * 100, "${pctText(l.size)} %", "Size")}</div></div>
        <div class="as-row"><span class="lbl">Align</span>${seg("data-align", TextAlign.entries.map { it.key to it.label }, l.align)}</div>
        <div class="as-row"><span class="lbl">Letters</span><div class="grow">${range("spacing", -5.0, 40.0, 1.0, l.spacing * 100, "${if (l.spacing >= 0) "+" else ""}${(l.spacing * 100).roundToInt()} %", "Letter spacing")}</div></div>
        <div class="as-row"><span class="lbl">Lines</span><div class="grow">${range("lh", 0.8, 2.0, 0.05, l.lineHeight, "${(l.lineHeight * 100).roundToInt() / 100.0}", "Line height")}</div></div></div>"""

private fun fillSec(d: StudioDraft, l: TextLayer): String {
    val f = l.fill
    val slot = if (d.slot == "b" && f.gradient) "b" else "a"
    val colours = colorChip("a", f.a, slot == "a", "Fill colour") + if (f.gradient) colorChip("b", f.b, slot == "b", "Second fill colour") else ""
    val angle = if (f.gradient) """<div class="as-row"><span class="lbl">Angle</span><div class="grow">${range("angle", 0.0, 360.0, 5.0, f.angle.toDouble(), "${f.angle}°", "Gradient angle")}</div></div>""" else ""
    val sw = if (d.textOnly) listOf(0xFFFFFF, 0x000000) else swatches(d)
    return """<div class="as-sec"><h4>Fill</h4>
        <div class="as-row">${seg("data-fillkind", listOf("solid" to "Solid", "gradient" to "Gradient"), if (f.gradient) "gradient" else "solid")}</div>
        <div class="as-row">$colours</div>$angle
        <div class="as-row"><div class="as-sws">${sw.joinToString("") { c -> """<button type="button" class="as-sw${if (c == (if (slot == "a") f.a else f.b)) " on" else ""}" data-tsw="$c" style="background:${css(c)}" aria-label="Colour ${css(c)}"></button>""" }}<span class="cap">${if (d.textOnly) "White and black" else "From the picture under the crop, then white and black"}</span></div></div></div>"""
}

private fun edgeSec(l: TextLayer): String {
    val e = l.edge
    val more = if (e.edge == EdgeKind.NONE) "" else
        """<div class="as-row" style="margin-top:10px">${colorChip("edge", e.color, true, "Edge colour")}<div class="grow">${range("strength", 0.0, 100.0, 5.0, e.strength.toDouble(), "${e.strength} %", "Edge strength")}</div></div>"""
    return """<div class="as-sec"><h4>Edge</h4><div class="as-row">${seg("data-edge", EdgeKind.entries.map { it.key to it.label }, e.kind)}</div>$more</div>"""
}

/** What heads the panel: the unreadable layer with *Add shadow* (FR-10.2), and the note on a backdrop (FR-8.4). */
private fun alertsHtml(d: StudioDraft): String {
    val ratio = readability(d, d.sel)
    val warn = if (ratio == null) "" else """<div class="as-sec"><div class="as-alert" role="status"><span class="gl">⚠</span><span><b>Hard to read here</b><span class="sub">The text is $ratio against the picture behind it.</span></span><button type="button" class="btn sm" data-t="shadow">Add shadow</button></div></div>"""
    val note = if (d.target == "backdrop") """<div class="as-sec"><div class="as-alert info"><span class="gl">ⓘ</span><span><b>The TV draws the logo over the backdrop.</b><span class="sub">Text here may show twice.</span></span><span></span></div></div>""" else ""
    return warn + note
}

internal fun logoCheckHtml(d: StudioDraft): String {
    if (!logoTickShown(d)) return "<span></span>"
    val on = alsoLogo(d)
    val why = if (d.hasLogo) "Unticked: this title already has a logo." else "This title has no logo yet."
    return """<label class="as-check${if (on) " on" else ""}" title="$why"><input type="checkbox" data-t="logo"${if (on) " checked" else ""} style="position:absolute;opacity:0;width:1px;height:1px"><span class="as-tick">${if (on) "✓" else ""}</span><span>Also save the text as the logo${if (isPhone()) """<span class="sub">$why</span>""" else ""}</span></label>"""
}

internal fun textToolsHtml(d: StudioDraft): String =
    """<span class="grow"></span>""" + guidesToolHtml(d) + """<button type="button" class="as-tool ico" data-t="undo" aria-label="Undo" title="Undo"${if (d.history.canUndo) "" else " disabled"}>↶</button><button type="button" class="as-tool ico" data-t="redo" aria-label="Redo" title="Redo"${if (d.history.canRedo) "" else " disabled"}>↷</button>"""

/** The Text step's panel on desktop, every section in turn; on a phone the sheet shows one at a time (FR-6.2). */
internal fun textPanelHtml(d: StudioDraft): String {
    relayout(d)
    val l = selected(d)
    val sections = if (l == null) "" else fontSec(l) + sizeSec(l) + fillSec(d, l) + edgeSec(l)
    return alertsHtml(d) + layersSec(d) + sections
}

internal val SHEET_TABS = listOf("Layers", "Font", "Size", "Fill", "Edge")

internal fun sheetHtml(d: StudioDraft): String {
    relayout(d)
    val l = selected(d)
    val body = when {
        d.sheetTab == "Layers" || l == null -> layersSec(d)
        d.sheetTab == "Font" -> fontSec(l)
        d.sheetTab == "Size" -> sizeSec(l)
        d.sheetTab == "Fill" -> fillSec(d, l)
        else -> edgeSec(l)
    }
    val tabs = SHEET_TABS.joinToString("") { t -> """<span role="tab" data-tab="$t" tabindex="0" class="${if (t == d.sheetTab) "on" else ""}" aria-selected="${t == d.sheetTab}">$t</span>""" }
    val logo = if (logoTickShown(d)) """<div style="margin-bottom:10px">${logoCheckHtml(d)}</div>""" else ""
    return """<div class="as-sheet" style="height:${if (d.sheetUp) 74 else 44}%"><div class="as-grab" id="as-grab" role="button" tabindex="0" aria-label="Drag up for more controls"></div>$logo${alertsHtml(d)}<div class="as-tabs" role="tablist">$tabs</div><div style="overflow:auto;max-height:calc(100% - 72px)">$body</div></div>"""
}

// Wiring ──────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────

private fun hexOf(v: String): Int = v.removePrefix("#").toIntOrNull(16) ?: 0

internal fun wireText(d: StudioDraft, host: HTMLElement) {
    if (d.step != 2) return
    val scope = studioScope ?: return
    watchPointer()
    studioOn(host, "[data-layer-row]") { el -> d.sel = el.getAttribute("data-layer-row")?.toIntOrNull() ?: return@studioOn; studioRender() }
    studioOn(host, "[data-t=add]") { addLayer(d, ArtworkText.newLayer(d.title, y = if (d.layers.isEmpty()) 0.8 else 0.5)) }
    studioOn(host, "[data-t=del]") { deleteLayer(d) }
    studioOn(host, "[data-t=undo]") { undoText(d) }
    studioOn(host, "[data-t=redo]") { redoText(d) }
    studioOn(host, "[data-t=shadow]") { editLayer(d) { ArtworkText.withShadow(it) } }
    studioOn(host, "[data-t=apply]") { d.stylePop = !d.stylePop; if (d.stylePop) scope.launch { loadStyles(d) } else studioRender() }
    studioOn(host, "[data-t=savestyle]") { openSaveStyle(d) }
    studioOn(host, "[data-font]") { el -> val k = el.getAttribute("data-font") ?: return@studioOn; editLayer(d) { it.copy(font = k) } }
    studioOn(host, "[data-align]") { el -> val k = el.getAttribute("data-align") ?: return@studioOn; editLayer(d) { ArtworkText.withAlign(it, TextAlign.of(k)) } }
    studioOn(host, "[data-fillkind]") { el -> val grad = el.getAttribute("data-fillkind") == "gradient"; editLayer(d) { it.copy(fill = it.fill.copy(gradient = grad)) } }
    studioOn(host, "[data-edge]") { el ->
        val k = el.getAttribute("data-edge") ?: return@studioOn
        editLayer(d) { it.copy(edge = it.edge.copy(kind = k, strength = if (it.edge.edge == EdgeKind.NONE) TextEdge.DEFAULT_STRENGTH else it.edge.strength)) }
    }
    studioOn(host, "[data-slot]") { el -> d.slot = el.getAttribute("data-slot") ?: "a" }
    studioOn(host, "[data-tsw]") { el ->
        val c = el.getAttribute("data-tsw")?.toIntOrNull() ?: return@studioOn
        editLayer(d) { if (d.slot == "b" && it.fill.gradient) it.copy(fill = it.fill.copy(b = c)) else it.copy(fill = it.fill.copy(a = c)) }
    }
    studioOn(host, "[data-tab]") { el -> d.sheetTab = el.getAttribute("data-tab") ?: "Layers"; studioRender() }
    (host.querySelector("[data-t=logo]") as? HTMLInputElement)?.addEventListener("change") { d.logoChoice = !alsoLogo(d); studioRender() }
    // Real keyboard support on the role=button spans (the segmented controls and layer rows).
    val spans = host.querySelectorAll("[role=button]:not(button)")
    for (i in 0 until spans.length) (spans.item(i) as? HTMLElement)?.addEventListener("keydown") { ev ->
        val k = (ev as KeyboardEvent).key
        if (k == "Enter" || k == " ") { ev.preventDefault(); (ev.currentTarget as? HTMLElement)?.click() }
    }
    wireRanges(d, host)
    wireColours(d, host)
    (host.querySelector("[data-t=text]") as? HTMLTextAreaElement)?.let { ta ->
        ta.addEventListener("input") {
            beginGesture(d); liveFromPanel(d) { it.copy(text = ta.value) }
            (host.querySelector("[data-layer-row=\"${d.sel}\"] .t") as? HTMLElement)?.textContent = ta.value.ifBlank { "(empty)" }
        }
        ta.addEventListener("change") { finishPanelGesture(d, afterPointer = true) }
    }
    wireSheet(d, host)
    wireStyles(d, host)
}

/** A change from a range or a text field: the canvas follows each tick, the panel is redrawn when the control is let go. */
private fun liveFromPanel(d: StudioDraft, change: (TextLayer) -> TextLayer) {
    val cur = selected(d) ?: return
    d.layers = d.layers.toMutableList().also { it[d.sel] = change(cur) }
    d.dirty = true
    relayout(d); repaintCanvas(d)
    val base = textBase(d) ?: return
    moveBoxPublic(d, base)
}

private fun moveBoxPublic(d: StudioDraft, base: JsAny) = moveBox(d, d.sel, asDimW(base).toDouble(), asDimH(base).toDouble())

private fun finishPanelGesture(d: StudioDraft, afterPointer: Boolean = false) {
    val p = d.pending; d.pending = null
    if (p != null && p.layers != d.layers) d.history.record(p)
    if (afterPointer && (pointerHeld || pointerJustLifted())) renderWhenPointerLifts(pointerHeld) else studioRender()
}

private var pointerHeld = false
private var pointerWatched = false

/**
 * The text box's `change` fires on the mousedown that takes focus away; redrawing the panel then replaces the control under the
 * pointer, so the click never lands. With a mouse the pointer is still down then, so wait for `pointerup`. On a touch `pointerup`
 * has already fired at `touchend`, before the compatibility mousedown, so the tap is still in flight for a moment after the lift:
 * wait for its `click` instead, with a timeout for a tap that lands on nothing.
 */
private fun renderWhenPointerLifts(held: Boolean) = if (held) onceAfterPointerUp { studioRender() } else onceAfterClick { studioRender() }

private fun onceAfterPointerUp(run: () -> Unit): Unit = js("""{
    window.addEventListener('pointerup', () => setTimeout(() => run(), 0), { capture: true, once: true });
}""")

private fun onceAfterClick(run: () -> Unit): Unit = js("""{
    let done = false;
    const go = () => { if (done) return; done = true; window.removeEventListener('click', onClick, true); run(); };
    const onClick = () => setTimeout(go, 0);
    window.addEventListener('click', onClick, true);
    setTimeout(go, 600);
}""")

/** True for the 500 ms after a pointer lifted: the window in which a touch's compatibility mouse events (and the blur they cause) still arrive. */
private fun pointerJustLifted(): Boolean = js("(window.__asPointerUpAt !== undefined && performance.now() - window.__asPointerUpAt < 500)")

private fun pointerState(set: (Boolean) -> Unit): Unit = js("""{
    window.addEventListener('pointerdown', () => set(true), true);
    window.addEventListener('pointerup', () => { window.__asPointerUpAt = performance.now(); set(false); }, true);
    window.addEventListener('pointercancel', () => set(false), true);
}""")

internal fun watchPointer() {
    if (pointerWatched) return
    pointerWatched = true
    pointerState { pointerHeld = it }
}

private fun wireRanges(d: StudioDraft, host: HTMLElement) {
    val all = host.querySelectorAll("[data-r]")
    for (i in 0 until all.length) {
        val el = all.item(i) as? HTMLInputElement ?: continue
        val id = el.getAttribute("data-r") ?: continue
        el.addEventListener("input") {
            val v = el.value.toDoubleOrNull() ?: return@addEventListener
            beginGesture(d)
            liveFromPanel(d) { l ->
                when (id) {
                    "size" -> ArtworkText.withSize(l, v / 100)
                    "spacing" -> ArtworkText.withSpacing(l, v / 100)
                    "lh" -> l.copy(lineHeight = v)
                    "angle" -> l.copy(fill = l.fill.copy(angle = v.roundToInt()))
                    else -> l.copy(edge = l.edge.copy(strength = v.roundToInt()))
                }
            }
            (el.parentElement?.querySelector(".v") as? HTMLElement)?.textContent = when (id) {
                "size" -> "${pctText(v / 100)} %"; "spacing" -> "${if (v >= 0) "+" else ""}${v.roundToInt()} %"
                "lh" -> "${(v * 100).roundToInt() / 100.0}"; "angle" -> "${v.roundToInt()}°"; else -> "${v.roundToInt()} %"
            }
        }
        el.addEventListener("change") { finishPanelGesture(d) }
    }
}

private fun wireColours(d: StudioDraft, host: HTMLElement) {
    val all = host.querySelectorAll("[data-c]")
    for (i in 0 until all.length) {
        val el = all.item(i) as? HTMLInputElement ?: continue
        val slot = el.getAttribute("data-c") ?: continue
        el.addEventListener("click") { d.slot = if (slot == "b") "b" else "a" }
        el.addEventListener("input") {
            beginGesture(d)
            val c = hexOf(el.value)
            liveFromPanel(d) { l -> when (slot) { "a" -> l.copy(fill = l.fill.copy(a = c)); "b" -> l.copy(fill = l.fill.copy(b = c)); else -> l.copy(edge = l.edge.copy(color = c)) } }
        }
        el.addEventListener("change") { finishPanelGesture(d) }
    }
}

/** The phone sheet's grab bar: a tap, or a drag up or down past 30 px, moves it between its resting height and the tall one (FR-6.2). */
private fun wireSheet(d: StudioDraft, host: HTMLElement) {
    val grab = host.querySelector("#as-grab") as? HTMLElement ?: return
    var y0 = 0.0; var moved = false
    asPointer(grab.unsafeCast<JsAny>()) { kind, _, y, _ ->
        when (kind) {
            "down" -> { y0 = y; moved = false }
            "move" -> if (abs(y - y0) > 30) moved = true
            "up" -> { d.sheetUp = if (!moved) !d.sheetUp else y < y0; studioRender() }
        }
    }
    grab.addEventListener("keydown") { ev -> if ((ev as KeyboardEvent).key == "Enter" || ev.key == " ") { ev.preventDefault(); d.sheetUp = !d.sheetUp; studioRender() } }
}
