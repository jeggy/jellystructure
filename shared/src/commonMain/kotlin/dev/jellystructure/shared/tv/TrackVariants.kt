package dev.jellystructure.shared.tv

/**
 * R291 (FR-R291-1, dev review item 1) — R195's same-language versioning, moved here from `PlayerScreen`
 * so the SERVER resolves the viewer's remembered audio choice against the file's track list with the
 * exact code the picker groups and signs with. `PlaybackService.buildAudioTracks(itemDetail)` is the
 * list the ticket — and so the picker — carries, so there is no second list to disagree with.
 *
 * Nothing here touches Compose: kinds, the region table (code + name; the flag is `:ravilo-ui`'s),
 * the (kind, region, ordinal) clustering with R195 §5.3's provenance collapse, the opaque signature
 * `"<kind>|<regionCode>|<ordinal>"` — plus `"|<editionKind>|<year>"` for a track the owner labelled (DEB-10754, FR-9);
 * never `:` or `,`, the wasm prefs parser splits on both — and the audio tier of R181's resolver.
 */
enum class VariantKind { PLAIN, SDH, FORCED, DESCRIBE, COMMENTARY }

val SDH_RE = Regex("""\bsdh\b|\bhi\b|hard of hearing|hearing impaired|\bhearing\b|\bcc\b|closed caption""", RegexOption.IGNORE_CASE)
val AD_RE = Regex("""synstolkning|audio description|\bad\b|\bdescribed\b""", RegexOption.IGNORE_CASE)
val COMMENTARY_RE = Regex("""commentary|kommentar|kommentti|commentaire|coment[aá]rio|commento|commentaar""", RegexOption.IGNORE_CASE)

fun variantKind(title: String?, forced: Boolean): VariantKind = when {
    title != null && COMMENTARY_RE.containsMatchIn(title) -> VariantKind.COMMENTARY
    title != null && SDH_RE.containsMatchIn(title) -> VariantKind.SDH
    title != null && AD_RE.containsMatchIn(title) -> VariantKind.DESCRIBE
    forced -> VariantKind.FORCED
    else -> VariantKind.PLAIN
}

/** R195 (FR-RV §5.2) — the region synonym table: a stable code and the region's own name. `\b`-bounded,
 *  first-match-wins. The UI attaches a flag per code where one exists. */
data class RegionCode(val code: String, val name: String)

val REGION_TABLE: List<Pair<Regex, RegionCode>> = listOf(
    Regex("""\bcastilian\b|\bspain\b|\bes[- ]es\b""", RegexOption.IGNORE_CASE) to RegionCode("es", "España"),
    Regex("""\blatin american?\b|\bes[- ]419\b""", RegexOption.IGNORE_CASE) to RegionCode("419", "Latinoamérica"),
    Regex("""\bbrazil(ian)?\b|\bpt[- ]br\b""", RegexOption.IGNORE_CASE) to RegionCode("br", "Brasil"),
    Regex("""\bportugal\b|\biberian\b|\bpt[- ]pt\b""", RegexOption.IGNORE_CASE) to RegionCode("pt", "Portugal"),
    Regex("""\bsimplified\b|\bzh[- ]hans\b|\bzh[- ]cn\b""", RegexOption.IGNORE_CASE) to RegionCode("cn", "简体"),
    Regex("""\btraditional\b|\bzh[- ]hant\b|\bzh[- ]tw\b""", RegexOption.IGNORE_CASE) to RegionCode("tw", "繁體"),
    Regex("""\bcanad(a|ian)\b""", RegexOption.IGNORE_CASE) to RegionCode("ca", "Canada"),
    Regex("""\beuropean\b""", RegexOption.IGNORE_CASE) to RegionCode("eu", "European"),
)

fun regionOf(title: String?): RegionCode? {
    if (title.isNullOrBlank()) return null
    for ((re, info) in REGION_TABLE) if (re.containsMatchIn(title)) return info
    return null
}

/** R195 (FR-RV §5.3) — release-provenance tokens, used ONLY to collapse a duplicate that differs by release plumbing. */
val PROVENANCE_RE = Regex("""\b(bluray|blu-ray|web-?dl|webrip|itunes|amzn|netflix|hdtv|remux|dvdrip)\b""", RegexOption.IGNORE_CASE)
fun hasProvenanceMarker(title: String?): Boolean = title != null && PROVENANCE_RE.containsMatchIn(title)

/** DEB-10753 (FR-R195-A1) — codec words and channel layouts: plumbing, like provenance, when deciding whether two titles name the same track. */
private val CODEC_RE = Regex(
    """\b(e-?ac-?3|ac-?3|dd\+?|dolby digital( plus)?|dolby|dts(-hd)?( ma)?|truehd|atmos|flac|aac|opus|mp3|l?pcm|stereo|mono|surround|\d(\.\d)?(ch)?)\b""",
    RegexOption.IGNORE_CASE,
)
private val NON_WORD_RE = Regex("""[^\p{L}\p{N}]+""")

/** The title with provenance, codec, channel words and punctuation removed — what is left is what tells two tracks apart. */
internal fun residualTitle(title: String?): String =
    (title ?: "").replace(PROVENANCE_RE, " ").replace(CODEC_RE, " ").replace(NON_WORD_RE, " ").trim().lowercase()

/** One track as the grouping sees it; index-aligned with the caller's own list. */
data class VersionInput(
    val language: String?, val title: String?, val forced: Boolean, val isDefault: Boolean,
    /** DEB-10754 (FR-9) — the owner's label for an audio track; null for none, and always null for a subtitle. */
    val edition: AudioEdition? = null,
)

/** One selectable version within a language: [flatIndex] into the caller's list; [ordinal] within its
 *  (kind, region) cluster; [clusterSize] that cluster's size after the provenance collapse. */
