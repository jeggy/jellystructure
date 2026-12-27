@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ui

import dev.jellystructure.media.ArtworkCrop
import dev.jellystructure.media.ArtworkErase
import dev.jellystructure.media.ArtworkSwatches
import dev.jellystructure.media.ArtworkTarget
import dev.jellystructure.media.CropBox
import dev.jellystructure.media.EraseRect
import kotlin.js.JsAny
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.KeyboardEvent

/**
 * DEB-10847 — *Crop and fix* (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-3, FR-13): a ratio-locked box, *Fit* with its three
 * fills, the size line and the small note, *Enlarge*, and *Erase* with *Hold to compare*. The maths is `ArtworkCrop` and `ArtworkErase`.
 * Fixes live in the draft and never change the source token (FR-13.4).
 */

/** Loads the picked picture and makes the box the largest that fits (FR-3.1); [keepBox] scales the old one, after an Enlarge. */
internal fun adoptPicture(d: StudioDraft, s: StudioShot, keepBox: Boolean) {
    d.busy = "Loading…"; studioRender()
    asLoadImg(tokenUrl(d, s)) { img ->
        if (studioDraft !== d) return@asLoadImg
        d.busy = null
        if (img == null) { d.saveError = "The picture could not be loaded."; studioRender(); return@asLoadImg }
        val prevW = d.base?.let { asDimW(it) }
        val old = d.box
        d.picked = s
        d.base = img
        val w = asDimW(img); val h = asDimH(img)
        d.box = if (keepBox && old != null && prevW != null && prevW > 0) {
            val k = w.toDouble() / prevW
            CropBox(old.x * k, old.y * k, old.w * k, old.h * k)
        } else ArtworkCrop.largestBox(w, h, d.spec.ratio)
        rebuildWork(d)
        studioRender()
    }
}

/** The erases are shares of the picture, so they land where they were drawn after an Enlarge swaps the source for a bigger one. */
internal fun rebuildWork(d: StudioDraft) {
    val base = d.base ?: return
    val w = asDimW(base); val h = asDimH(base)
    val c = asCanvas(w, h)
    asDraw(c, base, 0.0, 0.0, w.toDouble(), h.toDouble(), 0.0, 0.0, w.toDouble(), h.toDouble())
    for (e in d.erases) applyErase(c, w, h, e)
    d.work = c
}

private fun applyErase(c: JsAny, w: Int, h: Int, e: DoubleArray) {
    val rect = EraseRect((e[0] * w).roundToInt(), (e[1] * h).roundToInt(), (e[2] * w).roundToInt(), (e[3] * h).roundToInt())
    val p = ArtworkErase.plan(rect, w, h) ?: return
    val coarse = asRegion(c, p.rx, p.ry, p.rw, p.rh, p.cw, p.ch)
    val data = asData(coarse)
    val bytes = asBytes(data)
    val n = p.cw * p.ch
    for (channel in 0..2) {
        val f = FloatArray(n) { asByte(bytes, it * 4 + channel).toFloat() }
        ArtworkErase.solve(f, p.cw, p.ch, p.coarse)
        for (i in 0 until n) asSetByte(bytes, i * 4 + channel, ArtworkErase.toByte(f[i]))
    }
    asPut(coarse, data)
    asComposite(c, coarse, p.rx, p.ry, p.rw, p.rh, max(0, rect.x0), max(0, rect.y0), min(w, rect.x1), min(h, rect.y1), 2.0)
}

internal fun swatches(d: StudioDraft): List<Int> {
    val src = d.work ?: return listOf(0xFFFFFF, 0x000000)
    val b = d.box ?: ArtworkCrop.largestBox(asDimW(src), asDimH(src), d.spec.ratio)
    val data = asSwatchPixels(src, b.x, b.y, b.w, b.h)
    val px = IntArray(64 * 64) { (asByte(data, it * 4) shl 16) or (asByte(data, it * 4 + 1) shl 8) or asByte(data, it * 4 + 2) }
    return ArtworkSwatches.withNeutrals(px)
}

