package dev.jellystructure.ravilo.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import dev.jellystructure.ravilo.ui.components.CheckGlyph
import dev.jellystructure.ravilo.ui.focus.GROW_PICTURE
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.focus.rememberFocusPicture
import dev.jellystructure.ravilo.ui.focus.rememberPictureEdgeProbe
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.isWebPlatform
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.shared.tv.Season
import dev.jellystructure.shared.tv.TvExtra
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/*
 * DEB-11525 (DEB-11501, a-title-shows-its-extras FR-7, FR-10) — the Extras tab: a title's featurettes, deleted scenes and local trailer files, as
 * cards. Round: design/incoming/2026-12-29-title-extras/ (`tv-grid-*`, `phone-*`, `desk-*`). The data is MovieDetail.extras / SeriesDetail.extras;
 * nothing here derives or invents state.
 */

// ── the rules (no Compose) ──────────────────────────────────────────────────────────────────────────────────────────────

/** FR-6 — the nine kinds. [wire] is TvExtra.kind's string; any value this app does not know is [EXTRA] (*Extra*). */
internal enum class ExtraKind(val wire: String, val labelKey: String) {
    TRAILER("trailer", "xt.kind.trailer"),
    FEATURETTE("featurette", "xt.kind.featurette"),
    BEHIND("behind_the_scenes", "xt.kind.behind"),
    DELETED("deleted_scene", "xt.kind.deleted"),
    INTERVIEW("interview", "xt.kind.interview"),
    SCENE("scene", "xt.kind.scene"),
    SHORT("short", "xt.kind.short"),
    CLIP("clip", "xt.kind.clip"),
    EXTRA("extra", "xt.kind.extra"),
}

internal fun extraKindOf(wire: String): ExtraKind = ExtraKind.entries.firstOrNull { it.wire == wire } ?: ExtraKind.EXTRA

/** One heading and the extras under it. A null [heading] draws none. */
internal data class ExtraSection(val heading: String?, val extras: List<TvExtra>)

/**
 * FR-7 — the Extras tab's sections. A film (no [seriesName]) is one section with no heading. A series lists its own extras first under the
 * *series' name*, then *Season N* for each season in the order the wire holds them (FR-5: the series' own, then by season number, Specials
 * last); a series with only its own extras draws no heading at all. The wire's order is kept inside every section.
 */
internal fun extraSections(extras: List<TvExtra>, seriesName: String?, seasonHeading: (Int) -> String): List<ExtraSection> {
    if (extras.isEmpty()) return emptyList()
    if (seriesName == null) return listOf(ExtraSection(null, extras))
    val own = extras.filter { it.season == null }
    val bySeason = extras.filter { it.season != null }.groupBy { it.season!! }   // LinkedHashMap: first seen first, the server's order
    return buildList {
        if (own.isNotEmpty()) add(ExtraSection(if (bySeason.isEmpty()) null else seriesName, own))
        for ((n, list) in bySeason) add(ExtraSection(seasonHeading(n), list))
    }
}

/** The runtime in whole minutes (at least 1), or null when the wire has none. */
internal fun extraMinutes(runtimeMs: Long?): Int? = runtimeMs?.takeIf { it > 0 }?.let { ((it + 30_000L) / 60_000L).toInt().coerceAtLeast(1) }

/** The *n percent watched* a started card speaks, 1–99; null for an extra not started or played (the played mark speaks instead). */
internal fun extraPercentWatched(progress: Float, played: Boolean): Int? =
    if (played || progress <= 0f) null else (progress * 100f).roundToInt().coerceIn(1, 99)

/** Whether the card draws its progress bar: started and not watched. */
internal fun extraShowsBar(progress: Float, played: Boolean): Boolean = !played && progress > 0f

/** Where a row of a section sits in the flat order of the tab's extras: [count] cards from [start]. */
internal data class ExtraRowSpan(val section: Int, val start: Int, val count: Int)

/** The rows [sections] lay out at [columns] across; a section always starts a new row. */
internal fun extraRowSpans(sections: List<ExtraSection>, columns: Int): List<ExtraRowSpan> {
    val per = columns.coerceAtLeast(1)
    var start = 0
    return buildList {
        sections.forEachIndexed { s, sec ->
            var left = sec.extras.size
            while (left > 0) { val n = minOf(per, left); add(ExtraRowSpan(s, start, n)); start += n; left -= n }
        }
    }
}

