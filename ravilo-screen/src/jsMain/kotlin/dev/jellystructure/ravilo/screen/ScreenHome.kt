package dev.jellystructure.ravilo.screen

import dev.jellystructure.ravilo.i18n.t
import dev.jellystructure.shared.tv.HomeFeed
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.RowKind
import dev.jellystructure.shared.tv.TileShape
import dev.jellystructure.shared.tv.UpcomingBadgeParts
import dev.jellystructure.shared.tv.upcomingBadgeParts
import dev.jellystructure.shared.tv.continueDateBadge
import dev.jellystructure.shared.tv.episodeCode
import dev.jellystructure.shared.tv.offersSeeAll
import dev.jellystructure.shared.tv.rowHeadingCount
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLElement

/** DEB-4658 FR-5/FR-14: the server owns every Home section and its order. */
internal class ScreenHome(private val serverUrl: String, private val showProgress: () -> Boolean = { true }) {
    private val hero = ScreenHero(::absoluteUrl)

    fun render(feed: HomeFeed, mount: HTMLElement, language: String, slide: Int = 0, emptyLine: String? = null, onSlide: (Int) -> Unit = {}) {
        mount.textContent = ""
        val home = node("div", "home-feed lane-page")
        // DEB-9860 (FR-65) — a collection's page with no hero and no title in any row draws [emptyLine] in place of the rows (Android TV's `ChannelScreen`).
        if (emptyLine != null && feed.heroes.isEmpty() && feed.rows.none { it.items.isNotEmpty() }) {
            home.appendChild(label("p", "browse-empty", emptyLine))
            mount.appendChild(home)
            return
        }
        if (feed.heroes.isNotEmpty()) {
            home.appendChild(hero.build(feed.heroes, slide, feed.heroHeightPct, feed.autoAdvanceSeconds, onSlide))
        }
        if (feed.channels.isNotEmpty()) {
            val section = node("section", "home-section")
            section.appendChild(label("h2", "home-heading", t("section.channels", language)))
            val rail = node("div", "home-rail")
            val track = node("div", "rail-track")
            rail.appendChild(track)
            feed.channels.forEachIndexed { index, channel ->
                val target = target(channelId(index), "channels", "channel")
                target.setAttribute("data-channel-id", channel.id)
                target.setAttribute("aria-label", channel.name)
                channel.brandColor?.takeIf { it.startsWith("#") || it.startsWith("linear-gradient(") }?.let {
                    target.style.background = it   // DEB-11936 (FR-14): the fill stays in focus, so the inline style needs no !important to hold
                    if (ScreenChannelRing.deep(it)) target.classList.add(ScreenPictureEdge.CLASS)   // decided once, as the rail is built
                }
                channel.logoUrl?.let(::image)?.let { target.appendChild(it) }
                target.appendChild(label("span", "channel-name", channel.name))
                track.appendChild(target)
            }
            section.appendChild(rail)
            home.appendChild(section)
        }
        feed.rows.forEachIndexed { rowIndex, row ->
            val section = node("section", "home-section home-content-row")
            val heading = label("h2", "home-heading", row.title)
            // DEB-5640 FR-52: Android TV's row count, only above 1; a grid's heading has none.
            rowHeadingCount(row.seedTotalCount, row.items.size)?.let { heading.appendChild(label("span", "home-heading-count", "· $it")) }
            section.appendChild(heading)
            val rail = node("div", "home-rail")
            val track = node("div", "rail-track")
            rail.appendChild(track)
            val shape = if (row.kind == RowKind.CONTINUE) TileShape.LANDSCAPE else feed.tileShape
            row.items.forEachIndexed { tileIndex, card ->
                val tile = tile(card, tileId(rowIndex, tileIndex), "row-$rowIndex", shape,
                    row.kind == RowKind.CONTINUE && showProgress(), row.kind)
                // DEB-5648 (FR-50) — the router warms what a Continue Watching tile's page would play.
                if (row.kind == RowKind.CONTINUE) tile.setAttribute("data-row-kind", CONTINUE_ROW)
                track.appendChild(tile)
            }
            if (row.offersSeeAll()) track.appendChild(seeAllTile(rowIndex, shape))
            section.appendChild(rail)
            home.appendChild(section)
        }
        mount.appendChild(home)
        if (feed.heroes.isNotEmpty()) hero.begin()
    }

