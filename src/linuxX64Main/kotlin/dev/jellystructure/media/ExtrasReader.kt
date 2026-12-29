package dev.jellystructure.media

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.JellyfinExtraRead
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.LibraryMapping
import dev.jellystructure.log.Logger
import dev.jellystructure.model.MediaExtra
import dev.jellystructure.model.MediaKind
import kotlin.concurrent.AtomicReference
import kotlin.time.TimeSource

/**
 * DEB-11501 (a-title-shows-its-extras FR-1, FR-2, FR-5) — reads the extras Jellyfin resolved for a title: its `SpecialFeatures` and
 * `LocalTrailers`, and for a series each season's too. jellystructure applies no folder or name rule of its own; it keeps what Jellyfin
 * grouped, leaves out theme videos, theme songs, samples and anything that is not a video, and writes nothing.
 *
 * [read] answers null when it cannot tell (no Jellyfin, no account to ask as, any read failed): the caller keeps the stored list (FR-2).
 * An empty list is Jellyfin saying the title has none.
 */
class ExtrasReader(private val jellyfin: JellyfinClient, private val configStore: ConfigStore) {
    private class Account(val id: String, val at: TimeSource.Monotonic.ValueTimeMark)
    private val account = AtomicReference<Account?>(null)
    /** When the account lookup last failed: a scan reads hundreds of titles, and a Jellyfin that cannot list its users answers every one of them the same, so it is asked again after [FAILED_LOOKUP_TTL], not per title. */
    private val lookupFailedAt = AtomicReference<TimeSource.Monotonic.ValueTimeMark?>(null)

    /** An account that sees every item: Jellyfin answers 404 for an item an account's tag lists or folders hide (DEB-7316). */
    private suspend fun accountId(url: String, token: String): String? {
        account.value?.takeIf { it.at.elapsedNow() < ACCOUNT_TTL }?.let { return it.id }
        lookupFailedAt.value?.takeIf { it.elapsedNow() < FAILED_LOOKUP_TTL }?.let { return null }
        val users = jellyfin.getUsersOrNull(url, token) ?: run { lookupFailedAt.value = TimeSource.Monotonic.markNow(); return null }
        // Measured on prod, 2026-12-29: of 18 accounts, only the administrators that keep every folder and have no tag list read all 941 titles;
        // every other account got a 404 for 170–930 of them, so a list read as one of those would silently miss the extras of a hidden title.
        val user = users.firstOrNull { it.policy.isAdministrator && it.policy.enableAllFolders && it.policy.allowedTags.isEmpty() && it.policy.blockedTags.isEmpty() }
            ?: users.firstOrNull { it.policy.isAdministrator && it.policy.allowedTags.isEmpty() && it.policy.blockedTags.isEmpty() }
            ?: users.firstOrNull { it.policy.isAdministrator } ?: users.firstOrNull() ?: return null
        account.value = Account(user.id, TimeSource.Monotonic.markNow())
        return user.id
    }

    /**
     * The extras of [kind] title [jellyfinId], with each path mapped through [lib] the way a film's is. Null when the read could not be
     * made or failed. [kind] other than a film, music video, home video or series has none to read: an empty list.
     */
    suspend fun read(jellyfinId: String, kind: MediaKind, lib: LibraryMapping?): List<MediaExtra>? {
        if (kind != MediaKind.MOVIE && kind != MediaKind.MUSIC_VIDEO && kind != MediaKind.HOME_VIDEO && kind != MediaKind.TV_SHOW) return emptyList()
        val keys = configStore.current.apiKeys
        if (keys.jellyfinUrl.isBlank() || keys.jellyfinToken.isBlank()) return null
        val user = accountId(keys.jellyfinUrl, keys.jellyfinToken) ?: return null
        val own = jellyfin.getExtras(keys.jellyfinUrl, keys.jellyfinToken, jellyfinId, user)
        if (own == null) { Logger.info("extras: Jellyfin item $jellyfinId — the read failed, the stored list stays", "scan"); return null }
        val bySeason = mutableListOf<Pair<Int, List<JellyfinExtraRead>>>()
        if (kind == MediaKind.TV_SHOW) {
            val seasons = jellyfin.getSeasons(keys.jellyfinUrl, keys.jellyfinToken, jellyfinId, user)
            if (seasons == null) { Logger.info("extras: Jellyfin series $jellyfinId — the seasons read failed, the stored list stays", "scan"); return null }
            for (s in seasons) {
                val read = jellyfin.getExtras(keys.jellyfinUrl, keys.jellyfinToken, s.id, user)
                if (read == null) { Logger.info("extras: Jellyfin series $jellyfinId — a season's read failed, the stored list stays", "scan"); return null }
                bySeason += (s.indexNumber ?: 0) to read
            }
        }
        return buildList(own, bySeason, lib)
    }

