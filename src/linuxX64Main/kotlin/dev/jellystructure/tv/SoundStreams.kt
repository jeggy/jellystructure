package dev.jellystructure.tv

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Clock

/**
 * DEB-8494 (FR-3) — a film's sound as a speaker plays it: an audio-only HLS stream of the picked track, AAC-LC stereo at
 * 48 kHz, whose time 0 is the film's 0 (see [renditionCommand]'s `stereoSound`). Served under
 * `/api/tv/stream/{id}/sound/…`, public like every stream path (a Cast receiver cannot attach a device token), so the id
 * is the capability: 128 random bits ([secureHexId]), living exactly as long as the ticket (renewed by every read, as
 * [SidecarStreams] does) and ended with the play ([stopFor]).
 *
 * The id is minted by `POST /api/tv/sound` for any playback — a direct play has no stream id of its own, so the
 * route cannot hang off one; the mint reads the file and the picked track and answers with this id.
 */
class SoundStreams(
    private val plans: StreamPlanStore? = null,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    /** Tests only: the jobs that make the segments. */
    private val jobs: SoundSegments = SoundSegments(),
) {
    @Serializable
    internal data class Source(val path: String, val audioOrder: Int, val channels: Int?, val durationMs: Long)

    private class Entry(val source: Source, var expiresAt: Long, var persistedAtMs: Long, var playSessionId: String)

    private val mutex = Mutex()
    private val entries = mutableMapOf<String, Entry>()

    /** Registers the sound of [source] for [playSessionId] (a stop of that play ends it); the id to serve it under. */
    internal suspend fun register(source: Source, playSessionId: String, expiresAt: Long): String = mutex.withLock {
        val now = clock()
        entries.entries.removeAll { it.value.expiresAt < now }
        val id = secureHexId()
        entries[id] = Entry(source, expiresAt, now, playSessionId)
        plans?.put(id, KIND, playSessionId, Json.encodeToString(Source.serializer(), source), expiresAt, now)
        id
    }

    private suspend fun entry(id: String): Entry? = mutex.withLock {
        val now = clock()
        val e = entries[id]?.let { if (it.expiresAt >= now) it else return@withLock null }
            ?: plans?.get(id, KIND)?.takeIf { it.expiresAt >= now }
                ?.let { s -> runCatching { Json.decodeFromString(Source.serializer(), s.payload) }.getOrNull()?.let { Entry(it, s.expiresAt, 0, s.playSessionId) } }
                ?.also { entries[id] = it }
            ?: return@withLock null
        e.expiresAt = maxOf(e.expiresAt, now + StreamPlanStore.RENEW_MS)
        if (plans != null && now - e.persistedAtMs >= StreamPlanStore.TOUCH_EVERY_MS) { e.persistedAtMs = now; plans.touch(id, e.expiresAt, now) }
        e
    }

    /** The whole film's playlist, every segment of it on the film's own timeline; null for an unknown or expired id. */
    suspend fun playlist(id: String): String? = entry(id)?.let { renditionPlaylist(it.source.durationMs, fmp4 = false) }

    /** Whether [id] is held (for the route's 404 against a retry). */
    suspend fun holds(id: String): Boolean = entry(id) != null

    /** One segment, made on demand; null for an unknown id, a segment past the film, or one not made in time. */
    suspend fun segment(id: String, segment: Int): ByteArray? {
        val e = entry(id) ?: return null
        if (segment < 0 || segment * RENDITION_SEGMENT_MS >= e.source.durationMs) return null
        return jobs.segment("$id:sound", sourceOf(e.source), segment)
    }

    /** Whether a segment that could not be had is worth asking again: the stream exists, so the job is late, not the URL wrong. */
    suspend fun worthRetry(id: String, segment: Int): Boolean {
        val e = entry(id) ?: return false
        return segment >= 0 && segment * RENDITION_SEGMENT_MS < e.source.durationMs
    }

    /**
     * DEB-10088 — a restream, a start over the same item or an un-burn replaced the play session [from] with [to], and the play goes on: its
     * sound streams follow it. Left under [from], they ended when [from] was released behind the new stream, with the speaker still playing
     * them (the segment 404, the receiver's ERROR, the TV's FINISHED at an arbitrary place in the film). They now end with [to]'s own stop.
     */
    suspend fun adopt(from: String, to: String) {
        if (from.isEmpty() || to.isEmpty() || from == to) return
        mutex.withLock {
            val now = clock()
            entries.values.filter { it.playSessionId == from }.forEach { it.playSessionId = to }
            // Rows the process has not read since a restart live in the store only: they move too.
            plans?.forPlay(from, KIND)?.forEach { plans.put(it.id, KIND, to, it.payload, it.expiresAt, now) }
        }
    }

    /** The play ended: every sound stream of [playSessionId] goes, with its jobs. */
    suspend fun stopFor(playSessionId: String) {
        if (playSessionId.isEmpty()) return
        val gone = mutex.withLock { entries.filterValues { it.playSessionId == playSessionId }.keys.toList().onEach { entries.remove(it) } }
        gone.forEach { jobs.stop("$it:sound") }
        plans?.deleteForPlay(playSessionId, KIND)
    }

    companion object {
        const val KIND = "sound"
        internal fun sourceOf(s: Source) = RenditionSource(s.path, s.audioOrder, s.channels, s.durationMs, fmp4 = false, stereoSound = true)
    }
}

/** What [SoundStreams] needs of the segment jobs: a seam so a test makes no ffmpeg. */
open class SoundSegments(private val make: () -> AudioRenditionJobs = { AudioRenditionJobs("/tmp/js-sound") }) {
    private val jobs by lazy(make)
    internal open suspend fun segment(key: String, src: RenditionSource, k: Int): ByteArray? = jobs.segment(key, src, "aac", k)
    internal open suspend fun stop(key: String) = jobs.stopStream(key.substringBefore(':'))
}

/**
 * DEB-8494 (FR-12) — whether the receiver this backend bundles (`/cast/`) has FR-4's sync channel. Slice 2 shipped the receiver's half
 * (`ReceiverSync`, armed by the LOAD's mark) and slice 4 gives the TV its panel, so this is now announced: a TV offers a speaker only when
 * `/api/health` lists `speaker_sound`.
 */
internal const val BUNDLED_RECEIVER_ANSWERS_SOUND_SYNC = true

/**
 * DEB-8494 (FR-12) — `/api/health`'s `features`: only what both ends can do.
 * DEB-10059 (FR-3) — and `night_sound`: this server filters a film's sound when a stream request carries the field (FR-5 to FR-8).
 */
internal fun serverFeatures(receiverAnswersSoundSync: Boolean = BUNDLED_RECEIVER_ANSWERS_SOUND_SYNC): List<String> =
    listOfNotNull(dev.jellystructure.shared.tv.SERVER_FEATURE_SPEAKER_SOUND.takeIf { receiverAnswersSoundSync }, dev.jellystructure.shared.tv.SERVER_FEATURE_NIGHT_SOUND)

/** [serverFeatures] as the JSON array `/api/health` carries. */
internal fun serverFeaturesJson(features: List<String> = serverFeatures()): String = features.joinToString(",", "[", "]") { "\"$it\"" }
