package dev.jellystructure.ravilo.ui.focus

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import dev.jellystructure.ravilo.ui.theme.RaviloTheme

/** DEB-5838 (FR-3) — a pressed target draws at this scale... */
internal const val PRESSED_SCALE = 0.97f
/** ...under a `fg` overlay at this alpha, from pointer-down until release or cancel. */
internal const val PRESSED_OVERLAY_ALPHA = 0.08f

/**
 * DEB-5838 (FR-3) — the pressed look of a tile, button, nav item or list row: **0.97 scale and a `fg` overlay at 8 %**
 * from pointer-down until release or cancel, back in the release frame. A drag that becomes a scroll cancels it (the
 * gesture detectors report that as a cancel).
 *
 * Draw-only: [pressed] is read inside `graphicsLayer` and `drawWithContent`, never in composition, so a press recomposes
 * nothing and changes no layout size. The press is *reported* by the target's own tap detector ([dpadFocusable]'s
 * `onPress`, [tap]'s press interactions), so no extra pointer handler sits ahead of it.
 *
 * **Android TV: nothing.** A remote never sends a pointer; callers pass no state there, so Enter and D-pad centre draw no
 * press and focus motion gains no work. `check-theme-whites.sh`: the overlay is `fg`, not white.
 */
@Composable
internal fun Modifier.pressedLook(pressed: State<Boolean>): Modifier {
    val overlay = RaviloTheme.colors.fg.let { it.copy(alpha = it.alpha * PRESSED_OVERLAY_ALPHA) }
    return this
        .graphicsLayer {
            val s = if (pressed.value) PRESSED_SCALE else 1f
            scaleX = s; scaleY = s
        }
        .drawWithContent {
            drawContent()
            if (pressed.value) drawRect(overlay)
        }
}

/** [pressed] follows the press interactions of [source]: down is true; release and cancel are false. */
@Composable
internal fun rememberPressedBy(source: MutableInteractionSource): State<Boolean> {
    val pressed: MutableState<Boolean> = remember { mutableStateOf(false) }
    LaunchedEffect(source) {
        source.interactions.collect {
            when (it) {
                is PressInteraction.Press -> pressed.value = true
                is PressInteraction.Release, is PressInteraction.Cancel -> pressed.value = false
                else -> {}
            }
        }
    }
    return pressed
}
