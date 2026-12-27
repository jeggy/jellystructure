package dev.jellystructure.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-10849 — the one table of Ravilo geometry (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-9.2) and the warnings read from it (FR-9.3). */
class ArtworkGuidesTest {
    private fun zone(target: String, id: String) = ArtworkGuides.zones(target).first { it.id == id }

    @Test fun `every zone cites the Ravilo file it copies`() {
        for (t in listOf("poster", "backdrop", "season:2"))
            ArtworkGuides.zones(t).forEach { assertTrue(it.source.isNotBlank() && Regex("[A-Z][A-Za-z]+\\.kt").containsMatchIn(it.source), "${it.id} cites no .kt file: ${it.source}") }
    }

    @Test fun `a season poster has the poster's zones and a logo has none`() {
        assertEquals(ArtworkGuides.zones("poster"), ArtworkGuides.zones("season:2"))
        assertEquals(emptyList(), ArtworkGuides.zones("clearlogo"))
    }

    @Test fun `the poster draws no radio plate and the badge corners are Tile kt's`() {
        val ids = ArtworkGuides.zones("poster").map { it.id }
        assertEquals(listOf("corner", "badges", "mark", "quality"), ids)
        val mark = zone("poster", "mark")
        assertEquals(24.0 / 155.0, mark.w, 1e-9)                       // the 24 dp watched circle on a 155 dp tile
        assertEquals(8.0 / 232.0, mark.y, 1e-9)                        // padding 8 dp
        assertEquals(1 - 8.0 / 155.0 - 24.0 / 155.0, mark.x, 1e-9)
        assertEquals(12.0 / 155.0, zone("poster", "corner").radius, 1e-9)
    }

    @Test fun `the TV hero shows 390 dp of a 540 dp backdrop starting 39 dp down`() {
        assertEquals(39.0 / 540.0, ArtworkGuides.tvHeroTop, 1e-9)
        assertEquals(429.0 / 540.0, ArtworkGuides.tvHeroBottom, 1e-9)
        assertEquals(Frac(0.0, 39.0 / 540.0, 1.0, 390.0 / 540.0), ArtworkGuides.tvHero)
    }

    @Test fun `the scrim runs to 62 percent and the floor starts at 45 percent of the hero`() {
        val tint = zone("backdrop", "tint")
        assertEquals(0.62, tint.w, 1e-9)
        assertEquals(GuideWarn.HIDDEN_TV, tint.warn)
        val floor = zone("backdrop", "floor")
        assertEquals((39.0 + 0.45 * 390.0) / 540.0, floor.y, 1e-9)
        assertEquals(ArtworkGuides.tvHeroBottom, floor.y + floor.h, 1e-9)
    }

    @Test fun `the phone hero is the middle 70 percent of a 412 dp phone and not the round's guessed 42`() {
        val ph = ArtworkGuides.phoneHero
        assertEquals(412.0 / (330.0 * 16.0 / 9.0), ph.w, 1e-9)
        assertEquals((1 - ph.w) / 2, ph.x, 1e-9)
        assertTrue(ph.w in 0.70..0.71)
        assertEquals(ph.x, zone("backdrop", "phone-l").w, 1e-9)
    }

    @Test fun `the TV logo box is the real 360 by 80 dp at the 48 dp margin and marked as placed by an estimate`() {
        val logo = zone("backdrop", "logo")
        assertEquals(0.05, logo.x, 1e-9)
        assertEquals(360.0 / 960.0, logo.w, 1e-9)
        assertEquals(80.0 / 540.0, logo.h, 1e-9)
        assertTrue(logo.estimate)
        assertNull(logo.warn)
        assertTrue(logo.y > 0.0 && logo.y + logo.h < ArtworkGuides.tvHeroBottom)
    }

    @Test fun `a title under the TV scrim is warned as hidden on the TV`() {
        val z = ArtworkGuides.zones("backdrop")
        assertEquals(GuideWarn.HIDDEN_TV, ArtworkGuides.warningFor(z, 0.10, 0.30, 0.30, 0.08))
    }

    @Test fun `a title on the clear right of the TV hero but inside the phone crop is not warned`() {
        val z = ArtworkGuides.zones("backdrop")
        // x .70-.84: right of the scrim (.62), above the floor (.397 is the floor; so keep to the top of the hero), inside the phone's .149-.851.
        assertNull(ArtworkGuides.warningFor(z, 0.70, 0.12, 0.14, 0.06))
    }

    @Test fun `a title past the phone's crop is cut off on a phone`() {
        val z = ArtworkGuides.zones("backdrop")
        assertEquals(GuideWarn.CUT_PHONE, ArtworkGuides.warningFor(z, 0.86, 0.12, 0.12, 0.06))
    }

    @Test fun `the TV warning outranks the phone one`() {
        val z = ArtworkGuides.zones("backdrop")
        assertEquals(GuideWarn.HIDDEN_TV, ArtworkGuides.warningFor(z, 0.0, 0.2, 0.2, 0.06))   // left cut AND scrim
    }

    @Test fun `a poster title in the top badge row is under a badge and one lower is not`() {
        val z = ArtworkGuides.zones("poster")
        assertEquals(GuideWarn.UNDER_BADGE, ArtworkGuides.warningFor(z, 0.1, 0.04, 0.6, 0.08))
        assertNull(ArtworkGuides.warningFor(z, 0.1, 0.40, 0.8, 0.10))
    }

    @Test fun `a title in the bottom corner is under the quality and download marks`() {
        val z = ArtworkGuides.zones("poster")
        assertEquals(GuideWarn.UNDER_BADGE, ArtworkGuides.warningFor(z, 0.05, 0.85, 0.5, 0.1))
    }

    @Test fun `a box that only touches a zone's edge is not warned`() {
        val z = ArtworkGuides.zones("poster")
        val badges = zone("poster", "badges")
        assertNull(ArtworkGuides.warningFor(z, 0.1, badges.y + badges.h, 0.6, 0.05))
        assertNotNull(ArtworkGuides.warningFor(z, 0.1, badges.y + badges.h - 0.02, 0.6, 0.05))
    }
}
