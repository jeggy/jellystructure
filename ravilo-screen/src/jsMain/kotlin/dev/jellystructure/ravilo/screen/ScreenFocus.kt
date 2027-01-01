package dev.jellystructure.ravilo.screen

import kotlinx.browser.document
import org.w3c.dom.HTMLCollection
import org.w3c.dom.HTMLElement

/**
 * FR-4's single visible target, spatial arrows and per-route row memory, and where the page and rails rest (DEB-5487, FR-39,
 * FR-41). Arrows are judged on resting positions ([ScreenLane.restBox]), so a key pressed mid-move goes where the last one was
 * going.
 */
internal class ScreenFocus(
    private val root: () -> HTMLElement,
    private val route: () -> ScreenRouteEntry,
    private val onFocus: (HTMLElement) -> Unit = {},
) {
    init {
        // FR-42: the image cap is judged where a move rests, so a move that has finished trims what it left behind.
        document.addEventListener("transitionend", { event ->
            val moved = event.target as? HTMLElement
            if (moved != null && (moved.classList.contains("rail-track") || moved.classList.contains("lane-page"))) {
                (document.getElementById(route().focusId) as? HTMLElement)?.let(onFocus)
            }
            // DEB-10104 (DEB-9839, FR-11): a title's hero folding or unfolding moves everything under it by 410 px over 250 ms, and a focus that scrolled
            // while it moved judged the old place. Once it has stopped, the focused target is brought into view again, from where it now rests.
            if (moved != null && moved.classList.contains("detail-under")) {
                (document.getElementById(route().focusId) as? HTMLElement)?.takeIf { isTarget(it) }?.let(::focus)
            }
        })
    }

    fun refocus() {
        val current = route()
        val target = targetOf(current.focusId) ?: targets().let { visible ->
            visible.firstOrNull { it.id == "shell-page-target" }
                ?: visible.firstOrNull { it.getAttribute("data-row") != "bar" && it.id != ScreenPersonProfile.MORE_ID }   // DEB-8825: a person page lands on its grid, not on *More*
                ?: visible.firstOrNull()
        }
        if (target != null) focus(target)
    }

    fun focus(element: HTMLElement) {
        // DEB-9857: the ring leaves the target that had it and goes to this one; no other target on the page is read or written.
        val marked = root().querySelectorAll(".shell-target.focused")
        for (index in 0 until marked.length) {
            val target = marked.item(index) as? HTMLElement ?: continue
            if (target != element && drawn(target)) target.classList.remove("focused")
        }
        if (isTarget(element)) element.classList.add("focused")
        val current = route()
        current.focusId = element.id
        element.getAttribute("data-row")?.let { current.rowFocus[it] = element.id }
        // DEB-5651 (FR-53): an episode tile and the toggle under it are twins, so Up/Down between the two rows lands on the one beside it, not on the row's older pick.
        element.getAttribute("data-twin")?.let { twin -> document.getElementById(twin)?.getAttribute("data-row")?.let { current.rowFocus[it] = twin } }
        val shell = root()
        val body = shell.querySelector("#shell-body") as? HTMLElement
        val laneOn = body?.firstElementChild?.classList?.contains("lane-page") == true
        if (body != null) {
            body.classList.toggle("lane", laneOn)
            if (laneOn) body.scrollTop = 0.0
        }
        val restFrom = body?.scrollTop ?: 0.0
        // Chromium 63 (Tizen 5.0) ignores preventScroll, so a page or rail the move owns is put back after the native scroll.
        element.asDynamic().focus(js("({preventScroll: true})"))
        val track = ScreenLane.trackOf(element)
        if (laneOn) body?.scrollTop = 0.0
        (track?.parentElement as? HTMLElement)?.scrollLeft = 0.0
        if (ScreenLane.pageOf(element) != null) {
            ScreenLane.settle(element, shell)
        } else if (track != null) {
            // A title's page keeps its native vertical scroll (FR-39); its episode rail slides like any other (FR-41).
            ScreenLane.slide(element, track)
            (track.parentElement as? HTMLElement)?.scrollIntoView(false)
        } else if (body != null && body.classList.contains("settings") && body.contains(element)) {
            // DEB-9859 (FR-11): Settings rests by its own rule, so About, which holds no target, is shown under the last one.
            body.scrollTop = restFrom
            ScreenSettings.rest(element, body)
        } else if (body != null && element.classList.contains("detail-xcard")) {
            // DEB-11676 (DEB-11501, FR-7): the Extras grid rests by its own rule, a section's heading travelling with its first row.
            restExtraCard(element, body)
        } else if (body != null && element.classList.contains("detail-grid-item") && element.hasAttribute("data-xsec")) {
            // DEB-11816 (DEB-11800, FR-5): the Collection grid rests as the Extras grid does, a collection's heading travelling with its first row.
            restCollectionTile(element, body)
        } else if (body != null && element.classList.contains("detail-grid-item")) {
            // DEB-10873 (DEB-10830, FR-24): a title's grid rests by its own rule, the focused row wholly in the window, 24 px clear of the foot going down.
            restGridItem(element, body)
        } else {
            // DEB-10873 (FR-24): a tab is where a grid's page comes back to, so the page goes back to its top (the tab row sits under the folded hero).
            if (body != null && element.getAttribute("data-row") == "tabs" && body.scrollTop > 0) body.scrollTop = 0.0
            element.scrollIntoView(false)
        }
        onFocus(element)
    }

    /**
     * DEB-10873 (DEB-10830, FR-24) — the page's scroll for a focused grid item: none while it is wholly inside the window (from the tab row, or the page's
     * top once that has scrolled away, to the page's foot), going down just far enough to leave 24 px clear of the foot, going up just far enough to bring its
     * top to the window's. The first row rests the page at its top, with the tab row above it.
     */
    private fun restGridItem(element: HTMLElement, body: HTMLElement) {
        if (element.getAttribute("data-grid-row") == "0") { body.scrollTop = 0.0; return }
        val view = body.getBoundingClientRect()
        val box = element.getBoundingClientRect()
        val tabsBottom = (body.querySelector(".detail-tabs") as? HTMLElement)?.getBoundingClientRect()?.bottom ?: view.top
        body.scrollTop += gridScrollDelta(box.top, box.bottom, maxOf(view.top, tabsBottom), view.bottom)
    }

    /**
     * DEB-11816 (DEB-11800, FR-5) — the page's scroll for a focused Collection tile: the tab's very first row rests the page at its top; focus entering a later
     * collection (its first row) brings that collection's heading to the window's top, so a heading is never left behind its row; any other row rests as a
     * grid's does, wholly in the window, 24 px clear of the foot going down.
     */
    private fun restCollectionTile(element: HTMLElement, body: HTMLElement) {
        val first = element.getAttribute("data-xrow") == "0"
        if (first && element.getAttribute("data-xsec") == "0") { body.scrollTop = 0.0; return }
        val view = body.getBoundingClientRect()
        val tabsBottom = (body.querySelector(".detail-tabs") as? HTMLElement)?.getBoundingClientRect()?.bottom ?: view.top
        val windowTop = maxOf(view.top, tabsBottom)
        val heading = if (first) element.parentElement?.parentElement?.querySelector(".collection-heading") as? HTMLElement else null
        if (heading != null) { body.scrollTop += heading.getBoundingClientRect().top - windowTop; return }
        val box = element.getBoundingClientRect()
        body.scrollTop += gridScrollDelta(box.top, box.bottom, windowTop, view.bottom)
    }

    /**
     * DEB-11676 (DEB-11501, FR-7) — the page's scroll for a focused Extras card. Focus entering a section (its first row) scrolls so that the section's
     * heading is at the window's top, even past the end of the content (the last section has room for it, `screen.css`): a heading is never left behind
     * its row. The very first row of the tab rests the page at its top, with the tab row above it. Any other row rests as a grid's does: wholly in the
     * window, 24 px clear of the foot going down.
     */
    private fun restExtraCard(element: HTMLElement, body: HTMLElement) {
        val first = element.getAttribute("data-xrow") == "0"
        if (first && element.getAttribute("data-xsec") == "0") { body.scrollTop = 0.0; return }
        val view = body.getBoundingClientRect()
        val tabsBottom = (body.querySelector(".detail-tabs") as? HTMLElement)?.getBoundingClientRect()?.bottom ?: view.top
        val windowTop = maxOf(view.top, tabsBottom)
        val heading = if (first) element.parentElement?.parentElement?.querySelector(".extras-heading") as? HTMLElement else null
        if (heading != null) { body.scrollTop += heading.getBoundingClientRect().top - windowTop; return }
        val box = element.getBoundingClientRect()
        body.scrollTop += gridScrollDelta(box.top, box.bottom, windowTop, view.bottom)
    }

    /**
     * DEB-9857: a press measures the targets it can land on, not every target of the page. Left and Right stay in the row, so
     * only the row is measured. Up and Down measure each rail's box first, and a rail's tiles only when that box says one of
     * them can be in the nearest band; a Home of forty rows costs a press what a Home of four does. The pick is the one the
     * rules below always made.
     */
    fun move(dx: Int, dy: Int) {
        val current = targetOf(route().focusId) ?: return
        val shell = root()
        val pass = ScreenLane.Pass(shell)
        val from = pass.restBox(current)
        val fx = from.centerX
        val fy = from.centerY
        val currentRow = current.getAttribute("data-row")
        val nodes = shell.getElementsByClassName("shell-target")
        // Up/Down leaves the row: a neighbour whose centre is only a pixel or two lower (cast faces whose labels differ in height)
        // is the same row, not the one below (DEB-5649).
        fun directional(rect: ScreenLane.Box) = rect.width > 0 && rect.height > 0 &&
            (dx == 0 || (rect.centerX - fx) * dx > 0) && (dy == 0 || (rect.centerY - fy) * dy > BAND_TOLERANCE_PX)
        val rows = route().rowFocus
        // DEB-9858 (FR-66): a grid's rows are one lattice, so Up/Down inside it keeps the column: a row's remembered tile is a rail's rule.
        val grid = gridOf(current)
        // DEB-6551 (DEB-5640, FR-53): "Up returns to the tile above it" — a tile and its toggle are twins, so Up/Down between the two rows goes to
        // the twin itself, never to whichever tile the distance happens to favour.
        if (dy != 0 && dx == 0) {
            current.getAttribute("data-twin")?.let(::targetOf)?.takeIf { it != current && directional(pass.restBox(it)) }?.let {
                focus(it)
                return
            }
        }
        val candidates = if (dx != 0) {
            val row = mutableListOf<Reach>()
            for (index in 0 until nodes.length) {
                val candidate = nodes.item(index) as? HTMLElement ?: continue
                if (candidate == current || candidate.getAttribute("data-row") != currentRow) continue
                val rect = pass.restBox(candidate)
                if (directional(rect)) row.add(Reach(candidate, index, rect))
            }
            row
        } else nearestBand(current, nodes, pass, fy, dy, ::directional)
        if (dy > 0 && dx == 0 && (currentRow == "bar" || currentRow == "heroes")) firstRowTarget(nodes, candidates, fy, rows)?.let {
            focus(it)
            return
        }
        candidates.minByOrNull { candidate ->
            val rect = candidate.rect
            val x = rect.centerX - fx
            val y = rect.centerY - fy
            val row = candidate.element.getAttribute("data-row")
            val enters = row != null && rows[row] == candidate.element.id && (grid == null || gridOf(candidate.element) != grid)
            val rowBonus = if (dy != 0 && row != null && row != currentRow && enters) -10000.0 else 0.0
            val distance = if (dx != 0) kotlin.math.abs(x) + kotlin.math.abs(y) * 2 else kotlin.math.abs(y) + kotlin.math.abs(x) * 2
            distance + rowBonus
        }?.element?.let(::focus)
    }

    /** A target a press can land on: where it rests, and its place among the page's targets (ties go to the earlier one). */
    private class Reach(val element: HTMLElement, val index: Int, val rect: ScreenLane.Box)

    /** A rail of a page: its tiles are measured only if its own box says one of them can be in the band. */
    private class Rail(val track: HTMLElement, val nearest: Double, val inPage: Boolean) {
        val members = mutableListOf<Pair<HTMLElement, Int>>()
        var reached: List<Reach>? = null
    }

    /**
     * DEB-5487 FR-40: Down from the hero or the bar enters the row below on its remembered tile, else its first tile, the
     * leftmost one (Android TV's `firstRowFR` with `focusRestorer`), never the tile nearest across.
     */
    private fun firstRowTarget(
        nodes: HTMLCollection,
        band: List<Reach>,
        fy: Double,
        remembered: Map<String, String>,
    ): HTMLElement? {
        val nearest = band.minByOrNull { kotlin.math.abs(it.rect.centerY - fy) }?.element ?: return null
        if (!nearest.id.startsWith("home-")) return null
        val row = nearest.getAttribute("data-row") ?: return null
        remembered[row]?.let(::targetOf)?.takeIf { it.getAttribute("data-row") == row }?.let { return it }
        for (index in 0 until nodes.length) {
            val member = nodes.item(index) as? HTMLElement ?: continue
            if (member.getAttribute("data-row") == row && drawn(member)) return member
        }
        return null
    }

    /**
     * Up/Down visits the next band of targets, never one beyond it (DEB-4888): the old nearest-by-distance pick weighed
     * the sideways gap double, so a short Continue Watching rail far from the focused avatar lost to a long rail below it
     * and the row was skipped. The band is the targets sharing the nearest vertical centre; the pick within it is the
     * remembered tile, else the nearest across.
     *
     * The row above rests partly under the bar (FR-39), so its centre can sit higher than the bar's: inside a page, the page's own
     * targets are visited before the bar is.
     *
     * DEB-9857: a rail's tiles lie inside the rail's box, top to bottom, so that box bounds how near any of them can be. The
     * rails are taken nearest first and the search stops at the first one that cannot reach the band, which leaves the rails
     * beyond it unmeasured. A target outside a rail is measured as itself.
     */
    private fun nearestBand(
        current: HTMLElement,
        nodes: HTMLCollection,
        pass: ScreenLane.Pass,
        fy: Double,
        dy: Int,
        directional: (ScreenLane.Box) -> Boolean,
    ): List<Reach> {
        // The page Up and Down stay inside: a lane page, or Settings (DEB-9859), whose rows above the focused one can rest under the bar too.
        val settings = root().querySelector("#shell-body.settings") as? HTMLElement
        fun pageOf(element: HTMLElement) = pass.pageOf(element) ?: settings?.takeIf { it.contains(element) }
        val page = pageOf(current)
        val alone = mutableListOf<Pair<Reach, Boolean>>()
        val rails = mutableListOf<Rail>()
        var rail: Rail? = null
        for (index in 0 until nodes.length) {
            val candidate = nodes.item(index) as? HTMLElement ?: continue
            if (candidate == current) continue
            val track = ScreenLane.trackOf(candidate)
            if (track != null && track == rail?.track) {
                rail?.members?.add(candidate to index)
                continue
            }
            // Only a rail of a page rests by its layout; one on a title's page is wherever it is drawn, tile by tile.
            val box = if (track != null && pass.pageOf(track) != null) pass.layoutBox(track) else null
            if (track != null && box != null) {
                // The nearest a tile's centre can be on the way of the press; a rail wholly behind it has no tile to offer.
                val near = if (dy > 0) box.top - ROUNDING_PX - fy else fy - box.bottom - ROUNDING_PX
                val far = if (dy > 0) box.bottom + ROUNDING_PX - fy else fy - box.top + ROUNDING_PX
                rail = Rail(track, if (far > BAND_TOLERANCE_PX) maxOf(near, BAND_TOLERANCE_PX) else Double.POSITIVE_INFINITY,
                    page == null || pass.pageOf(track) == page)
                rail.members.add(candidate to index)
                rails.add(rail)
            } else {
                rail = null
                val rect = pass.restBox(candidate)
                if (directional(rect)) alone.add(Reach(candidate, index, rect) to (page == null || pageOf(candidate) == page))
            }
        }
        rails.sortBy { it.nearest }
        fun gap(reach: Reach) = kotlin.math.abs(reach.rect.centerY - fy)
        fun band(inPageOnly: Boolean): List<Reach> {
            val found = alone.filter { !inPageOnly || it.second }.map { it.first }.toMutableList()
            var nearest = found.minOfOrNull(::gap) ?: Double.POSITIVE_INFINITY
            for (next in rails) {
                if (next.nearest == Double.POSITIVE_INFINITY || next.nearest > nearest + BAND_TOLERANCE_PX) break
                if (inPageOnly && !next.inPage) continue
                val reached = next.reached ?: next.members.mapNotNull { (member, index) ->
                    pass.restBox(member).takeIf(directional)?.let { Reach(member, index, it) }
                }.also { next.reached = it }
                found.addAll(reached)
                reached.minOfOrNull(::gap)?.let { nearest = minOf(nearest, it) }
            }
            return found.filter { gap(it) <= nearest + BAND_TOLERANCE_PX }.sortedBy { it.index }
        }
        return (if (page != null) band(inPageOnly = true) else emptyList()).ifEmpty { band(inPageOnly = false) }
    }

    /** The target with [id], if it is one of this shell's and is drawn: what [targets] would hold, without measuring the others. */
    private fun targetOf(id: String): HTMLElement? {
        val found = document.getElementById(id) as? HTMLElement ?: return null
        if (isTarget(found)) return found
        return targets().firstOrNull { it.id == id }   // the id is on something else too, and that one is not the target on screen
    }

    private fun isTarget(element: HTMLElement) = element.classList.contains("shell-target") && root().contains(element) && drawn(element)

    private fun drawn(element: HTMLElement): Boolean {
        val rect = element.getBoundingClientRect()
        return rect.width > 0 && rect.height > 0
    }

    private fun targets(): List<HTMLElement> {
        val nodes = root().getElementsByClassName("shell-target")
        val result = mutableListOf<HTMLElement>()
        for (index in 0 until nodes.length) {
            val element = nodes.item(index) as? HTMLElement ?: continue
            if (drawn(element)) result.add(element)
        }
        return result
    }

    private fun gridOf(element: HTMLElement): HTMLElement? =
        (element.parentElement as? HTMLElement)?.takeIf { it.classList.contains("browse-grid") }

    private companion object {
        const val BAND_TOLERANCE_PX = 24.0
        /** Layout offsets are whole pixels, so a tile's box can read a pixel outside its rail's. */
        const val ROUNDING_PX = 2.0
    }
}
