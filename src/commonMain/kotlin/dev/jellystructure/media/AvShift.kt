package dev.jellystructure.media

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * DEB-11781 (DEB-11779) — Shift audio: the pure half. What a shift job carries ([AvShiftJob]), who may be shifted and
 * what the page says about it ([AvShiftEligibility], FR-1), and the proof that a shifted copy is the same file with its
 * sound moved ([AvShiftProof], FR-4 step 2). The job that writes, measures and swaps is
 * [dev.jellystructure.media.AvShiftService]; everything it decides by rule lives here so a test can reach it without a
 * file, a shell or a sidecar.
 *
 * See specs/requirements/out-of-step-sound-is-shifted-from-the-title-page.md (and its 2027-01-01 amendment).
 */

/** One audio stream of the file as the job needs it: its `0:a:N` specifier and, for a matroska, its mkvmerge id. */
@Serializable
data class AvShiftTrack(val specifier: String, val mkvId: Int? = null)

/**
 * FR-3 — the reading a job was computed from, carried in its params: the file's size and mtime when the reading was
 * read (the job refuses if they moved), the shift, every audio stream with the ones that move, and what the copy is
 * measured with (the stored reading's track, the other tracks, and every window's start).
 */
@Serializable
data class AvShiftJob(
    val path: String,
    val size: Long,
    val mtime: Long,
    val delayMs: Long,
    val tracks: List<AvShiftTrack>,
    val moved: List<String>,
    val audio: String,
    val others: List<String> = emptyList(),
    val windowStarts: List<Double> = emptyList(),
    /** DEB-11782 (FR-7) — an Undo: [delayMs] is the file's tag total negated, the target tag is none, and there is no
     *  measurement of the copy (the reading the file had before is what it is being put back to). */
    val undo: Boolean = false,
)

/** FR-1's `shift.state`. */
object AvShiftState {
    const val AVAILABLE = "available"
    const val QUEUED = "queued"
    const val RUNNING = "running"
    const val SEEDED = "seeded"
    const val OFF = "off"
    const val UNSUPPORTED = "unsupported"
    const val REFUSED = "refused"
    const val NONE = "none"
}

/** What [AvShiftEligibility.of] answers for one file: the state, the button's label, the one sentence that says why
 *  it is not `available` (and the job's step while it is queued or running). Every word a page shows. */
data class AvShiftStatus(val state: String, val label: String? = null, val sentence: String? = null, val step: String? = null)

/** A queued or running `av_shift` job for the file, with the step line the server composes for it. */
data class AvShiftActive(val running: Boolean, val step: String)

/** FR-6 — the last `av_shift` job for this size and mtime was refused by its measurement; [on] is its date. */
data class AvShiftRefusal(val on: String, val sentence: String)

/** Everything FR-1 reads about one file. */
data class AvShiftFacts(
    val offsetMs: Long?,                 // the current reading's offset when its verdict is `offset`; null for every other verdict
    val command: String?,                // FR-317-11's command for it (null: none to give)
    val noCommandReason: String?,        // FR-317-24's sentence when there is none
    val avSyncOn: Boolean,
    val sidecarReady: Boolean,
    val seeded: Boolean,                 // SeedingGuard blocks it, qBittorrent is unreachable, or its link count is above 1
    val active: AvShiftActive? = null,
    val refusal: AvShiftRefusal? = null,
)

object AvShiftText {
    const val SEEDED = "Seeded — a torrent shares this file, so it is not changed while one holds it. The button comes back when none does."
    const val OFF = "A/V sync is off, so the shifted copy can't be measured. Turn it on in Settings → Advanced."
    const val NOT_READY = "The A/V sync sidecar isn't answering, so the shifted copy can't be measured. The button comes back when it does."
    const val NOTHING_TO_SHIFT = "This file has no out-of-step reading to shift right now."

