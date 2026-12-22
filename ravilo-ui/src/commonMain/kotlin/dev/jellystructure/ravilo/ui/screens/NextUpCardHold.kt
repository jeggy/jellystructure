package dev.jellystructure.ravilo.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import dev.jellystructure.ravilo.ui.theme.RaviloColors
import dev.jellystructure.ravilo.ui.theme.RaviloMotion

/**
 * DEB-10046 (R182 FR-RV-SKIP1-2) — what the next-up card says. [NextUpCardSlot] keeps the last one it was shown with while the
 * card slides out, because the player's own inputs have moved on by then: advancing swaps the item, so "the next episode" the
 * inputs name is the one after the episode that is starting, and its countdown starts again.
 */
internal data class NextUpFace(
    val mode: CreditsCardMode,
    val itemKicker: String?,
    val isSeries: Boolean,
    val nextEpLabel: String?,
    val nextEpTitle: String?,
    val nextEpStillUrls: List<String?>,
    val countdown: Int,
    val totalSecs: Int,
)

/** R90: slide-up from below + fade matches the CSS translateY(112%)→0 spec. The card draws [face] while it is shown and the last face it
 *  was shown with while it leaves. */
@Composable
internal fun NextUpCardSlot(
    visible: Boolean,
    face: NextUpFace,
    modifier: Modifier,
    colors: RaviloColors,
    nuFocus: NuFocus,
    handsetFull: Boolean,
    onPrimaryTap: (() -> Unit)? = null,
    onStayTap: (() -> Unit)? = null,
) {
    // Not state: the slot recomposes when [visible] changes, and a face written while shown is what a recomposition on leaving reads.
    val held = remember { arrayOfNulls<NextUpFace>(1) }
    if (visible || held[0] == null) held[0] = face
    val shown = held[0] ?: face
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically { it } + fadeIn(tween(RaviloMotion.NEXT_UP_SLIDE_MS)),
        exit  = slideOutVertically { it } + fadeOut(tween(RaviloMotion.NEXT_UP_SLIDE_MS)),
        modifier = modifier,
    ) {
        NextUpCard(
            colors          = colors,
            mode            = shown.mode,
            itemKicker      = shown.itemKicker,
            isSeries        = shown.isSeries,
            nextEpLabel     = shown.nextEpLabel,
            nextEpTitle     = shown.nextEpTitle,
            nextEpStillUrls = shown.nextEpStillUrls,
            countdown       = shown.countdown,
            totalSecs       = shown.totalSecs,
            nuFocus         = nuFocus,
            handsetFull     = handsetFull,
            onPrimaryTap    = onPrimaryTap,
            onStayTap       = onStayTap,
        )
    }
}
