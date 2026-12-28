@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ui

import dev.jellystructure.api.OwnPeopleApi
import dev.jellystructure.api.putOwnPhoto
import dev.jellystructure.media.ArtworkCrop
import dev.jellystructure.media.CropBox
import dev.jellystructure.model.OwnPersonEntry
import kotlin.js.JsAny
import kotlin.math.roundToInt
import kotlinx.browser.document
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement

/**
 * DEB-11111 (DEB-11072 FR-11) — the admin's own people: a round face, the New person form with its square crop, and the **People** tab on the Metadata page.
 * Drawn in `design/incoming/2026-12-27-own-people/` and promoted as `.ownp-*` in `wf.css`. The page draws what the server answered and nothing it only
 * sent: a person is listed once `POST /api/own-people` has said so.
 */

private val OWNP_PALETTE = listOf("#7b6ef0", "#2dd49a", "#f5b542", "#3fb6f5", "#e36588", "#5b8def", "#19d6c6", "#b15cd0")

/** The palette colour and the initials the admin already draws a person without a photo with (`renderPersonCardHtml`). */
private fun ownpColor(name: String) = OWNP_PALETTE[name.fold(0) { acc, c -> acc + c.code } % OWNP_PALETTE.size]
private fun ownpInitials(name: String) = name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercaseChar().toString() }

/** A round face for a row: the person's photo, or up to two initials on their colour. [photo] false skips the image request. */
internal fun ownpFaceHtml(id: Int, name: String, photo: Boolean, size: Int, bust: Int = 0): String {
    val initials = ownpInitials(name).esc()
    val st = "width:${size}px;height:${size}px;background:${ownpColor(name)};font-size:${(size * .36).roundToInt()}px"
    val inner = if (photo) """<img src="/api/people/$id/image?v=$bust" alt="" loading="lazy" decoding="async" style="width:100%;height:100%;object-fit:cover;" data-fallback-initials="$initials" data-fallback-color="${ownpColor(name)}">""" else initials
    return """<span class="ownp-face" style="$st" role="img" aria-label="${name.esc()}">$inner</span>"""
}

private fun homeVideos(n: Int) = "$n home video${if (n == 1) "" else "s"}"
private fun videos(n: Int) = "$n video${if (n == 1) "" else "s"}"

private fun overlay(html: String, id: String): HTMLElement {
    document.getElementById(id)?.remove()
    val o = document.createElement("div") as HTMLElement
    o.id = id
    o.className = "diff-modal-overlay"
    o.innerHTML = html
    document.body?.appendChild(o)
    o.addEventListener("click") { e -> if ((e.target as? HTMLElement) === o) o.remove() }
    return o
}

// ── the square crop ──────────────────────────────────────────────────────────────────────────────────────────────────────────────

private fun createObjectUrl(file: JsAny): String = js("URL.createObjectURL(file)")
private fun revokeObjectUrl(url: String): Unit = js("URL.revokeObjectURL(url)")
private fun fileSize(file: JsAny): Int = js("file.size")
private fun fileType(file: JsAny): String = js("file.type")
private fun fileName(file: JsAny): String = js("file.name")
private fun setStyleBox(el: JsAny, left: Double, top: Double, w: Double, h: Double): Unit =
    js("{ el.style.left = left + 'px'; el.style.top = top + 'px'; el.style.width = w + 'px'; el.style.height = h + 'px'; }")

private const val OWN_PHOTO_MAX = 5 * 1024 * 1024
private const val OWN_PHOTO_SIDE = 512
private const val OWN_PREVIEW_SIDE = 96

/**
 * A picked picture and the square the owner has chosen on it, in the picture's own pixels ([ArtworkCrop] does the moving and resizing, as in the artwork
 * studio). [jpeg] makes the 512 px square the server stores.
 */
internal class OwnPhotoCrop(private val img: JsAny, val label: String) {
    val w = asDimW(img)
    val h = asDimH(img)
    var box: CropBox = ArtworkCrop.largestBox(w, h, 1.0)

