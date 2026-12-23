package dev.jellystructure.ravilo.screen

import kotlinx.browser.document
import org.w3c.dom.HTMLElement

/**
 * DEB-5487 (FR-39, FR-41): where a page and its rails rest, and the one write that moves them.
 *
 * A Home feed, a channel's feed, a grid and the search results are one `.lane-page` that `#shell-body` no longer scrolls; a
 * rail is a `.rail-track` inside a clipping `.home-rail` / `.detail-rail`. Both move by an opacity-free `transform`
 * transition (FR-14), and each remembers the value it was last sent to in `data-ty` / `data-tx`. Layout (`offsetTop`,
 * `offsetLeft`) ignores transforms, so a tile's *resting* position is its layout position plus those remembered values:
 * that is what the D-pad and the image cap judge, never the middle of a transition.
 */
internal object ScreenLane {
    /** Where the focused row's tiles start, from the top of the screen (Android TV's `EdgeBand.HOME`, 124 dp at scale 2). */
    const val LINE_PX = 248.0
    /**
     * The gutter a rail keeps beside its focused tile, at the start and at the end (DEB-9862): the body's inset. A grown tile reaches
     * at most 32 px past its resting edge (an episode card, 640 px at 1.10), so the gutter is room for the grow as well.
     */
    const val GUTTER_PX = 96.0
    private const val TY = "data-ty"
    private const val TX = "data-tx"

    class Box(val left: Double, val top: Double, val width: Double, val height: Double) {
        val right get() = left + width
        val bottom get() = top + height
        val centerX get() = left + width / 2
        val centerY get() = top + height / 2
    }

    fun pageOf(element: HTMLElement): HTMLElement? {
        var node: HTMLElement? = element
        while (node != null) {
            if (node.classList.contains("lane-page")) return node
            node = node.parentElement as? HTMLElement
        }
        return null
    }

    fun trackOf(element: HTMLElement): HTMLElement? =
        (element.parentElement as? HTMLElement)?.takeIf { it.classList.contains("rail-track") }

    /** The rail [element] is in, looking no further up than [within]. */
    fun railOf(element: HTMLElement, within: HTMLElement): HTMLElement? {
        var node = element.parentElement as? HTMLElement
        while (node != null && node != within) {
            if (node.classList.contains("rail-track")) return node
            node = node.parentElement as? HTMLElement
        }
        return null
    }

    /** Where [element] rests, in the shell's (viewport) coordinates; a target outside a page is wherever it is drawn now. */
    fun restBox(element: HTMLElement, shell: HTMLElement): Box = Pass(shell).restBox(element)

    fun screenBox(element: HTMLElement): Box {
        val rect = element.getBoundingClientRect()
        return Box(rect.left, rect.top, rect.width, rect.height)
    }

    /**
     * DEB-9857: one pass of measuring. Every layout read (`offsetTop`, `offsetParent`, …) makes the engine check the whole
     * page first, so what a key press costs is how many it makes. Walking each tile's offset parents up to the shell reads
     * the same rail and the same page once per tile; a pass works out where an offset parent rests once and keeps it, so a
     * tile costs its own box and nothing else.
     *
     * A pass is good for one read of the page: nothing may move a page or a rail, or change the layout, while it is in use.
     * With [motion] the transforms the page and rails have been sent to are added (where things rest); without, it is the
     * bare layout.
     */
    class Pass(private val shell: HTMLElement, private val motion: Boolean = true) {
        private class Point(val x: Double, val y: Double)

        private val origins = HashMap<HTMLElement, Point?>()
        private val pages = HashMap<HTMLElement, HTMLElement?>()

        /** [ScreenLane.pageOf], kept for the pass by the element's parent: the tiles of a rail share theirs. */
        fun pageOf(element: HTMLElement): HTMLElement? {
            if (element.classList.contains("lane-page")) return element
            val parent = element.parentElement as? HTMLElement ?: return null
            if (!pages.containsKey(parent)) pages[parent] = ScreenLane.pageOf(parent)
            return pages[parent]
        }

