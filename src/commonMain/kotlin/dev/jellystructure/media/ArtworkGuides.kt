package dev.jellystructure.media

/**
 * DEB-10849 — Ravilo's slots, drawn over the studio's draft (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-9). This is the ONE table
 * of geometry (FR-9.2): every zone cites the Ravilo file and constant it copies, in dp, and the fractions are worked out from those numbers
 * here, not typed in. A Ravilo change that moves a scrim, a badge or the hero's crop updates this table in the same commit;
 * `ArtworkGuidesTest` holds the values.
 *
 * Every fraction is of the picture being made (x, y, w, h from its top-left corner).
 */

enum class GuideWarn(val label: String) {
    HIDDEN_TV("Hidden on the TV"),
    CUT_PHONE("Cut off on a phone"),
    UNDER_BADGE("Under a badge"),
}

enum class GuideShape { BOX, ROUND }

/** One outlined area. [warn] is what a text layer that crosses it is told; null for a guide that only shows where something sits. */
data class GuideZone(
    val id: String,
    val label: String,
    val source: String,
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double,
    val warn: GuideWarn? = null,
    val shape: GuideShape = GuideShape.BOX,
    /** For a [GuideShape.ROUND] guide, the corner radius as a share of the picture's width. */
    val radius: Double = 0.0,
    /** A zone that darkens or removes what is under it (a fill), as opposed to an outline. */
    val fill: Boolean = false,
    /** True where the number is an estimate of a layout Ravilo works out at run time, not a constant. The table says so. */
    val estimate: Boolean = false,
)

/** A rectangle in fractions of the picture, for the preview's slots. */
data class Frac(val x: Double, val y: Double, val w: Double, val h: Double)

object ArtworkGuides {
    // ── The poster tile: Tile.kt (a phone, TV or desktop tile; the TV's 155 × 232 dp is the one all three scale from) ──
    /** `Tile.kt` `POSTER_W` and `POSTER_H`. */
    const val POSTER_W_DP = 155.0
    const val POSTER_H_DP = 232.0
    /** `Colors.kt` `tileRadius` of the default skin. */
    const val TILE_RADIUS_DP = 12.0
    /** `Tile.kt` corner badge row: `padding(8.dp)`, the tallest badge being the 24 dp watched circle (`CornerBadgeContent`). */
    const val BADGE_INSET_DP = 8.0
    const val BADGE_H_DP = 24.0
    /** `Tile.kt` `qualityBadge` and `DownloadedMark`: bottom-start, 8 dp in, the mark 20 dp at 7 dp and the badge 4 dp above it, 11 sp text plus 2 dp padding twice. */
    const val BOTTOM_STACK_DP = 7.0 + 20.0 + 4.0 + 20.0
    const val BOTTOM_STACK_W_DP = 64.0
    /** `Tile.kt`'s landscape tile: `LANDSCAPE_W` × `LANDSCAPE_H`, requested at `LANDSCAPE_IMAGE_W` = 640 px. */
    const val LANDSCAPE_W_DP = 256.0
    const val LANDSCAPE_H_DP = 144.0
    const val LANDSCAPE_IMAGE_W = 640

    // ── The TV hero: TitlePageTabs.kt, HeroScrims.kt, Dimens.kt (a 960 × 540 dp screen, which is 1080p at 2×) ──
    const val TV_W_DP = 960.0
    const val TV_H_DP = 540.0
    /** `TitlePageTabs.kt` `HERO_PEEK`: the hero is the screen less this. */
    const val HERO_PEEK_DP = 150.0
    const val TV_HERO_H_DP = TV_H_DP - HERO_PEEK_DP
    /** `Dimens.kt` `heroBackdropAlignment` = `BiasAlignment(0f, -0.48f)`: the vertical bias of the backdrop in a hero shorter than it. */
    const val HERO_BIAS_Y = -0.48
    /** `HeroScrims.kt` `detailTint`: the darkening runs to here from the left, with at least 30 % of the page colour (0.62 stop). */
    const val TINT_END = 0.62
    /** `HeroScrims.kt` `detailFloor`: it starts at 45 % of the hero's height. */
    const val FLOOR_START = 0.45
    /** `Dimens.kt` `screenPadH`, which `raviloHPad` returns on a TV. */
    const val TV_HPAD_DP = 48.0
    /** `MovieTabsPage.kt` and `SeriesTabsPage.kt` `heroText`: the logo is `height(80.dp).widthIn(max = 360.dp)`. */
    const val TV_LOGO_H_DP = 80.0
    const val TV_LOGO_W_DP = 360.0
    /** `TitlePageTabs.kt` `HERO_FOOT`. */
    const val HERO_FOOT_DP = 12.0
    /**
     * What the hero's text column holds under the logo: the meta line, the flags line, the synopsis and the buttons. Ravilo lays these out at run time, so
     * this is the one number in the table that is an estimate (marked on its zone); it only places the logo's box, and nothing is warned from it.
     */
    const val TV_UNDER_LOGO_DP = 190.0