    /** FR-38: the hero counts while [active] and on screen. */
    fun syncHero(active: Boolean) = hero.sync(active)

    /** FR-38: Left and Right on the hero change its slide, they do not move focus. */
    fun stepHero(direction: Int): Boolean {
        if (hero.slideCount == 0) return false
        hero.step(direction)
        return true
    }

    /**
     * DEB-5487 FR-42: every tile on screen has its image, whatever the cap. The 60 slots go to the on-screen tiles first;
     * slots left over go to off-screen tiles within one screen of focus, nearest first. An image goes only once its tile
     * has left the screen.
     *
     * DEB-5693 FR-62: the page's mount is found here, not remembered from Home's render, so a grid, Search, a person page and
     * a title's rows load their art when Home failed or was never drawn. A tile whose `<img>` fails draws [fallback] in its
     * place; it is asked for again once the tile has left the slots and comes back (the holder is emptied on the way out).
     */
    fun updateImages(focusId: String) {
        val mount = document.getElementById("shell-body") as? HTMLElement ?: return
        val shell = document.getElementById("shell") as? HTMLElement ?: return
        val focus = document.getElementById(focusId) as? HTMLElement ?: return
        val pass = ScreenLane.Pass(shell)
        val focusBox = pass.restBox(focus)
        val screenHeight = mount.clientHeight.toDouble().coerceAtLeast(1.0)
        val viewWidth = window.innerWidth.toDouble()
        val viewHeight = window.innerHeight.toDouble()
        fun showing(box: ScreenLane.Box) = box.width > 0 && box.height > 0 &&
            box.right > 0 && box.left < viewWidth && box.bottom > 0 && box.top < viewHeight
        val holders = mount.getElementsByClassName("tile-art")
        val onScreen = mutableListOf<Pair<HTMLElement, Double>>()
        val nearby = mutableListOf<Pair<HTMLElement, Double>>()
        // DEB-9857: a rail's tiles lie inside the rail's box, top to bottom, so the rail answers for them. One that rests more
        // than a screen from focus and neither rests nor is drawn on screen has no tile to show or to keep near, and one that is
        // not drawn on screen has no tile still sliding out: those tiles are not measured. The margin is a focused tile's grow,
        // which is drawn outside its rail's box.
        var rail: HTMLElement? = null
        var railOut = false
        var railDrawn = true
        for (index in 0 until holders.length) {
            val holder = holders.item(index) as? HTMLElement ?: continue
            if (holder.getAttribute("data-art-url") == null) continue
            val track = ScreenLane.railOf(holder, mount)
            if (track != rail) {
                rail = track
                railOut = false
                railDrawn = true
                val railRest = if (track != null && pass.pageOf(track) != null) pass.layoutBox(track) else null
                if (track != null && railRest != null) {
                    val reach = railRest.height * FOCUS_GROW + 2
                    val drawn = ScreenLane.screenBox(track)
                    railDrawn = drawn.bottom + reach > 0 && drawn.top - reach < viewHeight
                    railOut = !railDrawn && !(railRest.bottom + reach > 0 && railRest.top - reach < viewHeight) &&
                        !(railRest.top - reach <= focusBox.bottom + screenHeight && railRest.bottom + reach >= focusBox.top - screenHeight)
                }
            }
            if (railOut) continue
            // Where it rests after the move, or where it is drawn now: a tile still sliding out keeps its image until it is gone.
            val rest = pass.restBox(holder)
            val dx = rest.centerX - focusBox.centerX
            val dy = rest.centerY - focusBox.centerY
            val distance = dx * dx + dy * dy
            val near = rest.top <= focusBox.bottom + screenHeight && rest.bottom >= focusBox.top - screenHeight
            if (showing(rest) || (railDrawn && showing(ScreenLane.screenBox(holder)))) onScreen.add(holder to distance)
            else if (near) nearby.add(holder to distance)
        }
        val selected = mutableSetOf<HTMLElement>()
        for ((holder, _) in onScreen.sortedBy { it.second }.take(IMAGE_CAP)) selected.add(holder)
        for ((holder, _) in nearby.sortedBy { it.second }.take(IMAGE_CAP - selected.size)) selected.add(holder)
        for (index in 0 until holders.length) {
            val holder = holders.item(index) as? HTMLElement ?: continue
            if (holder.getAttribute("data-art-url") == null) continue   // no art to ask for: its letters stay
            if (holder in selected) {
                if (holder.firstChild == null) holder.getAttribute("data-art-url")?.let(::image)?.let { img ->
                    img.addEventListener("error", { failed(holder) })
                    ScreenPictureEdge.watch(img)   // DEB-11707: light art takes the deeper focus line
                    holder.appendChild(ScreenSkeleton.fadeOnLoad(img))
                }
            } else if (holder.firstChild != null) {
                holder.textContent = ""
            }
        }
    }

