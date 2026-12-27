@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ui

import dev.jellystructure.api.MediaApi
import dev.jellystructure.api.httpClient
import dev.jellystructure.shared.tv.ArtworkMissingListDto
import dev.jellystructure.shared.tv.ArtworkMissingRowDto
import dev.jellystructure.shared.tv.ArtworkProblem
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.browser.document
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement

/** The Library's *Artwork to make (n)* chip: the number of items on the list, or null when the server did not answer. */
internal suspend fun artworkToMakeCount(): Int? = try {
    val response = httpClient.get("/api/media/health/artwork-missing?summary=1")
    if (response.status == HttpStatusCode.OK) response.body<ArtworkMissingListDto>().count else null
} catch (e: CancellationException) {
    throw e
} catch (_: Throwable) {
    null
}

private val PROBLEMS = listOf(
    ArtworkProblem.NO_POSTER to "No poster",
    ArtworkProblem.POSTER_SHAPE to "Not poster-shaped",
    ArtworkProblem.NO_BACKDROP to "No backdrop",
    ArtworkProblem.NO_LOGO to "No logo",
    ArtworkProblem.SEASONS_WITHOUT_POSTER to "Seasons without a poster",
)

private val KINDS = listOf("MOVIE" to "Films", "TV_SHOW" to "Series", "HOME_VIDEO" to "Home videos", "MUSIC_VIDEO" to "Music videos")

private fun kindLabel(kind: String) = KINDS.firstOrNull { it.first == kind }?.second ?: kind

private fun badgeLabel(r: ArtworkMissingRowDto, problem: String): String =
    if (problem == ArtworkProblem.SEASONS_WITHOUT_POSTER) (if (r.seasons.size == 1) "1 season without a poster" else "${r.seasons.size} seasons without a poster")
    else PROBLEMS.firstOrNull { it.first == problem }?.second ?: problem

/** FR-12.3: the studio's target for the row's first problem. */
internal fun firstTarget(r: ArtworkMissingRowDto): String = when (r.problems.firstOrNull()) {
    ArtworkProblem.NO_BACKDROP -> "backdrop"
    ArtworkProblem.NO_LOGO -> "clearlogo"
    ArtworkProblem.SEASONS_WITHOUT_POSTER -> "season"
    else -> "poster"
}

private fun rowHtml(r: ArtworkMissingRowDto): String {
    val wide = r.problems.contains(ArtworkProblem.POSTER_SHAPE)
    val pic = if (r.problems.contains(ArtworkProblem.NO_POSTER)) """<div class="atm-pic" aria-hidden="true">no<br>poster</div>"""
        else """<div class="atm-pic${if (wide) " wide" else ""}"><img alt="" loading="lazy" src="/api/tv/image/${r.mediaId.esc()}/poster?w=120"></div>"""
    val year = r.year?.let { " · $it" } ?: ""
    val badges = r.problems.joinToString("") { """<span class="badge warn">${badgeLabel(r, it).esc()}</span>""" }
    return """<div class="atm-row" data-atm-row="${r.mediaId.esc()}">$pic<div class="atm-t"><b>${r.title.esc()}</b><span class="k">${kindLabel(r.kind).esc()}$year</span><div class="bd" aria-label="Problems: ${r.problems.joinToString(", ") { badgeLabel(r, it) }.esc()}">$badges</div></div><button type="button" class="btn sm primary" data-atm-make="${r.mediaId.esc()}">✦ Make artwork</button></div>"""
}

/**
 * DEB-10850 (DEB-10826 FR-12) — **Artwork to make**, `#/artwork-missing`: the items the server lists as having no poster, a poster of the wrong shape, no backdrop,
 * no logo or seasons without a poster. *Make artwork* opens the studio on the target of the row's first problem. The filters only hide rows; the list is the
 * server's, and it is read again after every save (FR-7).
 */
