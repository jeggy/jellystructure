@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ui

import dev.jellystructure.api.httpClient
import dev.jellystructure.shared.tv.AudioEdition
import dev.jellystructure.shared.tv.AudioEditionPutRequest
import dev.jellystructure.shared.tv.AudioEditionRules
import dev.jellystructure.shared.tv.AudioEditionTrackDto
import dev.jellystructure.shared.tv.AudioEditionsDto
import io.ktor.client.call.body
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLSelectElement

/**
 * DEB-10766 (DEB-10754 FR-5, FR-6) — the **Version cell** of one audio track: a kind dropdown, a Year field and, for *Other…*, a text
 * field with a live count. The Tracks editor's audio rows and the Audio versions page draw the same cell with the same code.
 *
 * It saves on its own through `PUT /api/media/{id}/tracks/edition`: it rewrites no file, so it never joins the editor's Apply. Every
 * answer is the file's tracks as the server reads them, and the cells are redrawn from it — the page keeps no edition of its own.
 * A suggestion or a stale edition is pre-filled in a muted style with a **Confirm** button; editing any field saves the edited value.
 */
internal object AudioEditionCell {
    /** FR-1's words, English: the admin's own copy is English throughout. `other` is drawn from the owner's text. */
    private val KIND_WORDS = linkedMapOf(
        "original" to "Original dub", "new" to "New dub", "theatrical" to "Theatrical", "tv" to "TV version",
        "home_video" to "Video version", "restored" to "Restored", "remastered" to "Remastered",
    )

    /** The words of an edition, for a line of text: the kind (or the text), then the year. */
    fun words(e: AudioEdition): String = listOfNotNull(
        if (e.kind == AudioEditionRules.OTHER) e.text else KIND_WORDS[e.kind], e.year?.toString(),
    ).joinToString(" · ")

    /** One cell. [error] is the server's reason for the last refused save, shown under the cell. */
    fun html(mediaId: String, episode: String, v: AudioEditionTrackDto, error: String? = null): String {
        val shown = v.edition ?: v.stale ?: v.suggestion
        val prefill = v.edition == null && shown != null
        val origin = when {
            v.edition != null -> ""
            v.stale != null -> "stale"
            v.suggestion != null -> "suggested"
            else -> ""
        }
        val kind = shown?.kind
        val options = buildString {
            append("""<option value=""${if (kind == null) " selected" else ""}>—</option>""")
            for ((k, word) in KIND_WORDS) append("""<option value="$k"${if (kind == k) " selected" else ""}>${word.esc()}</option>""")
            append("""<option value="${AudioEditionRules.OTHER}"${if (kind == AudioEditionRules.OTHER) " selected" else ""}>Other…</option>""")
        }
        val text = shown?.text.orEmpty()
        val other = kind == AudioEditionRules.OTHER
        val badges = buildString {
            if (v.needsVersion) append("""<span class="badge warn">Needs a version</span>""")
            if (origin == "stale") append("""<span class="badge info">Was on this track</span>""")
            if (origin == "suggested") append("""<span class="badge info">Suggested</span>""")
        }
        val confirm = if (prefill) """<button type="button" class="btn sm" data-aed-act="confirm">Confirm</button>""" else ""
        return """<div class="aed${if (prefill) " prefill" else ""}" data-aed data-media="${mediaId.esc()}" data-episode="${episode.esc()}" data-stream="${v.streamIndex}" data-origin="$origin">
              <select class="input aed-kind" aria-label="Version">$options</select>
              <input class="input aed-year" type="text" inputmode="numeric" maxlength="4" placeholder="Year" aria-label="Year" value="${(shown?.year?.toString() ?: "").esc()}">
              <span class="aed-other"${if (other) "" else """ style="display:none;""""}>
                <input class="input aed-text" type="text" maxlength="${AudioEditionRules.MAX_TEXT}" placeholder="Other…" aria-label="Version text" value="${text.esc()}">
                <span class="tiny muted aed-count">${AudioEditionRules.codePoints(text)}/${AudioEditionRules.MAX_TEXT}</span>
              </span>
              $badges $confirm
              <span class="tiny muted aed-note"${if (other) "" else """ style="display:none;""""}>Shown as typed, in every language.</span>
              <span class="tiny aed-err" role="alert">${error?.esc() ?: ""}</span>
            </div>"""
    }

