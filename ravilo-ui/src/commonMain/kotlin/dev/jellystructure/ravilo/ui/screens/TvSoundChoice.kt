package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.seams.SoundPlace
import dev.jellystructure.ravilo.ui.seams.SoundSpeaker
import dev.jellystructure.ravilo.ui.seams.SoundVolume

/*
 * DEB-8494 (FR-1, FR-2, FR-9, FR-11; layout B, owner 2026-12-14) — where a film's sound plays, as the TV's remote draws it. Everything a key or a
 * state decides is a pure function here, as `tvSpeakersKey` is for the music panel, so the D-pad rules are a test and not a hope. The screens
 * only draw what these return.
 */

// ── The row in Audio & Subs, and the level it opens (FR-1) ──

/**
 * *Sound plays on* ends the audio list while the TV sees at least one speaker it can use and the server announced `speaker_sound` (FR-12).
 * Speakers found while the TV is still looking add the row as the first one lands.
 */
fun soundRowShown(capable: Boolean, speakers: List<SoundSpeaker>): Boolean = capable && speakers.isNotEmpty()

/** One row of the picker's second level: *This TV* first (no id), then each speaker by its name. */
data class SoundChoiceRow(
    /** Null is *This TV*. */
    val castDeviceId: String?,
    val name: String,
    /** The row the sound is on now: it carries the tick. */
    val selected: Boolean,
    /** A busy speaker is listed and cannot be chosen. */
    val enabled: Boolean = true,
    /** `cast.busy_with`'s `{app}` — why a disabled row is disabled. */
    val busyApp: String? = null,
)

/** *This TV*, then the speakers in the order the TV found them. A speaker the sound is already on stays choosable-and-marked even if it reads busy (it is ours). */
fun soundChoiceRows(speakers: List<SoundSpeaker>, place: SoundPlace?, thisTv: String): List<SoundChoiceRow> =
    listOf(SoundChoiceRow(null, thisTv, selected = place == null)) + speakers.map { s ->
        val here = place?.castDeviceId == s.castDeviceId
        SoundChoiceRow(s.castDeviceId, s.name, selected = here, enabled = here || s.busyApp == null, busyApp = s.busyApp.takeIf { !here })
    }

/** What a key does on the second level. */
sealed interface SoundChoiceAction {
    data class Focus(val index: Int) : SoundChoiceAction
    /** OK on an enabled row; null is *This TV*. */
    data class Choose(val castDeviceId: String?) : SoundChoiceAction
    /** Back returns to the audio list. */
    data object Back : SoundChoiceAction
    /** Consumed, nothing to do (an edge, a busy row). */
    data object Nothing : SoundChoiceAction
}

fun soundChoiceKey(rows: List<SoundChoiceRow>, focus: Int, key: TvKey): SoundChoiceAction = when (key) {
    TvKey.UP -> if (focus > 0) SoundChoiceAction.Focus(focus - 1) else SoundChoiceAction.Nothing
    TvKey.DOWN -> if (focus < rows.lastIndex) SoundChoiceAction.Focus(focus + 1) else SoundChoiceAction.Nothing
    TvKey.OK -> rows.getOrNull(focus)?.takeIf { it.enabled }?.let { SoundChoiceAction.Choose(it.castDeviceId) } ?: SoundChoiceAction.Nothing
    TvKey.BACK -> SoundChoiceAction.Back
    TvKey.LEFT, TvKey.RIGHT, TvKey.OTHER -> SoundChoiceAction.Nothing
}

/**
 * The speakers list changes while the second level is open (one is found, one goes): the new rows are added at the end and focus stays on the
 * row it is on. Returns the index of the row with [castDeviceId] in the new list, else [fallback] clamped.
 */
fun soundChoiceFocusAfter(oldRows: List<SoundChoiceRow>, focus: Int, newRows: List<SoundChoiceRow>): Int {
    val id = oldRows.getOrNull(focus)?.castDeviceId
    val at = newRows.indexOfFirst { it.castDeviceId == id }
    return if (at >= 0) at else focus.coerceIn(0, (newRows.size - 1).coerceAtLeast(0))
}

// ── The Speakers button and its panel (FR-1, FR-9) ──

/** The button shows only while the sound is on a speaker: its appearing and going is how the viewer sees where the sound is. */
fun speakersButtonShown(place: SoundPlace?): Boolean = place != null

/** *Speakers · Stue*: the button's name and the place. */
fun speakersButtonLabel(speakers: String, place: SoundPlace): String = "$speakers · ${place.name}"

const val SOUND_DELAY_MIN_MS = -300
const val SOUND_DELAY_MAX_MS = 300
const val SOUND_DELAY_STEP_MS = 10

/** ◀▶ on the delay row: 10 ms a step inside −300…+300; null when the key moves nothing (the edge, another key). */
fun soundDelayStep(current: Int, key: TvKey): Int? {
    val next = when (key) {
        TvKey.RIGHT -> current + SOUND_DELAY_STEP_MS
        TvKey.LEFT -> current - SOUND_DELAY_STEP_MS
        else -> return null
    }.coerceIn(SOUND_DELAY_MIN_MS, SOUND_DELAY_MAX_MS)
    return next.takeIf { it != current }
}

