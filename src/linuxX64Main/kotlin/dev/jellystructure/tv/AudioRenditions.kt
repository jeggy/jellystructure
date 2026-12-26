package dev.jellystructure.tv

import dev.jellystructure.log.Logger
import dev.jellystructure.resolver.LanguageResolver
import dev.jellystructure.model.TrackKind
import dev.jellystructure.model.Track
import dev.jellystructure.shared.tv.AudioTrack
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Clock

/**
 * R291 (FR-R291-2, mechanism 1) — every audio track of a transcode as an HLS rendition, so a player that
 * can switch renditions changes audio without a new stream.
 *
 * Jellyfin's HLS transcode carries one audio track. This composes the master playlist Jellyfin cannot: its
 * own video variant — with the audio the transcode already carries, muxed, as the default rendition — plus
 * one `EXT-X-MEDIA TYPE=AUDIO` per other track. Only a rendition the player selects is ever fetched, so an
 * unused track costs nothing.
 *
 * **The renditions are this server's own (2026-09-26).** They used to point at Jellyfin's
 * `/Audio/{id}/main.m3u8?AudioStreamIndex=N`, and that endpoint never maps the requested track: every
 * rendition job encoded the file's default audio (measured on the Pixel 9 and in Jellyfin's ffmpeg logs;
 * its source reads `mapArgs = state.IsOutputVideo ? … : string.Empty`). So each rendition is now
 * `audio/{position}/main.m3u8` next to the master, made by [AudioRenditionJobs] from the file on this
 * server's disk with the track mapped — relative, so it resolves against the address the player already
 * uses, and under the same capability id (see below).
 *
 * The playlists are served from `GET /api/tv/stream/{id}/…` (a player cannot attach a device token to an
 * HLS fetch, so the id is the capability: 128 random bits, living as long as the ticket).
 *
 * **308 — and a ladder of video variants.** For a player that adapts (`hls_adaptive`) and a transcode that re-encodes
 * the picture, the same master also lists the video variants of [LadderPlan] (see `VideoLadder.kt`), each Jellyfin's
 * own transcode under its own play session, started by Jellyfin only when the player reads it. The audio renditions,
 * when there are any, are shared by every variant (the carried track is muxed in each).
 */