    /**
     * Shared by Home rows, FR-6's browse grid and FR-51's row. DEB-5640 FR-52: the badges are Android TV's, from
     * `resolveCornerBadges` with `isNew` false. [rowKind] is the row's kind, null outside Home (a grid, a search).
     */
    fun tile(card: MediaCard, id: String, row: String, shape: TileShape, showProgress: Boolean = false, rowKind: RowKind? = null): HTMLElement {
        val language = ScreenLanguage.lang
        val isContinue = rowKind == RowKind.CONTINUE
        val target = target(id, row, "tile")
        target.classList.add("tile-${shape.name.lowercase()}")
        target.setAttribute("data-media-id", card.id)
        target.setAttribute("data-media-kind", card.kind.name.lowercase())
        val frame = node("div", "tile-frame")
        val art = node("div", "tile-art")
        art.style.background = "hsl(${hue(card.title)}, 30%, 18%)"   // R87: a tint of the title's own colour until the poster fades in
        art.setAttribute("data-fallback", card.title)
        if (card.watched) target.classList.add("tile-watched")
        val artUrl = if (shape == TileShape.LANDSCAPE) card.backdropUrl ?: card.posterUrl
            else card.posterUrl ?: card.backdropUrl
        if (artUrl.isNullOrBlank()) art.appendChild(fallback(card.title))
        else art.setAttribute("data-art-url", absoluteUrl(if (shape == TileShape.LANDSCAPE) sized(artUrl, LANDSCAPE_IMAGE_W) else artUrl))
        frame.appendChild(art)
        // The badges sit beside the art, not in it: FR-42's image slots empty the art holder when a tile leaves the screen.
        val code = if (isContinue && card.seasonNumber != null && card.episodeNumber != null)
            episodeCode(card.seasonNumber!!, card.episodeNumber!!, card.episodeNumberEnd) else null
        val dateBadge = if (isContinue) continueDateBadge(card.episodeAirDate, card.progressPct ?: 0f) { k, v -> t(k, language, v) } else null
        val episodeBadge = dateBadge ?: code
        // DEB-11489 (FR-7) — the day Android TV names (`upcomingBadgeParts`, the one shared rule), in the form [fitUpcomingBadge] picks once the tile is on screen.
        val upcoming = card.upcomingEpisode?.let { upcomingBadgeParts(it, card.upcomingAirUtc) { k, v -> t(k, language, v) } }
        // resolveCornerBadges: top-left is the episode, else the upcoming; top-right the ✓, else the upcoming the top-left did not take.
        val topStart = when {
            episodeBadge != null -> badge("badge-episode", episodeBadge)
            upcoming != null -> upcomingBadge(upcoming)
            else -> null
        }
        val topEnd = when {
            card.watched -> badge("badge-watched", "✓")
            upcoming != null && episodeBadge != null -> upcomingBadge(upcoming)
            else -> null
        }
        topStart?.let { it.classList.add("badge-start"); frame.appendChild(it) }
        topEnd?.let { it.classList.add("badge-end"); frame.appendChild(it) }
        if (upcoming != null) fitUpcomingBadgeWhenShown(frame)
        card.qualityBadge?.takeIf { it.isNotBlank() }?.let { frame.appendChild(badge("badge-quality", it)) }
        target.appendChild(frame)
        if (showProgress) card.progressPct?.let { progress ->
            val track = node("div", "tile-progress")
            val fill = node("div", "tile-progress-fill")
            fill.style.width = "${progress.coerceIn(0f, 1f) * 100f}%"
            track.appendChild(fill)
            target.appendChild(track)
        }
        target.appendChild(label("div", "tile-title", card.title))
        if (!isContinue) card.nextUpLabel?.takeIf { it.isNotBlank() }?.let { target.appendChild(label("div", "tile-sub", it)) }
        return target
    }

