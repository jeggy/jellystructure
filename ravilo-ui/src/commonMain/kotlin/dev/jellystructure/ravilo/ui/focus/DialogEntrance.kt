package dev.jellystructure.ravilo.ui.focus

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion

/**
 * DEB-11330 (FR-4, one-focus-look-on-the-tv-white-face-no-ring.md) — a TV dialog opens over [DIALOG_OPEN_MS]: the scrim and the card fade in and the card rises
 * [DIALOG_RISE]. Under [LocalReducedMotion] it is a cut. Off the TV nothing changes. The fraction is read in the layer block only, so it never recomposes.
 *
 * Put [dialogOpens] on the dialog's outermost box (scrim and card fade together) and, with `rise = true`, on the card to lift it.
 */
@Composable
fun Modifier.dialogOpens(rise: Boolean = false): Modifier {
    val tv = LocalLayoutFamily.current == LayoutFamily.TV
    if (!tv) return this
    val reduced = LocalReducedMotion.current
    val open = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reduced) {
        if (reduced) open.snapTo(1f) else open.animateTo(1f, tween(DIALOG_OPEN_MS, easing = dev.jellystructure.ravilo.ui.theme.RaviloMotion.EASE))
    }
    return this.graphicsLayer {
        val f = open.value
        if (rise) translationY = DIALOG_RISE.toPx() * (1f - f) else alpha = f
    }
}

const val DIALOG_OPEN_MS = 200
val DIALOG_RISE: Dp = 12.dp