        /** Where [element] rests, in the shell's (viewport) coordinates; a target outside a page is wherever it is drawn now. */
        fun restBox(element: HTMLElement): Box {
            if (pageOf(element) != null) layoutBox(element)?.let { return it }
            return screenBox(element)
        }

        /** [element]'s layout box up to the shell; null when its offset parents do not lead there (it is not drawn). */
        fun layoutBox(element: HTMLElement): Box? {
            if (element == shell) return Box(0.0, 0.0, element.offsetWidth.toDouble(), element.offsetHeight.toDouble())
            val x = element.offsetLeft
            val y = element.offsetTop
            val origin = origin(element.offsetParent as? HTMLElement ?: return null) ?: return null
            return Box(x + origin.x, y + origin.y, element.offsetWidth.toDouble(), element.offsetHeight.toDouble())
        }

        /** Where what [parent] holds is measured from: its own place, and with [motion] where it has been sent. */
        private fun origin(parent: HTMLElement): Point? {
            if (parent == shell) return ZERO
            if (origins.containsKey(parent)) return origins[parent]
            var x = parent.offsetLeft.toDouble()
            var y = parent.offsetTop.toDouble()
            if (motion) {
                if (parent.classList.contains("rail-track")) x += committed(parent, TX)
                if (parent.classList.contains("lane-page")) y += committed(parent, TY)
            }
            val above = (parent.offsetParent as? HTMLElement)?.let(::origin)
            val point = above?.let { Point(x + it.x, y + it.y) }
            origins[parent] = point
            return point
        }

        private companion object {
            val ZERO = Point(0.0, 0.0)
        }
    }

    /**
     * FR-39 and FR-41: send the page and the rail to where focusing [element] leaves them. One write each, so a press lands
     * once; a key pressed mid-move starts the next transition from where the last one is, and nothing queues.
     */
    fun settle(element: HTMLElement, shell: HTMLElement) {
        val page = pageOf(element)
        if (page != null) {
            val row = element.getAttribute("data-row")
            val onLine = (element.classList.contains("home-tile") || element.classList.contains("home-channel")) &&
                row != "browse-row-0" && row != "search-row-0"
            val top = if (onLine) Pass(shell, motion = false).layoutBox(element)?.top else null
            move(page, TY, "Y", if (top == null) 0.0 else minOf(0.0, LINE_PX - top))
        }
        trackOf(element)?.let { slide(element, it) }
    }

    /**
     * FR-41 (amended, DEB-9862): a rail moves only when the new tile would rest inside a gutter or past it, and then just far enough
     * to leave the gutter beside it, at the start and at the end alike.
     *
     * DEB-10292 (the title page's FR-7 point 4): a card that is text, not a target (the *Coming* card), still ends the row. At the
     * row's last (or first) target the rail's extent is that card's far edge, so the card is read whole beside the focused tile.
     */
    fun slide(element: HTMLElement, track: HTMLElement) {
        val rail = track.parentElement as? HTMLElement ?: return
        val width = rail.clientWidth.toDouble()
        val left = (track.offsetLeft + element.offsetLeft).toDouble()
        val size = element.offsetWidth.toDouble()
        val lead = edgeBefore(element, track)?.let { (track.offsetLeft + it.offsetLeft).toDouble() } ?: left
        val trail = edgeAfter(element, track)?.let { (track.offsetLeft + it.offsetLeft + it.offsetWidth).toDouble() } ?: (left + size)
        val next = railShift(left, size, lead, trail, committed(track, TX), width)
        move(track, TX, "X", next)
        // DEB-6551 (DEB-5640, FR-53): "The rail slides together with the tiles". An episode tile and its toggle are twins in two rails with the
        // same columns, so the twin's rail is sent to the same place, and a toggle is never left under a tile that is off screen.
        element.getAttribute("data-twin")?.let { document.getElementById(it) as? HTMLElement }?.let(::trackOf)
            ?.takeIf { it !== track }?.let { move(it, TX, "X", next) }
    }

