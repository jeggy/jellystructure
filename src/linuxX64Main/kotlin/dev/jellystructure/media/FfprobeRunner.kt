package dev.jellystructure.media

import dev.jellystructure.log.Logger
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toKString
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import platform.posix.fgets
import platform.posix.pclose
import platform.posix.popen

@Serializable
private data class FfprobeOutput(
    val streams: List<FfprobeStream> = emptyList(),
    // Phase 185 (FR-185-3) — the floor rung of the video-bitrate ladder. Needs `-show_format` added to
    // the probe command below; absent (pre-Phase-185 command output) parses to the default empty object.
    val format: FfprobeFormat = FfprobeFormat(),
)

@Serializable
private data class FfprobeStream(
    val index: Int,
    @SerialName("codec_name") val codecName: String = "unknown",
    @SerialName("codec_type") val codecType: String = "unknown",
    val disposition: FfprobeDisposition = FfprobeDisposition(),
    // Phase 185 — was a typed FfprobeTags(language, title); widened to a raw string map so the
    // video-bitrate ladder can prefix-match `BPS`/`BPS-eng` (both spellings occur live — 19 vs 4 in a
    // 25-file matroska sample), which `@SerialName` cannot express. `language`/`title` are read via the
    // same map now (see the map-index reads below); real values, never a collision risk (ffprobe emits
    // lowercase "language"/"title" keys, distinct from any BPS spelling by construction).
    val tags: Map<String, String> = emptyMap(),
    // R187 (Quality facet) — only present on the video stream.
    val width: Int? = null,
    val height: Int? = null,
    @SerialName("color_transfer") val colorTransfer: String? = null,
    // Phase 185 (FR-185-3) — rung 1 of the video-bitrate ladder. A JSON string in ffprobe's own output
    // (`"bit_rate":"9000000"`), even though it's numeric — parse with toLongOrNull(), never toInt()
    // directly. `null` for two thirds of this library's video streams (matroska routinely omits it).
    @SerialName("bit_rate") val bitRate: String? = null,
    // Phase 255 (FR-255-1, dev review item 1) — the one JSON field this DTO used to drop: the stream's own
    // declared length in seconds (a string, like every ffprobe number). MP4 carries it per stream; matroska
    // usually carries the `DURATION` tag instead, which `tags` already holds.
    val duration: String? = null,
    // DEB-10765 (DEB-10754 FR-2) — an audio stream's channel count, the third part of an audio edition's fingerprint.
    val channels: Int? = null,
)

@Serializable
private data class FfprobeDisposition(
    val default: Int = 0,
    val forced: Int = 0,
    @SerialName("attached_pic") val attachedPic: Int = 0,   // DEB-10571 (FR-144-A1)
)

@Serializable
private data class FfprobeFormat(
    @SerialName("bit_rate") val bitRate: String? = null,
    // Phase 222 (FR-222-3) — the file's length, a JSON string of seconds ("2612.480000"); already in
    // every probe's output since `-show_format` landed for phase 185, just never read until now.
    val duration: String? = null,
    // DEB-11095 (FR-1) — the container's tags (`creation_time`, `com.apple.quicktime.creationdate`, `date`), in the same output.
    val tags: Map<String, String> = emptyMap(),
)

/**
 * Phase 185 (FR-185-3) — the video-bitrate ladder, first hit wins. Matroska stores no per-stream
 * bitrate for most releases, so `streams[].bit_rate` alone leaves `streams[].bit_rate` null for ~67% of
 * this library's video streams — including exactly the heavy 4K REMUXes this phase exists for. Verified
 * live against a 25-30 file sample of this library (2026-09-02): rung 1 (stream) ~33%, rung 2 (tag)
 * ~50%, rung 3 (format floor) ~17%, none 0%.
 *
 * Rung 3 (`format.bit_rate`) includes audio/subtitle overhead, so it over-states the true video bitrate
 * — accepted deliberately: on a heavy file the video dominates, and over-estimating here can only make
 * Phase 185's slow-start note fire slightly early, never suppress a real one.
 */
private fun videoBitrateOf(stream: FfprobeStream, format: FfprobeFormat): Pair<Int, String>? {
    stream.bitRate?.toLongOrNull()?.let { return it.toInt() to "stream" }
    stream.tags.entries.firstOrNull { it.key.startsWith("BPS", ignoreCase = true) }
        ?.value?.toLongOrNull()?.let { return it.toInt() to "tag" }
    format.bitRate?.toLongOrNull()?.let { return it.toInt() to "format" }
    return null
}

/** Phase 149: one chapter marker's start/end offset within a file, in whole milliseconds. [title] is
 *  the chapter's own free-text name when the container has one (Phase 150: some rips literally name a
 *  chapter "Credits"/"Recap" — previously discarded here, now the input to chapter-title pattern
 *  matching, see `SegmentDetection.kt`). */
