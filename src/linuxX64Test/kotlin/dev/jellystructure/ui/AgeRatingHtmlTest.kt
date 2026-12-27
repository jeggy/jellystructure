package dev.jellystructure.ui

import dev.jellystructure.model.AgeRatingAnswer
import dev.jellystructure.model.AgeSetHereAnswer
import dev.jellystructure.model.AgeTitleRow
import dev.jellystructure.model.NoRatingRow
import dev.jellystructure.model.SetHereRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-6462 (FR-5, FR-8, FR-9) — the card in every state the spec lists, and the tab's two views. The builders draw the server's
 * [AgeRatingAnswer]; these fix what each state says and offers, and that no state shows a bare 18 as a rating.
 */
class AgeRatingHtmlTest {
    private val cascade = listOf("DK", "US")
    private val at = 1_795_910_400L   // 29 Nov 2026, 00:00 UTC

    private fun none() = AgeRatingAnswer(age = 18, source = "none", tmdbTookOver = false)
    private fun fromTmdb() = AgeRatingAnswer(age = 13, source = "tmdb", tmdbTookOver = false, tmdbRegion = "US", tmdbCode = "PG-13", tmdbAge = 13)
    private fun until(age: Int = 0) = AgeRatingAnswer(age = age, source = "set_here", tmdbTookOver = false, setHere = AgeSetHereAnswer(age, "until_tmdb", "admin", at))
    private fun replaces() = AgeRatingAnswer(age = 7, source = "set_here", tmdbTookOver = false, tmdbRegion = "US", tmdbCode = "PG-13", tmdbAge = 13,
        setHere = AgeSetHereAnswer(7, "replaces_tmdb", "admin", at))
    private fun tookOver() = AgeRatingAnswer(age = 0, source = "tmdb", tmdbTookOver = true, tmdbRegion = "DK", tmdbCode = "A", tmdbAge = 0,
        setHere = AgeSetHereAnswer(7, "until_tmdb", "admin", at))

    private fun card(s: AgeRatingAnswer, certs: Map<String, String> = emptyMap(), series: Boolean = false, ui: AgeCardUi = AgeCardUi()) = ageRatingCardHtml(s, certs, cascade, series, ui)

    @Test fun `the day reads as 29 Nov 2026 and handles a leap day and the epoch`() {
        assertEquals("29 Nov 2026", ageDay(at))
        assertEquals("1 Jan 1970", ageDay(0))
        assertEquals("29 Feb 2024", ageDay(1_709_164_800L))
        assertEquals("31 Dec 1969", ageDay(-1))
    }

