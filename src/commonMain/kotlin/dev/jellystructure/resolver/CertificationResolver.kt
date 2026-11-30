package dev.jellystructure.resolver

import dev.jellystructure.model.AgeSetHere
import dev.jellystructure.model.AgeSetKind

/** One supported region in the age-rating catalog — display metadata for the Settings cascade editor
 *  and the admin detail trace card. Mirrors `design/app/settings.html`'s `CAT` table exactly. */
data class CertificationRegion(
    val code: String,
    val name: String,
    val system: String,
    val scale: List<String>,
)

/** The fixed catalog of countries an admin can add to the age-rating region cascade. Not fetched from
 *  TMDB — TMDB only supplies the per-title certification for whatever country codes appear in its
 *  `release_dates`/`content_ratings` response; this catalog is display metadata for our own UI. */
object CertificationCatalog {
    val REGIONS: List<CertificationRegion> = listOf(
        CertificationRegion("DK", "Denmark", "Medierådet", listOf("A", "7", "11", "15")),
        CertificationRegion("US", "United States", "MPA", listOf("G", "PG", "PG-13", "R", "NC-17")),
        CertificationRegion("GB", "United Kingdom", "BBFC", listOf("U", "PG", "12", "15", "18")),
        CertificationRegion("DE", "Germany", "FSK", listOf("0", "6", "12", "16", "18")),
        CertificationRegion("SE", "Sweden", "Statens medieråd", listOf("Btl", "7", "11", "15")),
        CertificationRegion("NO", "Norway", "Medietilsynet", listOf("A", "6", "9", "12", "15", "18")),
        CertificationRegion("FR", "France", "CNC", listOf("U", "10", "12", "16", "18")),
        CertificationRegion("NL", "Netherlands", "Kijkwijzer", listOf("AL", "6", "9", "12", "14", "16")),
        CertificationRegion("IE", "Ireland", "IFCO", listOf("G", "PG", "12", "15", "16", "18")),
        CertificationRegion("IS", "Iceland", "SMÁÍS", listOf("L", "7", "9", "12", "16")),
    )
    val BY_CODE: Map<String, CertificationRegion> = REGIONS.associateBy { it.code }
}

/** The resolved age rating for a title: which region's certification won, the code itself, a 0–4
 *  maturity tier (badge colour / range filtering), and whether the cascade missed (last-resort). */
data class Certification(
    val region: String,
    val code: String,
    val tier: Int,
    val fallback: Boolean,
)

/** DEB-6462 (FR-2): where a title's age came from. */
enum class AgeSource(val wire: String) { TMDB("tmdb"), SET_HERE("set_here"), NONE("none") }

/** DEB-6462 (FR-2/FR-6): [age] and its [source]; [tookOver] when an age set until TMDB rates it is no longer used;
 *  [tmdbAge] is TMDB's own age whether or not it is the one in use (null = no TMDB rating). */
data class ResolvedAge(val age: Int, val source: AgeSource, val tookOver: Boolean, val tmdbAge: Int?)

/** The age a title with no rating is treated as (phase 155 FR-AGE1-2): a gate, never a label. */
const val GATE_AGE = 18

/** One row of the region-cascade resolution trace, for the admin detail page's trace card. */
enum class CascadeStepOutcome { USED, SKIPPED, NOT_REACHED }
data class CascadeStep(val region: String, val outcome: CascadeStepOutcome, val certification: Certification? = null)

/**
 * Phase 106 — resolves a title's shown age-rating certification by walking the admin-configured
 * region cascade and taking the first region present in the title's raw per-country TMDB map.
 * Pure/stateless — shared by the backend (item facets, NFO `<mpaa>`, TV DTOs) and the admin FE
 * (pagebar badge, cascade trace card) so both render exactly the same resolution. Never persisted —
 * called fresh against the stored raw map on every read, so re-ordering the cascade in Settings
 * changes what's shown everywhere with no re-scan.
 */
object CertificationResolver {

    // Named codes that aren't purely numeric. Numeric codes fall through to tierForNumber().
    private val NAMED_TIER = mapOf(
        "A" to 0, "U" to 0, "G" to 0, "AL" to 0, "L" to 0, "AA" to 0, "AAA" to 0,
        "TV-Y" to 0, "TV-G" to 0, "BTL" to 0, "NR" to 0,
        "PG" to 1, "TV-PG" to 1,
        "TV-Y7" to 2, "12A" to 2,
        "PG-13" to 3, "TV-14" to 3,
        "R" to 4, "NC-17" to 4, "TV-MA" to 4, "R18" to 4,
    )

    /** Maps a certification code to a 0 (all-ages) .. 4 (adult) maturity tier. Unknown codes → 2 (neutral). */
    fun tierFor(code: String): Int {
        val upper = code.trim().uppercase()
        NAMED_TIER[upper]?.let { return it }
        val n = upper.takeWhile { it.isDigit() }.toIntOrNull()
        if (n != null) return when {
            n <= 5 -> 0
            n <= 8 -> 1
            n <= 12 -> 2
            n <= 15 -> 3
            else -> 4
        }
        return 2
    }

    /** [cascade] is an ordered list of ISO-3166-1 country codes; [certifications] is the title's raw
     *  per-country map (uppercase keys). Returns null when [certifications] is empty, or when no
     *  cascade region has a certification — Phase 119: the cascade is authoritative, no fallback to
     *  a region the admin never configured. */
    fun resolve(cascade: List<String>, certifications: Map<String, String>): Certification? {
        if (certifications.isEmpty()) return null
        for (region in cascade) {
            val code = certifications[region.uppercase()]
            if (!code.isNullOrBlank()) return Certification(region.uppercase(), code, tierFor(code), fallback = false)
        }
        return null
    }

