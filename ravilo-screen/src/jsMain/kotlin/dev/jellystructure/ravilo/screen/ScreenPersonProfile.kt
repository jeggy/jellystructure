package dev.jellystructure.ravilo.screen

import dev.jellystructure.ravilo.i18n.t
import dev.jellystructure.shared.tv.PersonProfile
import kotlinx.browser.document
import kotlinx.datetime.LocalDate
import org.w3c.dom.HTMLElement
import kotlin.math.floor
import kotlin.math.round

/**
 * DEB-8825 (DEB-8652, FR-5's TV amendment, FR-1, FR-2, FR-4, FR-6, FR-7) — the person page's profile on Tizen: C · Header photo. The line
 * holds a 70 × 104 px portrait before the name and a *More* pill after it ([photo], [more]); *More* opens a centred panel with the 220 × 330 px
 * portrait, the facts and the whole biography ([open]). Tizen draws it at the canvas px directly, with a flat scrim, a 1 px hairline instead of
 * a shadow, and nothing its Chromium 47 floor lacks (`screen.css`, *person-*).
 *
 * [carriedUrl] is the photo the face already drew (TMDB `w185`), which is all the line needs; the panel's larger box loads the profile's `h632` over
 * it. A person with neither gets their initial on the cast face's plate.
 */
internal class ScreenPersonProfile(private val name: String, private val carriedUrl: String?) {
    /** FR-6 — null until the answer lands and for every way of not having one (a `404`, an older server, a failed read): the page then shows only what it was carried. */
    var profile: PersonProfile? = null
        private set
    private var moreNode: HTMLElement? = null
    private var panel: HTMLElement? = null
    private var bio: HTMLElement? = null
    private var closeNode: HTMLElement? = null
    private var body: HTMLElement? = null
    private var factsNode: HTMLElement? = null

    /** The line pitch the engine really draws in the biography, in px; [LINE_PX] until the panel is open and a probe has measured it. */
    private var pitch = LINE_PX

    val isOpen: Boolean get() = panel != null

    /** FR-5 — *More* is drawn only when the panel has something to show: a biography or a life date. A person with neither has a line and no control. */
    val hasMore: Boolean get() = profile?.let { it.biography?.isNotBlank() == true || personFacts(it, ScreenLanguage.lang).isNotEmpty() } == true

    /** The profile's answer, or null for every way of not having one. */
    fun arrived(answer: PersonProfile?) {
        profile = answer
        // DEB-11618 (FR-68) — an answer that lands while the panel is open redraws it: a panel opened a moment before the Danish answer must not keep the English one.
        if (answer != null) panel?.let { redraw(answer) }
    }

    /**
     * One photo box, sized by its class (`person-photo` on the line, `person-panel-photo` in the panel): the carried picture, and in the panel the profile's
     * sharper one over it in the same box. With neither, the initial.
     */
    fun photo(className: String, sharpToo: Boolean = false): HTMLElement {
        val box = node("div", className)
        val sharp = if (sharpToo) profile?.imageUrl?.takeIf { it.isNotBlank() && it != carriedUrl } else null
        // The initial sits under the pictures: it shows for a person with none and for one whose picture fails (FR-1).
        box.appendChild(node("span", "person-initial").also { it.textContent = name.trim().take(1) })
        carriedUrl?.let { box.appendChild(image(it)) }
        sharp?.let { box.appendChild(image(it)) }
        return box
    }

    /** The pill after the name: the line's one focus stop (FR-5), reached with Up from the grid. */
    fun more(): HTMLElement {
        moreNode?.let { it.textContent = t("music.more", ScreenLanguage.lang); return it }   // DEB-9863 — a kept pill reads in the language now on screen
        val pill = node("div", "shell-target person-more")
        pill.id = MORE_ID
        pill.setAttribute("data-row", "person-more")
        pill.setAttribute("tabindex", "-1")
        pill.textContent = t("music.more", ScreenLanguage.lang)
        moreNode = pill
        return pill
    }