    const val STEP_WAITING_PLAYBACK = "Waiting — something is playing"
    const val STEP_WAITING_TURN = "Waiting for its turn"
    const val STEP_WRITING = "Writing the shifted copy"
    const val STEP_CHECKING = "Checking the copy"
    const val STEP_MEASURING = "Measuring the copy"
    const val STEP_SWAPPING = "Swapping it in"

    /** `Shift audio 160 ms later` (the audio is early) or `… earlier` (it is late). */
    fun label(offsetMs: Long): String {
        val abs = if (offsetMs < 0) -offsetMs else offsetMs
        return "Shift audio $abs ms ${if (offsetMs > 0) "later" else "earlier"}"
    }

    fun refusedOffset(ms: Long): String {
        val abs = if (ms < 0) -ms else ms
        return "The shifted copy still measured $abs ms ${if (ms > 0) "early" else "late"}, so the file was left as it was."
    }

    const val REFUSED_DRIFT = "The shifted copy measured as drifting instead of in step, so the file was left as it was."

    /** FR-6 — a job's error is a *measurement* refusal (the one that locks the button), not a failure of some other step. */
    fun isMeasurementRefusal(error: String?): Boolean =
        error != null && (error.startsWith("The shifted copy still measured ") || error == REFUSED_DRIFT)

    /** FR-6's popover. [error] is the job's own refusal sentence, so the two can never say different things. */
    fun refusedPopover(on: String, error: String): String =
        "Tried on $on: ${error.replaceFirstChar { it.lowercase() }} Shifting again would do the same. This unlocks when the file changes."

    // ── DEB-11782 (FR-7) — Undo ──────────────────────────────────────────────────────────────────────────────────

    const val UNDO_LABEL = "Undo"
    const val UNDO_GONE = "The shift this Undo was computed from is no longer what the file says — look at the file again first."
    const val UNDO_NO_TRACK = "Undo needs to know which track was moved, and this file has no reading of its audio. Measure it again (↻ on the Checks card) and the button comes back."

    /** The quiet line under a shifted file: *Audio shifted 160 ms later by jellystructure*. A negative total is a shift earlier. */
    fun shiftedLine(totalMs: Long): String {
        val abs = if (totalMs < 0) -totalMs else totalMs
        return "Audio shifted $abs ms ${if (totalMs > 0) "later" else "earlier"} by jellystructure"
    }

    /** FR-7 — what a shift *earlier* cannot give back: the audio packets it dropped before 0:00, at most its own length. Null for a shift later. */
    fun undoLoss(totalMs: Long): String? =
        if (totalMs < 0) "Undo puts the sound back where it was, except the first ${-totalMs} ms, which the shift removed." else null

    fun notEnoughSpace(root: String, neededBytes: Long): String =
        "Not enough free space on $root for the shifted copy (${bytesWords(neededBytes)} needed)."

    const val FILE_CHANGED = "The file changed after it was measured — measure it again first."
    const val READING_GONE = "The reading this shift was computed from is no longer current — measure the file again first."

    fun bytesWords(bytes: Long): String {
        val gb = bytes / 1_000_000_000.0
        val tenths = kotlin.math.round(gb * 10).toLong()
        return if (gb >= 1) "${tenths / 10}.${tenths % 10} GB" else "${bytes / 1_000_000} MB"
    }
}

/** FR-1 — which files can be shifted, decided on the server from what it already stores. */
object AvShiftEligibility {
    fun of(f: AvShiftFacts): AvShiftStatus {
        val offset = f.offsetMs ?: return AvShiftStatus(AvShiftState.NONE)
        val label = AvShiftText.label(offset)
        f.active?.let { return AvShiftStatus(if (it.running) AvShiftState.RUNNING else AvShiftState.QUEUED, label, null, it.step) }
        if (!f.avSyncOn) return AvShiftStatus(AvShiftState.OFF, label, AvShiftText.OFF)
        if (!f.sidecarReady) return AvShiftStatus(AvShiftState.OFF, label, AvShiftText.NOT_READY)
        if (f.command == null) return AvShiftStatus(AvShiftState.UNSUPPORTED, label, f.noCommandReason ?: AvSyncAdvice.NO_COMMAND_CONTAINER)
        if (f.seeded) return AvShiftStatus(AvShiftState.SEEDED, label, AvShiftText.SEEDED)
        f.refusal?.let { return AvShiftStatus(AvShiftState.REFUSED, label, AvShiftText.refusedPopover(it.on, it.sentence)) }
        return AvShiftStatus(AvShiftState.AVAILABLE, label)
    }