@Serializable
data class ChapterMarker(val startMs: Long, val endMs: Long, val title: String? = null)

@Serializable
private data class FfprobeChaptersOutput(
    val chapters: List<FfprobeChapterEntry> = emptyList(),
)

@Serializable
private data class FfprobeChapterEntry(
    @SerialName("start_time") val startTime: String = "0",
    @SerialName("end_time") val endTime: String = "0",
    val tags: FfprobeChapterTags = FfprobeChapterTags(),
)

@Serializable
private data class FfprobeChapterTags(
    val title: String? = null,
)

private val json = Json { ignoreUnknownKeys = true }

/** Phase 128: why a file's track probe came back the way it did — surfaced to the operator instead of
 *  silently collapsing every failure mode into an empty track list (which used to read as "no audio",
 *  masking a corrupt/unreadable file or a missing ffprobe binary). */
enum class ProbeStatus { OK, NO_AUDIO, CORRUPT, UNREADABLE, PROBE_MISSING, UNKNOWN }

/** [managed] defaults false — `FfprobeRunner` has no Sonarr/Radarr knowledge; the route handler that
 *  knows the item's `*arr` status fills it in via `.copy(managed = ...)`. */
@Serializable
data class ProbeDiagnosis(
    val status: ProbeStatus,
    val detail: String,
    val streamCounts: Map<TrackKind, Int> = emptyMap(),
    val managed: Boolean = false,
)

private const val DIAGNOSE_LOG_MARK = "@@ffprobe-log@@"

/**
 * DEB-11736 (FR-4) — the diagnosis from ffprobe's [stdout] (the JSON) and its [log] (stderr). A stdout that
 * parses wins whatever the log says: a readable file is `OK`, or `NO_AUDIO` with no audio stream. Only a
 * stdout that does not parse is classified from the log text, and an `UNKNOWN`'s detail is the first log
 * line that is not the `Input #…` stream summary.
 */
internal fun classifyProbeOutput(stdout: String, log: String): ProbeDiagnosis {
    val parsed = runCatching { json.decodeFromString(FfprobeOutput.serializer(), stdout) }.getOrNull()
    if (parsed != null) {
        val counts = parsed.streams.groupingBy {
            when (it.codecType) {
                "audio" -> TrackKind.AUDIO
                "subtitle" -> TrackKind.SUBTITLE
                "video" -> TrackKind.VIDEO
                else -> TrackKind.DATA
            }
        }.eachCount()
        val status = if ((counts[TrackKind.AUDIO] ?: 0) > 0) ProbeStatus.OK else ProbeStatus.NO_AUDIO
        return ProbeDiagnosis(status, "Parsed ${parsed.streams.size} stream(s)", counts)
    }
    val text = log + "\n" + stdout
    val status = when {
        text.contains("No such file or directory") || text.contains("Permission denied") -> ProbeStatus.UNREADABLE
        text.contains("moov atom not found") || text.contains("Invalid data found") || text.contains("Invalid NAL") -> ProbeStatus.CORRUPT
        text.contains("ffprobe: not found") || text.contains("command not found") -> ProbeStatus.PROBE_MISSING
        else -> ProbeStatus.UNKNOWN
    }
    val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
    val detail = lines.firstOrNull { !it.startsWith("Input #") } ?: lines.firstOrNull() ?: "ffprobe produced no output"
    return ProbeDiagnosis(status, detail)
}

object FfprobeRunner {
    suspend fun probe(filePath: String): List<Track> = probeChecked(filePath).tracks

