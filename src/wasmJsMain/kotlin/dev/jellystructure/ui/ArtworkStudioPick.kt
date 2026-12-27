@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ui

import dev.jellystructure.api.httpClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlin.js.JsAny
import kotlinx.browser.document
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLSelectElement

/**
 * DEB-10847 — *Pick a picture* (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-2): the sources first (the current picture, then
 * Upload), then six snapshots, *More snapshots* and *Pick a moment*, with a line for a 502 or a 404 instead of a silent gap.
 */

@Serializable internal class StudioEnlarged(val factor: Double, val fromWidth: Int, val fromHeight: Int)

@Serializable
internal class StudioShot(
    val token: String,
    val at: Int? = null,
    val episode: String? = null,
    val width: Int,
    val height: Int,
    val source: String = "snapshot",
    val enlarged: StudioEnlarged? = null,
)

internal val studioJson = Json { ignoreUnknownKeys = true }

/** What a route answered: the pictures, or the line the grid shows for the tile that failed. */
internal class StudioCut(val shots: List<StudioShot>, val error: String? = null, val status: Int = 200)

internal suspend fun studioPostJson(url: String, body: String): Pair<Int, String> = try {
    val r = httpClient.post(url) { contentType(ContentType.Application.Json); setBody(body) }
    r.status.value to r.bodyAsText()
} catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e } catch (e: Throwable) { 0 to "" }

internal fun errorLine(status: Int, text: String): String {
    val said = runCatching { ((studioJson.parseToJsonElement(text) as? JsonObject)?.get("error") as? JsonPrimitive)?.content }.getOrNull()
    return said ?: when (status) {
        0 -> "The server could not be reached."
        404 -> "This title has no video file to cut from."
        502 -> "The file could not be read."
        else -> "The server answered $status."
    }
}

internal suspend fun cutMany(itemId: String, body: String): StudioCut {
    val (status, text) = studioPostJson("/api/media/$itemId/artwork/snapshots", body)
    if (status != 200) return StudioCut(emptyList(), errorLine(status, text), status)
    return StudioCut(runCatching { studioJson.decodeFromString(ListSerializer(StudioShot.serializer()), text) }.getOrDefault(emptyList()))
}

internal suspend fun cutOne(url: String, body: String): StudioCut {
    val (status, text) = studioPostJson(url, body)
    if (status != 200) return StudioCut(emptyList(), errorLine(status, text), status)
    return StudioCut(listOfNotNull(runCatching { studioJson.decodeFromString(StudioShot.serializer(), text) }.getOrNull()))
}

internal fun tokenUrl(d: StudioDraft, s: StudioShot) = "/api/media/${d.itemId}/artwork/snapshots/${s.token}"

/** Source tiles first (the round's order), so *More snapshots* only ever adds to the end. The current picture is copied into a token like a snapshot (FR-2.5). */
internal suspend fun startPick(d: StudioDraft) {
    val asset = d.currentAsset
    if (asset != null) {
        d.tiles.add(StudioTile(null, cutting = true))
        studioRender()
        val one = cutOne("/api/media/${d.itemId}/artwork/snapshots/from", """{"asset":"$asset"}""")
        d.tiles[0] = if (one.shots.isNotEmpty()) StudioTile(one.shots[0]) else StudioTile(null, error = one.error ?: "The picture could not be copied.", errorLabel = "Current $asset")
    }
    if (d.hasVideo) cutMore(d) else studioRender()
}

internal suspend fun cutMore(d: StudioDraft) {
    if (d.cuttingMore) return
    d.cuttingMore = true
    val placeholders = List(6) { StudioTile(null, cutting = true) }
    d.tiles.addAll(placeholders)
    studioRender()
    val body = buildString {
        append("""{"count":6,"exclude":[${d.usedMoments.joinToString(",")}]""")
        if (d.season != null) append(""","season":${d.season}""")
        append("}")
    }
    val cut = cutMany(d.itemId, body)
    d.tiles.removeAll(placeholders)
    if (cut.error != null) d.tiles.add(StudioTile(null, error = cut.error, errorLabel = if (cut.status == 404) "No video" else "Could not cut"))
    cut.shots.forEach { s -> d.tiles.add(StudioTile(s)); s.at?.let { d.usedMoments.add(it) } }
    d.cuttingMore = false
    if (studioDraft === d) studioRender()
}

