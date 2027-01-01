package dev.jellystructure.media

import dev.jellystructure.arr.ArrClient
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.io.FileIo
import dev.jellystructure.log.Logger
import dev.jellystructure.model.DashboardRow
import dev.jellystructure.model.MediaExtra
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.nowEpochSec
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import platform.posix.getenv
import platform.posix.stat

/**
 * DEB-11529 (a-title-shows-its-extras FR-11, FR-13) — Arrange extras: the finder's last answer, the operator's dismissals, the check that
 * says what each file would become and why one would not move, and the press that moves them.
 *
 * Nothing here moves a file but [apply] and [undo], and those only on a request: the finder is read-only, and a main title that needs a
 * folder of its own goes through [LooseFilmsService.moveIntoOwnFolder] — the phase-316 mover — before the extras are renamed under it.
 */

/** One file's choice, as the overview sends it: what it becomes (`extra` · `main` · `leave`), and for an extra its kind and name. */
@Serializable
data class ExtrasRowChoice(val path: String, val becomes: String = "extra", val kind: String? = null, val name: String? = null)

/** A title's whole press (or the question before it): the finding's key, the title picked when the finding names none, and each row. */
@Serializable
data class ExtrasApplyRequest(
    val key: String = "",
    @SerialName("main_path") val mainPath: String? = null,
    val rows: List<ExtrasRowChoice> = emptyList(),
)

@Serializable
data class ExtrasProposalRow(
    val path: String,
    val becomes: String,
    val kind: String? = null,
    val name: String? = null,
    /** Where it goes, relative to the library; null for a main title or a file left alone. */
    val target: String? = null,
    /** Why this row will not move, or null. A refused row is shown and never applied. */
    val refusal: String? = null,
    @SerialName("name_error") val nameError: String? = null,
)

@Serializable
data class ExtrasProposal(
    val key: String,
    val rows: List<ExtrasProposalRow> = emptyList(),
    @SerialName("main_path") val mainPath: String? = null,
    @SerialName("own_folder") val ownFolder: String? = null,
    /** Where the main title goes, relative to the library, when it moves into a folder of its own; null when it stays. */
    @SerialName("main_target") val mainTarget: String? = null,
    @SerialName("can_apply") val canApply: Boolean = false,
    /** Why Apply is disabled, or null. */
    val reason: String? = null,
)

/** The `before_snapshot` of a `moved_into_extras` entry: every rename in the order it was made, and what Undo needs to put them back. */
@Serializable
data class ExtrasRecord(
    val title: String,
    @SerialName("main_from") val mainFrom: String,
    @SerialName("main_to") val mainTo: String,
    @SerialName("old_jellyfin_id") val oldJellyfinId: String? = null,
    @SerialName("new_jellyfin_id") val newJellyfinId: String? = null,
    @SerialName("media_id") val mediaId: String? = null,
    val files: List<MovedFile> = emptyList(),
    val extras: List<RecordedExtra> = emptyList(),
)

@Serializable
data class RecordedExtra(val oldPath: String, val newPath: String, val kind: String, val name: String)

/** FR-11 — the files the operator chose *Leave it* for, by path and size: a file that changes size is found again. */
class ExtrasDismissals(private val file: String?) {
    private val lock = dev.jellystructure.ops.SpinLock()
    private val map: MutableMap<String, Long> = load()
    private val ser = MapSerializer(String.serializer(), Long.serializer())

    private fun load(): MutableMap<String, Long> {
        val f = file ?: return HashMap()
        if (!SystemFileSystem.exists(Path(f))) return HashMap()
        return runCatching { Json.decodeFromString(MapSerializer(String.serializer(), Long.serializer()), FileIo.readText(Path(f))).toMutableMap() }.getOrElse { HashMap() }
    }

    fun isDismissed(path: String, size: Long): Boolean = lock.withLock { map[path] == size }

    fun dismiss(path: String, size: Long) {
        lock.withLock {
            map[path] = size
            file?.let { runCatching { FileIo.writeText(Path(it), Json.encodeToString(ser, map)) } }
        }
    }
}