    companion object {
        private val ACCOUNT_TTL = kotlin.time.Duration.parse("60s")
        private val FAILED_LOOKUP_TTL = kotlin.time.Duration.parse("30s")

        /** FR-5 order: a series' own extras first, then each season's by number (specials, season 0, last); by name in natural order inside each. */
        internal fun buildList(own: List<JellyfinExtraRead>, bySeason: List<Pair<Int, List<JellyfinExtraRead>>>, lib: LibraryMapping?): List<MediaExtra> {
            val whole = extrasOf(own, null, lib)
            val seasons = bySeason.sortedWith(compareBy({ it.first == 0 }, { it.first })).flatMap { (n, list) -> extrasOf(list, n, lib) }
            // The same item can come from both routes (and a season's from its series'): the first holds, and a trailer stays a trailer.
            val seen = HashSet<String>()
            return (whole + seasons).filter { seen.add(it.jellyfinId) }
        }

        private fun extrasOf(read: List<JellyfinExtraRead>, season: Int?, lib: LibraryMapping?): List<MediaExtra> =
            read.filter { wanted(it) }
                .map { r ->
                    MediaExtra(
                        jellyfinId = r.item.id,
                        name = r.item.name,
                        kind = if (r.trailer) "trailer" else kindOf(r.item.extraType),
                        runtimeMs = r.item.runTimeTicks?.let { it / TICKS_PER_MS },
                        path = localPath(r.item.path, lib),
                        season = season,
                        hasImage = !r.item.imageTags["Primary"].isNullOrBlank(),
                    )
                }
                .sortedWith { a, b -> naturalCompare(a.name, b.name) }

        /** FR-1 — never a theme video, a theme song or a sample, and never anything that is not a video. */
        private fun wanted(r: JellyfinExtraRead): Boolean {
            if (r.item.id.isBlank()) return false
            if (r.item.extraType in NOT_EXTRAS) return false
            val media = r.item.mediaType
            if (media != null && !media.equals("Video", ignoreCase = true)) return false
            return r.item.type != "Audio"
        }

        /** FR-6 — Jellyfin's `ExtraType` as the wire's string; a kind this table does not know is `extra`. */
        internal fun kindOf(extraType: String?): String = when (extraType) {
            "Trailer" -> "trailer"
            "Featurette" -> "featurette"
            "BehindTheScenes" -> "behind_the_scenes"
            "DeletedScene" -> "deleted_scene"
            "Interview" -> "interview"
            "Scene" -> "scene"
            "Short" -> "short"
            "Clip" -> "clip"
            else -> "extra"
        }

        private fun localPath(jellyfinPath: String?, lib: LibraryMapping?): String {
            val p = jellyfinPath ?: return ""
            return if (lib != null && lib.jellyfinPath.isNotBlank() && p.startsWith(lib.jellyfinPath)) p.replaceFirst(lib.jellyfinPath, lib.localPath) else p
        }

        private val NOT_EXTRAS = setOf("ThemeVideo", "ThemeSong", "Sample")
        private const val TICKS_PER_MS = 10_000L

        /** A name in natural order: `2 …` before `10 …`, digits compared as numbers, the rest without regard to case. */
        internal fun naturalCompare(a: String, b: String): Int {
            var i = 0
            var j = 0
            while (i < a.length && j < b.length) {
                if (a[i].isDigit() && b[j].isDigit()) {
                    var ei = i; while (ei < a.length && a[ei].isDigit()) ei++
                    var ej = j; while (ej < b.length && b[ej].isDigit()) ej++
                    val na = a.substring(i, ei).trimStart('0')
                    val nb = b.substring(j, ej).trimStart('0')
                    if (na.length != nb.length) return na.length - nb.length
                    val c = na.compareTo(nb)
                    if (c != 0) return c
                    i = ei; j = ej
                } else {
                    val ca = a[i].lowercaseChar()
                    val cb = b[j].lowercaseChar()
                    if (ca != cb) return ca.compareTo(cb)
                    i++; j++
                }
            }
            val rest = (a.length - i) - (b.length - j)
            return if (rest != 0) rest else a.compareTo(b)
        }
    }
}
