package dev.jellystructure.ravilo.screen

import dev.jellystructure.shared.tv.CalendarDay
import dev.jellystructure.shared.tv.HomeFeed
import dev.jellystructure.shared.tv.OnThisDayEntry
import dev.jellystructure.shared.tv.TimelineOnThisDay
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.Person
import dev.jellystructure.shared.tv.RowKind
import dev.jellystructure.shared.tv.TimelineBands
import dev.jellystructure.shared.tv.TimelineFeed
import dev.jellystructure.shared.tv.TimelineGroup
import dev.jellystructure.shared.tv.TimelineOrder
import dev.jellystructure.shared.tv.TimelinePeople
import dev.jellystructure.shared.tv.TimelineView
import dev.jellystructure.shared.tv.ViewerGroup
import dev.jellystructure.shared.tv.PageBand
import dev.jellystructure.shared.tv.resolveTimelineView
import dev.jellystructure.shared.tv.runtimeParts
import dev.jellystructure.shared.tv.storedWithGroup
import dev.jellystructure.shared.tv.storedWithOrder
import dev.jellystructure.shared.tv.timelineCaption
import dev.jellystructure.shared.tv.timelinePageBands

/**
 * DEB-11099 (DEB-11072 FR-8) — the Samsung Timeline page's state and words, with no DOM so a test can drive them on stand-in data. The bands,
 * the view's resolution and the captions are the shared code the Compose apps read ([TimelineBands], [resolveTimelineView],
 * [timelineCaption]); what is here is only what the Samsung page holds between draws.
 */
internal enum class TimelineControl { ORDER, GROUP, PEOPLE }

/** One row of an open list: [key] is what picking it applies, [sample] the line under the name, [person] a People row's face. */
internal data class TimelineChoice(
    val key: String,
    val label: String,
    val sample: String? = null,
    val selected: Boolean = false,
    val person: Person? = null,
    val count: Int = 0,
)

/** Where a collection's Order and Group are kept on this TV: `localStorage` under `ravilo.screen.timeline.<collectionId>` (FR-8). */
internal interface TimelineStorage {
    fun read(channelId: String): String?
    fun write(channelId: String, value: String)
}

internal fun timelineStorageKey(channelId: String) = "ravilo.screen.timeline.$channelId"

/** FR-6/FR-14 — what the page holds for one collection while its route is on the stack. People picks are never written anywhere. */
internal class ScreenTimelineState(val channelId: String, private val storage: TimelineStorage) {
    private var stored: String? = storage.read(channelId)

    /** FR-14 — the People filter; lasts while the route does, so leaving the collection clears it. */
    var picked: Set<String> = emptySet()
        private set

    /** The list that is open, or null. */
    var open: TimelineControl? = null
        private set

    /** FR-14 — the picker's toggles; Back applies them to [picked]. */
    var pending: Set<String> = emptySet()
        private set

    fun view(timeline: TimelineFeed): TimelineView = resolveTimelineView(stored, timeline)

    fun open(control: TimelineControl) {
        open = control
        if (control == TimelineControl.PEOPLE) pending = picked
    }

    /** OK on a row of the open list. Order and Group apply at once and close the list; People toggles. Returns true when the list closed. */
    fun pick(key: String): Boolean {
        when (open) {
            TimelineControl.ORDER -> { stored = storedWithOrder(stored, TimelineOrder.valueOf(key)).also { storage.write(channelId, it) }; open = null; return true }
            TimelineControl.GROUP -> { stored = storedWithGroup(stored, ViewerGroup.valueOf(key)).also { storage.write(channelId, it) }; open = null; return true }
            TimelineControl.PEOPLE -> pending = if (key in pending) pending - key else pending + key
            null -> {}
        }
        return false
    }

    /** Back: People applies what was toggled, the other lists change nothing. */
    fun close() {
        if (open == TimelineControl.PEOPLE) picked = pending
        open = null
    }

    /** FR-14 — the Clear control. */
    fun clear() { picked = emptySet() }
}

/** The text the page draws, from [text] (a `ravilo-i18n` key, with `{n}`-style variables already filled by the caller's lambda). */
internal class ScreenTimelineWords(private val language: String, private val text: (String, Map<String, String>) -> String) {
    private fun t(key: String, vars: Map<String, String> = emptyMap()) = text(key, vars)
    private val months = t("tl.months").split(',')
    private val undated = t("tl.undated")

    val order get() = t("tl.order")
    val group get() = t("tl.group")
    val people get() = t("tl.people")
    val clear get() = t("tl.clear")
    val noMatch get() = t("tl.nomatch")
    val noPeople get() = t("tl.no_people")

    /** FR-9 — the band's title and each tile's caption: `n years ago`. */
    val onThisDay get() = t("tl.on_this_day")
    fun yearsAgo(n: Int) = if (n == 1) t("tl.one_year_ago") else t("tl.years_ago", mapOf("n" to "$n"))

    fun orderName(order: TimelineOrder) = t(if (order == TimelineOrder.NEWEST) "browse.sort.newest" else "browse.sort.oldest")

