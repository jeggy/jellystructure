package dev.jellystructure.shared.tv

/**
 * DEB-11098 (DEB-11072 FR-14, FR-15) — the viewer-only People side of the Timeline page: the filter (every picked person) and the
 * Group-by-People bands. Lives beside [TimelineBands] so the Compose apps and the Samsung client's stand-in data read one rule.
 */
data class TimelinePersonBand(
    /** The band's person, or null for *No people added*. */
    val person: Person?,
    val cards: List<MediaCard>,
) {
    val id: String get() = if (person == null) "nopeople" else "p${person.id}"
}

object TimelinePeople {
    /** FR-14 — the videos that credit **every** picked person. No picks leaves the list as it is. */
    fun filter(cards: List<MediaCard>, picked: Set<String>): List<MediaCard> =
        if (picked.isEmpty()) cards else cards.filter { c -> picked.all { it in c.people } }

    /** FR-14 — how many videos in the whole collection credit each person; the counts do not narrow as people are picked. */
    fun counts(cards: List<MediaCard>): Map<String, Int> =
        cards.flatMap { it.people.distinct() }.groupingBy { it }.eachCount()

    /** FR-14 — the People control's summary: up to two names, then `+n`. Null with nobody picked. */
    fun summary(names: List<String>): String? = when {
        names.isEmpty() -> null
        names.size <= 2 -> names.joinToString(", ")
        else -> names.take(2).joinToString(", ") + " +${names.size - 2}"
    }

    /**
     * FR-15 — one band per person credited on at least one of [cards], in [people]'s order (the most videos first, then by name; *Order*
     * does not reorder bands), a video in each of its people's bands, and *No people added* last when it is not empty. Inside a band the
     * videos follow [order] by recorded date and the undated ones come last, by title. Built from whatever [cards] it is given, so the
     * People filter's result bands as it stands, and a picked person still gets a band.
     */
    fun bands(cards: List<MediaCard>, people: List<Person>, order: TimelineOrder): List<TimelinePersonBand> {
        val inBand = TimelineBands.bands(cards, order, TimelineGroup.NONE).flatMap { it.cards }   // dated in order, then undated by title
        val out = mutableListOf<TimelinePersonBand>()
        for (p in people) {
            val mine = inBand.filter { p.id in it.people }
            if (mine.isNotEmpty()) out.add(TimelinePersonBand(p, mine))
        }
        val known = people.mapTo(HashSet()) { it.id }
        val none = inBand.filter { c -> c.people.none { it in known } }
        if (none.isNotEmpty()) out.add(TimelinePersonBand(null, none))
        return out
    }
}