    /**
     * DEB-11782 (FR-7) — one file's Undo. A queued or running job of the file comes first (a shift and an Undo share the file's
     * one dedupe key, so they cannot both be on their way); then [unsupported], the one sentence that says why there is no command
     * to move the sound back; then seeding (a torrent's file is never rewritten, FR-8); else `available`. A shift's measurement is
     * not part of an Undo, so A/V sync being off or its sidecar being down does not keep it from running.
     */
    fun undo(totalMs: Long, unsupported: String?, seeded: Boolean, active: AvShiftActive?): AvShiftStatus {
        val label = AvShiftText.UNDO_LABEL
        active?.let { return AvShiftStatus(if (it.running) AvShiftState.RUNNING else AvShiftState.QUEUED, label, null, it.step) }
        if (unsupported != null) return AvShiftStatus(AvShiftState.UNSUPPORTED, label, unsupported)
        if (seeded) return AvShiftStatus(AvShiftState.SEEDED, label, AvShiftText.SEEDED)
        return AvShiftStatus(AvShiftState.AVAILABLE, label)
    }

    /** FR-2 — the line under *Shift all (N)*: the flagged files that are not `available` and are not already on their
     *  way, counted by reason (*2 seeded · 1 MKV and MP4 only*). Null when there are none. */
    fun skippedLine(statuses: List<AvShiftStatus>): String? {
        val parts = buildList {
            val seeded = statuses.count { it.state == AvShiftState.SEEDED }
            val container = statuses.count { it.state == AvShiftState.UNSUPPORTED && it.sentence == AvSyncAdvice.NO_COMMAND_CONTAINER }
            val ids = statuses.count { it.state == AvShiftState.UNSUPPORTED && it.sentence != AvSyncAdvice.NO_COMMAND_CONTAINER }
            val refused = statuses.count { it.state == AvShiftState.REFUSED }
            if (seeded > 0) add("$seeded seeded")
            if (container > 0) add("$container MKV and MP4 only")
            if (ids > 0) add("$ids with no track numbers read")
            if (refused > 0) add("$refused refused")
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }
}

// ── FR-4 step 2 — the proof ────────────────────────────────────────────────────────────────────────────────────────

/** One stream as the proof compares it: kind, codec, language, title and the two flags a player reads. */
data class AvStream(
    val index: Int,
    val type: String,
    val codec: String?,
    val language: String?,
    val title: String?,
    val isDefault: Boolean,
    val isForced: Boolean,
)

/** One stream's packets in file order as two primitive arrays — a feature film's packets run to hundreds of thousands,
 *  and the proof holds two files of them. [hashes] are the first 64 bits of each packet's SHA-256. */
class AvPacketList {
    var size = 0
        private set
    var times = LongArray(256)
        private set
    var hashes = LongArray(256)
        private set

    fun add(ms: Long, hash: Long) {
        if (size == times.size) { times = times.copyOf(size * 2); hashes = hashes.copyOf(size * 2) }
        times[size] = ms; hashes[size] = hash; size++
    }
}

/** A file as the proof reads it: its streams, every stream's packets, and the value of its shift tag (null = absent). */
class AvProbed(val streams: List<AvStream>, val packets: Map<Int, AvPacketList>, val tag: Long?)

object AvShiftProof {
    /** Milliseconds two timestamps of the same packet may differ by. Measured 2027-01-01 (the amendment): mkvmerge
     *  re-times AAC frames to its millisecond grid, so a track it did not move still reads −2…0 ms. */
    const val TOLERANCE_MS = 2L

