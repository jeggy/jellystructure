@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ui

import dev.jellystructure.api.httpClient
import dev.jellystructure.shared.tv.AudioEditionFileDto
import dev.jellystructure.shared.tv.AudioEditionListDto
import dev.jellystructure.shared.tv.AudioEditionListTrackDto
import dev.jellystructure.shared.tv.AudioEditionTrackDto
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.browser.document
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement

/** The Library's *Audio to label (n)* chip: the number of files on the list, or null when the server did not answer. */
internal suspend fun audioToLabelCount(): Int? = try {
    val response = httpClient.get("/api/media/health/audio-editions?summary=1")
    if (response.status == HttpStatusCode.OK) response.body<AudioEditionListDto>().count else null
} catch (e: CancellationException) {
    throw e
} catch (_: Throwable) {
    null
}

/** One cell's key on the page: the file it belongs to. */
private fun fileKey(mediaId: String, episode: String) = "$mediaId\u0000$episode"

private fun channelWord(channels: Int?): String = when (channels) {
    null -> ""
    1 -> "Mono"
    2 -> "Stereo"
    6 -> "5.1"
    8 -> "7.1"
    else -> "$channels ch"
}

private fun AudioEditionListTrackDto.asCellTrack() = AudioEditionTrackDto(streamIndex, edition, stale, suggestion, needsVersion)

private fun trackLine(mediaId: String, episode: String, t: AudioEditionListTrackDto): String {
    val language = if (t.language.isNullOrBlank()) """<span class="badge bad">no language</span>""" else """<span class="lang">${t.language!!.esc()}</span>"""
    val meta = listOf(t.codec, channelWord(t.channels)).filter { it.isNotBlank() }.joinToString(" · ")
    val title = if (t.title.isNullOrBlank()) "" else """<span class="muted tiny mono">&quot;${t.title!!.esc()}&quot;</span>"""
    return """<div class="trk av-track">
          <div class="av-track-head">$language <span class="muted tiny mono">${meta.esc()}</span> $title</div>
          ${AudioEditionCell.html(mediaId, episode, t.asCellTrack())}
        </div>"""
}

private fun fileCard(f: AudioEditionFileDto): String {
    val code = f.code?.let { """<span class="mono tiny muted">${it.esc()}</span>""" } ?: ""
    val stale = if (f.stale) """<span class="badge warn">File changed</span>""" else ""
    return """<div class="card av-file" data-av-file data-media="${f.mediaId.esc()}" data-episode="${f.episode.esc()}" data-title="${f.title.lowercase().esc()}">
          <div class="row center av-file-head">
            <b>${f.title.esc()}</b> $code $stale
            <span class="spacer"></span>
            <button type="button" class="btn sm ghost" data-av-act="accept">Accept suggestions</button>
            <a class="btn sm ghost" href="#/media/${f.mediaId.esc()}?tab=tracks">Open tracks →</a>
          </div>
          ${f.tracks.joinToString("") { trackLine(f.mediaId, f.episode, it) }}
        </div>"""
}

/**
 * DEB-10766 (DEB-10754 FR-6) — **Audio versions**, `#/audio-versions`: every film file and episode file with two tracks in one language
 * that a viewer could not tell apart and that are not all labelled yet. The Version cell works in place; per file *Accept suggestions*
 * saves every suggestion shown and *Open tracks →* goes to the Tracks tab. The server orders the list (stale, then fully suggested,
 * then the rest); the title filter only hides cards.
 *
 * Every save is redrawn from the server's answer. A file that has just been labelled completely drops off the page after the list is
 * read again; the cards that stay keep their place.
 */
