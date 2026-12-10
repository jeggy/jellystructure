package dev.jellystructure.ravilo.ui.music

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import dev.jellystructure.ravilo.ui.theme.AuroraColors
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import dev.jellystructure.ravilo.ui.theme.GraphiteColors
import dev.jellystructure.ravilo.ui.theme.MidnightColors
import dev.jellystructure.ravilo.ui.theme.NoirColors
import dev.jellystructure.ravilo.ui.theme.RaviloColors
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** R344 — the chip group's rules: the fold, unknown keys, the colours, and contrast in every theme. */
class VersionChipsTest {
    @Test
    fun a_phone_folds_at_two_and_the_desktop_at_three() {
        // Acceptance 2 — *Northbound (acoustic, alternate take, radio session)*.
        val keys = listOf("live", "acoustic", "alternate", "session")
        assertEquals(VersionFold(listOf("live", "acoustic"), 2, keys), foldVersions(keys, VERSION_FOLD_PHONE))
        assertEquals(VersionFold(listOf("live", "acoustic", "alternate"), 1, keys), foldVersions(keys, VERSION_FOLD_DESKTOP))
        assertEquals(VersionFold(keys, 0, keys), foldVersions(keys, Int.MAX_VALUE), "Now playing shows them all")
    }

    @Test
    fun two_fit_without_a_more_chip() {
        val f = foldVersions(listOf("remix", "edit"), VERSION_FOLD_PHONE)
        assertEquals(listOf("remix", "edit"), f.shown)
        assertEquals(0, f.more)
    }

    @Test
    fun no_version_draws_nothing() {
        assertEquals(VersionFold(emptyList(), 0, emptyList()), foldVersions(emptyList(), VERSION_FOLD_PHONE))
    }

    @Test
    fun an_unknown_key_draws_nothing_and_is_not_counted() {
        val f = foldVersions(listOf("live", "karaoke", "remix", "edit"), VERSION_FOLD_PHONE)
        assertEquals(listOf("live", "remix"), f.shown)
        assertEquals(1, f.more, "karaoke is a key from a newer server: no chip and no +1")
        assertEquals(listOf("live", "remix", "edit"), f.all)
        assertEquals(VersionFold(emptyList(), 0, emptyList()), foldVersions(listOf("karaoke"), VERSION_FOLD_PHONE))
    }

    @Test
    fun session_alone_stays_session() {
        // Owner decision 1 — a Session whose Live the owner removed arrives as `session` alone; the phone adds nothing.
        assertEquals(listOf("session"), foldVersions(listOf("session"), Int.MAX_VALUE).shown)
    }

    @Test
    fun interlude_folds_like_any_key_and_an_old_client_drops_it() {
        // FR-R344-5 — `["live", "interlude"]` is two chips; a client that does not know the key keeps *+N* honest.
        assertEquals(VersionFold(listOf("live", "interlude"), 0, listOf("live", "interlude")), foldVersions(listOf("live", "interlude"), VERSION_FOLD_PHONE))
        assertEquals(listOf("interlude"), foldVersions(listOf("interlude"), Int.MAX_VALUE).shown)
        assertEquals(Color(0xFFB8C26A), MusicVersions.DEFAULTS["interlude"])
        val three = foldVersions(listOf("live", "remix", "interlude"), VERSION_FOLD_PHONE)
        assertEquals(listOf("live", "remix"), three.shown); assertEquals(1, three.more)
    }

    @Test
    fun colours_parse_or_fall_back() {
        assertEquals(Color(0xFFF0795B), parseVersionColor("#f0795b"))
        assertEquals(Color(0xFFF0795B), parseVersionColor("F0795B"))
        assertEquals(Color(0xFFFF0000), parseVersionColor("#f00"))
        assertNull(parseVersionColor("red"))
        assertNull(parseVersionColor(""))
        assertNull(parseVersionColor(null))
        assertEquals(10, MusicVersions.DEFAULTS.size)
        assertEquals(Color(0xFF2DD49A), MusicVersions.colorOf("cover", emptyMap()), "no household colour: the default")
        assertEquals(Color.Red, MusicVersions.colorOf("cover", mapOf("cover" to Color.Red)))
        assertNull(MusicVersions.colorOf("karaoke", emptyMap()))
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance().toDouble() + 0.05
        val lb = b.luminance().toDouble() + 0.05
        return max(la, lb) / min(la, lb)
    }

