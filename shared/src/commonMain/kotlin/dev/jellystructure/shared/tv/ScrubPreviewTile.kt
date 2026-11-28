package dev.jellystructure.shared.tv

/** Where a scrub-preview tile sits: which sheet, and the pixel rectangle inside that sheet. */
data class ScrubPreviewTile(
    val sheet: Int,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
)

/**
 * Which tile a position lands on (FR-5). Pixel offsets, never percentages: the last sheet may be
 * shorter. An interval, count, grid or tile size of 0 (or less) gives no tile.
 */
fun scrubPreviewTile(
    positionMs: Long,
    intervalMs: Long,
    count: Int,
    columns: Int,
    rows: Int,
    tileWidth: Int,
    tileHeight: Int,
): ScrubPreviewTile? {
    if (intervalMs <= 0L || count <= 0 || columns <= 0 || rows <= 0 || tileWidth <= 0 || tileHeight <= 0) return null
    val n = minOf(maxOf(positionMs, 0L) / intervalMs, (count - 1).toLong()).toInt()
    val perSheet = columns * rows
    val k = n % perSheet
    return ScrubPreviewTile(n / perSheet, (k % columns) * tileWidth, (k / columns) * tileHeight, tileWidth, tileHeight)
}