    /**
     * DEB-8897 (FR-2.2) — [probe], and whether ffprobe failed outright (no output, or output that did not parse). A failed probe is not "a file
     * with no tracks": the hourly pass stores nothing for it and tries again, where a file ffprobe read that holds no audio is stored as such.
     */
    suspend fun probeChecked(filePath: String): ProbedTracks {
        val escaped = filePath.replace("'", "'\\''")
        // Phase 185 (FR-185-3) — `-show_format` added for the video-bitrate ladder's rung-3 floor.
        val command = "ffprobe -v quiet -print_format json -show_streams -show_format '$escaped' 2>/dev/null"
        var failed = false
        val output = runCommand(command) ?: run {
            Logger.warn("ffprobe returned no output for: $filePath")
            return ProbedTracks(emptyList(), failed = true)
        }
        var formatTags = emptyMap<String, String>()
        val result = runCatching {
            val probe = json.decodeFromString(FfprobeOutput.serializer(), output)
            formatTags = probe.format.tags
            val typeCounters = mutableMapOf<String, Int>()
            probe.streams.map { stream ->
                val typeChar = when (stream.codecType) {
                    "audio" -> "a"
                    "subtitle" -> "s"
                    "video" -> "v"
                    else -> "d"
                }
                val typeIndex = typeCounters[stream.codecType] ?: 0
                typeCounters[stream.codecType] = typeIndex + 1
                val kind = when (stream.codecType) {
                    "audio" -> TrackKind.AUDIO
                    "subtitle" -> TrackKind.SUBTITLE
                    "video" -> TrackKind.VIDEO
                    else -> TrackKind.DATA
                }
                // Treat "und" (undetermined) and blank as untagged
                val lang = stream.tags["language"]
                    ?.takeIf { it.isNotBlank() && it != "und" }
                // R187 (Quality facet) — HDR vs SDR only; color_transfer values per ITU-T H.273.
                val videoRange = if (kind == TrackKind.VIDEO) {
                    if (stream.colorTransfer in setOf("smpte2084", "arib-std-b67")) "HDR" else "SDR"
                } else null
                // Phase 185 (FR-185-3) — video streams only; the ladder needs the file-level `format`
                // block too (rung 3), which every stream shares.
                val bitrateResult = if (kind == TrackKind.VIDEO) videoBitrateOf(stream, probe.format) else null
                Track(
                    streamIndex = stream.index,
                    specifier = "0:$typeChar:$typeIndex",
                    kind = kind,
                    codec = stream.codecName,
                    language = lang,
                    title = stream.tags["title"]?.takeIf { it.isNotBlank() },
                    default = stream.disposition.default != 0,
                    forced = stream.disposition.forced != 0,
                    attachedPic = if (kind == TrackKind.VIDEO) stream.disposition.attachedPic != 0 else null,   // DEB-10571 (FR-144-A1)
                    channels = if (kind == TrackKind.AUDIO) stream.channels?.takeIf { it > 0 } else null,   // DEB-10765 (FR-2)
                    width = if (kind == TrackKind.VIDEO) stream.width else null,
                    height = if (kind == TrackKind.VIDEO) stream.height else null,
                    videoRange = videoRange,
                    videoBitrate = bitrateResult?.first,
                    videoBitrateSource = bitrateResult?.second,
                    durationMs = if (kind == TrackKind.VIDEO) probe.format.duration?.toDoubleOrNull()?.takeIf { it > 0 }?.let { (it * 1000).toLong() } else null,
                    // Phase 255 (FR-255-1) — the stream's own hint: `DURATION`/`DURATION-eng` tag first, then
                    // `streams[].duration`. A hint only; TrackCoverage never treats it as evidence.
                    streamDurationMs = if (kind == TrackKind.AUDIO || kind == TrackKind.VIDEO)
                        TrackCoverage.parseDurationHint(stream.tags.entries.firstOrNull { it.key.equals("DURATION", true) || it.key.startsWith("DURATION-", true) }?.value, stream.duration)
                    else null,
                )
            }
        }
        if (result.isFailure) { failed = true; Logger.warn("Failed to parse ffprobe output for $filePath: ${result.exceptionOrNull()?.message}") }
        val embeddedTracks = result.getOrElse { emptyList() }
        // Phase 200 (FR-200-1) — ffprobe only ever sees the container; a subtitle file sitting beside
        // the video is invisible to it. Merged here (the one place every caller — scan, re-probe,
        // per-track edit refresh — already gets its track list from) so the catalog and the player
        // picker (which reads Jellyfin's MediaStreams, external tracks included) stop disagreeing.
        val sidecars = runCatching {
            SidecarSubtitleScanner.discover(filePath, startStreamIndex = (embeddedTracks.maxOfOrNull { it.streamIndex } ?: -1) + 1)
        }.getOrDefault(emptyList())
        return ProbedTracks(embeddedTracks + sidecars, failed, formatTags)
    }

    /**
     * Phase 128 — a diagnostic probe that keeps ffprobe's stderr (unlike [probe]'s `2>/dev/null` on the
     * scan hot path) so a corrupt/unreadable file or a missing ffprobe binary is distinguishable from a
     * genuinely audio-less container instead of collapsing into the same empty track list.
     *
     * DEB-11736 (FR-4) — stdout and stderr are kept apart: ffprobe writes its `Input #0, …` summary to
     * stderr even under `-hide_banner`, and `2>&1` used to put it in front of the JSON, so every readable
     * file failed to parse and came out `UNKNOWN`. The shell prints stdout, then [DIAGNOSE_LOG_MARK], then
     * stderr; [classifyProbeOutput] takes the two halves.
     */
    suspend fun diagnose(filePath: String): ProbeDiagnosis {
        if (!SystemFileSystem.exists(Path(filePath))) {
            return ProbeDiagnosis(ProbeStatus.UNREADABLE, "File not found: $filePath")
        }
        val escaped = filePath.replace("'", "'\\''")
        val command = "{ err=\$(ffprobe -hide_banner -show_streams -print_format json '$escaped' 2>&1 1>&3); } 3>&1; " +
            "printf '\\n$DIAGNOSE_LOG_MARK\\n%s' \"\$err\""
        val output = runCommand(command)
            ?: return ProbeDiagnosis(ProbeStatus.UNKNOWN, "ffprobe produced no output")
        return classifyProbeOutput(output.substringBefore(DIAGNOSE_LOG_MARK), output.substringAfter(DIAGNOSE_LOG_MARK, ""))
    }