class AudioRenditions(
    /** DEB-3100 (trouble-never-reaches-the-viewer FR-2) — where a stream's composition is kept so a restart does not end the play; null = memory only. */
    private val plans: StreamPlanStore? = null,
    /** Tests only: the clock (epoch ms). */
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val fetchPlaylist: suspend (String) -> String?,
) {
    /** [streamIndex] is Jellyfin's number for the track (it numbers external streams first); [audioOrder] is the
     *  track's place among the FILE's own audio streams, the only number ffmpeg may be given (R382). */
    @Serializable
    data class Rendition(val position: Int, val streamIndex: Int, val label: String?, val language: String?, val uri: String?, val channels: Int? = null, val audioOrder: Int = position,
        /** Phase 314b — an external track's own file (a `.mka` sidecar beside the video): made from that file's first audio. */
        val sourcePath: String? = null)

    /**
     * 308 (FR-308-1/-3) — one transcode's ladder: Jellyfin's negotiated URL as the [template] every variant is made
     * from, Jellyfin's own play session (each variant's is derived from it), the top variant's bitrate, the device's
     * decode ceiling and the bitrate budget its own measurements give (null: none measured yet).
     */
    class LadderPlan(val template: String, val jellyfinPlaySessionId: String, val topBps: Long, val ceilingBps: Long?, val budgetBps: Long?) {
        // Composed once, on the first master fetch: the order and the variants never change for this stream.
        internal var composed: List<Pair<MasterVariant, String>>? = null
        internal var topMaster: String? = null
        /** DEB-3100 — how many variants the composed master listed (kept in the store: a restart forgets [composed] but must still stop their Jellyfin sessions). */
        internal var variantCount: Int = 0
    }

    private class Entry(val jellyfinMasterUrl: String, val renditions: List<Rendition>, var expiresAt: Long, val filePath: String, val durationMs: Long, val ladder: LadderPlan? = null,
                        val playSessionId: String = "", var persistedAtMs: Long = 0,
                        /** DEB-10059 (FR-7) — Night sound: every rendition is this server's filtered one; this position is the default. Null = a plain stream. */
                        val nightDefault: Int? = null) {
        // The codec the video variant's own audio is in, read from Jellyfin's master when it is first composed.
        var codec: String = "aac"
        // R291 (FR-R291-12) — the renditions are written in the video's own container.
        val fmp4: Boolean = segmentsAreFmp4(jellyfinMasterUrl)
    }

    private val mutex = Mutex()
    private val entries = mutableMapOf<String, Entry>()
    private val streamsByPlay = mutableMapOf<String, List<String>>()
    private val jobs by lazy { AudioRenditionJobs() }

    /**
     * Registers a master for one transcode; null when there is nothing to switch between (one audio
     * track, or the carried track is unknown), in which case the ticket keeps Jellyfin's own URL.
     * [jellyfinMasterUrl] is the absolute TranscodingUrl; [carriedIndex] the audio stream it carries;
     * [filePath] and [durationMs] the file on this server's disk the renditions are made from.
     *
     * 308 — [ladder] adds the video variants; [withRenditions] false (the player switches audio by restreaming, or
     * there is no file to make renditions from) registers the ladder alone. Null when neither applies.
     */
    suspend fun register(
        jellyfinPlaySessionId: String,
        jellyfinMasterUrl: String,
        audio: List<AudioTrack>,
        carriedIndex: Int?,
        expiresAt: Long,
        filePath: String,
        durationMs: Long,
        withRenditions: Boolean = true,
        ladder: LadderPlan? = null,
        /** R382 — the file's own tracks from our scan (ffprobe), to place each Jellyfin audio track in the file. */
        fileTracks: List<Track>? = null,
        /** DEB-3642 (FR-2) — the file's streams that hold no packet; [audio] has already been cut by them. */
        emptyStreams: Set<Int> = emptySet(),
        /**
         * DEB-10059 (FR-7) — Night sound: every track is this server's filtered rendition, with a URI, one-track files too; the carried
         * track is the default and Jellyfin's muxed audio is never heard. A night-sound stream never shares a job with a plain one.
         */
        nightSound: Boolean = false,
    ): String? {
        val carried = audio.indexOfFirst { it.index == carriedIndex }
        // R382 (FR-R382-2/-3) — every rendition needs its place among the file's own audio streams; no confident
        // match ⇒ no renditions (the switch then restreams, as on a player without them). Phase 314b — an external
        // track (a sidecar beside the video) is made from its own file instead, found by phase 314's naming.
        val embedded = audio.filter { !it.external }
        val embeddedOrder = if (fileTracks != null) fileAudioOrder(embedded, fileTracks, emptyStreams) else embedded.indices.toList()
        val sidecars = audio.filter { it.external }.associate { it.index to sidecarFileFor(filePath, it) }
        val order: List<Pair<Int, String?>>? = if (embeddedOrder == null || sidecars.values.any { it == null }) null else {
            var e = 0
            audio.map { a -> if (a.external) 0 to sidecars[a.index] else embeddedOrder[e++] to null }
        }
        if (withRenditions && order == null && audio.size >= 2) Logger.info("audio renditions: Jellyfin's audio tracks don't match the file's (${audio.size} vs ${fileTracks?.count { it.kind == TrackKind.AUDIO }}): none offered (R382)", "tv")
        val night = nightSound && withRenditions && order != null && audio.isNotEmpty() && durationMs > 0
        val nightDefault = if (!night) null else carried.takeIf { it >= 0 } ?: audio.indexOfFirst { it.isDefault }.coerceAtLeast(0)
        val renditions = if (night) audio.mapIndexed { pos, a ->
            Rendition(pos, a.index, a.label, a.language, "audio/$pos/main.m3u8", a.channels, order!![pos].first, order[pos].second)
        }
        else if (!withRenditions || order == null || audio.size < 2 || carriedIndex == null || durationMs <= 0 || carried < 0) emptyList()
        else audio.mapIndexed { pos, a ->
            Rendition(pos, a.index, a.label, a.language, if (pos == carried) null else "audio/$pos/main.m3u8", a.channels, order[pos].first, order[pos].second)
        }
        if (renditions.isEmpty() && ladder == null) return null
        val id = randomId()
        mutex.withLock {
            val now = clock()
            entries.entries.removeAll { it.value.expiresAt < now }
            val e = Entry(jellyfinMasterUrl, renditions, expiresAt, filePath, durationMs, ladder, jellyfinPlaySessionId, nightDefault = nightDefault)
            entries[id] = e
            streamsByPlay[jellyfinPlaySessionId] = ((streamsByPlay[jellyfinPlaySessionId] ?: emptyList()) + id).distinct()
            persist(id, e, now)
        }
        return id
    }

    /** The composed master for [id], or null when it is unknown, expired, or Jellyfin's own is unreachable. */
    suspend fun master(id: String): String? {
        val e = entry(id) ?: return null
        e.ladder?.let { return ladderMaster(id, e, it) }
        val jellyfin = fetchPlaylist(e.jellyfinMasterUrl) ?: return null
        setCodec(id, e, renditionAudioCodec(jellyfin))
        return composeMaster(jellyfin, variantBaseOf(e.jellyfinMasterUrl), e.renditions, e.nightDefault)
    }

    /** One rendition's playlist: the whole file in 3 s segments; null for an unknown id or the carried track. */
    suspend fun playlist(id: String, position: Int): String? {
        val e = entry(id) ?: return null
        if (e.renditions.getOrNull(position)?.uri == null) return null
        return renditionPlaylist(e.durationMs, e.fmp4)
    }

    /** R291 (FR-R291-12) — one fMP4 rendition's init segment; null for an MPEG-TS stream, an unknown id or the carried track. */
    suspend fun init(id: String, position: Int): ByteArray? {
        val e = entry(id)?.takeIf { it.fmp4 } ?: return null
        val r = e.renditions.getOrNull(position)?.takeIf { it.uri != null } ?: return null
        return jobs.init(jobKey(id, position, e), RenditionSource(r.sourcePath ?: e.filePath, r.audioOrder, r.channels, e.durationMs, fmp4 = true, nightSound = e.nightDefault != null), e.codec)
    }

    /**
     * DEB-3100 (trouble-never-reaches-the-viewer FR-3) — whether a segment (or, with null, the init) of [id]'s rendition [position] that could not
     * be had is worth asking again: the stream and the rendition exist, so it is the job that is late, not the URL that is wrong.
     */
    suspend fun worthRetry(id: String, position: Int, segment: Int?): Boolean {
        val e = entry(id) ?: return false
        if (e.renditions.getOrNull(position)?.uri == null) return false
        return segment == null || (segment >= 0 && segment * RENDITION_SEGMENT_MS < e.durationMs)
    }

    /** DEB-10059 (FR-7) — whether [id]'s renditions are Night sound's filtered ones. */
    suspend fun isNightSound(id: String): Boolean = mutex.withLock { entries[id]?.nightDefault != null }

    /** Whether [id]'s renditions are fMP4 (null: unknown id). */
    suspend fun isFmp4(id: String): Boolean? = entry(id)?.fmp4

    /** One segment of one rendition, made on demand; null when unknown or it could not be made in time. */
    suspend fun segment(id: String, position: Int, segment: Int): ByteArray? {
        val e = entry(id) ?: return null
        val r = e.renditions.getOrNull(position)?.takeIf { it.uri != null } ?: return null
        if (segment < 0 || segment * RENDITION_SEGMENT_MS >= e.durationMs) return null
        return jobs.segment(jobKey(id, position, e), RenditionSource(r.sourcePath ?: e.filePath, r.audioOrder, r.channels, e.durationMs, e.fmp4, nightSound = e.nightDefault != null), e.codec, segment)
    }

    /** DEB-10059 (FR-7) — a night-sound rendition's job is its own: a key no plain job of the same track has (and so its own segments). */
    private fun jobKey(id: String, position: Int, e: Entry): String = if (e.nightDefault != null) "$id:$position:night" else "$id:$position"

    /**
     * 308 (FR-308-1) — the ladder master: the top variant is Jellyfin's negotiated transcode at the ladder's top
     * bitrate, each rung below it the same URL with its own bitrate, picture box and play session; every variant's
     * `BANDWIDTH` / `RESOLUTION` / `CODECS` are the ones Jellyfin itself writes for that request (fetching a master
     * starts no encode). A rung whose master cannot be had is left out; without the top there is no master.
     */
    private suspend fun ladderMaster(id: String, e: Entry, l: LadderPlan): String? {
        val variants = l.composed ?: run {
            val topUrl = variantUrl(l.template, variantSession(l.jellyfinPlaySessionId, 0), l.topBps, null)
            val top = fetchPlaylist(topUrl) ?: return null
            val topVariant = firstVariant(top) ?: return null
            val rungs = lowerRungs(l.topBps, topVariant.height ?: 1080, l.ceilingBps)
            val lower = coroutineScope {
                rungs.mapIndexed { i, r ->
                    async {
                        val url = variantUrl(l.template, variantSession(l.jellyfinPlaySessionId, i + 1), r.videoBps, r.height)
                        fetchPlaylist(url)?.let { firstVariant(it) }?.let { it to variantBaseOf(url) }
                    }
                }.awaitAll().filterNotNull()
            }
            val all = listOf(topVariant to variantBaseOf(topUrl)) + lower
            val ordered = startOrder(all.map { it.first.bandwidth }, l.budgetBps).map { all[it] }
            l.topMaster = top
            l.composed = ordered
            l.variantCount = ordered.size
            mutex.withLock { persist(id, e, clock()) }
            ordered
        }
        val top = l.topMaster ?: return null
        setCodec(id, e, renditionAudioCodec(top))
        return composeLadderMaster(top, variantBaseOf(e.jellyfinMasterUrl), variants, e.renditions, e.nightDefault)
    }

    /**
     * Phase 180 — stop every rendition job of every stream registered under [jellyfinPlaySessionId]; returns the
     * play sessions of the ladder variants those streams composed (308), which the caller stops in Jellyfin one by
     * one — one `DELETE /Videos/ActiveEncodings` stops one job (R291's measurement).
     */
    suspend fun stopFor(jellyfinPlaySessionId: String): List<String> {
        val ids = mutex.withLock {
            // A stream the process has not met since a restart is still the play's: read it back to stop what it started (DEB-3100 FR-2).
            if (streamsByPlay[jellyfinPlaySessionId] == null) plans?.forPlay(jellyfinPlaySessionId, KIND)?.forEach { restore(it.id, clock()) }
            streamsByPlay.remove(jellyfinPlaySessionId)
        }
        plans?.deleteForPlay(jellyfinPlaySessionId, KIND)
        ids ?: return emptyList()
        ids.forEach { jobs.stopStream(it) }
        return mutex.withLock {
            ids.flatMap { id ->
                val l = entries[id]?.ladder ?: return@flatMap emptyList()
                val n = l.composed?.size ?: l.variantCount
                (0 until n).map { variantSession(l.jellyfinPlaySessionId, it) }
            }
        }
    }

    /** The stream behind [id] (from the store when this process does not know it), its ticket renewed by this read; null when unknown or expired. */
    private suspend fun entry(id: String): Entry? = mutex.withLock {
        val now = clock()
        val e = entries[id]?.let { if (it.expiresAt >= now) it else return@withLock null } ?: restore(id, now) ?: return@withLock null
        e.expiresAt = maxOf(e.expiresAt, now + StreamPlanStore.RENEW_MS)
        if (plans != null && now - e.persistedAtMs >= StreamPlanStore.TOUCH_EVERY_MS) { e.persistedAtMs = now; plans.touch(id, e.expiresAt, now) }
        e
    }

    private suspend fun setCodec(id: String, e: Entry, codec: String) {
        if (e.codec == codec) return
        e.codec = codec
        persist(id, e, clock())
    }

    // ── DEB-3100 (trouble-never-reaches-the-viewer FR-2) — the composition survives a restart ───────────────────

    @Serializable
    private class StoredLadder(val template: String, val playSessionId: String, val topBps: Long, val ceilingBps: Long? = null, val budgetBps: Long? = null, val variantCount: Int = 0)

    @Serializable
    private class StoredAudio(val playSessionId: String, val jellyfinMasterUrl: String, val renditions: List<Rendition>, val filePath: String, val durationMs: Long,
                              val ladder: StoredLadder? = null, val codec: String = "aac", val nightDefault: Int? = null)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** Called with the lock held. */
    private suspend fun persist(id: String, e: Entry, now: Long) {
        val store = plans ?: return
        e.persistedAtMs = now
        val ladder = e.ladder?.let { StoredLadder(it.template, it.jellyfinPlaySessionId, it.topBps, it.ceilingBps, it.budgetBps, it.composed?.size ?: it.variantCount) }
        val payload = runCatching { json.encodeToString(StoredAudio.serializer(), StoredAudio(e.playSessionId, e.jellyfinMasterUrl, e.renditions, e.filePath, e.durationMs, ladder, e.codec, e.nightDefault)) }.getOrNull() ?: return
        store.put(id, KIND, e.playSessionId, payload, e.expiresAt, now)
    }

    /** Called with the lock held. */
    private suspend fun restore(id: String, now: Long): Entry? {
        val row = plans?.get(id, KIND) ?: return null
        if (row.expiresAt < now) return null
        val st = runCatching { json.decodeFromString(StoredAudio.serializer(), row.payload) }.getOrNull() ?: return null
        val ladder = st.ladder?.let { LadderPlan(it.template, it.playSessionId, it.topBps, it.ceilingBps, it.budgetBps).also { l -> l.variantCount = it.variantCount } }
        val e = Entry(st.jellyfinMasterUrl, st.renditions, row.expiresAt, st.filePath, st.durationMs, ladder, st.playSessionId, nightDefault = st.nightDefault).also { it.codec = st.codec }
        entries[id] = e
        streamsByPlay[st.playSessionId] = ((streamsByPlay[st.playSessionId] ?: emptyList()) + id).distinct()
        Logger.info("audio renditions: stream $id restored from the store (DEB-3100 FR-2)", "tv")
        return e
    }

    // Phase 313 (dev review item 7) — the id is the capability: from the kernel's random source, not kotlin.random.
    private fun randomId(): String = secureHexId()

    private companion object { const val KIND = "audio" }
}