    fun jpeg(done: (JsAny?) -> Unit) {
        val out = asCanvas(OWN_PHOTO_SIDE, OWN_PHOTO_SIDE)
        asDraw(out, img, box.x, box.y, box.w, box.h, 0.0, 0.0, OWN_PHOTO_SIDE.toDouble(), OWN_PHOTO_SIDE.toDouble())
        asToBlob(out, "image/jpeg", 0.9, done)
    }

    fun drawPreview(canvas: JsAny) = asDraw(canvas, img, box.x, box.y, box.w, box.h, 0.0, 0.0, OWN_PREVIEW_SIDE.toDouble(), OWN_PREVIEW_SIDE.toDouble())
}

/**
 * The Photo field: a file button until a picture is chosen, then the 5 : 3 source with the draggable square, the round preview and the file line.
 * [onChange] gets the crop (null while no valid picture is chosen), so the form that holds the field knows whether it has a photo to send.
 */
private class OwnPhotoField(private val root: HTMLElement, private val onChange: (OwnPhotoCrop?) -> Unit) {
    var crop: OwnPhotoCrop? = null
        private set
    private var url: String? = null

    init { showEmpty(null) }

    private fun showEmpty(error: String?) {
        crop = null
        onChange(null)
        root.innerHTML = """
            <div class="row center" style="gap:10px;"><button type="button" class="btn sm ghost" id="ownp-pick">Choose a photo</button></div>
            <div class="tiny ${if (error == null) "muted" else ""}" ${if (error != null) """role="alert" style="color:var(--bad);margin-top:4px;"""" else """style="margin-top:4px;""""}>${(error ?: "JPEG, PNG or WebP, up to 5 MB. Saved as a 512 px square.").esc()}</div>
            <input type="file" id="ownp-file" accept="image/jpeg,image/png,image/webp" style="display:none;">"""
        wirePick()
    }

    private fun wirePick() {
        val input = root.querySelector("#ownp-file") as? HTMLInputElement ?: return
        root.querySelector("#ownp-pick")?.addEventListener("click") { input.click() }
        input.addEventListener("change") {
            val file = input.files?.item(0) ?: return@addEventListener
            val f: JsAny = file
            val type = fileType(f)
            if (type !in setOf("image/jpeg", "image/png", "image/webp")) { showEmpty("That is not a JPEG, PNG or WebP picture."); return@addEventListener }
            if (fileSize(f) > OWN_PHOTO_MAX) { showEmpty("That picture is over 5 MB."); return@addEventListener }
            url?.let { revokeObjectUrl(it) }
            val u = createObjectUrl(f); url = u
            asLoadImg(u) { img ->
                if (img == null) { showEmpty("That picture could not be opened."); return@asLoadImg }
                showCrop(OwnPhotoCrop(img, "${fileName(f)} · ${(fileSize(f) / 104857.6).roundToInt() / 10.0} MB"), u)
            }
        }
    }

