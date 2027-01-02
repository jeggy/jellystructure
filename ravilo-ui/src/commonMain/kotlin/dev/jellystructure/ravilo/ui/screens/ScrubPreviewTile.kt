package dev.jellystructure.ravilo.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag as semanticsTestTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.shared.tv.ScrubPreviewFrame
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloColors
import kotlin.math.roundToInt

internal const val SCRUB_TILE_TAG = "scrub-tile"
internal const val SCRUB_TILE_PICTURE_TAG = "scrub-tile-picture"
internal const val SCRUB_TILE_SPINNER_TAG = "scrub-tile-spinner"
/** DEB-11794 (FR-6, DEB-12097) — the glide's speed mark beside the time, and each of its chevrons; the time's own node. */
internal const val SPEED_MARK_TAG = "speed-mark"
internal const val SPEED_CHEVRON_TAG = "speed-chevron"
internal const val SCRUB_TIME_TAG = "scrub-time"
/** DEB-12097 (FR-6) — each chevron is the time's cap height at 19 sp (9 × 13 dp), touching tip to base, 8 dp from the time; a new one fades in over 120 ms. */
internal val SPEED_CHEVRON_W = 9.dp
internal val SPEED_CHEVRON_H = 13.dp
internal val SPEED_MARK_GAP = 8.dp
internal const val SPEED_CHEVRON_FADE_MS = 120

/**
 * DEB-5849 (FR-6) — the picture of where a scrub will land, above the bar: the drawn `.pl-trick` spot (296 x 166 dp, radius 12, a 2 dp
 * white edge) with the time under it. Place it inside the bar's own box: it takes no room, sits [fraction] of the way along the bar
 * and is clamped so it never leaves the bar's ends.
 *
 * - [ScrubPreviewFrame.Ready]: the tile's rectangle of the sheet, drawn whole and centred — a tile shorter than 16:9 is letterboxed,
 *   never stretched.
 * - [ScrubPreviewFrame.Loading]: R218's small spinner (moment D) and the time, until the sheet is decoded.
 * - [ScrubPreviewFrame.Stale] (DEB-11787, a glide past the sheets held): the nearest held picture with the spinner over it.
 * - [ScrubPreviewFrame.None]: nothing at all — never an empty frame; the caller's own time label stands, exactly as before.
 */
@Composable
internal fun ScrubPreviewTileOverlay(
    colors: RaviloColors,
    frame: ScrubPreviewFrame<ImageBitmap>,
    fraction: Float,
    timeLabel: String,
    /** DEB-8862 (DEB-8849 FR-4) — the phone's tile: 160 x 90, radius 10, the caller's own time bubble under it, [gap] above the bar's box. */
    tileSize: DpSize = DpSize(296.dp, 166.dp),
    radius: Dp = 12.dp,
    gap: Dp = 8.dp,
    showTime: Boolean = true,
    /** DEB-11794 (FR-6) — the speed mark: how many chevrons (0 = none, as on a tap), and the way of travel (+1 forward, −1 back). */
    chevrons: Int = 0,
    markDir: Int = 1,
) {
    if (frame is ScrubPreviewFrame.None) return
    Box(
        Modifier.layout { measurable, c ->
            val placeable = measurable.measure(Constraints())
            val barWidth = c.maxWidth
            val x = (barWidth * fraction.coerceIn(0f, 1f) - placeable.width / 2f).roundToInt().coerceIn(0, (barWidth - placeable.width).coerceAtLeast(0))
            layout(0, 0) { placeable.place(x, -placeable.height - gap.roundToPx()) }
        },
    ) {
        ScrubTileColumn(colors, frame, timeLabel, tileSize, radius, showTime, chevrons, markDir)
    }
}