/** The directory a relative URI in Jellyfin's master resolves against: `…/videos/{id}/`. */
internal fun variantBaseOf(masterUrl: String): String = masterUrl.substringBefore('?').substringBeforeLast('/') + "/"

/**
 * The master a player reads: Jellyfin's own lines, with every relative URI made absolute against
 * [variantBase], each variant joined to the `aud` group, and one `EXT-X-MEDIA` per audio track ahead of
 * them — the carried one without a URI (it is muxed in the variant) as the only DEFAULT, the others with
 * AUTOSELECT=NO so no player swaps track on its own by the device's locale. NAME is `a{position} {label}`:
 * unique (a player merges renditions that share a NAME) and a stable key the player maps back to the
 * ticket's audio position.
 *
 * Every rendition is made in the codec the variant's own audio is in ([renditionAudioCodec], recorded by
 * [AudioRenditions.master] for [AudioRenditionJobs]).
 * An `EXT-X-MEDIA` tag has no CODECS of its own, so a player takes every rendition's format from the
 * variant's CODECS — measured on the stue TV 2026-09-26: a start that carried an AC3 track (Jellyfin copies
 * it, `ac-3`) with AAC renditions failed the first switch with Media3's *"Unable to bind a sample queue to
 * TrackGroup with MIME type audio/ac3"*. Starts whose carried track Jellyfin re-encodes (TrueHD, DTS →
 * `mp4a`) had worked only because they happened to agree.
 */