    /**
     * DEB-5690 (DEB-5685, FR-55) — Android TV's `SeeAllTile`: the row's last tile at the row's size, the arrow and *See all*. It is a tile
     * for focus and the grow, but it has no `tile-art` holder (FR-42's slots are for pictures) and no title line to carry.
     */
    private fun seeAllTile(rowIndex: Int, shape: TileShape): HTMLElement {
        val target = target("home-row-$rowIndex-see-all", "row-$rowIndex", "tile")
        target.classList.add("tile-${shape.name.lowercase()}")
        target.setAttribute("data-see-all", rowIndex.toString())
        val face = node("div", "tile-see-all")
        face.appendChild(label("div", "see-all-arrow", "→"))
        face.appendChild(label("div", "see-all-label", ScreenLanguage.t("browse.see_all_short")))
        target.appendChild(face)
        return target
    }

    /** DEB-5693 FR-62: a tile's art failed. A cast face has no `data-fallback`: its initials already sit under the photo. */
    private fun failed(holder: HTMLElement) {
        val title = holder.getAttribute("data-fallback") ?: return
        holder.textContent = ""
        holder.appendChild(fallback(title))
    }

    /** Android TV's `Tile.kt` fallback: a gradient from a hue chosen by the title, and the title's first two letters. */
    private fun fallback(title: String): HTMLElement {
        val letters = label("div", "tile-letters", title.take(2).uppercase())
        letters.style.background = "linear-gradient(to bottom, hsl(${hue(title)}, 38%, 22%), #202431)"
        return letters
    }

    private fun hue(title: String): Long = (title.hashCode().toLong() and 0xFFFFFFFFL) % 360L

    private fun badge(className: String, text: String): HTMLElement = label("div", "tile-badge $className", text)

    /**
     * DEB-11489 (FR-5, FR-7) — the upcoming badge, both forms in one element: `.ub-one` (`Ley • S01E01`) and `.ub-two` (the dot and the day
     * over the code, no `•`). [fitUpcomingBadge] shows one of them by class once it can measure. A wrapped one-line pill stays as wide as
     * its box, so the two-line form is two block lines, not a wrap.
     */
    private fun upcomingBadge(parts: UpcomingBadgeParts): HTMLElement {
        val el = node("div", "tile-badge badge-upcoming")
        val one = node("span", "ub-one")
        one.appendChild(node("i", "ub-dot"))
        one.appendChild(document.createTextNode(parts.oneLine))
        val two = node("span", "ub-two")
        val day = node("span", "ub-w")
        day.appendChild(node("i", "ub-dot"))
        day.appendChild(document.createTextNode(parts.whenText))
        two.appendChild(day)
        two.appendChild(label("span", "ub-c", parts.label))
        el.appendChild(one)
        el.appendChild(two)
        return el
    }

