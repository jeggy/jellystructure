@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ui

import dev.jellystructure.api.httpClient
import dev.jellystructure.media.ArtworkCrop
import dev.jellystructure.media.CropBox
import dev.jellystructure.media.TextLayer
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * DEB-10849 — *Edit* and *Previous* on the Artwork tab (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-14.2, FR-14.3): the client side of the
 * routes DEB-10842 made. *Edit* reopens the studio on the Text step with the recipe's crop, fit, fill, erases and layers; *Previous (n)* shows the files
 * a write replaced, each with *Restore*. FR-7: both lists are asked of the server after every change and never kept as the page's own state.
 */

@Serializable internal class StudioPrevious(val id: String, val at: Long, val ext: String, val size: Long = 0, val manual: Boolean = false, val hasRecipe: Boolean = false)

/** `GET …/artwork/recipe/{target}`: the recipe the studio stored, and its source picture as a fresh token when the file is still kept. */
@Serializable internal class StudioRecipeAnswer(val target: String, val recipe: JsonElement, val source: StudioShot? = null, val savedAt: Long = 0)

private fun inPath(target: String) = target.replaceFirst("season:", "season-")
private fun fromPath(raw: String) = raw.replaceFirst("season-", "season:")

internal suspend fun loadRecipeKeys(itemId: String): Set<String> = try {
    val r = httpClient.get("/api/media/$itemId/artwork/recipes")
    if (r.status.value != 200) emptySet()
    else (studioJson.parseToJsonElement(r.bodyAsText()) as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }.map(::fromPath).toSet()
} catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e } catch (e: Throwable) { emptySet() }

internal suspend fun loadPrevious(itemId: String): Map<String, List<StudioPrevious>> = try {
    val r = httpClient.get("/api/media/$itemId/artwork/history")
    if (r.status.value != 200) emptyMap()
    else (studioJson.parseToJsonElement(r.bodyAsText()) as? JsonObject).orEmpty().entries.associate { (k, v) ->
        fromPath(k) to studioJson.decodeFromJsonElement(ListSerializer(StudioPrevious.serializer()), v)
    }
} catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e } catch (e: Throwable) { emptyMap() }

internal suspend fun fetchRecipe(itemId: String, target: String): StudioRecipeAnswer? = try {
    val r = httpClient.get("/api/media/$itemId/artwork/recipe/${inPath(target)}")
    if (r.status.value != 200) null else studioJson.decodeFromString(StudioRecipeAnswer.serializer(), r.bodyAsText())
} catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e } catch (e: Throwable) { null }

/** The status the restore answered, or 0 when the server could not be reached. */
internal suspend fun restorePrevious(itemId: String, target: String, id: String): Int = try {
    httpClient.post("/api/media/$itemId/artwork/history/${inPath(target)}/$id/restore").status.value
} catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e } catch (e: Throwable) { 0 }

internal fun asDateText(ms: Double): String =
    js("new Date(ms).toLocaleString(undefined, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })")

/** *Previous (n)*: the files a write replaced, newest first, each with *Restore* (FR-14.3). Empty when there are none. */
internal fun previousHtml(itemId: String, target: String, list: List<StudioPrevious>, busy: Boolean): String {
    if (list.isEmpty()) return ""
    val items = list.joinToString("") { p ->
        """<div class="art-prev-item"><div class="pic"><img src="/api/media/$itemId/artwork/history/${inPath(target)}/${p.id}" alt="A previous picture" loading="lazy"></div><div class="w"><b>${if (p.hasRecipe) "Made here" else "Fetched"}</b>${asDateText(p.at.toDouble()).esc()}</div><button type="button" class="btn sm" data-restore="${p.id}"${if (busy) " disabled" else ""}>Restore</button></div>"""
    }
    return """<div class="art-prev-h">Previous (${list.size})</div><div class="art-prev">$items</div>"""
}

/** Puts a stored recipe back in the draft (FR-14.2): the layers always, the picture's own steps unless this is a *Logo*, which has no picture. */
internal fun applyRecipe(d: StudioDraft, ans: StudioRecipeAnswer) {
    val o = ans.recipe as? JsonObject ?: return
    o["layers"]?.let { l -> runCatching { d.layers = studioJsonFull.decodeFromJsonElement(ListSerializer(TextLayer.serializer()), l) } }
    d.sel = if (d.layers.isEmpty()) -1 else 0
    if (d.textOnly) return
    val src = ans.source ?: return
    d.picked = src
    d.fit = (o["mode"] as? JsonPrimitive)?.content == "fit"
    d.fill = StudioFill.entries.firstOrNull { it.key == (o["fill"] as? JsonPrimitive)?.content } ?: StudioFill.BLUR
    d.fillColor = (o["fillColor"] as? JsonPrimitive)?.content?.removePrefix("#")?.toIntOrNull(16) ?: 0
    (o["crop"] as? JsonObject)?.let { c ->
        fun n(k: String) = (c[k] as? JsonPrimitive)?.content?.toDoubleOrNull()
        val x = n("x"); val y = n("y"); val w = n("w"); val h = n("h")
        if (x != null && y != null && w != null && h != null && w > 0 && h > 0) d.box = CropBox(x, y, w, h)
    }
    d.erases.clear()
    (o["erases"] as? JsonArray)?.forEach { e ->
        val v = (e as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content?.toDoubleOrNull() }
        if (v != null && v.size == 4) d.erases.add(v.toDoubleArray())
    }
}

/** Loads the recipe's source picture and lands on the Text step with every step as it was saved. */
internal fun loadRecipePicture(d: StudioDraft) {
    val s = d.picked ?: return
    d.busy = "Loading…"; studioRender()
    asLoadImg(tokenUrl(d, s)) { img ->
        if (studioDraft !== d) return@asLoadImg
        d.busy = null
        if (img == null) { d.saveError = "The picture this was made from could not be loaded."; studioRender(); return@asLoadImg }
        d.base = img
        if (d.box == null) d.box = ArtworkCrop.largestBox(asDimW(img), asDimH(img), d.spec.ratio)
        rebuildWork(d)
        studioRender()
    }
}
