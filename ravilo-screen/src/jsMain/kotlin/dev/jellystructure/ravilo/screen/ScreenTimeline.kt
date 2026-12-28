package dev.jellystructure.ravilo.screen

import dev.jellystructure.ravilo.i18n.t
import dev.jellystructure.shared.tv.HomeFeed
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.Person
import dev.jellystructure.shared.tv.RowKind
import dev.jellystructure.shared.tv.TileShape
import dev.jellystructure.shared.tv.TimelineFeed
import kotlinx.browser.document
import kotlinx.browser.localStorage
import org.w3c.dom.HTMLElement

/** FR-8 — the choice is kept in `localStorage` under `ravilo.screen.timeline.<collectionId>`. */
internal object LocalTimelineStorage : TimelineStorage {
    override fun read(channelId: String): String? = runCatching { localStorage.getItem(timelineStorageKey(channelId)) }.getOrNull()
    override fun write(channelId: String, value: String) { runCatching { localStorage.setItem(timelineStorageKey(channelId), value) } }
}

/**
 * DEB-11099 (DEB-11072 FR-8, FR-14, FR-15) — the Timeline page on Samsung: the TV page of `ravilo-ui` (FR-6, FR-7) in this client's DOM. A band is
 * a Home row (`.home-section` with a `.rail-track`), so Left/Right, Down-never-skips and the rail slide are [ScreenFocus]'s and [ScreenLane]'s as on
 * Home. The header's controls are targets in one row; an open list is an overlay whose keys the router hands to [ScreenTimelineState].
 */
internal class ScreenTimeline(private val home: ScreenHome, private val serverUrl: String) {
    /** Draws the page into [mount]; returns the id of the first tile (Continue watching, then the first band), else the Order control's. */
    fun render(feed: HomeFeed, timeline: TimelineFeed, state: ScreenTimelineState, mount: HTMLElement, language: String, collectionName: String, emptyLine: String): String {
        mount.textContent = ""
        val words = ScreenTimelineWords(language) { key, vars -> t(key, language, vars) }
        val page = node("div", "home-feed lane-page tl-page")
        mount.appendChild(page)
        val model = TimelinePageModel.build(feed, timeline, state, language, collectionName, words.noPeople)
        if (model.empty) {
            page.appendChild(label("p", "browse-empty", emptyLine))
            return ORDER_ID
        }
        page.appendChild(header(model, state, words, collectionName))
        var firstTile: String? = null
        var row = 0
        if (model.continueRow.isNotEmpty()) {
            val section = node("section", "home-section home-content-row")
            section.appendChild(label("h2", "home-heading", feed.rows.firstOrNull { it.kind == RowKind.CONTINUE && it.items.isNotEmpty() }?.title.orEmpty()))
            section.appendChild(rail(model.continueRow, row, words, showCaption = false) { if (firstTile == null) firstTile = it })
            page.appendChild(section)
            row++
        }
        if (model.bands.isEmpty() && state.picked.isNotEmpty()) {
            page.appendChild(label("p", "tl-nomatch", words.noMatch))
        }
        if (model.onThisDay.isNotEmpty()) {
            val section = node("section", "home-section home-content-row")
            val head = node("div", "tl-band-h")
            head.appendChild(label("b", "", words.onThisDay))
            head.appendChild(label("span", "", "· ${words.count(model.onThisDay.size)}"))
            section.appendChild(head)
            val ago = model.onThisDay.associate { it.card.id to words.yearsAgo(it.yearsAgo) }
            section.appendChild(rail(model.onThisDay.map { it.card }, row, words, showCaption = true, captionOf = { ago.getValue(it.id) }) { if (firstTile == null) firstTile = it })
            page.appendChild(section)
            row++
        }
        for (band in model.bands) {
            val section = node("section", "home-section home-content-row")
            val head = node("div", "tl-band-h")
            band.person?.let { head.appendChild(face(it)) }
            head.appendChild(label("b", "", words.heading(band)))
            head.appendChild(label("span", "", "· ${words.count(band.cards.size)}"))
            section.appendChild(head)
            section.appendChild(rail(band.cards, row, words, showCaption = true) { if (firstTile == null) firstTile = it })
            page.appendChild(section)
            row++
        }
        state.open?.let { page.appendChild(list(it, timeline, model, state, words)) }
        return firstTile ?: ORDER_ID
    }

    private fun header(model: TimelinePageModel, state: ScreenTimelineState, words: ScreenTimelineWords, name: String): HTMLElement {
        val head = node("div", "tl-hdr")
        head.appendChild(label("h1", "", name))
        head.appendChild(chip(ORDER_ID, "${words.order}: ${words.orderName(model.view.order)}"))
        head.appendChild(chip(GROUP_ID, "${words.group}: ${words.groupName(model.view.group)}"))
        if (model.peopleOffered) {
            val people = chip(PEOPLE_ID, "")
            val summary = words.peopleSummary(model.pickedPeople)
            if (summary == null) people.textContent = "${words.people} ▾"
            else {
                people.classList.add("picked")
                val faces = node("span", "tl-faces")
                model.pickedPeople.take(4).forEach { faces.appendChild(face(it)) }
                people.appendChild(faces)
                people.appendChild(label("span", "tl-chip-text", summary))
            }
            head.appendChild(people)
            if (state.picked.isNotEmpty()) head.appendChild(chip(CLEAR_ID, "✕ ${words.clear}").also { it.classList.add("tl-clear") })
        }
        return head
    }