class ExtrasArrangeService(
    private val configStore: ConfigStore,
    private val store: MediaStore,
    private val loose: LooseFilmsService,
    private val jellyfin: JellyfinClient,
    private val arr: ArrClient,
    private val history: MediaHistory,
    private val db: JellystructureDb,
    private val dismissals: ExtrasDismissals = ExtrasDismissals("${extrasConfigDir()}/extras-dismissed.json"),
    private val findingsFile: String? = "${extrasConfigDir()}/extras-findings.json",
) {
    private val lock = dev.jellystructure.ops.SpinLock()
    private var last: ExtrasFindingResult? = loadLast()

    init { current = this }

    fun last(): ExtrasFindingResult? = lock.withLock { last }

    private fun set(r: ExtrasFindingResult) {
        lock.withLock { last = r }
        findingsFile?.let { f -> runCatching { FileIo.writeText(Path(f), Json.encodeToString(ExtrasFindingResult.serializer(), r)) } }
    }

    private fun loadLast(): ExtrasFindingResult? {
        val f = findingsFile ?: return null
        if (!SystemFileSystem.exists(Path(f))) return null
        return runCatching { Json { ignoreUnknownKeys = true }.decodeFromString(ExtrasFindingResult.serializer(), FileIo.readText(Path(f))).copy(running = false, applying = false) }.getOrNull()
    }

    /** Marks a scan as started; false when a scan or an Apply is already running. */
    fun beginScan(): Boolean = lock.withLock {
        val l = last
        if (l?.running == true || l?.applying == true) false else { last = (l ?: ExtrasFindingResult(0L)).copy(running = true, error = null); true }
    }

    /** Marks an Apply as started; false when one is running. */
    fun beginApply(): Boolean = lock.withLock {
        val l = last ?: return@withLock false
        if (l.running || l.applying) false else { last = l.copy(applying = true); true }
    }

    // ── FR-11 — the finder ──────────────────────────────────────────────────────────────────────────────────

    suspend fun scan(): ExtrasFindingResult {
        val result = runCatching { compute() }.getOrElse {
            Logger.warn("Arrange extras: the finder failed: ${it.message}", "media")
            ExtrasFindingResult(nowEpochSec(), error = it.message ?: "failed")
        }
        set(result)
        Logger.info("Arrange extras: ${result.candidateCount} videos in ${result.titleCount} titles look like extras (DEB-11529)", "media")
        return result
    }

    private suspend fun compute(): ExtrasFindingResult {
        val cfg = configStore.current
        val libraries = cfg.libraries.filter { !it.skip && it.localPath.isNotBlank() }.mapNotNull { l ->
            val kind = when (l.collectionType.lowercase()) {
                "movies" -> MediaKind.MOVIE; "musicvideos" -> MediaKind.MUSIC_VIDEO; "homevideos" -> MediaKind.HOME_VIDEO; "tvshows" -> MediaKind.TV_SHOW
                else -> null
            }
            kind?.let { FinderLibrary(l.localPath.trimEnd('/'), it, l.name) }
        }
        val items = store.allItems().filter { !it.missingFromSource }
        val known = FinderKnown(
            titles = items.map { FinderTitle(it.id, it.jellyfinId, it.title, it.year, it.path, it.runtime?.let { m -> m * 60_000L }) },
            extraPaths = items.flatMap { it.extras.orEmpty() }.map { it.path }.filter { it.isNotBlank() }.toSet(),
            episodePaths = items.flatMap { it.episodes }.map { it.path }.toSet(),
        )
        val finder = ExtrasFinder(
            runtimeOf = { p -> FfprobeRunner.duration(p)?.let { (it * 1000).toLong() } },
            dismissed = dismissals::isDismissed,
        )
        return ExtrasFindingResult(nowEpochSec(), findings = finder.find(libraries, known))
    }

    /** FR-11 — the Dashboard's warning row (phase 285's grammar, the yellow level). Nothing at zero. */
    fun dashboardRow(): DashboardRow? {
        val l = last() ?: return null
        val n = l.candidateCount
        val titles = l.titleCount
        if (n == 0 && !l.applying) return null
        return DashboardRow(
            id = "extras_arrange", domain = "films", severity = "warning",
            label = if (l.applying) "Moving videos into their extras folders…"
            else "$n ${if (n == 1) "video looks" else "videos look"} like extras that Jellyfin can't see · $titles ${if (titles == 1) "title" else "titles"}",
            sentence = "They sit where Jellyfin does not look for extras. Arrange extras shows where each would go; nothing moves until you press Apply for a title.",
            count = n.takeIf { it > 0 }, unit = "video", fix = "here", action = "Show the videos", opens = "arrange_extras",
        )
    }

    /** FR-12 — records *Leave it* for these files, at the size they have now. */
    fun dismiss(paths: List<String>): Int {
        var n = 0
        for (p in paths) {
            val size = SystemFileSystem.metadataOrNull(Path(p))?.size ?: continue
            dismissals.dismiss(p, size); n++
        }
        val l = last()
        if (l != null && n > 0) set(l.copy(findings = l.findings.map { f -> f.copy(candidates = f.candidates.filter { it.path !in paths }) }.filter { it.candidates.isNotEmpty() }))
        return n
    }

    // ── FR-12 — what each file would become, and why one would not move ─────────────────────────────────────

    suspend fun proposal(req: ExtrasApplyRequest): ExtrasProposal {
        val f = last()?.findings?.firstOrNull { it.key == req.key } ?: return ExtrasProposal(req.key, reason = "That title is not in the list any more")
        return propose(f, req)
    }

    private suspend fun propose(f: ExtrasFinding, req: ExtrasApplyRequest): ExtrasProposal {
        val byPath = f.candidates.associateBy { it.path }
        val choices = req.rows.filter { it.path in byPath }
        val isSeries = f.kind == "series"
        val chosenMain = choices.firstOrNull { it.becomes == "main" }?.path
        val main = chosenMain ?: req.mainPath?.takeIf { p -> f.choices.any { it.mainPath == p } } ?: f.mainPath
        if (main == null) return ExtrasProposal(f.key, reason = "Choose which title these belong to")
        if (f.proposed && chosenMain == null && f.mainPath in byPath && choices.firstOrNull { it.path == f.mainPath }?.becomes != "main")
            return ExtrasProposal(f.key, mainPath = main, reason = "Choose the main title")
        val root = libraryRootOf(main) ?: return ExtrasProposal(f.key, mainPath = main, reason = "That file is not in a library")
        val mainDir = if (isSeries) main else main.substringBeforeLast('/')
        val extraPaths = choices.filter { it.becomes == "extra" }.map { it.path }.toSet()
        val ownFolder = if (isSeries) null else if (main == f.mainPath) f.ownFolder else ownFolderFor(main, root, f.candidates.map { it.path }.toSet(), f.title, f.year)
        val titleDir = if (ownFolder != null) "$mainDir/$ownFolder" else mainDir
        val rows = ArrayList<ExtrasProposalRow>()
        val seen = HashSet<String>()
        val items = store.allItems()
        for (c in choices) {
            val cand = byPath.getValue(c.path)
            if (c.becomes == "main" || c.path == main) { rows += ExtrasProposalRow(c.path, "main"); continue }
            if (c.becomes != "extra") { rows += ExtrasProposalRow(c.path, "leave"); continue }
            val kind = c.kind?.takeIf { k -> ExtrasVocabulary.KINDS.any { it.first == k } } ?: cand.defaultKind
            val name = (c.name ?: cand.defaultName).trim()
            val nameError = nameError(name)
            val ext = c.path.substringAfterLast('.', "mkv")
            val target = extraTarget(titleDir, kind, name, ext, nameError)
            val refusal = if (target == null) null else refusalOf(c.path, cand.sizeBytes, target, if (!seen.add(target.lowercase())) "Another file goes to the same name" else null, items)
            rows += ExtrasProposalRow(c.path, "extra", kind, name, target?.removePrefix("$root/"), refusal, nameError)
        }
        val ownTaken = ownFolder != null && SystemFileSystem.exists(Path("$mainDir/$ownFolder")) && listNames("$mainDir/$ownFolder").isNotEmpty()
        val needName = rows.count { it.becomes == "extra" && it.name.isNullOrBlank() }
        val reason = when {
            ownTaken -> "A folder named $ownFolder is already there"
            needName > 0 -> if (needName == 1) "Name the video to apply" else if (needName == 2) "Name both videos to apply" else "Name all $needName videos to apply"
            rows.any { it.nameError != null } -> "Fix the names to apply"
            rows.none { it.becomes == "extra" && it.refusal == null } && rows.none { it.becomes == "leave" } -> "Nothing here can move"
            else -> null
        }
        val mainTarget = ownFolder?.let { "$mainDir/$it/${main.substringAfterLast('/')}".removePrefix("$root/") }
        return ExtrasProposal(f.key, rows, main, ownFolder, mainTarget, reason == null, reason)
    }

    private fun nameError(name: String): String? = when {
        name.isBlank() -> null   // empty is "needs a name", said once at the top of the title
        name.contains('/') || name.contains('\\') -> "A name can't contain / or \\"
        name.startsWith(".") -> "A name can't start with a dot"
        name.length > 200 -> "That name is too long"
        name.any { it.code < 32 } -> "A name can't hold control characters"
        else -> null
    }

    /** FR-12's refusals, in the order the spec lists them. */
    private suspend fun refusalOf(path: String, size: Long, target: String, duplicate: String?, items: List<MediaItem>): String? {
        val meta = SystemFileSystem.metadataOrNull(Path(path)) ?: return "It is not where it was read"
        if (meta.size != size) return "It changed since it was read"
        if (duplicate != null) return duplicate
        if (SystemFileSystem.exists(Path(target))) return "${target.substringAfterLast('/')} already exists there"
        val anchor = generateSequence(target.substringBeforeLast('/')) { d -> d.substringBeforeLast('/', "").takeIf { it.isNotEmpty() } }.firstOrNull { SystemFileSystem.exists(Path(it)) }
        if (anchor == null || deviceOf(path) != deviceOf(anchor)) return "It would have to cross to another filesystem"
        val cfg = configStore.current
        val row = items.firstOrNull { it.path == path }
        val r = cfg.radarr
        if (row?.tmdbId != null && r != null && r.enabled && r.url.isNotBlank()) {
            val movie = runCatching { arr.radarrMovie(r.url, r.apiKey, row.tmdbId!!) }.getOrNull()
            if (movie?.filePath != null && movie.filePath == loose.jellyfinView(path)) return "Radarr has this as the film's file"
        }
        if (MediaFileLock.isHeld(path)) return "A job holds it"
        row?.jellyfinId?.let { if (Ports(MediaKind.MOVIE, null).isPlaying(it)) return "Someone is playing it" }
        if (runCatching { loose.torrentSeedsLibraryPath(path) }.getOrDefault(false)) return "A torrent seeds this file in the library itself"
        return null
    }

    @OptIn(ExperimentalForeignApi::class)
    private fun deviceOf(path: String): Long? = memScoped {
        val st = alloc<stat>()
        if (stat(path, st.ptr) != 0) null else st.st_dev.toLong()
    }

    private fun libraryRootOf(path: String): String? =
        configStore.current.libraries.map { it.localPath.trimEnd('/') }.filter { it.isNotBlank() && path.startsWith("$it/") }.maxByOrNull { it.length }

    /** The folder a main title would move into: none when [main] already has a folder to itself. */
    private fun ownFolderFor(main: String, root: String, candidates: Set<String>, title: String?, year: Int?): String? {
        val dir = main.substringBeforeLast('/')
        val other = dir == root || listNames(dir).any { n ->
            n != main.substringAfterLast('/') && isVideoFile(n) && "$dir/$n" !in candidates && !resolvedByFileName(n.substringBeforeLast('.'), dir.substringAfterLast('/'))
        }
        if (!other) return null
        val (t, y) = if (title != null) title to year else parseTitleAndYear(main.substringAfterLast('/').substringBeforeLast('.'))
        return looseFilmFolderName(t, y)
    }

    // ── FR-13 — Apply, Check again, Undo ────────────────────────────────────────────────────────────────────

    /** The operator's press for one title. Moves nothing it has not just checked; a title stops at its first failure and says why. */
    suspend fun apply(req: ExtrasApplyRequest) {
        val f = last()?.findings?.firstOrNull { it.key == req.key }
        try {
            if (f == null) return
            setFinding(f.key) { it.copy(state = "applying", error = null, steps = emptyList()) }
            val p = propose(f, req)
            if (!p.canApply || p.mainPath == null) { setFinding(f.key) { it.copy(state = "waiting", error = p.reason ?: "Nothing to apply") }; return }
            val sizes = f.candidates.associate { it.path to it.sizeBytes }
            // *Leave it* records the dismissal; a refused row stays where it is and is not dismissed.
            for (r in p.rows.filter { it.becomes == "leave" }) sizes[r.path]?.let { dismissals.dismiss(r.path, it) }
            val moving = p.rows.filter { it.becomes == "extra" && it.refusal == null && it.target != null }
            val root = libraryRootOf(p.mainPath)!!
            val extras = moving.map { r -> ExtraMove(r.path, "$root/${r.target}", r.kind!!, r.name!!) }
            val items = store.allItems()
            val row = items.firstOrNull { it.path == p.mainPath && it.kind != MediaKind.TV_SHOW } ?: items.firstOrNull { it.path == p.mainPath }
            if (extras.isEmpty()) { setFinding(f.key) { it.copy(state = "moved", steps = listOf(LooseStep("check", true, "Left alone: nothing was moved"))) }; return }

            val steps = ArrayList<LooseStep>()
            var mainNow = p.mainPath
            var jfId = row?.jellyfinId ?: f.jellyfinId
            val ownFiles = ArrayList<MovedFile>()
            val oldJfId = jfId
            // FR-13 step 3 — a main title that needs a folder of its own is a phase-316 move, carried out by that mover.
            if (p.ownFolder != null) {
                val film = loose.moveIntoOwnFolder(p.mainPath, p.ownFolder, row)
                steps += film.steps.map { it.copy(step = "folder: ${it.step}") }
                if (film.state == "failed") { setFinding(f.key) { it.copy(state = "failed", steps = steps, error = film.error ?: "The folder move failed") }; return }
                val dir = p.mainPath.substringBeforeLast('/')
                ownFiles += film.files.filter { it.target != null && !(film.targetFolder == dir && it.target == it.name) }.map { MovedFile("$dir/${it.name}", "${film.targetFolder}/${it.target}") }
                mainNow = film.key
                jfId = film.jellyfinId ?: jfId
            }
            if (jfId == null) jfId = store.allItems().firstOrNull { it.path == mainNow }?.jellyfinId
            val title = ExtrasTitle(f.title ?: mainNow.substringAfterLast('/'), mainNow, jfId, extras)
            val out = ExtrasMover(Ports(rowKind(row, f), libraryMapping(mainNow))).move(title)
            steps += out.steps
            val state = when { out.state == "failed" -> "failed"; out.state == "moved" && steps.none { !it.ok } -> "moved"; else -> "partial" }
            if (out.state != "failed") {
                val rec = ExtrasRecord(
                    title = title.title, mainFrom = p.mainPath, mainTo = mainNow, oldJellyfinId = oldJfId, newJellyfinId = jfId, mediaId = row?.id,
                    files = ownFiles + out.files, extras = extras.map { RecordedExtra(it.oldPath, it.newPath, it.kind, it.name) },
                )
                history.record(
                    row?.id ?: "extras:${f.key}", "moved_into_extras",
                    "Moved ${extras.size} ${if (extras.size == 1) "video" else "videos"} into extras" + (p.ownFolder?.let { " (the title into $it first)" } ?: "") + ": " +
                        steps.joinToString(" · ") { s -> "${s.step} ${if (s.ok) "✓" else "✗"} ${s.detail}" },
                    beforeSnapshot = Json.encodeToString(ExtrasRecord.serializer(), rec),
                )
            }
            Logger.info("Arrange extras: ${title.title} → $state${out.error?.let { " ($it)" } ?: ""} (DEB-11529)", "media")
            val historyId = db.mediaHistoryQueries.byAction("moved_into_extras").executeAsList().filter { it.media_id == (row?.id ?: "extras:${f.key}") }.maxOfOrNull { it.id }
            setFinding(f.key) { it.copy(state = state, steps = steps, error = out.error, historyId = historyId ?: it.historyId) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException && !currentCoroutineContext().isActive) throw e
            Logger.warn("Arrange extras: Apply failed: ${e.message}", "media")
            setFinding(req.key) { it.copy(state = "failed", error = e.message ?: "failed") }
        } finally {
            lock.withLock { last = last?.copy(applying = false) }
            last()?.let { set(it) }
        }
    }

    /** FR-13 step 6, alone (*Check again*): no move, no scan. Answers what the read found. */
    suspend fun checkAgain(historyId: Long): ExtrasMoveResult? {
        val (rec, _) = recordOf(historyId) ?: return null
        val jf = rec.newJellyfinId ?: store.allItems().firstOrNull { it.path == rec.mainTo }?.jellyfinId
        val t = ExtrasTitle(rec.title, rec.mainTo, jf, rec.extras.map { ExtraMove(it.oldPath, it.newPath, it.kind, it.name) })
        return ExtrasMover(Ports(MediaKind.MOVIE, libraryMapping(rec.mainTo))).check(t)
    }

    /** FR-13 step 7 — Undo: renames every recorded file back, then runs the Jellyfin steps the other way. */
    suspend fun undo(historyId: Long): ExtrasMoveResult? {
        val (rec, mediaId) = recordOf(historyId) ?: return null
        val already = db.mediaHistoryQueries.byAction("moved_into_extras_undone").executeAsList().any { it.before_snapshot.contains("\"undoes\":$historyId") }
        if (already) return ExtrasMoveResult("failed", emptyList(), "That move was already undone", emptyList())
        val t = ExtrasTitle(rec.title, rec.mainFrom, rec.oldJellyfinId ?: rec.newJellyfinId, rec.extras.map { ExtraMove(it.oldPath, it.newPath, it.kind, it.name) })
        val out = ExtrasMover(Ports(MediaKind.MOVIE, libraryMapping(rec.mainFrom))).undo(rec.files, t, rec.newJellyfinId)
        if (out.state != "failed") {
            // The title's own record follows its video back to where it was, and the rows keyed by the id it had follow the id.
            rec.mediaId?.let { id -> store.get(id)?.takeIf { rec.mainTo != rec.mainFrom }?.let { store.updateOne(it.copy(path = rec.mainFrom, jellyfinId = rec.oldJellyfinId ?: it.jellyfinId)) } }
            if (rec.newJellyfinId != null && rec.oldJellyfinId != null && rec.newJellyfinId != rec.oldJellyfinId) remapRows(db, rec.newJellyfinId, rec.oldJellyfinId)
            history.record(mediaId, "moved_into_extras_undone", "Put ${rec.files.size} files back where they were: " + out.steps.joinToString(" · ") { "${it.step} ${if (it.ok) "✓" else "✗"} ${it.detail}" },
                beforeSnapshot = "{\"undoes\":$historyId}")
        }
        return out
    }

    private fun recordOf(historyId: Long): Pair<ExtrasRecord, String>? {
        val entry = db.mediaHistoryQueries.byAction("moved_into_extras").executeAsList().firstOrNull { it.id == historyId } ?: return null
        val rec = runCatching { Json { ignoreUnknownKeys = true }.decodeFromString(ExtrasRecord.serializer(), entry.before_snapshot) }.getOrNull() ?: return null
        return rec to entry.media_id
    }

    private fun rowKind(row: MediaItem?, f: ExtrasFinding): MediaKind = row?.kind ?: when (f.kind) {
        "series" -> MediaKind.TV_SHOW; "music_video" -> MediaKind.MUSIC_VIDEO; "home_video" -> MediaKind.HOME_VIDEO; else -> MediaKind.MOVIE
    }

    private fun libraryMapping(path: String) = configStore.current.libraries.filter { !it.skip && it.localPath.isNotBlank() && path.startsWith(it.localPath.trimEnd('/') + "/") }.maxByOrNull { it.localPath.length }

    private fun setFinding(key: String, f: (ExtrasFinding) -> ExtrasFinding) = lock.withLock {
        val l = last ?: return@withLock
        last = l.copy(findings = l.findings.map { if (it.key == key) f(it) else it })
    }

    /** Production [ExtrasPorts]. The mover's own rename is the only thing here that touches a file. */
    private inner class Ports(private val kind: MediaKind, private val lib: dev.jellystructure.config.LibraryMapping?) : ExtrasPorts {
        private val cfg get() = configStore.current
        private val base get() = cfg.apiKeys.jellyfinUrl.trimEnd('/')
        private val token get() = cfg.apiKeys.jellyfinToken
        private val reader = ExtrasReader(jellyfin, configStore)

        override suspend fun isPlaying(jellyfinId: String): Boolean {
            val body = jellyfin.getSessionsBody(base, token) ?: return true   // unknown ⇒ treat as playing (never move under a viewer)
            return runCatching {
                (Json.parseToJsonElement(body) as JsonArray).any { s ->
                    ((s as? JsonObject)?.get("NowPlayingItem") as? JsonObject)?.get("Id")?.jsonPrimitive?.contentOrNull?.replace("-", "") == jellyfinId.replace("-", "")
                }
            }.getOrDefault(true)
        }

        override suspend fun isLocked(path: String) = MediaFileLock.isHeld(path)
        override fun exists(path: String) = SystemFileSystem.exists(Path(path))
        override fun listNames(dir: String) = dev.jellystructure.media.listNames(dir)

        @OptIn(ExperimentalForeignApi::class)
        override fun mkdir(path: String) = platform.posix.mkdir(path, 0x1FDu) == 0   // 0775

        @OptIn(ExperimentalForeignApi::class)
        override fun rmdir(path: String) = platform.posix.rmdir(path) == 0

        @OptIn(ExperimentalForeignApi::class)
        override fun rename(from: String, to: String): Boolean {
            if (SystemFileSystem.exists(Path(to))) return false   // never overwrite
            return platform.posix.rename(from, to) == 0
        }

        override suspend fun itemIdAt(path: String): String? = store.allItems().firstOrNull { it.path == path }?.jellyfinId

        override suspend fun readUserData(jellyfinId: String): Map<String, ViewerData> {
            val users = jellyfin.getUsersOrNull(base, token) ?: return emptyMap()
            return users.associate { u -> u.id to (readUserDataFor(u.id, jellyfinId) ?: ViewerData(false, 0, false, 0, null)) }
        }

        override suspend fun readUserDataFor(userId: String, jellyfinId: String): ViewerData? =
            jellyfin.getUserDataBulk(base, token, userId, listOf(jellyfinId)).firstOrNull()?.userData?.let {
                ViewerData(it.played, it.playbackPositionTicks, it.isFavorite, it.playCount, it.lastPlayedDate)
            }

        override suspend fun writeUserData(userId: String, jellyfinId: String, data: ViewerData): Boolean = runCatching {
            jellyfin.setUserData(base, token, userId, jellyfinId, data.played, data.positionTicks, data.lastPlayedDate, data.isFavorite, data.playCount)
        }.getOrDefault(false)

        override suspend fun jellyfinNotify(created: List<String>, deleted: List<String>) {
            jellyfin.notifyMediaUpdated(base, token, created.map { loose.jellyfinView(it) to "Created" } + deleted.map { loose.jellyfinView(it) to "Deleted" })
        }

        override suspend fun readExtras(titleJellyfinId: String): List<MediaExtra>? = reader.read(titleJellyfinId, kind, lib)

        override suspend fun itemPath(jellyfinId: String): String? = jellyfin.getItem(base, token, jellyfinId)?.path?.let { loose.localView(it) }

        override suspend fun pause(ms: Long) = delay(ms)
    }

    companion object {
        /** The running instance, for the Dashboard row and the pipeline's hook (set when constructed in `Main.kt`). */
        @kotlin.concurrent.Volatile
        var current: ExtrasArrangeService? = null
    }
}

@OptIn(ExperimentalForeignApi::class)
internal fun extrasConfigDir(): String = getenv("CONFIG_FILE")?.toKString()?.substringBeforeLast('/', "config")?.ifBlank { "config" } ?: "config"

/** FR-12 — where an extra goes; `null` while its name is empty (the dashed `name` slot) or refused, never a path ending in `/.mkv`. */
internal fun extraTarget(titleDir: String, kind: String, name: String, ext: String, nameError: String?): String? =
    if (nameError != null || name.isEmpty()) null else "$titleDir/${ExtrasVocabulary.folderOf(kind)}/$name.$ext"