/** The picture as it will be saved: the crop at source resolution, or the whole picture on its fill (FR-3.3, FR-5.1). */
internal fun renderOutput(d: StudioDraft, compare: Boolean = false): JsAny? {
    val src = (if (compare) d.base else d.work) ?: return null
    val sw = asDimW(src); val sh = asDimH(src)
    if (!d.fit) {
        val b = d.box ?: return null
        val (ow, oh) = ArtworkCrop.outputSize(b, sw, sh)
        val c = asCanvas(ow, oh)
        asDraw(c, src, b.x, b.y, b.w, b.h, 0.0, 0.0, ow.toDouble(), oh.toDouble())
        return c
    }
    val f = ArtworkCrop.fit(sw, sh, d.spec.ratio)
    val c = asCanvas(f.canvasW, f.canvasH)
    when (d.fill) {
        StudioFill.BLUR -> asBlurCover(c, src)
        StudioFill.COLOUR -> asFill(c, ArtworkSwatches.hex(d.fillColor), 0.0, 0.0, f.canvasW.toDouble(), f.canvasH.toDouble())
        StudioFill.EDGE -> {
            val vertical = f.bands.firstOrNull()?.let { it.w >= f.canvasW } ?: true
            val strip = if (vertical) max(1.0, sh * 0.02) else max(1.0, sw * 0.02)
            f.bands.forEachIndexed { i, band ->
                val first = i == 0
                val edge = when {
                    vertical && first -> asAvg(src, 0.0, 0.0, sw.toDouble(), strip)
                    vertical -> asAvg(src, 0.0, sh - strip, sw.toDouble(), strip)
                    first -> asAvg(src, 0.0, 0.0, strip, sh.toDouble())
                    else -> asAvg(src, sw - strip, 0.0, strip, sh.toDouble())
                }
                // The first band lies before the picture, so its edge colour is at the band's far end from the outside.
                asFadeBand(c, edge, band.x, band.y, band.w, band.h, vertical, edgeAtEnd = first)
            }
        }
    }
    asDraw(c, src, 0.0, 0.0, sw.toDouble(), sh.toDouble(), f.picture.x, f.picture.y, f.picture.w, f.picture.h)
    return c
}

// The step's controls ────────────────────────────────────────────────────────────────────────────────────────────────────────────────

internal fun cropToolsHtml(d: StudioDraft): String {
    if (d.step != 1) return ""
    return """<span class="seg"><span class="${if (!d.fit) "on" else ""}" data-as="crop" role="button" tabindex="0">Crop</span><span class="${if (d.fit) "on" else ""}" data-as="fit" role="button" tabindex="0">Fit</span></span>""" +
        """<span class="grow"></span>""" +
        guidesToolHtml(d) +
        """<button type="button" class="as-tool${if (d.eraseMode) " on" else ""}" data-as="erase">Erase · + Box</button>""" +
        """<button type="button" class="as-tool" data-as="compare"${if (d.erases.isEmpty()) " disabled" else ""}>Hold to compare</button>""" +
        """<button type="button" class="as-tool ico" data-as="undo" aria-label="Undo" title="Undo"${if (d.erases.isEmpty()) " disabled" else ""}>↶</button>"""
}

private fun outputSize(d: StudioDraft): Pair<Int, Int> {
    val src = d.work ?: return 0 to 0
    val sw = asDimW(src); val sh = asDimH(src)
    return if (d.fit) ArtworkCrop.fit(sw, sh, d.spec.ratio).let { it.canvasW to it.canvasH }
    else d.box?.let { ArtworkCrop.outputSize(it, sw, sh) } ?: (0 to 0)
}

private fun sizeHtml(d: StudioDraft): String {
    val (ow, oh) = outputSize(d)
    val s = d.picked ?: return ""
    val src = d.work ?: return ""
    val enl = s.enlarged?.let { """<span class="as-enl">${ArtworkCrop.enlargedLabel(it.factor, it.fromWidth, it.fromHeight)}</span>""" } ?: ""
    val note = if (ArtworkCrop.belowMinimum(d.spec, ow, oh)) """<div class="as-note"><em class="i">ⓘ</em>Smaller than a TMDB ${if (d.spec == ArtworkTarget.POSTER) "poster" else "backdrop"}; fine for Ravilo</div>""" else ""
    val from = if (d.fit) "the whole picture, on its fill" else ArtworkCrop.sizeLine(ow, oh, asDimW(src), asDimH(src)).substringAfter("$ow × $oh ")
    return """<div class="as-size" id="as-size"><span class="px">$ow × $oh</span><span class="from">$from</span>$enl</div>$note"""
}