internal fun composeMaster(jellyfinMaster: String, variantBase: String, renditions: List<AudioRenditions.Rendition>, nightDefault: Int? = null): String {
    fun abs(uri: String) = absoluteUri(uri, variantBase)
    val out = StringBuilder("#EXTM3U\n")
    appendRenditions(out, renditions, nightDefault)
    for (line in jellyfinMaster.lines()) {
        when {
            line.isBlank() || line == "#EXTM3U" -> continue
            line.startsWith("#EXT-X-STREAM-INF:") -> out.append(nightStreamInf(line, nightDefault)).append(if (line.contains("AUDIO=")) "" else ",AUDIO=\"aud\"").append('\n')
            line.startsWith("#") -> out.append(Regex("URI=\"([^\"]+)\"").replace(line) { m -> "URI=\"${abs(m.groupValues[1])}\"" }).append('\n')
            else -> out.append(abs(line)).append('\n')
        }
    }
    return out.toString()
}

private fun absoluteUri(uri: String, base: String) = if (uri.startsWith("http://") || uri.startsWith("https://")) uri else base + uri.removePrefix("/")
private fun quoted(s: String) = s.replace('"', '\'').replace('\n', ' ').replace('\r', ' ')

/**
 * R291 — one `EXT-X-MEDIA` per audio track, the carried one (no URI) the only DEFAULT; see [composeMaster].
 * DEB-10059 (FR-7) — with [nightDefault], every track has a URI (this server's filtered rendition, stereo) and that position is the DEFAULT.
 */
