package dev.jellystructure.media

import dev.jellystructure.model.MediaKind
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * DEB-11529 (a-title-shows-its-extras FR-11) — finds the video files that look like extras but sit where Jellyfin does not look.
 *
 * Read-only: it lists, and nothing moves. [ExtrasFinder.find] walks each film, music-video, home-video and series library's folder tree
 * once and judges each video against the rules below; what Jellyfin has already resolved (an extra it lists, a version, a stacked part, an
 * episode, a sample) is never a candidate, and a file the operator dismissed stays out until its size changes.
 */

/** FR-11 — the vocabulary the signals read. One place, so adding a word adds no other code. */
object ExtrasVocabulary {
    /** Signal 1 — an extras word in a file name, and the kind FR-12 pre-selects for it (an extras word with no better kind is `extra`). */
    val WORDS: List<Pair<String, String>> = listOf(
        "trailer" to "trailer", "teaser" to "trailer",
        "featurette" to "featurette",
        "making of" to "behind_the_scenes", "behind the scenes" to "behind_the_scenes", "bts" to "behind_the_scenes",
        "deleted" to "deleted_scene",
        "interview" to "interview",
        "bonus" to "extra", "extra" to "extra", "special feature" to "extra", "gag reel" to "extra", "blooper" to "extra",
        // The soundcheck of a concert is an extra of it, and acceptance 7's artist folder holds one.
        "soundcheck" to "extra",
    )

    /** Folders Jellyfin reads as extras, as it names them → the wire kind (the same strings [ExtrasReader.kindOf] answers). */
    val JELLYFIN_FOLDERS: Map<String, String> = mapOf(
        "extras" to "extra", "other" to "extra", "behind the scenes" to "behind_the_scenes", "deleted scenes" to "deleted_scene",
        "featurettes" to "featurette", "interviews" to "interview", "scenes" to "scene", "shorts" to "short", "clips" to "clip", "trailers" to "trailer",
    )

    /** Signal 3 — folders people use for bonus material that Jellyfin does not read. */
    val NOT_JELLYFIN_FOLDERS: Set<String> = setOf(
        "bonus", "bonus material", "bonus materials", "bonus features", "bonus disc", "special features", "special feature",
        "extra", "extra material", "extras material", "extra features",
    )

    /** FR-12 — the kinds an extra can be given, in the order the overview lists them: the wire kind, its folder, its label. */
    val KINDS: List<Triple<String, String, String>> = listOf(
        Triple("extra", "extras", "Extra"),
        Triple("behind_the_scenes", "behind the scenes", "Behind the scenes"),
        Triple("featurette", "featurettes", "Featurette"),
        Triple("deleted_scene", "deleted scenes", "Deleted scene"),
        Triple("interview", "interviews", "Interview"),
        Triple("scene", "scenes", "Scene"),
        Triple("short", "shorts", "Short"),
        Triple("clip", "clips", "Clip"),
        Triple("trailer", "trailers", "Trailer"),
    )

    fun folderOf(kind: String): String? = KINDS.firstOrNull { it.first == kind }?.second
}

/** The words of [s], lower-cased, with every run of other characters one space. */
internal fun nameWords(s: String): String {
    val out = StringBuilder()
    var space = true
    for (c in s.lowercase()) {
        if (c.isLetterOrDigit()) { out.append(c); space = false } else if (!space) { out.append(' '); space = true }
    }
    return out.toString().trim()
}

/** Signal 1 — the first extras word in [name] (a whole word or phrase, any case, plural allowed) with the kind it implies. */
fun extrasWordIn(name: String): Pair<String, String>? {
    val w = " ${nameWords(name)} "
    return ExtrasVocabulary.WORDS.firstOrNull { (word, _) -> w.contains(" $word ") || w.contains(" ${word}s ") }
}

private val DISC_RIP = listOf(Regex("""^[a-z]+\d*_t\d{1,3}$"""), Regex("""^vts_\d{2}_\d+$"""), Regex("""^title_?\d{1,3}$"""))
private val DISC_RIP_TAIL = Regex("""[ ._-]*(?:[a-z]+\d*_t\d{1,3}|vts_\d{2}_\d+)$""", RegexOption.IGNORE_CASE)

