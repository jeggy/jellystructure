@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ui

import dev.jellystructure.media.ArtworkGuides
import dev.jellystructure.media.GuideShape
import dev.jellystructure.media.GuideWarn
import kotlin.js.JsAny
import kotlinx.browser.document
import org.w3c.dom.HTMLElement

/**
 * DEB-10849 — Ravilo's slots drawn over the draft (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-9): the *Guides* toggle on Crop and Text,
 * the warning on a layer that crosses a darkened, cropped or badge area, and the preview of the draft in its real slots (a tile; the TV hero, the phone
 * hero and the landscape tile). The numbers are all in `ArtworkGuides` (commonMain), which cites the Ravilo file each comes from.
 *
 * FR-7: the draft is input the admin is making. The preview is that draft, drawn small; nothing in it is saved or server state.
 */

private fun zonesOf(d: StudioDraft) = ArtworkGuides.zones(d.target)

/** Whether this target has a slot to draw (a *Logo* has none), so whether *Guides* is offered. */
internal fun hasGuides(d: StudioDraft): Boolean = zonesOf(d).isNotEmpty()

internal fun guidesToolHtml(d: StudioDraft): String =
    if (!hasGuides(d)) "" else """<button type="button" class="as-tool${if (d.guides) " on" else ""}" data-as="guides" aria-pressed="${d.guides}"><span class="sw"></span>Guides</button>"""

private fun pctOf(v: Double) = "${(v * 1000).toInt() / 10.0}%"

/** The guides' outlines as children of the picture's box, positioned as shares of it; empty when *Guides* is off. */
internal fun guidesHtml(d: StudioDraft): String {
    if (!d.guides) return ""
    val ratio = d.spec.ratio
    return zonesOf(d).joinToString("") { z ->
        val round = z.shape == GuideShape.ROUND
        val corner = if (round) "border-radius:${pctOf(z.radius)} / ${pctOf(z.radius * ratio)};" else ""
        val place = when (z.id) { "tv-foot", "floor" -> " b"; "phone-r" -> " r"; else -> "" }
        """<div class="as-guide${if (z.fill) " fill" else ""}${if (round) " round" else ""}" data-guide="${z.id}" style="left:${pctOf(z.x)};top:${pctOf(z.y)};width:${pctOf(z.w)};height:${pctOf(z.h)};$corner"><span class="gl$place">${z.label.esc()}</span></div>"""
    }
}

/** What a layer's box crosses (FR-9.3), as fractions of the picture; null when *Guides* is off. */
internal fun guideWarn(d: StudioDraft, i: Int, cw: Double, ch: Double): GuideWarn? {
    if (!d.guides) return null
    val lay = d.layouts.getOrNull(i) ?: return null
    if (lay.lines.isEmpty()) return null
    return ArtworkGuides.warningFor(zonesOf(d), lay.left / cw, lay.top / ch, lay.width / cw, lay.height / ch)
}

// The preview ─────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────

private const val BG = "10,12,19"   // Colors.kt background 0xFF0A0C13: the page colour Ravilo's scrims are made of
private const val K_TILE = 0.8
private const val K_TV = 0.29
private const val K_PHONE = 0.3
private const val K_LAND = 0.5
private fun px(v: Double) = "${(v * 10).toInt() / 10.0}px"

private fun heroLabel(s: String) = """<span class="lab">$s</span>"""

/** One slot: a labelled canvas, its scrims, and its own frame. */
private fun slot(label: String, id: String, w: Double, h: Double, frame: String, overlay: String = ""): String =
    """<div class="as-pv">${heroLabel(label)}<div class="$frame" style="width:${px(w)};height:${px(h)}"><canvas id="$id" width="${w.toInt() * 2}" height="${h.toInt() * 2}" style="width:100%;height:100%;display:block"></canvas>$overlay</div></div>"""

private fun scrim(css: String) = """<i style="position:absolute;inset:0;pointer-events:none;background:$css"></i>"""

/** FR-9.4: the draft in its slots. A poster is a tile; a backdrop is the TV hero, the phone hero and the landscape tile; a logo sits over the item's backdrop as the TV hero. */
internal fun previewSlotsHtml(d: StudioDraft, big: Boolean): String {
    val m = if (big) 1.35 else 1.0
    if (d.coll != null) return ""   // a collection logo is previewed on the stage itself, over the tile's own fill
    if (d.textOnly) return slot("On the TV", "pv-tv", ArtworkGuides.TV_W_DP * K_TV * m, ArtworkGuides.TV_HERO_H_DP * K_TV * m, "as-pv-tv", tvScrims())
    if (d.spec == dev.jellystructure.media.ArtworkTarget.POSTER)
        return slot("A tile", "pv-tile", ArtworkGuides.POSTER_W_DP * K_TILE * m, ArtworkGuides.POSTER_H_DP * K_TILE * m, "as-pv-tile focus")
    return slot("TV hero", "pv-tv", ArtworkGuides.TV_W_DP * K_TV * m, ArtworkGuides.TV_HERO_H_DP * K_TV * m, "as-pv-tv", tvScrims()) +
        slot("Phone hero", "pv-phone", ArtworkGuides.PHONE_W_DP * K_PHONE * m, ArtworkGuides.PHONE_HERO_H_DP * K_PHONE * m, "as-pv-phone",
            scrim("linear-gradient(180deg,rgba($BG,0) 0%,rgba($BG,.55) 45%,rgb($BG) 100%)")) +
        slot("Landscape tile", "pv-land", ArtworkGuides.LANDSCAPE_W_DP * K_LAND * m, ArtworkGuides.LANDSCAPE_H_DP * K_LAND * m, "as-pv-tile")
}

