package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.TextLayoutResult
import kotlin.math.ceil
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.AlignmentLine
import dev.jellystructure.ravilo.ui.components.PageTitle
import dev.jellystructure.ravilo.ui.components.skeleton
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.raviloHPad

internal const val BROWSE_HEADER_TITLE = "browse-header-title"
internal const val BROWSE_HEADER_CLUSTER = "browse-header-cluster"
internal const val BROWSE_HEADER_COUNT = "browse-header-count"
internal const val BROWSE_HEADER_CRUMB = "browse-header-crumb"
internal const val BROWSE_HEADER_ROLE = "browse-header-role"
internal const val BROWSE_HEADER_DOT = "browse-header-dot"
internal const val BROWSE_HEADER_LINE = "browse-header-line"

/** The breadcrumb's cap (FR-2): it ellipsises here, and the title gives way after it. */
private val CRUMB_MAX = 210.dp
/** The free space between the title and the cluster is never less than this (FR-2). */
private val TITLE_CLUSTER_GAP = 12.dp
/** The loading skeleton's width, wide enough for a four-figure count so a landing count never changes the layout (FR-5, FR-8). */
private val COUNT_SKELETON_WIDTH = 72.dp
/** DEB-8824 — the photo, and *More*, sit 22 canvas px (11 dp) from the name. */
private val LEAD_GAP = 11.dp
private const val LEAD_ID = "browse-header-lead"
private const val TRAIL_ID = "browse-header-trail"
/** The phone's row gap between the cluster row and the title (`row-gap: 3px`). */
private val PHONE_ROW_GAP = 3.dp

/**
 * DEB-7459 (DEB-7398, FR-1..FR-5, FR-8) — the browse page's header on one line, as the owner picked it (B · Split): the page
 * title on the left, one quiet cluster on the right, `◂ <breadcrumb> · <role> · <count>`, each part optional. The cluster is
 * right-aligned to the page's padding, so the loading skeleton sits where the count lands. [count] is null while the page
 * loads (then [loading] draws the skeleton) or when it failed (then there is no count).
 *
 * On a handset (FR-8) the title may take a second line: when it does not fit beside the cluster — decided with the count at
 * its skeleton's width, so a landing count never flips it — the cluster takes a row of its own, right-aligned, and the title
 * wraps under it, to two lines at most.
 *
 * DEB-8824 (DEB-8652, FR-5's TV amendment) — C · Header photo: a person page that is not on a handset passes [lead] (the photo, then
 * [LEAD_GAP]) and [trail] (*More*, after [LEAD_GAP] from the name) and a [minLineHeight] of 68 dp. Everything on the line is vertically
 * centred on that height, so a *More* that lands later changes nothing but the pill. The name gives way first: it ellipsises before
 * [trail] or the count do, and the breadcrumb gives way as FR-4 says. [trail] is null until there is something to open.
 */
@Composable
internal fun BrowseHeader(
    title: String,
    breadcrumb: String?,
    role: String?,
    count: Int?,
    loading: Boolean,
    modifier: Modifier = Modifier,
    lead: (@Composable () -> Unit)? = null,
    trail: (@Composable () -> Unit)? = null,
    minLineHeight: Dp = 0.dp,
    leadScale: Float = 1f,
) {
    val handset = LocalHandset.current
    val countText = count?.let { n -> if (n == 1) str("browse.title_one") else str("browse.titles", mapOf("count" to n.toString())) }
    val pad = if (handset) 18.dp else raviloHPad
    Layout(
        content = {
            PageTitle(
                title,
                modifier = Modifier.testTag(BROWSE_HEADER_TITLE),
                maxLines = if (handset) 2 else 1,
                fontSize = if (handset) 20.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
                letterSpacing = if (handset) (-0.3).sp else (-0.5).sp,
                lineHeight = if (handset) 23.6.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
            )
            HeaderCluster(breadcrumb, role, countText, skeleton = countText == null && loading, handset, Modifier.testTag(BROWSE_HEADER_CLUSTER))
            // The same cluster at its skeleton's width: what the handset's layout choice is measured on. Never placed, never drawn.
            if (handset) HeaderCluster(breadcrumb, role, null, skeleton = true, handset, Modifier.clearAndSetSemantics {})
            if (lead != null) Box(Modifier.layoutId(LEAD_ID)) { lead() }
            if (trail != null) Box(Modifier.layoutId(TRAIL_ID)) { trail() }
        },
        modifier = modifier.fillMaxWidth().padding(horizontal = pad).testTag(BROWSE_HEADER_LINE),
    ) { measurables, constraints ->
        val maxW = constraints.maxWidth
        val gap = TITLE_CLUSTER_GAP.roundToPx()
        val cluster = measurables[1].measure(Constraints(maxWidth = maxW))
        val wrap = handset && run {
            val probe = measurables[2].measure(Constraints(maxWidth = maxW))
            measurables[0].maxIntrinsicWidth(Constraints.Infinity) + gap + probe.width > maxW
        }
        val clusterEmpty = cluster.width == 0
        // The photo and *More* never truncate; the title takes what is left of them and the cluster.
        val leadGap = (LEAD_GAP * leadScale).roundToPx()
        val leadP = measurables.firstOrNull { it.layoutId == LEAD_ID }?.measure(Constraints(maxWidth = maxW))
        val trailP = measurables.firstOrNull { it.layoutId == TRAIL_ID }?.measure(Constraints(maxWidth = maxW))
        val leadW = if (leadP != null) leadP.width + leadGap else 0
        val trailW = if (trailP != null) trailP.width + leadGap else 0
        val titleMax = if (wrap) maxW else (maxW - leadW - trailW - cluster.width - if (clusterEmpty) 0 else gap).coerceAtLeast(0)
        val titleP = measurables[0].measure(Constraints(maxWidth = titleMax))
        fun Placeable.baseline() = this[FirstBaseline].let { if (it == AlignmentLine.Unspecified) height else it }
        if (leadP != null || trailP != null || minLineHeight > 0.dp) {
            // C · Header photo: one line of a fixed height, everything centred on it; the title and the cluster share a baseline.
            val above = maxOf(titleP.baseline(), if (clusterEmpty) 0 else cluster.baseline())
            val below = maxOf(titleP.height - titleP.baseline(), if (clusterEmpty) 0 else cluster.height - cluster.baseline())
            val textH = above + below
            val lineH = maxOf(minLineHeight.roundToPx(), textH, leadP?.height ?: 0, trailP?.height ?: 0)
            layout(maxW, lineH) {
                val textTop = (lineH - textH) / 2
                leadP?.place(0, (lineH - leadP.height) / 2)
                titleP.place(leadW, textTop + above - titleP.baseline())
                trailP?.place(leadW + titleP.width + leadGap, (lineH - trailP.height) / 2)
                if (!clusterEmpty) cluster.place(maxW - cluster.width, textTop + above - cluster.baseline())
            }
        } else if (wrap) {
            val rowGap = PHONE_ROW_GAP.roundToPx()
            layout(maxW, cluster.height + rowGap + titleP.height) {
                cluster.place(maxW - cluster.width, 0)
                titleP.place(0, cluster.height + rowGap)
            }
        } else {
            val above = maxOf(titleP.baseline(), if (clusterEmpty) 0 else cluster.baseline())
            val below = maxOf(titleP.height - titleP.baseline(), if (clusterEmpty) 0 else cluster.height - cluster.baseline())
            layout(maxW, above + below) {
                titleP.place(0, above - titleP.baseline())
                if (!clusterEmpty) cluster.place(maxW - cluster.width, above - cluster.baseline())
            }
        }
    }
}