data class VersionCore(
    val flatIndex: Int,
    val kind: VariantKind,
    val region: RegionCode?,
    val ordinal: Int,
    val clusterSize: Int,
    val hadTitleText: Boolean,
    val forced: Boolean,
    val isDefault: Boolean,
    /** DEB-10754 (FR-9) — the track's edition, null when it has none (an empty one is none). */
    val edition: AudioEdition? = null,
)

data class VersionGroup(val language: String?, val versions: List<VersionCore>)

/**
 * R195 (FR-RV §5.4) — the opaque remembered-variant signature. DEB-10754 (FR-9): a track with an edition signs
 * `kind|region|ordinal|<editionKind>|<year>`, either new field empty when absent; a track without one keeps the three
 * fields it always had. The edition's free text never enters a signature (it could hold `:` or `,`).
 */
fun variantSignature(kind: VariantKind, regionCode: String?, ordinal: Int, edition: AudioEdition? = null): String {
    val base = "${kind.name.lowercase()}|${regionCode ?: ""}|$ordinal"
    val e = edition.orNone() ?: return base
    return "$base|${e.kind ?: ""}|${e.year ?: ""}"
}
fun VersionCore.signature(): String = variantSignature(kind, region?.code, ordinal, edition)

/**
 * R195 §3 — one group per language (canonical key, in first-track order), its versions clustered by
 * (kind, region), numbered within the cluster, a provenance-only duplicate collapsed to its first
 * member, and re-flattened in stream order. Exactly what the picker draws and what the signature is
 * built over, on both sides of the wire.
 */
fun groupVersions(entries: List<VersionInput>): List<VersionGroup> {
    val byLanguage = entries.withIndex().groupBy { (_, e) -> canonicalLanguage(e.language) }
    return byLanguage.entries.sortedBy { (_, indexed) -> indexed.first().index }.map { (_, indexed) ->
        val language = indexed.first().value.language
        val withMeta = indexed.map { (flatIdx, e) -> Triple(flatIdx, e, variantKind(e.title, e.forced) to regionOf(e.title)) }
        val versions = withMeta.groupBy { it.third }.values.flatMap { cluster ->
            // DEB-10753 (FR-R195-A1): only tracks whose residual titles are identical are duplicates; a
            // different residual title is a different track, however many release words the cluster holds.
            // DEB-10754 (FR-10): the owner has said two tracks with different editions differ, whatever their titles say.
            val effective = cluster.filterIndexed { i, member ->
                val title = member.second.title
                cluster.take(i).none { earlier ->
                    val earlierTitle = earlier.second.title
                    member.second.edition.orNone() == earlier.second.edition.orNone() &&
                    !title.isNullOrBlank() && !earlierTitle.isNullOrBlank() &&
                        (hasProvenanceMarker(title) || hasProvenanceMarker(earlierTitle)) &&
                        residualTitle(title) == residualTitle(earlierTitle)
                }
            }
            effective.mapIndexed { ordinal, (flatIdx, e, kindRegion) ->
                VersionCore(flatIdx, kindRegion.first, kindRegion.second, ordinal, effective.size, !e.title.isNullOrBlank(), e.forced, e.isDefault, e.edition.orNone())
            }
        }.sortedBy { it.flatIndex }
        VersionGroup(language, versions)
    }
}

/**
 * DEB-10754 (FR-9) — the version a remembered [signature] names, in this order: (1) the exact signature; (2) the same
 * kind, region, edition kind and year; (3) the same kind, region and edition kind (non-null, not `other`), so a viewer
 * who picked the *Original dub* in one classic gets the original dub in the next labelled one; (4) the same kind,
 * region and ordinal — today's match, and the only one a three-field signature reaches. Null when none matches; the
 * caller falls to the language's first PLAIN version, then its first.
 *
 * Steps 2 and 3 read the signature's fifth and fourth fields, so a three-field signature skips them.
 */
fun VersionGroup.versionBySignature(signature: String?): VersionCore? {
    if (signature == null) return null
    versions.firstOrNull { it.signature() == signature }?.let { return it }
    val f = signature.split('|')
    if (f.size < 3) return null
    val (kind, region, ordinal) = Triple(f[0], f[1], f[2])
    val sameSlot = versions.filter { it.kind.name.lowercase() == kind && (it.region?.code ?: "") == region }
    if (f.size >= 5) {
        val (editionKind, year) = f[3] to f[4]
        sameSlot.firstOrNull { (it.edition?.kind ?: "") == editionKind && (it.edition?.year?.toString() ?: "") == year }?.let { return it }
        if (editionKind.isNotEmpty() && editionKind != AudioEditionRules.OTHER) {
            sameSlot.firstOrNull { it.edition?.kind == editionKind }?.let { return it }
        }
    }
    return sameSlot.firstOrNull { it.ordinal.toString() == ordinal }
}

/**
 * R181's audio tier, as the server runs it (FR-R291-1): the remembered `{language, variant}` against
 * [tracks] — [versionBySignature]'s steps first, else the language's first PLAIN version, else its first version;
 * null when the language is not in this file (the next tier, Jellyfin's own default, then decides).
 * Returns an index INTO [tracks], never a Jellyfin stream index — the caller maps it.
 */
fun resolveAudioChoice(audioLanguage: String?, audioVariant: String?, tracks: List<VersionInput>): Int? {
    val lang = audioLanguage ?: return null
    val group = groupVersions(tracks).firstOrNull { sameLanguage(it.language, lang) } ?: return null
    return (group.versionBySignature(audioVariant) ?: group.versions.firstOrNull { it.kind == VariantKind.PLAIN } ?: group.versions.firstOrNull())?.flatIndex
}
