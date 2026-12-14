package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.SpeakerDrop
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora

/** DEB-8494 (FR-7) — the two answers to *{speaker} stopped playing*; *Play on the TV* is the one focused first. */
internal enum class DropChoice { PLAY_ON_TV, TRY_AGAIN }

internal sealed interface DropKey {
    data class Move(val to: DropChoice) : DropKey
    data class Choose(val choice: DropChoice) : DropKey
    /** Closes the question and leaves the film paused with its sound on *This TV*. */
    data object Back : DropKey
    /** Not the question's key: it is still consumed, nothing behind it moves while it is up. */
    data object Ignore : DropKey
}

/** What a key does on the question, given the choice in focus. Pure, so the question's keys are a test and not a hope. */
internal fun speakerDropKey(focus: DropChoice, key: Key): DropKey = when (key) {
    Key.DirectionLeft, Key.DirectionUp -> DropKey.Move(DropChoice.PLAY_ON_TV)
    Key.DirectionRight, Key.DirectionDown -> DropKey.Move(DropChoice.TRY_AGAIN)
    Key.Enter, Key.NumPadEnter, Key.DirectionCenter -> DropKey.Choose(focus)
    Key.Back, Key.Escape -> DropKey.Back
    else -> DropKey.Ignore
}

/**
 * DEB-8494 (FR-7) — the plain question over the paused film when a speaker dropped, until slice 4 draws `tv-sound-shared-08-drop`.
 * Nothing plays until the viewer chooses.
 */
@Composable
internal fun BoxScope.SpeakerDropDialog(drop: SpeakerDrop, onPlayOnTv: () -> Unit, onTryAgain: () -> Unit, onBack: () -> Unit) {
    val colors = RaviloTheme.colors
    var focus by remember { mutableStateOf(DropChoice.PLAY_ON_TV) }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))
            .testTag("speaker-drop")
            .onKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onKeyEvent true
                when (val k = speakerDropKey(focus, ev.key)) {
                    is DropKey.Move -> focus = k.to
                    is DropKey.Choose -> if (k.choice == DropChoice.PLAY_ON_TV) onPlayOnTv() else onTryAgain()
                    DropKey.Back -> onBack()
                    DropKey.Ignore -> {}
                }
                true
            }
            .focusRequester(fr)
            .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 640.dp).background(colors.surface, RoundedCornerShape(16.dp)).padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Text(str("sound.speaker_dropped", mapOf("speaker" to drop.speaker)), color = colors.text, fontSize = 28.sp, fontWeight = FontWeight.Bold, fontFamily = Sora)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                DropButton(str("sound.play_on_tv"), focus == DropChoice.PLAY_ON_TV, "speaker-drop-tv")
                DropButton(str("sound.try_again", mapOf("speaker" to drop.speaker)), focus == DropChoice.TRY_AGAIN, "speaker-drop-again")
            }
        }
    }
}

@Composable
private fun DropButton(label: String, focused: Boolean, tag: String) {
    val colors = RaviloTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier.heightIn(min = 56.dp)
            .background(if (focused) colors.fg.copy(alpha = 0.16f) else colors.fg.copy(alpha = 0.06f), shape)
            .focusRing(focused, shape, colors.focusRing, 3.dp)
            .padding(horizontal = 24.dp, vertical = 12.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = colors.text, fontSize = 20.sp, fontFamily = Sora, fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal)
    }
}
