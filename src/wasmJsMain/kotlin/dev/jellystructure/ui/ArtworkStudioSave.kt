@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ui

import dev.jellystructure.media.ArtworkSwatches
import dev.jellystructure.media.TextLayer
import kotlinx.serialization.builtins.ListSerializer

/**
 * DEB-10847 — *Save* (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-5): the browser draws the result at the crop's output size, encodes a JPEG
 * (quality 0.92; a PNG for a logo) and posts it to `POST /api/media/{id}/artwork/studio` with the recipe. DEB-10848: the layers are drawn on it, and the
 * text as the logo (FR-8) is a second request after the picture's has answered 200. FR-7: nothing is shown as saved until the server answered 200; on
 * any other answer the draft is kept and the line says what the server said.
 */

internal fun jsonString(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

/** The recipe (FR-14): the source token the server copies, and what the admin set, as JSON the server stores as given. */
internal fun recipeJson(d: StudioDraft): String {
    val layers = studioJsonFull.encodeToString(ListSerializer(TextLayer.serializer()), d.layers)
    val s = d.picked ?: return """{"v":1,"layers":$layers}"""
    return buildString {
        append("""{"v":1,"source":{"token":${jsonString(s.token)},"kind":${jsonString(s.source)}""")
        s.at?.let { append(""","at":$it""") }
        s.episode?.let { append(""","episode":${jsonString(it)}""") }
        append("""},"mode":"${if (d.fit) "fit" else "crop"}","fill":"${d.fill.key}","fillColor":"${ArtworkSwatches.hex(d.fillColor)}"""")
        d.box?.let { append(""","crop":{"x":${it.x},"y":${it.y},"w":${it.w},"h":${it.h}}""") }
        s.enlarged?.let { append(""","enlarged":{"factor":${it.factor},"fromWidth":${it.fromWidth},"fromHeight":${it.fromHeight}}""") }
        append(""","erases":[${d.erases.joinToString(",") { e -> e.joinToString(",", "[", "]") }}],"layers":$layers}""")
    }
}

private fun failed(d: StudioDraft, what: String, status: Int, picture: Boolean) {
    d.saving = false
    val said = if (status == 0) "nothing" else status.toString()
    d.saveError = if (picture) "The $what did not save. The server answered $said. Your draft is kept."
        else "The ${targetName(d).lowercase()} was saved. The logo did not save: the server answered $said."
    if (studioDraft === d) studioRender()
}

/** Everything is closed and redrawn only after a 200, never before (FR-7). */
private fun finish(d: StudioDraft, logoToo: Boolean) {
    val done = d.onSaved
    d.pictureSaved = false
    closeStudio(confirm = false)
    showDetailMsg(if (logoToo) "${targetName(d)} saved. The text was saved as the logo." else "${targetName(d)} saved.", true)
    done()
}

/** The second request (FR-5.5, FR-8): the text alone, as a transparent PNG, to the item's logo. The picture is already saved when this runs. */
private fun saveLogo(d: StudioDraft) {
    val out = renderLogo(d)
    if (out == null) { finish(d, logoToo = false); return }
    asToBlob(out, "image/png", 1.0) { blob ->
        if (blob == null) { failed(d, "logo", 0, picture = false); return@asToBlob }
        asUpload("/api/media/${d.itemId}/artwork/studio", "clearlogo", blob, "logo.png", recipeJson(d)) { status, _ ->
            if (status == 200) finish(d, logoToo = true) else failed(d, "logo", status, picture = false)
        }
    }
}

internal fun saveDraft(d: StudioDraft) {
    d.coll?.let { saveCollectionLogo(d, it); return }
    if (d.saving) return
    if (d.pictureSaved) { d.saving = true; d.saveError = null; studioRender(); saveLogo(d); return }
    // FR-8.3: the Logo target saves the way the text-as-logo does, trimmed to the layers plus 4 % at 800 px or more, never the whole canvas.
    val out = (if (d.textOnly) renderLogo(d) else renderWithText(d)) ?: return
    val logoToo = logoTickShown(d) && alsoLogo(d)
    d.saving = true; d.saveError = null; studioRender()
    val png = d.textOnly
    asToBlob(out, if (png) "image/png" else "image/jpeg", 0.92) { blob ->
        if (blob == null) { d.saving = false; d.saveError = "The picture could not be drawn."; if (studioDraft === d) studioRender(); return@asToBlob }
        asUpload("/api/media/${d.itemId}/artwork/studio", d.target, blob, if (png) "logo.png" else "artwork.jpg", recipeJson(d)) { status, _ ->
            if (status != 200) { failed(d, targetName(d).lowercase(), status, picture = true); return@asUpload }
            // Only now is anything shown as saved. The tab is redrawn from the server's own answer by onSaved.
            if (logoToo) { d.pictureSaved = true; saveLogo(d) } else finish(d, logoToo = false)
        }
    }
}
