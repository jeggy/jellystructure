package dev.jellystructure.ravilo.ui.components

import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.derivedStateOf
import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import dev.jellystructure.ravilo.ui.focus.GROW_CONTROL
import dev.jellystructure.ravilo.ui.focus.rememberFocusFace
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.theme.LocalCompact
import dev.jellystructure.ravilo.ui.theme.LocalRaviloSkin
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.shared.tv.Skin

private const val GENRE_CAP = 4

/**
 * R221 — every genre on a media detail, TMDB's own order, the first one marked primary. Same visual
 * pattern as [AudioFlagStrip] (dim caps label, then values) but each value is focusable and opens the
 * R187 browse page seeded to it (FR-RV-GEN1-4) — the same contract R190 gave a cast face.
 *
 * TV ([LocalCompact.current] == false): capped at [GENRE_CAP] visible plus a focusable `+N`, never
 * wrapping — `horizontalScroll` guards the same overflow the hero's actions row already needed
 * (long genre names in a 60%-width column). Phone: every genre renders, wraps freely via [FlowRow], no
 * cap and no `+N` (FR-RV-GEN1-3).
 *
 * No genres ⇒ this composable renders nothing at all — never a label with an empty row beside it
 * (FR-RV-GEN1-1), so callers can call it unconditionally.
 */
@Composable
fun GenreChipRow(
    genres: List<String>,
    onGenreSelect: ((List<String>) -> Unit)?,
    entryFocusRequester: FocusRequester? = null,
    onUp: (() -> Unit)? = null,
    onDown: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (genres.isEmpty()) return
    val compact = LocalCompact.current
    val label = str(if (genres.size == 1) "detail.genre" else "detail.genres")

    if (compact) {
        FlowRow(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GenreRowLabel(label)
            genres.forEachIndexed { i, g ->
                GenreChip(
                    text = g,
                    lead = i == 0,
                    onSelect = onGenreSelect?.let { { it(listOf(g)) } },
                )
            }
        }
        return
    }

    val shown = genres.take(GENRE_CAP)
    val rest = genres.drop(GENRE_CAP)
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GenreRowLabel(label)
        shown.forEachIndexed { i, g ->
            GenreChip(
                text = g,
                lead = i == 0,
                focusRequester = if (i == 0) entryFocusRequester else null,
                onUp = if (i == 0) onUp else null,
                onDown = onDown,
                onSelect = onGenreSelect?.let { { it(listOf(g)) } },
            )
        }
        if (rest.isNotEmpty()) {
            GenreChip(
                text = "+${rest.size}",
                lead = false,
                onDown = onDown,
                onSelect = onGenreSelect?.let { { it(genres) } },
            )
        }
    }
}

@Composable
private fun GenreRowLabel(text: String) {
    Text(
        text = text,
        color = RaviloTheme.colors.fg.copy(alpha = 0.55f),
        fontSize = 9.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        fontFamily = Sora,
        modifier = Modifier.padding(end = 2.dp),
    )
}

@Composable
internal fun GenreChip(
    text: String,
    lead: Boolean,
    focusRequester: FocusRequester? = null,
    onUp: (() -> Unit)? = null,
    onDown: (() -> Unit)? = null,
    onSelect: (() -> Unit)?,
    /** DEB-2204 (FR-3) — the test seam that counts this chip's recompositions. */
    modifier: Modifier = Modifier,
) {
    val colors = RaviloTheme.colors
    val skin = LocalRaviloSkin.current
    val sora = Sora
    var focused by rememberFocusVisual()
    val arrowWanted = focused && onSelect != null
    val arrowAlpha by animateFloatAsState(if (arrowWanted) 0.75f else 0f, label = "genreArrow")
    val shape = remember { RoundedCornerShape(50) }
    val wanted by rememberUpdatedState(arrowWanted)
    val arrowShown by remember { derivedStateOf { wanted || arrowAlpha > 0f } }

    // R221 — Noir's accent IS amber, so a tinted lead chip reads as a warning there (the same collision
    // R222's copy later reused the fix for): keep the weight/ink signal, drop the colour.
    val noir = skin == Skin.NOIR
    // DEB-2204 (FR-1) — the fill and the lead chip's 1 dp border ease to the focused fill on the ring's timing.
    val restingBg = when {
        lead && !noir -> colors.accent.copy(alpha = 0.22f)
        lead -> colors.surfaceVariant
        else -> RaviloTheme.colors.fg.copy(alpha = 0.06f)
    }
    val restingBorder = if (lead && !noir) colors.accent.copy(alpha = 0.45f) else Color.Transparent
    val ink = when {
        focused -> colors.onAccent
        lead -> colors.text
        else -> colors.textSecondary
    }
    val weight = if (lead) FontWeight.SemiBold else FontWeight.Medium

    // DEB-11328 (FR-3) — on the TV a chip that leads somewhere is FR-1's white face: `text` at 6 %, the lead chip `accent` at 22 % with its 1 dp edge, which is
    // gone in focus so there is never more than one edge; the label eases to `faceInk` with the face, and so does the ›, which fades in on focus.
    val tv = LocalLayoutFamily.current == LayoutFamily.TV
    val face = rememberFocusFace(tv && focused, shape, restingBg, colors.focusRing, GROW_CONTROL)
    val restInk = if (lead) colors.text else colors.textSecondary

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .then(if (tv) face.modifier else Modifier)
            .dpadFocusable(
                focusRequester = focusRequester,
                onFocused = { focused = true },
                onBlurred = { focused = false },
                onUp = onUp,
                onDown = onDown,
                onSelect = onSelect,
            )
            .then(
                if (tv) Modifier.drawBehind {
                    // The lead chip's edge, drawn inside the face and faded out as the face turns white.
                    val a = restingBorder.alpha * (1f - face.fraction())
                    if (a > 0f) {
                        val w = 1.dp.toPx()
                        drawRoundRect(restingBorder.copy(alpha = a), Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(size.height / 2), Stroke(w))
                    }
                } else Modifier
                    .clip(shape)
                    .focusRing(focused, shape, colors.accent, 1.dp, resting = restingBorder, fillFocused = colors.accent, fillResting = restingBg),
            )
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        Row(if (tv) face.inkedBy(restInk, colors.faceInk) else Modifier, verticalAlignment = Alignment.CenterVertically) {
            Text(text = text, color = if (tv) restInk else ink, fontSize = 14.sp, fontWeight = weight, fontFamily = sora)
            // DEB-2204 (FR-3) — the arrow's fade is read in the draw phase; only whether it is there at all is read here, so the chip
            // recomposes when the fade starts and when it ends, not on the frames between.
            if (arrowShown) {
                Spacer(Modifier.width(6.dp))
                Text(text = "›", color = if (tv) restInk else ink, fontSize = 13.sp, fontFamily = sora, modifier = Modifier.graphicsLayer { alpha = arrowAlpha })
            }
        }
    }
}
