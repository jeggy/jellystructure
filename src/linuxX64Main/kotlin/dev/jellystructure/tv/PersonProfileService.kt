package dev.jellystructure.tv

import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.log.Logger
import dev.jellystructure.shared.tv.PersonProfile
import dev.jellystructure.tmdb.TmdbClient
import kotlinx.serialization.json.Json

/**
 * DEB-8694 (DEB-8652 FR-3) — who a person is, for the person page: TMDB's `/person/{id}` in the viewer's app language, else in English,
 * kept seven days per person and language so a page many viewers open costs TMDB one request a week.
 *
 * When TMDB fails the kept answer is served however old; with none kept the answer is null (the route's `404`). An answer that could
 * not be completed (the English retry failed) is served but not kept, so the next read asks again.
 */
class PersonProfileService(
    private val tmdb: TmdbClient,
    private val store: PersonProfileStore,
    private val clock: () -> Long = ::nowMs,
) {
    suspend fun profile(tmdbId: Int, uiLanguage: String?): PersonProfile? {
        val language = uiLanguage?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: ENGLISH
        val kept = store.get(tmdbId, language)
        if (kept != null && clock() - kept.fetchedAt < KEEP_MS) return kept.profile

        val asked = tmdb.getPerson(tmdbId, language)?.takeIf { it.name.isNotBlank() } ?: return kept?.profile
        var biography = cleanBiography(asked.biography)
        var biographyLanguage = language.substringBefore('-').takeIf { biography != null }
        var complete = true
        if (biography == null && !language.substringBefore('-').equals(ENGLISH, ignoreCase = true)) {
            val english = tmdb.getPerson(tmdbId, ENGLISH)
            if (english == null) complete = false
            else cleanBiography(english.biography)?.let { biography = it; biographyLanguage = ENGLISH }
        }
        val answer = PersonProfile(
            id = asked.id,
            name = asked.name,
            imageUrl = asked.profilePath?.takeIf { it.isNotBlank() }?.let { "$PROFILE_H632$it" },
            biography = biography,
            biographyLanguage = biographyLanguage,
            birthday = wholeDate(asked.birthday),
            deathday = wholeDate(asked.deathday),
            placeOfBirth = asked.placeOfBirth?.trim()?.takeIf { it.isNotEmpty() },
            knownForDepartment = asked.knownForDepartment?.trim()?.takeIf { it.isNotEmpty() },
        )
        if (!complete) return kept?.profile ?: answer
        store.put(tmdbId, language, answer, clock())
        return answer
    }

    companion object {
        const val KEEP_MS = 7L * 24 * 60 * 60 * 1000
        private const val ENGLISH = "en"
        private const val PROFILE_H632 = "https://image.tmdb.org/t/p/h632"

        // FR-2.4 — the line TMDB copies in from Wikipedia, at the end of the text and on its own line (or run on after the last sentence).
        private val WIKIPEDIA_LINE = Regex("""\s*Description above from the Wikipedia article\b[^\n]*\s*\z""", RegexOption.IGNORE_CASE)
        private val WHOLE_DATE = Regex("""(\d{4})-(\d{2})-(\d{2})""")

        /** FR-2.4 — the text with a trailing Wikipedia attribution removed and nothing else touched; null when nothing is left. */
        internal fun cleanBiography(raw: String?): String? {
            val text = raw ?: return null
            return WIKIPEDIA_LINE.replace(text, "").takeIf { it.isNotBlank() }
        }

        /** FR-2.3 — an ISO date TMDB gave whole (`1981-03-14`); a year or a year-month, or anything else, is null. */
        internal fun wholeDate(raw: String?): String? {
            val m = WHOLE_DATE.matchEntire(raw?.trim() ?: return null) ?: return null
            val (_, month, day) = m.destructured
            return raw.trim().takeIf { month.toInt() in 1..12 && day.toInt() in 1..31 }
        }
    }
}

/** DEB-8694 — the kept answers: `person_profile`, one row per TMDB person and language. */
class PersonProfileStore(private val db: JellystructureDb) {
    class Kept(val profile: PersonProfile, val fetchedAt: Long)

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = true; encodeDefaults = true }

    fun get(tmdbId: Int, language: String): Kept? {
        val row = db.personProfileQueries.get(tmdbId.toLong(), language).executeAsOneOrNull() ?: return null
        val profile = runCatching { json.decodeFromString<PersonProfile>(row.profile) }.getOrNull() ?: return null
        return Kept(profile, row.fetched_at)
    }

    fun put(tmdbId: Int, language: String, profile: PersonProfile, at: Long) {
        runCatching { db.personProfileQueries.put(tmdbId.toLong(), language, json.encodeToString(PersonProfile.serializer(), profile), at) }
            .onFailure { Logger.warnNow("could not keep person profile $tmdbId/$language: ${it.message}", "tmdb") }
    }
}

@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
private fun nowMs(): Long = platform.posix.time(null) * 1000L
