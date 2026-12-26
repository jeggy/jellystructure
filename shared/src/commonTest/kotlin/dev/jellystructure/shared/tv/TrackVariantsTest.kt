package dev.jellystructure.shared.tv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** R291 (FR-R291-1) — the server resolves the remembered audio choice with the picker's own grouping and signature. */
class TrackVariantsTest {
    private fun t(lang: String?, title: String?, def: Boolean = false) = VersionInput(lang, title, forced = false, isDefault = def)

    @Test
    fun `kinds and regions come from the title alone`() {
        assertEquals(VariantKind.SDH, variantKind("English (SDH)", false))
        assertEquals(VariantKind.DESCRIBE, variantKind("Dansk - Synstolkning - AAC", false))
        assertEquals(VariantKind.COMMENTARY, variantKind("Director's commentary", false))
        assertEquals(VariantKind.FORCED, variantKind("Forced", true))
        assertEquals(VariantKind.PLAIN, variantKind("Dansk - Dolby Digital 5.1", false))
        assertEquals("br", regionOf("Português (Brazil)")?.code); assertNull(regionOf("Português"))
    }

    @Test
    fun `versions are numbered within their kind-and-region cluster and signed the way the picker signs them`() {
        val tracks = listOf(t("eng", "English"), t("eng", "English (SDH)"), t("dan", "Dansk"), t("eng", "English 2"))
        val eng = groupVersions(tracks).first { it.language == "eng" }
        assertEquals(listOf("plain||0", "sdh||0", "plain||1"), eng.versions.map { it.signature() })
        assertEquals(listOf(0, 1, 3), eng.versions.map { it.flatIndex })
        assertEquals(2, eng.versions[2].clusterSize)
    }

    @Test
    fun `a provenance-only duplicate collapses to its first member`() {
        val tracks = listOf(t("eng", "English BluRay"), t("eng", "English WEB-DL"))
        assertEquals(1, groupVersions(tracks).single().versions.size)
    }

    @Test
    fun `the remembered signature wins then plain then first and a code granularity change still matches`() {
        val tracks = listOf(t("eng", "English (SDH)"), t("eng", "English", def = true), t("da", "Dansk"))
        assertEquals(0, resolveAudioChoice("en", "sdh||0", tracks), "exact variant")
        assertEquals(1, resolveAudioChoice("eng", "plain||7", tracks), "unknown variant ⇒ the language's first plain")
        assertEquals(2, resolveAudioChoice("dan", null, tracks), "ISO-639-2 vs 639-1 is the same language")
        assertNull(resolveAudioChoice("fo", null, tracks), "a language not in this file falls through")
        assertNull(resolveAudioChoice(null, "plain||0", tracks))
    }

    @Test
    fun `a provenance token with a bare title still collapses`() {
        val tracks = listOf(t("eng", "English"), t("eng", "English (BluRay)"))
        assertEquals(listOf(0), groupVersions(tracks).single().versions.map { it.flatIndex })
        assertEquals(1, groupVersions(tracks).single().versions.single().clusterSize)
    }

    @Test
    fun `codec and channel words are plumbing too`() {
        val tracks = listOf(t("eng", "AC3 5.1 - English"), t("eng", "DTS-HD MA 7.1 - English (BluRay)"))
        assertEquals(1, groupVersions(tracks).single().versions.size)
    }

    // DEB-10753: two different dubs, one title mentions a release word — both stay (titles paraphrase the report, no library title).
    private val twoDanishDubs = listOf(
        t("dan", "AC3 5.1 - Danish audio from 1997 (Commonly found sound track on VHS/DVD/BLURAY)"),
        t("dan", "FLAC 1.0 - Original theatrical danish audio from 1955 (Found on VHS tapes)"),
        t("eng", "AC3 5.1 - English audio (Commonly found sound track on DVD/BLURAY)"),
        t("eng", "DTS-HD MA 5.1 - English audio (Found on BluRay)", def = true),
        t("eng", "AC3 2.0 - Commentary with the filmmakers"),
    )

    @Test
    fun `two different dubs are both visible even when one title says BluRay`() {
        val groups = groupVersions(twoDanishDubs)
        assertEquals(2, groups.first { it.language == "dan" }.versions.size)
        val eng = groups.first { it.language == "eng" }.versions
        assertEquals(listOf(VariantKind.PLAIN, VariantKind.PLAIN, VariantKind.COMMENTARY), eng.map { it.kind })
        assertEquals(1, resolveAudioChoice("dan", "plain||1", twoDanishDubs))
    }