    /** The tile is built detached and attached by its caller, so the form is chosen on the next frames (and again when the font lands). */
    private fun fitUpcomingBadgeWhenShown(frame: HTMLElement, tries: Int = 8) {
        window.requestAnimationFrame {
            if (frame.clientWidth == 0 && tries > 0) fitUpcomingBadgeWhenShown(frame, tries - 1) else fitUpcomingBadge(frame)
        }
        if (tries == 8) document.asDynamic().fonts?.ready?.then { fitUpcomingBadge(frame) }
    }

    private fun fitUpcomingBadge(frame: HTMLElement) {
        val badge = frame.querySelector(".badge-upcoming") as? HTMLElement ?: return
        if (frame.clientWidth == 0) return
        badge.classList.remove("ub-two-lines")
        // The room: the tile's width less the two 16 px insets, and the badge beside it (the 48 px ✓, or a Continue tile's episode badge) and the 12 px gap.
        val beside = frame.querySelector(".badge-episode, .badge-watched") as? HTMLElement
        val room = upcomingRoomPx(frame.clientWidth, beside?.offsetWidth ?: 0)
        if (!upcomingFitsOneLine(badge.scrollWidth, room)) badge.classList.add("ub-two-lines")
    }

    private fun image(url: String): HTMLElement? {
        if (url.isBlank()) return null
        val img = node("img", "")
        img.setAttribute("src", absoluteUrl(url))
        img.setAttribute("alt", "")
        return img
    }

    /** DEB-5852 (FR-1, R96) — a landscape tile asks the proxy for what Android TV's `tileRequestedWidth` asks for, so one cache key. */
    private fun sized(url: String, width: Int): String =
        if (!url.startsWith("/api/tv/image/")) url else url + (if ('?' in url) "&" else "?") + "w=$width"

    private fun absoluteUrl(url: String): String = if (url.startsWith("/")) serverUrl.trimEnd('/') + url else url

    private fun node(tag: String, className: String): HTMLElement =
        (document.createElement(tag) as HTMLElement).also { it.className = className }

    private fun label(tag: String, className: String, value: String): HTMLElement =
        node(tag, className).also { it.textContent = value }

    private fun target(id: String, row: String, role: String): HTMLElement =
        node("div", "shell-target home-$role").also {
            it.id = id
            it.setAttribute("data-row", row)
            it.setAttribute("tabindex", "-1")
        }

    companion object {
        const val HERO_ID = ScreenHero.ID
        const val CONTINUE_ROW = "continue"
        /** The ids Home's targets carry; DEB-5695's redraw (ScreenFeedKeep) finds a tile by them. */
        fun tileId(row: Int, tile: Int) = "home-row-$row-tile-$tile"
        fun channelId(index: Int) = "home-channel-$index"
        private const val IMAGE_CAP = 60
        /** `screen.css` draws a focused tile at 1.1: no tile is drawn further outside its rail's box than this share of the rail's height. */
        private const val FOCUS_GROW = 0.1
        private const val LANDSCAPE_IMAGE_W = 640
    }
}

/**
 * DEB-11489 (FR-7) — the room the tile leaves the upcoming badge, in px: its width less the two 16 px insets, and the badge beside it
 * (the 48 px ✓, or a Continue tile's episode badge) with the 12 px gap between them. Pure, so a test names the numbers.
 */
internal fun upcomingRoomPx(tileWidth: Int, besideWidth: Int): Int = tileWidth - 2 * 16 - if (besideWidth > 0) besideWidth + 12 else 0

/** The badge keeps its one line when its whole natural width fits the room; otherwise the day goes over the code. */
internal fun upcomingFitsOneLine(oneLineWidth: Int, room: Int): Boolean = oneLineWidth <= room
