package dev.jellystructure.ravilo.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.PlayerFullscreen
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk

/**
 * DEB-10072 (DEB-9778 FR-9; frame phone-05) — ⋯ on the phone held sideways: a sheet down the right edge that holds what the row has no place for —
 * *Episodes*, *Next*, *Lock*, *Picture in picture*, *Full screen* and *Rotate* ([calmMoreItems], DEB-11096 FR-20). Stateless: [PlayerScreenState.calmMore] does what a row says. It rises 12 dp
 * and fades in like the Audio & Subs sheet, and leaves by fading out; a tap on the picture outside it closes it.
 */
@Composable
internal fun BoxScope.CalmMoreMenuLayer(open: Boolean, items: List<CalmMoreItem>, onPick: (CalmMoreItem) -> Unit, onDismiss: () -> Unit) {
    val reduced = LocalReducedMotion.current
    val risePx = with(LocalDensity.current) { RaviloMotion.CALM_RISE_DP.dp.roundToPx() }
    AnimatedVisibility(open, enter = fadeIn(tween(RaviloMotion.CALM_PANEL_IN_MS)), exit = fadeOut(tween(RaviloMotion.CALM_PANEL_OUT_MS))) {
        Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss))
    }
    AnimatedVisibility(
        visible = open,
        enter = if (reduced) EnterTransition.None else fadeIn(tween(RaviloMotion.CALM_PANEL_IN_MS, easing = RaviloMotion.EASE)) +
            slideInVertically(tween(RaviloMotion.CALM_PANEL_IN_MS, easing = RaviloMotion.EASE)) { risePx },
        exit = if (reduced) ExitTransition.None else fadeOut(tween(RaviloMotion.CALM_PANEL_OUT_MS, easing = RaviloMotion.EASE)),
        modifier = Modifier.align(Alignment.CenterEnd),
    ) {
        Column(
            Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(10.dp)
                .width(380.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(CalmMorePlate)
                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                .padding(12.dp)
                .testTag(CALM_MORE_MENU_TAG),
        ) {
            Text(str("player.more"), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
            for (item in items) CalmMoreRow(item) { onPick(item) }
        }
    }
}

/** One row of ⋯: its glyph and its word, a target of at least 48 dp and text of at least 13 sp (FR-9). */
@Composable
private fun CalmMoreRow(item: CalmMoreItem, onClick: () -> Unit) {
    val label = when (item) {
        CalmMoreItem.TRACKS -> str("player.audio_subs")
        CalmMoreItem.EPISODES -> str("detail.episodes")
        CalmMoreItem.NEXT -> str("player.next")
        CalmMoreItem.LOCK -> str("pl.lock")
        CalmMoreItem.PIP -> str("player.pip")
        CalmMoreItem.FULLSCREEN -> str(if (PlayerFullscreen.active) "desk.exit_fullscreen" else "desk.fullscreen")   // DEB-11096 (FR-20) — the shipped words
        CalmMoreItem.ROTATE -> str("pl.rotate")
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp).testTag(calmMoreTag(item)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(20.dp)) {
            when (item) {
                CalmMoreItem.TRACKS -> drawCaptionsGlyph(Color.White)
                CalmMoreItem.EPISODES -> drawEpisodesGlyph(Color.White)
                CalmMoreItem.NEXT -> drawNextGlyph(Color.White)
                CalmMoreItem.LOCK -> drawLockGlyph(Color.White)
                CalmMoreItem.PIP -> drawPipGlyph(Color.White)
                CalmMoreItem.FULLSCREEN -> drawFullscreenGlyph(Color.White, PlayerFullscreen.active)
                CalmMoreItem.ROTATE -> drawRotateGlyph(Color.White)
            }
        }
        Spacer(Modifier.width(14.dp))
        Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = SpaceGrotesk, maxLines = 1)
    }
}

private val CalmMorePlate = Color(0xF50E111B)
internal const val CALM_MORE_MENU_TAG = "player-calm-more-menu"
internal fun calmMoreTag(item: CalmMoreItem) = "player-calm-more-${item.name.lowercase()}"

/** DEB-11096 (FR-20) — the shipped handset button's glyph: a screen outline, drawn upright or on its side as the phone would turn. */
private fun DrawScope.drawRotateGlyph(c: Color) {
    val r = Size(size.width * 0.9f, size.height * 0.6f)
    drawRoundRect(c, Offset((size.width - r.width) / 2, (size.height - r.height) / 2), r, CornerRadius(3.dp.toPx()), style = Stroke(1.5.dp.toPx()))
}

private fun DrawScope.drawLockGlyph(c: Color) {
    val w = 1.5.dp.toPx()
    drawRoundRect(c, Offset(size.width * 0.14f, size.height * 0.46f), Size(size.width * 0.72f, size.height * 0.46f), CornerRadius(3.dp.toPx()), style = Stroke(w))
    drawPath(Path().apply {
        moveTo(size.width * 0.3f, size.height * 0.46f); lineTo(size.width * 0.3f, size.height * 0.3f)
        cubicTo(size.width * 0.3f, size.height * 0.04f, size.width * 0.7f, size.height * 0.04f, size.width * 0.7f, size.height * 0.3f)
        lineTo(size.width * 0.7f, size.height * 0.46f)
    }, c, style = Stroke(w, cap = StrokeCap.Round))
}