    @Test
    fun `the already-visible track keeps its ordinal and the formerly hidden later track gets the next`() {
        val dan = groupVersions(twoDanishDubs).first { it.language == "dan" }.versions
        assertEquals(listOf("plain||0", "plain||1"), dan.map { it.signature() })
        assertEquals(listOf(0, 1), dan.map { it.flatIndex })
        assertEquals(0, resolveAudioChoice("dan", "plain||0", twoDanishDubs))
    }

    @Test
    fun `two untitled-by-provenance Danish tracks stay visible`() {
        val tracks = listOf(t("dan", "Dansk - Dolby Digital 5.1"), t("dan", "Dansk - Original 1992 mono"))
        assertEquals(2, groupVersions(tracks).single().versions.size)
    }

    // ── DEB-10754 (FR-1, FR-9, FR-10) — editions ──────────────────────────────────────────────

    private fun e(kind: String? = null, year: Int? = null, text: String? = null) = AudioEdition(kind, year, text)
    private fun te(lang: String?, title: String?, edition: AudioEdition?) = VersionInput(lang, title, forced = false, isDefault = false, edition = edition)

    @Test
    fun `a track with no edition keeps its three-field signature and one with an edition signs kind and year`() {
        assertEquals("plain||0", variantSignature(VariantKind.PLAIN, null, 0))
        assertEquals("plain||0", variantSignature(VariantKind.PLAIN, null, 0, AudioEdition()), "an empty edition is none")
        assertEquals("plain||1|original|1962", variantSignature(VariantKind.PLAIN, null, 1, e("original", 1962)))
        assertEquals("plain||1||1962", variantSignature(VariantKind.PLAIN, null, 1, e(year = 1962)))
        assertEquals("plain||1|new|", variantSignature(VariantKind.PLAIN, null, 1, e("new")))
        assertEquals("plain||0|other|", variantSignature(VariantKind.PLAIN, null, 0, e("other", text = "Kino, mix: 2")), "the free text never enters a signature")
        assertEquals("plain||0|other|1998", variantSignature(VariantKind.PLAIN, null, 0, e("other", 1998, "x:y")))
    }

    private val labelled = listOf(
        te("dan", "Dansk", e("original", 1962)),
        te("dan", "Dansk 5.1", e("new", 1998)),
        te("eng", "English", null),
    )

    @Test
    fun `groupVersions signs a labelled track with its edition and an unlabelled one as before`() {
        val dan = groupVersions(labelled).first { it.language == "dan" }.versions
        assertEquals(listOf("plain||0|original|1962", "plain||1|new|1998"), dan.map { it.signature() })
        assertEquals("plain||0", groupVersions(labelled).first { it.language == "eng" }.versions.single().signature())
    }

    @Test
    fun `step 1 the exact signature wins`() {
        assertEquals(1, resolveAudioChoice("dan", "plain||1|new|1998", labelled))
    }

    @Test
    fun `step 2 the same edition kind and year wins over the ordinal when the file is reordered`() {
        val reordered = listOf(labelled[1], labelled[0])   // the 1998 dub is now first
        assertEquals(1, resolveAudioChoice("dan", "plain||0|original|1962", reordered), "1962 dub follows its year, not its old ordinal")
        assertEquals(0, resolveAudioChoice("dan", "plain||1|new|1998", reordered))
    }

    @Test
    fun `step 3 the same edition kind matches in a file whose year differs`() {
        val other = listOf(te("dan", "Dansk", e("new", 2004)), te("dan", "Dansk", e("original", 1971)))
        assertEquals(1, resolveAudioChoice("dan", "plain||0|original|1962", other), "the original dub of the next classic")
    }

    @Test
    fun `step 3 never matches on other`() {
        val other = listOf(te("dan", "A", e("other", 1980, "Kino")), te("dan", "B", e("other", 1990, "TV")))
        // No exact, no year match, `other` is not a kind to carry over: falls to the ordinal (step 4), here 0 -> first.
        assertEquals(0, resolveAudioChoice("dan", "plain||0|other|2000", other))
        assertEquals(1, resolveAudioChoice("dan", "plain||1|other|2000", other), "step 4: kind, region, ordinal")
    }

    @Test
    fun `step 4 a three-field remembered signature still reaches a labelled file by ordinal`() {
        assertEquals(1, resolveAudioChoice("dan", "plain||1", labelled))
        assertEquals(0, resolveAudioChoice("dan", "plain||0", labelled))
    }

    @Test
    fun `step 4 a five-field signature reaches an unlabelled file by ordinal`() {
        val plain = listOf(t("dan", "Dansk 2.0"), t("dan", "Dansk 5.1 original"))
        assertEquals(1, resolveAudioChoice("dan", "plain||1|original|1962", plain))
    }

