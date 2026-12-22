package dev.jellystructure.ravilo.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpUnit
import androidx.compose.ui.unit.sp

// R145: true on a handset-width screen (the phone target). Provided once by RaviloApp from the window
// width. Drives a tighter horizontal gutter + full-width detail content so the TV-tuned 48dp margins
// don't waste a narrow screen. Defaults false → TV/large layouts are completely unchanged.
val LocalCompact = staticCompositionLocalOf { false }

// Bug fix: LocalCompact is deliberately width-only (correct for "narrow window → stack content full
// width" everywhere it's used) but that makes it flip to false the moment a phone rotates to landscape
// for video playback — width becomes the device's long edge. PlayerScreen's tap-to-toggle-chrome relied
// on LocalCompact and so silently stopped working in landscape: tapping the video never brought the
// controls back once they auto-hid. LocalHandset is the orientation-stable form-factor signal (the
// smaller of width/height, i.e. "smallest width" — matches Android's own sw dp qualifier), for the few
// call sites that need "is this actually a phone" rather than "is the window narrow right now".
// R256 — and never on a TV: a TV is 960 x 540 dp, so the size test alone calls it a phone. The provider
// (RaviloApp → isHandset) checks isTvPlatform first.
val LocalHandset = staticCompositionLocalOf { false }

/**
 * R337 (FR-R337-1) — the three view families. **A layout seam, never an input one**: [isTvPlatform] keeps every
 * D-pad path it gates, and the web app is the TV family here while being no TV at all (dev review 1).
 *
 * - [TV] — a TV, and the web app in a desktop browser;
 * - [PHONE] — a phone, the iPhone web app, and **a desktop window under 600 dp** (the phone's screens, unchanged);
 * - [DESKTOP] — a desktop window 600 dp and wider: the sidebar (≥ 840) or the rail (600–839).
 */
enum class LayoutFamily { TV, DESKTOP, PHONE }
val LocalLayoutFamily = staticCompositionLocalOf { LayoutFamily.TV }

/** R337 — the window's width, for the desktop's width classes ([WindowWidths]). */
val LocalWindowWidth = staticCompositionLocalOf { 0.dp }

/** R337 (FR-R337-1, dev review 2) — Compose's window-size-class edges, in one place. */
object WindowWidths {
    val MEDIUM = 600.dp
    val EXPANDED = 840.dp
    val LARGE = 1200.dp
}

// R145: responsive horizontal content gutter — tight on phones, TV-wide otherwise. Replaces the fixed
// 48dp screenPadH at every content-margin call site.
val raviloHPad: Dp
    @Composable get() = when {
        LocalCompact.current -> 20.dp
        isDesktopLayout -> 28.dp   // R337 — `.pad` in design/ravilo/desktop-directions.css
        else -> RaviloDimens.screenPadH
    }

/** R337 — true in the desktop family (a computer's window 600 dp and wider): the desktop's own density applies. */
val isDesktopLayout: Boolean
    @Composable get() = LocalLayoutFamily.current == LayoutFamily.DESKTOP

// R337 — the spacings between and inside content rows. The TV's leave room for a focused tile's scale and glow; a
// computer's tiles do not grow (a pointer needs no such cue), so its rows sit as close as the mockup draws them
// (`.rh { margin: 22px 0 12px }`, `.row { gap: 14px }`).
val raviloRowGap: Dp
    @Composable get() = if (isDesktopLayout) 22.dp else RaviloDimens.rowGap
val raviloTrackPadV: Dp
    @Composable get() = if (isDesktopLayout) 4.dp else RaviloDimens.trackPadV
val raviloItemSpacing: Dp
    @Composable get() = if (isDesktopLayout) 14.dp else RaviloDimens.itemSpacing
val raviloRowHeadPadB: Dp
    @Composable get() = if (isDesktopLayout) 8.dp else RaviloDimens.rowHeadPadB

/**
 * DEB-3967 (FR-9), DEB-4270 (FR-15, FR-17) — every number the TV app bar is drawn with, at one end of its collapse
 * (tv-screen-scale-and-slim-header.md, "The Slim geometry"). [Standard] is the bar at the top of a page, [Slim] the
 * collapsed bar; [lerp] is every point between, which is what the transition draws.
 */
