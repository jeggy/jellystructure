package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.theme.RaviloTheme

/** The two sizes of the one busy mark: beside other content, or alone. */
enum class WaitSize(val dp: Dp, val stroke: Dp) {
    Inline(14.dp, 2.dp),
    Alone(36.dp, 3.dp),
}

/**
 * One busy mark for a wait that has no page shape (DEB-5837, FR-4). Two sizes; the colour is `textSecondary` on a page,
 * and the glyph's own tint on the play/pause circle, where `textSecondary` is under 2 : 1 (DEB-9340, FR-4).
 */
@Composable
fun WaitIndicator(size: WaitSize = WaitSize.Inline, modifier: Modifier = Modifier, color: Color = RaviloTheme.colors.textSecondary) {
    CircularProgressIndicator(
        modifier = modifier.size(size.dp),
        color = color,
        strokeWidth = size.stroke,
    )
}