    @Test
    fun `step 5 a signature nothing matches falls to the first plain version`() {
        val tracks = listOf(te("dan", "Dansk (Commentary)", null), te("dan", "Dansk", e("new", 1998)))
        assertEquals(1, resolveAudioChoice("dan", "sdh||0|original|1962", tracks))
        assertEquals(1, resolveAudioChoice("dan", null, tracks))
    }

    @Test
    fun `rememberedAudioIndex reads the edition on a TrackInput`() {
        val audio = listOf(
            TrackInput(0, "dan", "Dansk", edition = e("new", 1998)),
            TrackInput(1, "dan", "Dansk", edition = e("original", 1962)),
        )
        val choice = RememberedChoice(audioLanguage = "dan", audioVariant = "plain||0|original|1962")
        assertEquals(1, rememberedAudioIndex(choice, audio))
        assertEquals("plain||1|original|1962", variantSignatureAt(audio, 1))
    }

    @Test
    fun `FR-10 tracks with different editions are never collapsed even when their titles are the same release`() {
        val tracks = listOf(te("dan", "Dansk BluRay", e("original", 1955)), te("dan", "Dansk WEB-DL", e("new", 1998)))
        assertEquals(2, groupVersions(tracks).single().versions.size)
        val oneLabelled = listOf(te("dan", "Dansk BluRay", e(year = 1955)), te("dan", "Dansk WEB-DL", null))
        assertEquals(2, groupVersions(oneLabelled).single().versions.size, "a label on one and none on the other differ")
        val sameYearOtherKind = listOf(te("dan", "Dansk BluRay", e("tv", 1980)), te("dan", "Dansk WEB-DL", e("theatrical", 1980)))
        assertEquals(2, groupVersions(sameYearOtherKind).single().versions.size)
    }

    @Test
    fun `FR-10 tracks with the same edition or none still collapse`() {
        val same = listOf(te("dan", "Dansk BluRay", e("original", 1955)), te("dan", "Dansk WEB-DL", e("original", 1955)))
        assertEquals(1, groupVersions(same).single().versions.size)
        val none = listOf(te("dan", "Dansk BluRay", null), te("dan", "Dansk WEB-DL", AudioEdition()))
        assertEquals(1, groupVersions(none).single().versions.size, "an empty edition is none")
    }

    // ── FR-1 — the data shape ─────────────────────────────────────────────────────────────────

    @Test
    fun `an edition is valid by FR-1's limits`() {
        val latest = 2027
        assertNull(AudioEditionRules.problem("original", 1962, null, latest))
        assertNull(AudioEditionRules.problem(null, 1962, null, latest), "a year with no kind is the likeliest label")
        assertNull(AudioEditionRules.problem(null, null, null, latest), "all empty clears")
        assertNull(AudioEditionRules.problem("other", null, "x".repeat(30), latest))
        assertNull(AudioEditionRules.problem("other", 2027, "Kino", latest), "next year is the last allowed")
        assertNull(AudioEditionRules.problem("other", null, "😀".repeat(30), latest), "30 code points, 60 chars")
        assertNotNull(AudioEditionRules.problem("other", null, "x".repeat(31), latest))
        assertNotNull(AudioEditionRules.problem("original", 1899, null, latest))
        assertNotNull(AudioEditionRules.problem("original", 2028, null, latest))
        assertNotNull(AudioEditionRules.problem("original", null, "text", latest), "text only with other")
        assertNotNull(AudioEditionRules.problem(null, null, "text", latest))
        assertNotNull(AudioEditionRules.problem("other", null, "   ", latest), "other needs a text")
        assertNotNull(AudioEditionRules.problem("other", null, "a\nb", latest), "one line")
        assertNotNull(AudioEditionRules.problem("surround", null, null, latest), "kind from the fixed list")
    }

    // ── the wire ───────────────────────────────────────────────────────────────────────────────

    @Test
    fun `a ticket track without an edition decodes and an unknown kind decodes`() {
        val old = RaviloWireJson.decodeFromString(AudioTrack.serializer(), """{"index":1,"language":"dan","label":"Dansk"}""")
        assertNull(old.edition)
        val future = RaviloWireJson.decodeFromString(AudioTrack.serializer(), """{"index":1,"language":"dan","label":"Dansk","edition":{"kind":"director_cut","year":1962,"extra":1}}""")
        assertEquals(AudioEdition("director_cut", 1962, null), future.edition)
        val cast = RaviloWireJson.decodeFromString(CastTrack.serializer(), """{"index":0,"edition":{"year":1998}}""")
        assertEquals(1998, cast.edition?.year)
        val screen = RaviloWireJson.decodeFromString(ScreenTrack.serializer(), """{"index":0}""")
        assertNull(screen.edition)
    }
}
