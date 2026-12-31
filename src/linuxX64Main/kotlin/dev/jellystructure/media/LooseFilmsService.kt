package dev.jellystructure.media

import dev.jellystructure.arr.ArrClient
import dev.jellystructure.arr.RadarrProvenance
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.io.FileIo
import dev.jellystructure.log.Logger
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.nowEpochSec
import dev.jellystructure.torrent.QBittorrentClient
import dev.jellystructure.torrent.SeedingDamageCheck
import dev.jellystructure.torrent.SeedingSnapshot
import dev.jellystructure.torrent.libraryRoots
import dev.jellystructure.torrent.linkInfo
import dev.jellystructure.torrent.qbDisplayState
import dev.jellystructure.torrent.translateLocalToRemote
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import platform.posix.getenv
import kotlinx.cinterop.toKString

/**
 * Phase 316 (FR-316-3/-4) — finds films loose in a library root, describes each (files, size, torrents, Radarr, target
 * folder) and moves the ones the owner picks. Read-only until [apply]; nothing moves without the owner's press.
 */
class LooseFilmsService(
    private val configStore: ConfigStore,
    private val store: MediaStore,
    private val jellyfin: JellyfinClient,
    private val arr: ArrClient,
    private val qb: QBittorrentClient,
    private val snapshot: SeedingSnapshot,
    private val history: MediaHistory,
    private val db: JellystructureDb,
    /** Phase 314 (FR-314-13) — the images and NFO an in-place rename makes Radarr delete, written back on the spot. */
    private val filmAssets: FilmAssets,
) {
    private val lock = dev.jellystructure.ops.SpinLock()
    private var last: LooseFilmsResult? = null
    private var quick: Pair<Long, Int>? = null

    init { current = this }

    fun last(): LooseFilmsResult? = lock.withLock { last }

    private fun set(r: LooseFilmsResult) = lock.withLock { last = r }

    /** Marks a scan as started; false when a scan or a move is already running. */
    fun beginScan(): Boolean = lock.withLock {
        val l = last
        if (l?.running == true || l?.applying == true) false else { last = (l ?: LooseFilmsResult(0L)).copy(running = true, error = null); true }
    }

    /** Marks a move as started; false when one is running. */
    fun beginApply(): Boolean = lock.withLock {
        val l = last ?: return@withLock false
        if (l.running || l.applying) false else { last = l.copy(applying = true); true }
    }

    /** The movie libraries' local roots. */
    private fun movieRoots(cfg: AppConfig): List<String> =
        cfg.libraries.filter { !it.skip && it.collectionType.equals("movies", ignoreCase = true) && it.localPath.isNotBlank() }
            .map { it.localPath.trimEnd('/') }.distinct()

    /** FR-316-3 — the Dashboard's cheap count: video files directly in a movie library root, cached 2 minutes. */
    fun quickCount(): Int {
        val now = nowEpochSec()
        lock.withLock { quick?.takeIf { now - it.first < 120 }?.let { return it.second } }
        val n = movieRoots(configStore.current).sumOf { root -> listNames(root).count { !it.startsWith(".") && isVideoFile(it) && isRegularFile("$root/$it") } }
        lock.withLock { quick = now to n }
        return n
    }

    // ── FR-316-3 — the overview ─────────────────────────────────────────────────────────────────────────────

    suspend fun scan(): LooseFilmsResult {
        val result = runCatching { compute() }.getOrElse {
            Logger.warn("Loose films: scan failed: ${it.message}", "media")
            LooseFilmsResult(nowEpochSec(), error = it.message ?: "failed")
        }
        set(result)
        lock.withLock { quick = nowEpochSec() to result.films.count { it.state != "moved" } }
        Logger.info("Loose films: ${result.films.size} found, ${result.unmatchedRootImages.size} unmatched root images (316)", "media")
        return result
    }

    private suspend fun compute(): LooseFilmsResult {
        val cfg = configStore.current
        val items = store.allItems().filter { it.kind == MediaKind.MOVIE }.associateBy { it.path }
        val films = ArrayList<LooseFilm>()
        val unmatched = ArrayList<String>()
        for (root in movieRoots(cfg)) {
            val names = listNames(root).filter { !it.startsWith(".") }
            val videos = names.filter { isVideoFile(it) && isRegularFile("$root/$it") }
            if (videos.isEmpty()) continue
            val rootImages = names.filter { isFolderNamedImage(it) }
            // dev review 3 — each root image to the one film it belongs to (by `.src`, or the same bytes as the film's own).
            val assigned = HashMap<String, MutableList<String>>()
            for (img in rootImages) {
                val src = runCatching { FileIo.readText(Path("$root/$img.src")).trim() }.getOrNull()
                val owners = videos.filter { v ->
                    val item = items["$root/$v"]
                    val base = v.substringBeforeLast('.')
                    val ownImages = names.filter { it.startsWith("$base-") && isImageName(it) }
                    rootImageMatches(src, listOf(item?.posterPath, item?.backdropPath), ownImages.any { sameBytes("$root/$img", "$root/$it") })
                }
                if (owners.size == 1) assigned.getOrPut(owners[0]) { ArrayList() } += img else unmatched += "$root/$img"
            }
            for (v in videos) {
                val path = "$root/$v"
                val item = items[path]
                val (title, year) = titleAndYear(item, v)
                films += LooseFilm(
                    key = path, root = root, mediaId = item?.id, title = title, year = year, jellyfinId = item?.jellyfinId,
                    video = v, sizeBytes = SystemFileSystem.metadataOrNull(Path(path))?.size ?: 0L,
                    files = planLooseFilm(v, names, assigned[v].orEmpty()),
                    targetFolder = "$root/${looseFilmFolderName(title, year)}",
                )
            }
        }
        val withTorrents = attachTorrents(films, cfg)
        return LooseFilmsResult(nowEpochSec(), films = attachRadarr(withTorrents, cfg, items), unmatchedRootImages = unmatched)
    }

    private fun titleAndYear(item: MediaItem?, video: String): Pair<String, Int?> {
        if (item != null && item.title.isNotBlank()) return item.title to item.year
        val base = video.substringBeforeLast('.')
        val m = Regex("""^(.*?)[ ._(\[-]+((?:19|20)\d\d)(?:\b|[ ._)\]-])""").find(base)
        return if (m != null) m.groupValues[1].replace('.', ' ').replace('_', ' ').trim() to m.groupValues[2].toInt() else base to null
    }

    /** FR-316-3 — the torrents that seed each film: through a hard link outside the library, or the library path itself. */
    private suspend fun attachTorrents(films: List<LooseFilm>, cfg: AppConfig): List<LooseFilm> {
        val torrents = runCatching { snapshot.get().torrents }.getOrDefault(emptyList())
        val qbCfg = cfg.qbittorrent
        val roots = libraryRoots(cfg)
        val infos = films.associate { it.key to linkInfo(it.key) }
        val wanted = infos.values.filterNotNull().filter { it.links > 1L }.map { it.device to it.inode }.toHashSet()
        val names = HashMap<Pair<Long, Long>, MutableList<String>>()
        if (wanted.isNotEmpty()) {
            for (mount in films.filter { (infos[it.key]?.links ?: 0L) > 1L }.mapNotNull { SeedingDamageCheck.mountRootOf(it.key) }.distinct()) {
                for ((key, p) in SeedingDamageCheck.multiLinked(mount)) if (key in wanted) names.getOrPut(key) { ArrayList() } += p
            }
        }
        return films.map { f ->
            val info = infos[f.key]
            val outside = info?.let { names[it.device to it.inode] }.orEmpty().filter { n -> roots.none { r -> n == r || n.startsWith("$r/") } }
            val viaLinks = torrents.filter { t -> outside.any { SeedingDamageCheck.torrentCovers(t, it, qbCfg) } }
                .map { LooseTorrent(it.name, qbDisplayState(it.state), it.hash, seedsLibraryPath = false) }
            val direct = torrents.filter { t -> SeedingDamageCheck.torrentCovers(t, f.key, qbCfg) && viaLinks.none { it.hash == t.hash } }
                .map { LooseTorrent(it.name, qbDisplayState(it.state), it.hash, seedsLibraryPath = true) }
            f.copy(outsideNames = outside.size.coerceAtLeast(((info?.links ?: 1L) - 1L).toInt()), torrents = (viaLinks + direct).distinctBy { it.hash })
        }
    }

    /** FR-316-4 step 4 / dev review 5 — what Radarr says about each film. */
    private suspend fun attachRadarr(films: List<LooseFilm>, cfg: AppConfig, items: Map<String, MediaItem>): List<LooseFilm> {
        val r = cfg.radarr
        if (r == null || !r.enabled || r.url.isBlank()) return films.map { it.copy(radarr = RadarrPlan.NOT_CONFIGURED) }
        return films.map { f ->
            val tmdb = items[f.key]?.tmdbId
            val movie = tmdb?.let { arr.radarrMovie(r.url, r.apiKey, it) }
            val plan = radarrPlan(true, movie != null, movie?.filePath, toJellyfinView(f.key, cfg))
            val note = when (plan) {
                RadarrPlan.OTHER_FILE -> "Radarr maps this film to another file (${movie?.filePath?.substringAfterLast('/')}) — left alone"
                RadarrPlan.UPDATE -> if (movie?.filePath == null) "Radarr has no file for it; its path will point at the new folder" else "Radarr's path will point at the new folder"
                RadarrPlan.NOT_MANAGED -> "Not in Radarr"
                else -> null
            }
            f.copy(radarr = plan, radarrId = movie?.id, radarrNote = note)
        }
    }

    // ── FR-316-4 — the owner's press ────────────────────────────────────────────────────────────────────────

    suspend fun apply(keys: Set<String>) {
        val stamp = nowEpochSec()
        val mover = LooseFilmMover(Ports(configStore.current, "${configDir()}/backups/loose-films/$stamp"))
        try {
            val films = last()?.films.orEmpty()
            for (f in films) {
                if (f.key !in keys || f.state == "moved") continue
                updateFilm(f.key) { it.copy(state = "moving", error = null, steps = emptyList()) }
                val moved = runCatching { mover.move(f) }.getOrElse { e -> f.copy(state = "failed", error = e.message ?: "failed") }
                updateFilm(f.key) { moved }
                Logger.info("Loose films: ${f.title} → ${moved.state}${moved.error?.let { " ($it)" } ?: ""} (316)", "media")
            }
        } finally {
            lock.withLock { last = last?.copy(applying = false); quick = null }
        }
    }

    /**
     * Phase 314c (owner, 2026-10-08: rename, asked per film) — a Dolby Vision 7 original renamed after its own folder, so
     * Jellyfin groups the 8.1 version file beside it as a version. The same mover and ports as a loose film's move, in
     * place: every file named after the video is renamed (a `rename(2)`: hard links elsewhere — cross-seed's — stay
     * valid, so every torrent seeding through them keeps seeding), Radarr refreshed, Jellyfin told, watch data and our own
     * rows carried over. Refused, with nothing changed, when a torrent seeds the library file itself (renaming it would
     * break that torrent's file).
     */
    suspend fun renameToFolder(path: String): dev.jellystructure.model.FileFixRenameResult {
        val cfg = configStore.current
        val dir = path.substringBeforeLast('/')
        val folder = dir.substringAfterLast('/')
        val video = path.substringAfterLast('/')
        val item = store.allItems().firstOrNull { it.kind == MediaKind.MOVIE && it.path == path }
        val names = listNames(dir).filter { !it.startsWith(".") }
        val files = planRenameToFolder(video, names, folder)
        if (files.isEmpty()) return dev.jellystructure.model.FileFixRenameResult(path, state = "failed", detail = "it is already named after its folder")
        val (title, year) = titleAndYear(item, video)
        val base = LooseFilm(
            key = path, root = dir, mediaId = item?.id, title = title, year = year, jellyfinId = item?.jellyfinId, video = video,
            sizeBytes = SystemFileSystem.metadataOrNull(Path(path))?.size ?: 0L, files = files, targetFolder = dir,
        )
        val film = attachRadarr(attachTorrents(listOf(base), cfg), cfg, item?.let { mapOf(path to it) } ?: emptyMap()).first()
        if (film.torrents.any { it.seedsLibraryPath })
            return dev.jellystructure.model.FileFixRenameResult(path, state = "failed", detail = "a torrent seeds this file in the library itself; renaming it would break that torrent")
        val moved = LooseFilmMover(Ports(cfg, "${configDir()}/backups/dv-rename/${nowEpochSec()}")).move(film)
        val newPath = files.firstOrNull { it.name == video }?.target?.let { "$dir/$it" }
        Logger.info("DV rename: $video → ${newPath?.substringAfterLast('/')} ${moved.state}${moved.error?.let { " ($it)" } ?: ""} (314)", "media")
        return dev.jellystructure.model.FileFixRenameResult(
            path = path,
            newPath = newPath.takeIf { moved.state != "failed" },
            state = when (moved.state) { "moved" -> "renamed"; "partial" -> "partial"; else -> "failed" },
            detail = moved.error ?: moved.steps.joinToString(" · ") { "${it.step} ${if (it.ok) "✓" else "✗"} ${it.detail}" },
        )
    }

    /**
     * DEB-11529 (a-title-shows-its-extras FR-13 step 3) — a film whose video shares its folder with other titles' videos moves into a folder
     * of its own, `<its folder>/<folderName>/`, by this mover and no other: the same plan, ports, Radarr rule (`moveFiles=false`), watch
     * data, id re-binding and history entry as a loose film's move. Other videos in the folder are never part of the plan. The film's own
     * `<basename>-poster.jpg` and friends take the folder names, as FR-316-4 step 2 says.
     */
    suspend fun moveIntoOwnFolder(videoPath: String, folderName: String, item: MediaItem?): LooseFilm {
        val cfg = configStore.current
        val dir = videoPath.substringBeforeLast('/')
        val video = videoPath.substringAfterLast('/')
        val names = listNames(dir).filter { !it.startsWith(".") }
        val (title, year) = titleAndYear(item, video)
        val base = LooseFilm(
            key = videoPath, root = dir, mediaId = item?.id, title = title, year = year, jellyfinId = item?.jellyfinId, video = video,
            sizeBytes = SystemFileSystem.metadataOrNull(Path(videoPath))?.size ?: 0L,
            files = planOwnFolderMove(video, names), targetFolder = "$dir/$folderName",
        )
        val film = attachRadarr(attachTorrents(listOf(base), cfg), cfg, item?.let { mapOf(videoPath to it) } ?: emptyMap()).first()
        val moved = LooseFilmMover(Ports(cfg, "${configDir()}/backups/extras-arrange/${nowEpochSec()}")).move(film)
        Logger.info("Arrange extras: ${film.title} into its own folder → ${moved.state}${moved.error?.let { " ($it)" } ?: ""} (DEB-11529)", "media")
        return moved
    }

    /** DEB-11529 (FR-12) — does a torrent seed [path] through the library file itself? Moving that file would break the torrent. */
    suspend fun torrentSeedsLibraryPath(path: String): Boolean {
        val cfg = configStore.current
        val film = LooseFilm(key = path, root = path.substringBeforeLast('/'), title = "", video = path.substringAfterLast('/'), targetFolder = path.substringBeforeLast('/'))
        return attachTorrents(listOf(film), cfg).first().torrents.any { it.seedsLibraryPath }
    }

    /** DEB-11529 — the library mapping's view of a local path, and back; the arr, Jellyfin and qBittorrent each see the library by their own paths. */
    fun jellyfinView(local: String): String = toJellyfinView(local, configStore.current)
    fun localView(jellyfin: String): String = fromJellyfinView(jellyfin, configStore.current)

    /** DEB-2051 (FR-5) — where Jellyfin has [item] right now, in the backend's view; null when it cannot be asked. */
    suspend fun jellyfinPathOf(item: MediaItem): String? {
        val cfg = configStore.current
        val id = item.jellyfinId?.takeIf { it.isNotBlank() } ?: return null
        if (cfg.apiKeys.jellyfinUrl.isBlank()) return null
        return jellyfin.getItem(cfg.apiKeys.jellyfinUrl.trimEnd('/'), cfg.apiKeys.jellyfinToken, id)?.path?.let { fromJellyfinView(it, cfg) }
    }

    /**
     * DEB-2051 (FR-8) — a verified AVI→MKV conversion moves the title's identity to the `.mkv`: the same ports as the
     * mover, in place (the film keeps its folder; its video file has a new name). Radarr's plan is read for the *old*
     * file, which is the file it still maps.
     */
    suspend fun moveIdentityAfterConversion(item: MediaItem, oldPath: String, newPath: String): ConversionIdentityResult {
        val cfg = configStore.current
        val dir = oldPath.substringBeforeLast('/')
        val (title, year) = titleAndYear(item, oldPath.substringAfterLast('/'))
        val base = LooseFilm(
            key = oldPath, root = dir, mediaId = item.id, title = title, year = year, jellyfinId = item.jellyfinId,
            video = oldPath.substringAfterLast('/'), sizeBytes = SystemFileSystem.metadataOrNull(Path(newPath))?.size ?: 0L, targetFolder = dir,
        )
        val film = attachRadarr(listOf(base), cfg, mapOf(oldPath to item)).first()
        return ConversionIdentity(Ports(cfg, "${configDir()}/backups/avi-to-mkv/${nowEpochSec()}")).move(film, newPath)
    }

    // ── FR-316-7 — the repair of films bound to the wrong Jellyfin item ─────────────────────────────────────

    private val repairLock = dev.jellystructure.ops.SpinLock()
    private var repairing = false

    /** The dry run: reads everything, changes nothing. */
    suspend fun repairPlan(wrongId: String): RepairPlan = planRepair(RepairPortsImpl(configStore.current, null), wrongId).first

    /**
     * The apply: plans afresh and refuses unless that plan's digest is [digest], so only a plan someone has read is
     * applied. Not while a scan or a move runs, and never two at once.
     */
    suspend fun repairApply(wrongId: String, digest: String, scope: kotlinx.coroutines.CoroutineScope): RepairApplyResponse {
        val l = last()
        val ports = RepairPortsImpl(configStore.current, scope)
        if (l?.running == true || l?.applying == true)
            return RepairApplyResponse(false, "A scan or a move is running", plan = planRepair(ports, wrongId).first)
        val busy = repairLock.withLock { if (repairing) true else { repairing = true; false } }
        if (busy) return RepairApplyResponse(false, "A repair is already running", plan = planRepair(ports, wrongId).first)
        try {
            val (plan, work) = planRepair(ports, wrongId)
            val refusal = repairRefusal(plan, digest)
            if (refusal != null) return RepairApplyResponse(false, refusal, plan = plan)
            val report = applyRepair(ports, plan, work)
            Logger.info("Loose films repair: ${report.moved} rows re-bound from $wrongId (316)", "media")
            return RepairApplyResponse(true, report = report, plan = plan)
        } finally {
            repairLock.withLock { repairing = false }
        }
    }

    /** Production [RepairPorts]. [scope] is only needed to queue the recommendations build on an apply. */
    private inner class RepairPortsImpl(private val cfg: AppConfig, private val scope: kotlinx.coroutines.CoroutineScope?) : RepairPorts {
        private val base = cfg.apiKeys.jellyfinUrl.trimEnd('/')
        private val token = cfg.apiKeys.jellyfinToken
        private val q = db.jellyfinIdRemapQueries
        // path (Jellyfin's view) → id: Jellyfin's whole Movie/Episode catalog, read once for every film. No recency
        // window — a moved film keeps its file's creation time, so it is as old as any (DEB-1328, FR-316-7).
        private val pathIndex = RepairPathIndex {
            jellyfin.getAllLibraryItemIds(base, token).mapNotNull { i -> i.path?.let { it to i.id.replace("-", "") } }
        }

        override fun movedEntries(): List<MovedEntry> =
            db.mediaHistoryQueries.byAction("moved_into_folder").executeAsList().map { MovedEntry(it.media_id, it.ts, it.detail) }

        override fun mediaRowById(id: String): RepairMediaRow? = store.get(id)?.let { RepairMediaRow(it.id, it.path, it.jellyfinId) }

        override suspend fun mediaRowAtPath(path: String): RepairMediaRow? =
            store.allItems().firstOrNull { it.kind == MediaKind.MOVIE && it.path == path }?.let { RepairMediaRow(it.id, it.path, it.jellyfinId) }

        override fun fileExists(path: String) = SystemFileSystem.exists(Path(path))

        override fun videoInFolder(folderName: String): String? {
            val hits = movieRoots(cfg).flatMap { root ->
                listNames("$root/$folderName").filter { !it.startsWith(".") && isVideoFile(it) }.map { "$root/$folderName/$it" }
            }
            return hits.singleOrNull()
        }

        override suspend fun jellyfinItem(id: String): RepairItem? =
            jellyfin.getItem(base, token, id)?.let { RepairItem(it.type, it.path?.let { p -> fromJellyfinView(p, cfg) }) }

        override suspend fun itemIdAt(path: String): String? = pathIndex.idAt(toJellyfinView(path, cfg))

        override fun sessionsOn(id: String) = q.sessionsOn(id).executeAsList().map {
            RepairSessionRow(it.id, it.target_id, it.started_by_device_id, it.queue_json, it.queue_index.toInt(), it.created_at, it.updated_at, it.ended_at)
        }

        override fun samplesOn(id: String) = q.samplesOn(id).executeAsList().map { RepairSampleRow(it.id, it.device_id, it.file_id) }

        override fun qoeOn(id: String) = q.qoeOn(id).executeAsList().map { RepairQoeRow(it.device_id, it.play_session_id, it.updated_at) }

        override fun derivedOn(id: String): Map<String, Int> = mapOf(
            "starter_list" to q.countStarterOn(id).executeAsOne(),
            "recommendation.item_id" to q.countRecommendationOn(id).executeAsOne(),
            "recommendation.reason_item_id" to q.countRecommendationReasonOn(id).executeAsOne(),
            "playback_outbox" to q.countOutboxOn(id).executeAsOne(),
            "dirty_item" to q.countDirtyOn(id).executeAsOne(),
            "ai_order" to q.countAiOrderOn(id).executeAsOne(),
            "ai_theme" to q.countAiThemeOn(id).executeAsOne(),
        ).filterValues { it > 0L }.mapValues { it.value.toInt() }

        override suspend fun viewers(): List<String> = jellyfin.getUsersOrNull(base, token)?.map { it.id }.orEmpty()

        override suspend fun watchData(userId: String, itemId: String): ViewerData? =
            runCatching { jellyfin.getUserDataBulk(base, token, userId, listOf(itemId)).firstOrNull()?.userData }.getOrNull()?.let {
                ViewerData(it.played, it.playbackPositionTicks, it.isFavorite, it.playCount, it.lastPlayedDate)
            }

        override suspend fun writeWatchData(userId: String, itemId: String, data: ViewerData): Boolean = runCatching {
            jellyfin.setUserData(base, token, userId, itemId, data.played, data.positionTicks, data.lastPlayedDate, data.isFavorite, data.playCount)
        }.getOrDefault(false)

        override fun repairSession(id: String, oldId: String, newId: String, queueJson: String): Boolean =
            repairSessionRow(db, id, oldId, newId, queueJson)

        override fun repairSample(id: Long, oldId: String, newId: String): Boolean = repairSampleRow(db, id, oldId, newId)

        override fun repairQoe(deviceId: String, playSessionId: String, oldId: String, newId: String): Boolean =
            repairQoeRow(db, deviceId, playSessionId, oldId, newId)

        override suspend fun setMediaJellyfinId(rowId: String, jellyfinId: String): Boolean {
            val item = store.get(rowId) ?: return false
            store.updateOne(item.copy(jellyfinId = jellyfinId))   // no other field is touched
            return true
        }

        override fun history(mediaId: String, detail: String, beforeSnapshot: String) {
            this@LooseFilmsService.history.record(mediaId, "rebound_jellyfin_id", detail, beforeSnapshot = beforeSnapshot)
        }

        override fun handEditsSince(mediaId: String, sinceSec: Long): List<String> =
            this@LooseFilmsService.history.forItem(mediaId).filter { it.timestamp >= sinceSec && it.action in BY_HAND_ACTIONS }
                .sortedBy { it.timestamp }.map { "${dev.jellystructure.util.epochTicksToIso(it.timestamp * 10_000_000L).take(10)} ${it.action}" }

        override fun queueRecommendationsBuild() {
            val service = dev.jellystructure.tv.RecommendationService.current ?: return
            scope?.launch(dev.jellystructure.ops.GateClass.BACKGROUND) {
                // DEB-2826 (DEB-2823, FR-4.6) — the repair rebuilds the free lists only, and asks the AI for nothing.
                runCatching { service.buildAll(dev.jellystructure.tv.RecommendationService.REASON_RUN_BY_HAND, askAi = false) }
                    .onFailure { Logger.warn("Loose films repair: the recommendations build failed: ${it.message}", "media") }
            }
        }
    }

    private fun updateFilm(key: String, f: (LooseFilm) -> LooseFilm) = lock.withLock {
        val l = last ?: return@withLock
        last = l.copy(films = l.films.map { if (it.key == key) f(it) else it })
    }

    /** Local path → Jellyfin's (and here Radarr's) view, by the library mapping whose local root holds it. */
    private fun toJellyfinView(local: String, cfg: AppConfig): String {
        val lib = cfg.libraries.filter { it.localPath.isNotBlank() && it.jellyfinPath.isNotBlank() }
            .firstOrNull { local == it.localPath.trimEnd('/') || local.startsWith(it.localPath.trimEnd('/') + "/") } ?: return local
        return lib.jellyfinPath.trimEnd('/') + local.removePrefix(lib.localPath.trimEnd('/'))
    }

    private fun fromJellyfinView(jf: String, cfg: AppConfig): String {
        val lib = cfg.libraries.filter { it.localPath.isNotBlank() && it.jellyfinPath.isNotBlank() }
            .firstOrNull { jf == it.jellyfinPath.trimEnd('/') || jf.startsWith(it.jellyfinPath.trimEnd('/') + "/") } ?: return jf
        return lib.localPath.trimEnd('/') + jf.removePrefix(lib.jellyfinPath.trimEnd('/'))
    }

    @OptIn(ExperimentalForeignApi::class)
    private fun configDir(): String = getenv("CONFIG_FILE")?.toKString()?.substringBeforeLast('/', "config")?.ifBlank { "config" } ?: "config"

    /** Production [LooseFilmPorts]. */
    private inner class Ports(private val cfg: AppConfig, private val backupDir: String) : LooseFilmPorts {
        private val base = cfg.apiKeys.jellyfinUrl.trimEnd('/')
        private val token = cfg.apiKeys.jellyfinToken

        override suspend fun isPlaying(film: LooseFilm): Boolean {
            val id = film.jellyfinId ?: return false
            val body = jellyfin.getSessionsBody(base, token) ?: return true   // unknown ⇒ treat as playing (never move under a viewer)
            return runCatching {
                (Json.parseToJsonElement(body) as JsonArray).any { s ->
                    ((s as? JsonObject)?.get("NowPlayingItem") as? JsonObject)?.get("Id")?.jsonPrimitive?.contentOrNull?.replace("-", "") == id.replace("-", "")
                }
            }.getOrDefault(true)
        }

        override suspend fun isLocked(path: String) = MediaFileLock.isHeld(path)
        override fun exists(path: String) = SystemFileSystem.exists(Path(path))
        override fun isEmptyDir(path: String) = listNames(path).isEmpty()

        @OptIn(ExperimentalForeignApi::class)
        override fun mkdir(path: String) = platform.posix.mkdir(path, 0x1FDu) == 0   // 0775

        @OptIn(ExperimentalForeignApi::class)
        override fun rmdir(path: String) = platform.posix.rmdir(path) == 0

        @OptIn(ExperimentalForeignApi::class)
        override fun rename(from: String, to: String): Boolean {
            if (SystemFileSystem.exists(Path(to))) return false   // never overwrite
            return platform.posix.rename(from, to) == 0
        }

        override fun backup(path: String): Boolean = runCatching {
            SystemFileSystem.createDirectories(Path(backupDir))
            val dest = "$backupDir/${path.substringAfterLast('/')}"
            val bytes = FileIo.readBytes(Path(path))
            FileIo.writeBytes(Path(dest), bytes)
            SystemFileSystem.metadataOrNull(Path(dest))?.size == bytes.size.toLong()
        }.getOrDefault(false)

        override fun delete(path: String) = runCatching { SystemFileSystem.delete(Path(path)); true }.getOrDefault(false)

        private suspend fun sid(): String? = cfg.qbittorrent?.let { runCatching { qb.login(it) }.getOrNull() }

        override suspend fun setLocation(hash: String, localFolder: String): Boolean {
            val q = cfg.qbittorrent ?: return false
            return qb.setLocation(q, sid() ?: return false, hash, translateLocalToRemote(localFolder, q))
        }

        override suspend fun recheck(hash: String): Boolean {
            val q = cfg.qbittorrent ?: return false
            return qb.recheck(q, sid() ?: return false, hash)
        }

        override suspend fun radarrUpdatePath(movieId: Int, localFolder: String): Boolean {
            val r = cfg.radarr ?: return false
            return arr.updateMoviePath(r.url, r.apiKey, movieId, toJellyfinView(localFolder, cfg))
        }

        override suspend fun reassertAssets(film: LooseFilm, videoPath: String): List<String> {
            val id = film.mediaId ?: return emptyList()
            return filmAssets.reassert(id, videoPath)
        }

        override suspend fun readProvenance(movieId: Int): RadarrProvenance? {
            val r = cfg.radarr ?: return null
            return arr.movieFileProvenance(r.url, r.apiKey, movieId)
        }

        override suspend fun carryProvenance(movieId: Int, prov: RadarrProvenance, newVideoName: String): ProvenanceCarry {
            val r = cfg.radarr ?: return ProvenanceCarry(null, prov.carried())
            // FR-314-13's three passes fifteen seconds apart, for FR-314-14's reason: it is the same asynchronous
            // re-import being waited out, and a second pair of numbers for it would only drift from this one.
            return carryProvenanceAcrossRename(
                prov, newVideoName, FilmAssets.PASSES, FilmAssets.SETTLE_MS,
                read = { arr.movieFileProvenance(r.url, r.apiKey, movieId) },
                write = { id, p -> arr.applyMovieFileProvenance(r.url, r.apiKey, id, p) },
            )
        }

        override suspend fun radarrRefresh(movieId: Int): Boolean {
            val r = cfg.radarr ?: return false
            return arr.refreshMovie(r.url, r.apiKey, movieId)
        }

        override suspend fun radarrRescan(movieId: Int): Boolean {
            val r = cfg.radarr ?: return false
            return arr.rescanMovie(r.url, r.apiKey, movieId)
        }

        override suspend fun radarrFilePath(movieId: Int): String? {
            val r = cfg.radarr ?: return null
            repeat(20) {   // a refresh is asynchronous in Radarr: up to a minute for the file to show
                arr.radarrMovieById(r.url, r.apiKey, movieId)?.filePath?.let { return fromJellyfinView(it, cfg) }
                delay(3_000)
            }
            return null
        }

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

        override suspend fun jellyfinNotify(oldVideoPath: String, newFolder: String) {
            jellyfin.notifyMediaUpdated(base, token, listOf(toJellyfinView(newFolder, cfg) to "Created", toJellyfinView(oldVideoPath, cfg) to "Deleted"))
        }

        override suspend fun findJellyfinItem(videoPath: String): String? {
            val jf = toJellyfinView(videoPath, cfg)
            repeat(40) {   // up to two minutes for Jellyfin to pick the folder up
                // DEB-1252 — Jellyfin 12.1 ignores `Path=`, so the lookup matches the path itself and only ever
                // returns the item AT it (FR-316-4 step 5). A miss is a miss: never "the first item".
                jellyfin.findRecentItemByPath(base, token, jf, FIND_RECENT_LIMIT)?.id?.let { return it.replace("-", "") }
                delay(3_000)
            }
            return null
        }

        override suspend fun jellyfinItemPath(jellyfinId: String): String? =
            jellyfin.getItem(base, token, jellyfinId)?.path?.let { fromJellyfinView(it, cfg) }

        override fun remapJellyfinId(oldId: String, newId: String): RemapResult = remapRows(db, oldId, newId)

        override suspend fun updateMedia(mediaId: String, newVideoPath: String, newJellyfinId: String?) {
            val item = store.get(mediaId) ?: return
            store.updateOne(item.copy(path = newVideoPath, jellyfinId = newJellyfinId ?: item.jellyfinId))
        }

        override suspend fun torrentsNotFine(hashes: List<String>): List<String> {
            if (hashes.isEmpty()) return emptyList()
            val now = runCatching { snapshot.get(forceRefresh = true).torrents }.getOrNull() ?: return emptyList()
            return now.filter { it.hash in hashes && (it.state == "error" || it.state == "missingFiles") }.map { it.hash }
        }

        override fun rootStillHas(root: String, base: String) = listNames(root).any { it.startsWith("$base.") || it.startsWith("$base-") }

        override fun history(mediaId: String, detail: String, beforeSnapshot: String) =
            history.record(mediaId, "moved_into_folder", detail, beforeSnapshot = beforeSnapshot)
    }

    companion object {
        /** How many of Jellyfin's newest films a path lookup reads; a moved or renamed film is among the newest. */
        const val FIND_RECENT_LIMIT = 500

        /** History actions that are the owner's own edit of a title, for FR-316-7's list of what a swept row lost. */
        val BY_HAND_ACTIONS = setOf(
            "metadata_edit", "set_tmdb_id", "tmdb_match_clear", "language_override", "artwork_save", "artwork_clear",
            "set_language", "set_default", "set_forced", "assign_language", "reorder_tracks", "remove_track", "trailer_clear",
        )

        /** The running instance, for the Dashboard row (set when constructed in `Main.kt`). */
        @kotlin.concurrent.Volatile
        var current: LooseFilmsService? = null
    }
}