/** Signal 2 — a disc-rip title name with no real name: MakeMKV's `title_t00`, `A1_t00`, `B3_t00`, DVD's `VTS_01_1`. */
fun isDiscRipName(base: String): Boolean = base.trim().lowercase().let { n -> DISC_RIP.any { it.matches(n) } }

/** FR-12 — the file name with its disc-rip token removed; empty when nothing else is left (the operator must name it). */
fun defaultExtraName(base: String): String =
    if (isDiscRipName(base)) "" else base.replace(DISC_RIP_TAIL, "").trim(' ', '.', '-', '_')

private val STACKED = Regex("""(?i)[ _.-](cd|dvd|pt|part|dis[ck])[ _.-]*[0-9a-d]$""")
private val JELLYFIN_SUFFIX = Regex("""(?i)(?:-(scene|clip|interview|behindthescenes|deleted|featurette|short|other|extra)|[-._ ](trailer|sample))$""")
private val EPISODE_LIKE = Regex("""(?i)(\bs\d{1,2}[ ._-]?e\d{1,3}\b|\b\d{1,2}x\d{1,3}\b|\bepisode[ ._-]?\d+\b|^\d{1,3}[ ._-])""")

/** A stacked part (`-part1`, `-cd1`, `-disc2` …): Jellyfin joins it into one item, so it is not this piece. */
fun isStackedPartName(base: String): Boolean = STACKED.containsMatchIn(base)

/** A file Jellyfin resolves as an extra by its own name (`-featurette`, `-trailer`, `-sample` …). */
fun isJellyfinSuffixedName(base: String): Boolean = JELLYFIN_SUFFIX.containsMatchIn(base)

/** A name that reads as an episode, for a series library. */
fun isEpisodeLikeName(base: String): Boolean = EPISODE_LIKE.containsMatchIn(base)

/** Never a candidate: a version (`<folder> - <label>`), a stacked part, a sample, or a file Jellyfin resolves as an extra by its name. */
fun resolvedByFileName(base: String, dirName: String): Boolean =
    isStackedPartName(base) || isJellyfinSuffixedName(base) || base.startsWith("$dirName - ") ||
        nameWords(base).split(' ').contains("sample") || nameWords(dirName) in setOf("sample", "samples")

/** `Title (2020)` → `Title` and 2020; a name with no year is the whole name and null. */
internal fun parseTitleAndYear(name: String): Pair<String, Int?> {
    val m = Regex("""^(.*?)[ ._(\[-]+((?:19|20)\d\d)(?:\b|[ ._)\]-])""").find(name)
    return if (m != null && m.groupValues[1].isNotBlank()) m.groupValues[1].replace('.', ' ').replace('_', ' ').trim() to m.groupValues[2].toInt()
    else name.replace('.', ' ').replace('_', ' ').trim() to null
}

// ── the finding, as the overview and the Dashboard read it ──

/** One file that looks like an extra, and why. */
@Serializable
data class ExtraCandidate(
    /** Its full local path. */
    val path: String,
    /** Its path relative to the library root. */
    val rel: String,
    @SerialName("size_bytes") val sizeBytes: Long = 0L,
    @SerialName("runtime_ms") val runtimeMs: Long? = null,
    /** `extras_word:<word>` · `disc_rip` · `extras_folder:<name>` · `short` · `not_an_episode`. */
    val signals: List<String> = emptyList(),
    /** True for the file FR-11 proposes as the title's main video: it is listed, but not counted. */
    @SerialName("proposed_main") val proposedMain: Boolean = false,
    @SerialName("default_kind") val defaultKind: String = "extra",
    @SerialName("default_name") val defaultName: String = "",
    @SerialName("name_required") val nameRequired: Boolean = false,
)

/** A title an unassigned finding can be given to (the operator picks, FR-11). */
@Serializable
data class ExtrasTitleChoice(
    @SerialName("main_path") val mainPath: String,
    val title: String,
    val year: Int? = null,
)