    /** Phase 155 — default cascade-resolved-code -> normalized-age seeding, covering every code in
     *  [CertificationCatalog]'s 10 regional scales plus the common US TV Parental Guidelines codes
     *  (which share the "US" country key with MPA movie ratings under a different vocabulary — see
     *  Media.kt's certifications doc). Real per-title values, not a formula: matches this project's own
     *  library sample exactly for the codes that appear there. An operator's explicit mapping (via
     *  MetadataConfig.ageRatingMap) always wins; this only fills gaps (fresh install, or "Suggest
     *  mappings" for values still unmapped). Named codes only — this phase does not attempt to interpret
     *  bare numeric certifications (a raw "15" already IS its own age; the numeric regional scales
     *  DK/SE/NO/BBFC/DE/FR/NL/IE below list themselves for completeness/documentation, not because the
     *  numeric parse needs help).
     */
    val AGE_SEED: Map<String, Int> = mapOf(
        // All-ages / general
        "A" to 0, "U" to 0, "G" to 0, "AL" to 0, "L" to 0, "Btl" to 0, "TV-Y" to 0, "TV-G" to 0,
        // Young child guidance
        "7" to 7, "TV-Y7" to 7, "Från 7 år" to 7, "PG" to 7, "TV-PG" to 7, "6" to 6,
        // Pre-teen
        "9" to 9, "11" to 11, "10" to 10,
        // Young teen
        "12" to 12, "12A" to 12, "PG-13" to 13, "TV-14" to 14, "14" to 14,
        // Older teen
        "15" to 15, "Från 15 år" to 15, "16" to 16,
        // Adult
        "R" to 17, "TV-MA" to 17, "18" to 18, "NC-17" to 18, "R18" to 18,
    )

    /** DEB-6462 (FR-2): the age TMDB gives the title — its cascade-resolved code's row in [ageRatingMap]. Null is *no TMDB
     *  rating*: nothing resolves, or the resolved code has no row (that code waits under Unmapped certifications). */
    fun tmdbAge(cascade: List<String>, ageRatingMap: Map<String, Int>, certifications: Map<String, String>): Int? =
        resolve(cascade, certifications)?.let { ageRatingMap[it.code] }

    /** DEB-6462 (FR-1): the kind a save decides, from the title's state at that moment. */
    fun kindFor(cascade: List<String>, ageRatingMap: Map<String, Int>, certifications: Map<String, String>): AgeSetKind =
        if (tmdbAge(cascade, ageRatingMap, certifications) != null) AgeSetKind.REPLACES_TMDB else AgeSetKind.UNTIL_TMDB

    /** DEB-6462 (FR-2): which age a title has, and why. Evaluated on every read; nothing is rewritten when TMDB changes. */
    fun resolveAge(cascade: List<String>, ageRatingMap: Map<String, Int>, certifications: Map<String, String>, setHere: AgeSetHere? = null): ResolvedAge {
        val tmdb = tmdbAge(cascade, ageRatingMap, certifications)
        return when {
            setHere == null || (setHere.kind == AgeSetKind.UNTIL_TMDB && tmdb != null) ->
                if (tmdb != null) ResolvedAge(tmdb, AgeSource.TMDB, tookOver = setHere != null, tmdbAge = tmdb)
                else ResolvedAge(GATE_AGE, AgeSource.NONE, tookOver = false, tmdbAge = null)
            else -> ResolvedAge(setHere.age.coerceIn(0, 18), AgeSource.SET_HERE, tookOver = false, tmdbAge = tmdb)
        }
    }

    /** Phase 155 (FR-AGE1-2) — the one number Ravilo ever sees: resolve the title's certification via
     *  the existing cascade, then look it up in the operator's [ageRatingMap]. No cascade match at all
     *  (raw map empty, or none of the configured regions present) or a match with no table entry -> 18,
     *  the safe adults-only default — never null, never a lower guess. A gate value, not a label: never
     *  render this as "18+" for a title that was merely unmapped/uncertified.
     *  DEB-6462 (FR-3): [setHere] is the age an operator set on the title; every reader passes it, and [resolveAge]'s
     *  table decides whether it applies. */
    fun normalizedAge(cascade: List<String>, ageRatingMap: Map<String, Int>, certifications: Map<String, String>, setHere: AgeSetHere? = null): Int =
        resolveAge(cascade, ageRatingMap, certifications, setHere).age

    /** The full cascade trace for the admin detail page: one row per cascade region (used / skipped). */
    fun trace(cascade: List<String>, certifications: Map<String, String>): List<CascadeStep> {
        if (cascade.isEmpty()) return emptyList()
        var used = false
        val steps = cascade.map { region ->
            if (used) return@map CascadeStep(region, CascadeStepOutcome.NOT_REACHED)
            val code = certifications[region.uppercase()]
            if (!code.isNullOrBlank()) {
                used = true
                CascadeStep(region, CascadeStepOutcome.USED, Certification(region.uppercase(), code, tierFor(code), fallback = false))
            } else {
                CascadeStep(region, CascadeStepOutcome.SKIPPED)
            }
        }
        return steps
    }
}
