package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.isTvPlatform
import dev.jellystructure.ravilo.ui.screens.HandsetSheet
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.shared.tv.CardPlayState

/**
 * DEB-5840 (FR-6) — the one item the detail page's `⋯` offers today, by where the title stands in the viewer's Continue Watching:
 * [REMOVE] while it is in the row, [RESTORE] once the viewer took it out. Each later secondary action on the page joins this menu.
 */
enum class ContinueMoreItem(val labelKey: String, val toastKey: String, val hide: Boolean) {
    REMOVE("action.continue_remove", "toast.continue_removed", hide = true),
    RESTORE("action.continue_restore", "toast.continue_restored", hide = false),
}

/** The item for [playstate], or null when the title is in neither state — then the page shows no `⋯` at all (and never against an old backend). */
fun continueMoreItem(playstate: CardPlayState?): ContinueMoreItem? = when {
    playstate == null -> null
    playstate.continueHidden -> ContinueMoreItem.RESTORE
    playstate.inContinue -> ContinueMoreItem.REMOVE
    else -> null
}

/**
 * DEB-5840 (FR-6) — where the pointer menu and the TV panel sit: left edges together, inside the window, [above] the anchor on a TV
 * (so the panel never covers the action row, the `⋯` or the title above it by growing downward) and below it on desktop and Ravilo Web,
 * flipping to the other side when the wanted one does not fit in the window (DEB-7595).
 * Pure, so a test can hold "never covers the row" to the pixel.
 */
fun anchoredMenuOffset(anchor: IntRect, window: IntSize, content: IntSize, above: Boolean, gap: Int): IntOffset {
    val x = anchor.left.coerceIn(0, (window.width - content.width).coerceAtLeast(0))
    val below = anchor.bottom + gap
    val over = anchor.top - content.height - gap
    // Wanted side first; when it does not fit and the other does, the other — a clamp alone would slide the menu back over the anchor.
    val y = when {
        above -> if (over >= 0 || below + content.height > window.height) over else below
        else -> if (below + content.height <= window.height || over < 0) below else over
    }
    return IntOffset(x, y.coerceIn(0, (window.height - content.height).coerceAtLeast(0)))
}

private class AnchoredMenuPosition(private val above: Boolean, private val gapPx: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset =
        anchoredMenuOffset(anchorBounds, windowSize, popupContentSize, above, gapPx)
}

/**
 * DEB-5840 (FR-6) — the `⋯` as the last control of a detail page's action row, and the surface it opens: a bottom sheet on the phone,
 * a panel above the row on a TV (focus moves in; Back or a press outside closes it and focus returns to the `⋯`), a pointer menu under
 * it on desktop and Ravilo Web. Draws nothing when [item] is null. [onSelect] runs after the surface has closed.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun DetailMoreControl(item: ContinueMoreItem?, onSelect: (ContinueMoreItem) -> Unit, modifier: Modifier = Modifier, testTagPrefix: String = "detail-more") {
    if (item == null) return
    var open by remember { mutableStateOf(false) }
    val moreFR = remember { FocusRequester() }
    val firstItemFR = remember { FocusRequester() }
    val handset = LocalHandset.current
    val label = str("action.more")
    fun choose() { open = false; onSelect(item) }
    // Focus goes back to the control after the surface closes (not on first composition: only after it was open).
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(open) { if (wasOpen && !open) runCatching { moreFR.requestFocus() }; wasOpen = open }

    Box(modifier) {
        if (handset) {
            val colors = RaviloTheme.colors
            Box(
                Modifier.size(44.dp).focusRequester(moreFR).clip(RoundedCornerShape(12.dp)).background(colors.fg.copy(alpha = 0.13f))
                    .clickable { open = true }.semantics { contentDescription = label }.testTag(testTagPrefix),
                contentAlignment = Alignment.Center,
            ) { Text("⋯", color = colors.text, fontSize = 22.sp, fontFamily = Sora) }
            // DEB-6606 — HandsetSheet always composes a fillMaxSize layer, even closed; in this Box it made the action row, and so the
            // hero's text column, as tall as the hero (the title block stacked at the top). A popup takes no room in the row.
            if (open) Popup(onDismissRequest = { open = false }, properties = PopupProperties(focusable = true, dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
                HandsetSheet(visible = true, onDismiss = { open = false }) {
                    MoreItemRow(str(item.labelKey), Modifier.testTag("$testTagPrefix-item"), onClick = ::choose)
                }
            }
        } else {
            RaviloButton(
                label = "⋯",
                focusRequester = moreFR,
                style = ButtonStyle.GHOST,
                modifier = Modifier.widthIn(min = 44.dp).semantics { contentDescription = label }.testTag(testTagPrefix),
                onSelect = { open = true },
            )
            if (open) {
                val gapPx = with(androidx.compose.ui.platform.LocalDensity.current) { 8.dp.roundToPx() }
                val colors = RaviloTheme.colors
                Popup(
                    popupPositionProvider = remember(gapPx) { AnchoredMenuPosition(above = isTvPlatform, gapPx = gapPx) },
                    onDismissRequest = { open = false },
                    properties = PopupProperties(focusable = true),
                ) {
                    // The menu declares its own surface and ink: it must not inherit the hero's white-on-artwork ink (round report, defect e).
                    val shape = RoundedCornerShape(12.dp)
                    Column(
                        // DEB-7595 — a menu is as wide as its item: the item's fillMaxWidth() otherwise takes the popup's whole window width.
                        Modifier.width(IntrinsicSize.Max).widthIn(min = 260.dp).shadow(16.dp, shape).clip(shape).background(colors.surface)
                            .border(1.dp, colors.fg.copy(alpha = 0.10f), shape).padding(6.dp).testTag("$testTagPrefix-menu"),
                    ) {
                        LaunchedEffect(Unit) { runCatching { firstItemFR.requestFocus() } }
                        if (isTvPlatform) RaviloButton(
                            label = str(item.labelKey), focusRequester = firstItemFR, style = ButtonStyle.GHOST,
                            modifier = Modifier.fillMaxWidth().testTag("$testTagPrefix-item"), onSelect = ::choose,
                        ) else MoreItemRow(str(item.labelKey), Modifier.focusRequester(firstItemFR).testTag("$testTagPrefix-item"), onClick = ::choose)
                    }
                }
            }
        }
    }
}

@Composable
private fun MoreItemRow(text: String, modifier: Modifier, onClick: () -> Unit) {
    val colors = RaviloTheme.colors
    Box(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) { Text(text, color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora) }
}