    @Test fun `no TMDB rating and nothing set says why and that it is treated as 18 and offers Set - and never shows a bare 18 rating`() {
        val h = card(none())
        assertTrue("no rating" in h); assertTrue("Treated as 18" in h); assertTrue("hidden from kids profiles" in h)
        assertTrue("Set an age rating…" in h); assertTrue("""data-ar="open"""" in h)
        assertTrue("Cascade walked · no certification in any of its 2 regions" in h)
        assertFalse("18+" in h); assertFalse("""<span class="ar-age">18""" in h)
    }

    @Test fun `no TMDB rating with codes only outside the cascade names them`() {
        val h = card(none(), certs = mapOf("FR" to "U"))
        assertTrue("TMDB also has: FR U" in h)
    }

    @Test fun `an empty cascade is said and links Settings`() {
        val h = ageRatingCardHtml(none(), emptyMap(), emptyList(), series = false)
        assertTrue("No region cascade is configured" in h); assertTrue("#/settings?tab=metadata" in h)
    }

    @Test fun `resolved from TMDB shows the trace and the Set button and no set-here band`() {
        val h = card(fromTmdb(), certs = mapOf("US" to "PG-13"))
        assertTrue("region cascade" in h); assertTrue("rc-trace" in h); assertTrue("Set an age rating…" in h)
        assertFalse("ar-band" in h); assertFalse("set here" in h)
    }

    @Test fun `set until TMDB rates it shows the age the badge who and when and the gap line and Change and Clear`() {
        val h = card(until(0))
        assertTrue("""badge ok">set here""" in h)
        assertTrue("""<span class="ar-age">0</span>""" in h); assertTrue("all ages" in h)
        assertTrue("Set by admin · 29 Nov 2026" in h)
        assertTrue("Used until TMDB has a rating for this title." in h)
        assertTrue("""data-ar="open"""" in h); assertTrue("Change…" in h)
        assertTrue("""data-ar="clear"""" in h)
    }

    @Test fun `set and replacing TMDB shows the comparison - in use first and TMDB's code and age second`() {
        val h = card(replaces(), certs = mapOf("US" to "PG-13"))
        assertTrue("ar-cmp" in h)
        assertTrue(h.indexOf("In use") < h.indexOf("From TMDB"))
        assertTrue("cert-code\">PG-13" in h); assertTrue("""<span class="ar-to">13</span>""" in h); assertTrue("""<span class="ar-to">7</span>""" in h)
        assertTrue("Always used, whatever TMDB says." in h)
    }

    @Test fun `TMDB took over shows TMDB in use and the stored age unused with Use mine instead and Remove mine`() {
        val h = card(tookOver(), certs = mapOf("DK" to "A"))
        assertTrue("ar-took" in h)
        assertTrue(h.indexOf("In use") < h.indexOf("Set here, not used"))
        assertTrue("TMDB has rated this title since. Its rating is used." in h)
        assertTrue("Use mine instead" in h); assertTrue("""data-ar="use-mine"""" in h)
        assertTrue("Remove mine" in h); assertTrue("""data-ar="clear"""" in h)
        assertTrue("Set by admin · 29 Nov 2026" in h)
    }

    @Test fun `the stepper starts where the ui says and tells which kind it would save`() {
        val gap = card(none(), ui = AgeCardUi(stepperAge = 0))
        assertTrue("""data-ar-val>0</span>""" in gap); assertTrue("Used until TMDB rates this title" in gap); assertTrue("""st-btn off" data-ar="minus"""" in gap)
        val rep = card(fromTmdb(), ui = AgeCardUi(stepperAge = 7))
        assertTrue("Replaces TMDB&rsquo;s PG-13 (13) on this title, always" in rep)
        assertTrue("""data-ar="save" data-age="7"""" in rep); assertTrue("""data-ar="cancel"""" in rep)
        assertTrue("""st-btn off" data-ar="plus"""" in card(none(), ui = AgeCardUi(stepperAge = 18)))
    }

    @Test fun `pending and failed - the card says so and a failed save says nothing changed`() {
        val saving = card(none(), ui = AgeCardUi(phase = AgeCardPhase.SAVING))
        assertTrue("Saving…" in saving)
        val failed = card(none(), ui = AgeCardUi(phase = AgeCardPhase.ERROR))
        assertTrue("Couldn&rsquo;t save — <b>nothing changed</b>." in failed); assertTrue("Try again" in failed)
    }

    @Test fun `a series says it applies to the whole series and a clear shows the toast for what the title follows`() {
        assertTrue("Applies to the whole series" in card(until(0), series = true))
        assertFalse("Applies to the whole series" in card(until(0)))
        assertTrue("this title is treated as 18 again" in card(none(), ui = AgeCardUi(cleared = true)))
        assertTrue("this title follows TMDB again" in card(fromTmdb(), ui = AgeCardUi(cleared = true)))
    }

    @Test fun `no state touches the NFO - the set states say Jellyfin keeps TMDB's rating`() {
        assertTrue("NFO is not changed" in card(until(0)))
        assertTrue("NFO is not changed" in card(none()))
    }

    // ── the tab ──────────────────────────────────────────────────────────────────────────────────────────────

    private fun t(id: String, name: String) = AgeTitleRow(id, name, 2020, "movie", null)
    private val nothing = NoRatingRow(t("a", "Alpha"), "none")
    private val outside = NoRatingRow(t("b", "Beta"), "outside_cascade", listOf("FR U"))

    @Test fun `No rating lists each title with its reason a link and a tick and the count in the segment`() {
        val h = ageTitlesSectionHtml(listOf(nothing, outside), emptyList(), AgeTabUi(), totalTitles = 719)
        assertTrue("No rating (2)" in h); assertTrue("2 of 719" in h)
        assertTrue("TMDB has no rating" in h); assertTrue("""TMDB has <span class="mono-cert">FR U</span>, outside your cascade""" in h)
        assertTrue("""href="#/media/a"""" in h); assertTrue("""data-ar="tick" data-id="a"""" in h)
        assertTrue("TMDB has nothing (1)" in h); assertTrue("Outside your cascade (1)" in h)
        assertFalse("ar-bulk" in h)
    }

    @Test fun `a row whose poster the admin set draws the api route and never the bare sentinel`() {
        val row = NoRatingRow(AgeTitleRow("s1", "Sigma", 2020, "movie", "/tv/image/s1/poster"), "none")
        val h = ageTitlesSectionHtml(listOf(row), emptyList(), AgeTabUi(), totalTitles = 1)
        assertTrue("""src="/api/tv/image/s1/poster?w=120"""" in h, h)
        assertFalse("""src="/tv/image/""" in h, h)
    }

    @Test fun `ticked titles raise the bar with the count and a bulk panel opens the same stepper`() {
        val h = ageTitlesSectionHtml(listOf(nothing, outside), emptyList(), AgeTabUi(ticked = setOf("a", "b")), 719)
        assertTrue("2 selected" in h); assertTrue("Clear selection" in h); assertTrue("Set age rating for 2 titles" in h)
        assertFalse("data-ar-stepper" in h)
        val open = ageTitlesSectionHtml(listOf(nothing, outside), emptyList(), AgeTabUi(ticked = setOf("a", "b"), bulkAge = 0), 719)
        assertTrue("Apply to 2 titles" in open); assertTrue("ar-panel" in open)
    }

    @Test fun `the reason filter shows only that reason`() {
        val h = ageTitlesSectionHtml(listOf(nothing, outside), emptyList(), AgeTabUi(reason = "outside_cascade"), 719)
        assertTrue("Beta" in h); assertFalse("Alpha" in h.substringAfter("ar-list"))
    }

    @Test fun `Set here lists TMDB took over first under its own heading then the ones in use with kind who and when`() {
        val took = SetHereRow(t("c", "Gamma"), age = 7, kind = "until_tmdb", setBy = "admin", setAt = at, tookOver = true, tmdbAge = 0)
        val gap = SetHereRow(t("d", "Delta"), age = 0, kind = "until_tmdb", setBy = "admin", setAt = at, tookOver = false)
        val rep = SetHereRow(t("e", "Epsilon"), age = 7, kind = "replaces_tmdb", setBy = "admin", setAt = at, tookOver = false, tmdbAge = 13)
        val h = ageTitlesSectionHtml(emptyList(), listOf(took, gap, rep), AgeTabUi(view = "set"), 719)
        assertTrue("Set here (3)" in h)
        assertTrue(h.indexOf("TMDB took over (1)") < h.indexOf("In use (2)"))
        assertTrue(h.indexOf("Gamma") < h.indexOf("Delta"))
        assertTrue("7 set here, not used" in h); assertTrue("until TMDB rates it" in h); assertTrue("replaces TMDB" in h)
        assertTrue("29 Nov 2026" in h); assertTrue("""data-ar="clear-row" data-id="d"""" in h)
    }

    @Test fun `nothing unrated is one sentence and no table`() {
        val h = ageTitlesSectionHtml(emptyList(), emptyList(), AgeTabUi(), 719)
        assertTrue("Every movie and series has an age rating." in h); assertFalse("ar-list" in h)
    }

    @Test fun `an apply says how many were set and where they are now`() {
        val h = ageTitlesSectionHtml(listOf(nothing), listOf(SetHereRow(t("c", "Gamma"), 0, "until_tmdb", "admin", at, false)), AgeTabUi(applied = 7 to 0), 719)
        assertTrue("7 titles set to age 0 — all ages in Ravilo" in h); assertTrue("<b>Set here</b>" in h)
    }

    @Test fun `the ladder chip is amber with the count and gone at zero`() {
        assertTrue("""<b>148</b><span class="tiny">no rating</span>""" in ageNoRatingChipHtml(148))
        assertEquals("", ageNoRatingChipHtml(0))
    }
}
