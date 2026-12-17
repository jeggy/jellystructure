package dev.jellystructure.ravilo.ui.screens

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** DEB-8840 (FR-2) — how long the settle to whole or hidden takes. */
internal const val QUICK_RETURN_SETTLE_MS = 120

/**
 * DEB-8840 (FR-2) — one scroll step of the pinned field: [dy] is the finger's travel (positive = a scroll up, which reveals;
 * negative = a scroll down, which hides). [offset] lies in `[-range, 0]`: 0 = whole, `-range` = off the top.
 */
internal fun quickReturnStep(offset: Float, dy: Float, range: Float): Float = (offset + dy).coerceIn(-range, 0f)

/** DEB-8840 (FR-2) — where a partly shown field settles when the finger lifts: whole or hidden, whichever is nearer. */
internal fun quickReturnSettleTarget(offset: Float, range: Float): Float = if (offset < -range / 2f) -range else 0f

/**
 * DEB-8840 (FR-2, FR-3) — the phone Search field's quick return: the enter-always cousin of [ProfileCollapse]. Any scroll up in the
 * results reveals the field by as much as the finger moved, any scroll down hides it the same way, and it settles to whole or
 * hidden when the scroll ends. Nothing is consumed, so the results scroll exactly as they would without it. Written in the
 * scroll's pre-pass and read only in a layout lambda, so a scroll adds no recomposition.
 */
internal class SearchQuickReturn(private val scope: CoroutineScope) {
    /** 0 = whole; down to `-range` = off the top. */
    var offset by mutableFloatStateOf(0f)
        private set
    /** The field's height in px; the distance a scroll has to travel to hide it or show it. */
    var range = 0f
    /** FR-3 — set while the field holds focus: it stays whole. */
    var frozen = false
    /** `LocalReducedMotion` — the settle is one frame. */
    var reduced = false
    private var settling: Job? = null

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (available.y == 0f) return Offset.Zero
            settling?.cancel()
            offset = if (frozen) 0f else quickReturnStep(offset, available.y, range)
            return Offset.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            settle()
            return Velocity.Zero
        }
    }

    /** Whole, at once: a new answer, Clear, a re-tap on Search, Back-to-top (FR-4). */
    fun reset() { settling?.cancel(); offset = 0f }

    /** The field took focus (FR-3): it comes back whole. */
    fun show() = settleTo(0f)

    private fun settle() {
        if (offset <= -range || offset >= 0f) return
        settleTo(if (frozen) 0f else quickReturnSettleTarget(offset, range))
    }

    private fun settleTo(target: Float) {
        settling?.cancel()
        if (offset == target) return
        if (reduced) { offset = target; return }
        settling = scope.launch { animate(offset, target, animationSpec = tween(QUICK_RETURN_SETTLE_MS)) { v, _ -> offset = v } }
    }
}

/** DEB-8840 (FR-1) — a block laid out [bleedPx] wider than its cell on both sides, so rows that run to the screen's edge can sit
 *  inside a grid whose own content padding keeps the tiles off it. */
internal fun Modifier.searchFullBleed(bleedPx: Int): Modifier = layout { m, c ->
    val w = c.maxWidth + 2 * bleedPx
    val p = m.measure(Constraints(minWidth = w, maxWidth = w, minHeight = 0, maxHeight = c.maxHeight))
    layout(c.maxWidth, p.height) { p.place(-bleedPx, 0) }
}