private fun appendRenditions(out: StringBuilder, renditions: List<AudioRenditions.Rendition>, nightDefault: Int? = null) {
    for (r in renditions) {
        out.append("#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"aud\",NAME=\"").append(quoted("a${r.position} ${r.label ?: r.language ?: ""}".trim())).append('"')
        r.language?.takeIf { it.isNotBlank() }?.let { out.append(",LANGUAGE=\"").append(quoted(it)).append('"') }
        if (nightDefault != null) {
            out.append(if (r.position == nightDefault) ",DEFAULT=YES,AUTOSELECT=YES" else ",DEFAULT=NO,AUTOSELECT=NO")
            out.append(",CHANNELS=\"2\"")
            r.uri?.let { out.append(",URI=\"").append(quoted(it)).append('"') }
        }
        else if (r.uri == null) out.append(",DEFAULT=YES,AUTOSELECT=YES")
        else out.append(",DEFAULT=NO,AUTOSELECT=NO,URI=\"").append(quoted(r.uri)).append('"')
        out.append('\n')
    }
}

/**
 * DEB-10059 (FR-7) — on a night-sound master every rendition is AAC, so the variant's `CODECS` names AAC for its audio whatever Jellyfin
 * muxed: a player takes a rendition's format from the variant (R291, the AC-3 bind failure on the Stue TV), and with every rendition carrying
 * a URI the muxed audio is never one it plays. A plain master's line is untouched.
 */