/** One title and the files that look like its extras. */
@Serializable
data class ExtrasFinding(
    /** The title's video file (a series: its folder), or `unassigned:<folder>` when FR-11 could not tell which title. */
    val key: String,
    val library: String = "",
    val kind: String = "movie",
    val title: String? = null,
    val year: Int? = null,
    @SerialName("media_id") val mediaId: String? = null,
    @SerialName("jellyfin_id") val jellyfinId: String? = null,
    @SerialName("main_path") val mainPath: String? = null,
    /** True when [mainPath] is FR-11's proposal, not a title Jellyfin has. */
    val proposed: Boolean = false,
    /** The folder the extras go under, relative to the library. */
    val folder: String = "",
    /** FR-12 — the folder the main title moves into first, when its own holds other titles' videos; null when it has one. */
    @SerialName("own_folder") val ownFolder: String? = null,
    /** FR-12 (2026-12-31) — with [ownFolder]: the other titles' videos in that folder, relative to the library, which the move leaves where they are. */
    val others: List<String> = emptyList(),
    val candidates: List<ExtraCandidate> = emptyList(),
    val choices: List<ExtrasTitleChoice> = emptyList(),
    /** `waiting` · `applying` · `moved` · `partial` · `failed`, with what the last Apply said. */
    val state: String = "waiting",
    val steps: List<LooseStep> = emptyList(),
    val error: String? = null,
    /** The `moved_into_extras` entry the last Apply wrote, for *Check again* and *Undo*. */
    @SerialName("history_id") val historyId: Long? = null,
) {
    /** FR-11's count rule for one finding: the candidate files, less the one proposed as the main title. */
    val counted: Int get() = candidates.count { !it.proposedMain }
}

@Serializable
data class ExtrasFindingResult(
    @SerialName("ran_at") val ranAt: Long,
    val running: Boolean = false,
    val applying: Boolean = false,
    val findings: List<ExtrasFinding> = emptyList(),
    val error: String? = null,
) {
    /** FR-11 — the candidate files, refused rows included, less the proposed main titles; the titles that have one. */
    val candidateCount: Int get() = findings.filter { it.state != "moved" }.sumOf { it.counted }
    val titleCount: Int get() = findings.count { it.state != "moved" && it.counted > 0 }
}

// ── what the finder is told about Jellyfin's side ──

class FinderLibrary(val root: String, val kind: MediaKind, val name: String = "")

/** A title row of ours: for a series [path] is its folder, otherwise its video file. */
class FinderTitle(
    val mediaId: String,
    val jellyfinId: String?,
    val title: String,
    val year: Int?,
    val path: String,
    val runtimeMs: Long? = null,
)

class FinderKnown(
    val titles: List<FinderTitle> = emptyList(),
    /** Every path FR-1's read lists as an extra. */
    val extraPaths: Set<String> = emptySet(),
    val episodePaths: Set<String> = emptySet(),
)

private class Vid(val path: String, val dir: String, val name: String, val size: Long) {
    val base: String get() = name.substringBeforeLast('.')
}