    private fun worstContrast(theme: RaviloColors): Double = MusicVersions.DEFAULTS.values.minOf { c ->
        val ink = versionInk(c, theme.text, theme.isLight)
        listOf(theme.background, theme.card, theme.surface).minOf { ground ->
            contrast(ink, versionTint(c).compositeOver(ground))
        }
    }

    @Test
    fun every_chip_reads_at_4_5_to_1_in_daylight() {
        // Acceptance 5 — the 58 % mix left Cover at ~4.3 : 1 on the page; 45 % clears it.
        val worst = worstContrast(DaylightColors)
        assertTrue(worst >= 4.5, "Daylight worst chip contrast $worst")
    }

    @Test
    fun every_chip_reads_in_the_dark_themes() {
        for (t in listOf(AuroraColors, MidnightColors, NoirColors, GraphiteColors)) {
            val worst = worstContrast(t)
            assertTrue(worst >= 4.5, "worst chip contrast $worst")
        }
    }

    // ── R352 (FR-R352-1) — the title takes its space first ──

    /** Three named + nothing, two + "+1", one + "+2", "+3": widths a desktop row measures. */
    private val groups = listOf(3 to 150, 2 to 110, 1 to 70, 0 to 24)

    @Test
    fun a_short_title_keeps_its_width_and_every_chip_that_fits() {
        assertEquals(VersionFit(3, 80), fitVersions(80, 8, groups, 300))
        assertEquals(VersionFit(2, 80), fitVersions(80, 8, groups, 200), "three do not fit beside it: two and +1")
        assertEquals(VersionFit(0, 80), fitVersions(80, 8, groups, 120), "only +3 fits beside the whole title")
    }

    @Test
    fun a_long_title_truncates_only_beside_plus_n() {
        // The 300 dp queue panel: about 180 dp for title + chips, the title alone wider than that.
        val fit = fitVersions(400, 8, groups, 180)
        assertEquals(0, fit.shown, "+3 alone")
        assertEquals(180 - 8 - 24, fit.titleWidth)
        // Amended 2026-10-02 — the Mac's queue panel showed *Cave (acoustic…* beside *Live +2*: a title that has to
        // truncate never shares the line with a named chip, however wide the row.
        assertEquals(VersionFit(0, 300 - 8 - 24), fitVersions(600, 8, groups, 300))
        assertEquals(VersionFit(0, 230 - 8 - 24), fitVersions(210, 8, groups, 230), "one chip would fit a 40 % share; the title still comes first")
    }

    @Test
    fun the_title_is_never_left_with_nothing_while_it_fits_beside_plus_n() {
        // The bug: the chips were measured first and the title got 0 px.
        val fit = fitVersions(90, 8, groups, 130)
        assertTrue(fit.titleWidth == 90)
    }

    // ── R373 (FR-R373-5) — Bonus is another axis ──

    @Test
    fun bonus_is_never_folded_into_more() {
        // Four version keys and `extra` on a phone: two chips, *+2*, and Bonus beside them — Bonus is not a version key,
        // so the fold never counts it, and an unknown `bonus` key from a server draws nothing.
        val f = foldVersions(listOf("live", "acoustic", "alternate", "session"), VERSION_FOLD_PHONE)
        assertEquals(listOf("live", "acoustic"), f.shown); assertEquals(2, f.more)
        assertEquals(VersionFold(emptyList(), 0, emptyList()), foldVersions(listOf("bonus"), VERSION_FOLD_PHONE))
    }

    @Test
    fun bonus_has_no_hue_and_meets_contrast_in_every_theme() {
        for (t in listOf(AuroraColors, MidnightColors, NoirColors, GraphiteColors, DaylightColors)) {
            val ink = bonusInk(t.textSecondary)
            assertEquals(t.textSecondary, ink, "no hue: the theme's own secondary text")
            val worst = listOf(t.background, t.card, t.surface).minOf { g -> contrast(ink, bonusFill(t.fg).compositeOver(g)) }
            assertTrue(worst >= 4.5, "Bonus contrast $worst")
        }
    }
}