internal fun nightStreamInf(line: String, nightDefault: Int?): String {
    if (nightDefault == null) return line
    return Regex("CODECS=\"([^\"]*)\"").replace(line) { m ->
        val parts = m.groupValues[1].split(',').map { it.trim() }
        val audio = setOf("mp4a.40.2", "mp4a.40.5", "mp4a.40.29", "mp4a.40.34", "mp4a.6b", "mp4a", "ac-3", "ec-3", "opus", "flac", "mp3")
        val video = parts.filter { it.lowercase() !in audio && !it.lowercase().startsWith("mp4a") }
        "CODECS=\"" + (video + "mp4a.40.2").joinToString(",") + "\""
    }
}

/**
 * 308 (FR-308-1) — the ladder master: R291's audio renditions (when there are any), the top transcode's own tags
 * other than its variants (its subtitle renditions, its version) once, then one `EXT-X-STREAM-INF` per variant in
 * [variants]' order — each Jellyfin's own line for that variant, joined to the `aud` group when there are
 * renditions — with every URI made absolute against the base its own master was fetched from.
 */
internal fun composeLadderMaster(topMaster: String, topBase: String, variants: List<Pair<MasterVariant, String>>, renditions: List<AudioRenditions.Rendition>,
                                  nightDefault: Int? = null): String {
    val out = StringBuilder("#EXTM3U\n")
    appendRenditions(out, renditions, nightDefault)
    for (line in topMaster.lines()) {
        when {
            line.isBlank() || line == "#EXTM3U" || line.startsWith("#EXT-X-STREAM-INF:") || !line.startsWith("#") -> continue
            else -> out.append(Regex("URI=\"([^\"]+)\"").replace(line) { m -> "URI=\"${absoluteUri(m.groupValues[1], topBase)}\"" }).append('\n')
        }
    }
    for ((v, base) in variants) {
        out.append(nightStreamInf(v.streamInf, nightDefault))
        if (renditions.isNotEmpty() && !v.streamInf.contains("AUDIO=")) out.append(",AUDIO=\"aud\"")
        out.append('\n').append(absoluteUri(v.uri, base)).append('\n')
    }
    return out.toString()
}