/** *Pick a moment* (FR-2.4): one frame at an `mm:ss` or `h:mm:ss`, and for a series an episode. A time past the runtime is refused in words, never clamped. */
private suspend fun cutMoment(d: StudioDraft, text: String, episode: String?) {
    val at = parseMoment(text)
    if (at == null) { d.momentError = "Enter a time as mm:ss or h:mm:ss."; studioRender(); return }
    d.momentError = null
    val placeholder = StudioTile(null, cutting = true)
    d.tiles.add(placeholder); studioRender()
    val body = buildString {
        append("""{"count":1,"at":$at""")
        if (episode != null) append(""","episode":"${episode.replace("\\", "\\\\").replace("\"", "\\\"")}"""")
        if (d.season != null) append(""","season":${d.season}""")
        append("}")
    }
    val cut = cutMany(d.itemId, body)
    d.tiles.remove(placeholder)
    if (cut.error != null) d.momentError = cut.error
    cut.shots.forEach { s -> d.tiles.add(StudioTile(s)); choose(d, d.tiles.size - 1) }
    if (studioDraft === d) studioRender()
}

internal fun parseMoment(text: String): Int? {
    val parts = text.trim().split(":")
    if (parts.size !in 2..3) return null
    val nums = parts.map { it.trim().toIntOrNull() ?: return null }
    if (nums.any { it < 0 } || nums.drop(1).any { it > 59 }) return null
    return if (nums.size == 3) nums[0] * 3600 + nums[1] * 60 + nums[2] else nums[0] * 60 + nums[1]
}

private fun clock(at: Int): String {
    val h = at / 3600
    return (if (h > 0) "$h:" else "") + ((at / 60) % 60).toString().padStart(if (h > 0) 2 else 1, '0') + ":" + (at % 60).toString().padStart(2, '0')
}

/** Choosing a different picture drops the working copy, the erases and the enlarge history: they belonged to the last one. */
private fun choose(d: StudioDraft, i: Int) {
    val s = d.tiles.getOrNull(i)?.shot ?: return
    if (d.pickedTile == i) return
    d.pickedTile = i; d.picked = s
    d.work = null; d.base = null; d.box = null
    d.erases.clear(); d.previous.clear(); d.dirty = false
}

internal fun pickHtml(d: StudioDraft): String {
    val sb = StringBuilder()
    val what = if (d.episodes.isNotEmpty()) "each episode" else "the video"
    sb.append("""<div class="as-pick-head"><h3>Pick a picture</h3><span class="tiny muted">${if (d.hasVideo) "Six snapshots from the middle 80 % of $what, never a black frame" else "This title has no video file to cut from."}</span><span class="grow"></span>""")
    if (d.hasVideo) sb.append("""<button type="button" class="btn sm" data-as="more"${if (d.cuttingMore) " disabled" else ""}>${if (d.cuttingMore) "Cutting…" else "More snapshots"}</button>""")
    if (!isPhone()) sb.append(primaryHtml(d))
    sb.append("</div><div class=\"as-grid\">")
    d.tiles.forEachIndexed { i, t -> sb.append(tileHtml(d, i, t)) }
    sb.append("""<label class="as-shot add"><div class="im"><span class="big">⬆</span><span>Upload a picture</span></div><input type="file" id="as-upload" accept="image/jpeg,image/png,image/webp" style="display:none"></label></div>""")
    if (d.hasVideo) {
        val eps = if (d.episodes.isEmpty()) "" else """<label class="field"><span class="tiny muted">Episode</span><select id="as-moment-ep">${d.episodes.joinToString("") { """<option value="${it.first.esc()}">${it.second.esc()}</option>""" }}</select></label>"""
        sb.append("""<div class="as-cutting">Pick a moment</div><div class="as-moment">$eps<label class="field"><span class="tiny muted">Time</span><input id="as-moment-at" class="input" placeholder="mm:ss" inputmode="numeric" style="width:110px"></label><button type="button" class="btn sm" data-as="moment">Cut</button></div>""")
        d.momentError?.let { sb.append("""<div class="as-hint-warn tiny" role="alert" style="margin-top:8px">${it.esc()}</div>""") }
    }
    return sb.toString()
}

private fun tileHtml(d: StudioDraft, i: Int, t: StudioTile): String {
    val s = t.shot
    return when {
        t.cutting -> """<div class="as-shot cutting"><div class="im"></div><div class="meta"><span>Cutting…</span></div></div>"""
        s == null -> """<div class="as-shot err"><div class="im"><div><b>${t.errorLabel.esc()}</b>${(t.error ?: "").esc()}</div></div></div>"""
        else -> {
            val label = when (s.source) {
                "poster" -> "Current poster"; "backdrop" -> "Current backdrop"; "upload" -> "Upload"
                else -> (s.episode?.let { "${it.substringBeforeLast('.')} · " } ?: "") + (s.at?.let { clock(it) } ?: "")
            }
            val sel = i == d.pickedTile
            """<div class="as-shot${if (sel) " sel" else ""}" data-tile="$i" role="button" tabindex="0" aria-pressed="$sel"><div class="im"><img src="${tokenUrl(d, s)}" alt="" loading="lazy">${if (sel) """<span class="tick">✓</span>""" else ""}</div><div class="meta"><b>${label.esc()}</b><span>${s.width} × ${s.height}</span></div></div>"""
        }
    }
}

internal fun wirePick(d: StudioDraft, host: HTMLElement) {
    if (d.step != 0) return
    val scope = studioScope ?: return
    studioOn(host, "[data-as=more]") { scope.launch { cutMore(d) } }
    studioOn(host, "[data-as=moment]") {
        val at = (document.getElementById("as-moment-at") as? HTMLInputElement)?.value ?: ""
        val ep = (document.getElementById("as-moment-ep") as? HTMLSelectElement)?.value
        scope.launch { cutMoment(d, at, ep) }
    }
    studioOn(host, "[data-tile]") { el -> choose(d, el.getAttribute("data-tile")?.toIntOrNull() ?: return@studioOn); studioRender() }
    (document.getElementById("as-upload") as? HTMLElement)?.addEventListener("change") {
        val input = document.getElementById("as-upload") ?: return@addEventListener
        asUploadFile("/api/media/${d.itemId}/artwork/snapshots/from", input.unsafeCast<JsAny>()) { status, text ->
            val s = if (status == 200) runCatching { studioJson.decodeFromString(StudioShot.serializer(), text) }.getOrNull() else null
            if (s != null) { d.tiles.add(StudioTile(s)); choose(d, d.tiles.size - 1) }
            else d.tiles.add(StudioTile(null, error = errorLine(status, text), errorLabel = if (status == 400) "Not a picture" else "Could not upload"))
            if (studioDraft === d) studioRender()
        }
    }
}