class ExtrasFinder(
    /** A file's runtime in ms, or null when it cannot be told; asked only when a rule needs it. */
    private val runtimeOf: suspend (String) -> Long?,
    /** Whether the operator dismissed this file at this size. */
    private val dismissed: (path: String, size: Long) -> Boolean = { _, _ -> false },
) {
    suspend fun find(libraries: List<FinderLibrary>, known: FinderKnown): List<ExtrasFinding> =
        libraries.flatMap { lib -> if (lib.kind == MediaKind.TV_SHOW) findInSeries(lib, known) else findInFolders(lib, known) }
            .sortedBy { it.key }

    // ── film, music-video and home-video libraries ──

    private suspend fun findInFolders(lib: FinderLibrary, known: FinderKnown): List<ExtrasFinding> {
        val root = lib.root.trimEnd('/')
        val videos = ArrayList<Vid>()
        walk(root, videos)
        val byDir = videos.groupBy { it.dir }
        val titleByPath = known.titles.associateBy { it.path }
        val cache = HashMap<String, Long?>()
        suspend fun runtime(v: Vid): Long? = if (cache.containsKey(v.path)) cache[v.path] else (titleByPath[v.path]?.runtimeMs ?: runtimeOf(v.path)).also { cache[v.path] = it }

        // 1 — which videos are candidates, and the signals that picked them.
        val picked = LinkedHashMap<Vid, MutableList<String>>()
        for (v in videos) {
            if (v.path in known.extraPaths || resolvedByName(v) || validlyPlaced(v, root, byDir, tv = false)) continue
            if (dismissed(v.path, v.size)) continue
            if (!sharesFolder(v, root, byDir)) continue
            val signals = ArrayList<String>()
            extrasWordIn(v.base)?.let { signals += "extras_word:${it.first}" }
            if (isDiscRipName(v.base) && !namedByOwnFolder(v, root, byDir)) signals += "disc_rip"
            folderSignal(v, root, byDir)?.let { signals += it }
            if (signals.isNotEmpty()) picked[v] = signals
        }
        // 2 — signal 4: much shorter than the longest video beside it, which counts only together with signal 2.
        for ((dir, group) in picked.entries.groupBy { it.key.dir }) {
            val ripped = group.filter { "disc_rip" in it.value }
            if (ripped.isEmpty()) continue
            val longest = (byDir[dir] ?: emptyList()).mapNotNull { runtime(it) }.maxOrNull() ?: continue
            for (e in ripped) if ((runtime(e.key) ?: continue) * 2 < longest) e.value += "short"
        }

        // 3 — group each candidate under the title it most likely belongs to.
        val candidateSet = picked.keys.map { it.path }.toSet()
        val members = LinkedHashMap<String, MutableList<Vid>>()
        val groups = HashMap<String, FinderGroupResult<Vid>>()
        for (cand in picked.keys) {
            val g = groupOf(cand, root, byDir, titleByPath, candidateSet) { v -> runtime(v) }
            groups.getOrPut(g.key) { g }
            members.getOrPut(g.key) { ArrayList() } += cand
        }
        return members.map { (key, cands) ->
            val g = groups.getValue(key)
            val main = g.main
            val (title, year) = g.row?.let { it.title to it.year } ?: titleOf(main, root)
            val dir = main?.dir ?: g.dir
            val mine = cands.map { it.path }.toSet()
            // FR-12 — the main title gets a folder of its own when it has none: loose in the library root, or beside another title's video.
            val beside = if (main == null) emptyList() else (byDir[dir] ?: emptyList()).filter { o ->
                o.path != main.path && o.path !in mine && !resolvedByName(o) && o.path !in known.extraPaths
            }
            val needsOwn = main != null && (main.dir == root || beside.isNotEmpty())
            ExtrasFinding(
                key = key, library = lib.name.ifBlank { root.substringAfterLast('/') }, kind = lib.kind.name.lowercase(),
                title = title.takeIf { main != null }, year = year,
                mediaId = g.row?.mediaId, jellyfinId = g.row?.jellyfinId,
                mainPath = main?.path, proposed = g.proposed,
                folder = rel(dir, root),
                ownFolder = if (needsOwn) looseFilmFolderName(title, year) else null,
                others = if (needsOwn) beside.filter { it.path !in candidateSet }.map { rel(it.path, root) }.sorted() else emptyList(),
                candidates = cands.sortedBy { it.path }.map { c ->
                    val signals = picked.getValue(c)
                    val kind = extrasWordIn(c.base)?.second ?: ExtrasVocabulary.JELLYFIN_FOLDERS[nameWords(c.dir.substringAfterLast('/'))] ?: "extra"
                    val name = defaultExtraName(c.base)
                    ExtraCandidate(
                        path = c.path, rel = rel(c.path, root), sizeBytes = c.size, runtimeMs = runtime(c),
                        signals = signals, proposedMain = main != null && g.proposed && c.path == main.path,
                        defaultKind = kind, defaultName = name, nameRequired = name.isBlank(),
                    )
                },
                choices = if (main == null) (byDir[g.dir] ?: emptyList()).filter { it.path !in candidateSet && !resolvedByName(it) }.map { v ->
                    val (t, y) = titleByPath[v.path]?.let { it.title to it.year } ?: titleOf(v, root)
                    ExtrasTitleChoice(v.path, t, y)
                } else emptyList(),
            )
        }
    }

    /** Where a candidate belongs: the nearest folder (its own, then each one above) with a title row that is not itself a candidate. */
    private suspend fun groupOf(
        cand: Vid, root: String, byDir: Map<String, List<Vid>>, titleByPath: Map<String, FinderTitle>, candidateSet: Set<String>,
        runtime: suspend (Vid) -> Long?,
    ): FinderGroupResult<Vid> {
        var dir = cand.dir
        while (true) {
            val rows = (byDir[dir] ?: emptyList()).filter { it.path != cand.path && it.path !in candidateSet && it.path in titleByPath && !resolvedByName(it) }
            if (rows.size == 1) return FinderGroupResult(rows[0].path, rows[0], titleByPath[rows[0].path], false, dir)
            if (rows.size > 1) {
                val cb = cand.base.lowercase()
                val best = rows.filter { cb.startsWith(it.base.lowercase()) }.maxByOrNull { it.base.length }
                return if (best != null) FinderGroupResult(best.path, best, titleByPath[best.path], false, dir)
                else FinderGroupResult("unassigned:$dir", null, null, false, dir)
            }
            if (dir == root || !dir.startsWith("$root/")) break
            dir = dir.substringBeforeLast('/')
        }
        // No title row above it: the longest video in its own folder is the proposed main title.
        val all = (byDir[cand.dir] ?: emptyList()).filter { !resolvedByName(it) }
        val longest = all.maxByOrNull { runtime(it) ?: -1L } ?: cand
        return FinderGroupResult(longest.path, longest, titleByPath[longest.path], true, cand.dir)
    }

    private fun titleOf(main: Vid?, root: String): Pair<String, Int?> {
        if (main == null) return "" to null
        val inOwnFolder = main.dir != root && main.dir.startsWith("$root/")
        val fromFolder = if (inOwnFolder) parseTitleAndYear(main.dir.substringAfterLast('/')) else null
        return if (fromFolder != null && (isDiscRipName(main.base) || fromFolder.second != null)) fromFolder else parseTitleAndYear(main.base)
    }

    /** FR-11 signal 2 (2027-01-01) — a disc-rip file alone in a subfolder with a real name: the folder is the title's name, so the file is the title. */
    private fun namedByOwnFolder(v: Vid, root: String, byDir: Map<String, List<Vid>>): Boolean {
        if (v.dir == root || !v.dir.startsWith("$root/")) return false
        val name = v.dir.substringAfterLast('/')
        if (isDiscRipName(name)) return false
        val words = nameWords(name)
        if (words in ExtrasVocabulary.JELLYFIN_FOLDERS || words in ExtrasVocabulary.NOT_JELLYFIN_FOLDERS) return false
        return (byDir[v.dir] ?: emptyList()).count { !resolvedByName(it) } == 1
    }

    private fun resolvedByName(v: Vid): Boolean = resolvedByFileName(v.base, v.dir.substringAfterLast('/'))

    /** In a Jellyfin extras folder that is a direct child of a folder holding the title's video (FR-1 reads it already). */
    private fun validlyPlaced(v: Vid, root: String, byDir: Map<String, List<Vid>>, tv: Boolean): Boolean {
        if (nameWords(v.dir.substringAfterLast('/')) !in ExtrasVocabulary.JELLYFIN_FOLDERS) return false
        val grand = v.dir.substringBeforeLast('/')
        if (grand == root || !grand.startsWith("$root/")) return false
        return tv || (byDir[grand]?.isNotEmpty() == true)
    }

    /** FR-11 — it shares a folder with another video, or sits in a subfolder of a folder that holds one. */
    private fun sharesFolder(v: Vid, root: String, byDir: Map<String, List<Vid>>): Boolean {
        if ((byDir[v.dir]?.size ?: 0) >= 2) return true
        var d = v.dir
        while (d.startsWith("$root/")) {
            d = d.substringBeforeLast('/')
            if (d == root) break
            if (byDir[d]?.isNotEmpty() == true) return true
        }
        return false
    }

    /** Signal 3 — a folder above the file that Jellyfin does not read as extras, or a Jellyfin extras folder in the wrong place. */
    private fun folderSignal(v: Vid, root: String, byDir: Map<String, List<Vid>>): String? {
        var d = v.dir
        while (d.startsWith("$root/")) {
            val name = nameWords(d.substringAfterLast('/'))
            if (name in ExtrasVocabulary.NOT_JELLYFIN_FOLDERS) return "extras_folder:$name"
            if (name in ExtrasVocabulary.JELLYFIN_FOLDERS && !validlyPlaced(Vid("$d/x", d, "x", 0), root, byDir, tv = false)) return "extras_folder:$name"
            d = d.substringBeforeLast('/')
        }
        return null
    }

    // ── series libraries ──

    private suspend fun findInSeries(lib: FinderLibrary, known: FinderKnown): List<ExtrasFinding> {
        val root = lib.root.trimEnd('/')
        val rows = known.titles.filter { it.path.startsWith("$root/") }.associateBy { it.path.trimEnd('/') }
        val out = ArrayList<ExtrasFinding>()
        for (series in listNames(root).filter { !it.startsWith(".") }.sorted()) {
            val sdir = "$root/$series"
            if (!isDir(sdir)) continue
            val row = rows[sdir] ?: continue
            val videos = ArrayList<Vid>()
            walk(sdir, videos)
            val byDir = videos.groupBy { it.dir }
            val cands = ArrayList<ExtraCandidate>()
            for (v in videos.sortedBy { it.path }) {
                if (v.path in known.extraPaths || v.path in known.episodePaths || resolvedByName(v) || isEpisodeLikeName(v.base)) continue
                if (validlyPlaced(v, sdir.substringBeforeLast('/'), byDir, tv = true) || dismissed(v.path, v.size)) continue
                val signals = ArrayList<String>()
                extrasWordIn(v.base)?.let { signals += "extras_word:${it.first}" }
                if (isDiscRipName(v.base)) signals += "disc_rip"
                folderSignal(v, sdir.substringBeforeLast('/'), byDir)?.let { signals += it }
                if (signals.isEmpty()) signals += "not_an_episode"
                val name = defaultExtraName(v.base)
                cands += ExtraCandidate(
                    path = v.path, rel = rel(v.path, root), sizeBytes = v.size, signals = signals,
                    defaultKind = extrasWordIn(v.base)?.second ?: ExtrasVocabulary.JELLYFIN_FOLDERS[nameWords(v.dir.substringAfterLast('/'))] ?: "extra",
                    defaultName = name, nameRequired = name.isBlank(),
                )
            }
            if (cands.isNotEmpty()) out += ExtrasFinding(
                key = sdir, library = lib.name.ifBlank { root.substringAfterLast('/') }, kind = "series", title = row.title, year = row.year,
                mediaId = row.mediaId, jellyfinId = row.jellyfinId, mainPath = sdir, folder = rel(sdir, root), candidates = cands,
            )
        }
        return out
    }

    // ── the disk ──

    private fun walk(dir: String, into: MutableList<Vid>) {
        for (n in listNames(dir).sorted()) {
            if (n.startsWith(".") || n.endsWith(".trickplay")) continue
            val p = "$dir/$n"
            val meta = SystemFileSystem.metadataOrNull(Path(p)) ?: continue
            if (meta.isDirectory) walk(p, into) else if (meta.isRegularFile && isVideoFile(n)) into += Vid(p, dir, n, meta.size)
        }
    }

    private fun isDir(p: String) = SystemFileSystem.metadataOrNull(Path(p))?.isDirectory == true

    private fun rel(path: String, root: String) = path.removePrefix("$root/").removePrefix(root)
}

/** [ExtrasFinder.groupOf]'s answer: the finding's key, its main video (null when unassigned) and its row. */
private class FinderGroupResult<V>(val key: String, val main: V?, val row: FinderTitle?, val proposed: Boolean, val dir: String)