data class AppBarGeometry(
    val height: Dp,
    val brandMark: Dp,
    val wordmark: TextUnit,
    val wordmarkTracking: TextUnit,
    val brandGap: Dp,
    val navType: TextUnit,
    val navPadH: Dp,
    val navPadV: Dp,
    val navCorner: Dp,
    val itemGap: Dp,
    val circle: Dp,
    val searchGlyph: Dp,
    val initials: TextUnit,
    val clock: TextUnit,
) {
    companion object {
        val Standard = AppBarGeometry(
            height = 60.dp, brandMark = 26.dp, wordmark = 22.sp, wordmarkTracking = (-1).sp, brandGap = 8.dp,
            navType = 15.sp, navPadH = 12.dp, navPadV = 6.dp, navCorner = 11.dp, itemGap = 18.dp,
            circle = 40.dp, searchGlyph = 22.dp, initials = 14.sp, clock = 15.sp,
        )
        val Slim = AppBarGeometry(
            height = 48.dp, brandMark = 20.dp, wordmark = 17.sp, wordmarkTracking = (-0.8).sp, brandGap = 7.dp,
            navType = 14.sp, navPadH = 11.dp, navPadV = 5.dp, navCorner = 9.dp, itemGap = 14.dp,
            circle = 32.dp, searchGlyph = 18.dp, initials = 12.sp, clock = 13.sp,
        )

        /** DEB-4270 (FR-17) — every number linearly interpolated from [a] to [b] by [f] (0 = [a], 1 = [b]). */
        fun lerp(a: AppBarGeometry, b: AppBarGeometry, f: Float): AppBarGeometry = AppBarGeometry(
            height = lerpUnit(a.height, b.height, f), brandMark = lerpUnit(a.brandMark, b.brandMark, f),
            wordmark = lerpUnit(a.wordmark, b.wordmark, f), wordmarkTracking = lerpUnit(a.wordmarkTracking, b.wordmarkTracking, f),
            brandGap = lerpUnit(a.brandGap, b.brandGap, f), navType = lerpUnit(a.navType, b.navType, f),
            navPadH = lerpUnit(a.navPadH, b.navPadH, f), navPadV = lerpUnit(a.navPadV, b.navPadV, f),
            navCorner = lerpUnit(a.navCorner, b.navCorner, f), itemGap = lerpUnit(a.itemGap, b.itemGap, f),
            circle = lerpUnit(a.circle, b.circle, f), searchGlyph = lerpUnit(a.searchGlyph, b.searchGlyph, f),
            initials = lerpUnit(a.initials, b.initials, f), clock = lerpUnit(a.clock, b.clock, f),
        )
    }
}

object RaviloDimens {
    /**
     * Overlay nav bar height (R65 tokenized) — **always the Standard 60 dp** (DEB-4270, FR-16). The TV bar collapses to
     * 48 dp once the page has scrolled, but it overlays the page: every resting offset and scroll target reads this
     * and so lays out as it does at the top, whatever the bar is drawing. Only the bar knows its live geometry.
     */
    val appBarHeight: Dp = AppBarGeometry.Standard.height
    /**
     * R267 (FR-R267-12) — the phone's bottom navigation bar, **from one place**.
     *
     * Anything that offsets content by it — a page's bottom padding, the cast mini bar's own offset —
     * reads this value rather than repeating a number. A phone value wrong by one bar is exactly how
     * a heading ends up underneath one, which this project has now paid for twice (R257 FR-R257-5 and
     * R259 FR-R259-2). Excludes the navigation-bar / home-indicator inset, which is applied
     * separately by `safeAreaPadding()`.
     *
     * R274 (FR-R274-1) — **the whole bar, hairline included**, and big enough for what it draws. At
     * 56 dp it was one dp *shorter* than its own cell (8 top + 32 pill + 2 + ~15 label), so the label
     * sat flush against — in fact just past — the bar's bottom edge. The mockup's geometry
     * (`design/ravilo/Ravilo Mobile.html`, `.bnav`/`.bn`: a hairline, 9 px above the pill, a 56 px
     * item centring its content) is what this first followed, at 68 dp.
     *
     * Then, on the device: **74 dp**, to carry a 36 dp pill and a glyph big enough to read at arm's
     * length on a phone the mockup was drawn smaller than. Still under Material's own 80 dp bar, and
     * the label stays at 11.5 sp — R267 FR-R267-6a's fenced exception is not reopened by making the
     * glyphs bigger.
     */
    val bottomNavHeight = 74.dp
    /**
     * R245/R267 (FR-R267-8) — the cast mini bar as tall as it draws: an 8 dp margin, the 60 dp row, the
     * 2 dp progress hairline, an 8 dp margin. The content under it pads by this (on top of the nav bar)
     * while it shows, so the last row of a page can always scroll clear of it — the bar and the padding
     * read the same numbers, which is the one-place rule [bottomNavHeight] exists for.
     */
    val castMiniBarRowHeight = 60.dp
    val castMiniBarMargin = 8.dp
    val castMiniBarHeight = castMiniBarRowHeight + castMiniBarMargin * 2 + 2.dp
    /** R322 (FR-R322-10, dev review 10) — the music mini bar: 64 dp, opaque, with its 2 dp progress hairline on the
     *  top edge. It docks where the cast mini bar docks, under it when both show, and content pads by the sum. */
    val musicMiniBarHeight = 66.dp
    val screenPadH    = 48.dp   // left/right padding on all screens
    /** DEB-9892 (DEB-9828 FR-12) — the least a player overlay keeps from the TV's top and bottom edges: 5 % of a 540 dp
     *  set, the part a set that overscans may cut. [screenPadH] is the same 5 % at the sides. */
    val tvSafeV       = 27.dp
    val trackPadV     = 20.dp   // LazyRow contentPadding top/bottom (also covers scale-overflow)
    val itemSpacing   = 16.dp   // gap between tiles / channel cards / cast circles
    val rowGap        = 36.dp   // vertical gap between content rows
    val heroBodyBot   = 44.dp   // hero text column bottom inset (R35: TV-tuned, matches detail)
    val rowHeadPadB   = 10.dp   // padding below row header before content

    // Hero backdrop crop framing — biases the cropped image down so subjects sit below the
    // AppBar instead of being clipped at the top (R35). Mirrors the mockup's
    // `object-position: center 26%`: vertical bias = 2*0.26 - 1 = -0.48, horizontal = 0.
    val heroBackdropAlignment: Alignment = BiasAlignment(0f, -0.48f)
}
