package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.SoundStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** DEB-8494 (FR-8) — a sound key of the TV's remote. */
enum class TvVolumeKey { UP, DOWN, MUTE }

/** DEB-8494 (FR-7) — the question after a speaker dropped: the film is paused where the speaker reached. */
data class SpeakerDrop(val speaker: String)

/**
 * DEB-8494 (FR-6..FR-8) — where the player screen meets the engine that plays a film's sound on a Cast speaker. Only Android TV has an
 * engine ([controls] stays null elsewhere), so every other platform sees nothing here.
 */
object TvSpeakerSound {
    /** What the engine calls when it needs the stream for the picked track of the film now playing (the screen sets it per film). */
    @kotlin.concurrent.Volatile var source: (suspend (audioStreamIndex: Int?) -> SoundStream?)? = null

    /** The engine's side of the question and of the remote's sound keys; set by the Android player while it holds an engine. */
    interface Controls {
        /** True when the key was the speaker's: handled, and the player consumes it. False on *This TV*: the key passes through untouched. */
        fun volumeKey(key: TvVolumeKey): Boolean
        /** The sound is on a speaker now (a key's release is consumed with its press). */
        fun holdsSound(): Boolean
        fun playOnTv()
        fun tryAgain()
        fun dismissDrop()
    }
    @kotlin.concurrent.Volatile var controls: Controls? = null

    private val _drop = MutableStateFlow<SpeakerDrop?>(null)
    /** Non-null while the film is paused on the drop question (FR-7). */
    val drop: StateFlow<SpeakerDrop?> = _drop.asStateFlow()
    fun showDrop(d: SpeakerDrop?) { _drop.value = d }
}
