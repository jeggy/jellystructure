package dev.jellystructure.media

import dev.jellystructure.model.MediaExtra
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * DEB-11529 (a-title-shows-its-extras FR-13) — puts a title's files where Jellyfin looks, in the order phase 316 fixed
 * ([LooseFilmMover]'s): preconditions re-checked at the press, then renames only (never a copy, never over an existing file,
 * rolled back whole on the first failure), then Jellyfin told once, then watch data carried to the new ids, then a read to
 * prove it.
 *
 * What this runs is the extras half of FR-13. A main title that has to move into a folder of its own is not moved here: that
 * is [LooseFilmMover]'s move, run first by [ExtrasArrangeService] with the same ports as the loose-films page, and this runs
 * after it against the title's new place. Every outside effect is behind [ExtrasPorts], so the order and the failure rules are
 * tested with fakes (acceptance 9).
 */
class ExtraMove(val oldPath: String, val newPath: String, val kind: String, val name: String)

/** One rename, as recorded: the file's old and new full paths. */
@Serializable
data class MovedFile(val from: String, val to: String)

/** What [ExtrasMover.move] needs to know about the title the extras go under. */
class ExtrasTitle(
    val title: String,
    /** The title's video as it is *now* (a series: its folder). */
    val mainPath: String,
    val jellyfinId: String?,
    val extras: List<ExtraMove>,
)

class ExtrasMoveResult(
    /** `moved` · `partial` (the files are in place, a later step did not finish) · `failed` (nothing changed). */
    val state: String,
    val steps: List<LooseStep>,
    val error: String?,
    val files: List<MovedFile>,
)

/** The outside effects of an extras move. Production in [ExtrasArrangeService]; fakes in the tests. */
interface ExtrasPorts {
    suspend fun isPlaying(jellyfinId: String): Boolean
    suspend fun isLocked(path: String): Boolean
    fun exists(path: String): Boolean
    fun listNames(dir: String): List<String>
    fun mkdir(path: String): Boolean
    fun rmdir(path: String): Boolean
    /** A same-filesystem `rename`; false (nothing changed) when [to] exists or the rename fails. */
    fun rename(from: String, to: String): Boolean
    /** The Jellyfin item that is the file at [path] right now (our row's id), or null. */
    suspend fun itemIdAt(path: String): String?
    suspend fun readUserData(jellyfinId: String): Map<String, ViewerData>
    suspend fun readUserDataFor(userId: String, jellyfinId: String): ViewerData?
    suspend fun writeUserData(userId: String, jellyfinId: String, data: ViewerData): Boolean
    /** One library scan of the affected folders: [created] folders, [deleted] files. Never a per-item refresh. */
    suspend fun jellyfinNotify(created: List<String>, deleted: List<String>)
    /** FR-1's read of the title's extras, paths mapped to local ones; null when it cannot be made. */
    suspend fun readExtras(titleJellyfinId: String): List<MediaExtra>?
    /** The local path Jellyfin reports for [jellyfinId] now. */
    suspend fun itemPath(jellyfinId: String): String?
    suspend fun pause(ms: Long)
}

class ExtrasMover(private val ports: ExtrasPorts, private val attempts: Int = ATTEMPTS, private val settleMs: Long = SETTLE_MS) {

