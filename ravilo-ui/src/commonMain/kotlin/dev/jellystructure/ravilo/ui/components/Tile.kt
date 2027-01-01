package dev.jellystructure.ravilo.ui.components

import dev.jellystructure.ravilo.ui.focus.GROW_PICTURE
import dev.jellystructure.ravilo.ui.focus.rememberFocusFace
import dev.jellystructure.ravilo.ui.focus.rememberFocusPicture
import dev.jellystructure.ravilo.ui.focus.rememberPictureEdgeProbe
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.RaviloColors
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.ravilo.ui.downloads.DownloadedMark
import dev.jellystructure.ravilo.ui.downloads.MarkSize
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.accentGradient

enum class TileVariant { POSTER, LANDSCAPE, SQUARE }

/** Map the operator's configured tile shape (R32 §F) to a tile variant. */
fun dev.jellystructure.shared.tv.TileShape.toTileVariant(): TileVariant = when (this) {
    dev.jellystructure.shared.tv.TileShape.LANDSCAPE -> TileVariant.LANDSCAPE
    dev.jellystructure.shared.tv.TileShape.SQUARE -> TileVariant.SQUARE
    else -> TileVariant.POSTER
}

private val POSTER_W    = 155.dp
private val POSTER_H    = 232.dp
private val LANDSCAPE_W = 256.dp
private val LANDSCAPE_H = 144.dp
private val SQUARE_W    = 180.dp
private val SQUARE_H    = 180.dp

// R96: backdrop request width for LANDSCAPE tiles — covers a 256dp slot up to ~tileScale 1.25 on a
// 2× panel while staying ~9× smaller in memory/decode than the 1920px proxy default.
private const val LANDSCAPE_IMAGE_W = 640

/** R96: the proxy `?w=` a tile of [variant] requests, or null for poster/square (already ~320px).
 *  Exposed so a row's prefetch resolver requests the SAME width the tile will (shared cache key). */
fun tileRequestedWidth(variant: TileVariant): Int? =
    if (variant == TileVariant.LANDSCAPE) LANDSCAPE_IMAGE_W else null

// R337 — a computer's tiles, as `design/ravilo/desktop-directions.css` draws them (`.po` 138, `.ls` 236, `.al` 150).
private val DESK_POSTER_W    = 138.dp
private val DESK_POSTER_H    = 207.dp
private val DESK_LANDSCAPE_W = 236.dp
private val DESK_LANDSCAPE_H = 133.dp
private val DESK_SQUARE      = 150.dp

/** A tile's size in this layout: the desktop's own, else the TV's scaled by the operator's content size. */
@Composable
private fun tileSize(variant: TileVariant): Pair<Dp, Dp> {
    if (dev.jellystructure.ravilo.ui.theme.isDesktopLayout) return when (variant) {
        TileVariant.POSTER -> DESK_POSTER_W to DESK_POSTER_H
        TileVariant.LANDSCAPE -> DESK_LANDSCAPE_W to DESK_LANDSCAPE_H
        TileVariant.SQUARE -> DESK_SQUARE to DESK_SQUARE
    }
    // Operator-configured content size (R: ui_density) scales every grid/row tile uniformly.
    val tileScale = dev.jellystructure.ravilo.ui.LocalTileScale.current
    return when (variant) {
        TileVariant.POSTER -> POSTER_W to POSTER_H
        TileVariant.LANDSCAPE -> LANDSCAPE_W to LANDSCAPE_H
        TileVariant.SQUARE -> SQUARE_W to SQUARE_H
    }.let { (bw, bh) -> bw * tileScale to bh * tileScale }
}

/** DEB-10870 (FR-24) — the poster tile's size in this layout (the computer's own, else the TV's scaled), for a grid that lays tiles out itself. */
@Composable
internal fun posterTileSize(): androidx.compose.ui.unit.DpSize = tileSize(TileVariant.POSTER).let { (w, h) -> androidx.compose.ui.unit.DpSize(w, h) }