/**
 * The Jellyfin `AudioCodec` that matches the audio in the variant's CODECS — the codecs Jellyfin puts in a
 * TS segment: `mp4a.40.34` (MP3) · `mp4a` (AAC) · `ac-3` · `ec-3`. Anything else, or no audio codec at all,
 * is asked for as AAC, which is what Jellyfin re-encodes to when it cannot copy.
 */
internal fun renditionAudioCodec(jellyfinMaster: String): String {
    val codecs = Regex("CODECS=\"([^\"]*)\"").find(jellyfinMaster.lines().firstOrNull { it.startsWith("#EXT-X-STREAM-INF:") } ?: "")
        ?.groupValues?.get(1)?.split(',')?.map { it.trim().lowercase() } ?: emptyList()
    return when {
        codecs.any { it == "mp4a.40.34" || it == "mp4a.6b" } -> "mp3"
        codecs.any { it == "ac-3" } -> "ac3"
        codecs.any { it == "ec-3" } -> "eac3"
        else -> "aac"
    }
}

/**
 * R382 (FR-R382-2) — each Jellyfin audio track's place among the file's own audio streams, or null when they can't be
 * matched with confidence. Jellyfin numbers external streams first (2026-10-08: a film with three external subtitles
 * listed its embedded audio as 4 and 5, which are 1 and 2 in the file, so `-map 0:4` picked a PGS subtitle). Embedded
 * audio keeps the file's order in Jellyfin's list, so the n-th Jellyfin audio track is the file's n-th, provided the two
 * lists have the same length and agree track by track on codec and language. An external audio file (phase 314) makes
 * the lists differ, and then nothing is guessed.
 */
/**
 * Phase 314b — the sidecar file of an external [track] beside [videoPath], by phase 314's naming
 * (`<video base>.<lang>.<Stereo|Surround>.mka`), when it exists; null otherwise (no rendition is then guessed).
 */
