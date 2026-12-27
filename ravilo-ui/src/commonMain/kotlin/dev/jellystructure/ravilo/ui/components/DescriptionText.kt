package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.isTvPlatform
import dev.jellystructure.ravilo.ui.theme.RaviloTheme

/**
 * DEB-11070 (FR-1, FR-4) — a description, with the web links in it live on every build that is not a TV. It takes what
 * `Text` takes at every site in FR-3 and draws exactly that, so a site keeps its style, its line limit, its ellipsis
 * and its layout callback. Where [isTvPlatform] is true it is `Text`: no link style, no tap handler, no semantics.
 * The test is the platform and never `LocalLayoutFamily`: Ravilo Web in a wide window draws the TV layout and gets links.
 */
@Composable
fun DescriptionText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
    fontFamily: FontFamily? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    onTextLayout: (TextLayoutResult) -> Unit = {},
) = DescriptionTextCore(
    text, !isTvPlatform, modifier, color, fontSize, lineHeight, fontFamily, maxLines, overflow, onTextLayout,
)

/** [linksLive] is `!isTvPlatform`; it is a parameter only so the desktop test can draw the TV's side of FR-4. */
@Composable
internal fun DescriptionTextCore(
    text: String,
    linksLive: Boolean,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
    fontFamily: FontFamily? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    onTextLayout: (TextLayoutResult) -> Unit = {},
) {
    val links = if (linksLive) remember(text) { descriptionLinks(text) } else emptyList()
    if (links.isEmpty()) {
        Text(
            text, modifier, color = color, fontSize = fontSize, lineHeight = lineHeight, fontFamily = fontFamily,
            maxLines = maxLines, overflow = overflow, onTextLayout = onTextLayout,
        )
        return
    }

    val linkInk = RaviloTheme.colors.text   // FR-5 — the body around it is usually textSecondary
    val drawn = remember(text, links, linkInk) {
        AnnotatedString.Builder(text).apply {
            val linkStyle = SpanStyle(color = linkInk, fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline)
            links.forEach { addStyle(linkStyle, it.start, it.end) }
        }.toAnnotatedString()
    }
    val uri = LocalUriHandler.current
    val open: (String) -> Unit = { url -> runCatching { uri.openUri(url) } }   // FR-6 — a failed open does nothing visible
    val labels = links.map { str("desc.link_open", mapOf("host" to descriptionLinkHost(it.url))) }
    val slop = LocalViewConfiguration.current.touchSlop

    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var overLink by remember { mutableStateOf(false) }
    fun linkAt(position: Offset): DescriptionLink? = layout?.let { descriptionLinkAt(it, links, position) }

    Text(
        drawn,
        modifier = modifier
            // FR-8 — the hand over the link's characters only. Absent otherwise, so a parent's cursor is still today's.
            .then(if (overLink) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .pointerInput(links) {
                // FR-8 — hover is tracked without consuming anything.
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val inside = when (event.type) {
                            PointerEventType.Exit -> false
                            PointerEventType.Move, PointerEventType.Enter -> event.changes.firstOrNull()
                                ?.let { it.type == PointerType.Mouse && linkAt(it.position) != null } ?: false
                            else -> overLink
                        }
                        if (inside != overLink) overLink = inside
                    }
                }
            }
            // FR-6, FR-7 — a pointer tap detector, never `clickable`: it takes no focus and no ripple. It starts on the
            // press only when it lands on a link's characters, and leaves every other press (and its drags) alone.
            .pointerInput(links, slop) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val primary = down.type != PointerType.Mouse || currentEvent.buttons.isPrimaryPressed
                    val link = if (primary) linkAt(down.position) else null
                    if (link != null) {
                        val up = waitForUpOrCancellation()
                        if (up != null && (up.position - down.position).getDistance() <= slop) {
                            up.consume()
                            open(link.url)
                        }
                    }
                }
            }
            .semantics {
                // FR-9 — one custom action per link, accessibility only: nothing here is a focus target.
                customActions = links.mapIndexed { i, l -> CustomAccessibilityAction(labels[i]) { open(l.url); true } }
            },
        color = color, fontSize = fontSize, lineHeight = lineHeight, fontFamily = fontFamily,
        maxLines = maxLines,
        overflow = overflow,
        onTextLayout = { layout = it; onTextLayout(it) },
    )
}

/**
 * DEB-11070 (FR-6, FR-8) — the link whose characters sit under [position], or null. A point past the end of a line, in
 * the gap beside a short last line, or on text the ellipsis has cut away is not on a link.
 */
internal fun descriptionLinkAt(layout: TextLayoutResult, links: List<DescriptionLink>, position: Offset): DescriptionLink? {
    if (layout.layoutInput.text.isEmpty() || layout.lineCount == 0) return null
    val visibleEnd = layout.getLineEnd(layout.lineCount - 1, visibleEnd = true)
    val nearest = layout.getOffsetForPosition(position)
    for (offset in intArrayOf(nearest - 1, nearest)) {
        if (offset < 0 || offset >= visibleEnd) continue
        val link = links.firstOrNull { offset >= it.start && offset < it.end } ?: continue
        if (layout.getBoundingBox(offset).contains(position)) return link
    }
    return null
}