    /** One frame's worth, for the picture's own length: a 24 fps frame is 41.7 ms, and nothing here is slower. */
    const val FRAME_MS = 42L

    /** FR-4 step 1 — the name of the tag the commands write, read case-insensitively (a container may change case). */
    val TAG_NAME = AvSyncAdvice.TAG

    /** `ffprobe -show_packets`, one CSV line per packet (`stream_index,pts_time,dts_time,data_hash`). The hash is `SHA256:<hex>`. */
    fun packetsCommand(path: String): String =
        "nice -n 19 ionice -c3 ffprobe -v error -show_entries packet=stream_index,pts_time,dts_time,data_hash -show_data_hash SHA256 -of csv=p=0 ${q(path)} 2>/dev/null"

    /** The file's streams and format tags as one JSON document. */
    fun probeCommand(path: String): String = "ffprobe -v error -print_format json -show_streams -show_format ${q(path)}"

    private fun q(s: String) = "'${s.replace("'", "'\\''")}'"

    /** Adds one `packetsCommand` line to [into]; false for a line that is not a packet. */
    fun addPacketLine(line: String, into: MutableMap<Int, AvPacketList>): Boolean {
        val parts = line.trim().split(',')
        if (parts.size < 3) return false
        val stream = parts[0].toIntOrNull() ?: return false
        val ms = timeMs(parts[1]) ?: timeMs(parts[2]) ?: return false
        val hash = hashOf(parts.last())
        into.getOrPut(stream) { AvPacketList() }.add(ms, hash)
        return true
    }

    /** `0.160000` → 160, `-0.023220` → −23, `N/A` → null. */
    fun timeMs(s: String): Long? {
        val d = s.trim().toDoubleOrNull() ?: return null
        return kotlin.math.round(d * 1000.0).toLong()
    }

    /** The first 64 bits of `SHA256:<hex>`; 0 when the packet has no hash (which never equals a real one's 2⁻⁶⁴ chance). */
    fun hashOf(s: String): Long {
        val hex = s.trim().removePrefix("SHA256:")
        if (hex.length < 16) return 0L
        return hex.substring(0, 16).toULongOrNull(16)?.toLong() ?: 0L
    }

