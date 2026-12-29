package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.i18n.t
import dev.jellystructure.shared.tv.UpcomingBadgeParts
import dev.jellystructure.shared.tv.upcomingBadgeParts
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.TimeZone

// DEB-11489 (FR-5) — the badge's geometry, in dp, as the design round measured it.
internal const val UPCOMING_DOT = 5f
internal const val UPCOMING_DOT_GAP = 4f
internal const val UPCOMING_PAD_ONE_LINE = 6f
internal const val UPCOMING_PAD_TWO_LINES = 4f
/** The corner row's gap between its two badges, and the least it gives way to before any text is cut. */
internal const val CORNER_GAP = 6f
internal const val CORNER_GAP_TIGHT = 2f

internal enum class UpcomingForm { ONE_LINE, TWO_LINES }

/** DEB-11489 (FR-5) — the form one badge takes and the corner row's gap beside it. */
internal data class UpcomingPlan(val form: UpcomingForm, val gap: Float)

/**
 * DEB-11489 (FR-5) — the pure decision, in dp. [room] is the width the row leaves the badge at the normal 6 dp gap,
 * [oneLine] and [twoLines] the badge's whole width in each form (padding and dot included). One line when it fits;
 * otherwise two lines, and when even those are over the room the 6 dp gap gives way to 2 dp first. Text is never cut.
 */
internal fun planUpcomingBadge(room: Float, oneLine: Float, twoLines: Float, hasNeighbour: Boolean = true): UpcomingPlan = when {
    oneLine <= room -> UpcomingPlan(UpcomingForm.ONE_LINE, CORNER_GAP)
    twoLines <= room || !hasNeighbour -> UpcomingPlan(UpcomingForm.TWO_LINES, CORNER_GAP)
    else -> UpcomingPlan(UpcomingForm.TWO_LINES, CORNER_GAP_TIGHT)
}

/** The badge's width in dp in each form, from the measured text widths. */
internal fun upcomingOneLineWidth(textDp: Float) = 2 * UPCOMING_PAD_ONE_LINE + UPCOMING_DOT + UPCOMING_DOT_GAP + textDp
internal fun upcomingTwoLinesWidth(whenDp: Float, labelDp: Float) =
    2 * UPCOMING_PAD_TWO_LINES + maxOf(UPCOMING_DOT + UPCOMING_DOT_GAP + whenDp, labelDp)

internal fun weekdayAbbrKey(d: DayOfWeek): String = when (d) {
    DayOfWeek.MONDAY -> "wd.abbr.mon"; DayOfWeek.TUESDAY -> "wd.abbr.tue"; DayOfWeek.WEDNESDAY -> "wd.abbr.wed"
    DayOfWeek.THURSDAY -> "wd.abbr.thu"; DayOfWeek.FRIDAY -> "wd.abbr.fri"; DayOfWeek.SATURDAY -> "wd.abbr.sat"
    else -> "wd.abbr.sun"
}

/** DEB-1482 (FR-3/4) — the badge's text: `Thu • S01E07`, `12 Nov • S03E01`, or today's `Soon • S01E07`. */
@Composable
internal fun upcomingBadgeText(label: String, airUtc: String?): String = upcomingParts(label, airUtc).oneLine

/** The test seam: a fixed "now" and zone for the badge's day, so a test names the day it asserts. Null reads the clock. */
internal val LocalUpcomingClock = staticCompositionLocalOf<Pair<Instant, TimeZone>?> { null }

/** DEB-11489 (FR-5) — both forms of the badge's text, from the shared rule (the Samsung reads the same one). */
@Composable
internal fun upcomingParts(label: String, airUtc: String?): UpcomingBadgeParts {
    val lang = LocalLang.current
    val (now, zone) = LocalUpcomingClock.current ?: (Clock.System.now() to TimeZone.currentSystemDefault())
    return upcomingBadgeParts(label, airUtc, now, zone) { k, v -> t(k, lang, v) }
}

/** DEB-11489 (FR-5) — the badge's text style; [letterSpacing] stays at the default, as the one-line badge always had. */
internal fun upcomingTextStyle(sp: TextUnit, family: FontFamily) =
    TextStyle(fontSize = sp, fontWeight = FontWeight.Bold, fontFamily = family)

/** The width of [text] on one line in [style], in dp. */
internal fun TextMeasurer.widthDp(text: String, style: TextStyle, density: Density): Float =
    measure(text, style, maxLines = 1, softWrap = false).size.width / density.density

/**
 * DEB-11489 (FR-5, FR-6) — the upcoming badge in the form [form] chose: the 5 dp dot, 4 dp, and `{when} • {label}` on one line
 * (6 × 3 dp padding), or the dot and `{when}` over `{label}` starting under the dot's left edge (4 dp across). The ink is the
 * theme's `onAccent`. The text never ellipsizes and never wraps: the form was chosen from its measured width.
 */
@Composable
internal fun UpcomingBadgePill(parts: UpcomingBadgeParts, form: UpcomingForm, accent: Color, ink: Color, style: TextStyle, modifier: Modifier = Modifier) {
    when (form) {
        UpcomingForm.ONE_LINE -> Row(
            modifier = modifier.background(accent, RoundedCornerShape(4.dp)).padding(horizontal = UPCOMING_PAD_ONE_LINE.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Dot(ink)
            Text1(parts.oneLine, ink, style)
        }
        UpcomingForm.TWO_LINES -> Column(
            modifier = modifier.background(accent, RoundedCornerShape(4.dp)).padding(horizontal = UPCOMING_PAD_TWO_LINES.dp, vertical = 3.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(ink)
                Text1(parts.whenText, ink, style)
            }
            Text1(parts.label, ink, style)
        }
    }
}

@Composable
private fun Dot(ink: Color) {
    Box(Modifier.size(UPCOMING_DOT.dp).background(ink, CircleShape))
    Spacer(Modifier.width(UPCOMING_DOT_GAP.dp))
}

@Composable
private fun Text1(text: String, ink: Color, style: TextStyle) {
    Text(text = text, color = ink, style = style, maxLines = 1, softWrap = false)
}