internal fun sidecarFileFor(videoPath: String, track: AudioTrack, exists: (String) -> Boolean = { kotlinx.io.files.SystemFileSystem.exists(kotlinx.io.files.Path(it)) }): String? {
    if (videoPath.isBlank()) return null
    val codec = dev.jellystructure.filefix.normCodec(track.codec)
    val planned = dev.jellystructure.filefix.PlannedTrack(
        sourceOrder = 0, language = track.language, sourceCodec = codec, sourceChannels = track.channels, codec = codec,
        channels = track.channels ?: 2, bitrateKbps = 0, name = track.label.orEmpty(), estBytes = 0,
    )
    return dev.jellystructure.filefix.sidecarPath(videoPath, planned).takeIf(exists)
}

internal fun fileAudioOrder(jellyfin: List<AudioTrack>, file: List<Track>, emptyStreams: Set<Int> = emptySet()): List<Int>? {
    val allAudio = file.filter { it.kind == TrackKind.AUDIO }.sortedBy { it.streamIndex }
    // DEB-3642 (FR-2) — the streams that hold no packet are out of both lists; each remaining Jellyfin track still maps to
    // its place among ALL the file's audio streams, because that is what ffmpeg's `0:a:N` counts.
    val fileAudio = allAudio.withIndex().filter { it.value.streamIndex !in emptyStreams }
    val jellyfin = jellyfin.filter { it.index !in emptyStreams }
    if (fileAudio.size != jellyfin.size) return null
    for ((i, a) in jellyfin.withIndex()) {
        val f = fileAudio[i].value
        if (!sameAudioCodec(a.codec, f.codec)) return null
        // Found live 2026-10-09: Jellyfin reports a French track as `fra` (ISO 639-2/T) where the file — and so our scan —
        // tags it `fre` (639-2/B). Both name French: compare languages, not codes (every film with a French, German,
        // Dutch, Czech … track fell back to Jellyfin).
        val la = a.language?.takeIf { it.isNotBlank() }
        val lf = f.language?.takeIf { it.isNotBlank() }
        if (la != null && lf != null && !LanguageResolver.sameLanguage(la, lf)) return null
    }
    return fileAudio.map { it.index }
}

internal fun sameAudioCodec(a: String?, b: String?): Boolean {
    if (a.isNullOrBlank() || b.isNullOrBlank()) return true
    fun n(c: String) = when (val x = c.lowercase()) { "dca" -> "dts"; "e-ac-3", "ec-3" -> "eac3"; "a_aac", "mp4a" -> "aac"; else -> x }
    return n(a) == n(b)
}

/**
 * R291 (FR-R291-13, amendment 2026-10-12) — the capabilities **our own encoder** plans with: a cast receiver is
 * offered audio renditions there, whatever it declared. Our master's variants are video-only and every audio track is
 * already its own rendition, which is the one shape Shaka takes (the host measurement: beside an `AUDIO` group a
 * variant carrying muxed audio fails 3014/3018 before a frame). The receiver cannot declare this itself — at
 * negotiation time it does not know which master it will be handed — so the server decides once the plan is known.
 *
 * The **Jellyfin-path** master reads the device's own declaration instead (never this), so a cast that falls back
 * there keeps R285's restream for an audio pick. Every other device keeps exactly what it declared on both paths:
 * Media3 and hls.js tolerate the mixed shape.
 *
 * Applied to the capabilities handed to [Encoder.planFor] — on a play and on 309's prewarm alike, since the plan is
 * what `adoptPrewarm` matches on (`positions = if (caps.hlsAudioRenditions) …`: without it the job encodes the
 * carried track alone and there is no rendition to offer).
 */
internal fun withReceiverRenditions(
    deviceKind: String?, capabilities: dev.jellystructure.shared.tv.ClientCapabilities,
): dev.jellystructure.shared.tv.ClientCapabilities =
    if (deviceKind.equals("cast", ignoreCase = true) && !capabilities.hlsAudioRenditions)
        capabilities.copy(hlsAudioRenditions = true) else capabilities