    suspend fun move(t: ExtrasTitle): ExtrasMoveResult {
        val steps = ArrayList<LooseStep>()
        fun step(name: String, ok: Boolean, detail: String) { steps += LooseStep(name, ok, detail) }
        fun failed(reason: String) = ExtrasMoveResult("failed", steps.toList(), reason, emptyList())

        // ── 1 — preconditions, re-checked at the press ──
        val oldIds = HashMap<String, String?>()
        for (e in t.extras) {
            if (!ports.exists(e.oldPath)) { step("check", false, "${e.oldPath.substringAfterLast('/')} is not where it was read"); return failed("${e.oldPath.substringAfterLast('/')} is no longer where it was read") }
            if (ports.exists(e.newPath)) { step("check", false, "${e.newPath.substringAfterLast('/')} already exists"); return failed("${e.newPath.substringAfterLast('/')} already exists") }
            if (ports.isLocked(e.oldPath)) { step("check", false, "A job is working on ${e.oldPath.substringAfterLast('/')}"); return failed("A job is working on ${e.oldPath.substringAfterLast('/')}") }
            val id = runCatching { ports.itemIdAt(e.oldPath) }.getOrNull()
            oldIds[e.oldPath] = id
            if (id != null && ports.isPlaying(id)) { step("check", false, "Someone is playing ${e.oldPath.substringAfterLast('/')}"); return failed("Someone is playing ${e.oldPath.substringAfterLast('/')} right now") }
        }
        if (t.extras.map { it.newPath }.distinct().size != t.extras.size) { step("check", false, "Two files go to one name"); return failed("Two files go to one name") }
        val userData = t.extras.associate { e -> e.oldPath to (oldIds[e.oldPath]?.let { id -> runCatching { ports.readUserData(id) }.getOrNull() }.orEmpty()) }
        val withData = userData.values.count { m -> m.values.any { !it.isEmpty() } }
        step("check", true, "Nobody is playing them; $withData of ${t.extras.size} ${if (t.extras.size == 1) "file has" else "files have"} watch data")

        // ── 2 — rename, never copy ──
        val pairs = ArrayList<MovedFile>()
        for (e in t.extras) pairs += filePairs(e)
        val made = ArrayList<String>()
        val done = ArrayList<MovedFile>()
        fun undoAll() {
            for (p in done.asReversed()) ports.rename(p.to, p.from)
            for (d in made.asReversed()) ports.rmdir(d)
        }
        for (p in pairs) {
            val parent = p.to.substringBeforeLast('/')
            for (d in missingDirs(parent)) { if (!ports.mkdir(d)) { undoAll(); step("move", false, "Couldn't create ${d.substringAfterLast('/')}; everything was put back"); return failed("Couldn't create ${d.substringAfterLast('/')}; nothing was changed") }; made += d }
            if (!ports.rename(p.from, p.to)) {
                undoAll()
                step("move", false, "Couldn't move ${p.from.substringAfterLast('/')}; everything was put back")
                return failed("Couldn't move ${p.from.substringAfterLast('/')}; nothing was changed")
            }
            done += p
        }
        step("move", true, "${done.size} ${if (done.size == 1) "file" else "files"} renamed into place")

        // ── 3-5 — Jellyfin, the watch data, the read that proves it ──
        val problems = settle(t, userData, steps)
        return ExtrasMoveResult(if (problems.isEmpty()) "moved" else "partial", steps.toList(), problems.takeIf { it.isNotEmpty() }?.joinToString("; "), done.toList())
    }

    /**
     * FR-13 step 6, alone: no move and no scan (*Check again*). Reads the title's extras once more and says whether every one is listed
     * with its chosen kind and name.
     */
    suspend fun check(t: ExtrasTitle): ExtrasMoveResult {
        val steps = ArrayList<LooseStep>()
        val problems = verify(t, steps, attempts = 1)
        return ExtrasMoveResult(if (problems.isEmpty()) "moved" else "partial", steps.toList(), problems.takeIf { it.isNotEmpty() }?.joinToString("; "), emptyList())
    }

    private suspend fun settle(t: ExtrasTitle, userData: Map<String, Map<String, ViewerData>>, steps: MutableList<LooseStep>): List<String> {
        // The title folders the extras went under (`<title>/<kind folder>/<file>`) are the ones Jellyfin is asked to look at again.
        ports.jellyfinNotify(t.extras.map { it.newPath.substringBeforeLast('/').substringBeforeLast('/') }.distinct(), t.extras.map { it.oldPath })
        val problems = ArrayList<String>()
        val found = waitForExtras(t, attempts)
        // FR-13 step 4 — watch data goes to the extra's new id when Jellyfin has none there.
        var restored = 0
        for (e in t.extras) {
            val id = found[e.newPath]?.jellyfinId ?: continue
            for ((user, data) in userData[e.oldPath].orEmpty()) {
                if (data.isEmpty()) continue
                val now = runCatching { ports.readUserDataFor(user, id) }.getOrNull()
                if (now == null || now.isEmpty()) { if (ports.writeUserData(user, id, data)) restored++ }
            }
        }
        steps += LooseStep("jellyfin", found.size == t.extras.size,
            if (found.size == t.extras.size) "Found ${t.extras.size} ${if (t.extras.size == 1) "extra" else "extras"}" + (if (restored > 0) "; watch data put back for $restored" else "")
            else "Jellyfin hasn't found it in its new place yet")
        if (found.size != t.extras.size) problems += "Jellyfin hasn't found it in its new place yet"
        problems += verify(t, steps, attempts = 0, found = found)
        return problems
    }

