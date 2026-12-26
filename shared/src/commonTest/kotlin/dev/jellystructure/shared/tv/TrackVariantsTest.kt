package dev.jellystructure.shared.tv

import kotlin.test.Test
import kotlin.test.assertEquals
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
}