/** A tile's own resting width, before [dev.jellystructure.ravilo.ui.LocalTileScale] and before
 *  R240's open-growth. Exposed so J can size its panel to the space a grown tile of this variant
 *  actually leaves — see [focusDetailPanelWidthFor]. */
fun tileBaseWidth(variant: TileVariant): Dp = when (variant) {
    TileVariant.POSTER -> POSTER_W
    TileVariant.LANDSCAPE -> LANDSCAPE_W
    TileVariant.SQUARE -> SQUARE_W
}

@Composable
fun Tile(
    title: String,
    posterUrl: String?,
    focusRequester: FocusRequester? = null,
    variant: TileVariant = TileVariant.POSTER,
    /** R177 follow-up: channel logos are small brand marks (often with transparent/white padding),
     *  not photographic backdrops — Crop cropped their top/bottom and let a white logo canvas bleed
     *  through the semi-transparent progress-bar track. OnNowRow passes Fit; every poster/backdrop
     *  caller keeps the old Crop default. */
    contentScale: ContentScale = ContentScale.Crop,
    subtitle: String? = null,
    /** User request ("show timestamps on the channels home screen") — a third, dimmer line below
     *  [subtitle] for the On Now row's current-program time range. Null = no line (every other
     *  caller). */
    caption: String? = null,
    progressPct: Float = 0f,
    watched: Boolean = false,
    isNew: Boolean = false,
    /** R113: small season/episode indicator (e.g. "S1:E3") overlaid on the image for TV shows in
     *  Continue Watching. Null = no badge. */
    episodeBadge: String? = null,
    /** DEB-2938 (FR-15) — words added to the tile's accessible label after the title (the Continue badge of a
     *  newest-first series, *New · Thu 29 Oct*), so what a screen reader says matches the badge. Never drawn. */
    a11yDetail: String? = null,
    /** R171 — overrides [episodeBadge]'s background; defaults to the existing neutral black pill.
     *  Lets Request tiles color-code by acquisition status (available/failed/in-progress) while every
     *  other caller is unaffected. */
    episodeBadgeColor: Color = Color.Black.copy(alpha = 0.6f),
    /** R149: "Soon • SxxExx" badge for continuing series with a scheduled episode. Null = no badge. */
    upcomingLabel: String? = null,
    upcomingAirUtc: String? = null,  // DEB-1482 (FR-3)
    /** R325 (FR-R325-3) — `4K` · `HDR` · `4K HDR`, bottom-start; null (a 1080p or SD title) draws nothing. */
    qualityBadge: String? = null,
    /** DEB-4071 (DEB-3995 FR-8) — true only for a title fully on this phone: the white chip, bottom-start. False everywhere else, so a poster looks as it always did. */
    downloaded: Boolean = false,
    /** DEB-2658 (DEB-2628 FR-6) — a radio station's tile: the broadcast glyph in a dark plate, top-end, the one corner a channel tile leaves empty. */
    radioMark: Boolean = false,
    /** Phase R240 (FR-R240-3/7) — true for the one tile J has opened. Grows the tile's actual layout
     *  width (not a draw-only scale — the row band's reflow IS the point here, unlike the focus-scale
     *  effect below) by [dev.jellystructure.ravilo.ui.theme.RaviloMotion.ROW_OPEN_WIDTH_SCALE], and
     *  hides the label/subtitle the way the mockup's `.jopen` rule does (the panel beside it already
     *  states the title). Never true together with a [FocusRequester] on this tile or any ancestor
     *  reaching into it via `focusRestorer()` — FR-R240-5 forbids both. */
    open: Boolean = false,
    /** R304 (FR-R304-7) — a loading stand-in: this tile's exact box (poster, 8 dp gap, title line) with a plain
     *  surface-coloured poster, no image and no focus target — unless the caller hands it a [focusRequester] (DEB-9836 FR-6:
     *  the after-film page's wait holds focus on its first stand-in, and selecting it does nothing). Pass an empty [title]; a row of these measures what
     *  the same row of loaded tiles measures, because it is the same composable. */
    placeholder: Boolean = false,
    onFocused: () -> Unit = {},
    onBlurred: () -> Unit = {},
    onSelect: (() -> Unit)? = null,
    /** DEB-2204 (FR-6) — true only in the TV browse, seeded browse and search grids: a title that does not fit scrolls
     *  once per focus arrival (see [ScrollOnceTitle]). Every other tile ends a long title in an ellipsis. */
    scrollLongTitle: Boolean = false,
    /** DEB-2204 (FR-3) — applied to the tile's outer column; the test seam that counts this tile's recompositions. */
    modifier: Modifier = Modifier,
    /** DEB-10870 (DEB-10830 FR-24) — a poster of this size instead of the variant's; null keeps the variant's. */
    posterSize: androidx.compose.ui.unit.DpSize? = null,
    /** DEB-10870 (FR-24) — the tile sits on the title page grid's white face (the grid draws it, and grows it from the gutter side):
     *  no ring, no growth and no glow of its own, and a focused title takes the page's dark ink. */
    onFace: Boolean = false,
    /** DEB-11329 (FR-1) — where the tile's growth is anchored across its width, 0..1: the first column of a grid or row passes 0 and the last 1, so neither grows past the gutter. */
    growOriginX: Float = 0.5f,
    /** DEB-10870 (FR-24) — the title's size where it is not the layout's own (the grid's 13 sp, 26 stage px). */
    titleSp: androidx.compose.ui.unit.TextUnit? = null,
    /** DEB-11809 (DEB-11329 FR-7) — the space between the poster's resting foot and its title. A poster grown 1.10 about its centre reaches past its foot, so a grid of posters asks for more than the row's 8 dp. */
    titleGap: Dp = 8.dp,
    /** DEB-11815 (DEB-11800 FR-5) — how many lines the title takes: the Collection tab passes 2, and the title always reserves that many so every row of the grid is as tall as a two-line row. Every other tile keeps one. */
    titleLines: Int = 1,
    /** DEB-11815 (DEB-11800 FR-3) — a word under the title (*THIS TITLE*, on the Collection tab's opened title); null draws nothing. */
    titleMark: TileMark? = null,
) {
    val colors = RaviloTheme.colors
    val sora = Sora
    // R87: per-title placeholder tint — the poster crossfades in over a related color, not blank.
    val fallbackHue = remember(title) { (title.hashCode().toLong() and 0xFFFFFFFFL) % 360L }
    val posterPlaceholder = remember(fallbackHue) { Color.hsl(fallbackHue.toFloat(), 0.30f, 0.18f) }
    var focused by rememberFocusVisual()
    // R337 — a computer's tile does not grow when focused: the ring alone says where the keyboard is, and it keeps its glow (the desktop is unchanged).
    val desk = dev.jellystructure.ravilo.ui.theme.isDesktopLayout
    val tileShape = remember(colors.tileRadius) { RoundedCornerShape(colors.tileRadius) }
    // DEB-11329 (FR-7) — a picture in focus grows 1.10 and draws one 3 dp line in the ring colour inside its own edge: no spring, no glow, no width animation.
    // DEB-11706 — on light artwork the line takes `ringDeep`: one read of the poster's outer band when it has loaded, never per focus move.
    val probe = rememberPictureEdgeProbe(posterUrl)
    val picture = rememberFocusPicture(
        focused && !onFace, tileShape, colors.focusRing, if (desk) 1f else GROW_PICTURE, growOriginX,
        glow = if (desk) 24.dp else 0.dp, glowColor = colors.focusGlow, deep = colors.ringDeep, probe = probe,
    )

    val (baseW, baseH) = posterSize?.let { it.width to it.height } ?: tileSize(variant)

    // R240 (FR-R240-7) — unlike the focus scale below, this DOES change real layout width: J's whole
    // point is the row band growing, so the lazy row's measured bounds must actually move. Only ever
    // non-1x for the one tile J has opened.
    val openSpec = remember { tween<Dp>(RaviloMotion.ROW_OPEN_TWEEN_MS) }
    val w by animateDpAsState(if (open) baseW * RaviloMotion.ROW_OPEN_WIDTH_SCALE else baseW, openSpec, label = "tileOpenWidth")
    val h by animateDpAsState(if (open) baseH * RaviloMotion.ROW_OPEN_WIDTH_SCALE else baseH, openSpec, label = "tileOpenHeight")

    // R54: the focusable wraps the WHOLE tile (poster + label) so the vertical bring-into-view reveals
    // the title/subtitle below the poster instead of clipping it. R42 still holds for the FOCUS-SCALE
    // effect specifically — it's a draw-only graphicsLayer on the inner poster box below, so the lazy
    // list's focused-bounds tracking never chases IT (no viewport jump while merely focusing).
    Column(
        modifier = modifier
            .width(w)
            .then(
                if (placeholder && focusRequester == null) Modifier else Modifier.dpadFocusable(
                    focusRequester = focusRequester,
                    onFocused = { focused = true; onFocused() },
                    onBlurred = { focused = false; onBlurred() },
                    onSelect = onSelect,
                ),
            ),
    ) {
        Box(
            modifier = Modifier
                .width(w)
                .height(h),
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    // R43: the whole focus animation runs in the draw phase (scale in the layer, the edge in the draw), so the tile never recomposes per frame while focusing.
                    .then(picture.modifier),
            ) {
            if (placeholder) {
                Box(modifier = Modifier.matchParentSize().background(colors.surface))
            } else if (posterUrl != null) {
                // A persistent backdrop under the image, not just a load-time placeholder: a Crop
                // image fully covers it either way, but a Fit image (a logo) only paints its fitted
                // area, and without this the rest of the tile — and the progress bar's semi-transparent
                // track drawn over it below — would show raw black/transparent instead of a neutral card.
                if (contentScale == ContentScale.Fit) {
                    Box(modifier = Modifier.matchParentSize().background(colors.surfaceVariant))
                }
                RemoteImage(
                    url = posterUrl,
                    contentDescription = tileA11yLabel(title, a11yDetail, if (watched) str("action.watched") else null),
                    modifier = Modifier.matchParentSize(),
                    contentScale = contentScale,
                    placeholderColor = posterPlaceholder,
                    // R96: LANDSCAPE tiles render a backdrop (proxy default 1920px) into a ~256dp slot —
                    // request ~640px so Coil decodes ~0.9 MB, not ~8.3 MB. POSTER/SQUARE already use
                    // poster-type proxy images sized to ~320px, so they pass null (backend default).
                    requestedWidth = tileRequestedWidth(variant),
                    // DEB-5837 (FR-6): a failed load waits for its retry showing the title, as a tile with no artwork does.
                    onFailed = { TileTitleFallback(title, fallbackHue, colors.surface, Modifier.matchParentSize()) },
                    onLoaded = { probe.onLoaded(it) },
                )
            } else {
                TileTitleFallback(title, fallbackHue, colors.surface, Modifier.matchParentSize())
            }

            // R142: dim a watched poster (~brightness .62 via a dark scrim); un-dims on focus.
            if (watched && !focused) {
                Box(modifier = Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.38f)))
            }

            // Progress bar (bottom, overlaid)
            if (progressPct > 0f && !watched) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(colors.progressBg),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressPct)
                            .height(4.dp)
                            .background(colors.progressFill),
                    )
                }
            }

            // R249 (FR-R249-3) — one precedence table for the two top corners; see [resolveCornerBadges].
            // Two badges never share an anchor: `S17:E8` and `Soon • S18E07` used to be painted at the
            // same TopStart, and only the second one drawn was visible — on the one row whose tiles exist
            // to say which episode you are on.
            val corners = resolveCornerBadges(episodeBadge = episodeBadge, upcomingLabel = upcomingLabel, isNew = isNew, watched = watched)
            // R295 (FR-R295-6) — both corners in ONE row: the top-end badge keeps its place and the
            // top-start badge gets what is left. Anchored separately, a long "Soon • S01E21"
            // on a narrow phone tile ran underneath the ✓. Same 8 dp inset as before, so a wide TV tile
            // draws exactly what it did. DEB-11489 (FR-5) — the upcoming badge is measured against what the row leaves it and
            // takes one line or two; it is never cut off.
            BoxWithConstraints(Modifier.align(Alignment.TopStart).fillMaxWidth()) {
                CornerRow(maxWidth - 16.dp, corners, episodeBadge, episodeBadgeColor, upcomingLabel, upcomingAirUtc, colors, sora)
            }
            if (radioMark) RadioMarkPlate(Modifier.align(Alignment.TopEnd).padding(8.dp))
            // R325 (FR-R325-3) — the picture badge, bottom-start, clear of the two top corners and above the progress bar.
            qualityBadge?.let { q ->
                Text(
                    q, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = sora, letterSpacing = 0.5.sp,
                    // FR-8 — a downloaded title's chip owns the bottom-start corner (20 dp at 7 dp); the badge stands on it, 4 dp clear.
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = if (downloaded) MarkSize.POSTER.inset + MarkSize.POSTER.box + 4.dp else 10.dp)
                        .background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            if (downloaded) DownloadedMark(MarkSize.POSTER, Modifier.align(Alignment.BottomStart).padding(MarkSize.POSTER.inset))
            }
        }

        // R240 (FR-R240-3) — the mockup's `.jopen .label,.sub{display:none}`: the panel beside this
        // tile already states the title, so the caption underneath it would just repeat it.
        if (!open) {
            Spacer(Modifier.height(titleGap))
            if (scrollLongTitle) {
                ScrollOnceTitle(
                    text = title,
                    color = if (focused && onFace) colors.background else if (desk) colors.text else colors.textSecondary,
                    fontSize = titleSp ?: if (desk) 13.sp else 18.sp,
                    fontWeight = if (desk || (focused && onFace)) FontWeight.SemiBold else FontWeight.Medium,
                    fontFamily = sora,
                    width = w,
                    focused = focused,
                )
            } else Text(
                text = title,
                color = if (focused && onFace) colors.background else if (desk) colors.text else colors.textSecondary,
                fontSize = titleSp ?: if (desk) 13.sp else 18.sp,
                fontWeight = if (desk || (focused && onFace)) FontWeight.SemiBold else FontWeight.Medium,
                fontFamily = sora,
                maxLines = titleLines,
                minLines = titleLines,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(w),
            )
            titleMark?.let { mark ->
                Text(
                    text = mark.text.uppercase(),
                    color = if (focused && onFace) colors.background else mark.color ?: colors.text,
                    fontSize = mark.sp, fontWeight = FontWeight.Bold, fontFamily = sora, letterSpacing = 0.5.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(w).padding(top = 2.dp).testTag(TILE_MARK_TAG),
                )
            }
            if (!subtitle.isNullOrEmpty()) {
                Text(
                    text = subtitle,
                    color = colors.textDim,
                    fontSize = if (desk) 12.sp else 14.sp,
                    fontFamily = sora,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(w),
                )
            }
            if (!caption.isNullOrEmpty()) {
                Text(
                    text = caption,
                    color = colors.textDim,
                    fontSize = 12.sp,
                    fontFamily = sora,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(w),
                )
            }
        }
    }
}