/**
 * What a key does from the card at flat [index]: Left and Right stay in the row (nothing wraps), Down and Up keep the column — crossing into the
 * next or the previous section — and fall to the last card of a shorter row; Down from the last row stays, Up from the first row leaves for the tab.
 * Down never skips a row.
 */
internal fun extraStep(spans: List<ExtraRowSpan>, index: Int, key: GridKey): GridStep {
    val row = spans.indexOfFirst { index >= it.start && index < it.start + it.count }
    if (row < 0) return GridStep.Stay
    val span = spans[row]
    val col = index - span.start
    fun at(r: Int): GridStep.To { val s = spans[r]; return GridStep.To(s.start + minOf(col, s.count - 1)) }
    return when (key) {
        GridKey.LEFT -> if (col == 0) GridStep.Stay else GridStep.To(index - 1)
        GridKey.RIGHT -> if (col == span.count - 1) GridStep.Stay else GridStep.To(index + 1)
        GridKey.UP -> if (row == 0) GridStep.LeaveUp else at(row - 1)
        GridKey.DOWN -> if (row == spans.lastIndex) GridStep.Stay else at(row + 1)
    }
}

/**
 * FR-7 (TV) — where the window rests when focus is on a card of [spans]'s row [row]: a section that has a heading brings its heading to the top of the
 * window (even past the end of the content); a section with none scrolls only as far as the row needs, as the other grids do. All values are px, relative
 * to the top of the content; [scroll] is the window's current offset.
 */
internal fun extraWindowTarget(
    hasHeading: Boolean, sectionTop: Float, rowTop: Float, rowHeight: Float, scroll: Float, windowHeight: Float, clearPx: Float,
): Float = if (hasHeading) sectionTop.coerceAtLeast(0f)
else (scroll + gridWindowScrollDistance(rowTop - scroll, rowHeight, windowHeight, clearPx)).coerceAtLeast(0f)

// ── the words ──────────────────────────────────────────────────────────────────────────────────────────────────────

/** A section heading for each season: the name the Episodes tab shows for it, or *Season N*. */
@Composable
internal fun rememberExtraSections(extras: List<TvExtra>, seriesName: String?, seasons: List<Season>?): List<ExtraSection> {
    val seasonN = str("detail.season_n", mapOf("n" to "{n}"))
    return remember(extras, seriesName, seasons, seasonN) {
        extraSections(extras, seriesName) { n -> seasons?.firstOrNull { it.index == n }?.name?.takeIf { it.isNotBlank() } ?: seasonN.replace("{n}", n.toString()) }
    }
}

/** *Kind · n min* — the kind alone when the wire has no runtime. */
@Composable
private fun extraKindLine(extra: TvExtra): String {
    val kind = str(extraKindOf(extra.kind).labelKey)
    val runtime = extraMinutes(extra.runtimeMs)?.let { runtimeLabel(it) }
    return if (runtime != null) "$kind · $runtime" else kind
}

/** What a screen reader says: *name, kind, n minutes*, then *n percent watched* when started, or *Watched* once played. */
@Composable
internal fun extraSpoken(extra: TvExtra): String {
    val kind = str(extraKindOf(extra.kind).labelKey)
    val minutes = extraMinutes(extra.runtimeMs)
    val head = if (minutes != null) str("xt.card_a11y", mapOf("name" to extra.title, "kind" to kind, "min" to minutes.toString())) else "${extra.title}, $kind"
    val tail = extraPercentWatched(extra.progress, extra.played)?.let { str("xt.card_a11y_started", mapOf("pct" to it.toString())) }
        ?: if (extra.played) str("action.watched") else null
    return listOfNotNull(head, tail).joinToString(", ")
}

// ── the nine kind icons ─────────────────────────────────────────────────────────────────────────────────────────────────

private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

