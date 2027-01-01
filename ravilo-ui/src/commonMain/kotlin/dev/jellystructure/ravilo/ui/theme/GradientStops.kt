package dev.jellystructure.ravilo.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * DEB-11932 (FR-1 of a-shade-is-proven-by-what-it-draws.md) — the one way a gradient's **computed** stops reach `colorStops`: sorted by position (stable, so
 * equal positions keep their order) and clamped to 0..1.
 *
 * Compose passes `colorStops` to Skia unchecked, and Skia pins each position to be no less than the one before. A list in descending order therefore lands every
 * stop at the end and pads the rest with the first colour: DEB-11753's shelf drew a flat 82 % black slab that way (DEB-11934). Built through here, a reversed or
 * shuffled list draws what it describes. A literal `arrayOf(0f to …, 1f to …)` written in order needs no helper; `scripts/check-gradient-stops.sh` keeps both true.
 */
fun orderedStops(stops: List<Pair<Float, Color>>): Array<Pair<Float, Color>> =
    stops.map { (at, color) -> at.coerceIn(0f, 1f) to color }.sortedBy { it.first }.toTypedArray()
