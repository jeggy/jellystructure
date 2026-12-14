package dev.jellystructure.ravilo.ui.music

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.isDesktopLayout
import kotlin.math.roundToInt

/*
 * DEB-8600 (DEB-8577 FR-1, last bullet) — the phone's ▾ menu stays above the bottom bar and inside the window. A Material
 * `DropdownMenu` only knows the window, and the phone's bottom bar and the mini player are drawn *in* that window, so a menu that
 * fits "below the control" could still run under them and leave its last row, and that row's ⋯, out of reach. On the phone the
 * menu is a popup that is placed against the page's own bounds (the box the bars already pad), and the desktop keeps its
 * `DropdownMenu`, which has room below the control.
 */

/** The page's own bounds in window pixels: what a phone's ▾ menu must stay inside. Null outside a page that supplies it, which means the whole window. */
internal val LocalMenuBounds = compositionLocalOf<State<IntRect?>?> { null }

/** Where a menu of [height] goes against a control at [anchorTop]..[anchorBottom] inside [ceiling]..[floor]: the top it takes. */
internal fun playMenuTop(anchorTop: Int, anchorBottom: Int, ceiling: Int, floor: Int, height: Int, gap: Int): Int {
    val room = playMenuRoom(anchorTop, anchorBottom, ceiling, floor, gap)
    val below = anchorBottom + gap
    val over = anchorTop - gap
    return when {
        height <= room.first -> below            // below it, when it fits there
        height <= room.second -> over - height   // else above it, when it fits there
        room.first >= room.second -> below       // else on the roomier side, and it scrolls
        else -> over - room.second
    }
}

/** The room below and above the control (in that order), pixels; the roomier of the two is the tallest a menu can be before it scrolls. */
internal fun playMenuRoom(anchorTop: Int, anchorBottom: Int, ceiling: Int, floor: Int, gap: Int): Pair<Int, Int> =
    (floor - (anchorBottom + gap)).coerceAtLeast(0) to (anchorTop - gap - ceiling).coerceAtLeast(0)

private class PlayMenuPosition(private val bounds: () -> IntRect?, private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val b = bounds() ?: IntRect(0, 0, windowSize.width, windowSize.height)
        val floor = b.bottom.coerceAtMost(windowSize.height)
        val ceiling = b.top.coerceAtLeast(0)
        val right = b.right.coerceAtMost(windowSize.width)
        val x = anchorBounds.left.coerceIn(b.left.coerceAtLeast(0), (right - popupContentSize.width).coerceAtLeast(b.left.coerceAtLeast(0)))
        return IntOffset(x, playMenuTop(anchorBounds.top, anchorBounds.bottom, ceiling, floor, popupContentSize.height, gap))
    }
}

/**
 * A split button's ▾ menu. On the desktop it hangs under the control (a `DropdownMenu` of [width]). On the phone it opens below the
 * control when it fits above the bottom bar, above the control when it fits only there, and scrolls when it fits neither way.
 * Call it inside the box that holds the control: that box is the anchor.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun BoxScope.PlayMenu(open: Boolean, onDismiss: () -> Unit, width: Dp, content: @Composable ColumnScope.() -> Unit) {
    val colors = RaviloTheme.colors
    if (isDesktopLayout) {
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = onDismiss, containerColor = colors.surface, modifier = Modifier.width(width), content = content)
        return
    }
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val bounds = LocalMenuBounds.current
    val anchor = remember { mutableStateOf<IntRect?>(null) }
    Box(Modifier.matchParentSize().onGloballyPositioned { c -> c.boundsInWindow().let { anchor.value = IntRect(it.left.roundToInt(), it.top.roundToInt(), it.right.roundToInt(), it.bottom.roundToInt()) } })
    if (!open) return
    val gap = with(density) { 6.dp.roundToPx() }
    val position = remember(bounds, gap) { PlayMenuPosition({ bounds?.value }, gap) }
    // The tallest the menu may be: the roomier side of the control inside the page. Beyond it the rows scroll.
    val a = anchor.value
    val b = bounds?.value ?: IntRect(0, 0, window.width, window.height)
    val tallest = if (a == null) Dp.Unspecified else with(density) {
        val (below, above) = playMenuRoom(a.top, a.bottom, b.top.coerceAtLeast(0), b.bottom.coerceAtMost(window.height), gap)
        maxOf(below, above).toDp()
    }
    val shape = RoundedCornerShape(12.dp)
    Popup(popupPositionProvider = position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true, usePlatformDefaultWidth = false)) {
        Column(
            Modifier.width(width).then(if (tallest == Dp.Unspecified) Modifier else Modifier.heightIn(max = tallest))
                .shadow(8.dp, shape).clip(shape).background(colors.surface).border(1.dp, colors.fg.copy(alpha = 0.10f), shape)
                .verticalScroll(rememberScrollState()).padding(vertical = 8.dp).testTag("play-menu"),
            content = content,
        )
    }
}

/** A page's root box, which tells the menus under it where the page ends: above the bottom bar and the mini player, which pad it (R267 FR-R267-7). */
@Composable
internal fun MenuBoundsBox(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    val bounds = remember { mutableStateOf<IntRect?>(null) }
    CompositionLocalProvider(LocalMenuBounds provides bounds) {
        Box(
            modifier.onGloballyPositioned { c -> c.boundsInWindow().let { bounds.value = IntRect(it.left.roundToInt(), it.top.roundToInt(), it.right.roundToInt(), it.bottom.roundToInt()) } },
            content = content,
        )
    }
}