    /**
     * Listens for edits and Confirm inside [root] (one delegated set of listeners; [root] must be an element the caller makes afresh, so
     * listeners never stack). The file's cells are redrawn from every answer; [onAnswer] then gets it too.
     */
    fun wire(root: Element, scope: CoroutineScope, onAnswer: (mediaId: String, episode: String, answer: AudioEditionsDto) -> Unit) {
        root.addEventListener("change") { e ->
            val target = e.target as? HTMLElement ?: return@addEventListener
            val cell = target.closest(".aed") as? HTMLElement ?: return@addEventListener
            if (target.classList.contains("aed-kind")) showOther(cell)
            scope.launch { save(cell, root, onAnswer) }
        }
        root.addEventListener("input") { e ->
            val target = e.target as? HTMLInputElement ?: return@addEventListener
            if (!target.classList.contains("aed-text")) return@addEventListener
            val cell = target.closest(".aed") as? HTMLElement ?: return@addEventListener
            (cell.querySelector(".aed-count") as? HTMLElement)?.textContent = "${AudioEditionRules.codePoints(target.value)}/${AudioEditionRules.MAX_TEXT}"
        }
        root.addEventListener("click") { e ->
            val button = (e.target as? HTMLElement)?.closest("[data-aed-act=confirm]") as? HTMLElement ?: return@addEventListener
            val cell = button.closest(".aed") as? HTMLElement ?: return@addEventListener
            scope.launch { save(cell, root, onAnswer) }
        }
    }

    /** *Other…*'s text field and its note follow the dropdown. */
    private fun showOther(cell: HTMLElement) {
        val other = (cell.querySelector(".aed-kind") as? HTMLSelectElement)?.value == AudioEditionRules.OTHER
        (cell.querySelector(".aed-other") as? HTMLElement)?.style?.display = if (other) "" else "none"
        (cell.querySelector(".aed-note") as? HTMLElement)?.style?.display = if (other) "" else "none"
        if (other) (cell.querySelector(".aed-text") as? HTMLInputElement)?.focus()
    }

    private fun showError(cell: HTMLElement, message: String) {
        (cell.querySelector(".aed-err") as? HTMLElement)?.textContent = message
    }

    /**
     * Saves what [cell] shows (a cell of [root]); on success every cell of the file is redrawn from the answer, then [onAnswer] runs.
     * *Other…* with no text yet saves nothing (the field takes focus); a year that is not a number is said here, the rest is the
     * server's to refuse and its reason is shown under the cell. Suspends until the answer is in.
     */
    suspend fun save(cell: HTMLElement, root: Element, onAnswer: (String, String, AudioEditionsDto) -> Unit) {
        val mediaId = cell.getAttribute("data-media") ?: return
        val episode = cell.getAttribute("data-episode").orEmpty()
        val stream = cell.getAttribute("data-stream")?.toIntOrNull() ?: return
        val kind = (cell.querySelector(".aed-kind") as? HTMLSelectElement)?.value?.ifEmpty { null }
        val yearText = (cell.querySelector(".aed-year") as? HTMLInputElement)?.value?.trim().orEmpty()
        val text = (cell.querySelector(".aed-text") as? HTMLInputElement)?.value?.trim()?.ifEmpty { null }
        showError(cell, "")
        if (kind == AudioEditionRules.OTHER && text == null) {
            (cell.querySelector(".aed-text") as? HTMLInputElement)?.focus()
            return
        }
        val year = if (yearText.isEmpty()) null else yearText.toIntOrNull() ?: return showError(cell, "The year is four digits.")
        val inputs = cell.querySelectorAll("select, input, button")
        fun busy(on: Boolean) {
            for (i in 0 until inputs.length) (inputs.item(i) as? HTMLElement)?.let { if (on) it.setAttribute("disabled", "") else it.removeAttribute("disabled") }
        }
        busy(true)
        try {
            val response = httpClient.put("/api/media/$mediaId/tracks/edition") {
                contentType(ContentType.Application.Json)
                setBody(AudioEditionPutRequest(stream, kind, year, if (kind == AudioEditionRules.OTHER) text else null, episode.ifEmpty { null }))
            }
            if (response.status == HttpStatusCode.OK) {
                val answer: AudioEditionsDto = response.body()
                redraw(root, mediaId, episode, answer, saved = cell)
                onAnswer(mediaId, episode, answer)
            } else {
                busy(false)
                showError(cell, runCatching { response.body<Map<String, String>>()["error"] }.getOrNull() ?: "Not saved (${response.status.value}).")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            busy(false)
            showError(cell, "Not saved — the server did not answer.")
        }
    }

    /**
     * Redraws the cells of one file inside [root] from [answer]. A cell the owner is typing in is left alone, unless it is [saved] (the
     * one that just answered).
     */
    fun redraw(root: Element, mediaId: String, episode: String, answer: AudioEditionsDto, saved: Element? = null) {
        val cells = root.querySelectorAll(".aed")
        for (i in 0 until cells.length) {
            val cell = cells.item(i) as? HTMLElement ?: continue
            if (cell.getAttribute("data-media") != mediaId || cell.getAttribute("data-episode").orEmpty() != episode) continue
            val stream = cell.getAttribute("data-stream")?.toIntOrNull() ?: continue
            val v = answer.tracks.firstOrNull { it.streamIndex == stream } ?: continue
            if (cell !== saved && cell.contains(kotlinx.browser.document.activeElement)) continue
            cell.outerHTML = html(mediaId, episode, v)
        }
    }
}