    fun groupName(group: ViewerGroup) = t(when (group) {
        ViewerGroup.YEAR -> "tl.group.year"; ViewerGroup.FIVE_YEARS -> "tl.group.5y"; ViewerGroup.DECADE -> "tl.group.decade"
        ViewerGroup.PEOPLE -> "tl.people"; ViewerGroup.NONE -> "tl.group.none"
    })

    /** FR-6 — `12 videos`, `1 video`. */
    fun count(n: Int) = if (n == 1) t("tl.one_video") else t("tl.n_videos", mapOf("n" to "$n"))

    /** A band's heading text: `2015–2019`; the one band of *None* is titled by [PageBand.label], which the page model already set to the collection's name. */
    fun heading(band: PageBand) = band.label.orEmpty()

    /** FR-6's caption: the date at its own precision, then the runtime. */
    fun caption(card: MediaCard): String {
        val rt = runtimeParts(card.runtimeSeconds)?.let { (h, m) ->
            when {
                h == 0 -> t("tl.min", mapOf("m" to "$m"))
                m == 0 -> t("tl.h", mapOf("h" to "$h"))
                else -> t("tl.h_min", mapOf("h" to "$h", "m" to "$m"))
            }
        }
        return timelineCaption(card, months, undated, rt)
    }

    /** FR-14 — the People chip's summary of the picked people, null with nobody picked. */
    fun peopleSummary(picked: List<Person>): String? = TimelinePeople.summary(picked.map { it.name })

    /** FR-7 — Order's two rows, Group's rows (each but *None* carrying the label the newest dated video would get; People only when offered). */
    fun choices(control: TimelineControl, timeline: TimelineFeed, view: TimelineView, pending: Set<String>): List<TimelineChoice> = when (control) {
        TimelineControl.ORDER -> TimelineOrder.entries.map { TimelineChoice(it.name, orderName(it), selected = view.order == it) }
        TimelineControl.GROUP -> {
            fun example(g: TimelineGroup) = TimelineBands.bands(timeline.items, TimelineOrder.NEWEST, g).firstOrNull { !it.undated }
                ?.let { TimelineBands.label(it, g, language) }
            buildList {
                add(TimelineChoice("YEAR", groupName(ViewerGroup.YEAR), example(TimelineGroup.YEAR), view.group == ViewerGroup.YEAR))
                add(TimelineChoice("FIVE_YEARS", groupName(ViewerGroup.FIVE_YEARS), example(TimelineGroup.FIVE_YEARS), view.group == ViewerGroup.FIVE_YEARS))
                add(TimelineChoice("DECADE", groupName(ViewerGroup.DECADE), example(TimelineGroup.DECADE), view.group == ViewerGroup.DECADE))
                if (timeline.people.isNotEmpty()) add(TimelineChoice("PEOPLE", groupName(ViewerGroup.PEOPLE), timeline.people.first().name, view.group == ViewerGroup.PEOPLE))
                add(TimelineChoice("NONE", groupName(ViewerGroup.NONE), null, view.group == ViewerGroup.NONE))
            }
        }
        // The counts are the whole collection's and do not narrow as people are picked (FR-14).
        TimelineControl.PEOPLE -> TimelinePeople.counts(timeline.items).let { counts ->
            timeline.people.map { TimelineChoice(it.id, it.name, selected = it.id in pending, person = it, count = counts[it.id] ?: 0) }
        }
    }
}

/** FR-6/FR-7 — everything one draw of the page needs, worked out from the feed and the state. */
internal class TimelinePageModel(
    val timeline: TimelineFeed,
    val continueRow: List<MediaCard>,
    val view: TimelineView,
    val bands: List<PageBand>,
    /** FR-9 — the On this day band, empty when no video matches today; unaffected by Order and Group. */
    val onThisDay: List<OnThisDayEntry>,
    val pickedPeople: List<Person>,
) {
    /** DEB-9888 FR-2 — an empty Timeline collection is an empty collection: no header, no bands. */
    val empty get() = timeline.items.isEmpty() && continueRow.isEmpty()
    val peopleOffered get() = timeline.people.isNotEmpty()

    companion object {
        fun build(
            feed: HomeFeed, timeline: TimelineFeed, state: ScreenTimelineState, language: String, collectionName: String, noPeople: String,
            today: CalendarDay = TimelineOnThisDay.today(),
        ): TimelinePageModel {
            val view = state.view(timeline)
            val cont = feed.rows.firstOrNull { it.kind == RowKind.CONTINUE && it.items.isNotEmpty() }?.items.orEmpty()
            val bands = timelinePageBands(timeline.items, timeline.people, state.picked, view, language, collectionName, noPeople)
            val byId = timeline.people.associateBy { it.id }
            val onThisDay = TimelineOnThisDay.band(TimelinePeople.filter(timeline.items, state.picked), today)
            return TimelinePageModel(timeline, cont, view, bands, onThisDay, state.picked.mapNotNull { byId[it] }.sortedBy { p -> timeline.people.indexOf(p) })
        }
    }
}