    private fun showCrop(c: OwnPhotoCrop, src: String) {
        crop = c
        root.innerHTML = """
            <div class="ownp-crop">
              <div class="ownp-src" id="ownp-src"><img src="$src" alt="" style="position:absolute;inset:0;width:100%;height:100%;object-fit:fill;">
                <div class="as-crop" id="ownp-box" style="bottom:auto;">
                  <span class="third" style="left:33.3%;top:0;bottom:0;width:1px"></span><span class="third" style="left:66.6%;top:0;bottom:0;width:1px"></span>
                  <span class="third" style="top:33.3%;left:0;right:0;height:1px"></span><span class="third" style="top:66.6%;left:0;right:0;height:1px"></span>
                  <span class="as-hdl tl" data-h="tl"></span><span class="as-hdl tr" data-h="tr"></span><span class="as-hdl bl" data-h="bl"></span><span class="as-hdl br" data-h="br"></span>
                </div></div>
              <div class="ownp-prev"><div class="ownp-prev-c" id="ownp-prev-c"></div><span class="tiny muted">How it shows</span></div>
            </div>
            <div class="row center" style="margin-top:8px;gap:10px;"><span class="tiny muted">${c.label.esc()} · drag the square to move it, a corner to resize</span><span class="spacer"></span><button type="button" class="btn sm ghost" id="ownp-pick">Choose another</button></div>
            <div class="tiny muted" style="margin-top:4px;">JPEG, PNG or WebP, up to 5 MB. Saved as a 512 px square.</div>
            <input type="file" id="ownp-file" accept="image/jpeg,image/png,image/webp" style="display:none;">"""
        wirePick()
        val srcEl = root.querySelector("#ownp-src") as? HTMLElement ?: return
        val boxEl = root.querySelector("#ownp-box") as? HTMLElement ?: return
        // The source is drawn with its own aspect (the picture fills the 5 : 3 frame stretched would lie), so the frame takes the picture's ratio.
        srcEl.style.setProperty("aspect-ratio", "${c.w} / ${c.h}")
        srcEl.style.width = "${minOf(360.0, 216.0 * c.w / c.h).roundToInt()}px"   // a tall picture is not drawn taller than the 5 : 3 frame
        val prev = asCanvas(OWN_PREVIEW_SIDE, OWN_PREVIEW_SIDE) as HTMLElement
        prev.style.width = "100%"; prev.style.height = "100%"
        root.querySelector("#ownp-prev-c")?.appendChild(prev)
        fun scale(): Double = (asRect(srcEl).split(",")[2].toDoubleOrNull() ?: 360.0) / c.w
        fun paint() {
            val k = scale(); val b = c.box
            setStyleBox(boxEl, b.x * k, b.y * k, b.w * k, b.h * k)
            c.drawPreview(prev)
            onChange(c)
        }
        paint()
        asOnResize { if (crop === c) paint() }
        // Move the square, or take a corner and resize it with the opposite corner held (ArtworkCrop keeps it a square inside the picture).
        var start: CropBox = c.box; var sx = 0.0; var sy = 0.0
        asPointer(boxEl) { kind, x, y, _ ->
            when (kind) {
                "down" -> { start = c.box; sx = x; sy = y }
                "move" -> { c.box = ArtworkCrop.move(start, (x - sx) / scale(), (y - sy) / scale(), c.w, c.h); paint() }
            }
        }
        for (corner in listOf("tl", "tr", "bl", "br")) {
            val hdl = boxEl.querySelector("[data-h=$corner]") ?: continue
            asPointer(hdl) { kind, x, y, _ ->
                when (kind) {
                    "down" -> { start = c.box; sx = x; sy = y }
                    "move" -> {
                        val d = ((x - sx) / scale()).let { dx -> if (corner.endsWith("l")) -dx else dx }
                        val e = ((y - sy) / scale()).let { dy -> if (corner.startsWith("t")) -dy else dy }
                        c.box = ArtworkCrop.resize(start, start.w + maxOf(d, e), anchorRight = corner.endsWith("l"), anchorBottom = corner.startsWith("t"), c.w, c.h)
                        paint()
                    }
                }
            }
        }
    }
}

/** Sends [crop]'s 512 px JPEG as [id]'s photo; [done] is the HTTP status (0 when it could not be made or sent). */
private fun uploadOwnPhoto(id: Int, crop: OwnPhotoCrop, done: (Int) -> Unit) = crop.jpeg { blob -> if (blob == null) done(0) else putOwnPhoto(id, blob, done) }

// ── New person (from Add person) ──────────────────────────────────────────────────────────────────────────────────────────────────

/**
 * FR-11 — **New person**: a name and, if the owner likes, a photo cropped square in the browser. *Add and credit* makes the person (and sends the photo)
 * and hands the saved person to [onCredited]; nothing is listed until the server has answered. [onBack] returns to the Add person list.
 */