/** `+40 ms`, `−20 ms`, `+0 ms` when untouched (FR-9). */
fun soundDelayLabel(ms: Int): String = (if (ms < 0) "−" else "+") + kotlin.math.abs(ms) + " ms"

/** The panel for a film's sound on a speaker (frame `tv-sound-b-04`): *Volume*, *Audio delay* and *Add a speaker…*. There is no *This TV* row in it. */
sealed interface FilmSoundRow {
    /** [percent] null = the speaker has not said yet. */
    data class Volume(val percent: Int?, val muted: Boolean) : FilmSoundRow
    data class Delay(val ms: Int) : FilmSoundRow
    /** Disabled with `group.needs_phone` until a gateway phone is online (FR-10, slice 5). */
    data class AddSpeaker(val enabled: Boolean, val reason: String?) : FilmSoundRow
}

fun filmSoundRows(volume: SoundVolume?, delayMs: Int, gatewayOnline: Boolean = false): List<FilmSoundRow> = listOf(
    FilmSoundRow.Volume(volume?.percent, volume?.muted == true),
    FilmSoundRow.Delay(delayMs),
    FilmSoundRow.AddSpeaker(enabled = gatewayOnline, reason = if (gatewayOnline) null else "group.needs_phone"),
)

/** The hint line under the panel: the delay row has its own, every other row the shipped one. */
fun filmSoundHintKey(row: FilmSoundRow?): String = if (row is FilmSoundRow.Delay) "sound.keys_delay" else "tv.speakers_keys"

const val FILM_SOUND_VOLUME_STEP = 5

sealed interface FilmSoundAction {
    data class Focus(val index: Int) : FilmSoundAction
    /** The speaker's volume or mute, through the engine (the same road as the remote's volume keys, FR-8). */
    data class Volume(val key: dev.jellystructure.ravilo.ui.seams.TvVolumeKey) : FilmSoundAction
    data class SetDelay(val ms: Int) : FilmSoundAction
    data object Close : FilmSoundAction
    data object Nothing : FilmSoundAction
    data object NotConsumed : FilmSoundAction
}

/**
 * What a key does on the film-sound panel. **OK on the delay row does nothing**: the panel's standing OK is mute, and a mute fired from the
 * delay row would surprise (FR-9). OK on a disabled *Add a speaker…* does nothing too.
 */
fun filmSoundKey(rows: List<FilmSoundRow>, focus: Int, key: TvKey, delayMs: Int): FilmSoundAction {
    val row = rows.getOrNull(focus)
    return when (key) {
        TvKey.UP -> if (focus > 0) FilmSoundAction.Focus(focus - 1) else FilmSoundAction.Nothing
        TvKey.DOWN -> if (focus < rows.lastIndex) FilmSoundAction.Focus(focus + 1) else FilmSoundAction.Nothing
        TvKey.LEFT, TvKey.RIGHT -> when (row) {
            is FilmSoundRow.Volume -> if (row.percent == null) FilmSoundAction.Nothing
                else FilmSoundAction.Volume(if (key == TvKey.RIGHT) dev.jellystructure.ravilo.ui.seams.TvVolumeKey.UP else dev.jellystructure.ravilo.ui.seams.TvVolumeKey.DOWN)
            is FilmSoundRow.Delay -> soundDelayStep(delayMs, key)?.let { FilmSoundAction.SetDelay(it) } ?: FilmSoundAction.Nothing
            else -> FilmSoundAction.Nothing
        }
        TvKey.OK -> when (row) {
            is FilmSoundRow.Volume -> FilmSoundAction.Volume(dev.jellystructure.ravilo.ui.seams.TvVolumeKey.MUTE)
            else -> FilmSoundAction.Nothing
        }
        TvKey.BACK -> FilmSoundAction.Close
        TvKey.OTHER -> FilmSoundAction.NotConsumed
    }
}

// ── Chosen for each film (FR-2) ──

/** A speaker that is not PLAYING this long after the start gives the film back to the TV (the engine's `notPlayingMs`), and the line shows this long. */
const val SOUND_START_FALLBACK_MS = 8_000L
const val SOUND_NOTICE_MS = 5_000L

/** How a film opens, for FR-2. */
enum class FilmOpening {
    /** Opened from anywhere: a title card, Home, a search, Continue watching, a remote's start. A new title. */
    NEW_TITLE,
    /** The next episode that plays on from the end of the last one (the countdown, or *Next episode*): the same viewing. */
    NEXT_IN_SITTING,
}

/** Every new title starts on *This TV*; the next episode in a sitting keeps its speaker. Nothing is stored and nothing goes on the wire. */
fun soundForOpening(current: SoundPlace?, opening: FilmOpening): SoundPlace? = when (opening) {
    FilmOpening.NEW_TITLE -> null
    FilmOpening.NEXT_IN_SITTING -> current
}

/** A speaker the sound was started on that has not reached PLAYING [elapsedMs] after the start: the film plays on with the TV's sound. */
fun soundStartFellBack(elapsedMs: Long, playing: Boolean): Boolean = !playing && elapsedMs >= SOUND_START_FALLBACK_MS