    /** Reads the title's extras until each of [ExtrasTitle.extras] is listed (by path), up to [tries] passes; the ones listed by then. */
    private suspend fun waitForExtras(t: ExtrasTitle, tries: Int): Map<String, MediaExtra> {
        val id = t.jellyfinId ?: return emptyMap()
        repeat(tries.coerceAtLeast(1)) { pass ->
            if (pass > 0) ports.pause(settleMs)
            val read = runCatching { ports.readExtras(id) }.getOrNull()
            if (read != null) {
                val byPath = read.associateBy { it.path }
                val got = t.extras.mapNotNull { e -> byPath[e.newPath]?.let { e.newPath to it } }.toMap()
                if (got.size == t.extras.size || pass == tries - 1) return got
            } else if (pass == tries - 1) return emptyMap()
        }
        return emptyMap()
    }

    /** Step 6's checks. [found] is what [waitForExtras] listed; when null this reads for itself, [attempts] passes. */
    private suspend fun verify(t: ExtrasTitle, steps: MutableList<LooseStep>, attempts: Int, found: Map<String, MediaExtra>? = null): List<String> {
        if (t.jellyfinId == null) { steps += LooseStep("verify", false, "Jellyfin has no item for the title yet"); return listOf("Jellyfin has no item for the title yet") }
        val listed = found ?: waitForExtras(t, attempts)
        val bad = ArrayList<String>()
        for (e in t.extras) {
            val x = listed[e.newPath]
            when {
                x == null -> bad += "${e.name} is not listed as an extra yet"
                x.kind != e.kind -> bad += "${e.name} is listed as ${x.kind}, not ${e.kind}"
                !x.name.equals(e.name, ignoreCase = true) -> bad += "${e.name} is listed as \"${x.name}\""
            }
        }
        val at = runCatching { ports.itemPath(t.jellyfinId) }.getOrNull()
        if (at != t.mainPath) bad += "The title's own item is at ${at ?: "no path"}"
        steps += LooseStep("verify", bad.isEmpty(), if (bad.isEmpty()) "Every extra is listed with its kind and name, and the title plays" else bad.joinToString("; "))
        return bad
    }

    /**
     * Undo (FR-13 step 7): renames each recorded file back while every new path is unchanged and every old path is free, then runs steps
     * 3–5 the other way. Refused, with nothing changed, otherwise.
     */
    suspend fun undo(files: List<MovedFile>, t: ExtrasTitle, idBefore: String?): ExtrasMoveResult {
        val steps = ArrayList<LooseStep>()
        fun failed(reason: String) = ExtrasMoveResult("failed", steps.toList(), reason, emptyList())
        for (p in files) {
            if (!ports.exists(p.to)) { steps += LooseStep("check", false, "${p.to.substringAfterLast('/')} has moved since"); return failed("${p.to.substringAfterLast('/')} is no longer where Apply put it") }
            if (ports.exists(p.from)) { steps += LooseStep("check", false, "${p.from.substringAfterLast('/')} is taken"); return failed("${p.from.substringAfterLast('/')} — its old place — is taken") }
        }
        val ids = t.extras.associate { e -> e.newPath to ports.itemIdOf(idBefore, e) }
        val data = t.extras.associate { e -> e.newPath to (ids[e.newPath]?.let { id -> runCatching { ports.readUserData(id) }.getOrNull() }.orEmpty()) }
        val back = ArrayList<MovedFile>()
        for (p in files.asReversed()) {
            for (d in missingDirs(p.from.substringBeforeLast('/'))) ports.mkdir(d)
            if (!ports.rename(p.to, p.from)) {
                for (b in back.asReversed()) ports.rename(b.from, b.to)
                steps += LooseStep("move", false, "Couldn't move ${p.to.substringAfterLast('/')} back; everything was put as it was")
                return failed("Couldn't move ${p.to.substringAfterLast('/')} back; nothing was changed")
            }
            back += MovedFile(p.to, p.from)
        }
        for (d in files.map { it.to.substringBeforeLast('/') }.distinct().sortedByDescending { it.length }) if (ports.listNames(d).isEmpty()) ports.rmdir(d)
        steps += LooseStep("move", true, "${files.size} ${if (files.size == 1) "file" else "files"} renamed back")
        ports.jellyfinNotify(listOf(t.mainPath.substringBeforeLast('/')), t.extras.map { it.newPath })
        // The other way round: the title's read must no longer list them, and watch data goes to the items they are again.
        var restored = 0
        repeat(attempts.coerceAtLeast(1)) { pass ->
            if (pass > 0) ports.pause(settleMs)
            for (e in t.extras) {
                val id = runCatching { ports.itemIdAt(e.oldPath) }.getOrNull() ?: continue
                for ((user, d) in data[e.newPath].orEmpty()) {
                    if (d.isEmpty()) continue
                    val now = runCatching { ports.readUserDataFor(user, id) }.getOrNull()
                    if (now == null || now.isEmpty()) { if (ports.writeUserData(user, id, d)) restored++ }
                }
            }
            if (restored > 0) return@repeat
        }
        val still = t.jellyfinId?.let { id -> runCatching { ports.readExtras(id) }.getOrNull()?.filter { x -> t.extras.any { it.newPath == x.path } } }.orEmpty()
        steps += LooseStep("verify", still.isEmpty(), if (still.isEmpty()) "Jellyfin no longer lists them as extras" else "Jellyfin still lists ${still.size} of them as extras")
        return ExtrasMoveResult(if (still.isEmpty()) "moved" else "partial", steps.toList(), if (still.isEmpty()) null else "Jellyfin hasn't caught up yet", back.toList())
    }

