package dev.jellystructure.resolver

import dev.jellystructure.model.AgeSetHere
import dev.jellystructure.model.AgeSetKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * DEB-6462 (FR-2, FR-11) — every row of the precedence table, evaluated on every read, plus the cases the spec calls out:
 * an unmapped code is not a TMDB rating, TMDB gaining and later losing a rating, and *Use mine instead* making the kind
 * *replaces TMDB*.
 */
class AgeSetHereResolverTest {
    private val cascade = listOf("DK", "US")
    private val map = mapOf("A" to 0, "7" to 7, "PG-13" to 13)
    private val none = emptyMap<String, String>()
    private val rated = mapOf("US" to "PG-13")                    // TMDB: 13
    private val outsideCascade = mapOf("FR" to "U")                // a code from a country the cascade never reaches
    private val unmapped = mapOf("DK" to "NEW-CODE")               // resolves, but has no row in the age map

    private fun until(age: Int) = AgeSetHere(age, AgeSetKind.UNTIL_TMDB, "admin", 1_700_000_000)
    private fun replaces(age: Int) = AgeSetHere(age, AgeSetKind.REPLACES_TMDB, "admin", 1_700_000_000)
    private fun resolve(certs: Map<String, String>, setHere: AgeSetHere?) = CertificationResolver.resolveAge(cascade, map, certs, setHere)

    @Test fun `none held and no TMDB rating is the 18 gate with source none`() {
        val r = resolve(none, null)
        assertEquals(18, r.age); assertEquals(AgeSource.NONE, r.source); assertEquals(false, r.tookOver); assertNull(r.tmdbAge)
        assertEquals(18, resolve(outsideCascade, null).age)
    }

    @Test fun `none held and a TMDB rating is TMDB's`() {
        val r = resolve(rated, null)
        assertEquals(13, r.age); assertEquals(AgeSource.TMDB, r.source); assertEquals(false, r.tookOver)
    }

    @Test fun `until TMDB rates it with no TMDB rating uses the age set here`() {
        val r = resolve(none, until(0))
        assertEquals(0, r.age); assertEquals(AgeSource.SET_HERE, r.source); assertEquals(false, r.tookOver)
        assertEquals(0, resolve(outsideCascade, until(0)).age, "a code outside the cascade is no TMDB rating")
    }

    @Test fun `until TMDB rates it once TMDB has a rating TMDB took over`() {
        val r = resolve(rated, until(0))
        assertEquals(13, r.age); assertEquals(AgeSource.TMDB, r.source); assertEquals(true, r.tookOver); assertEquals(13, r.tmdbAge)
    }

    @Test fun `replaces TMDB always uses the age set here with or without a TMDB rating`() {
        val over = resolve(rated, replaces(7))
        assertEquals(7, over.age); assertEquals(AgeSource.SET_HERE, over.source); assertEquals(false, over.tookOver); assertEquals(13, over.tmdbAge)
        val bare = resolve(none, replaces(7))
        assertEquals(7, bare.age); assertEquals(AgeSource.SET_HERE, bare.source)
    }

    @Test fun `a resolved code with no row in the age map is not a TMDB rating - an age set until TMDB rates it keeps applying`() {
        assertNull(CertificationResolver.tmdbAge(cascade, map, unmapped))
        val r = resolve(unmapped, until(0))
        assertEquals(0, r.age); assertEquals(AgeSource.SET_HERE, r.source)
        // …and with nothing set the title stays at the gate: unmapped never lowers it.
        assertEquals(18, resolve(unmapped, null).age)
        // Mapping the code is what lets TMDB take over.
        val mapped = CertificationResolver.resolveAge(cascade, map + ("NEW-CODE" to 11), unmapped, until(0))
        assertEquals(11, mapped.age); assertEquals(true, mapped.tookOver)
    }

    @Test fun `TMDB gaining a rating and later losing it again - the stored age applies again`() {
        val stored = until(0)
        assertEquals(0, resolve(none, stored).age)
        assertEquals(13, resolve(rated, stored).age)
        assertEquals(0, resolve(none, stored).age, "nothing was rewritten: the age set here is still stored")
    }

    @Test fun `the kind is decided from the title's state at the save`() {
        assertEquals(AgeSetKind.UNTIL_TMDB, CertificationResolver.kindFor(cascade, map, none))
        assertEquals(AgeSetKind.UNTIL_TMDB, CertificationResolver.kindFor(cascade, map, unmapped))
        assertEquals(AgeSetKind.UNTIL_TMDB, CertificationResolver.kindFor(cascade, map, outsideCascade))
        assertEquals(AgeSetKind.REPLACES_TMDB, CertificationResolver.kindFor(cascade, map, rated))
    }

    @Test fun `Use mine instead - saving the stored age again once TMDB has rated makes it replaces TMDB and it then wins`() {
        val stored = until(0)
        assertEquals(true, resolve(rated, stored).tookOver)
        val again = stored.copy(kind = CertificationResolver.kindFor(cascade, map, rated))
        assertEquals(AgeSetKind.REPLACES_TMDB, again.kind)
        val r = resolve(rated, again)
        assertEquals(0, r.age); assertEquals(AgeSource.SET_HERE, r.source)
        // Through every later change of TMDB's rating, including losing it.
        assertEquals(0, resolve(none, again).age)
        assertEquals(0, resolve(mapOf("DK" to "7"), again).age)
    }

    @Test fun `normalizedAge is resolveAge's age and the old three-argument call is unchanged`() {
        assertEquals(13, CertificationResolver.normalizedAge(cascade, map, rated))
        assertEquals(18, CertificationResolver.normalizedAge(cascade, map, none))
        assertEquals(0, CertificationResolver.normalizedAge(cascade, map, none, until(0)))
        assertEquals(7, CertificationResolver.normalizedAge(cascade, map, rated, replaces(7)))
    }
}