internal fun showNewOwnPerson(scope: CoroutineScope, name: String, onBack: () -> Unit, onCredited: (id: Int, name: String) -> Unit) {
    val o = overlay("""
        <div class="diff-modal" style="max-width:520px;">
          <div class="row center" style="margin-bottom:14px;"><button class="btn sm ghost" id="ownp-back">‹ Back</button><h4 style="margin:0 0 0 6px;">New person</h4><span class="spacer"></span><button class="btn sm ghost btn-ico" id="ownp-close" aria-label="Close">✕</button></div>
          <p class="hint" style="margin:0 0 12px;">A name and, if you like, a photo. They stay on this server and never go to TMDB.</p>
          <div class="field"><label for="ownp-name">Name</label><input id="ownp-name" class="input" style="width:100%;"></div>
          <div class="field" style="margin-top:14px;"><label>Photo <span class="ownp-opt">optional</span></label><div id="ownp-photo"></div></div>
          <div id="ownp-err" class="tiny" role="alert" style="color:var(--bad);margin-top:10px;"></div>
          <div class="row center" style="margin-top:18px;gap:8px;"><span class="spacer"></span><button class="btn ghost" id="ownp-cancel">Cancel</button><button class="btn primary" id="ownp-save">Add and credit</button></div>
        </div>""", "person-modal-overlay")
    (o.querySelector("#ownp-name") as? HTMLInputElement)?.let { it.value = name; it.focus() }
    val field = OwnPhotoField(o.querySelector("#ownp-photo") as HTMLElement) { }
    fun err(t: String) { (o.querySelector("#ownp-err") as? HTMLElement)?.textContent = t }
    o.querySelector("#ownp-back")?.addEventListener("click") { o.remove(); onBack() }
    o.querySelector("#ownp-close")?.addEventListener("click") { o.remove() }
    o.querySelector("#ownp-cancel")?.addEventListener("click") { o.remove() }
    var created: dev.jellystructure.model.OwnPerson? = null   // a person the server made on an earlier press, whose photo then failed
    o.querySelector("#ownp-save")?.addEventListener("click") {
        val typed = (o.querySelector("#ownp-name") as? HTMLInputElement)?.value?.trim().orEmpty()
        if (typed.isEmpty()) { err("Give them a name."); return@addEventListener }
        err("")
        scope.launch {
            val person = created ?: OwnPeopleApi.create(typed)
            if (person == null) { err("The server did not save them. Try again."); return@launch }
            created = person
            val crop = field.crop
            if (crop == null) { o.remove(); onCredited(person.id, person.name); return@launch }
            uploadOwnPhoto(person.id, crop) { status ->
                if (status in 200..299) { o.remove(); onCredited(person.id, person.name) }
                else err("${person.name.esc()} is saved, but the photo was not (${if (status == 0) "it could not be sent" else "the server said $status"}). Press again to retry, or add the photo later from Metadata › People.")
            }
        }
    }
}

// ── Metadata › People ─────────────────────────────────────────────────────────────────────────────────────────────────────────────

internal fun renderOwnPeopleTab(people: List<OwnPersonEntry>, bust: Int): String = buildString {
    append("""<p class="hint" style="margin:0 0 16px">Own people are family and friends who are not on TMDB. Credit them on a home video from its Cast &amp; crew tab. Their names and photos stay on this server: they are never sent to Jellyfin, TMDB or an AI, and a viewer sees a person only on a video that viewer can see.</p>""")
    append("""<div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:12px"><h3 style="font-size:.95rem;margin:0">Own people</h3><button id="ownp-new" class="btn sm">+ New person</button></div>""")
    if (people.isEmpty()) {
        append("""<p class="muted tiny">No own people yet.</p>""")
    } else {
        append("""<div class="ownp-list">""")
        for (p in people) {
            append("""<div class="card ownp-row" data-filter-name="${p.name.lowercase().esc()}" data-id="${p.id}">""")
            append(ownpFaceHtml(p.id, p.name, p.photo, 44, bust))
            append("""<span class="ownp-col"><span class="ownp-name">${p.name.esc()}</span><span class="tiny muted">${if (p.photo) "Photo" else "No photo"}</span></span>""")
            append("""<span class="badge info">${homeVideos(p.videos.size)}</span><span class="spacer"></span>""")
            append("""<button class="btn sm ghost" data-act="rename">Rename</button>""")
            if (p.photo) append("""<button class="btn sm ghost" data-act="photo">Change photo</button><button class="btn sm ghost" data-act="unphoto">Remove photo</button>""")
            else append("""<button class="btn sm ghost" data-act="photo">Add photo</button>""")
            append("""<button class="btn sm ghost usr-danger" data-act="delete">Delete</button></div>""")
        }
        append("</div>")
    }
    append("""<p id="metadata-filter-empty" class="muted tiny" style="display:none;margin-top:16px">No matches.</p>""")
}

