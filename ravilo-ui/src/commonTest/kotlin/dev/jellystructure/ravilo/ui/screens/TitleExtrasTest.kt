package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.shared.tv.TvExtra
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * DEB-11525 (DEB-11501, a-title-shows-its-extras FR-7, FR-10) — the Extras tab's pure rules: which tabs a title draws and in what order, how a series'
 * extras are headed, what a card says, and how the TV's grid moves. The page's keys and the way back from the player are walked in
 * `TitleExtrasTabTest` (desktop) and `MovieDetailFocusTest` (Android).
 */
class TitleExtrasTest {
    private fun x(id: String, season: Int? = null, kind: String = "featurette") = TvExtra(id = id, title = "Extra $id", kind = kind, season = season)

    private fun seasonN(n: Int) = "Season $n"

    // ── the tabs (FR-7) ──

    @Test fun `a film draws Extras after Details and before Cast and Crew, only when it has an extra`() {
        assertEquals(
            listOf(TitleTab.DETAILS, TitleTab.EXTRAS, TitleTab.CAST, TitleTab.RELATED),
            titleTabs(series = false, hasRelated = true, hasCast = true, hasDetails = true, hasExtras = true),
        )
        assertEquals(
            listOf(TitleTab.DETAILS, TitleTab.CAST, TitleTab.RELATED),
            titleTabs(series = false, hasRelated = true, hasCast = true, hasDetails = true, hasExtras = false),
        )
    }

    @Test fun `a series draws Episodes, Details, Extras, Cast and Crew, More Like This`() {
        assertEquals(
            listOf(TitleTab.EPISODES, TitleTab.DETAILS, TitleTab.EXTRAS, TitleTab.CAST, TitleTab.RELATED),
            titleTabs(series = true, hasRelated = true, hasCast = true, hasDetails = true, hasExtras = true),
        )
        assertEquals(listOf(TitleTab.EPISODES, TitleTab.EXTRAS), titleTabs(series = true, hasRelated = false, hasCast = false, hasDetails = false, hasExtras = true))
    }

    @Test fun `with no extras the tab is not drawn and the row closes up`() {
        assertEquals(listOf(TitleTab.EPISODES), titleTabs(series = true, hasRelated = false, hasCast = false, hasDetails = false))
        assertEquals(emptyList(), titleTabs(series = false, hasRelated = false, hasCast = false, hasDetails = false))
    }

    @Test fun `the Extras tab's label is the new xt key, never album music's ed extras`() {
        assertEquals("xt.tab", TitleTab.EXTRAS.labelKey)
    }

    // ── a series' headings (FR-7) ──

    @Test fun `a film's extras are one section with no heading`() {
        val s = extraSections(listOf(x("a"), x("b")), seriesName = null, seasonHeading = ::seasonN)
        assertEquals(1, s.size)
        assertNull(s.single().heading)
        assertEquals(listOf("a", "b"), s.single().extras.map { it.id })
    }

    @Test fun `a series heads its own extras with its name, then Season N for each season`() {
        val s = extraSections(listOf(x("own"), x("s1", 1), x("s2a", 2), x("s2b", 2)), seriesName = "Saltwind", seasonHeading = ::seasonN)
        assertEquals(listOf("Saltwind", "Season 1", "Season 2"), s.map { it.heading })
        assertEquals(listOf(listOf("own"), listOf("s1"), listOf("s2a", "s2b")), s.map { sec -> sec.extras.map { it.id } })
    }

    @Test fun `a series with only its own extras draws no heading at all`() {
        val s = extraSections(listOf(x("a"), x("b")), seriesName = "Saltwind", seasonHeading = ::seasonN)
        assertEquals(1, s.size)
        assertNull(s.single().heading)
    }

    @Test fun `a series with only season extras draws the season headings and none for the series`() {
        val s = extraSections(listOf(x("s1", 1), x("s3", 3)), seriesName = "Saltwind", seasonHeading = ::seasonN)
        assertEquals(listOf("Season 1", "Season 3"), s.map { it.heading })
    }

    @Test fun `the wire's order holds, Specials last as on the Episodes tab`() {
        val s = extraSections(listOf(x("own"), x("s1", 1), x("sp", 0)), seriesName = "Saltwind") { if (it == 0) "Specials" else seasonN(it) }
        assertEquals(listOf("Saltwind", "Season 1", "Specials"), s.map { it.heading })
    }

    @Test fun `no extras are no sections`() {
        assertEquals(emptyList(), extraSections(emptyList(), "Saltwind", ::seasonN))
    }

    // ── the card (FR-6, FR-7) ──

    @Test fun `the nine kinds map to their keys and a kind this app does not know reads as Extra`() {
        assertEquals("xt.kind.trailer", extraKindOf("trailer").labelKey)
        assertEquals("xt.kind.behind", extraKindOf("behind_the_scenes").labelKey)
        assertEquals("xt.kind.deleted", extraKindOf("deleted_scene").labelKey)
        assertEquals("xt.kind.extra", extraKindOf("extra").labelKey)
        assertEquals(ExtraKind.EXTRA, extraKindOf("blooper_reel_from_the_future"))
        assertEquals(9, ExtraKind.entries.size)
        for (k in ExtraKind.entries) assertEquals(k, extraKindOf(k.wire))
    }