/** `HeroScrims.kt`: the detail tint across the hero, and the floor under it. */
private fun tvScrims() =
    scrim("linear-gradient(90deg,rgba($BG,.88) 0%,rgba($BG,.74) 35%,rgba($BG,.30) 62%,rgba($BG,0) 100%)") +
        scrim("linear-gradient(180deg,rgba($BG,0) 0%,rgba($BG,.55) 45%,rgb($BG) 100%)")

internal fun previewStripHtml(d: StudioDraft): String =
    if (d.coll != null || d.step == 0 || (!d.textOnly && d.picked == null)) "<div></div>"
    else """<div class="as-preview" aria-label="Preview"><span class="cap">Preview</span><div class="as-pv-row">${previewSlotsHtml(d, big = false)}</div></div>"""

/** The phone's *Preview* sheet (FR-6.2): the same slots, opened from the top bar. */
internal fun previewSheetHtml(d: StudioDraft): String =
    if (!d.previewOpen) "" else """<div class="as-scrim" data-pv="close" style="display:block"></div><div class="as-sheet" role="dialog" aria-label="Preview" style="z-index:7;height:auto;padding-bottom:20px"><div class="as-grab"></div><div class="row" style="display:flex;align-items:center;margin-bottom:12px"><b>Preview</b><span class="spacer" style="flex:1"></span><button type="button" class="btn btn-ico ghost" data-pv="close" aria-label="Close the preview">✕</button></div><div class="as-pv-row" style="flex-wrap:wrap;justify-content:center">${previewSlotsHtml(d, big = false)}</div><div class="as-note" style="margin-top:10px">The draft, drawn where Ravilo draws it.</div></div>"""

internal fun previewButtonHtml(d: StudioDraft): String =
    if (d.coll != null || d.step == 0 || (!d.textOnly && d.picked == null)) "" else """<button type="button" class="btn sm" data-pv="open">Preview</button>"""

internal fun wirePreview(d: StudioDraft, host: HTMLElement) {
    studioOn(host, "[data-as=guides]") { d.guides = !d.guides; studioRender() }
    studioOn(host, "[data-pv=open]") { d.previewOpen = true; studioRender() }
    studioOn(host, "[data-pv=close]") { d.previewOpen = false; studioRender() }
}

private class PvSource(val img: JsAny, val sx: Double, val sy: Double, val sw: Double, val sh: Double)

/** The draft as pixels, without laying anything out again: the stage's own canvas on Text, the crop's rectangle of the work picture on Crop. */
private fun previewSource(d: StudioDraft): PvSource? {
    if (d.textOnly) return null
    if (d.step == 2) {
        val cv = document.getElementById("as-canvas")?.unsafeCast<JsAny>() ?: return null
        return PvSource(cv, 0.0, 0.0, asDimW(cv).toDouble(), asDimH(cv).toDouble())
    }
    val work = d.work ?: return null
    if (d.fit) { val out = renderOutput(d) ?: return null; return PvSource(out, 0.0, 0.0, asDimW(out).toDouble(), asDimH(out).toDouble()) }
    val b = d.box ?: return null
    return PvSource(work, b.x, b.y, b.w, b.h)
}

private fun canvasOf(id: String): JsAny? = document.getElementById(id)?.unsafeCast<JsAny>()

/** `drawImage` of a rectangle of [s] over the whole of [c] shifted down by [dy] canvas pixels. */
private fun drawCover(c: JsAny, s: PvSource, dy: Double = 0.0, fullH: Double = asDimH(c).toDouble()) =
    asDraw(c, s.img, s.sx, s.sy, s.sw, s.sh, 0.0, dy, asDimW(c).toDouble(), fullH)

internal fun asTitleText(c: JsAny, text: String, x: Double, bottom: Double, px: Double): Unit =
    js("""{ const g = c.getContext('2d'); g.font = '700 ' + px + 'px "Space Grotesk", sans-serif'; g.fillStyle = '#fff'; g.textBaseline = 'alphabetic';
        g.shadowColor = 'rgba(0,0,0,.6)'; g.shadowBlur = px * 0.2; g.fillText(text, x, bottom); }""")

