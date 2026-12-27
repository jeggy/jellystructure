package dev.jellystructure.media

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.log.Logger
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/** How an admin artwork write ended. [Written.changed] is false only for a *Clear* that found nothing to remove. */
sealed interface ArtworkWrite {
    data class Written(val item: MediaItem, val changed: Boolean = true) : ArtworkWrite
    data class Refused(val status: Int, val message: String) : ArtworkWrite
}

/** The recipe a studio save (or a restore) leaves beside the file it wrote (FR-14.1). */
class RecipeToKeep(val recipe: StoredRecipe, val source: ByteArray?)

/**
 * DEB-10842 (studio FR-5.1, FR-14.3; home-video spec A-1, A-2) — **the one place an admin write puts, replaces or removes an item's poster,
 * backdrop, logo or season poster by hand.** `POST …/artwork/upload`, the studio's `POST …/artwork/studio` and a restore all come through
 * [write], and `/{asset}/clear` through [clear], so the `.manual` marker, `lockedArtwork`, the Phase 316 root refusal and the Jellyfin
 * refresh cannot drift apart. A write that downloads (a TMDB candidate, *Paste URL*, a season poster's candidate) keeps its own download and
 * goes through [replacing], so what it replaces reaches history the same way.
 *
 * Before any of them replaces or clears a file, the old one is [ArtworkVault.capture]d and, once the write has succeeded, committed to
 * history, so a failed write leaves no second copy of the file that is still current. No automatic path comes through here: the scan,
 * `fetch_artwork` and every sweep never call it, and a home video's file is therefore only ever one the admin made.
 *
 * Jellyfin is asked for the light `refreshItem` (`ValidationOnly`), never `ReplaceAllMetadata` (home-video spec FR-4).
 */