/** True for a regular file (not a folder, not a symlink). */
@OptIn(ExperimentalForeignApi::class)
internal fun isRegularFile(path: String): Boolean = SystemFileSystem.metadataOrNull(Path(path))?.isRegularFile == true

/** Byte equality of two (small) image files, size first. */
internal fun sameBytes(a: String, b: String): Boolean {
    val sa = SystemFileSystem.metadataOrNull(Path(a))?.size ?: return false
    val sb = SystemFileSystem.metadataOrNull(Path(b))?.size ?: return false
    if (sa != sb || sa > 64L * 1024 * 1024) return false
    return runCatching { FileIo.readBytes(Path(a)).contentEquals(FileIo.readBytes(Path(b))) }.getOrDefault(false)
}

// FR-316-7 (DEB-1348) — the three guarded single-row moves of the repair. Each runs its UPDATE and reads `changes()` in
// ONE transaction, so `changes()` answers for the connection the UPDATE ran on: the native driver pools connections, and
// a bare `SELECT changes()` after a bare UPDATE answers 0 from another one (the trap MediaJobQueue.claim documents).
// Reading 0 here made the 2026-10-15 apply move 20 rows, report 0 and write no `Re-bound` history line.
internal fun repairSessionRow(db: JellystructureDb, id: String, oldId: String, newId: String, queueJson: String): Boolean {
    val q = db.jellyfinIdRemapQueries
    return db.transactionWithResult { q.repairSession(new_id = newId, queue_json = queueJson, id = id, old_id = oldId); q.changes().executeAsOne() > 0L }
}

