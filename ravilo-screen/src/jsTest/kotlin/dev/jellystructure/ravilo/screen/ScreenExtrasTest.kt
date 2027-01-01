package dev.jellystructure.ravilo.screen

import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.TvExtra
import dev.jellystructure.ravilo.i18n.t
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-11676 (DEB-11501, a-title-shows-its-extras FR-7, FR-10) — the Samsung Extras tab's rules, under Node. */
class ScreenExtrasTest {
    private fun extra(n: Int, season: Int? = null, kind: String = "featurette", runtimeMs: Long? = 12 * 60_000L, progress: Float = 0f, played: Boolean = false) =
        TvExtra(id = "x$n", title = "Extra $n", kind = kind, runtimeMs = runtimeMs, season = season, progress = progress, played = played)

    private val say = { key: String, vars: Map<String, String> -> t(key, "en", vars) }

    // FR-7 — Details · Extras · Cast & Crew · More Like This; a series: Episodes · Details · Extras · Cast & Crew · More Like This. Never drawn without an extra.
    @Test fun extrasIsDrawnOnlyWithExtrasAndSitsAfterDetails() {
        assertEquals(listOf(DetailTab.DETAILS, DetailTab.EXTRAS, DetailTab.CAST, DetailTab.RELATED), detailTabs(false, true, true, true, hasExtras = true))
        assertEquals(listOf(DetailTab.EPISODES, DetailTab.DETAILS, DetailTab.EXTRAS, DetailTab.CAST, DetailTab.RELATED), detailTabs(true, true, true, true, hasExtras = true))
        assertEquals(listOf(DetailTab.DETAILS, DetailTab.CAST, DetailTab.RELATED), detailTabs(false, true, true, true, hasExtras = false))
        assertEquals(listOf(DetailTab.EXTRAS), detailTabs(false, false, false, false, hasExtras = true))
        assertEquals("extras", DetailTab.EXTRAS.id)
        assertEquals("xt.tab", DetailTab.EXTRAS.labelKey)
        assertEquals("Extras", t(DetailTab.EXTRAS.labelKey, "en"))
    }

    // FR-7 — Left and Right from the Extras tab walk the tab row in that order.
    @Test fun leftAndRightWalkTheTabRowThroughExtras() {
        val tabs = detailTabs(false, true, true, true, hasExtras = true)
        assertEquals(DetailTab.EXTRAS, neighbourTab(tabs, DetailTab.DETAILS, 1))
        assertEquals(DetailTab.CAST, neighbourTab(tabs, DetailTab.EXTRAS, 1))
        assertEquals(DetailTab.DETAILS, neighbourTab(tabs, DetailTab.EXTRAS, -1))
    }

    // FR-6 — `kind` is a string: a value this build does not know decodes, and is drawn as *Extra*.
    @Test fun anUnknownKindDecodesAndReadsAsExtra() {
        val decoded = RaviloWireJson.decodeFromString(TvExtra.serializer(),
            """{"id":"e1","title":"Commentary","kind":"audio_commentary_from_a_newer_server","runtime_ms":90000,"progress":0.5,"played":false,"field_from_the_future":1}""")
        assertEquals("audio_commentary_from_a_newer_server", decoded.kind)
        assertEquals(ExtraKind.EXTRA, extraKindOf(decoded.kind))
        assertEquals("Extra · 2 min", extraKindLine(decoded, say))
        assertEquals(ExtraKind.DELETED, extraKindOf("deleted_scene"))
        assertEquals(ExtraKind.BEHIND, extraKindOf("behind_the_scenes"))
    }

    @Test fun everyKindHasAWordInEnglishDanishAndFaroese() {
        for (kind in ExtraKind.entries) for (lang in listOf("en", "da", "fo")) assertTrue(t(kind.labelKey, lang).isNotBlank() && t(kind.labelKey, lang) != kind.labelKey, "${kind.labelKey} in $lang")
    }

    // FR-7 — a film is one section with no heading; a series heads its own extras with its name only when it has seasons' extras too.
    @Test fun aFilmIsOneSectionWithNoHeading() {
        val sections = extraSections(listOf(extra(1), extra(2)), null) { "Season $it" }
        assertEquals(1, sections.size)
        assertNull(sections[0].heading)
        assertEquals(emptyList(), extraSections(emptyList(), null) { "Season $it" })
    }

    @Test fun aSeriesHeadsItsOwnExtrasWithItsNameThenEachSeason() {
        val all = listOf(extra(1), extra(2), extra(3, season = 1), extra(4, season = 2), extra(5, season = 2))
        val sections = extraSections(all, "Saltwind") { "Season $it" }
        assertEquals(listOf<String?>("Saltwind", "Season 1", "Season 2"), sections.map { it.heading })
        assertEquals(listOf(2, 1, 2), sections.map { it.extras.size })
    }