internal fun cropPanelHtml(d: StudioDraft): String {
    val sb = StringBuilder()
    d.busy?.let { sb.append("""<div class="as-sec"><div class="tiny muted" role="status">${it.esc()}</div></div>""") }
    if (d.work == null) return sb.toString()
    sb.append("""<div class="as-sec"><h4>${if (d.fit) "Fit" else "Crop"}</h4>${sizeHtml(d)}</div>""")
    if (d.fit) {
        sb.append("""<div class="as-sec"><h4>Fill the bands</h4><div class="as-row">${StudioFill.entries.joinToString("") { f -> """<button type="button" class="chip${if (d.fill == f) " on" else ""}" data-fill="${f.key}">${f.label}</button>""" }}</div>""")
        if (d.fill == StudioFill.COLOUR) {
            sb.append("""<div class="as-row"><div class="as-sws">${swatches(d).joinToString("") { c -> """<button type="button" class="as-sw${if (c == d.fillColor) " on" else ""}" data-sw="$c" style="background:${ArtworkSwatches.hex(c)}" aria-label="Colour ${ArtworkSwatches.hex(c)}"></button>""" }}<span class="cap">From the picture under the crop, then white and black</span></div></div>""")
        }
        sb.append("</div>")
    }
    val (ow, oh) = outputSize(d)
    val factors = ArtworkCrop.enlargeFactors(d.spec, ow, oh)
    if (factors.isNotEmpty() || d.previous.isNotEmpty()) {
        sb.append("""<div class="as-sec"><h4>Enlarge</h4><div class="as-row">""")
        factors.forEach { f -> sb.append("""<button type="button" class="btn sm" data-enlarge="$f"${if (d.busy != null) " disabled" else ""}>Enlarge ×${if (f % 1.0 == 0.0) f.toInt().toString() else f.toString()}</button>""") }
        if (d.previous.isNotEmpty()) sb.append("""<button type="button" class="btn sm ghost" data-as="unenlarge">Undo enlarge</button>""")
        sb.append("""</div><div class="tiny muted" style="margin-top:6px">The one place a picture is made bigger. It is always labelled.</div></div>""")
    }
    sb.append("""<div class="as-sec"><h4>Erase</h4><div class="tiny muted">${if (d.eraseMode) "Draw a box over the text or logo to remove. Filled from its edges." else "${d.erases.size} erased. Press Erase, then draw a box over text or a logo baked into the picture."}</div></div>""")
    return sb.toString()
}

// The stage ───────────────────────────────────────────────────────────────────────────────────────────────────────────────────────

/** Draws the stage: the picture, and for Crop the dimmed outside, the box and its handles. */
internal fun paintStage(d: StudioDraft) {
    val stage = document.getElementById("as-stage") as? HTMLElement ?: return
    if (d.step == 2 && (d.work != null || d.textOnly)) { paintTextStage(d, stage); return }   // the Text step draws its own stage (ArtworkStudioText.kt)
    if (d.step == 0 || d.work == null) return
    val fitted = if (d.fit) renderOutput(d, d.comparing) else null
    val shown = fitted ?: (if (d.comparing) d.base else d.work) ?: return
    val cw = asDimW(shown); val ch = asDimH(shown)
    val r = asRect(stage.unsafeCast<JsAny>()).split(",").map { it.toDouble() }
    val k = min(max(60.0, r[2] - 36.0) / cw, max(60.0, r[3] - 36.0) / ch)
    val vw = (cw * k).roundToInt(); val vh = (ch * k).roundToInt()
    val crop = if (d.step == 1 && !d.fit && !d.eraseMode) {
        val b = d.box!!; val sw = asDimW(d.work!!).toDouble(); val sh = asDimH(d.work!!).toDouble()
        """<div class="as-crop" id="as-crop" tabindex="0" role="slider" aria-label="Crop box. Arrow keys move it, Shift moves it further." style="left:${b.x / sw * 100}%;top:${b.y / sh * 100}%;width:${b.w / sw * 100}%;height:${b.h / sh * 100}%"><span class="third" style="left:33.33%;top:0;bottom:0;width:1px"></span><span class="third" style="left:66.66%;top:0;bottom:0;width:1px"></span><span class="third" style="top:33.33%;left:0;right:0;height:1px"></span><span class="third" style="top:66.66%;left:0;right:0;height:1px"></span><span class="as-hdl tl" data-h="tl"></span><span class="as-hdl tr" data-h="tr"></span><span class="as-hdl bl" data-h="bl"></span><span class="as-hdl br" data-h="br"></span>${guidesHtml(d)}</div>"""
    } else ""
    stage.innerHTML = """<div class="as-cv" id="as-cv" style="width:${vw}px;height:${vh}px"><canvas id="as-canvas" width="$cw" height="$ch" style="width:100%;height:100%;display:block"></canvas>$crop${if (d.step == 1 && d.fit && !d.eraseMode) guidesHtml(d) else ""}</div>"""
    document.getElementById("as-canvas")?.let { asDraw(it.unsafeCast<JsAny>(), shown, 0.0, 0.0, cw.toDouble(), ch.toDouble(), 0.0, 0.0, cw.toDouble(), ch.toDouble()) }
    if (d.step == 1) wireStage(d)
}