internal fun repairSampleRow(db: JellystructureDb, id: Long, oldId: String, newId: String): Boolean {
    val q = db.jellyfinIdRemapQueries
    return db.transactionWithResult { q.repairSample(new_id = newId, id = id, old_id = oldId); q.changes().executeAsOne() > 0L }
}

internal fun repairQoeRow(db: JellystructureDb, deviceId: String, playSessionId: String, oldId: String, newId: String): Boolean {
    val q = db.jellyfinIdRemapQueries
    return db.transactionWithResult {
        q.repairQoe(new_id = newId, device_id = deviceId, play_session_id = playSessionId, old_id = oldId); q.changes().executeAsOne() > 0L
    }
}

/**
 * FR-316-4 step 6 / FR-316-9 (DEB-1252) — every table that keys a video by its Jellyfin id follows [oldId] to [newId],
 * and each row it carried is returned with its key and the value it held, for the history entry's `before_snapshot`.
 * Keys are read before and after each update: a row still on [oldId] afterwards was a collision `OR IGNORE` skipped.
 * One transaction, so a reader never sees half of a remap.
 */
internal fun remapRows(db: JellystructureDb, oldId: String, newId: String): RemapResult {
    val q = db.jellyfinIdRemapQueries
    val moved = ArrayList<MovedRow>()
    fun carried(table: String, before: List<Pair<String, Map<String, String>>>, after: List<Pair<String, Map<String, String>>>) {
        val left = after.map { it.first }.toSet()
        before.filter { it.first !in left }.forEach { (key, old) -> moved += MovedRow(table, key, old) }
    }
    db.transaction {
        val item = mapOf("item_id" to oldId)
        val jf = mapOf("jellyfin_id" to oldId)

        val sBefore = q.sessionKeysOn(oldId).executeAsList().map { it.id to mapOf("item_id" to oldId, "queue_json" to it.queue_json) }
        q.remapPlaybackSession(new_id = newId, old_id = oldId)
        carried("playback_session", sBefore, q.sessionKeysOn(oldId).executeAsList().map { it.id to emptyMap() })

        val smBefore = q.sampleKeysOn(oldId).executeAsList().map { it.toString() to item }
        q.remapStartSample(new_id = newId, old_id = oldId)
        carried("playback_start_sample", smBefore, q.sampleKeysOn(oldId).executeAsList().map { it.toString() to item })

        fun qoeKeys() = q.qoeKeysOn(oldId).executeAsList().map { "${it.device_id}|${it.play_session_id}" to jf }
        val qBefore = qoeKeys(); q.remapQoe(new_id = newId, old_id = oldId); carried("playback_qoe", qBefore, qoeKeys())

        fun outboxKeys() = q.outboxKeysOn(oldId).executeAsList().map { it to jf }
        val oBefore = outboxKeys(); q.remapOutbox(new_id = newId, old_id = oldId); carried("playback_outbox", oBefore, outboxKeys())

        fun dirtyKeys() = q.dirtyKeysOn(oldId).executeAsList().map { it.toString() to jf }
        val dBefore = dirtyKeys(); q.remapDirtyItem(new_id = newId, old_id = oldId); carried("dirty_item", dBefore, dirtyKeys())

        fun recKeys() = q.recommendationKeysOn(oldId).executeAsList().map { "${it.user_id}|${it.scope_key}|${it.rank}" to item }
        val rBefore = recKeys(); q.remapRecommendation(new_id = newId, old_id = oldId); carried("recommendation", rBefore, recKeys())

        val reason = mapOf("reason_item_id" to oldId)
        fun reasonKeys() = q.recommendationReasonKeysOn(oldId).executeAsList().map { "${it.user_id}|${it.scope_key}|${it.rank}" to reason }
        val rrBefore = reasonKeys(); q.remapRecommendationReason(new_id = newId, old_id = oldId); carried("recommendation", rrBefore, reasonKeys())

        fun starterKeys() = q.starterKeysOn(oldId).executeAsList().map { "${it.scope_key}|${it.rank}" to item }
        val stBefore = starterKeys(); q.remapStarterList(new_id = newId, old_id = oldId); carried("starter_list", stBefore, starterKeys())

        fun aiOrderKeys() = q.aiOrderKeysOn(oldId).executeAsList().map { "${it.user_id}|${it.scope_key}|${it.rank}" to item }
        val aoBefore = aiOrderKeys(); q.remapAiOrder(new_id = newId, old_id = oldId); carried("ai_order", aoBefore, aiOrderKeys())

        fun aiThemeKeys() = q.aiThemeKeysOn(oldId).executeAsList().map { it to item }
        val atBefore = aiThemeKeys(); q.remapAiTheme(new_id = newId, old_id = oldId); carried("ai_theme", atBefore, aiThemeKeys())
    }
    return RemapResult(moved)
}
