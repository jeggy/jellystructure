package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.components.DeskIcon
import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.VolumeReadout
import dev.jellystructure.ravilo.ui.seams.volumeReadoutPercent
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
 * DEB-8494 (FR-7; frame `tv-sound-shared-08-drop`, layout B) — the question over the paused film when a speaker dropped. It sits over the player's
 * own paused dim, centred: the title at 46 px, then *Play on the TV* (focused, the white plate) and *Try {speaker} again* with the speaker glyph, which
 * alone carries it so the two choices tell apart at three metres. Nothing plays until the viewer chooses. Back closes it with the sound on the TV
 * and the paused chrome up on Audio & Subs (`tv-sound-b-08b`); the screen does that.
 */
@Composable
internal fun BoxScope.SpeakerDropDialog(drop: SpeakerDrop, onPlayOnTv: () -> Unit, onTryAgain: () -> Unit, onBack: () -> Unit) {
    val colors = RaviloTheme.colors
    var focus by remember { mutableStateOf(DropChoice.PLAY_ON_TV) }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    Box(
        Modifier.fillMaxSize().background(Color(0x80040509))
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
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(28.dp)) {
            Text(str("sound.speaker_dropped", mapOf("speaker" to drop.speaker)), color = Color.White, fontSize = 46.sp, fontWeight = FontWeight.Bold, fontFamily = Sora,
                textAlign = TextAlign.Center)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                DropButton(str("sound.play_on_tv"), focus == DropChoice.PLAY_ON_TV, "speaker-drop-tv", primary = true, icon = false)
                DropButton(str("sound.try_again", mapOf("speaker" to drop.speaker)), focus == DropChoice.TRY_AGAIN, "speaker-drop-again", primary = false, icon = true)
            }
        }
    }
}

@Composable
private fun DropButton(label: String, focused: Boolean, tag: String, primary: Boolean, icon: Boolean) {
    val colors = RaviloTheme.colors
    val shape = RoundedCornerShape(14.dp)
    // The focused choice is the white plate (the shipped `.pl-nu-btn.focused`); the other rests on a dark one. Focus is never colour alone: it is plated and ringed.
    val plate = when { focused -> Color.White; else -> Color.White.copy(alpha = 0.10f) }
    Row(
        Modifier.heightIn(min = 74.dp)
            .background(plate, shape)
            .focusRing(focused, shape, colors.focusRing, 3.dp)
            .padding(horizontal = 40.dp, vertical = 16.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon) DeskIcon(DeskIcon.SPEAKER, if (focused) Color(0xFF0B0E16) else Color.White.copy(alpha = 0.85f), size = 28.dp)
        Text(label, color = if (focused) Color(0xFF0B0E16) else Color.White, fontSize = 26.sp, fontFamily = Sora, fontWeight = if (primary || focused) FontWeight.Bold else FontWeight.SemiBold)
    }
}

/**
 * DEB-8494 (FR-2; frame `tv-sound-shared-09-fallback`) — the transient line when a chosen speaker did not start: bottom left, clear of the subtitle line
 * and the Skip Intro pill. It shows for [SOUND_NOTICE_MS], then goes. The film is already playing on with the TV's own sound.
 */
@Composable
internal fun BoxScope.SpeakerSoundLine(speaker: String, key: String = "sound.speaker_unavailable") {
    Row(
        Modifier.align(Alignment.BottomStart).padding(start = 64.dp, bottom = 56.dp).widthIn(max = 1180.dp)
            .background(Color(0xDB080A11), RoundedCornerShape(16.dp))
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(16.dp))
            .padding(horizontal = 30.dp, vertical = 20.dp)
            .testTag("speaker-sound-line"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        DeskIcon(DeskIcon.SPEAKER, Color.White.copy(alpha = 0.75f), size = 32.dp)
        Text(str(key, mapOf("speaker" to speaker)), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora)
        Text("${SOUND_NOTICE_MS / 1000} s", color = Color.White.copy(alpha = 0.5f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
    }
}

/** DEB-11096 (FR-20) — how far under the new player's clock row the speaker's volume readout starts: the clock's line (17 sp) and a gap. */
internal val CALM_READOUT_BELOW_CLOCK = 36.dp

/**
 * DEB-11425 (DEB-11096 FR-20) — the same, on the paused page: the clock grows 2.6 times and stands from the page's top (56 dp), so the readout starts under
 * that line, not under the small one. The distance is from the page's top to the grown clock's foot and a gap.
 */
internal val CALM_READOUT_BELOW_PAGE_CLOCK = 54.dp

/** DEB-10281 (FR-8) — how long the speaker's volume readout stays after the last key. */
internal const val VOLUME_READOUT_MS = 2_500L

/**
 * DEB-10281 (FR-8; frame `tv-sound-shared-07-volume-key`) — the speaker's level under the remote's volume keys: top right, where the platform's own
 * overlay sits, naming the room because the number the viewer is moving is not this TV's. The platform's overlay (the parked stream's level) can not
 * be turned off, so this is the one that is right.
 */
@Composable
internal fun BoxScope.SpeakerVolumeReadout(r: VolumeReadout, underClock: Boolean = false, onPage: Boolean = false) {
    val colors = RaviloTheme.colors
    val percent = r.volume.percent.coerceIn(0, 100)
    // DEB-11481 (restores FR-8) — the round is drawn on a 1920 px stage and a 1080p TV is 960 dp wide, so every px of the frame is half a dp:
    // the 520 px plate is 260 dp, a quarter of the screen, the size of the TV's own volume pop-up.
    val shape = RoundedCornerShape(9.dp)
    Row(
        Modifier.align(Alignment.TopEnd)
            // DEB-11096 (FR-20; DEB-11088 FR-2) — in the new player the clock stands top right, so the readout stands under it, right-aligned to it, inside the gutter.
            .then(if (underClock) Modifier.padding(top = if (onPage) calmMetrics(CalmSurface.TV).pageTop + CALM_READOUT_BELOW_PAGE_CLOCK else RaviloDimens.tvSafeV + CALM_READOUT_BELOW_CLOCK, end = RaviloDimens.screenPadH) else Modifier.padding(top = 32.dp, end = 32.dp))
            .width(260.dp)
            .shadow(9.dp, shape, ambientColor = Color.Black.copy(alpha = 0.6f), spotColor = Color.Black.copy(alpha = 0.6f))
            .background(Color(0xDB080A11), shape)
            .border(1.dp, Color.White.copy(alpha = 0.22f), shape)
            .padding(horizontal = 14.dp, vertical = 11.dp)
            .testTag("speaker-volume-readout"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        DeskIcon(DeskIcon.VOLUME, Color.White.copy(alpha = 0.75f), size = 16.dp)
        Text(r.speaker, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 95.dp))
        Box(Modifier.weight(1f).height(5.dp).background(Color.White.copy(alpha = 0.22f), RoundedCornerShape(3.dp))) {
            val fill = if (r.volume.muted) Modifier.background(Color.White.copy(alpha = 0.4f), RoundedCornerShape(3.dp))
            else Modifier.background(Brush.horizontalGradient(listOf(colors.accent, colors.gradientEnd)), RoundedCornerShape(3.dp))
            Box(Modifier.fillMaxWidth(percent / 100f).height(5.dp).then(fill))
        }
        Text(volumeReadoutPercent(r.volume, str("tv.speakers_muted")), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = Sora, textAlign = TextAlign.End,
            style = TextStyle(fontFeatureSettings = "tnum"), modifier = Modifier.width(44.dp))
    }
}