class ArtworkAdminWrites(
    private val store: MediaStore,
    private val artwork: ArtworkDownloader,
    private val jellyfin: JellyfinClient,
    private val configStore: ConfigStore,
    /** Null where nothing is kept (a test of an older route); the writes are the same, only history and recipes are skipped. */
    val vault: ArtworkVault?,
) {
    /**
     * Puts [bytes] where [target] lives and locks it. [label] names the target in a refusal's text (the upload route's own `type`). [recipe]
     * replaces the target's recipe; null removes it, because a file the admin put there another way is not what the old recipe made.
     * [protect] is a history entry a restore is still reading.
     */
    suspend fun write(item: MediaItem, target: String, bytes: ByteArray, recipe: RecipeToKeep? = null, label: String = target, protect: String? = null): ArtworkWrite {
        // Phase 168 follow-up fix: a music video shares its folder with siblings, so it needs the same per-basename convention as
        // everything else in ArtworkDownloader — see assetFilePath's doc comment.
        val dest = artwork.targetPath(item, target) ?: return ArtworkWrite.Refused(400, "This title has no $label.")
        val asset = ArtworkTargets.asset(target)
        // Phase 316 (FR-316-2) — never a folder-named image in a library root.
        if (asset != null) refuseRootFolderImage(dest)?.let { reason ->
            return ArtworkWrite.Refused(409, "This film's file sits in the library's root folder, so a $label there would show on every film. ($reason)")
        }
        val captured = vault?.capture(item.id, target, dest, artwork.isManual(dest))
        artwork.writeFileAtomically(dest, bytes)
        Logger.info("Artwork uploaded: $dest (${bytes.size} bytes)")

        // Phase 133: mark poster/backdrop as manually chosen (survives the next TMDB sync) and point the admin at the file we just wrote —
        // an upload has no TMDB file_path, so posterPath/backdropPath would otherwise stay stale and the upload would be invisible in the
        // admin (Ravilo already renders on-disk artwork and would show it).
        // Phase 151: lock the FILE too, for every asset (clearlogo and a season poster included — neither has a MediaItem field to lock,
        // so the on-disk marker is their only protection).
        if (asset != null) artwork.markAssetManual(item, asset) else artwork.markManual(dest)
        val updated = when (asset) {
            ArtworkAsset.POSTER -> item.copy(posterPath = "/tv/image/${item.id}/poster", lockedArtwork = (item.lockedArtwork + asset).distinct())
            ArtworkAsset.BACKDROP -> item.copy(backdropPath = "/tv/image/${item.id}/backdrop", lockedArtwork = (item.lockedArtwork + asset).distinct())
            ArtworkAsset.CLEARLOGO -> item.copy(lockedArtwork = (item.lockedArtwork + asset).distinct())
            else -> item
        }
        // respectArtworkLock = false: this IS the explicit operator action that sets the lock, so it must be allowed to change the locked value (Phase 151).
        if (updated !== item) store.updateOne(updated, respectArtworkLock = false)
        settle(item.id, target, captured, recipe, protect)
        refresh(item)
        return ArtworkWrite.Written(updated)
    }

    /**
     * Runs a write that puts its own file ([block] answers whether it did: a TMDB candidate, a pasted URL) with the old file kept for
     * *Previous* when it did. A write that failed leaves the file and its recipe as they were.
     */
    suspend fun replacing(item: MediaItem, target: String, block: suspend () -> Boolean): Boolean {
        val dest = artwork.targetPath(item, target)
        val captured = dest?.let { vault?.capture(item.id, target, it, artwork.isManual(it)) }
        val ok = block()
        if (ok) settle(item.id, target, captured, recipe = null, protect = null)
        return ok
    }

    /**
     * Phase 174 (FR-174-4) — removes [asset] entirely (file, `.manual` marker, `.src`), unlocks it, and keeps the old file in history.
     * A home video's file is removed only when it carries a `.manual` marker (home-video spec A-2): a picture the admin did not make is
     * not this route's to take away.
     */
    suspend fun clear(item: MediaItem, asset: String): ArtworkWrite {
        val dest = artwork.assetPath(item, asset) ?: return ArtworkWrite.Refused(400, "asset must be poster, backdrop, or clearlogo")
        if (item.kind == MediaKind.HOME_VIDEO && SystemFileSystem.exists(Path(dest)) && !artwork.isManual(dest)) {
            return ArtworkWrite.Refused(409, "This picture was not made or uploaded here, so it stays.")
        }
        val captured = vault?.capture(item.id, asset, dest, artwork.isManual(dest))
        val removed = artwork.clearAsset(item, asset)
        // Phase 151 interaction: releasing the lock is not optional. `preserveLockedArtwork` restores the STORED posterPath/backdropPath for
        // every locked asset on each scan-derived write — leave the lock in place and the now-null path is pinned null forever, so
        // fetch_artwork can re-download the file but nothing can ever point at it again (and the UI keeps badging a lock on an image
        // that no longer exists).
        val unlocked = item.lockedArtwork.filterNot { it == asset }
        val updated = when (asset) {
            ArtworkAsset.POSTER -> item.copy(posterPath = null, lockedArtwork = unlocked)
            ArtworkAsset.BACKDROP -> item.copy(backdropPath = null, lockedArtwork = unlocked)
            else -> item.copy(lockedArtwork = unlocked)  // clearlogo has no MediaItem field
        }
        store.updateOne(updated, respectArtworkLock = false)
        // FR-14.1: Clear deletes the recipe; the old file's own recipe went into history with it.
        if (removed) settle(item.id, asset, captured, recipe = null, protect = null) else vault?.deleteRecipe(item.id, asset)
        // Same reason a write refreshes: Jellyfin otherwise keeps serving its cached copy of an image that is no longer on disk.
        refresh(item)
        return ArtworkWrite.Written(updated, changed = removed)
    }

    /** What a restore brings back: [id]'s file, written through [write] (so it is locked), its recipe with it, and the entry itself no longer in the list once it is current. */
    suspend fun restore(item: MediaItem, target: String, id: String): ArtworkWrite {
        val v = vault ?: return ArtworkWrite.Refused(404, "Nothing is kept for this title.")
        val prev = v.previous(item.id, target, id) ?: return ArtworkWrite.Refused(404, "That previous picture is gone.")
        val kept = prev.recipe?.let { RecipeToKeep(it, prev.recipeSource) }
        val result = write(item, target, prev.bytes, kept, protect = id)
        if (result is ArtworkWrite.Written) v.drop(item.id, target, id)
        return result
    }

    private suspend fun settle(itemId: String, target: String, captured: CapturedArtwork?, recipe: RecipeToKeep?, protect: String?) {
        val v = vault ?: return
        runCatching {
            captured?.let { v.commit(it, protect) }
            if (recipe != null) v.storeRecipe(itemId, target, recipe.recipe, recipe.source) else v.deleteRecipe(itemId, target)
        }.onFailure { Logger.warn("Artwork history/recipe not kept for '$itemId' $target: ${it.message}") }
    }

    private suspend fun refresh(item: MediaItem) {
        val cfg = configStore.current
        if (!item.jellyfinId.isNullOrBlank() && cfg.apiKeys.jellyfinUrl.isNotBlank()) {
            jellyfin.refreshItem(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, item.jellyfinId)
        }
    }
}
