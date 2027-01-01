package dev.jellystructure.media

import dev.jellystructure.OutboundHttp
import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.File_av_sync
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.filefix.FileFixCommands
import dev.jellystructure.log.Logger
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import dev.jellystructure.nowEpochSec
import dev.jellystructure.resolver.LanguageResolver
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Phase 317 (FR-317-7, 255's [TrackCoverageFlags]) — the process-wide handle Triage and the Library
 * filter read. [revision] bumps on every stored finding AND whenever the library's zero moves, so a count
 * cached against the library version alone cannot outlive either.
 */
object AvSyncFlags {
    var service: AvSyncService? = null
    private val rev = kotlin.concurrent.AtomicInt(0)
    val revision: Int get() = rev.value
    internal fun bump() { rev.incrementAndGet() }

    /** Currently-flagged paths with their reading (`null` = no service wired or the check is off — never
     *  an empty map pretending "clean"). */
    fun flaggedOrNull(): Map<String, AvSyncReading>? = service?.takeIf { it.enabled() }?.flaggedPaths()

    const val TYPE_AV_OFFSET = "av_offset"
    const val TYPE_AV_DRIFT = "av_drift"
    /** FR-317-9 — the *Since your last visit* record for a file newly found out of step. */
    const val HISTORY_ACTION = "av_sync_found"
}

/** FR-317-2 — the sidecar's `/health`. */
@Serializable
data class AvSyncHealthDto(
    val ok: Boolean = false,
    val gpu: String = "",
    @SerialName("vram_total_gb") val vramTotalGb: Double = 0.0,
    val model: String = "",
    val busy: Boolean = false,
    /** FR-317-28 (the 2026-10-13 fourth amendment) — whole seconds since the current measurement took the
     *  sidecar's lock, `0` when idle. **Absent is unknown, never zero**: an older sidecar image against a
     *  newer backend is the normal deployment order here, and a `null` there must not read as *idle*. */
    @SerialName("busy_for_s") val busyForS: Int? = null,
)

/** FR-317-2 — the sidecar's `/stat`: the mount check's whole answer. */
@Serializable
data class AvSyncStatDto(val exists: Boolean = false, val size: Long = 0)

/** FR-317-13 — what the Settings card says, in the server's own words. */
@Serializable
data class AvSyncSettingsDto(
    val enabled: Boolean,
    val reachable: Boolean,
    val status: String,
    val model: String = "",
    /** Library roots the sidecar cannot see, as the operator would have to fix them. */
    @SerialName("unseen_roots") val unseenRoots: List<String> = emptyList(),
)

/** FR-317-10 — one window as the title page's folded evidence shows it. */
@Serializable
data class AvSyncWindowDto(
    @SerialName("at_ms") val atMs: Long,
    @SerialName("offset_ms") val offsetMs: Long?,
    val conf: Double,
    val frames: Int,
    val confident: Boolean,
)

/** FR-317-10 — one flagged (or skipped) file of a title. */
@Serializable
data class AvSyncFileDto(
    val path: String,
    val state: String,
    @SerialName("offset_ms") val offsetMs: Long? = null,
    @SerialName("drift_from_ms") val driftFromMs: Long? = null,
    @SerialName("drift_to_ms") val driftToMs: Long? = null,
    @SerialName("drift_from_ms_at") val driftFromMsAt: Long? = null,
    @SerialName("drift_to_ms_at") val driftToMsAt: Long? = null,
    val reason: String? = null,
    @SerialName("reason_label") val reasonLabel: String? = null,
    @SerialName("checked_at") val checkedAt: Long? = null,
    val season: Int? = null,
    /** The measured track's specifier, its own stream index (what the Tracks tab's rows carry) and the
     *  mark its row gets (*160 ms early*). */
    val audio: String? = null,
    @SerialName("audio_stream_index") val audioStreamIndex: Int? = null,
    @SerialName("audio_mark") val audioMark: String? = null,
    val what: String? = null,
    val experience: String? = null,
    val who: String? = null,
    val suggestion: String? = null,
    val command: String? = null,
    /** FR-317-24 — the one sentence that says why there is no command, where there is none to give.
     *  Additive and nullable: a reader that does not know the field is unaffected. */
    @SerialName("no_command_reason") val noCommandReason: String? = null,
    val shifted: List<String> = emptyList(),
    val left: List<String> = emptyList(),
    val windows: List<AvSyncWindowDto> = emptyList(),
    /** DEB-11781 (FR-1) — whether this file can be shifted from the page, and every word the button and its line say.
     *  Additive; only the admin reads it. */
    val shift: AvShiftDto? = null,
    /** DEB-11782 (FR-7) — the quiet *Audio shifted N ms later by jellystructure* line and its Undo, when the file carries the tag. */
    val undo: AvUndoDto? = null,
)

/** DEB-11781 (FR-1) — one file's `shift` object: [state] is [AvShiftState]'s, [label] the button, [sentence] why it is not
 *  `available`, [step] the job's line while it is [AvShiftState.QUEUED] or [AvShiftState.RUNNING]. */
@Serializable
data class AvShiftDto(val state: String, val label: String? = null, val sentence: String? = null, val step: String? = null)

/** DEB-11782 (FR-7) — a file that carries `JELLYSTRUCTURE_AV_SHIFT`: [ms] is the tag's total, [line] the words, [state] the Undo
 *  button's (as [AvShiftDto.state], for Undo), [note] what Undo cannot give back. Additive; only the admin reads it. */
@Serializable
data class AvUndoDto(val ms: Long, val line: String, val state: String = AvShiftState.AVAILABLE, val label: String = AvShiftText.UNDO_LABEL, val sentence: String? = null, val step: String? = null, val note: String? = null)

/** DEB-11781 (FR-2) — the banner's header button: [label] is *Shift all (N)*, [skipped] the by-reason line under it. */
@Serializable
data class AvShiftAllDto(val count: Int, val label: String, val skipped: String? = null)

@Serializable
data class AvSyncStatusDto(
    val enabled: Boolean,
    val total: Int,
    @SerialName("in_sync") val inSync: Int,
    val unchecked: Int,
    val unknown: Int,
    @SerialName("zero_frames") val zeroFrames: Int,
    val files: List<AvSyncFileDto> = emptyList(),
    /** DEB-11781 (FR-2) — present when two or more files of the title can be shifted at once. */
    @SerialName("shift_all") val shiftAll: AvShiftAllDto? = null,
)

@Serializable
private data class MeasureRequest(
    val path: String,
    val audio: String,
    val others: List<String> = emptyList(),
    val windows: List<MeasureWindow> = emptyList(),
)

@Serializable
private data class StatRequest(val path: String)

@Serializable
private data class MeasureWindow(@SerialName("start_s") val startS: Double, @SerialName("dur_s") val durS: Double)

@Serializable
private data class MeasureResponse(
    val windows: List<AvSyncWindow> = emptyList(),
    val others: List<AvSyncOther> = emptyList(),
    val decode: String = "",
    val seconds: Double = 0.0,
)

/**
 * Phase 317's 2026-10-13 sixth amendment (FR-317-31) — the two **process** answers
 * [AvSyncService.check]'s pre-measure probe pays for, kept for the one file the `avsync` lane has in
 * flight, so that an in-place requeue after a `503` re-sends only `/measure`.
 *
 * Its own type, and pure, because the decision is the whole of DEB-912: each of DEB-897's ~690 busy
 * cycles spawned an `ffprobe` and an `mkvmerge -J` over the header of a large file *before* reaching the
 * call that refused it milliseconds later — about 1 400 spawns in four hours, and the shape of the
 * measured 24.9 % of a core.
 *
 * Two rules it exists to hold:
 *
 * - **Asked and got nothing is an answer.** A `null` runtime and an *empty* id map are kept and never
 *   re-asked — [Kept] is the only reason there is a box here. FR-317-22 and FR-317-26 each give the
 *   empty map its own meaning, and those are exactly the files whose probe costs the most.
 * - **The key is path + size + mtime.** A file rewritten between attempts misses and is probed again,
 *   which is the stamp rule 255 and FR-317-8 enforce two lines later anyway — so a kept answer can never
 *   describe a different file than the one being measured.
 *
 * One entry is enough: the lane has one worker, so at most one file is in flight and a second path
 * replaces it. In memory, like FR-317-29's `avSyncBusyRun`, and as worthless across a restart.
 */
internal class AvSyncProbeMemo {
    /** Which file, and as it was when the probes were asked. */
    data class Stamp(val path: String, val size: Long, val mtime: Long)

    /** A kept answer. Without the box, *asked and got nothing* would be indistinguishable from *not
     *  asked* and the memo would miss on every such file. */
    data class Kept<out T>(val value: T)

    private var at: Stamp? = null
    private var runtime: Kept<Double?>? = null
    private var ids: Kept<Map<String, Int>>? = null

    /** `ffprobe`'s own answer for [stamp], or null when this file has not been asked under this stamp. */
    fun runtimeS(stamp: Stamp): Kept<Double?>? = runtime?.takeIf { at == stamp }

    /** `mkvmerge -J`'s own answer for [stamp], or null when it has not been asked under this stamp. */
    fun mkvIds(stamp: Stamp): Kept<Map<String, Int>>? = ids?.takeIf { at == stamp }

    fun keepRuntimeS(stamp: Stamp, answer: Double?): Kept<Double?> =
        Kept(answer).also { adopt(stamp); runtime = it }

    fun keepMkvIds(stamp: Stamp, answer: Map<String, Int>): Kept<Map<String, Int>> =
        Kept(answer).also { adopt(stamp); ids = it }

    /** The claim run is over: nothing is kept for anyone. */
    fun forget() { at = null; runtime = null; ids = null }

    /** A different file — or the same one rewritten — drops both answers at once, so the two can never
     *  be held under stamps that disagree. */
    private fun adopt(stamp: Stamp) {
        if (at != stamp) { at = stamp; runtime = null; ids = null }
    }
}

/**
 * Phase 317 — sound that runs ahead of (or behind) the picture: measured (by the sidecar, on GPU 1),
 * stored raw, and explained. 255's [TrackCoverageService] shape throughout; the one new thing is that the
 * measurement is an HTTP call to a process with a lip-sync model on a GPU, because nothing ffprobe reports
 * can find this (the spec's "What was found" table).
 *
 * Nothing here writes a media file. See
 * `specs/requirements/phase-317-sound-that-runs-ahead-of-the-picture-is-found-and-explained.md`.
 */
class AvSyncService(
    private val db: JellystructureDb,
    private val integrity: FileIntegrityService,
    private val configStore: ConfigStore,
    private val store: MediaStore,
    private val history: MediaHistory? = null,
    /**
     * FR-317-31's test seam — the two pre-measure process probes as values, so that "one spawn per file,
     * not one per attempt" is provable against a fake runner instead of against a library file. Nothing
     * in production passes either.
     *
     * The asymmetry is Kotlin's and not a preference: a default parameter cannot call [readMkvAudioIds],
     * a member of the object being constructed, so that one is nullable with the real call at the use
     * site — while [probeRuntimeSeconds] must *not* be nullable-with-fallback, because a stand-in that
     * legitimately answers `null` would then fall through to a real `ffprobe`.
     */
    private val probeRuntimeSeconds: suspend (String) -> Double? = { FfmpegRunner.probeDurationSeconds(it) },
    private val probeMkvIds: (suspend (String) -> Map<String, Int>)? = null,
    /** FR-317-13's test seam — can *this* process see the file? A mount sample is only evidence about the
     *  sidecar's mounts when the backend itself can open it (DEB-2111). Production passes nothing. */
    private val existsLocally: (String) -> Boolean = { SystemFileSystem.exists(Path(it)) },
    /** DEB-11782 (FR-7) — the file's `JELLYSTRUCTURE_AV_SHIFT` tag in ms (0 = none, null = unreadable), read beside the check. Production passes nothing. */
    private val probeShiftTag: suspend (String) -> Long? = { FfmpegRunner.probeShiftTag(it) },
) {
    private val q get() = db.fileAvSyncQueries
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /**
     * FR-317-30 — the `/measure` answer only. `coerceInputValues` lets an explicit `null` on a number that
     * has a default take that default: the sidecar sends `null` where a float came back non-finite, and
     * `conf: 0.0` / `corr: 0.0` is what *no answer* already means to every bar in FR-317-7 and FR-317-11.
     *
     * What this deliberately does NOT do is accept a `NaN`: `allowSpecialFloatingPointValues` stays off
     * here and everywhere. A stored `NaN` compares false against every one of those bars, so a file would
     * pass them all and be counted as measured and in step — which is why the backend refusing the
     * document was the right behaviour, and why the fix belongs in what the sidecar writes.
     */
    private val measureJson = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val windowsSer = ListSerializer(AvSyncWindow.serializer())
    private val othersSer = ListSerializer(AvSyncOther.serializer())

    /** FR-317-8, FR-317-42 — a window is this long, and a later pass never asks for a start within this
     *  of one already measured. The fractions themselves are [AvSyncVerdict.PASS_FRACTIONS]. */
    private val windowSeconds = 45.0

    /** TMDB's Animation id — for films and series alike. Never the localised genre name (dev review item 8:
     *  *Tegnefilm* would miss every Danish-tagged cartoon). */
    private val animationGenreId = 16

    val config: dev.jellystructure.config.AvSyncConfig get() = configStore.current.avsync
    fun enabled(): Boolean = config.enabled

    /** The model string of the sidecar we last spoke to; a result stored under a different one is stale
     *  (FR-317-7). Null until `/health` has answered once. */
    private var lastModel: String? = null
    val model: String? get() = lastModel

    /** FR-317-16 (amendment 2026-10-12) — [ready]'s last answer and the moment it was taken, kept here
     *  beside [lastModel]. 0 = never asked. */
    private var readyAnswer = false
    private var readyAnsweredAtSec = 0L

    /**
     * FR-317-16 — the lane's own readiness condition, non-suspending, for the callers that render it on
     * every page (the Checks card's `avsync` line). [ready] itself is `suspend` and `/stat`s a file per
     * library root, so a card that asked it directly would cost a round trip per title page.
     *
     * Never asked yet reads as **not ready**, and so does an answer older than [READY_MAX_AGE_S]: the
     * lane's worker re-asks every 30–60 s while it is running, so an older answer means nobody is
     * maintaining it and the card must not claim a readiness on its behalf. The lane is not claiming
     * either, which is the whole point — one condition, read by the worker and by the card.
     */
    fun readyNow(nowSec: Long = nowEpochSec()): Boolean =
        readyAnswer && readyAnsweredAtSec > 0 && nowSec - readyAnsweredAtSec <= READY_MAX_AGE_S

    /** When [readyNow]'s answer was taken (epoch seconds); 0 = nothing has asked since boot. */
    val readyAnsweredAt: Long get() = readyAnsweredAtSec

    /** Records what [ready] (or [settings], which decides the same thing) just found. */
    private fun noteReady(answer: Boolean) {
        readyAnswer = answer
        readyAnsweredAtSec = nowEpochSec()
    }

    // ── the sidecar ─────────────────────────────────────────────────────────────────────────────

    /** FR-317-2 — `/health`, or null when nothing answered. Never throws. */
    suspend fun health(): AvSyncHealthDto? = runCatching {
        OutboundHttp.withPermit {
            val r = OutboundHttp.client.get("${config.baseUrl()}/health") {
                timeout { requestTimeoutMillis = 10_000; socketTimeoutMillis = 10_000 }
            }
            json.decodeFromString(AvSyncHealthDto.serializer(), r.bodyAsText())
        }
    }.getOrElse { e ->
        if (e is CancellationException) throw e
        null
    }?.also { if (it.model.isNotBlank()) lastModel = it.model }

    /** FR-317-28 — how long the sidecar has been busy, or null when it did not answer at all or is too old
     *  an image to say. Null is *unknown* in both cases, which is what FR-317-29's caller treats it as: it
     *  falls back to counting answers rather than deciding on a number it does not have. */
    suspend fun busyForS(): Int? = health()?.busyForS

    /** FR-317-2 — `/stat`: can the sidecar see this path at all? Null when the sidecar did not answer,
     *  which is a different thing from "the file is not there" and is never treated as the latter. */
    suspend fun stat(path: String): AvSyncStatDto? = runCatching {
        OutboundHttp.withPermit {
            val r = OutboundHttp.client.post("${config.baseUrl()}/stat") {
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(StatRequest.serializer(), StatRequest(path)))
                timeout { requestTimeoutMillis = 10_000; socketTimeoutMillis = 10_000 }
            }
            json.decodeFromString(AvSyncStatDto.serializer(), r.bodyAsText())
        }
    }.getOrElse { e ->
        if (e is CancellationException) throw e
        null
    }

    /**
     * FR-317-13 — the mount check: one known file per library root, `/stat`ed. Any root the sidecar
     * cannot see turns the check off for everything (a sweep against a missing mount is thousands of
     * 404s and a table full of nothing). The first draft of this phase assumed `/media`; the household
     * mounts `/mnt/media` and `/mnt/series`, which is exactly what this proves instead of assuming.
     *
     * Returns the roots it could not see — empty is "all good". A sidecar that did not answer at all
     * returns null (not reachable is reported on its own, FR-317-13).
     */
    suspend fun unseenRoots(cfg: AppConfig = configStore.current): List<String>? {
        val samples = samplePaths(cfg)
        if (samples.isEmpty()) return emptyList()
        val unseen = mutableListOf<String>()
        for ((root, sample) in samples) {
            val answer = stat(sample) ?: return null
            if (!answer.exists) unseen += root
        }
        return unseen
    }

    private var samplesCache: List<Pair<String, String>> = emptyList()
    private var samplesCacheRoots: List<String> = emptyList()

    /** One known video file per configured library root — what the mount check `/stat`s. Cached against the
     *  configured roots, because finding it walks the whole store and the roots do not move. A root with no
     *  file in the store yet is not in the answer: there is nothing to prove a mount with.
     *
     *  **A sample is a file this process can open** (FR-317-13, DEB-2111). The store outlives the disk: a
     *  title whose folder was replaced or removed is still an item until the next scan reconciles it, and
     *  the first such item in a root used to become that root's sample for good — the sidecar answered
     *  `exists: false` for a file that is not there, the root read as *not mounted*, and the lane held
     *  forever (prod, 2026-10-22). A cached sample is dropped the moment this process cannot see it. */
    suspend fun samplePaths(cfg: AppConfig = configStore.current): List<Pair<String, String>> {
        val roots = cfg.libraries.filterNot { it.skip }.map { it.localPath.trimEnd('/') }.filter { it.isNotBlank() }.distinct()
        if (roots == samplesCacheRoots && samplesCache.size == roots.size && samplesCache.all { existsLocally(it.second) }) return samplesCache
        val found = LinkedHashMap<String, String>()
        for (item in store.allItems()) {
            for (path in integrity.videoPaths(listOf(item))) {
                val root = roots.firstOrNull { path.startsWith("$it/") } ?: continue
                if (root in found || !existsLocally(path)) continue
                found[root] = path
            }
            if (found.size == roots.size) break
        }
        samplesCacheRoots = roots
        samplesCache = found.entries.map { it.key to it.value }
        return samplesCache
    }

    /**
     * FR-317-13 — the Settings card's own line, computed by the server so the page renders text only.
     *
     * FR-317-16 — [AvSyncSettingsDto.reachable] is the same condition as [ready], so the answer is recorded
     * for [readyNow] on the way out: the Settings card is asked on a Settings save and on every visit to the
     * page, which is two of the three refresh points FR-317-13 names.
     */
    suspend fun settings(cfg: AppConfig = configStore.current): AvSyncSettingsDto = settingsAnswer(cfg).also { noteReady(it.reachable) }

    private suspend fun settingsAnswer(cfg: AppConfig): AvSyncSettingsDto {
        if (!cfg.avsync.enabled) return AvSyncSettingsDto(false, false, "Off — nothing is measured and nothing is counted.")
        val h = health() ?: return AvSyncSettingsDto(true, false, "Not reachable at ${config.baseUrl()} — the sidecar is not running, or this is not its address.")
        if (!h.ok) return AvSyncSettingsDto(true, false, "Reachable, but it has no GPU: ${h.gpu}", h.model)
        val unseen = unseenRoots(cfg)
        if (unseen == null) return AvSyncSettingsDto(true, false, "Reachable, but it stopped answering mid-check.", h.model)
        if (unseen.isNotEmpty()) {
            return AvSyncSettingsDto(
                true, false,
                "Can't see ${unseen.joinToString(", ")} — mount ${if (unseen.size == 1) "it" else "them"} in the sidecar at the same path as here.",
                h.model, unseen,
            )
        }
        return AvSyncSettingsDto(true, true, "Measuring on ${h.gpu} · model ${h.model}", h.model)
    }

    /** FR-317-13 — is the check able to run right now? The lane's worker asks this before it claims, and
     *  FR-317-16's [readyNow] hands the same answer to the Checks card without asking again. */
    suspend fun ready(cfg: AppConfig = configStore.current): Boolean {
        val why = holdReasonFor(cfg)
        lastHoldReason = why
        return (why == null).also { noteReady(it) }
    }

    /** Why [ready] last answered *no*, as a sentence for the log; null while it answers yes (or before it
     *  has been asked). Library roots only, never a file. */
    var lastHoldReason: String? = null
        private set

    private suspend fun holdReasonFor(cfg: AppConfig): String? {
        if (!cfg.avsync.enabled) return LANE_OFF_REASON
        val h = health() ?: return "the sidecar at ${config.baseUrl()} did not answer /health"
        if (!h.ok) return "the sidecar has no GPU: ${h.gpu}"
        val unseen = unseenRoots(cfg) ?: return "the sidecar stopped answering /stat"
        if (unseen.isNotEmpty()) return "the sidecar cannot see ${unseen.joinToString(", ")}"
        return null
    }

    /** FR-317-2 — one `/measure`. Returns the answer, or the failure as a sentence for the job's error. */
    private suspend fun measureOnce(path: String, audio: String, others: List<String>, windows: List<MeasureWindow>): Result<MeasureResponse> = runCatching {
        OutboundHttp.withPermit {
            val r = OutboundHttp.client.post("${config.baseUrl()}/measure") {
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(MeasureRequest.serializer(), MeasureRequest(path, audio, others, windows)))
                timeout { requestTimeoutMillis = config.effectiveTimeoutMs(); socketTimeoutMillis = config.effectiveTimeoutMs() }
            }
            val body = r.bodyAsText()
            when (r.status.value) {
                200 -> measureJson.decodeFromString(MeasureResponse.serializer(), body)
                404 -> throw AvSyncRefused("the sidecar cannot see $path — check its mounts")
                // FR-317-39 — after FR-317-38 a 422 means not one requested window had a picture: a fact
                // about this file at this size and mtime, which the caller writes down as a row.
                422 -> throw AvSyncUndecodable("the sidecar could not decode it: ${errorOf(body)}")
                503 -> throw AvSyncBusy(retryAfterOf(body))
                // FR-317-36 — a 500 may carry an additive `error_kind`. `vram` means the card could not
                // hold one frame of this file's geometry: nothing was measured, but that is a thing to
                // write down rather than a failure to repeat every hour, so the caller stores a row. A 500
                // WITHOUT the key is every other fault and the old sidecar both, and behaves exactly as it
                // always has — no row, the lane's error sentence.
                500 -> if (errorKindOf(body) == AvSyncReason.VRAM) {
                    throw AvSyncVramExhausted(errorOf(body))
                } else {
                    throw AvSyncRefused("the sidecar answered 500: ${errorOf(body)}")
                }
                else -> throw AvSyncRefused("the sidecar answered ${r.status.value}: ${errorOf(body)}")
            }
        }
    }

    class AvSyncRefused(message: String) : Exception(message)

    /** FR-317-39 — the sidecar's 422: nothing in this file could be decoded at any window asked for. */
    class AvSyncUndecodable(message: String) : Exception(message)

    /** FR-164-5 — the job was cancelled while a measurement was in flight: nothing was stored. */
    class AvSyncCancelled : Exception("cancelled")
    class AvSyncBusy(val retryAfterS: Int) : Exception("the sidecar is already measuring a file")

    /** FR-317-36 — the sidecar's `error_kind: "vram"`: this file was not measured and a row says so. */
    class AvSyncVramExhausted(message: String) : Exception(message)

    private fun errorOf(body: String): String =
        runCatching { json.parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.content }.getOrNull() ?: body.take(200)

    private fun errorKindOf(body: String): String? =
        runCatching { json.parseToJsonElement(body).jsonObject["error_kind"]?.jsonPrimitive?.content }.getOrNull()

    private fun retryAfterOf(body: String): Int =
        runCatching { json.parseToJsonElement(body).jsonObject["retry_after_s"]?.jsonPrimitive?.content?.toInt() }.getOrNull() ?: 20

    // ── reading what is stored ──────────────────────────────────────────────────────────────────

    fun rowsByPath(): Map<String, File_av_sync> = q.all().executeAsList().associateBy { it.path }

    /** Phase 261 (FR-261-10) — one file's stored row, current or not (the caller applies the rule). */
    fun rowFor(path: String): File_av_sync? = q.byPath(path).executeAsOneOrNull()

    /**
     * FR-317-8 — what the enqueue pass counts as "already has a result": a row the CURRENT pipeline version
     * wrote (or a skip, which no version can change). A row from an older `model` is deliberately absent
     * from this map, which is what makes a model bump re-measure the library instead of silently standing.
     */
    fun rowsCurrentByPath(): Map<String, File_av_sync> {
        val m = lastModel
        return q.all().executeAsList()
            .filter { m == null || it.model == m || it.reason in SKIP_REASONS }
            .filterNot { isStaleUnderPlan(it) }
            .associateBy { it.path }
    }

    /**
     * FR-317-42 — a row that stayed `unknown` under a plan shorter than the current one was never given the
     * later passes, so it is not current (FR-317-7) and the enqueue pass measures it again. Only that:
     *
     * - an answered row (`in_sync`, `offset`, `drift`) stands, so no answered file is re-measured;
     * - a skip stands, as it always has (no plan changes whether a title is animation);
     * - a row with no windows (FR-317-36's `vram`, FR-317-39's `undecodable`) stands, because those were
     *   failures of pass 1 and the later passes are never reached by them.
     *
     * No pipeline-version bump goes with it, which would re-measure the whole library for the same answers.
     */
    internal fun isStaleUnderPlan(row: File_av_sync): Boolean {
        if (row.passes_max >= AvSyncVerdict.PASSES_MAX) return false
        if (row.reason in SKIP_REASONS) return false
        val windows = windowsOf(row)
        if (windows.isEmpty()) return false
        return AvSyncVerdict.of(windows, zeroFrames(), null, row.reason).state == AvSyncState.UNKNOWN
    }

    private fun windowsOf(row: File_av_sync): List<AvSyncWindow> =
        runCatching { json.decodeFromString(windowsSer, row.windows) }.getOrDefault(emptyList())

    private fun othersOf(row: File_av_sync): List<AvSyncOther> =
        runCatching { json.decodeFromString(othersSer, row.others) }.getOrDefault(emptyList())

    /** The size+mtime rule (254's), plus FR-317-7's: a row written by a different pipeline version is
     *  not current either — the whole point of versioning the model string. */
    private fun isCurrent(row: File_av_sync): Boolean {
        val stamp = FileIntegrityService.stampOf(row.path) ?: return false
        if (!FileIntegrityService.isCurrent(row.size, row.mtime, stamp)) return false
        // A skip (FR-317-8) was decided here, not by the sidecar: a new pipeline version cannot change
        // whether a title is animation, so such a row is not made due by one.
        if (row.reason in SKIP_REASONS) return true
        // FR-317-42 — an `unknown` reading from a shorter plan is due again, whatever sidecar wrote it.
        if (isStaleUnderPlan(row)) return false
        val m = lastModel ?: return true          // never spoken to the sidecar: trust what is stored
        return row.model == m
    }

    // ── the library's zero (FR-317-6) ───────────────────────────────────────────────────────────

    private var zeroCache: Int = AvSyncVerdict.DEFAULT_ZERO_FRAMES
    private var zeroCacheRevision: Int = -1

    /**
     * FR-317-6 — zero is the conf-weighted median of EVERY confident window stored, recomputed when the
     * table's revision changes, and −1 frame until [AvSyncVerdict.ZERO_MIN_WINDOWS] confident windows
     * exist. In-sync material reads −1…0, not 0 (measured over ~20 titles), so a zero of 0 would have
     * called a whole library one frame late.
     */
    fun zeroFrames(): Int {
        val rev = AvSyncFlags.revision
        if (rev == zeroCacheRevision) return zeroCache
        val model = lastModel
        val rows = if (model != null) q.measuredWindows(model).executeAsList() else q.all().executeAsList().filter { it.reason == null }.map { it.windows }
        val confident = rows.flatMap { raw ->
            runCatching { json.decodeFromString(windowsSer, raw) }.getOrDefault(emptyList())
                .filter { AvSyncVerdict.isConfident(it) }
                .map { it.offsetFrames!! to it.conf }
        }
        zeroCache = AvSyncVerdict.zeroFrames(confident)
        zeroCacheRevision = rev
        return zeroCache
    }

    /** FR-317-7 — one file's verdict, computed on read. Null when there is no current result at all
     *  (unchecked — which is never the same thing as `unknown`, and never the same thing as clean). */
    fun readingFor(path: String, rows: Map<String, File_av_sync> = rowsByPath(), zero: Int = zeroFrames(), runtimeS: Double? = null): AvSyncReading? {
        val row = rows[path] ?: return null
        if (!isCurrent(row)) return null
        return AvSyncVerdict.of(windowsOf(row), zero, runtimeS, row.reason)
    }

    /** FR-317-7 — the paths that need an operator's attention right now, with their reading. */
    fun flaggedPaths(): Map<String, AvSyncReading> {
        val zero = zeroFrames()
        val model = lastModel
        val rows = if (model != null) q.measured(model).executeAsList() else q.all().executeAsList().filter { it.reason == null }
        return rows.filter { isCurrent(it) }
            .associate { it.path to AvSyncVerdict.of(windowsOf(it), zero, null, it.reason) }
            .filterValues { it.isFinding }
    }

    /** Phase 261 (dev review item 1) — the Jobs view's *N findings today*: read from the results, not the
     *  job rows (a check succeeds whether or not the sound is out of step). */
    fun findingsSince(since: Long): Int {
        val zero = zeroFrames()
        return q.checkedSince(since).executeAsList().count { AvSyncVerdict.of(windowsOf(it), zero, null, it.reason).isFinding }
    }

    /** Phase 261 — a stored row's finding in one line for the Checks card, in the advice's own words. */
    fun findingSummary(row: File_av_sync): String? {
        // The stored reason goes through the verdict rule, like every other read (DEB-836): a legacy
        // `no_faces` beside windows that had a face track is re-derived there, not echoed.
        val reading = AvSyncVerdict.of(windowsOf(row), zeroFrames(), null, row.reason)
        return when (reading.state) {
            AvSyncState.OFFSET -> "audio ${AvSyncVerdict.signedMs(reading.offsetMs ?: 0)} — ${if (reading.audioEarly) "ahead of" else "behind"} the picture"
            AvSyncState.DRIFT -> "the sound drifts away from the picture"
            AvSyncState.UNKNOWN -> reading.why
            AvSyncState.IN_SYNC -> null
        }
    }

    // ── the check (FR-317-8) ────────────────────────────────────────────────────────────────────

    /** FR-317-8 — a file written off without a request, in the enqueue pass. Null means "ask the
     *  sidecar". [runtimeS] is what the backend knows of the length (TMDB's, or the probed one in the
     *  job itself); an unknown length is never a skip. */
    fun skipReason(item: MediaItem, path: String, runtimeS: Double?): String? {
        if (isAnimation(item)) return AvSyncReason.ANIMATION
        if (runtimeS != null && runtimeS < AvSyncVerdict.MIN_RUNTIME_S) return AvSyncReason.TOO_SHORT
        if (chooseAudio(item, path) == null && audioTracks(item, path).size > 1) return AvSyncReason.NO_ORIGINAL_TRACK
        return null
    }

    /** Dev review item 8 — by TMDB id, for films and series alike. */
    fun isAnimation(item: MediaItem): Boolean =
        animationGenreId in item.genreIds.filterNotNull() || animationGenreId in item.tmdbGenreIds.filterNotNull()

    /** The file's audio streams in container order — an episode's are the [dev.jellystructure.model.Episode]'s own
     *  (dev review item 9), never the series-level item's. */
    fun audioTracks(item: MediaItem, path: String): List<Track> {
        val tracks = if (item.kind == MediaKind.TV_SHOW) item.episodes.firstOrNull { it.path == path }?.tracks ?: emptyList() else item.tracks
        return tracks.filter { it.kind == TrackKind.AUDIO }.sortedBy { it.streamIndex }
    }

    /** FR-317-4 — which stream the lips are followed against. */
    fun chooseAudio(item: MediaItem, path: String): String? =
        AvSyncAdvice.measuredTrack(
            audioTracks(item, path).map { Triple(it.specifier, it.language, it.default) },
            item.originalLanguage,
            LanguageResolver::sameLanguage,
        )

    /** FR-317-8 — what the backend knows of a file's length before it probes anything: the episode's own
     *  runtime for a series, the film's otherwise, in seconds. */
    fun knownRuntimeS(item: MediaItem, path: String): Double? {
        val minutes = if (item.kind == MediaKind.TV_SHOW) item.episodes.firstOrNull { it.path == path }?.runtime ?: item.runtime else item.runtime
        return minutes?.takeIf { it > 0 }?.let { it * 60.0 }
    }

    /** FR-317-5 — a skip, written straight to the table with its reason: no request, and never "clean".
     *  False when the file is no longer on disk, which is the one case there is nothing to stamp. */
    fun storeSkip(path: String, reason: String): Boolean {
        val stamp = FileIntegrityService.stampOf(path) ?: return false
        q.put(path, stamp.size, stamp.mtime, nowEpochSec(), lastModel ?: PENDING_MODEL, null, reason, "[]", "[]", null, AvSyncVerdict.PASSES_MAX.toLong())
        return true
    }

    /**
     * FR-317-36 — the sidecar could not hold one frame of this file on the card, so a row says so.
     *
     * Written like a skip because that is what it looks like on the table — no windows, because there are
     * none — but [AvSyncReason.VRAM] is deliberately not one of [SKIP_REASONS]: a bigger budget or a
     * cheaper pipeline makes the file measurable, and a model bump must ask again. The row is the whole
     * point of the requirement: without it the file stays `missing` and the hourly scan re-queues it to
     * fail again for ever (DEB-979).
     */
    private suspend fun storeVramRow(path: String, runtimeS: Double?, e: AvSyncVramExhausted): Result<AvSyncReading> {
        Logger.warn(
            "av sync: the measuring card could not hold a frame of $path — stored as ${AvSyncReason.VRAM}: ${e.message}",
            "integrity",
        )
        if (!storeSkip(path, AvSyncReason.VRAM)) return Result.failure(AvSyncRefused("the file is no longer on disk"))
        return Result.success(AvSyncVerdict.of(emptyList(), zeroFrames(), runtimeS, AvSyncReason.VRAM))
    }

    /**
     * FR-317-39 — not one window of this file had a picture, so a row says so: [storeVramRow]'s pattern,
     * for the 422. Current only while size and mtime match (FR-317-5), so a re-download or a remux makes
     * the file due again at the next pass; [AvSyncReason.UNDECODABLE] is not one of [SKIP_REASONS].
     */
    private suspend fun storeUndecodableRow(path: String, runtimeS: Double?, e: AvSyncUndecodable): Result<AvSyncReading> {
        Logger.warn("av sync: no picture could be decoded from $path — stored as ${AvSyncReason.UNDECODABLE}: ${e.message}", "integrity")
        if (!storeSkip(path, AvSyncReason.UNDECODABLE)) return Result.failure(AvSyncRefused("the file is no longer on disk"))
        return Result.success(AvSyncVerdict.of(emptyList(), zeroFrames(), runtimeS, AvSyncReason.UNDECODABLE))
    }

    /**
     * FR-317-8 — one file measured, persisted. Returns the reading, or null with the reason as a message
     * when nothing could be measured at all (the job turns that into its own failure text).
     *
     * The order matters: the file is stamped BEFORE the measurement and again after, and a file rewritten
     * while the GPU was reading it stores nothing (255's rule) — a half-copied file would otherwise be
     * recorded as a finding under a stamp that no longer describes it.
     */
    suspend fun check(item: MediaItem, path: String, isCancelled: () -> Boolean = { false }): Result<AvSyncReading> {
        // DEB-11782 (FR-7) — the file's shift tag is read with the check and stored beside the reading it belongs to.
        val shiftTag = probeShiftTag(path)
        val result = checkOnce(item, path, isCancelled)
        if (result.isSuccess && shiftTag != null) q.setShiftTag(shiftTag, path)
        // FR-317-31 — the kept probe answers belong to this claim run, and only a busy sidecar brings the
        // same row back to it. Anything else ends their life: the row is done, and holding them past it
        // would quietly defeat FR-317-23's ↻ retry, whose whole purpose is to ask `mkvmerge` again about
        // a file that has not changed.
        if (result.exceptionOrNull() !is AvSyncBusy) probeMemo.forget()
        return result
    }

    /** FR-317-31 — one attempt. The memo above outlives it; everything else here does not. */
    private suspend fun checkOnce(item: MediaItem, path: String, isCancelled: () -> Boolean): Result<AvSyncReading> {
        val before = FileIntegrityService.stampOf(path) ?: return Result.failure(AvSyncRefused("the file is no longer on disk"))
        // The row is stored under the sidecar's own model string (FR-317-7), so ask once if we have never
        // been told it — a row written under [PENDING_MODEL] would be measured all over again next pass.
        if (lastModel == null) health()
        // FR-317-31 — both probes below are asked once per file per claim run, not once per attempt: a
        // busy sidecar re-queues this row in place, and until this amendment every cycle re-paid them.
        val asked = AvSyncProbeMemo.Stamp(path, before.size, before.mtime)
        val probed = probeMemo.runtimeS(asked) ?: probeMemo.keepRuntimeS(asked, probeRuntimeSeconds(path))
        // Only the probe's own answer is kept; the fallback reads the [MediaItem] already in memory.
        val runtimeS = probed.value ?: knownRuntimeS(item, path)
        skipReason(item, path, runtimeS)?.let { reason ->
            if (isCancelled()) return Result.failure(AvSyncCancelled())
            storeSkip(path, reason)
            return Result.success(AvSyncVerdict.of(emptyList(), zeroFrames(), runtimeS, reason))
        }
        if (runtimeS == null) return Result.failure(AvSyncRefused("the file's length could not be read"))
        val audio = chooseAudio(item, path) ?: return Result.failure(AvSyncRefused("the file has no audio track to measure"))
        val others = audioTracks(item, path).map { it.specifier }.filter { it != audio }
        // FR-317-5 — the mkvmerge ids are read ONCE here, at check time, so the advice (and the command on
        // the title page) never reads a media file on the request path. FR-317-31 — and once per claim
        // run, not once per attempt: an empty map is an answer (FR-317-22, FR-317-26) and is not re-asked.
        val mkvIds = if (AvSyncAdvice.isMatroska(path)) {
            (probeMemo.mkvIds(asked) ?: probeMemo.keepMkvIds(asked, askMkvAudioIds(path))).value
        } else {
            emptyMap()
        }

        val first = windowsFor(runtimeS, AvSyncVerdict.PASS_FRACTIONS[0], emptyList())
        var windows = measure(path, audio, others, first).getOrElse {
            // FR-164-5 — the request in flight was allowed to finish; what it answered is not written.
            if (isCancelled()) return Result.failure(AvSyncCancelled())
            // FR-317-36 — the one failure that stores a row instead of failing the job. Only the first
            // triple: a `vram` refusal of a later triple leaves the windows already measured standing,
            // which is an answer, and the later passes are read with `getOrNull` already.
            if (it is AvSyncVramExhausted) return storeVramRow(path, runtimeS, it)
            // FR-317-39 — and the 422, the same way, on the first triple only: a 422 on a later triple
            // ends the escalation and leaves the earlier readings standing.
            if (it is AvSyncUndecodable) return storeUndecodableRow(path, runtimeS, it)
            return Result.failure(it)
        }
        // FR-317-8 / FR-317-17 / FR-317-42 — up to four more triples elsewhere in the file, but only while the
        // verdict over every window so far is `unknown`: a film whose 20/50/80 all land on a landscape is
        // common, and so is one whose three confident windows disagree — a drift needs four of them on a
        // line, which three windows can never reach. The first answer of any kind (in step, offset or
        // drift) ends it. A window within [windowSeconds] of one already measured is not asked for, and a
        // pass with nothing left ends the run; a failure on a later pass keeps what came before. At ~4 s of
        // one card per triple, a file that never reads costs ~20 s.
        val requested = first.map { it.startS }.toMutableList()
        for (pass in 1 until AvSyncVerdict.PASSES_MAX) {
            if (isCancelled()) break
            if (!AvSyncVerdict.wantsMoreWindows(AvSyncVerdict.of(windows.windows, zeroFrames(), runtimeS, null))) break
            val next = windowsFor(runtimeS, AvSyncVerdict.PASS_FRACTIONS[pass], requested)
            if (next.isEmpty()) break
            val more = measure(path, audio, others, next).getOrNull() ?: break
            requested += next.map { it.startS }
            windows = MeasureResponse(windows.windows + more.windows, more.others.ifEmpty { windows.others }, more.decode, windows.seconds + more.seconds)
        }
        if (isCancelled()) return Result.failure(AvSyncCancelled())
        val after = FileIntegrityService.stampOf(path) ?: return Result.failure(AvSyncRefused("the file is no longer on disk"))
        if (after.size != before.size || after.mtime != before.mtime) {
            return Result.failure(AvSyncRefused("the file changed while it was being measured — it will be measured again"))
        }
        // FR-317-30 — a measurement with a non-finite number in it is not a measured file: the row stores
        // the reason, which makes every later read of it `UNKNOWN` (AvSyncVerdict.of), so such a file is
        // never counted among the clean readings and never shown as in step on the strength of a number
        // the model could not produce. The windows are still stored as they came back — the evidence of
        // what happened is the point — and the reason is not a skip, so the next pipeline version measures
        // the file again.
        val nonFinite = AvSyncVerdict.hasNonFinite(windows.windows, windows.others)
        if (nonFinite) Logger.warn("av sync: a non-finite number in the measurement of $path — stored as ${AvSyncReason.NONFINITE}", "integrity")
        // FR-317-32 — one line whatever the verdict, including when the verdict survives: a file with two
        // clean windows beside one refused window keeps its `offset`, and the refusal would otherwise leave
        // no trace anyone reads. The stored `audio_short_frames` and this line are the whole audit trail.
        // Deliberately NOT passed to `AvSyncVerdict.of` as a reason: a refused window is *there is nothing
        // to measure here*, which never overrides what the healthy windows of the same file measured.
        AvSyncVerdict.worstAudioShortFrames(windows.windows)?.let { worst ->
            Logger.warn(
                "av sync: part of the audio did not decode in $path — the worst window was $worst frames short of its picture, " +
                    "and every such window was refused rather than measured",
                "integrity",
            )
        }
        val reading = AvSyncVerdict.of(windows.windows, zeroFrames(), runtimeS, if (nonFinite) AvSyncReason.NONFINITE else null)
        val reason = if (reading.state == AvSyncState.UNKNOWN) reading.reason else null
        q.put(
            path, after.size, after.mtime, nowEpochSec(), lastModel ?: PENDING_MODEL, audio, reason,
            json.encodeToString(windowsSer, windows.windows), json.encodeToString(othersSer, windows.others),
            mkvIds.takeIf { it.isNotEmpty() }?.let { ids -> json.encodeToString(ListSerializer(MkvAudioId.serializer()), ids.map { MkvAudioId(it.key, it.value) }) },
            AvSyncVerdict.PASSES_MAX.toLong(),
        )
        // The zero moved (every stored window feeds it) whatever the verdict, so the revision bumps on
        // every measured file, not only on a finding (FR-317-6).
        AvSyncFlags.bump()
        if (reading.isFinding) {
            history?.record(item.id, AvSyncFlags.HISTORY_ACTION, "${path.substringAfterLast('/')}: ${reading.state.name.lowercase()} ${reading.offsetMs?.let { AvSyncVerdict.signedMs(it) } ?: ""}".trim())
            Logger.warn("av sync: ${reading.state.name.lowercase()} ${reading.offsetMs?.let { AvSyncVerdict.signedMs(it) } ?: ""} in $path (${windows.decode}, ${windows.seconds}s)", "integrity")
        }
        return Result.success(reading)
    }

    /**
     * The windows one pass asks for. Placement is the same for every pass: a fraction of the runtime,
     * clamped inside the file (a 2-minute episode's 80 % window would otherwise ask for 45 s that is not
     * there, and the sidecar would answer with however much it got). FR-317-42 — a start within
     * [windowSeconds] of one in [measured], the starts of the earlier passes, is dropped: on a short file
     * clamping brings windows together, and a window measured twice is not more of the file.
     */
    private fun windowsFor(runtimeS: Double, fractions: List<Double>, measured: List<Double>): List<MeasureWindow> =
        fractions.map { f ->
            val start = (runtimeS * f).coerceIn(0.0, (runtimeS - windowSeconds).coerceAtLeast(0.0))
            MeasureWindow(startS = (start * 10).toLong() / 10.0, durS = minOf(windowSeconds, runtimeS - start))
        }.distinctBy { it.startS }.filter { it.durS >= 10.0 }
            .filter { w -> measured.none { kotlin.math.abs(it - w.startS) < windowSeconds } }

    private suspend fun measure(path: String, audio: String, others: List<String>, windows: List<MeasureWindow>): Result<MeasureResponse> {
        if (windows.isEmpty()) return Result.failure(AvSyncRefused("the file is too short to measure"))
        return measureOnce(path, audio, others, windows)
    }

    /** FR-317-31 — the two probe answers for the file this lane has in flight. Written and read from
     *  [checkOnce] only, which the `avsync` lane's single worker is the only caller of. */
    private val probeMemo = AvSyncProbeMemo()

    /** FR-317-31 — [readMkvAudioIds], or a test's stand-in runner where one was given. */
    private suspend fun askMkvAudioIds(path: String): Map<String, Int> =
        probeMkvIds?.let { it(path) } ?: readMkvAudioIds(path)

    /** `mkvmerge -J` → each `0:a:N`'s own mkvmerge track id (FR-317-5). The n-th audio track in the JSON is
     *  the n-th in ffmpeg's `0:a:<n>`, the same assumption [dev.jellystructure.filefix.parseTrackUids] makes. */
    suspend fun readMkvAudioIds(path: String): Map<String, Int> {
        val out = dev.jellystructure.ops.SegmentProcessGate.withPermit { captureShell(FileFixCommands.identify(path) + " 2>/dev/null") } ?: ""
        val ident = parseMkvIdentification(out)
        if (ident.ids.isEmpty()) Logger.warn(probeFailureWarning(path, out.encodeToByteArray().size, ident), "integrity")
        return ident.ids
    }

    companion object {
        /** [lastHoldReason] while the switch is off — also what the lane's worker logs without asking. */
        const val LANE_OFF_REASON = "the check is switched off"

        /** The model a row is stored under before `/health` has ever answered — never equal to a real one,
         *  so such a row is re-measured once the sidecar has introduced itself. */
        const val PENDING_MODEL = "unknown"

        /** The reasons the backend decides by itself, without ever asking the sidecar (FR-317-8). */
        val SKIP_REASONS = AvSyncReason.SKIPS

        /** FR-317-16 — how long [readyNow] will stand by a recorded answer. Five times the lane worker's
         *  own 60 s heartbeat: comfortably longer than a slow `/health` + a `/stat` per root, short enough
         *  that a lane that has stopped asking stops claiming readiness within minutes. */
        const val READY_MAX_AGE_S = 300L

        /** `mkvmerge -J` → `0:a:N` → the track's own `id`. Pure, so the mapping is tested rather than eyeballed. */
        fun parseMkvAudioIds(output: String): Map<String, Int> = parseMkvIdentification(output).ids

        /**
         * FR-317-21 / FR-317-26 — the whole answer: the ids, and whether the identification happened.
         *
         * A whole document is read whole. A document that is **not** whole is read as far as it is: the
         * `tracks` array is walked in order and only ids of complete track objects are taken, stopping at
         * the first object that cannot be read in full. An id is therefore either read in full or not read
         * at all, an incomplete object never advances the `0:a:N` ordinal (and because the walk stops there,
         * no later track exists to be mis-numbered), and the map is possibly short, never wrong.
         *
         * Why this matters at all: a document can arrive short for reasons that have nothing to do with the
         * C locale of phase 318 — a killed process, a full pipe — and throwing away a whole good prefix for
         * a bad tail is wrong on its own terms.
         */
        fun parseMkvIdentification(output: String): MkvIdentification {
            val root = runCatching { Json.parseToJsonElement(output).jsonObject }.getOrNull()
            if (root != null) {
                val errors = runCatching {
                    root["errors"]!!.jsonArray.map { it.jsonPrimitive.content }
                }.getOrDefault(emptyList()).map { it.trim() }.filter { it.isNotEmpty() }
                val tracks = runCatching { root["tracks"]!!.jsonArray.map { it.jsonObject } }.getOrNull()
                // Both at once is ordinary: mkvmerge reports plenty about a file it identifies perfectly
                // well, so the ids are read whatever the errors array says.
                return MkvIdentification(audioIdsOf(tracks ?: emptyList()), errors.isNotEmpty(), errors.firstOrNull())
            }
            // Not whole. Nothing to report but what the prefix carries — and no `errors` array to read,
            // since the document could not be parsed to find one.
            val ids = audioIdsOf(wholeTrackObjects(output))
            return MkvIdentification(ids, failed = ids.isEmpty(), truncated = output.contains("\"tracks\""))
        }

        /**
         * FR-317-23 — the one line a failed id probe leaves on the integrity channel. Pure, so the wording
         * is tested rather than eyeballed.
         *
         * [bytes] is not decoration: that single number separates a refusal to identify (~115 bytes of
         * `errors`) from a document that arrived short, at a glance and without a container shell. The
         * **exit status** cannot be had here — the call pipes `2>/dev/null` and `captureShell` discards
         * `pclose`'s answer — so mkvmerge's own first error line stands in its place, which also names
         * *why* it refused (FR-317-26, amendment of 2026-10-13).
         */
        fun probeFailureWarning(path: String, bytes: Int, ident: MkvIdentification): String {
            val why = ident.error?.let { "mkvmerge says: $it" }
                ?: when {
                    ident.truncated -> "and the document stops part-way through its own track list"
                    ident.failed -> "and nothing in them that could be read as an identification"
                    else -> "and no audio track named in them"
                }
            return "av sync: this file's own mkvmerge track numbers could not be read — $bytes bytes back, $why. " +
                "No fix command can be offered for it until the probe succeeds (↻ on the Checks card is the retry): $path"
        }

        /** The audio ids of [tracks] in document order, stopping at the first object that cannot be read
         *  in full — an unreadable `type` or `id` ends the walk rather than advancing the ordinal past it. */
        private fun audioIdsOf(tracks: List<JsonObject>): Map<String, Int> {
            var n = 0
            val out = LinkedHashMap<String, Int>()
            for (t in tracks) {
                val type = runCatching { t["type"]!!.jsonPrimitive.content }.getOrNull() ?: break
                if (type != "audio") continue
                val id = runCatching { t["id"]!!.jsonPrimitive.content.toInt() }.getOrNull() ?: break
                out["0:a:$n"] = id
                n++
            }
            return out
        }

        /** The complete objects of a truncated document's `tracks` array, in order, up to the first one the
         *  text does not finish. Each is parsed on its own, so a tail that is not JSON costs only itself. */
        private fun wholeTrackObjects(output: String): List<JsonObject> {
            val key = output.indexOf("\"tracks\"")
            if (key < 0) return emptyList()
            var i = output.indexOf('[', key)
            if (i < 0) return emptyList()
            i++
            val out = ArrayList<JsonObject>()
            while (i < output.length) {
                while (i < output.length && (output[i].isWhitespace() || output[i] == ',')) i++
                // A `]` (the array ended) or a cut: either way there is no further whole object.
                if (i >= output.length || output[i] != '{') break
                val end = endOfObject(output, i) ?: break
                val obj = runCatching { Json.parseToJsonElement(output.substring(i, end + 1)).jsonObject }.getOrNull() ?: break
                out.add(obj)
                i = end + 1
            }
            return out
        }

        /** The index of the `}` that closes the object starting at [from], or null if the text ends first. */
        private fun endOfObject(s: String, from: Int): Int? {
            var depth = 0
            var inString = false
            var escaped = false
            for (i in from until s.length) {
                val c = s[i]
                when {
                    escaped -> escaped = false
                    inString && c == '\\' -> escaped = true
                    c == '"' -> inString = !inString
                    inString -> {}
                    c == '{' || c == '[' -> depth++
                    c == '}' || c == ']' -> if (--depth == 0) return i
                }
            }
            return null
        }
    }

    // ── shifting it (DEB-11781) ─────────────────────────────────────────────────────────────────

    /** FR-1 — what the shift of one file is built from: its current reading, the advice for it, and the stored row. */
    class ShiftBasis(val reading: AvSyncReading, val fix: AvSyncFix, val row: File_av_sync)

    /** FR-1 — the file's current `offset` reading with its advice, or null for any other verdict (or none). */
    fun shiftBasis(item: MediaItem, path: String, rows: Map<String, File_av_sync> = rowsByPath(), zero: Int = zeroFrames()): ShiftBasis? {
        val row = rows[path] ?: return null
        val reading = readingFor(path, rows, zero, knownRuntimeS(item, path)) ?: return null
        if (reading.state != AvSyncState.OFFSET) return null
        val fix = fixFor(item, row, reading) ?: return null
        return ShiftBasis(reading, fix, row)
    }

    /** FR-3 — the job's params: the reading's size and mtime, the shift, every audio stream with the ones that move, and
     *  what the copy is measured with. Null where there is no command (the same function decided that). */
    fun shiftJobOf(basis: ShiftBasis): AvShiftJob? {
        if (basis.fix.command == null) return null
        val row = basis.row
        val audio = row.audio ?: return null
        return AvShiftJob(
            path = row.path, size = row.size, mtime = row.mtime, delayMs = basis.fix.delayMs,
            tracks = basis.fix.allAudio.map { AvShiftTrack(it.specifier, it.mkvId) },
            moved = basis.fix.shiftedSpecifiers.toList().sorted(),
            audio = audio, others = othersOf(row).map { it.audio }.filter { it != audio },
            windowStarts = windowsOf(row).map { it.startS }.distinct().sorted(),
        )
    }

    /**
     * FR-4 step 3 — one shifted copy measured the way the stored reading was: its track, its other tracks, its windows,
     * three at a time as the check asks for them. A `503 busy` is waited out (the library's own sweep keeps the
     * sidecar busy for hours), up to [busyGiveUpMs]. Failure is the sentence.
     */
    suspend fun measureCopy(path: String, job: AvShiftJob, runtimeS: Double, cancelled: () -> Boolean, busyGiveUpMs: Long = 15 * 60_000L): Result<AvSyncMeasured> {
        var windows = emptyList<AvSyncWindow>()
        var others = emptyList<AvSyncOther>()
        val asked = job.windowStarts.map { start -> MeasureWindow(start, minOf(windowSeconds, runtimeS - start)) }.filter { it.durS >= 10.0 }
        if (asked.isEmpty()) return Result.failure(AvSyncRefused("the copy is too short to measure"))
        var waited = 0L
        for (triple in asked.chunked(3)) {
            while (true) {
                if (cancelled()) return Result.failure(AvSyncCancelled())
                val r = measureOnce(path, job.audio, job.others, triple)
                val busy = r.exceptionOrNull() as? AvSyncBusy
                if (busy == null) {
                    val answer = r.getOrElse { return Result.failure(it) }
                    windows = windows + answer.windows
                    others = answer.others.ifEmpty { others }
                    break
                }
                val pause = (busy.retryAfterS.coerceIn(1, 5) * 1000L)
                waited += pause
                if (waited > busyGiveUpMs) return Result.failure(AvSyncRefused("the sidecar stayed busy measuring other files"))
                kotlinx.coroutines.delay(pause)
            }
        }
        return Result.success(AvSyncMeasured(windows, others))
    }

    /** FR-4 step 3 — the verdict on a measured copy, by the same rule as any reading, against the library's zero. */
    fun verdictOf(measured: AvSyncMeasured, runtimeS: Double): AvSyncReading {
        val nonFinite = AvSyncVerdict.hasNonFinite(measured.windows, measured.others)
        return AvSyncVerdict.of(measured.windows, zeroFrames(), runtimeS, if (nonFinite) AvSyncReason.NONFINITE else null)
    }

    /**
     * FR-5 — the copy's reading, stored for the library [path] under the swapped file's own size and mtime: the reading of
     * those exact bytes, so the file is current at once and nothing waits for the six-hourly run.
     */
    fun storeMeasuredCopy(path: String, size: Long, mtime: Long, audio: String, measured: AvSyncMeasured, reading: AvSyncReading, mkvIds: Map<String, Int>, shiftTag: Long) {
        val reason = if (reading.state == AvSyncState.UNKNOWN) reading.reason else null
        q.put(
            path, size, mtime, nowEpochSec(), lastModel ?: PENDING_MODEL, audio, reason,
            json.encodeToString(windowsSer, measured.windows), json.encodeToString(othersSer, measured.others),
            mkvIds.takeIf { it.isNotEmpty() }?.let { ids -> json.encodeToString(ListSerializer(MkvAudioId.serializer()), ids.map { MkvAudioId(it.key, it.value) }) },
            AvSyncVerdict.PASSES_MAX.toLong(),
        )
        q.setShiftTag(shiftTag, path)   // the copy's own tag: its total, which the proof has just read back from it
        AvSyncFlags.bump()
    }

    /** DEB-11782 (FR-7) — what Undo of one file is built from: the stored row (its tag read at check time), the tag's total, and the advice for moving it back. */
    class UndoBasis(val row: File_av_sync, val totalMs: Long, val fix: AvSyncFix?)

    /**
     * FR-7 — the file's Undo, from its stored row: the tag is not 0 and the row is the reading of these exact bytes (the
     * size and mtime rule; the model does not matter, because Undo measures nothing). The tracks it moves are the ones the
     * row says moved together, FR-317-11's rule read off the copy's own reading: the measured track and the tracks in step
     * with it. Null when the file carries no tag or the row is not for its bytes.
     */
    fun undoBasis(item: MediaItem, path: String, rows: Map<String, File_av_sync> = rowsByPath()): UndoBasis? {
        val row = rows[path] ?: return null
        val total = row.shift_tag?.takeIf { it != 0L } ?: return null
        val stamp = FileIntegrityService.stampOf(path) ?: return null
        if (!FileIntegrityService.isCurrent(row.size, row.mtime, stamp)) return null
        return UndoBasis(row, total, fixFor(item, row, AvSyncReading(AvSyncState.OFFSET, offsetMs = -total)))
    }

    /** FR-7 — the Undo job: the tag's total negated, the tracks [undoBasis] names, no windows (nothing is measured). Null where there is no command. */
    fun undoJobOf(basis: UndoBasis): AvShiftJob? {
        val fix = basis.fix ?: return null
        if (fix.command == null) return null
        val row = basis.row
        return AvShiftJob(
            path = row.path, size = row.size, mtime = row.mtime, delayMs = -basis.totalMs,
            tracks = fix.allAudio.map { AvShiftTrack(it.specifier, it.mkvId) },
            moved = fix.shiftedSpecifiers.toList().sorted(),
            audio = row.audio ?: return null, undo = true,
        )
    }

    /** FR-7 — the quiet line and what cannot come back, for the file's block and the Checks card. Its state here is what the
     *  row alone says; the page overlays the queue and the seeding guard ([AvShiftEligibility.undo]). */
    fun undoDto(item: MediaItem, path: String, rows: Map<String, File_av_sync> = rowsByPath()): AvUndoDto? {
        val b = undoBasis(item, path, rows) ?: return null
        val st = AvShiftEligibility.undo(b.totalMs, unsupported = undoUnsupported(b), seeded = false, active = null)
        return AvUndoDto(b.totalMs, AvShiftText.shiftedLine(b.totalMs), st.state, st.label ?: AvShiftText.UNDO_LABEL, st.sentence, st.step, AvShiftText.undoLoss(b.totalMs))
    }

    /** Why Undo cannot be offered for [b]: no measured track to say which track moved, or no command for the container (FR-317-24). */
    fun undoUnsupported(b: UndoBasis): String? = when {
        b.fix == null -> AvShiftText.UNDO_NO_TRACK
        b.fix.command == null -> b.fix.noCommandReason ?: AvSyncAdvice.NO_COMMAND_CONTAINER
        else -> null
    }

    /** The probed length of [path] in seconds, as the check asks for it. */
    suspend fun runtimeOf(path: String): Double? = probeRuntimeSeconds(path)

    // ── saying it (FR-317-10) ───────────────────────────────────────────────────────────────────

    /** The advice for one stored row, with the track labels a page shows. */
    fun fixFor(item: MediaItem, row: File_av_sync, reading: AvSyncReading): AvSyncFix? {
        val audio = row.audio ?: return null
        val tracks = audioTracks(item, row.path)
        val mkvIds = row.mkv_audio_ids?.let { raw ->
            runCatching { json.decodeFromString(ListSerializer(MkvAudioId.serializer()), raw) }.getOrDefault(emptyList())
        }?.associate { it.audio to it.id } ?: emptyMap()
        val others = othersOf(row).associateBy { it.audio }
        fun track(spec: String): AvSyncTrack {
            val t = tracks.firstOrNull { it.specifier == spec }
            val o = others[spec]
            return AvSyncTrack(
                specifier = spec,
                label = trackLabel(t, spec),
                mkvId = mkvIds[spec],
                lagFrames = o?.lagFrames,
                corr = o?.corr ?: 0.0,
            )
        }
        val measured = track(audio)
        val rest = tracks.map { it.specifier }.filter { it != audio }.map { track(it) }
        return AvSyncAdvice.advise(reading, row.path, measured, rest)
    }

    private fun trackLabel(t: Track?, spec: String): String = listOfNotNull(
        t?.language?.let { "\"$it\"" } ?: "untagged",
        t?.codec?.uppercase(),
        t?.title?.let { "“$it”" },
    ).joinToString(" ") + " ($spec)"

    /** FR-317-10 — one title's A/V sync, every word from the server. */
    fun statusFor(item: MediaItem): AvSyncStatusDto {
        val paths = integrity.videoPaths(listOf(item))
        val rows = rowsByPath()
        val zero = zeroFrames()
        val readings = paths.associateWith { readingFor(it, rows, zero, knownRuntimeS(item, it)) }
        val files = readings.filterValues { it != null && it.state != AvSyncState.IN_SYNC }.map { (path, r) ->
            val reading = r!!
            val row = rows[path]!!
            val episode = item.episodes.firstOrNull { it.path == path }
            val fix = if (reading.isFinding) fixFor(item, row, reading) else null
            AvSyncFileDto(
                path = path,
                state = reading.state.name.lowercase(),
                offsetMs = reading.offsetMs,
                driftFromMs = reading.driftFromMs, driftToMs = reading.driftToMs,
                driftFromMsAt = reading.driftFromS?.let { (it * 1000).toLong() },
                driftToMsAt = reading.driftToS?.let { (it * 1000).toLong() },
                reason = reading.reason, reasonLabel = reading.reason?.let { AvSyncReason.label(it) } ?: reading.why,
                checkedAt = row.checked_at,
                season = episode?.seasonNumber,
                audio = row.audio,
                audioStreamIndex = row.audio?.let { spec -> audioTracks(item, path).firstOrNull { it.specifier == spec }?.streamIndex },
                audioMark = reading.offsetMs?.takeIf { reading.state == AvSyncState.OFFSET }
                    ?.let { "${if (it < 0) -it else it} ms ${if (it > 0) "early" else "late"}" },
                what = fix?.what, experience = fix?.experience, who = fix?.who,
                suggestion = fix?.suggestion, command = fix?.command, noCommandReason = fix?.noCommandReason,
                shifted = fix?.shifted ?: emptyList(), left = fix?.left ?: emptyList(),
                undo = undoDto(item, path, rows),
                windows = windowsOf(row).sortedBy { it.startS }.map { w ->
                    AvSyncWindowDto(
                        atMs = (w.startS * 1000).toLong(),
                        offsetMs = w.offsetFrames?.let { (it - zero) * AvSyncVerdict.MS_PER_FRAME },
                        conf = w.conf, frames = w.frames, confident = AvSyncVerdict.isConfident(w),
                    )
                },
            )
        }
        return AvSyncStatusDto(
            enabled = enabled(),
            total = paths.size,
            inSync = readings.values.count { it?.state == AvSyncState.IN_SYNC },
            unchecked = readings.values.count { it == null },
            unknown = readings.values.count { it?.state == AvSyncState.UNKNOWN },
            zeroFrames = zero,
            files = files.sortedBy { it.path },
        )
    }
}