@Composable
private fun HeaderCluster(
    breadcrumb: String?,
    role: String?,
    countText: String?,
    skeleton: Boolean,
    handset: Boolean,
    modifier: Modifier,
) {
    val colors = RaviloTheme.colors
    val size = if (handset) 12.5.sp else 13.sp
    val side = if (handset) 7.dp else 6.dp
    Row(modifier) {
        var leading = false
        @Composable fun Dot() = Text(
            "·", color = colors.textSecondary, fontSize = size, fontFamily = Sora, fontWeight = FontWeight.Medium,
            modifier = Modifier.testTag(BROWSE_HEADER_DOT).padding(horizontal = side).alignByBaseline(),
        )
        if (breadcrumb != null) {
            // The glyph is part of the text, so an ellipsised breadcrumb ends at its `…` and the next `·` sits an even gap after it.
            ClusterText(
                "◂ $breadcrumb", size,
                Modifier.testTag(BROWSE_HEADER_CRUMB).weight(1f, fill = false).widthIn(max = CRUMB_MAX).alignByBaseline(),
            )
            leading = true
        }
        if (role != null) {
            if (leading) Dot()
            ClusterText(role, size, Modifier.testTag(BROWSE_HEADER_ROLE).weight(1f, fill = false).alignByBaseline())
            leading = true
        }
        if (countText != null) {
            if (leading) Dot()
            Text(
                countText, color = colors.textSecondary, fontSize = size, fontFamily = Sora, fontWeight = FontWeight.Medium,
                maxLines = 1, softWrap = false,
                modifier = Modifier.testTag(BROWSE_HEADER_COUNT).alignByBaseline(),
            )
        } else if (skeleton) {
            // DEB-6709 (DEB-5837 FR-2/FR-3) — the count's place holds a line of its own font, so the line's height is the same once it lands.
            if (leading) Dot()
            Text(
                " ", color = Color.Transparent, fontSize = size, fontFamily = Sora, fontWeight = FontWeight.Medium, maxLines = 1,
                modifier = Modifier.testTag(SEEDED_COUNT_SKELETON).width(COUNT_SKELETON_WIDTH).skeleton(RoundedCornerShape(4.dp)).alignByBaseline(),
            )
        }
    }
}

/** One ellipsising line of the cluster. When it is cut, Compose lays it out at the full constraint, so its box is shrunk to end at the `…` (FR-4). */
@Composable
private fun ClusterText(text: String, size: androidx.compose.ui.unit.TextUnit, modifier: Modifier) {
    var result by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text, color = RaviloTheme.colors.textSecondary, fontSize = size, fontFamily = Sora, fontWeight = FontWeight.Medium,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        onTextLayout = { result = it },
        modifier = modifier.layout { m, c ->
            val p = m.measure(c)
            val r = result
            val w = if (r != null && r.hasVisualOverflow) minOf(p.width, ceil(r.getLineRight(0)).toInt()) else p.width
            layout(w, p.height) { p.place(0, 0) }
        },
    )
}