/** The round's icons (`xt-kit.js`): a 24 box, a 1.9 round stroke. The second of a pair is true where the shape is filled. */
private fun kindShapes(kind: ExtraKind): List<Pair<String, Boolean>> = when (kind) {
    ExtraKind.TRAILER -> listOf("M6 5h12a3 3 0 0 1 3 3v8a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V8a3 3 0 0 1 3-3z" to false, "M10 9.2v5.6l4.6-2.8z" to true)
    ExtraKind.FEATURETTE -> listOf("M12 3.6l2.5 5.2 5.7.8-4.1 4 1 5.7L12 16.6l-5.1 2.7 1-5.7-4.1-4 5.7-.8z" to false)
    ExtraKind.BEHIND -> listOf(
        "M4 10.5h16v8a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 18.5z" to false,
        "M4 10.5l-.5-2.9a1.5 1.5 0 0 1 1.2-1.7l12.6-2.2a1.5 1.5 0 0 1 1.7 1.2l.5 2.6z" to false,
        "M8.4 5.3l2.4 3.6M13.4 4.4l2.4 3.6" to false,
    )
    ExtraKind.DELETED -> listOf(circle(6.5f, 7f, 2.6f) to false, circle(6.5f, 17f, 2.6f) to false, "M8.7 8.5L20 17M8.7 15.5L20 7" to false)
    ExtraKind.INTERVIEW -> listOf("M12 3a3 3 0 0 1 3 3v5a3 3 0 0 1-6 0V6a3 3 0 0 1 3-3z" to false, "M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21M8.5 21h7" to false)
    ExtraKind.SCENE -> listOf(
        "M5 4h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z" to false,
        "M7.5 4v16M16.5 4v16M3 9h4.5M3 15h4.5M16.5 9H21M16.5 15H21" to false,
    )
    ExtraKind.SHORT -> listOf(
        circle(12f, 12f, 8.5f) to false, circle(12f, 7.6f, 1.7f) to false, circle(12f, 16.4f, 1.7f) to false,
        circle(7.6f, 12f, 1.7f) to false, circle(16.4f, 12f, 1.7f) to false,
    )
    ExtraKind.CLIP -> listOf("M7 3v14h14" to false, "M3 7h14v14" to false)
    ExtraKind.EXTRA -> listOf(circle(12f, 12f, 8.5f) to false, "M10.3 8.7v6.6l5.2-3.3z" to true)
}

