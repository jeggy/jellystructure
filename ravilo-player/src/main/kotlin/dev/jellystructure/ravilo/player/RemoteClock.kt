package dev.jellystructure.ravilo.player

import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.BaseRenderer
import androidx.media3.exoplayer.MediaClock
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.common.Format

/**
 * DEB-8494 (FR-5) — what a film's picture follows while its sound plays on a Cast speaker: the lambdas are the app's (`:ravilo-ui`
 * cannot see this module, GPL containment), so a port is two functions.
 *
 * - [active]: the sound is on a speaker. Read when the engine enables its renderers, which is when [RemoteClockRenderer] decides
 *   whether it is the player's media clock — so a change takes a `stop()` + `prepare()`, which is a start as FR-6 has it.
 * - [positionUs]: where the speaker's sound is, µs, in the period's own time (the film's time plus the window's offset in its first
 *   period, which is the caller's to add: it holds the player), calibrated delay included; null until the sync channel has locked.
 * - [finished]: the speaker has played its sound to the end. The renderer then reports ended and ExoPlayer's own clock plays out the
 *   last frames the sound is a little shorter than (it is also what lets the film end: a clock that never ended would hold it).
 */
class RemoteClockPort(val active: () -> Boolean, val positionUs: () -> Long?, val finished: () -> Boolean = { false })

/** The [MediaClock] ExoPlayer times video frames against: the speaker's position, held at the last one while it has none. */
internal class RemoteMediaClock(private val port: RemoteClockPort) : MediaClock {
    private var held = 0L

    /**
     * The player was put at [positionUs] (the renderers' time): a start, a seek, the next film. Until the speaker has a position that is where the
     * clock is — the place the speaker last reported is the film before's, or the place before the seek (DEB-10542).
     */
    fun resetTo(positionUs: Long) { held = positionUs }

    /** What ExoPlayer adds to a stream's timestamps to make them the renderers' time (`onStreamChanged`'s offset): the player's positions are in it, the speaker's are the film's own. */
    @Volatile var streamOffsetUs = 0L

    fun hasPosition(): Boolean = port.positionUs() != null

    override fun getPositionUs(): Long {
        port.positionUs()?.let { held = it + streamOffsetUs }
        return held
    }

    // Speed is the speaker's: a rate other than 1 is never asked of it.
    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {}
    override fun getPlaybackParameters(): PlaybackParameters = PlaybackParameters.DEFAULT
}

/**
 * A renderer with no track whose only job is to be the player's media clock while the sound is on a speaker, and to keep the
 * player in its normal buffering state until the speaker has a position ([isReady]). While the sound is on the TV it is inert:
 * ready, ended, no clock, so the audio renderer's `AudioTrack` stays the clock as it always was.
 */
internal class RemoteClockRenderer(private val port: RemoteClockPort) : BaseRenderer(C.TRACK_TYPE_NONE) {
    private val clock = RemoteMediaClock(port)
    private var clockEnabled = false

    override fun getName(): String = "RemoteClockRenderer"

    override fun getMediaClock(): MediaClock? = if (clockEnabled) clock else null

    override fun onStreamChanged(formats: Array<Format>, startPositionUs: Long, offsetUs: Long, mediaPeriodId: androidx.media3.exoplayer.source.MediaSource.MediaPeriodId) {
        clock.streamOffsetUs = offsetUs
    }

    public override fun onEnabled(joining: Boolean, mayRenderStartOfStream: Boolean) { clockEnabled = port.active() }
    override fun onPositionReset(positionUs: Long, joining: Boolean) { clock.resetTo(positionUs) }
    override fun onDisabled() { clockEnabled = false }

    override fun supportsFormat(format: Format): Int = RendererCapabilities.create(C.FORMAT_UNSUPPORTED_TYPE)
    override fun isReady(): Boolean = !clockEnabled || clock.hasPosition() || port.finished()
    override fun isEnded(): Boolean = !clockEnabled || port.finished()
    override fun render(positionUs: Long, elapsedRealtimeUs: Long) {}
}