private fun wireStage(d: StudioDraft) {
    val cvEl = document.getElementById("as-cv") ?: return
    val work = d.work ?: return
    val sw = asDimW(work); val sh = asDimH(work)
    fun rect() = asRect(cvEl.unsafeCast<JsAny>()).split(",").map { it.toDouble() }
    if (d.eraseMode) { wireEraseDrawing(d, cvEl as HTMLElement, sw, sh, ::rect); return }
    if (d.fit) return
    val cropEl = document.getElementById("as-crop") as? HTMLElement ?: return
    fun paintBox() {
        val b = d.box ?: return
        cropEl.style.left = "${b.x / sw * 100}%"; cropEl.style.top = "${b.y / sh * 100}%"
        cropEl.style.width = "${b.w / sw * 100}%"; cropEl.style.height = "${b.h / sh * 100}%"
        val (ow, oh) = ArtworkCrop.outputSize(b, sw, sh)
        document.querySelector("#as-size .px")?.textContent = "$ow × $oh"
        paintPreview(d)
    }
    var start = d.box!!; var lx = 0.0; var ly = 0.0
    asPointer(cropEl.unsafeCast<JsAny>()) { kind, x, y, scale ->
        val k = sw / rect()[2]   // source pixels per CSS pixel
        when (kind) {
            "down" -> { start = d.box!!; lx = x; ly = y }
            "move" -> { d.box = ArtworkCrop.move(start, (x - lx) * k, (y - ly) * k, sw, sh); paintBox() }
            "pinchstart" -> start = d.box!!
            "pinch" -> {
                // Pinch resizes about the box's centre, and the box stays inside the picture.
                val c = ArtworkCrop.resize(start, start.w * scale, anchorRight = false, anchorBottom = false, srcW = sw, srcH = sh)
                d.box = ArtworkCrop.move(c, start.x + start.w / 2 - c.w / 2 - c.x, start.y + start.h / 2 - c.h / 2 - c.y, sw, sh); paintBox()
            }
            "up" -> { d.dirty = true; studioRender() }
        }
    }
    for (corner in listOf("tl", "tr", "bl", "br")) {
        val h = document.querySelector("#as-crop .as-hdl.$corner") ?: continue
        var s0 = d.box!!; var x0 = 0.0
        val left = corner.endsWith("l"); val top = corner.startsWith("t")
        asPointer(h.unsafeCast<JsAny>()) { kind, x, _, _ ->
            when (kind) {
                "down" -> { s0 = d.box!!; x0 = x }
                "move" -> {
                    val dx = (x - x0) * (sw / rect()[2])
                    d.box = ArtworkCrop.resize(s0, s0.w + (if (left) -dx else dx), anchorRight = left, anchorBottom = top,srcW = sw, srcH = sh); paintBox()
                }
                "up" -> { d.dirty = true; studioRender() }
            }
        }
    }
    cropEl.addEventListener("keydown") { ev ->
        val key = ev as KeyboardEvent
        val step = (if (key.shiftKey) 0.05 else 0.01) * min(sw, sh)
        val (dx, dy) = when (key.key) {
            "ArrowLeft" -> -step to 0.0; "ArrowRight" -> step to 0.0; "ArrowUp" -> 0.0 to -step; "ArrowDown" -> 0.0 to step
            else -> return@addEventListener
        }
        ev.preventDefault()
        d.box = ArtworkCrop.move(d.box!!, dx, dy, sw, sh); d.dirty = true; paintBox()
    }
}

