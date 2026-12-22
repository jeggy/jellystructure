package dev.jellystructure.ravilo.ui.focus

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer

/**
 * DEB-9895 (FR-1, FR-2) — a row's focus memory, with a first entry that is the row's first tile.
 *
 * `focusRestorer()` alone gives back the tile that was left, and on a row that has never held focus it does nothing:
 * Compose's 2D search then takes the tile nearest the control the viewer came from. Between a row of faces and a row
 * of posters that is the second or the fourth tile, never the first.
 *
 * This keeps the restorer (its save, its pin, its restore) and adds one thing to its enter rule: on **Up or Down**,
 * when there is nothing to restore, focus goes to the row itself, which is its first tile on screen. A
 * `requestFocus()` aimed at one tile (a Back return, a row's own Left and Right) arrives as `FocusDirection.Enter`
 * and is left alone; `focusRestorer(fallback = firstTile)` would send that to the first tile as well, because Compose
 * 1.9 runs a restorer's enter rule on a request aimed at a child (R350, FR-1).
 *
 * [row] must be this row's own requester. [fromFirstTile] is read on each first entry; a row that keeps the column
 * against its neighbours answers `false` when the viewer comes from one of them (see [RowBand]).
 *
 * DEB-9984 (DEB-9895 FR-4) — [leftTile] is the tile this row was left on before the page was built again (a person or
 * a title opened from it, and Back). The new page's restorer has nothing saved, so that tile is asked first; when it
 * is not there to take the focus, the entry is a first entry.
 */
fun Modifier.focusRestorerFromFirstTile(
    row: FocusRequester,
    leftTile: () -> FocusRequester? = { null },
    fromFirstTile: () -> Boolean = { true },
): Modifier =
    this
        .focusRequester(row)
        // Outside the restorer, so this runs after it and sees its enter rule.
        .focusProperties {
            val restore = onEnter
            onEnter = {
                val upOrDown = requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down
                restore()
                // The restorer does not say whether it restored; asking again is a no-op on the tile it just focused.
                val left = if (upOrDown) leftTile() else null
                if (upOrDown && (left != null || fromFirstTile()) && !row.restoreFocusedChild()) {
                    if (left?.tryRequestFocus() != true && fromFirstTile()) row.requestFocus()
                }
            }
        }
        .focusRestorer()

/**
 * DEB-9895 (FR-3) — the rows of one page that sit under each other and hold tiles of one shape (Coming Soon's days,
 * the Request tab's rows). Between two of them Up and Down keep the column, as on Home; from anything else on the
 * page a row is entered at its first tile. A row tells the band when it holds focus, and asks it on a first entry.
 */
class RowBand {
    private val focusedRows = mutableSetOf<Any>()

    fun rowFocus(row: Any, hasFocus: Boolean) { if (hasFocus) focusedRows += row else focusedRows -= row }

    /** One of the band's rows holds focus: the viewer is moving from row to row. */
    val holdsFocus: Boolean get() = focusedRows.isNotEmpty()
}

/** The band a `StaticContentRow` belongs to; none (Home, a channel's page) keeps the plain restorer. */
val LocalRowBand = compositionLocalOf<RowBand?> { null }