/** The tile with the time under it, and the speed mark beside the time; the one drawing behind the bar-anchored overlay and the fixed place. */
@Composable
private fun ScrubTileColumn(
    colors: RaviloColors, frame: ScrubPreviewFrame<ImageBitmap>, timeLabel: String, tileSize: DpSize, radius: Dp, showTime: Boolean, chevrons: Int, markDir: Int,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val shape = RoundedCornerShape(radius)
        Box(
            Modifier.testTag(SCRUB_TILE_TAG).size(tileSize).clip(shape).background(Color(0xFF0A0C13)).border(2.dp, Color.White.copy(alpha = 0.55f), shape),
            contentAlignment = Alignment.Center,
        ) {
            // DEB-11787 (FR-5) — a Stale frame is a glide's nearest held picture: drawn as Ready is, with the spinner over it.
            val picture = when (frame) {
                is ScrubPreviewFrame.Ready -> frame.sheet to frame.tile
                is ScrubPreviewFrame.Stale -> frame.sheet to frame.tile
                else -> null
            }
            if (picture != null) {
                val (sheet, t) = picture
                Canvas(Modifier.fillMaxSize().testTag(SCRUB_TILE_PICTURE_TAG)) {
                    val aspect = t.width.toFloat() / t.height
                    val boxAspect = size.width / size.height
                    val w = if (aspect > boxAspect) size.width else size.height * aspect
                    val h = if (aspect > boxAspect) size.width / aspect else size.height
                    drawImage(
                        sheet,
                        srcOffset = IntOffset(t.x, t.y), srcSize = IntSize(t.width, t.height),
                        dstOffset = IntOffset(((size.width - w) / 2f).roundToInt(), ((size.height - h) / 2f).roundToInt()),
                        dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                        filterQuality = FilterQuality.Medium,
                    )
                }
            }
            if (frame !is ScrubPreviewFrame.Ready) {
                // DEB-8862 — reduced motion draws the arc still.
                val rotation = if (LocalReducedMotion.current) 0f else {
                    val spin by rememberInfiniteTransition(label = "scrubTile")
                        .animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "scrubTileRot")
                    spin
                }
                Canvas(Modifier.size(22.dp).testTag(SCRUB_TILE_SPINNER_TAG)) {
                    drawArc(colors.accent, rotation, 270f, false, topLeft = Offset.Zero, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                }
            }
        }
        if (showTime) {
            Spacer(Modifier.height(10.dp))
            ScrubTime(timeLabel, chevrons, markDir)
        }
    }
}

/**
 * DEB-11794 (FR-6, DEB-12097) — a swipe's tile and time in one fixed place, centred: the caller puts it where the round drew it (the top middle sideways, the black above
 * the picture upright) and it never follows the finger. A title with no preview picture is the time alone, on a dark pill.
 */
@Composable
internal fun ScrubTileFixed(
    colors: RaviloColors, frame: ScrubPreviewFrame<ImageBitmap>, timeLabel: String,
    tileSize: DpSize = DpSize(160.dp, 90.dp), radius: Dp = 10.dp,
) {
    if (frame is ScrubPreviewFrame.None) {
        Box(Modifier.background(Color(0xB30A0C13), RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 6.dp)) { ScrubTime(timeLabel, 0, 1) }
    } else {
        ScrubTileColumn(colors, frame, timeLabel, tileSize, radius, showTime = true, chevrons = 0, markDir = 1)
    }
}

/** The time under the tile. The speed mark hangs off its side (forward after it, back before it), so the time stays centred and never shifts. */
@Composable
private fun ScrubTime(timeLabel: String, chevrons: Int, markDir: Int) {
    val time = @Composable {
        Text(timeLabel, modifier = Modifier.testTag(SCRUB_TIME_TAG), style = TextStyle(color = Color.White, fontSize = 19.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold))
    }
    if (chevrons <= 0) { time(); return }
    val gapPx = with(androidx.compose.ui.platform.LocalDensity.current) { SPEED_MARK_GAP.roundToPx() }
    Layout(content = { time(); SpeedMark(chevrons, markDir) }) { measurables, c ->
        val t = measurables[0].measure(c.copy(minWidth = 0, minHeight = 0))
        val m = measurables[1].measure(Constraints())
        layout(t.width, t.height) {
            t.place(0, 0)
            m.place(if (markDir >= 0) t.width + gapPx else -m.width - gapPx, (t.height - m.height) / 2)
        }
    }
}

/** DEB-12097 (FR-6) — solid white chevrons pointing the way of travel; decorative, so hidden from a screen reader (the seek bar speaks the target). */
@Composable
internal fun SpeedMark(count: Int, dir: Int) {
    Row(Modifier.clearAndSetSemantics { semanticsTestTag = SPEED_MARK_TAG }) {
        for (i in 0 until count) key(i) { SpeedChevron(i, dir) }
    }
}

@Composable
private fun SpeedChevron(index: Int, dir: Int) {
    val reduced = LocalReducedMotion.current
    val a = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reduced) { if (reduced) a.snapTo(1f) else a.animateTo(1f, tween(SPEED_CHEVRON_FADE_MS)) }
    Canvas(Modifier.size(SPEED_CHEVRON_W, SPEED_CHEVRON_H).graphicsLayer { alpha = a.value }.clearAndSetSemantics { semanticsTestTag = SPEED_CHEVRON_TAG }) {
        val w = size.width; val h = size.height
        val path = Path().apply {
            if (dir >= 0) { moveTo(0f, 0f); lineTo(w, h / 2f); lineTo(0f, h) } else { moveTo(w, 0f); lineTo(0f, h / 2f); lineTo(w, h) }
            close()
        }
        drawPath(path, Color.White)
    }
}