    /** The first of the non-target cards that lead [element]'s row, when [element] is its first target; else null. */
    private fun edgeBefore(element: HTMLElement, track: HTMLElement): HTMLElement? {
        var node = track.firstElementChild as? HTMLElement
        val first = node
        while (node != null && node !== element) {
            if (node.classList.contains("shell-target")) return null
            node = node.nextElementSibling as? HTMLElement
        }
        return first?.takeIf { it !== element }
    }

    /** The last of the non-target cards that end [element]'s row, when [element] is its last target; else null. */
    private fun edgeAfter(element: HTMLElement, track: HTMLElement): HTMLElement? {
        var node = track.lastElementChild as? HTMLElement
        val last = node
        while (node != null && node !== element) {
            if (node.classList.contains("shell-target")) return null
            node = node.previousElementSibling as? HTMLElement
        }
        return last?.takeIf { it !== element }
    }

    /**
     * The rail's new translation. [left] and [size] are the focused tile's, [lead] and [trail] the row's extent beside it (equal to the
     * tile's own edges unless a non-target card leads or ends the row), [now] where the rail rests and [width] the clipping box's.
     * The focused tile always stays inside both gutters, whatever the extent asks.
     */
    internal fun railShift(left: Double, size: Double, lead: Double, trail: Double, now: Double, width: Double): Double {
        val most = width - GUTTER_PX - size - left
        val least = GUTTER_PX - left
        return when {
            lead + now < GUTTER_PX -> minOf(GUTTER_PX - lead, most)
            trail + now > width - GUTTER_PX -> maxOf(width - GUTTER_PX - trail, least)
            else -> now
        }
    }

    /** DEB-5695 (FR-59): where each of [mount]'s rails rests, by the row key its first tile carries (`data-row`), so a redraw can put them back. */
    fun railsOf(mount: HTMLElement): Map<String, Double> {
        val rails = mutableMapOf<String, Double>()
        val tracks = mount.getElementsByClassName("rail-track")
        for (index in 0 until tracks.length) {
            val track = tracks.item(index) as? HTMLElement ?: continue
            val row = (track.firstElementChild as? HTMLElement)?.getAttribute("data-row") ?: continue
            track.getAttribute(TX)?.toDoubleOrNull()?.let { rails[row] = it }
        }
        return rails
    }

    /** DEB-5695 (FR-59): sends the rail of [row] where it was, with no transition: a redraw is not a move. */
    fun restoreRail(mount: HTMLElement, row: String, value: Double) {
        val tracks = mount.getElementsByClassName("rail-track")
        for (index in 0 until tracks.length) {
            val track = tracks.item(index) as? HTMLElement ?: continue
            if ((track.firstElementChild as? HTMLElement)?.getAttribute("data-row") != row) continue
            track.setAttribute(TX, value.toString())
            track.style.transition = "none"
            track.style.transform = "translateX(${value}px)"
            track.getBoundingClientRect()
            track.style.transition = ""
        }
    }

    private fun committed(element: HTMLElement, attribute: String): Double = element.getAttribute(attribute)?.toDoubleOrNull() ?: 0.0

    /** A page or rail that has never been sent anywhere is drawn at its place with no transition: a redraw does not replay the move. */
    private fun move(element: HTMLElement, attribute: String, axis: String, value: Double) {
        val fresh = !element.hasAttribute(attribute)
        if (!fresh && committed(element, attribute) == value) return
        element.setAttribute(attribute, value.toString())
        if (fresh) element.style.transition = "none"
        element.style.transform = "translate$axis(${value}px)"
        if (fresh) {
            element.getBoundingClientRect()
            element.style.transition = ""
        }
    }
}
