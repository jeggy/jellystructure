package dev.jellystructure.tv

import dev.jellystructure.model.sizeBytes
import dev.jellystructure.media.GenreCatalog
import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.log.Logger
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.MediaStore
import dev.jellystructure.ops.GateClass
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.isFilmOnTheWire
import dev.jellystructure.model.fileDurationMs
import dev.jellystructure.model.franchisesOf
import dev.jellystructure.model.ratingScore
import dev.jellystructure.model.recencyKey
import dev.jellystructure.resolver.CertificationResolver
import dev.jellystructure.shared.tv.CHANNEL_ORDER_CONTINUE
import dev.jellystructure.shared.tv.CHANNEL_ORDER_NEWLY
import dev.jellystructure.shared.tv.resolvedOrder
import dev.jellystructure.shared.tv.Channel
import dev.jellystructure.shared.tv.ChannelConfig
import dev.jellystructure.shared.tv.ChannelLayout
import dev.jellystructure.shared.tv.Condition
import dev.jellystructure.shared.tv.ConditionGroup
import dev.jellystructure.shared.tv.FocusDetailFacts
import dev.jellystructure.shared.tv.RatingBadge
import dev.jellystructure.shared.tv.Hero
import dev.jellystructure.shared.tv.HeroConfig
import dev.jellystructure.shared.tv.HomeFeed
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.QueryJoin
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.Row
import dev.jellystructure.shared.tv.RowConfig
import dev.jellystructure.shared.tv.RowKind
import dev.jellystructure.shared.tv.DEFAULT_MIN_VOTES
import dev.jellystructure.shared.tv.RowOrder
import dev.jellystructure.shared.tv.RowPool
import dev.jellystructure.shared.tv.RowRotation
import dev.jellystructure.shared.tv.RowSplit
import dev.jellystructure.shared.tv.TimelineFeed
import dev.jellystructure.shared.tv.effectiveQuery
import dev.jellystructure.shared.tv.isLive
import dev.jellystructure.shared.tv.CardPlayState
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import platform.posix.CLOCK_REALTIME
import platform.posix.clock_gettime
import platform.posix.timespec

private const val ROW_ITEM_LIMIT = 30
private const val HERO_AUTO_COUNT = 5
private const val FEED_TTL_MS = 5 * 60_000L  // Continue row freshness window
private const val CONTINUE_TIMEOUT_MS = 6_000L  // R102: cap the live Jellyfin resume/next-up wait
// R219 (FR-R219-5) — Continue Watching's own per-view cap (Home row, channel row). Down from the old
// ROW_ITEM_LIMIT=30: with a genuinely time-sorted canonical list the row's head is always the most
// recent entries, so a shorter row costs nothing and scans faster on a remote. See-all stays uncapped.
private const val CONTINUE_ROW_LIMIT = 20
// R219 (FR-R219-3) — membership rule §2(c): an item touched (played, no position, no finish) within this
// many days still counts as "genuinely started". 7 days, not the 30 first proposed — owner's call
// (2026-08-30): the household's newest such item was 3 days old, so a shorter window still keeps it
// while shedding the stale tail (6 weeks–6 months for the rest).
private const val CONTINUE_TOUCHED_WINDOW_DAYS = 7L
// Phase 205 (FR-205-2/FR-205-6) — the background loop's own refresh cadence, now that the reader never
// triggers a build. Coarser than PlaystateCache's 20s: getRecentlyTouched (one of the four fetches
// buildCanonicalContinueList runs) is a whole-library DatePlayed sort (measured: 1.26-2.01s, up to
// 8.56s during a pipeline run) — the single most expensive of the four, so this cadence is chosen for
// that fetch's cost, not the cheaper three it happens to run alongside.
private const val CONTINUE_REFRESH_INTERVAL_MS = 60_000L
// Phase 230 (FR-230-4) — a user with NO Continue list (boot, or every build so far failed) shows no row at
// all: build patiently, and come back soon rather than in a minute.
private const val CONTINUE_COLD_TIMEOUT_MS = 20_000L
private const val CONTINUE_COLD_RETRY_MS = 5_000L
// Same reasoning as PlaystateCache's own window — a household's historical pairings shouldn't grow
// background Jellyfin traffic forever.
private const val RECENTLY_SEEN_WINDOW_MS = 30L * 24 * 3_600_000L
private const val REFRESH_STAGGER_MS = 500L

/** DEB-10433 — see [HomeFeedService.warmColdViewer]. */
private const val COLD_WARM_WAIT_MS = 3_000L
private const val COLD_WARM_RETRY_MS = 30_000L

/** DEB-11828 (DEB-11796, FR-1) — after a failed background rebuild, the next read may start another no sooner than this. */
private const val REBUILD_RETRY_MS = 30_000L

/** Phase 269 (FR-269-1) — a *Recommended* row with no limit set shows this many (the list holds 50). */
private const val RECOMMENDED_ROW_DEFAULT = 20

