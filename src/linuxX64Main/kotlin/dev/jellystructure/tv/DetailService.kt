package dev.jellystructure.tv

import dev.jellystructure.media.GenreCatalog
import dev.jellystructure.model.SegmentPositionRules
import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.DuplicateEpisodes
import dev.jellystructure.media.MediaSegmentStore
import dev.jellystructure.media.JellyfinCollection
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.SegmentKind
import dev.jellystructure.media.SeasonNameSource
import dev.jellystructure.media.seasonNameFor
import dev.jellystructure.media.isOwnPersonId
import dev.jellystructure.media.visibleTo
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.RELEASE_ORDER
import dev.jellystructure.model.Stinger
import dev.jellystructure.model.sizeBytes
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MovieDetail
import dev.jellystructure.shared.tv.Person
import dev.jellystructure.shared.tv.Season
import dev.jellystructure.shared.tv.NextAiring
import dev.jellystructure.shared.tv.oneIdPerFile
import dev.jellystructure.shared.tv.RatingBadge
import dev.jellystructure.shared.tv.SeriesDetail
import dev.jellystructure.shared.tv.SubtitleVariant
import dev.jellystructure.shared.tv.VariantKind
import dev.jellystructure.shared.tv.variantKind
import dev.jellystructure.shared.tv.TvSegmentMarkers
import dev.jellystructure.shared.tv.TvStinger
import dev.jellystructure.shared.tv.TvCollection
import dev.jellystructure.shared.tv.TvExtra
import dev.jellystructure.shared.tv.TvTrailer
import dev.jellystructure.resolver.CertificationResolver
import dev.jellystructure.shared.tv.Episode as TvEpisode

private const val RELATED_LIMIT = 12

/** DEB-11800 (a-title-in-a-collection-shows-the-collection-on-a-tab FR-2) — the most members of one collection a detail carries. */
internal const val COLLECTION_MEMBER_LIMIT = 100

/**
 * Phase 200 (FR-200-4) — the series-level flag strip's language set: every language any episode
 * carries, ordered by the first episode (in [episodes]' own order) that carries it. Pulled out as a
 * standalone function so the union-not-episode-1 behavior is unit-testable without a `DetailService`.
 */
internal fun unionLanguagesInFirstSeenOrder(episodes: List<Episode>, kind: dev.jellystructure.model.TrackKind): List<String> {
    val seen = LinkedHashSet<String>()
    for (ep in episodes) {
        for (track in ep.tracks) {
            if (track.kind != kind) continue
            // Phase 273 (FR-273-17) — a sidecar the player will not offer is not named here either.
            if (track.external && !dev.jellystructure.subtitles.SubtitleVerdicts.isOffered(track.externalPath)) continue
            val lang = track.language?.lowercase()?.takeIf { it.isNotBlank() } ?: continue
            seen.add(lang)
        }
    }
    return seen.toList()
}

/**
 * DEB-10266 (DEB-9839, FR-21) — [unionLanguagesInFirstSeenOrder]'s subtitle tracks (same offered-sidecar filter, same
 * lowercased code) split into one entry per distinct (language, SDH) pair: languages in the union's own order, the plain
 * entry before the SDH one. A track is SDH by its sidecar marker or by `:shared`'s reading of its title.
 */
internal fun subtitleVariantsInFirstSeenOrder(trackLists: List<List<dev.jellystructure.model.Track>>): List<SubtitleVariant> {
    val plain = LinkedHashSet<String>()
    val sdh = LinkedHashSet<String>()
    val order = LinkedHashSet<String>()
    for (tracks in trackLists) {
        for (track in tracks) {
            if (track.kind != dev.jellystructure.model.TrackKind.SUBTITLE) continue
            if (track.external && !dev.jellystructure.subtitles.SubtitleVerdicts.isOffered(track.externalPath)) continue
            val lang = track.language?.lowercase()?.takeIf { it.isNotBlank() } ?: continue
            order.add(lang)
            val isSdh = track.sdh || variantKind(track.title, track.forced) == VariantKind.SDH
            (if (isSdh) sdh else plain).add(lang)
        }
    }
    return order.flatMap { lang ->
        listOfNotNull(
            if (lang in plain) SubtitleVariant(lang, sdh = false) else null,
            if (lang in sdh) SubtitleVariant(lang, sdh = true) else null,
        )
    }
}

