package dev.jellystructure.media

import dev.jellystructure.io.FileIo
import kotlinx.datetime.Clock
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * DEB-10842 (studio FR-14) — what the artwork studio keeps beside the library, under the server's data directory and never under the media
 * folder, where Jellyfin could pick it up: a **recipe** per item and target (`artwork-recipes/{itemId}/{target}/`), and the five newest
 * **previous** files per target (`artwork-history/{itemId}/{target}/{epochMs}.{ext}`).
 *
 * A target is `poster`, `backdrop`, `clearlogo` or `season:<n>`; on disk the colon is a dash (`season-2`).
 */
object ArtworkTargets {
    private val SEASON = Regex("season:(\\d{1,4})")

    /** The canonical target for what a route was given (`fanart` and `logo` are the upload route's own names), or null. */
    fun parse(raw: String): String? = when (raw) {
        "poster" -> "poster"
        "backdrop", "fanart" -> "backdrop"
        "clearlogo", "logo" -> "clearlogo"
        else -> SEASON.matchEntire(raw)?.let { "season:${it.groupValues[1].toInt()}" }
    }

    /** The season number of a `season:<n>` target, or null for the three item-level ones. */
    fun season(target: String): Int? = SEASON.matchEntire(target)?.groupValues?.get(1)?.toInt()

    /** The `ArtworkAsset` name of an item-level target, or null for a season poster. */
    fun asset(target: String): String? = target.takeIf { it == "poster" || it == "backdrop" || it == "clearlogo" }

    fun dirName(target: String): String = target.replace(':', '-')
    fun fromDirName(dir: String): String? = parse(dir.replaceFirst("season-", "season:"))
}

/** One previous file of a target (FR-14.3). [id] is its epoch-millisecond name. */
@Serializable
data class ArtworkPrevious(val id: String, val at: Long, val ext: String, val size: Long, val manual: Boolean, val hasRecipe: Boolean)

/** A recipe as stored (FR-14.1): the studio's own JSON, opaque to the server, and where the picture it started from came from. */
@Serializable
data class StoredRecipe(val recipe: String, val source: String? = null, val at: Int? = null, val episode: String? = null, val savedAt: Long = 0L)

/** What a replaced or cleared file was, held in memory until the write that replaced it has succeeded, so a failed write leaves no copy of the file that is still current. */
class CapturedArtwork internal constructor(
    internal val itemId: String,
    internal val target: String,
    internal val ext: String,
    internal val bytes: ByteArray,
    internal val manual: Boolean,
    internal val recipe: StoredRecipe?,
    internal val recipeSource: ByteArray?,
)

/** A previous file read back for a restore. */
class ArtworkPreviousFile(val ext: String, val bytes: ByteArray, val manual: Boolean, val recipe: StoredRecipe?, val recipeSource: ByteArray?)

