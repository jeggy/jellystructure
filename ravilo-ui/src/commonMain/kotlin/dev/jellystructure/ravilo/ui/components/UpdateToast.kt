package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.reloadForUpdate
import dev.jellystructure.ravilo.ui.seams.rememberUpdateAvailable
import dev.jellystructure.ravilo.ui.focus.GROW_CONTROL
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora

/** DEB-5851 (FR-9) — a waiting build shows the toast unless a player is on screen; it shows when the player closes. */
fun updateToastShows(available: Boolean, held: Boolean): Boolean = available && !held

/**
 * R263 (FR-R263-5) — "while a new build is waiting, the app shows one toast." A no-op on every
 * platform but the web (`rememberUpdateAvailable` is a constant `false` there); mounted once at the
 * app root, same tier as [ServerMessageHost], so it floats over whatever screen is current — except a player's ([held]).
 */
@Composable
fun UpdateToast(held: Boolean = false) {
    // DEB-5851 (FR-9) — held while a player is on screen, and shown when it closes. Reload stays the viewer's own act.
    if (!updateToastShows(rememberUpdateAvailable(), held)) return
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    // DEB-11330 (FR-2) — on the TV the toast is a button like the rest: `accentDim` at rest, the white face in focus, grown 1.05. Elsewhere it is the accent pill.
    val shape = RoundedCornerShape(10.dp)
    val look = rememberRowLook(focused, shape, colors, colors.accentDim, Modifier.background(colors.accent, shape), grow = GROW_CONTROL, faceColor = colors.text)
    Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.TopCenter) {
        Text(
            str("update.toast"),
            color = if (look.tv) colors.onAccentDim else colors.onAccent,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = Sora,
            modifier = Modifier
                .then(look.surface)
                .dpadFocusable(onFocused = { focused = true }, onBlurred = { focused = false }, onSelect = { reloadForUpdate() })
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .then(look.ink()),
        )
    }
}