    @Test fun aSeriesWithOnlyItsOwnExtrasDrawsNoHeading() {
        val sections = extraSections(listOf(extra(1), extra(2)), "Saltwind") { "Season $it" }
        assertEquals(listOf<String?>(null), sections.map { it.heading })
    }

    @Test fun aSeriesWithOnlySeasonExtrasStartsAtTheSeasonHeading() {
        val sections = extraSections(listOf(extra(1, season = 2)), "Saltwind") { "Season $it" }
        assertEquals(listOf<String?>("Season 2"), sections.map { it.heading })
    }

    // FR-7 — four across, a fifth starts a second row, and a section always starts a new row.
    @Test fun rowsAreFourAcrossAndASectionStartsANewRow() {
        val films = extraSections((1..5).map { extra(it) }, null) { "S$it" }
        assertEquals(listOf(ExtraRowSpan(0, 0, 4), ExtraRowSpan(0, 4, 1)), extraRowSpans(films))
        val series = extraSections(listOf(extra(1), extra(2), extra(3, season = 1), extra(4, season = 1)), "Saltwind") { "S$it" }
        assertEquals(listOf(ExtraRowSpan(0, 0, 2), ExtraRowSpan(1, 2, 2)), extraRowSpans(series))
    }

    // FR-7 — Down never skips a row, keeps the column, and crosses into the next section; Up from the first row leaves for the tab; nothing wraps.
    @Test fun theGridWalksByRowAndNeverSkipsOne() {
        val spans = extraRowSpans(extraSections((1..5).map { extra(it) }, null) { "S$it" })
        assertEquals(GridStep.To(4), extraStep(spans, 0, GridKey.DOWN))
        assertEquals(GridStep.To(4), extraStep(spans, 3, GridKey.DOWN))   // the shorter row below: its last card
        assertEquals(GridStep.To(0), extraStep(spans, 4, GridKey.UP))
        assertEquals(GridStep.Stay, extraStep(spans, 4, GridKey.DOWN))
        assertEquals(GridStep.LeaveUp, extraStep(spans, 2, GridKey.UP))
        assertEquals(GridStep.Stay, extraStep(spans, 0, GridKey.LEFT))
        assertEquals(GridStep.Stay, extraStep(spans, 3, GridKey.RIGHT))
        assertEquals(GridStep.Stay, extraStep(spans, 4, GridKey.RIGHT))   // the last row's last card
        assertEquals(GridStep.To(1), extraStep(spans, 0, GridKey.RIGHT))
    }

    @Test fun downCrossesIntoTheNextSection() {
        val spans = extraRowSpans(extraSections(listOf(extra(1), extra(2), extra(3, season = 1), extra(4, season = 1), extra(5, season = 1)), "Saltwind") { "S$it" })
        assertEquals(GridStep.To(2), extraStep(spans, 0, GridKey.DOWN))
        assertEquals(GridStep.To(3), extraStep(spans, 1, GridKey.DOWN))
        assertEquals(GridStep.To(1), extraStep(spans, 3, GridKey.UP))
    }

    // FR-7 — *Kind · n min*, the kind alone with no runtime; the spoken line, the bar and the ✓.
    @Test fun theCardsWords() {
        assertEquals("Featurette · 12 min", extraKindLine(extra(1), say))
        assertEquals("Deleted scene", extraKindLine(extra(1, kind = "deleted_scene", runtimeMs = null), say))
        assertEquals("Extra 1, Featurette, 12 minutes", extraSpoken(extra(1), say))
        assertEquals("Extra 1, Featurette, 12 minutes, 40 percent watched", extraSpoken(extra(1, progress = 0.4f), say))
        assertEquals("Extra 1, Featurette, 12 minutes, Watched", extraSpoken(extra(1, played = true), say))
        assertEquals(1, extraMinutes(10_000))
        assertNull(extraMinutes(null))
        assertNull(extraMinutes(0))
        assertTrue(extraShowsBar(0.4f, false))
        assertTrue(!extraShowsBar(0f, false) && !extraShowsBar(0.9f, true))
    }

    // FR-10 — an extra plays as a film with its own name, and its title's name as the context line: no series, no segments, nothing after it.
    @Test fun anExtraPlaysAsAFilmWithTheTitleAsItsContextLine() {
        val request = extraPlayRequest(extra(7), "The Title")
        assertEquals("x7", request.id)
        assertEquals(MediaKind.MOVIE, request.kind)
        assertEquals("Extra 7", request.title)
        assertEquals(false, request.startOver)
        val context = request.context!!
        assertEquals("movie", context.kind)
        assertEquals("The Title", context.kicker)
        assertNull(context.seriesId)
        assertNull(context.seriesName)
        assertNull(context.segments)
        assertNull(context.nextId)
        assertEquals(emptyList(), context.following)
        assertEquals(emptyList(), context.seasons)
    }
}
