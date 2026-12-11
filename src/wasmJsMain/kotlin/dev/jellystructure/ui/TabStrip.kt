package dev.jellystructure.ui

import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement

/**
 * DEB-8242 (FR-4) — a `.tabs2` strip at ≤ 640 px is one line that scrolls sideways (app.css), and two things in it cannot be CSS: the
 * active tab has to be in view when the page paints, and each edge fades only while there is more strip past it.
 *
 * `scrollLeft`, never `scrollIntoView`: `scrollIntoView` scrolls every ancestor that needs it, the page included, and on the album at
 * 375 × 667 it opened the page half way down the cover. Above 640 px the strip wraps, never overflows, and nothing here moves.
 */
internal fun wireTabStrip(strip: Element?) {
    val el = strip as? HTMLElement ?: return
    if (el.getAttribute("data-fades") == null) {
        el.setAttribute("data-fades", "1")
        el.addEventListener("scroll") { updateTabStripFades(el) }
        if (!tabStripResizeWired) {
            tabStripResizeWired = true
            // A turned phone changes how much of the strip fits; the strips on the page are the only ones that can be stale.
            window.addEventListener("resize") {
                val strips = document.querySelectorAll(".tabs2[data-fades]")
                for (i in 0 until strips.length) (strips.item(i) as? HTMLElement)?.let { updateTabStripFades(it) }
            }
        }
    }
    val on = el.querySelector(".on") as? HTMLElement
    if (on != null && el.scrollWidth > el.clientWidth) {
        val offset = on.getBoundingClientRect().left - el.getBoundingClientRect().left + el.scrollLeft
        el.scrollLeft = offset - (el.clientWidth - on.offsetWidth) / 2.0
    }
    updateTabStripFades(el)
}

private var tabStripResizeWired = false

/** `more-l` while there is strip to the left, `more-r` while there is strip to the right (1 px of slack for sub-pixel layouts). */
private fun updateTabStripFades(el: HTMLElement) {
    el.classList.toggle("more-l", el.scrollLeft > 1.0)
    el.classList.toggle("more-r", el.scrollLeft < el.scrollWidth - el.clientWidth - 1.0)
}
