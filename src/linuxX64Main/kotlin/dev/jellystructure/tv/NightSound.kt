package dev.jellystructure.tv

/**
 * DEB-10059 (Night sound, FR-8) — the sound filter: voices up, loud moments down. One pure chain, used by our encoder's
 * renditions ([encoderCommand], FR-6) and by R291's renditions on Jellyfin's master ([renditionCommand], FR-7). The output
 * is always stereo: a centre-forward downmix first, then one of three levelling candidates QA compares by ear (FR-13).
 */

/** FR-8 — the three levelling candidates. */
enum class NightSoundCandidate { N1_GENTLE, N2_MEDIUM, N3_STRONG }

/** FR-8 — the candidate every night-sound stream uses. One constant: QA's pick (FR-13) changes this line and nothing else. */
val NIGHT_SOUND_CANDIDATE = NightSoundCandidate.N2_MEDIUM

/** FR-8 — the ceiling every candidate ends on: −1 dB, `level=0` (no automatic gain), `latency=1` (look-ahead compensated). */
private const val NIGHT_SOUND_LIMITER = "alimiter=limit=0.891:level=0:latency=1"

/**
 * FR-8 — the whole chain for a track of [channels] channels (our scan's count; null = unknown). The downmix keeps the
 * centre (dialogue) at full level and brings the fronts and surrounds in at 0.30; LFE is dropped. 5.1 and 5.1(side) place
 * the surrounds alike in ffmpeg's native order, as do 7.1's. Any other count goes through ffmpeg's own stereo downmix.
 */
fun nightSoundFilter(channels: Int?, candidate: NightSoundCandidate = NIGHT_SOUND_CANDIDATE): String {
    val downmix = when (channels) {
        1, 2 -> null
        6 -> "pan=stereo|c0=c2+0.30*c0+0.30*c4|c1=c2+0.30*c1+0.30*c5"
        8 -> "pan=stereo|c0=c2+0.30*c0+0.30*c4+0.30*c6|c1=c2+0.30*c1+0.30*c5+0.30*c7"
        else -> "aformat=channel_layouts=stereo"
    }
    val level = when (candidate) {
        NightSoundCandidate.N1_GENTLE -> "acompressor=threshold=0.063:ratio=3:attack=20:release=250:makeup=2,$NIGHT_SOUND_LIMITER"
        NightSoundCandidate.N2_MEDIUM -> "acompressor=threshold=0.031:ratio=6:attack=10:release=200:makeup=3,$NIGHT_SOUND_LIMITER"
        NightSoundCandidate.N3_STRONG -> "dynaudnorm=f=250:g=15:p=0.9:m=8,$NIGHT_SOUND_LIMITER"
    }
    return listOfNotNull(downmix, level).joinToString(",")
}

/** FR-6/FR-7 — what a night-sound rendition is encoded as: AAC-LC, stereo, 48 kHz, 192 kb/s. */
const val NIGHT_SOUND_BPS = 192_000L

/**
 * FR-5 — why the filter cannot apply to a play that asked for it, or null when it can: the item is a film or an episode,
 * its file is on this server's disk, and the player takes audio renditions. The words are the `playback start:` log's.
 */
internal fun nightSoundUnavailable(filmOrEpisode: Boolean, localFile: Boolean, hlsAudioRenditions: Boolean): String? = when {
    !filmOrEpisode -> "not a film or episode"
    !localFile -> "file not on this server's disk"
    !hlsAudioRenditions -> "no audio renditions"
    else -> null
}

/** FR-5 — the `playback start:` line's words for Night sound. */
internal fun nightSoundWords(asked: Boolean, unavailable: String?): String = when {
    !asked -> "night sound off"
    unavailable != null -> "night sound unavailable ($unavailable)"
    else -> "night sound on"
}