/** Loads the list again and draws it: after every change the page shows what the server holds, never what it was told. */
internal fun loadOwnPeopleTab(content: HTMLElement, scope: CoroutineScope, bust: Int = 0) {
    scope.launch {
        val people = OwnPeopleApi.list()
        if (people == null) { content.innerHTML = """<p class="muted tiny">Could not load. <button class="btn sm ghost" id="ownp-retry">Retry</button></p>"""
            content.querySelector("#ownp-retry")?.addEventListener("click") { loadOwnPeopleTab(content, scope, bust) }; return@launch }
        content.innerHTML = renderOwnPeopleTab(people, bust)
        wireOwnPeopleTab(content, scope, people, bust)
    }
}

private fun wireOwnPeopleTab(content: HTMLElement, scope: CoroutineScope, people: List<OwnPersonEntry>, bust: Int) {
    fun reload(newBust: Int = bust) = loadOwnPeopleTab(content, scope, newBust)
    content.querySelector("#ownp-new")?.addEventListener("click") { showNameDialog(scope, "New person", "", "Add", { name -> OwnPeopleApi.create(name) != null }) { reload() } }
    val rows = content.querySelectorAll(".ownp-row")
    for (i in 0 until rows.length) {
        val row = rows.item(i) as? HTMLElement ?: continue
        val p = people.firstOrNull { it.id == row.getAttribute("data-id")?.toIntOrNull() } ?: continue
        row.querySelectorAll("[data-act]").let { btns ->
            for (j in 0 until btns.length) {
                val b = btns.item(j) as? HTMLElement ?: continue
                b.addEventListener("click") {
                    when (b.getAttribute("data-act")) {
                        "rename" -> showNameDialog(scope, "Rename", p.name, "Rename", { name -> OwnPeopleApi.rename(p.id, name) != null }) { reload() }
                        "photo" -> showPhotoDialog(scope, p) { reload(bust + 1) }
                        "unphoto" -> scope.launch { OwnPeopleApi.removePhoto(p.id); reload(bust + 1) }
                        "delete" -> showDeleteConfirm(scope, p) { reload() }
                    }
                }
            }
        }
    }
}

/** The one-field dialog for a new or a renamed person. [save] returns true when the server accepted it; the list reloads then. */
private fun showNameDialog(scope: CoroutineScope, title: String, name: String, verb: String, save: suspend (String) -> Boolean, onSaved: () -> Unit) {
    val o = overlay("""
        <div class="diff-modal" style="max-width:420px;">
          <div class="row center" style="margin-bottom:14px;"><h4 style="margin:0;">${title.esc()}</h4><span class="spacer"></span><button class="btn sm ghost btn-ico" id="ownp-close" aria-label="Close">✕</button></div>
          <div class="field"><label for="ownp-name">Name</label><input id="ownp-name" class="input" style="width:100%;"></div>
          <div id="ownp-err" class="tiny" role="alert" style="color:var(--bad);margin-top:10px;"></div>
          <div class="row center" style="margin-top:18px;gap:8px;"><span class="spacer"></span><button class="btn ghost" id="ownp-cancel">Cancel</button><button class="btn primary" id="ownp-save">${verb.esc()}</button></div>
        </div>""", "ownp-name-overlay")
    (o.querySelector("#ownp-name") as? HTMLInputElement)?.let { it.value = name; it.focus() }
    o.querySelector("#ownp-close")?.addEventListener("click") { o.remove() }
    o.querySelector("#ownp-cancel")?.addEventListener("click") { o.remove() }
    o.querySelector("#ownp-save")?.addEventListener("click") {
        val typed = (o.querySelector("#ownp-name") as? HTMLInputElement)?.value?.trim().orEmpty()
        val err = o.querySelector("#ownp-err") as? HTMLElement
        if (typed.isEmpty()) { err?.textContent = "Give them a name."; return@addEventListener }
        scope.launch {
            if (save(typed)) { o.remove(); onSaved() }
            else err?.textContent = "The server did not save that. Try again."
        }
    }
}

