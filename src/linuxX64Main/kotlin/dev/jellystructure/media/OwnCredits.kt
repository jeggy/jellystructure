package dev.jellystructure.media

import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.Person

/** DEB-11111 (DEB-11072 FR-10) — an own person's id is negative; a TMDB id is positive and 0 is no person. */
fun isOwnPersonId(id: Int): Boolean = id < 0

/** The outcome of checking a credit list a route was given: the list to store, or why it is refused. */
sealed class OwnCredits {
    class Ok(val credits: List<Person>) : OwnCredits()
    class Refused(val reason: String) : OwnCredits()
}

/**
 * DEB-11111 (DEB-11072 FR-10) — what `PATCH /api/media/{id}/cast` may store on [item]. An own person can be credited on a **home video only**
 * (any other kind refuses the whole list), and only one the store knows; the credit is rewritten from the store, so it carries the person's
 * current name, no photo path and no character, whatever the request said. TMDB credits pass through untouched.
 */
fun OwnPeopleStore.checkCredits(item: MediaItem, credits: List<Person>, allowOwn: Boolean = item.kind == MediaKind.HOME_VIDEO): OwnCredits {
    if (credits.none { isOwnPersonId(it.tmdbId) }) return OwnCredits.Ok(credits)
    if (!allowOwn) return OwnCredits.Refused("own people can be credited on home videos only")
    val out = credits.map { p ->
        if (!isOwnPersonId(p.tmdbId)) p
        else credit(p.tmdbId, p.order) ?: return OwnCredits.Refused("no such own person")
    }
    return OwnCredits.Ok(out.distinctBy { it.tmdbId })
}
