package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.components.KeptRowScroll
import dev.jellystructure.ravilo.ui.components.LoadErrorKind
import dev.jellystructure.ravilo.ui.components.classifyLoadFailure
import dev.jellystructure.ravilo.ui.components.HomeColumn
import dev.jellystructure.ravilo.ui.components.loadErrorKindOf
import androidx.compose.foundation.lazy.LazyListState
import dev.jellystructure.ravilo.ui.focus.FocusDetailController
import dev.jellystructure.shared.tv.HomeFeed
import dev.jellystructure.shared.tv.LiveTvChannel
import dev.jellystructure.shared.tv.TvApiClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// Phase R177 — "On now" program info rolls over at each boundary; poll independently of the (coarser,
// R33-pushed) structural home feed cache, same rationale as the Continue-Watching row's own live fetch.
private const val LIVE_TV_REFRESH_MS = 60_000L

private fun HomeFeed.deduped() = copy(rows = rows.map { r -> r.copy(items = r.items.distinctBy { it.id }) })

/**
 * DEB-5062 (DEB-4912, FR-12) — how long a Home that has never loaded may sit on the Loading shimmer. The shimmer has no
 * control and no Apps, so it is a dead end while the hook is on; the can't-reach screen has both. [attemptsBeforeError]
 * tries with the backoff between them (1 s, 2 s, …) are the visible part — with the clients' 10 s request bound,
 * about 33 s at worst — and then [quietRetryMs] is the pace of the tries that go on behind the can't-reach screen, so
 * it clears by itself once the network is back. [seededAttempts] is the quiet first load under a cached feed, where
 * nothing is blocked and the long backoff stays.
 */
data class HomeLoadPolicy(
    val attemptsBeforeError: Int = 3,
    val quietRetryMs: Long = 5_000L,
    val firstDelayMs: Long = 1_000L,
    val seededAttempts: Int = 10,
)

sealed class HomeState {
    data object Loading : HomeState()
    data class Loaded(val feed: HomeFeed) : HomeState()
    /** R280 (FR-R280-4) — [message] is for the log. Nothing renders it: it is the response body. */
    data class Error(val message: String, val kind: LoadErrorKind = LoadErrorKind.GENERIC) : HomeState()
}

