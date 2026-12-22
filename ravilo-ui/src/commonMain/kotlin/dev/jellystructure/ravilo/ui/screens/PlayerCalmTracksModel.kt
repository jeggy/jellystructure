package dev.jellystructure.ravilo.ui.screens

/**
 * DEB-10069 (DEB-9778 FR-5, FR-8) — what the calm player's side-by-side Audio & Subs decides, with no composition: which lists there are, where it
 * opens, and where each of the four direction keys lands. The panel is [PlayerScreenState]'s `pickerTab` / `pickerIdx` read as *list* and *row*:
 * the lists' order — Audio, Subtitles, Picture — is the shipped tabs' order, so a list's number is its tab's. The rows, their grouping and what
 * choosing one does are the shipped picker's (R180, R195, R197, FR-314-5) and are not here.
 */

internal const val CALM_LIST_AUDIO = 0
internal const val CALM_LIST_SUBTITLES = 1
internal const val CALM_LIST_PICTURE = 2

/** FR-5 rule 4 — the tick is seen for this long before the panel closes by itself. A starting value, kept in one place (FR-8). */
internal const val CALM_CHOSEN_HOLD_MS = 240L

/** FR-5 — a list longer than this scrolls, with a thumb that shows where you are. */
internal const val CALM_LIST_WINDOW_ROWS = 7

/** One list: how many rows it has (the Audio list counts its foot rows) and the row that is on — *Off* for subtitles that are off. */
internal class CalmListShape(val rows: Int, chosen: Int) {
    /** Every list always has a chosen row, even when the player has not said which (a track set that has not loaded). */
    val chosen: Int = chosen.coerceIn(0, (rows - 1).coerceAtLeast(0))
}

/** The panel's lists, left to right. Picture is the last, and is there only for a title with more than one version (FR-5). */
internal class CalmPanelShape(val lists: List<CalmListShape>) {
    val hasPicture: Boolean get() = lists.size > CALM_LIST_PICTURE
}

internal fun calmPanelShape(audio: CalmListShape, subtitles: CalmListShape, picture: CalmListShape?, pictureVersions: Int): CalmPanelShape =
    CalmPanelShape(listOfNotNull(audio, subtitles, picture.takeIf { pictureVersions > 1 }))

/** The list the focus is in and the row it is on. */
internal data class CalmPos(val list: Int, val row: Int)

internal enum class CalmKey { LEFT, RIGHT, UP, DOWN }

/** FR-5 rule 1 — the panel always opens in Subtitles, on the row that is on; never on the list used last. */
internal fun calmPanelOpen(shape: CalmPanelShape): CalmPos = CalmPos(CALM_LIST_SUBTITLES, shape.lists[CALM_LIST_SUBTITLES].chosen)

/**
 * FR-5 rule 3 — Left and Right change list and **land on that list's chosen row**, never on the row at the same height. At the first list Left and
 * at the last Right do nothing. Up and Down stay inside a list and stop at its ends. Nothing wraps.
 */
internal fun calmMove(pos: CalmPos, key: CalmKey, shape: CalmPanelShape): CalmPos = when (key) {
    CalmKey.LEFT -> if (pos.list > 0) CalmPos(pos.list - 1, shape.lists[pos.list - 1].chosen) else pos
    CalmKey.RIGHT -> if (pos.list < shape.lists.lastIndex) CalmPos(pos.list + 1, shape.lists[pos.list + 1].chosen) else pos
    CalmKey.UP -> if (pos.row > 0) pos.copy(row = pos.row - 1) else pos
    CalmKey.DOWN -> if (pos.row < shape.lists[pos.list].rows - 1) pos.copy(row = pos.row + 1) else pos
}

/** The row a choice was made on, ticked for [CALM_CHOSEN_HOLD_MS] before the panel closes; [version] is the version under a › row, else 0. */
internal data class CalmPicked(val list: Int, val row: Int, val version: Int)

/**
 * FR-5 — the window of a long list: the first row drawn, so that [row] is inside [CALM_LIST_WINDOW_ROWS] rows and the window moves only when the
 * row would leave it (a press never re-pins the list to the top).
 */
internal fun calmWindowStart(rows: Int, row: Int, start: Int): Int {
    val max = (rows - CALM_LIST_WINDOW_ROWS).coerceAtLeast(0)
    return when {
        row < start -> row
        row >= start + CALM_LIST_WINDOW_ROWS -> row - CALM_LIST_WINDOW_ROWS + 1
        else -> start
    }.coerceIn(0, max)
}

/** FR-5 — the thumb of a list past [CALM_LIST_WINDOW_ROWS] rows, as `(top, height)` fractions of the track; null for a list that fits. */
internal fun calmThumb(rows: Int, start: Int): Pair<Float, Float>? {
    if (rows <= CALM_LIST_WINDOW_ROWS) return null
    val h = CALM_LIST_WINDOW_ROWS.toFloat() / rows
    return (start.toFloat() / rows) to h
}
