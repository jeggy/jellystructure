package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.i18n.t
import dev.jellystructure.shared.tv.PersonProfile
import kotlinx.datetime.LocalDate

/**
 * DEB-8695 (DEB-8652, FR-2.3, FR-7) — the person page's life facts as the viewer's language writes them: *Born 14 March 1981*,
 * *Født 14. marts 1981*, *f. 14. mars 1981*; a person who has died has both lines, the died line with the age at death
 * (*Died 11 January 2019 (aged 80)*). Each line is null when TMDB does not have it: a bare year or a malformed date is not a
 * date (the server already nulls those), and no label or placeholder stands in for a missing fact.
 */
internal data class PersonFacts(val born: String?, val died: String?) {
    val any: Boolean get() = born != null || died != null
}

internal fun personFacts(profile: PersonProfile?, lang: String): PersonFacts {
    if (profile == null) return PersonFacts(null, null)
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
    return PersonFacts(born, died)
}

/** A whole ISO date, else null. */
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