    /** The panel over the shell: the portrait, the name, the facts, the whole biography, and *Close*, which takes focus (FR-5). */
    fun open(shell: HTMLElement): HTMLElement? {
        val answer = profile ?: return null
        if (panel != null) return closeNode
        val lang = ScreenLanguage.lang
        val scrim = node("div", "person-scrim")
        scrim.id = PANEL_ID
        val box = node("div", "person-panel")
        box.appendChild(photo("person-panel-photo", sharpToo = true))
        val body = node("div", "person-panel-body")
        body.appendChild(node("div", "person-panel-name").also { it.textContent = name })
        val text = node("div", "person-panel-bio")
        body.appendChild(text)
        val close = node("div", "shell-target person-close")
        close.id = CLOSE_ID
        close.setAttribute("data-row", "person-close")
        close.setAttribute("tabindex", "-1")
        close.textContent = t("action.close", lang)
        body.appendChild(close)
        box.appendChild(body)
        scrim.appendChild(box)
        shell.appendChild(scrim)
        panel = scrim
        bio = text
        closeNode = close
        this.body = body
        drawFacts(answer, lang)
        drawBio(text, answer)
        wholeLines(text)
        return close
    }

    /** DEB-11618 (FR-68) — the open panel's facts, biography and *Close* drawn again from [answer]; focus stays on *Close* and the text is sized and scrolled to the top again. */
    private fun redraw(answer: PersonProfile) {
        val text = bio ?: return
        val lang = ScreenLanguage.lang
        drawFacts(answer, lang)
        drawBio(text, answer)
        closeNode?.textContent = t("action.close", lang)
        text.scrollTop = 0.0
        text.style.height = ""
        text.style.flex = ""
        wholeLines(text)
    }

    /** The facts block before the biography, replaced; none for a person with no life date. */
    private fun drawFacts(answer: PersonProfile, lang: String) {
        val body = body ?: return
        factsNode?.let { body.removeChild(it) }
        factsNode = null
        val facts = personFacts(answer, lang)
        if (facts.isEmpty()) return
        val lines = node("div", "person-panel-facts")
        facts.forEach { line -> lines.appendChild(node("div", "person-panel-fact").also { it.textContent = line }) }
        body.insertBefore(lines, bio)
        factsNode = lines
    }

    private fun drawBio(text: HTMLElement, answer: PersonProfile) {
        while (text.firstChild != null) text.removeChild(text.firstChild!!)
        // Paragraphs are TMDB's own blank-line breaks.
        answer.biography?.split("\n\n")?.map { it.trim() }?.filter { it.isNotEmpty() }?.forEach { paragraph ->
            text.appendChild(node("p", "person-panel-para").also { it.textContent = paragraph })
        }
    }

    /**
     * FR-5 (DEB-8967, DEB-9009) — the text area is a whole number of lines tall, so the last line at rest is never cut through its glyphs just above
     * *Close*. Tizen 5.0's engine (Chromium 63) lays a line out at an integer pitch: `line-height: 33.6px` draws 33 px, so nothing here may assume
     * 33.6. The pitch is measured from ten laid-out lines, then held as the line height and as the paragraph gap, so every line, every gap and the
     * area itself are multiples of the one number. The flex layout has already shrunk the area to what the panel's 920 px leaves; that is rounded
     * down to a line boundary and held.
     */
    private fun wholeLines(text: HTMLElement) {
        pitch = measuredPitch(text)
        text.style.lineHeight = "${pitch}px"
        val paras = text.children
        for (i in 1 until paras.length) (paras.item(i) as? HTMLElement)?.style?.marginTop = "${pitch}px"
        val lines = linesShown(text)
        text.style.height = "${lines * pitch}px"
        text.style.flex = "none"
    }

    /** Ten lines in a block of the text's own font and line height, divided by ten: what the engine draws a line at, whatever it rounds to. */
    private fun measuredPitch(text: HTMLElement): Double {
        val probe = node("div", "")
        probe.style.margin = "0"
        probe.style.padding = "0"
        probe.innerHTML = List(PROBE_LINES) { "x" }.joinToString("<br>")
        text.appendChild(probe)
        val height = probe.getBoundingClientRect().height
        text.removeChild(probe)
        return (height / PROBE_LINES).takeIf { it > 0.0 } ?: LINE_PX
    }

    private fun linesShown(text: HTMLElement): Int = floor(text.getBoundingClientRect().height / pitch + 0.02).toInt()

