package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.Person
import dev.jellystructure.shared.tv.TimelineBand
import dev.jellystructure.shared.tv.TimelineBands
import dev.jellystructure.shared.tv.TimelineFeed
import dev.jellystructure.shared.tv.TimelineGroup
import dev.jellystructure.shared.tv.TimelineOrder
import dev.jellystructure.shared.tv.TimelinePeople
import dev.jellystructure.shared.tv.TimelinePersonBand

/** DEB-11098 (DEB-11072 FR-15) — the viewer's Group: the admin's four, plus People, which only a viewer can choose. */
internal enum class ViewerGroup { YEAR, FIVE_YEARS, DECADE, PEOPLE, NONE }

/** DEB-11098 (FR-6) — Order and Group as the page draws them. */
internal data class TimelineView(val order: TimelineOrder, val group: ViewerGroup) {
    /** The value kept on the device. */
    fun encode(): String = "${order.name}|${group.name}"
}

private fun TimelineGroup.viewer() = when (this) {
    TimelineGroup.YEAR -> ViewerGroup.YEAR; TimelineGroup.FIVE_YEARS -> ViewerGroup.FIVE_YEARS
    TimelineGroup.DECADE -> ViewerGroup.DECADE; TimelineGroup.NONE -> ViewerGroup.NONE
}

/**
 * FR-6 — what the page opens with: the viewer's remembered choice, else the admin's default. Order and Group are kept together but each is
 * read on its own, and a value this build does not know is ignored. FR-15 — a remembered *People* with nobody to group by is the default.
 */
internal fun resolveTimelineView(stored: String?, feed: TimelineFeed): TimelineView {
    val parts = stored?.split('|').orEmpty()
    val order = parts.getOrNull(0)?.let { n -> TimelineOrder.entries.firstOrNull { it.name == n } } ?: feed.order
    val group = parts.getOrNull(1)?.let { n -> ViewerGroup.entries.firstOrNull { it.name == n } } ?: feed.group.viewer()
    return TimelineView(order, if (group == ViewerGroup.PEOPLE && feed.people.isEmpty()) feed.group.viewer() else group)
}

/** One band as the page draws it: [heading] (null for the one unlabelled band), the person for People bands, and the cards. */
internal data class PageBand(val id: String, val label: String?, val person: Person?, val noPeople: Boolean, val cards: List<MediaCard>)

/**
 * FR-6, FR-14, FR-15 — the bands for [items] after the People filter [picked]. [label] gives a dated band's label in the viewer's language,
 * [noPeople] is *No people added*, [collectionName] titles the one band of *None*.
 */
internal fun timelinePageBands(
    items: List<MediaCard>, people: List<Person>, picked: Set<String>, view: TimelineView,
    language: String?, collectionName: String, noPeople: String,
): List<PageBand> {
    val shown = TimelinePeople.filter(items, picked)
    if (view.group == ViewerGroup.PEOPLE) {
        return TimelinePeople.bands(shown, people, view.order).map { b: TimelinePersonBand ->
            PageBand(b.id, b.person?.name ?: noPeople, b.person, b.person == null, b.cards)
        }
    }
    val g = when (view.group) {
        ViewerGroup.YEAR -> TimelineGroup.YEAR; ViewerGroup.FIVE_YEARS -> TimelineGroup.FIVE_YEARS
        ViewerGroup.DECADE -> TimelineGroup.DECADE; else -> TimelineGroup.NONE
    }
    return TimelineBands.bands(shown, view.order, g).map { b: TimelineBand ->
        // With None the dated band is titled with the collection's name; Undated still has its own label.
        PageBand(b.id, TimelineBands.label(b, g, language) ?: collectionName, null, false, b.cards)
    }
}

/** FR-6's caption: the recorded date at its own precision (`14 Jul 2019`, `Jul 2019`, `2019`, *Undated*), then the runtime. */
internal fun timelineCaption(card: MediaCard, months: List<String>, undated: String, runtime: String?): String {
    val key = TimelineBands.dateKey(card)
    val r = card.recorded
    val date = if (key == null) undated else {
        val y = key / 10_000
        val parts = r?.split('-').orEmpty()
        val m = parts.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..12 }
        val d = parts.getOrNull(2)?.toIntOrNull()?.takeIf { it in 1..31 }
        when {
            m != null && d != null -> "$d ${months.getOrNull(m - 1) ?: m} $y"
            m != null -> "${months.getOrNull(m - 1) ?: m} $y"
            else -> "$y"
        }
    }
    return if (runtime.isNullOrBlank()) date else "$date · $runtime"
}

/** FR-6's runtime parts: whole minutes (at least 1) split to hours and minutes. Null when unknown. */
internal fun runtimeParts(seconds: Int?): Pair<Int, Int>? {
    if (seconds == null || seconds <= 0) return null
    val mins = ((seconds + 30) / 60).coerceAtLeast(1)
    return mins / 60 to mins % 60
}

/** FR-6 — the stored value after the viewer changes Order: only that part is set, so the other still follows the admin's default. */
internal fun storedWithOrder(stored: String?, order: TimelineOrder): String {
    val g = stored?.split('|')?.getOrNull(1).orEmpty()
    return "${order.name}|$g"
}

/** FR-6 — the stored value after the viewer changes Group (see [storedWithOrder]). */
internal fun storedWithGroup(stored: String?, group: ViewerGroup): String {
    val o = stored?.split('|')?.getOrNull(0).orEmpty()
    return "$o|${group.name}"
}