/** Change or add a photo from Metadata › People: the same crop as New person. */
private fun showPhotoDialog(scope: CoroutineScope, p: OwnPersonEntry, onSaved: () -> Unit) {
    val o = overlay("""
        <div class="diff-modal" style="max-width:520px;">
          <div class="row center" style="margin-bottom:14px;"><h4 style="margin:0;">${if (p.photo) "Change photo" else "Add photo"} · ${p.name.esc()}</h4><span class="spacer"></span><button class="btn sm ghost btn-ico" id="ownp-close" aria-label="Close">✕</button></div>
          <div id="ownp-photo"></div>
          <div id="ownp-err" class="tiny" role="alert" style="color:var(--bad);margin-top:10px;"></div>
          <div class="row center" style="margin-top:18px;gap:8px;"><span class="spacer"></span><button class="btn ghost" id="ownp-cancel">Cancel</button><button class="btn primary" id="ownp-save" disabled>Save photo</button></div>
        </div>""", "ownp-photo-overlay")
    val save = o.querySelector("#ownp-save") as? HTMLElement
    val field = OwnPhotoField(o.querySelector("#ownp-photo") as HTMLElement) { c -> if (c == null) save?.setAttribute("disabled", "") else save?.removeAttribute("disabled") }
    o.querySelector("#ownp-close")?.addEventListener("click") { o.remove() }
    o.querySelector("#ownp-cancel")?.addEventListener("click") { o.remove() }
    save?.addEventListener("click") {
        val crop = field.crop ?: return@addEventListener
        uploadOwnPhoto(p.id, crop) { status ->
            if (status in 200..299) { o.remove(); onSaved() }
            else (o.querySelector("#ownp-err") as? HTMLElement)?.textContent = "The photo was not saved (${if (status == 0) "it could not be sent" else "the server said $status"})."
        }
    }
}

/** FR-10 — Delete asks first, naming the videos that lose the person, and says the videos stay. */
private fun showDeleteConfirm(scope: CoroutineScope, p: OwnPersonEntry, onDeleted: () -> Unit) {
    val titles = p.videos.map { it.title }
    val where = when (titles.size) {
        0 -> "${p.name} is not credited on any video."
        1 -> "${p.name} is credited on ${titles[0]}. Deleting removes ${p.name} from it. The video stays."
        else -> "${p.name} is credited on ${titles.dropLast(1).joinToString(", ")} and ${titles.last()}. Deleting removes ${p.name} from all of them. The videos stay."
    }
    val q = if (titles.isEmpty()) "Delete ${p.name}?" else "Remove ${p.name} from ${videos(titles.size)}?"
    val o = overlay("""
        <div class="diff-modal" style="max-width:440px;" role="alertdialog" aria-labelledby="ownp-dq">
          <div class="row center" style="gap:12px;margin-bottom:12px">${ownpFaceHtml(p.id, p.name, p.photo, 44)}<h4 id="ownp-dq" style="margin:0;">${q.esc()}</h4></div>
          <p style="margin:0 0 8px;color:var(--ink-soft);font-size:.88rem;line-height:1.55">${where.esc()}</p>
          <div id="ownp-err" class="tiny" role="alert" style="color:var(--bad);"></div>
          <div class="row center" style="margin-top:18px;gap:8px;"><span class="spacer"></span><button class="btn ghost" id="ownp-cancel">Cancel</button><button class="btn bad" id="ownp-del">Delete ${p.name.esc()}</button></div>
        </div>""", "ownp-delete-overlay")
    o.querySelector("#ownp-cancel")?.addEventListener("click") { o.remove() }
    o.querySelector("#ownp-del")?.addEventListener("click") {
        scope.launch {
            if (OwnPeopleApi.delete(p.id)) { o.remove(); onDeleted() }
            else (o.querySelector("#ownp-err") as? HTMLElement)?.textContent = "The server did not delete them. Try again."
        }
    }
}