/**
 * R187 (FR-RV-BROWSE1-1) — the "→ See all" end-of-row tile: a real tile in the row's own focus track,
 * matching [Tile]'s size/shape/focus-animation language exactly (same [variant] dimensions, the same
 * focus scale/ring/shadow spring) so it reads as one more card, not a bolted-on link. [count] is the
 * seed's true total (see [dev.jellystructure.shared.tv.Row.seedTotalCount]) — shown as-is once known;
 * pass null while it's still loading rather than a wrong/stale number.
 */
@Composable
fun SeeAllTile(
    count: Int?,
    variant: TileVariant = TileVariant.POSTER,
    focusRequester: FocusRequester? = null,
    /** DEB-8493 (FR-8) — the viewer-visible words; Search's title row says *See all titles* where a row says *See all*. */
    labelKey: String = "browse.see_all_short",
    /** DEB-11329 (FR-1) — where the tile's growth is anchored across its width (the last tile of a row passes 1: it never grows past the gutter). */
    growOriginX: Float = 0.5f,
    onFocused: () -> Unit = {},
    onSelect: () -> Unit,
) {
    val colors = RaviloTheme.colors
    val sora = Sora
    var focused by rememberFocusVisual()
    val desk = dev.jellystructure.ravilo.ui.theme.isDesktopLayout
    val tileShape = remember(colors.tileRadius) { RoundedCornerShape(colors.tileRadius) }
    // DEB-11329 (FR-7) — the See-all tile is not a picture: it is `card` at rest and the white face in focus, its arrow and words in `faceInk`, grown 1.10 with its row.
    // A computer's tile keeps its ring and glow (the desktop is unchanged), so the face is drawn on the TV layout only.
    val face = rememberFocusFace(focused && !desk, tileShape, if (desk) Color.Transparent else colors.card, colors.focusRing, GROW_PICTURE, growOriginX)
    val edge = rememberFocusPicture(focused && desk, tileShape, colors.focusRing, 1f, glow = 24.dp, glowColor = colors.focusGlow)

    val (w, h) = tileSize(variant)

    Column(
        modifier = Modifier
            .width(w)
            .dpadFocusable(
                focusRequester = focusRequester,
                onFocused = { focused = true; onFocused() },
                onBlurred = { focused = false },
                onSelect = onSelect,
            ),
    ) {
        Box(
            modifier = Modifier
                .width(w).height(h)
                .then(face.modifier)
                .then(edge.modifier)
                .then(if (desk) Modifier.background(if (focused) colors.surfaceVariant else colors.surface) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // The ink of each line eases to `faceInk` with the face, in the draw phase; the second line is `faceInk` at full strength (FR-13).
                Box(face.inkedBy(colors.accent, colors.faceInk)) { Text("→", color = colors.accent, fontSize = 26.sp, fontFamily = sora, fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.height(6.dp))
                Box(face.inkedBy(colors.text, colors.faceInk)) {
                    Text(
                        text = str(labelKey),
                        color = colors.text, fontSize = 14.sp, fontFamily = sora, fontWeight = FontWeight.SemiBold,
                    )
                }
                if (count != null) {
                    Spacer(Modifier.height(2.dp))
                    Box(face.inkedBy(colors.textDim, colors.faceInk)) { Text(text = count.toString(), color = colors.textDim, fontSize = 12.sp, fontFamily = sora) }
                }
            }
        }
        // Blank label lines so the tile's total height matches its poster/landscape siblings exactly
        // (Tile always reserves a title line below the image) — keeps the row's baseline aligned.
        Spacer(Modifier.height(2.dp))
        Text(text = "", fontSize = if (desk) 11.sp else 15.sp, fontFamily = sora, modifier = Modifier.width(w))
    }
}

/** R249 (FR-R249-3) — which badge a tile's top corner shows. */
internal enum class CornerBadge { EPISODE, UPCOMING, NEW, WATCHED }

internal data class CornerBadges(val topStart: CornerBadge?, val topEnd: CornerBadge?)

/**
 * R249 (FR-R249-3) — the one precedence table for a tile's two top corners (first wins):
 *
 * | Corner    | Priority                                                        |
 * |-----------|-----------------------------------------------------------------|
 * | Top-start | `episodeBadge` → `upcomingLabel` → `NEW`                        |
 * | Top-end   | `watched ✓` → `upcomingLabel` (only when displaced from top-start) |
 *
 * A badge that loses its corner moves to its fallback corner if the table gives it one (`Soon` → top-end
 * on a Continue Watching tile, FR-R249-2) and is omitted otherwise (`NEW` has no fallback). `NEW` also
 * keeps its pre-existing "not on a watched title" guard — that is a different axis from the corner.
 */
internal fun resolveCornerBadges(episodeBadge: String?, upcomingLabel: String?, isNew: Boolean, watched: Boolean): CornerBadges {
    val topStart = when {
        episodeBadge != null -> CornerBadge.EPISODE
        upcomingLabel != null -> CornerBadge.UPCOMING
        isNew && !watched -> CornerBadge.NEW
        else -> null
    }
    val topEnd = when {
        watched -> CornerBadge.WATCHED
        upcomingLabel != null && topStart != CornerBadge.UPCOMING -> CornerBadge.UPCOMING
        else -> null
    }
    return CornerBadges(topStart, topEnd)
}

/** DEB-10241 (DEB-9839 FR-12) — on the TV's 2x stage 10 sp is 20 px; the title page's tiles keep the 22 px floor. */
@Composable
private fun cornerBadgeSp(): TextUnit = if (LocalLayoutFamily.current == LayoutFamily.TV) 11.sp else 10.sp

/** The `S17:E8` badge's text, as drawn — measured by [CornerRow] to give the upcoming badge the rest of the row. */
private fun episodeBadgeStyle(sp: TextUnit, sora: FontFamily) =
    TextStyle(fontSize = sp, fontWeight = FontWeight.Bold, fontFamily = sora, letterSpacing = 0.3.sp)

/**
 * DEB-11489 (FR-5, FR-5a) — the two top corners in one row of [rowWidth]. The upcoming badge measures its one-line text
 * against the room the row leaves it (the ✓'s 24 dp, or a Continue tile's `S17:E8` at its own width, and the gap between) and
 * takes the two-line form when that does not fit; when even that is wider, the 6 dp gap gives way to 2 dp ([planUpcomingBadge]).
 * On a Continue tile the upcoming badge sits top-end, right-aligned in the rest of the row.
 */
@Composable
private fun CornerRow(
    rowWidth: Dp,
    corners: CornerBadges,
    episodeBadge: String?,
    episodeBadgeColor: Color,
    upcomingLabel: String?,
    upcomingAirUtc: String?,
    colors: RaviloColors,
    sora: FontFamily,
) {
    val sp = cornerBadgeSp()
    val upcomingAtStart = corners.topStart == CornerBadge.UPCOMING
    val upcomingAtEnd = corners.topEnd == CornerBadge.UPCOMING
    val parts = if (upcomingAtStart || upcomingAtEnd) upcomingParts(upcomingLabel.orEmpty(), upcomingAirUtc) else null
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    var gap = CORNER_GAP
    var plan: UpcomingPlan? = null
    var episodeMax = Dp.Unspecified
    if (parts != null) {
        val style = upcomingTextStyle(sp, sora)
        val oneLine = upcomingOneLineWidth(measurer.widthDp(parts.oneLine, style, density))
        val twoLines = upcomingTwoLinesWidth(measurer.widthDp(parts.whenText, style, density), measurer.widthDp(parts.label, style, density))
        // The badge beside it: the watched ✓ (24 dp), or the Continue tile's episode badge at its own width, kept to what the
        // two-line upcoming badge leaves it.
        val episodeWidth = if (upcomingAtEnd) {
            val natural = measurer.widthDp(episodeBadge.orEmpty(), episodeBadgeStyle(sp, sora), density) + 12f
            natural.coerceAtMost((rowWidth.value - CORNER_GAP_TIGHT - twoLines).coerceAtLeast(0f))
        } else null
        val neighbour = if (upcomingAtStart) (if (corners.topEnd == CornerBadge.WATCHED) 24f else null) else episodeWidth
        val room = rowWidth.value - (neighbour?.let { it + CORNER_GAP } ?: 0f)
        plan = planUpcomingBadge(room, oneLine, twoLines, hasNeighbour = neighbour != null)
        gap = plan.gap
        if (episodeWidth != null) episodeMax = episodeWidth.dp
    }
    val pill: @Composable () -> Unit = {
        if (parts != null && plan != null) UpcomingBadgePill(parts, plan.form, colors.accent, colors.onAccent, upcomingTextStyle(sp, sora))
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(gap.dp),
        verticalAlignment = Alignment.Top,
    ) {
        when {
            upcomingAtStart -> Box(Modifier.weight(1f)) { pill() }
            upcomingAtEnd -> Box(Modifier.widthIn(max = episodeMax)) {
                CornerBadgeContent(corners.topStart, Modifier, episodeBadge, episodeBadgeColor, colors, sora)
            }
            else -> Box(Modifier.weight(1f)) { CornerBadgeContent(corners.topStart, Modifier, episodeBadge, episodeBadgeColor, colors, sora) }
        }
        if (upcomingAtEnd) Box(Modifier.weight(1f), contentAlignment = Alignment.TopEnd) { pill() }
        else CornerBadgeContent(corners.topEnd, Modifier, episodeBadge, episodeBadgeColor, colors, sora)
    }
}

/** R249 — draws whichever badge [resolveCornerBadges] assigned to one corner, but the upcoming one, which [CornerRow] draws. */
@Composable
private fun CornerBadgeContent(
    badge: CornerBadge?,
    modifier: Modifier,
    episodeBadge: String?,
    episodeBadgeColor: Color,
    colors: RaviloColors,
    sora: FontFamily,
) {
    val badgeSp = cornerBadgeSp()
    when (badge) {
        null -> {}
        // R142: watched ✓.
        CornerBadge.WATCHED -> Box(
            modifier = modifier.size(24.dp).background(colors.badgeWatched, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            CheckGlyph(Color.White, 14.dp)   // R315 — drawn, not typed
        }
        // "NEW" gradient badge.
        CornerBadge.NEW -> Box(
            modifier = modifier.background(colors.accentGradient, RoundedCornerShape(4.dp)).padding(horizontal = 7.dp, vertical = 3.dp),
        ) {
            Text(text = str("tile.badge_new"), color = Color.White, fontSize = badgeSp, fontWeight = FontWeight.Bold, fontFamily = sora, letterSpacing = 0.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // R113: season/episode badge — small dark pill over the image for TV shows in Continue Watching.
        // Neutral translucent black so it reads on any backdrop.
        CornerBadge.EPISODE -> Box(
            modifier = modifier.background(episodeBadgeColor, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            Text(text = episodeBadge.orEmpty(), color = Color.White, fontSize = badgeSp, fontWeight = FontWeight.Bold, fontFamily = sora, letterSpacing = 0.3.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // R149 / DEB-11489: the upcoming badge is drawn by [CornerRow], which knows its room.
        CornerBadge.UPCOMING -> {}
    }
}

/** The title on its hue gradient: a tile with no artwork, and one whose artwork failed and waits for a retry (DEB-5837, FR-6). */
@Composable
private fun TileTitleFallback(title: String, hue: Long, surface: Color, modifier: Modifier) {
    val gradient = remember(hue, surface) {
        Brush.verticalGradient(listOf(Color.hsl(hue.toFloat(), 0.38f, 0.22f), surface))
    }
    // Decorative: the tile already exposes its title to accessibility.
    Box(modifier = modifier.background(gradient).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Text(
            text = title,
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = Sora,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(8.dp),
        )
    }
}

/** DEB-11815 (DEB-11800 FR-3) — the word under a tile's title: uppercase, Bold, [color] or the page's `text` ink, [sp] by the layout (11 on the TV's stage, 13 on the phone, 12 on the computer). */
class TileMark(val text: String, val sp: androidx.compose.ui.unit.TextUnit, val color: Color? = null)

/** The test tag of the mark under a tile's title. */
const val TILE_MARK_TAG = "tile-mark"

/** DEB-5838 (FR-4) — what a screen reader says for a tile: the title, then the detail, then [watchedLabel] when the tile carries the badge. */
internal fun tileA11yLabel(title: String, detail: String?, watchedLabel: String?): String =
    listOfNotNull(title, detail, watchedLabel).joinToString(", ")
