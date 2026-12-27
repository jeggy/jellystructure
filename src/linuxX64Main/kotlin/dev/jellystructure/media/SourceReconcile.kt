package dev.jellystructure.media

import kotlinx.serialization.Serializable
import dev.jellystructure.config.LibraryMapping
import dev.jellystructure.log.Logger
import dev.jellystructure.model.MediaItem
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlin.concurrent.AtomicReference

/**
 * DEB-5709 (FR-4) — a full scan found that Jellyfin no longer lists [gone] of the [held] titles it had held (not flagged, with a Jellyfin
 * id), which is more than half at once, or the whole library: that looks like a failed read, so none were flagged. [at] is epoch seconds.
 */
@Serializable
data class HeldBack(val at: Long, val gone: Int, val held: Int)

/** The last hold, in memory only: after a restart the next full scan sets it again if it still applies (FR-4). */
object LibraryHold {
    private val ref = AtomicReference<HeldBack?>(null)
    val current: HeldBack? get() = ref.value
    fun set(hold: HeldBack?) { ref.value = hold }
}

/** FR-2 — said in Activity when a full scan's read of Jellyfin failed, and by the hand-flag route (503) when its re-read fails. */
const val JELLYFIN_READ_FAILED_SENTENCE = "Scan stopped: Jellyfin's library could not be read, so nothing was marked missing. The next scan tries again."

/** FR-3 — said in Activity when a scan holds back a mass removal. */
fun heldBackSentence(gone: Int, held: Int) =
    "Scan: Jellyfin no longer lists $gone of $held titles. More than half at once looks like a failed read, so none were marked missing. " +
        "If they really were removed, use Flag them missing on the Library page."

/** What [MediaStore.reconcileWithSource] did: the titles it newly flagged, and the hold when it refused to flag. */
class SourceReconcile(val newlyMissing: List<MediaItem>, val heldBack: HeldBack?)

/** DEB-11060 — the [MediaItem.missingReason] of a title Jellyfin lists but whose own file is gone from disk. */
const val MISSING_REASON_FILE = "file"

/** DEB-11060 (FR-2) — said in Activity, once per library, when a full scan could not read a library's root folder. */
fun libraryFolderUnreadableSentence(libraryName: String) =
    "Scan: library $libraryName's folder could not be read, so no title in it was checked for a missing file."

/**
 * DEB-11060 (FR-1, FR-2) — the file check of a full scan. [of] answers for one title: `true` its own `path` does not exist, `false` it does,
 * `null` it was not checked. Not checked: a blank path, a path under no configured library root, and every title in a library whose root
 * folder does not exist or holds no entries (a drive or bind mount that did not come up leaves exactly that). [unreadable] names those libraries.
 * Reads the filesystem through [exists] and [hasEntries], so it runs where the scanner reads files and nowhere else.
 */
class FileCheck(
    libraries: List<LibraryMapping>,
    private val exists: (String) -> Boolean = { SystemFileSystem.exists(Path(it)) },
    hasEntries: (String) -> Boolean = { root -> runCatching { SystemFileSystem.list(Path(root)).isNotEmpty() }.getOrDefault(false) },
) {
    private val roots = libraries.filter { !it.skip && it.localPath.isNotBlank() }
        .map { it to it.localPath.trimEnd('/') }.filter { it.second.isNotEmpty() }
        .sortedByDescending { it.second.length }   // the deepest root owns a path two libraries both cover
    private val readable = roots.associate { (lib, root) -> root to (exists(root) && hasEntries(root)) }
    val unreadable: List<LibraryMapping> = roots.filter { readable[it.second] == false }.map { it.first }

    fun of(item: MediaItem): Boolean? {
        val path = item.path.takeIf { it.isNotBlank() } ?: return null
        val root = roots.firstOrNull { path == it.second || path.startsWith(it.second + "/") }?.second ?: return null
        if (readable[root] != true) return null
        return !exists(path)
    }
}

/** A [FileCheck] over [libraries] that says, once per library whose root could not be read, so in Activity (FR-2). */
suspend fun fileCheckWithWarnings(libraries: List<LibraryMapping>): FileCheck =
    FileCheck(libraries).also { check -> check.unreadable.forEach { Logger.warn(libraryFolderUnreadableSentence(it.name), "scan") } }