fun renderArtworkMissing(container: Element, scope: CoroutineScope) {
    container.innerHTML = """
        <div class="pagebar"><h1>Artwork to make</h1><span class="spacer"></span></div>
        <p class="page-sub">Titles whose poster, backdrop or logo is missing or the wrong shape. Pick a picture from the video, crop it and set a title on it.</p>
        <div id="atm-root"><div class="note">Reading the library…</div></div>
    """.trimIndent()
    val root = document.getElementById("atm-root") as? HTMLElement ?: return
    var list: ArtworkMissingListDto? = null
    val problemOn = mutableSetOf<String>()
    val kindOn = mutableSetOf<String>()
    var unmatchedOnly = true
    var busyId: String? = null
    var note: String? = null

    fun visible(): List<ArtworkMissingRowDto> = list?.items.orEmpty().filter { r ->
        (!unmatchedOnly || !r.tmdbMatched || r.kind == "HOME_VIDEO") &&
            (problemOn.isEmpty() || r.problems.any { it in problemOn }) &&
            (kindOn.isEmpty() || r.kind in kindOn)
    }

    fun chip(on: Boolean, attr: String, key: String, label: String) =
        """<button type="button" class="chip ${if (on) "active-chip" else "sugg"}" aria-pressed="$on" $attr="$key">${label.esc()}</button>"""

    lateinit var draw: () -> Unit

    fun make(id: String) {
        val row = list?.items?.firstOrNull { it.mediaId == id } ?: return
        busyId = id; note = null; draw()
        scope.launch {
            val item = MediaApi.get(id)
            val status = MediaApi.getArtworkStatus(id)
            busyId = null
            if (item == null) { note = "That title could not be read."; draw(); return@launch }
            draw()
            val reload = { scope.launch { list = readList(); draw() }; Unit }
            val episodes = item.episodes.map { it.filename to (it.title?.takeIf { n -> n.isNotBlank() } ?: it.filename) }.distinctBy { it.first }
            when (val target = firstTarget(row)) {
                "season" -> openSeasonStudio(scope, item, row.seasons.firstOrNull() ?: 1, null, null, reload)
                else -> openArtworkStudio(
                    scope, item.id, item.title, target, null, episodes, hasVideo = episodes.isNotEmpty(),
                    currentAsset = null, year = item.year?.toString(), hasLogo = status?.logoExists == true, onSaved = reload,
                )
            }
        }
    }

    draw = {
        val l = list
        if (l == null) root.innerHTML = """<div class="note">The list could not be read.</div>"""
        else {
            val shown = visible()
            val count = if (l.items.isEmpty()) "" else if (shown.size == l.items.size) "${shown.size} titles, home videos first" else "${shown.size} of ${l.items.size} titles"
            root.innerHTML = """<div class="card">
              <div class="atm-filters">
                <div class="atm-frow"><span class="lbl">Problem</span>${PROBLEMS.joinToString("") { chip(it.first in problemOn, "data-atm-problem", it.first, it.second) }}</div>
                <div class="atm-frow"><span class="lbl">Kind</span>${KINDS.joinToString("") { chip(it.first in kindOn, "data-atm-kind", it.first, it.second) }}</div>
                <div class="atm-frow"><span class="lbl">Show</span><label class="atm-sw"><span class="toggle${if (unmatchedOnly) " on" else ""}" role="switch" aria-checked="$unmatchedOnly" tabindex="0" data-atm-unmatched></span>No TMDB match or home video</label></div>
              </div>
              ${note?.let { """<div class="note" role="alert">${it.esc()}</div>""" } ?: ""}
              <div class="atm-count" role="status" aria-live="polite">${count.esc()}</div>
              ${if (shown.isEmpty()) """<div class="note">${if (l.items.isEmpty()) "Every title has the artwork it needs." else "Nothing matches these filters."}</div>"""
                else """<div class="atm-list">${shown.joinToString("") { rowHtml(it) }}</div>"""}
            </div>"""
            if (busyId != null) root.querySelectorAll("[data-atm-make]").let { all -> for (i in 0 until all.length) (all.item(i) as? HTMLElement)?.setAttribute("disabled", "") }
        }
    }

    root.addEventListener("click") { e ->
        val t = e.target as? HTMLElement ?: return@addEventListener
        t.closest("[data-atm-problem]")?.getAttribute("data-atm-problem")?.let { k -> if (!problemOn.add(k)) problemOn.remove(k); draw(); return@addEventListener }
        t.closest("[data-atm-kind]")?.getAttribute("data-atm-kind")?.let { k -> if (!kindOn.add(k)) kindOn.remove(k); draw(); return@addEventListener }
        if (t.closest("[data-atm-unmatched]") != null) { unmatchedOnly = !unmatchedOnly; draw(); return@addEventListener }
        t.closest("[data-atm-make]")?.getAttribute("data-atm-make")?.let { if (busyId == null) make(it) }
    }
    root.addEventListener("keydown") { e ->
        val ev = e as? org.w3c.dom.events.KeyboardEvent ?: return@addEventListener
        if ((ev.key == " " || ev.key == "Enter") && (ev.target as? HTMLElement)?.hasAttribute("data-atm-unmatched") == true) { ev.preventDefault(); unmatchedOnly = !unmatchedOnly; draw() }
    }

    scope.launch { list = readList(); draw() }
}

private suspend fun readList(): ArtworkMissingListDto? = try {
    val response = httpClient.get("/api/media/health/artwork-missing")
    if (response.status == HttpStatusCode.OK) response.body() else null
} catch (e: CancellationException) {
    throw e
} catch (_: Throwable) {
    null
}
