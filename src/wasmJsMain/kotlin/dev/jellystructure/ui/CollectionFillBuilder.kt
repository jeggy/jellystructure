@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ui

import dev.jellystructure.media.ArtworkSwatches
import dev.jellystructure.media.CollectionFill
import kotlin.js.JsAny
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement

/**
 * DEB-10850 (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-15.4) — the fill builder under the collection editor's brand-fill field: two or three
 * stops and an angle, swatches from the logo's colours. It writes the field's own `linear-gradient(…)` string through [apply] and nothing else; typing in the
 * field still works, and the builder reads the field again each time it opens. The string it writes is `CollectionFill.css()`, tested in commonMain.
 */
internal fun wireFillBuilder(container: Element, toggle: HTMLElement?, host: HTMLElement?, field: HTMLInputElement?, logoUrl: () -> String, apply: (String) -> Unit) {
    if (toggle == null || host == null || field == null) return
    var fill = CollectionFill.default
    var logoColors: List<Int> = emptyList()
    var open = false

    fun cssOf() = fill.css()
    fun bar() = fill.copy(angle = 90).css()

    fun sync() {
        host.querySelector("[data-fb-bar]")?.setAttribute("style", "height:22px;border-radius:6px;background:${bar()}")
        host.querySelector("[data-fb-out]")?.textContent = cssOf()
        host.querySelector("[data-fb-dial]")?.setAttribute("style", "transform:rotate(${fill.angle + 180}deg)")
        host.querySelector("[data-fb-angle-label]")?.textContent = "${fill.angle}°"
        apply(cssOf())
    }

    lateinit var draw: () -> Unit
    draw = {
        val stops = fill.stops.mapIndexed { i, s ->
            """<div class="fb-stop"><span class="tiny muted" style="width:44px">Stop ${i + 1}</span><input type="color" data-fb-color="$i" value="${s.color}" aria-label="Colour of stop ${i + 1}" style="width:36px;height:36px;padding:2px;border:1px solid var(--line);border-radius:8px;background:transparent;cursor:pointer"><input type="number" class="input mono" data-fb-pos="$i" min="0" max="100" value="${s.pos}" aria-label="Position of stop ${i + 1}, per cent" style="width:78px"></div>"""
        }.joinToString("")
        val third = if (fill.stops.size < 3) """<div><button type="button" class="btn sm" data-fb-third="add">+ Third stop</button></div>""" else """<div><button type="button" class="btn sm ghost" data-fb-third="remove">Remove third stop</button></div>"""
        val sw = if (logoColors.isEmpty()) "" else """<div class="as-sws">${logoColors.joinToString("") { c -> val h = ArtworkSwatches.hex(c); """<button type="button" class="as-sw" data-fb-swatch="$h" style="background:$h" aria-label="Use $h for the focused stop"></button>""" }}<span class="cap">From the logo's colours</span></div>"""
        host.innerHTML = """<div class="fb" style="margin-top:10px;display:grid;gap:10px">
          <div class="row" style="gap:10px;display:flex;align-items:center"><b style="font-size:.86rem">Fill builder</b><span class="spacer" style="flex:1"></span><button type="button" class="btn sm ghost" data-fb-close>Close</button></div>
          <div data-fb-bar style="height:22px;border-radius:6px;background:${bar()}"></div>
          <div class="fb-stops">$stops$third</div>
          <div class="row" style="gap:12px;display:flex;align-items:center"><span class="tiny muted" style="width:44px">Angle</span><span class="fb-dial"><i data-fb-dial style="transform:rotate(${fill.angle + 180}deg)"></i></span><input type="range" data-fb-angle min="0" max="359" value="${fill.angle}" aria-label="Angle" style="flex:1"><span class="tiny mono" data-fb-angle-label>${fill.angle}°</span></div>
          $sw
          <div class="fb-out" data-fb-out>${cssOf().esc()}</div>
        </div>"""
    }

    var focused = 0
    host.addEventListener("input") { e ->
        val t = e.target as? HTMLInputElement ?: return@addEventListener
        t.getAttribute("data-fb-color")?.toIntOrNull()?.let { i -> focused = i; fill = fill.withStop(i, color = t.value.lowercase()); sync(); return@addEventListener }
        t.getAttribute("data-fb-pos")?.toIntOrNull()?.let { i -> fill = fill.withStop(i, pos = t.value.toIntOrNull() ?: return@addEventListener); sync(); return@addEventListener }
        if (t.hasAttribute("data-fb-angle")) { fill = fill.withAngle(t.value.toIntOrNull() ?: return@addEventListener); sync() }
    }
    host.addEventListener("focusin") { e -> (e.target as? HTMLElement)?.getAttribute("data-fb-color")?.toIntOrNull()?.let { focused = it } }
    host.addEventListener("click") { e ->
        val t = (e.target as? HTMLElement) ?: return@addEventListener
        if (t.closest("[data-fb-close]") != null) { open = false; host.style.display = "none"; toggle.setAttribute("aria-expanded", "false"); return@addEventListener }
        t.closest("[data-fb-third]")?.getAttribute("data-fb-third")?.let { fill = if (it == "add") fill.withThird() else fill.withoutThird(); draw(); sync(); return@addEventListener }
        t.closest("[data-fb-swatch]")?.getAttribute("data-fb-swatch")?.let { fill = fill.withStop(focused.coerceAtMost(fill.stops.size - 1), color = it); draw(); sync() }
    }

    toggle.addEventListener("click") { _ ->
        open = !open
        toggle.setAttribute("aria-expanded", "$open")
        if (!open) { host.style.display = "none"; return@addEventListener }
        fill = CollectionFill.parse(field.value) ?: CollectionFill.default
        host.style.display = "block"
        draw()
        val url = logoUrl()
        if (url.isNotBlank()) asLoadImg(url) { img -> if (img != null) { logoColors = logoSwatches(img); if (open) draw() } }
    }
}

/** Up to six colours of the logo's opaque pixels, for the builder's swatches; empty when it has none. */
private fun logoSwatches(img: JsAny): List<Int> {
    val data = asSwatchPixels(img, 0.0, 0.0, asDimW(img).toDouble(), asDimH(img).toDouble())
    val px = (0 until 64 * 64).filter { asByte(data, it * 4 + 3) >= 128 }.map { (asByte(data, it * 4) shl 16) or (asByte(data, it * 4 + 1) shl 8) or asByte(data, it * 4 + 2) }
    return if (px.isEmpty()) emptyList() else ArtworkSwatches.medianCut(px.toIntArray(), 6)
}