    /**
     * Down and Up scroll a long biography by whole lines (FR-5): [SCROLL_STEP_LINES] of them, or one fewer than the text area shows when it is
     * shorter. The text is `overflow: hidden`, so nothing but this moves it. Tizen 5.0's engine keeps `scrollTop` whole and draws a line at a whole
     * px, so a stop is a multiple of the measured [pitch] (33 px there) rounded to the pixel.
     */
    fun scroll(direction: Int) {
        val text = bio ?: return
        val step = SCROLL_STEP_LINES.coerceAtMost(linesShown(text) - 1).coerceAtLeast(1)
        val line = round(text.scrollTop / pitch) + direction * step
        text.scrollTop = round(line * pitch).coerceIn(0.0, (text.scrollHeight - text.clientHeight).toDouble().coerceAtLeast(0.0))
    }

    fun close() {
        panel?.let { scrim -> scrim.parentNode?.removeChild(scrim) }
        panel = null
        bio = null
        closeNode = null
        body = null
        factsNode = null
    }

    /** A photo: hidden until it has loaded, gone if it fails, so a missing picture is the initial and never a broken-image mark. */
    private fun image(url: String): HTMLElement {
        val img = document.createElement("img") as HTMLElement
        img.className = "person-img"
        img.setAttribute("alt", "")
        img.addEventListener("load", { img.classList.add("loaded") })
        img.addEventListener("error", { img.parentNode?.removeChild(img) })
        img.setAttribute("src", url)
        return img
    }

    private fun node(tag: String, className: String): HTMLElement =
        (document.createElement(tag) as HTMLElement).also { it.className = className }

    companion object {
        const val MORE_ID = "person-more"
        const val CLOSE_ID = "person-close"
        const val PANEL_ID = "person-panel"
        /** 21 px x 1.6 (`.person-panel-bio` in `screen.css`): what a modern engine draws, and the fallback when the pitch cannot be measured. Tizen 5.0 draws 33. */
        private const val LINE_PX = 33.6
        private const val PROBE_LINES = 10
        private const val SCROLL_STEP_LINES = 5
    }
}

/**
 * FR-2, FR-7 — the life facts as the viewer's language writes them: *Born 14 March 1981*, *Født 14. marts 1981*, *f. 14. mars 1981*, and for a
 * person who has died both lines, the died line with the age at death. Mirrors `ravilo-ui`'s `personFacts` (DEB-8695), which this module does
 * not depend on; the keys are the same, so the three languages read the same on every client. A bare year or a malformed date is not a date.
 */
internal fun personFacts(profile: PersonProfile?, lang: String): List<String> {
    if (profile == null) return emptyList()
    val birth = wholeDate(profile.birthday)
    val death = wholeDate(profile.deathday)
    val born = birth?.let { b ->
        val line = t("person.born", lang, mapOf("date" to personDateText(b, lang)))
        // The place is TMDB's own wording, never translated; it follows the date after a `·` and has no line of its own.
        val place = profile.placeOfBirth?.trim()?.takeIf { it.isNotEmpty() }
        if (place != null) "$line · $place" else line
    }
    val died = death?.let { d ->
        val date = personDateText(d, lang)
        val age = birth?.let { ageAt(it, d) }
        if (age != null) t("person.died_aged", lang, mapOf("date" to date, "age" to age.toString()))
        else t("person.died", lang, mapOf("date" to date))
    }
    return listOfNotNull(born, died)
}

private fun wholeDate(iso: String?): LocalDate? =
    iso?.trim()?.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

/** *14 March 1981* · *14. marts 1981*: `person.date` with the full month name from `person.month.<n>`. */
internal fun personDateText(date: LocalDate, lang: String): String =
    t("person.date", lang, mapOf(
        "day" to date.day.toString(),
        "month" to t("person.month.${date.month.ordinal + 1}", lang),
        "year" to date.year.toString(),
    ))

/** Whole years from [birth] to [at]; null when [at] is before [birth] (a date TMDB got wrong is not shown as a negative age). */
internal fun ageAt(birth: LocalDate, at: LocalDate): Int? {
    if (at < birth) return null
    val beforeBirthday = at.month.ordinal < birth.month.ordinal ||
        (at.month.ordinal == birth.month.ordinal && at.day < birth.day)
    return at.year - birth.year - if (beforeBirthday) 1 else 0
}