class DetailService(
    private val mediaStore: MediaStore,
    private val jellyfinClient: JellyfinClient,
    private val configStore: ConfigStore,
    private val artwork: ArtworkDownloader,
    private val segmentStore: MediaSegmentStore,
    // Phase 185 (FR-185-5) — playbackNote resolution.
    private val raviloDeviceService: RaviloDeviceService,
    private val playbackStartSampleStore: PlaybackStartSampleStore,
    // Phase 271 (FR-271-3; amended 2026-12-22, DEB-9863) — the language the asking app is drawn in: the one it
    // names on the request, else the viewer's `ui_language`, else the household's. Defaults to none, i.e. English, for tests.
    private val appLanguage: (DeviceData) -> String? = { null },
) {
    /** Phase 232 (FR-232-5) — set by Main; null in tests (= every logo's ink unknown). */
    var clearlogoInk: dev.jellystructure.media.ClearlogoInk? = null

    suspend fun getMovieDetail(device: DeviceData, jellyfinId: String): MovieDetail? {
        val item = mediaStore.resolveByJellyfinId(jellyfinId) ?: return null
        // Phase 142: a blocked item's detail returns 404 (as if absent) rather than leaking metadata —
        // defense-in-depth, since the user's own token would 403 the stream anyway.
        if (!item.visibleTo(device)) return null
        val lang = appLanguage(device)  // Phase 271

        // R82: audio/sub languages from local scanned tracks; R83: runtime from local model.
        val movieAudioLangs = item.tracks
            .filter { it.kind == dev.jellystructure.model.TrackKind.AUDIO }
            .mapNotNull { it.language?.lowercase()?.takeIf { l -> l.isNotBlank() } }
        val movieSubLangs = item.tracks
            .filter { it.kind == dev.jellystructure.model.TrackKind.SUBTITLE }
            .filter { !it.external || dev.jellystructure.subtitles.SubtitleVerdicts.isOffered(it.externalPath) }  // Phase 273
            .mapNotNull { it.language?.lowercase()?.takeIf { l -> l.isNotBlank() } }
        // Phase 185 (FR-185-5) — resolved for THIS requesting device, from THIS movie's own file.
        val movieVideoTrack = item.tracks.firstOrNull { it.kind == dev.jellystructure.model.TrackKind.VIDEO }
        // 309 (FR-309-10) — no more "slow to start": every play starts at once on a rung the device carries and climbs,
        // so the note is never sent (the field stays on the wire, null — installed apps draw nothing for null).
        val playbackNote: dev.jellystructure.shared.tv.PlaybackNote? = if (PLAYBACK_NOTE_RETIRED) null else resolvePlaybackNote(
            videoTrack = movieVideoTrack,
            capabilities = raviloDeviceService.decodeCapabilities(device.deviceId, device.jellyfinUserId),
            deviceId = device.deviceId,
            deviceDisplayName = device.displayName,
            fileId = item.path,
            startSampleStore = playbackStartSampleStore,
        )
        return MovieDetail(
            card               = item.toMediaCard(lang, withTitle = true),
            synopsis           = item.overview,
            runtime            = item.runtime ?: 0,
            cast               = castFrom(item, mediaStore.ownPeople),
            related            = hydrateRelated(device, mediaStore.relatedByGenre(item, RELATED_LIMIT).filter { it.visibleTo(device) }.map { it.toMediaCard(lang) }.distinctBy { it.id }),
            playback           = null,  // R83: hydrated by /api/tv/playstate (R84 overlays it)
            audioLanguages     = movieAudioLangs,
            subtitleLanguages  = movieSubLangs,
            subtitleVariants   = subtitleVariantsInFirstSeenOrder(listOf(item.tracks)),  // DEB-10266 (FR-21)
            logoUrl            = RaviloImageUrl.logo(item.id, artwork.assetVersion(item, "clearlogo")),  // R130/R133/R214
            logoInk = clearlogoInk?.inkFor(item),   // Phase 232 (FR-232-5/6)
            ratingBadge        = item.ratingBadge(),  // Phase 106
            trailer            = item.tvTrailer(),  // Phase 130
            imdbRating         = item.tvImdbRating(),  // Phase 131
            originalLanguage   = item.originalLanguage,  // R181 — player's "Dubbed" audio badge
            segments           = toTv(item.id, "", 0, item.segments.stinger),  // Phase 150/163
            // R221 — TMDB's own order. Phase 271 (FR-271-3) — one label per genre, the title's own
            // languages consulted (this page is about one title).
            genres             = GenreCatalog.displayNames(item, lang, withTitle = true),
            genreIds           = GenreCatalog.displayIds(item),
            playbackNote       = playbackNote,  // R222 (Phase 185)
            about              = aboutOf(item),  // R325
            extras             = tvExtras(device, item),  // DEB-11501 (FR-6)
            collections        = collectionsOf(device, item, lang),  // DEB-11800 (FR-1..3)
        )
    }

    /**
     * DEB-11800 (a-title-in-a-collection-shows-the-collection-on-a-tab FR-1..3) — every Jellyfin collection that holds [item], from the cache's last good
     * copy (never a call to Jellyfin). A member is a title the cache maps that [device] may see; [item] stays in its place. A collection left with no
     * member but [item] is dropped. Members are in [RELEASE_ORDER], never the order they were added, and at most [COLLECTION_MEMBER_LIMIT] are sent,
     * hydrated like `related`. The collections are smallest first (by members this viewer may see), then by name.
     */
    private fun collectionsOf(device: DeviceData, item: MediaItem, lang: String?): List<TvCollection> {
        val snapshot = mediaStore.jellyfinCollections()
        return snapshot.boxSetsOf(item.id).asSequence()
            .mapNotNull { snapshot.get(it) }
            .mapNotNull { c ->
                val members = c.titleIds.distinct().mapNotNull { id -> if (id == item.id) item else mediaStore.get(id)?.takeIf { it.visibleTo(device) } }
                if (members.none { it.id != item.id }) null else c to members.sortedWith(RELEASE_ORDER)
            }
            .sortedWith(compareBy<Pair<JellyfinCollection, List<MediaItem>>> { it.second.size }.thenBy { it.first.name.lowercase() }.thenBy { it.first.id })
            .map { (c, members) ->
                TvCollection(c.id, c.name, hydrateRelated(device, members.take(COLLECTION_MEMBER_LIMIT).map { it.toMediaCard(lang) }))
            }
            .toList()
    }

    /**
     * DEB-11501 (a-title-shows-its-extras FR-6) — [item]'s extras as the wire carries them, in the stored order (FR-5). The viewer's own progress and
     * played mark for all of them come from one batched read of Jellyfin's user data under the extras' own ids; a read that fails leaves them unplayed,
     * the same harmless fallback the title's own card takes. The picture is Jellyfin's own, through the image route, and only when Jellyfin has one.
     */
    private suspend fun tvExtras(device: DeviceData, item: MediaItem): List<TvExtra> {
        val extras = item.extras.orEmpty()
        if (extras.isEmpty()) return emptyList()
        val keys = configStore.current.apiKeys
        val states: Map<String, CardPlayState> = if (keys.jellyfinUrl.isBlank() || keys.jellyfinToken.isBlank() || device.jellyfinUserId.isBlank()) emptyMap() else try {
            val base = keys.jellyfinUrl.trimEnd('/')
            fetchPlaystate(jellyfinClient, base, jellyfinClient.tvToken(base, device, keys.jellyfinToken), device.jellyfinUserId, extras.map { it.jellyfinId })
        } catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e } catch (_: Exception) { emptyMap() }
        // DEB-11899 — while an extra plays, and until its stop's write has landed, Jellyfin says played: what the server is about to write stands instead.
        val held = ExtraHolds.overlay(device.jellyfinUserId, states, extras.map { it.jellyfinId })
        return extras.map { e ->
            val state = held[e.jellyfinId]
            TvExtra(
                id = e.jellyfinId,
                title = e.name,
                kind = e.kind,
                runtimeMs = e.runtimeMs,
                imageUrl = if (e.hasImage) RaviloImageUrl.extra(e.jellyfinId) else null,
                season = e.season,
                progress = if (state == null || state.played || state.resumeMs <= 0) 0f else state.playedPct.coerceIn(0f, 1f),
                played = state?.played == true,
            )
        }
    }

    suspend fun getSeriesDetail(device: DeviceData, jellyfinId: String): SeriesDetail? {
        val item = mediaStore.resolveByJellyfinId(jellyfinId) ?: return null
        // Phase 142: see the matching check in getMovieDetail.
        if (!item.visibleTo(device)) return null
        val lang = appLanguage(device)  // Phase 271

        // Bug fix (Ravilo auto-play-next loop): a library can legitimately contain two FILES that both
        // parse to the same S__E__ (a folder extracted twice, or two mislabelled release files). The
        // scanner keyed Jellyfin ids by (season, episode), so both entries carried the same id and Ravilo
        // built two rail slots out of them — making the "next episode" after episode 1 episode 1 itself,
        // which no navigation can satisfy (verified: Tellytots S01 existed twice, once nested inside the
        // S02 folder). The redundant copies stay in the workbench (see the `duplicate_episode` triage
        // type); the playback API only ever exposes ONE entry per (season, episode).
        // R346 (FR-R346-6, DEB-6831) — a viewer is never shown an episode that cannot play: a file where no episode has a
        // Jellyfin item is left out (its id would be the path, which playback/start refuses), and so is a season with no
        // file left. A multi-episode file stays whole when any part has an item (R179). The admin's own page is not this one.
        val uniqueEpisodes = withJellyfinItem(DuplicateEpisodes.deduped(item.episodes))
        val newestFirst = mediaStore.isNewestFirst(item)  // DEB-2916 (FR-1)
        // R346 (FR-R346-2) — Specials last: 1, 2, …, then 0. Installed apps open on the first unwatched
        // season and play the first unwatched episode in list order, so a Specials folder first made them
        // open on Specials and play a special. `Season.index` still says 0; only the order moves.
        val seasonNums = uniqueEpisodes.map { it.seasonNumber ?: 0 }.distinct().sortedWith(compareBy({ it == 0 }, { it }))

        // Phase 185 (FR-185-5/FR-185-9) — one DB lookup for the whole series (not per episode); the
        // note itself is per FILE, resolved fresh per episode below since each episode may be a
        // different file (or share one, per Phase 149 — same file, same resolved note either way).
        val seriesDecodeCapabilities = raviloDeviceService.decodeCapabilities(device.deviceId, device.jellyfinUserId)

        val seasons = seasonNums.map { seasonNum ->
            val eps: List<Episode> = uniqueEpisodes
                .filter { (it.seasonNumber ?: 0) == seasonNum }
                .sortedBy { it.episodeNumber ?: 0 }
            val named = seasonNameFor(item, seasonNum)  // DEB-5321 (FR-2)
            val tvEpisodes = eps.map { ep ->
                // R133: episode still from jellystructure's on-disk <base>-thumb.jpg (series id + filename).
                // Bug fix (Phase 149): episodes sharing a file also share filename — pass episodeNumber
                // so the image route serves THIS episode's still, not always the group's first one.
                val stillUrl = RaviloImageUrl.still(item.id, ep.filename, ep.episodeNumber)
                val epVideoTrack = ep.tracks.firstOrNull { it.kind == dev.jellystructure.model.TrackKind.VIDEO }
                val epPlaybackNote: dev.jellystructure.shared.tv.PlaybackNote? = if (PLAYBACK_NOTE_RETIRED) null else resolvePlaybackNote(
                    videoTrack = epVideoTrack,
                    capabilities = seriesDecodeCapabilities,
                    deviceId = device.deviceId,
                    deviceDisplayName = device.displayName,
                    fileId = ep.path,
                    startSampleStore = playbackStartSampleStore,
                )
                TvEpisode(
                    // Bug fix (Phase 149): episodes sharing a file also share `path`, so the jellyfinId
                    // fallback used to collapse a whole group onto the SAME id — the episodeNumber
                    // suffix keeps every episode unique even when jellyfinId isn't populated yet.
                    id = ep.jellyfinId ?: "${ep.path}#${ep.episodeNumber ?: seasonNum}",
                    episodeNumber = ep.episodeNumber ?: 0,
                    title = ep.title ?: "Episode ${ep.episodeNumber ?: seasonNum}",
                    runtime = ep.runtime ?: 0,
                    overview = ep.overview,
                    stillUrl = stillUrl,
                    playback = null,  // R83: hydrated by /api/tv/playstate (R84 overlays it)
                    airDate = ep.airDate,  // R148: scanned TMDB air date — no request-time call
                    airTime = dev.jellystructure.autofetch.Numbering.airTimeInName(ep.filename, ep.airDate),  // DEB-5432 (FR-5a)
                    file = ep.path,  // Phase 149: R179's client-side grouping key
                    partIndex = ep.partIndex,
                    partCount = ep.partCount,
                    chapterStartMs = ep.chapterStartMs,
                    hasChapters = ep.hasChapters,
                    segments = toTv(item.id, ep.filename, ep.episodeNumber ?: 0, ep.segments.stinger),  // Phase 150/163
                    playbackNote = epPlaybackNote,  // R222 (Phase 185, FR-185-9)
                )
            }
            // Last line of defence: whatever the metadata says, two FILES with the same id can never
            // reach a client — that is exactly what made the player's next-up card re-fire forever.
            // R309: one id, one file — not one id, one entry. The parts of a multi-episode file share
            // the file's Jellyfin id (Phase 152's path match), and all of them must reach the client.
            Season(
                index = seasonNum,
                name = named.name,
                customName = named.name.takeIf { named.source == SeasonNameSource.ADMIN },  // DEB-5321 (FR-3)
                episodes = tvEpisodes.oneIdPerFile(),
                // R194: null (not a URL that would 404) when this season has no poster on disk, so the
                // client can do a plain `season.posterUrl ?: card.posterUrl` fallback — same pattern as
                // every other image field here — with no need to speculatively probe for a 404.
                posterUrl = if (artwork.checkSeasonPoster(item, seasonNum))
                    RaviloImageUrl.seasonPoster(item.id, seasonNum, artwork.seasonPosterVersion(item, seasonNum)) else null,
            )
        }

        // Phase 200 (FR-200-4): union across every episode, not just the first one — episodes routinely
        // disagree about which languages they carry (64 of 182 multi-episode series, measured). Order
        // stays physical-track order of the first episode (season/episode order) that has each
        // language, so the strip doesn't reshuffle between visits.
        val episodesInOrder = uniqueEpisodes.sortedWith(compareBy({ it.seasonNumber ?: 0 }, { it.episodeNumber ?: 0 }))
        val seriesAudioLangs = unionLanguagesInFirstSeenOrder(episodesInOrder, dev.jellystructure.model.TrackKind.AUDIO)
        val seriesSubLangs = unionLanguagesInFirstSeenOrder(episodesInOrder, dev.jellystructure.model.TrackKind.SUBTITLE)
        val sonarrEnabled = configStore.current.sonarr?.enabled == true
        val nextAiring = if (sonarrEnabled && item.sonarrStatus != "ended") {
            val date = item.sonarrNextAiringDate
            val season = item.sonarrNextAiringSeason
            val episode = item.sonarrNextAiringEpisode
            if (date != null && season != null && episode != null)
                NextAiring(season = season, episode = episode, title = item.sonarrNextAiringTitle, airDate = date)
            else null
        } else null
        return SeriesDetail(
            card              = item.toMediaCard(lang, withTitle = true),
            synopsis          = item.overview,
            seasons           = seasons,
            cast              = castFrom(item, mediaStore.ownPeople),
            related           = hydrateRelated(device, mediaStore.relatedByGenre(item, RELATED_LIMIT).filter { it.visibleTo(device) }.map { it.toMediaCard(lang) }.distinctBy { it.id }),
            progress          = null,  // R83: hydrated by /api/tv/playstate (R84 overlays it)
            audioLanguages    = seriesAudioLangs,
            subtitleLanguages = seriesSubLangs,
            subtitleVariants  = subtitleVariantsInFirstSeenOrder(episodesInOrder.map { it.tracks }),  // DEB-10266 (FR-21)
            logoUrl           = RaviloImageUrl.logo(item.id, artwork.assetVersion(item, "clearlogo")),  // R130/R133/R214
            logoInk = clearlogoInk?.inkFor(item),   // Phase 232 (FR-232-5/6)
            nextAiring        = nextAiring,
            ratingBadge       = item.ratingBadge(),  // Phase 106
            trailer           = item.tvTrailer(),  // Phase 130
            imdbRating        = item.tvImdbRating(),  // Phase 131
            originalLanguage  = item.originalLanguage,  // R181 — player's "Dubbed" audio badge
            genres            = GenreCatalog.displayNames(item, lang, withTitle = true),  // R221 / Phase 271
            genreIds          = GenreCatalog.displayIds(item),
            about             = aboutOf(item),  // R325
            // R343 (FR-R343-10) — this server clears a finished series on Start over (PlaybackService), and
            // offers Shuffle on 9+ counted episodes: rows, not files (R346's episodes that count).
            startOver         = true,
            // DEB-2916 (FR-3) — a newest-first series offers no Shuffle; its wire order stays ascending.
            shuffle           = !newestFirst && countedEpisodes(uniqueEpisodes) >= SHUFFLE_MIN_EPISODES,
            newestFirst       = newestFirst,
            extras            = tvExtras(device, item),  // DEB-11501 (FR-6)
            collections       = collectionsOf(device, item, lang),  // DEB-11800 (FR-1..3)
        )
    }

    /** R346 (FR-R346-6) — [episodes] without the files in which no episode has a Jellyfin item; a file's parts stand or fall together. */
    private fun withJellyfinItem(episodes: List<Episode>): List<Episode> {
        val listed = episodes.filter { !it.jellyfinId.isNullOrBlank() }.mapTo(HashSet()) { it.path }
        return episodes.filter { it.path in listed }
    }

    /**
     * R83: per-user play-state for the given Jellyfin ids.
     *
     * Phase 205 (FR-205-1/FR-205-2) — this used to fan out its own chunked `getUserDataBulk` calls with
     * no timeout anywhere on them, on every single detail/episode-row open (every season open was a
     * live, unbounded Jellyfin fan-out). It now reads [PlaystateCache], the same background-refreshed
     * whole-catalog map Home/Browse/Search read — no Jellyfin call, no timeout needed, and this can no
     * longer disagree with what a tile shows on Home for the same title (reachable before, whenever one
     * surface's own bound fired and another's didn't). An absent entry (this user has never been
     * refreshed yet) degrades to "not played" — the same harmless fallback `withPlaystate` already
     * applies everywhere else; unlike Continue Watching's row there is no confident-wrong-answer risk
     * here worth a FR-203-2-style omission marker.
     */
    fun getPlaystate(device: DeviceData, jellyfinIds: List<String>): Map<String, CardPlayState> {
        if (jellyfinIds.isEmpty()) return emptyMap()
        val all = PlaystateCache.get(device.jellyfinUserId)
        if (all.isEmpty()) return emptyMap()
        // Filter out path-based IDs (ep.jellyfinId was null at scan time → ep.id = ep.path)
        return jellyfinIds.asSequence().filterNot { it.startsWith('/') }.mapNotNull { id -> all[id]?.let { id to it } }.toMap()
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────
    // R100: related items now come from MediaStore.relatedByGenre (genre-bucket index) instead of a
    // full-library scan per detail open; the old in-place relatedItems()/allItems() pair is gone.

    /** R142: overlay played / in-progress state onto More-Like-This tiles. Phase 205 — reads
     *  [PlaystateCache] directly (see [getPlaystate]'s doc); no longer a live Jellyfin call, so no
     *  timeout is needed here either. */
    private fun hydrateRelated(device: DeviceData, cards: List<MediaCard>): List<MediaCard> {
        if (cards.isEmpty()) return cards
        val ps = PlaystateCache.get(device.jellyfinUserId)
        if (ps.isEmpty()) return cards
        return cards.map { it.withPlaystate(ps) }
    }

    /**
     * R325 (FR-R325-1/2) — the About section's facts from what the item already holds. A film's company is its
     * studio, a series' its network; a series with no director names its creator (TMDB's `created_by`, else the
     * crew's *Creator* job). [MediaItem.createdAt] is our own first-sighting stamp — never `addedAt`, which is the
     * file's mtime (181 found half of them junk). Null where the server has no value: the client draws no row.
     */
    private fun aboutOf(item: MediaItem): dev.jellystructure.shared.tv.AboutFacts {
        val series = item.kind == MediaKind.TV_SHOW
        val director = item.director?.takeIf { it.isNotBlank() } ?: item.crew.firstOrNull { it.job.equals("Director", true) }?.name
        val creator = item.creator?.takeIf { it.isNotBlank() } ?: item.crew.firstOrNull { it.job.equals("Creator", true) }?.name
        val runtime = if (series) item.episodes.mapNotNull { it.runtime }.filter { it > 0 }.sorted().let { if (it.isEmpty()) null else it[it.size / 2] } else item.runtime
        return dev.jellystructure.shared.tv.AboutFacts(
            runtimeMin = runtime?.takeIf { it > 0 },
            released = item.releaseDate,
            director = director,
            creator = if (series) creator else null,
            studioOrNetwork = (if (series) item.network else item.studio)?.takeIf { it.isNotBlank() },
            country = item.country,
            originalLanguage = item.originalLanguage?.takeIf { it.isNotBlank() },
            added = item.createdAt,
            seasons = if (series) item.episodes.mapNotNull { it.seasonNumber }.filter { it > 0 }.distinct().size.takeIf { it > 0 } else null,
            episodes = if (series) item.episodes.size.takeIf { it > 0 } else null,
            sizeBytes = item.sizeBytes(),  // DEB-3711 (FR-1) — the one Phase 268 rule the admin's size chip calls
        )
    }

    private fun MediaItem.toMediaCard(lang: String?, withTitle: Boolean = false): MediaCard {
        val jId = jellyfinId
        val sonarrEnabled = configStore.current.sonarr?.enabled == true
        return MediaCard(
            id = jId ?: id,
            kind = when (kind) {
                MediaKind.TV_SHOW -> dev.jellystructure.shared.tv.MediaKind.SERIES
                MediaKind.MUSIC_VIDEO -> dev.jellystructure.shared.tv.MediaKind.MUSIC_VIDEO
                MediaKind.MOVIE, MediaKind.HOME_VIDEO -> dev.jellystructure.shared.tv.MediaKind.MOVIE   // DEB-9243 (FR-3): a home video is a film on the wire
            },
            title = title,
            year = year,
            genre = GenreCatalog.displayNames(this, lang, withTitle).firstOrNull(),  // Phase 271
            rating = ratingBadge()?.code,  // Phase 106
            ageRating = CertificationResolver.normalizedAge(configStore.current.metadata.ageRatingCascade, configStore.current.metadata.ageRatingMap, certifications, ageSetHere),  // Phase 155
            posterUrl = RaviloImageUrl.poster(id, artwork.assetVersion(this, "poster")),     // R133/R214
            backdropUrl = RaviloImageUrl.backdrop(id, artwork.assetVersion(this, "backdrop")),
            qualityBadge = qualityBadge(),   // R325 (FR-R325-3)
            upcomingEpisode = upcomingEpisodeCode(sonarrEnabled),
            upcomingAirUtc = upcomingAirUtc(sonarrEnabled),  // DEB-1482 (FR-2)
        )
    }

    /** Phase 106: resolve the item's certification against the configured region cascade. */
    private fun MediaItem.ratingBadge(): RatingBadge? {
        val cert = CertificationResolver.resolve(configStore.current.metadata.ageRatingCascade, certifications) ?: return null
        return RatingBadge(region = cert.region, code = cert.code, tier = cert.tier, fallback = cert.fallback)
    }

    /** Phase 130: catalog-only — the item's stored trailer, straight off the in-memory MediaItem
     *  (no TMDB/Jellyfin round-trip at detail-read time). */
    private fun MediaItem.tvTrailer(): TvTrailer? =
        trailer?.let { TvTrailer(site = it.site, key = it.key, name = it.name.takeIf { n -> n.isNotBlank() }) }

    /** Phase 150, rewritten Phase 163 — the resolved intro/credits markers off `media_segment`
     *  (`episodeKey`/`episodeNumber` = `""`/`0` for a movie, matching the table's own sentinel
     *  convention), shared by both the per-episode and per-movie mapping call sites above. `stinger`
     *  prefers a real timed `media_segment(kind='stinger')` row — nothing writes one yet, this phase
     *  doesn't add a stinger detector, but the trim view's manual edit path (kind is one of
     *  [SegmentKind.ALL]) can create one — and falls back to the legacy TMDB-keyword presence flag
     *  ([legacyStinger], `atMs == null`) untouched since Phase 150. */
    /** R264 — the same markers for a play push (PlayPushResolver), so the TV that plays from a push and
     *  the detail that started it can never disagree about where the intro ends. */
    fun segmentsFor(itemId: String, episodeKey: String, episodeNumber: Int, legacyStinger: Stinger?): TvSegmentMarkers =
        toTv(itemId, episodeKey, episodeNumber, legacyStinger)

    private fun toTv(itemId: String, episodeKey: String, episodeNumber: Int, legacyStinger: Stinger?): TvSegmentMarkers {
        val rows = segmentStore.segmentsForEpisode(itemId, episodeKey, episodeNumber)
        var intro = rows.firstOrNull { it.kind == SegmentKind.INTRO }
        var credits = rows.firstOrNull { it.kind == SegmentKind.CREDITS }
        // Phase 233 (FR-233-6) — credits that begin before the intro is over are a detection defect (775
        // rows on production when this was written). Until the segments lane repairs the pair, each side
        // is served only if a person wrote, locked or confirmed it: no marker is the pre-150 behaviour and
        // is harmless; "Skip Credits" over the opening theme is not.
        val i = intro; val c = credits
        if (i != null && c != null && SegmentPositionRules.creditsInsideIntro(i.startMs, i.endMs, c.startMs)) {
            if (!SegmentPositionRules.humanTouched(i.source, i.locked, i.checkedAt)) intro = null
            if (!SegmentPositionRules.humanTouched(c.source, c.locked, c.checkedAt)) credits = null
        }
        val stingerRow = rows.firstOrNull { it.kind == SegmentKind.STINGER }
        val stinger = when {
            stingerRow != null -> TvStinger(atMs = stingerRow.startMs, kind = legacyStinger?.kind ?: "after")
            legacyStinger != null -> TvStinger(atMs = legacyStinger.atMs, kind = legacyStinger.kind)
            else -> null
        }
        return TvSegmentMarkers(
            introStartMs = intro?.startMs,
            introEndMs = intro?.endMs,
            creditsStartMs = credits?.startMs,
            stinger = stinger,
        )
    }
}

