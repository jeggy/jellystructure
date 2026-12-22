package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.components.CheckGlyph
import dev.jellystructure.ravilo.ui.components.DeskIcon
import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.TvSpeakerSound
import dev.jellystructure.ravilo.ui.theme.RaviloColors
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora

/**
 * DEB-8494 (FR-1, layout B; frames `tv-sound-b-02a-picker`, `tv-sound-b-02-choice`) — what Audio & Subs draws for *Sound plays on*: the row at the
 * foot of the audio list ([place] on its right, a chevron) and, after OK, a second level ([level]) of *This TV* and the speakers. The keys are
 * [soundChoiceKey]'s, run by the player's state; this only draws.
 */
internal class SoundPickerUi(
    /** The place now, in words: *This TV* or the speaker's name. */
    val place: String,
    /** The row is the one the D-pad rests on. */
    val rowFocused: Boolean,
    /** The second level is open. */
    val level: Boolean,
    val rows: List<SoundChoiceRow>,
    val idx: Int,
)

/** The picker's *Sound plays on* state, from the engine's own flows. Null where this TV has no such row (every other platform, no speaker seen, no capability). */
@Composable
internal fun PlayerScreenState.rememberSoundPickerUi(): SoundPickerUi? {
    val speakers by TvSpeakerSound.speakers.collectAsState()
    val capable by TvSpeakerSound.capable.collectAsState()
    val place by TvSpeakerSound.place.collectAsState()
    nightSound.served.collectAsState().value   // DEB-10059 — Night sound above it moves this row's index
    if (TvSpeakerSound.chooser == null || !soundRowShown(capable, speakers)) return null
    val thisTv = str("sound.this_tv")
    return SoundPickerUi(
        place = place?.name ?: thisTv,
        rowFocused = audioTailRowFocused() == AudioTailRow.SOUND_PLAYS_ON,
        level = soundLevel,
        rows = soundChoiceRows(speakers, place, thisTv),
        idx = soundIdx,
    )
}

/**
 * The row under the audio list: the speaker glyph, *Sound plays on*, the place, a chevron. [divider]: the rule that sets the rows after the
 * tracks apart is drawn above the first of them, which is Night sound where that row shows (DEB-10059).
 */
@Composable
internal fun SoundPlaysOnRow(ui: SoundPickerUi, colors: RaviloColors, divider: Boolean = true, onTap: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.fillMaxWidth().padding(top = if (divider) 6.dp else 0.dp)) {
        if (divider) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.10f)))
            Spacer(Modifier.height(8.dp))
        }
        Row(
            Modifier.fillMaxWidth().clip(shape)
                .focusRing(ui.rowFocused, shape, colors.focusRing.copy(0.7f), 2.dp, fillFocused = Color.White.copy(alpha = 0.10f), fillResting = Color.Transparent)
                .clickable(onClick = onTap)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("tv-sound-plays-on"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            DeskIcon(DeskIcon.SPEAKER, colors.textSecondary, size = 22.dp)
            Text(str("sound.plays_on"), color = colors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, modifier = Modifier.weight(1f))
            Text(ui.place, color = colors.textSecondary, fontSize = 15.sp, fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis)
            DeskIcon(DeskIcon.FORWARD, colors.textSecondary, size = 18.dp)
        }
    }
}

/** The second level: the row's name with *{n} speakers found* beside it, then *This TV* and the speakers; a busy one is dimmed with *Busy · {app}*. */
@Composable
internal fun SoundChoiceLevel(ui: SoundPickerUi, colors: RaviloColors, onTap: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(width = 40.dp, height = 30.dp).clip(RoundedCornerShape(7.dp)).background(Color.White.copy(0.07f)), contentAlignment = Alignment.Center) {
            DeskIcon(DeskIcon.SPEAKER, Color.White.copy(0.55f), size = 20.dp)
        }
        Text(str("sound.plays_on"), color = colors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = Sora)
        val n = ui.rows.size - 1
        Text(str("sound.speakers_found", mapOf("n" to n.toString())), color = colors.textDim, fontSize = 13.sp, fontFamily = Sora)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ui.rows.forEachIndexed { i, r -> SoundChoiceRowView(r, focused = i == ui.idx, colors = colors, onTap = { onTap(i) }) }
    }
    Spacer(Modifier.height(10.dp))
    Text(str("sound.keys_pick"), color = colors.textDim, fontSize = 13.sp, fontFamily = Sora)
}