    /** The streams and the tag out of [probeCommand]'s JSON; null when it is not readable. */
    fun parseProbe(json: String): Pair<List<AvStream>, Long?>? {
        val root = runCatching { Json.parseToJsonElement(json).jsonObject }.getOrNull() ?: return null
        val streams = root["streams"]?.jsonArray?.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val tags = o["tags"] as? JsonObject
            val disposition = o["disposition"] as? JsonObject
            fun tag(name: String) = tags?.entries?.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.jsonPrimitive?.contentOrNull
            fun flag(name: String) = (disposition?.get(name) as? JsonPrimitive)?.let { it.intOrNull == 1 || it.booleanOrNull == true } ?: false
            AvStream(
                index = (o["index"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null,
                type = (o["codec_type"] as? JsonPrimitive)?.contentOrNull ?: "",
                codec = (o["codec_name"] as? JsonPrimitive)?.contentOrNull,
                language = tag("language")?.takeIf { it != "und" },
                title = tag("title"),
                isDefault = flag("default"), isForced = flag("forced"),
            )
        } ?: return null
        val formatTags = (root["format"] as? JsonObject)?.get("tags") as? JsonObject
        val tag = formatTags?.entries?.firstOrNull { it.key.equals(TAG_NAME, ignoreCase = true) }?.value?.jsonPrimitive?.contentOrNull
            ?.trim()?.removePrefix("+")?.toLongOrNull()
        return streams to tag
    }

    /** The shift tag's value out of [probeCommand]'s or [tagCommand]'s JSON: 0 when the file carries none, null when the
     *  document is not readable. */
    fun tagOf(json: String): Long? {
        val root = runCatching { Json.parseToJsonElement(json).jsonObject }.getOrNull() ?: return null
        val formatTags = (root["format"] as? JsonObject)?.get("tags") as? JsonObject
        return formatTags?.entries?.firstOrNull { it.key.equals(TAG_NAME, ignoreCase = true) }?.value?.jsonPrimitive?.contentOrNull
            ?.trim()?.removePrefix("+")?.toLongOrNull() ?: 0L
    }

    /** The container's tags only — what the check reads beside its duration. */
    fun tagCommand(path: String): String = "ffprobe -v error -print_format json -show_entries format_tags ${q(path)} 2>/dev/null"

    /** The ffprobe stream indexes of the audio tracks named by [specifiers] (`0:a:N`: the N-th audio stream in file order). */
    fun streamIndexesOf(streams: List<AvStream>, specifiers: Collection<String>): Set<Int> {
        val audio = streams.filter { it.type == "audio" }
        return specifiers.mapNotNull { spec -> spec.substringAfterLast(':').toIntOrNull()?.let { audio.getOrNull(it)?.index } }.toSet()
    }

    /**
     * FR-4 step 2 — is [copy] [original] with the streams in [moved] later by [shiftMs] (earlier when negative)?
     * Null when it is; otherwise the one sentence that says what failed. [expectedTag] is the total the tag must read
     * (0 = no tag, or a 0).
     *
     * - the same streams in the same order with the same codec, language, title and flags;
     * - every packet of an unmoved stream: same payload hash, same timestamp within [TOLERANCE_MS];
     * - every packet of a moved stream: same payload hash, timestamp moved by [shiftMs] within [TOLERANCE_MS]; for a
     *   shift earlier, the leading packets whose new timestamp is below zero may be missing, and only those;
     * - the picture's own length within a frame of the original's (the video stream's, not the container's).
     */
    fun check(original: AvProbed, copy: AvProbed, moved: Set<Int>, shiftMs: Long, expectedTag: Long): String? {
        fun no(why: String) = "The shifted copy did not match the original ($why), so the file was left as it was."
        if (original.streams.size != copy.streams.size) return no("it has ${copy.streams.size} streams, the original ${original.streams.size}")
        for ((a, b) in original.streams.zip(copy.streams)) {
            if (a != b.copy(index = a.index) || a.index != b.index) return no("stream ${a.index} differs: ${a.type} ${a.codec ?: "?"}${a.language?.let { " $it" } ?: ""}")
        }
        if (moved.isEmpty()) return no("no track was named to move")
        for (s in original.streams) {
            val from = original.packets[s.index]; val to = copy.packets[s.index]
            val name = "${s.type} stream ${s.index}"
            if (from == null || from.size == 0) { if (to != null && to.size > 0) return no("$name gained packets"); continue }
            if (to == null) return no("$name has no packets")
            val shift = if (s.index in moved) shiftMs else 0L
            // FR-4 step 2 — the packets a shift earlier may lose are the leading ones whose new time is below zero.
            var allowedMissing = 0
            if (shift < 0) while (allowedMissing < from.size && from.times[allowedMissing] + shift < TOLERANCE_MS) allowedMissing++
            val missing = from.size - to.size
            if (missing < 0 || missing > allowedMissing) {
                return no("$name has ${to.size} packets, the original ${from.size}")
            }
            for (i in 0 until to.size) {
                val j = i + missing
                if (from.hashes[j] != to.hashes[i]) return no("$name's packet ${j + 1} differs")
                val delta = to.times[i] - (from.times[j] + shift)
                if (delta > TOLERANCE_MS || delta < -TOLERANCE_MS) return no("$name's packet ${j + 1} is ${to.times[i] - from.times[j]} ms from where it was, not $shift")
            }
            if (s.type == "video" && from.size > 1 && to.size > 1) {
                val was = from.times[from.size - 1] - from.times[0]
                val now = to.times[to.size - 1] - to.times[0]
                if (kotlin.math.abs(now - was) > FRAME_MS) return no("the picture is ${now - was} ms different in length")
            }
        }
        if ((copy.tag ?: 0L) != expectedTag) return no("its tag reads ${copy.tag ?: 0} where $expectedTag belongs")
        return null
    }
}