class HomeStore(
    private val apiClient: TvApiClient,
    // R212 — a cached feed to show immediately instead of the Loading shimmer; see loadSeeded().
    private val seedFeed: HomeFeed? = null,
    private val policy: HomeLoadPolicy = HomeLoadPolicy(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val _state = MutableStateFlow<HomeState>(seedFeed?.let { HomeState.Loaded(it) } ?: HomeState.Loading)
    val state: StateFlow<HomeState> = _state.asStateFlow()
    // R212 — true while a seeded/stale snapshot is shown and the background refresh has exhausted
    // its retries with no success yet; cleared the instant any getHome() call succeeds.
    private val _showingStaleContent = MutableStateFlow(false)
    val showingStaleContent: StateFlow<Boolean> = _showingStaleContent.asStateFlow()
    // R137: scroll state lives in the retained store (not remembered per-composition), so navigate→back
    // restores the feed's scroll position instead of resetting to the top.
    // DEB-9978 — on a TV the column composes two rows ahead of a scroll (HomeColumn). Made on first use: the store is
    // built before the platform can be asked what it is.
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    internal val column: HomeColumn by lazy { HomeColumn() }
    val listState: LazyListState get() = column.state
    // R139: identity of the tile the user last navigated from, so Back re-focuses that exact tile.
    var focusRowKey: String? = null
    var focusItemKey: String? = null
    // R361 (FR-R361-5) — where they were at select time (the row's place on the page, the tile's in its row), so a
    // return to a row that is gone can land on the row now in its place.
    var focusRowIndex: Int = 0
    /** R365 (FR-R365-10) — the hero slide showing (its id), so Back to Home shows the slide that was opened. */
    var heroId: String? = null
    var focusItemIndex: Int = 0
    // DEB-5839 (FR-2) — each row's horizontal scroll, by Row.id, so a row opens where it was left while this store lives.
    private val rowScrolls = HashMap<String, KeptRowScroll>()
    fun keptRowScroll(rowId: String): KeptRowScroll? = rowScrolls[rowId]
    fun keepRowScroll(rowId: String, scroll: KeptRowScroll) { rowScrolls[rowId] = scroll }

    /** R139 / R361 — a tile was opened: remember it, and where it was, for the Back-return. */
    fun rememberReturn(rowKey: String, itemKey: String, rowIndex: Int, itemIndex: Int) {
        focusRowKey = rowKey
        focusItemKey = itemKey
        focusRowIndex = rowIndex.coerceAtLeast(0)
        focusItemIndex = itemIndex.coerceAtLeast(0)
    }
    /** DEB-4273 — a press that opened nothing (Surprise me's `204`, or a failure) leaves no place to return to. */
    fun clearReturn() { focusRowKey = null; focusItemKey = null }
    /**
     * DEB-5891 (ravilo-can-be-the-tvs-home-screen.md FR-3) — Home pressed from a player or a page lands on the top of Home with
     * focus on its first target. The store outlives its screen (R137, R139), so without this the Home built after the reset
     * would restore the scroll and the tile the viewer left from.
     */
    suspend fun resetToTop() {
        clearReturn()
        focusRowIndex = 0
        focusItemIndex = 0
        rowScrolls.clear()   // DEB-5839 (FR-2) — a reset Home opens every row at its start too
        listState.scrollToItem(0)
    }
    // R49/Phase 136 — server-decided Request-segment gating (now: is Seerr connected/enabled).
    private val _discoverAvailable = MutableStateFlow(false)
    val discoverAvailable: StateFlow<Boolean> = _discoverAvailable.asStateFlow()
    // R160 — server-decided Coming-Soon-segment gating ([sonarr]/[radarr] presence). R170 merges both
    // this and [discoverAvailable] into the single Discover tab — see raviloNavItems/DiscoverSegment.
    private val _upcomingAvailable = MutableStateFlow(false)
    val upcomingAvailable: StateFlow<Boolean> = _upcomingAvailable.asStateFlow()
    // R310 (FR-R310-3) — which of the three library walls hold anything for this viewer. `null` = no answer
    // (an older server's 404, or a failure): every wall is shown, as before this phase.
    private val _taxonomyWalls = MutableStateFlow<Set<DiscoverSegment>?>(null)
    val taxonomyWalls: StateFlow<Set<DiscoverSegment>?> = _taxonomyWalls.asStateFlow()
    // Phase R177 — the Home "On now" row; empty when Live TV is disabled/not placed on Home
    // (HomeFeed.liveTvHome null or showOnNowRow false).
    private val _liveTvChannels = MutableStateFlow<List<LiveTvChannel>>(emptyList())
    val liveTvChannels: StateFlow<List<LiveTvChannel>> = _liveTvChannels.asStateFlow()
    private var loadJob: Job? = null
    private var liveTvPollJob: Job? = null
    // R293 (FR-R293-2) — the "On now" poll runs only while the app is on screen; the last feed is kept so
    // a return can restart it with the same placement decision.
    private var onScreen = true
    private var lastFeedForLiveTv: HomeFeed? = null

    /** R293 (FR-R293-2) — told by the app: off screen stops the Live TV poll, on screen restarts it. */
    fun setOnScreen(on: Boolean) {
        if (onScreen == on) return
        onScreen = on
        if (!on) { liveTvPollJob?.cancel(); liveTvPollJob = null }
        else lastFeedForLiveTv?.let { setUpLiveTvPolling(it) }
    }

    // R248 (FR-R248-1/2) — the return-vs-event refresh rule; see ReturnRefreshGate.
    private val returnGate = ReturnRefreshGate()
    /** The Home screen left the composition (the player, a detail page… is on top). */
    fun onLeave() = returnGate.onLeave()
    /** Home re-entered: silent re-pull unless a `home_changed` push already refreshed this store while
     *  it was away (one refresh per return, not two). The feed on screen stays until the new one lands. */
    fun onReturn() { if (returnGate.consumeReturn()) refresh(silent = true) }
    /** R248 (FR-R248-2) — the server says this user's Home feed changed (a stop landed, a title was
     *  marked): re-pull now, visible or not, so a Back-return finds the retained feed already right. */
    fun onHomeChanged() { returnGate.onEventRefresh(); refresh(silent = true) }
    // Phase R240 — outlives per-composition recomposition the same way [listState]/[focusRowKey] do,
    // so the dwell timer survives a Back-return or a config-triggered silent refresh mid-flight.
    val focusDetail = FocusDetailController(scope)

    init {
        // R212 — a seeded feed already has something reasonable on screen; run the first load quietly
        // (never a Loading flash, never a hard Error takeover) instead of the normal visible sequence.
        if (seedFeed != null) loadSeeded() else load()
        // R147: patch tiles in place when a watched-state change is broadcast (instant, no re-fetch).
        scope.launch {
            WatchedBus.patches.collect { patch ->
                val s = _state.value as? HomeState.Loaded ?: return@collect
                _state.value = HomeState.Loaded(s.feed.copy(
                    rows = s.feed.rows.map { r -> r.copy(items = r.items.map { it.applyWatchedPatch(patch) }.distinctBy { it.id }) }
                ))
            }
        }
    }

    /**
     * Bug fix: the error screen showed up too often for blips that would have cleared on their own
     * (flaky TV wifi, backend mid-restart). Retry with exponential backoff — 1 s, 2 s, 4 s, 8 s,
     * 16 s, ... doubling each time — up to [attempts] attempts, or for ever when [attempts] is null, at
     * [maxDelayMs] between tries at most. Applies [HomeState.Loaded] + live-TV
     * setup on any success and returns null; returns the last error if every attempt failed,
     * leaving the caller to decide what that means (a visible Error vs a quiet staleness flag).
     */
    private suspend fun retryGetHome(attempts: Int?, maxDelayMs: Long = Long.MAX_VALUE): Throwable? {
        var lastErr: Throwable? = null
        var delayMs = policy.firstDelayMs
        var attempt = 0
        while (attempts == null || attempt < attempts) {
            // R293 (FR-R293-2) — a backgrounded Ravilo makes no requests of its own, the quiet retries included.
            if (attempts == null) while (!onScreen) delay(1_000)
            val result = runCatching { apiClient.getHome() }
            if (result.isSuccess) {
                val feed = result.getOrThrow().deduped()
                _state.value = HomeState.Loaded(feed)
                _showingStaleContent.value = false
                setUpLiveTvPolling(feed)
                return null
            }
            // A cancelled load (a Retry press, a new load()) is not a failed one.
            if (result.exceptionOrNull() is CancellationException) throw result.exceptionOrNull()!!
            lastErr = result.exceptionOrNull()
            attempt++
            // A verdict (a 401, a 404) is not something asking again changes; the quiet retries stop at it.
            if (attempts == null && !classifyLoadFailure(lastErr).retryable) return lastErr
            if (attempts == null || attempt < attempts) {
                delay(delayMs)
                delayMs = (delayMs * 2).coerceAtMost(maxDelayMs)
            }
        }
        return lastErr
    }

    fun load() {
        loadJob?.cancel()
        _state.value = HomeState.Loading
        loadJob = scope.launch {
            val err = retryGetHome(policy.attemptsBeforeError)
            if (err != null) {
                // DEB-5062 — the can't-reach screen (Retry first, Apps after it), then keep asking quietly: it
                // flips to Loaded by itself when the server answers. A Retry press cancels this job and starts afresh.
                _state.value = HomeState.Error(err.message ?: "", loadErrorKindOf(err))
                retryGetHome(attempts = null, maxDelayMs = policy.quietRetryMs)
            }
        }
        refreshDiscoverAvailable()
        refreshUpcomingAvailable()
        refreshTaxonomyWalls()
    }

    /** R212 — same bounded backoff as [load], but never disturbs the seeded feed already on screen:
     *  no Loading flash, no Error takeover. Exhausting every attempt flips [showingStaleContent]
     *  instead, which the WS reconnect / R141 poll loops' periodic [refresh] calls will clear the
     *  next time either one succeeds — no separate retry loop needed here. */
    private fun loadSeeded() {
        loadJob = scope.launch {
            if (retryGetHome(policy.seededAttempts) != null) _showingStaleContent.value = true
        }
        refreshDiscoverAvailable()
        refreshUpcomingAvailable()
        refreshTaxonomyWalls()
    }

    /** (Re)starts the "On now" poll loop iff [feed] places it on Home; a no-op restart when the
     *  placement is unchanged just keeps the existing loop running instead of resetting its cadence. */
    private fun setUpLiveTvPolling(feed: HomeFeed) {
        lastFeedForLiveTv = feed
        val wants = feed.liveTvHome?.showOnNowRow == true
        if (!wants) {
            liveTvPollJob?.cancel(); liveTvPollJob = null
            _liveTvChannels.value = emptyList()
            return
        }
        if (!onScreen) return   // R293 (FR-R293-2) — a backgrounded Ravilo makes no requests of its own
        if (liveTvPollJob?.isActive == true) return
        liveTvPollJob = scope.launch {
            while (true) {
                _liveTvChannels.value = runCatching { apiClient.getLiveTvChannels() }.getOrDefault(_liveTvChannels.value)
                delay(LIVE_TV_REFRESH_MS)
            }
        }
    }

    private fun refreshDiscoverAvailable() {
        scope.launch { _discoverAvailable.value = runCatching { apiClient.getDiscover().available }.getOrDefault(false) }
    }

    private fun refreshUpcomingAvailable() {
        scope.launch { _upcomingAvailable.value = runCatching { apiClient.getUpcoming().enabled }.getOrDefault(false) }
    }

    private fun refreshTaxonomyWalls() {
        scope.launch {
            _taxonomyWalls.value = runCatching { apiClient.getFacetsSummary() }.getOrNull()?.let { s ->
                buildSet {
                    if (s.networks > 0) add(DiscoverSegment.NETWORKS)
                    if (s.studios > 0) add(DiscoverSegment.STUDIOS)
                    if (s.genres > 0) add(DiscoverSegment.GENRES)
                }
            }
        }
    }

    /**
     * [silent] = true keeps the current Loaded feed on screen and swaps in the new one when it
     * arrives (no Loading flash, scroll/focus preserved) — used for R33 live config push.
     *
     * Bug fix: a silent refresh only makes sense once something has actually loaded — it must never
     * disturb an in-flight initial load or an already-shown Error. The WS reconnect loop emits on
     * every reconnect attempt, including doomed ones from a stale/invalid device token; those used to
     * repeatedly `loadJob?.cancel()` the in-flight bounded retry-then-Error sequence (whether by
     * restarting it via `load()` or by replacing it with a one-shot attempt that does nothing on
     * failure), so the screen either never reached Error or flickered into it for under a second at a
     * time before being reset back to Loading — effectively a permanent blank/loading screen with no
     * stable, readable feedback. A silent refresh while not yet Loaded is now a no-op: the original
     * bounded sequence (or a user-initiated non-silent retry) is the only thing allowed to resolve it.
     */
    fun refresh(silent: Boolean = false) {
        if (!silent) { load(); return }
        if (_state.value !is HomeState.Loaded) return
        loadJob?.cancel()
        loadJob = scope.launch {
            runCatching { apiClient.getHome() }.getOrNull()?.deduped()?.let {
                _state.value = HomeState.Loaded(it)
                _showingStaleContent.value = false
                setUpLiveTvPolling(it)
            }
        }
        refreshDiscoverAvailable()
        refreshUpcomingAvailable()
        refreshTaxonomyWalls()
    }
}