    @Test fun `a runtime rounds to the nearest minute and is at least one, or nothing`() {
        assertEquals(24, extraMinutes(24 * 60_000L))
        assertEquals(2, extraMinutes(90_000L))
        assertEquals(1, extraMinutes(20_000L))
        assertNull(extraMinutes(null))
        assertNull(extraMinutes(0L))
    }

    @Test fun `a started extra speaks its percent, a played one speaks Watched instead, an untouched one neither`() {
        assertEquals(40, extraPercentWatched(0.40f, played = false))
        assertEquals(1, extraPercentWatched(0.001f, played = false))
        assertEquals(99, extraPercentWatched(0.999f, played = false))
        assertNull(extraPercentWatched(0.4f, played = true))
        assertNull(extraPercentWatched(0f, played = false))
    }

    @Test fun `the progress bar draws only on a started extra that is not played`() {
        assertEquals(true, extraShowsBar(0.4f, played = false))
        assertEquals(false, extraShowsBar(0f, played = false))
        assertEquals(false, extraShowsBar(0.4f, played = true))
    }

    // ── the TV's grid: four across, Down never skips a row (FR-7) ──

    private fun spans(vararg sizes: Int, columns: Int = 4) =
        extraRowSpans(sizes.mapIndexed { i, n -> ExtraSection("h$i", (0 until n).map { x("s$i-$it") }) }, columns)

    @Test fun `four across, a fifth starts a second row, and a section always starts a new row`() {
        assertEquals(listOf(ExtraRowSpan(0, 0, 4), ExtraRowSpan(0, 4, 1)), spans(5))
        assertEquals(listOf(ExtraRowSpan(0, 0, 1), ExtraRowSpan(1, 1, 2), ExtraRowSpan(2, 3, 4), ExtraRowSpan(2, 7, 1)), spans(1, 2, 5))
    }

    @Test fun `Down from the tab's first row leaves up, and Down from the last row stays`() {
        val s = spans(5)
        assertEquals(GridStep.LeaveUp, extraStep(s, 2, GridKey.UP))
        assertEquals(GridStep.Stay, extraStep(s, 4, GridKey.DOWN))
    }

    @Test fun `Down and Up keep the column and fall to the last card of a shorter row`() {
        val s = spans(5)
        assertEquals(GridStep.To(4), extraStep(s, 0, GridKey.DOWN))
        assertEquals(GridStep.To(4), extraStep(s, 3, GridKey.DOWN))   // column 3 of a row of one
        assertEquals(GridStep.To(0), extraStep(s, 4, GridKey.UP))
    }

    @Test fun `Down and Up cross from a section into the next and back, a row at a time`() {
        val s = spans(2, 3)   // [0 1] then [2 3 4]
        assertEquals(GridStep.To(2), extraStep(s, 0, GridKey.DOWN))
        assertEquals(GridStep.To(3), extraStep(s, 1, GridKey.DOWN))
        assertEquals(GridStep.To(1), extraStep(s, 4, GridKey.UP))   // column 2 of a row of two lands on its last card
        assertEquals(GridStep.To(0), extraStep(s, 2, GridKey.UP))
    }

    @Test fun `nothing wraps in a row`() {
        val s = spans(3)
        assertEquals(GridStep.Stay, extraStep(s, 0, GridKey.LEFT))
        assertEquals(GridStep.To(1), extraStep(s, 0, GridKey.RIGHT))
        assertEquals(GridStep.Stay, extraStep(s, 2, GridKey.RIGHT))
        assertEquals(GridStep.To(1), extraStep(s, 2, GridKey.LEFT))
    }

    @Test fun `a section never lets a row jump over another`() {
        val s = spans(4, 1, 4)
        var at = 0
        val rows = mutableListOf(at)
        repeat(2) { at = (extraStep(s, at, GridKey.DOWN) as GridStep.To).index; rows += at }
        assertEquals(listOf(0, 4, 5), rows)
    }

    // ── the window: a heading travels with its row (FR-7) ──

    @Test fun `a section with a heading brings its heading to the window's top, even past the end of the content`() {
        assertEquals(300f, extraWindowTarget(hasHeading = true, sectionTop = 300f, rowTop = 340f, rowHeight = 180f, scroll = 0f, windowHeight = 400f, clearPx = 24f))
        assertEquals(0f, extraWindowTarget(hasHeading = true, sectionTop = 0f, rowTop = 40f, rowHeight = 180f, scroll = 300f, windowHeight = 400f, clearPx = 24f))
    }

    @Test fun `a section with no heading scrolls only as far as the row needs`() {
        assertEquals(0f, extraWindowTarget(hasHeading = false, sectionTop = 0f, rowTop = 10f, rowHeight = 180f, scroll = 0f, windowHeight = 400f, clearPx = 24f))
        // A third row whose foot is 20 px below the window: the window moves down by 20 + the clear.
        assertEquals(44f, extraWindowTarget(hasHeading = false, sectionTop = 0f, rowTop = 240f, rowHeight = 180f, scroll = 0f, windowHeight = 400f, clearPx = 24f))
    }

    @Test fun `the computer draws as many 240 px cards as the column holds, at least one`() {
        assertEquals(5, extraDesktopColumns(available = 1384f, minWidth = 240f, gap = 16f))
        assertEquals(4, extraDesktopColumns(available = 1100f, minWidth = 240f, gap = 16f))
        assertEquals(1, extraDesktopColumns(available = 200f, minWidth = 240f, gap = 16f))
        assertEquals(2, extraDesktopColumns(available = 496f, minWidth = 240f, gap = 16f))
    }
}