    /**
     * Phase 149: a multi-episode file's chapter markers (only meaningful when the caller already knows
     * the file contains N>1 episodes — a separate ffprobe invocation from [probe], since chapters are
     * rare and this would otherwise add a process spawn to every single-episode scan). Returns an empty
     * list when the container has no chapters or the read fails — the caller treats that as "no usable
     * chapters," never an error.
     */
    suspend fun chapters(filePath: String): List<ChapterMarker> {
        val escaped = filePath.replace("'", "'\\''")
        val command = "ffprobe -v quiet -print_format json -show_chapters '$escaped' 2>/dev/null"
        val output = runCommand(command) ?: return emptyList()
        val result = runCatching {
            json.decodeFromString(FfprobeChaptersOutput.serializer(), output).chapters.map { ch ->
                val startSec = ch.startTime.toDoubleOrNull() ?: 0.0
                val endSec = ch.endTime.toDoubleOrNull() ?: 0.0
                ChapterMarker(
                    startMs = (startSec * 1000).toLong(),
                    endMs = (endSec * 1000).toLong(),
                    title = ch.tags.title?.takeIf { it.isNotBlank() },
                )
            }
        }
        if (result.isFailure) Logger.warn("Failed to parse ffprobe chapters for $filePath: ${result.exceptionOrNull()?.message}")
        return result.getOrElse { emptyList() }
    }

    /**
     * Phase 222 (FR-222-2) — the media time of the keyframe ffmpeg will actually start from for an input
     * seek to [atSec] with stream copy: the first video packet after seeking there, which is the keyframe
     * at or before it (ffprobe's `-read_intervals` seek is the same demuxer seek ffmpeg's `-ss` makes).
     * Bounded — one seek, one packet, ~90 ms on a local file. Null when ffprobe cannot say (no video
     * stream, unreadable file); the caller must then say so rather than guess. [atSec] ≤ 0 is 0 by
     * definition: a stream from the start starts at the start.
     */
    suspend fun keyframeAtOrBefore(filePath: String, atSec: Double): Double? {
        if (atSec <= 0) return 0.0
        val escaped = filePath.replace("'", "'\\''")
        val ms = (atSec * 1000).toLong()
        val at = "${ms / 1000}.${(ms % 1000).toString().padStart(3, '0')}"
        val out = runCommand("ffprobe -v error -select_streams v:0 -show_entries packet=pts_time,flags -read_intervals '$at%+#1' -of csv=p=0 '$escaped' 2>/dev/null")
            ?: return null
        return parseKeyframeLine(out)
    }

    /** R131: media duration in seconds, or null if unknown — used to pick a screen-grab timestamp. */
    suspend fun duration(filePath: String): Double? {
        val escaped = filePath.replace("'", "'\\''")
        return runCommand("ffprobe -v error -show_entries format=duration -of default=noprint_wrappers=1:nokey=1 '$escaped' 2>/dev/null")
            ?.trim()?.toDoubleOrNull()
    }

    // Phase 118 (FR C.3) — shared ProcessGate on top of Screengrabber's own Semaphore(2). No bare
    // `return` inside the gated block — ProcessGate.withPermit's lambda isn't inline, so a non-local
    // return isn't allowed there; a nullable pipe + if/else avoids it.
    @OptIn(ExperimentalForeignApi::class)
    private suspend fun runCommand(command: String): String? = dev.jellystructure.ops.ProcessGate.withPermit {
        memScoped {
            val pipe = popen(command, "r")
            if (pipe == null) {
                null
            } else {
                val result = StringBuilder()
                val bufSize = 8192
                val buffer = allocArray<ByteVar>(bufSize)
                try {
                    while (fgets(buffer, bufSize, pipe) != null) {
                        result.append(buffer.toKString())
                    }
                } finally {
                    pclose(pipe)
                }
                result.toString().takeIf { it.isNotBlank() }
            }
        }
    }
}

/** Phase 222 — the first `pts_time,flags` line of a `-read_intervals` probe: `300.000000,K__`. Null for
 *  an empty answer or an `N/A` timestamp. The flags are not required to carry `K` — after a demuxer
 *  seek the first packet returned IS where a copy stream starts, keyframe or not. */
internal fun parseKeyframeLine(out: String): Double? =
    out.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
        ?.substringBefore(',')?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