/** Erase: drag a rectangle on the picture. A box under 8 source pixels either way is a stray click, not an erase. */
private fun wireEraseDrawing(d: StudioDraft, cvEl: HTMLElement, sw: Int, sh: Int, rect: () -> List<Double>) {
    var sx = 0.0; var sy = 0.0
    var ghost: HTMLElement? = null
    asPointer(cvEl.unsafeCast<JsAny>()) { kind, x, y, _ ->
        val rr = rect()
        val nx = ((x - rr[0]) / rr[2]).coerceIn(0.0, 1.0); val ny = ((y - rr[1]) / rr[3]).coerceIn(0.0, 1.0)
        when (kind) {
            "down" -> { sx = nx; sy = ny; ghost = (document.createElement("div") as HTMLElement).also { it.className = "as-erase"; cvEl.appendChild(it) } }
            "move" -> ghost?.let {
                it.style.left = "${min(sx, nx) * 100}%"; it.style.top = "${min(sy, ny) * 100}%"
                it.style.width = "${abs(nx - sx) * 100}%"; it.style.height = "${abs(ny - sy) * 100}%"
            }
            "up" -> {
                ghost?.remove(); ghost = null
                if (abs(nx - sx) * sw >= 8 && abs(ny - sy) * sh >= 8) {
                    d.erases.add(doubleArrayOf(min(sx, nx), min(sy, ny), max(sx, nx), max(sy, ny)))
                    d.dirty = true; d.busy = "Filling…"; studioRender()
                    window.setTimeout({ rebuildWork(d); d.busy = null; studioRender(); null }, 20)
                }
            }
        }
    }
}

// Wiring ──────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────

internal fun wireCrop(d: StudioDraft, host: HTMLElement) {
    if (d.step == 0) return
    val scope = studioScope ?: return
    studioOn(host, "[data-as=crop]") { d.fit = false; studioRender() }
    studioOn(host, "[data-as=fit]") { d.fit = true; d.eraseMode = false; studioRender() }
    studioOn(host, "[data-fill]") { el ->
        d.fill = StudioFill.entries.firstOrNull { it.key == el.getAttribute("data-fill") } ?: StudioFill.BLUR
        if (d.fill == StudioFill.COLOUR && d.fillColor == 0) d.fillColor = swatches(d).firstOrNull() ?: 0
        studioRender()
    }
    studioOn(host, "[data-sw]") { el -> d.fillColor = el.getAttribute("data-sw")?.toIntOrNull() ?: 0; studioRender() }
    studioOn(host, "[data-as=erase]") { d.eraseMode = !d.eraseMode; if (d.eraseMode) d.fit = false; studioRender() }
    studioOn(host, "[data-as=undo]") { if (d.erases.isNotEmpty()) { d.erases.removeAt(d.erases.size - 1); rebuildWork(d); studioRender() } }
    (host.querySelector("[data-as=compare]") as? HTMLElement)?.let { el ->
        val hold = { d.comparing = true; paintStage(d) }
        val release = { if (d.comparing) { d.comparing = false; paintStage(d) } }
        el.addEventListener("pointerdown") { hold() }
        el.addEventListener("pointerup") { release() }
        el.addEventListener("pointerleave") { release() }
        el.addEventListener("keydown") { if (!d.comparing) hold() }
        el.addEventListener("keyup") { release() }
    }
    studioOn(host, "[data-enlarge]") { el ->
        val factor = el.getAttribute("data-enlarge")?.toDoubleOrNull() ?: return@studioOn
        val cur = d.picked ?: return@studioOn
        d.busy = "Enlarging…"; studioRender()
        scope.launch {
            val target = if (d.spec == ArtworkTarget.POSTER) "poster" else "backdrop"
            val one = cutOne("/api/media/${d.itemId}/artwork/snapshots/${cur.token}/enlarge", """{"factor":$factor,"target":"$target"}""")
            val s = one.shots.firstOrNull()
            if (s == null) { d.busy = null; d.saveError = one.error ?: "The picture could not be enlarged."; if (studioDraft === d) studioRender(); return@launch }
            d.previous.add(cur); d.saveError = null; d.dirty = true
            adoptPicture(d, s, keepBox = true)
        }
    }
    studioOn(host, "[data-as=unenlarge]") {
        val back = d.previous.removeLastOrNull() ?: return@studioOn
        adoptPicture(d, back, keepBox = true)
    }
}