class ArtworkVault(dataDir: String, private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() }) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val recipeRoot = "${dataDir.trimEnd('/')}/artwork-recipes"
    private val historyRoot = "${dataDir.trimEnd('/')}/artwork-history"

    private fun dirOf(root: String, itemId: String, target: String) = "$root/${safe(itemId)}/${ArtworkTargets.dirName(target)}"

    /** An item id is a path component here; nothing but its own characters gets through. */
    private fun safe(itemId: String): String = itemId.map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '_' }.joinToString("")

    // --- recipes (FR-14.1) -------------------------------------------------------------------------

    fun readRecipe(itemId: String, target: String): StoredRecipe? = runCatching {
        json.decodeFromString<StoredRecipe>(FileIo.readText(Path("${dirOf(recipeRoot, itemId, target)}/recipe.json")))
    }.getOrNull()

    fun recipeSource(itemId: String, target: String): ByteArray? = readIfExists("${dirOf(recipeRoot, itemId, target)}/source.jpg")

    /** The targets of [itemId] that have a recipe, in a stable order. */
    fun recipeTargets(itemId: String): List<String> = targetsUnder(recipeRoot, itemId).filter { readRecipe(itemId, it) != null }

    /** A new save replaces the recipe (FR-14.1): the JSON, and the source picture when there is one. */
    fun storeRecipe(itemId: String, target: String, recipe: StoredRecipe, source: ByteArray?) {
        deleteRecipe(itemId, target)
        val dir = dirOf(recipeRoot, itemId, target)
        SystemFileSystem.createDirectories(Path(dir))
        if (source != null) FileIo.writeBytes(Path("$dir/source.jpg"), source)
        FileIo.writeText(Path("$dir/recipe.json"), json.encodeToString(StoredRecipe.serializer(), recipe.copy(savedAt = now())))
    }

    fun deleteRecipe(itemId: String, target: String) = removeDir(dirOf(recipeRoot, itemId, target))

    // --- history (FR-14.3) -------------------------------------------------------------------------

    /**
     * Reads [path] (the file a write is about to replace or clear) with its manual flag and the target's current recipe. Null when there is
     * no such file: nothing is replaced, so nothing is kept. Nothing is written until [commit].
     */
    fun capture(itemId: String, target: String, path: String, manual: Boolean): CapturedArtwork? {
        val bytes = readIfExists(path) ?: return null
        return CapturedArtwork(itemId, target, path.substringAfterLast('.', "jpg").lowercase(), bytes, manual, readRecipe(itemId, target), recipeSource(itemId, target))
    }

    /** Puts a captured file into history and keeps the [KEEP] newest. [protect] is an entry a restore is reading, which is never pruned. */
    fun commit(captured: CapturedArtwork, protect: String? = null) {
        val dir = dirOf(historyRoot, captured.itemId, captured.target)
        SystemFileSystem.createDirectories(Path(dir))
        var id = now()
        while (SystemFileSystem.exists(Path("$dir/$id.${captured.ext}"))) id++
        FileIo.writeBytes(Path("$dir/$id.${captured.ext}"), captured.bytes)
        val meta = Meta(captured.manual, captured.recipe)
        FileIo.writeText(Path("$dir/$id.meta.json"), json.encodeToString(Meta.serializer(), meta))
        captured.recipeSource?.let { FileIo.writeBytes(Path("$dir/$id.source.jpg"), it) }
        prune(captured.itemId, captured.target, protect)
    }

    fun list(itemId: String, target: String): List<ArtworkPrevious> {
        val dir = dirOf(historyRoot, itemId, target)
        return entryFiles(dir).mapNotNull { (id, name) ->
            val meta = readMeta(dir, id)
            ArtworkPrevious(
                id = id.toString(), at = id, ext = name.substringAfterLast('.'),
                size = SystemFileSystem.metadataOrNull(Path("$dir/$name"))?.size ?: 0L,
                manual = meta?.manual ?: false, hasRecipe = meta?.recipe != null,
            )
        }
    }

    /** Every target of [itemId] that has a previous file, newest first within each. */
    fun listAll(itemId: String): Map<String, List<ArtworkPrevious>> =
        targetsUnder(historyRoot, itemId).associateWith { list(itemId, it) }.filterValues { it.isNotEmpty() }

    /** The picture of one previous entry, for the strip of small pictures. */
    fun picture(itemId: String, target: String, entryId: String): Pair<String, ByteArray>? {
        val id = entryId.toLongOrNull() ?: return null
        val dir = dirOf(historyRoot, itemId, target)
        val (_, name) = entryFiles(dir).firstOrNull { it.first == id } ?: return null
        return readIfExists("$dir/$name")?.let { name.substringAfterLast('.') to it }
    }

    /** A previous entry with everything a restore needs, or null when it is gone. */
    fun previous(itemId: String, target: String, entryId: String): ArtworkPreviousFile? {
        val id = entryId.toLongOrNull() ?: return null
        val dir = dirOf(historyRoot, itemId, target)
        val (_, name) = entryFiles(dir).firstOrNull { it.first == id } ?: return null
        val bytes = readIfExists("$dir/$name") ?: return null
        val meta = readMeta(dir, id)
        return ArtworkPreviousFile(name.substringAfterLast('.'), bytes, meta?.manual ?: false, meta?.recipe, readIfExists("$dir/$id.source.jpg"))
    }

    /** Drops one entry and its sidecars (a restore has made it the current file). */
    fun drop(itemId: String, target: String, entryId: String) {
        val id = entryId.toLongOrNull() ?: return
        dropEntry(dirOf(historyRoot, itemId, target), id)
    }

    /** An item that leaves the library loses its recipes and history with the rest of its records (FR-14.4). */
    fun purge(itemId: String) {
        removeDir("$recipeRoot/${safe(itemId)}")
        removeDir("$historyRoot/${safe(itemId)}")
    }

    // --- files -------------------------------------------------------------------------------------

    @Serializable
    private data class Meta(val manual: Boolean = false, val recipe: StoredRecipe? = null)

    private fun readMeta(dir: String, id: Long): Meta? =
        runCatching { json.decodeFromString(Meta.serializer(), FileIo.readText(Path("$dir/$id.meta.json"))) }.getOrNull()

    /** The picture files of [dir] as (epoch ms, file name), newest first; the sidecars (`.meta.json`, `.source.jpg`) are not entries. */
    private fun entryFiles(dir: String): List<Pair<Long, String>> {
        if (!SystemFileSystem.exists(Path(dir))) return emptyList()
        return SystemFileSystem.list(Path(dir)).map { it.name }
            .mapNotNull { name -> ENTRY.matchEntire(name)?.let { it.groupValues[1].toLong() to name } }
            .sortedByDescending { it.first }
    }

    private fun prune(itemId: String, target: String, protect: String?) {
        val dir = dirOf(historyRoot, itemId, target)
        val keep = protect?.toLongOrNull()
        entryFiles(dir).filter { it.first != keep }.drop(KEEP).forEach { dropEntry(dir, it.first) }
    }

    private fun dropEntry(dir: String, id: Long) {
        for (name in listOf("$id.jpg", "$id.png", "$id.meta.json", "$id.source.jpg")) removeFile("$dir/$name")
    }

    private fun targetsUnder(root: String, itemId: String): List<String> {
        val dir = "$root/${safe(itemId)}"
        if (!SystemFileSystem.exists(Path(dir))) return emptyList()
        return SystemFileSystem.list(Path(dir)).mapNotNull { ArtworkTargets.fromDirName(it.name) }.sorted()
    }

    private fun readIfExists(path: String): ByteArray? =
        runCatching { if (SystemFileSystem.exists(Path(path))) FileIo.readBytes(Path(path)) else null }.getOrNull()

    private fun removeFile(path: String) { runCatching { if (SystemFileSystem.exists(Path(path))) SystemFileSystem.delete(Path(path)) } }

    /** Two levels at most (an item, then a target), so a plain walk is enough. */
    private fun removeDir(dir: String) {
        runCatching {
            if (!SystemFileSystem.exists(Path(dir))) return
            for (child in SystemFileSystem.list(Path(dir))) {
                if (SystemFileSystem.metadataOrNull(child)?.isDirectory == true) removeDir(child.toString()) else SystemFileSystem.delete(child)
            }
            SystemFileSystem.delete(Path(dir))
        }
    }

    companion object {
        /** Five previous files are kept per target (FR-14.3, FR-14.4). */
        const val KEEP = 5
        private val ENTRY = Regex("(\\d{1,19})\\.(?:jpg|png)")
    }
}