    private fun chip(id: String, text: String): HTMLElement = node("div", "shell-target tl-chip").also {
        it.id = id
        it.setAttribute("data-row", CONTROLS_ROW)
        it.setAttribute("tabindex", "-1")
        if (text.isNotEmpty()) it.textContent = if (id == ORDER_ID || id == GROUP_ID) "$text ▾" else text
    }

    private fun rail(cards: List<MediaCard>, row: Int, words: ScreenTimelineWords, showCaption: Boolean, captionOf: (MediaCard) -> String = words::caption, onTile: (String) -> Unit): HTMLElement {
        val rail = node("div", "home-rail")
        val track = node("div", "rail-track")
        rail.appendChild(track)
        cards.forEachIndexed { index, card ->
            val id = tileId(row, index)
            val tile = home.tile(card, id, "tl-row-$row", TileShape.LANDSCAPE, showProgress = !showCaption)
            if (showCaption) tile.appendChild(label("div", "tile-sub tl-cap", captionOf(card)))
            track.appendChild(tile)
            onTile(id)
        }
        return rail
    }

    /** A person's circle: their photo, else their first letter. An `<i>`, as the design draws it. */
    private fun face(person: Person): HTMLElement {
        val circle = node("i", "tl-face")
        val url = person.imageUrl?.takeIf { it.isNotBlank() }
        if (url == null) {
            circle.classList.add("ini")
            circle.textContent = person.name.trim().take(1).uppercase()
        } else {
            val img = node("img", "")
            img.setAttribute("src", if (url.startsWith("/")) serverUrl.trimEnd('/') + url else url)
            img.setAttribute("alt", "")
            circle.appendChild(img)
        }
        return circle
    }

    /** FR-7 — an open list: Browse's sort list with a ✓ on the chosen value, People's rows with a face, name and count. */
    private fun list(control: TimelineControl, timeline: TimelineFeed, model: TimelinePageModel, state: ScreenTimelineState, words: ScreenTimelineWords): HTMLElement {
        val pop = node("div", if (control == TimelineControl.PEOPLE) "tl-pick" else "fpop tl-list")
        val anchor = document.getElementById(controlId(control)) as? HTMLElement
        pop.style.left = "${anchor?.offsetLeft ?: 96}px"
        pop.style.top = "${(anchor?.offsetTop ?: 0) + (anchor?.offsetHeight ?: 64) + 8}px"
        words.choices(control, timeline, model.view, state.pending).forEachIndexed { index, choice ->
            val rowEl = node("div", "shell-target " + if (control == TimelineControl.PEOPLE) "tl-pick-row" else "opt")
            rowEl.id = optionId(index)
            rowEl.setAttribute("data-row", LIST_ROW)
            rowEl.setAttribute("data-key", choice.key)
            rowEl.setAttribute("tabindex", "-1")
            if (choice.selected) rowEl.classList.add("on")
            rowEl.appendChild(label("span", "mk", if (choice.selected) "✓" else ""))
            choice.person?.let { rowEl.appendChild(face(it)) }
            if (control == TimelineControl.PEOPLE) {
                rowEl.appendChild(label("b", "", choice.label))
                rowEl.appendChild(label("small", "", words.count(choice.count)))
            } else {
                val text = node("span", "opt-text")
                text.appendChild(label("span", "opt-name", choice.label))
                choice.sample?.let { text.appendChild(label("span", "tl-sample", it)) }
                rowEl.appendChild(text)
            }
            pop.appendChild(rowEl)
        }
        return pop
    }

    private fun node(tag: String, className: String): HTMLElement =
        (document.createElement(tag) as HTMLElement).also { it.className = className }

    private fun label(tag: String, className: String, value: String): HTMLElement = node(tag, className).also { it.textContent = value }

    companion object {
        const val ORDER_ID = "tl-order"
        const val GROUP_ID = "tl-group"
        const val PEOPLE_ID = "tl-people"
        const val CLEAR_ID = "tl-clear"
        const val CONTROLS_ROW = "tl-controls"
        const val LIST_ROW = "tl-list"

        fun tileId(row: Int, tile: Int) = "tl-row-$row-tile-$tile"
        fun optionId(index: Int) = "tl-opt-$index"
        fun controlId(control: TimelineControl) = when (control) {
            TimelineControl.ORDER -> ORDER_ID; TimelineControl.GROUP -> GROUP_ID; TimelineControl.PEOPLE -> PEOPLE_ID
        }
        fun controlOf(id: String): TimelineControl? = when (id) {
            ORDER_ID -> TimelineControl.ORDER; GROUP_ID -> TimelineControl.GROUP; PEOPLE_ID -> TimelineControl.PEOPLE; else -> null
        }
    }
}