    // ── The phone hero: PhoneTitleRules.kt `PhoneLine.HERO`, drawn Crop-centred across the phone's width (412 dp, FR-6.2) ──
    const val PHONE_W_DP = 412.0
    const val PHONE_HERO_H_DP = 330.0
    const val PHONE_LOGO_H_DP = 64.0
    const val PHONE_LOGO_W_DP = 300.0
    const val PHONE_HPAD_DP = 20.0

    /** The vertical share of a 16:9 backdrop the TV hero shows: from the top, its offset by [HERO_BIAS_Y], to the foot. */
    val tvHeroTop: Double get() = (TV_HERO_H_DP - TV_H_DP) * ((HERO_BIAS_Y + 1) / 2) * -1 / TV_H_DP
    val tvHeroBottom: Double get() = tvHeroTop + TV_HERO_H_DP / TV_H_DP

    /** The share of a 16:9 backdrop's width a phone hero shows (it is height-limited: the 330 dp hero scales the picture to 330 dp tall), centred. */
    val phoneVisibleW: Double get() = (PHONE_W_DP / (PHONE_HERO_H_DP * 16.0 / 9.0)).coerceAtMost(1.0)

    /** The TV hero's slot on a backdrop, as fractions of it. */
    val tvHero: Frac get() = Frac(0.0, tvHeroTop, 1.0, TV_HERO_H_DP / TV_H_DP)

    /** The phone hero's slot on a backdrop. */
    val phoneHero: Frac get() = Frac((1 - phoneVisibleW) / 2, 0.0, phoneVisibleW, 1.0)

    /** Where Ravilo draws the logo on a backdrop shown as the TV hero. */
    val tvLogo: Frac
        get() {
            val bottomDp = (tvHeroTop * TV_H_DP + TV_HERO_H_DP) - HERO_FOOT_DP - TV_UNDER_LOGO_DP
            return Frac(TV_HPAD_DP / TV_W_DP, (bottomDp - TV_LOGO_H_DP) / TV_H_DP, TV_LOGO_W_DP / TV_W_DP, TV_LOGO_H_DP / TV_H_DP)
        }

    fun zones(target: String): List<GuideZone> = when (target) {
        "backdrop" -> backdropZones()
        "poster" -> posterZones()
        else -> if (target.startsWith("season")) posterZones() else emptyList()   // a season poster is a poster (FR-9.1); a logo has no slot
    }

    private fun posterZones(): List<GuideZone> {
        val w = POSTER_W_DP; val h = POSTER_H_DP
        val topY = BADGE_INSET_DP / h
        val badgeH = BADGE_H_DP / h
        val endW = BADGE_H_DP / w
        return listOf(
            GuideZone("corner", "Rounded corner", "Colors.kt tileRadius 12 dp of Tile.kt POSTER_W 155 dp", 0.0, 0.0, 1.0, 1.0, shape = GuideShape.ROUND, radius = TILE_RADIUS_DP / w),
            GuideZone("badges", "Badges", "Tile.kt top-start corner badge, padding 8 dp, up to the end badge and its 6 dp gap", BADGE_INSET_DP / w, topY, 1 - (2 * BADGE_INSET_DP + BADGE_H_DP + 6.0) / w, badgeH, warn = GuideWarn.UNDER_BADGE),
            GuideZone("mark", "Watched", "Tile.kt top-end corner badge, the 24 dp watched circle, padding 8 dp", 1 - BADGE_INSET_DP / w - endW, topY, endW, badgeH, warn = GuideWarn.UNDER_BADGE),
            GuideZone("quality", "Quality and download", "Tile.kt qualityBadge and DownloadedMark, bottom-start, 7 dp in", 7.0 / w, 1 - BOTTOM_STACK_DP / h, BOTTOM_STACK_W_DP / w, BOTTOM_STACK_DP / h, warn = GuideWarn.UNDER_BADGE),
        )
    }