class HomeFeedService(
    private val mediaStore: MediaStore,
    private val configService: RaviloConfigService,
    private val jellyfinClient: JellyfinClient,
    private val configStore: ConfigStore,
    private val tvEventBus: TvEventBus,
    private val artwork: ArtworkDownloader,
) {
    /** Phase 232 (FR-232-5) — set by Main; null in tests (= every logo's ink unknown). */
    var clearlogoInk: dev.jellystructure.media.ClearlogoInk? = null
    /** Phase 269 — set by Main; null in tests (= no *Recommended* row is ever built). */
    var recommendations: RecommendationService? = null
    /** DEB-5840 (FR-1) — the titles each viewer took out of their own Continue Watching; set by Main, null in tests that build none (= nothing is hidden). */
    var continueHidden: ContinueHiddenStore? = null
    private val json = Json { encodeDefaults = true }

    /** What one build reads besides the library: the viewer's hero ids, and DEB-7144's one Jellyfin-collections snapshot (FR-2), taken once so a feed never
     *  mixes two refreshes. A cache entry records [collVer], the snapshot's membership version, so a membership change is a miss (FR-3) like a feedVersion bump. */
    private class FeedCtx(val heroIds: Set<String>, val collections: dev.jellystructure.media.JellyfinCollectionsSnapshot, val userId: String, val day: HomeDay, val rotationDays: Int, val playstate: Map<String, CardPlayState>?) {
        val collVer: Long get() = collections.membershipVersion
    }
    /** DEB-9684 (FR-1) — [userId] and the viewer's day travel with the build, so every daily choice is a function of them alone.
     *  FR-7 — [FeedCtx.playstate] is the viewer's map, `null` until the first read. */
    private fun feedCtx(config: RaviloConfig, userId: String) = FeedCtx(config.heroes.map { it.itemId }.toSet(), mediaStore.jellyfinCollections(), userId, currentDay(), config.rotationDays, PlaystateCache.getOrNull(userId))

    /** DEB-9684 (FR-1) — test seam only: the clock the day turns on (epoch ms); the cache's own TTL clock is untouched. */
    internal var dayClockMs: () -> Long = { nowMs() }
    private fun currentDay(): HomeDay = HomeDay.of(dayClockMs(), dev.jellystructure.cron.ScheduleZone.resolve(configStore.current.general.timezone))

    // Phase R86-A: stale-while-revalidate home feed cache per Jellyfin user.
    // Key = jellyfinUserId; invalidated on a card-relevant library write (feedVersion — Phase 204;
    // was libraryVersion, which bumps on every write regardless of relevance and thrashed this cache on
    // background scan noise), config change (cfgHash), a Phase 142 (+ tag follow-up) policy change
    // (allowedHash), or TTL (Continue stays fresh within FEED_TTL_MS).
    // Phase 229 (FR-229-3) — [continueStamp] is the [ContinueListEntry.stamp] this feed read (0 = the
    // user had no list). A feed can never outlive the Continue list it was built from: a differing
    // stamp is a miss, which is what makes the background loop's work visible on Home at all.
    private data class FeedEntry(val feed: HomeFeed, val builtAt: Long, val feedVer: Long, val cfgHash: Int, val allowedHash: Int, val continueStamp: Long, val collVer: Long, val dayNumber: Long, val hadPlaystate: Boolean)
    // Phase 294 (FR-294-2) — this and the three caches below are read and written by concurrent requests (Home right
    // after a sign-in among them): LockedMaps, not HashMaps.
    private val feedCache = dev.jellystructure.ops.LockedMap<String, FeedEntry>()

    // Phase 205 (FR-205-2) — playstate moved to PlaystateCache, a background-refreshed, cross-service
    // cache (also read by BrowseService and DetailService, neither of which had ANY cache before this
    // phase). The per-user whole-catalog fetch this comment used to describe now happens off the
    // request path entirely; see that object's own doc.

    // R219 (FR-R219-1) — the ONE canonical Continue Watching list, keyed by (user, visibility scope),
    // reused by every view (Home row, every channel row, See-all) instead of each re-deriving it. Same
    // staleness/invalidation shape as [feedCache]: TTL = FEED_TTL_MS, dropped immediately on a reported
    // playback stop (see [invalidatePlaystate]). Never keyed by channel — channel membership is a filter
    // *over* this list (FR-R219-6), not a reason to rebuild it.
    // Phase 229 — NOT dropped on a stop any more (see [invalidatePlaystate]): it is rebuilt in place, and
    // [stamp] moves only when the list's content actually changed (FR-229-4) — [builtAt] moves on every
    // successful build and is what /api/health reports.
    private data class ContinueListEntry(val list: List<ContinueEntry>, val builtAt: Long, val feedVer: Long, val allowedHash: Int, val stamp: Long)
    private var continueStampSeq = 0L
    /** Phase 229 (FR-229-5) — test seam only: stands in for [buildCanonicalContinueList]'s four Jellyfin
     *  fetches as (item, progress %, last activity). `null` result = a failed build, exactly as R231 defines it. */
    internal var continueSourceForTest: (suspend (DeviceData) -> List<Triple<MediaItem, Float, Long>>?)? = null
    /** DEB-5840 — test seam only: the episode a seeded entry points at (R306), by the entry's jellyfinId; none by default. */
    internal var continueEpisodeForTest: (String) -> String? = { null }
    private fun continueStamp(userId: String): Long = continueListCache[userId]?.stamp ?: 0L
    /** Phase 269 — the cached feed also holds the viewer's *Recommended* row, so a rebuild of their list
     *  must discard it like a new Continue list does. Both stamps only ever grow, so their sum changes
     *  whenever either does. */
    private fun rowStamp(userId: String): Long = continueStamp(userId) + (recommendations?.versionFor(userId) ?: 0L)
    private val continueListCache = dev.jellystructure.ops.LockedMap<String, ContinueListEntry>()
    /** Phase 219 (FR-219-4) — the age of each user's last successful Continue Watching build, for /api/health. */
    fun continueRefreshAges(): Map<String, Long> { val now = nowMs(); return continueListCache.snapshot().mapValues { now - it.value.builtAt } }
    /** DEB-4152 test seam — the stored entry itself, so a test asks "did a build store?" by identity (a store always replaces it) instead of by elapsed wall-clock time. */
    internal fun continueEntryForTest(userId: String): Any? = continueListCache[userId]

    // Phase 206 (FR-206-3) — the channel rail cached once per user, same shape/signal as [feedCache],
    // shared by every entry point that needs it ([buildHomeFeed], [getChannels], [getChannelFeed]) so
    // it is computed once per (user, feedVersion, config, scope) rather than once per caller — resolves
    // the phase's own open question 2 in favour of "yes, one lookup."
    private data class RailEntry(val channels: List<Channel>, val builtAt: Long, val feedVer: Long, val cfgHash: Int, val allowedHash: Int, val collVer: Long, val hadPlaystate: Boolean)
    private val channelRailCache = dev.jellystructure.ops.LockedMap<String, RailEntry>()

    // Phase 206 (FR-206-4) — [buildChannelContent]'s own cache, per (user, channelId), same TTL and
    // invalidation signal as [feedCache]. A viewer moving between channels pays for one build per
    // channel, not one per navigation.
    private data class ChannelContentEntry(val heroes: List<Hero>, val rows: List<Row>, val timeline: TimelineFeed?, val builtAt: Long, val feedVer: Long, val cfgHash: Int, val allowedHash: Int, val continueStamp: Long, val collVer: Long, val dayNumber: Long, val hadPlaystate: Boolean)
    private val channelContentCache = dev.jellystructure.ops.LockedMap<Pair<String, String>, ChannelContentEntry>()

    /** DEB-11097 (DEB-11072 FR-4) — what [channelContent] builds for one collection: a Timeline collection has no [heroes], its [rows] hold Continue Watching only, and [timeline] its list. */
    private data class ChannelContent(val heroes: List<Hero>, val rows: List<Row>, val timeline: TimelineFeed?)

    /**
     * R187 fix — just the channel id→name list, for callers that need Ravilo channel display names
     * (e.g. the seeded-browse page's Channel facet) without a top-level Home/Channel screen having
     * already loaded a full [HomeFeed] first.
     * R228: no longer config-only — [buildChannels] now needs this device's own accessible library
     * to decide which channels are non-empty for it, so this makes the same MediaStore/Jellyfin calls
     * [getHomeFeed] does.
     */
    // Phase 205 (FR-205-1) — no longer fetches a tvToken: the channel rail's only Jellyfin-touching
    // dependency was Continue Watching, which channelHasAnyMatch now reads from continueListCache
    // (background-refreshed) instead of building live. Listing channels makes no Jellyfin call at all.
    suspend fun getChannels(device: DeviceData): List<Channel> {
        val config = configService.getConfig(device.jellyfinUserId)
        val allItems = mediaStore.liveItems(device)
        return channelRail(device, config, allItems, feedCtx(config, device.jellyfinUserId))
    }

    /** Phase 206 (FR-206-3) — see the cache field's own doc. Same shape as [feedCache]'s own gate. */
    private suspend fun channelRail(
        device: DeviceData,
        config: RaviloConfig,
        allItems: List<MediaItem>,
        ctx: FeedCtx,
        timer: HomeBuildTimer? = null,
    ): List<Channel> {
        val userId = device.jellyfinUserId
        val feedVer = mediaStore.feedVersion
        val cfgHash = config.hashCode()
        val allowedHash = (device.allowedLibraries.hashCode() * 31 + device.allowedTags.hashCode()) * 31 + device.blockedTags.hashCode()
        val now = clockMs()
        channelRailCache[userId]?.takeIf {
            it.feedVer == feedVer && it.cfgHash == cfgHash && it.allowedHash == allowedHash && it.collVer == ctx.collVer && it.hadPlaystate == (ctx.playstate != null) && (now - it.builtAt) < FEED_TTL_MS
        }?.let { return it.channels }
        val gen = dropGenOf(userId)
        val (built, mine) = buildShared(railBuildKey(userId, gen, cfgHash, allowedHash)) {   // DEB-12207 (FR-6)
            val channels = buildChannels(config, device, allItems, ctx, timer)
            Built(channels, channelRailCache.putUnlessDropped(userId, gen, userId, RailEntry(channels, now, feedVer, cfgHash, allowedHash, ctx.collVer, ctx.playstate != null)))   // DEB-11828
        }
        if (mine) timer?.built = true   // DEB-11827 (FR-2) — a rail rebuilt for a channel page is a build too
        return built.value
    }

    /** DEB-11827 (DEB-11796, FR-2) — the monotonic clock of a build's stage timer, and where its line goes; tests replace both. */
    internal var buildClock: () -> Long = HomeBuildTimer.monotonicMs
    internal var buildLogSink: (String) -> Unit = { dev.jellystructure.log.Logger.infoNow(it, "home", inActivity = false) }
    /** The wire's own encoder (`Server.kt` installs `Json { ignoreUnknownKeys = true }`), so `bytes` in the line is what the viewer downloads. */
    private val wireJson = Json { ignoreUnknownKeys = true }

    private fun logBuild(timer: HomeBuildTimer, feed: HomeFeed) {
        timer.line(feed.rows.size, feed.rows.sumOf { it.items.size }) { wireJson.encodeToString(HomeFeed.serializer(), feed).encodeToByteArray().size }
            ?.let(buildLogSink)
    }

    /**
     * DEB-11828 (DEB-11796, FR-1) — a cached feed that is stale only by age, library version, collections version, Continue/recommendations stamp, day or the
     * play-state map having appeared since is answered at once and rebuilt behind the answer ([startRebuild]); a feed built under other access or config is
     * never served, and a feed an explicit drop removed is built before answering — so R248's "a re-pull sees the post-stop answer" stands.
     */
    suspend fun getHomeFeed(device: DeviceData): HomeFeed = coroutineScope {
        val userId = device.jellyfinUserId
        val timer = HomeBuildTimer("home", buildClock)   // DEB-11827 (FR-2)
        warmColdViewer(device)   // DEB-10433 (FR-7) — before feedCtx reads the viewer's map
        timer.lap("warmColdViewer")
        val gen = dropGenOf(userId)
        val feedVer = mediaStore.feedVersion
        val config = configService.getConfig(userId)
        timer.lap("config")
        val ctx = feedCtx(config, userId)
        timer.lap("feedCtx")
        val cfgHash = config.hashCode()
        val allowedHash = (device.allowedLibraries.hashCode() * 31 + device.allowedTags.hashCode()) * 31 + device.blockedTags.hashCode()
        val now = clockMs()

        // Phase 229 — read BEFORE the build: a list that lands mid-build leaves this entry already stale.
        val contStamp = rowStamp(userId)
        val cached = feedCache[userId]?.takeIf { it.cfgHash == cfgHash && it.allowedHash == allowedHash }   // DEB-11828: access and config are never stale, only absent
        val fresh = cached?.takeIf {
            it.feedVer == feedVer && it.continueStamp == contStamp && it.collVer == ctx.collVer && it.dayNumber == ctx.day.number && it.hadPlaystate == (ctx.playstate != null) && (now - it.builtAt) < FEED_TTL_MS   // DEB-9684 (FR-2)
        }
        val entryOf = { feed: HomeFeed, at: Long -> FeedEntry(feed, at, feedVer, cfgHash, allowedHash, contStamp, ctx.collVer, ctx.day.number, ctx.playstate != null) }
        // DEB-12207 (FR-5): while a stop's or a mark's own rebuild runs for this viewer it is the one rebuild and the one push.
        if (cached != null && fresh == null && rebuilding[actionKey(userId)] == null) startRebuild("home:$userId", userId) { g ->
            rebuildHookForTest?.invoke("home:$userId")
            val at = clockMs()
            val rebuildTimer = HomeBuildTimer("home", buildClock).also { it.built = true }   // DEB-11827 (FR-2): a rebuild behind the answer is a build too
            val (built, mine) = buildShared(homeBuildKey(userId, g, cfgHash, allowedHash)) {
                val feed = buildHomeFeed(device, config, ctx, rebuildTimer)
                Built(feed, feedCache.putUnlessDropped(userId, g, userId, entryOf(feed, at)))
            }
            if (mine) logBuild(rebuildTimer, built.value)   // DEB-12207 (FR-6): one line per build
            if (built.stored && built.value != cached.feed) homeChangedSink(userId)
        }

        // Bug fix: these two used to run sequentially (build the whole feed — including its own live
        // Continue-row Jellyfin calls — THEN fetch playstate afterward), stacking their worst-case
        // latencies. Neither depends on the other's result, so run them concurrently; a cache hit on
        // either side just returns immediately without touching Jellyfin. Phase 205 — playstate is now
        // a PlaystateCache map read (no Jellyfin call at all), but kept as its own async so a future
        // change to it can't accidentally re-serialize onto feedDeferred's path.
        // DEB-12207 (FR-6): a read that must build first joins the viewer's build in flight instead of starting a second one.
        val feedDeferred = async {
            cached?.feed ?: buildShared(homeBuildKey(userId, gen, cfgHash, allowedHash)) {
                val feed = buildHomeFeed(device, config, ctx, timer)
                Built(feed, feedCache.putUnlessDropped(userId, gen, userId, entryOf(feed, now)))
            }.let { (built, mine) -> if (mine) timer.built = true; built.value }
        }
        val playstateDeferred = async { PlaystateCache.get(userId) }
        val built = feedDeferred.await()
        val playstate = playstateDeferred.await()
        timer.lap("awaitBuild")   // the wait on the build's own end (its stages are laps of their own; this is what the playstate read added)
        val played = applyPlaystate(built, playstate)
        timer.lap("applyPlaystate")
        val answer = played.withGenreLabels(device.appLanguage ?: config.uiLanguage)  // Phase 271
            .let { if (focusFactsReach(device.platform)) it else it.withoutFocusFacts() }  // R314 (FR-R314-3), after the cache
        timer.lap("genreLabelsAndFacts")
        logBuild(timer, answer)
        answer
    }

    // DEB-11828 (FR-1) — one rebuild per key (a viewer's Home, or a viewer's collection) at a time, off the request path.
    private val rebuilding = dev.jellystructure.ops.LockedMap<String, kotlinx.coroutines.Job>()
    private val rebuildFailedAt = dev.jellystructure.ops.LockedMap<String, Long>()
    /** DEB-11828 — bumped by every explicit drop of a viewer's caches; a rebuild that began before a drop does not store over it.
     *  DEB-12207 (FR-5) — also bumped by every stop, mark, played and hide, where it is the rebuild generation: an older rebuild never stores over a newer one. */
    private val dropGen = dev.jellystructure.ops.LockedMap<String, Long>()
    private fun dropGenOf(userId: String): Long = dropGen[userId] ?: 0L
    private fun bumpDropGen(userId: String) { dropGen.update(userId) { (it ?: 0L) + 1 } }
    /** DEB-11828 — the clock the age rule reads; a test seam, like [dayClockMs]. */
    internal var clockMs: () -> Long = { nowMs() }
    /** DEB-11828 — test seam only: runs at the start of every background rebuild (a slow or failing one), with its key. */
    internal var rebuildHookForTest: (suspend (String) -> Unit)? = null
    /** DEB-11828 — test seam only: where a rebuild's `home_changed` goes. */
    internal var homeChangedSink: (String) -> Unit = { tvEventBus.notifyHomeChanged(it) }
    internal suspend fun awaitRebuildsForTest() { while (rebuilding.size > 0 || pendingRebuild.size > 0) delay(10) }

    /** Stores [value] under [key] unless an explicit drop of [userId]'s caches has landed since [gen] was read; answers whether it stayed. */
    private fun <K : Any, V : Any> dev.jellystructure.ops.LockedMap<K, V>.putUnlessDropped(userId: String, gen: Long, key: K, value: V): Boolean {
        if (dropGenOf(userId) != gen) return false
        this[key] = value
        if (dropGenOf(userId) == gen) return true
        update(key) { if (it === value) null else it }   // a drop landed between the check and the store
        return false
    }

    /**
     * DEB-11828 (FR-1) — starts [work] behind the request that found a stale cache, unless one is already running for [key] or the last one failed under
     * [REBUILD_RETRY_MS] ago. [work] gets the drop generation read now. A failure leaves the cached answer standing and is logged.
     *
     * DEB-12207 (FR-5) — a [force]d start is a viewer's own action: it ignores the retry back-off, and when a rebuild is already running it is queued behind it
     * (the running one began before the action, so its store is refused by the generation) and reads the generation afresh when its turn comes.
     */
    private fun startRebuild(key: String, userId: String, force: Boolean = false, work: suspend (Long) -> Unit) {
        if (!force && rebuildFailedAt[key]?.let { nowMs() - it < REBUILD_RETRY_MS } == true) return
        val gen = dropGenOf(userId)
        var mine: kotlinx.coroutines.Job? = null
        rebuilding.getOrPut(key) {
            warmScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                try {
                    var next: (suspend (Long) -> Unit)? = work
                    var g = gen
                    while (next != null) {
                        try {
                            next(g)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            rebuildFailedAt[key] = nowMs()
                            Logger.warn("Home rebuild behind a stale answer failed: ${e.message}", "tv")
                        }
                        next = pendingRebuild.remove(key)
                        g = dropGenOf(userId)
                    }
                } finally {
                    rebuilding.remove(key)
                    pendingRebuild.remove(key)?.let { startRebuild(key, userId, force = true, it) }   // queued in the moment the loop ended
                }
            }.also { mine = it }
        }
        val started = mine
        if (started != null) { started.start(); return }
        if (!force) return
        pendingRebuild[key] = work
        if (rebuilding[key] == null) pendingRebuild.remove(key)?.let { startRebuild(key, userId, force = true, it) }   // the running one ended in between
    }
    private val pendingRebuild = dev.jellystructure.ops.LockedMap<String, suspend (Long) -> Unit>()

    /** DEB-12207 (FR-6) — what a shared build answers: the value, and whether the build's own store stayed (it did not when an action or a drop superseded it). */
    private class Built<T>(val value: T, val stored: Boolean)
    private val sharedBuilds = dev.jellystructure.ops.LockedMap<String, Deferred<Built<*>>>()

    /**
     * DEB-12207 (FR-6) — runs [build] once per [key]: a caller that finds the same build in flight waits for it instead of starting a second. [key] carries the
     * generation, the config hash and the access hash, so only a build for the same viewer under the same conditions is joined. The build runs in [warmScope],
     * so a caller that gives up (a client timeout) does not cancel what the others wait for. Answers the build and whether this call started it — only that
     * call writes FR-2's line.
     */
    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> buildShared(key: String, build: suspend () -> Built<T>): Pair<Built<T>, Boolean> {
        var mine = false
        val deferred = sharedBuilds.getOrPut(key) {
            mine = true
            warmScope.async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                try { build() } finally { sharedBuilds.remove(key) }
            }
        }
        if (mine) deferred.start()
        return (deferred.await() as Built<T>) to mine
    }
    private fun homeBuildKey(userId: String, gen: Long, cfgHash: Int, allowedHash: Int) = "home:$userId:$gen:$cfgHash:$allowedHash"
    private fun railBuildKey(userId: String, gen: Long, cfgHash: Int, allowedHash: Int) = "rail:$userId:$gen:$cfgHash:$allowedHash"
    private fun pageBuildKey(userId: String, channelId: String, gen: Long, cfgHash: Int, allowedHash: Int) = "page:$userId:$channelId:$gen:$cfgHash:$allowedHash"
    /** DEB-12207 (FR-5) — the one rebuild per viewer that a stop, a mark, a played or a hide starts. */
    private fun actionKey(userId: String) = "action:$userId"

    /** DEB-10433 (FR-7) — one viewer's cold-start refresh in flight; the Home reads that arrive meanwhile await it. */
    private val warming = dev.jellystructure.ops.LockedMap<String, Deferred<Unit>>()
    private val lateHooked = dev.jellystructure.ops.LockedMap<String, Deferred<Unit>>()
    private val warmFailedAt = dev.jellystructure.ops.LockedMap<String, Long>()
    private val warmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** DEB-10433 (FR-7) — how long a Home read waits for a viewer's first play-state map and Continue Watching list. */
    internal var coldWaitMs: Long = COLD_WARM_WAIT_MS
    /** DEB-10433 — test seam only: stands in for the two Jellyfin refreshes (and for a configured Jellyfin URL). */
    internal var warmSourceForTest: (suspend (DeviceData) -> Unit)? = null

    /**
     * DEB-10433 (FR-7) — a viewer with no play-state map or no Continue Watching list yet (first sign-in, first read after a
     * restart) would get a Home built without them: no Continue row, no `played` row, and a pool pick made over fewer
     * candidates, so a different Discover set than the read 20 s later. Start both refreshes, once per viewer, and wait for
     * them for at most [coldWaitMs]; one that outlasts the wait keeps running and the viewer's reads for the next
     * [COLD_WARM_RETRY_MS] do not wait again.
     */
    private suspend fun warmColdViewer(device: DeviceData) {
        val userId = device.jellyfinUserId
        val cold = PlaystateCache.getOrNull(userId) == null || continueListCache[userId] == null
        if (!cold || (warmSourceForTest == null && configStore.current.apiKeys.jellyfinUrl.isBlank())) return
        if (warmFailedAt[userId]?.let { nowMs() - it < COLD_WARM_RETRY_MS } == true) return
        val job = warming.getOrPut(userId) {
            warmScope.async {
                try {
                    warmSourceForTest?.let { it(device); return@async }
                    coroutineScope {
                        if (PlaystateCache.getOrNull(userId) == null) launch {
                            runCatching { PlaystateCache.refreshOne(device, mediaStore, jellyfinClient, configStore, tvEventBus, scope = PlaystateCache.RefreshScope.Touched(null)) }
                        }
                        if (continueListCache[userId] == null) launch { runCatching { refreshContinueListFor(device) } }
                    }
                } finally { warming.remove(userId) }
            }
        }
        val done = dev.jellystructure.ops.boundedOrNull(coldWaitMs, "cold-viewer warm-up") { job.await(); true } ?: false  // phase 310
        if (!done) {
            // DEB-11830 (FR-3) — the warm-up outlasted the wait: push once when it lands, whoever is waiting.
            var attach = false
            lateHooked.update(userId) { if (it === job) it else { attach = true; job } }
            if (attach) job.invokeOnCompletion {
                lateHooked.remove(userId)
                feedCache.remove(userId)
                homeChangedSink(userId)
            }
        }
        if (!done || PlaystateCache.getOrNull(userId) == null || continueListCache[userId] == null) warmFailedAt[userId] = nowMs()
    }

    /**
     * Bug fix: a playback stop (and the played write-through) used to only forward to Jellyfin — nothing
     * touched [feedCache] or [continueListCache]. The Continue row is built INSIDE the cached feed from
     * Jellyfin's Resume + NextUp, so even a perfectly correct stop stayed invisible on Home for up to
     * five minutes: the row still showed the episode at its old position, or still showed one the viewer
     * had just finished. Drop the structural caches for this user so the next load rebuilds the row.
     *
     * Phase 205 (FR-205-9) — playstate itself no longer has a per-request cache to drop: under FR-205-2
     * it's [PlaystateCache], background-refreshed. "Correct it at once" now means triggering an
     * immediate, best-effort refresh for this one user rather than waiting out that cache's next cycle —
     * still fire-and-forget (a failure here must never turn a successful stop into an error response),
     * and it still fires the same R176 `playstate_changed` push on success so an already-open Home/
     * Browse screen elsewhere patches instantly.
     */
    suspend fun invalidatePlaystate(device: DeviceData, stoppedJellyfinId: String? = null) {
        val userId = device.jellyfinUserId
        // Phase 229 (FR-229-1/2) — REBUILD FIRST, drop caches after. This used to remove
        // continueListCache and feedCache up front and then spend seconds at Jellyfin; R248's
        // refresh-on-return asked for Home inside that window, got a feed built from "no list" (= no
        // Continue row), and that feed was cached for FEED_TTL_MS — the row left Home for five minutes
        // after every stop. The list is now replaced in place (R231: a failed rebuild leaves the previous
        // value standing, which the old order made impossible), and a request arriving mid-rebuild is
        // served the pre-stop feed, corrected by the push below.
        // Phase 230 (FR-230-2) — only what the stop touched (titles + that title's episodes), not the
        // whole 9 000-id catalog: this used to put 94 Jellyfin requests (3.4 s) ahead of the rebuild below.
        runCatching { PlaystateCache.refreshOne(device, mediaStore, jellyfinClient, configStore, tvEventBus, scope = PlaystateCache.RefreshScope.Touched(stoppedJellyfinId)) }
        runCatching { refreshContinueListFor(device) }
        // DEB-12207 (FR-5) — the feed, rail and collection pages stay cached and are rebuilt behind the next answer; `home_changed` goes once they are.
        // R248 (FR-R248-2) — sent whether the refreshes above succeeded or not: the client shows whatever the server honestly has (FR-R248-5).
        rebuildFeedsBehind(device)
    }

    /**
     * DEB-12207 (DEB-11796, FR-5) — a viewer's own action (a stop, `PUT /tv/played`, `POST /tv/mark`, a hide) has patched the play-state map and the Continue list.
     * Bumps the rebuild generation, so a rebuild that began earlier never stores over what follows, and starts ONE rebuild of the viewer's rail, Home and every
     * collection page they have cached — queued behind one already running for this viewer. Reads meanwhile get the cached feed with [applyPlaystate]'s overlay.
     * `home_changed` goes once the rebuilt feed is cached (or the rebuild failed, and the old feed stands); a viewer with nothing cached is told at once, since
     * their re-pull builds. Returns at once.
     */
    fun rebuildFeedsBehind(device: DeviceData) {
        val userId = device.jellyfinUserId
        bumpDropGen(userId)
        val pages = channelContentCache.snapshot().keys.filter { it.first == userId }
        if (feedCache[userId] == null && pages.isEmpty()) { homeChangedSink(userId); return }
        startRebuild(actionKey(userId), userId, force = true) { g ->
            try {
                rebuildHookForTest?.invoke(actionKey(userId))
                rebuildAllNow(device, g)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                Logger.warn("Home rebuild after an action failed, the old feed stands: ${e.message}", "tv")
            } finally {
                if (pendingRebuild[actionKey(userId)] == null) homeChangedSink(userId)   // a newer action queued behind this one sends the one push
            }
        }
    }

    /** DEB-12207 (FR-5) — [rebuildFeedsBehind]'s work: everything is read afresh, and what is stored is stored under [g]. */
    private suspend fun rebuildAllNow(device: DeviceData, g: Long) {
        val userId = device.jellyfinUserId
        val config = configService.getConfig(userId)
        val ctx = feedCtx(config, userId)
        val feedVer = mediaStore.feedVersion
        val cfgHash = config.hashCode()
        val allowedHash = (device.allowedLibraries.hashCode() * 31 + device.allowedTags.hashCode()) * 31 + device.blockedTags.hashCode()
        val contStamp = rowStamp(userId)
        val at = clockMs()
        val all = mediaStore.liveItems(device)
        // The rail first, past its own cache: a stop can change which collections are non-empty, and the Home build below reads the rail from the cache.
        if (channelRailCache[userId] != null || feedCache[userId] != null) buildShared(railBuildKey(userId, g, cfgHash, allowedHash)) {
            val channels = buildChannels(config, device, all, ctx)
            Built(channels, channelRailCache.putUnlessDropped(userId, g, userId, RailEntry(channels, at, feedVer, cfgHash, allowedHash, ctx.collVer, ctx.playstate != null)))
        }
        if (feedCache[userId] != null) {
            val timer = HomeBuildTimer("home", buildClock).also { it.built = true }
            val (built, mine) = buildShared(homeBuildKey(userId, g, cfgHash, allowedHash)) {
                val feed = buildHomeFeed(device, config, ctx, timer)
                Built(feed, feedCache.putUnlessDropped(userId, g, userId, FeedEntry(feed, at, feedVer, cfgHash, allowedHash, contStamp, ctx.collVer, ctx.day.number, ctx.playstate != null)))
            }
            if (mine) logBuild(timer, built.value)
        }
        for (key in channelContentCache.snapshot().keys.filter { it.first == userId }) {
            val channelCfg = config.channels.find { it.id == key.second } ?: continue
            val timer = HomeBuildTimer("channel", buildClock).also { it.built = true }
            val (built, mine) = buildShared(pageBuildKey(userId, channelCfg.id, g, cfgHash, allowedHash)) {
                val c = buildChannelContent(device, config, channelCfg, all, ctx, timer)
                timer.lap("channelContent")
                Built(c, channelContentCache.putUnlessDropped(userId, g, key, ChannelContentEntry(c.heroes, c.rows, c.timeline, at, feedVer, cfgHash, allowedHash, contStamp, ctx.collVer, ctx.day.number, ctx.playstate != null)))
            }
            if (mine) logBuild(timer, HomeFeed(built.value.heroes, emptyList(), built.value.rows))
        }
    }

    /**
     * R142 — overlay each tile's Jellyfin played / in-progress state. Continue Watching rows keep their
     * episode-level progress (carried in the card already); all other rows get a ✓ when played or a resume
     * sliver when in-progress.
     */
    private fun applyPlaystate(feed: HomeFeed, ps: Map<String, CardPlayState>): HomeFeed {
        if (ps.isEmpty()) return feed
        return feed.copy(
            rows = feed.rows.map { row ->
                if (row.kind == RowKind.CONTINUE) row else row.copy(items = row.items.map { it.withPlaystate(ps) })
            },
            timeline = feed.timeline?.let { t -> t.copy(items = t.items.map { it.withPlaystate(ps) }) },   // DEB-11097 (FR-6): a watched video is dimmed
        )
    }

    // Phase 205 (FR-205-1) — no longer fetches a tvToken. R85 already removed the image-URL need for
    // it; Continue Watching (the "still needed for buildContinueRow" reason this comment gave) is now a
    // background-refreshed cache read (see canonicalContinueList's doc), so buildHomeFeed makes no
    // Jellyfin call of its own at all.
    private suspend fun buildHomeFeed(device: DeviceData, config: RaviloConfig, ctx: FeedCtx, timer: HomeBuildTimer? = null): HomeFeed {
        timer?.lap("preBuild")   // the wait to start (the concurrent playstate read is launched first)
        val all = mediaStore.liveItems(device)
        timer?.lap("liveItems")
        val rows = buildRows(config, device, all, channelFilter = null, ctx, timer)
        // Phase 202/R240 — Home content rows only (not heroes, not the channel rail, not channel
        // pages): see FocusDetailFacts' doc and the R240 spec's non-goals.
        val heroes = buildHeroes(config, all, ctx).also { timer?.lap("heroes") }
        val channels = channelRail(device, config, all, ctx, timer).also { timer?.lap("channelRail") }
        val rowsWithFacts = (if (config.focusDetail == "none") rows else attachFocusDetail(rows, all)).also { timer?.lap("focusDetail") }
        return HomeFeed(
            heroes = heroes,
            channels = channels,
            rows = rowsWithFacts,
            heroHeightPct = config.heroHeightPct,
            autoAdvanceSeconds = config.autoAdvanceSeconds,
            tileShape = config.tileShape,
            portraitHeroHeightPct = config.portrait?.heroHeightPct,
            liveTvHome = config.liveTvHome,
            focusDetail = config.focusDetail,
            focusDetailDelayMs = config.focusDetailDelayMs,
        )
    }

    /** Phase 202 (FR-202-5) — attach the per-title fact set to every Home content-row item, resolved
     *  from the same [MediaItem] list the rows were built from (no extra fetch). A card whose id can't
     *  be matched back to a MediaItem (shouldn't happen — rows are built from this exact list) is left
     *  as-is rather than failing the whole feed. */
    private fun attachFocusDetail(rows: List<Row>, all: List<MediaItem>): List<Row> {
        val byId = all.associateBy { it.jellyfinId ?: it.id }
        return rows.map { row ->
            row.copy(items = row.items.map { card ->
                byId[card.id]?.let { card.copy(focusDetail = it.toFocusDetailFacts()) } ?: card
            })
        }
    }

    /** Phase 202 (FR-202-5) — the fact set itself. Mirrors the same resolution DetailService/BrowseService
     *  already use for the equivalent detail-page fields (ratingBadge/imdbRating/qualityLabel), duplicated
     *  here rather than shared — same precedent as `toMediaCard()` being its own copy per service. */
    private fun MediaItem.toFocusDetailFacts(): FocusDetailFacts {
        val isSeries = kind == MediaKind.TV_SHOW
        val allTracks = if (isSeries) episodes.flatMap { it.tracks } else tracks
        // R377 (FR-R377-2) — the one resolver (Quality.kt), so this badge can never disagree with the tile's.
        val badge = qualityLabel()
        val cert = CertificationResolver.resolve(configStore.current.metadata.ageRatingCascade, certifications)
        return FocusDetailFacts(
            year = year,
            badge = badge,
            seasons = if (isSeries) episodes.mapNotNull { it.seasonNumber }.distinct().size.takeIf { it > 0 } else null,
            episodes = if (isSeries) episodes.distinctBy { (it.seasonNumber ?: 0) to (it.episodeNumber ?: 0) }.size.takeIf { it > 0 } else null,
            runtimeMinutes = if (!isSeries) runtime else null,
            ratingBadge = cert?.let { RatingBadge(region = it.region, code = it.code, tier = it.tier, fallback = it.fallback) },
            imdbRating = tvImdbRating(),
            // Phase 271 — English here; relabelled per viewer after the cache read (GenreLabels.kt).
            genres = GenreCatalog.displayNames(this, GenreCatalog.ENGLISH, withTitle = false),
            audioLanguages = allTracks.filter { it.kind == dev.jellystructure.model.TrackKind.AUDIO }
                .mapNotNull { it.language?.lowercase()?.takeIf { l -> l.isNotBlank() } }.distinct(),
            subtitleLanguages = allTracks.filter { it.kind == dev.jellystructure.model.TrackKind.SUBTITLE }
                .filter { !it.external || dev.jellystructure.subtitles.SubtitleVerdicts.isOffered(it.externalPath) }  // Phase 273
                .mapNotNull { it.language?.lowercase()?.takeIf { l -> l.isNotBlank() } }.distinct(),
            overview = overview,
        )
    }

    // Phase 205 (FR-205-1) — no longer fetches a tvToken (same reasoning as buildHomeFeed above); reads
    // PlaystateCache instead of the deleted playstateFor.
    suspend fun getChannelFeed(device: DeviceData, channelId: String): HomeFeed {
        val timer = HomeBuildTimer("channel", buildClock)   // DEB-11827 (FR-2)
        val config     = configService.getConfig(device.jellyfinUserId)
        timer.lap("config")
        val channelCfg = config.channels.find { it.id == channelId }
            ?: return HomeFeed(emptyList(), emptyList(), emptyList())
        val allItems = mediaStore.liveItems(device)
        timer.lap("liveItems")
        val ctx = feedCtx(config, device.jellyfinUserId)
        timer.lap("feedCtx")
        // DEB-11828 (DEB-11796, FR-1) — a page stale only by age, version, stamp, day or map is answered from what is cached and rebuilt behind the
        // answer, the same rule as [getHomeFeed]: access or config that changed, or a drop, leaves nothing to serve and builds first (below).
        val served = servedForChannel(device, config, channelCfg, allItems, ctx)
        // Phase 206 (FR-206-2/FR-206-4) — both cached; channelContent builds this channel's heroes/rows
        // at most once per (user, channel, feedVersion, config, scope) instead of buildChannels (below,
        // via channelRail) building it again as a side effect of assembling the rail.
        val (heroes, builtRows, timeline) = served.content ?: channelContent(device, config, channelCfg, allItems, ctx, timer)
        timer.lap("channelContent")
        // DEB-11097 (FR-4) — a Timeline collection's band rows, for an app that predates Timeline. Built here and not in the cache: a band's
        // label is in the viewer's language, and the cards are the cached [timeline]'s own, so the playstate overlay below reaches them too.
        val lang = device.appLanguage ?: config.uiLanguage
        val rows = if (timeline == null) builtRows else builtRows + TimelineRows.bandRows(timeline, channelCfg.name, lang) { withChannelSeed(channelCfg, it) }
        timer.lap("timelineBands")
        val channels = (served.rail ?: channelRail(device, config, allItems, ctx, timer)).also { timer.lap("channelRail") }
        val feed = applyPlaystate(HomeFeed(
            heroes = heroes,
            channels = channels,
            rows = rows,
            heroHeightPct = config.heroHeightPct,
            autoAdvanceSeconds = config.autoAdvanceSeconds,
            tileShape = config.tileShape,
            portraitHeroHeightPct = config.portrait?.heroHeightPct,
            timeline = timeline,
        ), PlaystateCache.get(device.jellyfinUserId).also { timer.lap("playstate") }).withGenreLabels(lang)  // Phase 271
        timer.lap("applyPlaystateAndLabels")
        logBuild(timer, feed)
        return feed
    }

    /** DEB-11828 (FR-1) — what [getChannelFeed] answers from the cache: the page's content and the rail, each null when there is nothing to serve (absent, or built under other access or config). */
    private class ServedChannelPage(val content: ChannelContent?, val rail: List<Channel>?)

    /**
     * DEB-11828 (FR-1) — the cached content and rail of one collection page, and, when either is stale only by age, version, stamp, day or map, ONE rebuild
     * of the stale parts behind the answer (per viewer and collection); `home_changed` follows if either came out different.
     */
    private fun servedForChannel(device: DeviceData, config: RaviloConfig, channelCfg: ChannelConfig, allItems: List<MediaItem>, ctx: FeedCtx): ServedChannelPage {
        val userId = device.jellyfinUserId
        val feedVer = mediaStore.feedVersion
        val cfgHash = config.hashCode()
        val allowedHash = (device.allowedLibraries.hashCode() * 31 + device.allowedTags.hashCode()) * 31 + device.blockedTags.hashCode()
        val now = clockMs()
        val cacheKey = userId to channelCfg.id
        val contStamp = rowStamp(userId)
        val content = channelContentCache[cacheKey]?.takeIf { it.cfgHash == cfgHash && it.allowedHash == allowedHash }
        val rail = channelRailCache[userId]?.takeIf { it.cfgHash == cfgHash && it.allowedHash == allowedHash }
        val contentStale = content != null && !(content.feedVer == feedVer && content.continueStamp == contStamp && content.collVer == ctx.collVer && content.dayNumber == ctx.day.number && content.hadPlaystate == (ctx.playstate != null) && (now - content.builtAt) < FEED_TTL_MS)
        val railStale = rail != null && !(rail.feedVer == feedVer && rail.collVer == ctx.collVer && rail.hadPlaystate == (ctx.playstate != null) && (now - rail.builtAt) < FEED_TTL_MS)
        if ((contentStale || railStale) && rebuilding[actionKey(userId)] == null) startRebuild("channel:$userId:${channelCfg.id}", userId) { g ->   // DEB-12207: a stop's own rebuild covers the page
            rebuildHookForTest?.invoke("channel:$userId:${channelCfg.id}")
            val at = clockMs()
            var changed = false
            if (contentStale) {
                val rebuildTimer = HomeBuildTimer("channel", buildClock).also { it.built = true }   // DEB-11827 (FR-2): a rebuild behind the answer is a build too
                val (built, mine) = buildShared(pageBuildKey(userId, channelCfg.id, g, cfgHash, allowedHash)) {   // DEB-12207 (FR-6)
                    val c = buildChannelContent(device, config, channelCfg, allItems, ctx, rebuildTimer)
                    rebuildTimer.lap("channelContent")
                    val entry = ChannelContentEntry(c.heroes, c.rows, c.timeline, at, feedVer, cfgHash, allowedHash, contStamp, ctx.collVer, ctx.day.number, ctx.playstate != null)
                    Built(c, channelContentCache.putUnlessDropped(userId, g, cacheKey, entry))
                }
                if (mine) logBuild(rebuildTimer, HomeFeed(built.value.heroes, emptyList(), built.value.rows))
                if (built.stored && built.value != ChannelContent(content!!.heroes, content.rows, content.timeline)) changed = true
            }
            if (railStale) {
                val (built, _) = buildShared(railBuildKey(userId, g, cfgHash, allowedHash)) {
                    val channels = buildChannels(config, device, allItems, ctx)
                    Built(channels, channelRailCache.putUnlessDropped(userId, g, userId, RailEntry(channels, at, feedVer, cfgHash, allowedHash, ctx.collVer, ctx.playstate != null)))
                }
                if (built.stored && built.value != rail!!.channels) changed = true
            }
            if (changed) homeChangedSink(userId)
        }
        return ServedChannelPage(content?.let { ChannelContent(it.heroes, it.rows, it.timeline) }, rail?.channels)
    }

    /** Phase 206 (FR-206-4) — see [channelContentCache]'s own doc. Same shape as [channelRail]. */
    private suspend fun channelContent(
        device: DeviceData,
        config: RaviloConfig,
        channelCfg: ChannelConfig,
        allItems: List<MediaItem>,
        ctx: FeedCtx,
        timer: HomeBuildTimer? = null,
    ): ChannelContent {
        val userId = device.jellyfinUserId
        val feedVer = mediaStore.feedVersion
        val cfgHash = config.hashCode()
        val allowedHash = (device.allowedLibraries.hashCode() * 31 + device.allowedTags.hashCode()) * 31 + device.blockedTags.hashCode()
        val now = clockMs()
        val cacheKey = userId to channelCfg.id
        val contStamp = rowStamp(userId)  // Phase 229 (FR-229-3), Phase 269
        channelContentCache[cacheKey]?.takeIf {
            it.feedVer == feedVer && it.cfgHash == cfgHash && it.allowedHash == allowedHash && it.continueStamp == contStamp && it.collVer == ctx.collVer && it.dayNumber == ctx.day.number && it.hadPlaystate == (ctx.playstate != null) && (now - it.builtAt) < FEED_TTL_MS
        }?.let { return ChannelContent(it.heroes, it.rows, it.timeline) }
        val gen = dropGenOf(userId)
        val (built, mine) = buildShared(pageBuildKey(userId, channelCfg.id, gen, cfgHash, allowedHash)) {   // DEB-12207 (FR-6)
            val content = buildChannelContent(device, config, channelCfg, allItems, ctx, timer)
            Built(content, channelContentCache.putUnlessDropped(userId, gen, cacheKey, ChannelContentEntry(content.heroes, content.rows, content.timeline, now, feedVer, cfgHash, allowedHash, contStamp, ctx.collVer, ctx.day.number, ctx.playstate != null)))   // DEB-11828
        }
        if (mine) timer?.built = true
        return built.value
    }

    // ─── Heroes ───────────────────────────────────────────────────────────────

    /** An auto-mode hero: the item with no dressing, its clearlogo on. DEB-9684 (FR-13) — a rotating pick is dressed the same way. */
    private fun autoHero(item: MediaItem) = Hero(
        item = item.toMediaCard(),
        taglineKicker = null,
        backdropUrl = RaviloImageUrl.heroBackdrop(item.id, artwork.assetVersion(item, "backdrop")),
        logoUrl = RaviloImageUrl.logo(item.id, artwork.assetVersion(item, "clearlogo")),
        logoInk = clearlogoInk?.inkFor(item),   // Phase 232 (FR-232-5/6)
        badge = null,
        synopsis = item.overview,
    )

    /** DEB-9684 (FR-13) — this viewer's rotating hero picks: films and series (never a home video or a music video) rated at least
     *  [RowRotation.HERO_MIN_RATING] by the unified rule, with a backdrop on disk and a Jellyfin id, that the viewer has not started (FR-7) and
     *  that are not curated heroes, taken by FR-11's cycle with the layout's rotation period. Empty with no playstate map yet. */
    private fun rotatingHeroes(config: RaviloConfig, all: List<MediaItem>, ctx: FeedCtx): List<Hero> {
        val playstate = ctx.playstate ?: return emptyList()
        val candidates = all.filter { item ->
            (item.kind == MediaKind.MOVIE || item.kind == MediaKind.TV_SHOW) && item.jellyfinId != null &&
                item.jellyfinId !in ctx.heroIds && item.id !in ctx.heroIds &&
                (item.ratingScore(DEFAULT_MIN_VOTES) ?: 0.0) >= RowRotation.HERO_MIN_RATING &&
                !PlayedRule.touched(item, playstate) &&
                artwork.assetVersion(item, "backdrop") > 0L   // the stat comes last, once the cheap rules have thinned the library
        }
        return RowRotation.heroPick(candidates, { it.id }, ctx.userId, config.heroDaily, ctx.rotationDays, ctx.day.number).map(::autoHero)
    }

    private fun buildHeroes(config: RaviloConfig, all: List<MediaItem>, ctx: FeedCtx): List<Hero> {
        // DEB-9684 (FR-13) — rotating picks go first, then the curated heroes, and the auto mode is not used when picks are asked for
        // and the viewer's map is read. With no map yet the heroes are served as today (`hero_daily = 0` takes this path always).
        if (config.heroDaily > 0 && ctx.playstate != null) return rotatingHeroes(config, all, ctx) + curatedHeroes(config, all)
        // Auto mode: pick the most-recently-scanned items with no dressing.
        if (config.heroes.isEmpty()) {
            return all.sortedWith(compareByDescending<MediaItem> { it.recencyKey() }.thenBy { it.title }).take(HERO_AUTO_COUNT).mapNotNull { item ->
                item.jellyfinId ?: return@mapNotNull null   // hero must be navigable (detail opens by jellyfinId)
                autoHero(item)
            }
        }
        return curatedHeroes(config, all)
    }

    private fun curatedHeroes(config: RaviloConfig, all: List<MediaItem>): List<Hero> {
        // Curated mode: keep the HeroConfig alongside the resolved MediaItem so badge/tagline survive.
        return config.heroes
            .filter { it.enabled }
            .sortedBy { it.order }
            .mapNotNull { hc ->
                val item = all.firstOrNull { it.jellyfinId == hc.itemId } ?: all.firstOrNull { it.id == hc.itemId }
                    ?: return@mapNotNull null
                item.jellyfinId ?: return@mapNotNull null   // hero must be navigable (detail opens by jellyfinId)
                Hero(
                    item = item.toMediaCard(),
                    taglineKicker = hc.tagline,
                    backdropUrl = RaviloImageUrl.heroBackdrop(item.id, artwork.assetVersion(item, "backdrop")),
                    logoUrl = if (hc.clearlogoOverlay) RaviloImageUrl.logo(item.id, artwork.assetVersion(item, "clearlogo")) else null,
                    logoInk = if (hc.clearlogoOverlay) clearlogoInk?.inkFor(item) else null,   // Phase 232
                    badge = hc.badge,
                    synopsis = item.overview,
                )
            }
    }

    private fun buildHeroesFromList(heroConfigs: List<HeroConfig>, all: List<MediaItem>): List<Hero> =
        heroConfigs
            .filter { it.enabled }
            .sortedBy { it.order }
            .mapNotNull { hc ->
                val item = all.firstOrNull { it.jellyfinId == hc.itemId } ?: all.firstOrNull { it.id == hc.itemId }
                    ?: return@mapNotNull null
                item.jellyfinId ?: return@mapNotNull null   // hero must be navigable (detail opens by jellyfinId)
                Hero(
                    item = item.toMediaCard(),
                    taglineKicker = hc.tagline,
                    backdropUrl = RaviloImageUrl.heroBackdrop(item.id, artwork.assetVersion(item, "backdrop")),
                    logoUrl = if (hc.clearlogoOverlay) RaviloImageUrl.logo(item.id, artwork.assetVersion(item, "clearlogo")) else null,
                    logoInk = if (hc.clearlogoOverlay) clearlogoInk?.inkFor(item) else null,   // Phase 232
                    badge = hc.badge,
                    synopsis = item.overview,
                )
            }

    // ─── Channels ─────────────────────────────────────────────────────────────

    /**
     * R228 — a channel that resolves to nothing for THIS device (e.g. a restricted profile whose
     * library access excludes everything the channel's own filter would ever match) is left out
     * entirely, rather than rendering a tile that opens onto a blank page. "Empty" has to mean the
     * channel's actual built content is empty, not just [MediaItem.matchesChannel] returning no
     * matches — an inherit-mode channel's Continue Watching row is always Home's own row (R202),
     * independent of the channel's own filter, so it can be genuinely non-empty even when nothing
     * in the library matches that filter. [buildChannelContent] is the same heroes+rows build
     * [getChannelFeed] uses, so this can never disagree with what opening the channel actually shows.
     */
    private fun buildChannels(
        config: RaviloConfig,
        device: DeviceData,
        allItems: List<MediaItem>,
        ctx: FeedCtx,
        timer: HomeBuildTimer? = null,
    ): List<Channel> {
        val result = mutableListOf<Channel>()
        for (ch in config.channels.filter { it.enabled }.sortedBy { it.order }) {
            val verdict = timer?.slow("collection", ch.id) { collectionVerdict(config, device, ch, allItems, ctx) } ?: collectionVerdict(config, device, ch, allItems, ctx)   // DEB-12208 (FR-7a)
            if (!verdict) continue
            // Phase 206 (FR-206-1) — the rail only needs a boolean per channel; deciding it no longer
            // costs a full buildChannelContent (sort + take(30) + MediaCard construction for every row
            // of a channel nobody may ever open). collectionVerdict scopes the list once and hands it to
            // channelHasAnyMatch, matching buildChannelContent's own first line exactly.
            result.add(Channel(
                id = ch.id,
                name = ch.name,
                logoUrl = ch.logoUrl,
                style = ch.style,
                brandColor = ch.brandColor,
                paddingLogo = ch.paddingLogo,
                paddingText = ch.paddingText,
                layout = ch.layout,   // DEB-11097 (FR-4)
            ))
        }
        return result
    }

    /** DEB-12208 (FR-7a) — [buildChannels]'s verdict for one collection, as its own function so the build line can time it. */
    private fun collectionVerdict(config: RaviloConfig, device: DeviceData, ch: ChannelConfig, allItems: List<MediaItem>, ctx: FeedCtx): Boolean {
        rowBuildingForTest?.invoke(ch.id)
        val filtered = allItems.filter { it.matchesChannel(ch, ctx) }
        return channelHasAnyMatch(config, device, ch, filtered, allItems, ctx)
    }

    /** R228: the heroes+rows build shared by [getChannelFeed] and [buildChannels]'s own emptiness
     *  check — factored out so the two can never compute different content for the same channel. */
    private fun buildChannelContent(
        device: DeviceData,
        config: RaviloConfig,
        channelCfg: ChannelConfig,
        allItems: List<MediaItem>,
        ctx: FeedCtx,
        timer: HomeBuildTimer? = null,
    ): ChannelContent {
        timer?.lap("preContent")
        val filtered = allItems.filter { it.matchesChannel(channelCfg, ctx) }
        timer?.lap("channelFilter")
        if (channelCfg.layout == ChannelLayout.TIMELINE) return buildTimelineContent(device, channelCfg, filtered, ctx)
        val pageHero = channelCfg.pageHero
        val heroes   = if (pageHero?.enabled == true && pageHero.items.isNotEmpty())
            buildHeroesFromList(pageHero.items, allItems)
        else
            emptyList()
        timer?.lap("channelHeroes")
        val rows = buildRows(config, device, filtered, channelFilter = channelCfg, ctx, timer)
        return ChannelContent(heroes, rows, null)
    }

    /**
     * DEB-11097 (DEB-11072 FR-3, FR-4) — a Timeline collection: no hero, no Newly Added, no Recommended and no configured rows. Its rows hold
     * Continue Watching (when the collection has it on and the viewer has something in it); its [TimelineFeed] holds every title the viewer
     * may see ([filtered] is the viewer's own list, already narrowed to the collection).
     */
    private fun buildTimelineContent(device: DeviceData, channelCfg: ChannelConfig, filtered: List<MediaItem>, ctx: FeedCtx): ChannelContent {
        val rows = mutableListOf<Row>()
        if (channelCfg.timeline.continueWatching) {
            val cont = visibleContinueList(device).filter { it.mediaItem.matchesChannel(channelCfg, ctx) }.capped()
            if (cont.cards.isNotEmpty()) rows.add(Row("continue", "Continue Watching", RowKind.CONTINUE, cont.cards, seedTotalCount = cont.total))
        }
        val shown = filtered.mapNotNull { item -> item.toMediaCardOrNull()?.let { card -> item to card } }.distinctBy { it.second.id }
        val cards = shown.map { (item, card) -> card.copy(recorded = item.timelineRecorded(), runtimeSeconds = item.runtimeSeconds(), people = timelineCredits(item).map { it.tmdbId.toString() }) }
        return ChannelContent(emptyList(), rows, TimelineFeed(channelCfg.timeline.order, channelCfg.timeline.group, cards, timelinePeople(shown.map { it.first })))
    }

    /** DEB-11111 (DEB-11072 FR-13) — who is credited on [item]: cast in billing order, then crew, each person once, with a name. */
    private fun timelineCredits(item: MediaItem): List<dev.jellystructure.model.Person> =
        (item.cast.sortedBy { it.order } + item.crew).filter { it.tmdbId != 0 && it.name.isNotBlank() }.distinctBy { it.tmdbId }

    /**
     * DEB-11111 (DEB-11072 FR-13) — everyone credited on at least one of [items] (the viewer's own visible titles), by how many of them credit them, then by name.
     * An own person's photo is a signed URL (FR-12): the viewer can see a title that credits them, since [items] is what they can see.
     */
    private fun timelinePeople(items: List<MediaItem>): List<dev.jellystructure.shared.tv.Person> {
        class Acc(val name: String, val profilePath: String?, var count: Int = 0)
        val byId = LinkedHashMap<Int, Acc>()
        for (item in items) for (p in timelineCredits(item)) {
            val a = byId.getOrPut(p.tmdbId) { Acc(p.name, p.profilePath) }
            a.count++
        }
        return byId.entries
            .sortedWith(compareByDescending<Map.Entry<Int, Acc>> { it.value.count }.thenBy { it.value.name.lowercase() }.thenBy { it.key })
            .map { (id, a) ->
                dev.jellystructure.shared.tv.Person(
                    id = id.toString(), name = a.name, role = null,
                    imageUrl = if (id < 0) mediaStore.ownPeople.signedPhotoUrl(id) else a.profilePath?.takeIf { it.isNotBlank() }?.let { "https://image.tmdb.org/t/p/w185$it" },
                )
            }
    }

    /**
     * DEB-11097 (DEB-11072 FR-5) — how many titles of the collection [channelId] in [config] have no recorded date: what the admin's Timeline card
     * counts and links to the Library. The admin sees the whole library, so no viewer's grant narrows it. Null when [config] has no such collection.
     */
    suspend fun undatedCount(config: RaviloConfig, userId: String, channelId: String): Int? {
        val ch = config.channels.find { it.id == channelId } ?: return null
        val ctx = feedCtx(config, userId)
        return mediaStore.allItems().count { it.jellyfinId != null && it.matchesChannel(ch, ctx) && it.timelineRecorded() == null }
    }

    /** DEB-11097 (FR-1, FR-4) — where a title sits on a Timeline: a home video's recorded date (null = Undated); any other kind's year, at year precision. */
    private fun MediaItem.timelineRecorded(): String? =
        if (kind == MediaKind.HOME_VIDEO) recorded else year?.toString()?.padStart(4, '0')

    /** DEB-11097 (FR-4) — the file's own length in seconds, else the scanned runtime (minutes); null for a series, whose length is its episodes'. */
    private fun MediaItem.runtimeSeconds(): Int? {
        if (kind == MediaKind.TV_SHOW) return null
        tracks.fileDurationMs()?.let { return (it / 1000L).toInt().takeIf { s -> s > 0 } }
        return runtime?.let { it * 60 }?.takeIf { it > 0 }
    }

    /**
     * Phase 206 (FR-206-1) — [buildChannels]'s non-empty verdict for one channel, answering exactly what
     * `heroes.isEmpty() && rows.all { it.items.isEmpty() }` would answer against [buildChannelContent]'s
     * real output, without a sort, a `take(30)`, or a single [MediaCard] construction: heroes are already
     * cheap ([buildHeroesFromList] resolves a handful of configured ids, not the library), and every row
     * kind gets a short-circuiting `any{}` over the *same* predicate [buildFilterRow] uses
     * ([matchesConfiguredRow]) rather than a second, hand-kept-in-sync copy of it — the drift R228 exists
     * to prevent. [filtered] is [allItems] already scoped by [MediaItem.matchesChannel], exactly as
     * [buildChannelContent] computes it — passed in so the caller (looping over every channel) computes
     * it once, not twice.
     */
    private fun channelHasAnyMatch(
        config: RaviloConfig,
        device: DeviceData,
        channelCfg: ChannelConfig,
        filtered: List<MediaItem>,
        libraryAll: List<MediaItem>,
        ctx: FeedCtx,
    ): Boolean {
        // DEB-11097 (FR-4) — a Timeline collection is non-empty exactly when its `timeline` list is: a title the viewer may see, that a card can be made of.
        if (channelCfg.layout == ChannelLayout.TIMELINE) return filtered.any { it.jellyfinId != null }
        val pageHero = channelCfg.pageHero
        if (pageHero?.enabled == true && pageHero.items.isNotEmpty() && buildHeroesFromList(pageHero.items, libraryAll).isNotEmpty()) return true
        if (filtered.isEmpty()) return false  // open question 1's "cheap outer test" — settles the common case with no row work at all

        val cascade = configStore.current.metadata.ageRatingCascade
        // DEB-1264 (FR-4): the tag filter applies here too, or a collection counts as non-empty for a title its own row hides.
        fun continueRowNonEmpty(hideTags: List<String>): Boolean {
            val canonical = visibleContinueList(device)
            return canonical.any { it.mediaItem.matchesChannel(channelCfg, ctx) && !it.mediaItem.hiddenBy(hideTags) }
        }

        // DEB-5003 (FR-4): a Newly Added row counts only while at least one candidate survives its list.
        fun newlyRowNonEmpty(hideTags: List<String>, mediaKind: String? = null): Boolean = filtered.any {
            !it.hiddenBy(hideTags) && when (mediaKind) {
                "MOVIE" -> it.kind.isFilmOnTheWire()
                "SERIES" -> it.kind == MediaKind.TV_SHOW
                "MUSIC_VIDEO" -> it.kind == MediaKind.MUSIC_VIDEO
                else -> true
            }
        }

        val channelRows = channelCfg.rows
        if (channelRows?.mode == "custom") {
            val sys = channelRows.system
            if (sys.cont.show && continueRowNonEmpty(sys.cont.hideTags)) return true
            if (sys.newly.show && newlyRowNonEmpty(sys.newly.hideTags)) return true
            return channelRows.items.filter { it.enabled }.any { rowCfg ->
                if (rowCfg.kind == RowKind.RECOMMENDED) recommendedIn(device, filtered).isNotEmpty()
                else filtered.any { matchesConfiguredRow(it, rowCfg, ctx, cascade) }
            }
        }

        // merge-mode injects a merged Newly Added row purely off the config.mergeNewlyAdded flag,
        // independent of whether any RowConfig of kind NEWLY_ADDED is even enabled — see the merge
        // block at the end of buildRows.
        val newlyHide = newlyHideTagsOf(config)
        if (config.mergeNewlyAdded && newlyRowNonEmpty(newlyHide)) return true
        return config.rows.filter { it.enabled }.any { rowCfg ->
            when (rowCfg.kind) {
                RowKind.CONTINUE -> continueRowNonEmpty(rowCfg.hideTags)
                RowKind.NEWLY_ADDED -> newlyRowNonEmpty(newlyHide, rowCfg.mediaKind)  // null mediaKind splits into Movies/Series
                RowKind.GENRE, RowKind.CUSTOM -> filtered.any { matchesConfiguredRow(it, rowCfg, ctx, cascade) }
                RowKind.RECOMMENDED -> recommendedIn(device, filtered).isNotEmpty()
            }
        }
    }

    // ─── Rows ─────────────────────────────────────────────────────────────────

    /**
     * R143: [all] is the context list (the channel-scoped list inside a channel, the full library on Home);
     * [libraryAll] is always the full unscoped library — used for system rows whose scope is "all".
     */
    private fun buildRows(
        config: RaviloConfig,
        device: DeviceData,
        all: List<MediaItem>,
        channelFilter: ChannelConfig?,
        ctx: FeedCtx,
        timer: HomeBuildTimer? = null,   // DEB-11827 (FR-2) — one stage per row kind
    ): List<Row> {
        val channelRows = channelFilter?.rows
        val result = mutableListOf<Row>()

        // ── R143/R233/DEB-2850: custom channel — the configured system rows (Continue, Newly Added) and the
        // filter rows, walked in the collection's resolved order (ChannelRowsConfig.resolvedOrder: an empty
        // `order` is system rows on top, then the items in stored sequence), each honouring its show/enabled
        // setting. R233: a system row always shows what is available on the page it's rendered on — never
        // configurable, in either row-list mode (see the phase's "The rule"). `scope` is retired; Continue is
        // unconditionally filtered to this channel, and Newly Added already receives the channel-filtered `all`.
        if (channelRows?.mode == "custom") {
            val sys = channelRows.system
            val enabledItems = channelRows.items.filter { it.enabled }.sortedBy { it.order }
            for (token in channelRows.resolvedOrder()) {
                when (token) {
                    CHANNEL_ORDER_CONTINUE -> if (sys.cont.show) {
                        // R219 (FR-R219-6): the row and continueWatchingAll's See-all must apply this exact same
                        // filter, or the two silently disagree about membership — see the model note in the spec.
                        // DEB-5840 (FR-2): the viewer's own removals leave first, so a hidden title never takes a slot.
                        val canonical = visibleContinueList(device)
                        // DEB-1264 (FR-4): tag filter after the channel filter, before the cap; Home's list does not apply here (FR-3).
                        val cont = canonical.filter { it.mediaItem.matchesChannel(channelFilter!!, ctx) && !it.mediaItem.hiddenBy(sys.cont.hideTags) }.capped()
                        if (cont.cards.isNotEmpty()) result.add(Row("continue", "Continue Watching", RowKind.CONTINUE, cont.cards, seedTotalCount = cont.total))
                        timer?.lap("rows.continue")
                    }
                    CHANNEL_ORDER_NEWLY -> if (sys.newly.show) {
                        addNewlyAddedRows(result, all, merge = sys.newly.merge, titlePrefix = sys.newly.title, hideTags = sys.newly.hideTags)  // DEB-5003 (FR-3), DEB-6513 (FR-3)
                        timer?.lap("rows.newly_added")
                    }
                    else -> for (rowCfg in enabledItems.filter { it.id == token }) {
                        if (rowCfg.kind == RowKind.RECOMMENDED) timer.slowRow(rowCfg.id) { buildRecommendedRow(rowCfg, device, all, channelFilter) }?.let { result.add(it) }
                        else result.addAll(timedFilterRows(timer, rowCfg, all, ctx, channelFilter))
                        timer?.lap("rows.${rowCfg.kind.name.lowercase()}")
                    }
                }
            }
            return result
        }

        // ── Home / inherit-mode channel — unchanged behaviour (config.rows drives system + filter rows).
        // DEB-9684 (FR-9) — a row outside its yearly window is not served and is not a pool candidate. A system row has none (FR-12).
        val today = ctx.day.date
        val enabledRows = config.rows.filter { it.enabled && (it.kind == RowKind.CONTINUE || it.kind == RowKind.NEWLY_ADDED || it.kind == RowKind.RECOMMENDED ||
            RowRotation.inWindow(it.window, today.month.ordinal + 1, today.day)) }.sortedBy { it.order }
        val poolsById = config.rowPools.associateBy { it.id }
        val poolsPlaced = HashSet<String>()
        val mergeNewly = config.mergeNewlyAdded
        // DEB-5003 (FR-3): one Newly Added list per layout, applied to every Newly Added row it produces.
        val newlyHide = newlyHideTagsOf(config)
        for (rowCfg in enabledRows) {
            try { when (rowCfg.kind) {
                RowKind.CONTINUE -> {
                    // R233: built from libraryAll (FR-R233-5 — the canonical list itself stays
                    // library-wide and cached per user, never per channel), then filtered to this page's
                    // channel when there is one — Home's `channelFilter` is null, so this is a no-op
                    // there. Previously unfiltered in every inherit-mode case (R202 FR-RV-R2-1): correct
                    // on Home, wrong on a channel page, which is what R233's live report hit.
                    val canonical = visibleContinueList(device)   // DEB-5840 (FR-2)
                    val filtered = if (channelFilter != null) canonical.filter { it.mediaItem.matchesChannel(channelFilter, ctx) } else canonical
                    // DEB-1264 (FR-3/FR-4): this row's own list — Home's, for a Same as Home collection too.
                    val cont = filtered.filter { !it.mediaItem.hiddenBy(rowCfg.hideTags) }.capped()
                    if (cont.cards.isNotEmpty()) result.add(Row(rowCfg.id, rowCfg.title ?: "Continue Watching", RowKind.CONTINUE, cont.cards, seedTotalCount = cont.total))
                }

                RowKind.NEWLY_ADDED -> {
                    if (mergeNewly) continue  // merged → single row injected below
                    // mediaKind=null (the "newly-all" system row) → split into Movies then Series (R71).
                    if (rowCfg.mediaKind == null) {
                        addNewlyAddedRows(result, all, merge = false, idPrefix = rowCfg.id, titlePrefix = rowCfg.title, hideTags = newlyHide)
                        continue
                    }
                    val filtered = when (rowCfg.mediaKind) {
                        "MOVIE"  -> all.filter { it.kind.isFilmOnTheWire() }
                        "SERIES" -> all.filter { it.kind == MediaKind.TV_SHOW }
                        "MUSIC_VIDEO" -> all.filter { it.kind == MediaKind.MUSIC_VIDEO }
                        else     -> all
                    }
                    val cards = filtered
                        .filter { !it.hiddenBy(newlyHide) }  // DEB-5003 (FR-4): before the cap
                        .let { orderRow(it, null) }
                        .mapNotNull { it.toMediaCardOrNull() }
                        .distinctBy { it.id }
                    if (cards.isNotEmpty()) result.add(Row(rowCfg.id, rowCfg.title ?: "Newly Added", RowKind.NEWLY_ADDED, cards))
                }

                RowKind.GENRE, RowKind.CUSTOM -> {
                    val pool = rowCfg.pool?.let { poolsById[it] }
                    if (pool == null) result.addAll(timedFilterRows(timer, rowCfg, all, ctx, channelFilter))
                    // DEB-9684 (FR-11) — the pool's picks are placed together at its lowest-`order` member; the other members take no position.
                    else if (poolsPlaced.add(pool.id)) {
                        // DEB-12208 (FR-7a) — the pool is named as a row of its own (id = the pool's), with how many candidates its members built
                        val picked = timer.slowPool(pool.id) {
                            rowBuildingForTest?.invoke(pool.id)
                            val members = enabledRows.filter { it.pool == pool.id && (it.kind == RowKind.GENRE || it.kind == RowKind.CUSTOM) }
                            val candidates = members.flatMap { timedFilterRows(timer, it, all, ctx, channelFilter, pool) }   // FR-8 — a split member's rows qualify by the pool's floor
                                .filter { (it.seedTotalCount ?: it.items.size) >= pool.minTitles }
                            candidates.size to RowRotation.poolPick(candidates, { it.id }, ctx.userId, pool, ctx.rotationDays, ctx.day.number)
                        }
                        result.addAll(picked)
                    }
                }
                RowKind.RECOMMENDED -> buildRecommendedRow(rowCfg, device, all, channelFilter)?.let { result.add(it) }
            } } finally { timer?.lap("rows.${rowCfg.kind.name.lowercase()}") }   // DEB-11827 (FR-2) — also on the `continue`s above
        }

        // Merge on → inject one merged NEWLY_ADDED row at the first configured NEWLY_ADDED position.
        if (mergeNewly) {
            val mergedCards = all
                .filter { !it.hiddenBy(newlyHide) }  // DEB-5003 (FR-4): before the cap
                .let { orderRow(it, null) }
                .mapNotNull { it.toMediaCardOrNull() }
                .distinctBy { it.id }
            if (mergedCards.isNotEmpty()) {
                val firstIdx = enabledRows.indexOfFirst { it.kind == RowKind.NEWLY_ADDED }
                val insertAt = when {
                    firstIdx < 0 -> result.size
                    firstIdx == 0 -> 0
                    else -> {
                        val predecessorId = enabledRows[firstIdx - 1].id
                        val pos = result.indexOfFirst { it.id == predecessorId }
                        if (pos < 0) result.size else pos + 1
                    }
                }
                result.add(insertAt.coerceIn(0, result.size), Row("newly-added", "Newly Added", RowKind.NEWLY_ADDED, mergedCards))
            }
            timer?.lap("rows.newly_added")
        }

        return result
    }

    /** DEB-12208 (FR-7a) — a test's stand-in for a slow row, pool or collection: called with its config id as it builds, so a test can move [buildClock]. */
    internal var rowBuildingForTest: ((String) -> Unit)? = null

    /** DEB-12208 (FR-7a) — [block]'s time, named by the config's row [id] in the build line when it was over [HOME_BUILD_ROW_LOG_MS]. */
    private fun <T> HomeBuildTimer?.slowRow(id: String, block: () -> T): T = this?.slow("row", id, block = block) ?: block()

    /** DEB-12208 (FR-7a) — [block] is a pool's whole build and pick; it answers how many candidates it built and what it picked. */
    private fun HomeBuildTimer?.slowPool(id: String, block: () -> Pair<Int, List<Row>>): List<Row> =
        if (this == null) block().second else slow<Pair<Int, List<Row>>>("row", id, { "pool ${it.first}" }, block).second

    /** DEB-12208 (FR-7a) — [buildFilterRows], named in the build line by [rowCfg]'s id when slow, with `split <n>` for a split template. */
    private fun timedFilterRows(timer: HomeBuildTimer?, rowCfg: RowConfig, all: List<MediaItem>, ctx: FeedCtx, channelFilter: ChannelConfig? = null, pool: RowPool? = null): List<Row> =
        if (timer == null) buildFilterRows(rowCfg, all, ctx, channelFilter, pool)
        else timer.slow<List<Row>>("row", rowCfg.id, { if (rowCfg.splitBy in RowOrder.SPLITS) "split ${it.size}" else null }) {
            rowBuildingForTest?.invoke(rowCfg.id)
            buildFilterRows(rowCfg, all, ctx, channelFilter, pool)
        }

    /** DEB-5003 (FR-3): the layout's one Newly Added list — the `hide_tags` of its first NEWLY_ADDED row in `order`, switched on or not. */
    private fun newlyHideTagsOf(config: RaviloConfig): List<String> =
        config.rows.sortedBy { it.order }.firstOrNull { it.kind == RowKind.NEWLY_ADDED }?.hideTags.orEmpty()

    /** R143: append the Newly Added section from [all] — one merged row, or split Movies + Series rows. */
    private fun addNewlyAddedRows(
        result: MutableList<Row>,
        all: List<MediaItem>,
        merge: Boolean,
        idPrefix: String = "newly-added",
        titlePrefix: String? = null,
        hideTags: List<String> = emptyList(),
    ) {
        // DEB-5003 (FR-4): the tag filter runs before orderRow's cap, so a hidden title never takes a slot.
        val src = all.filter { !it.hiddenBy(hideTags) }
        if (merge) {
            val cards = orderRow(src, null).mapNotNull { it.toMediaCardOrNull() }.distinctBy { it.id }
            if (cards.isNotEmpty()) result.add(Row(idPrefix, titlePrefix ?: "Newly Added", RowKind.NEWLY_ADDED, cards))
            return
        }
        val movies = orderRow(src.filter { it.kind.isFilmOnTheWire() }, null).mapNotNull { it.toMediaCardOrNull() }.distinctBy { it.id }
        val series = orderRow(src.filter { it.kind == MediaKind.TV_SHOW }, null).mapNotNull { it.toMediaCardOrNull() }.distinctBy { it.id }
        if (movies.isNotEmpty()) result.add(Row("$idPrefix-movies", titlePrefix?.let { "$it — Movies" } ?: "Movies — Newly Added", RowKind.NEWLY_ADDED, movies))
        if (series.isNotEmpty()) result.add(Row("$idPrefix-series", titlePrefix?.let { "$it — Series" } ?: "Series — Newly Added", RowKind.NEWLY_ADDED, series))
    }

    /** R187 — ANDs [channelFilter]'s own query (when this row is channel-scoped) onto [query] so a
     *  seeded browse page re-submitted against the seeded-browse endpoint reproduces the same
     *  candidate set this row was built from, not just the row's own filter in isolation. */
    private fun withChannelSeed(channelFilter: ChannelConfig?, query: ConditionGroup): ConditionGroup {
        val channelQuery = channelFilter?.effectiveQuery() ?: return query
        return ConditionGroup(QueryJoin.AND, children = listOf(channelQuery, query))
    }

    private fun genreTermsOf(rowCfg: RowConfig): List<String> =
        (rowCfg.title ?: "").split("&", ",").map { it.trim().lowercase() }.filter { it.isNotBlank() }

    /** Phase 206 (FR-206-1) — the per-item predicate a GENRE or CUSTOM row's membership actually turns
     *  on, factored out of [buildFilterRow] so the rail's cheap non-empty verdict ([channelHasAnyMatch])
     *  consults the *same* logic rather than a hand-kept-in-sync copy of it — the exact trap R228 was
     *  created to close for [buildChannelContent], now closed here too. Does not itself filter a list;
     *  [buildFilterRow] still does that (and still needs `matched`/`genreTerms` again afterward for the
     *  See-all seed), and the verdict path below calls this once per candidate inside an `any{}`. */
    // [resolvedQuery] lets a caller filtering many items hoist rowCfg.effectiveQuery()'s (cheap but
    // non-trivial — it runs migrateFlatQuery for a legacy row) resolution out of the per-item loop,
    // exactly like the pre-Phase-206 code already did; defaults to resolving it here for a one-off caller.
    private fun matchesConfiguredRow(item: MediaItem, rowCfg: RowConfig, ctx: FeedCtx, ageRatingCascade: List<String>, resolvedQuery: ConditionGroup? = null): Boolean =
        when (rowCfg.kind) {
            // Phase 271 — every label of the title's genres, in any language, so a saved term matches
            // whatever language the title's own names came in.
            RowKind.GENRE -> genreTermsOf(rowCfg).let { terms -> terms.isEmpty() || GenreCatalog.allLabelsOf(item).any { g -> terms.any { t -> g.lowercase().contains(t) } } }
            RowKind.CUSTOM -> ConditionEvaluator.matches(item, resolvedQuery ?: rowCfg.effectiveQuery(), ctx.heroIds, ageRatingCascade, configStore.current.metadata.ageRatingMap, ctx.collections, ctx.playstate) && ConditionEvaluator.kindAdmits(item, rowCfg.mediaKind)
            else -> false  // CONTINUE/NEWLY_ADDED: different data source / no per-item query, handled by their own callers
        }

    /**
     * Phase 269 (FR-269-1/2/7) — the viewer's stored list, still-eligible, kept to [all] (on a channel
     * page that is the channel's own titles, the way R233 scopes the system rows), in the list's order.
     */
    private fun recommendedIn(device: DeviceData, all: List<MediaItem>): List<MediaItem> {
        val service = recommendations ?: return emptyList()
        return service.servedFor(device, all)
    }

    /** Phase 269 (FR-269-2) — the Recommended row's *See all*: the same list the row shows (kept to the
     *  channel when [channelId] names one, as the row on that channel page is), in full. */
    suspend fun recommendedItems(device: DeviceData, channelId: String?): List<MediaItem> {
        val service = recommendations ?: return emptyList()
        val config = configService.getConfig(device.jellyfinUserId)
        val visible = mediaStore.liveItems(device)
        val ch = channelId?.let { id -> config.channels.find { it.id == id } }
        val scoped = if (ch == null) visible else {
            val ctx = feedCtx(config, device.jellyfinUserId)
            visible.filter { it.matchesChannel(ch, ctx) }
        }
        return service.servedFor(device, scoped)
    }

    /** Phase 269 — the row. Sent as CUSTOM with no seed, so an installed app draws a plain row with no
     *  *See all*; `recommendations = true` lets an app with R318 open all of them. */
    private fun buildRecommendedRow(rowCfg: RowConfig, device: DeviceData, all: List<MediaItem>, channelFilter: ChannelConfig?): Row? {
        val items = recommendedIn(device, all)
        val cards = items.take(rowCfg.limit ?: RECOMMENDED_ROW_DEFAULT).mapNotNull { it.toMediaCardOrNull() }.distinctBy { it.id }
        if (cards.isEmpty()) return null
        return Row(
            rowCfg.id, rowCfg.title ?: "Recommended for you", RowKind.CUSTOM, cards,
            seedTotalCount = items.size, recommendations = true,
        )
    }

    /** Phase 225 (FR-225-2) — every row is lined up HERE and nowhere else, through the shared [RowOrder]
     *  (the admin editor previews with the same function). [rowCfg] null = a system row: today's order,
     *  30 titles (FR-225-7). Pins compare on the id the served card carries (`jellyfinId ?: id`). */
    private fun orderRow(items: List<MediaItem>, rowCfg: RowConfig?, ctx: FeedCtx? = null): List<MediaItem> = RowOrder.resolve(
        items, rowCfg?.sort, rowCfg?.pinned.orEmpty(), rowCfg?.limit,
        id = { it.jellyfinId ?: it.id }, added = { it.recencyKey() }, year = { it.year }, title = { it.title }, sortName = { it.sortName },
        size = { it.sizeBytes() },   // Phase 268
        rating = { it.ratingScore(DEFAULT_MIN_VOTES) },   // DEB-2837 (FR-4)
        rotatingSeed = if (rowCfg != null && ctx != null) RowRotation.rotatingSeed(ctx.userId, rowCfg.id, RowRotation.period(ctx.day.number, ctx.rotationDays)) else null,   // DEB-9684 (FR-10)
    )

    /** R143: build one GENRE or CUSTOM filter row from [all] (already channel-scoped in channel context).
     *  R187: also populates [Row.seedQuery]/[Row.seedMediaKind]/[Row.seedTotalCount] for the "→ See all"
     *  browse page — the total is the pre-[ROW_ITEM_LIMIT] match count, not `cards.size`, so a genuinely
     *  truncated row's tile shows the real number, not the 30-item cap. */
    private fun buildFilterRows(rowCfg: RowConfig, all: List<MediaItem>, ctx: FeedCtx, channelFilter: ChannelConfig? = null, pool: RowPool? = null): List<Row> = when (rowCfg.kind) {
        RowKind.GENRE -> {
            val matched = all.filter { matchesConfiguredRow(it, rowCfg, ctx, configStore.current.metadata.ageRatingCascade) }
            val cards = matched
                .let { orderRow(it, rowCfg, ctx) }
                .mapNotNull { it.toMediaCardOrNull() }
                .distinctBy { it.id }
            if (cards.isEmpty()) emptyList() else {
                // R187 — the row's own substring match (e.g. title term "sci" catching "Science
                // Fiction") isn't expressible as ConditionEvaluator's exact-match "genre" facet, so
                // resolve it down to the real genre STRINGS it actually matched in this candidate set
                // and seed on those instead — reproducible via the seeded-browse endpoint, and correct
                // for exactly this row's real membership, not an approximation of the substring rule.
                val genreTerms = genreTermsOf(rowCfg)
                val matchedGenreValues = all.asSequence()
                    .flatMap { GenreCatalog.allLabelsOf(it) }
                    .filter { g -> genreTerms.isEmpty() || genreTerms.any { t -> g.lowercase().contains(t) } }
                    .distinct().toList()
                val seed = withChannelSeed(channelFilter, ConditionGroup(QueryJoin.AND, children = listOf(
                    Condition(facet = "genre", op = "is_any_of", values = matchedGenreValues),
                )))
                if (rowCfg.splitBy in RowOrder.SPLITS) splitRows(rowCfg, matched, seed, rowCfg.mediaKind ?: channelFilter?.mediaKind, ctx, pool)
                else listOf(Row(rowCfg.id, rowCfg.title ?: "Genre", RowKind.GENRE, cards, seedQuery = seed, seedMediaKind = rowCfg.mediaKind ?: channelFilter?.mediaKind, seedTotalCount = matched.size, sortBy = rowCfg.sort?.by, sortDescending = rowCfg.sort?.descending))
            }
        }
        RowKind.CUSTOM -> {
            // Phase 140 — effectiveQuery() reads rowCfg.query when the editor has migrated this row to
            // the blocks tree (and cleared match/conditions on save); falls back to migrating the
            // legacy flat shape on the fly otherwise. Reading match/conditions directly here would
            // silently stop filtering the moment a row is saved as a tree. Resolved once, outside the
            // per-item filter below (matchesConfiguredRow's resolvedQuery param), same as before Phase 206.
            val query = rowCfg.effectiveQuery()
            // DEB-9684 (FR-7, FR-205-3) — no map yet: a row that filters on `played` is left out, never served with every title.
            if (ctx.playstate == null && query.usesPlayed()) return emptyList()
            val filtered = all.filter { matchesConfiguredRow(it, rowCfg, ctx, configStore.current.metadata.ageRatingCascade, resolvedQuery = query) }
            val seed = withChannelSeed(channelFilter, query)
            // DEB-2837 (FR-6), DEB-9684 (FR-8) — a split template serves one row per franchise, theme or person instead of itself.
            if (rowCfg.splitBy in RowOrder.SPLITS) splitRows(rowCfg, filtered, seed, rowCfg.mediaKind ?: channelFilter?.mediaKind, ctx, pool)
            else {
                val cards = filtered
                    .let { orderRow(it, rowCfg, ctx) }
                    .mapNotNull { it.toMediaCardOrNull() }
                    .distinctBy { it.id }
                if (cards.isEmpty()) emptyList() else listOf(Row(
                    rowCfg.id, rowCfg.title ?: "Custom", RowKind.CUSTOM, cards,
                    seedQuery = seed, seedMediaKind = rowCfg.mediaKind ?: channelFilter?.mediaKind, seedTotalCount = filtered.size,
                    sortBy = rowCfg.sort?.by, sortDescending = rowCfg.sort?.descending,   // FR-225-8 — the key, never the pins
                ))
            }
        }
        else -> emptyList()
    }

    /** DEB-9684 (FR-8) — the rows a split template serves instead of itself. A franchise split is [franchiseRows]. A theme
     *  or person split gives one plain CUSTOM row per [SplitRows.SplitRow], with the id `<template>~<split>-<key>` (the same
     *  every day), the template's title with `{name}` filled in, its titles in the template's sort (`rotating` is seeded on
     *  the row's own id; pins are ignored) and the template's seed ANDed with that theme or person. [pool] is the pool the
     *  template is in: its floor then decides which rows qualify, and every one of them is a candidate for the pool's pick. */
    private fun splitRows(rowCfg: RowConfig, matched: List<MediaItem>, seed: ConditionGroup, seedMediaKind: String?, ctx: FeedCtx, pool: RowPool?): List<Row> {
        val split = rowCfg.splitBy ?: return emptyList()
        if (split == RowOrder.SPLIT_FRANCHISE) return franchiseRows(rowCfg, matched, seed, seedMediaKind)
        return SplitRows.of(split, matched, RowSplit.themes(rowCfg.effectiveQuery()), pool?.minTitles).mapNotNull { g ->
            val id = RowSplit.rowId(rowCfg.id, split, g.key)
            val cards = orderRow(g.items, rowCfg.copy(id = id, pinned = emptyList()), ctx).mapNotNull { it.toMediaCardOrNull() }.distinctBy { it.id }
            if (cards.isEmpty()) return@mapNotNull null
            Row(
                id, RowSplit.title(rowCfg.title, g.name), RowKind.CUSTOM, cards,
                seedQuery = ConditionGroup(QueryJoin.AND, children = listOf(seed, g.seed)),
                seedMediaKind = seedMediaKind, seedTotalCount = g.total,
                sortBy = rowCfg.sort?.by, sortDescending = rowCfg.sort?.descending,
            )
        }
    }

    /** DEB-2837 (FR-6.2) — the rows a split template serves: its [matched] titles grouped by franchise, one plain
     *  CUSTOM row for each franchise of at least two titles, the franchise with the most recently added title first
     *  (ties by display name). Each row's titles are in release order, capped by the template's limit, and its seed
     *  is the template's [seed] ANDed with that franchise alone, so *See all* on an installed app opens exactly it. */
    private fun franchiseRows(rowCfg: RowConfig, matched: List<MediaItem>, seed: ConditionGroup, seedMediaKind: String?): List<Row> {
        val limit = RowOrder.effectiveLimit(rowCfg.limit)
        return franchisesOf(matched).mapNotNull { f ->
            val cards = f.films.take(limit).mapNotNull { it.toMediaCardOrNull() }.distinctBy { it.id }
            if (cards.isEmpty()) return@mapNotNull null
            Row(
                "${rowCfg.id}~franchise-${f.id}", RowSplit.title(rowCfg.title, f.name), RowKind.CUSTOM, cards,   // DEB-9684 (FR-8) — `{name}` in the template's title
                seedQuery = ConditionGroup(QueryJoin.AND, children = listOf(seed, Condition(facet = "franchise", op = "is_any_of", values = listOf(f.id)))),
                seedMediaKind = seedMediaKind, seedTotalCount = f.films.size,
                sortBy = "year", sortDescending = false,
            )
        }
    }

    /** R187 (§G-4) — Continue Watching's own "→ See all" path: Continue Watching isn't expressible as a
     *  [dev.jellystructure.shared.tv.ConditionGroup] (it's a live Jellyfin resume/next-up join, not a
     *  catalog filter), so it can't reuse [BrowseService.browseByQuery] — this is its dedicated
     *  resolution. R233 (FR-R233-3): [channelId], when it resolves to a real channel, always filters —
     *  no reference to row-list mode, no `scope` to consult (retired). The row and this page can no
     *  longer disagree about membership because there is only one behaviour, not two branch ladders
     *  kept in sync by hand (R219 FR-R219-6's old shape). A channel id that doesn't resolve is
     *  defensive-unfiltered, unchanged from R219. Always uncapped (FR-R219-5). */
    // Phase 205 (FR-205-1) — no longer fetches a tvToken or the whole library; canonicalContinueList is
    // a pure cache read now.
    suspend fun continueWatchingAll(device: DeviceData, channelId: String?): List<MediaCard> {
        val canonical = visibleContinueList(device)   // DEB-5840 (FR-2)
        val config = configService.getConfig(device.jellyfinUserId)
        val channelCfg = channelId?.let { id -> config.channels.find { it.id == id } }
        val scoped = if (channelCfg != null) {
            val ctx = feedCtx(config, device.jellyfinUserId)
            canonical.filter { it.mediaItem.matchesChannel(channelCfg, ctx) }
        } else canonical
        // DEB-1264 (FR-5): the list FR-3 picks for this page — a Custom collection's own, otherwise Home's first Continue row.
        val customRows = channelCfg?.rows?.takeIf { it.mode == "custom" }
        val hideTags = if (customRows != null) customRows.system.cont.hideTags
            else config.rows.sortedBy { it.order }.firstOrNull { it.kind == RowKind.CONTINUE }?.hideTags.orEmpty()
        return scoped.filter { !it.mediaItem.hiddenBy(hideTags) }.map { it.card.withGenreLabels(device.appLanguage ?: config.uiLanguage) }  // Phase 271
    }

    /**
     * Phase 205 (FR-205-1/FR-205-2) — read-only. This used to build on a cache miss, which is exactly
     * the live Jellyfin wait FR-205-1 forbids (measured: a whole-library `DatePlayed` sort inside this
     * build costs 1.26-8.56s, and a cold-cache window was common precisely because Phase 204's fix
     * hadn't landed yet — a background write invalidated this cache too). [buildCanonicalContinueList]
     * is now called exclusively by the background loop ([start]/[refreshContinueListFor]); this just
     * returns whatever it last wrote for this user, or an empty list if never refreshed — R231's own
     * posture ("a failed build is never worse than an empty row") one layer further out.
     *
     * [allowedHash] is checked as a SAFETY property, not a staleness one: if this device's visibility
     * scope has changed since the cache was last written (a Jellyfin policy edit), the cached list may
     * belong to a broader scope than the viewer currently has — treated as unknown (empty) rather than
     * risked, self-healing on the next background cycle rather than retried live.
     */
    /** R306 (FR-R306-5) — series jellyfinId → the episode its Continue Watching entry points at, from the
     *  same cached canonical list every row reads (a pure cache read, like [canonicalContinueList]). */
    fun continueEpisodes(device: DeviceData): Map<String, String> =
        canonicalContinueList(device).mapNotNull { e -> e.mediaItem.jellyfinId?.let { sid -> e.episodeId?.let { sid to it } } }.toMap()

    /** DEB-2916 (FR-5) — per asked series Jellyfin id that is newest first, its newest episode (what Play plays). */
    suspend fun newestEpisodes(device: DeviceData, seriesJellyfinIds: Collection<String>): Map<String, String> = mediaStore.newestEpisodeIds(seriesJellyfinIds, device)

    /** DEB-5840 (FR-5) — where a title stands in one viewer's Continue Watching row. */
    data class ContinueFlags(val inContinue: Boolean = false, val hidden: Boolean = false)

    /**
     * DEB-5840 (FR-5) — for each asked id that is a movie or series in the viewer's canonical list: in the row, or hidden from it.
     * A memory read of the cached list and the hidden set, so `GET /tv/playstate` costs no more. An id not in the list is absent.
     */
    fun continueFlags(device: DeviceData, askedIds: Collection<String>): Map<String, ContinueFlags> {
        if (askedIds.isEmpty()) return emptyMap()
        val byId = canonicalContinueList(device).mapNotNull { e -> e.mediaItem.jellyfinId?.let { normalizeGuid(it) to e } }.toMap()
        if (byId.isEmpty()) return emptyMap()
        val rows = continueHidden?.rowsFor(device.jellyfinUserId).orEmpty()
        return askedIds.mapNotNull { id ->
            val e = byId[normalizeGuid(id)] ?: return@mapNotNull null
            val hidden = e.isHiddenBy(rows)
            id to ContinueFlags(inContinue = !hidden, hidden = hidden)
        }.toMap()
    }

    /**
     * DEB-5840 (FR-4) — hides or restores [itemId] for the device's viewer and answers where it stands now. Makes no Jellyfin call and
     * no playstate refresh. An id that is not in the canonical list is not stored (restoring one deletes any row it has); after a
     * change the viewer's feed, rail and channel pages are rebuilt behind the answer and their devices are told ([rebuildFeedsBehind]).
     */
    fun setContinueHidden(device: DeviceData, itemId: String, hidden: Boolean): ContinueFlags {
        val store = continueHidden ?: return ContinueFlags()
        val userId = device.jellyfinUserId
        val key = normalizeGuid(itemId)
        val entry = canonicalContinueList(device).firstOrNull { e -> e.mediaItem.jellyfinId?.let { normalizeGuid(it) } == key }
        val had = store.rowsFor(userId).containsKey(key)
        if (hidden && entry != null) store.hide(userId, key, entry.lastActivityAt)
        else if (!hidden && had) store.restore(userId, key)
        else return continueFlags(device, listOf(itemId))[itemId] ?: ContinueFlags()
        rebuildFeedsBehind(device)   // DEB-12207 (FR-5) — the feed is rebuilt behind the answer, and the push goes once it is cached
        return continueFlags(device, listOf(itemId))[itemId] ?: ContinueFlags()
    }

    /** DEB-5840 (FR-4) — drops what was built from the list this user's hidden set filters: their feed, channel rail and channel pages, so the next
     *  read builds. DEB-12207 (FR-5) — no route calls it any more: a stop, a mark, a played and a hide use [rebuildFeedsBehind]. */
    fun dropFeedCaches(userId: String) {
        bumpDropGen(userId)   // DEB-11828
        feedCache.remove(userId)
        channelRailCache.remove(userId)
        channelContentCache.removeIf { key, _ -> key.first == userId }
    }

    /**
     * DEB-5840 (FR-2) — the canonical list without what this viewer took out of their own row: a view-stage filter that runs before the
     * cap on every Continue view. [continueEpisodes] deliberately keeps reading [canonicalContinueList]: a hidden
     * series' own page still resumes the episode it was on.
     */
    private fun visibleContinueList(device: DeviceData): List<ContinueEntry> {
        val list = canonicalContinueList(device)
        val rows = continueHidden?.rowsFor(device.jellyfinUserId)?.takeIf { it.isNotEmpty() } ?: return list
        return list.filter { e -> !e.isHiddenBy(rows) }
    }

    private fun ContinueEntry.isHiddenBy(rows: Map<String, ContinueHiddenStore.Hidden>): Boolean {
        val row = mediaItem.jellyfinId?.let { rows[normalizeGuid(it)] } ?: return false
        return lastActivityAt <= row.threshold
    }

    private fun canonicalContinueList(device: DeviceData): List<ContinueEntry> {
        val cached = continueListCache[device.jellyfinUserId] ?: return emptyList()
        val allowedHash = (device.allowedLibraries.hashCode() * 31 + device.allowedTags.hashCode()) * 31 + device.blockedTags.hashCode()
        return if (cached.allowedHash == allowedHash) cached.list else emptyList()
    }

    /** Phase 205 (FR-205-2) — the ONLY caller of [buildCanonicalContinueList] left after this phase.
     *  Also called directly by [invalidatePlaystate] (FR-205-9) for an immediate, best-effort correction
     *  right after a reported playback stop, rather than leaving it to wait out [CONTINUE_REFRESH_INTERVAL_MS]. */
    internal suspend fun refreshContinueListFor(device: DeviceData) {
        continueSourceForTest?.let { source ->
            val allowed = (device.allowedLibraries.hashCode() * 31 + device.allowedTags.hashCode()) * 31 + device.blockedTags.hashCode()
            val built = source(device)?.map { (mi, pct, ts) -> ContinueEntry(mi, mi.toMediaCard(progressPct = pct), ts, mi.jellyfinId?.let(continueEpisodeForTest)) } ?: return
            storeContinueList(device.jellyfinUserId, built, allowed)
            return
        }
        val jellyfinBase = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
        if (jellyfinBase.isBlank()) return
        val libraryAll = mediaStore.liveItems(device)
        val token = jellyfinClient.tvToken(jellyfinBase, device, configStore.current.apiKeys.jellyfinToken)
        val userId = device.jellyfinUserId
        val allowedHash = (device.allowedLibraries.hashCode() * 31 + device.allowedTags.hashCode()) * 31 + device.blockedTags.hashCode()
        // R231 — a failed build must never overwrite a good cached value; the previous entry (if any)
        // is simply left in place for the next cycle to retry.
        val built = buildCanonicalContinueList(device, libraryAll, jellyfinBase, token) ?: return
        storeContinueList(userId, built, allowedHash)
    }

    /** Phase 229 (FR-229-4) — every successful build re-stamps [ContinueListEntry.builtAt]; only a build
     *  whose visible content differs moves [ContinueListEntry.stamp], so the 60 s loop does not become a
     *  60 s feed TTL (FR-229-3 keys cached feeds on the stamp). */
    private fun storeContinueList(userId: String, built: List<ContinueEntry>, allowedHash: Int) {
        val prev = continueListCache[userId]
        val unchanged = prev != null && prev.allowedHash == allowedHash && prev.list.size == built.size &&
            prev.list.indices.all { prev.list[it].card == built[it].card && prev.list[it].lastActivityAt == built[it].lastActivityAt }
        val stamp = if (unchanged) prev.stamp else ++continueStampSeq
        // DEB-5840 (FR-3) — a hidden title whose activity has moved past its threshold is back in the row by the filter above;
        // the row has done its job. One that has left the list (finished, or past R219's day 8) is kept.
        continueHidden?.let { store ->
            val rows = store.rowsFor(userId)
            if (rows.isNotEmpty()) for (e in built) {
                val id = e.mediaItem.jellyfinId ?: continue
                val row = rows[normalizeGuid(id)] ?: continue
                if (e.lastActivityAt > row.threshold) store.restore(userId, id)
            }
        }
        continueListCache[userId] = ContinueListEntry(built, nowMs(), mediaStore.feedVersion, allowedHash, stamp)
    }

    /** Phase 205 (FR-205-2/FR-205-6) — called once from `Main.kt` at boot. [CONTINUE_REFRESH_INTERVAL_MS]
     *  is this loop's own cadence, chosen for `getRecentlyTouched`'s cost (the most expensive of the
     *  four fetches [buildCanonicalContinueList] runs) rather than inherited from a per-request TTL. */
    fun start(scope: CoroutineScope, deviceService: RaviloDeviceService) {
        scope.launch(GateClass.BACKGROUND) {
            while (true) {
                val cold = runCatching { refreshAllContinueLists(deviceService) }
                    .onFailure { Logger.warn("Continue Watching refresh failed: ${it.message}", "tv") }
                    .getOrDefault(0)
                delay(if (cold > 0) CONTINUE_COLD_RETRY_MS else CONTINUE_REFRESH_INTERVAL_MS)
            }
        }
    }

    /** DEB-2675 (FR-3, FR-8) — Main sets the reconciler: it says which users the last complete `/Users` read lacked (skipped) and takes a 404's hint. */
    var presence: UserPresence? = null

    /** DEB-2675 (FR-4) — a user who is gone loses their Continue Watching list and the anchor dates. [normalisedUserId] matches either stored form. */
    fun forgetUser(normalisedUserId: String) {
        continueListCache.removeIf { k, _ -> normalizeGuid(k) == normalisedUserId }
        anchorDateBySeries.removeIf { k, _ -> normalizeGuid(k) == normalisedUserId }
        continueHidden?.forget(normalisedUserId)   // DEB-5840 — the rows themselves went with GoneUserRemoval's transaction
    }

    /** Returns how many recently-seen users still have no list at all (FR-230-4's fast retry). */
    internal suspend fun refreshAllContinueLists(deviceService: RaviloDeviceService): Int {
        if (configStore.current.apiKeys.jellyfinUrl.isBlank()) return 0
        val now = nowMs()
        val recent = deviceService.allDevices()
            .filter { now - it.lastSeen < RECENTLY_SEEN_WINDOW_MS }
            .distinctBy { it.jellyfinUserId }
        // DEB-2675 (FR-3) — a user the last complete /Users read lacked is not asked for; they are neither refreshed nor failed.
        val (absent, users) = recent.partition { presence?.isMarked(it.jellyfinUserId) == true }
        var refreshed = 0
        var failed = 0
        for (device in users) {
            val before = continueListCache[device.jellyfinUserId]
            refreshContinueListFor(device)
            if (continueListCache[device.jellyfinUserId] !== before) refreshed++ else failed++
            delay(REFRESH_STAGGER_MS)
        }
        // Phase 205 (FR-205-3) — an aggregate, once per cycle: how many recently-seen users have no
        // Continue list at all yet ("unknown") vs how many just got a fresh one vs how many failed.
        // Distinguishing "unknown" from "confirmed empty" in the wire response was already true before
        // this phase (an empty list omits the row either way); this is the log-side half FR-205-3 also
        // asks for, since the wire response alone can't carry the distinction beyond "row present/absent."
        val cold = users.count { continueListCache[it.jellyfinUserId] == null }
        if (recent.isNotEmpty()) logContinueSummary(refreshed, failed, cold, absent.size)
        return cold
    }

    /** R219 — one canonical, uncapped, unfiltered-by-channel Continue Watching entry: [mediaItem] (so a
     *  caller can channel-filter via [MediaItem.matchesChannel] without a second lookup), the [card] to
     *  display, and [lastActivityAt] (§4's sort key — the same value §3's conflict rule picked). */
    // R306 (FR-R306-5) — [episodeId] is the episode the entry is about (its in-progress episode or its
    // next-up), null for a film; the series page resumes that same episode.
    private data class ContinueEntry(val mediaItem: MediaItem, val card: MediaCard, val lastActivityAt: Long, val episodeId: String? = null)

    /** R187's total/cap split, still needed at each capped view (Home row, channel row): [total] is the
     *  pre-cap match count, for [Row.seedTotalCount] (FR-R219-5) — `cards.size` alone would be wrong for
     *  a See-all tile's count once a viewer has more than [CONTINUE_ROW_LIMIT] in-progress/next-up titles. */
    private data class ContinueRowResult(val cards: List<MediaCard>, val total: Int)

    /** DEB-1264 (FR-2) — the whole tag name, case-insensitively; never a substring. An episode's [MediaItem] is its series. */
    private fun MediaItem.hiddenBy(hideTags: List<String>): Boolean =
        hideTags.isNotEmpty() && tags.any { t -> hideTags.any { it.equals(t, ignoreCase = true) } }

    private fun List<ContinueEntry>.capped(limit: Int = CONTINUE_ROW_LIMIT): ContinueRowResult =
        ContinueRowResult(cards = take(limit).map { it.card }, total = size)

    /**
     * R219 — builds the canonical Continue Watching list per the spec's §2 (membership), §3 (conflict
     * rule) and §4 (order). [libraryAll] must be the FULL device-visible library (never a channel-
     * filtered subset) — channel scoping is a filter callers apply afterwards (FR-R219-6), never baked
     * in here, so this one build is shareable by every view.
     *
     * THE RULE (top of phase-R219's spec): every Jellyfin input below is fetched to completion before
     * anything is filtered, ranked or capped. No candidate is ever excluded by a bounded `Limit`.
     *
     * R231 — returns `null` (not an empty list) when the build could not be trusted (blank-URL config
     * gap, or the timeout below) — see [canonicalContinueList], which must never cache a `null` build
     * or treat it as "genuinely nothing to show."
     */
    private suspend fun buildCanonicalContinueList(
        device: DeviceData,
        libraryAll: List<MediaItem>,
        jellyfinBase: String,
        token: String,
    ): List<ContinueEntry>? = coroutineScope {
        val jellyfinUrl = configStore.current.apiKeys.jellyfinUrl.takeIf { it.isNotBlank() } ?: return@coroutineScope null
        val sinceTouched = nowMs() / 1000L - CONTINUE_TOUCHED_WINDOW_DAYS * 86_400L

        // R102: bound the wait so a cold/slow Jellyfin can't hang the whole home response on the 30s
        // HttpTimeout. On timeout the asyncs are cancelled and this build is untrustworthy (R231: `null`,
        // never cached) — the SWR cache in [canonicalContinueList] falls back to the previous good value
        // instead. All four fetches are independent — run them in parallel.
        // Phase 219 (FR-219-4) — the permit wait is measured apart from the round trip, so the log can
        // say which of the two things happened when this build times out.
        val recorder = dev.jellystructure.ops.GateWaitRecorder()
        // Phase 230 (FR-230-4) — no list to fall back on ⇒ be patient; R231's 6 s stands once there is one.
        val continueTimeoutMs = if (continueListCache[device.jellyfinUserId] == null) CONTINUE_COLD_TIMEOUT_MS else CONTINUE_TIMEOUT_MS
        // Phase 310 (FR-310-4) — boundedOrNull: on 2026-10-06 this very call let a TimeoutCancellationException escape.
        val fetched = dev.jellystructure.ops.boundedOrNull(continueTimeoutMs, "Continue Watching build") {
            kotlinx.coroutines.withContext(recorder) {
                coroutineScope {
                    val resumeDeferred   = async { jellyfinClient.getResumeItemsAllRead(jellyfinUrl, token, device.jellyfinUserId) }
                    val nextUpDeferred   = async { jellyfinClient.getNextUpRead(jellyfinUrl, token, device.jellyfinUserId) }
                    val finishedDeferred = async { jellyfinClient.getRecentlyPlayedAllRead(jellyfinUrl, token, device.jellyfinUserId) }
                    val touchedDeferred  = async { jellyfinClient.getRecentlyTouchedRead(jellyfinUrl, token, device.jellyfinUserId, sinceTouched) }
                    listOf(resumeDeferred.await(), nextUpDeferred.await(), finishedDeferred.await(), touchedDeferred.await())
                }
            }
        }
        if (fetched == null) {
            if (recorder.acquisitions == 0 || recorder.waitedMs >= continueTimeoutMs / 2) {
                Logger.info("Continue Watching refresh for ${device.jellyfinUsername} skipped — outbound pool busy (waited ${recorder.waitedMs} ms for a permit), will retry in ${CONTINUE_REFRESH_INTERVAL_MS / 1000} s", "tv")
            } else {
                Logger.warn("Continue Watching refresh for ${device.jellyfinUsername} timed out after ${continueTimeoutMs} ms at Jellyfin (permit wait ${recorder.waitedMs} ms)", "tv")
            }
            return@coroutineScope null
        }
        // DEB-2675 (FR-7, FR-8) — a read that failed makes this build untrustworthy (`null`, so the previous list stays and the
        // summary counts the user as failed). A 404 also asks the reconciler to look; it never marks, skips or removes anyone.
        if (fetched.any { it.notFound }) presence?.notFoundHint(device.jellyfinUserId)
        if (fetched.any { it.failed }) return@coroutineScope null
        val (resumeItems, nextUpItems, finishedItems, touchedItems) = fetched.map { it.value }

        // R219 §2–§4 and R375 (FR-R375-1–3) as pure rules (tv/ContinueTarget.kt): membership, the conflict rule with
        // the next episode in order after the last finished one, and the order. The one place a next episode is chosen.
        val plan = planContinue(libraryAll, resumeItems, nextUpItems, finishedItems, touchedItems, mediaStore.newestFirstPredicate())  // DEB-2916 (FR-6)
        // R375 (FR-R375-6, dev review item 7) — each series' anchor date, for a shuffle's `anchor − 1 s`; reached only
        // on a trusted build, so it is at most one refresh stale.
        anchorDateBySeries[device.jellyfinUserId] = plan.anchorDates
        plan.picks.map { p ->
            ContinueEntry(
                p.mediaItem,
                p.mediaItem.toMediaCard(progressPct = p.progressPct, nextUpLabel = p.nextUpLabel, seasonNumber = p.seasonNumber, episodeNumber = p.episodeNumber, episodeNumberEnd = p.episodeNumberEnd, episodeAirDate = p.episodeAirDate, episodeAirTime = p.episodeAirTime),
                p.lastActivityAt,
                p.episodeId,
            )
        }
    }

    /** R375 (FR-R375-6) — per user, each series' last finished episode's `LastPlayedDate` as the last Continue build saw
     *  it (series Jellyfin id → ISO). In memory only; read by [PlaybackService] at a shuffle's start. */
    private val anchorDateBySeries = dev.jellystructure.ops.LockedMap<String, Map<String, String>>()

    fun anchorDate(userId: String, seriesJellyfinId: String): String? = anchorDateBySeries[userId]?.get(seriesJellyfinId)

    // ─── Helpers ──────────────────────────────────────────────────────────────

    private fun MediaItem.toMediaCardOrNull(): MediaCard? {
        jellyfinId ?: return null
        return toMediaCard()
    }

    private fun MediaItem.toMediaCard(
        progressPct: Float? = null,
        nextUpLabel: String? = null,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
        episodeNumberEnd: Int? = null,
        badge: String? = null,
        episodeAirDate: String? = null,
        episodeAirTime: String? = null,
    ): MediaCard {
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
            genre = GenreCatalog.displayNames(this, GenreCatalog.ENGLISH, withTitle = false).firstOrNull(),  // Phase 271
            rating = CertificationResolver.resolve(configStore.current.metadata.ageRatingCascade, certifications)?.code,
            ageRating = CertificationResolver.normalizedAge(configStore.current.metadata.ageRatingCascade, configStore.current.metadata.ageRatingMap, certifications, ageSetHere),
            posterUrl = RaviloImageUrl.poster(id, artwork.assetVersion(this, "poster")),     // R133/R214
            backdropUrl = RaviloImageUrl.backdrop(id, artwork.assetVersion(this, "backdrop")),
            qualityBadge = qualityBadge(),   // R325 (FR-R325-3)
            progressPct = progressPct,
            nextUpLabel = nextUpLabel,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            episodeNumberEnd = episodeNumberEnd,
            badge = badge,
            episodeAirDate = episodeAirDate,   // DEB-2916 (FR-6)
            episodeAirTime = episodeAirTime,   // DEB-5432 (FR-5a)
            upcomingEpisode = upcomingEpisodeCode(sonarrEnabled),
            upcomingAirUtc = upcomingAirUtc(sonarrEnabled),  // DEB-1482 (FR-2)
        )
    }

    private fun MediaItem.matchesChannel(ch: ChannelConfig, ctx: FeedCtx): Boolean {
        // Phase 140: the blocks tree (ch.query, or the legacy flat shape migrated on the fly by
        // effectiveQuery()) supersedes the legacy single typed filters — same fallback chain as
        // before, just query-aware so a channel doesn't silently stop filtering the moment it's
        // saved as a tree (which clears match/conditions).
        // DEB-2847 (FR-172-2): the collection's own Include comes first, on the typed-filter path too; it
        // only excludes, and a kind with nothing else to filter on admits every item of that kind.
        if (!ConditionEvaluator.kindAdmits(this, ch.mediaKind)) return false
        val query = ch.effectiveQuery()
        if (query.isLive()) {
            if (ctx.playstate == null && query.usesPlayed()) return false   // DEB-9684 (FR-7): no map yet
            return ConditionEvaluator.matches(this, query, ctx.heroIds, configStore.current.metadata.ageRatingCascade, configStore.current.metadata.ageRatingMap, ctx.collections, ctx.playstate)
        }
        val typedFilters = ch.filterNetwork != null || ch.filterStudio != null || ch.filterGenre != null || ch.filterTag != null
        if (!typedFilters && ConditionEvaluator.kindOf(ch.mediaKind) != null) return true
        if (ch.filterNetwork != null && network.equals(ch.filterNetwork, ignoreCase = true)) return true
        if (ch.filterStudio  != null && studio.equals(ch.filterStudio,  ignoreCase = true)) return true
        ch.filterGenre?.let { g -> if (GenreCatalog.keyOf(g, kind) in GenreCatalog.keys(this)) return true }  // Phase 271
        if (ch.filterTag     != null && tags.any { it.equals(ch.filterTag, ignoreCase = true) }) return true
        return false
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun nowMs(): Long = memScoped {
    val ts = alloc<timespec>()
    clock_gettime(CLOCK_REALTIME, ts.ptr)
    ts.tv_sec * 1000L + ts.tv_nsec / 1_000_000L
}

/** DEB-7042 (FR-6) — as [logCycleSummary]: in the Activity ring only when a refresh failed or a row was never built. */
internal suspend fun logContinueSummary(refreshed: Int, failed: Int, cold: Int, skipped: Int) =
    Logger.info("Continue Watching refresh: $refreshed refreshed, $failed failed, $cold never built" + skippedClause(skipped), "tv", inActivity = failed > 0 || cold > 0)
