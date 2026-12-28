@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ui

import dev.jellystructure.media.ArtworkText
import dev.jellystructure.media.CollectionLogoCanvas
import dev.jellystructure.shared.tv.ChannelButtonSpec
import kotlin.js.JsAny
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * DEB-10850 (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-15) — *Make logo* in the collection editor: the studio's Text step on a transparent canvas
 * of the tile's padded size at three times, over the collection's brand fill, the tile's 8 % sheen and its 6 % name watermark. The backdrop is CSS under the
 * canvas, so it is preview only and never in the PNG. *Save* does not post to an item: [onSave] gets the PNG as a data URL and runs the editor's own upload.
 */
internal class CollLogoSpec(
    val w: Int,                 // the canvas, in pixels: the padded tile × 3
    val h: Int,
    val brand: String,          // the brand fill as the field holds it (a colour or a linear-gradient)
    val name: String,
    /** Uploads [png] through the editor's existing upload; [done] is called with null on success, else the sentence the line shows. */
    val onSave: (png: String, done: (String?) -> Unit) -> Unit,
)

private const val COLLECTION_LOGO_SCALE = CollectionLogoCanvas.SCALE

/** The stage's backdrop as inline CSS, from the tile's constants: the brand fill, a white sheen from the top-start, the name's first letters as the watermark. */
internal fun collBackdropHtml(c: CollLogoSpec, viewW: Int): String {
    val k = viewW.toDouble() / (ChannelButtonSpec.WIDTH_DP * COLLECTION_LOGO_SCALE)
    val sheen = "linear-gradient(135deg,rgba(255,255,255,${ChannelButtonSpec.SHEEN_ALPHA}),rgba(255,255,255,0) 60%)"
    val mark = c.name.take(ChannelButtonSpec.WATERMARK_TAKE_CHARS).uppercase().esc()
    val size = (ChannelButtonSpec.WATERMARK_SIZE_SP * COLLECTION_LOGO_SCALE * k).roundToInt()
    return """<i aria-hidden="true" style="position:absolute;inset:0;pointer-events:none;background:${sheen.esc()},${c.brand.esc()}"></i>""" +
        """<i aria-hidden="true" style="position:absolute;left:${(ChannelButtonSpec.WATERMARK_PAD_START_DP * COLLECTION_LOGO_SCALE * k).roundToInt()}px;bottom:${(ChannelButtonSpec.WATERMARK_PAD_BOT_DP * COLLECTION_LOGO_SCALE * k).roundToInt()}px;font:700 ${size}px 'Space Grotesk',sans-serif;font-style:normal;line-height:1;color:rgba(255,255,255,${ChannelButtonSpec.WATERMARK_ALPHA});pointer-events:none;white-space:nowrap">$mark</i>"""
}

/** The layers alone, trimmed to their bounds plus 4 % (FR-8.2) at the canvas's own scale, so the file is never larger than the padded tile × 3. Null with no text. */
private fun renderCollLogo(d: StudioDraft): JsAny? {
    val base = textBase(d) ?: return null
    val cw = asDimW(base).toDouble(); val ch = asDimH(base).toDouble()
    val lays = d.layers.map { layoutOf(it, cw, ch) }
    val box = ArtworkText.bounds(lays.filter { it.lines.isNotEmpty() }, 0.04) ?: return null
    val out = asCanvas(max(1, box.w.roundToInt()), max(1, box.h.roundToInt()))
    d.layers.forEachIndexed { i, l -> paintLayer(out, l, lays[i], -box.x, -box.y, 1.0) }
    return out
}

private fun asPngDataUrl(cv: JsAny): String = js("cv.toDataURL('image/png')")

/** *Save logo* for a collection: nothing is shown as saved until the editor's upload answered (FR-7); on a refusal the draft is kept and the line says why. */
internal fun saveCollectionLogo(d: StudioDraft, c: CollLogoSpec) {
    if (d.saving) return
    val out = renderCollLogo(d) ?: run { d.saveError = "Add some text first: there is nothing to save."; studioRender(); return }
    d.saving = true; d.saveError = null; studioRender()
    c.onSave(asPngDataUrl(out)) { error ->
        if (error == null) { closeStudio(confirm = false); d.onSaved() }
        else { d.saving = false; d.saveError = "The logo did not save: ${dev.jellystructure.media.refusalSentence(error)} Your draft is kept."; if (studioDraft === d) studioRender() }
    }
}