    private fun backdropZones(): List<GuideZone> {
        val top = tvHeroTop; val bottom = tvHeroBottom
        val floorTop = top + FLOOR_START * (TV_HERO_H_DP / TV_H_DP)
        val ph = phoneHero
        val logo = tvLogo
        return listOf(
            GuideZone("tint", "TV scrim", "HeroScrims.kt detailTint, 0.88 at the left edge to 0.30 at 62 %, in the page colour", 0.0, top, TINT_END, bottom - top, warn = GuideWarn.HIDDEN_TV, fill = true),
            GuideZone("floor", "TV floor", "HeroScrims.kt detailFloor, from 45 % of the hero (TitlePageTabs.kt HERO_PEEK 150 dp) to the page colour at its foot", 0.0, floorTop, 1.0, bottom - floorTop, warn = GuideWarn.HIDDEN_TV, fill = true),
            GuideZone("tv-top", "Over the TV hero", "Dimens.kt heroBackdropAlignment bias -0.48: the hero starts this far down the picture", 0.0, 0.0, 1.0, top, warn = GuideWarn.HIDDEN_TV, fill = true),
            GuideZone("tv-foot", "Under the TV hero", "TitlePageTabs.kt HERO_PEEK 150 dp: the first screen shows the tabs from here", 0.0, bottom, 1.0, 1 - bottom, warn = GuideWarn.HIDDEN_TV, fill = true),
            GuideZone("logo", "TV logo", "MovieTabsPage.kt heroText: logo height 80 dp, width up to 360 dp, left at Dimens.kt screenPadH 48 dp; its height above the foot is an estimate of the meta, flags, synopsis and buttons under it", logo.x, logo.y, logo.w, logo.h, estimate = true),
            GuideZone("phone-l", "Phone hero, left cut", "PhoneTitleRules.kt PhoneLine.HERO 330 dp, 412 dp wide, Crop-centred", 0.0, 0.0, ph.x, 1.0, warn = GuideWarn.CUT_PHONE, fill = true),
            GuideZone("phone-r", "Phone hero, right cut", "PhoneTitleRules.kt PhoneLine.HERO 330 dp, 412 dp wide, Crop-centred", ph.x + ph.w, 0.0, 1 - ph.x - ph.w, 1.0, warn = GuideWarn.CUT_PHONE, fill = true),
            GuideZone("phone", "Phone hero", "PhoneTitleRules.kt PhoneLine.HERO 330 dp, 412 dp wide, Crop-centred", ph.x, 0.0, ph.w, 1.0),
            GuideZone("landscape", "Landscape tile", "Tile.kt LANDSCAPE_W 256 × LANDSCAPE_H 144 dp from a 640 px picture, Colors.kt tileRadius 12 dp", 0.0, 0.0, 1.0, 1.0, shape = GuideShape.ROUND, radius = TILE_RADIUS_DP / LANDSCAPE_W_DP),
        )
    }

    /**
     * The worst thing a text layer's box crosses, or null (FR-9.3). [x], [y], [w], [h] are the box as fractions of the picture. A box has to cross a
     * zone by more than a hairline (0.5 % of the picture on both axes) to count, so a box that only touches an edge is not warned.
     */
    fun warningFor(zones: List<GuideZone>, x: Double, y: Double, w: Double, h: Double): GuideWarn? {
        val hit = zones.filter { it.warn != null && overlap(it, x, y, w, h) }.mapNotNull { it.warn }.toSet()
        // An order of what to say first: what the viewer loses entirely, then the cut, then the plate.
        return listOf(GuideWarn.HIDDEN_TV, GuideWarn.CUT_PHONE, GuideWarn.UNDER_BADGE).firstOrNull { it in hit }
    }

    private fun overlap(z: GuideZone, x: Double, y: Double, w: Double, h: Double): Boolean {
        val ox = minOf(z.x + z.w, x + w) - maxOf(z.x, x)
        val oy = minOf(z.y + z.h, y + h) - maxOf(z.y, y)
        return ox > 0.005 && oy > 0.005
    }
}