@Composable
private fun SoundChoiceRowView(r: SoundChoiceRow, focused: Boolean, colors: RaviloColors, onTap: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    val alpha = if (r.enabled) 1f else 0.5f
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .focusRing(focused, shape, colors.focusRing.copy(0.7f), 2.dp, fillFocused = Color.White.copy(alpha = 0.10f), fillResting = Color.Transparent)
            .clickable(enabled = r.enabled, onClick = onTap)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("tv-sound-row-${r.castDeviceId ?: "tv"}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(if (r.selected) colors.accent else Color.Transparent)
                .border(2.dp, if (r.selected) colors.accent else Color.White.copy(0.35f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (r.selected) CheckGlyph(colors.onAccent, 12.dp) }
        DeskIcon(if (r.castDeviceId == null) DeskIcon.TV else DeskIcon.SPEAKER, colors.textSecondary.copy(alpha = alpha), size = 22.dp)
        Column(Modifier.weight(1f)) {
            Text(r.name, color = colors.text.copy(alpha = alpha), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis)
            r.busyApp?.let { Text(str("cast.busy_with", mapOf("app" to it)), color = colors.textDim, fontSize = 13.sp, fontFamily = Sora) }
        }
    }
}

/**
 * DEB-10059 (FR-1, FR-10) — what Audio & Subs draws for Night sound: [on] (drawn as the shared `on`/`off`), whether the D-pad rests on it,
 * and the small line's key (*Voices up, loud moments down*, or FR-10's *Not available for this title*). The keys are the player state's.
 */
internal class NightSoundUi(val on: Boolean, val focused: Boolean, val hintKey: String)

/** Night sound's row, from the switch and the ticket. Null where the row is not shown (every other platform, a server without `night_sound`). */
@Composable
internal fun PlayerScreenState.rememberNightSoundUi(): NightSoundUi? {
    val served by nightSound.served.collectAsState()
    val on by nightSound.on.collectAsState()
    if (!nightSoundRowShown(nightSound.tv(), served)) return null
    return NightSoundUi(
        on = on,
        focused = audioTailRowFocused() == AudioTailRow.NIGHT_SOUND,
        hintKey = nightSoundHintKey(on, (sessionState as? PlayerSessionState.Ready)?.ticket),
    )
}

/** The row after the audio tracks and above *Sound plays on*: *Sound plays on*'s shape, ring and type, without the chevron; the hint under the label. */
@Composable
internal fun NightSoundRow(ui: NightSoundUi, colors: RaviloColors, divider: Boolean = true, onTap: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.fillMaxWidth().padding(top = if (divider) 6.dp else 0.dp)) {
        if (divider) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.10f)))
            Spacer(Modifier.height(8.dp))
        }
        Row(
            Modifier.fillMaxWidth().clip(shape)
                .focusRing(ui.focused, shape, colors.focusRing.copy(0.7f), 2.dp, fillFocused = Color.White.copy(alpha = 0.10f), fillResting = Color.Transparent)
                .clickable(onClick = onTap)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("tv-night-sound"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(str("sound.night"), color = colors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora)
                Text(str(ui.hintKey), color = colors.textDim, fontSize = 13.sp, fontFamily = Sora)
            }
            Text(str(nightSoundValueKey(ui.on)), color = colors.textSecondary, fontSize = 15.sp, fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** One row after the audio tracks; [first] draws the rule that sets them apart from the tracks. */
@Composable
internal fun AudioTailRowView(
    row: AudioTailRow, first: Boolean, nightRow: NightSoundUi?, soundRow: SoundPickerUi?, colors: RaviloColors,
    onTapNight: () -> Unit, onTapSound: () -> Unit,
) {
    when (row) {
        AudioTailRow.NIGHT_SOUND -> nightRow?.let { NightSoundRow(it, colors, divider = first, onTap = onTapNight) }
        AudioTailRow.SOUND_PLAYS_ON -> soundRow?.let { SoundPlaysOnRow(it, colors, divider = first, onTap = onTapSound) }
    }
}
