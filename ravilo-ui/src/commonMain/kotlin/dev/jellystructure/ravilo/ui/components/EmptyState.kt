package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import dev.jellystructure.ravilo.ui.focus.GROW_CONTROL
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk

/** One empty answer's action: its label, what it does, and the requester a TV hands focus to when the grid is empty. */
class EmptyAction(val label: String, val focusRequester: FocusRequester? = null, val onSelect: () -> Unit)

/**
 * DEB-5837 (FR-5) — every empty answer: a title, an optional line under it and an optional button, centred in the
 * content region. Downloads' empty look without the glyph. Only for an answer the server gave empty; a failed load
 * is `LoadErrorState`.
 */
@Composable
fun EmptyState(title: String, modifier: Modifier = Modifier, body: String? = null, action: EmptyAction? = null) {
    val colors = RaviloTheme.colors
    Box(modifier.fillMaxSize().padding(horizontal = 32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk, textAlign = TextAlign.Center)
            if (body != null) {
                Spacer(Modifier.height(8.dp))
                Text(body, color = colors.textSecondary, fontSize = 13.5.sp, lineHeight = 20.sp, fontFamily = Sora, textAlign = TextAlign.Center)
            }
            if (action != null) {
                Spacer(Modifier.height(18.dp))
                var focused by rememberFocusVisual()
                val shape = RoundedCornerShape(8.dp)
                // DEB-11330 (FR-2) — a TV button drawn outside RaviloButton takes the same white face.
                val look = rememberRowLook(focused, shape, colors, colors.surfaceVariant,
                    Modifier.background(colors.surfaceVariant, shape).focusRing(focused, shape, colors.focusRing, 2.dp), grow = GROW_CONTROL)
                Box(
                    Modifier
                        .then(look.surface)
                        .dpadFocusable(focusRequester = action.focusRequester, onFocused = { focused = true }, onBlurred = { focused = false }, onSelect = action.onSelect)
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                        .then(look.ink()),
                    contentAlignment = Alignment.Center,
                ) { Text(action.label, color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora) }
            }
        }
    }
}