fun renderAudioVersions(container: Element, scope: CoroutineScope) {
    container.innerHTML = """
        <div class="pagebar"><h1>Audio versions</h1><span class="spacer"></span><span class="muted tiny" id="av-count"></span></div>
        <p class="page-sub">Films and episodes with two audio tracks in one language that nothing tells apart. Give each a version and a year; Ravilo shows them as <i>Dansk · 1962</i>. Nothing is written to the file.</p>
        <div class="row center av-tools"><input id="av-filter" class="input" type="search" placeholder="⌕ filter by title…" aria-label="Filter by title"><span class="tiny muted" id="av-status" role="status" aria-live="polite"></span></div>
        <div id="av-root"><div class="note">Reading the library…</div></div>
    """.trimIndent()
    val root = document.getElementById("av-root") as? HTMLElement ?: return
    val countEl = document.getElementById("av-count") as? HTMLElement
    val statusEl = document.getElementById("av-status") as? HTMLElement
    val filterEl = document.getElementById("av-filter") as? HTMLInputElement

    fun applyFilter() {
        val q = filterEl?.value?.trim()?.lowercase().orEmpty()
        val cards = root.querySelectorAll("[data-av-file]")
        for (i in 0 until cards.length) {
            val card = cards.item(i) as? HTMLElement ?: continue
            card.style.display = if (q.isEmpty() || (card.getAttribute("data-title") ?: "").contains(q)) "" else "none"
        }
    }

    fun paintCount(count: Int) { countEl?.textContent = if (count == 1) "1 file to label" else "$count files to label" }

    suspend fun read(): AudioEditionListDto? = try {
        val response = httpClient.get("/api/media/health/audio-editions")
        if (response.status == HttpStatusCode.OK) response.body() else null
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        null
    }

    /** After a save: read the list again and take away the cards that are done. The cards that stay are not redrawn. */
    suspend fun dropFinished() {
        val list = read() ?: return
        val live = list.files.map { fileKey(it.mediaId, it.episode) }.toSet()
        val cards = root.querySelectorAll("[data-av-file]")
        for (i in cards.length - 1 downTo 0) {
            val card = cards.item(i) as? HTMLElement ?: continue
            val key = fileKey(card.getAttribute("data-media").orEmpty(), card.getAttribute("data-episode").orEmpty())
            if (key !in live) card.remove()
        }
        paintCount(list.count)
        if (list.count == 0) root.innerHTML = """<div class="note">Every ambiguous audio track is labelled.</div>"""
    }

    fun draw(list: AudioEditionListDto) {
        paintCount(list.count)
        root.innerHTML = if (list.files.isEmpty()) """<div class="note">Every ambiguous audio track is labelled.</div>"""
        else list.files.joinToString("") { fileCard(it) }
        applyFilter()
    }

    AudioEditionCell.wire(root, scope) { _, _, _ -> scope.launch { dropFinished() } }
    root.addEventListener("click") { e ->
        val button = (e.target as? HTMLElement)?.closest("[data-av-act=accept]") as? HTMLElement ?: return@addEventListener
        val card = button.closest("[data-av-file]") as? HTMLElement ?: return@addEventListener
        val cells = card.querySelectorAll(".aed[data-origin=suggested]")
        if (cells.length == 0) { statusEl?.textContent = "Nothing is suggested for this file."; return@addEventListener }
        button.setAttribute("disabled", "")
        scope.launch {
            // One at a time: each answer redraws the file's cells, so the next cell is read from the page as it now stands.
            var saved = 0
            while (true) {
                val next = card.querySelector(".aed[data-origin=suggested]") as? HTMLElement ?: break
                AudioEditionCell.save(next, root) { _, _, _ -> }
                if (card.querySelector(".aed[data-origin=suggested]") === next) break   // refused: the cell is still there, with its reason
                saved++
            }
            statusEl?.textContent = if (saved == 1) "1 suggestion accepted." else "$saved suggestions accepted."
            button.removeAttribute("disabled")
            dropFinished()
        }
    }
    filterEl?.addEventListener("input") { applyFilter() }

    scope.launch {
        val list = read()
        if (list == null) root.innerHTML = """<div class="note">The list could not be read.</div>""" else draw(list)
    }
}