/** Draws [logo] (or the title as Ravilo's own fallback, `TitleLogoOrText`) in the TV hero's logo box. */
private fun drawLogo(d: StudioDraft, c: JsAny, logo: JsAny?, dy: Double, title: String) {
    val W = asDimW(c).toDouble(); val H = W * 9.0 / 16.0
    val box = ArtworkGuides.tvLogo
    val bx = box.x * W; val bw = box.w * W; val bh = box.h * H; val by = box.y * H + dy
    if (logo == null) { asTitleText(c, title, bx, by + bh * 0.78, bh * 0.5); return }
    val lw = asDimW(logo).toDouble(); val lh = asDimH(logo).toDouble()
    if (lw <= 0 || lh <= 0) return
    val k = minOf(bw / lw, bh / lh)
    asDraw(c, logo, 0.0, 0.0, lw, lh, bx, by + bh - lh * k, lw * k, lh * k)
}

/** The logo the TV hero would draw: the draft's text when it is to be saved as the logo, else the item's own, else null (Ravilo draws the title). */
private fun heroLogo(d: StudioDraft): JsAny? =
    if (d.textOnly || (logoTickShown(d) && alsoLogo(d))) renderLogo(d) else d.pvLogo

/** Redraws every preview canvas from the draft; called on each change in it, and cheap: a few small `drawImage` calls. */
internal fun paintPreview(d: StudioDraft) {
    if (studioDraft !== d) return
    val tv = canvasOf("pv-tv")
    if (d.textOnly) {
        // A logo over the item's backdrop as the TV hero (FR-9.4).
        if (tv == null) return
        asClear(tv)
        val bd = d.pvBackdrop
        val W = asDimW(tv).toDouble(); val H = W * 9.0 / 16.0
        val dy = -ArtworkGuides.tvHeroTop * H
        if (bd != null) asDraw(tv, bd, 0.0, 0.0, asDimW(bd).toDouble(), asDimH(bd).toDouble(), 0.0, dy, W, H)
        drawLogo(d, tv, heroLogo(d), dy, d.title)
        return
    }
    val src = previewSource(d) ?: return
    canvasOf("pv-tile")?.let { asClear(it); drawCover(it, src) }
    canvasOf("pv-land")?.let { asClear(it); drawCover(it, src) }
    if (tv != null) {
        asClear(tv)
        val W = asDimW(tv).toDouble(); val H = W * 9.0 / 16.0
        val dy = -ArtworkGuides.tvHeroTop * H
        drawCover(tv, src, dy, H)
        drawLogo(d, tv, heroLogo(d), dy, d.title)
    }
    canvasOf("pv-phone")?.let { c ->
        asClear(c)
        val pw = ArtworkGuides.phoneVisibleW
        val s = PvSource(src.img, src.sx + (1 - pw) / 2 * src.sw, src.sy, pw * src.sw, src.sh)
        drawCover(c, s)
        // The phone's logo: PhoneMoviePage `height(64.dp).widthIn(max = 300.dp)` at a 20 dp margin, 6 dp above the hero's foot.
        val W = asDimW(c).toDouble(); val k = W / ArtworkGuides.PHONE_W_DP
        val lh = ArtworkGuides.PHONE_LOGO_H_DP * k; val lw = ArtworkGuides.PHONE_LOGO_W_DP * k
        val x = ArtworkGuides.PHONE_HPAD_DP * k; val foot = asDimH(c).toDouble() - 6.0 * k
        val logo = heroLogo(d)
        if (logo == null) asTitleText(c, d.title, x, foot - lh * 0.22, lh * 0.5)
        else {
            val lw0 = asDimW(logo).toDouble(); val lh0 = asDimH(logo).toDouble()
            if (lw0 > 0 && lh0 > 0) { val z = minOf(lw / lw0, lh / lh0); asDraw(c, logo, 0.0, 0.0, lw0, lh0, x, foot - lh0 * z, lw0 * z, lh0 * z) }
        }
    }
}

/** Loads, once, the item's own logo and (for a *Logo*) its backdrop for the preview; redraws when they arrive. */
internal fun loadPreviewPictures(d: StudioDraft) {
    if (d.pvRequested) return
    d.pvRequested = true
    if (d.coll != null) return
    if (d.hasLogo && !d.textOnly) asLoadImg("/api/tv/image/${d.itemId}/logo?w=400") { img -> if (img != null) { d.pvLogo = img; paintPreview(d) } }
    if (d.textOnly) asLoadImg("/api/tv/image/${d.itemId}/backdrop?w=960") { img -> if (img != null) { d.pvBackdrop = img; paintPreview(d) } }
}