private const val CAST_LIMIT = 20
private const val TMDB_PROFILE_W185 = "https://image.tmdb.org/t/p/w185"

/** R343 (FR-R343-5, owner) — Shuffle is offered on a series of this many counted episodes or more. */
internal const val SHUFFLE_MIN_EPISODES = 9

/**
 * R346 (FR-R346-1) / R343 — the episodes that count: a season of 1 or more (specials are season 0, and an
 * episode with no season number is filed there too) with a Jellyfin item (a catalog row without one can
 * never be played or ticked). Counted per row, so a three-part file is three episodes (R343 dev review 10).
 */
internal fun countedEpisodes(episodes: List<Episode>): Int =
    episodes.count { (it.seasonNumber ?: 0) >= 1 && it.jellyfinId != null }

/**
 * Map jellystructure's own scanned cast + crew (sourced from TMDB at scan time) to the TV [Person]
 * DTO — R81. No Jellyfin round-trip: the [MediaItem] is already in memory, and person images come
 * from the TMDB CDN, not Jellyfin. Cast first (TMDB billing order, already sorted on the item),
 * then crew; deduped by TMDB id (a person credited as both keeps their cast entry); capped.
 */
private fun castFrom(item: MediaItem, ownPeople: dev.jellystructure.media.OwnPeopleStore): List<Person> =
    (item.cast + item.crew)
        .filter { it.name.isNotBlank() }
        .distinctBy { it.tmdbId }
        .take(CAST_LIMIT)
        .map { p ->
            // DEB-11111 (DEB-11072 FR-10, FR-12) — an own person (a negative id) has no role, and their photo is a signed URL: the caller has
            // already passed [item] through visibleTo, so this viewer can see a title crediting them.
            if (isOwnPersonId(p.tmdbId)) return@map Person(id = p.tmdbId.toString(), name = p.name, role = null, imageUrl = ownPeople.signedPhotoUrl(p.tmdbId))
            Person(
                id = p.tmdbId.toString(),
                name = p.name,
                role = p.character?.takeIf { it.isNotBlank() }
                    ?: p.job?.takeIf { it.isNotBlank() }
                    ?: p.role?.takeIf { it.isNotBlank() }
                    ?: p.department?.takeIf { it.isNotBlank() }
                    ?: p.type.takeIf { it.isNotBlank() },
                imageUrl = p.profilePath?.takeIf { it.isNotBlank() }?.let { "$TMDB_PROFILE_W185$it" },
            )
        }