    // ── the pure parts ──

    /** The renames of one extra: its video first, then everything named after it (subtitles, NFO, artwork, `.trickplay/`). */
    private fun filePairs(e: ExtraMove): List<MovedFile> {
        val oldDir = e.oldPath.substringBeforeLast('/')
        val newDir = e.newPath.substringBeforeLast('/')
        return planExtraFiles(e.oldPath.substringAfterLast('/'), e.newPath.substringAfterLast('/'), ports.listNames(oldDir))
            .map { (from, to) -> MovedFile("$oldDir/$from", "$newDir/$to") }
    }

    /** The directories of [dir] that do not exist yet, outermost first. */
    private fun missingDirs(dir: String): List<String> {
        val out = ArrayList<String>()
        var d = dir
        while (d.isNotEmpty() && !ports.exists(d)) { out += d; d = d.substringBeforeLast('/', "") }
        return out.asReversed()
    }

    companion object {
        /** FR-316-4 step 5's two minutes, in passes: Jellyfin takes a moment to read the folder. */
        const val ATTEMPTS = 40
        const val SETTLE_MS = 3_000L

        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}

/** A title's extras are read by their path: the id an old file had is the row's. */
private suspend fun ExtrasPorts.itemIdOf(titleId: String?, e: ExtraMove): String? =
    titleId?.let { id -> runCatching { readExtras(id) }.getOrNull()?.firstOrNull { it.path == e.newPath }?.jellyfinId }

/**
 * FR-13 step 2 — the files that go with one video when it is renamed [newName]: the video itself, then every entry of its folder named
 * after it (`<base>.<…>` subtitles and NFO, `<base>-<…>` artwork, `<base>.trickplay/`). An entry that belongs to another, longer-named
 * video (`A.mkv` and `A.B.mkv`) goes with that one, and another video is never an entry.
 */
fun planExtraFiles(oldVideo: String, newVideo: String, folderEntries: Collection<String>): List<Pair<String, String>> {
    val oldBase = oldVideo.substringBeforeLast('.')
    val newBase = newVideo.substringBeforeLast('.')
    val otherBases = folderEntries.filter { isVideoFile(it) && it != oldVideo }.map { it.substringBeforeLast('.') }
    val out = ArrayList<Pair<String, String>>()
    out += oldVideo to newVideo
    for (e in folderEntries.sorted()) {
        if (e == oldVideo || isVideoFile(e)) continue
        if (!(e.startsWith("$oldBase.") || e.startsWith("$oldBase-"))) continue
        if (otherBases.any { b -> b.length > oldBase.length && (e.startsWith("$b.") || e.startsWith("$b-")) }) continue
        out += e to newBase + e.substring(oldBase.length)
    }
    return out
}