/** DEB-11781 — what the sidecar read off a shifted copy: the windows and the other tracks' lags. */
data class AvSyncMeasured(val windows: List<AvSyncWindow>, val others: List<AvSyncOther>)

/** One `0:a:N` → mkvmerge track id pair, as stored in `file_av_sync.mkv_audio_ids`. */
@Serializable
data class MkvAudioId(val audio: String, val id: Int)

/**
 * FR-317-21 / FR-317-26 — what one `mkvmerge -J` run yielded.
 *
 * [ids] is possibly short, never wrong. [failed] says the identification itself did not happen —
 * a document whose `errors` array is non-empty, or output that is not JSON at all — as against a
 * container that genuinely has nothing to report, which is an empty map and no failure. [error] is
 * mkvmerge's own first `errors[]` line where there is one, which is what the `WARN` carries in place
 * of an exit status that cannot be had here (FR-317-23, as amended 2026-10-13).
 */
data class MkvIdentification(
    val ids: Map<String, Int>,
    val failed: Boolean,
    val error: String? = null,
    /** The document was not whole and was read as far as it went — which is what the `WARN` says instead
     *  of claiming there was nothing in it to read. */
    val truncated: Boolean = false,
)

/**
 * DEB-2111 — the `avsync` lane's readiness, written to the log **once per change**: the reason it holds,
 * and the moment it clears. The first answer after boot counts as a change, so a lane that never becomes
 * ready says why on its first heartbeat rather than staying silent for hours. A diagnostic, not a promise.
 */
internal class LaneReadinessLog(private val emit: suspend (String) -> Unit) {
    private var announced = false
    private var last: String? = null

    /** [holdReason] null = ready. Logs only when this differs from what was last logged. */
    suspend fun note(holdReason: String?) {
        if (announced && holdReason == last) return
        announced = true
        last = holdReason
        emit(if (holdReason == null) "av sync lane: the sidecar is ready — claiming" else "av sync lane: holding — $holdReason")
    }
}
