@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ui

import dev.jellystructure.media.ArtworkSwatches

/**
 * DEB-10847 — *Save* (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-5): the browser draws the result at the crop's output size, encodes a JPEG
 * (quality 0.92) and posts it to `POST /api/media/{id}/artwork/studio` with the recipe. FR-7: nothing is shown as saved until the server answered 200; on
 * any other answer the draft is kept and the line says what the server said.
 */

private fun jsonString(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

/** The recipe (FR-14): the source token the server copies, and what the admin set, as JSON the server stores as given. `layers` is empty until the Text step. */
internal fun recipeJson(d: StudioDraft): String {
    val s = d.picked ?: return "{}"
    return buildString {
        append("""{"v":1,"source":{"token":${jsonString(s.token)},"kind":${jsonString(s.source)}""")
        s.at?.let { append(""","at":$it""") }
        s.episode?.let { append(""","episode":${jsonString(it)}""") }
        append("""},"mode":"${if (d.fit) "fit" else "crop"}","fill":"${d.fill.key}","fillColor":"${ArtworkSwatches.hex(d.fillColor)}"""")
        d.box?.let { append(""","crop":{"x":${it.x},"y":${it.y},"w":${it.w},"h":${it.h}}""") }
        s.enlarged?.let { append(""","enlarged":{"factor":${it.factor},"fromWidth":${it.fromWidth},"fromHeight":${it.fromHeight}}""") }
        append(""","erases":[${d.erases.joinToString(",") { e -> e.joinToString(",", "[", "]") }}],"layers":[]}""")
    }
}

internal fun saveDraft(d: StudioDraft) {
    if (d.saving) return
    val out = renderOutput(d) ?: return
    d.saving = true; d.saveError = null; studioRender()
    asToBlob(out, "image/jpeg", 0.92) { blob ->
        if (blob == null) { d.saving = false; d.saveError = "The picture could not be drawn."; if (studioDraft === d) studioRender(); return@asToBlob }
        asUpload("/api/media/${d.itemId}/artwork/studio", d.target, blob, "artwork.jpg", recipeJson(d)) { status, _ ->
            d.saving = false
            if (status == 200) {
                // Only now, after the 200, is anything shown as saved: the tab is redrawn from the server's own answer.
                val done = d.onSaved
                closeStudio(confirm = false)
                done()
            } else {
                d.saveError = "The ${targetName(d).lowercase()} did not save. The server answered ${if (status == 0) "nothing" else status.toString()}. Your draft is kept."
                if (studioDraft === d) studioRender()
            }
        }
    }
}