/** A kind's icon, drawn (R315: a character would be a box on the web). Decorative: the card's own words say the kind. */
@Composable
internal fun ExtraKindIcon(kind: ExtraKind, tint: Color, size: Dp, modifier: Modifier = Modifier) {
    val paths = remember(kind) { kindShapes(kind).map { (d, filled) -> PathParser().parsePathString(d).toPath() to filled } }
    Canvas(modifier.size(size)) {
        val unit = this.size.minDimension / 24f
        scale(unit, pivot = Offset.Zero) {
            for ((p: Path, filled) in paths) {
                if (filled) drawPath(p, tint, style = Fill)
                else drawPath(p, tint, style = Stroke(width = 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

// ── the card ─────────────────────────────────────────────────────────────────────────────────────────────────────────

/**
 * FR-7 — the picture: 16:9, or a plain `surfaceVariant` card with the kind's icon at 30 % of its width; an inset 3 dp progress bar when started and
 * the house's watched ✓ (top right) when played. The bar is inset so the TV's focus line cannot cover it.
 */
@Composable
private fun ExtraPicture(extra: TvExtra, modifier: Modifier = Modifier, onLoaded: ((Painter) -> Unit)? = null) {
    val colors = RaviloTheme.colors
    BoxWithConstraints(modifier.aspectRatio(16f / 9f).background(colors.surfaceVariant)) {
        val pictureWidth = maxWidth
        val url = extra.imageUrl
        if (url != null) RemoteImage(url = url, contentDescription = null, modifier = Modifier.matchParentSize(), placeholderColor = colors.surfaceVariant, onLoaded = onLoaded)
        else Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
            ExtraKindIcon(extraKindOf(extra.kind), colors.textSecondary, pictureWidth * 0.30f)
        }
        if (extra.played) {
            Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp).background(colors.badgeWatched, CircleShape), contentAlignment = Alignment.Center) {
                CheckGlyph(Color.White, 14.dp)
            }
        } else if (extraShowsBar(extra.progress, extra.played)) {
            Box(Modifier.align(Alignment.BottomStart).padding(start = 10.dp, end = 10.dp, bottom = 10.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.30f))) {
                Box(Modifier.fillMaxWidth(extra.progress.coerceIn(0f, 1f)).height(3.dp).background(colors.accent))
            }
        }
    }
}

/**
 * FR-7 — one card of the TV's grid or the computer's. On the TV ([tenFoot]) the picture grows 1.10 from [growOriginX] and takes one 3 dp `focusRing`
 * line, and its label keeps its colour, turning SemiBold; on the computer the pointer's look is a 150 ms lift of 3 %, a play disc over a lightened picture
 * and the name underlined, and a keyboard's focus is a 2 dp ring. The whole card is the target.
 */
@Composable
private fun ExtraCard(
    extra: TvExtra,
    width: Dp,
    tenFoot: Boolean,
    growOriginX: Float,
    requester: FocusRequester?,
    onFocused: () -> Unit,
    onSelect: () -> Unit,
) {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val reduced = LocalReducedMotion.current
    val shape = RoundedCornerShape(12.dp)
    val probe = rememberPictureEdgeProbe(extra.imageUrl)   // DEB-11706 — the line takes `ringDeep` on a light still
    val picture = rememberFocusPicture(focused && tenFoot, shape, colors.focusRing, GROW_PICTURE, growOriginX, deep = colors.ringDeep, probe = probe)
    val lift by animateFloatAsState(if (hovered && !tenFoot) 1.03f else 1f, if (reduced) snap() else tween(150), label = "extraLift")
    val disc by animateFloatAsState(if (hovered && !tenFoot) 1f else 0f, if (reduced) snap() else tween(150), label = "extraDisc")
    val spoken = extraSpoken(extra)
    Column(
        Modifier.width(width).testTag(TitleTabsTags.extra(extra.id)).zIndex(if (focused || hovered) 1f else 0f)
            .hoverable(hover)
            .dpadFocusable(focusRequester = requester, onFocused = { focused = true; onFocused() }, onBlurred = { focused = false }, onSelect = onSelect)
            .semantics { contentDescription = spoken },
    ) {
        Box(
            Modifier.fillMaxWidth().then(picture.modifier)
                .graphicsLayer { scaleX = lift; scaleY = lift }
                .clip(shape)
                .then(if (!tenFoot && focused) Modifier.border(2.dp, colors.focusRing, shape) else Modifier),
        ) {
            ExtraPicture(extra, Modifier.fillMaxWidth(), onLoaded = { probe.onLoaded(it) })
            if (disc > 0f) Box(Modifier.matchParentSize().background(Color.White.copy(alpha = 0.10f * disc)), contentAlignment = Alignment.Center) {
                Box(Modifier.size(44.dp).alpha(disc).background(Color.Black.copy(alpha = 0.55f), CircleShape), contentAlignment = Alignment.Center) {
                    dev.jellystructure.ravilo.ui.components.PlayOutlineGlyph(Color.White, 24.dp)
                }
            }
        }
        Spacer(Modifier.height(if (tenFoot) 10.dp else 8.dp))
        Text(
            extra.title, color = if (tenFoot) colors.textSecondary else colors.text, fontFamily = Sora,
            fontSize = if (tenFoot) 15.sp else 14.sp, fontWeight = if (focused && tenFoot || !tenFoot) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            textDecoration = if (hovered && !tenFoot) TextDecoration.Underline else TextDecoration.None,
        )
        Text(extraKindLine(extra), color = colors.textSecondary, fontFamily = Sora, fontSize = if (tenFoot) 13.sp else 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun SectionHeading(text: String, modifier: Modifier = Modifier, sp: Int = 20) {
    Text(text, modifier = modifier, color = RaviloTheme.colors.text, fontFamily = SpaceGrotesk, fontSize = sp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

// ── the tab: the TV's grid and the computer's ───────────────────────────────────────────────────────────────────────────

/** FR-7 — four across on the TV: 396 × 223 stage px (198 × 111.5 dp) cards, 48 stage px (24 dp) apart. */
internal const val EXTRAS_TV_COLUMNS = 4
internal const val EXTRAS_TV_CARD_DP = 198f
internal const val EXTRAS_TV_GAP_DP = 24f

/** FR-7 — the computer's cards are at least 240 px wide. */
internal const val EXTRAS_DESKTOP_MIN_DP = 240f
internal const val EXTRAS_DESKTOP_GAP_DP = 16f

/** How many cards of at least [minWidth] fit across [available] with [gap] between; at least one. */
internal fun extraDesktopColumns(available: Float, minWidth: Float, gap: Float): Int = ((available + gap) / (minWidth + gap)).toInt().coerceAtLeast(1)

/**
 * FR-7 — the Extras tab on the TV, Ravilo Web and the desktop. On the TV ([window] set) it is the open tab's window and a heading travels with its
 * row; on the computer the page scrolls. [requesters] holds a requester per extra id; Up from the first row calls [onUp]. [onFocused] and [onSelect]
 * are told which extra.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ExtrasTab(
    sections: List<ExtraSection>,
    requesters: Map<String, FocusRequester>,
    onUp: () -> Unit,
    window: Dp?,
    onFocused: (TvExtra) -> Unit,
    onSelect: (TvExtra) -> Unit,
) {
    if (sections.isEmpty()) return
    val tenFoot = titlePageIsTenFoot(LocalLayoutFamily.current, isWebPlatform)
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    val reduced = LocalReducedMotion.current
    val flat = remember(sections) { sections.flatMap { it.extras } }
    val gutter = raviloHPad
    BoxWithConstraints(Modifier.fillMaxWidth().testTag(TitleTabsTags.EXTRAS)) {
        val available = maxWidth - gutter * 2
        val columns: Int
        val cardWidth: Dp
        val gap: Dp
        if (tenFoot) {
            columns = EXTRAS_TV_COLUMNS
            gap = EXTRAS_TV_GAP_DP.dp
            cardWidth = minOf(EXTRAS_TV_CARD_DP.dp, (available - gap * (columns - 1)) / columns)
        } else {
            gap = EXTRAS_DESKTOP_GAP_DP.dp
            columns = extraDesktopColumns(available.value, EXTRAS_DESKTOP_MIN_DP, gap.value)
            cardWidth = (available - gap * (columns - 1)) / columns
        }
        val spans = remember(sections, columns) { extraRowSpans(sections, columns) }
        val hasHeadings = sections.any { it.heading != null }
        // What the window needs to find a section or a row: measured in window coordinates, so a scroll moves them all alike.
        val measure = remember(sections, columns) { ExtraMeasure() }
        val windowPx = window?.let { with(density) { it.toPx() } } ?: 0f
        val clearPx = with(density) { TITLE_GRID_FOOT_CLEAR_DP.dp.toPx() }
        val travel: (Int) -> Unit = { index ->
            if (window != null) {
                val row = spans.indexOfFirst { index >= it.start && index < it.start + it.count }
                if (row >= 0) {
                    val span = spans[row]
                    val target = extraWindowTarget(
                        hasHeading = sections[span.section].heading != null, sectionTop = measure.sectionTop(span.section), rowTop = measure.rowTop(row),
                        rowHeight = measure.rowHeight(row), scroll = scroll.value.toFloat(), windowHeight = windowPx, clearPx = clearPx,
                    ).roundToInt()
                    scope.launch { if (reduced) scroll.scrollTo(target) else scroll.animateScrollTo(target) }
                }
            }
        }
        val body: @Composable () -> Unit = {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = gutter, vertical = 10.dp).onGloballyPositioned { measure.contentTop = it.positionInWindow().y },
            ) {
                sections.forEachIndexed { s, section ->
                    if (s > 0) Spacer(Modifier.height(if (tenFoot) 28.dp else 24.dp))
                    Column(Modifier.onGloballyPositioned { measure.sectionTops[s] = it.positionInWindow().y }) {
                        section.heading?.let { SectionHeading(it, Modifier.padding(bottom = if (tenFoot) 14.dp else 10.dp).testTag(TitleTabsTags.extrasHeading(s)), if (tenFoot) 20 else 17) }
                        spans.withIndex().filter { it.value.section == s }.forEachIndexed { k, (r, span) ->
                            if (k > 0) Spacer(Modifier.height(if (tenFoot) 18.dp else gap))
                            Row(
                                Modifier.onGloballyPositioned { measure.rowTops[r] = it.positionInWindow().y; measure.rowHeights[r] = it.size.height.toFloat() },
                                horizontalArrangement = Arrangement.spacedBy(gap),
                            ) {
                                for (i in span.start until span.start + span.count) {
                                    val extra = flat[i]
                                    val column = i - span.start
                                    Box(
                                        Modifier.onKeyEvent { ev ->
                                            if (ev.type != KeyEventType.KeyDown) return@onKeyEvent false
                                            val key = when (ev.key) {
                                                Key.DirectionLeft -> GridKey.LEFT; Key.DirectionRight -> GridKey.RIGHT
                                                Key.DirectionUp -> GridKey.UP; Key.DirectionDown -> GridKey.DOWN
                                                else -> return@onKeyEvent false
                                            }
                                            when (val step = extraStep(spans, i, key)) {
                                                is GridStep.To -> requesters[flat[step.index].id]?.let { runCatching { it.requestFocus() } }
                                                GridStep.Stay -> Unit
                                                GridStep.LeaveUp -> onUp()
                                            }
                                            true   // a grid never lets an arrow fall to the native search
                                        },
                                    ) {
                                        ExtraCard(
                                            extra = extra, width = cardWidth, tenFoot = tenFoot, growOriginX = gridGrowthOriginX(column, columns),
                                            requester = requesters[extra.id], onFocused = { travel(i); onFocused(extra) }, onSelect = { onSelect(extra) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                // A heading rests at the window's top even for the last section: room to scroll past the end.
                if (window != null && hasHeadings) Spacer(Modifier.height(window))
            }
        }
        if (window == null) body()
        else {
            // The window is moved by [travel] alone: the framework's own bring-into-view would bring a card in without its heading.
            val spec = remember { object : BringIntoViewSpec { override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f } }
            CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
                Box(Modifier.heightIn(max = window).verticalScroll(scroll)) { body() }
            }
        }
    }
}

/** The window positions of the content, its sections and its rows (px), written as they are laid out. Not snapshot state: read only when a card takes focus. */
internal class ExtraMeasure {
    var contentTop = 0f
    val sectionTops = HashMap<Int, Float>()
    val rowTops = HashMap<Int, Float>()
    val rowHeights = HashMap<Int, Float>()
    fun sectionTop(s: Int) = (sectionTops[s] ?: contentTop) - contentTop
    fun rowTop(r: Int) = (rowTops[r] ?: contentTop) - contentTop
    fun rowHeight(r: Int) = rowHeights[r] ?: 0f
}

// ── the phone ──────────────────────────────────────────────────────────────────────────────────────────────────────

/**
 * FR-7 (phone) — a list: a row 102 dp tall with a 152 × 86 thumbnail, the name at 15 sp SemiBold on two lines and the kind line at 13 sp. A heading is
 * 17 sp. The whole row is the target.
 */
@Composable
internal fun PhoneExtrasList(
    sections: List<ExtraSection>,
    requesters: Map<String, FocusRequester>,
    onFocused: (TvExtra) -> Unit,
    onSelect: (TvExtra) -> Unit,
) {
    val colors = RaviloTheme.colors
    Column(Modifier.fillMaxWidth().testTag(TitleTabsTags.EXTRAS)) {
        sections.forEachIndexed { s, section ->
            section.heading?.let { SectionHeading(it, Modifier.padding(horizontal = raviloHPad).padding(top = if (s == 0) 6.dp else 18.dp, bottom = 8.dp).testTag(TitleTabsTags.extrasHeading(s)), 17) }
            section.extras.forEach { extra ->
                var focused by rememberFocusVisual()
                val spoken = extraSpoken(extra)
                Row(
                    Modifier.fillMaxWidth().height(102.dp).testTag(TitleTabsTags.extra(extra.id))
                        .dpadFocusable(focusRequester = requesters[extra.id], onFocused = { focused = true; onFocused(extra) }, onBlurred = { focused = false }, onSelect = { onSelect(extra) })
                        .semantics { contentDescription = spoken }
                        .padding(horizontal = raviloHPad, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val shape = RoundedCornerShape(8.dp)
                    ExtraPicture(extra, Modifier.width(152.dp).height(86.dp).clip(shape).then(if (focused) Modifier.border(2.dp, colors.focusRing, shape) else Modifier))
                    Column(Modifier.padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(extra.title, color = colors.text, fontFamily = Sora, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(extraKindLine(extra), color = colors.textSecondary, fontFamily = Sora, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
